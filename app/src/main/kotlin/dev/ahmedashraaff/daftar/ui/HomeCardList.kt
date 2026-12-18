package dev.ahmedashraaff.daftar.ui

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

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
