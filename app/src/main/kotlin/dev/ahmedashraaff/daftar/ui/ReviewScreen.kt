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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import dev.ahmedashraaff.daftar.data.PEOPLE_ID
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.toAskAbout
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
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
    val undo = stringResource(R.string.undo)
    val rows = observe { toReview() }
    val received = observe { moneyIn() }
    val currencies = observe { foreignCurrencies() }
    val rates = observe { rates() }
    val unmatched = observe { unmatchedRefunds(PEOPLE_ID) }
    // The money back that the sheet asks about.
    var matching by remember { mutableStateOf<List<TransactionRow>?>(null) }

    /** Does what was answered about [some], and offers to put them back the way they were. */
    fun answer(name: Int, some: List<TransactionRow>, work: suspend DaftarApp.() -> Unit) {
        scope.launch {
            withContext(NonCancellable) {
                app.work()
                some.forEach { app.notifications.cancelReview(it.transaction.id) }
                app.checkBudgets()
            }
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(resources.getString(name), undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                app.change { corrections.putBack(some.map { it.transaction }) }
            }
        }
    }
    fun dismiss(some: List<TransactionRow>) = answer(R.string.not_a_payment, some) { corrections.dismiss(some.map { it.transaction.id }) }

    Page(stringResource(R.string.review), snackbar = snackbar) { padding ->
        if (rows == null || received == null || currencies == null || rates == null || unmatched == null) return@Page
        val byId = rows.associateBy { it.transaction.id }
        val asked = remember(received) { received.toAskAbout() }.map { all -> all.mapNotNull { byId[it.id] } }.filter { it.isNotEmpty() }
        val (unchecked, counted) = (rows - asked.flatten().toSet() - unmatched.toSet()).partition { it.transaction.state == TransactionState.NEEDS_CHECK }
        val (doubles, guesses) = unchecked.partition { it.transaction.duplicateOfId != null }
        val (old, new) = guesses.partition { it.isHistory }
        val unpriced = currencies - rates.map { it.currency }.toSet()
        if (rows.isEmpty() && unpriced.isEmpty() && unmatched.isEmpty()) return@Page Nothing()
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(doubles, key = { it.transaction.id }) { Double(it, open) }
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
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { open(Screen.edit(one.transaction.id)) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val style = MaterialTheme.typography.bodyMedium
                    Text(formatDay(localDate(one.transaction.time), locale, resources), style = style, color = soft)
                    val from = one.sender?.let { senderName(it) } ?: one.accountsText(resources).orEmpty()
                    Text(isolate(from), Modifier.weight(1f), style = style, color = soft, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Answers(R.string.same_payment, { settle(true) }, R.string.different_payments) { settle(false) }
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
