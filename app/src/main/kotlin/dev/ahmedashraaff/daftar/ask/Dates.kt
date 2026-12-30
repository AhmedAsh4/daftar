package dev.ahmedashraaff.daftar.ask

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Whole days, both ends included. One that is still running goes on to its own last day, not only to today. */
data class Dates(val from: LocalDate, val to: LocalDate) {

    operator fun contains(day: LocalDate) = day in from..to

    val length get() = ChronoUnit.DAYS.between(from, to) + 1

    /** The calendar month or year this is, or null. */
    val month get() = YearMonth.from(from).takeIf { this == datesOf(it) }
    val year get() = from.year.takeIf { this == datesOf(it) }

    /** The same just before: the month before a month, and as many days before anything else. Before all time there is nothing. */
    fun before(): Dates = when {
        this == ALL_TIME -> this
        month != null -> datesOf(month!!.minusMonths(1))
        year != null -> datesOf(year!! - 1)
        else -> Dates(from.minusDays(length), from.minusDays(1))
    }

    /** Only as much of this as has passed of [running], so a month is not compared with the first days of the next. */
    fun asFarAs(running: Dates, today: LocalDate): Dates {
        val isAlike = month != null && running.month != null || year != null && running.year != null || length == running.length
        if (!isAlike || today !in running) return this
        return copy(to = minOf(to, from.plusDays(ChronoUnit.DAYS.between(running.from, today))))
    }

    companion object {
        val ALL_TIME = Dates(LocalDate.ofEpochDay(0), LocalDate.of(9999, 12, 31))
    }
}

fun datesOf(month: YearMonth) = Dates(month.atDay(1), month.atEndOfMonth())
fun datesOf(year: Int) = Dates(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
fun datesOf(day: LocalDate) = Dates(day, day)

/** The week [day] is in. It starts on Saturday. */
fun weekOf(day: LocalDate): Dates = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY)).let { Dates(it, it.plusDays(6)) }

/**
 * The days a period stands for, such as "last month", "5 march" or "thursday", or null when there are none. The model
 * only names the period: tools/ask/dates.py works out the same days. A month or a weekday is the latest that has started.
 */
fun datesOf(period: String, today: LocalDate): Dates? {
    val words = period.split(" ")
    val number = words[0].toIntOrNull()
    return when {
        period == "all time" -> Dates.ALL_TIME
        period == "today" -> datesOf(today)
        period == "yesterday" -> datesOf(today.minusDays(1))
        words.last() == "ago" -> unit(words[1].removeSuffix("s"), words[0].toLong(), today)
        words[0] == "this" -> unit(words[1], 0, today)
        words[0] == "last" && words.size == 2 -> unit(words[1], 1, today)
        // "last 3 months" is this month and the two before it.
        words[0] == "last" -> Dates(unit(words[2].removeSuffix("s"), words[1].toLong() - 1, today).from, today)
        words[0] in WEEKDAYS -> datesOf(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.valueOf(words[0].uppercase()))))
        number != null && words.size == 1 -> datesOf(number)
        number != null -> latest(number, monthOf(words[1]), today)?.let(::datesOf)
        else -> {
            val month = monthOf(words[0])
            datesOf(YearMonth.of(words.getOrNull(1)?.toInt() ?: if (month > today.month) today.year - 1 else today.year, month))
        }
    }
}

/** The day, week, month or year that lies [back] before the current one. */
private fun unit(name: String, back: Long, today: LocalDate): Dates = when (name) {
    "day" -> datesOf(today.minusDays(back))
    "week" -> weekOf(today.minusWeeks(back))
    "month" -> datesOf(YearMonth.from(today).minusMonths(back))
    else -> datesOf(today.year - back.toInt())
}

/** 29 February can be years back, and 31 February is never. */
private fun latest(day: Int, month: Month, today: LocalDate): LocalDate? = (0..8).firstNotNullOfOrNull { back ->
    try {
        LocalDate.of(today.year - back, month, day).takeIf { it <= today }
    } catch (_: DateTimeException) {
        null
    }
}

private fun monthOf(name: String) = Month.valueOf(name.uppercase())

val MONTHS = Month.entries.map { it.name.lowercase() }
val WEEKDAYS = DayOfWeek.entries.map { it.name.lowercase() }
