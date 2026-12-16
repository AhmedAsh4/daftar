package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.model.ImportProblem
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.ReadWorker
import dev.ahmedashraaff.daftar.model.canRunModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ModelsScreen(onBack: () -> Unit) = Page(stringResource(R.string.models), onBack) { padding ->
    val isAble by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { canRunModels } }
    Column(Modifier.fillMaxSize().padding(padding)) {
        when (isAble) {
            true -> {
                ModelLine(ModelKind.READER, R.string.reading_model, R.string.wrong_reading_model, Icons.Filled.Sms)
                ModelLine(ModelKind.VOICE, R.string.voice_model, R.string.wrong_voice_model, Icons.Filled.Mic)
            }
            false -> Text(stringResource(R.string.models_not_possible), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            null -> {}
        }
    }
}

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
        null -> R.string.model_broken.takeIf { isBroken }
    }
    Line(
        stringResource(title), detail = problem?.let { stringResource(it) } ?: state.name?.let(::isolate), icon = icon,
        onClick = { if (!state.isCopying) app.opening { pick.launch(arrayOf("*/*")) } },
    ) {
        when {
            state.isCopying -> {
                val copying = stringResource(R.string.copying)
                CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = copying }, strokeWidth = 2.dp)
            }
            state.name != null -> IconButton({ app.scope.launch { app.models.remove(kind) } }) {
                Icon(Icons.Filled.Close, stringResource(R.string.remove))
            }
            // As wide as the button of the other rows, so that they line up.
            else -> Icon(Icons.Filled.Add, stringResource(R.string.add), Modifier.size(48.dp).padding(12.dp))
        }
    }
}
