package dev.ahmedashraaff.daftar.data

// Money from a person can be income, or pay the user back for something. The second is saved as a
// REFUND, which lowers what was spent. The bank never says which it is, so the user is asked once for each person.

/** Everything received that counts, newest first. */
const val MONEY_IN = "SELECT * FROM transactions WHERE type IN ('INCOME', 'REFUND') AND state IN ('UNREVIEWED', 'CONFIRMED') ORDER BY time DESC, id DESC"

val Transaction.isUncheckedIncome get() = type == TransactionType.INCOME && state == TransactionState.UNREVIEWED

/**
 * One person, or empty without a name. A name the bank has partly hidden keeps its stars, because they tell two
 * people with the same initials apart. Asking once too often is better than counting someone's money wrongly.
 */
fun personKey(name: String?): String = when {
    name == null -> ""
    HIDDEN_NAME in name -> name.lowercase().trim().replace(SPACES, " ")
    else -> merchantKey(name)
}

/** Whether [name] says that this is a salary, as the bank's own "تحويل مرتبات" does. "راتب" is left out, because people are called that too. */
fun isSalary(name: String?): Boolean = merchantKey(name.orEmpty()).split(' ').any { it in SALARY }

/** What the user last said about money from [name], or null when that is still to ask. Takes the rows of [MONEY_IN]. */
fun List<Transaction>.answerAbout(name: String?): TransactionType? {
    val key = personKey(name).ifEmpty { return null }
    return firstOrNull { it.state == TransactionState.CONFIRMED && personKey(it.merchant) == key }?.type
        ?: TransactionType.INCOME.takeIf { isSalary(name) }
}

/** Received money to ask about, by person. Money without a name is asked about one by one. Takes the rows of [MONEY_IN]. */
fun List<Transaction>.toAskAbout(): List<List<Transaction>> =
    groupBy { personKey(it.merchant).ifEmpty { "${it.id}" } }.values
        .filter { all -> all.answerAbout(all.first().merchant) != TransactionType.INCOME }
        .map { all -> all.filter { it.isUncheckedIncome } }.filter { it.isNotEmpty() }

private val SALARY = setOf("مرتب", "مرتبات", "رواتب", "salary", "salaries", "payroll")

private val SPACES = Regex("""\s+""")
