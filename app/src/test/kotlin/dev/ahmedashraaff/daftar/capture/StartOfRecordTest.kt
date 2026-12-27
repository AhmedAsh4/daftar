package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration

class StartOfRecordTest {

    private val now = 1_800_000_000_000
    private fun daysAgo(days: Long) = now - Duration.ofDays(days).toMillis()

    @Test
    fun `a new record starts now, at zero`() = assertEquals(now, startOfRecord(now, oldestMessage = null))

    @Test
    fun `a restored one starts where it did before`() = assertEquals(daysAgo(10), startOfRecord(now, daysAgo(10)))

    @Test
    fun `no more than 90 days are read again`() = assertEquals(daysAgo(90), startOfRecord(now, daysAgo(400)))
}
