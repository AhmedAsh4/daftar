package dev.ahmedashraaff.daftar.ui

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.model.ImportProblem
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.ReadWorker
import dev.ahmedashraaff.daftar.model.canRunModels
import dev.ahmedashraaff.daftar.online.Download
import dev.ahmedashraaff.daftar.online.RECOMMENDED
import dev.ahmedashraaff.daftar.online.SetUpWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ModelsScreen(onBack: () -> Unit) = Page(stringResource(R.string.models), onBack) { padding ->
    val isAble by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { canRunModels } }
    Column(Modifier.fillMaxSize().padding(padding)) {
        when (isAble) {
            true -> {
                Recommended()
                ModelLine(ModelKind.READER, R.string.reading_model, R.string.wrong_reading_model, Icons.Filled.Sms)
                ModelLine(ModelKind.VOICE, R.string.voice_model, R.string.wrong_voice_model, Icons.Filled.Mic)
            }
            false -> Text(stringResource(R.string.models_not_possible), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            null -> {}
        }
    }
}

/** One tap for each recommended model that is not there yet. */
@Composable
private fun Recommended() {
    val app = LocalApp.current
    val states by app.models.state.collectAsState()
    val missing = RECOMMENDED.filter { states.getValue(it.kind).run { name == null && !isCopying } }
    if (missing.isEmpty()) return
    var downloads by remember { mutableStateOf(emptyMap<ModelKind, Download?>()) }
    suspend fun look() { downloads = withContext(Dispatchers.IO) { RECOMMENDED.associate { it.kind to app.downloads.progress(it.kind) } } }
    LaunchedEffect(Unit) {
        // In case the phone never told Daftar that one has arrived.
        look()
        if (downloads.values.any { it != null && (it.isFinished || it.hasFailed) }) SetUpWorker.run(app)
        while (true) { look(); delay(LOOK_EVERY) }
    }
    val scope = rememberCoroutineScope()
    fun change(block: () -> Unit) = scope.launch { withContext(Dispatchers.IO) { block() }; look() }
    val context = LocalContext.current
    Heading(R.string.recommended_models)
    missing.forEach { model ->
        val download = downloads[model.kind]
        val isReader = model.kind == ModelKind.READER
        Line(
            stringResource(if (isReader) R.string.reading_model else R.string.voice_model),
            detail = if (download?.isWaiting == true) stringResource(R.string.waiting_for_wifi) else null,
            icon = if (isReader) Icons.Filled.Sms else Icons.Filled.Mic,
        ) {
            Text(isolate(Formatter.formatShortFileSize(context, model.size)), style = MaterialTheme.typography.bodyLarge)
            when {
                download == null -> IconButton({ change { app.models.report(model.kind, app.downloads.start(model)) } }) {
                    Icon(Icons.Filled.Download, stringResource(R.string.download))
                }
                download.isFinished -> Copying()
                else -> IconButton({ change { app.downloads.cancel(model.kind) } }) {
                    val cancel = stringResource(R.string.cancel)
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator({ download.share }, Modifier.size(36.dp), strokeWidth = 2.dp)
                        Icon(Icons.Filled.Close, cancel, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    Heading(R.string.own_models)
}

@Composable
private fun Heading(title: Int) = Text(
    stringResource(title), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

@Composable
private fun Copying() {
    val copying = stringResource(R.string.copying)
    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp).semantics { contentDescription = copying }, strokeWidth = 2.dp)
}

private const val LOOK_EVERY = 1000L

@Composable
private fun ModelLine(kind: ModelKind, title: Int, wrongFile: Int, icon: ImageVector) {
    val app = LocalApp.current
    val states by app.models.state.collectAsState()
    val state = states.getValue(kind)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        // Not tied to this screen, because a big file takes a while.
        if (source != null) app.scope.launch { app.models.import(kind, source) }
    }
    val isBroken = kind == ModelKind.READER && state.name != null && app.settings.readerCrashes >= ReadWorker.MOST_CRASHES
    val problem = when (state.problem) {
        ImportProblem.WRONG_FILE -> wrongFile
        ImportProblem.TOO_BIG -> R.string.model_too_big
        ImportProblem.NO_SPACE -> R.string.no_space
        ImportProblem.FAILED -> R.string.import_failed
        ImportProblem.DOWNLOAD_FAILED -> R.string.download_failed
        null -> R.string.model_broken.takeIf { isBroken }
    }
    Line(
        stringResource(title), detail = problem?.let { stringResource(it) } ?: state.name?.let(::isolate), icon = icon,
        onClick = { if (!state.isCopying) app.opening { pick.launch(arrayOf("*/*")) } },
    ) {
        when {
            state.isCopying -> Copying()
            state.name != null -> IconButton({ app.scope.launch { app.models.remove(kind) } }) {
                Icon(Icons.Filled.Close, stringResource(R.string.remove))
            }
            // As wide as the button of the other rows, so that they line up.
            else -> Icon(Icons.Filled.Add, stringResource(R.string.add), Modifier.size(48.dp).padding(12.dp))
        }
    }
}
