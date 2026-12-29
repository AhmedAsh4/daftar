package dev.ahmedashraaff.daftar

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.model.transcribe
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Only on this build branch: the real Arabic model on Android, with computer voices. */
class TinyAsrTest {
    @Test
    fun hearsArabic() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as DaftarApp
        val folder = File("/data/local/tmp/voice")
        val heard = listOf("1", "2").map { name ->
            val sound = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val start = System.currentTimeMillis()
            val text = transcribe(File(folder, "ar.tzf"), FloatArray(sound.remaining()) { sound[it] / 32768f }, "auto", app.models.speechFinder())
            assertNotNull(text)
            "$text (${System.currentTimeMillis() - start} ms)"
        }
        Log.i("DaftarHeard", heard.joinToString(" / "))
        File(app.getExternalFilesDir(null), "heard.txt").writeText(heard.joinToString("\n"))
        assertTrue(heard.toString(), heard.any { it.any { c -> c in '\u0621'..'\u064a' } })
    }
}
