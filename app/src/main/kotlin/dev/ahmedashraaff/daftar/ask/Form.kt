package dev.ahmedashraaff.daftar.ask

import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES

// How a typed question becomes something Daftar can work out. The model fills in a short form and sees nothing else:
//
//     kind: spent
//     category: Eating out
//     when: last month
//
// It was trained on exactly these words, in tools/ask. Changing them here without training it again makes it worse.

enum class Kind { SPENT, RECEIVED, COMPARE, BY_CATEGORY, BIGGEST, BALANCES }

/** What the model made of a question. [category] is the English name of a starter one, [on] and [than] are periods for [datesOf]. */
data class Form(val kind: Kind, val category: String? = null, val name: String? = null, val on: String? = null, val than: String? = null)

/** The form in the model's [answer], or null when it says Daftar cannot answer, or says something else altogether. */
fun readForm(answer: String): Form? {
    val lines = answer.trim().lines().map { it.substringBefore(": ") to it.substringAfter(": ", "").trim() }
    val fields = lines.toMap()
    if (fields.size != lines.size || fields.values.any { it.isEmpty() } || !FIELDS.containsAll(fields.keys)) return null
    val kind = Kind.entries.firstOrNull { it.name.lowercase() == fields["kind"] } ?: return null
    val form = Form(kind, fields["category"], fields["name"], fields["when"], fields["than"])
    val isWhole = (form.category == null || form.category in CATEGORY_NAMES) &&
        listOfNotNull(form.on, form.than).all(PERIOD::matches) && (kind == Kind.COMPARE) == (form.than != null)
    return form.takeIf { isWhole }
}

private val FIELDS = setOf("kind", "category", "name", "when", "than")
private val CATEGORY_NAMES = STARTER_CATEGORIES.map { it.nameEn }

private val PERIOD = Regex(
    "today|yesterday|all time|(?:this|last) (?:week|month|year)|last (?:[2-9]|[1-9][0-9]) (?:days|weeks|months|years)" +
        "|(?:[2-9]|[1-9][0-9]) (?:days|weeks|months|years) ago|(?:[1-9]|[12][0-9]|3[01]) (?:${MONTHS.joinToString("|")})" +
        "|(?:${MONTHS.joinToString("|")})(?: 20[0-9]{2})?|20[0-9]{2}|${WEEKDAYS.joinToString("|")}",
)

/** The question as the model gets to see it: one line, without the signs that could end its turn. */
fun shown(question: String): String = question.take(LONGEST_QUESTION).replace(SIGNS, " ").replace(SPACES, " ").trim()

/** Every run of up to four words, also without the letters that Arabic attaches to the first one. */
fun namesIn(question: String): Set<String> {
    val words = shown(question).split(" ")
    val found = linkedSetOf<String>()
    for (size in 1..LONGEST_NAME) for (start in 0..words.size - size) {
        val run = words.subList(start, start + size).joinToString(" ").trim(*EDGES)
        val shorter = listOf(run, run.replace(POSSESSIVE, "")) + ATTACHED.filter(run::startsWith).map(run::removePrefix)
        shorter.map { it.trim(*EDGES) }.filterTo(found) { it.length >= 2 && it.any(Char::isLetter) }
    }
    return found
}

/**
 * The only answers allowed for [question], in the notation of llama.cpp. A name is copied from the question, so the
 * model can pick the wrong words but never make some up.
 */
fun grammar(question: String): String {
    fun any(values: Collection<String>) = values.joinToString(" | ") { "\"$it\"" }
    return """
        root ::= "kind: " (total | compare | category-list | "balances" | "none")
        total ::= ("spent" | "received" | "biggest") what when?
        compare ::= "compare" what when "\nthan: " period
        category-list ::= "by_category" when?
        what ::= ("\ncategory: " category)? ("\nname: " name)?
        when ::= "\nwhen: " period
        category ::= ${any(CATEGORY_NAMES)}
        name ::= ${any(namesIn(question)).ifEmpty { "\"-\"" }}
        period ::= "today" | "yesterday" | "all time" | ("this " | "last ") one | "last " count " " many | count " " many " ago" | (day " ")? month | month " " year | year | ${any(WEEKDAYS)}
        one ::= "week" | "month" | "year"
        many ::= "days" | "weeks" | "months" | "years"
        count ::= [2-9] | [1-9] [0-9]
        day ::= [1-9] | [12] [0-9] | "30" | "31"
        month ::= ${any(MONTHS)}
        year ::= "20" [0-9] [0-9]
    """.trimIndent() + "\n"
}

private const val LONGEST_QUESTION = 300
private const val LONGEST_NAME = 4
private val SIGNS = Regex("""[<>|\[\]"\\\n]""")
private val SPACES = Regex("""[\s\p{Z}]+""")
private val POSSESSIVE = Regex("['’]s$")
private val EDGES = " .,،؛;:!?؟'’“”«»()-ـ".toCharArray()
private val ATTACHED = listOf("لل", "لـ", "بـ", "الـ", "وال", "بال", "ل", "ب", "و", "ف", "ع")
