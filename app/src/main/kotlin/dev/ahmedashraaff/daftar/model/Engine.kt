package dev.ahmedashraaff.daftar.model

import android.os.Build
import java.io.File

/** See app/src/main/cpp/engine.cpp. Everything returns null or 0 when it fails. */
internal object Native {
    external fun openReader(path: ByteArray): Long
    external fun answer(model: Long, question: ByteArray, grammar: ByteArray, most: Int): ByteArray?
    external fun closeReader(model: Long)
    external fun transcribe(path: ByteArray, samples: FloatArray, language: ByteArray): ByteArray?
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

/** A language model held in memory until closed. Use it from one thread. */
class LanguageModel private constructor(private val handle: Long) : AutoCloseable {

    /** The answer to [question] in the form [grammar] allows, at most [most] tokens long. A line cut off there is left out. */
    fun answer(question: String, grammar: String, most: Int = LONGEST_ANSWER): String? = synchronized(engine) {
        Native.answer(handle, question.encodeToByteArray(), grammar.encodeToByteArray(), most)?.decodeToString()
    }

    override fun close() = Native.closeReader(handle)

    companion object {
        private const val LONGEST_ANSWER = 96

        /** Null when [file] is not a model this version can run. */
        fun open(file: File): LanguageModel? {
            if (!canRunModels) return null
            return Native.openReader(file.path.encodeToByteArray()).takeIf { it != 0L }?.let(::LanguageModel)
        }
    }
}

/** What is said in [samples], or null when [model] cannot be used. [language] is a code such as "ar", or "auto". */
fun transcribe(model: File, samples: FloatArray, language: String): String? {
    if (!canRunModels) return null
    return synchronized(engine) { Native.transcribe(model.path.encodeToByteArray(), samples, language.encodeToByteArray()) }?.decodeToString()?.trim()
}
