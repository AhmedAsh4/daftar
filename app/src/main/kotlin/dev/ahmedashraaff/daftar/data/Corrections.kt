package dev.ahmedashraaff.daftar.data

import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.capture.Booking
import dev.ahmedashraaff.daftar.capture.toldAt
import java.time.LocalDate
import java.io.Serializable

/** What the user can say about a transaction. */
data class Edit(
    val amountMinor: Long,
    val currency: String = "EGP",
    val type: TransactionType = TransactionType.EXPENSE,
    val accountId: Long?,
    val otherAccountId: Long? = null,
    val merchant: String? = null,
    val categoryId: Long? = null,
    val time: Long,
    /** For money back, what it repays. */
    val purchaseIds: Set<Long> = emptySet(),
) : Serializable

/** Takes back what was just done. */
typealias Undo = suspend () -> Unit

/** Everything the user does to the ledger by hand. */
class Corrections(private val database: DaftarDatabase) {

    private val dao = database.ledger()
    private val books = database.books()
    private val booking = Booking(dao)
    private val bills = BillBook(dao)

    /** Does [work] in one go. Whatever it did to a transfer goes for its fee too, and for a balance that lacked the payment. */
    private suspend fun <T> change(work: suspend () -> T): T = database.withTransaction {
        work().also {
            dao.feesFollow()
            dao.accountIds().forEach { booking.settle(it) }
        }
    }

    suspend fun confirm(ids: List<Long>) = database.withTransaction {
        ids.mapNotNull { dao.transaction(it) }
            .filter { it.state == TransactionState.UNREVIEWED }
            .forEach { dao.update(it.copy(state = TransactionState.CONFIRMED)) }
    }

    /**
     * Money from someone is income, or it pays the user back and lowers what was spent. Settles everything
     * from the same person that is still unchecked, and what they send later. Returns the settled transactions.
     */
    suspend fun settleReceived(id: Long, isPaidBack: Boolean): List<Long> = database.withTransaction {
        // It may have become half of a transfer since the question was shown.
        val asked = dao.transaction(id)?.takeIf { it.isUncheckedIncome } ?: return@withTransaction emptyList()
        val key = personKey(asked.merchant)
        val same = if (key.isEmpty()) listOf(asked)
            else dao.moneyIn().filter { it.isUncheckedIncome && personKey(it.merchant) == key }
        val type = if (isPaidBack) TransactionType.REFUND else TransactionType.INCOME
        same.forEach { dao.update(booking.completed(it.copy(type = type, state = TransactionState.CONFIRMED))) }
        same.map { it.id }
    }

    /** Money received as [ids] repays [purchaseIds] and nothing else, or no purchase but something in [categoryId]. */
    suspend fun repay(ids: List<Long>, purchaseIds: Set<Long>, categoryId: Long? = null) = database.withTransaction {
        ids.mapNotNull { dao.transaction(it) }
            // It may have become half of a transfer since the question was shown.
            .filter { it.isCounted && (it.type == TransactionType.INCOME || it.type == TransactionType.REFUND) }
            .forEach {
                val paidBack = it.copy(type = TransactionType.REFUND, state = TransactionState.CONFIRMED, categoryId = categoryId ?: it.categoryId)
                dao.update(booking.completed(paidBack))
                link(it.id, purchaseIds)
            }
    }

    private suspend fun link(refundId: Long, purchaseIds: Set<Long>) {
        dao.deleteRepayments(refundId)
        if (dao.transaction(refundId)?.type != TransactionType.REFUND) return
        purchaseIds.filter { dao.transaction(it)?.type == TransactionType.EXPENSE }.forEach { dao.insert(Repayment(refundId, it)) }
    }

    suspend fun add(edit: Edit): Long = database.withTransaction {
        dao.insert(typed(edit)).also {
            rememberCategory(edit)
            link(it, edit.purchaseIds)
            bills.link(it, isHeard = false)
        }
    }

    /** Adds what was entered together: all of it, or nothing. */
    suspend fun addAll(edits: List<Edit>): List<Long> = database.withTransaction { edits.map { add(it) } }

    /** Cash the user says they spent. Null when it is a bill that is written down already, and so counted. */
    suspend fun addCash(amountMinor: Long, words: String?, time: Long): Long? = database.withTransaction {
        val cash = cashAccount()
        val edit = Edit(amountMinor, accountId = cash.id, merchant = words, time = time)
        val known = bills.writtenDown(typed(edit), isHeard = false, byNameOnly = true)
            // The same words with another amount could be a second purchase, unless nobody has looked at the first yet.
            ?.takeIf { it.accountId == cash.id && (it.amountMinor == amountMinor || it.state == TransactionState.UNREVIEWED) }
            ?: return@withTransaction add(edit)
        val told = known.copy(amountMinor = amountMinor, state = TransactionState.CONFIRMED)
        dao.update(told)
        bills.follow(told)
        null
    }

    private suspend fun typed(edit: Edit) = booking.completed(
        Transaction(
            accountId = null, amountMinor = 0, currency = edit.currency, type = edit.type,
            merchant = null, time = edit.time, state = TransactionState.CONFIRMED,
        ).with(edit),
    )

    /** Cash is [leftMinor] now, not [expectedMinor]. Only cash the user says they spent becomes spending. */
    suspend fun setCash(expectedMinor: Long, leftMinor: Long, isSpent: Boolean) = database.withTransaction {
        val cash = cashAccount()
        val now = System.currentTimeMillis()
        val missing = expectedMinor - leftMinor
        when {
            missing > 0 && isSpent -> add(Edit(missing, accountId = cash.id, time = now))
            missing > 0 -> add(Edit(missing, type = TransactionType.CORRECTION, accountId = cash.id, time = now))
            missing < 0 -> add(Edit(-missing, type = TransactionType.CORRECTION, accountId = null, otherAccountId = cash.id, time = now))
        }
    }

    /** Removes what [add] saved a moment ago. */
    suspend fun undo(ids: List<Long>) = change {
        ids.mapNotNull { dao.transaction(it) }.forEach { dao.delete(it) }
    }

    /** Saves what the user entered as the truth. Returns the transaction's id, which changes when it joins another one. */
    suspend fun edit(id: Long, edit: Edit): Long = change {
        val old = dao.transaction(id) ?: return@change id
        val new = booking.completed(old.with(edit).copy(state = TransactionState.CONFIRMED, duplicateOfId = null))
            // A fee that the user makes something else of is a payment of its own.
            .let { if (it.type == TransactionType.EXPENSE) it else it.copy(feeOfId = null) }
        // The total again, so there is no fee beside it.
        dao.feeOf(id)?.takeIf { old.amountMinor + it.amountMinor == new.amountMinor }?.let { dao.delete(it) }
        dao.update(new)
        rememberCategory(edit)
        link(id, edit.purchaseIds)
        bills.follow(new)
        if (old.state != TransactionState.NEEDS_CHECK || old.duplicateOfId != null) return@change id.also { linkBill(it) }
        rememberAccount(id, edit)
        booking.rebook(id).also { linkBill(it) }
    }

    private suspend fun linkBill(id: Long) = bills.link(id, isHeard = dao.messagesOf(listOf(id)).isNotEmpty())

    /** Not spending after all, but a move between the user's accounts. Money that came in stays in its account. */
    suspend fun makeTransfer(id: Long, toAccountId: Long?) = change {
        val old = dao.transaction(id) ?: return@change
        val cameIn = toAccountId == null && (old.type == TransactionType.INCOME || old.type == TransactionType.REFUND)
        val new = old.copy(
            type = TransactionType.TRANSFER, categoryId = null,
            accountId = old.accountId.takeIf { !cameIn },
            otherAccountId = if (cameIn) old.accountId else toAccountId,
            egpRateMicros = old.egpRateMicros.takeIf { old.currency != "EGP" },
            state = TransactionState.CONFIRMED, duplicateOfId = null,
        ).let { booking.completed(it) }
        dao.update(new)
        bills.follow(new)
    }

    suspend fun makeWithdrawal(id: Long) = makeTransfer(id, cashAccount().id)

    suspend fun cashAccount(): Account = database.withTransaction { booking.cashAccount() }

    /** These did not happen. When that is a fee, its amount goes back to the transfer, because it did leave the account. */
    suspend fun dismiss(ids: List<Long>) = change {
        val (fees, payments) = ids.mapNotNull { dao.transaction(it) }.partition { it.feeOfId != null }
        fees.forEach { fee ->
            booking.joinFee(fee.feeOfId!!)
            dao.transaction(fee.feeOfId)?.let { bills.follow(it) }
        }
        payments.forEach { dao.update(it.copy(state = TransactionState.DISMISSED, duplicateOfId = null)) }
    }

    /** Takes back what was answered in Review a moment ago. Nothing asked about there repays a purchase yet. */
    suspend fun putBack(transactions: List<Transaction>) = change {
        transactions.forEach { old ->
            dao.deleteRepayments(old.id)
            dao.update(old.copy(duplicateOfId = old.duplicateOfId?.takeIf { dao.transaction(it) != null }))
        }
    }

    suspend fun restore(id: Long) = change {
        dao.transaction(id)?.let { dao.update(it.copy(state = TransactionState.CONFIRMED)) }
    }

    /** Answers "same as this payment?". */
    suspend fun settleDuplicate(id: Long, isSame: Boolean) = change {
        val transaction = dao.transaction(id) ?: return@change
        val original = transaction.duplicateOfId
        if (isSame && original != null) {
            booking.merge(keep = original, other = id)
        } else {
            dao.update(counted(transaction))
            linkBill(id)
        }
    }

    /** Joins two reports of one purchase, such as the same one in dollars and in pounds. */
    suspend fun merge(keep: Long, other: Long) = change { booking.merge(keep, other) }

    /** Gives every message of a wrongly merged transaction its own one again. */
    suspend fun split(id: Long) = change {
        val merged = dao.transaction(id) ?: return@change
        val messages = dao.messagesOf(listOf(id)).sortedBy { it.arrivedAt }
        if (messages.size < 2) return@change
        dao.feeOf(id)?.let { dao.delete(it) }
        messages.forEachIndexed { index, message ->
            val draft = booking.parsed(message.source, message.sender, message.text, message.toldAt)
                ?: booking.guessed(message.sender, message.text, message.toldAt)
            val alone = draft?.transaction ?: merged.copy(id = 0)
            val kept = alone.copy(
                state = TransactionState.CONFIRMED,
                categoryId = alone.categoryId ?: merged.categoryId.takeIf { alone.type == merged.type },
            )
            val ownId = if (index == 0) id.also { dao.update(kept.copy(id = it)) } else dao.insert(kept)
            dao.update(message.copy(transactionId = ownId))
            if (draft != null) booking.addFee(ownId, draft)
        }
    }

    /** A message nobody recognised was a payment. Returns a transaction for the user to complete. */
    suspend fun isPayment(messageId: Long): Long? = database.withTransaction {
        val message = dao.message(messageId) ?: return@withTransaction null
        message.transactionId?.let { return@withTransaction it }
        dao.delete(IgnoredSender(message.sender))
        val draft = booking.guessed(message.sender, message.text, message.toldAt)
        val id = dao.insert(
            draft?.transaction ?: Transaction(
                accountId = dao.linkedAccount(message.sender, "")?.id, amountMinor = 0, currency = "EGP",
                type = TransactionType.EXPENSE, merchant = null, time = message.toldAt.toEpochMilli(), state = TransactionState.NEEDS_CHECK,
            ),
        )
        dao.update(message.copy(transactionId = id, isMoneyOut = draft?.isMoneyOut ?: true, outcome = Outcome.RECORDED))
        id
    }

    /** Counts guesses the user accepts as they are, such as a whole sender found in the first import. */
    suspend fun accept(ids: List<Long>) = change {
        ids.forEach { id ->
            val guess = dao.transaction(id)?.takeIf { it.state == TransactionState.NEEDS_CHECK } ?: return@forEach
            dao.update(counted(guess))
            linkBill(if (guess.duplicateOfId == null) booking.rebook(id) else id)
        }
    }

    /** [guess] as a payment that did happen. Whether money received was income is a question of its own. */
    private suspend fun counted(guess: Transaction): Transaction {
        val known = booking.paidBack(guess)
        val state = if (known.type == TransactionType.INCOME) TransactionState.UNREVIEWED else TransactionState.CONFIRMED
        return known.copy(state = state, duplicateOfId = null)
    }

    suspend fun ignoreSender(sender: String) = database.withTransaction {
        dao.save(IgnoredSender(sender))
        dao.ignoreUnsure(sender)
    }

    suspend fun save(account: Account): Long = database.withTransaction {
        if (account.id == 0L) dao.insert(account) else { dao.update(account); account.id }
    }

    /** Balance from now on. A balance the bank reports later still wins. */
    suspend fun setBalance(accountId: Long, balanceMinor: Long) = database.withTransaction {
        val account = dao.account(accountId) ?: return@withTransaction
        dao.update(
            account.copy(
                openingBalanceMinor = balanceMinor, openingAt = System.currentTimeMillis(), reportedBalanceMinor = null, reportedBalanceAt = null,
            ),
        )
    }

    /** What the bank says is left of [limitMinor] tells what the card owes. Null forgets the limit, and the debt with it. */
    suspend fun setCreditLimit(cardId: Long, limitMinor: Long?) = database.withTransaction {
        val card = dao.account(cardId) ?: return@withTransaction
        if (card.creditLimitMinor == limitMinor) return@withTransaction
        dao.update(booking.owing(card.copy(creditLimitMinor = limitMinor)))
        booking.settle(cardId)
    }

    /** Everything about [fromId] now belongs to [toId], including messages still to come. */
    suspend fun mergeAccounts(fromId: Long, toId: Long) = change {
        val from = dao.account(fromId) ?: return@change
        val to = dao.account(toId)?.takeIf { it.id != fromId } ?: return@change
        dao.moveMoneyOut(fromId, toId)
        dao.moveMoneyIn(fromId, toId)
        dao.moveLinks(fromId, toId)
        dao.moveBills(fromId, toId)
        // Without a reported balance the user may have typed one in, which counts from then on.
        val newer = if ((from.reportedBalanceAt ?: 0) > (to.reportedBalanceAt ?: to.openingAt)) from else to
        val merged = to.copy(
            reportedBalanceMinor = newer.reportedBalanceMinor, reportedBalanceAt = newer.reportedBalanceAt,
            creditLimitMinor = to.creditLimitMinor ?: from.creditLimitMinor.takeIf { to.type == AccountType.CARD },
        )
        dao.update(if (merged.creditLimitMinor != null) booking.owing(merged) else merged)
        booking.settle(toId)
        dao.delete(from)
    }

    suspend fun setRate(currency: String, egpRateMicros: Long) = database.withTransaction {
        books.save(CurrencyRate(currency, egpRateMicros, System.currentTimeMillis()))
        books.fillMissingRates(currency, egpRateMicros)
    }

    suspend fun deleteCategory(id: Long) = database.withTransaction {
        books.deleteBudget(id)
        books.deleteCategory(id)
    }

    suspend fun save(bill: Bill): Long = database.withTransaction {
        if (bill.id == 0L) dao.insert(bill) else { dao.update(bill); bill.id }
    }

    /** Payments [ids], newest first, are the first ones of a new bill. Returns its id, or null when they pay one already. */
    suspend fun repeat(ids: List<Long>, every: Repeat): Long? = database.withTransaction {
        val payments = ids.mapNotNull { dao.transaction(it) }.filter { it.type == TransactionType.EXPENSE && it.amountMinor > 0 }
        val last = payments.firstOrNull() ?: return@withTransaction null
        val linked = dao.billPayments().mapNotNull { it.payment.transactionId }
        if (last.id in linked) return@withTransaction null
        val isHeard = dao.messagesOf(listOf(last.id)).isNotEmpty()
        val id = dao.insert(
            Bill(
                name = last.merchant.orEmpty(), amountMinor = last.amountMinor, currency = last.currency,
                accountId = last.accountId, categoryId = last.categoryId, every = every, firstDay = last.localDay().toEpochDay(),
                onDay = usualOnDay(last.accountId?.let { dao.account(it) }?.type),
                shop = last.merchant?.takeIf { isHeard }?.let(::merchantKey)?.ifEmpty { null },
            ),
        )
        payments.filter { it.id !in linked }.distinctBy { it.localDay() }
            .forEach { dao.save(BillPayment(id, it.localDay().toEpochDay(), it.id, it.amountMinor)) }
        id
    }

    /** Payments at the shop of [merchant] do not repeat, however regular they look. */
    suspend fun isOneOff(merchant: String): Undo {
        val shop = OneOffMerchant(merchantKey(merchant))
        dao.save(shop)
        return { dao.delete(shop) }
    }

    /** The next payment of a bill was made [at] this moment, or the one due on [day] on that day itself. */
    suspend fun payBill(id: Long, day: LocalDate? = null, at: Long = System.currentTimeMillis()): Undo = changeBill(id) { plan ->
        val due = day ?: plan.next ?: return@changeBill null
        if (plan.on(due)?.isSettled == true) return@changeBill null
        val time = if (day == null) at else minOf(day.noon(), at)
        val payment = booking.completed(plan.bill.payment(time, TransactionState.CONFIRMED))
        dao.insert(payment).also { bills.settle(plan.bill, due, payment.copy(id = it)) }
    }

    /** Leaves out the next payment. One of an installment still has to be paid, so it is added at the end. */
    suspend fun skipBill(id: Long): Undo = changeBill(id) { plan ->
        val day = plan.next ?: return@changeBill null
        dao.save(BillPayment(id, day.toEpochDay(), null, plan.bill.amountMinor))
        dao.update(plan.bill.copy(payments = plan.bill.payments?.plus(1), askAgainOn = 0))
        null
    }

    /** Removes a bill. Its payments stay, as they are what was really spent. */
    suspend fun removeBill(id: Long): Undo = changeBill(id) { plan -> dao.delete(plan.bill); null }

    /** The user has not paid a bill yet, and is asked again in a few days. */
    suspend fun notYet(id: Long, today: LocalDate = LocalDate.now()): Undo = changeBill(id) { plan ->
        dao.update(plan.bill.copy(askAgainOn = today.plusDays(DAYS_TO_WAIT).toEpochDay()))
        null
    }

    /** Answers "is this your bill?" about payment [paymentId] and what was due on [day]. */
    suspend fun settleBill(id: Long, day: LocalDate, paymentId: Long, isIt: Boolean): Undo {
        // Written down before, by hand or by Daftar. Both are the same payment, so only one may count.
        val written = database.withTransaction { bills.plans() }.firstOrNull { it.bill.id == id }?.on(day)?.takeIf { it.isUnheard }?.payment?.transactionId
        return changeBill(id, listOfNotNull(paymentId, written)) { plan ->
            if (!isIt) {
                dao.save(BillRefusal(id, paymentId))
                return@changeBill null
            }
            if (written != null && written != paymentId) booking.merge(keep = paymentId, other = written)
            val payment = dao.transaction(paymentId)?.copy(state = TransactionState.CONFIRMED) ?: return@changeBill null
            dao.update(payment)
            val isHeard = dao.messagesOf(listOf(paymentId)).isNotEmpty()
            bills.settle(plan.bill, day, payment, shop = payment.merchant?.takeIf { isHeard }?.let(::merchantKey)?.ifEmpty { null })
            null
        }
    }

    /** Writes down the payments due by now that nobody else will tell about. Returns the new transactions. */
    suspend fun writeDueBills(today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): List<Long> =
        database.withTransaction { bills.writeDue(today, now, booking::completed) }

    /** Does [work], which may return a transaction it added, and can put the bill and the [touched] payments back as they were. */
    private suspend fun changeBill(id: Long, touched: List<Long> = emptyList(), work: suspend (BillPlan) -> Long?): Undo = change {
        val before = bills.plans().firstOrNull { it.bill.id == id } ?: return@change {}
        val refusals = dao.refusals(id)
        val transactions = touched.mapNotNull { dao.transaction(it) }
        val messages = dao.messagesOf(touched)
        val repayments = dao.repaymentsLike(touched)
        val added = work(before)
        suspend {
            change {
                undo(listOfNotNull(added))
                dao.bill(id)?.let { dao.delete(it) }
                transactions.forEach { if (dao.transaction(it.id) == null) dao.insert(it) else dao.update(it) }
                messages.forEach { dao.update(it) }
                repayments.map { it.refundId }.distinct().forEach { dao.deleteRepayments(it) }
                repayments.filter { dao.transaction(it.refundId) != null && dao.transaction(it.purchaseId) != null }.forEach { dao.insert(it) }
                dao.insert(before.bill)
                before.paid.map { it.payment }.filter { it.transactionId == null || dao.transaction(it.transactionId) != null }.forEach { dao.save(it) }
                refusals.filter { dao.transaction(it.transactionId) != null }.forEach { dao.save(it) }
            }
        }
    }

    private fun Transaction.with(edit: Edit): Transaction {
        val isMove = edit.type == TransactionType.TRANSFER || edit.type == TransactionType.CORRECTION
        val otherAccountId = edit.otherAccountId.takeIf { isMove }
        val isSameAccounts = edit.accountId == accountId && otherAccountId == this.otherAccountId
        return copy(
            amountMinor = edit.amountMinor,
            currency = edit.currency,
            egpRateMicros = egpRateMicros.takeIf { edit.currency == currency && (currency != "EGP" || isSameAccounts) },
            type = edit.type,
            accountId = edit.accountId,
            otherAccountId = otherAccountId,
            merchant = edit.merchant?.trim()?.ifEmpty { null },
            categoryId = edit.categoryId.takeUnless { isMove || edit.type == TransactionType.INCOME },
            time = edit.time,
        )
    }

    /** The next purchase there gets the same category, and so do earlier ones that had none. */
    private suspend fun rememberCategory(edit: Edit) {
        val key = edit.merchant?.let(::merchantKey)?.ifEmpty { null } ?: return
        val categoryId = edit.categoryId ?: return
        if (edit.type != TransactionType.EXPENSE && edit.type != TransactionType.REFUND) return
        dao.save(MerchantCategory(key, categoryId))
        books.uncategorised().filter { merchantKey(it.merchant.orEmpty()) == key }
            .forEach { dao.update(it.copy(categoryId = categoryId)) }
    }

    /** The other payments at the shop of [id] that are still in [wrongId], the category the user has just taken it out of. */
    suspend fun leftIn(wrongId: Long, id: Long): List<Long> {
        val corrected = dao.transaction(id) ?: return emptyList()
        // As for money received, two people whose names the bank has partly hidden stay two.
        val key = personKey(corrected.merchant).ifEmpty { return emptyList() }
        if (corrected.categoryId == null || corrected.categoryId == wrongId) return emptyList()
        return books.namedIn(wrongId).filter { it.id != id && personKey(it.merchant) == key }.map { it.id }
    }

    /** Moves [ids] from the category [fromId] to [toId]. One that has been moved elsewhere since stays there. */
    suspend fun recategorise(ids: List<Long>, fromId: Long, toId: Long): Undo {
        database.withTransaction {
            ids.mapNotNull { dao.transaction(it) }.filter { it.categoryId == fromId }.forEach { dao.update(it.copy(categoryId = toId)) }
        }
        return { recategorise(ids, toId, fromId) }
    }

    /** Messages from this sender are about the account the user picked, from now on. */
    private suspend fun rememberAccount(id: Long, edit: Edit) {
        val isMoneyOut = edit.type == TransactionType.EXPENSE || (edit.type == TransactionType.TRANSFER && edit.accountId != null)
        val messages = dao.messagesOf(listOf(id))
        messages.forEach { dao.update(it.copy(isMoneyOut = isMoneyOut)) }
        val accountId = edit.accountId ?: return
        messages.forEach { dao.save(AccountLink(it.sender, "", accountId)) }
    }
}
