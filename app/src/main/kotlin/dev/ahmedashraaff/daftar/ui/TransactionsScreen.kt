package dev.ahmedashraaff.daftar.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.latinDigits
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.DayFinder
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.coming
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.widget.QuickAddActivity
import java.time.LocalDate
import kotlinx.coroutines.flow.map

/** What the list of transactions is narrowed to. [type] INCOME stands for all money that came in. */
data class Filter(val type: TransactionType? = null, val categoryId: Long? = null, val accountId: Long? = null) {

    val isOn get() = this != Filter()

    fun lets(row: TransactionRow, categories: List<Category>): Boolean {
        val transaction = row.transaction
        val isType = when (type) {
            null -> true
            TransactionType.INCOME -> transaction.type == TransactionType.INCOME || transaction.type == TransactionType.REFUND
            else -> transaction.type == type
        }
        return isType && (categoryId == null || row.isIn(categoryId, categories)) &&
            (accountId == null || transaction.accountId == accountId || transaction.otherAccountId == accountId)
    }

    companion object {
        val SAVER = listSaver<Filter, Any?>(
            save = { listOf(it.type?.name, it.categoryId, it.accountId) },
            restore = { (type, categoryId, accountId) ->
                Filter(TransactionType.entries.firstOrNull { it.name == type }, categoryId as Long?, accountId as Long?)
            },
        )
    }
}

@Composable
fun TransactionsScreen(filter: Filter, onFilter: (Filter) -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val app = LocalApp.current
    val rows = observeHistory()
    val categories = observe { categories() }.orEmpty()
    val accounts = observe { accounts() }.orEmpty().map { it.account }
    val plans = observe { plans() }
    var isFiltering by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    // The top of the list, while all of it is being read. Further down it would lose the place that it comes back to.
    val top by produceState<List<TransactionRow>?>(null) {
        if (rows == null && list.firstVisibleItemIndex == 0) value = app.database.books().newestRows(FIRST_SHOWN)
    }
    val found = workedOut(rows ?: top, filter, categories) {
        val some = rows ?: top.takeIf { !filter.isOn }
        some?.filter { it.transaction.state != TransactionState.DISMISSED && filter.lets(it, categories) }?.byDay()?.takeIf { rows != null || it.isNotEmpty() }
    }

    Page(
        stringResource(R.string.transactions),
        actions = {
            IconButton({ open(Screen.SEARCH) }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
            IconButton({ isFiltering = true }) {
                Box {
                    Icon(Icons.Filled.Tune, stringResource(R.string.filter))
                    if (filter.isOn) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(9.dp).background(MarigoldAmber, CircleShape))
                }
            }
        },
        floatingButton = { AddButton { QuickAddActivity.openOver(context) } },
    ) { padding ->
        if (found == null || plans == null) return@Page
        val coming = if (filter.isOn) emptyList() else plans.coming().take(COMING)
        if (found.isEmpty() && coming.isEmpty()) return@Page Centered { Text(stringResource(if (filter.isOn) R.string.nothing_found else R.string.no_transactions), color = soft) }
        LazyColumn(Modifier.fillMaxSize().padding(padding), list, contentPadding = PaddingValues(bottom = 96.dp)) {
            if (coming.isNotEmpty()) {
                item(key = "coming") { ComingHeading { open(Screen.BILLS) } }
                cardItems(coming, key = { "bill ${it.bill.id}" }) { plan -> BillLine(plan, categories, color = soft) { open(Screen.bill(plan.bill.id)) } }
            }
            days(found, open)
        }
    }
    if (isFiltering) FilterSheet(filter, categories, accounts, onFilter) { isFiltering = false }
}

private const val COMING = 3

/** More than fit on any screen. */
private const val FIRST_SHOWN = 40

@Composable
private fun ComingHeading(onAll: () -> Unit) = Row(Modifier.fillMaxWidth().padding(end = 12.dp)) {
    Box(Modifier.weight(1f).alignByBaseline()) { Heading(stringResource(R.string.coming_up)) }
    TextButton(onAll, Modifier.alignByBaseline()) { Text(stringResource(R.string.filter_all), style = MaterialTheme.typography.labelLarge) }
}

/** Finds transactions by any part of a name, or by an amount. */
@Composable
fun SearchScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val rows = observeHistory()
    var words by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val findable = workedOut(rows, resources) { rows?.findable(resources) }
    val found = workedOut(findable, words) { if (words.isBlank()) null else findable?.find(words)?.byDay() }

    Scaffold(
        topBar = {
            Row(
                Modifier.statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                OutlinedTextField(
                    words, { words = it }, Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text(stringResource(R.string.search)) },
                    trailingIcon = if (words.isEmpty()) null else ({
                        IconButton({ words = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear), Modifier.size(20.dp), tint = soft) }
                    }),
                    singleLine = true, shape = CircleShape, colors = cardField(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
            LaunchedEffect(Unit) { if (words.isEmpty()) focus.requestFocus() }
        },
    ) { padding ->
        if (found == null || words.isBlank()) return@Scaffold
        if (found.isEmpty()) return@Scaffold Centered { Text(stringResource(R.string.nothing_found), color = soft) }
        LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) { days(found, open) }
    }
}

fun List<TransactionRow>.byDay(): Map<LocalDate, List<TransactionRow>> = DayFinder().let { finder -> groupBy { finder.dayOf(it.transaction.time) } }

/** A card for each day, newest first. */
fun LazyListScope.days(days: Map<LocalDate, List<TransactionRow>>, open: (String) -> Unit) =
    days.forEach { (day, ofDay) ->
        item(key = day.toString()) { Heading(formatDay(day, locale, LocalContext.current.resources)) }
        cardItems(ofDay, key = { it.transaction.id }) { row -> TransactionLine(row, onClick = { open(Screen.edit(row.transaction.id)) }) }
    }

val TYPES = listOf(
    TransactionType.EXPENSE to R.string.spending,
    TransactionType.INCOME to R.string.received,
    TransactionType.TRANSFER to R.string.transfer_short,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(filter: Filter, categories: List<Category>, accounts: List<Account>, onFilter: (Filter) -> Unit, onClose: () -> Unit) {
    val resources = LocalContext.current.resources
    var isPickingCategory by rememberSaveable { mutableStateOf(false) }
    Sheet(onClose, stringResource(if (isPickingCategory) R.string.category else R.string.filter)) {
        if (isPickingCategory) {
            CategoryGrid(categories, filter.categoryId, Modifier.weight(1f, fill = false)) {
                onFilter(filter.copy(categoryId = it))
                isPickingCategory = false
            }
            return@Sheet
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TYPES.forEach { (type, name) ->
                    Chip(stringResource(name), filter.type == type) { onFilter(filter.copy(type = type.takeIf { it != filter.type })) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { account ->
                    Chip(account.label(resources), filter.accountId == account.id) {
                        onFilter(filter.copy(accountId = account.id.takeIf { it != filter.accountId }))
                    }
                }
            }
        }
        Line(stringResource(R.string.category), Modifier.padding(horizontal = 6.dp), onClick = { isPickingCategory = true }) {
            Text(
                categories.firstOrNull { it.id == filter.categoryId }?.name(resources) ?: stringResource(R.string.filter_all),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (filter.isOn) {
            TextButton({ onFilter(Filter()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.clear), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Chip(name: String, isOn: Boolean, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
        .selectable(isOn, role = Role.Checkbox, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 18.dp),
    contentAlignment = Alignment.Center,
) {
    Text(
        name, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
        color = if (isOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    )
}

private fun TransactionRow.isIn(categoryId: Long?, categories: List<Category>) =
    transaction.categoryId == categoryId || categories.any { it.id == transaction.categoryId && it.parentId == categoryId }

/** A [row] with the text it can be found by, see [findable]. */
class Findable(val row: TransactionRow, val names: String)

/** These with everything they can be found by, put together once for all that is typed. */
fun List<TransactionRow>.findable(resources: Resources): List<Findable> {
    // Between the same accounts it is always the same text.
    val accounts = HashMap<Pair<Long?, Long?>, String?>()
    return map { row ->
        val transaction = row.transaction
        val names = listOfNotNull(
            row.title(resources),
            accounts.getOrPut(transaction.accountId to transaction.otherAccountId) { row.accountsText(resources) },
            row.category?.nameEn, row.category?.nameAr, row.sender, writeAmount(transaction.amountMinor, transaction.currency), transaction.currency,
        )
        Findable(row, names.joinToString("\u0000").inOneCase())
    }
}

/** Those with any part of a name in [words], or an amount written the way someone would type it. */
fun List<Findable>.find(words: String): List<TransactionRow> {
    val wanted = latinDigits(words.trim()).ifEmpty { return emptyList() }
    val inOneCase = wanted.inOneCase()
    return filter { inOneCase in it.names || it.row.transaction.isAmount(wanted) }.map { it.row }
}

fun TransactionRow.contains(words: String, resources: Resources): Boolean = listOf(this).findable(resources).find(words).isNotEmpty()

/** Two texts are the same like this exactly when they are the same with `ignoreCase`, and comparing them is much faster. */
internal fun String.inOneCase() = String(CharArray(length) { this[it].uppercaseChar().lowercaseChar() })

/** Whether [words] are part of the amount as Daftar shows it, such as "1,240". */
fun Transaction.isAmount(words: String): Boolean {
    val wanted = words.replace('٬', ',')
    return ',' in wanted && wanted.any(Char::isDigit) && formatAmount(amountMinor, currency).contains(wanted)
}
