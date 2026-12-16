package dev.ahmedashraaff.daftar.online

import dev.ahmedashraaff.daftar.data.CurrencyRate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RatesTest {

    @Test
    fun `a published file becomes pounds for one unit and for a gram of gold`() {
        val rates = readRates("""{"date":"2026-01-01","egp":{"aed":0.08,"usd":0.02,"usdc":0.5,"kwd":6.25e-3,"xau":0.00000482261}}""")
        assertEquals(50_000_000L, rates["USD"])
        assertEquals(12_500_000L, rates["AED"])
        assertEquals(160_000_000L, rates["KWD"])
        assertEquals(6_666.67, rates.getValue("G24") / 1e6, 0.1)
        assertEquals(5_833.33, rates.getValue("G21") / 1e6, 0.1)
        assertEquals(setOf("USD", "AED", "KWD", "G24", "G21", "G18"), rates.keys)
    }

    @Test
    fun `a rate that doubled overnight is a mistake`() {
        val month = 30 * 86_400_000L
        val known = CurrencyRate("USD", 50_000_000, setAt = 0)
        assertTrue(isBelievable(54_000_000, known, now = 1))
        assertFalse(isBelievable(9_000_000_000, known, now = 1))
        assertFalse(isBelievable(5_000_000, known, now = 1))
        assertTrue(isBelievable(120_000_000, known, now = month + 1))
        assertTrue(isBelievable(54_000_000, null, now = 1))
    }

    @Test
    fun `nonsense changes nothing`() {
        assertEquals(emptyMap<String, Long>(), readRates("<html>Not found</html>"))
        assertEquals(emptyMap<String, Long>(), readRates("""{"egp":{"usd":0,"eur":0.0000000001,"gbp":null}}"""))
    }
}
