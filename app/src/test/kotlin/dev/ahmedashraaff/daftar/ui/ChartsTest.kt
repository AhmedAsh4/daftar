package dev.ahmedashraaff.daftar.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class ChartsTest {

    @Test
    fun `a finger picks the nearest day, from the right in Arabic`() {
        assertEquals(1, dayAt(0f, 300, 31, isRtl = false))
        assertEquals(16, dayAt(150f, 300, 31, isRtl = false))
        assertEquals(31, dayAt(300f, 300, 31, isRtl = false))
        assertEquals(31, dayAt(0f, 300, 31, isRtl = true))
        assertEquals(1, dayAt(300f, 300, 31, isRtl = true))
        // A drag can leave the chart.
        assertEquals(1, dayAt(-40f, 300, 31, isRtl = false))
        assertEquals(31, dayAt(900f, 300, 31, isRtl = false))
        assertEquals(1, dayAt(10f, 0, 31, isRtl = false))
    }

    @Test
    fun `a day is darker the more it cost`() {
        assertNull(shadeOf(0, 1_000))
        assertNull(shadeOf(-50, 1_000))
        assertNull(shadeOf(0, 0))
        assertEquals(0, shadeOf(100, 1_000))
        assertEquals(1, shadeOf(200, 1_000))
        assertEquals(2, shadeOf(500, 1_000))
        assertEquals(3, shadeOf(1_000, 1_000))
    }

    @Test
    fun `compared amounts are whole pounds`() {
        fun rounded(minor: Long) = formatRounded(minor).trim('\u2066', '\u2069')
        assertEquals("1,240", rounded(124_049))
        assertEquals("1,241", rounded(124_050))
        assertEquals("0", rounded(49))
    }

    @Test
    fun `short names have Latin digits in both languages`() {
        assertEquals("Dec", formatShortMonth(YearMonth.of(2026, 12), Locale.US))
        assertEquals("ديسمبر", formatShortMonth(YearMonth.of(2026, 12), Locale("ar", "EG")))
        assertEquals("15 ديسمبر", formatShortDay(LocalDate.of(2026, 12, 15), Locale("ar", "EG")))
    }
}
