package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.data.digitsOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class SearchTest {

    @Test
    fun `texts match in one case exactly when they match without regard to case`() {
        val all = (Char.MIN_VALUE..Char.MAX_VALUE).filterNot { it.isSurrogate() }
        val byText = all.groupBy { it.toString().inOneCase() }
        for (some in byText.values) for (one in some) assertEquals(true, one.toString().equals(some.first().toString(), ignoreCase = true), "$one")
        for (one in all) for (other in listOf(one.uppercaseChar(), one.lowercaseChar(), one.titlecaseChar())) {
            assertEquals(one.toString().equals(other.toString(), ignoreCase = true), one.toString().inOneCase() == other.toString().inOneCase(), "$one $other")
        }
    }

    @Test
    fun `writes an amount without decimals only when there are none`() {
        for (currency in listOf("EGP", "KWD", "JPY")) for (minor in (-1_100L..1_100L) + listOf(1_000_000L, 123_456_789L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            val amount = BigDecimal.valueOf(minor, digitsOf(currency))
            val expected = if (amount.stripTrailingZeros().scale() <= 0) amount.toBigInteger().toString() else amount.toPlainString()
            assertEquals(expected, writeAmount(minor, currency))
        }
    }
}
