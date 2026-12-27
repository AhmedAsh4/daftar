package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.BillQuestion
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.PEOPLE_ID
import dev.ahmedashraaff.daftar.data.Repeat
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.Undo
import dev.ahmedashraaff.daftar.data.billQuestions
import dev.ahmedashraaff.daftar.data.noon
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.toAskAbout
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything Daftar is not sure of, one card for each question, answered with a button. */
@Composable
fun ReviewScreen(open: (String) -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val rows = observe { toReview() }
    val received = observe { moneyIn() }
    val currencies = observe { foreignCurrencies() }
    val rates = observe { rates() }
    // A file can bring years of old money back, which nobody wants to be asked about one by one.
    val unmatched = observe { unmatchedRefunds(PEOPLE_ID) }?.let { all -> remember(all) { all.filter { it.transaction.id !in app.imports } } }
    // The money back that the sheet asks about.
    var matching by remember { mutableStateOf<List<TransactionRow>?>(null) }
    val aboutBills = billQuestions()
    val categories = observe { categories() }.orEmpty()
    val accounts = observe { accounts() }.orEmpty().map { it.account }

    /** Does what was answered about [some], and offers to put them back the way they were. */
    fun answer(name: Int, some: List<TransactionRow>, work: suspend DaftarApp.() -> Unit) {
        scope.launch {
            withContext(NonCancellable) {
                app.work()
                some.forEach { app.notifications.cancelReview(it.transaction.id) }
                app.checkBudgets()
            }
            snackbar.offerUndo(resources, name) { app.change { corrections.putBack(some.map { it.transaction }) } }
        }
    }

    /** The same for what was answered about a bill. */
    fun answerBill(name: Int, work: suspend DaftarApp.() -> Undo) {
        scope.launch {
            val undo = withContext(NonCancellable) { app.work().also { app.checkBudgets() } }
            snackbar.offerUndo(resources, name) { app.change { undo() } }
        }
    }
    fun dismiss(some: List<TransactionRow>) = answer(R.string.not_a_payment, some) { corrections.dismiss(some.map { it.transaction.id }) }

    Page(stringResource(R.string.review), snackbar = snackbar) { padding ->
        if (rows == null || received == null || currencies == null || rates == null || unmatched == null || aboutBills == null) return@Page
        val byId = rows.associateBy { it.transaction.id }
        val asked = remember(received) { received.toAskAbout() }.map { all -> all.mapNotNull { byId[it.id] } }.filter { it.isNotEmpty() }
        val (unchecked, counted) = (rows - asked.flatten().toSet() - unmatched.toSet()).partition { it.transaction.state == TransactionState.NEEDS_CHECK }
        val (doubles, guesses) = unchecked.partition { it.transaction.duplicateOfId != null }
        val (old, new) = guesses.partition { it.isHistory }
        val unpriced = currencies - rates.map { it.currency }.toSet()
        if (rows.isEmpty() && unpriced.isEmpty() && unmatched.isEmpty() && aboutBills.isEmpty()) return@Page Nothing()
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(doubles, key = { it.transaction.id }) { Double(it, open) }
            items(aboutBills, key = { it.key }) { AboutBill(it, categories, accounts, open, ::answerBill) }
            items(asked, key = { "received ${it.last().transaction.id}" }) { some ->
                Received(some, open) { isPaidBack ->
                    if (isPaidBack) matching = some
                    else answer(R.string.income, some) { corrections.settleReceived(some.first().transaction.id, isPaidBack = false) }
                }
            }
            items(new, key = { it.transaction.id }) { row -> Guess(row, open, { dismiss(listOf(row)) }) { name, work -> answer(name, listOf(row), work) } }
            items(old.groupBy { it.sender.orEmpty() }.toList(), key = { "sender ${it.first}" }) { (sender, found) ->
                Group(stringResource(R.string.found_in_history), isolate(senderName(sender)), found, open) {
                    Answers(R.string.add_all, {
                        app.change { corrections.accept(found.map { it.transaction.id }); found.forEach { notifications.cancelReview(it.transaction.id) } }
                    }, R.string.none_are_payments) { dismiss(found) }
                }
            }
            items(unpriced, key = { "rate $it" }) { currency ->
                Card(stringResource(R.string.no_rate_for, currencyName(currency, resources))) { Answers(R.string.exchange_rates, { open(Screen.RATES) }) }
            }
            if (unmatched.isNotEmpty()) {
                item(key = "unmatched") {
                    Card(stringResource(R.string.what_was_paid_back)) { Rows(unmatched, atFirst = 3) { matching = listOf(it) } }
                }
            }
            if (counted.isNotEmpty()) {
                item(key = "counted") {
                    Counted(counted, open) { answer(R.string.confirm_all, counted) { corrections.confirm(counted.map { it.transaction.id }) } }
                }
            }
        }
    }
    matching?.let { some ->
        val ids = some.map { it.transaction.id }
        PaybackSheet(
            some.map { it.transaction }, emptySet(), { matching = null },
            onCategory = { answer(R.string.refund, some) { corrections.repay(ids, emptySet(), it) } },
        ) { answer(R.string.refund, some) { corrections.repay(ids, it) } }
    }
}

/** Saves a change that should finish even if the user leaves the screen. */
fun DaftarApp.change(block: suspend DaftarApp.() -> Unit) {
    scope.launch { block(); checkBudgets() }
}

@Composable
private fun Nothing() = Centered {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Filled.CheckCircle, null, Modifier.size(40.dp), tint = soft)
        Text(stringResource(R.string.nothing_to_review), color = soft)
    }
}

/** One question with what it is about. */
@Composable
private fun Card(question: String, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).padding(vertical = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(question, Modifier.padding(horizontal = 18.dp).semantics { heading() }, style = MaterialTheme.typography.bodyMedium, color = soft)
    content()
}

/** Who and how much, which open the whole form. */
@Composable
private fun Subject(name: String, amount: String, color: Color = Color.Unspecified, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp)
    Text(name, Modifier.weight(1f).alignByBaseline(), style = style)
    Text(amount, Modifier.alignByBaseline(), style = style, color = color, maxLines = 1)
}

@Composable
private fun Answers(first: Int, onFirst: () -> Unit, second: Int? = null, onSecond: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Answer(stringResource(first), onFirst, Modifier.weight(1f), isFirst = true)
        if (second != null) Answer(stringResource(second), onSecond, Modifier.weight(1f))
    }

@Composable
private fun Double(row: TransactionRow, open: (String) -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val id = row.transaction.id
    val original = observe(id) { row(row.transaction.duplicateOfId ?: 0) }
    fun settle(isSame: Boolean) {
        app.notifications.cancelReview(id)
        app.change { corrections.settleDuplicate(id, isSame) }
    }
    Card(stringResource(R.string.is_this_the_same)) {
        Subject(row.title(resources), formatMoney(row.transaction.amountMinor, row.transaction.currency)) { open(Screen.edit(id)) }
        Column(Modifier.padding(horizontal = 18.dp)) {
            listOfNotNull(original, row).forEach { one ->
                val from = one.sender?.let { senderName(it) } ?: one.accountsText(resources).orEmpty()
                Fact(formatDay(localDate(one.transaction.time), locale, resources), isolate(from)) { open(Screen.edit(one.transaction.id)) }
            }
        }
        Answers(R.string.same_payment, { settle(true) }, R.string.different_payments) { settle(false) }
    }
}

/** A small line under a question, which helps to answer it. */
@Composable
private fun Fact(start: String, end: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val style = MaterialTheme.typography.bodyMedium
    Text(start, style = style, color = soft)
    Text(end, Modifier.weight(1f), style = style, color = soft, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** What only the user can say about their bills. Null until everything it takes has been read. */
@Composable
fun billQuestions(): List<BillQuestion>? {
    val today = LocalDate.now()
    val plans = observe { plans() }
    val spent = observe(today) { spentSince(today.minusDays(BILLS_LOOK_BACK).noon()) }
    val refusals = observe { billRefusals() }
    val oneOffs = observe { oneOffMerchants() }
    if (plans == null || spent == null || refusals == null || oneOffs == null) return null
    return remember(plans, spent, refusals, oneOffs, today) { billQuestions(plans, spent, refusals.toSet(), oneOffs.toSet(), today) }
}

/** Long enough to see the same payment three months running. */
private const val BILLS_LOOK_BACK = 120L

private val BillQuestion.key get() = when (this) {
    is BillQuestion.IsThisIt -> "bill ${plan.bill.id} $day ${transaction.id}"
    is BillQuestion.IsItPaid -> "bill ${plan.bill.id} $day"
    is BillQuestion.DoesItRepeat -> "repeats ${payments.first().id}"
}

@Composable
private fun AboutBill(question: BillQuestion, categories: List<Category>, accounts: List<Account>, open: (String) -> Unit, onAnswer: DoAndTell) {
    val resources = LocalContext.current.resources
    fun nameOf(bill: Bill) = isolate(bill.label(categories.firstOrNull { it.id == bill.categoryId }, resources))
    val facts = Modifier.padding(horizontal = 18.dp)
    when (question) {
        is BillQuestion.IsThisIt -> {
            val bill = question.plan.bill
            val payment = question.transaction
            fun settle(isIt: Boolean) = onAnswer(if (isIt) R.string.paid else R.string.no) {
                corrections.settleBill(bill.id, question.day, payment.id, isIt).also { if (isIt) notifications.cancelReview(payment.id) }
            }
            Card(stringResource(R.string.is_this_your_bill, nameOf(bill))) {
                Subject(payment.merchant?.let(::isolate) ?: stringResource(R.string.spending), formatMoney(payment.amountMinor, payment.currency)) { open(Screen.edit(payment.id)) }
                Column(facts) {
                    Fact(stringResource(R.string.due_day, formatWeekday(question.day, locale)), formatBill(question.plan)) { open(Screen.bill(bill.id)) }
                    Fact(formatDay(localDate(payment.time), locale, resources), formatMoney(payment.amountMinor, payment.currency)) { open(Screen.edit(payment.id)) }
                }
                Answers(R.string.yes, { settle(true) }, R.string.no) { settle(false) }
            }
        }
        is BillQuestion.IsItPaid -> {
            val bill = question.plan.bill
            Card(stringResource(if (bill.onDay == OnDay.WAIT) R.string.no_message_came else R.string.did_you_pay_it)) {
                Subject(nameOf(bill), formatBill(question.plan)) { open(Screen.bill(bill.id)) }
                Column(facts) {
                    Fact(stringResource(R.string.due_day, formatWeekday(question.day, locale)), accounts.firstOrNull { it.id == bill.accountId }?.label(resources).orEmpty()) { open(Screen.bill(bill.id)) }
                }
                Answers(R.string.yes, {
                    onAnswer(R.string.paid) { corrections.payBill(bill.id, question.day).also { notifications.cancelBill(bill.id) } }
                }, R.string.not_yet) { onAnswer(R.string.not_yet) { corrections.notYet(bill.id).also { notifications.cancelBill(bill.id) } } }
            }
        }
        is BillQuestion.DoesItRepeat -> {
            val last = question.payments.first()
            Card(stringResource(R.string.does_it_repeat)) {
                Subject(isolate(last.merchant.orEmpty()), formatMoney(last.amountMinor, last.currency)) { open(Screen.edit(last.id)) }
                Column(facts) {
                    question.payments.forEach { Fact(formatDay(localDate(it.time), locale, resources), formatMoney(it.amountMinor, it.currency)) { open(Screen.edit(it.id)) } }
                }
                Answers(R.string.yes, {
                    onAnswer(R.string.every_month) {
                        val id = corrections.repeat(question.payments.map { it.id }, Repeat.MONTH)
                        suspend { if (id != null) corrections.removeBill(id) }
                    }
                }, R.string.no) { onAnswer(R.string.no) { corrections.isOneOff(last.merchant.orEmpty()) } }
            }
        }
    }
}

/** All money from one person, because one answer settles it. */
@Composable
private fun Received(rows: List<TransactionRow>, open: (String) -> Unit, onAnswer: (isPaidBack: Boolean) -> Unit) {
    val first = rows.first()
    val question = stringResource(R.string.paid_back_or_income)
    val name = first.title(LocalContext.current.resources)

    @Composable
    fun Both() = Answers(R.string.paying_me_back, { onAnswer(true) }, R.string.income) { onAnswer(false) }

    if (rows.size > 1) return Group(question, isolate(name), rows, open) { Both() }
    Card(question) {
        Subject(name, formatMoney(first.transaction.amountMinor, first.transaction.currency, "+"), DaftarTheme.semantic.income) { open(Screen.edit(first.transaction.id)) }
        Both()
    }
}

/** A message that reads like a payment. When it was not one, the card asks what it was. */
@Composable
private fun Guess(
    row: TransactionRow,
    open: (String) -> Unit,
    onDismiss: () -> Unit,
    onAnswer: (name: Int, work: suspend DaftarApp.() -> Unit) -> Unit,
) {
    val app = LocalApp.current
    val transaction = row.transaction
    val id = transaction.id
    var isNo by rememberSaveable { mutableStateOf(false) }
    Card(stringResource(if (isNo) R.string.what_was_it else R.string.was_it_a_payment)) {
        val isIn = transaction.type == TransactionType.INCOME || transaction.type == TransactionType.REFUND
        Subject(
            row.title(LocalContext.current.resources), formatMoney(transaction.amountMinor, transaction.currency, if (isIn) "+" else ""),
            if (isIn) DaftarTheme.semantic.income else Color.Unspecified,
        ) { open(Screen.edit(id)) }
        if (isNo) {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Answer(stringResource(R.string.not_a_payment), onDismiss, Modifier.fillMaxWidth())
                Answer(stringResource(R.string.moved_between_accounts), {
                    onAnswer(R.string.moved_between_accounts) { corrections.makeTransfer(id, toAccountId = null) }
                }, Modifier.fillMaxWidth())
                Answer(stringResource(R.string.cash_withdrawal), { onAnswer(R.string.cash_withdrawal) { corrections.makeWithdrawal(id) } }, Modifier.fillMaxWidth())
            }
        } else {
            Original(row)
            Answers(R.string.yes, {
                // Without an amount there is nothing to count yet.
                if (transaction.amountMinor <= 0) open(Screen.edit(id))
                else app.change { corrections.accept(listOf(id)); notifications.cancelReview(id) }
            }, R.string.no) { isNo = true }
        }
    }
}

/** Several transactions under one name, closed until tapped. */
@Composable
private fun Group(question: String, title: String, rows: List<TransactionRow>, open: (String) -> Unit, answers: @Composable () -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Card(question) {
        Subject(title, pluralStringResource(R.plurals.payments, rows.size, rows.size.toString())) { isOpen = !isOpen }
        if (isOpen) Rows(rows) { open(Screen.edit(it.transaction.id)) }
        answers()
    }
}

/** What is counted already, to look over. */
@Composable
private fun Counted(rows: List<TransactionRow>, open: (String) -> Unit, onConfirm: () -> Unit) = Card(stringResource(R.string.already_counted)) {
    Rows(rows, atFirst = 3) { open(Screen.edit(it.transaction.id)) }
    Answers(R.string.confirm_all, onConfirm)
}

/** The rows of a card, more of them with each tap, because a card is made whole however long it is. */
@Composable
private fun Rows(rows: List<TransactionRow>, atFirst: Int = 10, onClick: (TransactionRow) -> Unit) {
    var count by rememberSaveable { mutableIntStateOf(atFirst) }
    Column {
        rows.take(count).forEach { row -> TransactionLine(row, isSameDay = false, onClick = { onClick(row) }) }
        if (rows.size > count) Line(stringResource(R.string.more_of_them, isolate((rows.size - count).toString())), color = soft, onClick = { count += 20 })
    }
}

/** What the message said, because a guess cannot be judged without it. */
@Composable
private fun Original(row: TransactionRow) {
    val text = row.text ?: return
    var isWhole by rememberSaveable { mutableStateOf(false) }
    Text(
        text, Modifier.fillMaxWidth().clickable { isWhole = !isWhole }.padding(horizontal = 18.dp),
        style = messageStyle.copy(fontSize = 14.sp, lineHeight = 20.sp), color = soft,
        maxLines = if (isWhole) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
    )
}

/** An app's own name instead of its package. SMS senders are already readable. */
@Composable
fun senderName(sender: String): String {
    val packages = LocalContext.current.packageManager
    return remember(sender) {
        if ('.' !in sender) return@remember sender
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(sender, 0)).toString() }.getOrDefault(sender)
    }
}
