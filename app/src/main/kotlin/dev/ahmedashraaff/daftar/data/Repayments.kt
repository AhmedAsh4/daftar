package dev.ahmedashraaff.daftar.data

import androidx.room.Embedded
import androidx.room.Relation

// Money back lowers the purchase it repays: its category, in the month it was bought. Money back without a
// purchase lowers its own category in its own month.

/** A [Repayment] with both of its transactions, whatever month they are in. */
data class Repaid(
    @Embedded val link: Repayment,
    @Relation(parentColumn = "refundId", entityColumn = "id") val refund: Transaction,
    @Relation(parentColumn = "purchaseId", entityColumn = "id") val purchase: Transaction,
)

/** The part of [refund] that lowers what [purchase] cost, in piasters. */
data class Share(val refund: Transaction, val purchase: Transaction, val egpMinor: Long)

/**
 * Splits money back over the purchases it repays, by what each still costs: half of two purchases is half of each.
 * A purchase never costs less than nothing, so what is left over stays with the money back itself. Links to something
 * that does not count, is no longer a purchase or has no exchange rate are passed over, and work again once that changes.
 */
fun sharesOf(links: List<Repaid>): List<Share> {
    val left = mutableMapOf<Long, Long>()
    return links.filter { it.isUsable }.groupBy { it.refund.id }.values
        .sortedWith(compareBy({ it[0].refund.time }, { it[0].refund.id }))
        .flatMap { all ->
            val refund = all[0].refund
            val costs = all.map { it.purchase }.sortedBy { it.id }.map { it to left.getOrPut(it.id) { it.egpMinor() ?: 0 } }
            val cost = costs.sumOf { it.second }
            val repaid = minOf(refund.egpMinor() ?: 0, cost)
            if (repaid <= 0) return@flatMap emptyList()
            // Each share is the step between two rounded sums, so together they are exactly what was repaid.
            var costSoFar = 0L
            var repaidSoFar = 0L
            costs.map { (purchase, itsCost) ->
                costSoFar += itsCost
                val until = (repaid.toBigInteger() * costSoFar.toBigInteger() / cost.toBigInteger()).toLong()
                val share = until - repaidSoFar
                repaidSoFar = until
                left[purchase.id] = itsCost - share
                Share(refund, purchase, share)
            }
        }
}

private val Repaid.isUsable
    get() = refund.type == TransactionType.REFUND && refund.isCounted && refund.egpMinor() != null &&
        purchase.type == TransactionType.EXPENSE && purchase.isCounted && purchase.egpMinor() != null
