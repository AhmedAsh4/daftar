package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.readSpoken
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.PEOPLE_ID
import dev.ahmedashraaff.daftar.data.Repaid
import dev.ahmedashraaff.daftar.data.Repeat
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.costMinor
import dev.ahmedashraaff.daftar.data.egpMinor
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.sharesOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val CURRENCIES = listOf("EGP", "USD", "EUR", "GBP", "SAR", "AED", "KWD", "QAR", "TRY")

/** Payments [ids] at a shop that are still in [fromId], after one of them was moved to [toId], called [name]. */
class LeftBehind(val ids: List<Long>, val fromId: Long, val toId: Long, val name: String)

/** What a new transaction starts with. */
data class Started(val amount: String = "", val accountId: Long? = null, val categoryId: Long? = null)

/** One form for a new transaction, one to check and one to change. */
@Composable
fun EditScreen(id: Long, started: Started, openBill: (Long) -> Unit, onLeftBehind: (LeftBehind) -> Unit, onBack: () -> Unit, openOther: (Long) -> Unit) {
    val accounts = observe { accounts() }?.map { it.account } ?: return
    val categories = observe { categories() } ?: return
    val links = observe { repayments() } ?: return
    val plans = observe { plans() } ?: return
    if (id == 0L) {
        // Any app can open this address, so only what is there is used.
        val known = Started(
            started.amount, started.accountId?.takeIf { id -> accounts.any { it.id == id } }, started.categoryId?.takeIf { id -> categories.any { it.id == id } },
        )
        return Form(null, known, emptyList(), accounts, categories, links, null, openBill, onLeftBehind, onBack) { _, _ -> }
    }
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
    val bill = plans.firstOrNull { plan -> plan.paid.any { it.payment.transactionId == id && it.isSettled } }?.bill
    Form(row, Started(), messages, accounts, categories, links, bill, openBill, onLeftBehind, onBack, merge)
}

@Composable
private fun Form(
    row: TransactionRow?,
    started: Started,
    messages: List<Message>,
    accounts: List<Account>,
    categories: List<Category>,
    links: List<Repaid>,
    /** The bill it pays. */
    bill: Bill?,
    openBill: (Long) -> Unit,
    onLeftBehind: (LeftBehind) -> Unit,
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
    var amount by rememberSaveable { mutableStateOf(old?.takeIf { it.amountMinor > 0 }?.let { writeAmount(it.amountMinor, it.currency) } ?: started.amount) }
    // Cash is what the app cannot see by itself, so it is what people mostly add by hand.
    val usual = accounts.firstOrNull { it.type == AccountType.CASH }?.id
    var accountId by rememberSaveable { mutableStateOf(if (old == null) started.accountId ?: usual else old.accountId) }
    var otherId by rememberSaveable { mutableStateOf(old?.otherAccountId) }
    var merchant by rememberSaveable { mutableStateOf(old?.merchant.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(if (old == null) started.categoryId else old.categoryId) }
    var time by rememberSaveable { mutableStateOf(old?.time ?: System.currentTimeMillis()) }
    val linked = remember { links.filter { it.link.refundId == old?.id }.map { it.link.purchaseId } }
    var purchaseIds by rememberSaveable { mutableStateOf(linked) }
    var every by rememberSaveable { mutableStateOf<Repeat?>(null) }
    var isLeaving by remember { mutableStateOf(false) }

    val amountMinor = readAmount(amount, currency)?.takeIf { it > 0 }
    val edit = amountMinor?.let { Edit(it, currency, type, accountId, otherId, merchant, categoryId, time, purchaseIds.toSet()) }
    val isChanged = if (old == null) amount.isNotBlank() || merchant.isNotBlank() else edit != old.toEdit(linked.toSet()) || every != null
    val leave = { if (isChanged) isLeaving = true else onBack() }
    BackHandler(isChanged) { leave() }
    if (isLeaving) Ask(stringResource(R.string.discard_changes), stringResource(R.string.discard), onBack) { isLeaving = false }

    fun change(block: suspend () -> Unit) {
        once {
            app.change { block(); old?.let { notifications.cancelReview(it.id) } }
            onBack()
        }
    }

    var picking by remember { mutableStateOf<Picking?>(null) }
    val isMove = type == TransactionType.TRANSFER || type == TransactionType.CORRECTION
    val isReceived = type == TransactionType.INCOME || type == TransactionType.REFUND

    FormPage(
        title = "",
        isForm = true,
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
                    if (type == TransactionType.TRANSFER && new != TransactionType.TRANSFER) { accountId = accountId ?: otherId; otherId = null }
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
            if (edit != null) change {
                val saved = if (old == null) app.corrections.add(edit) else app.corrections.edit(old.id, edit)
                every?.takeIf { type == TransactionType.EXPENSE }?.let { app.corrections.repeat(listOf(saved), it) }
                val fromId = old?.categoryId
                val to = categories.firstOrNull { it.id == categoryId }
                if (fromId != null && to != null) {
                    val left = app.corrections.leftIn(fromId, saved)
                    if (left.isNotEmpty()) onLeftBehind(LeftBehind(left, fromId, to.id, to.name(resources)))
                }
            }
        },
    ) {
        if (type != TransactionType.CORRECTION) {
            TypeSwitch(if (isReceived) TransactionType.INCOME else type) { new ->
                // Money that came in arrived at the account, so it is the far end of a transfer.
                if (new == TransactionType.TRANSFER && type != TransactionType.EXPENSE) { otherId = accountId; accountId = null }
                if (type == TransactionType.TRANSFER && new != TransactionType.TRANSFER) { accountId = accountId ?: otherId; otherId = null }
                type = new
            }
        }
        Column {
            KeypadAmount(amount, { amount = it }, currency) { picking = Picking.CURRENCY }
            val cost = remember(links, old) { old?.costMinor(sharesOf(links)) }
            if (type == TransactionType.EXPENSE && cost != null && cost != old?.egpMinor()) Yours(cost, Modifier.align(Alignment.CenterHorizontally))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountPick(accounts.firstOrNull { it.id == accountId }, stringResource(if (isMove) R.string.from_account else R.string.account)) { picking = Picking.ACCOUNT }
            when {
                isMove -> AccountPick(accounts.firstOrNull { it.id == otherId }, stringResource(R.string.to_account_field), isTo = true) { picking = Picking.OTHER }
                isReceived -> Pick(
                    { RoundIcon(if (type == TransactionType.REFUND) Icons.AutoMirrored.Filled.Undo else Icons.Filled.SouthWest, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.surfaceVariant) },
                    stringResource(if (type == TransactionType.REFUND) R.string.refund else R.string.income),
                ) { picking = Picking.KIND }
                else -> CategoryPick(categories.firstOrNull { it.id == categoryId }) { picking = Picking.CATEGORY }
            }
        }
        Block {
            if (!isMove) FieldLine(stringResource(if (isReceived) R.string.from_account else R.string.where), merchant, { merchant = it })
            if (type == TransactionType.REFUND) {
                val names = observe(purchaseIds) { rowsOf(purchaseIds) }.orEmpty().map { it.title(resources) }
                val category = categories.firstOrNull { it.id == categoryId && it.id != PEOPLE_ID }?.name(resources).orEmpty()
                val value = if (purchaseIds.isEmpty()) category else names.joinToString(stringResource(R.string.list_comma)) { isolate(it) }
                ValueLine(stringResource(R.string.pays_back), value) { picking = Picking.PURCHASES }
            }
            DateLine(stringResource(R.string.date), time) { time = it }
            if (type == TransactionType.EXPENSE) {
                ValueLine(stringResource(R.string.repeats), (bill?.every ?: every)?.let { stringResource(it.title) } ?: stringResource(R.string.repeats_never)) {
                    if (bill != null) openBill(bill.id) else picking = Picking.REPEAT
                }
            }
            if (messages.isNotEmpty() && !isGuess) {
                val from = messages.map { it.sender }.distinct().joinToString(stringResource(R.string.list_comma)) { isolate(it) }
                ValueLine(stringResource(R.string.message), from) { picking = Picking.MESSAGES }
            }
        }
        // A guess can only be checked against what was written.
        if (isGuess) messages.forEach { MessageText(it) }
    }

    val close = { picking = null }
    when (picking) {
        Picking.CURRENCY -> CurrencySheet(currency, close) { currency = it }
        Picking.ACCOUNT -> AccountSheet(stringResource(if (isMove) R.string.from_account else R.string.account), accounts, accountId, close) { accountId = it }
        Picking.OTHER -> AccountSheet(stringResource(R.string.to_account_field), accounts, otherId, close) { otherId = it }
        Picking.REPEAT -> PickSheet(
            stringResource(R.string.repeats), listOf<Repeat?>(null) + Repeat.entries, every,
            { stringResource(it?.title ?: R.string.repeats_never) }, close,
        ) { every = it }
        Picking.KIND -> PickSheet(
            null, listOf(TransactionType.INCOME, TransactionType.REFUND), type,
            { stringResource(if (it == TransactionType.REFUND) R.string.paying_me_back else R.string.income) }, close,
        ) { type = it; if (it == TransactionType.REFUND && purchaseIds.isEmpty()) picking = Picking.PURCHASES }
        Picking.PURCHASES -> {
            val refund = Transaction(
                old?.id ?: 0, accountId, null, amountMinor ?: 0, currency, old?.egpRateMicros?.takeIf { currency == old.currency },
                TransactionType.REFUND, merchant.trim(), categoryId, time, TransactionState.CONFIRMED,
            )
            PaybackSheet(listOf(refund), purchaseIds.toSet(), close, { categoryId = it; purchaseIds = emptyList() }) { purchaseIds = it.toList() }
        }
        Picking.CATEGORY -> CategorySheet(categories, categoryId, close) { categoryId = it }
        Picking.MESSAGES -> Sheet(close, stringResource(R.string.message)) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) { messages.forEach { MessageText(it) } }
        }
        null -> {}
    }
}

/** What the form is asking for in a sheet. */
private enum class Picking { CURRENCY, ACCOUNT, OTHER, KIND, CATEGORY, PURCHASES, REPEAT, MESSAGES }

private fun Transaction.toEdit(purchaseIds: Set<Long>) =
    Edit(amountMinor, currency, type, accountId, otherAccountId, merchant.orEmpty(), categoryId, time, purchaseIds)

/** The kinds of transaction side by side, the picked one raised. */
@Composable
private fun TypeSwitch(selected: TransactionType, onPick: (TransactionType) -> Unit) =
    Segments(TYPES.map { (type, name) -> type to stringResource(name) }, selected, onPick)

@Composable
fun CurrencySheet(selected: String, onClose: () -> Unit, onPick: (String) -> Unit) =
    PickSheet(stringResource(R.string.currency), (listOf(selected) + CURRENCIES).distinct(), selected, { it }, onClose, onPick)

/** The accounts something can be paid from, or none. */
@Composable
fun AccountSheet(title: String, accounts: List<Account>, selected: Long?, onClose: () -> Unit, onPick: (Long?) -> Unit) {
    val resources = LocalContext.current.resources
    PickSheet(
        title, listOf<Account?>(null) + accounts.filter { it.type != AccountType.GOLD }, accounts.firstOrNull { it.id == selected },
        { it?.label(resources) ?: stringResource(R.string.unknown_account) }, onClose,
    ) { onPick(it?.id) }
}

/** One of the two things a payment is mostly about, as a card of its own. */
@Composable
private fun RowScope.Pick(icon: @Composable () -> Unit, name: String, onClick: () -> Unit) = Column(
    Modifier.weight(1f).fillMaxHeight().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface)
        .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    icon()
    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
fun RowScope.AccountPick(account: Account?, label: String, isTo: Boolean = false, onClick: () -> Unit) = Pick(
    {
        RoundIcon(
            if (isTo) Icons.AutoMirrored.Filled.ArrowForward else account?.type?.look()?.icon ?: Icons.Filled.QuestionMark,
            MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.surfaceVariant,
        )
    },
    account?.label(LocalContext.current.resources) ?: label, onClick,
)

@Composable
fun RowScope.CategoryPick(category: Category?, onClick: () -> Unit) = Pick(
    { if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.QuestionMark, soft, MaterialTheme.colorScheme.surfaceVariant) },
    category?.name(LocalContext.current.resources) ?: stringResource(R.string.category), onClick,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateLine(label: String, time: Long, onTime: (Long) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val old = Instant.ofEpochMilli(time).atZone(zone)
    ValueLine(label, formatDay(old.toLocalDate(), locale, LocalContext.current.resources)) { isOpen = true }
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

/** A bank's own words, which can be copied, under who sent them and when. */
@Composable
private fun MessageText(message: Message) = Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val day = formatDay(localDate(message.sentAt ?: message.arrivedAt), locale, LocalContext.current.resources)
    Detail("${isolate(message.sender)}  $day")
    SelectionContainer { Text(message.text, Modifier.fillMaxWidth(), style = messageStyle, color = soft) }
}

@Composable
private fun Menu(row: TransactionRow, messages: List<Message>, change: (suspend () -> Unit) -> Unit, merge: (Long, Long) -> Unit) {
    val app = LocalApp.current
    val id = row.transaction.id
    var isOpen by remember { mutableStateOf(false) }
    var isMerging by remember { mutableStateOf(false) }

    IconButton({ isOpen = true }) { Icon(Icons.Filled.MoreHoriz, stringResource(R.string.more)) }
    if (isOpen) {
        Sheet({ isOpen = false }) { close ->
            @Composable
            fun item(name: Int, onClick: () -> Unit) = Option(stringResource(name), { close(onClick) })

            when (row.transaction.state) {
                TransactionState.DISMISSED -> item(R.string.restore_transaction) { change { app.corrections.restore(id) } }
                TransactionState.NEEDS_CHECK -> item(R.string.not_a_payment) { change { app.corrections.dismiss(listOf(id)) } }
                else -> item(R.string.did_not_happen) { change { app.corrections.dismiss(listOf(id)) } }
            }
            if (messages.size > 1) item(R.string.split) { change { app.corrections.split(id) } }
            item(R.string.merge_with) { isMerging = true }
        }
    }
    if (isMerging) {
        MergeSheet(row, { isMerging = false }) { other ->
            // Of one purchase in dollars and in pounds, the pounds are what left the account.
            val keep = if (other.transaction.currency == "EGP" && row.transaction.currency != "EGP") other else row
            merge(keep.transaction.id, (if (keep === row) other else row).transaction.id)
        }
    }
}

@Composable
private fun MergeSheet(row: TransactionRow, onClose: () -> Unit, onPick: (TransactionRow) -> Unit) {
    val near = observe { allRows() }.orEmpty().filter {
        it.transaction.id != row.transaction.id && it.transaction.state != TransactionState.DISMISSED &&
            abs(it.transaction.time - row.transaction.time) <= NEAR.toMillis()
    }.sortedBy { abs(it.transaction.time - row.transaction.time) }
    Sheet(onClose, stringResource(R.string.merge_with)) { close ->
        if (near.isEmpty()) Text(stringResource(R.string.nothing_found), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = soft)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(near, key = { it.transaction.id }) {
                TransactionLine(it, Modifier.padding(horizontal = 8.dp), isSameDay = false, onClick = { close { onPick(it) } })
            }
        }
    }
}

private val NEAR: Duration = Duration.ofDays(5)
