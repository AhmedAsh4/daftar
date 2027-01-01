package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.ui.HomeCard.ACCOUNTS
import dev.ahmedashraaff.daftar.ui.HomeCard.CASH
import dev.ahmedashraaff.daftar.ui.HomeCard.COMPARE
import dev.ahmedashraaff.daftar.ui.HomeCard.MONEY_IN
import dev.ahmedashraaff.daftar.ui.HomeCard.NET_WORTH
import dev.ahmedashraaff.daftar.ui.HomeCard.RECENT
import dev.ahmedashraaff.daftar.ui.HomeCard.SPENT
import dev.ahmedashraaff.daftar.ui.HomeCard.TOP_CATEGORIES
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class HomeCardsTest {

    private fun small(card: HomeCard) = Tile(card, isWide = false)
    private fun category(id: Long, parent: Long? = null) = Category(id, "Name", "اسم", "cart", 0, parent)
    private fun wide(card: HomeCard) = Tile(card, isWide = true)

    @Test
    fun startsWithTheUsualTiles() {
        assertEquals(DEFAULT_TILES, readTiles(null))
    }

    @Test
    fun keepsAccountsWide() {
        assertEquals(listOf(wide(ACCOUNTS)), readTiles("ACCOUNTS"))
        assertEquals(listOf(wide(ACCOUNTS)), listOf(wide(ACCOUNTS)).resized(ACCOUNTS))
    }

    @Test
    fun countsAChildCategoryWithItsParent() {
        val categories = listOf(category(3), category(4, parent = 3), category(5))
        assertEquals(mapOf(3L to 900L, 5L to 100L, null to 50L), byParent(mapOf(3L to 200, 4L to 700, 5L to 100, null to 50), categories))
    }

    @Test
    fun keepsTheOrderTheSizesAndAnEmptyHome() {
        val tiles = listOf(wide(RECENT), small(CASH), wide(SPENT), small(NET_WORTH))
        assertEquals("RECENT:wide,CASH,SPENT:wide,NET_WORTH", writeTiles(tiles))
        assertEquals(tiles, readTiles(writeTiles(tiles)))
        assertEquals(emptyList<Tile>(), readTiles(""))
    }

    @Test
    fun skipsNamesItDoesNotKnowAndRepeats() {
        assertEquals(listOf(wide(RECENT), small(CASH)), readTiles("RECENT:wide,GOALS,CASH,RECENT"))
    }

    @Test
    fun givesEachTileASizeItCanHave() {
        assertEquals(listOf(wide(TOP_CATEGORIES), small(CASH)), readTiles("TOP_CATEGORIES,CASH:wide"))
    }

    @Test
    fun movesATileAndStopsAtTheEnds() {
        val tiles = listOf(wide(SPENT), small(CASH), wide(RECENT))
        assertEquals(listOf(small(CASH), wide(SPENT), wide(RECENT)), tiles.moved(CASH, -1))
        assertEquals(listOf(small(CASH), wide(SPENT), wide(RECENT)), tiles.movedTo(CASH, -5))
        assertEquals(listOf(wide(SPENT), wide(RECENT), small(CASH)), tiles.movedTo(CASH, 9))
        assertEquals(tiles, tiles.moved(NET_WORTH, 1))
    }

    @Test
    fun resizesOnlyWhatCanChangeSize() {
        val tiles = listOf(wide(SPENT), small(CASH), wide(RECENT))
        assertEquals(listOf(small(SPENT), small(CASH), wide(RECENT)), tiles.resized(SPENT))
        assertEquals(tiles, tiles.resized(CASH))
        assertEquals(tiles, tiles.resized(RECENT))
    }

    @Test
    fun addsAtTheEndOnceAndRemoves() {
        val tiles = listOf(small(CASH))
        assertEquals(listOf(small(CASH), wide(TOP_CATEGORIES)), tiles.added(TOP_CATEGORIES))
        assertEquals(listOf(small(CASH), small(MONEY_IN)), tiles.added(MONEY_IN))
        assertEquals(tiles, tiles.added(CASH))
        assertEquals(emptyList<Tile>(), tiles.removed(CASH))
    }

    @Test
    fun pairsSmallTilesAndKeepsWideOnesAlone() {
        val tiles = listOf(wide(SPENT), small(MONEY_IN), small(COMPARE), small(CASH), wide(RECENT), small(NET_WORTH))
        assertEquals(
            listOf(listOf(wide(SPENT)), listOf(small(MONEY_IN), small(COMPARE)), listOf(small(CASH)), listOf(wide(RECENT)), listOf(small(NET_WORTH))),
            tileRows(tiles),
        )
    }

    @Test
    fun findsTheTileUnderADraggedOne() {
        val spots = listOf(Spot(0f, 0f, 400f, 100f), Spot(0f, 110f, 195f, 200f), null, Spot(205f, 110f, 400f, 200f))
        assertEquals(0, dropIndex(200f, 50f, spots))
        assertEquals(3, dropIndex(300f, 150f, spots))
        assertNull(dropIndex(200f, 150f, spots))
        assertNull(dropIndex(50f, 105f, spots))
    }

    @Test
    fun comparesInWholePercent() {
        assertEquals(25, percentChange(12_500, 10_000))
        assertEquals(-8, percentChange(9_200, 10_000))
        assertNull(percentChange(5_000, 0))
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

    @Test
    fun aRingHasAPartForEachNameAndOneForTheRest() {
        assertEquals(emptyList<Arc>(), ringArcs(0, emptyList()))
        assertEquals(listOf(Arc(0f, 360f)), ringArcs(50, listOf(50)))
        assertEquals(listOf(Arc(0f, 178f), Arc(180f, 88f), Arc(270f, 88f)), ringArcs(400, listOf(200, 100)))
        // Money back elsewhere made the month smaller than its parts.
        assertEquals(listOf(Arc(0f, 178f), Arc(180f, 178f)), ringArcs(10, listOf(200, 200)))
        // What is almost nothing can still be seen.
        assertEquals(0.5f, ringArcs(1_000_000, listOf(999_999, 1))[1].sweep)
    }
}
