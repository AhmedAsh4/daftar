package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.toAskAbout
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(open: (String) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val dismissed = stringResource(R.string.not_a_payment)
    val undo = stringResource(R.string.undo)
    val rows = observe { toReview() }
    val received = observe { moneyIn() }
    val unsure = observe { unsureSenders() }.orEmpty().sumOf { it.count }
    var isConfirmingAll by remember { mutableStateOf(false) }

    fun dismiss(some: List<TransactionRow>) {
        scope.launch {
            app.corrections.dismiss(some.map { it.transaction.id })
            some.forEach { app.notifications.cancelReview(it.transaction.id) }
            if (snackbar.showSnackbar(dismissed, undo) == SnackbarResult.ActionPerformed) {
                app.corrections.putBack(some.map { it.transaction })
            }
        }
    }

    Page(stringResource(R.string.review), snackbar = snackbar) { padding ->
        if (rows == null || received == null) return@Page
        val byId = rows.associateBy { it.transaction.id }
        val asked = remember(received) { received.toAskAbout() }.map { all -> all.mapNotNull { byId[it.id] } }.filter { it.isNotEmpty() }
        val (unchecked, counted) = (rows - asked.flatten().toSet()).partition { it.transaction.state == TransactionState.NEEDS_CHECK }
        val (doubles, guesses) = unchecked.partition { it.transaction.duplicateOfId != null }
        val (old, new) = guesses.partition { it.isHistory }
        if (isConfirmingAll) {
            Ask(stringResource(R.string.confirm_all_question, counted.size.toString()), stringResource(R.string.correct), {
                app.change { corrections.confirm(counted.map { it.transaction.id }); counted.forEach { notifications.cancelReview(it.transaction.id) } }
            }) { isConfirmingAll = false }
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (rows.isEmpty()) {
                item { Text(stringResource(R.string.nothing_to_review), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            if (doubles.isNotEmpty()) {
                item { Heading(stringResource(R.string.is_this_the_same)) }
                items(doubles, key = { it.transaction.id }) { Double(it, open) }
            }
            if (asked.isNotEmpty()) {
                item { Heading(stringResource(R.string.paid_back_or_income)) }
                items(asked, key = { "received ${it.last().transaction.id}" }) { Received(it, open) }
            }
            if (new.isNotEmpty()) {
                item { Heading(stringResource(R.string.looks_like_payments)) }
                items(new, key = { it.transaction.id }) { row ->
                    TransactionLine(row, onClick = { open(Screen.edit(row.transaction.id)) }) {
                        NotSpending(row) { dismiss(listOf(row)) }
                    }
                    Original(row)
                }
            }
            if (old.isNotEmpty()) {
                item { Heading(stringResource(R.string.found_in_history)) }
                items(old.groupBy { it.sender.orEmpty() }.toList(), key = { "sender ${it.first}" }) { (sender, found) ->
                    Group(isolate(senderName(sender)), found, open) {
                        Actions(R.string.add_all, {
                            app.change { corrections.accept(found.map { it.transaction.id }); found.forEach { notifications.cancelReview(it.transaction.id) } }
                        }, R.string.none_are_payments) { dismiss(found) }
                    }
                }
            }
            if (unsure > 0) {
                item {
                    Line(stringResource(R.string.other_messages_with_amounts), onClick = { open(Screen.messages(Outcome.UNSURE)) }) {
                        Text(unsure.toString(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            item { Line(stringResource(R.string.ignored_messages), onClick = { open(Screen.messages(Outcome.IGNORED)) }) }
            if (counted.isNotEmpty()) {
                item {
                    Row {
                        Heading(stringResource(R.string.already_counted), Modifier.weight(1f).alignByBaseline())
                        TextButton({ isConfirmingAll = true }, Modifier.alignByBaseline()) { Text(stringResource(R.string.confirm_all)) }
                    }
                }
                items(counted, key = { it.transaction.id }) { row ->
                    TransactionLine(row, onClick = { open(Screen.edit(row.transaction.id)) }) {
                        IconButton({
                            app.change { corrections.confirm(listOf(row.transaction.id)) }
                            app.notifications.cancelReview(row.transaction.id)
                        }) { Icon(Icons.Filled.Check, stringResource(R.string.correct)) }
                    }
                }
            }
        }
    }
}

/** Saves a change that should finish even if the user leaves the screen. */
fun DaftarApp.change(block: suspend DaftarApp.() -> Unit) {
    scope.launch { block(); checkBudgets() }
}

@Composable
private fun Double(row: TransactionRow, open: (String) -> Unit) {
    val app = LocalApp.current
    val id = row.transaction.id
    val original = observe(id) { row(row.transaction.duplicateOfId ?: 0) }
    fun settle(isSame: Boolean) {
        app.notifications.cancelReview(id)
        app.change { corrections.settleDuplicate(id, isSame) }
    }
    Column(Modifier.fillMaxWidth()) {
        if (original != null) TransactionLine(original, onClick = { open(Screen.edit(original.transaction.id)) })
        TransactionLine(row, onClick = { open(Screen.edit(id)) })
        Original(row)
        Actions(R.string.same_payment, { settle(true) }, R.string.different_payments) { settle(false) }
        HorizontalDivider()
    }
}

/** All money from one person, because one answer settles it. */
@Composable
private fun Received(rows: List<TransactionRow>, open: (String) -> Unit) {
    val app = LocalApp.current
    val first = rows.first()
    fun settle(isPaidBack: Boolean) =
        app.change { corrections.settleReceived(first.transaction.id, isPaidBack).forEach(notifications::cancelReview) }

    @Composable
    fun Answers() = Actions(R.string.paying_me_back, { settle(true) }, R.string.income) { settle(false) }

    if (rows.size > 1) return Group(isolate(first.title(LocalContext.current.resources)), rows, open) { Answers() }
    Column(Modifier.fillMaxWidth()) {
        TransactionLine(first, onClick = { open(Screen.edit(first.transaction.id)) })
        Answers()
        HorizontalDivider()
    }
}

/** Several transactions under one name, closed until tapped. */
@Composable
private fun Group(title: String, rows: List<TransactionRow>, open: (String) -> Unit, actions: @Composable () -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Line(title, onClick = { isOpen = !isOpen }) {
            Text(rows.size.toString(), style = MaterialTheme.typography.titleMedium)
            Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, stringResource(if (isOpen) R.string.hide else R.string.show_original))
        }
        if (isOpen) {
            rows.forEach { row ->
                TransactionLine(row, onClick = { open(Screen.edit(row.transaction.id)) })
                Original(row)
            }
        }
        actions()
        HorizontalDivider()
    }
}

/** What the message said, because a guess cannot be judged without it. */
@Composable
private fun Original(row: TransactionRow) {
    val text = row.text ?: return
    Text(
        text, Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
        style = messageStyle, maxLines = 4, overflow = TextOverflow.Ellipsis,
    )
}

/** The ways a message about money can be about something else than spending. */
@Composable
private fun NotSpending(row: TransactionRow, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val id = row.transaction.id
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun item(name: Int, work: () -> Unit) = DropdownMenuItem({ Text(stringResource(name)) }, { isOpen = false; work() })

    fun settle(work: suspend DaftarApp.() -> Unit) = app.change { work(); notifications.cancelReview(id) }

    Box {
        IconButton({ isOpen = true }) { Icon(Icons.Filled.Close, stringResource(R.string.not_spending)) }
        DropdownMenu(isOpen, { isOpen = false }) {
            item(R.string.not_a_payment, onDismiss)
            item(R.string.moved_between_accounts) { settle { corrections.makeTransfer(id, toAccountId = null) } }
            item(R.string.cash_withdrawal) { settle { corrections.makeWithdrawal(id) } }
        }
    }
}

@Composable
private fun Actions(first: Int, onFirst: () -> Unit, second: Int, onSecond: () -> Unit) =
    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onFirst) { Text(stringResource(first)) }
        TextButton(onSecond) { Text(stringResource(second)) }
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
