package dev.ahmedashraaff.daftar.online

import dev.ahmedashraaff.daftar.model.ModelKind
import java.net.HttpURLConnection
import java.net.URL

// Everything Daftar ever asks the internet for. These are fixed public files, and the requests carry nothing
// about the user. The build fails when any other file of the app opens a connection.

/**
 * A model that Daftar can fetch by itself. The address names one exact version, and [size] and [sha256] are checked
 * as well, of the file as it comes. One whose address ends in .gz is unzipped on the way in.
 */
data class OnlineModel(val kind: ModelKind, val name: String, val address: String, val size: Long, val sha256: String)

val RECOMMENDED = listOf(
    // TinyASR's Arabic model, from the repository Telegram's TinyASR page links to. On Egyptian Arabic it got 42%
    // of words wrong where the best Whisper model got 58%, in a thirtieth of the time (tools/voice/bench.py).
    OnlineModel(
        ModelKind.VOICE, "tinyasr-ar.tzf",
        "https://raw.githubusercontent.com/dkaraush/tinyasr/39021c5372df3d311c9968583c60331e03ab097b/models/ar.tzf.gz",
        31_288_207, "5fe1ead077de58c3ad899b9ca8f25bf64797872ca8f8a380d41a8ed927e8cbb4",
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
