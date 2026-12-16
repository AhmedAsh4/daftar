package dev.ahmedashraaff.daftar.capture

import android.content.Context
import java.nio.ByteBuffer
import kotlin.math.sqrt

/**
 * Answers one question about a message no parser could read: did money move?
 *
 * Logistic regression over character n-grams. `tools/classifier/train.py` makes the weights
 * and must prepare the text in exactly the same way.
 */
class Classifier(weights: ByteArray) {

    private val scale: Float
    private val bias: Float
    private val weight = ByteArray(BUCKETS)

    init {
        ByteBuffer.wrap(weights).run {
            scale = float
            bias = float
            get(weight)
        }
    }

    fun looksLikePayment(text: String): Boolean = score(text) > 0

    /** Above zero means yes. The bar is set low, because a missed payment costs more than a wrong question. */
    fun score(text: String): Double {
        val prepared = normalise(text)
        val buckets = buildSet {
            for (size in SIZES) for (start in 0..prepared.length - size) add(bucket(prepared, start, start + size))
        }
        return buckets.sumOf { weight[it].toDouble() * scale } / sqrt(maxOf(buckets.size, 1).toDouble()) + bias
    }

    private fun normalise(text: String): String {
        val letters = text.lowercase().replace(MARKS, "").map { SAME[it] ?: it }.joinToString("")
        return " " + letters.replace(LINK, " url ").replace(DIGITS, "0").replace(SPACES, " ").trim(' ') + " "
    }

    /** 32-bit FNV-1a. */
    private fun bucket(text: String, start: Int, end: Int): Int {
        var hash = 0x811C9DC5.toInt()
        for (i in start until end) hash = (hash xor text[i].code) * 0x01000193
        return (hash xor (hash ushr 15)) and (BUCKETS - 1)
    }

    companion object {
        private const val BUCKETS = 1 shl 15
        private val SIZES = 2..5
        private val MARKS = Regex("[\u064b-\u0652\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069\u061c]")
        private val SAME = mapOf('أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ى' to 'ي', 'ة' to 'ه')
        private val LINK = Regex("""https?://\S+""")
        private val DIGITS = Regex("[0-9٠-٩]+")
        private val SPACES = Regex("[ \t\r\n ]+")

        fun load(context: Context) = Classifier(context.assets.open("classifier.bin").use { it.readBytes() })
    }
}
