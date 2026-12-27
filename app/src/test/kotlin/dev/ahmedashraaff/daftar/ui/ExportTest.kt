package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

class ExportTest {

    private val today = LocalDate.of(2026, 1, 15)

    private fun row(id: Long, day: LocalDate = today, state: TransactionState = TransactionState.CONFIRMED, account: Long? = 1, other: Long? = null) = TransactionRow(
        Transaction(
            id = id, accountId = account, otherAccountId = other, amountMinor = 100, currency = "EGP", type = TransactionType.EXPENSE, merchant = null,
            time = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), state = state,
        ),
        accountName = null, accountLast4 = null, accountType = null, otherName = null, otherLast4 = null, otherType = null, category = null, messageCount = 0, sender = null, text = null, isHistory = false,
    )

    private fun List<TransactionRow>.ids(period: Period, account: Long? = null) = toExport(period, account, today).map { it.transaction.id }

    @Test
    fun `only what counts goes in the file`() {
        val rows = TransactionState.entries.mapIndexed { index, state -> row(index.toLong(), state = state) }
        assertEquals(setOf(TransactionState.UNREVIEWED, TransactionState.CONFIRMED), rows.toExport(Period.ALL, null, today).map { it.transaction.state }.toSet())
    }

    @Test
    fun `dates and accounts narrow it`() {
        val rows = listOf(row(1), row(2, today.minusDays(14)), row(3, today.minusMonths(1)), row(4, today.minusYears(1)), row(5, account = 2, other = 1), row(6, account = null))
        assertEquals(listOf(1L, 2, 3, 4, 5, 6), rows.ids(Period.ALL))
        assertEquals(listOf(1L, 2, 5, 6), rows.ids(Period.YEAR))
        assertEquals(listOf(1L, 2, 5, 6), rows.ids(Period.MONTH))
        assertEquals(listOf(3L), rows.ids(Period.LAST_MONTH), "December comes before January")
        assertEquals(listOf(1L, 2, 3, 4, 5), rows.ids(Period.ALL, 1))
    }
}
