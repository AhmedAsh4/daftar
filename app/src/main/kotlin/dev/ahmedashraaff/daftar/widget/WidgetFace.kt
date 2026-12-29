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
    val month = totalsOf(now, cash = null, shares = shares)
    val spent = month.byParent(categories)
    val ids = topSpending(spent).map { it.first } + topSpending(totalsOf(before, cash = null, shares = shares).byParent(categories)).map { it.first } +
        STARTER_CATEGORIES.map { it.id } + categories.filter { it.parentId == null }.map { it.id }
    return WidgetFace(
        spentMinor = month.spentMinor,
        limitMinor = budgets.firstOrNull { it.categoryId == OVERALL }?.limitMinor ?: 0,
        todayMinor = totalsOf(now.filter { it.time >= dayStart }, cash = null, shares = shares).spentMinor,
        top = ids.distinct().mapNotNull { id -> categories.firstOrNull { it.id == id } }.take(WidgetFace.ROWS).map { it to (spent[it.id] ?: 0) },
    )
}

/** What could be spent now, in pounds: cash, bank accounts and wallets. Gold and credit cards are left out, and so is what is owed. */
fun moneyOf(accounts: List<AccountRow>, rates: Map<String, Long>): Long =
    worthOf(accounts.filter { it.account.type != AccountType.GOLD && it.account.type != AccountType.CARD }, rates, owedMinor = 0).totalMinor

/** As on Home: what has no category has nothing to name it by. */
private fun Totals.byParent(categories: List<Category>) = byParent(byCategory, categories).filterKeys { it != null }
