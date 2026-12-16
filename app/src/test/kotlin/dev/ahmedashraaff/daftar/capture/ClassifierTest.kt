package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ClassifierTest {

    private val classifier = Classifier(File("src/main/assets/classifier.bin").readBytes())

    @Test
    fun `Kotlin and Python give the same scores`() {
        val samples = javaClass.getResource("/classifier_scores.tsv")!!.readText().trim().lines()
        assertTrue(samples.size > 40)
        samples.forEach { line ->
            val (expected, text) = line.split("\t", limit = 2)
            assertEquals(expected.toDouble(), classifier.score(text), 0.001, text)
        }
    }

    @Test
    fun `payments in unknown wordings are noticed, refusals are not`() {
        assertTrue(classifier.looksLikePayment("تم خصم 125.50 جم من بطاقتك رقم 1234 عند TEST SHOP يوم 01-02"))
        assertTrue(classifier.looksLikePayment("Your account was debited by EGP 300.00 at TEST SHOP on 01/02"))
        assertEquals(false, classifier.looksLikePayment("تم رفض عملية شراء بمبلغ 500 جنيه على بطاقتك لعدم كفاية الرصيد"))
    }
}
