package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.dueThisMonth
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import java.time.LocalDate
import java.time.YearMonth

private const val RECENT = 8

@Composable
fun HomeScreen(month: YearMonth, onMonth: (YearMonth) -> Unit, open: (String) -> Unit, openTab: (String) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val access = rememberAccess()
    val askForSms = rememberSmsRequest()
    val rows = observe(month) { rows(month.startMillis(), month.plusMonths(1).startMillis()) }
    val accounts = observe { accounts() }
    val toReview = observe { toReview() }.orEmpty().size
    val unsure = observe { unsureSenders() }.orEmpty().sumOf { it.count }
    val dueMinor = observe { installments() }.orEmpty().dueThisMonth(LocalDate.now())
    val limit = observe { budgets() }.orEmpty().firstOrNull { it.categoryId == OVERALL }?.limitMinor

    Page(stringResource(R.string.app_name), floatingButton = { AddButton { open(Screen.edit(0)) } }) { padding ->
        if (rows == null || accounts == null) return@Page
        val cash = accounts.cash()
        val totals = totalsOf(rows.map { it.transaction }, cash?.account)
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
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
            item { MonthSwitch(month, onMonth) }
            item { Spent(totals.spentMinor, limit) }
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
            if (totals.receivedMinor != 0L) {
                item {
                    Line(stringResource(R.string.received)) {
                        Amount(totals.receivedMinor, color = DaftarTheme.semantic.income)
                    }
                }
            }
            if (totals.cashNotItemisedMinor > 0) {
                item { Line(stringResource(R.string.cash_not_itemised)) { Amount(totals.cashNotItemisedMinor) } }
            }
            if (cash?.balanceMinor != null && month == YearMonth.now()) {
                item {
                    Line(stringResource(R.string.cash_in_hand), onClick = { open(Screen.cash()) }) { Amount(cash.balanceMinor!!) }
                }
            }
            if (dueMinor > 0 && month == YearMonth.now()) {
                item {
                    Line(stringResource(R.string.installments_due), onClick = { open(Screen.INSTALLMENTS) }) { Amount(dueMinor) }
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
            item { HorizontalDivider(Modifier.padding(top = 8.dp)) }
            if (rows.isEmpty()) {
                item { Detail(stringResource(R.string.no_transactions), Modifier.padding(16.dp)) }
            } else {
                item { Heading(stringResource(R.string.recent)) }
                items(rows.take(RECENT), key = { it.transaction.id }) {
                    TransactionLine(it, onClick = { open(Screen.edit(it.transaction.id)) })
                }
                item {
                    TextButton({ openTab(Screen.TRANSACTIONS) }, Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.all_transactions))
                    }
                }
            }
            item { Column(Modifier.height(88.dp)) {} }
        }
    }
}

/** The month on screen, shared by Home and Budgets. */
@Composable
fun MonthSwitch(month: YearMonth, onMonth: (YearMonth) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    val previous = month.minusMonths(1)
    val next = month.plusMonths(1)
    IconButton({ onMonth(previous) }) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, formatMonth(previous, locale))
    }
    Text(stringResource(R.string.spent_in, formatMonth(month, locale)), style = MaterialTheme.typography.bodyLarge)
    IconButton({ onMonth(next) }, enabled = next <= YearMonth.now()) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, formatMonth(next, locale))
    }
}

@Composable
private fun Spent(spentMinor: Long, limitMinor: Long?) = Column(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(formatAmount(spentMinor, "EGP"), style = MaterialTheme.typography.displaySmall)
    if (limitMinor != null) {
        LimitBar(spentMinor, limitMinor)
        Detail(stringResource(R.string.amount_of_limit, formatAmount(spentMinor, "EGP"), formatAmount(limitMinor, "EGP")))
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
