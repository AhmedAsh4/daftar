package dev.ahmedashraaff.daftar.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// A bill is only a plan and never counts as spending. The payment that comes for it does, and is linked to the
// day it was due, so there is always one transaction for each payment and no total depends on the link.

/** How often a bill comes back. */
enum class Repeat(val months: Int) { WEEK(0), MONTH(1), QUARTER(3), YEAR(12) }

/** What happens when a payment is due: Daftar records it, waits for the bank to report it, or asks. */
enum class OnDay { WRITE, WAIT, ASK }

/** Cash sends no message, so there is nothing to wait for. */
fun usualOnDay(account: AccountType?): OnDay = if (account == AccountType.CASH) OnDay.WRITE else OnDay.WAIT

/** Something paid again and again, such as rent, or an installment, which has an end. Days are days since 1970. */
@Entity(
    tableName = "bills",
    foreignKeys = [
        ForeignKey(Account::class, ["id"], ["accountId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(Category::class, ["id"], ["categoryId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("accountId"), Index("categoryId")],
)
data class Bill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** May be empty, when it was made from a payment without a name. */
    val name: String,
    /** What the next payment should be: the same as the last one. */
    val amountMinor: Long,
    val currency: String = "EGP",
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val every: Repeat = Repeat.MONTH,
    /** The payment the others are counted from, so that a bill from the 31st finds its day again after February. */
    val firstDay: Long,
    /** How many payments there are from [firstDay] on. Null when it never ends. */
    val payments: Int? = null,
    /** Payments due before this day are taken as settled, whatever Daftar knows about them. */
    val settledUntil: Long = firstDay,
    val onDay: OnDay = OnDay.WAIT,
    val isReminded: Boolean = false,
    /** What the bank calls it, by [merchantKey], once the user has said so. */
    val shop: String? = null,
    /** The user has not paid yet and is not asked again before this day. */
    val askAgainOn: Long = 0,
    /** The day a notification last spoke of it. */
    val toldAbout: Long = 0,
) {
    fun day(payment: Int): LocalDate = LocalDate.ofEpochDay(firstDay).let {
        if (every == Repeat.WEEK) it.plusWeeks(payment.toLong()) else it.plusMonths(payment.toLong() * every.months)
    }
}

/** How the payment of [billId] that was due on [day] was settled: by a transaction, or by skipping it when that is null. */
@Entity(
    tableName = "bill_payments",
    primaryKeys = ["billId", "day"],
    foreignKeys = [
        ForeignKey(Bill::class, ["id"], ["billId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Transaction::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("transactionId", unique = true)],
)
data class BillPayment(val billId: Long, val day: Long, val transactionId: Long?, val expectedMinor: Long)

/** The user said that this transaction does not pay that bill. */
@Entity(
    tableName = "bill_refusals",
    primaryKeys = ["billId", "transactionId"],
    foreignKeys = [
        ForeignKey(Bill::class, ["id"], ["billId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Transaction::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("transactionId")],
)
data class BillRefusal(val billId: Long, val transactionId: Long)

/** The user said that payments here do not repeat, so they are never asked again. By [merchantKey]. */
@Entity(tableName = "one_off_merchants")
data class OneOffMerchant(@PrimaryKey val merchant: String)

/** A [BillPayment] with what is known about its transaction. */
data class PaidBill(
    @Embedded val payment: BillPayment,
    val amountMinor: Long?,
    val time: Long?,
    val state: TransactionState?,
    /** Whether any message told about it. Without one, it was written down by hand or by Daftar. */
    val isHeard: Boolean,
) {
    val isSkipped get() = payment.transactionId == null

    /** A payment that did not happen after all leaves its day to be paid. */
    val isSettled get() = isSkipped || state != TransactionState.DISMISSED

    /** A bank may still report this one. */
    val isUnheard get() = !isSkipped && isSettled && !isHeard
}

/** A bill with every payment it has had, and so with what is still to come. */
data class BillPlan(val bill: Bill, val paid: List<PaidBill>) {
    private val byDay = paid.associateBy { it.payment.day }

    /** Every payment not settled yet, oldest first. Without an end for the bill, there is no end to these either. */
    fun open(): Sequence<LocalDate> =
        (if (bill.payments == null) generateSequence(0) { it + 1 } else (0 until bill.payments).asSequence())
            .map(bill::day).filter { it.toEpochDay() >= bill.settledUntil && byDay[it.toEpochDay()]?.isSettled != true }

    val next: LocalDate? = open().firstOrNull()

    /** How many payments are left, or null when there is no end to them. */
    val left: Int? get() = if (bill.payments == null) null else open().count()

    fun on(day: LocalDate): PaidBill? = byDay[day.toEpochDay()]

    /** What was really paid, newest first. */
    val history: List<PaidBill> = paid.filter { !it.isSkipped && it.isSettled }.sortedByDescending { it.payment.day }

    /** Whether the amount goes up and down, as with electricity. One that has only gone up once does not. */
    val isVarying: Boolean = history.take(VARYING_AMONG).mapNotNull { it.amountMinor }.zipWithNext().count { (a, b) -> a != b } >= 2

    /** Days a payment can be for: those still open, and those settled without a message, which may be the same payment. */
    fun payable(until: LocalDate): List<LocalDate> =
        (open().takeWhile { it <= until } + paid.asSequence().filter { it.isUnheard }.map { LocalDate.ofEpochDay(it.payment.day) }.filter { it <= until }).toList()

    private companion object {
        const val VARYING_AMONG = 4
    }
}

/** That a payment looks like one of a bill's, and which. */
data class Fit(val plan: BillPlan, val day: LocalDate, val isSure: Boolean, val isByName: Boolean)

/**
 * Whether [payment] is one of this bill's, or null when it is not. Sure by the bill's name and about its amount, or by
 * its account and exact amount near the day. Only near the day is anything less worth a question. [isHeard] when a
 * message told about the payment: a name the user typed says what it is, but a bank's may be one nobody knows.
 */
fun BillPlan.fit(payment: Transaction, isHeard: Boolean): Fit? {
    if (payment.type != TransactionType.EXPENSE || payment.currency != bill.currency) return null
    val paidOn = payment.localDay()
    val isWeekly = bill.every == Repeat.WEEK
    fun away(day: LocalDate) = ChronoUnit.DAYS.between(day, paidOn)
    val latest = if (isWeekly) 4 else 25
    val day = payable(until = paidOn.plusDays(if (isWeekly) 2 else 7))
        .filter { away(it) <= latest && on(it)?.payment?.transactionId != payment.id }
        .minByOrNull { abs(away(it)) } ?: return null
    val isNear = away(day) <= if (isWeekly) 2 else 7

    val amount = payment.amountMinor
    val isExact = amount == bill.amountMinor
    val isAbout = amount <= bill.amountMinor * 2 && amount * 2 >= bill.amountMinor
    val isByName = bill.isNamed(payment.merchant)
    val isAccount = payment.accountId != null && payment.accountId == bill.accountId
    val isOtherName = payment.merchant != null && !isByName && (!isHeard || bill.shop != null)
    val isOtherKind = payment.categoryId != null && bill.categoryId != null && payment.categoryId != bill.categoryId

    if (isByName && isAbout) return Fit(this, day, isSure = true, isByName = true)
    if (!isNear) return null
    if (isExact && isAccount && !isOtherName && !isOtherKind) return Fit(this, day, isSure = true, isByName = false)
    // Another amount from somewhere nobody knows. A shop with a category of its own is known, and is not this bill.
    val isLikely = isAccount && bill.shop == null && (payment.categoryId == null || payment.categoryId == bill.categoryId) &&
        abs(amount - bill.amountMinor) * 4 <= bill.amountMinor
    // What was written down without a message may be this very payment, which must not count twice.
    val isMaybeTwice = isExact && isAccount && on(day)?.isUnheard == true
    // Only the bank's name for a shop can be one that nobody knows. Any other name says that this is something else.
    if (isByName || isMaybeTwice || ((isExact || isLikely) && !isOtherName)) return Fit(this, day, isSure = false, isByName = isByName)
    return null
}

/** The best of the bills [payment] could be for, sure ones first. */
fun List<BillPlan>.fit(payment: Transaction, isHeard: Boolean): Fit? = mapNotNull { it.fit(payment, isHeard) }.minWithOrNull(
    compareBy({ !it.isSure }, { !it.isByName }, { abs(it.plan.bill.amountMinor - payment.amountMinor) }, { it.day }),
)

/** Whether [merchant] is this bill's name or what the bank calls it, also as part of a longer name. */
private fun Bill.isNamed(merchant: String?): Boolean {
    val key = merchantKey(merchant ?: return false)
    if (key.length < SHORTEST_NAME) return key.isNotEmpty() && key == merchantKey(name)
    return listOfNotNull(shop, merchantKey(name)).any { it == key || (it.length >= SHORTEST_NAME && (" $it " in " $key " || " $key " in " $it ")) }
}

private const val SHORTEST_NAME = 3

/** Something only the user can say about their bills. */
sealed interface BillQuestion {
    /** [transaction] looks like the payment of [plan] due on [day], but not surely. */
    data class IsThisIt(val plan: BillPlan, val day: LocalDate, val transaction: Transaction) : BillQuestion

    /** Nothing has told about the payment due on [day]. */
    data class IsItPaid(val plan: BillPlan, val day: LocalDate) : BillQuestion

    /** The last three [payments] at one shop came a month apart, newest first. */
    data class DoesItRepeat(val payments: List<Transaction>) : BillQuestion
}

/** A payment and whether any message told about it. */
data class Spent(@Embedded val transaction: Transaction, val isHeard: Boolean)

/** All [BillQuestion]s of [today]. [spent] are the payments of the last months, also those not checked yet. */
fun billQuestions(
    plans: List<BillPlan>, spent: List<Spent>, refusals: Set<BillRefusal>, oneOffs: Set<String>, today: LocalDate = LocalDate.now(),
): List<BillQuestion> {
    val linked = plans.flatMap { plan -> plan.paid.mapNotNull { it.payment.transactionId } }.toSet()
    val free = spent.filter { it.transaction.id !in linked }
    // Until a guess is checked, it is a question of its own, and also the answer to whether anything came.
    val (counted, guesses) = free.partition { it.transaction.isCounted }
    val doubted = counted.mapNotNull { one ->
        plans.filter { BillRefusal(it.bill.id, one.transaction.id) !in refusals }.fit(one.transaction, one.isHeard)
            ?.let { BillQuestion.IsThisIt(it.plan, it.day, one.transaction) }
    }.groupBy { it.plan.bill.id to it.day }.values
        .map { all -> all.minBy { abs(it.transaction.amountMinor - it.plan.bill.amountMinor) } }
    val waiting = guesses.mapNotNull { one -> plans.fit(one.transaction, one.isHeard)?.let { it.plan.bill.id to it.day } }
    val asked = doubted.map { it.plan.bill.id to it.day } + waiting
    val unpaid = plans.mapNotNull { plan ->
        val day = plan.next ?: return@mapNotNull null
        // On its day a payment is written down. It is only asked about when the user said that one did not happen.
        if (plan.bill.onDay == OnDay.WRITE && plan.on(day) == null) return@mapNotNull null
        val wait = if (plan.bill.onDay == OnDay.ASK) 0L else DAYS_TO_WAIT
        val isDue = today >= day.plusDays(wait) && today.toEpochDay() >= plan.bill.askAgainOn
        BillQuestion.IsItPaid(plan, day).takeIf { isDue && (plan.bill.id to day) !in asked }
    }
    return doubted + unpaid + repeating(counted.map { it.transaction }, plans, oneOffs, today).map(BillQuestion::DoesItRepeat)
}

/** Days a bank gets to report a payment before the user is asked about it. */
const val DAYS_TO_WAIT = 3L

/** Shops paid once a month for the last three months, about the same each time, with those payments, newest first. */
private fun repeating(payments: List<Transaction>, plans: List<BillPlan>, oneOffs: Set<String>, today: LocalDate): List<List<Transaction>> =
    payments.filter { it.type == TransactionType.EXPENSE && it.merchant != null }.groupBy { merchantKey(it.merchant!!) to it.currency }
        .filterKeys { (key) -> key.length >= SHORTEST_NAME && key !in oneOffs }.values
        .mapNotNull { all ->
            // One more payment in between means that it is only a shop they like.
            val last = all.sortedByDescending { it.time }.take(4)
            val three = last.take(3)
            if (three.size < 3 || ChronoUnit.DAYS.between(three[0].localDay(), today) > MONTH_AT_MOST) return@mapNotNull null
            val isMonthly = last.map { it.localDay() }.zipWithNext { newer, older -> ChronoUnit.DAYS.between(older, newer) }.let { gaps ->
                gaps.take(2).all { it in MONTH_AT_LEAST..MONTH_AT_MOST } && gaps.drop(2).all { it >= MONTH_AT_LEAST }
            }
            val isSame = three.maxOf { it.amountMinor } * 4 <= three.minOf { it.amountMinor } * 5
            three.takeIf { isMonthly && isSame && plans.none { plan -> plan.bill.isNamed(it[0].merchant) } }
        }

private const val MONTH_AT_LEAST = 25L
private const val MONTH_AT_MOST = 36L

fun Transaction.localDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

/** What is left to pay on bills that end, in piasters. Counting on for ever would make no sense for the others. */
fun List<BillPlan>.owedMinor(rates: Map<String, Long>): Long =
    sumOf { plan -> (plan.left ?: 0) * (toEgp(plan.bill.amountMinor, plan.bill.currency, rates[plan.bill.currency]) ?: 0) }

/** How many payments are due up to [until], also what is late. */
fun BillPlan.dueCount(until: LocalDate): Int = open().takeWhile { it <= until }.count()

/** Everything to be paid up to [until], also what is late, in piasters. */
fun List<BillPlan>.dueMinor(until: LocalDate, rates: Map<String, Long>): Long =
    sumOf { plan -> plan.dueCount(until) * (toEgp(plan.bill.amountMinor, plan.bill.currency, rates[plan.bill.currency]) ?: 0) }

/** Bills with payments still to come, the next one first. */
fun List<BillPlan>.coming(): List<BillPlan> = filter { it.next != null }.sortedBy { it.next }

fun List<Bill>.withPayments(paid: List<PaidBill>): List<BillPlan> {
    val byBill = paid.groupBy { it.payment.billId }
    return map { BillPlan(it, byBill[it.id].orEmpty()) }
}

fun BooksDao.plans(): Flow<List<BillPlan>> = combine(bills(), billPayments()) { bills, paid -> bills.withPayments(paid) }
