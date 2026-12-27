package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.BillPlan
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.Repeat
import dev.ahmedashraaff.daftar.data.Undo
import dev.ahmedashraaff.daftar.data.coming
import dev.ahmedashraaff.daftar.data.dueMinor
import dev.ahmedashraaff.daftar.data.noon
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.usualOnDay
import dev.ahmedashraaff.daftar.notify.BillWorker
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import java.time.LocalDate

/** Does something from a screen that is about to close, says what was done and offers to take it back. */
typealias DoAndTell = (said: Int, work: suspend DaftarApp.() -> Undo) -> Unit

private const val DAYS_AHEAD = 30L
private const val MOST_PAYMENTS = 480L

/** Everything that repeats, the next payment first. */
@Composable
fun BillsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val plans = observe { plans() }
    val categories = observe { categories() }
    val rates = observe { rates() }
    Page(stringResource(R.string.bills), onBack, { PlusButton { open(Screen.bill(0)) } }) { padding ->
        if (plans == null || categories == null || rates == null) return@Page
        if (plans.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_bills), color = soft) }
        val coming = plans.coming()
        val over = plans - coming.toSet()
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.next_30_days), style = MaterialTheme.typography.bodyMedium, color = soft)
                Money(plans.dueMinor(LocalDate.now().plusDays(DAYS_AHEAD), rates.associate { it.currency to it.egpRateMicros }), style = MaterialTheme.typography.displaySmall)
            }
            if (coming.isNotEmpty()) Block { coming.forEach { BillLine(it, categories) { open(Screen.bill(it.bill.id)) } } }
            if (over.isNotEmpty()) Block { over.forEach { BillLine(it, categories) { open(Screen.bill(it.bill.id)) } } }
        }
    }
}

/** One bill with its next day. [color] is of the amount, which is softer where it stands among real payments. */
@Composable
fun BillLine(plan: BillPlan, categories: List<Category>, color: Color = Color.Unspecified, onClick: (() -> Unit)?) {
    val resources = LocalContext.current.resources
    val category = categories.firstOrNull { it.id == plan.bill.categoryId }
    val next = plan.next
    val isLate = next != null && next < LocalDate.now()
    val day = next?.let { if (isLate) stringResource(R.string.due_day, formatWeekday(it, locale)) else formatDay(it, locale, resources) }
    val left = plan.left
    val detail = when {
        day == null -> stringResource(R.string.paid_off)
        left == null -> day
        else -> stringResource(R.string.next_and_left, day, pluralStringResource(R.plurals.payments_left_short, left, left.toString()))
    }
    Line(
        isolate(plan.bill.label(category, resources)), detail = detail, detailColor = if (isLate) DaftarTheme.semantic.pending else soft,
        icon = { if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.Autorenew, soft) },
        inset = 16.dp, onClick = onClick,
    ) { Text(formatBill(plan), style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1) }
}

/** "640", or "≈ 640" for a bill that is never quite the same. */
fun formatBill(plan: BillPlan): String =
    formatMoney(plan.bill.amountMinor, plan.bill.currency, sign = if (plan.isVarying) "≈ " else "")

@Composable
fun BillScreen(id: Long, open: (String) -> Unit, doAndTell: DoAndTell, onBack: () -> Unit) {
    val accounts = observe { accounts() }?.map { it.account } ?: return
    val categories = observe { categories() } ?: return
    val plans = observe { plans() } ?: return
    val old = plans.firstOrNull { it.bill.id == id }
    if (id != 0L && old == null) return Missing(onBack)
    BillForm(old, accounts, categories, open, doAndTell, onBack)
}

/** The form of a payment, for one that comes again. */
@Composable
private fun BillForm(
    plan: BillPlan?,
    accounts: List<Account>,
    categories: List<Category>,
    open: (String) -> Unit,
    doAndTell: DoAndTell,
    onBack: () -> Unit,
) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val once = rememberOnce()
    val old = plan?.bill
    val cash = accounts.firstOrNull { it.type == AccountType.CASH }?.id
    val firstNext = plan?.next ?: LocalDate.now().plusDays(1)

    var currency by rememberSaveable { mutableStateOf(old?.currency ?: "EGP") }
    var amount by rememberSaveable { mutableStateOf(old?.let { writeAmount(it.amountMinor, it.currency) }.orEmpty()) }
    var accountId by rememberSaveable { mutableStateOf(if (old == null) cash else old.accountId) }
    var categoryId by rememberSaveable { mutableStateOf(old?.categoryId) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var next by rememberSaveable { mutableStateOf(firstNext.noon()) }
    var every by rememberSaveable { mutableStateOf(old?.every ?: Repeat.MONTH) }
    var left by rememberSaveable { mutableStateOf(plan?.left) }
    var onDay by rememberSaveable { mutableStateOf(old?.onDay ?: usualOnDay(accounts.firstOrNull { it.id == cash }?.type)) }
    var isReminded by rememberSaveable { mutableStateOf(old?.isReminded == true) }
    var picking by remember { mutableStateOf<BillPicking?>(null) }
    var isLeaving by remember { mutableStateOf(false) }

    val amountMinor = readAmount(amount, currency)?.takeIf { it > 0 }
    val bill = amountMinor?.let {
        val same = (old ?: Bill(name = "", amountMinor = it, firstDay = 0)).copy(
            name = name.trim(), amountMinor = it, currency = currency, accountId = accountId, categoryId = categoryId,
            every = every, onDay = onDay, isReminded = isReminded,
        )
        val day = localDate(next)
        // Only other days start a new count. Otherwise a bill from the 31st would forget its day in February.
        if (old != null && day == firstNext && every == old.every && left == plan.left) same
        else same.copy(firstDay = day.toEpochDay(), payments = left, settledUntil = day.toEpochDay(), askAgainOn = 0, toldAbout = 0)
    }
    val isChanged = if (old == null) amount.isNotBlank() || name.isNotBlank() else bill != old
    val leave = { if (isChanged) isLeaving = true else onBack() }
    BackHandler(isChanged) { leave() }
    if (isLeaving) Ask(stringResource(R.string.discard_changes), stringResource(R.string.discard), onBack) { isLeaving = false }

    FormPage(
        title = "",
        isForm = true,
        onBack = leave,
        actions = { if (plan != null) BillMenu(plan) { said, work -> once { doAndTell(said, work); onBack() } } },
        button = stringResource(R.string.save),
        isButtonOn = bill != null && (name.isNotBlank() || old?.name == ""),
        onButton = {
            if (bill != null) once { app.change { corrections.save(bill); BillWorker.lookAtNow(this) }; onBack() }
        },
    ) {
        KeypadAmount(amount, { amount = it }, currency, isAbout = plan?.isVarying == true) { picking = BillPicking.CURRENCY }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountPick(accounts.firstOrNull { it.id == accountId }, stringResource(R.string.account)) { picking = BillPicking.ACCOUNT }
            CategoryPick(categories.firstOrNull { it.id == categoryId }) { picking = BillPicking.CATEGORY }
        }
        Block {
            FieldLine(stringResource(R.string.name), name, { name = it })
            DateLine(stringResource(R.string.next_payment), next) { next = it }
            ValueLine(stringResource(R.string.repeats), stringResource(every.title)) { picking = BillPicking.EVERY }
            ValueLine(
                stringResource(R.string.ends),
                left?.let { if (it == 0) stringResource(R.string.paid_off) else pluralStringResource(R.plurals.payments_left, it, it.toString()) }
                    ?: stringResource(R.string.no_end),
            ) { picking = BillPicking.ENDS }
            ValueLine(stringResource(R.string.on_the_day), stringResource(onDay.title)) { picking = BillPicking.ON_DAY }
            Toggle(stringResource(R.string.remind_day_before), isReminded) { isReminded = it }
        }
        if (plan != null && plan.history.isNotEmpty()) {
            Column {
                Heading(stringResource(R.string.past_payments), side = 4.dp)
                Block {
                    plan.history.forEach { paid ->
                        val on = paid.time?.let(::localDate) ?: LocalDate.ofEpochDay(paid.payment.day)
                        Line(formatDay(on, locale, resources), color = soft, onClick = { open(Screen.edit(paid.payment.transactionId!!)) }) {
                            Money(paid.amountMinor ?: 0, plan.bill.currency)
                        }
                    }
                }
            }
        }
    }

    val close = { picking = null }
    when (picking) {
        BillPicking.CURRENCY -> CurrencySheet(currency, close) { currency = it }
        BillPicking.ACCOUNT -> AccountSheet(stringResource(R.string.account), accounts, accountId, close) {
            accountId = it
            if (onDay != OnDay.ASK) onDay = usualOnDay(accounts.firstOrNull { one -> one.id == it }?.type)
        }
        BillPicking.CATEGORY -> CategorySheet(categories, categoryId, close) { categoryId = it }
        BillPicking.EVERY -> PickSheet(stringResource(R.string.repeats), Repeat.entries, every, { stringResource(it.title) }, close) { every = it }
        BillPicking.ENDS -> Sheet(close, stringResource(R.string.ends)) { closed ->
            Option(stringResource(R.string.no_end), { closed { left = null } }, isPicked = left == null)
            Option(stringResource(R.string.after_payments), { closed { picking = BillPicking.HOW_MANY } }, isPicked = left != null)
        }
        // The keypad types amounts, so one payment stands for one pound.
        BillPicking.HOW_MANY -> NumberSheet(
            stringResource(R.string.how_many_left), left?.takeIf { it > 0 }?.let { it * 100L }, isGood = { it % 100 == 0L && it / 100 in 1..MOST_PAYMENTS }, onClose = close,
        ) { left = (it / 100).toInt() }
        BillPicking.ON_DAY -> PickSheet(stringResource(R.string.on_the_day), OnDay.entries, onDay, { stringResource(it.title) }, close) { onDay = it }
        null -> {}
    }
}

private enum class BillPicking { CURRENCY, ACCOUNT, CATEGORY, EVERY, ENDS, HOW_MANY, ON_DAY }

val Repeat.title get() = when (this) {
    Repeat.WEEK -> R.string.every_week
    Repeat.MONTH -> R.string.every_month
    Repeat.QUARTER -> R.string.every_3_months
    Repeat.YEAR -> R.string.every_year
}

private val OnDay.title get() = when (this) {
    OnDay.WRITE -> R.string.write_it_down
    OnDay.WAIT -> R.string.wait_for_the_bank
    OnDay.ASK -> R.string.ask_me
}

@Composable
private fun BillMenu(plan: BillPlan, onPick: DoAndTell) {
    val id = plan.bill.id
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) { Icon(Icons.Filled.MoreHoriz, stringResource(R.string.more)) }
    if (!isOpen) return
    Sheet({ isOpen = false }) { close ->
        if (plan.next != null) {
            Option(stringResource(R.string.paid), { close { onPick(R.string.paid) { corrections.payBill(id) } } })
            Option(stringResource(R.string.skip_this_time), { close { onPick(R.string.skipped) { corrections.skipBill(id) } } })
        }
        Option(stringResource(R.string.remove), { close { onPick(R.string.removed) { corrections.removeBill(id) } } })
    }
}
