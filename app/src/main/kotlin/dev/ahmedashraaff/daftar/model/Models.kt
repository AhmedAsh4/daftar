package dev.ahmedashraaff.daftar.model

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.online.OnlineModel
import dev.ahmedashraaff.daftar.online.SPEECH_FINDER_SIZE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** [magic] is how such a file starts. */
enum class ModelKind(val fileName: String, private val magic: String) {
    /** A speech model for TinyASR (.tzf). */
    VOICE("voice.bin", "TZF"),

    /** Turns a question into a form (ask/Form.kt), for llama.cpp. */
    ASK("ask.gguf", "GGUF");

    /** Whether [start], the first bytes of a file, are one that this kind takes. */
    fun takes(start: ByteArray): Boolean = start.decodeToString().startsWith(magic)
}

enum class ImportProblem { TOO_BIG, NO_SPACE, DOWNLOAD_FAILED }

/** [name] is what the file was called, or null when there is none. */
data class ModelState(val name: String? = null, val isCopying: Boolean = false, val problem: ImportProblem? = null)

/** Model files the user has had fetched. They are copied into the app, because it cannot run a file it does not own. */
class Models(private val app: DaftarApp) {

    private val folder = File(app.filesDir, "models").also { folder ->
        // Left behind when the app was ended while copying.
        folder.listFiles { file -> file.extension == PART }?.forEach(File::delete)
        // Up to 0.6.0 the user could also pick a file of their own, such as a Whisper model, which nothing here runs any more.
        ModelKind.entries.forEach { kind -> File(folder, kind.fileName).takeIf { it.exists() && !kind.takes(startOf(it)) }?.delete() }
    }
    private val states = MutableStateFlow(ModelKind.entries.associateWith { ModelState(name(it)) })
    val state: StateFlow<Map<ModelKind, ModelState>> = states

    /** The file to run, or null. */
    fun file(kind: ModelKind): File? = File(folder, kind.fileName).takeIf { isWhole(kind) && canRunModels }

    /** Copies in a [file] that was fetched, if it is exactly the one that was asked for. */
    fun import(model: OnlineModel, file: File) = synchronized(model.kind) {
        val kind = model.kind
        set(kind) { ModelState(it.name, isCopying = true) }
        val problem = try {
            if (!isExactly(file, model.size, model.sha256)) ImportProblem.DOWNLOAD_FAILED
            else file.inputStream().buffered().use { copy(kind, if (model.address.endsWith(".gz")) GZIPInputStream(it) else it, model.name) }
        } catch (e: Exception) {
            Log.e("Daftar", "Could not import a model: ${e.javaClass.simpleName}")
            ImportProblem.DOWNLOAD_FAILED
        }
        set(kind) { ModelState(name(kind), problem = problem) }
    }

    /** Silero VAD, which a TinyASR model needs beside it to find the speech, or null while it is not here. */
    fun speechFinder(): File? = File(folder, SPEECH_FINDER).takeIf { it.length() == SPEECH_FINDER_SIZE.toLong() }

    /**
     * Whether only the speech finder is missing. Up to 1.1.2 it came with the app and was copied out at the first
     * recording, so whoever had the model and never spoke does not have it.
     */
    val lacksSpeechFinder: Boolean get() = File(folder, ModelKind.VOICE.fileName).exists() && speechFinder() == null

    /** Puts [bytes], checked before, where [speechFinder] looks. */
    fun keepSpeechFinder(bytes: ByteArray) = synchronized(ModelKind.VOICE) {
        folder.mkdirs()
        val part = File(folder, "$SPEECH_FINDER.$PART")
        part.outputStream().use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        if (!part.renameTo(File(folder, SPEECH_FINDER))) throw IOException("Could not rename")
        set(ModelKind.VOICE) { it.copy(name = name(ModelKind.VOICE)) }
    }

    private fun isWhole(kind: ModelKind) = File(folder, kind.fileName).exists() && (kind != ModelKind.VOICE || speechFinder() != null)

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

    fun remove(kind: ModelKind) {
        File(folder, kind.fileName).delete()
        set(kind) { ModelState() }
    }

    private fun copy(kind: ModelKind, input: InputStream, name: String): ImportProblem? {
        folder.mkdirs()
        val part = File(folder, "${kind.fileName}.$PART")
        val (largest, space) = largest to space
        try {
            part.outputStream().use { output ->
                // A zipped file does not say how large it is inside, so the limits are watched here.
                val buffer = ByteArray(COPY_BUFFER)
                var length = 0L
                while (true) {
                    val count = input.read(buffer).takeIf { it >= 0 } ?: break
                    length += count
                    if (length > largest) return ImportProblem.TOO_BIG
                    if (length > space) return ImportProblem.NO_SPACE
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
            if (!kind.takes(startOf(part)) || !part.renameTo(File(folder, kind.fileName))) return ImportProblem.DOWNLOAD_FAILED
        } finally {
            part.delete()
        }
        app.settings.preferences.edit().putString(kind.fileName, name).apply()
        return null
    }

    private fun startOf(file: File): ByteArray = file.inputStream().use { input -> ByteArray(MAGIC_LENGTH).also { input.read(it) } }

    private fun name(kind: ModelKind): String? =
        if (isWhole(kind)) app.settings.preferences.getString(kind.fileName, null).orEmpty().ifEmpty { kind.fileName }
        else null

    private fun set(kind: ModelKind, change: (ModelState) -> ModelState) =
        states.update { it + (kind to change(it.getValue(kind))) }

    private companion object {
        /** Android ends apps that use more. */
        const val LARGEST_SHARE_OF_MEMORY = 0.5
        const val SPACE_TO_LEAVE = 200L * 1024 * 1024
        const val PART = "part"
        const val MAGIC_LENGTH = 4
        const val COPY_BUFFER = 1024 * 1024
        const val SPEECH_FINDER = "silero_vad.onnx"
    }
}
