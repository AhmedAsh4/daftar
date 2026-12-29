package dev.ahmedashraaff.daftar.model

import android.os.Build
import java.io.File

/** See app/src/main/cpp/engine.cpp. Everything returns null or 0 when it fails. */
internal object Native {
    external fun openReader(path: ByteArray): Long
    external fun answer(model: Long, question: ByteArray, grammar: ByteArray, most: Int, sureness: FloatArray): ByteArray?
    external fun closeReader(model: Long)
    external fun transcribe(path: ByteArray, samples: FloatArray, language: ByteArray): ByteArray?
    external fun transcribeTiny(path: ByteArray, vad: ByteArray, samples: FloatArray, language: ByteArray): ByteArray?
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
 * What is said in [samples], or null when [model] cannot be used. [language] is a code such as "ar", or "auto".
 * A TinyASR model knows the languages it was made for and no "auto": it then takes its first, Arabic for the Arabic
 * one. It also needs [speechFinder], Silero VAD.
 */
fun transcribe(model: File, samples: FloatArray, language: String, speechFinder: File? = null): String? {
    if (!canRunModels) return null
    val path = model.path.encodeToByteArray()
    val spoken = language.encodeToByteArray()
    val text = synchronized(engine) {
        if (isTinyAsr(model)) speechFinder?.let { Native.transcribeTiny(path, it.path.encodeToByteArray(), samples, spoken) }
        else Native.transcribe(path, samples, spoken)
    }
    return text?.decodeToString()?.trim()
}

private fun isTinyAsr(model: File): Boolean = runCatching {
    model.inputStream().use { input -> ByteArray(TINYASR_MAGIC.length).also { input.read(it) }.decodeToString() == TINYASR_MAGIC }
}.getOrDefault(false)
