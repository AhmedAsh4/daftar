package dev.ahmedashraaff.daftar.ui

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** Cards the user can put on Home, each about the month on screen unless its name says now. */
enum class HomeCard { SPENDING, CASH_FLOW, COMPARE, TOP_CATEGORIES, BUDGETS, ACCOUNTS, NET_WORTH, INSTALLMENTS, RECENT }

/** What Home showed before cards could be chosen, so nothing goes missing for anyone. */
val DEFAULT_CARDS = listOf(HomeCard.SPENDING, HomeCard.CASH_FLOW, HomeCard.ACCOUNTS, HomeCard.INSTALLMENTS, HomeCard.RECENT)

/** The cards in [saved] order. Null means never changed. Names a newer or older version wrote are skipped. */
fun readCards(saved: String?): List<HomeCard> {
    if (saved == null) return DEFAULT_CARDS
    return saved.split(',').mapNotNull { name -> HomeCard.entries.firstOrNull { it.name == name } }.distinct()
}

fun writeCards(cards: List<HomeCard>): String = cards.joinToString(",") { it.name }

/** [card] moved [by] places, stopping at either end. */
fun List<HomeCard>.moved(card: HomeCard, by: Int): List<HomeCard> {
    val from = indexOf(card).takeIf { it >= 0 } ?: return this
    val to = (from + by).coerceIn(0, lastIndex)
    return toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * Where [card] lands after being dragged [offset] pixels down (up when negative), passing each
 * neighbour once it is more than half way over it. Also gives what is left of the drag, so the
 * card stays under the finger. [heights] are the rows' heights in pixels.
 */
fun List<HomeCard>.dragged(card: HomeCard, offset: Float, heights: Map<HomeCard, Int>): Pair<List<HomeCard>, Float> {
    var cards = this
    var left = offset
    while (true) {
        val at = cards.indexOf(card).takeIf { it >= 0 } ?: return cards to left
        val down = left > 0
        val neighbour = cards.getOrNull(if (down) at + 1 else at - 1) ?: return cards to left
        val height = heights[neighbour]?.takeIf { it > 0 } ?: return cards to left
        if (abs(left) <= height / 2f) return cards to left
        cards = cards.moved(card, if (down) 1 else -1)
        left -= if (down) height else -height
    }
}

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

/** The [count] biggest amounts of [byCategory], biggest first. Money back that outweighs spending is left out. */
fun topSpending(byCategory: Map<Long?, Long>, count: Int = 5): List<Pair<Long?, Long>> =
    byCategory.filterValues { it > 0 }.toList().sortedByDescending { it.second }.take(count)
