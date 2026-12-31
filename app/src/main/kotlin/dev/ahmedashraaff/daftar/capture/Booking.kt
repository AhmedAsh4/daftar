package dev.ahmedashraaff.daftar.capture

import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountLink
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.BillBook
import dev.ahmedashraaff.daftar.data.INSTAPAY_FEE
import dev.ahmedashraaff.daftar.data.LedgerDao
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.answerAbout
import dev.ahmedashraaff.daftar.data.merchantKey
import dev.ahmedashraaff.daftar.data.starterCategoryId
import dev.ahmedashraaff.daftar.parsers.BankTransaction
import dev.ahmedashraaff.daftar.parsers.Kind
import dev.ahmedashraaff.daftar.parsers.readBankMessage
import dev.ahmedashraaff.daftar.parsers.transactionTime
import java.time.Duration
import java.time.Instant

/** A transaction as one message tells it. [isMoneyOut] is the side that message reported. [feeMinor] went to InstaPay, on top of the amount. */
data class Draft(val transaction: Transaction, val reference: String?, val isMoneyOut: Boolean, val feeMinor: Long = 0)

/** Turns messages into transactions and decides which are about the same payment. Call it inside a database transaction. */
class Booking(private val dao: LedgerDao) {

    private val bills = BillBook(dao)

    /** What a bank parser reads, or null. Brings the account's type and balance up to date. */
    suspend fun parsed(source: Source, sender: String, text: String, arrivedAt: Instant): Draft? {
        // The parsers know the wording of SMS, not of the app notifications older versions kept.
        if (source != Source.SMS) return null
        val read = readBankMessage(text, sender, arrivedAt) ?: return null
        return Draft(completed(draft(read, sender)), read.reference, read.kind.isMoneyOut, read.instaPayFeeMinor ?: 0)
    }

    /** What plain rules make of any other message, or null when it names no amount. Never counted until checked. */
    suspend fun guessed(sender: String, text: String, arrivedAt: Instant): Draft? {
        val guess = guess(text) ?: return null
        val time = transactionTime(text, arrivedAt).toEpochMilli()
        val transaction = Transaction(
            accountId = dao.linkedAccount(sender, "")?.id,
            otherAccountId = if (guess.kind == GuessedKind.CASH_WITHDRAWAL) cashAccount(time).id else null,
            amountMinor = guess.amountMinor,
            currency = guess.currency,
            type = when (guess.kind) {
                GuessedKind.MONEY_OUT -> TransactionType.EXPENSE
                GuessedKind.MONEY_IN -> TransactionType.INCOME
                GuessedKind.REFUND -> TransactionType.REFUND
                GuessedKind.CASH_WITHDRAWAL -> TransactionType.TRANSFER
            },
            merchant = null,
            time = time,
            state = TransactionState.NEEDS_CHECK,
        )
        val isMoneyOut = guess.kind == GuessedKind.MONEY_OUT || guess.kind == GuessedKind.CASH_WITHDRAWAL
        return Draft(completed(transaction), null, isMoneyOut)
    }

    /** Saves [draft], or folds it into the transaction it belongs to. Returns that transaction's id. */
    suspend fun book(draft: Draft, sender: String): Long {
        val id = place(draft, sender)
        addFee(id, draft)
        dao.feesFollow()
        return id
    }

    /** Makes the fee of [draft] a record of its own beside payment [id], which the draft was saved as. */
    suspend fun addFee(id: Long, draft: Draft) {
        val payment = dao.transaction(id) ?: return
        val sentMinor = draft.transaction.amountMinor
        if (draft.feeMinor == 0L || dao.feeOf(id) != null) return
        if (payment.amountMinor == sentMinor + draft.feeMinor) {
            // The other bank says that all of it arrived, so nothing was a fee.
            if (dao.messagesOf(listOf(id)).any { it.isMoneyOut == false }) return
            // The user, or another message, only had the total.
            dao.update(payment.copy(amountMinor = sentMinor))
        } else if (payment.amountMinor != sentMinor) {
            return
        }
        val fee = Transaction(
            accountId = payment.accountId, amountMinor = draft.feeMinor, currency = payment.currency, type = TransactionType.EXPENSE,
            merchant = INSTAPAY_FEE, time = payment.time, state = TransactionState.CONFIRMED, feeOfId = id,
        )
        dao.insert(completed(fee))
    }

    /** What was taken for the fee of payment [id] was part of it after all. */
    suspend fun joinFee(id: Long) {
        val fee = dao.feeOf(id) ?: return
        dao.transaction(id)?.let { dao.update(it.copy(amountMinor = it.amountMinor + fee.amountMinor)) }
        dao.delete(fee)
    }

    private suspend fun place(draft: Draft, sender: String): Long {
        val new = draft.transaction
        bills.writtenDown(new, isHeard = true)?.let { old ->
            // The bank knows better what was paid and when. The user knows better what it was for.
            if (!new.isGuess) {
                val told = old.copy(
                    accountId = new.accountId ?: old.accountId, amountMinor = new.amountMinor, egpRateMicros = new.egpRateMicros,
                    categoryId = old.categoryId ?: new.categoryId, time = new.time, isCardPurchase = new.isCardPurchase,
                )
                dao.update(told)
                bills.follow(told)
            }
            return old.id
        }
        val known = sameAmount(new, draft.feeMinor)
        val payment = payment(new, draft.feeMinor, setOf(sender), setOfNotNull(draft.reference), setOf(draft.isMoneyOut))
        // Only after matching, because money paid back is never half of a transfer.
        val saved = paidBack(new)
        when (val match = match(payment, known.map { it.second })) {
            Match.None -> return dao.insert(saved)
            is Match.MaybeSame -> {
                val old = known.transaction(match.id)
                if (old.isGuess && !new.isGuess) {
                    // The message a parser understood is the one to count.
                    return dao.insert(saved).also { dao.update(old.copy(duplicateOfId = it)) }
                }
                return dao.insert(saved.copy(state = TransactionState.NEEDS_CHECK, duplicateOfId = match.id))
            }
            is Match.Same -> {
                dao.update(completedFrom(known.transaction(match.id), saved))
                return match.id
            }
            is Match.OtherHalf -> {
                val old = known.transaction(match.id)
                // A wrong guess would hide real spending here. The pairing is tried again once the user has checked it.
                if (old.isGuess || new.isGuess) return dao.insert(new)
                val moved = paired(old, new, newIsMoneyOut = draft.isMoneyOut)
                dao.update(moved)
                bills.follow(moved)
                if (new.amountMinor != old.amountMinor) joinFee(old.id)
                return match.id
            }
        }
    }

    /** Runs the same rules for a saved transaction the user has just checked. Returns the id it ended up under. */
    suspend fun rebook(id: Long): Long {
        val checked = dao.transaction(id) ?: return id
        val feeMinor = dao.feeOf(id)?.amountMinor ?: 0
        val payment = payment(checked, feeMinor, dao.messagesOf(listOf(id)))
        val known = sameAmount(checked, feeMinor).filter { (old) -> old.id != id && !old.isGuess }
        when (val match = match(payment, known.map { it.second })) {
            Match.None -> return id
            is Match.MaybeSame -> {
                dao.update(checked.copy(state = TransactionState.NEEDS_CHECK, duplicateOfId = match.id))
                return id
            }
            is Match.Same -> {
                merge(keep = match.id, other = id)
                // The user has just checked this one, so their answers win over what was read.
                dao.transaction(match.id)?.let {
                    dao.update(
                        it.copy(
                            accountId = checked.accountId ?: it.accountId,
                            merchant = checked.merchant ?: it.merchant,
                            categoryId = checked.categoryId ?: it.categoryId,
                            state = TransactionState.CONFIRMED,
                        ),
                    )
                }
                return match.id
            }
            is Match.OtherHalf -> {
                val old = known.transaction(match.id)
                merge(keep = match.id, other = id)
                val moved = paired(old, checked, newIsMoneyOut = payment.moneyOut?.reported == true)
                dao.update(moved)
                bills.follow(moved)
                if (checked.amountMinor != old.amountMinor) joinFee(old.id)
                return match.id
            }
        }
    }

    /** Makes [other]'s messages evidence for [keep] and drops [other]. Returns [keep]. */
    suspend fun merge(keep: Long, other: Long): Long {
        if (keep == other) return keep
        val kept = dao.transaction(keep) ?: return other
        val gone = dao.transaction(other) ?: return keep
        // A fee and its transfer become one payment again, whichever the user started from.
        if (gone.feeOfId == keep) return keep.also { joinFee(it) }
        if (kept.feeOfId == other) return other.also { joinFee(it) }
        dao.update(completedFrom(kept, gone).copy(duplicateOfId = kept.duplicateOfId.takeIf { it != other }, feeOfId = null))
        moveFee(gone, keep)
        dao.moveMessages(other, keep)
        dao.moveDuplicates(other, keep)
        dao.moveRefund(other, keep)
        dao.movePurchase(other, keep)
        dao.moveBillPayment(other, keep)
        dao.delete(gone)
        return keep
    }

    /** Only the fee of the same payment goes along. */
    private suspend fun moveFee(from: Transaction, keep: Long) {
        val fee = dao.feeOf(from.id) ?: return
        val kept = dao.transaction(keep) ?: return
        if (dao.feeOf(keep) != null || kept.currency != from.currency) return
        if (kept.amountMinor != from.amountMinor && kept.amountMinor != from.amountMinor + fee.amountMinor) return
        dao.update(kept.copy(amountMinor = from.amountMinor))
        dao.update(fee.copy(feeOfId = keep))
    }

    /** Cash is tracked from now on, or from the [first] withdrawal if that just happened. Older ones were spent long ago. */
    suspend fun cashAccount(first: Long? = null): Account {
        val now = System.currentTimeMillis()
        val justNow = first?.takeIf { it in now - JUST_HAPPENED.toMillis()..now }
        val known = dao.cashAccount() ?: return create(Account(name = "", type = AccountType.CASH, currency = "EGP", openingAt = justNow ?: now))
        // The message of the withdrawal it started with can come before that of an earlier one.
        if (justNow == null || justNow >= known.openingAt || !dao.isMovedInto(known.id, known.openingAt)) return known
        return known.copy(openingAt = justNow).also { dao.update(it) }
    }

    /** Fills in the category and exchange rate known at this moment. */
    suspend fun completed(transaction: Transaction): Transaction = transaction.copy(
        categoryId = transaction.categoryId ?: categoryFor(transaction),
        egpRateMicros = transaction.egpRateMicros ?: rateFor(transaction),
    )

    /** What [Transaction.egpRateMicros] is now. */
    private suspend fun rateFor(transaction: Transaction): Long? =
        if (transaction.currency == "EGP") dao.rateOfAccount(transaction.accountId, transaction.otherAccountId) else dao.rate(transaction.currency)

    /** [new] as the user has said to count money from this person. */
    suspend fun paidBack(new: Transaction): Transaction {
        if (new.type != TransactionType.INCOME || dao.moneyIn().answerAbout(new.merchant) != TransactionType.REFUND) return new
        return completed(new.copy(type = TransactionType.REFUND))
    }

    private suspend fun categoryFor(transaction: Transaction): Long? {
        val merchant = transaction.merchant ?: return null
        if (transaction.type != TransactionType.EXPENSE && transaction.type != TransactionType.REFUND) return null
        return dao.categoryOf(merchantKey(merchant)) ?: starterCategoryId(merchant)?.takeIf { dao.categoryExists(it) }
    }

    /** Transactions of the same amount or total, each with what the matching rules need to know about it. */
    private suspend fun sameAmount(new: Transaction, feeMinor: Long): List<Pair<Transaction, Recorded>> {
        val transactions = dao.transactionsOf(new.amountMinor, new.amountMinor + feeMinor, new.currency)
        val messages = dao.messagesOf(transactions.map { it.id }).groupBy { it.transactionId }
        return transactions.map { it to Recorded(it.id, payment(it, dao.feeOf(it.id)?.amountMinor ?: 0, messages[it.id].orEmpty())) }
    }

    private fun List<Pair<Transaction, Recorded>>.transaction(id: Long) = first { it.first.id == id }.first

    private val Transaction.isGuess get() = state == TransactionState.NEEDS_CHECK

    /** [old] with its gaps filled from [new]. What a parser read replaces a guess. */
    private fun completedFrom(old: Transaction, new: Transaction): Transaction = when {
        old.isGuess && !new.isGuess -> new.copy(
            id = old.id,
            accountId = new.accountId ?: old.accountId,
            otherAccountId = new.otherAccountId ?: old.otherAccountId,
            merchant = new.merchant ?: old.merchant,
            categoryId = new.categoryId ?: old.categoryId,
        )
        old.type != new.type -> old
        else -> old.copy(
            accountId = old.accountId ?: new.accountId,
            egpRateMicros = old.egpRateMicros ?: new.egpRateMicros,
            merchant = old.merchant ?: new.merchant,
            categoryId = old.categoryId ?: new.categoryId,
        )
    }

    private fun paired(old: Transaction, new: Transaction, newIsMoneyOut: Boolean): Transaction {
        val (from, to) = if (newIsMoneyOut) new to old else old to new
        return old.copy(
            type = TransactionType.TRANSFER,
            accountId = from.accountId,
            otherAccountId = to.receivingAccountId(),
            egpRateMicros = from.egpRateMicros ?: to.egpRateMicros,
            merchant = null,
            categoryId = null,
            time = minOf(old.time, new.time),
            state = TransactionState.UNREVIEWED,
        )
    }

    private fun Transaction.receivingAccountId() = if (type == TransactionType.TRANSFER) otherAccountId else accountId

    private suspend fun payment(transaction: Transaction, feeMinor: Long, heard: List<Message>) = payment(
        transaction, feeMinor,
        sources = heard.mapTo(mutableSetOf()) { it.sender },
        references = heard.mapNotNullTo(mutableSetOf()) { it.reference },
        directions = heard.mapNotNullTo(mutableSetOf()) { it.isMoneyOut },
    )

    private suspend fun payment(
        transaction: Transaction,
        feeMinor: Long,
        sources: Set<String>,
        references: Set<String>,
        directions: Set<Boolean>,
    ): Payment = with(transaction) {
        // What the user typed in reports its own sides. It may be the payment a message tells about a moment later.
        val isByHand = sources.isEmpty()
        val from = if (type == TransactionType.EXPENSE || type == TransactionType.TRANSFER) accountId else null
        val to = if (type == TransactionType.EXPENSE) null else receivingAccountId()
        Payment(
            amountMinor = amountMinor,
            currency = currency,
            time = Instant.ofEpochMilli(time),
            sources = sources,
            references = references,
            moneyOut = side(from, reported = true in directions || (isByHand && from != null)),
            moneyIn = side(to, reported = false in directions || (isByHand && to != null)),
            canBeTransfer = !isByHand && !isCardPurchase && type != TransactionType.REFUND && type != TransactionType.CORRECTION &&
                (otherAccountId == null || otherAccountId != dao.cashAccount()?.id),
            feeMinor = feeMinor,
        )
    }

    private fun side(accountId: Long?, reported: Boolean) =
        if (accountId == null && !reported) null else Side(accountId, reported)

    private suspend fun draft(read: BankTransaction, sender: String): Transaction {
        val account = read.accountLast4?.let { account(read, it) } ?: dao.linkedAccount(sender, "")
        val other = read.otherAccountLast4?.let { accountNamed(read.bank, it, read.accountCurrency) }
        val intoCard = read.kind == Kind.INCOME && account?.type == AccountType.CARD
        val kind = if (intoCard) Kind.TRANSFER_IN else read.kind
        return Transaction(
            accountId = if (kind == Kind.TRANSFER_IN) other?.id else account?.id,
            otherAccountId = when (kind) {
                Kind.TRANSFER_IN -> account?.id
                Kind.TRANSFER_OUT -> other?.id
                Kind.CASH_WITHDRAWAL -> cashAccount(read.occurredAt.toEpochMilli()).id
                else -> null
            },
            amountMinor = read.amountMinor - (read.instaPayFeeMinor ?: 0),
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
        val balance = read.balanceOn(known)
        // Without a reported balance the user may have typed one in. Messages tell no more than the minute.
        val hasNewerBalance = balance != null && at >= (known.reportedBalanceAt ?: (known.openingAt / MINUTE * MINUTE))
        val becomesCard = read.isCreditCard && known.type != AccountType.CARD
        val updated = known.copy(
            type = if (becomesCard) AccountType.CARD else known.type,
            reportedBalanceMinor = if (hasNewerBalance) balance else known.reportedBalanceMinor,
            reportedBalanceAt = if (hasNewerBalance) at else known.reportedBalanceAt,
        )
        if (updated != known) dao.update(updated)
        if (becomesCard) dao.incomeToCardPayments(updated.id)
        return updated
    }

    /** What [account] held after this payment. A credit card owes what its bank says is no longer left of the limit. */
    private fun BankTransaction.balanceOn(account: Account): Long? =
        account.creditLimitMinor?.let { limit -> availableCreditMinor?.minus(limit) } ?: balanceMinor

    /**
     * Adds to a reported balance the payments that its message was sent before, though the clock says otherwise.
     * Goes by the messages alone, so doing it again changes nothing.
     */
    suspend fun settle(accountId: Long) {
        val account = dao.account(accountId) ?: return
        if (account.reportedBalanceAt == null) return
        val told = mutableListOf<Reported>()
        val earliest = mutableMapOf<Long?, Long>()
        // The first few nearly always do, and reading hundreds takes long.
        var messages = dao.smsAbout(accountId, MESSAGES_LOOKED_AT)
        for (index in 0 until MOST_MESSAGES) {
            if (index == MESSAGES_LOOKED_AT) messages = dao.smsAbout(accountId, MOST_MESSAGES)
            val message = messages.getOrNull(index) ?: break
            val last = told.firstOrNull()
            // So long after the last report nothing new is at about its time.
            if (last == null && index >= MESSAGES_LOOKED_AT) return
            // Another one is always needed to compare with, and so is one from surely before the last.
            if (last != null && told.size > 1 && told.last().at < last.earliest && (index >= MESSAGES_LOOKED_AT || told.size >= REPORTS_LOOKED_AT)) break
            val read = readBankMessage(message.text, message.sender, message.toldAt) ?: continue
            earliest[message.transactionId] = read.earliestAt.toEpochMilli()
            reportedBy(read, message, account)?.let { told += it }
        }
        // Otherwise the balance is not from these messages.
        if (told.firstOrNull()?.at != account.reportedBalanceAt) return
        val movements = dao.movements(accountId, after = told.last().at).map { it.copy(earliest = minOf(earliest[it.transactionId] ?: it.at, it.at)) }
        val balance = settled(told.reversed(), movements)
        if (balance != account.reportedBalanceMinor) dao.update(account.copy(reportedBalanceMinor = balance))
    }

    private suspend fun reportedBy(read: BankTransaction, message: Message, account: Account): Reported? {
        val balance = read.balanceOn(account) ?: return null
        if (dao.linkedAccount(read.bank, read.accountLast4 ?: return null)?.id != account.id) return null
        val change = if (read.kind.isMoneyOut) -read.amountMinor else read.amountMinor
        val at = read.occurredAt.toEpochMilli()
        val reported = Reported(balance, at, message.transactionId, change.takeIf { read.currency == account.currency })
        return reported.copy(earliest = minOf(reported.earliest, read.earliestAt.toEpochMilli()))
    }

    /** [card] owing what its newest message says, now that its limit is another one. Without a limit nobody can tell. */
    suspend fun owing(card: Account): Account {
        if (card.creditLimitMinor == null) return card.copy(reportedBalanceMinor = null, reportedBalanceAt = null)
        val told = dao.smsAbout(card.id).firstNotNullOfOrNull { message ->
            readBankMessage(message.text, message.sender, message.toldAt)
                ?.takeIf { it.availableCreditMinor != null && dao.linkedAccount(it.bank, it.accountLast4.orEmpty())?.id == card.id }
        } ?: return card
        val at = told.occurredAt.toEpochMilli()
        // The user has said since then what it holds.
        if (card.reportedBalanceAt == null && at < card.openingAt) return card
        return card.copy(reportedBalanceMinor = told.balanceOn(card), reportedBalanceAt = at)
    }

    private suspend fun accountNamed(bank: String, last4: String, currency: String): Account =
        dao.linkedAccount(bank, last4) ?: create(
            Account(name = bank, type = AccountType.BANK, currency = currency, last4 = last4.ifEmpty { null }),
        ).also { dao.save(AccountLink(bank, last4, it.id)) }

    private suspend fun create(account: Account) = account.copy(id = dao.insert(account))
}

/** Enough for a few purchases in a row that were each paid back at once. */
private const val REPORTS_LOOKED_AT = 5
private const val MESSAGES_LOOKED_AT = 50

/** Reading more than this at each new message takes too long. */
private const val MOST_MESSAGES = 500

private const val MINUTE = 60_000L

/**
 * What the dates in a message are read against. That is when it arrived, unless it was sent days before or after: then
 * the phone was off for long, or its clock was wrong. A sent time further off than a month is a mistake itself.
 */
val Message.toldAt: Instant
    get() {
        val arrived = Instant.ofEpochMilli(arrivedAt)
        val sent = sentAt?.let(Instant::ofEpochMilli) ?: return arrived
        return if (Duration.between(sent, arrived).abs() in Duration.ofDays(1)..Duration.ofDays(30)) sent else arrived
    }

/** How long ago a withdrawal can be and still be the cash now in hand. */
private val JUST_HAPPENED: Duration = Duration.ofDays(1)
