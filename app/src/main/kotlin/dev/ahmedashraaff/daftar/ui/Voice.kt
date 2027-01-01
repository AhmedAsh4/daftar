package dev.ahmedashraaff.daftar.ui

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.canRunModels
import dev.ahmedashraaff.daftar.model.recordSpeech
import dev.ahmedashraaff.daftar.model.transcribe
import dev.ahmedashraaff.daftar.online.RECOMMENDED
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private enum class Listening { NO, YES, WRITING }

/**
 * Turns speech into text, for the user to look over. Without a speech model yet, it first offers to fetch one. [onBusy] tells when it is at work.
 * While [isPressed] it starts by itself, once it is in front and can be seen whole, and says so with [onPressed].
 */
@Composable
fun VoiceButton(onBusy: (Boolean) -> Unit = {}, isPressed: Boolean = false, onPressed: () -> Unit = {}, onText: (String) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val language = if (locale.language == "ar") "ar" else "auto"
    val isDone = remember { AtomicBoolean(true) }
    val give by rememberUpdatedState(onText)
    var state by remember { mutableStateOf(Listening.NO) }
    var isGetting by rememberSaveable { mutableStateOf(false) }

    fun listen() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val model = app.models.file(ModelKind.VOICE) ?: return
        isDone.set(false)
        state = Listening.YES
        scope.launch {
            val sound = Channel<FloatArray>(Channel.UNLIMITED)
            val writing = async { withContext(Dispatchers.IO) { app.models.speechFinder() }?.let { transcribe(model, sound, language, it) } }
            val isHeard = withContext(Dispatchers.IO) { recordSpeech(isDone::get) { sound.trySend(it) } }
            sound.close()
            state = Listening.WRITING
            val text = if (isHeard) writing.await() else null
            writing.cancel()
            state = Listening.NO
            if (text.isNullOrBlank()) Toast.makeText(context, R.string.not_heard, Toast.LENGTH_LONG).show()
            else give(text.trim())
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
        val isBlocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        if (isAllowed) listen() else if (isBlocked) context.opening { context.startActivity(appInfo(context)) }
    }
    val isBusy = state != Listening.NO
    DisposableEffect(isBusy) {
        onBusy(isBusy)
        onDispose { onBusy(false) }
    }
    // Never listen while the screen is not in front.
    LifecycleResumeEffect(Unit) { onPauseOrDispose { isDone.set(true) } }

    fun speak() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else ask.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun press() {
        when {
            !canRunModels -> Toast.makeText(context, R.string.voice_not_possible, Toast.LENGTH_LONG).show()
            app.models.file(ModelKind.VOICE) == null -> isGetting = true
            else -> speak()
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isUp = LocalIsSheetUp.current
    LaunchedEffect(isUp) {
        if (isPressed && isUp) lifecycle.withResumed {
            onPressed()
            press()
        }
    }

    when (state) {
        Listening.NO -> IconButton(::press) { Icon(Icons.Filled.Mic, stringResource(R.string.speak)) }
        Listening.YES -> IconButton({ isDone.set(true) }) {
            Icon(Icons.Filled.Stop, stringResource(R.string.stop), tint = MaterialTheme.colorScheme.error)
        }
        Listening.WRITING -> {
            val writing = stringResource(R.string.writing)
            IconButton({}, enabled = false) {
                CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = writing }, strokeWidth = 2.dp)
            }
        }
    }
    if (isGetting) GetVoice({ isGetting = false }, ::speak)
}

/** Offers the speech model, shows it arrive, and then leads on to speaking. Closed halfway, it goes on arriving. */
@Composable
private fun GetVoice(onClose: () -> Unit, onSpeak: () -> Unit) = Sheet(onClose, stringResource(R.string.voice_model)) { close ->
    val states by LocalApp.current.models.state.collectAsState()
    val state = states.getValue(ModelKind.VOICE)
    val model = RECOMMENDED.first { it.kind == ModelKind.VOICE }
    val downloads = rememberDownloads()
    val download = downloads.all[model.kind]
    val isReady = state.name != null
    val isComing = !isReady && (state.isCopying || download != null && !download.hasFailed)
    val problem = problemOf(model.kind)
    Text(
        stringResource(problem ?: if (isComing && download?.isWaiting == true) R.string.waiting_for_wifi else R.string.voice_offer),
        Modifier.padding(horizontal = 24.dp), color = if (problem != null) MaterialTheme.colorScheme.error else soft,
    )
    if (isComing) {
        LinearProgressIndicator(
            { download?.share ?: 1f }, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp),
            color = MarigoldAmber, trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {},
        )
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetButton(
            stringResource(R.string.cancel), { if (isComing) downloads.cancel(model.kind); close {} },
            MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface,
        )
        if (isReady) SheetButton(stringResource(R.string.speak), { close(onSpeak) }, MarigoldAmber, DeepInk)
        else SheetButton(
            stringResource(R.string.download) + " " + isolate(Formatter.formatShortFileSize(LocalContext.current, model.size)),
            { downloads.start(model) }, MarigoldAmber, DeepInk, isOn = !isComing,
        )
    }
}
