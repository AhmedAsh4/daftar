package dev.ahmedashraaff.daftar

import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Classifier
import dev.ahmedashraaff.daftar.capture.Judge
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.PEOPLE_ID
import dev.ahmedashraaff.daftar.data.Repayment
import dev.ahmedashraaff.daftar.data.Repeat
import dev.ahmedashraaff.daftar.data.ReviewRow
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.noon
import dev.ahmedashraaff.daftar.data.owedMinor
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.toAskAbout
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.notify.cash
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the user does with the ledger, on the real encrypted database. Every message is invented. */
@RunWith(AndroidJUnit4::class)
class BooksTest {

    private val context = TestContext(InstrumentationRegistry.getInstrumentation().targetContext, "books-test")
    private lateinit var database: DaftarDatabase
    private lateinit var ledger: Ledger
    private lateinit var corrections: Corrections
    private val start = Instant.parse("2026-03-15T10:00:00Z")

    @Before
    fun open() {
        database = DaftarDatabase.open(context)
        ledger = Ledger(database) { "paid" in it }
        corrections = Corrections(database)
    }

    @After
    fun close() = database.close()

    private fun message(text: String, sender: String = "SomeBank", minute: Long = 0, source: Source = Source.SMS, isHistory: Boolean = false) =
        runBlocking {
            val time = start.plusSeconds(minute * 60)
            ledger.record(Captured(source, sender, text, time.takeIf { source == Source.SMS }, time, isHistory = isHistory))
        }

    private fun rows(): List<TransactionRow> = runBlocking { database.books().allRows() }
    private fun messagesOf(row: TransactionRow) = runBlocking { database.books().messages(row.transaction.id).first().size }
    private fun row(id: Long) = rows().single { it.transaction.id == id }
    private fun totals() = runBlocking {
        totalsOf(rows().map { it.transaction }, sharesOf(database.books().repayments().first()))
    }
    private fun spent() = totals().spentMinor
    private fun messages(outcome: Outcome) = runBlocking { database.books().messages(outcome).first() }
    private fun cash() = runBlocking { database.books().accounts().first().cash()!! }

    private val purchase = "خصم 245.50 جم  من بطاقة ***4321 في 15/03 TEST MARKET الرصيد المتاح جم 9,754.50 يمكنك متابعة"

    @Test
    fun aGuessCountsOnlyOnceTheUserSaysSo() = runBlocking {
        val id = message("You paid EGP 120.00 at TEST CAFE")!!
        assertEquals(TransactionState.NEEDS_CHECK, row(id).transaction.state)
        assertEquals(0, spent())
        val bank = corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP"))
        corrections.edit(id, Edit(12000, accountId = bank, merchant = "TEST CAFE", categoryId = 2, time = start.toEpochMilli()))
        assertEquals(12000, spent())
        // The account is remembered for this sender, the category for this merchant.
        val next = message("You paid EGP 30.00 at TEST CAFE", minute = 60)!!
        assertEquals(bank, row(next).transaction.accountId)
        corrections.accept(listOf(next))
        assertEquals(15000, spent())
    }

    @Test
    fun theLatestLeaveOutWhatDidNotHappen() = runBlocking {
        fun bought(merchant: String, day: Long, state: TransactionState = TransactionState.CONFIRMED) = Transaction(
            accountId = null, amountMinor = 50_00, currency = "EGP", type = TransactionType.EXPENSE, merchant = merchant, categoryId = null,
            time = LocalDate.of(2026, 3, 15).minusDays(day).noon(), state = state,
        )
        listOf(bought("Old", 90), bought("New", 1), bought("Gone", 0, TransactionState.DISMISSED), bought("Older", 200)).forEach { database.ledger().insert(it) }
        assertEquals(listOf("New", "Old"), database.books().latest(2).first().map { it.transaction.merchant })
    }

    @Test
    fun anUpdateGivesOldPurchasesACategory() = runBlocking {
        fun bought(merchant: String, categoryId: Long? = null) = Transaction(
            accountId = null, amountMinor = 5000, currency = "EGP", type = TransactionType.EXPENSE,
            merchant = merchant, categoryId = categoryId, time = start.toEpochMilli(), state = TransactionState.CONFIRMED,
        )
        val (person, known, unknown) = listOf(bought("TEST P***** N****"), bought("CARREFOUR", 9), bought("NOBODY KNOWS")).map { database.ledger().insert(it) }
        ledger.categoriseAgain()
        assertEquals(listOf(15L, 9L, null), listOf(person, known, unknown).map { row(it).transaction.categoryId })
    }

    @Test
    fun aShopPutRightOnceCanBePutRightEverywhere() = runBlocking {
        fun buy(merchant: String?, categoryId: Long?, type: TransactionType = TransactionType.EXPENSE) = runBlocking {
            database.ledger().insert(Transaction(
                accountId = null, amountMinor = 7500, currency = "EGP", type = type, merchant = merchant, categoryId = categoryId,
                time = start.toEpochMilli(), state = TransactionState.CONFIRMED,
            ))
        }
        suspend fun put(id: Long, categoryId: Long) =
            corrections.edit(id, Edit(7500, accountId = null, merchant = row(id).transaction.merchant, categoryId = categoryId, time = start.toEpochMilli()))
        val gym = buy("TEST GYM STORE", 5)
        val sameShop = listOf(buy("Test Gym-Store", 5), buy("TEST GYM STORE", 5, TransactionType.REFUND))
        val pickedBefore = buy("TEST GYM STORE", 2)
        val gone = buy("TEST GYM STORE", 5).also { corrections.dismiss(listOf(it)) }
        val otherShop = buy("TEST MARKET", 5)
        val nameless = buy(null, 5)
        fun categories(ids: List<Long>) = ids.map { row(it).transaction.categoryId }

        put(gym, 7)
        assertEquals(sameShop.toSet(), corrections.leftIn(5, gym).toSet())
        val undo = corrections.recategorise(sameShop, 5, 7)
        assertEquals(listOf(7L, 7L), categories(sameShop))
        assertEquals(listOf(2L, 5L, 5L, 5L), categories(listOf(pickedBefore, gone, otherShop, nameless)))
        assertEquals(emptyList<Long>(), corrections.leftIn(5, gym))

        // One that the user moves again before taking it back stays where they put it.
        put(sameShop[0], 9)
        undo()
        assertEquals(listOf(9L, 5L), categories(sameShop))
        // A payment without a name says nothing about any other.
        put(nameless, 7)
        assertEquals(emptyList<Long>(), corrections.leftIn(5, nameless))
        // Nor does the same initial make two people one.
        val person = buy("TEST P***** N****", 5)
        val samePerson = buy("Test P*****  N****", 5)
        buy("TEST P*** N******", 5)
        put(person, 7)
        assertEquals(listOf(samePerson), corrections.leftIn(5, person))
    }

    private fun received(amount: String, minute: Long, from: String = "TEST P***** N****") = message(
        "تم إضافة تحويل لحظي لحسابكم رقم 8765 بمبلغ $amount جم من $from رقم مرجعي 1000000000$minute يوم 03-15 الساعة 12:${minute + 10}",
        "BanK-AlAhly", minute,
    )!!

    @Test
    fun aPurchaseAndASalaryNeedNoAnswer() = runBlocking {
        message(purchase, "CA-Egypt")
        val salary = message("تم اضافة 12000.00 جم إلى حساب ***8765 يوم 15/03 09:00  - تحويل مرتبات", "CA-Egypt", 5)!!
        val guess = message("You paid EGP 120.00 at TEST CAFE", minute = 10)!!
        val person = received("100.00", 20)
        assertEquals(setOf(salary, guess, person), database.books().toReview().first().map { it.row.transaction.id }.toSet())
        assertEquals(listOf(listOf(person)), database.books().moneyIn().first().toAskAbout().map { all -> all.map { it.id } })
        assertEquals(TransactionType.INCOME, row(salary).transaction.type)
        assertEquals(24550L, spent())
    }

    @Test
    fun onePersonIsAskedAboutOnceAndPayingBackLowersSpending() = runBlocking {
        message(purchase, "CA-Egypt")
        val first = received("100.00", 10)
        val second = received("20.00", 20)
        val other = received("30.00", 30, from = "OTHER Q*****")
        assertEquals(24550L, spent())
        assertEquals(setOf(first, second), corrections.settleReceived(first, isPaidBack = true).toSet())
        assertEquals(24550L - 12000, spent())
        assertEquals(TransactionType.INCOME, row(other).transaction.type)
        // Remembered for what comes later, and a late answer about a settled one changes nothing.
        val later = received("5.00", 40)
        assertEquals(TransactionType.REFUND, row(later).transaction.type)
        assertEquals("People", row(later).category?.nameEn)
        assertEquals(24550L - 12500, spent())
        assertTrue(corrections.settleReceived(first, isPaidBack = false).isEmpty())

        corrections.settleReceived(other, isPaidBack = false)
        val more = received("7.00", 45, from = "OTHER Q*****")
        assertEquals(TransactionType.INCOME, row(more).transaction.type)
        assertEquals(24550L - 12500, spent())
        assertEquals(3700L, totals().receivedMinor)
    }

    @Test
    fun anAcceptedGuessOfMoneyReceivedIsStillAskedAbout() = runBlocking {
        val income = Edit(5000, type = TransactionType.INCOME, accountId = null, merchant = "TEST P", time = start.toEpochMilli())
        fun guess() = runBlocking { corrections.add(income).also { database.ledger().update(row(it).transaction.copy(state = TransactionState.NEEDS_CHECK)) } }
        val first = guess()
        corrections.accept(listOf(first))
        assertEquals(TransactionState.UNREVIEWED, row(first).transaction.state)
        corrections.settleReceived(first, isPaidBack = true)
        val second = guess()
        corrections.accept(listOf(second))
        assertEquals(TransactionType.REFUND, row(second).transaction.type)
        assertEquals(-10000L, spent())
    }

    @Test
    fun aMessageWithAnAmountIsNeverIgnoredSilently() = runBlocking {
        assertNull(message("Everything from EGP 99.00 today"))
        val unsure = messages(Outcome.UNSURE).single()
        val id = corrections.isPayment(unsure.id)!!
        assertEquals(9900, row(id).transaction.amountMinor)
        assertEquals(TransactionState.NEEDS_CHECK, row(id).transaction.state)
        assertTrue(messages(Outcome.UNSURE).isEmpty())

        message("Only EGP 50.00 tomorrow", minute = 5)
        corrections.ignoreSender("SomeBank")
        message("Only EGP 60.00 on Monday", minute = 10)
        message("You paid EGP 70.00", minute = 15)
        assertEquals(3, messages(Outcome.IGNORED).size)
        assertEquals(1, rows().size)
    }

    @Test
    fun aPossibleDuplicateIsCountedOnceAndCanBeSettledEitherWay() = runBlocking {
        val first = message(purchase, "CA-Egypt")!!
        val second = message("paid EGP 245.50", "com.example.wallet", 2, Source.NOTIFICATION)!!
        assertEquals(first, row(second).transaction.duplicateOfId)
        assertEquals(24550, spent())
        corrections.settleDuplicate(second, isSame = true)
        assertEquals(2, messagesOf(rows().single()))
        corrections.split(first)
        assertEquals(2, rows().size)
        assertEquals(49100, spent())
    }

    @Test
    fun notSpendingAfterAllMovesTheMoneyInstead() = runBlocking {
        corrections.save(corrections.cashAccount().copy(openingBalanceMinor = 10000, openingAt = start.toEpochMilli() - 1))
        val id = message(purchase, "CA-Egypt")!!
        corrections.makeWithdrawal(id)
        assertEquals(0, spent())
        assertEquals(34550L, cash().balanceMinor)
        corrections.dismiss(listOf(id))
        assertEquals(10000L, cash().balanceMinor)
    }

    @Test
    fun importedWithdrawalsNeverChangeTheCashBalance() = runBlocking {
        message("تم خصم 1500.00 جم من حساب ***2468 يوم 15/03  - سحب banki ATM  يمكنك متابعة الرصيد المتاح جم 420.00", "CA-Egypt")
        corrections.save(corrections.cashAccount().copy(openingBalanceMinor = 20000, openingAt = start.toEpochMilli() + 86_400_000))
        assertEquals(20000L, cash().balanceMinor)
    }

    @Test
    fun countedCashBooksOnlyTheDifference() = runBlocking {
        val now = System.currentTimeMillis()
        val account = corrections.cashAccount().copy(openingBalanceMinor = 50000, openingAt = now - 1000)
        corrections.save(account)
        corrections.add(Edit(20000, accountId = account.id, time = now))
        corrections.add(Edit(7000, type = TransactionType.CORRECTION, accountId = null, otherAccountId = account.id, time = now))
        assertEquals(37000L, cash().balanceMinor)
        assertEquals(20000, spent())
    }

    @Test
    fun whatWasSaidTogetherIsAddedAndTakenBackTogether() = runBlocking {
        val now = System.currentTimeMillis()
        val account = corrections.cashAccount().copy(openingBalanceMinor = 50000, openingAt = now - 1000)
        corrections.save(account)
        val ids = corrections.addAll(
            listOf(
                Edit(12000, accountId = account.id, merchant = "lunch", time = now),
                Edit(4000, accountId = account.id, merchant = "taxi", time = now),
                Edit(30000, type = TransactionType.TRANSFER, accountId = null, otherAccountId = account.id, time = now),
            ),
        )
        assertEquals(3, ids.distinct().size)
        assertEquals(listOf(12000L, 4000L, 30000L), ids.map { row(it).transaction.amountMinor })
        assertEquals(16000, spent())
        assertEquals(64000L, cash().balanceMinor)

        corrections.undo(ids)
        assertEquals(0, spent())
        assertEquals(50000L, cash().balanceMinor)
    }

    @Test
    fun theFirstRateFillsThePastAndLaterOnesDoNotChangeIt() = runBlocking {
        val bank = corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP"))
        val id = corrections.add(Edit(1000, "USD", accountId = bank, time = 1))
        assertEquals(0, spent())
        corrections.setRate("USD", 50_000_000)
        assertEquals(50000, spent())
        corrections.setRate("USD", 60_000_000)
        assertEquals(50_000_000L, row(id).transaction.egpRateMicros)
        corrections.add(Edit(1000, "USD", accountId = bank, time = 2))
        assertEquals(110000, spent())
    }

    @Test
    fun moneyInAnotherCurrencyStillMovesTheBalance() = runBlocking {
        val now = System.currentTimeMillis()
        fun opened(currency: String, minor: Long, type: AccountType = AccountType.BANK) =
            Account(name = currency, type = type, currency = currency, openingBalanceMinor = minor, openingAt = now - 1000)
        val (pounds, dollars, dinars) = listOf(opened("EGP", 1_000_000), opened("USD", 10_000), opened("KWD", 0)).map { corrections.save(it) }
        val gold = corrections.save(opened("G21", 500, AccountType.GOLD))
        fun balance(id: Long) = runBlocking { database.books().accounts().first().single { it.account.id == id }.balanceMinor }

        // Nothing is known about dollars yet, so nothing can be said about them in pounds.
        val lunch = corrections.add(Edit(1000, "USD", accountId = pounds, time = now))
        assertEquals(1_000_000L, balance(pounds))
        corrections.setRate("USD", 50_000_000)
        assertEquals(950_000L, balance(pounds))
        assertEquals(50_000_000L, row(lunch).transaction.egpRateMicros)

        // 5,000 pounds into dollars, at the rate of that day and no other.
        val exchange = corrections.add(Edit(500_000, type = TransactionType.TRANSFER, accountId = pounds, otherAccountId = dollars, time = now))
        assertEquals(450_000L, balance(pounds))
        assertEquals(20_000L, balance(dollars))
        corrections.setRate("USD", 100_000_000)
        assertEquals(450_000L, balance(pounds))
        assertEquals(20_000L, balance(dollars))

        // Moved to other accounts, it goes by their rate: a dinar has a thousand fils, and gold is counted in hundredths of a gram.
        corrections.setRate("KWD", 160_000_000)
        corrections.setRate("G21", 5_000_000_000)
        val moved = Edit(500_000, type = TransactionType.TRANSFER, accountId = pounds, otherAccountId = dinars, time = now)
        corrections.edit(exchange, moved)
        assertEquals(10_000L, balance(dollars))
        assertEquals(31_250L, balance(dinars))
        corrections.edit(exchange, moved.copy(otherAccountId = gold))
        assertEquals(0L, balance(dinars))
        assertEquals(600L, balance(gold))

        // From dollars to dinars there are two rates. The one stored is the dollar's.
        corrections.dismiss(listOf(exchange))
        corrections.add(Edit(1600, "USD", type = TransactionType.TRANSFER, accountId = dollars, otherAccountId = dinars, time = now))
        assertEquals(8400L, balance(dollars))
        assertEquals(10_000L, balance(dinars))
        assertEquals(950_000L, balance(pounds))
    }

    @Test
    fun poundsMovedBeforeTheirRateWasStoredKeepTheNextOne() = runBlocking {
        val now = System.currentTimeMillis()
        val dollars = corrections.save(Account(name = "USD", type = AccountType.BANK, currency = "USD", openingAt = now - 1000))
        corrections.setRate("USD", 50_000_000)
        // As versions up to 0.6.0 wrote it down.
        val old = database.ledger().insert(
            Transaction(
                accountId = null, otherAccountId = dollars, amountMinor = 500_000, currency = "EGP", type = TransactionType.TRANSFER,
                merchant = null, time = now, state = TransactionState.CONFIRMED,
            ),
        )
        fun balance() = runBlocking { database.books().accounts().first().single { it.account.id == dollars }.balanceMinor }
        assertEquals(10_000L, balance())
        corrections.setRate("USD", 40_000_000)
        assertEquals(40_000_000L, row(old).transaction.egpRateMicros)
        corrections.setRate("USD", 60_000_000)
        assertEquals(12_500L, balance())
    }

    @Test
    fun aMergedAccountTakesItsHistoryAndItsMessagesAlong() = runBlocking {
        val first = message(purchase, "CA-Egypt")!!
        val from = row(first).transaction.accountId!!
        val to = corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP"))
        corrections.mergeAccounts(from, to)
        val second = message(purchase.replace("245.50", "10.00"), "CA-Egypt", 60)!!
        assertEquals(listOf(to, to), listOf(first, second).map { row(it).transaction.accountId })
    }

    @Test
    fun mergingTwoAccountsDoesNotCountTheMoveBetweenThem() = runBlocking {
        val one = corrections.save(Account(name = "One", type = AccountType.BANK, currency = "EGP", openingAt = 1, openingBalanceMinor = 10000))
        val two = corrections.save(Account(name = "Two", type = AccountType.BANK, currency = "EGP", openingAt = 1, openingBalanceMinor = 10000))
        corrections.add(Edit(3000, type = TransactionType.TRANSFER, accountId = one, otherAccountId = two, time = start.toEpochMilli()))
        corrections.mergeAccounts(one, two)
        assertEquals(10000L, database.books().accounts().first().single { it.account.id == two }.balanceMinor)
    }

    @Test
    fun aPaymentTypedInBeforeItsMessageIsCountedOnce() = runBlocking {
        message(purchase, "CA-Egypt")
        val card = rows().single().transaction.accountId
        corrections.add(Edit(9900, accountId = card, merchant = "coffee", time = start.plusSeconds(7200).toEpochMilli()))
        message(purchase.replace("245.50", "99.00"), "CA-Egypt", minute = 122)
        assertEquals(2, rows().size)
        assertEquals("coffee", rows().first().transaction.merchant)
        assertEquals(24550L + 9900, spent())
    }

    @Test
    fun cashSpentByHandNeverBecomesAMoveBetweenAccounts() = runBlocking {
        message(purchase, "CA-Egypt")
        corrections.add(Edit(5000, accountId = corrections.cashAccount().id, time = start.toEpochMilli()))
        message(purchase.replace("245.50", "50.00"), "CA-Egypt", minute = 1)
        assertEquals(3, rows().size)
        assertEquals(24550L + 10000, spent())
    }

    @Test
    fun whatTheUserTypedWinsWhenACheckedGuessJoinsAnotherPayment() = runBlocking {
        val bank = message(purchase, "CA-Egypt")!!
        val guess = message("You paid EGP 245.50 at TEST MARKET", "SomeApp", minute = 30, source = Source.NOTIFICATION)!!
        corrections.edit(guess, Edit(24550, accountId = row(bank).transaction.accountId, merchant = "My shop", categoryId = 2, time = start.toEpochMilli()))
        val only = rows().single().transaction
        assertEquals("My shop", only.merchant)
        assertEquals(2L, only.categoryId)
        assertEquals(TransactionState.CONFIRMED, only.state)
    }

    @Test
    fun incomingMoneyThatWasMyOwnTransferStillArrives() = runBlocking {
        val account = corrections.save(Account(name = "One", type = AccountType.BANK, currency = "EGP", openingAt = 1, openingBalanceMinor = 10000))
        val id = corrections.add(Edit(3000, type = TransactionType.INCOME, accountId = account, time = start.toEpochMilli()))
        corrections.makeTransfer(id, toAccountId = null)
        assertEquals(13000L, database.books().accounts().first().single { it.account.id == account }.balanceMinor)
    }

    @Test
    fun aWithdrawalTypedInBeforeItsMessageIsCountedOnce() = runBlocking {
        val withdrawal = "تم خصم 1500.00 جم من حساب ***2468 يوم 15/03  - سحب banki ATM  يمكنك متابعة الرصيد المتاح جم 420.00"
        val first = message(withdrawal, "CA-Egypt")!!
        val bank = row(first).transaction.accountId
        corrections.dismiss(listOf(first))
        val time = start.plusSeconds(7200).toEpochMilli()
        corrections.add(
            Edit(70000, type = TransactionType.TRANSFER, accountId = bank, otherAccountId = corrections.cashAccount().id, time = time),
        )
        val heard = message(withdrawal.replace("1500.00", "700.00"), "CA-Egypt", minute = 120)!!
        assertEquals(TransactionType.TRANSFER, row(heard).transaction.type)
        assertEquals(1, rows().count { it.transaction.amountMinor == 70000L })
    }

    @Test
    fun aRefundTypedInBeforeItsMessageIsCountedOnce() = runBlocking {
        message(purchase, "CA-Egypt")
        val card = rows().single().transaction.accountId
        corrections.add(Edit(5000, type = TransactionType.REFUND, accountId = card, time = start.toEpochMilli()))
        val guess = message("You paid EGP 50.00 - refund from TEST MARKET", "SomeApp", minute = 1, source = Source.NOTIFICATION)!!
        // The app named no account, so the user is asked.
        assertNotNull(row(guess).transaction.duplicateOfId)
        assertEquals(24550L - 5000, spent())
        corrections.settleDuplicate(guess, isSame = true)
        assertEquals(24550L - 5000, spent())
    }

    @Test
    fun gramsOfGoldAreWorthTheirPrice() = runBlocking {
        corrections.save(Account(name = "Ring", type = AccountType.GOLD, currency = "G21", openingBalanceMinor = 1250, openingAt = 1))
        val blank = worthOf(database.books().accounts().first(), emptyMap(), 0)
        assertEquals(listOf("G21"), blank.missingRates)
        assertEquals(listOf("G21"), database.books().foreignCurrencies().first())
        corrections.setRate("G21", 5_000_000_000)
        val rates = database.books().rates().first().associate { it.currency to it.egpRateMicros }
        assertEquals(6_250_000L - 100_000, worthOf(database.books().accounts().first(), rates, owedMinor = 100_000).totalMinor)
    }

    @Test
    fun dataFromBeforeInstallmentsIsKept() = runBlocking {
        message(purchase, "CA-Egypt")
        // What the first version left behind: no such table, and its own version and fingerprint.
        database.openHelper.writableDatabase.run {
            dropFees()
            dropCreditLimit()
            dropBills()
            execSQL("DROP TABLE repayments")
            execSQL("UPDATE room_master_table SET identity_hash = 'abea0605c78a3d4d24902051d5608e72'")
            version = 1
        }
        database.close()
        database = DaftarDatabase.open(context)
        assertEquals(24550L, spent())
        assertTrue(plans().isEmpty())
    }

    private fun SupportSQLiteDatabase.dropCreditLimit() = execSQL("ALTER TABLE accounts DROP COLUMN creditLimitMinor")

    private fun SupportSQLiteDatabase.dropBills() =
        listOf("bill_refusals", "bill_payments", "bills", "one_off_merchants").forEach { execSQL("DROP TABLE $it") }

    private fun SupportSQLiteDatabase.createInstallments() = execSQL(
        "CREATE TABLE `installments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
            "`monthlyMinor` INTEGER NOT NULL, `firstDay` INTEGER NOT NULL, `months` INTEGER NOT NULL)",
    )

    private fun card() = runBlocking { database.books().accounts().first().single { it.account.last4 == "4321" } }
    private fun worth() = runBlocking { worthOf(database.books().accounts().first(), emptyMap(), 0).totalMinor }

    @Test
    fun aCreditCardOwesWhatIsNoLongerLeftOfItsLimit() = runBlocking {
        val bank = corrections.save(Account(name = "Bank", type = AccountType.BANK, currency = "EGP", openingBalanceMinor = 100_000, openingAt = 1))
        message(purchase, "CA-Egypt")
        assertNull("the message tells only what is left", card().balanceMinor)
        assertEquals(100_000L, worth())
        // The purchase was there before the limit was.
        corrections.setCreditLimit(card().account.id, 1_000_000)
        assertEquals(-24550L, card().balanceMinor)
        assertEquals(100_000L - 24550, worth())
        message("أضيف 45.50 جم إلى بطاقتك ***4321 يوم 15/03 12:10 - خدمات الكترونية", "CA-Egypt", minute = 10)
        assertEquals("a payment of the card is owed no longer", -20000L, card().balanceMinor)
        // Most payments of a card come without a message, but the next purchase tells of them.
        message("خصم 30.00 جم  من بطاقة ***4321 في 15/03 TEST CAFE الرصيد المتاح جم 9,970.00 يمكنك متابعة", "CA-Egypt", minute = 20)
        assertEquals(-3000L, card().balanceMinor)
        corrections.setCreditLimit(card().account.id, 2_000_000)
        assertEquals("a corrected limit counts at once", -1_003_000L, card().balanceMinor)
        corrections.setCreditLimit(card().account.id, null)
        assertNull(card().balanceMinor)
        assertEquals(100_000L, database.books().accounts().first().single { it.account.id == bank }.balanceMinor)
    }

    @Test
    fun aCardMergedIntoAnotherKeepsItsLimitAndDebt() = runBlocking {
        message(purchase, "CA-Egypt")
        val old = card().account.id
        corrections.setCreditLimit(old, 1_000_000)
        val new = corrections.save(Account(name = "My card", type = AccountType.CARD, currency = "EGP"))
        corrections.mergeAccounts(old, new)
        assertEquals(-24550L, database.books().accounts().first().single { it.account.id == new }.balanceMinor)
        message("خصم 30.00 جم  من بطاقة ***4321 في 15/03 TEST CAFE الرصيد المتاح جم 9,724.50 يمكنك متابعة", "CA-Egypt", minute = 20)
        assertEquals(-27550L, database.books().accounts().first().single { it.account.id == new }.balanceMinor)
    }

    private fun balance(id: Long) = runBlocking { database.books().accounts().first().single { it.account.id == id }.balanceMinor }

    @Test
    fun aLimitLeavesABalanceThatIsNewerOrThatNoMessageTells() = runBlocking {
        message(purchase, "CA-Egypt")
        val set = card().account.id
        corrections.setBalance(set, -20000)
        corrections.setCreditLimit(set, 1_000_000)
        assertEquals("the user said it after the message", -20000L, balance(set))
        val told = corrections.save(Account(name = "Told", type = AccountType.CARD, currency = "EGP", reportedBalanceMinor = -700, reportedBalanceAt = 5))
        corrections.setCreditLimit(told, 1_000_000)
        assertEquals(-700L, balance(told))
    }

    @Test
    fun aLimitStaysWithCardsAndReadsTheMessagesAMergeBrings() = runBlocking {
        message(purchase, "CA-Egypt")
        val found = card().account.id
        val mine = corrections.save(Account(name = "My card", type = AccountType.CARD, currency = "EGP"))
        corrections.setCreditLimit(mine, 1_000_000)
        assertNull(balance(mine))
        corrections.mergeAccounts(found, mine)
        assertEquals(-24550L, balance(mine))
        val bank = corrections.save(Account(name = "Bank", type = AccountType.BANK, currency = "EGP"))
        corrections.mergeAccounts(mine, bank)
        assertNull(database.ledger().account(bank)!!.creditLimitMinor)
    }

    private fun sent(amount: String, minute: Long = 0, to: String = "TEST P***** N****") = message(
        "Your card/account 2468 was debited by EGP$amount on 15/03 12:${"%02d".format(minute)} - IPN transfer to $to ref 0a1b2c${10 + minute}. For details", "CA-Egypt", minute,
    )!!

    private fun fee() = rows().singleOrNull { it.transaction.feeOfId != null }?.transaction

    @Test
    fun aFeeFollowsItsTransfer() = runBlocking {
        val id = sent("50.50")
        assertEquals(mapOf<Long?, Long>(PEOPLE_ID to 5000L, 16L to 50L), totals().byCategory)
        val before = row(id).transaction
        corrections.dismiss(listOf(id))
        assertEquals(0L, spent())
        corrections.putBack(listOf(before))
        assertEquals(5050L, spent())
        corrections.dismiss(listOf(id))
        corrections.restore(id)
        assertEquals(5050L, spent())

        val other = corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP"))
        val later = start.plusSeconds(86_400).toEpochMilli()
        corrections.edit(id, Edit(5000, accountId = other, merchant = "Ali", categoryId = 2, time = later))
        assertEquals(other to later, fee()!!.accountId to fee()!!.time)
        // Moved to the user's other account, the fee is still what it cost.
        corrections.makeTransfer(id, corrections.save(Account(name = "Wallet", type = AccountType.WALLET, currency = "EGP")))
        assertEquals(50L, spent())
        assertEquals(other, fee()!!.accountId)
        corrections.undo(listOf(id))
        assertTrue(rows().isEmpty())
    }

    @Test
    fun aFeeThatWasNoneGoesBackToTheTransfer() = runBlocking {
        val id = sent("50.50")
        corrections.dismiss(listOf(fee()!!.id))
        assertEquals(5050L, rows().single().transaction.amountMinor)
        // The same by typing the total, and by joining the two.
        val again = sent("60.50", minute = 5)
        corrections.edit(again, Edit(6050, accountId = row(again).transaction.accountId, time = row(again).transaction.time))
        assertNull(fee())
        val third = sent("70.50", minute = 10)
        corrections.merge(fee()!!.id, third)
        assertEquals(7050L, row(third).transaction.amountMinor)
        assertEquals(listOf(7050L, 6050L, 5050L), rows().map { it.transaction.amountMinor })
        assertEquals(5050L + 6050 + 7050, spent())
        assertEquals(5050L, row(id).transaction.amountMinor)
    }

    @Test
    fun aFeeStaysWithAPaymentThatIsJoinedOrTakenApart() = runBlocking {
        val typed = corrections.add(Edit(5050, accountId = null, merchant = "Ali", time = start.minusSeconds(7200).toEpochMilli()))
        val id = sent("50.50")
        corrections.merge(typed, id)
        assertEquals(5000L, row(typed).transaction.amountMinor)
        assertEquals(typed, fee()!!.feeOfId)
        assertEquals(5050L, spent())

        // Two messages in one payment by mistake.
        val second = sent("80.50", minute = 20)
        corrections.merge(typed, second)
        assertEquals(5050L, spent())
        corrections.split(typed)
        assertEquals(setOf(5000L to 50L, 8000L to 50L), rows().filter { it.transaction.feeOfId == null }.map { one ->
            one.transaction.amountMinor to rows().single { it.transaction.feeOfId == one.transaction.id }.transaction.amountMinor
        }.toSet())
        assertEquals(5050L + 8050, spent())
    }

    @Test
    fun aFeeIsNoPaymentToAskAbout() = runBlocking {
        val id = sent("500.50")
        assertEquals(emptyList<ReviewRow>(), database.books().toReview().first())
        assertEquals(listOf(id), database.books().spentSince(0).first().map { it.transaction.id })
        // A bill of the round amount is paid by it, and stays round.
        val rent = corrections.save(Bill(name = "Rent", amountMinor = 50000, accountId = row(id).transaction.accountId, firstDay = day.toEpochDay()))
        sent("500.50", minute = 30, to = "OTHER Q*****")
        assertEquals(50000L, plans().single { it.bill.id == rent }.bill.amountMinor)
        assertEquals(day.plusMonths(1), plans().single { it.bill.id == rent }.next)
    }

    @Test
    fun recordsFromBeforeFeesAreKeptAsTheyWere() = runBlocking {
        val id = sent("50.50")
        corrections.dismiss(listOf(fee()!!.id))
        message(purchase, "CA-Egypt", minute = 5)
        val before = rows()
        database.openHelper.writableDatabase.run {
            dropFees()
            execSQL("UPDATE room_master_table SET identity_hash = '0cc14f5c187f104ff2d3406397e68ca5'")
            version = 5
        }
        database.close()
        database = DaftarDatabase.open(context)
        ledger = Ledger(database) { "paid" in it }
        corrections = Corrections(database)
        assertEquals("nothing old is split", before, rows())
        assertEquals(1, messagesOf(row(id)))
        sent("60.50", minute = 10)
        assertEquals(50L, fee()!!.amountMinor)
        // The database itself keeps the two together.
        corrections.undo(listOf(fee()!!.feeOfId!!))
        assertEquals(before, rows())
    }

    /** The table as version 5 had it. SQLite cannot drop a column that refers to another row. */
    private fun SupportSQLiteDatabase.dropFees() {
        val columns = "id, accountId, otherAccountId, amountMinor, currency, egpRateMicros, type, merchant, categoryId, time, state, isCardPurchase, duplicateOfId"
        execSQL("PRAGMA foreign_keys = OFF")
        execSQL(
            "CREATE TABLE old (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `accountId` INTEGER, `otherAccountId` INTEGER, `amountMinor` INTEGER NOT NULL, " +
                "`currency` TEXT NOT NULL, `egpRateMicros` INTEGER, `type` TEXT NOT NULL, `merchant` TEXT, `categoryId` INTEGER, `time` INTEGER NOT NULL, " +
                "`state` TEXT NOT NULL, `isCardPurchase` INTEGER NOT NULL, `duplicateOfId` INTEGER, " +
                "FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`otherAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
                "FOREIGN KEY(`duplicateOfId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        execSQL("INSERT INTO old SELECT $columns FROM transactions")
        execSQL("DROP TABLE transactions")
        execSQL("ALTER TABLE old RENAME TO transactions")
        for (index in listOf("accountId", "otherAccountId", "categoryId", "duplicateOfId", "amountMinor_currency", "time"))
            execSQL("CREATE INDEX `index_transactions_$index` ON `transactions` (${index.split("_").joinToString { "`$it`" }})")
        execSQL("PRAGMA foreign_keys = ON")
    }

    @Test
    fun accountsFromBeforeCreditLimitsAreKept() = runBlocking {
        message("خصم 80.00 جم  من حساب ***2468 فى 15/03 TEST CAFE الرصيد المتاح جم 920.00 يمكنك", "CA-Egypt")
        message(purchase, "CA-Egypt", minute = 5)
        database.openHelper.writableDatabase.run {
            dropFees()
            dropCreditLimit()
            execSQL("UPDATE room_master_table SET identity_hash = '502de36c9cfb53e797ebf9a78760f3e6'")
            version = 4
        }
        database.close()
        database = DaftarDatabase.open(context)
        corrections = Corrections(database)
        assertEquals(92000L, database.books().accounts().first().single { it.account.last4 == "2468" }.balanceMinor)
        assertNull(card().balanceMinor)
        corrections.setCreditLimit(card().account.id, 1_000_000)
        assertEquals(-24550L, card().balanceMinor)
    }

    @Test
    fun aPaybackLowersThePurchaseItRepaysAndFollowsIt() = runBlocking {
        val dinner = corrections.add(Edit(50000, accountId = null, merchant = "TEST GRILL", categoryId = 2, time = start.toEpochMilli()))
        val first = received("100.00", 10)
        val second = received("150.00", 20)
        corrections.settleReceived(first, isPaidBack = true)
        assertEquals(mapOf<Long?, Long>(2L to 50000, 15L to -25000), totals().byCategory)
        corrections.repay(listOf(first), setOf(dinner))
        corrections.repay(listOf(second), setOf(dinner))
        assertEquals(mapOf<Long?, Long>(2L to 25000, 15L to 0), totals().byCategory)
        assertEquals(25000L, spent())

        corrections.edit(dinner, Edit(50000, accountId = null, merchant = "TEST GRILL", categoryId = 14, time = start.toEpochMilli()))
        assertEquals(25000L, totals().byCategory[14])
        // A purchase that did not happen cannot be repaid. Its links wait in case it did after all.
        corrections.dismiss(listOf(dinner))
        assertEquals(mapOf<Long?, Long>(15L to -25000), totals().byCategory)
        corrections.restore(dinner)
        assertEquals(25000L, totals().byCategory[14])
        corrections.repay(listOf(first), emptySet())
        assertEquals(mapOf<Long?, Long>(14L to 35000, 15L to -10000), totals().byCategory)
        corrections.undo(listOf(dinner))
        assertTrue(database.books().repayments().first().isEmpty())
        assertEquals(-25000L, spent())
    }

    @Test
    fun whatWasPaidBackIsAskedUntilItIsAnswered() = runBlocking {
        val dinner = corrections.add(Edit(50000, accountId = null, categoryId = 2, time = start.toEpochMilli()))
        val first = received("100.00", 10)
        val second = received("150.00", 20)
        fun asked() = runBlocking { database.books().unmatchedRefunds(PEOPLE_ID).first() }.map { it.transaction.id }
        assertTrue(asked().isEmpty())
        val before = listOf(row(first).transaction, row(second).transaction)

        // Both at once, straight from money received.
        corrections.repay(listOf(first, second), setOf(dinner))
        assertEquals(TransactionType.REFUND, row(first).transaction.type)
        assertEquals(TransactionState.CONFIRMED, row(second).transaction.state)
        assertEquals(mapOf<Long?, Long>(2L to 25000, PEOPLE_ID to 0), totals().byCategory)
        assertTrue(asked().isEmpty())

        corrections.putBack(before)
        assertEquals(before, listOf(row(first).transaction, row(second).transaction))
        assertTrue(database.books().repayments().first().isEmpty())

        corrections.settleReceived(first, isPaidBack = true)
        assertEquals(listOf(second, first), asked())
        // For no purchase, but something in Shopping.
        corrections.repay(listOf(first), emptySet(), categoryId = 8)
        assertEquals(listOf(second), asked())
        assertEquals(mapOf<Long?, Long>(2L to 50000, 8L to -10000, PEOPLE_ID to -15000), totals().byCategory)

        corrections.dismiss(listOf(first))
        corrections.repay(listOf(first), setOf(dinner))
        assertEquals(TransactionState.DISMISSED, row(first).transaction.state)
        assertTrue(database.books().repayments().first().isEmpty())
    }

    @Test
    fun theFormSavesWhatWasPaidBack() = runBlocking {
        val (one, two) = List(2) { corrections.add(Edit(10000, accountId = null, categoryId = 2, time = start.toEpochMilli())) }
        val edit = Edit(6000, type = TransactionType.REFUND, accountId = null, time = start.toEpochMilli(), purchaseIds = setOf(one))
        val back = corrections.add(edit)
        fun links() = runBlocking { database.books().repayments().first() }.map { it.link }.toSet()
        assertEquals(setOf(Repayment(back, one)), links())
        corrections.edit(back, edit.copy(purchaseIds = setOf(one, two)))
        assertEquals(setOf(Repayment(back, one), Repayment(back, two)), links())
        assertEquals(setOf(one, two), database.books().rowsOf(listOf(one, two)).first().map { it.transaction.id }.toSet())
        // Income repays nothing.
        corrections.edit(back, edit.copy(type = TransactionType.INCOME))
        assertTrue(links().isEmpty())
    }

    @Test
    fun repaymentsMoveAlongWhenTransactionsAreMerged() = runBlocking {
        fun add(amount: Long, type: TransactionType) = runBlocking { corrections.add(Edit(amount, type = type, accountId = null, time = start.toEpochMilli())) }
        val (one, two) = List(2) { add(10000, TransactionType.EXPENSE) }
        val (back, again) = List(2) { add(4000, TransactionType.REFUND) }
        corrections.repay(listOf(back), setOf(one, two))
        corrections.repay(listOf(again), setOf(two))
        corrections.merge(one, two)
        fun links() = runBlocking { database.books().repayments().first() }.map { it.link }.toSet()
        assertEquals(setOf(Repayment(back, one), Repayment(again, one)), links())
        corrections.merge(again, back)
        assertEquals(setOf(Repayment(again, one)), links())
        // Money back cannot repay itself.
        corrections.merge(again, one)
        assertTrue(links().isEmpty())
    }

    @Test
    fun dataFromBeforeRepaymentsIsKept() = runBlocking {
        message(purchase, "CA-Egypt")
        database.openHelper.writableDatabase.run {
            dropFees()
            dropCreditLimit()
            dropBills()
            createInstallments()
            execSQL("DROP TABLE repayments")
            execSQL("UPDATE room_master_table SET identity_hash = '06d0665ca6d22fb79668efdaaf37f7b6'")
            version = 2
        }
        database.close()
        database = DaftarDatabase.open(context)
        assertEquals(24550L, spent())
        corrections = Corrections(database)
        val back = corrections.add(Edit(4550, type = TransactionType.REFUND, accountId = null, time = start.toEpochMilli()))
        corrections.repay(listOf(back), setOf(rows().first { it.transaction.id != back }.transaction.id))
        assertEquals(1, database.books().repayments().first().size)
    }

    @Test
    fun installmentsBecomeBillsWithTheSamePaymentsLeft() = runBlocking {
        message(purchase, "CA-Egypt")
        val today = LocalDate.now()
        database.openHelper.writableDatabase.run {
            dropFees()
            dropCreditLimit()
            dropBills()
            createInstallments()
            fun add(id: Int, name: String, amount: Int, first: LocalDate, months: Int) =
                execSQL("INSERT INTO installments VALUES ($id, '$name', $amount, ${first.toEpochDay()}, $months)")
            add(3, "Fridge", 100_000, today.minusMonths(2).plusDays(3), 12)
            add(5, "Phone", 92_000, today.minusMonths(8), 6)
            add(6, "Car", 700_000, today.plusMonths(1), 24)
            execSQL("UPDATE room_master_table SET identity_hash = '92dbd9a02760f43bec0ece9e67f7c279'")
            version = 3
        }
        database.close()
        database = DaftarDatabase.open(context)
        assertEquals(24550L, spent())
        assertEquals(listOf("Fridge" to 10, "Phone" to 0, "Car" to 24), plans().map { it.bill.name to it.left })
        assertEquals(listOf(3L, 5L, 6L), plans().map { it.bill.id })
        assertEquals(10 * 100_000L + 24 * 700_000L, plans().owedMinor(emptyMap()))
    }

    private fun plans() = runBlocking { database.books().plans().first() }
    private fun plan() = plans().single()
    private val day = start.atZone(ZoneId.systemDefault()).toLocalDate()

    private fun bill(name: String, amountMinor: Long, first: LocalDate = day, accountId: Long? = null, onDay: OnDay = OnDay.WAIT, payments: Int? = null) = runBlocking {
        corrections.save(Bill(name = name, amountMinor = amountMinor, accountId = accountId, firstDay = first.toEpochDay(), payments = payments, onDay = onDay))
    }

    @Test
    fun aMessagePaysTheBillItIsForAndItsAmountIsExpectedNext() = runBlocking {
        val id = bill("Test Shop", 20000)
        message(purchase.replace("TEST MARKET", "TEST SHOP 12"), "CA-Egypt")
        assertEquals(24550L, spent())
        assertEquals(day.plusMonths(1), plan().next)
        assertEquals(24550L, plan().bill.amountMinor)
        assertEquals(20000L, plan().history.single().payment.expectedMinor)
        // It did not happen after all, so the bill waits for the real one.
        corrections.dismiss(listOf(rows().single().transaction.id))
        assertEquals(day, plan().next)
        corrections.restore(rows().single().transaction.id)
        assertEquals(day.plusMonths(1), plan().next)
        // Without the bill, the payment is still what was spent.
        val undo = corrections.removeBill(id)
        assertTrue(plans().isEmpty())
        assertEquals(24550L, spent())
        undo()
        assertEquals(day.plusMonths(1), plan().next)
    }

    @Test
    fun aBillPaidByHandIsCountedOnceWhenItsMessageComesDaysLater() = runBlocking {
        val id = bill("Test Shop", 24000, day.minusDays(3))
        corrections.payBill(id, at = start.minusSeconds(3 * 86_400).toEpochMilli())
        assertEquals(24000L, spent())
        message(purchase.replace("TEST MARKET", "TEST SHOP 12"), "CA-Egypt")
        val only = rows().single()
        assertEquals(24550L, only.transaction.amountMinor)
        assertEquals("Test Shop", only.transaction.merchant)
        assertEquals("4321", only.accountLast4)
        assertEquals(1, messagesOf(only))
        assertEquals(24550L, plan().bill.amountMinor)
        assertEquals(1, plan().history.size)
        // The next message is a purchase of its own.
        message(purchase.replace("TEST MARKET", "TEST SHOP 12").replace("245.50", "245.60"), "CA-Egypt", minute = 60)
        assertEquals(2, rows().size)
    }

    @Test
    fun cashBillsAreWrittenDownOnceAndNotAgainWhenTheUserSaysNo() = runBlocking {
        val cash = corrections.cashAccount().id
        bill("Rent", 450_000, day.minusMonths(1), cash, OnDay.WRITE)
        val now = start.toEpochMilli()
        val (first, second) = corrections.writeDueBills(day, now)
        assertTrue(corrections.writeDueBills(day, now).isEmpty())
        assertEquals(900_000L, spent())
        assertEquals(TransactionState.UNREVIEWED, row(second).transaction.state)
        assertTrue(row(second).transaction.time <= now)

        // The evening question. Rent is in the books already, lunch is not.
        assertNull(corrections.addCash(460_000, "rent", now))
        assertTrue(corrections.addCash(12_000, "lunch", now) != null)
        assertEquals(450_000L + 460_000 + 12_000, spent())
        assertEquals(460_000L, plan().bill.amountMinor)

        corrections.dismiss(listOf(first))
        assertTrue(corrections.writeDueBills(day, now).isEmpty())
        assertEquals(day.minusMonths(1), plan().next)
    }

    @Test
    fun cashTypedInFirstPaysTheBill() = runBlocking {
        val cash = corrections.cashAccount().id
        bill("Rent", 450_000, day, cash, OnDay.WRITE)
        corrections.addCash(450_000, "rent", start.toEpochMilli())
        assertTrue(corrections.writeDueBills(day, start.toEpochMilli()).isEmpty())
        assertEquals(450_000L, spent())
    }

    @Test
    fun yesTeachesTheBanksNameAndCountsAPaymentWrittenDownBeforeOnce() = runBlocking {
        val id = bill("Gym", 24550)
        corrections.payBill(id, at = start.minusSeconds(86_400).toEpochMilli())
        message(purchase.replace("TEST MARKET", "FITNESS HUB"), "CA-Egypt")
        assertEquals(2, rows().size)
        val heard = rows().single { messagesOf(it) == 1 }.transaction
        val undo = corrections.settleBill(id, day, heard.id, isIt = true)
        assertEquals(heard.id, rows().single().transaction.id)
        assertEquals("fitness hub", plan().bill.shop)
        assertEquals(24550L, spent())
        undo()
        assertEquals(2, rows().size)
        assertEquals(1, messagesOf(row(heard.id)))
        assertNull(plan().bill.shop)
        assertEquals(1, plan().history.size)

        corrections.settleBill(id, day, heard.id, isIt = false)
        assertEquals(setOf(heard.id), database.books().billRefusals().first().map { it.transactionId }.toSet())
    }

    @Test
    fun whatIsDoneToABillCanBeTakenBack() = runBlocking {
        val id = bill("Laptop", 185_000, day, payments = 7)
        val before = plan()
        val pay = corrections.payBill(id)
        assertEquals(6, plan().left)
        pay()
        assertEquals(before, plan())
        assertTrue(rows().isEmpty())
        // The payment that was skipped still has to be made, so it comes at the end.
        val skip = corrections.skipBill(id)
        assertEquals(day.plusMonths(1) to 7, plan().next to plan().left)
        skip()
        assertEquals(before, plan())
        val later = corrections.notYet(id, day)
        assertEquals(day.plusDays(3).toEpochDay(), plan().bill.askAgainOn)
        later()
        assertEquals(before, plan())
    }

    @Test
    fun aPaymentThatRepeatsBecomesABill() = runBlocking {
        val cash = corrections.cashAccount().id
        fun pay(months: Long) = runBlocking {
            corrections.add(Edit(40_000, accountId = cash, merchant = "Cleaning", categoryId = 7, time = day.minusMonths(months).noon()))
        }
        val ids = listOf(pay(0), pay(1), pay(2))
        val id = corrections.repeat(ids, Repeat.MONTH)!!
        assertEquals(id, plan().bill.id)
        assertEquals(OnDay.WRITE to day.plusMonths(1), plan().bill.onDay to plan().next)
        assertEquals(ids, plan().history.map { it.payment.transactionId })
        assertNull(corrections.repeat(ids, Repeat.MONTH))
        // A changed amount is what the next one costs, but only from the last payment.
        corrections.edit(ids[1], Edit(30_000, accountId = cash, merchant = "Cleaning", categoryId = 7, time = day.minusMonths(1).noon()))
        assertEquals(40_000L, plan().bill.amountMinor)
        corrections.edit(ids[0], Edit(45_000, accountId = cash, merchant = "Cleaning", categoryId = 7, time = day.noon()))
        assertEquals(45_000L, plan().bill.amountMinor)
        corrections.makeTransfer(ids[0], null)
        assertEquals(2, plan().history.size)
        corrections.deleteCategory(7)
        assertNull(plan().bill.categoryId)
    }

    @Test
    fun aBackupIsNeverWrittenWithoutAPassphrase() {
        val file = File(context.dir, "copy.db")
        assertThrows(IllegalArgumentException::class.java) { Backup(context).save(Uri.fromFile(file), "") }
        assertTrue(!file.exists())
    }

    @Test
    fun aFailedRestoreLeavesTheKeyOfTheCurrentDataAlone() {
        message(purchase, "CA-Egypt")
        database.close()
        val key = File(context.dir, "database.key")
        val before = key.readBytes()
        val notABackup = File(context.dir, "other.db").apply { writeText("not a backup") }
        assertThrows(Exception::class.java) { Backup(context).prepareRestore(Uri.fromFile(notABackup), "passphrase") }
        assertTrue(before.contentEquals(key.readBytes()))
        open()
        assertEquals(1, rows().size)
    }

    @Test
    fun deletingACategoryKeepsItsTransactions() = runBlocking {
        val id = corrections.add(Edit(1000, accountId = null, categoryId = 5, time = 1))
        database.books().save(Budget(5, 100000))
        corrections.deleteCategory(5)
        assertNull(row(id).transaction.categoryId)
        assertTrue(database.books().budgets().first().isEmpty())
        assertNull(database.books().categories().first().single { it.nameEn == "Phone and internet" }.parentId)
    }

    @Test
    fun aBackupOpensOnlyWithItsPassphraseAndReplacesWhatCameAfterIt() {
        message(purchase, "CA-Egypt")
        val file = File(context.dir, "copy.db")
        Backup(context).save(Uri.fromFile(file), "right 'passphrase'")
        assertTrue("SQLite format 3" !in file.readBytes().decodeToString())
        message(purchase.replace("245.50", "10.00"), "CA-Egypt", 60)
        assertEquals(2, rows().size)

        assertThrows(Backup.WrongPassphrase::class.java) { Backup(context).prepareRestore(Uri.fromFile(file), "wrong") }
        Backup(context).prepareRestore(Uri.fromFile(file), "right 'passphrase'")
        database.close()
        open()
        assertEquals(24550L, rows().single().transaction.amountMinor)
        assertTrue(File(context.dir, "daftar.db.before-restore").exists())
    }

    @Test
    fun aBackupMadeByItselfOpensWithThePassphraseThatIsStoredNowhere() {
        message(purchase, "CA-Egypt")
        val file = File(context.dir, "copy.db")
        assertThrows(IllegalStateException::class.java) { Backup(context).keptKey() }
        for (passphrase in listOf("right 'passphrase'", "عبارة مرور طويلة 😀")) {
            Backup(context).keepKey(Backup(context).keyFrom(passphrase))
            Backup(context).saveWithKey(Uri.fromFile(file), Backup(context).keptKey())
            assertTrue("SQLite format 3" !in file.readBytes().decodeToString())
            assertTrue(context.dir.listFiles()!!.none { passphrase in it.readBytes().decodeToString() })
            assertThrows(Backup.WrongPassphrase::class.java) { Backup(context).prepareRestore(Uri.fromFile(file), "wrong") }
            Backup(context).prepareRestore(Uri.fromFile(file), passphrase)
            database.close()
            open()
            assertEquals(24550L, rows().single().transaction.amountMinor)
        }
        Backup(context).forgetKey()
        assertThrows(IllegalStateException::class.java) { Backup(context).keptKey() }
    }

    @Test
    fun aBackupBringsBackDataWhoseKeyIsLost() {
        message(purchase, "CA-Egypt")
        val file = File(context.dir, "copy.db")
        Backup(context).save(Uri.fromFile(file), "passphrase")
        database.close()
        File(context.dir, "database.key").writeBytes(ByteArray(5))
        assertNotNull(runCatching { DaftarDatabase.open(context) }.exceptionOrNull())
        Backup(context).prepareRestore(Uri.fromFile(file), "passphrase")
        open()
        assertEquals(1, rows().size)
    }

    @Test
    fun lessCashIsOnlySpendingWhenTheUserSaysSo() = runBlocking {
        corrections.setCash(0, 100_000, isSpent = false)
        assertEquals(100_000L, cash().balanceMinor)
        corrections.setCash(100_000, 40_000, isSpent = false)
        assertEquals(40_000L, cash().balanceMinor)
        assertEquals(0, spent())
        corrections.setCash(40_000, 30_000, isSpent = true)
        assertEquals(30_000L, cash().balanceMinor)
        assertEquals(10_000, spent())
    }

    @Test
    fun answersInTheLedgerTeachTheClassifier() = runBlocking {
        val judge = Judge(database.ledger(), Classifier.load(InstrumentationRegistry.getInstrumentation().targetContext))
        val learning = Ledger(database, judge::forget, judge::looksLikePayment)
        fun advert(day: Int) = Captured(Source.SMS, "TestShop", "You paid less! Buy for EGP ${day}50.00 at TEST SHOP and get a gift, offer $day", null, start.plusSeconds(day * 86_400L))
        assertTrue(judge.looksLikePayment(advert(9).text))
        val asked = (1..6).mapNotNull { learning.record(advert(it)) }
        corrections.dismiss(asked)
        assertTrue(!judge.looksLikePayment(advert(9).text))
        corrections.restore(asked.first())
        corrections.restore(asked.last())
        assertTrue(judge.looksLikePayment(advert(9).text))
    }

    @Test
    fun takingBackWhichPaymentPaidABillKeepsWhatRepaysIt() = runBlocking {
        val day = LocalDate.of(2026, 3, 15)
        val bill = corrections.save(Bill(name = "Rent", amountMinor = 25000, firstDay = day.toEpochDay()))
        corrections.payBill(bill, day)
        val written = rows().single().transaction.id
        val back = corrections.add(Edit(10000, type = TransactionType.REFUND, accountId = null, time = start.toEpochMilli(), purchaseIds = setOf(written)))
        val heard = checkNotNull(message(purchase, "CA-Egypt", minute = 1))
        suspend fun repaid() = database.books().repayments().first().map { it.link }
        val undo = corrections.settleBill(bill, day, heard, isIt = true)
        assertEquals(listOf(Repayment(back, heard)), repaid())
        undo()
        assertEquals(listOf(Repayment(back, written)), repaid())
    }

    @Test
    fun aMoveBetweenOwnAccountsPaysNoBill() {
        for (isChecked in listOf(false, true)) {
            runBlocking { corrections.save(Bill(name = "TEST", amountMinor = 50000, firstDay = LocalDate.of(2026, 3, 15).toEpochDay())) }
            message("تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 500.50 جم إلى TEST رقم مرجعي 100000000001 يوم 03-15 الساعة 12:00", "BanK-AlAhly")
            assertEquals(1, runBlocking { database.books().plans().first().single().paid.size })
            if (isChecked) runBlocking {
                val mine = corrections.save(Account(name = "Mine", type = AccountType.BANK, currency = "EGP"))
                val guess = checkNotNull(message("You received EGP 500.00, paid by TEST", minute = 1))
                corrections.edit(guess, Edit(50000, type = TransactionType.INCOME, accountId = mine, time = row(guess).transaction.time))
            } else {
                message("Your card/account 2468 was credited by EGP500.00 on 15/03 12:01 - IPN transfer from TEST ref 0a1b2c3d. For details", "CA-Egypt", minute = 1)
            }
            assertEquals("checked: $isChecked", 1, rows().count { it.transaction.type == TransactionType.TRANSFER })
            assertEquals("checked: $isChecked", 0, runBlocking { database.books().plans().first().single().paid.size })
            database.clearAllTables()
        }
    }
}
