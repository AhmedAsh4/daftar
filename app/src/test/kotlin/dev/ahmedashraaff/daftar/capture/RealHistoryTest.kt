package dev.ahmedashraaff.daftar.capture

import dev.ahmedashraaff.daftar.parsers.Kind
import dev.ahmedashraaff.daftar.parsers.readBankMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Instant
import java.util.Base64

/** Replays the maintainer's own history, which is never committed. Prints counts only. */
class RealHistoryTest {

    @Test
    fun `the guard never drops a transaction and matching stays plausible`() {
        val file = File(System.getProperty("daftar.privateDir").orEmpty(), "labelled.tsv")
        assumeTrue(file.exists(), "no private messages on this machine")
        val accounts = mutableMapOf<String, Long>()
        val recorded = mutableListOf<Recorded>()
        val results = sortedMapOf<String, Int>()
        var dropped = 0
        var codesKept = 0
        file.readLines().map { it.split('\t') }.sortedBy { it[3].toLong() }.forEach { (sender, label, _, arrived, body64) ->
            val body = String(Base64.getDecoder().decode(body64))
            val isSecret = isSecretCode(body)
            if (label != "NONE" && isSecret) dropped++
            if (label == "NONE" && !isSecret && Regex("password|code|كود", RegexOption.IGNORE_CASE).containsMatchIn(body)) codesKept++
            val read = readBankMessage(body, sender, Instant.ofEpochMilli(arrived.toLong())) ?: return@forEach
            val side = Side(read.accountLast4?.let { accounts.getOrPut(read.bank + it) { accounts.size + 1L } })
            val new = Payment(
                read.amountMinor, read.currency, read.occurredAt, setOf(sender), setOfNotNull(read.reference),
                side.takeIf { read.kind.isMoneyOut }, side.takeIf { !read.kind.isMoneyOut },
                canBeTransfer = !read.isCardPurchase && read.kind != Kind.REFUND && read.kind != Kind.CASH_WITHDRAWAL,
            )
            val match = match(new, recorded)
            results.merge(match.javaClass.simpleName, 1, Int::plus)
            when (match) {
                is Match.OtherHalf, is Match.Same -> {
                    val index = recorded.indexOfFirst { it.id == ((match as? Match.OtherHalf)?.id ?: (match as Match.Same).id) }
                    val old = recorded[index].payment
                    recorded[index] = recorded[index].copy(
                        payment = old.copy(
                            sources = old.sources + sender, references = old.references + new.references,
                            moneyOut = old.moneyOut ?: new.moneyOut, moneyIn = old.moneyIn ?: new.moneyIn,
                        ),
                    )
                }
                else -> recorded += Recorded(recorded.size + 1L, new)
            }
        }
        println("real history: $results, ${accounts.size} accounts; guard dropped $dropped transactions, kept $codesKept messages that mention a code")
        assertEquals(0, dropped)
    }
}
