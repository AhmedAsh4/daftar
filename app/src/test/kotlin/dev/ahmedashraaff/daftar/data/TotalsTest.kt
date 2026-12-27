package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.YearMonth

class TotalsTest {

    private fun transaction(
        amount: Long,
        type: TransactionType = TransactionType.EXPENSE,
        state: TransactionState = TransactionState.UNREVIEWED,
        currency: String = "EGP",
        rate: Long? = null,
        category: Long? = null,
        other: Long? = null,
        time: Long = 0,
        duplicateOf: Long? = null,
    ) = Transaction(
        accountId = 1, otherAccountId = other, amountMinor = amount, currency = currency, egpRateMicros = rate, type = type,
        merchant = null, categoryId = category, time = time, state = state, duplicateOfId = duplicateOf,
    )

    @Test
    fun `only settled spending counts, refunds reduce it and income stays apart`() {
        val totals = totalsOf(
            listOf(
                transaction(10000, category = 3),
                transaction(5000, state = TransactionState.CONFIRMED, category = 4),
                transaction(2000, type = TransactionType.REFUND, category = 3),
                transaction(90000, type = TransactionType.INCOME),
                transaction(70000, type = TransactionType.TRANSFER),
                transaction(40000, type = TransactionType.CORRECTION),
                transaction(1240, state = TransactionState.NEEDS_CHECK),
                transaction(10000, state = TransactionState.NEEDS_CHECK, duplicateOf = 1),
                transaction(99999, state = TransactionState.DISMISSED),
            ),
            cash = null, shares = emptyList(),
        )
        assertEquals(13000, totals.spentMinor)
        assertEquals(90000, totals.receivedMinor)
        assertEquals(1240, totals.uncountedMinor)
        assertEquals(1, totals.uncountedCount)
        assertEquals(mapOf<Long?, Long>(3L to 8000, 4L to 5000), totals.byCategory)
    }

    @Test
    fun `a foreign purchase counts at its stored rate, or on its own without one`() {
        val totals = totalsOf(
            listOf(
                transaction(999, currency = "USD", rate = 47_500_000),
                transaction(1250, currency = "KWD", rate = 154_000_000),
                transaction(500, currency = "EUR"),
            ),
            cash = null, shares = emptyList(),
        )
        assertEquals(47453 + 19250, totals.spentMinor)
        assertEquals(mapOf("EUR" to 500L), totals.foreignSpending)
    }

    @Test
    fun `cash withdrawn before tracking started is shown apart`() {
        val cash = Account(id = 9, name = "", type = AccountType.CASH, currency = "EGP", openingAt = 100)
        val totals = totalsOf(
            listOf(
                transaction(30000, type = TransactionType.TRANSFER, other = 9, time = 50),
                transaction(20000, type = TransactionType.TRANSFER, other = 9, time = 150),
            ),
            cash, shares = emptyList(),
        )
        assertEquals(30000, totals.cashNotItemisedMinor)
        assertEquals(0, totals.spentMinor)
    }

    @Test
    fun `children count towards their parent's budget, never the other way round`() {
        val totals = totalsOf(listOf(transaction(100, category = 3), transaction(50, category = 4), transaction(7)), cash = null, shares = emptyList())
        fun spent(id: Long) = totals.spentOn(Budget(id, 1), STARTER_CATEGORIES)
        assertEquals(150, spent(3))
        assertEquals(50, spent(4))
        assertEquals(157, spent(OVERALL))
    }

    @Test
    fun `each budget warning is given once a month`() {
        val december = YearMonth.of(2026, 12)
        assertNull(Budget(0, 10000).alertDue(7999, december))
        assertEquals(80, Budget(0, 10000).alertDue(8000, december))
        assertNull(Budget(0, 10000, "2026-12 80").alertDue(9999, december))
        assertEquals(100, Budget(0, 10000, "2026-12 80").alertDue(10000, december))
        assertNull(Budget(0, 10000, "2026-12 100").alertDue(20000, december))
        assertEquals(80, Budget(0, 10000, "2026-11 100").alertDue(8500, december))
    }

    @Test
    fun `merchants keep their category across branches`() {
        assertEquals(merchantKey("TEST MARKET - 0012"), merchantKey("Test Market 99"))
        fun category(merchant: String) = STARTER_CATEGORIES.firstOrNull { it.id == starterCategoryId(merchant) }?.nameEn
        assertEquals("Groceries", category("CARREFOUR MAADI 12"))
        assertEquals("Transport", category("مواصلات"))
        assertEquals("Eating out", category("غدا"))
        assertEquals("Fuel", category("CHILLOUT 004"))
        assertNull(category("UNKNOWN PLACE"))
        assertEquals("Subscriptions", category("Google GOOGLE*ONE 01M"))
        assertEquals("Fuel", category("WATANYA TEST"))
        // Banks hide most letters of a person's name. One star only joins a payment service and its shop.
        assertEquals("People", category("TEST P***** N****"))
        assertEquals("People", category("تجربة ا******"))
        assertNull(category("PAYTEST*UNKNOWN PLACE"))
        // A top-up is no person and no petrol, and the payment service is not the shop.
        assertEquals("Phone and internet", category("Mobile R*******"))
        assertEquals("Fuel", category("MOBIL TEST"))
        assertEquals("Eating out", category("FAWRYPF*TEST CAFE"))
        assertEquals("Bills", category("FAWRY TEST"))
    }
}
