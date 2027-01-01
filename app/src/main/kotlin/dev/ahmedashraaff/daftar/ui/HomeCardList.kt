package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.data.Category
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Tiles the user can put on Home, about this month or about now.
 * A number fits a small tile, half the width; a list needs a wide one.
 */
enum class HomeCard(val canBeSmall: Boolean = true, val canBeWide: Boolean = true) {
    ACCOUNTS(canBeSmall = false),
    SPENT,
    RECENT(canBeSmall = false),
    NET_WORTH(canBeWide = false),
    MONEY_IN(canBeWide = false),
    COMPARE(canBeWide = false),
    CASH(canBeWide = false),
    TOP_CATEGORIES(canBeSmall = false),
    COMING_UP(canBeSmall = false),
    FREE(canBeSmall = false),
    ;

    /** The size a tile has when it is added. */
    val isWideFirst get() = !canBeSmall
}

data class Tile(val card: HomeCard, val isWide: Boolean)

/** What there is, then where it went, then what is left of it. */
val DEFAULT_TILES = listOf(HomeCard.ACCOUNTS, HomeCard.SPENT, HomeCard.FREE).map { Tile(it, isWide = true) }

/** The tiles in [saved] order, as "SPENT:wide,CASH". Null means never changed. Names a newer or older version wrote are skipped. */
fun readTiles(saved: String?): List<Tile> {
    if (saved == null) return DEFAULT_TILES
    return saved.split(',').mapNotNull { entry ->
        val card = HomeCard.entries.firstOrNull { it.name == entry.substringBefore(':') } ?: return@mapNotNull null
        Tile(card, fitted(card, entry.endsWith(":wide")))
    }.distinctBy { it.card }
}

fun writeTiles(tiles: List<Tile>): String = tiles.joinToString(",") { if (it.isWide) "${it.card.name}:wide" else it.card.name }

private fun fitted(card: HomeCard, wantsWide: Boolean) = if (wantsWide) card.canBeWide else !card.canBeSmall

/** [card] moved to place [index], stopping at either end. */
fun List<Tile>.movedTo(card: HomeCard, index: Int): List<Tile> {
    val from = indexOfFirst { it.card == card }.takeIf { it >= 0 } ?: return this
    return toMutableList().apply { add(index.coerceIn(0, lastIndex), removeAt(from)) }
}

/** [card] moved [by] places, stopping at either end. */
fun List<Tile>.moved(card: HomeCard, by: Int): List<Tile> = movedTo(card, indexOfFirst { it.card == card } + by)

/** [card] made wide if small, or small if wide, where it can be both. */
fun List<Tile>.resized(card: HomeCard): List<Tile> = map { if (it.card == card) Tile(card, fitted(card, !it.isWide)) else it }

fun List<Tile>.added(card: HomeCard): List<Tile> = if (any { it.card == card }) this else this + Tile(card, card.isWideFirst)

fun List<Tile>.removed(card: HomeCard): List<Tile> = filter { it.card != card }

/**
 * The tiles as rows of the two-column grid: a wide tile alone, small ones in pairs. A small tile
 * with no small one after it sits alone at the start of its row, so the order never changes.
 */
fun tileRows(tiles: List<Tile>): List<List<Tile>> {
    val rows = mutableListOf<List<Tile>>()
    var at = 0
    while (at < tiles.size) {
        val tile = tiles[at]
        val next = tiles.getOrNull(at + 1)
        if (!tile.isWide && next != null && !next.isWide) {
            rows += listOf(tile, next)
            at += 2
        } else {
            rows += listOf(tile)
            at += 1
        }
    }
    return rows
}

/** Where a tile is on screen, in pixels. */
data class Spot(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun holds(x: Float, y: Float) = x in left..right && y in top..bottom
}

/** The place in [spots] (one per tile, in order) that a dragged tile's centre at [x], [y] is over, or null between tiles. */
fun dropIndex(x: Float, y: Float, spots: List<Spot?>): Int? = spots.indexOfFirst { it != null && it.holds(x, y) }.takeIf { it >= 0 }

/**
 * The part of the month before [month] to set against it, from and until, in epoch milliseconds:
 * the whole month, or only up to the same day while [month] is still going. Otherwise the
 * first days of a month would always look cheap.
 */
fun comparedRange(month: YearMonth, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
    val previous = month.minusMonths(1)
    val from = previous.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = if (YearMonth.from(today) == month) {
        previous.atDay(minOf(today.dayOfMonth, previous.lengthOfMonth())).plusDays(1)
    } else {
        month.atDay(1)
    }
    return from to end.atStartOfDay(zone).toInstant().toEpochMilli()
}

/** [byCategory] with what was spent on a category's children added to its own. */
fun byParent(byCategory: Map<Long?, Long>, categories: List<Category>): Map<Long?, Long> {
    val parents = categories.associate { it.id to it.parentId }
    return byCategory.entries.groupBy({ (id, _) -> parents[id] ?: id }) { it.value }.mapValues { it.value.sum() }
}

/** The [count] biggest amounts of [byCategory], biggest first. Money back that outweighs spending is left out. */
fun topSpending(byCategory: Map<Long?, Long>, count: Int = 3): List<Pair<Long?, Long>> =
    byCategory.filterValues { it > 0 }.toList().sortedByDescending { it.second }.take(count)

/** A part of a ring, in degrees, clockwise from its top. */
data class Arc(val from: Float, val sweep: Float)

/** [totalMinor] as a ring: an arc for each of [named], then one for the rest if there is any. Empty when nothing was spent. */
fun ringArcs(totalMinor: Long, named: List<Long>): List<Arc> {
    // Money back can make the parts more than the whole.
    val whole = maxOf(totalMinor, named.sum())
    if (whole <= 0) return emptyList()
    val gap = if (named.size + (if (whole > named.sum()) 1 else 0) > 1) 2f else 0f
    var from = 0f
    val arcs = named.map { amount ->
        val sweep = amount.toFloat() / whole * 360f
        Arc(from, (sweep - gap).coerceAtLeast(0.5f)).also { from += sweep }
    }
    return if (360f - from > gap) arcs + Arc(from, 360f - from - gap) else arcs
}

/** How much [now] differs from [before], as a whole percentage, or null when there was nothing before to compare with. */
fun percentChange(now: Long, before: Long): Int? = if (before <= 0) null else Math.round((now - before) * 100.0 / before).toInt()
