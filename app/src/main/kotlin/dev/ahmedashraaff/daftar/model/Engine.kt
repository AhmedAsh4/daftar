package dev.ahmedashraaff.daftar.model

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** See app/src/main/cpp/engine.cpp. Everything returns null or 0 when it fails. */
internal object Native {
    external fun openReader(path: ByteArray): Long
    external fun answer(reader: Long, question: ByteArray, grammar: ByteArray, most: Int, sureness: FloatArray): ByteArray?
    external fun closeReader(reader: Long)
    external fun openListener(path: ByteArray, vad: ByteArray, language: ByteArray): Long
    external fun hear(listener: Long, samples: FloatArray): Boolean
    external fun writeDown(listener: Long): ByteArray?
    external fun closeListener(listener: Long)
}

/** False on processors from before about 2018. Running the library there would end the app. */
val canRunModels: Boolean by lazy {
    hasNeededInstructions() && runCatching { System.loadLibrary("daftar_models") }.isSuccess
}

// ponytail: one build for armv8.2 and up. Older phones would take minutes a message; build ggml's CPU variants if that changes.
private fun hasNeededInstructions(): Boolean {
    if (Build.SUPPORTED_ABIS.first() != "arm64-v8a") return true
    val features = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
    return "asimddp" in features && "asimdhp" in features
}

/** One run at a time: two models at work are more than most phones have the memory and the cores for. */
private val engine = Any()

/** [sureness] is from 0 to 1: how likely the model thought the word of [text] that it was least sure of. */
data class Said(val text: String, val sureness: Float)

/** A language model held in memory until closed. */
class LanguageModel private constructor(private var handle: Long) : AutoCloseable {

    /** The answer to [question] in the form [grammar] allows, at most [most] tokens long. A line cut off there is left out. */
    fun answer(question: String, grammar: String, most: Int = LONGEST_ANSWER): Said? = synchronized(engine) {
        if (handle == 0L) return null
        val sureness = FloatArray(1)
        Native.answer(handle, question.encodeToByteArray(), grammar.encodeToByteArray(), most, sureness)?.let { Said(it.decodeToString(), sureness[0]) }
    }

    /** Waits for an answer that is on its way. */
    override fun close() = synchronized(engine) {
        if (handle != 0L) Native.closeReader(handle)
        handle = 0
    }

    companion object {
        private const val LONGEST_ANSWER = 96

        /** Null when [file] is not a model this version can run. */
        fun open(file: File): LanguageModel? {
            if (!canRunModels) return null
            return Native.openReader(file.path.encodeToByteArray()).takeIf { it != 0L }?.let(::LanguageModel)
        }
    }
}

/**
 * What is said in [sound], which comes in piece by piece while someone talks, or null when [model] cannot be used. The
 * model is read in meanwhile and let go at the end. [language] is a code such as "ar", or "auto". A TinyASR model knows
 * the languages it was made for and no "auto": it then takes its first, Arabic for the Arabic one. It needs
 * [speechFinder], Silero VAD.
 */
suspend fun transcribe(model: File, sound: ReceiveChannel<FloatArray>, language: String, speechFinder: File): String? = withContext(Dispatchers.Default) {
    if (!canRunModels) return@withContext null
    val listener = synchronized(engine) {
        Native.openListener(model.path.encodeToByteArray(), speechFinder.path.encodeToByteArray(), language.encodeToByteArray())
    }
    if (listener == 0L) return@withContext null
    try {
        for (samples in sound) if (!synchronized(engine) { Native.hear(listener, samples) }) return@withContext null
        ensureActive()
        synchronized(engine) { Native.writeDown(listener) }?.decodeToString()?.trim()
    } finally {
        synchronized(engine) { Native.closeListener(listener) }
    }
}
