package dev.ahmedashraaff.daftar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.Outcome
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHORTEST_PASSPHRASE = 8

@Composable
fun BackupScreen(open: (String) -> Unit, onBack: () -> Unit) {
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
        second = stringResource(R.string.restore),
        onSecond = { open(Screen.RESTORE) },
    ) {
        Column {
            Block {
                PassphraseLine(R.string.passphrase, passphrase) { passphrase = it }
                PassphraseLine(R.string.passphrase_again, again) { again = it }
            }
            val problem = when {
                passphrase.length in 1..<SHORTEST_PASSPHRASE -> R.string.passphrase_short
                again.isNotEmpty() && again != passphrase -> R.string.passphrase_differs
                else -> null
            }
            if (problem != null) Problem(problem)
        }
        Text(stringResource(R.string.no_recovery), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = soft)
        message?.let { Text(stringResource(it), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun PassphraseLine(label: Int, text: String, onText: (String) -> Unit) = FieldLine(
    stringResource(label), text, onText, isSecret = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
)

@Composable
private fun Problem(what: Int) = Detail(stringResource(what), Modifier.padding(horizontal = 18.dp, vertical = 8.dp), MaterialTheme.colorScheme.error)

@Composable
fun RestoreScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as DaftarApp
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var isAsking by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source = it ?: source }

    FormPage(
        stringResource(R.string.restore), onBack,
        button = stringResource(R.string.restore),
        isButtonOn = !isBusy && source != null && passphrase.isNotEmpty(),
        onButton = { isAsking = true },
    ) {
        Column {
            Block {
                ValueLine(stringResource(R.string.choose_backup), source?.let { nameOf(it, app) }.orEmpty()) { app.opening { choose.launch(arrayOf("*/*")) } }
                if (source != null) PassphraseLine(R.string.passphrase, passphrase) { passphrase = it; problem = null }
            }
            problem?.let { Problem(it) }
        }
    }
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
}

/** What the file is called where it was picked. */
@Composable
private fun nameOf(file: Uri, context: Context): String = remember(file) {
    runCatching {
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.let(::isolate) ?: "✓"
}

/** Shown instead of everything else when the data cannot be opened. */
@Composable
fun RecoveryScreen() {
    var isRestoring by rememberSaveable { mutableStateOf(false) }
    BackHandler(isRestoring) { isRestoring = false }
    if (isRestoring) RestoreScreen { isRestoring = false }
    else StepPage(stringResource(R.string.cannot_open), button = stringResource(R.string.restore), onButton = { isRestoring = true })
}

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
fun ShareScreen(messageId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val unsure = observe { messages(Outcome.UNSURE) } ?: return
    val ignored = observe { messages(Outcome.IGNORED) } ?: return
    val message = (unsure + ignored).firstOrNull { it.id == messageId } ?: return Missing(onBack)
    var text by rememberSaveable { mutableStateOf(withOtherDigits("${message.sender}\n${message.text}")) }
    FormPage(
        stringResource(R.string.share), onBack,
        button = stringResource(R.string.share), isButtonOn = text.isNotBlank(),
        onButton = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, null))
        },
    ) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), textStyle = messageStyle, minLines = 6, shape = MaterialTheme.shapes.large, colors = cardField())
        Text(stringResource(R.string.share_instructions), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = soft)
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
