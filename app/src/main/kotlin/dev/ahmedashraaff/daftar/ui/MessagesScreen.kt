package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import kotlinx.coroutines.launch

/** Messages that were not taken for payments: [Outcome.UNSURE] ones name an amount, [Outcome.IGNORED] ones go after 30 days. */
@Composable
fun MessagesScreen(outcome: Outcome, open: (String) -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val messages = observe(outcome) { messages(outcome) }
    val ignored = observe { ignoredSenders() }.orEmpty()

    Page(stringResource(if (outcome == Outcome.UNSURE) R.string.unsure_messages else R.string.ignored), onBack) { padding ->
        if (messages == null) return@Page
        if (messages.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_messages)) }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            messages.groupBy { it.sender }.forEach { (sender, ofSender) ->
                item(key = "sender $sender") {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Heading(isolate(senderName(sender)), Modifier.weight(1f))
                        if (sender !in ignored) {
                            TextButton({ app.change { corrections.ignoreSender(sender) } }) { Text(stringResource(R.string.never_from_sender)) }
                        }
                    }
                }
                items(ofSender, key = { it.id }) { message ->
                    MessageItem(message) {
                        scope.launch { app.corrections.isPayment(message.id)?.let { open(Screen.edit(it)) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageItem(message: Message, onPayment: () -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { isOpen = !isOpen }.padding(top = 12.dp)) {
        Text(
            message.text, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge,
            maxLines = if (isOpen) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Detail(formatDate(localDate(message.arrivedAt), locale), Modifier.weight(1f))
            TextButton(onPayment) { Text(stringResource(R.string.this_was_a_payment)) }
        }
        HorizontalDivider()
    }
}
