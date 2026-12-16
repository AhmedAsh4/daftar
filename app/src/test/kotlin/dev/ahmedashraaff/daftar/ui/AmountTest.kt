package dev.ahmedashraaff.daftar.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AmountTest {

    @Test
    fun readsAmountsInBothKindsOfDigits() {
        assertEquals(24550L, readAmount("245.50"))
        assertEquals(24550L, readAmount("٢٤٥٫٥٠"))
        assertEquals(123400050L, readAmount("1,234,000.50"))
        assertEquals(120000L, readAmount("١٬٢٠٠"))
        assertEquals(1500L, readAmount("1.5", "KWD"))
        assertEquals(-10000L, readAmount("-100"))
        assertEquals(1200L, readAmount("12."))
    }

    @Test
    fun refusesACommaThatDoesNotSeparateThousands() {
        listOf("12,50", "1,5", "1,00,000", "١٢٬٥", ",5").forEach { assertNull(readAmount(it), it) }
    }

    @Test
    fun refusesWhatIsNotAnAmount() {
        listOf("", " ", "abc", "1e5", "1.2.3", "--5", "1.234").forEach { assertNull(readAmount(it), it) }
    }
}
