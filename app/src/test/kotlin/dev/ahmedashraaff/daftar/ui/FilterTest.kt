package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FilterTest {

    private val categories = listOf(
        Category(3, "Transport", "مواصلات", "car", 0),
        Category(4, "Fuel", "بنزين", "fuel", 0, parentId = 3),
    )

    private fun row(type: TransactionType, categoryId: Long? = null, accountId: Long? = 1, otherAccountId: Long? = null) = TransactionRow(
        Transaction(type = type, amountMinor = 100, currency = "EGP", merchant = null, time = 0, state = TransactionState.CONFIRMED, categoryId = categoryId, accountId = accountId, otherAccountId = otherAccountId),
        null, null, null, null, null, null, categories.firstOrNull { it.id == categoryId }, 0, null, null, false,
    )

    @Test
    fun letsEverythingThroughWhenOff() {
        assertFalse(Filter().isOn)
        assertTrue(Filter().lets(row(TransactionType.TRANSFER), categories))
    }

    @Test
    fun countsMoneyBackAsReceived() {
        val received = Filter(type = TransactionType.INCOME)
        assertTrue(received.lets(row(TransactionType.INCOME), categories))
        assertTrue(received.lets(row(TransactionType.REFUND), categories))
        assertFalse(received.lets(row(TransactionType.EXPENSE), categories))
    }

    @Test
    fun findsAChildUnderItsParentCategory() {
        assertTrue(Filter(categoryId = 3).lets(row(TransactionType.EXPENSE, categoryId = 4), categories))
        assertFalse(Filter(categoryId = 4).lets(row(TransactionType.EXPENSE, categoryId = 3), categories))
    }

    @Test
    fun findsATransferFromEitherAccount() {
        val transfer = row(TransactionType.TRANSFER, accountId = 1, otherAccountId = 2)
        assertTrue(Filter(accountId = 1).lets(transfer, categories))
        assertTrue(Filter(accountId = 2).lets(transfer, categories))
        assertFalse(Filter(accountId = 3).lets(transfer, categories))
    }

    @Test
    fun findsAnAmountTheWayItIsShown() {
        val rent = row(TransactionType.EXPENSE).transaction.copy(amountMinor = 124_050)
        assertTrue(rent.isAmount("1,240"))
        assertTrue(rent.isAmount("1,240.50"))
        assertFalse(rent.isAmount("1,250"))
        // A comma in a sentence is no amount.
        assertFalse(rent.isAmount(","))
    }
}
