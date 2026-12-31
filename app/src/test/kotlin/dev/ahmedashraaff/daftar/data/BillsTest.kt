package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class BillsTest {

    private val today = LocalDate.parse("2026-12-27")
    private var lastId = 100L

    private fun day(text: String) = LocalDate.parse(text)

    private fun bill(name: String, amountMinor: Long, first: String, payments: Int? = null, every: Repeat = Repeat.MONTH, onDay: OnDay = OnDay.WAIT) =
        Bill(id = ++lastId, name = name, amountMinor = amountMinor, accountId = 1, every = every, firstDay = day(first).toEpochDay(), payments = payments, onDay = onDay)

    private fun paid(bill: Bill, day: String, amountMinor: Long? = bill.amountMinor, state: TransactionState? = TransactionState.CONFIRMED, isHeard: Boolean = true) =
        PaidBill(BillPayment(bill.id, day(day).toEpochDay(), ++lastId, bill.amountMinor), amountMinor, null, state, isHeard)

    private fun spent(name: String?, amountMinor: Long, on: String, account: Long? = 1, category: Long? = null, state: TransactionState = TransactionState.UNREVIEWED) =
        Transaction(++lastId, account, null, amountMinor, "EGP", null, TransactionType.EXPENSE, name, category, day(on).noon(), state)

    private fun Bill.with(vararg paid: PaidBill) = BillPlan(this, paid.toList())

    @Test
    fun `a bill from the 31st finds its day again after a shorter month`() =
        assertEquals(
            listOf("2027-01-31", "2027-02-28", "2027-03-31").map(::day),
            bill("Rent", 450_000, "2026-12-31").with().open().drop(1).take(3).toList(),
        )

    @Test
    fun `an installment ends and a paid one is not due again`() {
        val laptop = bill("Laptop", 185_000, "2026-11-05", payments = 3)
        val plan = laptop.with(paid(laptop, "2026-11-05"))
        assertEquals(day("2026-12-05"), plan.next)
        assertEquals(2, plan.left)
        assertEquals(370_000, listOf(plan).owedMinor(emptyMap()))
        assertEquals(1, laptop.copy(settledUntil = day("2026-12-27").toEpochDay()).with().left)
        assertNull(laptop.copy(settledUntil = day("2027-02-01").toEpochDay()).with().next)
    }

    @Test
    fun `a payment that did not happen leaves its day open`() {
        val gym = bill("Gym", 60_000, "2026-12-01")
        assertEquals(day("2026-12-01"), gym.with(paid(gym, "2026-12-01", state = TransactionState.DISMISSED)).next)
        // Skipped, so there is no transaction at all.
        assertEquals(day("2027-01-01"), gym.with(PaidBill(BillPayment(gym.id, day("2026-12-01").toEpochDay(), null, 60_000), null, null, null, false)).next)
    }

    @Test
    fun `everything due in the next days counts, also what is late`() {
        val plans = listOf(bill("Cleaning", 40_000, "2026-12-20", every = Repeat.WEEK).with(), bill("School", 900_000, "2027-03-01", every = Repeat.QUARTER).with())
        assertEquals(3 * 40_000, plans.dueMinor(day("2027-01-05"), emptyMap()))
    }

    @Test
    fun `an amount varies once it has changed twice`() {
        val water = bill("Water", 12_000, "2026-09-01")
        fun plan(vararg amounts: Long) = water.with(*amounts.mapIndexed { i, amount -> paid(water, "2026-%02d-01".format(9 + i), amount) }.toTypedArray())
        assertTrue(!plan(11_000, 11_000, 12_000, 12_000).isVarying)
        assertTrue(plan(11_000, 12_500, 12_000).isVarying)
    }

    @Test
    fun `the bill's name near its day is enough, whatever it cost this time`() {
        val plan = bill("Spotify", 9_000, "2027-01-02").with()
        assertEquals(true, plan.fit(spent("SPOTIFY P1A2 STOCKHOLM", 11_000, "2027-01-03", account = null), isHeard = true)?.isSure)
        // Three times as much is probably something else, so the user says.
        assertEquals(false, plan.fit(spent("SPOTIFY P1A2 STOCKHOLM", 27_000, "2027-01-03"), isHeard = true)?.isSure)
        assertNull(plan.fit(spent("SPOTIFY P1A2 STOCKHOLM", 27_000, "2026-12-20"), isHeard = true))
    }

    @Test
    fun `the same account and amount near the day are enough until another name or category speaks against it`() {
        val gym = bill("Gym", 60_000, "2026-12-28").copy(categoryId = 9)
        fun fit(payment: Transaction, bill: Bill = gym, isHeard: Boolean = true) = bill.with().fit(payment, isHeard)?.isSure
        assertEquals(true, fit(spent("FITNESS HUB EGY", 60_000, "2026-12-27")))
        assertEquals(false, fit(spent("FITNESS HUB EGY", 60_000, "2026-12-27", account = 2)))
        assertEquals(false, fit(spent("Seoudi", 60_000, "2026-12-27", category = 1)))
        // Once the bank's name for it is known, another name is another thing. So is one that the user typed.
        assertNull(fit(spent("Seoudi", 60_000, "2026-12-27"), gym.copy(shop = "fitness hub egy")))
        assertNull(fit(spent("Tea", 60_000, "2026-12-27"), isHeard = false))
        assertNull(fit(spent("Tea", 62_000, "2026-12-27"), isHeard = false))
        assertEquals(false, fit(spent(null, 60_000, "2026-12-27", account = 2), isHeard = false))
        assertEquals(false, fit(spent(null, 62_000, "2026-12-27")))
        assertEquals(false, fit(spent("FITNESS HUB EGY", 75_000, "2026-12-27")))
        assertNull(fit(spent("FITNESS HUB EGY", 76_000, "2026-12-27")))
        assertNull(fit(spent("Seoudi", 62_000, "2026-12-27", category = 1)))
        assertNull(fit(spent("Seoudi", 60_000, "2026-12-15")))
    }

    @Test
    fun `a late payment goes to the closest day`() {
        val rent = bill("Rent", 450_000, "2026-11-01")
        assertEquals(day("2026-12-01"), rent.with().fit(spent("Rent", 450_000, "2026-12-14"), isHeard = false)?.day)
        assertEquals(day("2026-11-01"), rent.with(paid(rent, "2026-12-01")).fit(spent("Rent", 450_000, "2026-11-20"), isHeard = false)?.day)
    }

    @Test
    fun `a bill written down by itself may still be heard about`() {
        val rent = bill("Rent", 450_000, "2026-12-01")
        assertEquals(day("2026-12-01"), rent.with(paid(rent, "2026-12-01", isHeard = false)).fit(spent("Rent", 450_000, "2026-12-03"), isHeard = true)?.day)
        assertNull(rent.with(paid(rent, "2026-12-01")).fit(spent("Rent", 450_000, "2026-12-03"), isHeard = true))
        // The bank can have a new name for it. Asking is better than counting it twice.
        val known = bill("Club", 60_000, "2026-12-27").copy(shop = "test club")
        val other = spent("TEST CO", 60_000, "2026-12-27")
        assertEquals(false, known.with(paid(known, "2026-12-27", isHeard = false)).fit(other, isHeard = true)?.isSure)
        assertNull(known.with(paid(known, "2026-12-27")).fit(other, isHeard = true))
    }

    private fun ask(plans: List<BillPlan>, vararg spent: Transaction, refusals: Set<BillRefusal> = emptySet(), oneOffs: Set<String> = emptySet()) =
        billQuestions(plans, spent.map { Spent(it, true) }, refusals, oneOffs, today)

    @Test
    fun `the user is asked about a payment nobody reported, after a few days or at once`() {
        fun asked(first: String, onDay: OnDay = OnDay.WAIT, again: String = "1970-01-01") =
            ask(listOf(bill("Water", 12_000, first, onDay = onDay).copy(askAgainOn = day(again).toEpochDay()).with())).size
        assertEquals(1, asked("2026-12-24"))
        assertEquals(0, asked("2026-12-25"))
        assertEquals(0, asked("2026-12-24", again = "2026-12-28"))
        assertEquals(1, asked("2026-12-27", OnDay.ASK))
        assertEquals(0, asked("2026-12-20", OnDay.WRITE))
        val rent = bill("Rent", 450_000, "2026-12-20", onDay = OnDay.WRITE)
        assertEquals(1, ask(listOf(rent.with(paid(rent, "2026-12-20", state = TransactionState.DISMISSED)))).size)
    }

    @Test
    fun `one question for each payment, and none again after a no`() {
        val gym = bill("Gym", 60_000, "2026-12-22").with()
        val card = spent("FITNESS HUB", 60_000, "2026-12-23", account = 2)
        val question = ask(listOf(gym), card, spent("GYM WEAR", 200_000, "2026-12-23")).single() as BillQuestion.IsThisIt
        assertEquals(card.id, question.transaction.id)
        assertEquals(gym.next, (ask(listOf(gym), card, refusals = setOf(BillRefusal(gym.bill.id, card.id))).single() as BillQuestion.IsItPaid).day)
        // A guess is asked about anyway.
        assertEquals(0, ask(listOf(gym), card.copy(state = TransactionState.NEEDS_CHECK)).size)
    }

    @Test
    fun `three payments a month apart are asked about once`() {
        val three = arrayOf(spent("Spotify", 9_000, "2026-12-02"), spent("Spotify", 9_000, "2026-11-02"), spent("Spotify", 8_500, "2026-10-02"))
        assertEquals(three.toList(), (ask(emptyList(), *three).single() as BillQuestion.DoesItRepeat).payments)
        assertEquals(0, ask(emptyList(), *three, oneOffs = setOf("spotify")).size)
        assertEquals(0, ask(emptyList(), *three, spent("Spotify", 9_000, "2026-12-20")).size)
        assertEquals(0, ask(emptyList(), three[0], three[1], spent("Spotify", 30_000, "2026-10-02")).size)
        assertEquals(0, ask(listOf(bill("Spotify", 9_000, "2027-01-02").with()), *three).size)
    }
}
