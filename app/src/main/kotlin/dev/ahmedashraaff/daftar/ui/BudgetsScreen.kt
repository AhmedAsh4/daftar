package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import java.time.YearMonth

/** Where the month went, and the limits set for it. */
@Composable
fun BudgetsScreen(month: YearMonth, onMonth: (YearMonth) -> Unit) {
    val resources = LocalContext.current.resources
    val rows = observe(month) { rows(month.startMillis(), month.plusMonths(1).startMillis()) }
    val links = observe { repayments() }
    val categories = observe { categories() }
    val budgets = observe { budgets() }
    var editing by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val whole = stringResource(R.string.whole_month)

    Page(stringResource(R.string.budgets)) { padding ->
        if (rows == null || links == null || categories == null || budgets == null) return@Page
        val totals = totalsOf(rows.map { it.transaction }, cash = null, shares = sharesOf(links))
        fun limit(id: Long) = budgets.firstOrNull { it.categoryId == id }
        fun spent(id: Long) = totals.spentOn(limit(id) ?: Budget(id, 0), categories)
        val lines = categories.filter { it.parentId == null }.sortedByDescending { spent(it.id) }.flatMap { parent ->
            listOf(parent) + categories.filter { it.parentId == parent.id }
        }
        editing?.let { (id, name) -> LimitDialog(id, name, limit(id)) { editing = null } }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { MonthSwitch(month, onMonth) }
            item {
                BudgetLine(whole, totals.spentMinor, limit(OVERALL)?.limitMinor, null) { editing = OVERALL to whole }
                HorizontalDivider()
            }
            items(lines, key = { it.id }) { category ->
                val name = category.name(resources)
                BudgetLine(name, spent(category.id), limit(category.id)?.limitMinor, category) { editing = category.id to name }
            }
            totals.byCategory[null]?.takeIf { it != 0L }?.let { amount ->
                item {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundIcon(Icons.Filled.QuestionMark, MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.uncategorised), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Amount(amount)
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetLine(name: String, spentMinor: Long, limitMinor: Long?, category: Category?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.set_limit), onClick = onClick)
        .padding(start = if (category?.parentId != null) 40.dp else 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.CalendarMonth, MaterialTheme.colorScheme.onSurface)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (spentMinor != 0L || limitMinor != null || category == null) Amount(spentMinor)
        }
        if (limitMinor != null) {
            LimitBar(spentMinor, limitMinor)
            Detail(stringResource(R.string.amount_of_limit, formatAmount(spentMinor, "EGP"), formatAmount(limitMinor, "EGP")))
        }
    }
}

@Composable
private fun LimitDialog(id: Long, name: String, old: Budget?, onClose: () -> Unit) {
    val app = LocalApp.current
    var text by remember { mutableStateOf(old?.let { writeAmount(it.limitMinor) }.orEmpty()) }
    val limit = readAmount(text)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(name, style = MaterialTheme.typography.titleLarge) },
        text = { AmountField(stringResource(R.string.monthly_limit), text, { text = it }) },
        confirmButton = {
            TextButton({
                onClose()
                // A new limit starts over with its warnings.
                app.change { database.books().save(Budget(id, limit!!, old?.lastAlert.takeIf { old?.limitMinor == limit })) }
            }, enabled = limit != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            if (old != null) {
                TextButton({ onClose(); app.change { database.books().deleteBudget(id) } }) { Text(stringResource(R.string.remove)) }
            }
            TextButton(onClose) { Text(stringResource(R.string.cancel)) }
        },
    )
}
