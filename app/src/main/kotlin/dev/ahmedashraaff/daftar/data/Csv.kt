package dev.ahmedashraaff.daftar.data

/** The lines of a CSV file as fields. What separates them is read from the first line. */
fun readCsv(text: String): List<List<String>> {
    val clean = text.removePrefix("\uFEFF")
    val first = clean.lineSequence().firstOrNull().orEmpty()
    val separator = SEPARATORS.maxBy { one -> first.count { it == one } }
    val lines = mutableListOf<List<String>>()
    var fields = mutableListOf<String>()
    val field = StringBuilder()
    var isQuoted = false
    var wasQuoted = false

    fun endField() {
        fields += field.toString()
        field.clear()
        wasQuoted = false
    }

    fun endLine() {
        endField()
        if (fields.size > 1 || fields[0].isNotBlank()) lines += fields
        fields = mutableListOf()
    }

    var at = 0
    while (at < clean.length) {
        val char = clean[at]
        when {
            isQuoted && char == '"' && clean.getOrNull(at + 1) == '"' -> { field.append('"'); at++ }
            isQuoted && char == '"' -> { isQuoted = false; wasQuoted = true }
            isQuoted -> field.append(char)
            // A quote in the middle of a field is only a quote.
            char == '"' && field.isEmpty() && !wasQuoted -> isQuoted = true
            char == separator -> endField()
            char == '\n' -> endLine()
            char == '\r' -> if (clean.getOrNull(at + 1) != '\n') endLine()
            else -> field.append(char)
        }
        at++
    }
    if (field.isNotEmpty() || fields.isNotEmpty()) endLine()
    return lines
}

/** Begins with a mark that makes Excel read Arabic correctly. */
fun writeCsv(lines: List<List<String>>): String = lines.joinToString("\r\n", "\uFEFF", "\r\n") { line -> line.joinToString(",", transform = ::quoted) }

private fun quoted(field: String): String {
    // A shop called "=1+1" must not become a formula when the file is opened in a spreadsheet.
    val safe = if (field.isNotEmpty() && field[0] in FORMULA_STARTS) "'$field" else field
    return if (safe.any { it == '"' || it == ',' || it == '\n' || it == '\r' }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}

/** The field as it was before [writeCsv] guarded it. */
fun unguarded(field: String): String = if (field.length > 1 && field[0] == '\'' && field[1] in FORMULA_STARTS) field.drop(1) else field

private const val FORMULA_STARTS = "=+-@\t"
private const val SEPARATORS = ";,\t"
