package dev.ahmedashraaff.daftar.parsers

import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The time written in the message, or [arrivedAt] when it has none. A date without a clock
 * time still counts: a purchase reported after midnight belongs to the day before.
 *
 * NBE writes transfers as month-day and card purchases as day/month, usually without a
 * year. Every possible reading is tried and the one nearest to the arrival time wins.
 */
fun transactionTime(body: String, arrivedAt: Instant): Instant {
    val date = DATE.find(body) ?: return arrivedAt
    val clock = clockIn(body)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
    val (first, _, second, writtenYear) = date.destructured
    val arrivalYear = arrivedAt.atZone(CAIRO).year
    val years = when (writtenYear.length) {
        0 -> listOf(arrivalYear - 1, arrivalYear, arrivalYear + 1)
        2 -> listOf(2000 + writtenYear.toInt())
        else -> listOf(writtenYear.toInt())
    }
    val time = years
        .flatMap { y -> at(y, second, first, clock ?: END_OF_DAY) + at(y, first, second, clock ?: END_OF_DAY) }
        .minByOrNull { Duration.between(it, arrivedAt).abs() }
        ?.takeIf { Duration.between(it, arrivedAt).abs() <= MAX_DELAY }
        ?: arrivedAt
    // The end of today, or a day still to come, says less than the arrival time does.
    return if (clock == null) minOf(time, arrivedAt) else time
}

internal fun tellsOnlyTheDay(body: String): Boolean = DATE.containsMatchIn(body) && clockIn(body) == null

internal fun startOfDay(time: Instant): Instant = time.atZone(CAIRO).toLocalDate().atStartOfDay(CAIRO).toInstant()

private fun clockIn(body: String): MatchResult? = CLOCK.find(body) ?: GLUED_CLOCK.find(body)

/** Two moments in the hour that comes twice when summer time ends, and none for a date that does not exist. */
private fun at(year: Int, month: String, day: String, clock: Pair<Int, Int>): List<Instant> = try {
    val time = LocalDateTime.of(year, month.toInt(), day.toInt(), clock.first, clock.second).atZone(CAIRO)
    listOf(time.toInstant(), time.withLaterOffsetAtOverlap().toInstant()).distinct()
} catch (_: DateTimeException) {
    emptyList()
}

private val CAIRO = ZoneId.of("Africa/Cairo")
private val END_OF_DAY = 23 to 59
private val MAX_DELAY = Duration.ofDays(3)
private val DATE = Regex("""(?<![\d/-])(\d{1,2})([/-])(\d{1,2})(?:\2(\d{4}|\d{2}))?(?![\d/-])""")

// "14:05", or NBE's occasional "الساعة140533".
private val CLOCK = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")
private val GLUED_CLOCK = Regex("""الساع[ةه]\s*([01]\d|2[0-3])([0-5]\d)[0-5]\d(?!\d)""")
