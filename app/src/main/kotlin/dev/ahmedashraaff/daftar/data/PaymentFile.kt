package dev.ahmedashraaff.daftar.data

import dev.ahmedashraaff.daftar.capture.latinDigits
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

// Payments from a file: what Wallet by BudgetBakers exports, or what Daftar itself wrote.

enum class FileSource(val title: String) { WALLET("Wallet"), DAFTAR("Daftar") }

/** What a file calls a category. [starterId] is the starter category that means the same, when the file has a number for it. */
data class FileCategory(val name: String, val starterId: Long? = null)

/** One payment of a file. The accounts are names, and work as in [Transaction]. */
data class FilePayment(
    val account: String?,
    val otherAccount: String? = null,
    val category: FileCategory? = null,
    val amountMinor: Long,
    val currency: String,
    val egpRateMicros: Long? = null,
    val type: TransactionType,
    val merchant: String? = null,
    val time: Long,
)

/**
 * [unreadable] counts the lines that are left out because they made no sense. [zone] is what a file of Daftar's own was
 * read in that does not say what its clock times mean.
 */
data class PaymentFile(val source: FileSource, val payments: List<FilePayment>, val unreadable: Int = 0, val zone: ZoneId? = null) {
    val accounts: List<String> = payments.flatMap { listOfNotNull(it.account, it.otherAccount) }.distinct()
    /** With how many payments each has, most first. */
    val categories: List<Pair<FileCategory, Int>> = payments.mapNotNull { it.category }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
}

/** The payments in [text], or null when it is not a file Daftar knows. */
fun readPaymentFile(text: String, zone: ZoneId = ZoneId.systemDefault()): PaymentFile? {
    val lines = readCsv(text)
    val names = lines.firstOrNull()?.map { it.trim().lowercase(Locale.ROOT) } ?: return null
    // Found by name, because the order differs between the app and the website.
    val rows = lines.drop(1).map { fields -> if (fields.size == names.size) names.zip(fields.map { it.trim() }).toMap() else null }
    val file = when {
        names.containsAll(OUR_COLUMNS.map { it.lowercase(Locale.ROOT) }) -> readOurs(rows, zone)
        names.containsAll(WALLET_COLUMNS) -> readWallet(rows, zone)
        else -> return null
    }
    return file.takeIf { it.payments.isNotEmpty() || it.unreadable == 0 }
}

// Wallet

private val WALLET_COLUMNS = listOf("account", "category", "currency", "amount", "ref_currency_amount", "type", "note", "date", "transfer")

private class WalletRow(val row: Map<String, String>, val amount: BigDecimal, val reference: BigDecimal, val isOut: Boolean, val time: Long) {
    val account = row.getValue("account")
    val currency = row.getValue("currency").uppercase(Locale.ROOT)
}

private fun readWallet(rows: List<Map<String, String>?>, zone: ZoneId): PaymentFile {
    // The app writes spending as a negative amount. The website writes every amount without a sign, and only the type tells.
    val isSigned = rows.any { it?.get("amount").orEmpty().startsWith("-") }
    val read = rows.map { row -> row?.let { readWalletRow(it, isSigned, zone) } }
    val good = read.filterNotNull().filter { it.amount.signum() != 0 }
    val pounds = good.filter { it.currency == "EGP" }
    // The second amount is in Wallet's main currency, which is only a rate for us when that is the pound.
    val isInPounds = pounds.isNotEmpty() && pounds.all { it.amount.compareTo(it.reference) == 0 }
    val (moves, others) = good.partition { it.row["transfer"].equals("true", ignoreCase = true) }
    val payments = others.map { it.asPayment(isInPounds) } + pairs(moves, isInPounds)
    return PaymentFile(FileSource.WALLET, payments.sortedBy { it.time }, read.count { it == null })
}

private fun readWalletRow(row: Map<String, String>, isSigned: Boolean, zone: ZoneId): WalletRow? {
    val amount = readNumber(row.getValue("amount")) ?: return null
    val time = readTime(row.getValue("date"), zone) ?: return null
    if (!CURRENCY.matches(row.getValue("currency"))) return null
    val isOut = if (isSigned) amount.signum() < 0 else {
        val type = row.getValue("type").lowercase(Locale.ROOT)
        when {
            SPENDING_WORDS.any { type.startsWith(it) } -> true
            INCOME_WORDS.any { type.startsWith(it) } -> false
            else -> return null
        }
    }
    return WalletRow(row, amount.abs(), (readNumber(row.getValue("ref_currency_amount")) ?: BigDecimal.ZERO).abs(), isOut, time)
}

private fun WalletRow.asPayment(isInPounds: Boolean): FilePayment {
    val number = row["envelope_id"]?.toIntOrNull()
    val name = row.getValue("category")
    val isOwn = row["custom_category"].equals("true", ignoreCase = true)
    val known = if (isOwn) null else number?.let(::walletCategory) ?: WALLET_NAMES[name.lowercase(Locale.ROOT)]?.let(::walletCategory)
    val isIncomeCategory = !isOwn && (number ?: WALLET_NAMES[name.lowercase(Locale.ROOT)] ?: 0) in WALLET_INCOME
    val type = when {
        isOut -> TransactionType.EXPENSE
        // Money that came in under a spending category gives back some of what was spent on it.
        isIncomeCategory || name.isEmpty() -> TransactionType.INCOME
        else -> TransactionType.REFUND
    }
    // Most people write the shop in the note, and the field for it stays empty.
    val merchant = listOfNotNull(row["payee"], row["note"]).firstOrNull { it.isNotBlank() }
    return FilePayment(
        account = account.ifEmpty { null },
        category = FileCategory(name, known).takeIf { type != TransactionType.INCOME && name.isNotEmpty() },
        amountMinor = amount.inMinor(currency), currency = currency, egpRateMicros = rate(isInPounds), type = type, merchant = merchant, time = time,
    )
}

private fun WalletRow.rate(isInPounds: Boolean): Long? =
    if (currency == "EGP" || !isInPounds || reference.signum() == 0) null
    else reference.movePointRight(RATE_DIGITS).divide(amount, 0, RoundingMode.HALF_UP).toLong()

/** Wallet writes a transfer as two lines at one time: money leaving an account, and reaching another. One without its other half stays. */
private fun pairs(rows: List<WalletRow>, isInPounds: Boolean): List<FilePayment> {
    val waiting = rows.filter { !it.isOut }.groupBy { it.time }.mapValues { it.value.toMutableList() }
    fun move(from: WalletRow?, to: WalletRow?): FilePayment {
        val one = from ?: to!!
        return FilePayment(
            from?.account?.ifEmpty { null }, to?.account?.ifEmpty { null }, amountMinor = one.amount.inMinor(one.currency), currency = one.currency,
            egpRateMicros = one.rate(isInPounds), type = TransactionType.TRANSFER, merchant = null, time = one.time,
        )
    }
    val left = rows.filter { it.isOut }.map { from ->
        val sameTime = waiting[from.time]
        val to = sameTime?.firstOrNull {
            it.account != from.account && (it.reference.compareTo(from.reference) == 0 || (it.currency == from.currency && it.amount.compareTo(from.amount) == 0))
        }
        if (to != null) sameTime.remove(to)
        move(from, to)
    }
    return left + waiting.values.flatten().map { move(null, it) }
}

/** Wallet's own categories have the same number in every language. A number not listed here falls back to its group. */
private fun walletCategory(number: Int): Long? = when (number) {
    1000 -> 1
    2007, 6010, 10010 -> 14
    2002, 2011, 6000 -> 9
    2009 -> 11
    3002 -> 5
    6007, 6008, 7003 -> 12
    in 1000..1999 -> 2
    in 2000..2999 -> 8
    in 3000..3999 -> 7
    in 4000..4999 -> 3
    5000 -> 4
    in 5000..5999 -> 3
    in 6000..6999 -> 11
    in 7000..7999 -> 6
    8002, 8003, 8005 -> 16
    in 8000..11999 -> 17
    else -> null
}

private val WALLET_INCOME = 10000..10999

/** For a file from the website, which has no numbers. */
private val WALLET_NAMES = mapOf(
    "food & drinks" to 1003, "groceries" to 1000, "restaurant, fast-food" to 1001, "bar, cafe" to 1002,
    "shopping" to 2010, "clothes & shoes" to 2000, "jewels, accessories" to 2001, "health and beauty" to 2002, "electronics, accessories" to 2006,
    "gifts, joy" to 2007, "free time" to 2009, "drug-store, chemist" to 2011,
    "housing" to 3005, "rent" to 3000, "energy, utilities" to 3002,
    "transportation" to 4000, "public transport" to 4000, "taxi" to 4001, "vehicle" to 5999, "fuel" to 5000,
    "life & entertainment" to 6013, "health care, doctor" to 6000, "culture, sport events" to 6003, "life events" to 6004, "hobbies" to 6005,
    "books, audio, subscriptions" to 6007, "tv, streaming" to 6008, "charity, gifts" to 6010,
    "communication, pc" to 7005, "phone, cell phone" to 7001, "internet" to 7002, "software, apps, games" to 7003,
    "financial expenses" to 8999, "loan, interests" to 8002, "fines" to 8003, "charges, fees" to 8005,
    "financial investments" to 9002, "investments" to 9002, "income" to 10011, "wage, invoices" to 10000, "gifts" to 10010,
    "others" to 11000, "missing" to 11001,
)

private val SPENDING_WORDS = listOf("expense", "مصروف", "المصروف", "نفقات", "النفقات")
private val INCOME_WORDS = listOf("income", "دخل", "الدخل", "إيراد")

// Daftar's own file

val OUR_COLUMNS = listOf("Date", "Time", "Type", "Amount", "Currency", "In pounds", "Account", "To account", "Category", "Where")

/** What makes the clock times mean the same on any phone. Files from before version 1.1.0 do not have it. */
private const val OFFSET = "UTC offset"

/** The same words in every language, so that a file can be read back on any phone. */
private val TYPE_WORDS = mapOf(
    TransactionType.EXPENSE to "Spending", TransactionType.INCOME to "Received", TransactionType.REFUND to "Money back",
    TransactionType.TRANSFER to "Transfer", TransactionType.CORRECTION to "Correction",
)

/** [rows] as a file anyone can open. [cash] is what the cash account is called. */
fun exportedFile(rows: List<TransactionRow>, cash: String, categoryName: (Category) -> String, zone: ZoneId = ZoneId.systemDefault()): String =
    writeCsv(listOf(OUR_COLUMNS + OFFSET) + rows.map { it.fields(cash, categoryName, zone) })

private fun TransactionRow.fields(cash: String, categoryName: (Category) -> String, zone: ZoneId): List<String> {
    val time = Instant.ofEpochMilli(transaction.time).atZone(zone)
    return listOf(
        time.toLocalDate().toString(), "%02d:%02d:%02d".format(Locale.US, time.hour, time.minute, time.second), TYPE_WORDS.getValue(transaction.type),
        plain(transaction.amountMinor, transaction.currency), transaction.currency, transaction.egpMinor()?.let { plain(it, "EGP") }.orEmpty(),
        fileName(accountName, accountLast4, accountType, cash).orEmpty(), fileName(otherName, otherLast4, otherType, cash).orEmpty(),
        category?.let(categoryName).orEmpty(), transaction.merchant.orEmpty(), time.offset.id,
    )
}

/** What an account is called in a file. */
fun Account.fileName(cash: String): String = fileName(name, last4, type, cash).orEmpty()

private fun fileName(name: String?, last4: String?, type: AccountType?, cash: String): String? = when {
    name == null -> null
    type == AccountType.CASH && name.isEmpty() -> cash
    else -> listOfNotNull(name, last4).joinToString(" ")
}

private fun plain(amountMinor: Long, currency: String) = BigDecimal.valueOf(amountMinor, digitsOf(currency)).toPlainString()

private fun readOurs(rows: List<Map<String, String>?>, zone: ZoneId): PaymentFile {
    val read = rows.map { row -> row?.let { readOurRow(it, zone) } }
    val isExact = rows.all { it == null || it.offset() != null }
    return PaymentFile(
        FileSource.DAFTAR, read.filterNotNull().filter { it.amountMinor != 0L }.sortedBy { it.time }, read.count { it == null }, zone.takeUnless { isExact },
    )
}

private fun Map<String, String>.offset(): ZoneId? = this[OFFSET.lowercase(Locale.ROOT)]?.let {
    try { ZoneOffset.of(unguarded(it)) } catch (_: DateTimeException) { null }
}

private fun readOurRow(row: Map<String, String>, zone: ZoneId): FilePayment? {
    fun field(name: String) = unguarded(row.getValue(name)).ifEmpty { null }
    val type = TYPE_WORDS.entries.firstOrNull { it.value.equals(field("type"), ignoreCase = true) }?.key ?: return null
    val amount = readNumber(row.getValue("amount"))?.takeIf { it.signum() >= 0 } ?: return null
    val currency = field("currency")?.takeIf { CURRENCY.matches(it) } ?: return null
    val time = readTime("${row["date"]} ${row["time"]}", row.offset() ?: zone) ?: return null
    val pounds = field("in pounds")?.let(::readNumber)
    val isRated = currency != "EGP" && pounds != null && amount.signum() > 0
    return FilePayment(
        field("account"), field("to account"), field("category")?.let { FileCategory(it) }, amount.inMinor(currency), currency,
        if (isRated) pounds!!.movePointRight(RATE_DIGITS).divide(amount, 0, RoundingMode.HALF_UP).toLong() else null,
        type, field("where"), time,
    )
}

// Shared

private val CURRENCY = Regex("[A-Za-z][A-Za-z0-9]{1,3}")

private fun BigDecimal.inMinor(currency: String): Long = movePointRight(digitsOf(currency)).setScale(0, RoundingMode.HALF_UP).toLong()

/** "-9,40", "1,240.50" or "2500". Where both marks are used, the last one is the decimal point. */
private fun readNumber(text: String): BigDecimal? {
    val clean = latinDigits(text).filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' }.replace('−', '-').replace('٫', '.').replace("٬", "")
    val point = maxOf(clean.lastIndexOf('.'), clean.lastIndexOf(','))
    val hasBoth = '.' in clean && ',' in clean
    val plain = when {
        hasBoth -> clean.filterIndexed { index, char -> index == point || char.isDigit() || char == '-' }.replace(',', '.')
        else -> clean.replace(',', '.')
    }
    return plain.takeIf { NUMBER.matches(it) }?.toBigDecimal()
}

private val NUMBER = Regex("""-?\d{1,12}(\.\d+)?""")

/** A time with a Z is in UTC. One without is the phone's own. */
private fun readTime(text: String, zone: ZoneId): Long? = try {
    if (text.endsWith("Z")) Instant.parse(text).toEpochMilli()
    else LocalDateTime.parse(text.trim().replace(' ', 'T')).atZone(zone).toInstant().toEpochMilli()
} catch (_: DateTimeException) {
    null
}
