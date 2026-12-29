package dev.ahmedashraaff.daftar

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.readSpoken
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.model.transcribe
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate

/** Only on this build branch: the real models on Android. The Arabic is a computer's voice. */
class TinyAsrTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as DaftarApp
    private val folder = File("/data/local/tmp/voice")

    private fun hear(model: String, name: String, language: String): String? {
        val sound = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val start = System.currentTimeMillis()
        val text = transcribe(File(folder, model), FloatArray(sound.remaining()) { sound[it] / 32768f }, language, app.models.speechFinder())
        Log.i("DaftarHeard", "$name: $text (${System.currentTimeMillis() - start} ms)")
        return text
    }

    @Test
    fun hearsEnglish() = assertTrue("country" in hear("en-ru-uk.tzf", "en", "en").orEmpty())

    @Test
    fun hearsArabicAndFillsTheForm() {
        val accounts = listOf(Account(1, "", AccountType.CASH, "EGP"), Account(2, "TEST", AccountType.BANK, "EGP"))
        val heard = listOf("1", "2", "3", "4").map { hear("ar.tzf", it, "auto").orEmpty() }
        heard.forEach { Log.i("DaftarHeard", "form: ${readSpoken(it, accounts, STARTER_CATEGORIES, LocalDate.now())}") }
        assertTrue(heard.toString(), heard.count { readSpoken(it, accounts, STARTER_CATEGORIES, LocalDate.now()).amountMinor != null } >= 2)
    }
}
