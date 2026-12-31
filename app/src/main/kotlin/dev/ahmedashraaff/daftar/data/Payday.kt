package dev.ahmedashraaff.daftar.data

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Money that is free to spend until [until], after everything due before that day. */
data class Free(val until: LocalDate, val isPayday: Boolean, val minor: Long, val bills: Int, val billsMinor: Long)

/** [haveMinor] less the bills to pay before the next salary, or in the next days when no salary is known. [received] are the rows of [MONEY_IN]. */
fun freeOf(haveMinor: Long, received: List<Transaction>, plans: List<BillPlan>, rates: Map<String, Long>, today: LocalDate = LocalDate.now()): Free {
    val payday = nextPayday(received, today)
    val until = payday ?: today.plusDays(DAYS_WITHOUT_SALARY)
    val last = until.minusDays(1)
    val due = plans.dueMinor(last, rates)
    return Free(until, payday != null, haveMinor - due, plans.sumOf { it.dueCount(last) }, due)
}

/**
 * A month after the last salary, or tomorrow while that one is late. A salary says so in its name, or is money the user
 * called income that came a month apart. With more than one, the biggest counts that is still coming. Null when none came lately.
 */
fun nextPayday(received: List<Transaction>, today: LocalDate = LocalDate.now()): LocalDate? =
    received.filter { it.localDay() <= today }.groupBy { personKey(it.merchant) }.filterKeys { it.isNotEmpty() }.values
        .filter { it.answerAbout(it.first().merchant) == TransactionType.INCOME }
        .mapNotNull { all -> all.filter { it.type == TransactionType.INCOME && it.isCounted }.withoutBonuses(today) }
        .filter { all -> isSalary(all[0].merchant) || (all.size > 1 && ChronoUnit.DAYS.between(all[1].localDay(), all[0].localDay()) in MONTH) }
        .maxWithOrNull(compareBy({ monthAfter(it[0].localDay()) >= today.minusDays(SOON) }, { it[0].egpMinor() ?: 0 }))
        // ponytail: a salary paid early for a weekend moves the next one too. Take the usual day of a few months if that matters.
        ?.let { maxOf(monthAfter(it[0].localDay()), today.plusDays(1)) }

/** Newest first, or null when none came lately. An employer also sends smaller sums in between, which are no payday. */
private fun List<Transaction>.withoutBonuses(today: LocalDate): List<Transaction>? {
    val biggest = filter { ChronoUnit.DAYS.between(it.localDay(), today) <= LATEST }.maxOfOrNull { it.egpMinor() ?: 0 } ?: return null
    return filter { (it.egpMinor() ?: 0) * 2 >= biggest }.sortedByDescending { it.time }
}

/** What came on the last day of a month comes on the last day of the next, however long that is. */
private fun monthAfter(day: LocalDate): LocalDate =
    if (day.plusDays(1).dayOfMonth == 1) YearMonth.from(day).plusMonths(1).atEndOfMonth() else day.plusMonths(1)

private const val DAYS_WITHOUT_SALARY = 30L
private val MONTH = 25L..36L

/** Days after a salary when the next one is no longer late but gone. */
private const val LATEST = 45L

/** Days a salary can be late, for a weekend or a holiday, before another one is looked at first. */
private const val SOON = 5L
