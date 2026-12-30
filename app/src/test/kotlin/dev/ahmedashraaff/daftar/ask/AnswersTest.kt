package dev.ahmedashraaff.daftar.ask

import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.Share
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.totalsOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class AnswersTest {

    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 29)
    private val december = datesOf(YearMonth.of(2026, 12))
    private val categories = STARTER_CATEGORIES
    private fun id(name: String) = categories.first { it.nameEn == name }.id

    private var last = 0L

    private fun row(
        day: String,
        merchant: String?,
        pounds: Long,
        category: String? = null,
        type: TransactionType = TransactionType.EXPENSE,
        state: TransactionState = TransactionState.CONFIRMED,
        currency: String = "EGP",
        duplicateOf: Long? = null,
        sender: String? = null,
    ) = TransactionRow(
        Transaction(
            ++last, 1, null, pounds * 100, currency, null, type, merchant, category?.let(::id),
            LocalDate.parse(day).atTime(23, 30).atZone(zone).toInstant().toEpochMilli(), state, duplicateOfId = duplicateOf,
        ),
        null, null, null, null, null, null, null, 0, sender, null, false,
    )

    private val uber = row("2026-12-27", "UBER *TRIP", 80, "Transport")
    private val fuel = row("2026-12-20", "TOTALENERGIES", 700, "Fuel")
    private val shop = row("2026-12-13", "CARREFOUR", 1200, "Groceries")
    private val dinner = row("2026-12-31", "RESTAURANT", 600, "Eating out")
    private val salary = row("2026-12-01", "Salary", 15000, type = TransactionType.INCOME)
    private val fromMona = row("2026-12-05", "Mona A", 200, "People", TransactionType.REFUND)
    private val giftFromMona = row("2026-12-06", "Mona A", 50, type = TransactionType.INCOME)
    private val unsure = row("2026-12-28", "UBER *TRIP", 90, state = TransactionState.NEEDS_CHECK)
    private val twice = row("2026-12-13", "CARREFOUR", 1200, state = TransactionState.NEEDS_CHECK, duplicateOf = shop.transaction.id)
    private val dismissed = row("2026-12-12", "UBER *TRIP", 999, state = TransactionState.DISMISSED)
    private val oldUber = row("2026-11-10", "UBER *TRIP", 100, "Transport")
    private val lateUber = row("2026-11-30", "UBER *TRIP", 40, "Transport")
    private val transfer = row("2026-12-02", null, 3000, type = TransactionType.TRANSFER)
    private val rows = listOf(dinner, unsure, uber, fuel, shop, twice, dismissed, giftFromMona, fromMona, transfer, salary, lateUber, oldUber)

    private fun ask(asked: Asked, rows: List<TransactionRow> = this.rows, shares: List<Share> = emptyList()) = answer(asked, rows, shares, categories, today, zone)

    private fun payments(asked: Asked) = ask(asked) as Answer.Payments

    @Test
    fun `a month is what Home says it is`() {
        val home = totalsOf(rows.filter { it.transaction.time >= december.from.atStartOfDay(zone).toInstant().toEpochMilli() }.map { it.transaction }, null, emptyList())
        val spent = payments(Asked(Kind.SPENT, december))
        assertEquals(home.spentMinor, spent.minor)
        assertEquals(home.uncountedMinor, spent.unchecked)
        assertEquals(listOf(dinner, uber, fuel, shop, fromMona), spent.rows)
        assertEquals(home.receivedMinor, payments(Asked(Kind.RECEIVED, december)).minor)
        val all = ask(Asked(Kind.BY_CATEGORY, december)) as Answer.Categories
        assertEquals(home.spentMinor to home.byCategory, all.minor to all.byCategory)
    }

    @Test
    fun `one shop, named in either script`() {
        listOf("Uber", "أوبر").forEach { name ->
            val spent = payments(Asked(Kind.SPENT, december, name = name))
            assertEquals(8000L, spent.minor)
            assertEquals(listOf(uber), spent.rows)
            // The one nobody checked is told apart, not added.
            assertEquals(9000L, spent.unchecked)
        }
        assertEquals(22000L, payments(Asked(Kind.SPENT, Dates.ALL_TIME, name = "Uber")).minor)
    }

    @Test
    fun `a payment without a name goes by who sent the message`() {
        val row = row("2026-12-10", null, 30, sender = "Vodafone")
        assertEquals(listOf(row), (ask(Asked(Kind.SPENT, december, name = "فودافون"), rows + row) as Answer.Payments).rows)
    }

    @Test
    fun `a category has its children in it`() {
        assertEquals(78000L, payments(Asked(Kind.SPENT, december, id("Transport"))).minor)
        assertEquals(70000L, payments(Asked(Kind.SPENT, december, id("Fuel"))).minor)
        assertEquals(8000L, payments(Asked(Kind.SPENT, december, id("Transport"), "Uber")).minor)
    }

    @Test
    fun `money back lowers the purchase it repays`() {
        val shares = listOf(Share(fromMona.transaction, dinner.transaction, 20000))
        val food = ask(Asked(Kind.SPENT, december, id("Eating out")), shares = shares) as Answer.Payments
        assertEquals(40000L, food.minor)
    }

    @Test
    fun `someone who paid you back sent you money too`() {
        assertEquals(25000L, payments(Asked(Kind.RECEIVED, december, name = "منى")).minor)
        assertEquals(1505000L, payments(Asked(Kind.RECEIVED, december)).minor)
    }

    @Test
    fun `this month is compared with the same days of the last`() {
        val asked = Asked(Kind.COMPARE, december, name = "Uber", than = december.before())
        val compared = ask(asked) as Answer.Compared
        // The ride on 30 November is a day too late for it.
        assertEquals(8000L to 10000L, compared.nowMinor to compared.beforeMinor)
        assertEquals(LocalDate.of(2026, 11, 29), compared.before.to)
        val whole = ask(Asked(Kind.COMPARE, december.before(), name = "Uber", than = december.before().before())) as Answer.Compared
        assertEquals(14000L to 0L, whole.nowMinor to whole.beforeMinor)
        // The record starts on 10 November, so October is not "less", and neither is the start of November.
        assertEquals(LocalDate.of(2026, 11, 10), whole.since)
        assertEquals(LocalDate.of(2026, 11, 10), compared.since)
        val earlier = row("2026-10-20", "SEOUDI", 10)
        assertEquals(null, (ask(asked, rows + earlier) as Answer.Compared).since)
    }

    @Test
    fun `the biggest come first, without money back`() {
        assertEquals(listOf(shop, fuel, dinner, uber), payments(Asked(Kind.BIGGEST, december)).rows)
    }

    @Test
    fun `nothing says whether there is something on other days`() {
        val october = datesOf(YearMonth.of(2026, 10))
        assertEquals(Answer.Nothing(isElsewhere = true), ask(Asked(Kind.SPENT, october, name = "Uber")))
        assertEquals(Answer.Nothing(isElsewhere = false), ask(Asked(Kind.SPENT, december, name = "IKEA")))
        assertEquals(Answer.Nothing(isElsewhere = false), ask(Asked(Kind.COMPARE, december, name = "IKEA", than = december.before())))
        // A second message about a payment that is there already is nothing by itself.
        assertEquals(Answer.Nothing(isElsewhere = false), ask(Asked(Kind.SPENT, december, name = "CARREFOUR"), listOf(twice)))
    }

    @Test
    fun `a currency without a rate is named, not counted`() {
        val abroad = row("2026-12-15", "AIRBNB", 62, "Travel", currency = "USD")
        val spent = ask(Asked(Kind.SPENT, december, id("Travel")), rows + abroad) as Answer.Payments
        assertEquals(0L to setOf("USD"), spent.minor to spent.unpriced)
        assertEquals(listOf(abroad), spent.rows)
    }
}
