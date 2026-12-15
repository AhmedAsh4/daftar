package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(viewModel: LedgerViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) }) { insets ->
        Column(Modifier.padding(top = insets.calculateTopPadding()).fillMaxSize()) {
            AccessRequests()
            val bottom = PaddingValues(bottom = insets.calculateBottomPadding() + 16.dp)
            when (val s = state) {
                LedgerState.Loading -> Centered { CircularProgressIndicator() }
                LedgerState.CannotOpen -> Centered { Text(stringResource(R.string.cannot_open)) }
                is LedgerState.Ready -> {
                    PrimaryTabRow(selectedTabIndex = tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.transactions, s.transactions.size)) })
                        Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.not_read, s.notRead.size)) })
                    }
                    if (tab == 0) Transactions(s.transactions, bottom) else NotRead(s.notRead, bottom)
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun Transactions(rows: List<TransactionRow>, padding: PaddingValues) {
    if (rows.isEmpty()) return Centered { Text(stringResource(R.string.no_transactions)) }
    val locale = LocalConfiguration.current.locales[0]
    val days = remember(rows) { rows.groupBy { localDate(it.time) } }
    LazyColumn(contentPadding = padding) {
        days.forEach { (day, transactions) ->
            item(key = day.toString()) {
                Text(
                    formatDate(day, locale),
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(transactions, key = { it.id }) { TransactionItem(it) }
        }
    }
}

@Composable
private fun TransactionItem(row: TransactionRow) {
    val colors = DaftarTheme.semantic
    val needsCheck = row.state == TransactionState.NEEDS_CHECK
    val (color, sign) = when (row.type) {
        TransactionType.EXPENSE -> colors.expense to "-"
        TransactionType.INCOME, TransactionType.REFUND -> colors.income to "+"
        TransactionType.TRANSFER -> colors.transfer to ""
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title(row), style = MaterialTheme.typography.bodyLarge)
            accounts(row)?.let { Detail(it) }
            if (needsCheck) {
                Text(stringResource(R.string.maybe_same), style = MaterialTheme.typography.bodyMedium, color = colors.pending)
            }
        }
        Text(
            formatAmount(row.amountMinor, row.currency, sign),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = if (needsCheck) colors.pending else color,
        )
    }
}

@Composable
private fun Detail(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun title(row: TransactionRow): String = when (row.type) {
    TransactionType.TRANSFER -> stringResource(if (row.otherType == AccountType.CASH) R.string.cash_withdrawal else R.string.transfer)
    TransactionType.REFUND -> row.merchant?.let { stringResource(R.string.refund_from, isolate(it)) } ?: stringResource(R.string.refund)
    TransactionType.EXPENSE -> row.merchant ?: stringResource(R.string.spending)
    TransactionType.INCOME -> row.merchant ?: stringResource(R.string.money_in)
}

@Composable
private fun accounts(row: TransactionRow): String? {
    fun label(name: String?, last4: String?) = name?.let { isolate(listOfNotNull(it, last4).joinToString(" ")) }
    val from = label(row.accountName, row.accountLast4)
    val to = if (row.otherType == AccountType.CASH) null else label(row.otherName, row.otherLast4)
    return when {
        from != null && to != null -> stringResource(R.string.from_to, from, to)
        to != null -> stringResource(R.string.to_account, to)
        else -> from
    }
}

@Composable
private fun NotRead(messages: List<Message>, padding: PaddingValues) {
    if (messages.isEmpty()) return Centered { Text(stringResource(R.string.nothing_not_read)) }
    val locale = LocalConfiguration.current.locales[0]
    LazyColumn(contentPadding = padding) {
        items(messages, key = { it.id }) { message ->
            SelectionContainer {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(isolate(message.sender), style = MaterialTheme.typography.titleMedium)
                    Text(message.text, style = MaterialTheme.typography.bodyLarge)
                    Detail(formatDate(localDate(message.arrivedAt), locale))
                }
            }
            HorizontalDivider()
        }
    }
}
