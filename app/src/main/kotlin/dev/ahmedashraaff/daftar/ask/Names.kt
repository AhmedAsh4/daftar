package dev.ahmedashraaff.daftar.ask

import dev.ahmedashraaff.daftar.capture.keyOf
import java.util.regex.Pattern
import kotlin.math.abs

// A question names a shop or a person the way people say it, in either script: "أوبر" is what the bank writes as
// "UBER *TRIP".

/**
 * Those of [names] that [said] means. The closest kind of likeness that finds any is the only one used, so a guess at
 * how something sounds never adds to names that are simply there.
 */
fun namesMeant(said: String, names: Collection<String>): Set<String> {
    val wanted = listOfNotNull(said, SPELLED_APART[keyOf(said).removePrefix("ال")]).map(::wordsOf).filter { it.isNotEmpty() }
    val all = names.toSet().associateWith(::wordsOf)
    return LIKENESSES.firstNotNullOfOrNull { isLike ->
        all.filterValues { words -> wanted.any { name -> words.indices.any { isLike(name, words.drop(it)) } } }.keys.ifEmpty { null }
    }.orEmpty()
}

/** Whether [name] is the same as [other], give or take an article. */
fun isSameName(name: String, other: String): Boolean = wordsOf(name).let { it.isNotEmpty() && it == wordsOf(other) }

private fun wordsOf(name: String): List<String> {
    val words = name.replace(APOSTROPHE, "").split(NOT_NAME).filter { it.isNotEmpty() }
        .map { word -> keyOf(word).let { if (it.length > 4) it.removePrefix("ال") else it } }
    return if (words.size > 1 && words[0] in ARTICLES) words.drop(1) else words
}

/** From the closest likeness on. Each is asked of the words of a name from one of them on. */
private val LIKENESSES: List<(List<String>, List<String>) -> Boolean> = listOf(
    // "Seoudi" in "SEOUDI MARKET".
    { name, words -> words.take(name.size) == name },
    // "McDonald's" as "MC DONALDS", and "Total" in "TOTALENERGIES".
    { name, words -> name.together().let { it.length >= 3 && words.together().startsWith(it) } },
    { name, words -> words.indices.any { soundsLike(name.together(), words.take(it + 1).together()) } },
    // "منى" and "سارة" are written with a last letter that is only a vowel, unlike the one of "شاومي".
    { name, words -> words.indices.any { soundsLike(name.together(), words.take(it + 1).together(), hasLast = false) } },
    // "كرم" for "Kareem".
    { name, words -> words.indices.any { soundsLike(name.together(), words.take(it + 1).together(), isLoose = true) } },
    // "توتال" in "TOTALENERGIES".
    { name, words -> soundsLike(name.together(), words.together(), isLoose = true, isStart = true) },
    // "Carefour".
    { name, words -> words.take(name.size).together().let { it.length >= 5 && isTypo(name.together(), it) } },
)

private fun List<String>.together() = joinToString("")

/**
 * Whether two names in different scripts can be said the same way. Latin letters write short vowels that Arabic leaves
 * out, so the Latin name becomes a pattern of what must be heard and what may be. With [isLoose], a long vowel may be
 * missing too. With [isStart], a Latin [b] may go on after [a]. Without [hasLast], a last ي or ه is not heard.
 */
private fun soundsLike(a: String, b: String, hasLast: Boolean = true, isLoose: Boolean = false, isStart: Boolean = false): Boolean {
    if (a.isArabic == b.isArabic || isStart && b.isArabic) return false
    val arabic = if (a.isArabic) a else b
    if (!hasLast && arabic.last() !in "يه") return false
    val heard = heard(arabic).let { if (hasLast) it else it.dropLast(1) }
    // One sound is in every other name.
    if (heard.length < if (isStart) 3 else 2) return false
    val matcher = (pattern(if (a.isArabic) b else a, isLoose) ?: return false).matcher(heard)
    return matcher.matches() || isStart && matcher.hitEnd()
}

private val String.isArabic get() = any { it in 'ء'..'ي' }

/** The sounds of an Arabic name, one letter each, with an apostrophe for a vowel it starts with. */
private fun heard(name: String): String {
    val starts = name.first() in "اع"
    val rest = if (starts) name.drop(1).let { if (it.length > 1 && it[0] in "وي") it.drop(1) else it } else name
    return (if (starts) "'" else "") + once(rest.map { ARABIC[it] ?: if (it.isDigit()) it.toString() else "" }.joinToString(""))
}

/** What a Latin name can sound like, or null when it has nothing but vowels. */
private fun pattern(name: String, isLoose: Boolean): Pattern? {
    val spelled = LATIN_PAIRS.fold(name) { text, (letters, sound) -> text.replace(letters, sound) }.let(::once)
    val vowels = spelled.takeWhile { it in "aeiou23YW" }
    val rest = spelled.drop(vowels.length)
    if (rest.none { it.isLetterOrDigit() }) return null
    val long = if (isLoose) "?" else ""
    val sounds = rest.withIndex().joinToString("") { (index, letter) ->
        val next = rest.getOrNull(index + 1)
        when (letter) {
            'a', '3', '2' -> ""
            'e', 'i' -> "y?"
            'o', 'u' -> "w?"
            'Y' -> "y$long"
            'W' -> "w$long"
            // Before a vowel these are letters of their own, as in "Diwan". After one they only make it longer.
            'y', 'w' -> if (index == 0 || next != null && next in "aeiouYW") "$letter" else "$letter?"
            'c' -> if (next != null && next in "eiyY") "s" else "k"
            's' -> if (next == null) "[sz]" else "s"
            'h' -> if (next == null) "h?" else "h"
            else -> LATIN[letter] ?: letter.toString()
        }
    }
    return Pattern.compile((if (vowels.isEmpty()) "" else "'") + sounds)
}

private fun once(text: String) = text.replace(DOUBLED, "$1")

/** One or two letters wrong, by the length of what was meant. */
private fun isTypo(a: String, b: String): Boolean {
    val most = if (b.length < 8) 1 else 2
    if (abs(a.length - b.length) > most) return false
    var row = IntArray(b.length + 1) { it }
    a.forEachIndexed { i, letter ->
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (letter == b[j - 1]) 0 else 1)
        row = next
    }
    return row.last() <= most
}

private val APOSTROPHE = Regex("['’`]")
private val NOT_NAME = Regex("""[^\p{L}\p{M}\p{N}]+""")
private val DOUBLED = Regex("""(\p{L})\1+""")
private val ARTICLES = setOf("el", "al", "il", "the")

/** [keyOf] has already made one letter of those that only differ in their marks. */
private val ARABIC: Map<Char, String> = listOf(
    "بپ" to "b", "تط" to "t", "ث" to "s", "جگ" to "g", "حه" to "h", "خ" to "x", "دض" to "d", "ذزظ" to "z", "ر" to "r", "سص" to "s",
    "ش" to "S", "غ" to "g", "فڤ" to "f", "قك" to "k", "ل" to "l", "م" to "m", "ن" to "n", "و" to "w", "ي" to "y", "چ" to "S",
).flatMap { (letters, sound) -> letters.map { it to sound } }.toMap()

/** Sounds written with more than one letter, longest first. Capitals are only used here: Y and W are long vowels. */
private val LATIN_PAIRS = listOf(
    "ee" to "Y", "oo" to "W", "ou" to "W", "zz" to "Z",
    "sch" to "S", "sh" to "S", "ch" to "S", "kh" to "X", "gh" to "g", "ph" to "f", "th" to "t", "dh" to "d", "ck" to "k", "qu" to "kw",
)
private val LATIN = mapOf('p' to "b", 'j' to "g", 'v' to "f", 'q' to "k", 'x' to "ks", 'X' to "x", 'Z' to "t?z", '5' to "x", '7' to "h")

/** Names whose two spellings do not sound alike letter by letter, or sound like something else. */
private val SPELLED_APART: Map<String, String> = mapOf(
    "كريم" to "careem", "كنتاكي" to "kfc", "ماك" to "mcdonalds", "جورميه" to "gourmet", "مصر للطيران" to "egyptair",
    "وي" to "we", "بي تك" to "b tech", "بلايستيشن" to "playstation", "سويفل" to "swvl", "فاليو" to "valu", "حالا" to "halan", "شاومي" to "xiaomi", "بلبن" to "b laban",
)
