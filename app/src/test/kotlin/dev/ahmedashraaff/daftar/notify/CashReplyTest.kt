package dev.ahmedashraaff.daftar.notify

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CashReplyTest {

    private fun check(reply: String, vararg items: Pair<String?, Long>) =
        assertEquals(items.map { CashItem(it.first, it.second) }, readCashReply(reply), reply)

    @Test
    fun `items in either order, with either digits and any separator`() {
        check("غدا 120، مواصلات 40", "غدا" to 12000, "مواصلات" to 4000)
        check("١٢٠ غدا\nمواصلات ٤٠", "غدا" to 12000, "مواصلات" to 4000)
        check("lunch 120, taxi 40.5", "lunch" to 12000, "taxi" to 4050)
        check("120", null to 12000)
        check("غدا ١٢٫٥ جنيه،", "غدا" to 1250)
    }

    @Test
    fun `a comma before three digits is a thousands separator`() {
        check("غدا 1,200", "غدا" to 120000)
        check("rent 1,200, food 90", "rent" to 120000, "food" to 9000)
    }

    @Test
    fun `nothing is saved when any part is unclear`() {
        listOf("", "غدا", "غدا 120، مواصلات", "غدا 12,50", "غدا 120،40", "lunch 120 taxi 40", "غدا 0", "1,20,000").forEach {
            assertNull(readCashReply(it), it)
        }
    }

    @Test
    fun `check-in is daily, then weekly after three ignored, and skips pocket change`() {
        assertEquals(true, isCheckInDue(today = 100, lastCheckIn = 99, ignoredInARow = 2, cashMinor = 5001))
        assertEquals(false, isCheckInDue(today = 100, lastCheckIn = 100, ignoredInARow = 0, cashMinor = 90000))
        assertEquals(false, isCheckInDue(today = 100, lastCheckIn = 94, ignoredInARow = 3, cashMinor = 90000))
        assertEquals(true, isCheckInDue(today = 100, lastCheckIn = 93, ignoredInARow = 3, cashMinor = 90000))
        assertEquals(false, isCheckInDue(today = 100, lastCheckIn = 0, ignoredInARow = 0, cashMinor = 5000))
        assertEquals(false, isCheckInDue(today = 100, lastCheckIn = 0, ignoredInARow = 0, cashMinor = 0))
    }

    @Test
    fun `check-in also asks when no cash was ever written down, or more was spent than there was`() {
        assertEquals(true, isCheckInDue(today = 100, lastCheckIn = 0, ignoredInARow = 0, cashMinor = null))
        assertEquals(true, isCheckInDue(today = 100, lastCheckIn = 0, ignoredInARow = 0, cashMinor = -12000))
        assertEquals(false, isCheckInDue(today = 100, lastCheckIn = 94, ignoredInARow = 3, cashMinor = null))
    }

    @Test
    fun `separates items said in one breath`() {
        assertEquals("lunch 120, taxi 40", separateItems("Lunch 120 taxi 40.".replaceFirstChar(Char::lowercase)))
        assertEquals("lunch 120, taxi 40", separateItems("lunch 120 and taxi 40"))
        assertEquals("lunch 120, taxi 40", separateItems("lunch 120, taxi 40"))
        assertEquals("lunch 120 pounds, taxi 40 pounds", separateItems("lunch 120 pounds taxi 40 pounds"))
        assertEquals("غدا ١٢٠ جنيه, تاكسي ٤٠", separateItems("غدا ١٢٠ جنيه وتاكسي ٤٠"))
        assertEquals("غدا 120 جنيه", separateItems("غدا 120 جنيه"))
        assertEquals("40 taxi 120 lunch", separateItems("40 taxi 120 lunch"))
    }

    @Test
    fun `reads what was said once it is separated`() =
        assertEquals(listOf(CashItem("غدا", 12000), CashItem("تاكسي", 4000)), readCashReply(separateItems("غدا ١٢٠ جنيه وتاكسي ٤٠ جنيه.")))
}
