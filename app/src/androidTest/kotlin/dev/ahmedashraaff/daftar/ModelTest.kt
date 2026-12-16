package dev.ahmedashraaff.daftar

import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.model.LanguageModel
import dev.ahmedashraaff.daftar.model.answersAbout
import dev.ahmedashraaff.daftar.model.canRunModels
import dev.ahmedashraaff.daftar.model.questionAbout
import dev.ahmedashraaff.daftar.model.transcribe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs both engines for real. The models know nothing, so only the form of what they say is checked. */
class ModelTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val model = File(context.cacheDir, "tiny.gguf")

    @Test
    fun evenAModelThatKnowsNothingKeepsToTheRules() {
        assertTrue(canRunModels)
        writeTinyModel(model)
        val messages = listOf(
            "You paid EGP 245.50 at TEST MARKET. Balance EGP 1,000.00",
            "تم خصم ٢٤٥٫٥٠ جنيه من محفظتك لدى متجر تجريبي 🛒 والرصيد ١٬٠٠٠ جنيه",
        )
        LanguageModel.open(model)!!.use { tiny ->
            messages.forEach { message ->
                // One token per byte needs more of them than a real model does.
                val answer = tiny.answer(questionAbout(message), answersAbout(message)!!, most = 400)
                val lines = answer!!.lines()
                assertTrue(answer, lines[0] in listOf("paid", "received", "refund", "withdrawal", "other").map { "kind: $it" })
                assertTrue(answer, lines[1].removePrefix("amount: ") in dev.ahmedashraaff.daftar.capture.amountsIn(message).map { it.written })
                assertTrue(answer, lines[2].startsWith("place: "))
                // Cut off in the place, which is then left out rather than shortened.
                val cut = tiny.answer(questionAbout(message), answersAbout(message)!!, most = lines[0].length + lines[1].encodeToByteArray().size + 12)!!
                assertEquals(lines.take(2).joinToString("") { "$it\n" }, cut)
            }
        }
    }

    @Test
    fun aBrokenFileIsRefusedWithoutEndingTheApp() {
        writeTinyModel(model)
        val whole = model.readBytes()
        val broken = File(context.cacheDir, "broken.gguf")
        listOf(whole.copyOf(whole.size / 2), whole.copyOf(100), "GGUF".encodeToByteArray() + ByteArray(64) { 0x7f }, ByteArray(0)).forEach {
            broken.writeBytes(it)
            assertNull(LanguageModel.open(broken))
            assertNull(transcribe(broken, FloatArray(17_600), "ar"))
        }
        assertNull(LanguageModel.open(File(context.cacheDir, "missing.gguf")))
    }

    /** whisper.cpp brings an untrained model for tests. Copy it into the app's cache folder to run this. */
    @Test
    fun theSpeechEngineRuns() {
        val speech = File(context.cacheDir, "for-tests-ggml-tiny.bin")
        assumeTrue(speech.exists())
        assertNotNull(transcribe(speech, FloatArray(17_600), "ar"))
        assertEquals(null, LanguageModel.open(speech))
    }
}
