package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Random days of purchases that name their day and the balance, and transfers that name their minute and no balance.
 * However late and mixed up their messages come, the account holds the same in the end. Every seed is fixed.
 */
class AnyOrderTest {

    private class Payment(val change: Long, val time: Long, val isPurchase: Boolean, val left: Long, val arrivedAt: Long) {
        /** When Daftar takes it to be. */
        val at get() = if (isPurchase) minOf(arrivedAt, END_OF_DAY) else time / MINUTE * MINUTE
        val earliest get() = if (isPurchase) 0 else at
    }

    private enum class Delivery { PROMPT, HELD, SHUFFLED }

    private fun day(random: Random, delivery: Delivery): List<Payment> {
        val spread = List(random.nextInt(2, 9)) { random.nextLong(6 * 60, 23 * 60) * MINUTE + random.nextLong(60) * SECOND }
        // On one day of three, half of them are in one minute.
        val times = if (random.nextInt(3) > 0) spread else spread.map { if (random.nextBoolean()) spread[0] / MINUTE * MINUTE + random.nextLong(60) * SECOND else it }
        val isBackAt = random.nextLong(8 * 60, 26 * 60) * MINUTE
        val isOffAt = isBackAt - random.nextLong(1, 10) * 60 * MINUTE
        return times.sorted().runningFold(listOf<Payment>()) { before, time ->
            val isPurchase = random.nextBoolean()
            // Never round, because a few round amounts can add up to one balance in two ways.
            val amount = random.nextLong(100, 200_000)
            val change = if (isPurchase || random.nextBoolean()) -amount else amount
            val arrivedAt = when {
                delivery == Delivery.PROMPT || time !in isOffAt..isBackAt -> time + random.nextLong(1, 9) * SECOND
                delivery == Delivery.HELD -> isBackAt + before.size * SECOND
                else -> isBackAt + random.nextLong(60) * SECOND / 10
            }
            before + Payment(change, time, isPurchase, (before.lastOrNull()?.left ?: OPENING) + change, arrivedAt)
        }.last()
    }

    @Test
    fun `every order ends in the same balance`() {
        val wrong = Delivery.entries.flatMap { delivery ->
            (0 until 2000).filter { seed ->
                val payments = day(Random(seed), delivery)
                val heard = payments.sortedBy { it.arrivedAt }.mapIndexed { index, payment -> index + 2L to payment }
                val movements = heard.map { (id, it) -> Movement(id, it.change, it.at, it.earliest) }
                val reports = heard.filter { it.second.isPurchase }.sortedWith(compareBy({ it.second.at }, { it.first }))
                    .map { (id, it) -> Reported(it.left, it.at, id, it.change, minOf(0, it.at - 60 * MINUTE)) }
                val last = reports.lastOrNull() ?: return@filter false
                val balance = settled(listOf(Reported(OPENING, -10 * 60 * MINUTE, 1, -100)) + reports, movements)
                balance + movements.filter { it.at > last.at }.sumOf { it.changeMinor } != payments.last().left
            }.map { "$delivery $it" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private companion object {
        const val SECOND = 1000L
        const val MINUTE = 60 * SECOND
        const val END_OF_DAY = (24 * 60 - 1) * MINUTE
        const val OPENING = 5_000_000L
    }
}
