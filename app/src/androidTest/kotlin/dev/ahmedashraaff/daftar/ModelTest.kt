package dev.ahmedashraaff.daftar

import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.model.LanguageModel
import dev.ahmedashraaff.daftar.model.canRunModels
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
        val rules = """
            root ::= "kind: " kind "\nname: " name "\n"?
            kind ::= "spent" | "كام"
            name ::= [^\n]{40,60}
        """.trimIndent()
        LanguageModel.open(model)!!.use { tiny ->
            listOf("How much did I spend at TEST MARKET?", "صرفت كام في متجر تجريبي 🛒 الشهر ده؟").forEach { question ->
                // One token per byte needs more of them than a real model does.
                val answer = tiny.answer(question, rules, most = 400)
                val lines = answer!!.text.lines()
                assertTrue(answer.text, lines[0].removePrefix("kind: ") in listOf("spent", "كام"))
                assertTrue(answer.text, lines[1].startsWith("name: "))
                // The rules leave it no choice in "kind: ", but it is still asked how likely it would have been to say so.
                assertTrue("${answer.sureness}", answer.sureness > 0 && answer.sureness < 0.5)
                // Cut off in the name, which is then left out rather than shortened.
                val cut = tiny.answer(question, rules, most = lines[0].encodeToByteArray().size + 12)!!
                assertEquals(lines[0] + "\n", cut.text)
            }
        }
        // A question can still be on its way when the page it was asked on closes.
        LanguageModel.open(model)!!.let { it.close(); it.close(); assertNull(it.answer("?", rules)) }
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

    /** Phones that had the model for reading messages, or were fetching it, get their space back. */
    @Test
    fun whatIsLeftOfTheReadingModelIsRemoved() {
        val app = context.applicationContext as DaftarApp
        val files = listOf(
            File(app.filesDir, "models/reader.gguf"), File(app.filesDir, "models/reader.gguf.part"),
            File(app.getExternalFilesDir(null), "reader.gguf.download"),
        )
        files.forEach { it.parentFile!!.mkdirs(); it.writeText("GGUF") }
        app.settings.preferences.edit(commit = true) {
            putString("reader.gguf", "model.gguf").putStringSet("readByModel", setOf("1:1")).putInt("readerCrashes", 1).putLong("download READER", 987_654)
        }
        repeat(2) {
            app.downloads.clearReader()
            assertTrue(files.none { it.exists() })
            assertTrue(app.settings.preferences.all.keys.none { "read" in it.lowercase() && it != "hasReadSms" })
        }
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
