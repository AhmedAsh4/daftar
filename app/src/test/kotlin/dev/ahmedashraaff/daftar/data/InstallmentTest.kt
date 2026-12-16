package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class InstallmentTest {

    private fun plan(first: String, months: Int) =
        Installment(name = "Fridge", monthlyMinor = 100_000, firstDay = LocalDate.parse(first).toEpochDay(), months = months)

    @Test
    fun `a payment is due until its day has passed`() {
        val plan = plan("2026-01-10", 3)
        assertEquals(3, plan.left(LocalDate.parse("2026-01-10")).size)
        assertEquals(200_000, plan.leftMinor(LocalDate.parse("2026-01-11")))
        assertEquals(0, plan.leftMinor(LocalDate.parse("2026-03-11")))
    }

    @Test
    fun `a plan from the 31st keeps its day in longer months`() =
        assertEquals(
            listOf("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30").map(LocalDate::parse),
            plan("2026-01-31", 4).left(LocalDate.parse("2026-01-01")),
        )

    @Test
    fun `only what is left of this month is due in it`() {
        val plans = listOf(plan("2026-01-10", 12), plan("2026-01-25", 12), plan("2026-07-01", 2))
        assertEquals(100_000, plans.dueThisMonth(LocalDate.parse("2026-03-15")))
        assertEquals(200_000, plans.dueThisMonth(LocalDate.parse("2026-03-01")))
    }
}
