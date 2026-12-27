package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class SpendingDaysTest {

    private val zone = ZoneId.of("Africa/Cairo")
    private val november = YearMonth.of(2026, 11)
    private val december = YearMonth.of(2026, 12)

    private fun on(
        date: String,
        amount: Long,
        category: Long? = 1,
        type: TransactionType = TransactionType.EXPENSE,
        state: TransactionState = TransactionState.CONFIRMED,
        currency: String = "EGP",
        time: String = "12:00",
    ) = Transaction(
        accountId = 1, amountMinor = amount, currency = currency, type = type, merchant = null, categoryId = category,
        time = LocalDateTime.parse("${date}T$time").atZone(zone).toInstant().toEpochMilli(), state = state,
    )

    private fun totals(all: List<Transaction>) = totalsOf(all, cash = null, shares = emptyList())

    private fun days(vararg all: Transaction) = SpendingDays(all.toList(), zone, ::totals)

    @Test
    fun `adds up the same as the month does everywhere else`() {
        val all = listOf(
            on("2026-12-01", 5_000), on("2026-12-01", 2_000, category = 2), on("2026-12-09", 10_000, category = null),
            on("2026-12-10", 3_000, type = TransactionType.REFUND),
            on("2026-12-11", 9_900, state = TransactionState.NEEDS_CHECK), on("2026-12-12", 700, state = TransactionState.DISMISSED),
            on("2026-12-13", 100_000, type = TransactionType.INCOME), on("2026-12-14", 6_200, currency = "USD"),
        )
        val month = totals(all)
        val days = SpendingDays(all, zone, ::totals)
        assertEquals(month.spentMinor, days.inMonth(december))
        assertEquals(month.byCategory.filterValues { it != 0L }, days.byCategory(december))
        assertEquals(month.spentMinor, days.running(december).last())
    }

    @Test
    fun `money back lowers the day of the purchase it repays`() {
        val dinner = on("2026-11-20", 30_000).copy(id = 1)
        val payback = on("2026-12-02", 20_000, category = null, type = TransactionType.REFUND).copy(id = 2)
        val shares = listOf(Share(payback, dinner, 20_000))
        val days = SpendingDays(listOf(dinner, payback, on("2026-12-03", 500)), zone) { totalsOf(it, cash = null, shares = shares) }
        assertEquals(10_000, days.on(LocalDate.of(2026, 11, 20)))
        assertEquals(500, days.inMonth(december))
        assertEquals(mapOf<Long?, Long>(1L to 500L), days.byCategory(december))
    }

    @Test
    fun `a day ends at midnight where the phone is`() {
        val days = days(on("2026-12-04", 100, time = "00:30"), on("2026-12-04", 200, time = "23:59"), on("2026-12-05", 400, time = "00:00"))
        assertEquals(300, days.on(LocalDate.of(2026, 12, 4)))
        assertEquals(400, days.on(LocalDate.of(2026, 12, 5)))
    }

    @Test
    fun `runs on through days without spending, and down after money back`() {
        val days = days(on("2026-12-02", 1_000), on("2026-12-04", 300, type = TransactionType.REFUND))
        assertEquals(listOf(0L, 1_000L, 1_000L, 700L, 700L), days.running(december, until = 5))
        assertEquals(30, days.running(november).size)
    }

    @Test
    fun `compares only the same days, and copes with a shorter month`() {
        val days = days(on("2026-11-03", 100), on("2026-11-20", 900))
        assertEquals(100, days.inMonth(november, until = 19))
        assertEquals(1_000, days.inMonth(november, until = 31))
        assertEquals(mapOf<Long?, Long>(1L to 100L), days.byCategory(november, until = 19))
    }

    @Test
    fun `one category can be looked at alone, and so can what has none`() {
        val days = days(on("2026-12-02", 100, category = 3), on("2026-12-02", 50, category = 4), on("2026-12-02", 7, category = null))
        assertEquals(150, days.inMonth(december, setOf(3L, 4L)))
        assertEquals(7, days.inMonth(december, setOf(null)))
    }

    @Test
    fun `a first month that may have started halfway is not compared with`() {
        val october = YearMonth.of(2026, 10)
        val days = days(on("2026-10-22", 100), on("2026-11-05", 1_000), on("2026-12-02", 300))
        assertEquals(november, days.before(december))
        assertNull(days.before(november))
        assertEquals(listOf(october, november, december), days.months(december))
        assertEquals(1_000L, days.usual(days.months(december), now = december))
        assertNull(days.usual(listOf(october, december), now = december))
    }

    @Test
    fun `a month nothing was kept for is not compared with either`() {
        val days = days(on("2026-09-05", 100), on("2026-10-05", 100), on("2026-12-02", 300))
        assertNull(days.before(december))
        assertEquals(100L, days.usual(days.months(december), now = december))
    }

    @Test
    fun `nothing spent yet`() {
        val days = days(on("2026-12-02", 300, type = TransactionType.INCOME))
        assertNull(days.first)
        assertEquals(emptyList<YearMonth>(), days.months(december))
        assertEquals(0, days.inMonth(december))
    }

    @Test
    fun `lists every month there is, or only the latest`() {
        val days = days(on("2024-01-05", 100), on("2026-12-02", 300))
        assertEquals(36, days.months(december).size)
        assertEquals(YearMonth.of(2026, 7), days.months(december, 6).first())
        assertEquals(6, days.months(december, 6).size)
    }
}
