package dev.ahmedashraaff.daftar.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.ZoneId
import java.util.Currency

/** What one month adds up to, in piasters. */
data class Totals(
    val spentMinor: Long,
    val receivedMinor: Long,
    /** Guesses the user has not checked, which are in no other number here. */
    val uncountedMinor: Long,
    val uncountedCount: Int,
    /** Withdrawn before cash was tracked, so nobody knows what it bought. */
    val cashNotItemisedMinor: Long,
    /** Spending by its own category; null is uncategorised. */
    val byCategory: Map<Long?, Long>,
    /** Spending in currencies without a rate, in their own smallest units. */
    val foreignSpending: Map<String, Long>,
)

/** [shares] are all there are, because money back in one month can repay a purchase of another. */
fun totalsOf(transactions: List<Transaction>, cash: Account?, shares: List<Share>): Totals {
    val counted = transactions.filter { it.isCounted }
    val spending = counted.filter { it.type == TransactionType.EXPENSE || it.type == TransactionType.REFUND }
    // A possible duplicate is left out: the payment it may repeat is already counted.
    val unchecked = transactions.filter {
        it.state == TransactionState.NEEDS_CHECK && it.duplicateOfId == null && it.type == TransactionType.EXPENSE
    }
    val oldWithdrawals = counted.filter {
        it.type == TransactionType.TRANSFER && cash != null && it.otherAccountId == cash.id && it.time < cash.openingAt
    }
    val ids = counted.mapTo(mutableSetOf()) { it.id }
    // Money back leaves its own category and month, and lowers those of the purchase.
    val moved = shares.flatMap { listOf(it.refund to it.egpMinor, it.purchase to -it.egpMinor) }.filter { (side) -> side.id in ids }
    val spent = (spending.map { it to it.sign * it.egpOrZero() } + moved).map { (transaction, minor) -> transaction.categoryId to minor }
    return Totals(
        spentMinor = spent.sumOf { it.second },
        receivedMinor = counted.filter { it.type == TransactionType.INCOME }.sumOf { it.egpOrZero() },
        uncountedMinor = unchecked.sumOf { it.egpOrZero() },
        uncountedCount = unchecked.size,
        cashNotItemisedMinor = oldWithdrawals.sumOf { it.egpOrZero() },
        byCategory = spent.groupBy({ it.first }, { it.second }).mapValues { (_, all) -> all.sum() },
        foreignSpending = spending.filter { it.egpMinor() == null }.groupBy { it.currency }
            .mapValues { (_, all) -> all.sumOf { it.sign * it.amountMinor } },
    )
}

val Transaction.isCounted get() = state == TransactionState.UNREVIEWED || state == TransactionState.CONFIRMED

private val Transaction.sign get() = if (type == TransactionType.REFUND) -1 else 1

private fun Transaction.egpOrZero() = egpMinor() ?: 0

/** This amount in piasters, or null while its currency has no rate. */
fun Transaction.egpMinor(): Long? = toEgp(amountMinor, currency, egpRateMicros)

fun toEgp(amountMinor: Long, currency: String, egpRateMicros: Long?): Long? {
    if (currency == "EGP") return amountMinor
    val rate = egpRateMicros ?: return null
    return BigDecimal(amountMinor).movePointLeft(digitsOf(currency))
        .multiply(BigDecimal(rate).movePointLeft(RATE_DIGITS))
        .movePointRight(digitsOf("EGP")).setScale(0, RoundingMode.HALF_UP).toLong()
}

/** Digits after the point in [CurrencyRate.egpRateMicros]. */
const val RATE_DIGITS = 6

fun digitsOf(currency: String): Int = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrDefault(2)

/** [Budget.categoryId] of the overall limit. */
const val OVERALL = 0L

/** Spending that counts towards a budget: a category's own and its children's, or everything for the overall limit. */
fun Totals.spentOn(budget: Budget, categories: List<Category>): Long {
    if (budget.categoryId == OVERALL) return spentMinor
    val family = categories.filter { it.id == budget.categoryId || it.parentId == budget.categoryId }.map { it.id }
    return byCategory.filterKeys { it in family }.values.sum()
}

/** 80 or 100 when spending has reached that share of the limit and it was not yet said this month, else null. */
fun Budget.alertDue(spentMinor: Long, month: YearMonth): Int? {
    if (limitMinor <= 0) return null
    val reached = listOf(100, 80).firstOrNull { spentMinor * 100 >= limitMinor * it } ?: return null
    val said = lastAlert?.split(" ")?.takeIf { it[0] == month.toString() }?.get(1)?.toInt() ?: 0
    return reached.takeIf { it > said }
}

fun YearMonth.startMillis(zone: ZoneId = ZoneId.systemDefault()): Long = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
