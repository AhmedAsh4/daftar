package dev.ahmedashraaff.daftar.model

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.online.OnlineModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** [magics] are how such a file can start. */
enum class ModelKind(val fileName: String, vararg val magics: String) {
    /** A language model for llama.cpp, to read messages no parser knows. */
    READER("reader.gguf", "GGUF"),

    /** A speech model for TinyASR (.tzf) or whisper.cpp (.bin). */
    VOICE("voice.bin", TINYASR_MAGIC, "lmgg"),
}

/** How a TinyASR model file starts, before its format's version. */
const val TINYASR_MAGIC = "TZF"

/** Whether [start], the first bytes of a file, are one that [kind] takes. */
fun ModelKind.takes(start: ByteArray): Boolean = magics.any { start.decodeToString().startsWith(it) }

enum class ImportProblem { WRONG_FILE, TOO_BIG, NO_SPACE, FAILED, DOWNLOAD_FAILED }

/** [name] is what the file was called, or null when there is none. */
data class ModelState(val name: String? = null, val isCopying: Boolean = false, val problem: ImportProblem? = null)

/**
 * Model files the user has chosen or had fetched. They are copied into the app, because it
 * cannot run a file it does not own.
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
    fun import(kind: ModelKind, source: Uri) = import(kind) {
        // It would take the place of the file the user has just picked.
        app.downloads.cancel(kind)
        val (name, size) = describe(source)
        app.contentResolver.openInputStream(source)?.use { input ->
            // TinyASR's models come zipped, as .tzf.gz. The size the phone gives is then the zipped one.
            val stream = BufferedInputStream(input)
            if (isZipped(stream)) copy(kind, GZIPInputStream(stream), name.removeSuffix(".gz"), 0) else copy(kind, stream, name, size)
        } ?: ImportProblem.FAILED
    }

    /** Copies in a [file] that was fetched, if it is exactly the one that was asked for. */
    fun import(model: OnlineModel, file: File) = import(model.kind) {
        val problem = if (model.address.endsWith(".gz")) {
            // The check is of the file as it came; then it is unzipped on the way in.
            if (!isExactly(file, model.size, model.sha256)) ImportProblem.FAILED
            else GZIPInputStream(file.inputStream().buffered()).use { copy(model.kind, it, model.name, 0) }
        } else {
            file.inputStream().use { copy(model.kind, it, model.name, model.size, model.sha256) }
        }
        if (problem == ImportProblem.WRONG_FILE || problem == ImportProblem.FAILED) ImportProblem.DOWNLOAD_FAILED else problem
    }

    /**
     * Silero VAD, which a TinyASR model needs beside it to find the speech. It comes with the app (it is 2 MB)
     * and is copied out once, because the engine reads files.
     */
    fun speechFinder(): File? = runCatching {
        val file = File(folder, SPEECH_FINDER)
        if (file.length() != SPEECH_FINDER_SIZE) {
            folder.mkdirs()
            val part = File(folder, "$SPEECH_FINDER.$PART")
            app.assets.open(SPEECH_FINDER).use { input -> part.outputStream().use(input::copyTo) }
            if (!part.renameTo(file)) error("Could not rename")
        }
        file
    }.onFailure { Log.e("Daftar", "Could not set up the speech finder: ${it.javaClass.simpleName}") }.getOrNull()

    private fun isZipped(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val start = ByteArray(2)
        val read = stream.read(start)
        stream.reset()
        return read == 2 && start[0] == 0x1f.toByte() && start[1] == 0x8b.toByte()
    }

    private fun isExactly(file: File, size: Long, sha256: String): Boolean {
        if (file.length() != size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(COPY_BUFFER)
            while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha256
    }

    fun report(kind: ModelKind, problem: ImportProblem?) = set(kind) { it.copy(problem = problem) }

    /** Why a file of [size] cannot be used here, or null. [copies] is how often it will be on the phone for a while. */
    fun problemWith(size: Long, copies: Int = 1): ImportProblem? = when {
        size > largest -> ImportProblem.TOO_BIG
        size * copies > space -> ImportProblem.NO_SPACE
        else -> null
    }

    private val largest: Long
        get() {
            val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            return (memory.totalMem * LARGEST_SHARE_OF_MEMORY).toLong()
        }

    private val space get() = app.filesDir.usableSpace - SPACE_TO_LEAVE

    private fun import(kind: ModelKind, copy: () -> ImportProblem?) = synchronized(kind) {
        set(kind) { ModelState(it.name, isCopying = true) }
        val problem = try {
            copy()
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

    /** [size] is 0 and [sha256] null when nobody has said what they should be. */
    private fun copy(kind: ModelKind, input: InputStream, name: String, size: Long, sha256: String? = null): ImportProblem? {
        folder.mkdirs()
        val part = File(folder, "${kind.fileName}.$PART")
        part.delete()
        problemWith(size)?.let { return it }
        val (largest, space) = largest to space
        val digest = MessageDigest.getInstance("SHA-256").takeIf { sha256 != null }
        try {
            val start = ByteArray(kind.magics.maxOf { it.length })
            var read = 0
            while (read < start.size) read += input.read(start, read, start.size - read).takeIf { it > 0 } ?: break
            if (read < start.size || !kind.takes(start)) return ImportProblem.WRONG_FILE
            part.outputStream().use { output ->
                output.write(start)
                digest?.update(start)
                // Not every app says how large its file is, so the limits are watched here too.
                val buffer = ByteArray(COPY_BUFFER)
                var length = start.size.toLong()
                while (true) {
                    val count = input.read(buffer).takeIf { it >= 0 } ?: break
                    length += count
                    if (length > largest) return ImportProblem.TOO_BIG
                    if (length > space) return ImportProblem.NO_SPACE
                    output.write(buffer, 0, count)
                    digest?.update(buffer, 0, count)
                }
                if (size > 0 && length != size) return ImportProblem.FAILED
                if (digest != null && digest.digest().joinToString("") { "%02x".format(it) } != sha256) return ImportProblem.FAILED
                output.fd.sync()
            }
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
        const val SPEECH_FINDER = "silero_vad.onnx"
        /** app/src/main/assets/silero_vad.onnx, Silero VAD v5 from TinyASR's models/. */
        const val SPEECH_FINDER_SIZE = 2_204_103L
    }
}
