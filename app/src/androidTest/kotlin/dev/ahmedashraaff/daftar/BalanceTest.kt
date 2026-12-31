package dev.ahmedashraaff.daftar

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.CurrencyRate
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.convert
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What an account holds when messages come late, in the wrong order or in one minute, on the real encrypted database. Every message is invented. */
@RunWith(AndroidJUnit4::class)
class BalanceTest {

    private val context = TestContext(InstrumentationRegistry.getInstrumentation().targetContext, "balance-test")
    private lateinit var database: DaftarDatabase
    private lateinit var ledger: Ledger
    private lateinit var corrections: Corrections
    private val cairo = ZoneId.of("Africa/Cairo")
    private val start = Instant.parse("2026-03-15T10:00:00Z") // 12:00 in Cairo

    @Before
    fun open() {
        database = DaftarDatabase.open(context)
        ledger = Ledger(database) { "paid" in it }
        corrections = Corrections(database)
    }

    @After
    fun close() = database.close()

    private fun on(day: Int, clock: String) = Instant.parse("2026-03-${"%02d".format(day)}T$clock:00Z").minusSeconds(7200)
    private fun sms(text: String, arrived: Instant, sent: Instant? = arrived, sender: String = "CA-Egypt", inboxId: Long? = null) =
        runBlocking { ledger.record(Captured(Source.SMS, sender, text, sent, arrived, inboxId)) }
    private fun spent(amount: String, left: String, day: Int = 15) = "خصم $amount جم  من حساب ***2468 فى $day/03 TEST MARKET الرصيد المتاح جم $left يمكنك"
    private fun ipn(change: String, clock: String, ref: String, day: Int = 15) = "Your card/account 2468 was $change on $day/03 $clock - IPN transfer ${if ("deb" in change) "to" else "from"} TEST ref $ref. For details"
    private fun nbe(amount: String, left: String, clock: String) = "تم خصم ${amount}EGP من بطاقة الخصم المباشر رقم 4321 عند TEST SHOP يوم 15/03 الساعه $clock المتاح $left للمزيد إتصل ب 00000"
    private fun balances() = runBlocking { database.books().accounts().first() }
    private fun balance(last4: String = "2468") = balances().single { it.account.last4 == last4 }.balanceMinor
    private fun id(last4: String = "2468") = balances().single { it.account.last4 == last4 }.account.id
    private fun rows() = runBlocking { database.books().allRows().first() }

    private fun payback() {
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        sms(spent("200.00", "720.00"), on(15, "12:20").plusSeconds(9))
        sms(ipn("credited by EGP190.00", "12:20", "1a1b2c3d"), on(15, "12:20").plusSeconds(12))
        assertEquals(91000L, balance())
    }

    @Test
    fun moneyBackStillCountsAfterFiftyMessages() {
        payback()
        repeat(50) { sms(ipn("credited by EGP1.00", "13:%02d".format(it), "ff%06d".format(it)), on(15, "13:%02d".format(it))) }
        assertEquals(91000L + 5000, balance())
    }

    @Test
    fun moneyBackStillCountsAfterSixPurchasesInItsMinute() {
        payback()
        (1..6).forEach { sms(spent("10.00", "${720 - 10 * it}.00"), on(15, "12:20").plusSeconds(20L + it)) }
        assertEquals(91000L - 6000, balance())
    }

    @Test
    fun aPurchaseWithOnlyItsDayDoesNotHideWhatCameAfterIt() {
        sms(spent("80.00", "920.00", 14), on(14, "12:00"))
        sms(spent("100.00", "820.00"), on(15, "17:00"))
        sms(ipn("credited by EGP500.00", "15:00", "0a1b2c3d"), on(15, "17:00").plusSeconds(5))
        assertEquals(132000L, balance())
    }

    @Test
    fun norWhenItIsHeardOfTheNextDay() {
        sms(spent("80.00", "920.00", 14), on(14, "12:00"))
        sms(ipn("credited by EGP500.00", "15:00", "0a1b2c3d"), on(15, "15:00"))
        sms(spent("100.00", "820.00"), on(16, "08:00"))
        assertEquals(132000L, balance())
    }

    @Test
    fun ofTwoPurchasesInOneMinuteTheLowerBalanceIsTheLater() {
        sms(nbe("100.00", "900.00", "11:45"), on(15, "11:45"), sender = "BanK-AlAhly")
        sms(nbe("50.00", "750.00", "12:00"), on(15, "12:00").plusSeconds(20), sender = "BanK-AlAhly")
        sms(nbe("100.00", "800.00", "12:00"), on(15, "12:00").plusSeconds(25), sender = "BanK-AlAhly")
        assertEquals(75000L, balance("4321"))
    }

    @Test
    fun ofTwoPurchasesHeardOfInTheWrongOrderTheBalancesTellTheLater() {
        sms(spent("80.00", "920.00", 14), on(14, "12:00"))
        sms(spent("50.00", "770.00"), on(16, "08:00"))
        sms(spent("100.00", "820.00"), on(16, "08:00").plusSeconds(2))
        assertEquals(77000L, balance())
    }

    @Test
    fun messagesOfOneDayEndInTheSameBalanceInEveryOrder() {
        val texts = listOf(spent("100.00", "820.00"), ipn("credited by EGP500.00", "15:00", "0a1b2c3d"), spent("30.00", "1,290.00"), ipn("debited by EGP40.00", "18:00", "1a1b2c3d"), spent("7.00", "1,243.00"))
        fun orders(rest: List<String>): List<List<String>> = if (rest.isEmpty()) listOf(emptyList()) else rest.flatMap { one -> orders(rest - one).map { listOf(one) + it } }
        val wrong = orders(texts).mapNotNull { order ->
            database.clearAllTables()
            sms(spent("80.00", "920.00", 14), on(14, "12:00"))
            order.forEachIndexed { index, text -> sms(text, on(15, "20:00").plusSeconds(3L * index)) }
            order.takeIf { balance() != 124300L }?.map { texts.indexOf(it) }?.let { it to balance() }
        }
        assertEquals(emptyList<Any>(), wrong)
    }

    @Test
    fun aBalanceTheUserTypedIsNewerThanAnOldMessage() {
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        runBlocking { corrections.setBalance(id(), 50000) }
        sms(spent("20.00", "900.00"), on(15, "12:30"))
        assertEquals(50000L, balance())
    }

    @Test
    fun andThanThatOfAnAccountMergedIntoIt() {
        val mine = runBlocking { corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP", openingBalanceMinor = 50000, openingAt = System.currentTimeMillis())) }
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        runBlocking { corrections.mergeAccounts(id(), mine) }
        assertEquals(50000L, balances().single { it.account.id == mine }.balanceMinor)
    }

    @Test
    fun aBalanceFollowsWhatIsDismissedAndRestored() {
        payback()
        val credit = rows().single { it.transaction.type == TransactionType.INCOME }.transaction.id
        runBlocking { corrections.dismiss(listOf(credit)) }
        assertEquals(72000L, balance())
        runBlocking { corrections.restore(credit) }
        assertEquals(91000L, balance())
    }

    @Test
    fun andWhatIsUndone() {
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        val typed = runBlocking { corrections.add(Edit(19000, type = TransactionType.INCOME, accountId = id(), time = on(15, "12:20").toEpochMilli())) }
        sms(spent("200.00", "720.00"), on(15, "12:20").plusSeconds(9))
        assertEquals(91000L, balance())
        runBlocking { corrections.undo(listOf(typed)) }
        assertEquals(72000L, balance())
    }

    @Test
    fun twoPaymentsJoinedAndTakenApartLeaveTheBalanceAlone() {
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        val one = checkNotNull(sms(spent("100.00", "820.00"), on(15, "12:20")))
        val two = checkNotNull(sms(ipn("debited by EGP50.50", "12:40", "1a1b2c3d"), on(15, "12:40")))
        assertEquals(76950L, balance())
        val before = rows().map { it.transaction.type to it.transaction.amountMinor }.sortedBy { it.second }
        runBlocking { corrections.merge(one, two); corrections.split(one) }
        assertEquals(before, rows().map { it.transaction.type to it.transaction.amountMinor }.sortedBy { it.second })
        assertEquals(76950L, balance())
    }

    private fun atm(amount: String, left: String, clock: String) = "تم خصم ${amount}EGP من بطاقة الخصم المباشر رقم 4321 عند NBE ATM000 يوم 15/03 الساعه $clock المتاح $left للمزيد إتصل ب 00000"

    @Test
    fun cashStartsWithTheEarliestOfTwoWithdrawalsHeardOfTheOtherWayRound() {
        val now = Instant.now()
        fun told(amount: String, left: String, minutesAgo: Long) = DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.ROOT)
            .format(now.minusSeconds(60 * minutesAgo).atZone(cairo)).split(" ").let { (day, clock) -> atm(amount, left, clock).replace("15/03", day) }
        sms(told("300.00", "300.00", 5), now, sender = "BanK-AlAhly")
        sms(told("500.00", "600.00", 30), now.plusSeconds(4), sender = "BanK-AlAhly")
        assertEquals(80000L, balances().single { it.account.type == AccountType.CASH }.balanceMinor)
    }

    @Test
    fun aMessageDaysLateKeepsItsDay() {
        sms(spent("80.00", "920.00"), on(20, "09:00"), sent = on(15, "12:00"))
        assertEquals(LocalDate.of(2026, 3, 15), Instant.ofEpochMilli(rows().single().transaction.time).atZone(cairo).toLocalDate())
    }

    @Test
    fun aPhoneClockThatWasAheadDoesNotHoldTheBalance() {
        sms(spent("80.00", "920.00"), on(25, "12:00"), sent = on(15, "12:00"))
        sms(spent("100.00", "820.00", 16), on(16, "12:00"))
        assertEquals(82000L, balance())
    }

    @Test
    fun twoEqualTransfersInOneMinuteAreTwo() {
        sms(spent("80.00", "920.00"), on(15, "12:00"))
        sms(ipn("debited by EGP50.50", "12:20", "0a1b2c3d"), on(15, "12:20").plusSeconds(3))
        sms(ipn("debited by EGP50.50", "12:20", "1a1b2c3d"), on(15, "12:20").plusSeconds(9))
        assertEquals(5, rows().size)
        assertEquals(92000L - 10100, balance())
    }

    @Test
    fun everyOrderOfTransfersFeesAndCashEndsTheSame() {
        val nbe = "BanK-AlAhly"
        val all = listOf(
            "تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 500.50 جم إلى TEST رقم مرجعي 100000000001 يوم 03-15 الساعة 12:00" to nbe,
            ipn("credited by EGP500.00", "12:01", "0a1b2c3d") to "CA-Egypt", spent("500.00", "920.00") to "CA-Egypt",
            atm("500.00", "100.00", "11:45") to nbe, ipn("debited by EGP200.50", "14:00", "1a1b2c3d") to "CA-Egypt",
        )
        fun orders(rest: List<Int>): List<List<Int>> = if (rest.isEmpty()) listOf(emptyList()) else rest.flatMap { one -> orders(rest - one).map { listOf(one) + it } }
        val ends = orders(all.indices.toList()).groupBy { order ->
            database.clearAllTables()
            sms(spent("80.00", "920.00", 14), on(14, "12:00"))
            order.forEachIndexed { index, one -> sms(all[one].first, on(15, "20:00").plusSeconds(3L * index), sender = all[one].second) }
            val names = balances().associate { it.account.id to (it.account.last4 ?: "cash") }
            rows().map { row -> with(row.transaction) { "$type $amountMinor ${names[accountId]}>${names[otherAccountId]} $state" } }.sorted().toString() +
                balances().map { "${names[it.account.id]} ${it.balanceMinor}" }.sorted()
        }
        assertEquals(ends.entries.joinToString("\n") { "${it.value.size} like ${it.value.first()}: ${it.key}" }, 1, ends.size)
    }

    @Test
    fun theDatabaseConvertsAsTheAppDoes() = runBlocking {
        val random = Random(7)
        val currencies = listOf("EGP", "USD", "KWD", "JPY", "XAU")
        val rates = mapOf("USD" to 48_123_457L, "KWD" to 156_789_013L, "JPY" to 312_345L)
        rates.forEach { (currency, rate) -> database.books().save(CurrencyRate(currency, rate, 1)) }
        val dao = database.ledger()
        val expected = List(600) {
            val from = currencies.random(random); val to = currencies.random(random)
            val own = random.nextLong(100_000, 200_000_000).takeIf { from != "EGP" && random.nextBoolean() }
            val amount = random.nextLong(1, 1L shl random.nextInt(4, 40))
            val account = dao.insert(Account(name = "$from $to", type = AccountType.BANK, currency = to, openingAt = 1))
            dao.insert(Transaction(accountId = account, amountMinor = amount, currency = from, egpRateMicros = own, type = TransactionType.INCOME, merchant = null, time = 5, state = TransactionState.CONFIRMED))
            account to (convert(amount, from, own ?: rates[from], to, rates[to]) ?: 0L)
        }.toMap()
        val found = balances().associate { it.account.id to it.balanceMinor }
        val wrong = expected.filter { (id, minor) -> found[id] != minor }
        assertEquals(wrong.entries.take(8).joinToString { (id, minor) -> "${balances().single { it.account.id == id }.account.name}: $minor ${found[id]}" }, 0, wrong.size)
    }
}
