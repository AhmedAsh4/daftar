package dev.ahmedashraaff.daftar.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class FormatTest {

    private fun money(minor: Long, currency: String = "EGP", sign: String = "") = formatMoney(minor, currency, sign).trim('\u2066', '\u2069')

    @Test
    fun writesPoundsWithoutTheirNameOrEmptyPiasters() {
        assertEquals("1,240", money(124_000))
        assertEquals("1,240.50", money(124_050))
        assertEquals("−4,310", money(-431_000))
        assertEquals("+155", money(15_500, sign = "+"))
        assertEquals("0", money(0))
    }

    @Test
    fun namesAnyOtherCurrency() {
        assertEquals("62 USD", money(6_200, "USD"))
        assertEquals("1.500 KWD", money(1_500, "KWD"))
        assertEquals("10 g", money(1_000, "G21"))
    }

    @Test
    fun writesTheYearOnlyWhenItIsNotThisOne() {
        val today = LocalDate.of(2026, 12, 27)
        assertEquals("27 December", formatDate(today, Locale.ENGLISH, today))
        assertEquals("5 January 2027", formatDate(LocalDate.of(2027, 1, 5), Locale.ENGLISH, today))
        assertEquals("December", formatMonth(YearMonth.of(2026, 12), Locale.ENGLISH, YearMonth.of(2026, 12)))
        assertEquals("December 2025", formatMonth(YearMonth.of(2025, 12), Locale.ENGLISH, YearMonth.of(2026, 12)))
    }
}
