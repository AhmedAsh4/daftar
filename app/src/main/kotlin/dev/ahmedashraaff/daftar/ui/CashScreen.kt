package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.notify.CheckIn
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.notify.readCashReply
import dev.ahmedashraaff.daftar.notify.saveCash
import dev.ahmedashraaff.daftar.notify.separateItems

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
    val once = rememberOnce()
    var text by rememberSaveable { mutableStateOf(startText) }
    val items = readCashReply(text)
    FormPage(
        stringResource(R.string.what_did_you_spend), onBack,
        button = stringResource(R.string.save), isButtonOn = items != null,
        onButton = {
            once { app.change { saveCash(items.orEmpty()); notifications.cancelCash() }; onBack() }
        },
    ) {
        Text(stringResource(R.string.cash_should_be, formatAmount(balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), minLines = 3,
            placeholder = { Text(stringResource(R.string.cash_reply_example)) },
            trailingIcon = { VoiceButton { said -> text = listOf(text.trim(), separateItems(said)).filter(String::isNotEmpty).joinToString("\n") } },
            isError = text.isNotBlank() && items == null,
            supportingText = { if (text.isNotBlank() && items == null) Text(stringResource(R.string.cannot_read_reply)) },
        )
        items?.forEach { item ->
            Line(item.words ?: stringResource(R.string.uncategorised), inset = 0.dp) { Amount(item.amountMinor) }
        }
        TextButton(onForgot) { Text(stringResource(R.string.do_not_remember)) }
    }
}

@Composable
private fun CountCash(balance: Long, onBack: () -> Unit) {
    val app = LocalApp.current
    val once = rememberOnce()
    var text by rememberSaveable { mutableStateOf("") }
    // Off, because a corrected balance that silently became spending would be found much later.
    var isSpent by rememberSaveable { mutableStateOf(false) }
    val left = readAmount(text)?.takeIf { it >= 0 }
    FormPage(
        stringResource(R.string.how_much_cash), onBack,
        button = stringResource(R.string.save), isButtonOn = left != null,
        onButton = {
            once { app.change { setCash(balance, left!!, isSpent); notifications.cancelCash() }; onBack() }
        },
    ) {
        AmountField(stringResource(R.string.amount), text, { text = it }, isBig = true)
        Text(stringResource(R.string.cash_should_be, formatAmount(balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        if (left != null && left < balance) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isSpent, role = Role.Checkbox) { isSpent = it },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(isSpent, null)
                Text(stringResource(R.string.count_as_spending, formatAmount(balance - left, "EGP")), style = MaterialTheme.typography.bodyLarge)
            }
        } else if (left != null && left > balance) {
            Text(stringResource(R.string.extra_cash, formatAmount(left - balance, "EGP")), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

suspend fun DaftarApp.setCash(expectedMinor: Long, leftMinor: Long, isSpent: Boolean) {
    corrections.setCash(expectedMinor, leftMinor, isSpent)
    CheckIn.answered(settings)
    checkBudgets()
}
