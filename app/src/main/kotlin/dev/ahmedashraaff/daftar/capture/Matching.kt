package dev.ahmedashraaff.daftar.capture

import java.time.Duration
import java.time.Instant

/** One side of a payment. [reported] is false when the other side's message merely named this account. */
data class Side(val accountId: Long?, val reported: Boolean = true)

/** What the duplicate and transfer rules need to know about a payment. */
data class Payment(
    val amountMinor: Long,
    val currency: String,
    val time: Instant,
    /** SMS senders and apps it was heard from. A bank's SMS and its app are two sources. */
    val sources: Set<String>,
    val references: Set<String>,
    val moneyOut: Side?,
    val moneyIn: Side?,
    /** False for card purchases, refunds and cash withdrawals, which are never half of a transfer. */
    val canBeTransfer: Boolean,
    /** InstaPay's part, which came on top of [amountMinor]. */
    val feeMinor: Long = 0,
)

data class Recorded(val id: Long, val payment: Payment)

sealed interface Match {
    data object None : Match
    /** The same payment, heard about again. */
    data class Same(val id: Long) : Match
    /** Probably the same payment, but an account is unknown. Count one, ask about the other. */
    data class MaybeSame(val id: Long) : Match
    /** The other half of a move between the user's own accounts. */
    data class OtherHalf(val id: Long) : Match
}

/** Applies the rules of design sections 5.5 and 5.6. The first rule that fits wins. */
fun match(new: Payment, recorded: List<Recorded>): Match {
    val candidates = recorded
        .filter { isSameAmount(it.payment, new) && it.payment.currency == new.currency }
        .sortedBy { gap(it.payment, new) }

    val sameDirection = candidates.mapNotNull { r -> accountsOnSharedSide(new, r.payment)?.let { r to it } }
    sameDirection.firstOrNull { (r, _) -> shareReference(r.payment, new) }?.let { return Match.Same(it.first.id) }

    val nearby = sameDirection.filter { (r, _) ->
        r.payment.sources.none { it in new.sources } && gap(r.payment, new) <= DUPLICATE_WINDOW
    }
    nearby.firstOrNull { (_, accounts) -> accounts.first != null && accounts.first == accounts.second }
        ?.let { return Match.Same(it.first.id) }
    nearby.firstOrNull { (_, accounts) -> accounts.first == null || accounts.second == null }
        ?.let { return Match.MaybeSame(it.first.id) }

    return candidates.firstOrNull { isOtherHalf(new, it.payment) }?.let { Match.OtherHalf(it.id) } ?: Match.None
}

/** Not every report of a payment shows its fee, so the totals may be all that agrees. */
private fun isSameAmount(a: Payment, b: Payment) = a.amountMinor == b.amountMinor || a.amountMinor + a.feeMinor == b.amountMinor + b.feeMinor

/** The account each payment gives for a side both reported, or null when they report no common side. */
private fun accountsOnSharedSide(a: Payment, b: Payment): Pair<Long?, Long?>? {
    fun shared(x: Side?, y: Side?) = if (x?.reported == true && y?.reported == true) x.accountId to y.accountId else null
    return shared(a.moneyOut, b.moneyOut) ?: shared(a.moneyIn, b.moneyIn)
}

private fun isOtherHalf(new: Payment, old: Payment): Boolean {
    if (!new.canBeTransfer || !old.canBeTransfer) return false
    if (gap(new, old) > TRANSFER_WINDOW && !shareReference(new, old)) return false
    return completes(new.moneyOut, new.moneyIn, old.moneyIn, old.moneyOut) ||
        completes(new.moneyIn, new.moneyOut, old.moneyOut, old.moneyIn)
}

/** Whether [new] reports the side [old] is missing, between two different known accounts. */
private fun completes(new: Side?, newOther: Side?, old: Side?, oldOther: Side?): Boolean {
    if (new?.reported != true || old?.reported != true) return false
    if (newOther?.reported == true || oldOther?.reported == true) return false
    if (new.accountId == null || old.accountId == null || new.accountId == old.accountId) return false
    return (oldOther?.accountId ?: new.accountId) == new.accountId && (newOther?.accountId ?: old.accountId) == old.accountId
}

private fun shareReference(a: Payment, b: Payment) = a.references.any { it in b.references }

private fun gap(a: Payment, b: Payment): Duration = Duration.between(a.time, b.time).abs()

private val DUPLICATE_WINDOW: Duration = Duration.ofMinutes(10)
private val TRANSFER_WINDOW: Duration = Duration.ofMinutes(30)
