package dev.ahmedashraaff.daftar.bench

import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.ask.Answer
import dev.ahmedashraaff.daftar.ask.Asked
import dev.ahmedashraaff.daftar.ask.Dates
import dev.ahmedashraaff.daftar.ask.Kind
import dev.ahmedashraaff.daftar.ask.answer
import dev.ahmedashraaff.daftar.ask.datesOf
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Classifier
import dev.ahmedashraaff.daftar.capture.Judge
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.SpendingDays
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.exportedFile
import dev.ahmedashraaff.daftar.data.freeOf
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.repayable
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.ui.Period
import dev.ahmedashraaff.daftar.ui.contains
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.toExport
import dev.ahmedashraaff.daftar.widget.moneyOf
import dev.ahmedashraaff.daftar.widget.widgetFace
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

internal fun sha(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }.take(16)

/** Everything the app works out from the seeded data, as text, to compare before and after a change. */
internal suspend fun DaftarApp.golden(today: LocalDate = NOW.toLocalDate()): String = buildString {
    val books = database.books()
    val all = books.allRows().first()
    val links = books.repayments().first()
    val shares = sharesOf(links)
    val categories = books.categories().first()
    val budgets = books.budgets().first()
    val accounts = books.accounts().first()
    val rates = books.rates().first().associate { it.currency to it.egpRateMicros }
    val plans = books.plans().first()

    appendLine("rows ${all.size} ${sha(all.joinToString("\n") { it.shown() })}")
    appendLine("review ${sha(books.toReview().first().joinToString("\n") { "${it.shown()}|${it.text}|${it.isHistory}" })}")
    accounts.forEach { appendLine("account $it balance ${it.balanceMinor}") }
    appendLine("worth ${worthOf(accounts, rates, 0)} money ${moneyOf(accounts, rates)}")
    appendLine("free ${freeOf(moneyOf(accounts, rates), books.moneyIn().first(), plans, rates, today)}")
    appendLine("shares ${shares.size} ${sha(shares.toString())}")
    appendLine("plans ${plans.map { it.toString() }}")

    val days = SpendingDays(all.map { it.transaction }, ZONE) { totalsOf(it, shares) }
    var month = YearMonth.from(NOW.minusYears(3))
    while (month <= YearMonth.from(today)) {
        val rows = books.rows(month.startMillis(), month.plusMonths(1).startMillis()).first()
        val totals = totalsOf(rows.map { it.transaction }, shares)
        appendLine("$month rows ${rows.ids()} totals ${totals.copy(byCategory = totals.byCategory.sorted())}")
        appendLine("$month budgets ${budgets.map { it.categoryId to totals.spentOn(it, categories) }}")
        appendLine("$month chart ${days.running(month)} ${days.byCategory(month).sorted()}")
        month = month.plusMonths(1)
    }
    appendLine("widget ${widgetFace(all.map { it.transaction }.filter { it.time >= YearMonth.from(today).minusMonths(1).startMillis() }, categories, budgets, shares, today)}")
    SEARCHES.forEach { words -> appendLine("search '$words' ${all.filter { it.contains(words, resources) }.ids()}") }
    val everyWhen = listOf(Dates.ALL_TIME, datesOf(YearMonth.from(today)), datesOf(YearMonth.from(today).minusMonths(5)))
    for (kind in Kind.entries - Kind.BALANCES) for (dates in everyWhen) for (category in listOf(null, 1L, 2L)) {
        val asked = Asked(kind, dates, category).let { if (kind == Kind.COMPARE) Asked(Kind.SPENT, dates, category).about(kind, today) else it }
        appendLine("ask $kind $dates $category ${sha(answer(asked, all, shares, categories, today).shown())}")
    }
    for (period in Period.entries) for (account in listOf(null) + accounts.map { it.account.id }) {
        val file = exportedFile(all.toExport(period, account, today), "Cash", { it.name(resources) })
        appendLine("csv $period $account ${file.length} ${sha(file)}")
    }
    appendLine("repayable ${sha(all.map { it.transaction }.repayable(NOW.toInstant().toEpochMilli(), shares, emptySet()).joinToString { it.id.toString() })}")
}

private fun List<TransactionRow>.ids() = "$size ${sha(joinToString(",") { it.transaction.id.toString() })}"

/** What screens show of a payment, whatever else its row carries. */
private fun TransactionRow.shown() =
    listOf(transaction, accountName, accountLast4, accountType, otherName, otherLast4, otherType, category, sender).joinToString("|")

private fun Answer.shown() = if (this is Answer.Payments) "$minor ${rows.ids()} $unchecked $unpriced" else toString()

private fun Map<Long?, Long>.sorted() = entries.sortedBy { it.key ?: 0 }.associate { it.key to it.value }

private val SEARCHES = listOf("a", "test", "TEST CAFE", "uber", "150", "1,250", "خصم", "جم", "food", "cash", "8765", "ref", "no such thing", "إ", "bank", "groc", "100.00")

/** Records invented messages through [Ledger] into a database of their own, and returns what is in it then. */
internal suspend fun DaftarApp.replay(): String {
    deleteDatabase(REPLAY)
    val own = DaftarDatabase.open(this, REPLAY)
    try {
        val judge = Judge(own.ledger(), Classifier.load(this))
        val ledger = Ledger(own, judge::looksLikePayment)
        invented(400, Random(7), days = 40).forEach { ledger.record(it) }
        // Out of order, and with balances that no payment explains.
        invented(60, Random(8), days = 6, isMuddled = true).shuffled(Random(9)).forEach { ledger.record(it) }
        ledger.settleAgain()
        val database = own.openHelper.writableDatabase
        // When cash was first needed is when this ran.
        database.execSQL("UPDATE accounts SET openingAt = 0")
        return TABLES.joinToString("\n") { table -> "== $table\n" + database.rows("SELECT * FROM $table ORDER BY 1, 2") }
    } finally {
        own.close()
        deleteDatabase(REPLAY)
    }
}

private const val REPLAY = "replay.db"
private val TABLES = listOf("accounts", "account_links", "transactions", "messages", "merchant_categories", "repayments")

/**
 * [count] messages of the [days] before [NOW], oldest first, about accounts that the seeded data does not have: payments,
 * the same ones told twice, guesses and adverts. The balances add up, unless [isMuddled], which is as hard as it gets.
 */
internal fun invented(count: Int, random: Random, days: Int = 88, isMuddled: Boolean = false): List<Captured> {
    val span = days * 24 * 60L
    var before: Captured? = null
    var balance = 90_000_000L
    var left = 90_000_000L
    return (0 until count).map { index ->
        val at = NOW.minusMinutes(span - index * span / count)
        val minor = random.nextLong(10, 2000) * 100
        if (isMuddled) balance += random.nextLong(100_000)
        val twice = before?.takeIf { random.nextInt(10) == 0 }
        val captured = if (twice != null) twice.copy(source = Source.NOTIFICATION, sender = "com.test.bank", arrivedAt = at.toInstant(), inboxId = null) else {
            val (sender, text) = when (random.nextInt(20)) {
                in 0..3 -> { balance -= minor; Words.CA to Words.fromAccount(at, minor, Words.shop(random), balance, "7777") }
                in 4..5 -> { left -= minor; Words.CA to Words.fromCard(at, minor, Words.shop(random), left, "6666") }
                6 -> Words.NBE to Words.instant(at, minor, 200_000_000_000 + index)
                7 -> { balance += minor; Words.CA to Words.received(at, minor, "TEST B****** N***", "%08x".format(random.nextInt()), "7777") }
                8 -> { balance -= minor; Words.CA to Words.withdrawal(at, minor, balance, "7777") }
                in 9..11 -> Words.UNKNOWN to Words.unknown(minor, Words.shop(random))
                else -> "PROMO${random.nextInt(40)}" to Words.advert(random)
            }
            Captured(Source.SMS, sender, text, at.toInstant(), at.toInstant(), index + 1L, isHistory = false)
        }
        captured.also { before = it }
    }
}
