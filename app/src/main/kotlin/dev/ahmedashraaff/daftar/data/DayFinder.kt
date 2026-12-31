package dev.ahmedashraaff.daftar.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Finds the days of many times in one [zone]. It asks the zone only when a time is on the other side of a clock change
 * than the one before, and makes a date only when the day is another. For one thread.
 */
class DayFinder(private val zone: ZoneId = ZoneId.systemDefault()) {
    private var from = 0L
    private var until = 0L
    private var offset = 0L
    private var day = LocalDate.ofEpochDay(0)

    fun dayOf(epochMillis: Long): LocalDate {
        if (epochMillis !in from until until) {
            val at = Instant.ofEpochMilli(epochMillis)
            offset = zone.rules.getOffset(at).totalSeconds * 1000L
            // A change exactly at this time has happened already.
            from = zone.rules.previousTransition(at.plusMillis(1))?.instant?.toEpochMilli() ?: Long.MIN_VALUE
            until = zone.rules.nextTransition(at)?.instant?.toEpochMilli() ?: Long.MAX_VALUE
        }
        val epochDay = Math.floorDiv(epochMillis + offset, MILLIS_A_DAY)
        if (epochDay != day.toEpochDay()) day = LocalDate.ofEpochDay(epochDay)
        return day
    }

    private companion object {
        const val MILLIS_A_DAY = 86_400_000L
    }
}
