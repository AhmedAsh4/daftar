package dev.ahmedashraaff.daftar.parsers

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * InstaPay takes 0.1% of a transfer from the sender, at least 0.50 and at most 20 pounds, since 1 April 2025. Banks
 * report one total and never say what the fee was, and some transfers are free, such as those from the National Bank's
 * own app. So the fee is only taken out where the total itself shows it: people send round amounts, and 50.50 is 50
 * with its fee, while 500.00 or 123.95 could be anything and stay whole.
 *
 * Returns the fee inside [totalMinor] piasters, or null when it does not show.
 */
fun instaPayFee(totalMinor: Long): Long? {
    if (totalMinor % POUND != 0L) {
        // The fee has the piasters, so what was sent is the nearest whole amount below that leaves exactly that fee.
        return feesNear(totalMinor).firstOrNull { (totalMinor - it) % POUND == 0L && isFeeOf(it, totalMinor - it) }
    }
    // Both are whole pounds. Only a round amount with its fee on top looks like nothing else: 1,001 or 25,020.
    return feesNear(totalMinor).firstOrNull { fee ->
        val sent = totalMinor - fee
        fee % POUND == 0L && isFeeOf(fee, sent) && sent % (if (fee < MOST) 1_000 * POUND else 100 * POUND) == 0L
    }
}

private fun feesNear(totalMinor: Long): LongRange {
    val about = (totalMinor / 1001).coerceIn(LEAST, MOST)
    return (about - 1).coerceAtLeast(LEAST)..(about + 1).coerceAtMost(MOST)
}

/** Nobody says how a part of a piaster is rounded, so both ways are taken. */
private fun isFeeOf(feeMinor: Long, sentMinor: Long): Boolean {
    if (sentMinor < POUND) return false
    val down = (sentMinor / 1000).coerceIn(LEAST, MOST)
    val up = ((sentMinor + 999) / 1000).coerceIn(LEAST, MOST)
    return feeMinor == down || feeMinor == up
}

/** Whether [body], about money that went out, is about a transfer to someone over InstaPay's network and not a purchase there. */
internal fun isInstaPayTransfer(body: String): Boolean = SENT.containsMatchIn(body.replace(MARKS, ""))

internal fun hasInstaPayFees(at: Instant): Boolean = at >= FEES_START

private const val POUND = 100L
private const val LEAST = 50L
private const val MOST = 20 * POUND

private val FEES_START: Instant = LocalDate.of(2025, 4, 1).atStartOfDay(ZoneId.of("Africa/Cairo")).toInstant()

// "IPN payment", "شراء لحظي" and the National Bank's "(شبكة المدفوعات اللحظية) … عند" are purchases.
private val SENT = Regex("""\bIPN\s+transfer\b|تحويل\s+لحظي|التحويل\s+اللحظي|المدفوعات\s+اللحظية\s*\(IPN\)""", RegexOption.IGNORE_CASE)
private val MARKS = Regex("[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]")
