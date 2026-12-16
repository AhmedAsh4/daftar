package dev.ahmedashraaff.daftar.online

import dev.ahmedashraaff.daftar.model.ModelKind
import java.net.HttpURLConnection
import java.net.URL

// Everything Daftar ever asks the internet for. These are fixed public files, and the requests carry nothing
// about the user. The build fails when any other file of the app opens a connection.

/** A model that Daftar can fetch by itself. The address names one exact version, and [sha256] is checked as well. */
data class OnlineModel(val kind: ModelKind, val name: String, val address: String, val size: Long, val sha256: String)

val RECOMMENDED = listOf(
    OnlineModel(
        ModelKind.VOICE, "ggml-small-q5_1.bin",
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin",
        190_085_487, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
    ),
    OnlineModel(
        ModelKind.READER, "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        1_117_320_736, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
    ),
)

/** The same file at two hosts: what one pound buys of every currency and of gold, renewed daily. */
private val RATES = listOf(
    "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/egp.min.json",
    "https://latest.currency-api.pages.dev/v1/currencies/egp.min.json",
)

/** The current rates as published, from the first host that answers. Throws when none does. */
fun fetchRates(): String {
    var failure: Exception? = null
    RATES.forEach { address ->
        try {
            return fetch(address)
        } catch (e: java.io.IOException) {
            failure = e
        }
    }
    throw failure!!
}

private fun fetch(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT
        connection.readTimeout = TIMEOUT
        // The default one names the model of the phone.
        connection.setRequestProperty("User-Agent", "Daftar")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("Answered ${connection.responseCode}")
        val text = connection.inputStream.use { input ->
            val buffer = ByteArray(LARGEST)
            var length = 0
            while (length < LARGEST) length += input.read(buffer, length, LARGEST - length).takeIf { it > 0 } ?: break
            if (length == LARGEST) throw java.io.IOException("Too long")
            String(buffer, 0, length)
        }
        return text
    } finally {
        connection.disconnect()
    }
}

private const val TIMEOUT = 15_000
private const val LARGEST = 1024 * 1024
