package dev.ahmedashraaff.daftar.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.recordSpeech
import dev.ahmedashraaff.daftar.model.transcribe
import dev.ahmedashraaff.daftar.notify.separateItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private enum class Listening { NO, YES, WRITING }

/** Turns speech into text, for the user to look over. Not there until a speech model is imported. */
@Composable
fun VoiceButton(onText: (String) -> Unit) {
    val app = LocalApp.current
    val model = remember { app.models.file(ModelKind.VOICE) } ?: return
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    // Arabic even when the app is in English: on test recordings that mix Egyptian Arabic and English, the Egyptian
    // model got fewer words wrong told "ar" than left to guess, English phrases included.
    val language = "ar"
    val isDone = remember { AtomicBoolean(true) }
    val give by rememberUpdatedState(onText)
    var state by remember { mutableStateOf(Listening.NO) }

    fun listen() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        isDone.set(false)
        state = Listening.YES
        scope.launch {
            val samples = withContext(Dispatchers.IO) { recordSpeech(isDone::get) }
            state = Listening.WRITING
            val text = samples?.let { withContext(Dispatchers.Default) { transcribe(model, it, language) } }
            state = Listening.NO
            if (text.isNullOrBlank()) Toast.makeText(context, R.string.not_heard, Toast.LENGTH_LONG).show()
            else give(separateItems(text))
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
        val isBlocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        if (isAllowed) listen() else if (isBlocked) context.opening { context.startActivity(appInfo(context)) }
    }
    // Never listen while the screen is not in front.
    LifecycleResumeEffect(Unit) { onPauseOrDispose { isDone.set(true) } }

    when (state) {
        Listening.NO -> IconButton({
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(Icons.Filled.Mic, stringResource(R.string.speak)) }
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
}
