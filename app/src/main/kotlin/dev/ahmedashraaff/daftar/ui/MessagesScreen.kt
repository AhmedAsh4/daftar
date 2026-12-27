package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import kotlinx.coroutines.launch

/** Messages that were not taken for payments: UNSURE ones name an amount, IGNORED ones go after 30 days. */
@Composable
fun MessagesScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val unsure = observe { messages(Outcome.UNSURE) }
    val ignored = observe { messages(Outcome.IGNORED) }
    val silenced = observe { ignoredSenders() }.orEmpty()
    var opened by remember { mutableStateOf<Message?>(null) }
    var isChoosing by remember { mutableStateOf(false) }

    Page(
        stringResource(R.string.ignored_messages), onBack,
        actions = {
            if (!unsure.isNullOrEmpty() || !ignored.isNullOrEmpty()) {
                IconButton({ isChoosing = true }) { Icon(Icons.Filled.Share, stringResource(R.string.share_unreadable)) }
            }
        },
    ) { padding ->
        if (unsure == null || ignored == null) return@Page
        if (unsure.isEmpty() && ignored.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_messages), color = soft) }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            listOf(R.string.unsure_messages to unsure, R.string.ignored to ignored).filter { it.second.isNotEmpty() }.forEach { (name, messages) ->
                item(key = "heading $name") { Heading(stringResource(name)) }
                cardItems(messages, key = { it.id }) { message ->
                    Line(isolate(senderName(message.sender)), detail = message.text, onClick = { opened = message })
                }
            }
        }
    }

    opened?.let { message ->
        Sheet({ opened = null }, isolate(senderName(message.sender))) { close ->
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(message.text, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), style = messageStyle, color = soft) }
            }
            Option(stringResource(R.string.this_was_a_payment), { close { scope.launch { app.corrections.isPayment(message.id)?.let { open(Screen.edit(it)) } } } })
            if (message.sender !in silenced) {
                Option(stringResource(R.string.never_from_sender), { close { app.change { corrections.ignoreSender(message.sender) } } })
            }
            Option(stringResource(R.string.share), { close { open(Screen.share(message.id)) } })
        }
    }
    if (isChoosing) {
        Sheet({ isChoosing = false }, stringResource(R.string.choose_message)) { close ->
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(unsure.orEmpty() + ignored.orEmpty(), key = { it.id }) { message ->
                    Option(isolate(senderName(message.sender)), { close { open(Screen.share(message.id)) } }, detail = message.text)
                }
            }
        }
    }
}
