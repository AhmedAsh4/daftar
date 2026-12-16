package dev.ahmedashraaff.daftar.capture

import java.math.BigDecimal
import java.util.Currency

/** What can be told about a payment in an unknown wording. The user always checks it. */
data class Guess(val amountMinor: Long, val currency: String, val kind: GuessedKind, val merchant: String? = null)

/** Money as a message names it. [isBalance] when the words before it say it is what is left. */
data class Amount(val written: String, val minor: Long, val currency: String, val isBalance: Boolean)

enum class GuessedKind { MONEY_OUT, MONEY_IN, REFUND, CASH_WITHDRAWAL }

/** What plain rules make of [text]. Null when it names no amount of money. */
fun guess(text: String): Guess? {
    val amounts = amountsIn(text)
    // The balance usually comes last and is named, so the first amount without such a name is the payment.
    val amount = amounts.firstOrNull { !it.isBalance } ?: amounts.firstOrNull() ?: return null
    return Guess(amount.minor, amount.currency, kindOf(text.replace(MARKS, "")))
}

/** Every amount of money in [text], in order. */
fun amountsIn(text: String): List<Amount> {
    val plain = text.replace(MARKS, "")
    var previousEnd = 0
    return AMOUNT.findAll(plain).mapNotNull { match ->
        // Only the words since the amount before it can be about this one.
        val words = plain.substring(previousEnd, match.range.first).takeLast(BALANCE_REACH)
        previousEnd = match.range.last + 1
        val (after, currencyAfter, currencyBefore, before) = match.destructured
        val currency = currencyOf(currencyAfter + currencyBefore)
        minorUnits(after + before, currency)?.takeIf { it > 0 }?.let { Amount(match.value, it, currency, BALANCE.containsMatchIn(words)) }
    }.toList()
}

private fun kindOf(text: String): GuessedKind {
    if (REFUND.containsMatchIn(text)) return GuessedKind.REFUND
    if (WITHDRAWAL.containsMatchIn(text)) return GuessedKind.CASH_WITHDRAWAL
    val moneyIn = MONEY_IN.find(text) ?: return GuessedKind.MONEY_OUT
    val moneyOut = MONEY_OUT.find(text) ?: return GuessedKind.MONEY_IN
    return if (moneyIn.range.first < moneyOut.range.first) GuessedKind.MONEY_IN else GuessedKind.MONEY_OUT
}

private fun currencyOf(written: String): String = when (written.uppercase().trimEnd('.')) {
    "$", "دولار" -> "USD"
    "€", "يورو" -> "EUR"
    "£" -> "GBP"
    "ريال" -> "SAR"
    "درهم" -> "AED"
    "دينار" -> "KWD"
    in FOREIGN -> written.uppercase()
    else -> "EGP"
}

/** Reads an amount as a person writes it, with Arabic or Latin digits and thousands separators. */
fun minorUnits(written: String, currency: String): Long? {
    val digits = latinDigits(written).replace('٫', '.').replace("٬", "").replace(",", "")
    return runCatching {
        BigDecimal(digits).movePointRight(Currency.getInstance(currency).defaultFractionDigits).longValueExact()
    }.getOrNull()
}

fun latinDigits(text: String): String = text.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")

private const val BALANCE_REACH = 25
private val FOREIGN = setOf("USD", "EUR", "GBP", "SAR", "AED", "KWD", "JOD", "QAR", "BHD", "OMR", "TRY")
private val MARKS = Regex("[\u064b-\u0652\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069\u061c]")

// Same as AMOUNT in tools/classifier/train.py.
private const val CURRENCY = """EGP|E\.G\.P\.?|L\.?E\.?|USD|EUR|GBP|SAR|AED|KWD|JOD|QAR|BHD|OMR|TRY|\$|€|£""" +
    """|جنيهات|جنيها|جنيه|جنية|ج\.م|جم|ج|دولار|يورو|ريال|درهم|دينار"""
private const val NUMBER = """[0-9٠-٩][0-9٠-٩,٬]*(?:[.٫][0-9٠-٩]+)?"""
private val AMOUNT = Regex(
    """($NUMBER)\s*($CURRENCY)(?![\p{L}\p{N}_])|(?<![\p{L}\p{N}_])($CURRENCY)\s*($NUMBER)""",
    RegexOption.IGNORE_CASE,
)

private fun words(vararg patterns: String) =
    Regex(patterns.joinToString("|", """(?<!\p{L})(?:""", """)(?!\p{L})"""), RegexOption.IGNORE_CASE)

private val BALANCE = words("المتاح", "رصيد\\p{L}*", "الرصيد", "الحد", "balance", "available", "limit")
private val REFUND = words("[إا]?سترداد", "تم رد", "refund(?:ed)?", "reversed", "reversal")
private val WITHDRAWAL = words("سحب(?: نقدي)?", "atm", "withdraw(?:n|al)?")
private val MONEY_IN = words(
    "[إا]يداع", "[إا]ضافة", "[أا]ضيف", "استلام", "استلمت", "وصلك", "received", "credited", "deposit(?:ed)?", "cashback",
)
private val MONEY_OUT = words("خصم", "شراء", "دفع", "سداد", "تحويل", "debited", "paid", "payment", "purchase", "spent", "charged", "sent")
