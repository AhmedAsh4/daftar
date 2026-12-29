package dev.ahmedashraaff.daftar

import android.util.Log
import dev.ahmedashraaff.daftar.ask.grammar
import dev.ahmedashraaff.daftar.ask.namesMeant
import dev.ahmedashraaff.daftar.ask.shown
import dev.ahmedashraaff.daftar.model.LanguageModel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Only on this build branch: the trained model itself on Android, asked the questions it was tested with. */
class AskRunTest {
    private val folder = File("/data/local/tmp/ask")

    @Test
    fun asksTheTrainedModel() {
        LanguageModel.open(File(folder, "ask.gguf"))!!.use { model ->
            File(folder, "questions.txt").readLines().forEachIndexed { index, question ->
                val words = shown(question)
                val start = System.nanoTime()
                val said = model.answer(words, grammar(words))!!
                Log.i("DaftarAsk", "$index\t${said.sureness}\t${(System.nanoTime() - start) / 1_000_000}\t${said.text.trim().replace("\n", "|")}")
            }
        }
    }

    /** Android has its own regular expressions. */
    @Test
    fun namesMatchHereToo() {
        val names = listOf("UBER *TRIP", "CAREEM", "CARREFOUR MAADI", "MC DONALDS", "TOTALENERGIES 12", "Sara M", "Mona A", "IKEA", "خالد حسن", "PIZZA HUT")
        mapOf(
            "أوبر" to 0, "كريم" to 1, "كارفور" to 2, "ماكدونالدز" to 3, "توتال" to 4, "سارة" to 5, "منى" to 6, "ايكيا" to 7, "khaled" to 8, "بيتزا هت" to 9,
            "uber" to 0, "carefour" to 2,
        ).forEach { (said, index) -> assertEquals(said, setOf(names[index]), namesMeant(said, names)) }
    }
}
