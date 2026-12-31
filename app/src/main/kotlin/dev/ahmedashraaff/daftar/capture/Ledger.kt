package dev.ahmedashraaff.daftar.capture

import android.util.Log
import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.data.BillBook
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.StoredSms
import dev.ahmedashraaff.daftar.parsers.isBankSender
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException

/** A message as it reached the app, before anything is known about it. */
data class Captured(
    val source: Source,
    val sender: String,
    val text: String,
    val sentAt: Instant?,
    val arrivedAt: Instant,
    /** Set when read from the phone's inbox; null when it arrived live. */
    val inboxId: Long? = null,
    /** Part of the first import. */
    val isHistory: Boolean = false,
)

/**
 * Turns captured messages into transactions. Recording the same message twice changes nothing. [onUndone] is called when
 * messages that [looksLikePayment] may have seen stored were not stored after all.
 */
class Ledger(private val database: DaftarDatabase, private val onUndone: () -> Unit = {}, private val looksLikePayment: suspend (String) -> Boolean) {

    private val dao = database.ledger()
    private val booking = Booking(dao)

    /** Returns the transaction this message added or completed, or null when there is nothing to tell. */
    suspend fun record(captured: Captured): Long? {
        if (captured.isPrivate) return null
        return database.withTransaction {
            if (isAlreadyStored(captured)) return@withTransaction null
            val touched = mutableSetOf<Long>()
            file(captured.toMessage(), touched).also { touched.forEach { account -> booking.settle(account) } }
        }
    }

    /** Records [all], which are in the order they arrived, or none of them when one cannot be saved. */
    suspend fun recordAll(all: List<Captured>) {
        val kept = all.filterNot { it.isPrivate }.ifEmpty { return }
        try {
            database.withTransaction {
                val touched = mutableSetOf<Long>()
                kept.forEach { if (!isAlreadyStored(it)) file(it.toMessage(), touched) }
                touched.forEach { booking.settle(it) }
            }
        } catch (e: Throwable) {
            onUndone()
            throw e
        }
    }

    /** The [count] messages of the inbox that were stored last, by their number there. */
    suspend fun lastFromInbox(count: Int): Map<Long, StoredSms> = dao.lastFromInbox(count).associateBy { it.inboxId }

    private val Captured.isPrivate get() = isFromPerson(sender) || isSecretCode(text)

    /** Gives messages that were not understood another chance, after an update that may read them. */
    suspend fun readAgain() = dao.unrecorded().forEach {
        try {
            // It may have arrived again or been settled since the list was read.
            database.withTransaction {
                val now = dao.message(it.id)?.takeIf { now -> now.outcome != Outcome.RECORDED } ?: return@withTransaction
                val touched = mutableSetOf<Long>()
                file(now, touched)
                touched.forEach { account -> booking.settle(account) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // It stays stored as it was, and must not keep new messages from being read.
            Log.e("Daftar", "Could not read a message again: ${e.javaClass.simpleName}")
        }
    }

    /** Gives purchases without a category the one that an update has learned for their shop. */
    suspend fun categoriseAgain() = database.withTransaction {
        database.books().uncategorised().forEach { old ->
            val new = booking.completed(old)
            if (new != old) dao.update(new)
        }
    }

    /** Puts right the balances that an older version left without a payment made at the same time. */
    suspend fun settleAgain() = database.withTransaction { dao.accountIds().forEach { booking.settle(it) } }

    suspend fun forgetOldIgnored(now: Instant = Instant.now()) =
        dao.deleteIgnored(before = now.minus(KEEP_IGNORED).toEpochMilli())

    private suspend fun isAlreadyStored(new: Captured): Boolean {
        val sameText = dao.sameText(new.source, new.sender, new.text)
        val known = sameText.firstOrNull { it.sentAt != null && it.sentAt == new.sentAt?.toEpochMilli() }
            ?: sameText.firstOrNull { new.inboxId != null && it.inboxId == new.inboxId }
            // A backup restored on another phone, where the same inbox has other numbers.
            ?: sameText.firstOrNull { (it.sentAt == null || new.sentAt == null) && it.arrivedAt == new.arrivedAt.toEpochMilli() }
            // Some phones lose or change the sent time in the inbox. Then one live copy pairs with one inbox copy.
            ?: sameText.firstOrNull {
                val isSentTimeLost = it.sentAt == null || new.sentAt == null
                it.isMissingCopy(live = new.inboxId == null) &&
                    it.arrivedWithin(if (isSentTimeLost) LOST_SENT_TIME else CHANGED_SENT_TIME, new)
            }
            ?: return false
        val merged = known.copy(inboxId = known.inboxId ?: new.inboxId, seenLive = known.seenLive || new.inboxId == null)
        if (merged != known) dao.update(merged)
        return true
    }

    private fun Message.isMissingCopy(live: Boolean) = if (live) !seenLive else inboxId == null

    private fun Message.arrivedWithin(window: Duration, other: Captured) =
        Duration.between(Instant.ofEpochMilli(arrivedAt), other.arrivedAt).abs() <= window

    private fun Captured.toMessage() = Message(
        source = source,
        sender = sender,
        text = text,
        sentAt = sentAt?.toEpochMilli(),
        arrivedAt = arrivedAt.toEpochMilli(),
        inboxId = inboxId,
        seenLive = inboxId == null,
        isHistory = isHistory,
        outcome = Outcome.IGNORED,
    )

    /** Saves [message] under what it turns out to be. Returns its transaction, if it is about one, and adds its accounts to [touched]. */
    private suspend fun file(message: Message, touched: MutableSet<Long>): Long? {
        val toldAt = message.toldAt
        val isIgnored = dao.isIgnored(message.sender)
        val parsed = booking.parsed(message.source, message.sender, message.text, toldAt)
        // Without an amount it is no payment whatever it looks like, and looking takes much longer.
        val hasAmount = parsed == null && guess(message.text) != null
        val draft = parsed ?: if (!hasAmount || isIgnored || !looksLikePayment(message.text)) null else booking.guessed(message.sender, message.text, toldAt)
        if (draft == null) {
            // An advert that names no amount cannot be a missed payment, so it is not kept at all.
            if (!hasAmount && message.source == Source.SMS && !isBankSender(message.sender)) return null
            save(message.copy(outcome = if (hasAmount && !isIgnored) Outcome.UNSURE else Outcome.IGNORED))
            return null
        }
        val transactionId = booking.book(draft, message.sender)
        save(
            message.copy(
                transactionTime = draft.transaction.time,
                reference = draft.reference,
                isMoneyOut = draft.isMoneyOut,
                transactionId = transactionId,
                outcome = Outcome.RECORDED,
            ),
        )
        dao.transaction(transactionId)?.let { touched += listOfNotNull(it.accountId, it.otherAccountId) }
        BillBook(dao).link(transactionId, isHeard = true)
        return transactionId
    }

    private suspend fun save(message: Message) {
        if (message.id == 0L) dao.insert(message) else dao.update(message)
    }

    private companion object {
        val LOST_SENT_TIME: Duration = Duration.ofHours(24)

        /** Both copies arrived at the same moment. Further apart, the same words are a second payment. */
        val CHANGED_SENT_TIME: Duration = Duration.ofMinutes(10)
        val KEEP_IGNORED: Duration = Duration.ofDays(30)
    }
}
