package dev.ahmedashraaff.daftar.online

import dev.ahmedashraaff.daftar.model.ModelKind
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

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
    // FunctionGemma 270M, trained for Daftar's questions with tools/ask on the ask-daftar-model branch. It got 200 of
    // 248 questions right that it had not seen. Under Google's Gemma Terms of Use: see NOTICE.
    OnlineModel(
        ModelKind.ASK, "daftar-ask-functiongemma-270m.gguf",
        "https://huggingface.co/ahmedashraaff/daftar-ask-functiongemma-270m/resolve/4aef066b4499ad60c27bf5bd41a6cb6b25e73365/" +
            "daftar-ask-functiongemma-270m-round-2-Q4_K_M.gguf",
        253_127_008, "159ab59805015e473784ace8ce08fd5bed1d275cdd3edf4b454dbbdbed785deb",
    ),
)

/**
 * Silero VAD v5, which a TinyASR model needs beside it to find the speech. It is fetched with the model and lies zipped
 * beside it. The size and the checksum are of the file unzipped.
 */
private const val SPEECH_FINDER = "https://raw.githubusercontent.com/dkaraush/tinyasr/39021c5372df3d311c9968583c60331e03ab097b/models/silero_vad.onnx.gz"
const val SPEECH_FINDER_SIZE = 2_204_103
private const val SPEECH_FINDER_SHA256 = "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31"

/** Throws when it does not come, or is another file than it was. */
fun fetchSpeechFinder(): ByteArray = connected(SPEECH_FINDER) { input ->
    val bytes = GZIPInputStream(input).upTo(SPEECH_FINDER_SIZE + 1)
    if (bytes.size != SPEECH_FINDER_SIZE || sha256(bytes) != SPEECH_FINDER_SHA256) throw IOException("Another file")
    bytes
}

private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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
        } catch (e: IOException) {
            failure = e
        }
    }
    throw failure!!
}

private fun fetch(address: String): String = connected(address) { input ->
    input.upTo(LARGEST).also { if (it.size == LARGEST) throw IOException("Too long") }.decodeToString()
}

private fun <T> connected(address: String, read: (InputStream) -> T): T {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT
        connection.readTimeout = TIMEOUT
        // The default one names the model of the phone.
        connection.setRequestProperty("User-Agent", "Daftar")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("Answered ${connection.responseCode}")
        return connection.inputStream.use(read)
    } finally {
        connection.disconnect()
    }
}

private fun InputStream.upTo(most: Int): ByteArray {
    val buffer = ByteArray(most)
    var length = 0
    while (length < most) length += read(buffer, length, most - length).takeIf { it > 0 } ?: break
    return buffer.copyOf(length)
}

private const val TIMEOUT = 15_000
private const val LARGEST = 1024 * 1024
