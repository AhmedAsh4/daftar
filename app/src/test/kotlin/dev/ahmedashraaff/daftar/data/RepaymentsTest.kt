package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RepaymentsTest {

    private val people = 15L

    private fun purchase(id: Long, amount: Long, category: Long? = 2, state: TransactionState = TransactionState.CONFIRMED, currency: String = "EGP", rate: Long? = null) =
        Transaction(id, accountId = 1, amountMinor = amount, currency = currency, egpRateMicros = rate, type = TransactionType.EXPENSE, merchant = null, categoryId = category, time = id, state = state)

    private fun back(id: Long, amount: Long, state: TransactionState = TransactionState.CONFIRMED) =
        Transaction(id, accountId = 1, amountMinor = amount, currency = "EGP", type = TransactionType.REFUND, merchant = "TEST P", categoryId = people, time = id, state = state)

    private infix fun Transaction.repays(purchases: List<Transaction>) = purchases.map { Repaid(Repayment(id, it.id), this, it) }

    private fun List<Share>.amounts() = associate { (it.refund.id to it.purchase.id) to it.egpMinor }

    private fun totals(transactions: List<Transaction>, links: List<Repaid>) = totalsOf(transactions, cash = null, shares = sharesOf(links))

    @Test
    fun `a payback lowers the category of its purchase and the month stays the same`() {
        val dinner = purchase(1, 50000)
        val sara = back(2, 20000)
        val before = totals(listOf(dinner, sara), emptyList())
        val after = totals(listOf(dinner, sara), sara repays listOf(dinner))
        assertEquals(mapOf<Long?, Long>(2L to 50000, people to -20000), before.byCategory)
        assertEquals(mapOf<Long?, Long>(2L to 30000, people to 0), after.byCategory)
        assertEquals(before.spentMinor, after.spentMinor)
    }

    @Test
    fun `half of two purchases is half of each`() {
        val shares = sharesOf(back(3, 25000) repays listOf(purchase(1, 40000), purchase(2, 10000, category = 3)))
        assertEquals(mapOf((3L to 1L) to 20000L, (3L to 2L) to 5000L), shares.amounts())
    }

    @Test
    fun `no piaster is lost or made up by rounding`() {
        val purchases = listOf(purchase(1, 3333), purchase(2, 3333), purchase(3, 3334), purchase(4, 1))
        for (amount in listOf(1L, 2L, 100L, 4999L, 10000L, 10001L)) {
            val shares = sharesOf(back(9, amount) repays purchases)
            assertEquals(amount, shares.sumOf { it.egpMinor })
            assertTrue(shares.all { it.egpMinor in 0..it.purchase.amountMinor })
        }
        val large = 5_000_000_000L
        assertEquals(large, sharesOf(back(9, large) repays listOf(purchase(1, large), purchase(2, large))).sumOf { it.egpMinor })
    }

    @Test
    fun `several people can repay one purchase, but never more than it cost`() {
        val dinner = purchase(1, 30000)
        val all = listOf(back(2, 10000), back(3, 10000), back(4, 15000))
        val links = all.flatMap { it repays listOf(dinner) }
        assertEquals(mapOf((2L to 1L) to 10000L, (3L to 1L) to 10000L, (4L to 1L) to 10000L), sharesOf(links.reversed()).amounts())
        // The 50 pounds too many stay where they were.
        assertEquals(mapOf<Long?, Long>(2L to 0, people to -5000), totals(all + dinner, links).byCategory)
        assertEquals(-5000, totals(all + dinner, links).spentMinor)
    }

    @Test
    fun `a payback in a later month lowers the month of the purchase`() {
        val dinner = purchase(1, 50000)
        val sara = back(2, 20000)
        val links = sara repays listOf(dinner)
        val december = totals(listOf(dinner), links)
        val january = totals(listOf(sara, purchase(3, 7000)), links)
        assertEquals(30000, december.spentMinor)
        assertEquals(mapOf<Long?, Long>(2L to 30000), december.byCategory)
        assertEquals(7000, january.spentMinor)
        assertEquals(mapOf<Long?, Long>(people to 0, 2L to 7000), january.byCategory)
    }

    @Test
    fun `budgets count only the user's own share`() {
        val fuel = purchase(1, 10000, category = 4)
        val totals = totals(listOf(fuel, back(2, 4000)), back(2, 4000) repays listOf(fuel))
        assertEquals(6000, totals.spentOn(Budget(4, 1), STARTER_CATEGORIES))
        assertEquals(6000, totals.spentOn(Budget(3, 1), STARTER_CATEGORIES))
        assertEquals(6000, totals.spentOn(Budget(OVERALL, 1), STARTER_CATEGORIES))
    }

    @Test
    fun `a link to something that does not count changes nothing`() {
        val dinner = purchase(1, 50000)
        val sara = back(2, 20000)
        val useless = listOf(
            sara repays listOf(dinner.copy(state = TransactionState.DISMISSED)),
            sara repays listOf(dinner.copy(state = TransactionState.NEEDS_CHECK)),
            sara repays listOf(dinner.copy(type = TransactionType.TRANSFER)),
            sara repays listOf(purchase(1, 1000, currency = "USD")),
            sara.copy(type = TransactionType.INCOME) repays listOf(dinner),
            sara.copy(state = TransactionState.DISMISSED) repays listOf(dinner),
        )
        useless.forEach { assertEquals(emptyList<Share>(), sharesOf(it)) }
        // The purchase that still counts takes all of it.
        assertEquals(mapOf((2L to 3L) to 20000L), sharesOf(sara repays listOf(dinner.copy(state = TransactionState.DISMISSED), purchase(3, 30000))).amounts())
    }

    @Test
    fun `a purchase in dollars is repaid in pounds at its own rate`() {
        val abroad = purchase(1, 1000, currency = "USD", rate = 50_000_000)
        val totals = totals(listOf(abroad, back(2, 20000)), back(2, 20000) repays listOf(abroad))
        assertEquals(30000, totals.spentMinor)
        assertEquals(mapOf<Long?, Long>(2L to 30000, people to 0), totals.byCategory)
    }

    @Test
    fun `picking purchases shows what they would cost`() {
        val (dinner, coffee) = purchase(1, 40000) to purchase(2, 10000)
        val sara = back(3, 10000)
        val omar = back(4, 15000)
        val saved = sara repays listOf(coffee)
        val picked = sharesOf(saved.with(listOf(sara, omar), listOf(dinner)))
        assertEquals(15000L, dinner.costMinor(picked))
        assertEquals(10000L, coffee.costMinor(picked))
        assertEquals(emptyList<Repaid>(), saved.with(listOf(sara), emptyList()))
        // Income becomes money back once a purchase is picked.
        val received = omar.copy(type = TransactionType.INCOME, state = TransactionState.UNREVIEWED)
        assertEquals(25000L, dinner.costMinor(sharesOf(saved.with(listOf(received), listOf(dinner)))))
        assertEquals(null, purchase(5, 1000, currency = "USD").costMinor(picked))
    }

    @Test
    fun `the newest purchase before the payback comes first`() {
        val all = (1L..6L).map { purchase(it, 10000) } + back(7, 500) + purchase(8, 100, state = TransactionState.DISMISSED) + purchase(9, 100, currency = "USD")
        assertEquals(listOf(4L, 3L, 2L, 1L, 5L, 6L), all.repayable(4, emptyList(), emptySet()).map { it.id })
        val others = sharesOf(back(7, 10000) repays listOf(all[3])) + sharesOf(back(10, 9999) repays listOf(all[2]))
        assertEquals(listOf(3L, 2L, 1L, 5L, 6L), all.repayable(4, others, emptySet()).map { it.id })
        // What was picked before can always be unpicked.
        assertEquals(listOf(4L, 3L, 2L, 1L, 5L, 6L), all.repayable(4, others, setOf(4)).map { it.id })
    }
}
