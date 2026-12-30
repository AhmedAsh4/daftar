package dev.ahmedashraaff.daftar.ui

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.model.ImportProblem
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.canRunModels
import dev.ahmedashraaff.daftar.online.Download
import dev.ahmedashraaff.daftar.online.OnlineModel
import dev.ahmedashraaff.daftar.online.RECOMMENDED
import dev.ahmedashraaff.daftar.online.SetUpWorker
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ModelsScreen(onBack: () -> Unit) = Page(stringResource(R.string.models), onBack) { padding ->
    val isAble by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { canRunModels } }
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
        when (isAble) {
            true -> {
                Models()
                Heading(stringResource(R.string.own_models), side = 4.dp)
                Block {
                    ModelKind.entries.forEach { FileLine(it) }
                }
            }
            false -> Text(stringResource(R.string.models_not_possible), Modifier.padding(4.dp), color = soft)
            null -> {}
        }
    }
}

private val ModelKind.title get() = when (this) {
    ModelKind.VOICE -> R.string.voice_model
    ModelKind.ASK -> R.string.ask_daftar
}

/** One line for each model: get it with a tap, watch it come, or take it off again. */
@Composable
private fun Models() {
    val app = LocalApp.current
    val states by app.models.state.collectAsState()
    val downloads = rememberDownloads()
    Block {
        ModelKind.entries.forEach { kind ->
            val state = states.getValue(kind)
            val recommended = RECOMMENDED.firstOrNull { it.kind == kind }
            val download = downloads.all[kind]
            val problem = problemOf(kind)
            val canGet = state.name == null && !state.isCopying && download == null && recommended != null
            Line(
                stringResource(kind.title),
                detail = when {
                    problem != null -> stringResource(problem)
                    download?.isWaiting == true -> stringResource(R.string.waiting_for_wifi)
                    else -> state.name?.let(::isolate)
                },
                detailColor = if (problem != null) MaterialTheme.colorScheme.error else soft,
                onClick = if (canGet) ({ downloads.start(recommended) }) else null,
            ) {
                when {
                    state.isCopying || download?.isFinished == true && state.name == null -> Copying()
                    state.name != null -> IconButton({ app.scope.launch { app.models.remove(kind) } }) {
                        Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(20.dp), tint = soft)
                    }
                    recommended == null -> {}
                    download == null -> Text(
                        stringResource(R.string.download) + " " + isolate(Formatter.formatShortFileSize(LocalContext.current, recommended.size)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    else -> IconButton({ downloads.cancel(kind) }) {
                        val cancel = stringResource(R.string.cancel)
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator({ download.share }, Modifier.size(36.dp), color = MarigoldAmber, strokeWidth = 2.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                            Icon(Icons.Filled.Close, cancel, Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/** What is being fetched, looked up again every second. */
class Downloads(private val app: DaftarApp, private val scope: CoroutineScope) {
    var all by mutableStateOf(emptyMap<ModelKind, Download?>())
        private set

    suspend fun look() { all = withContext(Dispatchers.IO) { RECOMMENDED.associate { it.kind to app.downloads.progress(it.kind) } } }

    fun start(model: OnlineModel) = change { app.models.report(model.kind, app.downloads.start(model)) }

    fun cancel(kind: ModelKind) = change { app.downloads.cancel(kind) }

    private fun change(block: () -> Unit) { scope.launch { withContext(Dispatchers.IO) { block() }; look() } }
}

@Composable
fun rememberDownloads(): Downloads {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val downloads = remember { Downloads(app, scope) }
    LaunchedEffect(Unit) {
        // In case the phone never told Daftar that one has arrived.
        downloads.look()
        if (downloads.all.values.any { it != null && (it.isFinished || it.hasFailed) }) SetUpWorker.run(app)
        while (true) { downloads.look(); delay(LOOK_EVERY) }
    }
    return downloads
}

@Composable
fun problemOf(kind: ModelKind): Int? {
    val states by LocalApp.current.models.state.collectAsState()
    return when (states.getValue(kind).problem) {
        ImportProblem.WRONG_FILE -> when (kind) {
            ModelKind.VOICE -> R.string.wrong_voice_model
            ModelKind.ASK -> R.string.wrong_ask_model
        }
        ImportProblem.TOO_BIG -> R.string.model_too_big
        ImportProblem.NO_SPACE -> R.string.no_space
        ImportProblem.FAILED -> R.string.import_failed
        ImportProblem.DOWNLOAD_FAILED -> R.string.download_failed
        null -> null
    }
}

@Composable
private fun Copying() {
    val copying = stringResource(R.string.copying)
    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp).semantics { contentDescription = copying }, color = MarigoldAmber, strokeWidth = 2.dp)
}

private const val LOOK_EVERY = 1000L

/** Picks a model the user already has as a file. */
@Composable
private fun FileLine(kind: ModelKind) {
    val app = LocalApp.current
    val states by app.models.state.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        // Not tied to this screen, because a big file takes a while.
        if (source != null) app.scope.launch { app.models.import(kind, source) }
    }
    Line(stringResource(kind.title), onClick = { if (!states.getValue(kind).isCopying) app.opening { pick.launch(arrayOf("*/*")) } })
}
