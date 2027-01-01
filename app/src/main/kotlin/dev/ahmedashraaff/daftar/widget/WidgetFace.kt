package dev.ahmedashraaff.daftar.widget

import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.Share
import dev.ahmedashraaff.daftar.data.Totals
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.ui.byParent
import dev.ahmedashraaff.daftar.ui.topSpending
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What the widget says, before it is put into words. */
data class WidgetFace(
    val spentMinor: Long,
    /** The monthly limit, or 0 without one. */
    val limitMinor: Long,
    val todayMinor: Long,
    /** Always [ROWS] of them, so there is always something to add to. */
    val top: List<Pair<Category, Long>>,
    /** From [moneyOf]. */
    val haveMinor: Long = 0,
) {
    val leftMinor get() = limitMinor - spentMinor
    val isOver get() = limitMinor > 0 && leftMinor < 0

    companion object {
        const val ROWS = 3
    }
}

/** [transactions] are those of this month and the one before, which fills up the categories while a month is young. */
fun widgetFace(
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    shares: List<Share>,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): WidgetFace {
    val monthStart = YearMonth.from(today).startMillis(zone)
    val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val (now, before) = transactions.partition { it.time >= monthStart }
    val month = totalsOf(now, shares = shares)
    val spent = month.byParent(categories)
    val ids = topSpending(spent).map { it.first } + topSpending(totalsOf(before, shares = shares).byParent(categories)).map { it.first } +
        STARTER_CATEGORIES.map { it.id } + categories.filter { it.parentId == null }.map { it.id }
    return WidgetFace(
        spentMinor = month.spentMinor,
        limitMinor = budgets.firstOrNull { it.categoryId == OVERALL }?.limitMinor ?: 0,
        todayMinor = totalsOf(now.filter { it.time >= dayStart }, shares = shares).spentMinor,
        top = ids.distinct().mapNotNull { id -> categories.firstOrNull { it.id == id } }.take(WidgetFace.ROWS).map { it to (spent[it.id] ?: 0) },
    )
}

/** From this share of a limit on, little of it is left. */
const val NEAR = 0.8

/** A monthly limit and what is spent of it. Without a [category] it is the one for the whole month. */
data class Limit(val category: Category?, val spentMinor: Long, val limitMinor: Long) {
    val leftMinor get() = limitMinor - spentMinor
    val share get() = spentMinor.toDouble() / limitMinor
    val isOver get() = leftMinor < 0
    val isNear get() = !isOver && share >= NEAR
}

/** The [count] categories closest to their limit, closest first. The limit for the whole month comes before them while there is room. */
fun limitsOf(month: Totals, categories: List<Category>, budgets: List<Budget>, count: Int = WidgetFace.ROWS): List<Limit> {
    val set = budgets.filter { it.limitMinor > 0 }
    val closest = set.mapNotNull { budget -> categories.firstOrNull { it.id == budget.categoryId }?.let { Limit(it, month.spentOn(budget, categories), budget.limitMinor) } }
        .sortedByDescending { it.share }.take(count)
    val whole = set.firstOrNull { it.categoryId == OVERALL }?.let { Limit(null, month.spentMinor, it.limitMinor) }
    return if (whole != null && closest.size < count) listOf(whole) + closest else closest
}

/** What was spent in [month], and the three categories most of it went to. */
data class MonthFace(val month: YearMonth, val spentMinor: Long, val top: List<Pair<Category, Long>>)

fun monthFace(month: YearMonth, totals: Totals, categories: List<Category>) = MonthFace(
    month, totals.spentMinor,
    topSpending(totals.byParent(categories)).mapNotNull { (id, amount) -> categories.firstOrNull { it.id == id }?.let { it to amount } },
)

/** Cash, bank accounts and wallets less what credit cards owe, in pounds. Gold is left out, and so are installments still to come. */
fun moneyOf(accounts: List<AccountRow>, rates: Map<String, Long>): Long =
    worthOf(accounts.filter { it.account.type != AccountType.GOLD }, rates, owedMinor = 0).totalMinor

/** As on Home: what has no category has nothing to name it by. */
private fun Totals.byParent(categories: List<Category>) = byParent(byCategory, categories).filterKeys { it != null }
