package dev.ahmedashraaff.daftar.data

import java.time.LocalDate
import java.time.ZoneId

/** Links payments to the bills they pay. Call it inside a database transaction. */
class BillBook(private val dao: LedgerDao) {

    suspend fun plans(): List<BillPlan> = dao.bills().withPayments(dao.billPayments())

    /**
     * The bill payment, written down without a message, that [new] tells about after all. A bank can take days, so
     * the rules for two reports of one payment would not find it. [byNameOnly] for words the user typed, where the
     * same amount on the same day proves nothing.
     */
    suspend fun writtenDown(new: Transaction, isHeard: Boolean, byNameOnly: Boolean = false): Transaction? {
        val fit = plans().fit(new, isHeard)?.takeIf { it.isSure && (it.isByName || !byNameOnly) } ?: return null
        val paid = fit.plan.on(fit.day)?.takeIf { it.isUnheard } ?: return null
        return dao.transaction(paid.payment.transactionId!!)
    }

    /** Settles the bill that payment [id] is surely for. Does nothing when there is none, or when it is settled already. */
    suspend fun link(id: Long, isHeard: Boolean) {
        val payment = dao.transaction(id)?.takeIf { it.isCounted } ?: return
        val plans = plans()
        if (plans.any { plan -> plan.paid.any { it.payment.transactionId == id } }) return
        val fit = plans.filter { !dao.isRefused(it.bill.id, id) }.fit(payment, isHeard)?.takeIf { it.isSure } ?: return
        if (fit.plan.on(fit.day)?.isSettled == true) return
        settle(fit.plan.bill, fit.day, payment)
    }

    /** Payment [payment] is the one of [bill] that was due on [day]. What it really cost is what the next one should. */
    suspend fun settle(bill: Bill, day: LocalDate, payment: Transaction, shop: String? = null) {
        dao.unlinkBill(payment.id)
        dao.save(BillPayment(bill.id, day.toEpochDay(), payment.id, bill.amountMinor))
        dao.update(
            bill.copy(
                amountMinor = payment.amountMinor, shop = shop ?: bill.shop, accountId = bill.accountId ?: payment.accountId,
                categoryId = bill.categoryId ?: payment.categoryId, askAgainOn = 0,
            ),
        )
    }

    /** Keeps the bill of [payment] in step after the user has changed it. */
    suspend fun follow(payment: Transaction) {
        val plan = plans().firstOrNull { plan -> plan.paid.any { it.payment.transactionId == payment.id } } ?: return
        when {
            payment.type != TransactionType.EXPENSE || payment.currency != plan.bill.currency -> dao.unlinkBill(payment.id)
            plan.history.firstOrNull()?.payment?.transactionId == payment.id -> dao.update(plan.bill.copy(amountMinor = payment.amountMinor))
        }
    }

    /** Writes down what was due by [today] on bills nobody else tells about. Returns the new transactions. */
    suspend fun writeDue(today: LocalDate, now: Long, complete: suspend (Transaction) -> Transaction): List<Long> =
        plans().filter { it.bill.onDay == OnDay.WRITE }.flatMap { plan ->
            // A day with a payment that did not happen after all is for the user to settle.
            plan.open().takeWhile { it <= today }.filter { plan.on(it) == null }.toList().map { day ->
                dao.insert(complete(plan.bill.payment(at = minOf(day.noon(), now), TransactionState.UNREVIEWED))).also {
                    dao.save(BillPayment(plan.bill.id, day.toEpochDay(), it, plan.bill.amountMinor))
                }
            }
        }
}

/** One payment of this bill, as if it had just been typed in. */
fun Bill.payment(at: Long, state: TransactionState) = Transaction(
    accountId = accountId, amountMinor = amountMinor, currency = currency, type = TransactionType.EXPENSE,
    merchant = name.ifEmpty { null }, categoryId = categoryId, time = at, state = state,
)

fun LocalDate.noon(zone: ZoneId = ZoneId.systemDefault()): Long = atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
