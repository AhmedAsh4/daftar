package dev.ahmedashraaff.daftar.capture

import android.content.Context
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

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

    /** What the user's answers add to the shipped weights. Those never change, so it can always be taken back. */
    @Volatile private var learned = FloatArray(0)

    init {
        ByteBuffer.wrap(weights).run {
            scale = float
            bias = float
            get(weight)
        }
    }

    fun looksLikePayment(text: String): Boolean = score(text) > 0

    /** Above zero means yes. The bar is set low, because a missed payment costs more than a wrong question. */
    fun score(text: String): Double = wordsOf(text).let { shippedScore(it) + sumOf(learned, it) }

    /**
     * Learns from what the user said about messages, true for a payment. Starts again from the shipped weights
     * every time, so an answer taken back is forgotten. Lessons that would hide a known payment are weakened
     * until they do not, or dropped.
     */
    fun learnFrom(answers: List<Pair<String, Boolean>>) = learn(answers.map { (text, isPayment) -> Lesson(wordsOf(text), isPayment) })

    /** The same with texts that [wordsOf] has been through, which takes longer than learning does. */
    fun learn(answers: List<Lesson>) {
        val lessons = answers.map { Weighed(it.buckets, shippedScore(it.buckets), norm(it.buckets), it.isPayment) }.shuffled(Random(1))
        var change = FloatArray(BUCKETS)
        repeat(ROUNDS) {
            lessons.forEach { lesson ->
                val sureness = 1 / (1 + exp(-(lesson.shippedScore + sumOf(change, lesson.buckets, lesson.norm))))
                val step = if (lesson.isPayment) RATE * PAYMENT_WEIGHT * (1 - sureness) else -RATE * sureness
                val share = (step / lesson.norm).toFloat()
                for (bucket in lesson.buckets) change[bucket] += share
            }
        }
        // A payment the shipped weights already miss cannot be hidden by a lesson.
        val noticed = lessons.filter { it.isPayment && it.shippedScore > 0 }
        repeat(HALVINGS) {
            if (noticed.all { it.shippedScore + sumOf(change, it.buckets, it.norm) > 0 }) {
                learned = change
                return
            }
            change = FloatArray(BUCKETS) { i -> change[i] / 2 }
        }
        learned = FloatArray(0)
    }

    /** What a message was, by its [wordsOf]. */
    class Lesson(val buckets: IntArray, val isPayment: Boolean)

    private class Weighed(val buckets: IntArray, val shippedScore: Double, val norm: Double, val isPayment: Boolean)

    /** All that counts about a text. */
    fun wordsOf(text: String): IntArray {
        val prepared = normalise(text)
        return buildSet {
            for (size in SIZES) for (start in 0..prepared.length - size) add(bucket(prepared, start, start + size))
        }.toIntArray()
    }

    private fun norm(buckets: IntArray) = sqrt(maxOf(buckets.size, 1).toDouble())

    private fun shippedScore(buckets: IntArray) = buckets.sumOf { weight[it].toDouble() * scale } / norm(buckets) + bias

    private fun sumOf(change: FloatArray, buckets: IntArray, norm: Double = norm(buckets)) =
        if (change.isEmpty()) 0.0 else buckets.sumOf { change[it].toDouble() } / norm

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

        // Picked by replaying one real inbox through weights that had never seen it.
        private const val ROUNDS = 3
        private const val RATE = 0.3
        private const val PAYMENT_WEIGHT = 5
        private const val HALVINGS = 6
        private val MARKS = Regex("[\u064b-\u0652\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069\u061c]")
        private val SAME = mapOf('أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ى' to 'ي', 'ة' to 'ه')
        private val LINK = Regex("""https?://\S+""")
        private val DIGITS = Regex("[0-9٠-٩]+")
        private val SPACES = Regex("[ \t\r\n ]+")

        fun load(context: Context) = Classifier(context.assets.open("classifier.bin").use { it.readBytes() })
    }
}
