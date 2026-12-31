package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MoneyInTest {

    private fun received(id: Long, from: String?, type: TransactionType = TransactionType.INCOME, isChecked: Boolean = false) = Transaction(
        id = id, accountId = 1, amountMinor = 10000, currency = "EGP", type = type, merchant = from, time = 0,
        state = if (isChecked) TransactionState.CONFIRMED else TransactionState.UNREVIEWED,
    )

    private fun List<Transaction>.asked() = toAskAbout().map { all -> all.map { it.id } }

    @Test
    fun `each person is asked about once, hidden names of another length are someone else, and money without a name one by one`() {
        val rows = listOf(received(1, "TEST P***** N****"), received(2, null), received(3, "Test P*****  N****"), received(4, null), received(5, "TEST P****** N****"))
        assertEquals(listOf(listOf(1L, 3L), listOf(2L), listOf(4L), listOf(5L)), rows.asked())
    }

    @Test
    fun `nobody is asked about income again`() {
        assertEquals(emptyList<List<Long>>(), listOf(received(1, "SALARY"), received(2, "SALARY", isChecked = true)).asked())
    }

    @Test
    fun `a salary is income without asking, unless the user said otherwise`() {
        val salary = received(1, "تحويل مرتبات")
        assertEquals(TransactionType.INCOME, emptyList<Transaction>().answerAbout(salary.merchant))
        assertEquals(emptyList<List<Long>>(), listOf(salary, received(2, "TEST CO PAYROLL 12")).asked())
        assertEquals(listOf(listOf(3L)), listOf(received(3, "SALARYMAN T****")).asked())
        assertEquals(listOf(listOf(5L)), listOf(received(5, "TEST راتب")).asked())
        assertEquals(listOf(listOf(1L)), listOf(salary, received(4, "تحويل مرتبات", TransactionType.REFUND, isChecked = true)).asked())
    }

    @Test
    fun `income left over from someone who pays back is still asked about`() {
        val rows = listOf(received(1, "TEST P"), received(2, "TEST P", TransactionType.REFUND, isChecked = true))
        assertEquals(listOf(listOf(1L)), rows.asked())
    }

    @Test
    fun `the newest checked answer counts, and nothing is known about money without a name`() {
        val rows = listOf(
            received(1, "TEST P", TransactionType.REFUND),
            received(2, "TEST P", isChecked = true),
            received(3, "TEST P", TransactionType.REFUND, isChecked = true),
            received(4, null, isChecked = true),
        )
        assertEquals(TransactionType.INCOME, rows.answerAbout("test p"))
        assertNull(rows.answerAbout(null))
        assertNull(rows.answerAbout("SOMEONE ELSE"))
    }
}
