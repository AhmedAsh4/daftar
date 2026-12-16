package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.notify.CheckIn
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.notify.readCashReply
import dev.ahmedashraaff.daftar.notify.saveCash
import kotlinx.coroutines.launch

/** What cash was spent on, or how much of it is left when nobody remembers. */
@Composable
fun CashScreen(startCounting: Boolean, startText: String, onBack: () -> Unit) {
    val balance = observe { accounts() }?.let { it.cash()?.balanceMinor ?: 0L } ?: return
    var isCounting by rememberSaveable { mutableStateOf(startCounting) }
    if (isCounting) CountCash(balance, onBack) else ListCash(balance, startText, { isCounting = true }, onBack)
}

@Composable
private fun ListCash(balance: Long, startText: String, onForgot: () -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(startText) }
    var isSaving by remember { mutableStateOf(false) }
    val items = readCashReply(text)
    FormPage(
        stringResource(R.string.what_did_you_spend), onBack,
        button = stringResource(R.string.save), isButtonOn = items != null && !isSaving,
        onButton = {
            isSaving = true
            scope.launch { app.saveCash(items.orEmpty()); app.notifications.cancelCash(); onBack() }
        },
    ) {
        Text(stringResource(R.string.cash_should_be, formatAmount(balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), minLines = 3,
            placeholder = { Text(stringResource(R.string.cash_reply_example)) },
            isError = text.isNotBlank() && items == null,
            supportingText = { if (text.isNotBlank() && items == null) Text(stringResource(R.string.cannot_read_reply)) },
        )
        items?.forEach { item ->
            Line(item.words ?: stringResource(R.string.uncategorised)) { Amount(item.amountMinor) }
        }
        TextButton(onForgot) { Text(stringResource(R.string.do_not_remember)) }
    }
}

@Composable
private fun CountCash(balance: Long, onBack: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    val left = readAmount(text)
    FormPage(
        stringResource(R.string.how_much_cash), onBack,
        button = stringResource(R.string.save), isButtonOn = left != null && !isSaving,
        onButton = {
            isSaving = true
            scope.launch { app.setCash(balance, left!!); app.notifications.cancelCash(); onBack() }
        },
    ) {
        AmountField(stringResource(R.string.amount), text, { text = it }, isBig = true)
        Text(stringResource(R.string.cash_should_be, formatAmount(balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        if (left != null && left < balance) {
            Text(stringResource(R.string.forgotten_cash, formatAmount(balance - left, "EGP")), style = MaterialTheme.typography.bodyLarge)
        } else if (left != null && left > balance) {
            Text(stringResource(R.string.extra_cash, formatAmount(left - balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Missing cash was spent on something forgotten. Extra cash is not income, only a wrong balance. */
suspend fun DaftarApp.setCash(expectedMinor: Long, leftMinor: Long) {
    val cash = corrections.cashAccount()
    val now = System.currentTimeMillis()
    val missing = expectedMinor - leftMinor
    if (missing > 0) corrections.add(Edit(missing, accountId = cash.id, time = now))
    if (missing < 0) corrections.add(Edit(-missing, type = TransactionType.CORRECTION, accountId = null, otherAccountId = cash.id, time = now))
    CheckIn.answered(settings)
    checkBudgets()
}
