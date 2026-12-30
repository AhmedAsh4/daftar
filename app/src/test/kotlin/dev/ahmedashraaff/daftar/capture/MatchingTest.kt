package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

class MatchingTest {

    private val start = Instant.parse("2026-03-15T10:00:00Z")
    private val accountA = 1L
    private val accountB = 2L

    private fun payment(
        minute: Long = 0,
        source: String = "BANK",
        reference: String? = null,
        out: Side? = null,
        into: Side? = null,
        amount: Long = 10_000,
        currency: String = "EGP",
        canBeTransfer: Boolean = true,
    ) = Payment(amount, currency, start.plusSeconds(minute * 60), setOf(source), setOfNotNull(reference), out, into, canBeTransfer)

    private fun match(new: Payment, vararg old: Payment) =
        match(new, old.mapIndexed { i, p -> Recorded(i + 1L, p) })

    // Duplicates

    @Test
    fun `same reference, amount and direction merge at any distance and from any source`() {
        val old = payment(reference = "r1", out = Side(accountA))
        assertEquals(Match.Same(1), match(payment(minute = 600, reference = "r1", out = Side(accountA)), old))
        assertEquals(Match.Same(1), match(payment(minute = 600, source = "APP", reference = "r1", out = Side(null)), old))
    }

    @Test
    fun `same reference in the other direction is not a duplicate`() {
        // A returned transfer carries the reference of the transfer it returns.
        val sent = payment(reference = "r1", out = Side(accountA))
        val returned = payment(minute = 5, reference = "r1", into = Side(accountA), canBeTransfer = false)
        assertEquals(Match.None, match(returned, sent))
    }

    @Test
    fun `two sources and the same account merge within ten minutes`() {
        val old = payment(out = Side(accountA))
        assertEquals(Match.Same(1), match(payment(minute = 10, source = "APP", out = Side(accountA)), old))
        assertEquals(Match.Same(1), match(payment(minute = -10, source = "APP", out = Side(accountA)), old))
        assertEquals(Match.None, match(payment(minute = 11, source = "APP", out = Side(accountA)), old))
    }

    @Test
    fun `an unknown account on either side asks instead of merging`() {
        assertEquals(Match.MaybeSame(1), match(payment(source = "APP", out = Side(null)), payment(out = Side(accountA))))
        assertEquals(Match.MaybeSame(1), match(payment(source = "APP", out = Side(accountA)), payment(out = Side(null))))
    }

    @Test
    fun `a sure match is preferred over an unsure one that is nearer`() {
        val unsure = payment(minute = 4, source = "OTHER", out = Side(null))
        val sure = payment(minute = 0, out = Side(accountA))
        assertEquals(Match.Same(2), match(payment(minute = 5, source = "APP", out = Side(accountA)), unsure, sure))
    }

    @Test
    fun `a report with the fee apart is the same payment as one with only the total`() {
        val total = payment(out = Side(accountA), amount = 50_050)
        val apart = payment(source = "APP", out = Side(accountA), amount = 50_000).copy(feeMinor = 50)
        assertEquals(Match.Same(1), match(apart, total))
        assertEquals(Match.Same(1), match(total, apart))
        assertEquals(Match.OtherHalf(1), match(payment(source = "OTHER", into = Side(accountB), amount = 50_000), apart))
        assertEquals(Match.None, match(payment(source = "OTHER", into = Side(accountB), amount = 50_000), total))
    }

    @Test
    fun `equal payments stay separate`() {
        val old = payment(out = Side(accountA))
        assertEquals(Match.None, match(payment(minute = 1, out = Side(accountA)), old), "two taxi fares")
        assertEquals(Match.None, match(payment(source = "APP", out = Side(accountB)), old), "different accounts")
        assertEquals(Match.None, match(payment(source = "APP", out = Side(accountA), amount = 10_001), old), "amount")
        assertEquals(Match.None, match(payment(source = "APP", out = Side(accountA), currency = "USD"), old), "currency")
    }

    // Transfers

    @Test
    fun `money out of one account and into another becomes a transfer, in either order`() {
        val out = payment(out = Side(accountA))
        val into = payment(minute = 30, source = "BANK2", into = Side(accountB))
        assertEquals(Match.OtherHalf(1), match(into, out))
        assertEquals(Match.OtherHalf(1), match(out, into))
    }

    @Test
    fun `transfer halves more than thirty minutes apart need the same reference`() {
        val out = payment(reference = "r1", out = Side(accountA))
        assertEquals(Match.None, match(payment(minute = 31, into = Side(accountB)), out))
        assertEquals(Match.OtherHalf(1), match(payment(minute = 600, reference = "r1", into = Side(accountB)), out))
    }

    @Test
    fun `no transfer without two different known accounts`() {
        val out = payment(out = Side(accountA))
        assertEquals(Match.None, match(payment(into = Side(accountA)), out))
        assertEquals(Match.None, match(payment(into = Side(null)), out))
        assertEquals(Match.None, match(payment(into = Side(accountB)), payment(out = Side(null))))
    }

    @Test
    fun `a card purchase somebody paid back is still spending`() {
        val purchase = payment(out = Side(accountA), canBeTransfer = false)
        assertEquals(Match.None, match(payment(minute = 3, into = Side(accountB)), purchase))
    }

    @Test
    fun `a paired transfer takes no third half but still absorbs duplicates of both sides`() {
        val paired = Payment(10_000, "EGP", start, setOf("BANK", "BANK2"), setOf("r1", "r2"), Side(accountA), Side(accountB), true)
        assertEquals(Match.None, match(payment(minute = 2, into = Side(accountB)), paired))
        assertEquals(Match.Same(1), match(payment(source = "APP", out = Side(accountA)), paired))
        assertEquals(Match.Same(1), match(payment(source = "APP", into = Side(accountB)), paired))
    }

    @Test
    fun `a message naming both accounts waits for exactly those accounts`() {
        val named = payment(out = Side(accountA), into = Side(accountB, reported = false))
        assertEquals(Match.OtherHalf(1), match(payment(minute = 1, into = Side(accountB)), named))
        assertEquals(Match.None, match(payment(minute = 1, into = Side(3L)), named))
    }
}
