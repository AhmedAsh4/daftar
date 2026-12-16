package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
        assertFalse(classifier.looksLikePayment("تم رفض عملية شراء بمبلغ 500 جنيه على بطاقتك لعدم كفاية الرصيد"))
    }

    private val payment = "Your account was debited by EGP 300.00 at TEST SHOP on 01/02"
    private val bill = "Your TestNet invoice of EGP 300.00 was issued and is due on 01/02"

    @Test
    fun `an answer is learned and taken back`() {
        val before = classifier.score(bill)
        classifier.learnFrom(List(5) { "Your TestNet invoice of EGP ${it}50.00 was issued and is due on 0$it/02" to false } + (payment to true))
        assertTrue(classifier.score(bill) < before - 1)
        assertTrue(classifier.looksLikePayment(payment))
        classifier.learnFrom(emptyList())
        assertEquals(before, classifier.score(bill))
    }

    @Test
    fun `lessons never hide a payment the user confirmed`() {
        // The same words, answered both ways: nothing can be learned without hiding the payment.
        classifier.learnFrom(List(200) { payment to false } + (payment to true))
        assertTrue(classifier.looksLikePayment(payment))
    }
}
