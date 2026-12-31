package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.DayFinder
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.Share
import dev.ahmedashraaff.daftar.data.SpendingDays
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.totalsOf
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** The charts of the Spending page. Each answers its own question, and only one is shown at a time. */
private enum class Chart(val title: Int) {
    /** Is it going faster than last month? */
    PACE(R.string.pace),

    /** Is this month normal? */
    MONTHS(R.string.months),

    /** Which days cost the most? */
    DAYS(R.string.days),
}

/** Where the money goes: one chart of the month, then its categories, each against the month before. */
@Composable
fun SpendingScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val rows = observeHistory()
    val links = observe { repayments() }
    val categories = observe { categories() }
    val budgets = observe { budgets() }
    val today = LocalDate.now()
    val now = YearMonth.from(today)
    var monthText by rememberSaveable { mutableStateOf(now.toString()) }
    val month = YearMonth.parse(monthText)
    var chart by rememberSaveable { mutableStateOf(Chart.PACE) }
    // The day picked in the open chart. Another chart or month starts without one.
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val onMonth: (YearMonth) -> Unit = { monthText = it.toString(); picked = null }
    val days = workedOut(rows, links) { if (rows == null || links == null) null else spendingDays(rows, sharesOf(links)) }

    Page(stringResource(R.string.spending_page), onBack, { if (days?.first != null) MonthButton(days, month, now, onMonth) }) { padding ->
        if (rows == null || days == null || categories == null || budgets == null) return@Page
        if (days.first == null) {
            Box(Modifier.fillMaxSize().padding(padding)) { Centered { Text(stringResource(R.string.no_transactions), color = soft) } }
            return@Page
        }
        val view = View(days, month, today)
        val shown = columnsFor(days, month, now)
        // One month alone has nothing to stand beside.
        val charts = Chart.entries.filter { it != Chart.MONTHS || days.months(now).size > 1 }
        val current = if (chart in charts) chart else Chart.PACE
        val day = picked?.takeIf { current == Chart.DAYS }?.let { month.atDay(it.coerceAtMost(month.lengthOfMonth())) }

        SpendingPage(padding) {
            Total(
                days.inMonth(month),
                when (current) {
                    Chart.PACE -> view.pace(picked)
                    Chart.MONTHS -> days.usual(shown, now)?.let { stringResource(R.string.usual_month, formatRounded(it)) }.orEmpty()
                    Chart.DAYS -> view.days(day)
                },
            )
            Segments(charts.map { it to stringResource(it.title) }, current) { chart = it; picked = null }
            Spacer(Modifier.height(12.dp))
            when (current) {
                Chart.PACE -> ChartCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        ChartKey(MaterialTheme.colorScheme.onSurface, formatMonth(month, locale))
                        view.before?.let { ChartKey(past, formatMonth(it, locale)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    // A limit is for the month that is running. What it was in an older one is not kept.
                    val limit = if (month == now) budgets.firstOrNull { it.categoryId == OVERALL }?.limitMinor ?: 0 else 0
                    val before = view.before
                    PaceChart(
                        now = days.running(month, view.until),
                        before = before?.let { days.running(it) }.orEmpty(),
                        limitMinor = limit,
                        limitText = stringResource(R.string.limit_of, formatRounded(limit)),
                        length = maxOf(month.lengthOfMonth(), before?.lengthOfMonth() ?: 0),
                        from = days.first.takeIf { YearMonth.from(it) == month }?.dayOfMonth ?: 1,
                        picked = picked,
                        name = stringResource(R.string.pace),
                        answer = view.pace(picked),
                    ) { picked = it }
                }
                Chart.MONTHS -> ChartCard { Columns(days, shown, month, now, null, onMonth) }
                Chart.DAYS -> ChartCard {
                    DaysCalendar(month, today, day, { days.on(it) }, { date, minor -> onDay(date, minor) }) { picked = it?.dayOfMonth }
                    ShadeKey(stringResource(R.string.shade_less), stringResource(R.string.shade_more), Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            if (day != null) {
                Payments(remember(rows, day) { rows.spendingOn { it == day } }, isSameDay = true, open)
            } else {
                Categories(view, categories) { open(Screen.spending(it, month)) }
            }
        }
    }
}

/** One category over the months, with the payments of the picked one. Id 0 is what has no category. */
@Composable
fun CategorySpendingScreen(id: Long, start: YearMonth?, open: (String) -> Unit, onBack: () -> Unit) {
    val rows = observeHistory() ?: return
    val links = observe { repayments() } ?: return
    val categories = observe { categories() } ?: return
    val category = categories.firstOrNull { it.id == id }
    if (id != UNCATEGORISED && category == null) return Missing(onBack)
    val today = LocalDate.now()
    val now = YearMonth.from(today)
    var monthText by rememberSaveable { mutableStateOf((start ?: now).toString()) }
    val month = YearMonth.parse(monthText)
    val onMonth: (YearMonth) -> Unit = { monthText = it.toString() }
    val days = workedOut(rows, links) { spendingDays(rows, sharesOf(links)) } ?: return
    val family = remember(categories, id) { familyOf(id, categories) }
    val view = View(days, month, today, family)

    Page(
        category?.name(LocalContext.current.resources) ?: stringResource(R.string.uncategorised), onBack,
        { if (days.first != null) MonthButton(days, month, now, onMonth) },
    ) { padding ->
        SpendingPage(padding) {
            Total(days.inMonth(month, family), view.pace(null))
            val shown = columnsFor(days, month, now)
            if (shown.size > 1) ChartCard { Columns(days, shown, month, now, family, onMonth) }
            val payments = remember(rows, family, month) {
                rows.filter { it.transaction.categoryId in family }.spendingOn { it.year == month.year && it.month == month.month }
            }
            Payments(payments, isSameDay = false, open)
        }
    }
}

private const val COLUMNS = 6

/** The latest months while the picked one is among them, otherwise the picked one and those before it. */
private fun columnsFor(days: SpendingDays, month: YearMonth, now: YearMonth) =
    days.months(now, COLUMNS).takeIf { month in it } ?: days.months(month, COLUMNS)

/** Stands for no category in an address, where null cannot. */
private const val UNCATEGORISED = 0L

// The one place the charts get their sums from.
fun spendingDays(rows: List<TransactionRow>, shares: List<Share>, zone: ZoneId = ZoneId.systemDefault()): SpendingDays {
    val shared = shares.flatMapTo(mutableSetOf()) { listOf(it.refund.id, it.purchase.id) }
    // Most days have no part in any share, and there are as many days to add up as there are shares to go through for each.
    return SpendingDays(rows.map { it.transaction }, zone) { ofDay -> totalsOf(ofDay, if (ofDay.any { it.id in shared }) shares else emptyList()) }
}

/** A category with its children, or only null for what has none. */
private fun familyOf(id: Long, categories: List<Category>): Set<Long?> =
    if (id == UNCATEGORISED) setOf(null) else categories.filter { it.id == id || it.parentId == id }.mapTo(mutableSetOf()) { it.id }

private val TransactionRow.isSpending
    get() = (transaction.type == TransactionType.EXPENSE || transaction.type == TransactionType.REFUND) &&
        (transaction.state == TransactionState.UNREVIEWED || transaction.state == TransactionState.CONFIRMED)

private fun List<TransactionRow>.spendingOn(isWanted: (LocalDate) -> Boolean): List<TransactionRow> =
    DayFinder().let { finder -> filter { it.isSpending && isWanted(finder.dayOf(it.transaction.time)) } }

/** A month as it stands today, against the same days of the one before. */
private class View(val days: SpendingDays, val month: YearMonth, val today: LocalDate, val family: Set<Long?>? = null) {
    val isNow = month == YearMonth.from(today)

    /** The last day of the month there is anything to say about. */
    val until = if (isNow) today.dayOfMonth else month.lengthOfMonth()

    val before = days.before(month)

    /** The last day of the month before that is compared with. All of it, once this one is over. */
    val untilBefore = if (isNow) today.dayOfMonth else 31

    /** How this month compares, or what the lines say on [day] when one is picked. */
    @Composable
    fun pace(day: Int?): String {
        val other = before
        if (day != null) {
            val both = listOfNotNull(
                day.takeIf { it <= until }?.let { onDay(month, it, days.inMonth(month, family, it)) },
                other?.takeIf { day <= it.lengthOfMonth() }?.let { onDay(it, day, days.inMonth(it, family, day)) },
            )
            return if (both.size == 2) stringResource(R.string.two_things, both[0], both[1]) else both.firstOrNull().orEmpty()
        }
        if (other == null) {
            val first = days.first?.takeIf { family == null && YearMonth.from(it) == month } ?: return ""
            return stringResource(R.string.since_day, formatDate(first, locale))
        }
        val difference = days.inMonth(month, family, until) - days.inMonth(other, family, untilBefore)
        // Whole pounds, so that a few piasters are not called a difference.
        val pounds = Math.round(difference / 100.0)
        val name = formatMonth(other, locale)
        return when {
            pounds == 0L -> stringResource(if (isNow) R.string.same_by_now else R.string.same_as, name)
            pounds < 0 -> stringResource(if (isNow) R.string.less_by_now else R.string.less_than, formatRounded(abs(difference)), name)
            else -> stringResource(if (isNow) R.string.more_by_now else R.string.more_than, formatRounded(difference), name)
        }
    }

    /** What was spent on [day], or which day cost the most while none is picked. */
    @Composable
    fun days(day: LocalDate?): String {
        if (day != null) return onDay(day, days.on(day))
        val most = (1..month.lengthOfMonth()).map { month.atDay(it) }.maxBy { days.on(it) }.takeIf { days.on(it) > 0 } ?: return ""
        return stringResource(R.string.most_on, formatDay(most, locale, LocalContext.current.resources), formatRounded(days.on(most)))
    }
}

@Composable
private fun onDay(month: YearMonth, day: Int, minor: Long) =
    stringResource(R.string.amount_on, isolate(formatShortDay(month.atDay(day), locale)), formatRounded(minor))

@Composable
private fun onDay(date: LocalDate, minor: Long) = stringResource(
    R.string.amount_on, formatDay(date, locale, LocalContext.current.resources),
    if (minor == 0L) stringResource(R.string.nothing_spent) else formatRounded(minor),
)

@Composable
private fun SpendingPage(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
    content = content,
)

@Composable
private fun MonthButton(days: SpendingDays, month: YearMonth, now: YearMonth, onMonth: (YearMonth) -> Unit) {
    var isPicking by remember { mutableStateOf(false) }
    TextButton({ isPicking = true }) {
        Text(formatMonth(month, locale), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal), color = soft)
        Icon(Icons.Filled.ExpandMore, null, Modifier.size(20.dp), tint = soft)
    }
    if (isPicking) PickSheet(null, days.months(now).reversed(), month, { formatMonth(it, locale) }, { isPicking = false }, onMonth)
}

/** The number the page is about, and under it what the open chart says in words. */
@Composable
private fun Total(minor: Long, answer: String) = Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp)) {
    val text = formatMoney(minor)
    Text(
        text, style = MaterialTheme.typography.displaySmall.copy(fontSize = if (text.length > 12) 34.sp else 44.sp, lineHeight = 52.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    // It keeps its line while there is nothing to say, so the chart under it stays where it is.
    Text(answer, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge, color = soft)
}

@Composable
private fun ChartCard(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 14.dp),
    content = content,
)

@Composable
private fun Columns(days: SpendingDays, shown: List<YearMonth>, month: YearMonth, now: YearMonth, family: Set<Long?>?, onMonth: (YearMonth) -> Unit) {
    val soFar = stringResource(R.string.so_far)
    MonthColumns(shown.map { MonthColumn(it, days.inMonth(it, family), soFar.takeIf { _ -> it == now }) }, month, onMonth)
}

/** Each category as a bar, the biggest first, with a mark where the month before stood. */
@Composable
private fun Categories(view: View, categories: List<Category>, onOpen: (Long) -> Unit) {
    val resources = LocalContext.current.resources
    val spent = byParent(view.days.byCategory(view.month), categories)
    val other = view.before
    val old = other?.let { byParent(view.days.byCategory(it, view.untilBefore), categories) }.orEmpty()
    val lines = topSpending(spent, spent.size)
    if (lines.isEmpty()) return
    val longest = lines.maxOf { (id, minor) -> maxOf(minor, old[id] ?: 0) }.toFloat()
    val markName = other?.let { formatMonth(it, locale) }?.let { if (view.isNow) stringResource(R.string.month_by_now, it) else it }

    Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.where_it_went), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = soft,
        )
        if (markName != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(2.dp, 14.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape))
                Text(markName, style = MaterialTheme.typography.bodySmall, color = soft)
            }
        }
    }
    Block {
        lines.forEach { (id, minor) ->
            val category = categories.firstOrNull { it.id == id }
            val before = old[id]?.takeIf { it > 0 }
            val about = if (before != null && markName != null) stringResource(R.string.amount_on, markName, formatRounded(before)) else null
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(category?.id ?: UNCATEGORISED) }.padding(horizontal = 16.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.QuestionMark, soft)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            category?.name(resources) ?: stringResource(R.string.uncategorised), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Money(minor)
                    }
                    MarkedBar(
                        minor / longest, before?.let { it / longest }, category?.let { readable(it.color) } ?: soft,
                        if (about != null) Modifier.semantics { contentDescription = about } else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun Payments(rows: List<TransactionRow>, isSameDay: Boolean, open: (String) -> Unit) {
    if (rows.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    Block { rows.forEach { TransactionLine(it, isSameDay = isSameDay) { open(Screen.edit(it.transaction.id)) } } }
}
