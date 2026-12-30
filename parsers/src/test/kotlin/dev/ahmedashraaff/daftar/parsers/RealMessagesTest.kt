package dev.ahmedashraaff.daftar.parsers

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.Base64

/**
 * Runs the parsers over the maintainer's own messages, which are never committed. Skipped
 * everywhere else. Output is counts and masked shapes only.
 *
 * `private/labelled.tsv` columns: sender, expected [Kind] or NONE, amount, arrival in epoch ms, base64 body.
 */
class RealMessagesTest {

    private class Sample(val sender: String, val expected: String, val amount: String, val arrivedAt: Instant, val body: String)

    @Test
    fun `at least 98 percent of real transactions are read correctly and nothing else is`() {
        val file = File(System.getProperty("daftar.privateDir").orEmpty(), "labelled.tsv")
        assumeTrue(file.exists(), "no private messages on this machine")
        val samples = file.readLines().map { line ->
            val (sender, expected, amount, arrived, body) = line.split('\t')
            Sample(sender, expected, amount, Instant.ofEpochMilli(arrived.toLong()), String(Base64.getDecoder().decode(body)))
        }

        val problems = mutableMapOf<String, Int>()
        samples.groupBy { it.sender }.forEach { (sender, all) ->
            val real = all.filter { it.expected != "NONE" }
            var correct = 0
            var falseAlarms = 0
            val delays = mutableListOf<Long>()
            for (s in all) {
                val read = readBankMessage(s.body, s.sender, s.arrivedAt)
                val ok = if (s.expected == "NONE") read == null else {
                    read != null && read.kind.name == s.expected && read.accountLast4 != null &&
                        BigDecimal(read.amountMinor).movePointLeft(2).compareTo(BigDecimal(s.amount)) == 0
                }
                if (!ok) problems.merge("$sender want ${s.expected} got ${read?.kind}: ${shape(s.body)}", 1, Int::plus)
                if (s.expected == "NONE") { if (!ok) falseAlarms++ } else if (ok) {
                    correct++
                    delays += Duration.between(read!!.occurredAt, s.arrivedAt).toMinutes()
                }
            }
            delays.sort()
            println("$sender: $correct of ${real.size} transactions, $falseAlarms false alarms in ${all.size - real.size} other messages; " +
                "minutes from written time to arrival: min ${delays.firstOrNull()} median ${delays.getOrNull(delays.size / 2)} max ${delays.lastOrNull()}")
            val sent = all.filter { hasInstaPayFees(it.arrivedAt) && isInstaPayTransfer(it.body) }
                .mapNotNull { readBankMessage(it.body, it.sender, it.arrivedAt) }.filter { it.kind == Kind.EXPENSE }
            if (sent.isNotEmpty()) println("$sender: the fee shows in ${sent.count { it.instaPayFeeMinor != null }} of ${sent.size} InstaPay transfers")
            assertSoon { assertEquals(0, falseAlarms, "$sender false alarms") }
            assertSoon { assertTrue(correct >= real.size * 0.98, "$sender read $correct of ${real.size}") }
        }
        problems.entries.sortedByDescending { it.value }.take(15).forEach { println("${it.value} x ${it.key}") }
        failures.firstOrNull()?.let { throw it }
    }

    private val failures = mutableListOf<AssertionError>()

    private fun assertSoon(check: () -> Unit) {
        try { check() } catch (e: AssertionError) { failures += e }
    }

    private fun shape(body: String) =
        body.replace(Regex("""\d+"""), "0").replace(Regex("""\s+"""), " ").split(" ").take(6).joinToString(" ")
}
