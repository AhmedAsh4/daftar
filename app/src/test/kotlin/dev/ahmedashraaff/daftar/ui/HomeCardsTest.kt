package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.ui.HomeCard.ACCOUNTS
import dev.ahmedashraaff.daftar.ui.HomeCard.BUDGETS
import dev.ahmedashraaff.daftar.ui.HomeCard.RECENT
import dev.ahmedashraaff.daftar.ui.HomeCard.SPENDING
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class HomeCardsTest {

    @Test
    fun startsWithWhatHomeShowedBefore() {
        assertEquals(DEFAULT_CARDS, readCards(null))
    }

    @Test
    fun keepsTheOrderAndAnEmptyHome() {
        val cards = listOf(RECENT, BUDGETS, SPENDING)
        assertEquals(cards, readCards(writeCards(cards)))
        assertEquals(emptyList<HomeCard>(), readCards(""))
    }

    @Test
    fun skipsNamesItDoesNotKnowAndRepeats() {
        assertEquals(listOf(RECENT, SPENDING), readCards("RECENT,GOALS,SPENDING,RECENT"))
    }

    @Test
    fun movesACardAndStopsAtTheEnds() {
        val cards = listOf(SPENDING, ACCOUNTS, RECENT)
        assertEquals(listOf(ACCOUNTS, SPENDING, RECENT), cards.moved(ACCOUNTS, -1))
        assertEquals(listOf(SPENDING, RECENT, ACCOUNTS), cards.moved(ACCOUNTS, 1))
        assertEquals(cards, cards.moved(SPENDING, -1))
        assertEquals(cards, cards.moved(RECENT, 1))
        assertEquals(cards, cards.moved(BUDGETS, 1))
    }

    private val heights = mapOf(SPENDING to 100, ACCOUNTS to 60, RECENT to 200)

    @Test
    fun staysPutUntilHalfWayOverTheNextCard() {
        val cards = listOf(SPENDING, ACCOUNTS, RECENT)
        assertEquals(cards to 30f, cards.dragged(SPENDING, 30f, heights))
        assertEquals(cards to -10f, cards.dragged(ACCOUNTS, -10f, heights))
    }

    @Test
    fun passesCardsAndKeepsTheRestOfTheDrag() {
        val cards = listOf(SPENDING, ACCOUNTS, RECENT)
        assertEquals(listOf(ACCOUNTS, SPENDING, RECENT) to -25f, cards.dragged(SPENDING, 35f, heights))
        assertEquals(listOf(ACCOUNTS, RECENT, SPENDING) to 0f, cards.dragged(SPENDING, 260f, heights))
        assertEquals(listOf(RECENT, SPENDING, ACCOUNTS) to 10f, cards.dragged(RECENT, -150f, heights))
    }

    @Test
    fun stopsAtTheEndsAndWithoutHeights() {
        val cards = listOf(SPENDING, ACCOUNTS, RECENT)
        assertEquals(cards to -500f, cards.dragged(SPENDING, -500f, heights))
        assertEquals(cards to 500f, cards.dragged(RECENT, 500f, heights))
        assertEquals(cards to 80f, cards.dragged(SPENDING, 80f, emptyMap()))
    }

    private fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun comparesARunningMonthWithTheSameDaysOfTheOneBefore() {
        val range = comparedRange(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 18), ZoneOffset.UTC)
        assertEquals(millis(LocalDate.of(2026, 11, 1)) to millis(LocalDate.of(2026, 11, 19)), range)
    }

    @Test
    fun comparesThe31stWithAllOfAShorterMonth() {
        val range = comparedRange(YearMonth.of(2027, 3), LocalDate.of(2027, 3, 31), ZoneOffset.UTC)
        assertEquals(millis(LocalDate.of(2027, 2, 1)) to millis(LocalDate.of(2027, 3, 1)), range)
    }

    @Test
    fun comparesAFinishedMonthWithAllOfTheOneBefore() {
        val range = comparedRange(YearMonth.of(2026, 10), LocalDate.of(2026, 12, 18), ZoneOffset.UTC)
        assertEquals(millis(LocalDate.of(2026, 9, 1)) to millis(LocalDate.of(2026, 10, 1)), range)
    }

    @Test
    fun picksTheBiggestSpendingFirst() {
        val byCategory = mapOf<Long?, Long>(1L to 500, 2L to 9_000, null to 1_200, 3L to -300, 4L to 0, 5L to 700)
        assertEquals(listOf<Pair<Long?, Long>>(2L to 9_000, null to 1_200, 5L to 700), topSpending(byCategory, 3))
    }
}
