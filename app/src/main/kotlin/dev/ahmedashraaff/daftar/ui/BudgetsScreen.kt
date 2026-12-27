package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.flow.map

/** Where the month went, and the limits set for it. */
@Composable
fun BudgetsScreen(month: YearMonth, onMonth: (YearMonth) -> Unit) {
    val resources = LocalContext.current.resources
    val rows = observe(month) { rows(month.startMillis(), month.plusMonths(1).startMillis()) }
    val links = observe { repayments() }
    val categories = observe { categories() }
    val budgets = observe { budgets() }
    var editing by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var isPickingCategory by remember { mutableStateOf(false) }
    var isPickingMonth by remember { mutableStateOf(false) }
    val whole = stringResource(R.string.whole_month)

    Page(
        stringResource(R.string.budgets),
        actions = {
            TextButton({ isPickingMonth = true }) {
                Text(formatMonth(month, locale), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal), color = soft)
                Icon(Icons.Filled.ExpandMore, null, Modifier.size(20.dp), tint = soft)
            }
        },
    ) { padding ->
        if (rows == null || links == null || categories == null || budgets == null) return@Page
        val totals = totalsOf(rows.map { it.transaction }, cash = null, shares = sharesOf(links))
        fun limit(id: Long) = budgets.firstOrNull { it.categoryId == id }
        fun spent(id: Long) = totals.spentOn(limit(id) ?: Budget(id, 0), categories)
        val limited = categories.filter { (limit(it.id)?.limitMinor ?: 0) > 0 }.sortedByDescending { spent(it.id).toDouble() / limit(it.id)!!.limitMinor }
        val others = categories.filter { it.parentId == null && it !in limited && spent(it.id) != 0L }.sortedByDescending { spent(it.id) }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            WholeMonth(totals.spentMinor, limit(OVERALL)?.limitMinor ?: 0, isNow = month == YearMonth.now()) { editing = OVERALL to whole }
            if (limited.isNotEmpty()) {
                Block {
                    limited.forEach { category ->
                        val name = category.name(resources)
                        LimitLine(name, spent(category.id), limit(category.id)!!.limitMinor) { editing = category.id to name }
                    }
                }
            }
            Block {
                others.forEach { category ->
                    val name = category.name(resources)
                    Line(name, onClick = { editing = category.id to name }) { Money(spent(category.id)) }
                }
                totals.byCategory[null]?.takeIf { it != 0L }?.let { amount -> Line(stringResource(R.string.uncategorised)) { Money(amount) } }
                Line(stringResource(R.string.set_limit), color = soft, onClick = { isPickingCategory = true })
            }
        }
        editing?.let { (id, name) -> LimitSheet(id, name, limit(id)) { editing = null } }
        if (isPickingCategory) {
            CategorySheet(categories, null, { isPickingCategory = false }) { id ->
                categories.firstOrNull { it.id == id }?.let { editing = it.id to it.name(resources) }
            }
        }
        if (isPickingMonth) {
            val now = YearMonth.now()
            PickSheet(null, (0L until MONTHS_BACK).map { now.minusMonths(it) }, month, { formatMonth(it, locale) }, { isPickingMonth = false }, onMonth)
        }
    }
}

private const val MONTHS_BACK = 12L

/** What is left to spend this month, or what was spent while there is no limit. */
@Composable
private fun WholeMonth(spentMinor: Long, limitMinor: Long, isNow: Boolean, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface)
        .clickable(onClickLabel = stringResource(R.string.set_limit), role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    val left = limitMinor - spentMinor
    val isOver = limitMinor > 0 && left < 0
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            formatMoney(if (limitMinor > 0) abs(left) else spentMinor), Modifier.alignByBaseline(),
            style = MaterialTheme.typography.displaySmall, color = if (isOver) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        Text(
            stringResource(
                when {
                    limitMinor <= 0 -> R.string.spent
                    isOver -> R.string.over
                    isNow -> R.string.left_this_month
                    else -> R.string.left
                },
            ),
            Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = soft,
        )
    }
    if (limitMinor > 0) LimitBar(spentMinor, limitMinor, 10.dp)
}

@Composable
private fun LimitLine(name: String, spentMinor: Long, limitMinor: Long, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.set_limit), role = Role.Button, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(9.dp),
) {
    val left = limitMinor - spentMinor
    val color = when {
        left < 0 -> MaterialTheme.colorScheme.error
        spentMinor >= limitMinor * 0.8 -> DaftarTheme.semantic.pending
        else -> Color.Unspecified
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
        Money(abs(left), color = color)
        Text(stringResource(if (left < 0) R.string.over else R.string.left), style = MaterialTheme.typography.bodyLarge, color = color)
    }
    LimitBar(spentMinor, limitMinor)
}

@Composable
private fun LimitSheet(id: Long, name: String, old: Budget?, onClose: () -> Unit) {
    val app = LocalApp.current
    NumberSheet(
        name, old?.limitMinor?.takeIf { it > 0 }, onClose = onClose,
        onRemove = if (old != null) ({ app.change { database.books().deleteBudget(id) } }) else null,
    ) { limit ->
        // A new limit starts over with its warnings.
        app.change { database.books().save(Budget(id, limit, old?.lastAlert.takeIf { old?.limitMinor == limit })) }
    }
}
