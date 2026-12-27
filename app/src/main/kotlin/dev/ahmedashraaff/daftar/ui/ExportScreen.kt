package dev.ahmedashraaff.daftar.ui

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.exportedFile
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Period {
    ALL, YEAR, MONTH, LAST_MONTH;

    fun has(day: LocalDate, today: LocalDate): Boolean = when (this) {
        ALL -> true
        YEAR -> day.year == today.year
        MONTH -> YearMonth.from(day) == YearMonth.from(today)
        LAST_MONTH -> YearMonth.from(day) == YearMonth.from(today).minusMonths(1)
    }
}

/** What goes in the file: only what counts. What is still in Review or did not happen stays out. */
fun List<TransactionRow>.toExport(period: Period, accountId: Long?, today: LocalDate = LocalDate.now()): List<TransactionRow> = filter { row ->
    val transaction = row.transaction
    (transaction.state == TransactionState.CONFIRMED || transaction.state == TransactionState.UNREVIEWED) &&
        (accountId == null || transaction.accountId == accountId || transaction.otherAccountId == accountId) &&
        period.has(localDate(transaction.time), today)
}

/** Saves the transactions as a file that a spreadsheet can open. */
@Composable
fun ExportScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    val cash = stringResource(R.string.cash)
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    var accountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    val rows = observe { allRows() }
    val accounts = observe { accounts() }.orEmpty().map { it.account }
    val chosen = remember(rows, period, accountId) { rows.orEmpty().toExport(period, accountId) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        isBusy = true
        scope.launch {
            message = withContext(Dispatchers.IO) {
                try {
                    val text = exportedFile(chosen, cash, { it.name(resources) })
                    val stream = app.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write there")
                    stream.use { it.write(text.toByteArray()) }
                    R.string.csv_saved
                } catch (e: Exception) {
                    Log.e("Daftar", "Export failed: ${e.javaClass.simpleName}")
                    R.string.csv_not_saved
                }
            }
            isBusy = false
        }
    }
    FormPage(
        stringResource(R.string.csv_export), onBack,
        button = stringResource(R.string.csv_save), isButtonOn = chosen.isNotEmpty() && !isBusy,
        onButton = { app.opening { create.launch("daftar-${LocalDate.now()}.csv") } },
    ) {
        if (rows == null) return@FormPage
        Count(stringResource(R.string.csv_in_file), chosen.size)
        Block {
            ValueLine(stringResource(R.string.csv_dates), period.title()) { picking = R.string.csv_dates }
            ValueLine(
                stringResource(R.string.accounts), accounts.firstOrNull { it.id == accountId }?.label(resources) ?: stringResource(R.string.csv_all),
            ) { picking = R.string.accounts }
        }
        Note(stringResource(R.string.csv_plain))
        message?.let { Text(stringResource(it), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium) }
    }
    val close = { picking = null }
    when (picking) {
        R.string.csv_dates -> PickSheet(stringResource(R.string.csv_dates), Period.entries, period, { it.title() }, close) { period = it; message = null }
        R.string.accounts -> PickSheet(
            stringResource(R.string.accounts), listOf(null) + accounts, accounts.firstOrNull { it.id == accountId },
            { it?.label(resources) ?: stringResource(R.string.csv_all) }, close,
        ) { accountId = it?.id; message = null }
    }
}

@Composable
private fun Period.title(): String = when (this) {
    Period.ALL -> stringResource(R.string.csv_all)
    Period.YEAR -> LocalDate.now().year.toString()
    Period.MONTH -> formatMonth(YearMonth.now(), locale)
    Period.LAST_MONTH -> formatMonth(YearMonth.now().minusMonths(1), locale)
}
