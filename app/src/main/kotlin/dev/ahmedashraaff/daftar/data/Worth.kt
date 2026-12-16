package dev.ahmedashraaff.daftar.data

/** Grams of gold by purity, kept as if they were currencies. Their exchange rate is the price of a gram. */
val GOLD = mapOf("G24" to 24, "G21" to 21, "G18" to 18)

data class Worth(
    /** In piasters, without what the next two name. */
    val totalMinor: Long,
    val missingRates: List<String>,
    /** Accounts whose balance nobody has told Daftar. */
    val unknown: List<Account>,
)

/** What the user owns less what they owe, at the rates of [rates], in millionths of a pound. */
fun worthOf(accounts: List<AccountRow>, rates: Map<String, Long>, owedMinor: Long): Worth {
    val (known, unknown) = accounts.partition { it.balanceMinor != null }
    val values = known.associateWith { toEgp(it.balanceMinor!!, it.account.currency, rates[it.account.currency]) }
    return Worth(
        totalMinor = values.values.sumOf { it ?: 0 } - owedMinor,
        missingRates = values.filter { (row, value) -> value == null && row.balanceMinor != 0L }.keys.map { it.account.currency }.distinct(),
        unknown = unknown.map { it.account },
    )
}
