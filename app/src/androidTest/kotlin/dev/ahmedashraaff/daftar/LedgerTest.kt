package dev.ahmedashraaff.daftar

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Keeps test keys and data away from the app's own. */
class TestContext(base: Context, name: String) : ContextWrapper(base) {
    val dir = File(base.cacheDir, name).apply { deleteRecursively(); mkdirs() }
    override fun getApplicationContext() = this
    override fun getNoBackupFilesDir() = dir
    override fun getDatabasePath(name: String) = File(dir, name)
}

/** The real encrypted database on a real device. Every message is invented. */
@RunWith(AndroidJUnit4::class)
class LedgerTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val context = TestContext(app, "ledger-test")
    private lateinit var database: DaftarDatabase
    private lateinit var ledger: Ledger
    private val start = Instant.parse("2026-03-15T10:00:00Z") // 12:00 in Cairo

    @Before
    fun open() {
        database = DaftarDatabase.open(context, "test.db")
        ledger = Ledger(database) { false }
    }

    @After
    fun close() = database.close()

    private fun sms(
        text: String,
        sender: String = "CA-Egypt",
        minute: Long = 0,
        sent: Instant? = start.plusSeconds(minute * 60),
        inboxId: Long? = null,
    ) = runBlocking {
        ledger.record(Captured(Source.SMS, sender, text, sent, start.plusSeconds(minute * 60 + 3), inboxId))
    }

    private fun rows(): List<TransactionRow> = runBlocking { database.books().allRows() }
    private fun messagesOf(row: TransactionRow) = runBlocking { database.books().messages(row.transaction.id).first().size }
    private fun notRead() = runBlocking {
        database.books().messages(Outcome.UNSURE).first() + database.books().messages(Outcome.IGNORED).first()
    }

    private val purchase = "خصم 245.50 جم  من بطاقة ***4321 في 15/03 TEST MARKET الرصيد المتاح جم 9,754.50 يمكنك متابعة"

    @Test
    fun liveMessageThenCatchUpIsOneTransaction() {
        sms(purchase)
        sms(purchase, inboxId = 7)
        sms(purchase, inboxId = 7)
        assertEquals(1, rows().size)
        assertEquals(1, messagesOf(rows().single()))
        assertEquals(24550L, rows().single().transaction.amountMinor)
        assertEquals(TransactionState.UNREVIEWED, rows().single().transaction.state)
    }

    @Test
    fun messagesSavedTogetherAreWhatTheyAreOneByOne() = runBlocking {
        // The second purchase already counts the money back, which is only heard of after it.
        val all = listOf(
            0 to "خصم 80.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 920.00 يمكنك",
            0 to "خصم 80.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 920.00 يمكنك",
            600 to "Nothing to see here",
            1209 to "خصم 200.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 720.00 يمكنك",
            1212 to "Your card/account 2468 was credited by EGP190.00 on 15/03 12:20 - IPN transfer from TEST ref 1a1b2c3d. For details",
        ).map { (second, text) -> start.plusSeconds(second.toLong()).let { Captured(Source.SMS, "CA-Egypt", text, it, it, inboxId = second + 1L) } }
        all.forEach { ledger.record(it) }
        val expected = rows().map { it.transaction } to database.books().accounts().first()
        assertEquals(3, expected.first.size)
        assertEquals(91000L, expected.second.single().balanceMinor)
        val other = DaftarDatabase.open(context, "together.db")
        try {
            Ledger(other) { false }.recordAll(all)
            assertEquals(expected, other.books().allRows().map { it.transaction } to other.books().accounts().first())
        } finally {
            other.close()
        }
    }

    @Test
    fun oneMessageThatCannotBeSavedTakesTheOthersSavedWithItAlong() = runBlocking {
        var undone = 0
        val failing = Ledger(database, { undone++ }) { error("cannot be judged") }
        val all = listOf(purchase to "CA-Egypt", "You paid EGP 10.00 somewhere" to "TESTER").mapIndexed { index, (text, sender) ->
            Captured(Source.SMS, sender, text, start.plusSeconds(index * 60L), start.plusSeconds(index * 60L + 3), inboxId = index + 1L)
        }
        try {
            failing.recordAll(all)
            fail("It was saved")
        } catch (e: IllegalStateException) {
            assertEquals("cannot be judged", e.message)
        }
        assertEquals(1, undone)
        assertEquals(emptyList<TransactionRow>(), rows())
        failing.record(all.first())
        assertEquals(1, rows().size)
    }

    @Test
    fun inboxThatLostTheSentTimePairsOneToOne() {
        sms(purchase)
        sms(purchase, sent = null, inboxId = 7)
        assertEquals("the inbox copy of the live message", 1, rows().size)
        sms(purchase, minute = 20, sent = null, inboxId = 8)
        assertEquals("a second inbox row is a second purchase", 2, rows().size)
    }

    @Test
    fun inboxThatChangedTheSentTimeStillPairs() {
        sms(purchase)
        sms(purchase, sent = start.plusSeconds(90), inboxId = 7)
        assertEquals(1, rows().size)
    }

    @Test
    fun theSameWordsHoursLaterAreASecondPaymentEvenIfTheFirstWasOnlyFoundInTheInbox() {
        sms(purchase, inboxId = 7)
        sms(purchase, minute = 300)
        assertEquals(2, rows().size)
    }

    @Test
    fun aWithdrawalThatStartsCashTrackingIsInTheCashBalance() {
        val sent = Instant.now().minusSeconds(120)
        val day = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT).format(sent.atZone(ZoneId.of("Africa/Cairo")))
        runBlocking {
            ledger.record(Captured(Source.SMS, "CA-Egypt", "تم خصم 500.00 جم من حساب ***2468 يوم $day  - سحب banki ATM  يمكنك متابعة الرصيد المتاح جم 420.00", sent, sent))
        }
        val cash = runBlocking { database.books().accounts().first() }.single { it.account.type == AccountType.CASH }
        assertEquals(50000L, cash.balanceMinor)
    }

    @Test
    fun keyCutOffBeforeThereIsAnyDataIsReplaced() {
        val empty = TestContext(app, "ledger-test-3")
        File(empty.dir, "database.key").writeBytes(ByteArray(5))
        DaftarDatabase.open(empty, "test.db").close()
    }

    @Test
    fun sameTextSentAtAnotherTimeIsAnotherTransaction() {
        sms(purchase, inboxId = 1)
        sms(purchase, minute = 5, inboxId = 2)
        assertEquals(2, rows().size)
    }

    @Test
    fun sameTextAndSentTimeInTwoInboxRowsIsOneTransaction() {
        sms(purchase, inboxId = 1)
        sms(purchase, inboxId = 2)
        assertEquals(1, rows().size)
    }

    @Test
    fun ownAccountsBecomeOneTransfer() {
        sms("تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 500.00 جم إلى TEST رقم مرجعي 100000000001 يوم 03-15 الساعة 12:00", "BanK-AlAhly")
        sms("Your card/account 2468 was credited by EGP500.00 on 15/03 12:01 - IPN transfer from TEST ref 0a1b2c3d. For details", minute = 1)
        val transfer = rows().single()
        assertEquals(TransactionType.TRANSFER, transfer.transaction.type)
        assertEquals("8765" to "2468", transfer.accountLast4 to transfer.otherLast4)
        assertEquals(2, messagesOf(transfer))
    }

    @Test
    fun purchaseSomebodyPaidBackStaysSpending() {
        sms("خصم 80.00 جم  من حساب ***2468 فى 15/03 TEST CAFE الرصيد المتاح جم 920.00 يمكنك")
        sms("تم إضافة تحويل لحظي لحسابكم رقم 8765 بمبلغ 80.00 جم من TEST رقم مرجعي 100000000002 يوم 03-15 الساعة 12:02", "BanK-AlAhly", minute = 2)
        assertEquals(setOf(TransactionType.EXPENSE, TransactionType.INCOME), rows().map { it.transaction.type }.toSet())
    }

    @Test
    fun moneyIntoACreditCardIsNeverIncomeEvenIfTheCardIsRecognisedLater() {
        sms("Your card/account 4321 was credited by EGP500.00 on 15/03 12:00 - IPN transfer from TEST ref 0a1b2c3d. For details")
        assertEquals(TransactionType.INCOME, rows().single().transaction.type)
        sms(purchase, minute = 1)
        sms("Your card/account 4321 was credited by EGP600.00 on 15/03 12:05 - IPN transfer from TEST ref 1a1b2c3d. For details", minute = 5)
        val paid = rows().filter { it.transaction.type != TransactionType.EXPENSE }
        assertEquals(listOf(TransactionType.TRANSFER, TransactionType.TRANSFER), paid.map { it.transaction.type })
        assertEquals(listOf("4321", "4321"), paid.map { it.otherLast4 })
        assertEquals(listOf(null, null), paid.map { it.accountLast4 })
    }

    /** A purchase whose message says the account now holds 920.00. */
    private val reports920 = "خصم 80.00 جم  من حساب ***2468 فى 15/03 TEST CAFE الرصيد المتاح جم 920.00 يمكنك"

    private fun ipn(change: String, clock: String, reference: String) =
        "Your card/account 2468 was $change on 15/03 $clock - IPN transfer ${if ("debited" in change) "to" else "from"} TEST ref $reference. For details"

    private fun account() = runBlocking { database.books().accounts().first() }.single { it.account.last4 == "2468" }

    @Test
    fun transfersAfterAReportedBalanceMoveItUntilTheNextReport() {
        sms(reports920)
        assertEquals("the purchase is in the balance already", 92000L, account().balanceMinor)
        sms(ipn("debited by EGP130.50", "12:05", "0a1b2c3d"), minute = 5)
        assertEquals(78950L, account().balanceMinor)
        sms(ipn("credited by EGP50.00", "12:10", "1a1b2c3d"), minute = 10)
        assertEquals(83950L, account().balanceMinor)
        sms("خصم 100.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 660.00 يمكنك", minute = 20)
        assertEquals("what the bank says wins", 66000L, account().balanceMinor)
    }

    /** Kind, amount and name of everything recorded, a transfer before its fee. */
    private fun recorded() = rows().map { Triple(it.transaction.type, it.transaction.amountMinor, it.transaction.merchant) }

    @Test
    fun aTransferAndItsFeeAreTwoRecordsAndTheBalanceFallsByTheTotal() {
        sms(reports920)
        val id = sms(ipn("debited by EGP50.50", "12:05", "0a1b2c3d"), minute = 5)!!
        val fee = Triple(TransactionType.EXPENSE, 50L, "InstaPay fee")
        assertEquals(listOf(Triple(TransactionType.EXPENSE, 5000L, "TEST"), fee), recorded().take(2))
        val row = rows()[1]
        assertEquals(id, row.transaction.feeOfId)
        assertEquals("Bank fees", row.category?.nameEn)
        assertEquals("2468", row.accountLast4)
        assertEquals("nothing to ask about a fee", TransactionState.CONFIRMED, row.transaction.state)
        assertEquals(86950L, account().balanceMinor)
        // The inbox copy, and a whole amount, which shows no fee.
        sms(ipn("debited by EGP50.50", "12:05", "0a1b2c3d"), minute = 5, inboxId = 9)
        assertEquals(3, rows().size)
        sms(ipn("debited by EGP500.00", "12:20", "2a1b2c3d"), minute = 20)
        assertEquals(4, rows().size)
        assertEquals(36950L, account().balanceMinor)
    }

    @Test
    fun aFeeFromBeforeTheReportedBalanceIsInItAlready() = runBlocking {
        sms(reports920, minute = 10)
        val id = sms(ipn("debited by EGP50.50", "12:05", "0a1b2c3d"), minute = 30)!!
        assertEquals(92000L, account().balanceMinor)
        // Nor does it count when the user moves the transfer to a later day, as for the transfer itself.
        Corrections(database).edit(id, Edit(5000, accountId = account().account.id, merchant = "TEST", time = start.plusSeconds(86_400).toEpochMilli()))
        assertEquals(92000L, account().balanceMinor)
    }

    private val nbeSent = "تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 500.50 جم إلى TEST رقم مرجعي 100000000001 يوم 03-15 الساعة 12:00"

    @Test
    fun aTransferInTheMinuteOfAPurchaseIsTakenOffTogetherWithItsFee() = runBlocking {
        sms(reports920)
        sms("خصم 100.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 820.00 يمكنك", minute = 20)
        sms(ipn("debited by EGP50.50", "12:20", "0a1b2c3d"), minute = 20)
        assertEquals("820.00 lacks it", 76950L, account().balanceMinor)
        val movements = database.ledger().movements(account().account.id, after = start.plusSeconds(600).toEpochMilli())
        assertEquals("one payment, as the bank has it", setOf(-10000L, -5050L), movements.map { it.changeMinor }.toSet())
        assertEquals(2, movements.size)
    }

    @Test
    fun ownAccountsPairOnceTheFeeIsApartInEitherOrder() {
        for (isSentFirst in listOf(true, false)) {
            val steps = listOf({ sms(nbeSent, "BanK-AlAhly") }, { sms(ipn("credited by EGP500.00", "12:01", "0a1b2c3d"), minute = 1) })
            (if (isSentFirst) steps else steps.reversed()).forEach { it() }
            assertEquals(
                "sent first: $isSentFirst",
                listOf(Triple(TransactionType.TRANSFER, 50000L, null), Triple(TransactionType.EXPENSE, 50L, "InstaPay fee")), recorded(),
            )
            val (transfer, fee) = rows()
            assertEquals("8765" to "2468", transfer.accountLast4 to transfer.otherLast4)
            assertEquals("8765", fee.accountLast4)
            assertEquals(2, messagesOf(transfer))
            database.clearAllTables()
        }
    }

    @Test
    fun nothingWasAFeeWhenAllOfItArrives() {
        for (isSentFirst in listOf(true, false)) {
            val steps = listOf({ sms(nbeSent, "BanK-AlAhly") }, { sms(ipn("credited by EGP500.50", "12:01", "0a1b2c3d"), minute = 1) })
            (if (isSentFirst) steps else steps.reversed()).forEach { it() }
            assertEquals("sent first: $isSentFirst", listOf(Triple(TransactionType.TRANSFER, 50050L, null)), recorded())
            database.clearAllTables()
        }
    }

    @Test
    fun aTransferTypedInBeforeItsMessageIsCountedOnce() = runBlocking {
        sms(reports920)
        val corrections = Corrections(database)
        // The total, and then only what was sent.
        for ((minute, typed) in listOf(20L to 5050L, 40L to 5000L)) {
            val time = start.plusSeconds(minute * 60).toEpochMilli()
            val id = corrections.add(Edit(typed, accountId = account().account.id, merchant = "Ali", time = time))
            sms(ipn("debited by EGP50.50", "12:$minute", "0a1b2c$minute"), minute = minute)
            assertEquals(listOf(Triple(TransactionType.EXPENSE, 5000L, "Ali"), Triple(TransactionType.EXPENSE, 50L, "InstaPay fee")), recorded().take(2))
            assertEquals(1, messagesOf(rows().single { it.transaction.id == id }))
        }
        assertEquals(92000L - 2 * 5050, account().balanceMinor)
    }

    @Test
    fun aPurchaseIsNeverTakenForAFee() {
        sms(ipn("debited by EGP50.50", "12:00", "0a1b2c3d"))
        sms("خصم 0.50 جم  من حساب ***2468 فى 15/03 TEST CAFE الرصيد المتاح جم 920.00 يمكنك", sender = "CAEgypt", minute = 1)
        sms("تم خصم مبلغ 0.50 جم لحظيا باستخدام (شبكة المدفوعات اللحظية) من حسابكم رقم 8765 عند TEST يوم 03-15 الساعة12:02 رقم مرجعي 1000000002", "BanK-AlAhly", minute = 2)
        assertEquals(0, messagesOf(rows().single { it.transaction.feeOfId != null }))
    }

    @Test
    fun aTransferFromBeforeTheReportedBalanceIsInItAlreadyHoweverLateItsMessageComes() {
        sms(reports920, minute = 10)
        sms(ipn("debited by EGP130.50", "12:05", "0a1b2c3d"), minute = 30)
        assertEquals(92000L, account().balanceMinor)
    }

    @Test
    fun aTransferBetweenOwnAccountsReachesEachWhenItsOwnBankSaysSo() {
        sms("تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 500.00 جم إلى TEST رقم مرجعي 100000000001 يوم 03-15 الساعة 12:00", "BanK-AlAhly")
        sms(reports920, minute = 2)
        sms(ipn("credited by EGP500.00", "12:05", "0a1b2c3d"), minute = 5)
        assertEquals(TransactionType.TRANSFER, rows().single { messagesOf(it) == 2 }.transaction.type)
        assertEquals("sent before the balance, but received after it", 142000L, account().balanceMinor)
    }

    @Test
    fun aBalanceIsAsOfItsPurchaseEvenWhenTheMessageComesADayLater() {
        sms(ipn("credited by EGP500.00", "09:40", "0a1b2c3d"))
        sms("خصم 80.00 جم  من حساب ***2468 فى 14/03 TEST CAFE الرصيد المتاح جم 920.00 يمكنك", minute = 60)
        assertEquals("the credit of the 15th is not in the balance of the 14th", 142000L, account().balanceMinor)
    }

    @Test
    fun aPurchaseTheBankCountedIsNotTakenOffAgainWhenItsTimeInDaftarIsLater() = runBlocking {
        sms(ipn("credited by EGP1000.00", "11:50", "0a1b2c3d"))
        val corrections = Corrections(database)
        val typed = corrections.add(Edit(8000, accountId = account().account.id, merchant = "Lunch", time = start.plusSeconds(120).toEpochMilli()))
        sms(reports920, minute = 1)
        assertEquals("the message joins what was typed", 1, messagesOf(rows().single { it.transaction.id == typed }))
        assertEquals(92000L, account().balanceMinor)
        corrections.edit(typed, Edit(8000, accountId = account().account.id, merchant = "Lunch", time = start.plusSeconds(86_400).toEpochMilli()))
        assertEquals("nor when the user moves it to another day", 92000L, account().balanceMinor)
    }

    /** 932.52 spent from 920.00 and 100.00 more, and 930.00 paid back in the same minute. */
    private fun spendAndGetBack(left: String, isPaidBackFirst: Boolean) {
        sms(reports920)
        sms(ipn("credited by EGP100.00", "12:05", "0a1b2c3d"), minute = 5)
        val payback = { sms(ipn("credited by EGP930.00", "12:20", "1a1b2c3d"), minute = 20) }
        if (isPaidBackFirst) payback()
        sms("خصم 932.52 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم $left يمكنك", minute = 20)
        if (!isPaidBackFirst) payback()
    }

    @Test
    fun moneyBackInTheMinuteOfAPurchaseCountsWhenTheBalanceLacksIt() {
        spendAndGetBack(left = "87.48", isPaidBackFirst = false)
        assertEquals(101748L, account().balanceMinor)
    }

    @Test
    fun soDoesMoneyBackWhoseMessageCameFirst() {
        spendAndGetBack(left = "87.48", isPaidBackFirst = true)
        assertEquals(101748L, account().balanceMinor)
        sms("خصم 100.00 جم  من حساب ***2468 فى 15/03 TEST MARKET الرصيد المتاح جم 917.48 يمكنك", minute = 40)
        assertEquals("the next balance has it", 91748L, account().balanceMinor)
    }

    @Test
    fun moneyBackThatIsInTheBalanceIsNotCountedTwice() {
        spendAndGetBack(left = "1,017.48", isPaidBackFirst = false)
        assertEquals(101748L, account().balanceMinor)
    }

    @Test
    fun aBalanceLeftWithoutMoneyBackIsPutRightByAnUpdate() = runBlocking {
        spendAndGetBack(left = "87.48", isPaidBackFirst = false)
        database.ledger().update(account().account.copy(reportedBalanceMinor = 8748))
        ledger.settleAgain()
        assertEquals(101748L, account().balanceMinor)
        ledger.settleAgain()
        assertEquals("only once", 101748L, account().balanceMinor)
    }

    @Test
    fun whatIsTypedInAfterAReportedBalanceCountsUnlessDismissed() = runBlocking {
        sms(reports920)
        val corrections = Corrections(database)
        val typed = corrections.add(Edit(3000, accountId = account().account.id, merchant = "Top-up", time = start.plusSeconds(600).toEpochMilli()))
        assertEquals(89000L, account().balanceMinor)
        corrections.dismiss(listOf(typed))
        assertEquals(92000L, account().balanceMinor)
    }

    @Test
    fun cashWithdrawalMovesMoneyIntoCash() {
        sms("تم خصم 1500.00 جم من حساب ***2468 يوم 15/03  - سحب banki ATM  يمكنك متابعة الرصيد المتاح جم 420.00")
        val row = rows().single()
        assertEquals(TransactionType.TRANSFER, row.transaction.type)
        assertEquals(AccountType.CASH, row.otherType)
    }

    @Test
    fun onlyBankMessagesAreStoredAndCodesNeverAre() {
        sms("Please use the below code 000000 to confirm EGP 10.00")
        sms(purchase, sender = "+201000000000")
        sms("عرض خاص", sender = "SomeShop")
        assertEquals(0, rows().size + notRead().size)
        sms("لم يتم خصم 300.00 جم من  بطاقه  ***4321 -15/03 - TEST SHOP عطل فنى-يرجى المحاوله لاحقا")
        assertEquals(0, rows().size)
        assertEquals(1, notRead().size)
    }

    @Test
    fun whatOlderVersionsReadFromNotificationsStays() = runBlocking {
        val app = "com.egyptianbanks.instapay"
        val old = Message(
            source = Source.NOTIFICATION, sender = app, text = "Title\nYou paid EGP 70.00", sentAt = null, arrivedAt = start.toEpochMilli(),
            inboxId = null, seenLive = true, isHistory = false, notificationKey = "k", outcome = Outcome.UNSURE,
        )
        database.ledger().insert(old)
        database.close()
        database = DaftarDatabase.open(context, "test.db")
        val kept = notRead().single()
        assertEquals(old, kept.copy(id = 0))
        // An update may still learn to read it.
        Ledger(database) { "paid" in it }.readAgain()
        val payment = rows().single()
        assertEquals(7000L, payment.transaction.amountMinor)
        assertEquals(app, payment.sender)
        assertEquals("k", database.ledger().message(kept.id)!!.notificationKey)
    }

    @Test
    fun databaseIsEncryptedAndReopens() {
        sms(purchase)
        database.close()
        val bytes = context.getDatabasePath("test.db").readBytes()
        assertTrue(bytes.size > 1000)
        assertFalse(bytes.decodeToString(0, 16).startsWith("SQLite format 3"))
        assertFalse(bytes.decodeToString().contains("TEST MARKET"))
        database = DaftarDatabase.open(context, "test.db")
        assertEquals(1, rows().size)
    }

    @Test
    fun creatingAKeyNeverReplacesTheOneAnotherDatabaseNeeds() {
        sms(purchase)
        database.close()
        DaftarDatabase.open(TestContext(app, "ledger-test-2"), "test.db").close()
        database = DaftarDatabase.open(context, "test.db")
        assertEquals(1, rows().size)
    }

    @Test
    fun missingKeyIsReportedAndNothingIsDeleted() {
        sms(purchase)
        database.close()
        val file = context.getDatabasePath("test.db")
        val before = file.length()
        assertTrue(File(context.dir, "database.key").delete())
        assertThrows(IllegalStateException::class.java) { DaftarDatabase.open(context, "test.db") }
        assertEquals(before, file.length())
        assertNull(context.dir.listFiles()!!.find { it.name == "database.key" })
    }
}
