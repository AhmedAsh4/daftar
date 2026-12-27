package dev.ahmedashraaff.daftar.ui

import dev.ahmedashraaff.daftar.capture.latinDigits
import dev.ahmedashraaff.daftar.data.digitsOf
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** What an amount field holds: one amount, or a sum such as "120+35" that works out to one. */
sealed interface Typed {
    data object Empty : Typed

    /** Ends with + − × or ÷, so the next number is still being typed. */
    data object Unfinished : Typed

    data object Wrong : Typed

    data object DividedByZero : Typed

    /** [isSum] is false for a single number, which needs no result next to it. */
    data class Value(val minor: Long, val isSum: Boolean) : Typed
}

/** The keys under an amount field, as they are written into it. */
val SUM_KEYS = listOf("+", "−", "×", "÷")

/** The keypad's delete key, which takes off the last character. */
const val DELETE_KEY = "⌫"

/**
 * [text] after one key of the keypad: a digit, ".", one of [SUM_KEYS] or [DELETE_KEY].
 * A key that would make no sense there does nothing, and a second operator in a row replaces
 * the first, so a slip is fixed by pressing the right one.
 */
fun typeKey(text: String, key: String, currency: String = "EGP"): String {
    val last = text.takeLastWhile { it.isDigit() || it == '.' }
    val before = text.dropLast(last.length)
    return when {
        key == DELETE_KEY -> text.dropLast(1)
        key in SUM_KEYS -> when {
            text.isEmpty() -> if (key == "−") key else text
            last.isEmpty() && before == "−" -> text
            last.isEmpty() -> text.dropLast(1) + key
            else -> text + key
        }
        key == "." -> when {
            digitsOf(currency) == 0 || '.' in last -> text
            last.isEmpty() -> text + "0."
            else -> text + key
        }
        key.length == 1 && key[0] in '0'..'9' -> when {
            '.' in last && last.substringAfter('.').length >= digitsOf(currency) -> text
            last == "0" -> before + key
            else -> text + key
        }
        else -> text
    }
}

/** [text] as it is shown while it is typed: "1240+35" as "1,240+35". */
fun grouped(text: String): String = WHOLE_PART.replace(text) { it.value.reversed().chunked(3).joinToString(",").reversed() }

private val WHOLE_PART = Regex("""(?<![\d.])\d+""")

/**
 * Reads one amount, or + − × ÷ between amounts with × and ÷ first, in either kind of digits.
 * A minus is only allowed before the first number. Each number keeps the rules of a single amount:
 * a comma only separates thousands, and no more decimals than the currency has. A result
 * with more decimals, from ÷ or ×, is rounded to the currency's smallest unit.
 */
fun readSum(text: String, currency: String = "EGP"): Typed {
    val plain = latinDigits(text).replace('٫', '.').replace('٬', ',').trim()
    if (plain.isEmpty()) return Typed.Empty
    val digits = digitsOf(currency)

    var at = 0
    fun skipSpaces() { while (at < plain.length && plain[at].isWhitespace()) at++ }

    val isNegative = plain[0] in MINUS
    if (isNegative) at++
    // Terms of the sum, each the product of its numbers; × and ÷ already worked out.
    val terms = mutableListOf<BigDecimal>()
    var term: BigDecimal? = null
    var pending: Char? = if (isNegative) '-' else '+'
    var operators = 0
    while (true) {
        skipSpaces()
        if (at == plain.length) break
        val number = NUMBER.matchAt(plain, at) ?: return Typed.Wrong
        val value = BigDecimal(number.value.replace(",", ""))
        if (value.stripTrailingZeros().scale() > digits) return Typed.Wrong
        at = number.range.last + 1
        term = when (pending) {
            '×' -> term!!.multiply(value)
            '÷' -> if (value.signum() == 0) return Typed.DividedByZero else term!!.divide(value, MathContext.DECIMAL128)
            '+' -> { term?.let(terms::add); value }
            else -> { term?.let(terms::add); value.negate() }
        }
        pending = null
        skipSpaces()
        if (at == plain.length) break
        pending = operatorAt(plain[at]) ?: return Typed.Wrong
        operators++
        at++
    }
    if (term == null) return if (isNegative) Typed.Unfinished else Typed.Wrong
    if (pending != null) return Typed.Unfinished
    terms.add(term)
    val total = terms.fold(BigDecimal.ZERO, BigDecimal::add).setScale(digits, RoundingMode.HALF_UP)
    val minor = runCatching { total.movePointRight(digits).longValueExact() }.getOrNull() ?: return Typed.Wrong
    return Typed.Value(minor, isSum = operators > 0)
}

/** The same number rules as a single amount: "1,234.5", "12.", ".5". */
private val NUMBER = Regex("""(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d*)?(?![\d,])|\.\d+""")

private val MINUS = setOf('-', '−')

private fun operatorAt(char: Char): Char? = when (char) {
    '+' -> '+'
    '-', '−' -> '-'
    '*', '×', 'x', 'X' -> '×'
    '/', '÷', '∕' -> '÷'
    else -> null
}
