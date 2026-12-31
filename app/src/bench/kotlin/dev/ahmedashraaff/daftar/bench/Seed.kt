package dev.ahmedashraaff.daftar.bench

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountLink
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.BillPayment
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.CurrencyRate
import dev.ahmedashraaff.daftar.data.INSTAPAY_FEE
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Repayment
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.starterCategoryId
import dev.ahmedashraaff.daftar.parsers.BankTransaction
import dev.ahmedashraaff.daftar.parsers.readBankMessage
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

internal val ZONE: ZoneId = ZoneId.of("Africa/Cairo")

/** The moment everything is seeded for. tools/bench sets the emulator's clock to it. */
internal val NOW: ZonedDateTime = ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, ZONE)

/** The wordings of the parser tests, with invented names and amounts. */
internal object Words {
    private val SHOPS = listOf(
        "SEOUDI MARKET", "CARREFOUR", "TEST CAFE", "TALABAT", "UBER", "CAREEM", "EZABY PHARMACY", "AMAZON EG", "NOON", "TEST STORE", "CHILLOUT FUEL",
        "VODAFONE", "NETFLIX", "VOX CINEMA", "IKEA", "TEST BAKERY", "GOURMET", "JUMIA", "TEST GYM", "UDEMY", "EGYPTAIR", "TEST CLINIC", "KAZYON", "PIZZA TEST",
    )

    fun shop(random: Random) = SHOPS[random.nextInt(SHOPS.size)] + if (random.nextInt(3) == 0) " ${'A' + random.nextInt(6)}" else ""

    fun money(minor: Long) = "%.2f".format(Locale.US, minor / 100.0)
    private fun ZonedDateTime.day() = format(DateTimeFormatter.ofPattern("dd/MM", Locale.US))
    private fun ZonedDateTime.clock() = format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))

    fun fromAccount(at: ZonedDateTime, minor: Long, shop: String, balance: Long, account: String = "8765") =
        "خصم ${money(minor)} جم  من حساب ***$account فى ${at.day()} $shop الرصيد المتاح جم ${money(balance)} يمكنك متابعة معاملات بطاقتك من خلال banki Mobile"
    fun fromCard(at: ZonedDateTime, minor: Long, shop: String, left: Long, card: String = "4321") =
        "خصم ${money(minor)} جم  من بطاقة ***$card في ${at.day()} $shop الرصيد المتاح جم ${money(left)} يمكنك متابعة معاملات بطاقتك من خلال banki Mobile"
    fun instant(at: ZonedDateTime, minor: Long, reference: Long) =
        "تم تنفيذ تحويل لحظي من حسابكم رقم 1111 بمبلغ ${money(minor)} جم إلى TEST P****** رقم مرجعي $reference يوم " +
            "${at.format(DateTimeFormatter.ofPattern("MM-dd", Locale.US))} الساعة ${at.clock()} للمزيد اتصل بـ 00000"
    fun received(at: ZonedDateTime, minor: Long, person: String, reference: String, account: String = "8765") =
        "Your card/account $account was credited by EGP${money(minor)} on ${at.day()} ${at.clock()} - IPN transfer from $person ref $reference. For details check banki Mobile"
    fun withdrawal(at: ZonedDateTime, minor: Long, balance: Long, account: String = "8765") =
        "تم خصم ${money(minor)} جم من حساب ***$account يوم ${at.day()}  - سحب banki ATM  يمكنك متابعة معاملات بطاقتك من خلال banki Mobile الرصيد المتاح جم ${money(balance)}"
    fun dollars(at: ZonedDateTime, minor: Long) = "خصم ${money(minor)} دولار  من حساب  ***2468  فى  ${at.day()} ${at.clock()} - banki Mobile"
    fun intoCard(at: ZonedDateTime, minor: Long) = "أضيف ${money(minor)} جم إلى بطاقتك ***4321 يوم ${at.day()} ${at.clock()} - خدمات الكترونية"
    fun salary(at: ZonedDateTime, minor: Long) = "تم اضافة ${money(minor)} جم إلى حساب ***8765 يوم ${at.day()} ${at.clock()}  - تحويل مرتبات"

    /** No parser knows this one, so it goes to the classifier. */
    fun unknown(minor: Long, shop: String) = "You paid EGP ${money(minor)} at $shop. Thank you for using TestPay."
    fun advert(random: Random) = "عرض خاص من ${shop(random)}! خصم ${random.nextInt(10, 60)}% حتى ${random.nextInt(50, 900)} جنيه على مشترياتك. اطلب الان ${random.nextInt(1000, 9999)}"

    const val CA = "CA-Egypt"
    const val NBE = "BanK-AlAhly"
    const val UNKNOWN = "TestPay"
}

/** Three invented years: exactly [PAYMENTS] payments and [MESSAGES] messages, the same ones every time. */
internal class Seed(private val app: DaftarApp) {

    private val dao = app.database.ledger()
    private val books = app.database.books()
    private val random = Random(42)
    private var payments = 0
    private var messages = 0
    // What the bank would say is there, so that each message agrees with the ones before it.
    private var balance = 20_000_000L
    private var left = 20_000_000L

    suspend fun run(): String {
        check(dao.accountIds().isEmpty()) { "Clear the app's data first" }
        app.database.withTransaction { fill() }
        app.settings.preferences.edit(commit = true) {
            putBoolean("onboarded", true).putString("language", "en").putInt("lastVersion", BuildConfig.VERSION_CODE).putBoolean("hasReadSms", true)
        }
        app.getSharedPreferences("capture", Context.MODE_PRIVATE).edit(commit = true) {
            putLong("scannedTo", NOW.toInstant().toEpochMilli()).putLong("scannedAt", NOW.toInstant().toEpochMilli())
        }
        return dao.totals()
    }

    private suspend fun fill() {
        val start = NOW.minusYears(3)
        val minutes = 3 * 365 * 24 * 60L
        val opened = start.toInstant().toEpochMilli()
        val bank = read(Words.CA, Words.fromAccount(start, 100, "TEST", 100), start).bank
        val other = read(Words.NBE, Words.instant(start, 100, 1), start).bank
        val main = account(Account(name = bank, type = AccountType.BANK, currency = "EGP", last4 = "8765"), bank to "8765")
        val card = account(Account(name = bank, type = AccountType.CARD, currency = "EGP", last4 = "4321", creditLimitMinor = CARD_LIMIT), bank to "4321")
        val second = account(Account(name = other, type = AccountType.BANK, currency = "EGP", last4 = "1111", openingBalanceMinor = 90_000_000, openingAt = opened), other to "1111")
        val foreign = account(Account(name = bank, type = AccountType.BANK, currency = "USD", last4 = "2468", openingBalanceMinor = 900_000, openingAt = opened), bank to "2468")
        val cash = account(Account(name = "", type = AccountType.CASH, currency = "EGP", openingBalanceMinor = 500_000, openingAt = opened))
        account(Account(name = "Gold", type = AccountType.GOLD, currency = "G21", openingBalanceMinor = 5000, openingAt = opened))
        books.save(CurrencyRate("USD", 50_250_000, opened))
        books.save(CurrencyRate("G21", 6_100_000_000, opened))
        listOf(Budget(0, 6_000_000), Budget(1, 900_000), Budget(2, 700_000), Budget(3, 500_000)).forEach { books.save(it) }

        val expenses = mutableListOf<Long>()
        val refunds = mutableListOf<Long>()
        var at = start
        var month = start.monthValue
        while (payments < PAYMENTS) {
            at = start.plusMinutes(payments * minutes / PAYMENTS + random.nextLong(minutes / PAYMENTS))
            val isRecent = at > NOW.minusDays(20)
            val sure = if (random.nextInt(10) < 3) TransactionState.CONFIRMED else TransactionState.UNREVIEWED
            if (at.monthValue != month) {
                month = at.monthValue
                balance += SALARY
                heard(Words.CA, Words.salary(at, SALARY), at) { base(it, TransactionType.INCOME, main, at = it.occurredAt).copy(state = TransactionState.CONFIRMED) }
                continue
            }
            val minor = random.nextLong(10, 1500) * 100 + if (random.nextInt(4) == 0) 50 else 0
            when (random.nextInt(100)) {
                in 0..44 -> {
                    balance -= minor
                    expenses += heard(Words.CA, Words.fromAccount(at, minor, Words.shop(random), balance), at) { base(it, TransactionType.EXPENSE, main, sure) }
                    val told = checkNotNull(dao.account(main))
                    dao.update(told.copy(reportedBalanceMinor = balance, reportedBalanceAt = dao.transaction(expenses.last())?.time))
                }
                in 45..69 -> {
                    left -= minor
                    expenses += heard(Words.CA, Words.fromCard(at, minor, Words.shop(random), left), at) { base(it, TransactionType.EXPENSE, card, sure) }
                    val told = checkNotNull(dao.account(card))
                    dao.update(told.copy(reportedBalanceMinor = left - CARD_LIMIT, reportedBalanceAt = dao.transaction(expenses.last())?.time))
                }
                in 70..77 -> {
                    val sent = minor + (minor / 1000).coerceIn(50, 2000)
                    var fee = 0L
                    val id = heard(Words.NBE, Words.instant(at, sent, 100_000_000_000 + payments), at) {
                        fee = it.instaPayFeeMinor ?: 0
                        base(it, TransactionType.EXPENSE, second, sure).copy(amountMinor = it.amountMinor - fee)
                    }
                    if (fee > 0 && payments < PAYMENTS) {
                        val time = checkNotNull(dao.transaction(id)).time
                        pay(Transaction(accountId = second, amountMinor = fee, currency = "EGP", type = TransactionType.EXPENSE, merchant = INSTAPAY_FEE,
                            categoryId = starterCategoryId(INSTAPAY_FEE), time = time, state = TransactionState.CONFIRMED, feeOfId = id))
                    }
                }
                in 78..80 -> {
                    val person = "TEST ${'A' + random.nextInt(8)}****** N***"
                    val isBack = random.nextInt(2) == 0
                    balance += minor
                    val id = heard(Words.CA, Words.received(at, minor, person, "%08x".format(random.nextInt())), at) {
                        base(it, if (isBack) TransactionType.REFUND else TransactionType.INCOME, main, if (isRecent && !isBack) TransactionState.UNREVIEWED else TransactionState.CONFIRMED)
                    }
                    if (isBack) refunds += id
                }
                in 81..83 -> {
                    balance -= minor
                    heard(Words.CA, Words.withdrawal(at, minor, balance), at) { base(it, TransactionType.TRANSFER, main, sure, cash).copy(merchant = null, categoryId = null) }
                }
                in 84..85 -> heard(Words.CA, Words.dollars(at, minor / 50), at) { base(it, TransactionType.EXPENSE, foreign, sure).copy(egpRateMicros = 50_250_000) }
                in 86..87 -> {
                    left += minor * 12
                    heard(Words.CA, Words.intoCard(at, minor * 12), at) { base(it, TransactionType.TRANSFER, null, sure, card).copy(merchant = null, categoryId = null) }
                }
                in 88..93 -> {
                    val shop = Words.shop(random)
                    expenses += pay(Transaction(accountId = cash, amountMinor = minor / 2, currency = "EGP", type = TransactionType.EXPENSE, merchant = shop,
                        categoryId = starterCategoryId(shop), time = at.toInstant().toEpochMilli(), state = TransactionState.CONFIRMED))
                }
                else -> {
                    val state = when {
                        isRecent && random.nextInt(4) == 0 -> TransactionState.NEEDS_CHECK
                        random.nextInt(5) < 2 -> TransactionState.DISMISSED
                        else -> TransactionState.CONFIRMED
                    }
                    val shop = Words.shop(random)
                    val id = pay(Transaction(accountId = null, amountMinor = minor, currency = if (random.nextInt(50) == 0) "EUR" else "EGP", type = TransactionType.EXPENSE,
                        merchant = shop.takeIf { state == TransactionState.CONFIRMED }, categoryId = starterCategoryId(shop), time = at.toInstant().toEpochMilli(), state = state,
                        duplicateOfId = expenses.lastOrNull()?.takeIf { state == TransactionState.NEEDS_CHECK && random.nextInt(3) == 0 }))
                    tell(Words.UNKNOWN, Words.unknown(minor, shop), at, id, Outcome.RECORDED, null)
                }
            }
        }
        refunds.takeLast(40).forEachIndexed { index, refund -> listOf(3, 9).take(1 + index % 2).forEach { dao.insert(Repayment(refund, expenses[expenses.size - 40 * (index + 1) - it])) } }
        bills(cash, main)
        fillMessages()
        check(balance > 0 && left in 0..CARD_LIMIT) { "The bank says $balance and $left" }
        check(payments == PAYMENTS && messages == MESSAGES) { "Seeded $payments and $messages" }
    }

    private suspend fun bills(cash: Long, main: Long) {
        val first = NOW.toLocalDate().minusMonths(6).withDayOfMonth(26).toEpochDay()
        dao.insert(Bill(name = "Rent", amountMinor = 800_000, accountId = cash, categoryId = 7, firstDay = first, settledUntil = NOW.toLocalDate().toEpochDay(), onDay = OnDay.WAIT))
        dao.insert(Bill(name = "Laptop", amountMinor = 150_000, accountId = main, categoryId = 8, firstDay = first + 2, payments = 24, settledUntil = NOW.toLocalDate().toEpochDay()))
        val gym = dao.insert(Bill(name = "Gym", amountMinor = 60_000, accountId = main, categoryId = 9, firstDay = first - 20, onDay = OnDay.ASK, shop = "test gym"))
        dao.save(BillPayment(gym, first - 20, null, 60_000))
    }

    /** Adverts, most of them old and unsure, the ignored ones from the last weeks, because older ones are deleted. */
    private suspend fun fillMessages() {
        val rest = MESSAGES - messages
        repeat(rest) { index ->
            val isIgnored = index % 2 == 0
            val minutes = if (isIgnored) random.nextLong(28 * 24 * 60L) else random.nextLong(3 * 365 * 24 * 60L)
            tell("PROMO${index % 40}", Words.advert(random), NOW.minusMinutes(minutes + 10), null, if (isIgnored) Outcome.IGNORED else Outcome.UNSURE, null)
        }
    }

    private suspend fun account(account: Account, link: Pair<String, String>? = null): Long =
        dao.insert(account).also { id -> link?.let { (name, last4) -> dao.save(AccountLink(name, last4, id)) } }

    private fun read(sender: String, text: String, at: ZonedDateTime): BankTransaction =
        checkNotNull(readBankMessage(text, sender, at.toInstant())) { "No parser reads: $text" }

    private fun base(read: BankTransaction, type: TransactionType, account: Long?, state: TransactionState = TransactionState.UNREVIEWED, other: Long? = null, at: Instant = read.occurredAt) =
        Transaction(
            accountId = account, otherAccountId = other, amountMinor = read.amountMinor, currency = read.currency, type = type, merchant = read.merchant,
            categoryId = read.merchant?.takeIf { type == TransactionType.EXPENSE || type == TransactionType.REFUND }?.let(::starterCategoryId),
            time = at.toEpochMilli(), state = state, isCardPurchase = read.isCardPurchase,
        )

    private suspend fun pay(transaction: Transaction): Long = dao.insert(transaction).also { payments++ }

    /** A payment that its bank told about, one in twelve of them twice. */
    private suspend fun heard(sender: String, text: String, at: ZonedDateTime, make: (BankTransaction) -> Transaction): Long {
        val read = read(sender, text, at)
        val id = pay(make(read))
        tell(sender, text, at, id, Outcome.RECORDED, read)
        if (random.nextInt(12) == 0) tell("com.test.bank", text, at.plusSeconds(20), id, Outcome.RECORDED, read, Source.NOTIFICATION)
        return id
    }

    private suspend fun tell(sender: String, text: String, at: ZonedDateTime, id: Long?, outcome: Outcome, read: BankTransaction?, source: Source = Source.SMS) {
        val time = at.toInstant().toEpochMilli()
        dao.insert(
            Message(
                source = source, sender = sender, text = text, sentAt = time, arrivedAt = time + 2000, inboxId = null, seenLive = true, isHistory = at < NOW.minusYears(2),
                transactionTime = read?.occurredAt?.toEpochMilli() ?: time.takeIf { id != null }, reference = read?.reference,
                isMoneyOut = read?.kind?.isMoneyOut ?: true.takeIf { id != null }, transactionId = id, outcome = outcome,
            ),
        )
        messages++
    }

    private companion object {
        const val CARD_LIMIT = 30_000_000L
        const val SALARY = 11_000_000L
        const val PAYMENTS = 10_000
        const val MESSAGES = 15_000
    }
}
