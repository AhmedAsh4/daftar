package dev.ahmedashraaff.daftar.model

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import dev.ahmedashraaff.daftar.DaftarApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** [magic] is how such a file starts. */
enum class ModelKind(val fileName: String, val magic: String) {
    /** A language model for llama.cpp, to read messages no parser knows. */
    READER("reader.gguf", "GGUF"),

    /** A speech model for whisper.cpp. */
    VOICE("voice.bin", "lmgg"),
}

enum class ImportProblem { WRONG_FILE, TOO_BIG, NO_SPACE, FAILED }

/** [name] is what the file was called, or null when there is none. */
data class ModelState(val name: String? = null, val isCopying: Boolean = false, val problem: ImportProblem? = null)

/**
 * Model files the user has chosen. They are copied into the app, because Daftar has no
 * network access to fetch them with and cannot run a file it does not own.
 */
class Models(private val app: DaftarApp) {

    private val folder = File(app.filesDir, "models").also { folder ->
        // Left behind when the app was ended while copying.
        folder.listFiles { file -> file.extension == PART }?.forEach(File::delete)
    }
    private val states = MutableStateFlow(ModelKind.entries.associateWith { ModelState(name(it)) })
    val state: StateFlow<Map<ModelKind, ModelState>> = states

    /** The file to run, or null. */
    fun file(kind: ModelKind): File? = File(folder, kind.fileName).takeIf { it.exists() && canRunModels }

    /** Copies [source] in. Takes as long as copying up to a few gigabytes does. */
    fun import(kind: ModelKind, source: Uri) {
        set(kind) { ModelState(it.name, isCopying = true) }
        val problem = try {
            copy(kind, source)
        } catch (e: Exception) {
            Log.e("Daftar", "Could not import a model: ${e.javaClass.simpleName}")
            ImportProblem.FAILED
        }
        set(kind) { ModelState(name(kind), problem = problem) }
        if (problem == null && kind == ModelKind.READER) ReadWorker.startOver(app)
    }

    fun remove(kind: ModelKind) {
        if (kind == ModelKind.READER) ReadWorker.stop(app)
        File(folder, kind.fileName).delete()
        set(kind) { ModelState() }
    }

    private fun copy(kind: ModelKind, source: Uri): ImportProblem? {
        folder.mkdirs()
        val part = File(folder, "${kind.fileName}.$PART")
        part.delete()
        val (name, size) = describe(source)
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val largest = (memory.totalMem * LARGEST_SHARE_OF_MEMORY).toLong()
        val space = folder.usableSpace - SPACE_TO_LEAVE
        if (size > largest) return ImportProblem.TOO_BIG
        if (size > space) return ImportProblem.NO_SPACE
        try {
            app.contentResolver.openInputStream(source)?.use { input ->
                val start = ByteArray(kind.magic.length)
                var read = 0
                while (read < start.size) read += input.read(start, read, start.size - read).takeIf { it > 0 } ?: break
                if (read < start.size || start.decodeToString() != kind.magic) return ImportProblem.WRONG_FILE
                part.outputStream().use { output ->
                    output.write(start)
                    // Not every app says how large its file is, so the limits are watched here too.
                    val buffer = ByteArray(COPY_BUFFER)
                    var length = start.size.toLong()
                    while (true) {
                        val count = input.read(buffer).takeIf { it >= 0 } ?: break
                        length += count
                        if (length > largest) return ImportProblem.TOO_BIG
                        if (length > space) return ImportProblem.NO_SPACE
                        output.write(buffer, 0, count)
                    }
                    if (size > 0 && length != size) return ImportProblem.FAILED
                    output.fd.sync()
                }
            } ?: return ImportProblem.FAILED
            if (!part.renameTo(File(folder, kind.fileName))) return ImportProblem.FAILED
        } finally {
            part.delete()
        }
        app.settings.preferences.edit().putString(kind.fileName, name).apply()
        return null
    }

    private fun describe(source: Uri): Pair<String, Long> =
        app.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0).orEmpty() to it.getLong(1) else null
        } ?: ("" to 0L)

    private fun name(kind: ModelKind): String? =
        if (File(folder, kind.fileName).exists()) app.settings.preferences.getString(kind.fileName, null).orEmpty().ifEmpty { kind.fileName }
        else null

    private fun set(kind: ModelKind, change: (ModelState) -> ModelState) =
        states.update { it + (kind to change(it.getValue(kind))) }

    private companion object {
        /** Android ends apps that use more. */
        const val LARGEST_SHARE_OF_MEMORY = 0.5
        const val SPACE_TO_LEAVE = 200L * 1024 * 1024
        const val PART = "part"
        const val COPY_BUFFER = 1024 * 1024
    }
}
