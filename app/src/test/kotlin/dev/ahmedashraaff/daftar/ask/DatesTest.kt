package dev.ahmedashraaff.daftar.ask

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class DatesTest {

    /** A Tuesday. */
    private val today = LocalDate.of(2026, 12, 29)

    private fun check(period: String, from: String, to: String, today: LocalDate = this.today) =
        assertEquals(Dates(LocalDate.parse(from), LocalDate.parse(to)), datesOf(period, today), period)

    @Test
    fun `days and weeks`() {
        check("today", "2026-12-29", "2026-12-29")
        check("yesterday", "2026-12-28", "2026-12-28")
        check("3 days ago", "2026-12-26", "2026-12-26")
        check("last 7 days", "2026-12-23", "2026-12-29")
        // From Saturday to Friday.
        check("this week", "2026-12-26", "2027-01-01")
        check("last week", "2026-12-19", "2026-12-25")
        check("2 weeks ago", "2026-12-12", "2026-12-18")
        check("this week", "2026-12-26", "2027-01-01", LocalDate.of(2026, 12, 26))
        check("this week", "2026-12-19", "2026-12-25", LocalDate.of(2026, 12, 25))
    }

    @Test
    fun `months and years`() {
        check("this month", "2026-12-01", "2026-12-31")
        check("last month", "2026-11-01", "2026-11-30")
        check("last month", "2025-12-01", "2025-12-31", LocalDate.of(2026, 1, 31))
        check("last 3 months", "2026-10-01", "2026-12-29")
        check("2 months ago", "2026-10-01", "2026-10-31")
        check("last year", "2025-01-01", "2025-12-31")
        check("2024", "2024-01-01", "2024-12-31")
        check("march 2025", "2025-03-01", "2025-03-31")
    }

    @Test
    fun `without a year it is the latest that has started`() {
        check("march", "2026-03-01", "2026-03-31")
        check("march", "2025-03-01", "2025-03-31", LocalDate.of(2026, 2, 28))
        check("tuesday", "2026-12-29", "2026-12-29")
        check("wednesday", "2026-12-23", "2026-12-23")
        check("5 march", "2026-03-05", "2026-03-05")
        check("30 december", "2025-12-30", "2025-12-30")
        check("29 february", "2024-02-29", "2024-02-29")
        assertNull(datesOf("31 february", today))
        assertEquals(Dates.ALL_TIME, datesOf("all time", today))
    }

    @Test
    fun `what came just before`() {
        assertEquals(datesOf(YearMonth.of(2026, 2)), datesOf(YearMonth.of(2026, 3)).before())
        assertEquals(datesOf(2025), datesOf(2026).before())
        assertEquals(weekOf(today.minusWeeks(1)), weekOf(today).before())
        assertEquals(datesOf(today.minusDays(1)), datesOf(today).before())
    }

    @Test
    fun `a month that is running is compared with the same days`() {
        val december = datesOf(YearMonth.of(2026, 12))
        val november = datesOf(YearMonth.of(2026, 11))
        assertEquals(Dates(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 29)), november.asFarAs(december, today))
        assertEquals(november, november.asFarAs(december, LocalDate.of(2026, 12, 31)))
        assertEquals(november, november.asFarAs(december, LocalDate.of(2027, 1, 2)))
        assertEquals(datesOf(2025), datesOf(2025).asFarAs(december, today))
        assertEquals(Dates(LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 22)), weekOf(today).before().asFarAs(weekOf(today), today))
    }
}
