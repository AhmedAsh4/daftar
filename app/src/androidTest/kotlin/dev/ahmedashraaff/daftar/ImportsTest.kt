package dev.ahmedashraaff.daftar

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.BillBook
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.FileCategory
import dev.ahmedashraaff.daftar.data.FilePayment
import dev.ahmedashraaff.daftar.data.FileSource
import dev.ahmedashraaff.daftar.data.ImportChoices
import dev.ahmedashraaff.daftar.data.Imports
import dev.ahmedashraaff.daftar.data.PaymentFile
import dev.ahmedashraaff.daftar.data.Repeat
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.data.Target
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.exportedFile
import dev.ahmedashraaff.daftar.data.inItsZone
import dev.ahmedashraaff.daftar.data.readCsv
import dev.ahmedashraaff.daftar.data.readPaymentFile
import dev.ahmedashraaff.daftar.data.writeCsv
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Adding a file and taking it back, on the real encrypted database. Every payment and message is invented. */
@RunWith(AndroidJUnit4::class)
class ImportsTest {

    private val context = TestContext(InstrumentationRegistry.getInstrumentation().targetContext, "imports-test")
    private lateinit var database: DaftarDatabase
    private lateinit var ledger: Ledger
    private lateinit var imports: Imports
    private val start = Instant.parse("2026-03-15T10:00:00Z")
    private val purchase = "خصم 245.50 جم  من بطاقة ***4321 في 15/03 TEST MARKET الرصيد المتاح جم 9,754.50 يمكنك متابعة"

    @Before
    fun open() {
        database = DaftarDatabase.open(context)
        ledger = Ledger(database) { "paid" in it }
        // The app's own settings are left alone.
        val apart = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("imports-test", mode)
        }
        apart.getSharedPreferences("", Context.MODE_PRIVATE).edit().clear().commit()
        imports = Imports(database, Settings(apart))
    }

    private val corrections get() = Corrections(database)
    private fun day(offset: Long) = start.plusSeconds(offset * 86_400).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    @After
    fun close() = database.close()

    private fun sms(text: String, sent: Instant = start) = runBlocking { ledger.record(Captured(Source.SMS, "CA-Egypt", text, sent, sent.plusSeconds(3))) }
    private fun rows() = runBlocking { database.books().allRows() }
    private fun messagesOf(row: TransactionRow) = runBlocking { database.books().messages(row.transaction.id).first().size }
    private fun accounts() = runBlocking { database.books().accounts().first() }

    private fun payment(
        day: Long, amount: Long = 5000, type: TransactionType = TransactionType.EXPENSE, account: String? = "Cash", other: String? = null, category: FileCategory? = groceries,
    ) = FilePayment(account, other, category, amount, "EGP", null, type, "TEST SHOP", start.plusSeconds(day * 86_400).toEpochMilli())

    private val groceries = FileCategory("Groceries", 1)
    private fun wallet(vararg payments: FilePayment) = PaymentFile(FileSource.WALLET, payments.toList())
    private fun choices(vararg accounts: Pair<String, Target>) = ImportChoices(mapOf(*accounts), mapOf(groceries to 1L))
    private fun add(file: PaymentFile, choices: ImportChoices) = runBlocking { imports.add(file, choices) }

    @Test
    fun olderPaymentsComeInWithoutTouchingABalanceAndGoAgain() {
        sms(purchase)
        val before = accounts().map { it.balanceMinor }
        val file = wallet(payment(-3), payment(-2), payment(-1, 2000, TransactionType.REFUND), payment(-1, 90000, TransactionType.INCOME, category = null), payment(0), payment(5))
        val import = add(file, choices("Cash" to Target.None))!!
        assertEquals(4, import.count)
        assertEquals(before, accounts().map { it.balanceMinor })
        val added = rows().filter { it.transaction.id in import }
        assertEquals(setOf(TransactionState.CONFIRMED), added.map { it.transaction.state }.toSet())
        assertEquals(
            listOf(Triple(TransactionType.EXPENSE, 5000L, 1L), Triple(TransactionType.EXPENSE, 5000L, 1L), Triple(TransactionType.REFUND, 2000L, 1L), Triple(TransactionType.INCOME, 90000L, null)),
            added.map { it.transaction }.sortedBy { it.id }.map { Triple(it.type, it.amountMinor, it.categoryId) },
        )

        assertNull("The same file again has nothing new", add(file, choices("Cash" to Target.None)))
        assertEquals(listOf(import), imports.all)
        runBlocking { imports.remove(import) }
        assertEquals(1, rows().size)
        assertTrue(imports.all.isEmpty())
    }

    @Test
    fun anotherImportStaysWhenOneIsRemoved() {
        val none = choices("Cash" to Target.None)
        val first = add(wallet(payment(-9)), none)!!
        val second = add(wallet(payment(-9), payment(-8)), none)!!
        assertEquals(1, second.count)
        runBlocking { imports.remove(first) }
        assertEquals(listOf(second.firstId), rows().map { it.transaction.id })
        // What was removed can be added again, and gets numbers of its own.
        val again = add(wallet(payment(-9)), none)!!
        assertTrue(again.firstId > second.lastId)
    }

    @Test
    fun aNewAccountHoldsWhatItsPaymentsAddUpTo() {
        val file = wallet(
            payment(-5, 100_000, TransactionType.INCOME, "TEST BANK", category = null), payment(-4, 30_000, account = "TEST BANK"),
            payment(-3, 20_000, TransactionType.TRANSFER, "TEST BANK", "Pocket", category = null), payment(-2, 5_000, account = "Pocket"),
        )
        val import = add(file, choices("TEST BANK" to Target.New, "Pocket" to Target.New))!!
        val made = accounts().filter { it.account.id in import.accountIds }
        assertEquals(mapOf("TEST BANK" to 50_000L, "Pocket" to 15_000L), made.associate { it.account.name to it.account.openingBalanceMinor })
        runBlocking { imports.remove(import) }
        assertTrue(rows().isEmpty())
        assertTrue(accounts().none { it.account.id in import.accountIds })
    }

    @Test
    fun aPaymentThatAMessageJoinedStays() {
        val import = add(wallet(payment(-2), payment(-1)), choices("Cash" to Target.None))!!
        sms(purchase)
        val message = rows().first { messagesOf(it) == 1 }.transaction.id
        runBlocking {
            database.openHelper.writableDatabase.execSQL("UPDATE messages SET transactionId = ${import.firstId} WHERE transactionId = $message")
            imports.remove(import)
        }
        assertEquals(setOf(import.firstId, message), rows().map { it.transaction.id }.toSet())
    }

    @Test
    fun anImportLeavesBillsAlone() = runBlocking {
        val bills = BillBook(database.ledger())
        val rent = corrections.save(Bill(name = "TEST SHOP", amountMinor = 5000, firstDay = day(-9)))
        add(wallet(payment(-9), payment(-8)), choices("Cash" to Target.None))
        assertTrue(bills.plans().single().paid.isEmpty())
        assertEquals(rent, bills.plans().single().bill.id)
    }

    @Test
    fun removingAnImportKeepsItsBillsAndPaybacksSound() = runBlocking {
        val books = database.books()
        val import = add(wallet(payment(-40, account = "TEST BANK"), payment(-10, account = "TEST BANK")), choices("TEST BANK" to Target.New))!!
        val bill = corrections.repeat(listOf(import.lastId, import.firstId), Repeat.MONTH)!!
        val next = BillBook(database.ledger()).plans().single().next
        val payback = corrections.add(
            Edit(2000, type = TransactionType.REFUND, accountId = null, time = start.toEpochMilli(), purchaseIds = setOf(import.lastId)),
        )
        assertEquals(1, books.repayments().first().size)

        imports.remove(import)
        assertEquals(listOf(payback), rows().map { it.transaction.id })
        assertTrue(books.repayments().first().isEmpty())
        val plan = BillBook(database.ledger()).plans().single()
        assertEquals(bill, plan.bill.id)
        assertEquals("What was paid is not asked for again", next, plan.next)
        assertNotNull("The bill keeps its account", plan.bill.accountId)
    }

    @Test
    fun itsOwnFileAddsNothingOnAPhoneInAnotherTimeZone() {
        sms(purchase)
        add(wallet(payment(-200), payment(-100), payment(-1)), choices("Cash" to Target.None))
        val text = exportedFile(rows(), "Cash", { it.nameEn })
        // As versions before 1.1.0 wrote it.
        val older = writeCsv(readCsv(text).map { it.dropLast(1) })
        val before = rows()
        val own = runBlocking { imports.ownRecord() }
        for (zone in listOf("Asia/Dubai", "America/New_York")) for (one in listOf(text, older)) {
            val file = readPaymentFile(one, ZoneId.of(zone))!!.inItsZone(own)
            assertNull(zone, add(file, ImportChoices(emptyMap(), file.categories.associate { it.first to 1L }, isAll = true)))
        }
        assertEquals(before, rows())
    }

    @Test
    fun itsOwnFileBringsBackWhatWasRemoved() {
        sms(purchase)
        add(wallet(payment(-2), payment(-1)), choices("Cash" to Target.None))
        val text = exportedFile(rows(), "Cash", { it.nameEn })
        val before = rows().map { it.transaction.copy(id = 0) }.toSet()
        val file = readPaymentFile(text)!!
        val back = ImportChoices(emptyMap(), file.categories.associate { it.first to 1L })
        assertNull(add(file, back))
        runBlocking { imports.remove(imports.all.single()) }
        assertNotNull(add(file, back))
        assertEquals(before, rows().map { it.transaction.copy(id = 0) }.toSet())
    }
}
