package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReportedTest {

    private val minute = 60_000L
    private val before = Reported(100000, at = 0, transactionId = 1, changeMinor = -5000)
    private val payback = Movement(3, 93000, at = 100 * minute)

    /** A purchase of 932.52, twenty seconds into the minute that the payback names. */
    private fun purchase(left: Long, change: Long? = -93252) = Reported(left, at = 100 * minute + 20_000, transactionId = 2, changeMinor = change)
    private fun missingFrom(now: Reported, before: Reported, movements: List<Movement>) =
        missingFrom(now, listOf(Settled(before, emptyList())), movements).sumOf { it.changeMinor }

    private fun missing(now: Reported, vararg others: Movement) =
        missingFrom(now, before, listOf(Movement(2, -93252, now.at)) + others)

    @Test
    fun `a payback the balance lacks is missing`() = assertEquals(93000, missing(purchase(left = 6748), payback))

    @Test
    fun `a payback the balance has is not`() = assertEquals(0, missing(purchase(left = 99748), payback))

    @Test
    fun `a fee nobody told about does not hide it`() {
        assertEquals(93000, missing(purchase(left = 6648), payback))
        assertEquals(0, missing(purchase(left = 99648), payback))
    }

    @Test
    fun `a dismissed purchase is still in the balance`() =
        assertEquals(0, missingFrom(purchase(left = 99748), before, listOf(payback)))

    @Test
    fun `only the latest of two is missing`() =
        assertEquals(93000, missing(purchase(left = 16748), Movement(4, 10000, at = 90 * minute), payback))

    @Test
    fun `both of two are missing`() =
        assertEquals(103000, missing(purchase(left = 6748), Movement(4, 10000, at = 99 * minute), payback))

    @Test
    fun `nothing is added when the balance cannot be explained`() {
        assertEquals(0, missing(purchase(left = 50000), payback))
        assertEquals(0, missing(purchase(left = 6748), payback.copy(at = 10 * minute)))
        assertEquals(0, missing(purchase(left = 6748, change = null), payback))
    }

    @Test
    fun `a large payback in the balance is not added because another payment was not told about`() =
        assertEquals(0, missing(purchase(left = 56748), payback.copy(changeMinor = 2_000_000)))
}
