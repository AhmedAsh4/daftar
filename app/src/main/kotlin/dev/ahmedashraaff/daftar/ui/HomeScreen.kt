package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Totals
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.dueThisMonth
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private const val RECENT = 8

/** Home: what needs the user first, then the cards they chose, in their order. */
@Composable
fun HomeScreen(month: YearMonth, onMonth: (YearMonth) -> Unit, open: (String) -> Unit, openTab: (String) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val access = rememberAccess()
    val askForSms = rememberSmsRequest()
    // Read each time Home is shown, so it follows what the cards screen saved.
    val cards = readCards(app.settings.homeCards)
    val today = LocalDate.now()
    val rows = observe(month) { rows(month.startMillis(), month.plusMonths(1).startMillis()) }
    val before = if (HomeCard.COMPARE in cards) {
        observe(month, today) { comparedRange(month, today).let { (from, until) -> rows(from, until) } }
    } else {
        emptyList()
    }
    val accounts = observe { accounts() }
    val toReview = observe { toReview() }.orEmpty().size
    val unsure = observe { unsureSenders() }.orEmpty().sumOf { it.count }
    val plans = observe { installments() }
    val budgets = observe { budgets() }
    val categories = observe { categories() }
    val rates = observe { rates() }

    Page(
        stringResource(R.string.app_name),
        actions = {
            IconButton({ open(Screen.HOME_CARDS) }) { Icon(Icons.Filled.DashboardCustomize, stringResource(R.string.arrange_cards)) }
        },
        floatingButton = { AddButton { open(Screen.edit(0)) } },
    ) { padding ->
        if (rows == null || before == null || accounts == null || plans == null || budgets == null || categories == null || rates == null) {
            return@Page
        }
        val cash = accounts.cash()
        val totals = totalsOf(rows.map { it.transaction }, cash?.account)
        val board = Board(
            month = month,
            today = today,
            totals = totals,
            rows = rows,
            spentBeforeMinor = totalsOf(before.map { it.transaction }, cash = null).spentMinor,
            accounts = accounts,
            dueMinor = plans.dueThisMonth(today),
            owedMinor = plans.sumOf { it.leftMinor(today) },
            budgets = budgets,
            categories = categories,
            rates = rates.associate { it.currency to it.egpRateMicros },
            open = open,
            openTab = openTab,
        )
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            // Only what was switched off again is worth a warning. What was never allowed is a choice.
            if (!access.sms && app.settings.hasReadSms) {
                item { Line(stringResource(R.string.allow_sms), icon = Icons.Filled.Sms, onClick = askForSms) }
            }
            if (!access.notifications && app.settings.notificationApps.isNotEmpty()) {
                item {
                    Line(stringResource(R.string.allow_notifications), icon = Icons.Filled.NotificationsActive, onClick = {
                        context.opening { context.startActivity(notificationAccess(context)) }
                    })
                }
            }
            item { MonthSwitch(month, onMonth, formatMonth(month, locale)) }
            // What waits on the user stays above the cards, whichever cards they chose.
            items(totals.foreignSpending.toList(), key = { "foreign ${it.first}" }) { (currency, amount) ->
                Line(stringResource(R.string.no_rate_for, currency), onClick = { open(Screen.RATES) }) {
                    Amount(amount, currency, DaftarTheme.semantic.pending)
                }
            }
            if (totals.uncountedCount > 0) {
                item {
                    Line(stringResource(R.string.not_counted_yet), onClick = { openTab(Screen.REVIEW) }) {
                        Amount(totals.uncountedMinor, color = DaftarTheme.semantic.pending)
                    }
                }
            }
            if (toReview > 0) {
                item {
                    Line(stringResource(R.string.to_review), onClick = { openTab(Screen.REVIEW) }) {
                        Text(toReview.toString(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            if (unsure > 0) {
                item {
                    Line(stringResource(R.string.other_messages_with_amounts), onClick = { open(Screen.messages(Outcome.UNSURE)) }) {
                        Text(unsure.toString(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            items(cards.filter { board.isShown(it) }, key = { it.name }) { board.Show(it) }
            if (cards.isEmpty()) {
                item { Detail(stringResource(R.string.no_cards), Modifier.padding(16.dp)) }
            }
            item {
                TextButton({ open(Screen.HOME_CARDS) }, Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(R.string.arrange_cards))
                }
            }
        }
    }
}

/** Everything the cards are made from, read once for all of them. */
private class Board(
    val month: YearMonth,
    val today: LocalDate,
    val totals: Totals,
    val rows: List<TransactionRow>,
    val spentBeforeMinor: Long,
    val accounts: List<AccountRow>,
    val dueMinor: Long,
    val owedMinor: Long,
    val budgets: List<Budget>,
    val categories: List<Category>,
    val rates: Map<String, Long>,
    val open: (String) -> Unit,
    val openTab: (String) -> Unit,
) {
    val isThisMonth = month == YearMonth.from(today)

    /** A card with nothing in it at all is left out, rather than shown empty. */
    fun isShown(card: HomeCard) = card != HomeCard.INSTALLMENTS || owedMinor > 0 || dueMinor > 0

    @Composable
    fun Show(card: HomeCard) = when (card) {
        HomeCard.SPENDING -> Spending()
        HomeCard.CASH_FLOW -> CashFlow()
        HomeCard.COMPARE -> Compare()
        HomeCard.TOP_CATEGORIES -> TopCategories()
        HomeCard.BUDGETS -> Limits()
        HomeCard.ACCOUNTS -> Balances()
        HomeCard.NET_WORTH -> NetWorth()
        HomeCard.INSTALLMENTS -> Installments()
        HomeCard.RECENT -> Recent()
    }

    @Composable
    private fun Spending() = DashCard(stringResource(R.string.card_spending), { openTab(Screen.BUDGETS) }) {
        val limit = budgets.firstOrNull { it.categoryId == OVERALL }?.limitMinor
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatAmount(totals.spentMinor, "EGP"), style = MaterialTheme.typography.displaySmall)
            if (limit != null) {
                LimitBar(totals.spentMinor, limit)
                Detail(stringResource(R.string.amount_of_limit, formatAmount(totals.spentMinor, "EGP"), formatAmount(limit, "EGP")))
            }
        }
        if (totals.cashNotItemisedMinor > 0) {
            Line(stringResource(R.string.cash_not_itemised)) { Amount(totals.cashNotItemisedMinor) }
        }
    }

    @Composable
    private fun CashFlow() = DashCard(stringResource(R.string.card_cash_flow), { openTab(Screen.TRANSACTIONS) }) {
        val difference = totals.receivedMinor - totals.spentMinor
        Line(stringResource(R.string.came_in)) { Amount(totals.receivedMinor, color = DaftarTheme.semantic.income, sign = "+") }
        Line(stringResource(R.string.went_out)) { Amount(totals.spentMinor, color = DaftarTheme.semantic.expense, sign = "−") }
        Line(stringResource(R.string.difference)) {
            Amount(
                abs(difference),
                color = if (difference < 0) DaftarTheme.semantic.expense else Color.Unspecified,
                sign = if (difference < 0) "−" else "",
            )
        }
    }

    @Composable
    private fun Compare() = DashCard(stringResource(R.string.card_compare)) {
        val previous = formatMonth(month.minusMonths(1), locale)
        Line(formatMonth(month, locale)) { Amount(totals.spentMinor) }
        Line(if (isThisMonth) stringResource(R.string.same_days_of, previous) else previous) { Amount(spentBeforeMinor) }
        val change = totals.spentMinor - spentBeforeMinor
        val text = when {
            change > 0 -> stringResource(R.string.spent_more, formatAmount(change, "EGP"))
            change < 0 -> stringResource(R.string.spent_less, formatAmount(-change, "EGP"))
            else -> stringResource(R.string.spent_same)
        }
        Detail(text, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    }

    @Composable
    private fun TopCategories() = DashCard(stringResource(R.string.card_top_categories), { openTab(Screen.BUDGETS) }) {
        val resources = LocalContext.current.resources
        val top = topSpending(totals.byCategory)
        if (top.isEmpty()) Detail(stringResource(R.string.no_transactions), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        top.forEach { (id, amount) ->
            val category = categories.firstOrNull { it.id == id }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.QuestionMark, MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            category?.name(resources) ?: stringResource(R.string.uncategorised),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Amount(amount)
                    }
                    val share = if (totals.spentMinor > 0) (amount.toFloat() / totals.spentMinor).coerceIn(0f, 1f) else 0f
                    ShareBar(share, if (category != null) readable(category.color) else MaterialTheme.colorScheme.onSurfaceVariant)
                    Detail(stringResource(R.string.share_of_spending, isolate((share * 100).toInt().toString())))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    @Composable
    private fun Limits() = DashCard(stringResource(R.string.card_budgets), { openTab(Screen.BUDGETS) }) {
        val resources = LocalContext.current.resources
        val limits = budgets.filter { it.categoryId != OVERALL && it.limitMinor > 0 }
            .mapNotNull { budget -> categories.firstOrNull { it.id == budget.categoryId }?.let { it to budget } }
            .map { (category, budget) -> Triple(category, totals.spentOn(budget, categories), budget.limitMinor) }
            .sortedByDescending { (_, spent, limit) -> spent.toDouble() / limit }
        if (limits.isEmpty()) Detail(stringResource(R.string.no_limits), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        limits.forEach { (category, spent, limit) ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryIcon(category)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(category.name(resources), style = MaterialTheme.typography.bodyLarge)
                    LimitBar(spent, limit)
                    Detail(stringResource(R.string.amount_of_limit, formatAmount(spent, "EGP"), formatAmount(limit, "EGP")))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    @Composable
    private fun Balances() = DashCard(stringResource(R.string.card_accounts)) {
        val resources = LocalContext.current.resources
        val known = accounts.filter { it.balanceMinor != null }
        if (known.isEmpty()) Detail(stringResource(R.string.no_balances), Modifier.padding(horizontal = 16.dp))
        known.forEach { row ->
            val isCash = row.account.type == AccountType.CASH
            Line(
                if (isCash) stringResource(R.string.cash_in_hand) else row.account.label(resources),
                onClick = { open(if (isCash) Screen.cash() else Screen.account(row.account.id)) },
            ) { Amount(row.balanceMinor!!, row.account.currency) }
        }
        TextButton({ open(Screen.ACCOUNTS) }, Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.accounts)) }
    }

    @Composable
    private fun NetWorth() = DashCard(stringResource(R.string.card_net_worth), { open(Screen.ACCOUNTS) }) {
        val resources = LocalContext.current.resources
        val worth = worthOf(accounts, rates, owedMinor)
        Text(
            formatAmount(worth.totalMinor, "EGP"),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            style = MaterialTheme.typography.headlineSmall,
        )
        val unknown = worth.unknown.joinToString(stringResource(R.string.list_comma)) { it.label(resources) }
        if (unknown.isNotEmpty()) Detail(stringResource(R.string.without_accounts, unknown), Modifier.padding(horizontal = 16.dp))
        worth.missingRates.forEach {
            Detail(
                stringResource(R.string.no_rate_for, currencyName(it, resources)),
                Modifier.padding(horizontal = 16.dp),
                DaftarTheme.semantic.pending,
            )
        }
        Spacer(Modifier.height(16.dp))
    }

    @Composable
    private fun Installments() = DashCard(stringResource(R.string.installments), { open(Screen.INSTALLMENTS) }) {
        Line(stringResource(R.string.due_this_month)) { Amount(dueMinor) }
        Line(stringResource(R.string.left_to_pay)) { Amount(owedMinor) }
    }

    @Composable
    private fun Recent() = DashCard(stringResource(R.string.recent)) {
        if (rows.isEmpty()) Detail(stringResource(R.string.no_transactions), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        rows.take(RECENT).forEach { TransactionLine(it, onClick = { open(Screen.edit(it.transaction.id)) }) }
        if (rows.isNotEmpty()) {
            TextButton({ openTab(Screen.TRANSACTIONS) }, Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.all_transactions))
            }
        }
    }
}

/** One card on Home. Tapping it opens the screen with the whole story, when there is one. */
@Composable
private fun DashCard(title: String, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = title, onClick = onClick) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            title,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        content()
    }
}

@Composable
private fun ShareBar(share: Float, color: Color) = LinearProgressIndicator(
    progress = { share },
    modifier = Modifier.fillMaxWidth().height(6.dp),
    color = color,
    trackColor = MaterialTheme.colorScheme.surfaceVariant,
    drawStopIndicator = {},
)

/** The month on screen, shared by Home and Budgets. [label] replaces "Spent in …". */
@Composable
fun MonthSwitch(month: YearMonth, onMonth: (YearMonth) -> Unit, label: String? = null) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    val previous = month.minusMonths(1)
    val next = month.plusMonths(1)
    IconButton({ onMonth(previous) }) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, formatMonth(previous, locale))
    }
    Text(label ?: stringResource(R.string.spent_in, formatMonth(month, locale)), style = MaterialTheme.typography.bodyLarge)
    IconButton({ onMonth(next) }, enabled = next <= YearMonth.now()) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, formatMonth(next, locale))
    }
}

@Composable
fun LimitBar(spentMinor: Long, limitMinor: Long) = LinearProgressIndicator(
    progress = { (spentMinor.toFloat() / limitMinor).coerceIn(0f, 1f) },
    modifier = Modifier.fillMaxWidth().height(8.dp),
    color = if (spentMinor >= limitMinor) MaterialTheme.colorScheme.error else MarigoldAmber,
    trackColor = MaterialTheme.colorScheme.surfaceVariant,
    drawStopIndicator = {},
)
