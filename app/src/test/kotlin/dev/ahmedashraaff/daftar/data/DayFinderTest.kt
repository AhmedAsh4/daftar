package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

class DayFinderTest {

    @Test
    fun `finds the same day as the calendar in any order of times`() {
        // Cairo changes its clocks at midnight, St John's did a minute after it, and Kathmandu is at a quarter of an hour.
        for (name in listOf("Africa/Cairo", "America/St_Johns", "Asia/Kathmandu", "UTC", "+02:00")) {
            val zone = ZoneId.of(name)
            val finder = DayFinder(zone)
            val changes = generateSequence(zone.rules.nextTransition(Instant.parse("2000-01-01T00:00:00Z"))) { zone.rules.nextTransition(it.instant) }
                .take(80).map { it.instant.toEpochMilli() }.toList()
            val near = changes.flatMap { at -> listOf(-7_200_000L, -3_600_000L, -1L, 0L, 1L, 3_600_000L, 7_200_000L).map { at + it } }
            val random = Random(1)
            val times = near + List(5_000) { random.nextLong(-100_000_000_000, 2_500_000_000_000) }
            (times + times.shuffled(random) + times.sortedDescending()).forEach {
                assertEquals(Instant.ofEpochMilli(it).atZone(zone).toLocalDate(), finder.dayOf(it), "$name $it")
            }
        }
    }
}
