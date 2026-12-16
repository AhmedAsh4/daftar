package dev.ahmedashraaff.daftar.ui

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

private const val SHORTEST_PASSPHRASE = 8

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    val isReady = passphrase.length >= SHORTEST_PASSPHRASE && passphrase == again
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        // Android may have restarted the screen while the file was being chosen, and the passphrase is never stored.
        if (!isReady) { message = R.string.backup_type_again; return@rememberLauncherForActivityResult }
        isBusy = true
        scope.launch {
            message = attempt("Backup failed") { Backup(app).save(target, passphrase); R.string.backup_saved } ?: R.string.backup_failed
            isBusy = false
        }
    }
    FormPage(
        stringResource(R.string.backup), onBack,
        button = stringResource(R.string.backup),
        isButtonOn = !isBusy && isReady,
        onButton = { app.opening { create.launch("daftar-${LocalDate.now()}.db") } },
    ) {
        Text(stringResource(R.string.no_recovery), style = MaterialTheme.typography.bodyLarge)
        Passphrase(R.string.passphrase, passphrase, R.string.passphrase_short.takeIf { passphrase.length in 1..<SHORTEST_PASSPHRASE }) { passphrase = it }
        Passphrase(R.string.passphrase_again, again, R.string.passphrase_differs.takeIf { again.isNotEmpty() && again != passphrase }) { again = it }
        message?.let { Text(stringResource(it), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Passphrase(label: Int, text: String, problem: Int?, onText: (String) -> Unit) = OutlinedTextField(
    text, onText, Modifier.fillMaxWidth(), singleLine = true,
    label = { Text(stringResource(label)) },
    isError = problem != null,
    supportingText = problem?.let { { Text(stringResource(it)) } },
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
)

/** [onBack] is null when there is nothing to go back to, because the data cannot be opened. */
@Composable
fun RestoreScreen(onBack: (() -> Unit)?) {
    val app = LocalContext.current.applicationContext as DaftarApp
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var isAsking by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source = it ?: source }

    if (isAsking) {
        Ask(stringResource(R.string.restore_question), stringResource(R.string.replace), {
            isBusy = true
            scope.launch {
                problem = try {
                    attempt("Restore failed") { Backup(app).prepareRestore(source!!, passphrase); 0 }
                        ?.let { app.restart() } ?: R.string.wrong_passphrase
                } catch (_: Backup.TooNew) {
                    R.string.backup_too_new
                }
                isBusy = false
            }
        }) { isAsking = false }
    }
    FormPage(
        stringResource(R.string.restore), onBack,
        button = stringResource(if (source == null) R.string.choose_backup else R.string.restore),
        isButtonOn = !isBusy && (source == null || passphrase.isNotEmpty()),
        onButton = { if (source == null) app.opening { choose.launch(arrayOf("*/*")) } else isAsking = true },
    ) {
        if (onBack == null) Text(stringResource(R.string.cannot_open), style = MaterialTheme.typography.titleMedium)
        if (source != null) Passphrase(R.string.passphrase, passphrase, problem) { passphrase = it; problem = null }
    }
}

@Composable
fun RecoveryScreen() = RestoreScreen(onBack = null)

/** Runs file work off the main thread. Null when it failed for any reason but a backup that is too new. */
private suspend fun attempt(failure: String, work: () -> Int): Int? = withContext(Dispatchers.IO) {
    try {
        work()
    } catch (e: Backup.TooNew) {
        throw e
    } catch (e: Exception) {
        Log.e("Daftar", "$failure: ${e.javaClass.simpleName}")
        null
    }
}

/** The open database cannot be swapped under the screens and workers using it, so the app starts over. */
private fun DaftarApp.restart(): Nothing {
    val launch = packageManager.getLaunchIntentForPackage(packageName)!!
    startActivity(Intent.makeRestartActivityTask(launch.component))
    Runtime.getRuntime().exit(0)
    error("Unreachable")
}

/** Lets the user send a message that was not read to whoever can write a parser for it, without its real numbers. */
@Composable
fun ShareScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val unsure = observe { messages(Outcome.UNSURE) }.orEmpty()
    val ignored = observe { messages(Outcome.IGNORED) }.orEmpty()
    var text by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = text
    if (chosen == null) {
        Page(stringResource(R.string.choose_message), onBack) { padding ->
            if (unsure.isEmpty() && ignored.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_messages)) }
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(unsure + ignored, key = { it.id }) { message ->
                    Line(message.text, detail = isolate(senderName(message.sender)), onClick = {
                        text = withOtherDigits("${message.sender}\n${message.text}")
                    })
                }
            }
        }
        return
    }
    FormPage(
        stringResource(R.string.share_unreadable), { text = null },
        button = stringResource(R.string.share), isButtonOn = chosen.isNotBlank(),
        onButton = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, chosen)
            context.startActivity(Intent.createChooser(send, null))
        },
    ) {
        Text(stringResource(R.string.share_instructions), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(chosen, { text = it }, Modifier.fillMaxWidth(), textStyle = messageStyle, minLines = 6)
    }
}

/** Every digit becomes a random one of the same script, so the shape of the message survives and the numbers do not. */
fun withOtherDigits(text: String, random: Random = Random.Default): String = buildString {
    text.forEach { char ->
        val zero = DIGIT_ZEROS.firstOrNull { char in it..it + 9 }
        append(if (zero == null) char else zero + random.nextInt(10))
    }
}

private val DIGIT_ZEROS = listOf('0', '٠', '۰')
