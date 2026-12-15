package dev.ahmedashraaff.daftar.capture

import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.parsers.BankTransaction
import dev.ahmedashraaff.daftar.parsers.Kind
import dev.ahmedashraaff.daftar.parsers.isBankSender
import dev.ahmedashraaff.daftar.parsers.readBankMessage
import java.time.Duration
import java.time.Instant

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
)

/** Turns captured messages into transactions. Recording the same message twice changes nothing. */
class Ledger(private val database: DaftarDatabase) {

    private val dao = database.ledger()

    suspend fun record(captured: Captured) {
        if (isFromPerson(captured.sender) || isSecretCode(captured.text)) return
        // Other senders wait for the classifier (build step 2) and stay in the phone's inbox until then.
        if (captured.source == Source.SMS && !isBankSender(captured.sender)) return
        database.withTransaction {
            if (!isAlreadyStored(captured)) store(captured)
        }
    }

    private suspend fun isAlreadyStored(new: Captured): Boolean {
        val sameText = dao.sameText(new.source, new.sender, new.text)
        if (new.source == Source.NOTIFICATION) {
            return sameText.any { it.notificationKey == new.notificationKey && it.arrivedWithin(NOTIFICATION_REPEAT, new) }
        }
        val known = sameText.firstOrNull { it.sentAt != null && it.sentAt == new.sentAt?.toEpochMilli() }
            ?: sameText.firstOrNull { new.inboxId != null && it.inboxId == new.inboxId }
            // Some phones lose the sent time in the inbox. Then one live copy pairs with one inbox copy.
            ?: sameText.firstOrNull {
                (it.sentAt == null || new.sentAt == null) &&
                    it.isMissingCopy(live = new.inboxId == null) &&
                    it.arrivedWithin(LOST_SENT_TIME, new)
            }
            ?: return false
        val merged = known.copy(inboxId = known.inboxId ?: new.inboxId, seenLive = known.seenLive || new.inboxId == null)
        if (merged != known) dao.update(merged)
        return true
    }

    private fun Message.isMissingCopy(live: Boolean) = if (live) !seenLive else inboxId == null

    private fun Message.arrivedWithin(window: Duration, other: Captured) =
        Duration.between(Instant.ofEpochMilli(arrivedAt), other.arrivedAt).abs() <= window

    private suspend fun store(captured: Captured) {
        val message = Message(
            source = captured.source,
            sender = captured.sender,
            text = captured.text,
            sentAt = captured.sentAt?.toEpochMilli(),
            arrivedAt = captured.arrivedAt.toEpochMilli(),
            inboxId = captured.inboxId,
            seenLive = captured.inboxId == null,
            notificationKey = captured.notificationKey,
            outcome = Outcome.NOT_READ,
        )
        // Notifications are only collected for now: no parser has been written from real ones yet.
        val read = captured.takeIf { it.source == Source.SMS }
            ?.let { readBankMessage(it.text, it.sender, it.arrivedAt) }
        if (read == null) {
            dao.insert(message)
            return
        }
        val transactionId = book(draft(read), read, captured.sender)
        dao.insert(
            message.copy(
                transactionTime = read.occurredAt.toEpochMilli(),
                reference = read.reference,
                isMoneyOut = read.kind.isMoneyOut,
                transactionId = transactionId,
                outcome = Outcome.RECORDED,
            ),
        )
    }

    /** Saves [draft], or folds it into the transaction it belongs to. Returns the transaction's id. */
    private suspend fun book(draft: Transaction, read: BankTransaction, sender: String): Long {
        val sameAmount = dao.transactionsOf(draft.amountMinor, draft.currency)
        val messages = dao.messagesOf(sameAmount.map { it.id }).groupBy { it.transactionId }
        val cashId = dao.cashAccount()?.id
        val recorded = sameAmount.map { t ->
            val heard = messages[t.id].orEmpty()
            Recorded(
                t.id,
                t.toPayment(
                    sources = heard.mapTo(mutableSetOf()) { it.sender },
                    references = heard.mapNotNullTo(mutableSetOf()) { it.reference },
                    directions = heard.mapNotNullTo(mutableSetOf()) { it.isMoneyOut },
                    cashId = cashId,
                ),
            )
        }
        val new = draft.toPayment(setOf(sender), setOfNotNull(read.reference), setOf(read.kind.isMoneyOut), cashId)
        return when (val match = match(new, recorded)) {
            Match.None -> dao.insert(draft)
            is Match.MaybeSame ->
                dao.insert(draft.copy(state = TransactionState.NEEDS_CHECK, duplicateOfId = match.id))
            is Match.Same -> match.id.also { id ->
                val known = sameAmount.first { it.id == id }
                if (known.type != draft.type) return@also
                val completed = known.copy(
                    accountId = known.accountId ?: draft.accountId,
                    merchant = known.merchant ?: draft.merchant,
                )
                if (completed != known) dao.update(completed)
            }
            is Match.OtherHalf -> match.id.also { id ->
                val known = sameAmount.first { it.id == id }
                val (from, to) = if (read.kind.isMoneyOut) draft to known else known to draft
                dao.update(
                    known.copy(
                        type = TransactionType.TRANSFER,
                        accountId = from.accountId,
                        otherAccountId = to.receivingAccountId(),
                        merchant = null,
                        time = minOf(known.time, draft.time),
                    ),
                )
            }
        }
    }

    private fun Transaction.receivingAccountId() = if (type == TransactionType.TRANSFER) otherAccountId else accountId

    private fun Transaction.toPayment(
        sources: Set<String>,
        references: Set<String>,
        directions: Set<Boolean>,
        cashId: Long?,
    ): Payment {
        val from = if (type == TransactionType.EXPENSE || type == TransactionType.TRANSFER) accountId else null
        val to = if (type == TransactionType.EXPENSE) null else receivingAccountId()
        return Payment(
            amountMinor = amountMinor,
            currency = currency,
            time = Instant.ofEpochMilli(time),
            sources = sources,
            references = references,
            moneyOut = side(from, reported = true in directions),
            moneyIn = side(to, reported = false in directions),
            canBeTransfer = !isCardPurchase && type != TransactionType.REFUND &&
                (otherAccountId == null || otherAccountId != cashId),
        )
    }

    private fun side(accountId: Long?, reported: Boolean) =
        if (accountId == null && !reported) null else Side(accountId, reported)

    private suspend fun draft(read: BankTransaction): Transaction {
        val account = read.accountLast4?.let { account(read, it) }
        val other = read.otherAccountLast4?.let { accountNamed(read.bank, it, read.accountCurrency) }
        val intoCard = read.kind == Kind.INCOME && account?.type == AccountType.CARD
        val kind = if (intoCard) Kind.TRANSFER_IN else read.kind
        return Transaction(
            accountId = if (kind == Kind.TRANSFER_IN) other?.id else account?.id,
            otherAccountId = when (kind) {
                Kind.TRANSFER_IN -> account?.id
                Kind.TRANSFER_OUT -> other?.id
                Kind.CASH_WITHDRAWAL -> cashAccount().id
                else -> null
            },
            amountMinor = read.amountMinor,
            currency = read.currency,
            type = when (kind) {
                Kind.EXPENSE -> TransactionType.EXPENSE
                Kind.INCOME -> TransactionType.INCOME
                Kind.REFUND -> TransactionType.REFUND
                Kind.TRANSFER_IN, Kind.TRANSFER_OUT, Kind.CASH_WITHDRAWAL -> TransactionType.TRANSFER
            },
            merchant = read.merchant,
            time = read.occurredAt.toEpochMilli(),
            state = TransactionState.UNREVIEWED,
            isCardPurchase = read.isCardPurchase,
        )
    }

    /** The account a message is about, with its type and reported balance brought up to date. */
    private suspend fun account(read: BankTransaction, last4: String): Account {
        val known = accountNamed(read.bank, last4, read.accountCurrency)
        val at = read.occurredAt.toEpochMilli()
        val hasNewerBalance = read.balanceMinor != null && at >= (known.reportedBalanceAt ?: Long.MIN_VALUE)
        val becomesCard = read.isCreditCard && known.type != AccountType.CARD
        val updated = known.copy(
            type = if (becomesCard) AccountType.CARD else known.type,
            reportedBalanceMinor = if (hasNewerBalance) read.balanceMinor else known.reportedBalanceMinor,
            reportedBalanceAt = if (hasNewerBalance) at else known.reportedBalanceAt,
        )
        if (updated != known) dao.update(updated)
        if (becomesCard) dao.incomeToCardPayments(updated.id)
        return updated
    }

    private suspend fun accountNamed(bank: String, last4: String, currency: String): Account =
        dao.account(bank, last4) ?: create(
            Account(name = bank, type = AccountType.BANK, currency = currency, bank = bank, last4 = last4),
        )

    private suspend fun cashAccount(): Account = dao.cashAccount() ?: create(
        Account(name = "Cash", type = AccountType.CASH, currency = "EGP", bank = null, last4 = null),
    )

    private suspend fun create(account: Account) = account.copy(id = dao.insert(account))

    private companion object {
        val NOTIFICATION_REPEAT: Duration = Duration.ofMinutes(10)
        val LOST_SENT_TIME: Duration = Duration.ofHours(24)
    }
}
