package dev.ahmedashraaff.daftar.notify

import dev.ahmedashraaff.daftar.capture.latinDigits
import dev.ahmedashraaff.daftar.capture.minorUnits

data class CashItem(val words: String?, val amountMinor: Long)

/**
 * Reads what the user typed about today's cash, such as "غدا 120، مواصلات 40".
 *
 * Items end at an Arabic comma, a new line, or a comma followed by a space. Each needs one
 * number. Null when any part is unclear, because half an answer would be saved as the whole.
 */
fun readCashReply(reply: String): List<CashItem>? {
    val text = latinDigits(reply).replace('٫', '.').replace('٬', ',')
    if (ARABIC_COMMA_IN_NUMBER.containsMatchIn(text)) return null
    val parts = text.split(SEPARATOR).map { it.trim().trimEnd(',', '.') }.filter { it.isNotBlank() }
    return parts.map { readItem(it) ?: return null }.ifEmpty { null }
}

/**
 * Puts the commas into speech written down without them, so "lunch 120 taxi 40" reads as two items.
 * Only when a word comes first: in "40 taxi 120 lunch" nothing says which amount is whose.
 */
fun separateItems(speech: String): String {
    val text = speech.trim().trimEnd('.')
    if (text.firstOrNull()?.isLetter() != true) return text
    return SPOKEN_ITEM_END.replace(text) { "${it.groupValues[1]}, " }
}

private fun readItem(part: String): CashItem? {
    val number = NUMBER.findAll(part).singleOrNull()?.takeIf { WHOLE_NUMBER.matches(it.value) } ?: return null
    val amount = minorUnits(number.value, "EGP")?.takeIf { it > 0 } ?: return null
    val words = part.removeRange(number.range).replace(CURRENCY, " ").replace(SPACES, " ").trim()
    return CashItem(words.ifEmpty { null }, amount)
}

private val ARABIC_COMMA_IN_NUMBER = Regex("""\d،\d""")
private val SEPARATOR = Regex("""،|\r?\n|,\s+""")

/** Everything that could be meant as a number, so that "12,50" is seen and then refused. */
private val NUMBER = Regex("""\d[\d.,]*\d|\d""")
private val WHOLE_NUMBER = Regex("""\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?""")
private val CURRENCY = Regex("""(?<!\p{L})(?:جنيهات|جنيها|جنيه|جنية|جم|ج|egp|le|l\.e\.?)(?!\p{L})""", RegexOption.IGNORE_CASE)
/** A number with or without its currency, then "and" or nothing, then the first word of the next item. */
private val SPOKEN_ITEM_END = Regex(
    """([\d٠-٩](?:\s*(?:جنيهات|جنيها|جنيه|جنية|egp|pounds?)(?!\p{L}))?)\s+(?:and\s+|و\s*)?(?=\p{L})(?!(?:جنيه|جنية|egp|pound))""",
    RegexOption.IGNORE_CASE,
)
private val SPACES = Regex("""\s+""")
