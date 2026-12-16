package dev.ahmedashraaff.daftar.model

import dev.ahmedashraaff.daftar.capture.Guess
import dev.ahmedashraaff.daftar.capture.amountsIn
import dev.ahmedashraaff.daftar.capture.guess

// A model can be wrong but never invent: it picks one of the amounts in the message, and a
// place counts only when the message has the same words. It is not asked whether money came or went: small
// models call nearly everything a withdrawal, and the plain rules know better.

fun questionAbout(message: String): String = """
Read this message from a bank, a wallet or a shop in Egypt.

<message>
${shown(message)}
</message>

Answer in two lines:
amount: the amount that was paid or received, not the balance or the limit
place: the shop or person, copied exactly from the message, or - when none is named
""".trim()

/** The only answers allowed, in the notation of llama.cpp. Null when the message names no amount. */
fun answersAbout(message: String): String? {
    val amounts = amountsIn(shown(message)).map { it.written }.distinct().ifEmpty { return null }
    return """
root ::= "amount: " amount "\nplace: " place "\n"?
amount ::= ${amounts.joinToString(" | ") { "\"$it\"" }}
place ::= "-" | [^\n]{2,$LONGEST_COPY}
""".trim()
}

/** What [answer] says about [message], or null when it says nothing that can be trusted. */
fun readAnswer(answer: String, message: String): Guess? {
    val lines = answer.lines().mapNotNull { line ->
        line.split(": ", limit = 2).takeIf { it.size == 2 }?.let { (name, value) -> name to value.trim() }
    }.toMap()
    val kind = guess(message)?.kind ?: return null
    val amount = amountsIn(shown(message)).firstOrNull { it.written == lines["amount"] } ?: return null
    return Guess(amount.minor, amount.currency, kind, lines["place"]?.takeIf { it.isNamedIn(message) })
}

/** [message] as the model gets to see it: in one line, and without the signs that could end its turn. */
private fun shown(message: String) = message.take(LONGEST_MESSAGE).replace(SIGNS, " ").replace(SPACES, " ")

/** False also for what a model copies when no place is named: a card number, or half the sentence. */
private fun String.isNamedIn(message: String) =
    length in 2..LONGEST_PLACE && any(Char::isLetter) && !HIDDEN_NUMBER.containsMatchIn(this) && amountsIn(this).isEmpty() &&
        shown(message).contains(replace(SPACES, " "), ignoreCase = true)

private const val LONGEST_MESSAGE = 1000
private const val LONGEST_PLACE = 40

/** Longer than a place, so that one cut short is not taken for a name. */
private const val LONGEST_COPY = 60
private val HIDDEN_NUMBER = Regex("""^(?:\*|[xX]{2,}\d)""")
private val SPACES = Regex("""\s+""")
private val SIGNS = Regex("""[<>|\[\]]""")
