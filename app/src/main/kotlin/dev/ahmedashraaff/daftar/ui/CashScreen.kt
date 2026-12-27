package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.starterCategoryId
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
    if (isCounting) CountCash(balance, onBack) else ListCash(startText, { isCounting = true }, onBack)
}

@Composable
private fun ListCash(startText: String, onForgot: () -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val once = rememberOnce()
    var text by rememberSaveable { mutableStateOf(startText) }
    val items = readCashReply(text)
    val categories = observe { categories() }.orEmpty()
    FormPage(
        "", onBack,
        button = stringResource(R.string.save), isButtonOn = items != null,
        onButton = {
            once { app.change { saveCash(items.orEmpty()); notifications.cancelCash() }; onBack() }
        },
        second = stringResource(R.string.do_not_remember),
        onSecond = onForgot,
    ) {
        Question(stringResource(R.string.what_did_you_spend))
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = cardField(),
            placeholder = { Text(stringResource(R.string.cash_reply_example)) },
            trailingIcon = { VoiceButton { said -> text = listOf(text.trim(), separateItems(said)).filter(String::isNotEmpty).joinToString("\n") } },
            isError = text.isNotBlank() && items == null,
            supportingText = if (text.isNotBlank() && items == null) ({ Text(stringResource(R.string.cannot_read_reply)) }) else null,
        )
        if (items != null) {
            Block {
                items.forEach { item ->
                    val category = item.words?.let(::starterCategoryId)?.let { id -> categories.firstOrNull { it.id == id } }
                    Line(
                        item.words ?: stringResource(R.string.uncategorised), detail = category?.name(LocalContext.current.resources),
                        icon = { if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.QuestionMark, soft) },
                    ) { Money(item.amountMinor) }
                }
            }
        }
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
        "", onBack,
        button = stringResource(R.string.save), isButtonOn = left != null,
        onButton = {
            once { app.change { setCash(balance, left!!, isSpent); notifications.cancelCash() }; onBack() }
        },
        keypad = { Keypad(text, { text = it }, keys = MaterialTheme.colorScheme.surfaceVariant) },
    ) {
        Question(stringResource(R.string.how_much_cash))
        TypedAmount(text, "EGP", isTyping = true)
        if (left != null && left < balance) {
            Block { Toggle(stringResource(R.string.count_as_spending, formatMoney(balance - left)), isSpent) { isSpent = it } }
        }
    }
}

suspend fun DaftarApp.setCash(expectedMinor: Long, leftMinor: Long, isSpent: Boolean) {
    corrections.setCash(expectedMinor, leftMinor, isSpent)
    CheckIn.answered(settings)
    checkBudgets()
}
