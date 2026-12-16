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

/** What the user last said about money from [name], or null when they never did. Takes the rows of [MONEY_IN]. */
fun List<Transaction>.answerAbout(name: String?): TransactionType? {
    val key = personKey(name).ifEmpty { return null }
    return firstOrNull { it.state == TransactionState.CONFIRMED && personKey(it.merchant) == key }?.type
}

/** Received money to ask about, by person. Money without a name is asked about one by one. Takes the rows of [MONEY_IN]. */
fun List<Transaction>.toAskAbout(): List<List<Transaction>> =
    groupBy { personKey(it.merchant).ifEmpty { "${it.id}" } }.values
        .filter { all -> all.firstOrNull { it.state == TransactionState.CONFIRMED }?.type != TransactionType.INCOME }
        .map { all -> all.filter { it.isUncheckedIncome } }.filter { it.isNotEmpty() }

private val SPACES = Regex("""\s+""")
