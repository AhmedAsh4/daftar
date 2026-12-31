package dev.ahmedashraaff.daftar.capture

import java.time.Duration
import kotlin.math.abs

/** What a bank said an account held after its payment [transactionId]. That one's [changeMinor] is null in another currency. */
data class Reported(val balanceMinor: Long, val at: Long, val transactionId: Long?, val changeMinor: Long?)

/** What one transaction did to one account, and when that account's bank says it did. */
data class Movement(val transactionId: Long, val changeMinor: Long, val at: Long)

/**
 * What payments timed before [now] add up to that its balance does not have in it yet.
 *
 * Some messages tell only the minute and some only the day, so of two payments at about the same time nobody can say
 * from the clock which came first. The balance can: from the one [before] it, all payments must lead to it. When they
 * only do so without the latest ones, those came after it.
 */
fun missingFrom(now: Reported, before: Reported, movements: List<Movement>): Long {
    if (now.changeMinor == null) return 0
    val others = movements.filter { it.at > before.at && it.at <= now.at && it.transactionId != now.transactionId }
    val unexplained = now.balanceMinor - before.balanceMinor - now.changeMinor - others.sumOf { it.changeMinor }
    return others
        .filter { it.at >= now.at - ABOUT_THE_SAME_TIME.toMillis() }
        .sortedWith(compareByDescending<Movement> { it.at }.thenByDescending { it.transactionId })
        .runningFold(0L) { sum, movement -> sum + movement.changeMinor }
        // Fees come without a message, so a little may stay unexplained. More than that says nothing.
        .filter { abs(unexplained + it) * 20 <= abs(it) }
        .minByOrNull { abs(unexplained + it) }
        ?: 0
}

/** How much later than the payment its message can come. */
internal val ABOUT_THE_SAME_TIME: Duration = Duration.ofHours(1)
