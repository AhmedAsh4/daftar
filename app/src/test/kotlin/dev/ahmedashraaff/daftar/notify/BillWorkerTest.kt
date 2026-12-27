package dev.ahmedashraaff.daftar.notify

import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.BillPlan
import dev.ahmedashraaff.daftar.data.OnDay
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class BillWorkerTest {

    private val today = LocalDate.parse("2026-12-27")

    private fun isTold(due: Long, onDay: OnDay = OnDay.WAIT, isReminded: Boolean = false, told: Long = -100, again: Long = -100) = BillPlan(
        Bill(
            name = "Rent", amountMinor = 450_000, firstDay = today.plusDays(due).toEpochDay(), onDay = onDay, isReminded = isReminded,
            toldAbout = today.plusDays(told).toEpochDay(), askAgainOn = today.plusDays(again).toEpochDay(),
        ),
        emptyList(),
    ).isWorthTelling(today)

    @Test
    fun `a reminder comes the day before, once, and only when wanted`() {
        assertEquals(true, isTold(due = 1, isReminded = true))
        assertEquals(false, isTold(due = 1, isReminded = true, told = 0))
        assertEquals(false, isTold(due = 1))
        assertEquals(false, isTold(due = 2, isReminded = true))
        assertEquals(false, isTold(due = 0, isReminded = true))
    }

    @Test
    fun `asking happens once on the day, and once more after a not yet`() {
        assertEquals(true, isTold(due = 0, onDay = OnDay.ASK))
        assertEquals(false, isTold(due = 1, onDay = OnDay.ASK))
        assertEquals(false, isTold(due = -1, onDay = OnDay.ASK, told = -1))
        // The phone was off on the day itself.
        assertEquals(true, isTold(due = -1, onDay = OnDay.ASK, told = -2))
        assertEquals(false, isTold(due = -2, onDay = OnDay.ASK, told = -2, again = 1))
        assertEquals(true, isTold(due = -3, onDay = OnDay.ASK, told = -3, again = 0))
        assertEquals(false, isTold(due = 0))
    }
}
