package dev.ahmedashraaff.daftar.data

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PaydayTest {

    private val today = day("2026-12-31")
    private var lastId = 0L

    private fun day(text: String) = LocalDate.parse(text)

    private fun received(from: String?, on: String, amountMinor: Long = 3_000_000, isChecked: Boolean = false, type: TransactionType = TransactionType.INCOME) = Transaction(
        id = ++lastId, accountId = 1, amountMinor = amountMinor, currency = "EGP", type = type, merchant = from, time = day(on).noon(),
        state = if (isChecked) TransactionState.CONFIRMED else TransactionState.UNREVIEWED,
    )

    private fun bill(amountMinor: Long, first: String, every: Repeat = Repeat.MONTH) =
        BillPlan(Bill(id = ++lastId, name = "Bill", amountMinor = amountMinor, every = every, firstDay = day(first).toEpochDay()), emptyList())

    @Test
    fun `the next salary comes a month after the last`() {
        assertEquals(day("2027-01-25"), nextPayday(listOf(received("تحويل مرتبات", "2026-12-25"), received("تحويل مرتبات", "2026-11-24")), today))
        assertEquals(day("2027-02-28"), nextPayday(listOf(received("Salary", "2027-01-31")), day("2027-02-01")))
    }

    @Test
    fun `a late salary is expected tomorrow, and one that stopped is not expected`() {
        assertEquals(day("2027-01-01"), nextPayday(listOf(received("Salary", "2026-11-28")), today))
        assertNull(nextPayday(listOf(received("Salary", "2026-10-28")), today))
        assertNull(nextPayday(emptyList(), today))
    }

    @Test
    fun `money the user called income is a salary when it comes monthly`() {
        fun from(vararg days: String, isChecked: Boolean = true) = nextPayday(days.map { received("TEST CO", it, isChecked = isChecked) }, today)
        assertEquals(day("2027-01-20"), from("2026-12-20", "2026-11-20"))
        assertNull(from("2026-12-20", "2026-11-20", isChecked = false))
        assertNull(from("2026-12-20", "2026-12-13"))
        assertNull(from("2026-12-20"))
        // Someone who pays back is no employer.
        assertNull(nextPayday(listOf(received("TEST P", "2026-12-20", isChecked = true, type = TransactionType.REFUND), received("TEST P", "2026-11-20")), today))
    }

    @Test
    fun `the end of a month is followed by the end of the next`() {
        assertEquals(day("2027-03-31"), nextPayday(listOf(received("Salary", "2027-02-28")), day("2027-03-02")))
        assertEquals(day("2027-05-31"), nextPayday(listOf(received("Salary", "2027-04-30")), day("2027-05-02")))
    }

    @Test
    fun `a bonus in between does not move payday`() {
        val salary = received("تحويل مرتبات", "2026-11-25")
        assertEquals(day("2026-12-25"), nextPayday(listOf(received("تحويل مرتبات", "2026-12-10", 400_000), salary), day("2026-12-15")))
        val income = listOf(received("TEST CO", "2026-12-20", isChecked = true), received("TEST CO", "2026-12-05", 100_000, isChecked = true), received("TEST CO", "2026-11-20", isChecked = true))
        assertEquals(day("2027-01-20"), nextPayday(income, today))
    }

    @Test
    fun `a salary that is long overdue gives way to a smaller one that still comes`() {
        val now = received("Payroll", "2026-12-26", 2_000_000)
        assertEquals(day("2027-01-26"), nextPayday(listOf(now, received("Salary", "2026-11-21")), today))
        // Two days late is only a weekend.
        assertEquals(day("2027-01-01"), nextPayday(listOf(now, received("Salary", "2026-11-29")), today))
    }

    @Test
    fun `the biggest salary counts`() = assertEquals(
        day("2027-01-25"),
        nextPayday(listOf(received("Salary", "2026-12-28", 200_000), received("Payroll", "2026-12-25", 3_000_000)), today),
    )

    @Test
    fun `what is free leaves out the bills before payday, also late and weekly ones`() {
        val salary = listOf(received("Salary", "2026-12-25"))
        val plans = listOf(bill(100_000, "2026-12-20"), bill(20_000, "2027-01-03", Repeat.WEEK), bill(500_000, "2027-01-25"))
        // Late in December and again on 20 January, then the 3rd, 10th, 17th and 24th. The salary itself pays what is due on its day.
        assertEquals(Free(day("2027-01-25"), true, 1_000_000 - 280_000, 6, 280_000), freeOf(1_000_000, salary, plans, emptyMap(), today))
        assertEquals(-180_000, freeOf(100_000, salary, plans, emptyMap(), today).minor)
    }

    @Test
    fun `without a salary the next 30 days count`() =
        assertEquals(Free(day("2027-01-30"), false, 400_000, 1, 100_000), freeOf(500_000, emptyList(), listOf(bill(100_000, "2027-01-05")), emptyMap(), today))
}
