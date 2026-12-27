package dev.ahmedashraaff.daftar.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SumTest {

    private fun sum(text: String, currency: String = "EGP") = (readSum(text, currency) as? Typed.Value)?.minor

    @Test
    fun addsAndTakesAway() {
        assertEquals(15500L, sum("120+35"))
        assertEquals(18500L, sum("200-15"))
        assertEquals(18500L, sum("200 − 15"))
        assertEquals(-5000L, sum("-100+50"))
        assertEquals(10L, sum("10.25+0.10-10.25"))
    }

    @Test
    fun multipliesAndDividesFirst() {
        assertEquals(13500L, sum("3*45"))
        assertEquals(13500L, sum("3×45"))
        assertEquals(13500L, sum("3x45"))
        assertEquals(2500L, sum("100/4"))
        assertEquals(2500L, sum("100÷4"))
        assertEquals(19000L, sum("120+35×2"))
        assertEquals(11000L, sum("120-40÷4"))
        assertEquals(130000L, sum("200×5+100×3"))
        assertEquals(1500L, sum("10÷4×6"))
    }

    @Test
    fun roundsAResultToTheSmallestUnit() {
        assertEquals(3333L, sum("100÷3"))
        assertEquals(6667L, sum("200÷3"))
        assertEquals(2L, sum("0.15×0.15"))
        assertEquals(33333L, sum("100÷3", "KWD"))
    }

    @Test
    fun readsArabicDigitsAndSeparators() {
        assertEquals(15500L, sum("١٢٠+٣٥"))
        assertEquals(24550L, sum("٢٤٥٫٥٠"))
        assertEquals(120500L, sum("١٬٢٠٠+٥"))
    }

    @Test
    fun keepsTheRulesOfOneAmountForEachNumber() {
        assertEquals(123400050L, sum("1,234,000.50"))
        assertEquals(124500L, sum("1,200+45"))
        listOf("12,50+1", "1+1.234", "1+,5", "1e5+1").forEach { assertEquals(Typed.Wrong, readSum(it), it) }
    }

    @Test
    fun tellsASingleAmountFromASum() {
        assertEquals(Typed.Value(24550, isSum = false), readSum("245.50"))
        assertEquals(Typed.Value(-10000, isSum = false), readSum("-100"))
        assertEquals(Typed.Value(15500, isSum = true), readSum("120+35"))
    }

    @Test
    fun waitsWhileTheNextNumberIsTyped() {
        listOf("120+", "120 + ", "3×", "-", "200−").forEach { assertEquals(Typed.Unfinished, readSum(it), it) }
        assertNull(readAmount("120+"))
    }

    @Test
    fun refusesDivisionByZero() {
        assertEquals(Typed.DividedByZero, readSum("5÷0"))
        assertEquals(Typed.DividedByZero, readSum("5/0.00+1"))
        assertNull(readAmount("5÷0"))
    }

    @Test
    fun refusesWhatIsNotASum() {
        assertEquals(Typed.Empty, readSum("  "))
        listOf("+5", "5++3", "5×-3", "--5", "5 5", "abc", "1.2.3", "5=", "(5+3)").forEach { assertEquals(Typed.Wrong, readSum(it), it) }
    }

    @Test
    fun refusesAResultTooBigToKeep() {
        assertEquals(Typed.Wrong, readSum("99999999999999999×99999999999999999"))
    }

    private fun press(vararg keys: String, currency: String = "EGP") = keys.fold("") { text, key -> typeKey(text, key, currency) }

    @Test
    fun typesASumKeyByKey() {
        assertEquals("120+35×2", press("1", "2", "0", "+", "3", "5", "×", "2"))
        assertEquals("12.5", press("1", "2", ".", "5"))
        assertEquals(19000L, sum(press("1", "2", "0", "+", "3", "5", "×", "2")))
    }

    @Test
    fun aSecondOperatorReplacesTheFirst() {
        assertEquals("120−", press("1", "2", "0", "+", "−"))
        assertEquals("120÷", press("1", "2", "0", "×", "÷"))
    }

    @Test
    fun keysThatMakeNoSenseDoNothing() {
        assertEquals("", press("+"))
        assertEquals("", press("×", "÷"))
        assertEquals("−", press("−", "+"))
        assertEquals("1.5", press("1", ".", "5", "."))
        assertEquals("1.25", press("1", ".", "2", "5", "9"))
        assertEquals("12", press("1", "2", ".", currency = "JPY"))
        assertEquals("1.255", press("1", ".", "2", "5", "5", currency = "KWD"))
    }

    @Test
    fun startsDecimalsAndNumbersCleanly() {
        assertEquals("0.5", press(".", "5"))
        assertEquals("3+0.5", press("3", "+", ".", "5"))
        assertEquals("7", press("0", "7"))
        assertEquals("3+7", press("3", "+", "0", "7"))
        assertEquals("100", press("1", "0", "0"))
    }

    @Test
    fun deletesTheLastCharacter() {
        assertEquals("12", press("1", "2", "3", DELETE_KEY))
        assertEquals("120", press("1", "2", "0", "+", DELETE_KEY))
        assertEquals("", press(DELETE_KEY))
    }

    @Test
    fun showsThousandsWhileTyping() {
        assertEquals("1,240", grouped("1240"))
        assertEquals("1,240+35.1234", grouped("1240+35.1234"))
        assertEquals("120×1,000,000", grouped("120×1000000"))
        assertEquals("0.", grouped("0."))
        assertEquals(124000L, sum(grouped("1240")))
    }
}
