package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.readSpoken
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

val CURRENCIES = listOf("EGP", "USD", "EUR", "GBP", "SAR", "AED", "KWD", "QAR", "TRY")

/** One form for a new transaction, one to check and one to change. */
@Composable
fun EditScreen(id: Long, onBack: () -> Unit, openOther: (Long) -> Unit) {
    val accounts = observe { accounts() }?.map { it.account } ?: return
    val categories = observe { categories() } ?: return
    if (id == 0L) return Form(null, emptyList(), accounts, categories, onBack) { _, _ -> }
    val app = LocalApp.current
    // Outlives the form, which goes away as soon as its transaction has become part of the other one.
    val scope = rememberCoroutineScope()
    val merge: (Long, Long) -> Unit = { keep, other ->
        scope.launch {
            withContext(NonCancellable) { app.corrections.merge(keep, other) }
            app.notifications.cancelReview(keep)
            app.notifications.cancelReview(other)
            openOther(keep)
        }
    }
    val found = observe(id) { row(id).map { listOfNotNull(it) } } ?: return
    val messages = observe(id) { messages(id) } ?: return
    val row = found.firstOrNull() ?: return Missing(onBack)
    Form(row, messages, accounts, categories, onBack, merge)
}

@Composable
private fun Form(
    row: TransactionRow?,
    messages: List<Message>,
    accounts: List<Account>,
    categories: List<Category>,
    onBack: () -> Unit,
    merge: (keep: Long, other: Long) -> Unit,
) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val once = rememberOnce()
    val old = row?.transaction
    val isGuess = old?.state == TransactionState.NEEDS_CHECK

    var type by rememberSaveable { mutableStateOf(old?.type ?: TransactionType.EXPENSE) }
    var currency by rememberSaveable { mutableStateOf(old?.currency ?: "EGP") }
    var amount by rememberSaveable { mutableStateOf(old?.takeIf { it.amountMinor > 0 }?.let { writeAmount(it.amountMinor, it.currency) }.orEmpty()) }
    // Cash is what the app cannot see by itself, so it is what people mostly add by hand.
    val usual = accounts.firstOrNull { it.type == AccountType.CASH }?.id
    var accountId by rememberSaveable { mutableStateOf(if (old == null) usual else old.accountId) }
    var otherId by rememberSaveable { mutableStateOf(old?.otherAccountId) }
    var merchant by rememberSaveable { mutableStateOf(old?.merchant.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(old?.categoryId) }
    var time by rememberSaveable { mutableStateOf(old?.time ?: System.currentTimeMillis()) }
    var isLeaving by remember { mutableStateOf(false) }

    val amountMinor = readAmount(amount, currency)?.takeIf { it > 0 }
    val edit = amountMinor?.let { Edit(it, currency, type, accountId, otherId, merchant, categoryId, time) }
    val isChanged = if (old == null) amount.isNotBlank() || merchant.isNotBlank() else edit != old.toEdit()
    val leave = { if (isChanged) isLeaving = true else onBack() }
    BackHandler(isChanged) { leave() }
    if (isLeaving) Ask(stringResource(R.string.discard_changes), stringResource(R.string.discard), onBack) { isLeaving = false }

    fun change(block: suspend () -> Unit) {
        once {
            app.change { block(); old?.let { notifications.cancelReview(it.id) } }
            onBack()
        }
    }

    FormPage(
        title = stringResource(
            when {
                old == null -> R.string.add_transaction
                isGuess -> R.string.check_payment
                else -> R.string.transaction
            },
        ),
        onBack = leave,
        actions = {
            if (row != null) Menu(row, messages, ::change, merge)
            else VoiceButton { said ->
                val zone = ZoneId.systemDefault()
                val heard = readSpoken(said, accounts, categories, LocalDate.now(zone))
                // Only what was said changes. Everything else keeps what the form already had.
                heard.currency?.let { currency = it }
                heard.amountMinor?.let { amount = writeAmount(it, currency) }
                heard.type?.let { new ->
                    if (type == TransactionType.TRANSFER && new != TransactionType.TRANSFER) otherId = null
                    type = new
                }
                if (heard.type == TransactionType.TRANSFER) {
                    accountId = heard.accountId
                    otherId = heard.otherAccountId
                } else {
                    heard.accountId?.let { accountId = it }
                }
                heard.categoryId?.let { categoryId = it }
                heard.date?.let { day ->
                    val clock = Instant.ofEpochMilli(time).atZone(zone).toLocalTime()
                    time = day.atTime(clock).atZone(zone).toInstant().toEpochMilli()
                }
                // Words that the reader could not place still go where the user can see and correct them.
                when {
                    heard.merchant != null -> merchant = heard.merchant
                    heard.amountMinor == null && heard.type == null && heard.accountId == null -> merchant = said
                }
            }
        },
        button = stringResource(R.string.save),
        isButtonOn = edit != null,
        onButton = {
            if (edit != null) change { if (old == null) app.corrections.add(edit) else app.corrections.edit(old.id, edit) }
        },
    ) {
        if (isGuess) Messages(messages)
        AmountField(stringResource(R.string.amount), amount, { amount = it }, currency = currency, isBig = true)
        if (type != TransactionType.CORRECTION) {
            TypeChips(type) { new ->
                // Money that came in arrived at the account, so it is the far end of a transfer.
                if (new == TransactionType.TRANSFER && type != TransactionType.EXPENSE) { otherId = accountId; accountId = null }
                if (type == TransactionType.TRANSFER && new != TransactionType.TRANSFER) { accountId = accountId ?: otherId; otherId = null }
                type = new
            }
        }
        if (type == TransactionType.EXPENSE || type == TransactionType.REFUND) {
            CategoryChips(categories, categoryId) { categoryId = it }
        }
        val isMove = type == TransactionType.TRANSFER || type == TransactionType.CORRECTION
        val choices = listOf<Account?>(null) + accounts.filter { it.type != AccountType.GOLD }
        val nameOf: @Composable (Account?) -> String = { it?.label(resources) ?: stringResource(R.string.unknown_account) }
        Picker(
            stringResource(if (isMove) R.string.from_account else R.string.account),
            choices, accounts.firstOrNull { it.id == accountId }, nameOf, { accountId = it?.id },
        )
        if (isMove) {
            Picker(
                stringResource(R.string.to_account_field),
                choices, accounts.firstOrNull { it.id == otherId }, nameOf, { otherId = it?.id },
            )
        } else {
            OutlinedTextField(
                merchant, { merchant = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(if (type == TransactionType.INCOME) R.string.from_whom else R.string.where)) },
            )
        }
        DateField(time) { time = it }
        Picker(stringResource(R.string.currency), (listOf(currency) + CURRENCIES).distinct(), currency, { it }, { currency = it })
        if (!isGuess && messages.isNotEmpty()) Messages(messages)
    }
}

private fun dev.ahmedashraaff.daftar.data.Transaction.toEdit() =
    Edit(amountMinor, currency, type, accountId, otherAccountId, merchant.orEmpty(), categoryId, time)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypeChips(selected: TransactionType, onPick: (TransactionType) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TYPES.forEach { (type, name) -> FilterChip(type == selected, { if (type != selected) onPick(type) }, { Text(stringResource(name)) }) }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(categories: List<Category>, selected: Long?, onPick: (Long?) -> Unit) {
    val resources = LocalContext.current.resources
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { category ->
            FilterChip(
                category.id == selected,
                { onPick(category.id.takeIf { it != selected }) },
                { Text(category.name(resources)) },
                leadingIcon = {
                    Icon(CATEGORY_ICONS[category.icon] ?: Icons.Filled.MoreVert, null, Modifier.size(18.dp), tint = readable(category.color))
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(time: Long, onTime: (Long) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val old = Instant.ofEpochMilli(time).atZone(zone)
    OutlinedButton(
        { isOpen = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.extraSmall,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Text(formatDate(old.toLocalDate(), locale), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.date))
    }
    if (!isOpen) return
    // The picker thinks in UTC days.
    val state = rememberDatePickerState(old.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        { isOpen = false },
        confirmButton = {
            TextButton({
                isOpen = false
                val day = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: return@TextButton
                if (day != old.toLocalDate()) onTime(day.atTime(old.toLocalTime() ?: LocalTime.NOON).atZone(zone).toInstant().toEpochMilli())
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton({ isOpen = false }) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(state) }
}

@Composable
private fun Messages(messages: List<Message>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(R.string.messages_about_this), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    val language = locale
    messages.forEach { message ->
        Detail("${isolate(message.sender)}  ${formatDate(localDate(message.sentAt ?: message.arrivedAt), language)}")
        SelectionContainer { Text(message.text, Modifier.fillMaxWidth(), style = messageStyle) }
        HorizontalDivider()
    }
}

@Composable
private fun Menu(row: TransactionRow, messages: List<Message>, change: (suspend () -> Unit) -> Unit, merge: (Long, Long) -> Unit) {
    val app = LocalApp.current
    val id = row.transaction.id
    var isOpen by remember { mutableStateOf(false) }
    var isMerging by remember { mutableStateOf(false) }

    @Composable
    fun item(name: Int, onClick: () -> Unit) = DropdownMenuItem({ Text(stringResource(name)) }, { isOpen = false; onClick() })

    IconButton({ isOpen = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.change)) }
    DropdownMenu(isOpen, { isOpen = false }) {
        when (row.transaction.state) {
            TransactionState.DISMISSED -> item(R.string.restore_transaction) { change { app.corrections.restore(id) } }
            TransactionState.NEEDS_CHECK -> item(R.string.not_a_payment) { change { app.corrections.dismiss(listOf(id)) } }
            else -> item(R.string.did_not_happen) { change { app.corrections.dismiss(listOf(id)) } }
        }
        if (messages.size > 1) item(R.string.split) { change { app.corrections.split(id) } }
        item(R.string.merge_with) { isMerging = true }
    }
    if (isMerging) {
        MergeDialog(row, { isMerging = false }) { other ->
            isMerging = false
            // Of one purchase in dollars and in pounds, the pounds are what left the account.
            val keep = if (other.transaction.currency == "EGP" && row.transaction.currency != "EGP") other else row
            merge(keep.transaction.id, (if (keep === row) other else row).transaction.id)
        }
    }
}

@Composable
private fun MergeDialog(row: TransactionRow, onClose: () -> Unit, onPick: (TransactionRow) -> Unit) {
    val near = observe { allRows() }.orEmpty().filter {
        it.transaction.id != row.transaction.id && it.transaction.state != TransactionState.DISMISSED &&
            abs(it.transaction.time - row.transaction.time) <= NEAR.toMillis()
    }.sortedBy { abs(it.transaction.time - row.transaction.time) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.merge_with), style = MaterialTheme.typography.titleLarge) },
        text = {
            if (near.isEmpty()) Text(stringResource(R.string.nothing_found))
            else LazyColumn { items(near, key = { it.transaction.id }) { TransactionLine(it, onClick = { onPick(it) }) } }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private val NEAR: Duration = Duration.ofDays(5)
