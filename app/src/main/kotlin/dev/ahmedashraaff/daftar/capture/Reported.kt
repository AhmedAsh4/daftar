package dev.ahmedashraaff.daftar.capture

import java.time.Duration
import kotlin.math.abs

/**
 * What a bank said an account held after its payment [transactionId]. That one's [changeMinor] is null in another
 * currency. The payment was made between [earliest] and [at], because a message can come later than its payment.
 */
data class Reported(
    val balanceMinor: Long, val at: Long, val transactionId: Long?, val changeMinor: Long?,
    val earliest: Long = at - ABOUT_THE_SAME_TIME.toMillis(),
)

/** What one transaction did to one account, and when that account's bank says it did: at [at], or from [earliest] on when only the day is known. */
data class Movement(val transactionId: Long, val changeMinor: Long, val at: Long, val earliest: Long = at)

/** A [report] with the payments timed before it that are [missing] from its balance. */
class Settled(val report: Reported, val missing: List<Movement>) {
    val balanceMinor get() = report.balanceMinor + missing.total()
}

/** What the last of [reports], which are in the order of their time, says once every payment by then is in it. */
fun settled(reports: List<Reported>, movements: List<Movement>): Long =
    reports.fold(emptyList<Settled>()) { before, now -> before + Settled(now, missingFrom(now, before, movements)) }.last().balanceMinor

/**
 * The payments timed before [now] that its balance does not have in it yet.
 *
 * Some messages tell only the minute and some only the day, and they can arrive late and in any order, so of two payments
 * at about the same time nobody can say from the clock which came first. The balance can: from one [before] it, all
 * payments must lead to it. When they only do so without some that could be later, those came after it.
 */
fun missingFrom(now: Reported, before: List<Settled>, movements: List<Movement>): List<Movement> {
    val change = now.changeMinor ?: return emptyList()
    val others = movements.filter { it.at <= now.at && it.transactionId != now.transactionId }
    // The last balance that is surely older. Those after it can turn out to be newer than this one.
    val oldest = before.indexOfLast { it.report.at < now.earliest }.coerceAtLeast(0)
    val ways = before.indices.reversed().asSequence().takeWhile { it >= oldest }.flatMap { index ->
        val known = before[index]
        val newer = before.drop(index + 1).mapNotNullTo(mutableSetOf()) { it.report.transactionId }
        val since = others.filter { it.at > known.report.at }
        val missing = known.missing.filter { it.transactionId != now.transactionId }
        val unexplained = now.balanceMinor - known.report.balanceMinor - missing.total() - change - since.total()
        val open = since.filter { it.at >= now.earliest } + missing.map { it.copy(at = now.at, earliest = now.earliest) }
        waysToBeLate(open, newer, now).map { it to abs(unexplained + it.payments.total()) }
    }
    ways.firstOrNull { (_, left) -> left == 0L }?.let { return it.first.payments }
    // Fees come without a message, so a little may stay unexplained. More than that says nothing.
    return ways.filter { (way, left) -> way.isWhole && left <= MOST_UNTOLD && left * 20 <= abs(way.payments.total()) }
        .minByOrNull { (_, left) -> left }?.first?.payments.orEmpty()
}

/** Some [payments] that can all have come after a report. [isWhole] when none at about the same time is left out. */
private class Way(val payments: List<Movement>, val isWhole: Boolean)

/** Every choice of [payments] that the clock allows to be later than [now], wherever in its time that was. Those in [surely] are in each. */
private fun waysToBeLate(payments: List<Movement>, surely: Set<Long>, now: Reported): Sequence<Way> {
    if (!payments.mapTo(mutableSetOf()) { it.transactionId }.containsAll(surely)) return emptySequence()
    val moments = (payments.flatMap { listOf(it.at, it.earliest) } + now.at + now.earliest).distinct().filter { it in now.earliest..now.at }
    return moments.asSequence().filter { moment -> payments.none { it.transactionId in surely && it.at < moment } }.flatMap { moment ->
        val (later, others) = payments.filter { it.at >= moment }.partition { it.earliest > moment || it.transactionId in surely }
        // ponytail: every choice of the latest ten, which is 1,024. More than that in one moment are taken to be in the balance.
        val open = others.sortedWith(compareBy({ it.at }, { it.transactionId })).takeLast(MOST_AT_ONCE)
        val choices = open.fold(listOf(emptyList<Movement>())) { all, one -> all + all.map { it + one } }
        choices.asSequence().map { Way(later + it, isWhole = it.isEmpty() || it.size == open.size) }
    }
}

private fun List<Movement>.total() = sumOf { it.changeMinor }

/** How much later than the payment its message can come. */
private val ABOUT_THE_SAME_TIME: Duration = Duration.ofHours(1)

/** In the smallest unit, as fees are. */
private const val MOST_UNTOLD = 50_00L

private const val MOST_AT_ONCE = 10
