package dev.ahmedashraaff.daftar.data

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Spending day by day, for the charts. [totals] adds up each day, so a chart can never disagree with Home and
 * Budgets about what counts: money back, unchecked payments and currencies without a rate are treated the same.
 */
class SpendingDays(transactions: List<Transaction>, zone: ZoneId = ZoneId.systemDefault(), totals: (List<Transaction>) -> Totals) {

    private val days: Map<LocalDate, Map<Long?, Long>> =
        transactions.groupBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
            .mapValues { (_, all) -> totals(all).byCategory.filterValues { it != 0L } }
            .filterValues { it.isNotEmpty() }

    /** The first day anything was spent, or null before that. */
    val first: LocalDate? = days.keys.minOrNull()

    /** Piasters spent on [day], on everything or only on [categories]. Null among them is what has no category. */
    fun on(day: LocalDate, categories: Set<Long?>? = null): Long =
        days[day].orEmpty().filterKeys { categories == null || it in categories }.values.sum()

    /** What [month] adds up to, or only its first days, up to and including day [until]. */
    fun inMonth(month: YearMonth, categories: Set<Long?>? = null, until: Int = LAST): Long =
        month.days(until).sumOf { on(it, categories) }

    fun byCategory(month: YearMonth, until: Int = LAST): Map<Long?, Long> =
        month.days(until).flatMap { days[it].orEmpty().entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }

    /** What had been spent by the end of each day of [month], from the 1st to day [until]. */
    fun running(month: YearMonth, until: Int = LAST): List<Long> {
        var sum = 0L
        return month.days(until).map { day -> on(day).let { sum += it; sum } }
    }

    /**
     * The month before [month], where it can be compared with. The first month on record may have started halfway,
     * and a month without any spending was most likely not kept, so neither says what a month costs.
     */
    fun before(month: YearMonth): YearMonth? = month.minusMonths(1).takeIf { it.isWhole }

    /** The months up to [last], oldest first, from the first one with spending. Only the latest [count] of them, where given. */
    fun months(last: YearMonth, count: Int = Int.MAX_VALUE): List<YearMonth> {
        val start = first?.let { YearMonth.from(it) } ?: return emptyList()
        return generateSequence(last) { it.minusMonths(1) }.takeWhile { it >= start }.take(count).toList().reversed()
    }

    /** What a finished month among [months] costs on average, or null while none is known from start to end. */
    fun usual(months: List<YearMonth>, now: YearMonth): Long? =
        months.filter { it < now && it.isWhole }.takeIf { it.isNotEmpty() }?.map { inMonth(it) }?.average()?.toLong()

    private val YearMonth.isWhole get() = first != null && this > YearMonth.from(first) && inMonth(this) > 0

    private fun YearMonth.days(until: Int) = (1..minOf(until, lengthOfMonth())).map { atDay(it) }

    private companion object {
        const val LAST = 31
    }
}
