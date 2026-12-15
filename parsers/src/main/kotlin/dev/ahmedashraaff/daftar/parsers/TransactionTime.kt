package dev.ahmedashraaff.daftar.parsers

import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The time written in the message, or [arrivedAt] when it has no clock time.
 *
 * NBE writes transfers as month-day and card purchases as day/month, usually without a
 * year. Every possible reading is tried and the one nearest to the arrival time wins.
 */
fun transactionTime(body: String, arrivedAt: Instant): Instant {
    val date = DATE.find(body) ?: return arrivedAt
    val clock = CLOCK.find(body) ?: GLUED_CLOCK.find(body) ?: return arrivedAt
    val (first, _, second, writtenYear) = date.destructured
    val arrivalYear = arrivedAt.atZone(CAIRO).year
    val years = when (writtenYear.length) {
        0 -> listOf(arrivalYear - 1, arrivalYear, arrivalYear + 1)
        2 -> listOf(2000 + writtenYear.toInt())
        else -> listOf(writtenYear.toInt())
    }
    return years
        .flatMap { y -> listOfNotNull(at(y, second, first, clock), at(y, first, second, clock)) }
        .minByOrNull { Duration.between(it, arrivedAt).abs() }
        ?.takeIf { Duration.between(it, arrivedAt).abs() <= MAX_DELAY }
        ?: arrivedAt
}

private fun at(year: Int, month: String, day: String, clock: MatchResult): Instant? = try {
    LocalDateTime.of(year, month.toInt(), day.toInt(), clock.groupValues[1].toInt(), clock.groupValues[2].toInt())
        .atZone(CAIRO).toInstant()
} catch (_: DateTimeException) {
    null
}

private val CAIRO = ZoneId.of("Africa/Cairo")
private val MAX_DELAY = Duration.ofDays(3)
private val DATE = Regex("""(?<![\d/-])(\d{1,2})([/-])(\d{1,2})(?:\2(\d{4}|\d{2}))?(?![\d/-])""")

// "14:05", or NBE's occasional "الساعة140533".
private val CLOCK = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")
private val GLUED_CLOCK = Regex("""الساع[ةه]\s*([01]\d|2[0-3])([0-5]\d)[0-5]\d(?!\d)""")
