package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.PEOPLE_ID
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.costMinor
import dev.ahmedashraaff.daftar.data.repayable
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.with
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber

/**
 * Asks which purchases [refunds] from one person repay, starting with [picked]. The answer goes to [onPick], or to
 * [onCategory] when it was for no purchase. Nothing is saved here.
 */
@Composable
fun PaybackSheet(refunds: List<Transaction>, picked: Set<Long>, onClose: () -> Unit, onCategory: (Long) -> Unit, onPick: (Set<Long>) -> Unit) {
    val rows = observe { allRows() }
    val links = observe { repayments() }
    val categories = observe { categories() }.orEmpty()
    var chosen by remember { mutableStateOf(picked) }
    var isNoPurchase by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf<String?>(null) }
    val resources = LocalContext.current.resources

    Sheet(onClose, if (isNoPurchase) stringResource(R.string.category) else null) { close ->
        if (isNoPurchase) {
            // In People it would be asked about again.
            CategoryGrid(categories.filter { it.id != PEOPLE_ID }, null, Modifier.weight(1f, fill = false)) { id -> if (id != null) close { onCategory(id) } }
            return@Sheet
        }
        Header(refunds) { words = if (words == null) "" else null }
        words?.let { SearchField(it) { new -> words = new } }
        if (rows == null || links == null) return@Sheet
        val purchases = remember(rows, links, picked) {
            val byId = rows.associateBy { it.transaction.id }
            val others = sharesOf(links.with(refunds, emptyList()))
            rows.map { it.transaction }.repayable(refunds.maxOf { it.time }, others, picked).mapNotNull { byId[it.id] }
        }
        val shares = remember(links, purchases, chosen) { sharesOf(links.with(refunds, purchases.map { it.transaction }.filter { it.id in chosen })) }
        val wanted = words.orEmpty()
        val found = remember(purchases, wanted, resources) { if (wanted.isBlank()) purchases else purchases.filter { it.contains(wanted, resources) } }
        if (found.isEmpty()) Text(stringResource(R.string.nothing_found), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = soft)
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 392.dp)) {
            items(found, key = { it.transaction.id }) { row ->
                val id = row.transaction.id
                Purchase(row, isPicked = id in chosen, row.transaction.costMinor(shares)) { chosen = if (it) chosen + id else chosen - id }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetButton(stringResource(R.string.no_purchase), { isNoPurchase = true }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
            SheetButton(stringResource(R.string.save), { close { onPick(chosen) } }, MarigoldAmber, DeepInk, isOn = chosen.isNotEmpty())
        }
    }
}

/** Who paid how much. */
@Composable
private fun Header(refunds: List<Transaction>, onSearch: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val person = refunds.first().merchant?.ifBlank { null }
    Column(Modifier.weight(1f)) {
        Text(
            if (person == null) stringResource(R.string.what_was_paid_back) else stringResource(R.string.what_did_they_pay_back, isolate(person)),
            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
        )
        val currency = refunds.first().currency
        val amount = refunds.sumOf { it.amountMinor }
        if (amount > 0 && refunds.all { it.currency == currency }) Money(amount, currency, DaftarTheme.semantic.income, "+")
    }
    IconButton(onSearch) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
}

@Composable
private fun SearchField(words: String, onWords: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        words, onWords, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp).focusRequester(focus),
        placeholder = { Text(stringResource(R.string.search)) }, singleLine = true, shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, cursorColor = MarigoldAmber,
            focusedPlaceholderColor = soft, unfocusedPlaceholderColor = soft,
        ),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A purchase to tick. A ticked one says what is left of it for the user to pay. */
@Composable
private fun Purchase(row: TransactionRow, isPicked: Boolean, costMinor: Long?, onPick: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(isPicked, role = Role.Checkbox, onValueChange = onPick).heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val resources = LocalContext.current.resources
    row.category?.let { CategoryIcon(it) } ?: RoundIcon(Icons.Filled.QuestionMark, soft)
    Column(Modifier.weight(1f)) {
        Text(
            row.title(resources), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Detail(formatDay(localDate(row.transaction.time), locale, resources))
    }
    Column(horizontalAlignment = Alignment.End) {
        Money(row.transaction.amountMinor, row.transaction.currency)
        if (isPicked && costMinor != null) Yours(costMinor)
    }
    if (isPicked) {
        Box(Modifier.size(24.dp).background(MarigoldAmber, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = DeepInk) }
    } else {
        Box(Modifier.size(24.dp).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape))
    }
}

/** The user's own part of a purchase that others paid back some of. */
@Composable
fun Yours(costMinor: Long, modifier: Modifier = Modifier) = Text(
    stringResource(R.string.yours, formatMoney(costMinor)), modifier,
    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = DaftarTheme.semantic.pending, maxLines = 1,
)
