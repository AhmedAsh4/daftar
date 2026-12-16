package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class GuessTest {

    private fun check(text: String, amount: Long, currency: String, kind: GuessedKind) =
        assertEquals(Guess(amount, currency, kind), guess(text), text)

    @Test
    fun `reads amount, currency and direction`() {
        check("تم خصم 1,250.50 جم من حسابك", 125050, "EGP", GuessedKind.MONEY_OUT)
        check("تم إيداع مبلغ ١٬٢٠٠٫٥ جنيه في حسابك", 120050, "EGP", GuessedKind.MONEY_IN)
        check("You paid USD 9.99 to TEST", 999, "USD", GuessedKind.MONEY_OUT)
        check("Purchase of $12 at TEST", 1200, "USD", GuessedKind.MONEY_OUT)
        check("You have received LE 75 from TEST", 7500, "EGP", GuessedKind.MONEY_IN)
        check("تم سحب 500ج من ماكينة TEST", 50000, "EGP", GuessedKind.CASH_WITHDRAWAL)
        check("Refunded EGP 40.00 to your card", 4000, "EGP", GuessedKind.REFUND)
        check("KWD 1.250 spent at TEST", 1250, "KWD", GuessedKind.MONEY_OUT)
    }

    @Test
    fun `the balance is not the payment`() {
        check("رصيدك المتاح 900.00 جم بعد خصم 100.00 جم", 10000, "EGP", GuessedKind.MONEY_OUT)
        check("Available balance EGP 900.00. You paid EGP 100.00", 10000, "EGP", GuessedKind.MONEY_OUT)
        check("تم خصم 100.00 جم الرصيد 900.00 جم", 10000, "EGP", GuessedKind.MONEY_OUT)
    }

    @Test
    fun `a number alone is not an amount`() {
        listOf("Your order 12345 is on its way", "اتصل بـ 19000", "Level 5 LEGEND", "").forEach { assertNull(guess(it), it) }
    }
}
