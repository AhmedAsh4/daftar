package dev.ahmedashraaff.daftar.capture

import android.util.Log
import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.data.BillBook
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.TransactionState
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
    val notificationKey: String? = null,
    /** Part of the first import. */
    val isHistory: Boolean = false,
)

/** Turns captured messages into transactions. Recording the same message twice changes nothing. */
class Ledger(private val database: DaftarDatabase, private val looksLikePayment: suspend (String) -> Boolean) {

    private val dao = database.ledger()
    private val booking = Booking(dao)

    /** Returns the transaction this message added or completed, or null when there is nothing to tell. */
    suspend fun record(captured: Captured): Long? {
        if (isFromPerson(captured.sender) || isSecretCode(captured.text)) return null
        return database.withTransaction {
            if (isAlreadyStored(captured)) null else file(captured.toMessage())
        }
    }

    /** Gives messages that were not understood another chance, after an update that may read them. */
    suspend fun readAgain() = dao.unrecorded().forEach {
        try {
            // It may have arrived again or been settled since the list was read.
            database.withTransaction { dao.message(it.id)?.takeIf { now -> now.outcome != Outcome.RECORDED }?.let { now -> file(now) } }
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

    /**
     * Puts a better [reading] of a message into the guess made from it. It stays a guess. Returns its
     * transaction, or null when the user or another message has settled it in the meantime.
     */
    suspend fun improve(messageId: Long, reading: Guess): Long? = database.withTransaction {
        val message = dao.message(messageId) ?: return@withTransaction null
        val old = message.transactionId?.let { dao.transaction(it) } ?: return@withTransaction null
        if (old.state != TransactionState.NEEDS_CHECK || old.duplicateOfId != null || old.merchant != null) return@withTransaction null
        val new = booking.guessed(message.sender, message.text, Instant.ofEpochMilli(message.arrivedAt), reading)
        dao.update(new.transaction.copy(id = old.id, accountId = old.accountId))
        dao.update(message.copy(isMoneyOut = new.isMoneyOut))
        old.id
    }

    suspend fun forgetOldIgnored(now: Instant = Instant.now()) =
        dao.deleteIgnored(before = now.minus(KEEP_IGNORED).toEpochMilli())

    private suspend fun isAlreadyStored(new: Captured): Boolean {
        val sameText = dao.sameText(new.source, new.sender, new.text)
        if (new.source == Source.NOTIFICATION) {
            return sameText.any { it.notificationKey == new.notificationKey && it.arrivedWithin(NOTIFICATION_REPEAT, new) }
        }
        val known = sameText.firstOrNull { it.sentAt != null && it.sentAt == new.sentAt?.toEpochMilli() }
            ?: sameText.firstOrNull { new.inboxId != null && it.inboxId == new.inboxId }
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
        notificationKey = notificationKey,
        outcome = Outcome.IGNORED,
    )

    /** Saves [message] under what it turns out to be. Returns its transaction, if it is about one. */
    private suspend fun file(message: Message): Long? {
        val arrivedAt = Instant.ofEpochMilli(message.arrivedAt)
        val isIgnored = dao.isIgnored(message.sender)
        val draft = booking.parsed(message.source, message.sender, message.text, arrivedAt)
            ?: if (isIgnored || !looksLikePayment(message.text)) null
            else booking.guessed(message.sender, message.text, arrivedAt)
        if (draft == null) {
            val hasAmount = guess(message.text) != null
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
        BillBook(dao).link(transactionId, isHeard = true)
        return transactionId
    }

    private suspend fun save(message: Message) {
        if (message.id == 0L) dao.insert(message) else dao.update(message)
    }

    private companion object {
        val NOTIFICATION_REPEAT: Duration = Duration.ofMinutes(10)
        val LOST_SENT_TIME: Duration = Duration.ofHours(24)

        /** Both copies arrived at the same moment. Further apart, the same words are a second payment. */
        val CHANGED_SENT_TIME: Duration = Duration.ofMinutes(10)
        val KEEP_IGNORED: Duration = Duration.ofDays(30)
    }
}
