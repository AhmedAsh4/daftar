package dev.ahmedashraaff.daftar.widget

import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.Share
import dev.ahmedashraaff.daftar.data.Totals
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.totalsOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class WidgetFaceTest {

    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 27)

    private fun spent(minor: Long, category: Long?, day: LocalDate = today, type: TransactionType = TransactionType.EXPENSE) = Transaction(
        accountId = null, amountMinor = minor, currency = "EGP", type = type, merchant = null, categoryId = category,
        time = day.atTime(0, 5).atZone(zone).toInstant().toEpochMilli(), state = TransactionState.CONFIRMED,
    )

    private fun face(vararg transactions: Transaction, limit: Long = 0, day: LocalDate = today, categories: List<Category> = STARTER_CATEGORIES, shares: List<Share> = emptyList()) =
        widgetFace(transactions.toList(), categories, if (limit > 0) listOf(Budget(OVERALL, limit), Budget(1, 5)) else emptyList(), shares, day, zone)

    private fun WidgetFace.names() = top.map { (category, amount) -> category.nameEn to amount }

    @Test
    fun `counts today and the month, and not the month before`() {
        val face = face(spent(100_00, 1), spent(50_00, 1, today.minusDays(1)), spent(900_00, 1, LocalDate.of(2026, 11, 30)), limit = 1000_00)
        assertEquals(100_00, face.todayMinor)
        assertEquals(150_00, face.spentMinor)
        assertEquals(850_00, face.leftMinor)
        assertFalse(face.isOver)
    }

    @Test
    fun `is over only past a limit`() {
        assertTrue(face(spent(100_01, 1), limit = 100_00).isOver)
        assertFalse(face(spent(100_00, 1), limit = 100_00).isOver)
        assertFalse(face(spent(100_00, 1)).isOver)
    }

    @Test
    fun `offers the biggest categories, with children under their parent`() {
        // Fuel belongs to Transport.
        val face = face(spent(30_00, 1), spent(20_00, 3), spent(25_00, 4), spent(10_00, 8), spent(5_00, 9), spent(500_00, null))
        assertEquals(listOf("Transport" to 45_00L, "Groceries" to 30_00L, "Shopping" to 10_00L), face.names())
    }

    @Test
    fun `fills up from last month, then with starters`() {
        val first = LocalDate.of(2026, 12, 1)
        val face = face(spent(10_00, 9, first), spent(700_00, 8, LocalDate.of(2026, 11, 20)), day = first)
        assertEquals(listOf("Health" to 10_00L, "Shopping" to 0L, "Groceries" to 0L), face.names())
        assertEquals(listOf("Groceries", "Eating out", "Transport"), face().names().map { it.first })
    }

    @Test
    fun `counts only the user's own share of a purchase`() {
        val dinner = spent(300_00, 2, today.minusDays(1)).copy(id = 1)
        val payback = spent(200_00, null, type = TransactionType.REFUND).copy(id = 2)
        val face = face(dinner, payback, shares = listOf(Share(payback, dinner, 200_00)), limit = 1000_00)
        assertEquals(100_00, face.spentMinor)
        assertEquals("Eating out" to 100_00L, face.names().first())
        assertEquals(0, face.todayMinor)
    }

    @Test
    fun `leaves out what was deleted, and money back that outweighs spending`() {
        val own = listOf(Category(id = 40, nameEn = "Pets", nameAr = "حيوانات", icon = "dots", color = 0))
        assertEquals(listOf("Pets" to 7_00L), face(spent(7_00, 40), spent(9_00, 1), categories = own).names())
        val face = face(spent(5_00, 1), spent(20_00, 1, type = TransactionType.REFUND), spent(1_00, 9))
        assertEquals("Health" to 1_00L, face.names().first())
        assertEquals(-14_00, face.todayMinor)
    }

    private fun month(vararg transactions: Transaction) = totalsOf(transactions.toList(), emptyList())

    private fun limits(month: Totals, vararg budgets: Budget) =
        limitsOf(month, STARTER_CATEGORIES, budgets.toList()).map { (it.category?.nameEn ?: "month") to it.leftMinor }

    @Test
    fun `puts the limits closest to their end first, with children under their parent`() {
        // Fuel belongs to Transport.
        val month = month(spent(50_00, 1), spent(90_00, 2), spent(30_00, 3), spent(40_00, 4), spent(1_00, 8))
        val set = arrayOf(Budget(1, 100_00), Budget(2, 100_00), Budget(3, 100_00), Budget(8, 100_00), Budget(OVERALL, 1000_00))
        assertEquals(listOf("Eating out" to 10_00L, "Transport" to 30_00L, "Groceries" to 50_00L), limits(month, *set))
    }

    @Test
    fun `has the limit for the whole month while there is room`() {
        val month = month(spent(50_00, 1), spent(20_00, null))
        assertEquals(listOf("month" to 930_00L, "Groceries" to -10_00L), limits(month, Budget(1, 40_00), Budget(OVERALL, 1000_00)))
        // A limit of nothing is none, and that of a deleted category has nothing to show.
        assertEquals(emptyList<Any>(), limits(month, Budget(1, 0), Budget(999, 10_00)))
    }

    @Test
    fun `says when a limit is near and when it is over`() {
        fun limit(spent: Long) = Limit(null, spent, 100_00)
        assertEquals(listOf(false, true, true, false), listOf(79_99L, 80_00L, 100_00L, 100_01L).map { limit(it).isNear })
        assertEquals(listOf(false, false, false, true), listOf(79_99L, 80_00L, 100_00L, 100_01L).map { limit(it).isOver })
    }

    @Test
    fun `names the three biggest categories of a month and no others`() {
        val face = monthFace(YearMonth.of(2026, 12), month(spent(30_00, 1), spent(20_00, 3), spent(25_00, 4), spent(10_00, 8), spent(5_00, 9), spent(500_00, null)), STARTER_CATEGORIES)
        assertEquals(590_00, face.spentMinor)
        assertEquals(listOf("Transport" to 45_00L, "Groceries" to 30_00L, "Shopping" to 10_00L), face.top.map { (category, amount) -> category.nameEn to amount })
    }

    private fun account(type: AccountType, minor: Long?, currency: String = "EGP") =
        AccountRow(Account(name = "", type = type, currency = currency, reportedBalanceMinor = minor), 0, 0)

    @Test
    fun `has cash, banks and wallets less what a credit card owes, without gold and what is not known`() {
        val accounts = listOf(
            account(AccountType.CASH, 200_00), account(AccountType.BANK, 5000_00), account(AccountType.WALLET, 300_00), account(AccountType.BANK, null),
            account(AccountType.CARD, -310_50), account(AccountType.CARD, null), account(AccountType.GOLD, 10_00, "G21"),
        )
        assertEquals(5189_50, moneyOf(accounts, mapOf("G21" to 6000_000_000)))
        assertEquals(0, moneyOf(emptyList(), emptyMap()))
    }

    @Test
    fun `has other currencies in pounds, once their rate is known`() {
        val accounts = listOf(account(AccountType.BANK, 100_00), account(AccountType.BANK, 10_00, "USD"))
        assertEquals(600_00, moneyOf(accounts, mapOf("USD" to 50_000_000)))
        assertEquals(100_00, moneyOf(accounts, emptyMap()))
    }
}
