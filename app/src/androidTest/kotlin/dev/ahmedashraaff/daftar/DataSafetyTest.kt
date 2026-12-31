package dev.ahmedashraaff.daftar

import android.content.ContextWrapper
import android.database.Cursor
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.DatabaseKey
import dev.ahmedashraaff.daftar.data.Source
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What must survive updates, backups and reading twice, on the real encrypted database. Every message is invented. */
@RunWith(AndroidJUnit4::class)
class DataSafetyTest {

    private val context = TestContext(InstrumentationRegistry.getInstrumentation().targetContext, "safety-test")
    private lateinit var database: DaftarDatabase
    private lateinit var ledger: Ledger
    private val start = Instant.parse("2026-03-15T10:00:00Z") // 12:00 in Cairo

    @Before
    fun open() {
        database = DaftarDatabase.open(context)
        ledger = Ledger(database) { "paid" in it }
    }

    @After
    fun close() = database.close()

    private fun sms(text: String, arrived: Instant, sent: Instant? = arrived, sender: String = "CA-Egypt", inboxId: Long? = null) =
        runBlocking { ledger.record(Captured(Source.SMS, sender, text, sent, arrived, inboxId)) }
    private fun spent(amount: String, left: String, day: Int = 15) = "خصم $amount جم  من حساب ***2468 فى $day/03 TEST MARKET الرصيد المتاح جم $left يمكنك"
    private fun ipn(change: String, clock: String, ref: String, day: Int = 15) = "Your card/account 2468 was $change on $day/03 $clock - IPN transfer ${if ("deb" in change) "to" else "from"} TEST ref $ref. For details"
    private fun balances() = runBlocking { database.books().accounts().first() }
    private fun balance(last4: String = "2468") = balances().single { it.account.last4 == last4 }.balanceMinor
    private fun rows() = runBlocking { database.books().allRows().first() }

    @Test
    fun aRestoredBackupGetsWhatAnUpdateDoes() {
        val settings = Settings(context)
        val kept = settings.lastVersion
        try {
            val file = File(context.dir, "copy.db")
            sms(spent("80.00", "920.00"), start)
            Backup(context).save(Uri.fromFile(file), "passphrase")
            settings.lastVersion = 8
            Backup(context).prepareRestore(Uri.fromFile(file), "passphrase")
            database.close(); open()
            assertEquals(0, Settings(context).lastVersion)
        } finally { settings.lastVersion = kept }
    }

    @Test
    fun theSameInboxWithOtherNumbersIsNotReadTwice() {
        sms(spent("80.00", "920.00"), start, sent = null, inboxId = 7)
        sms(spent("80.00", "920.00"), start, sent = null, inboxId = 99)
        assertEquals(1, rows().size)
    }

    @Test
    fun theReceiverAndTheScanAtOnceSaveOneMessage() = runBlocking {
        repeat(25) { n ->
            val at = start.plusSeconds(n * 600L)
            val live = Captured(Source.SMS, "CA-Egypt", spent("80.00", "920.00"), at, at.plusSeconds(3))
            val inbox = live.copy(arrivedAt = at.plusSeconds(4), inboxId = n + 1L)
            listOf(live, inbox, live, inbox).map { async(Dispatchers.IO) { ledger.record(it) } }.forEach { it.await() }
            assertEquals(n + 1, rows().size)
        }
    }

    @Test
    fun everyOldVersionKeepsItsRowsAndBalances() {
        for (version in 1..5) {
            database.close()
            context.dir.listFiles().orEmpty().filter { it.name.startsWith(DaftarDatabase.FILE_NAME) }.forEach { it.delete() }
            val schema = JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open("dev.ahmedashraaff.daftar.data.DaftarDatabase/$version.json").reader().readText()).getJSONObject("database")
            val before = SQLiteDatabase.openDatabase(
                context.getDatabasePath(DaftarDatabase.FILE_NAME).path, DatabaseKey.loadOrCreate(context, databaseExists = false), null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null, null,
            ).use { old ->
                val tables = (0 until schema.getJSONArray("entities").length()).map { schema.getJSONArray("entities").getJSONObject(it) }
                for (table in tables) {
                    val name = table.getString("tableName")
                    old.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                    table.optJSONArray("indices")?.let { all -> (0 until all.length()).forEach { old.execSQL(all.getJSONObject(it).getString("createSql").replace("\${TABLE_NAME}", name)) } }
                }
                schema.getJSONArray("setupQueries").let { all -> (0 until all.length()).forEach { old.execSQL(all.getString(it)) } }
                fun add(table: String, vararg given: Pair<String, Any?>) {
                    val fields = tables.firstOrNull { it.getString("tableName") == table }?.getJSONArray("fields") ?: return
                    val row = (0 until fields.length()).map { fields.getJSONObject(it) }.associate { field ->
                        val column = field.getString("columnName")
                        column to (given.toMap()[column] ?: if (!field.optBoolean("notNull")) null else if (field.getString("affinity") == "TEXT") "" else 0)
                    }
                    old.execSQL("INSERT INTO $table (${row.keys.joinToString()}) VALUES (${row.keys.joinToString { "?" }})", row.values.toTypedArray())
                }
                val t = start.toEpochMilli()
                add("categories", "id" to 1, "nameEn" to "Food", "nameAr" to "أكل", "icon" to "x")
                add("accounts", "id" to 1, "type" to "CASH", "currency" to "EGP", "openingBalanceMinor" to 7000, "openingAt" to t - 9)
                add("accounts", "id" to 2, "name" to "CA", "type" to "BANK", "currency" to "EGP", "last4" to "2468", "reportedBalanceMinor" to 92000, "reportedBalanceAt" to t)
                add("accounts", "id" to 3, "name" to "Card", "type" to "CARD", "currency" to "EGP", "last4" to "4321")
                add("accounts", "id" to 4, "name" to "Dollars", "type" to "BANK", "currency" to "USD", "openingBalanceMinor" to 10000, "openingAt" to 1)
                add("account_links", "accountId" to 2, "name" to "CA", "last4" to "2468")
                add("currency_rates", "currency" to "USD", "egpRateMicros" to 48_123_456, "updatedAt" to t)
                add("transactions", "id" to 1, "accountId" to 2, "amountMinor" to 8000, "currency" to "EGP", "type" to "EXPENSE", "merchant" to "TEST", "categoryId" to 1, "time" to t, "state" to "CONFIRMED", "isCardPurchase" to 1)
                add("transactions", "id" to 2, "accountId" to 2, "amountMinor" to 5050, "currency" to "EGP", "type" to "EXPENSE", "merchant" to "SOMEONE", "time" to t + 60_000, "state" to "UNREVIEWED")
                add("transactions", "id" to 3, "accountId" to 2, "otherAccountId" to 1, "amountMinor" to 20000, "currency" to "EGP", "type" to "TRANSFER", "time" to t + 120_000, "state" to "CONFIRMED")
                add("transactions", "id" to 4, "accountId" to 2, "amountMinor" to 3000, "currency" to "EGP", "type" to "REFUND", "time" to t + 180_000, "state" to "CONFIRMED")
                add("transactions", "id" to 5, "accountId" to 4, "amountMinor" to 1999, "currency" to "USD", "egpRateMicros" to 47_500_000, "type" to "EXPENSE", "time" to t, "state" to "CONFIRMED")
                add("transactions", "id" to 6, "accountId" to 2, "amountMinor" to 8000, "currency" to "EGP", "type" to "EXPENSE", "time" to t + 5, "state" to "NEEDS_CHECK", "duplicateOfId" to 1)
                add("transactions", "id" to 7, "accountId" to 2, "amountMinor" to 999, "currency" to "EGP", "type" to "EXPENSE", "time" to t + 6, "state" to "DISMISSED")
                add("transactions", "id" to 8, "amountMinor" to 1234, "currency" to "EGP", "type" to "INCOME", "time" to t + 7, "state" to "CONFIRMED")
                add("messages", "id" to 1, "source" to "SMS", "sender" to "CA-Egypt", "text" to spent("80.00", "920.00"), "sentAt" to t, "arrivedAt" to t, "transactionTime" to t, "transactionId" to 1, "isMoneyOut" to 1, "outcome" to "RECORDED")
                add("messages", "id" to 2, "source" to "SMS", "sender" to "CA-Egypt", "text" to ipn("debited by EGP50.50", "12:01", "0a1b2c3d"), "arrivedAt" to t + 60_000, "transactionTime" to t + 60_000, "transactionId" to 2, "isMoneyOut" to 1, "outcome" to "RECORDED")
                add("repayments", "refundId" to 4, "purchaseId" to 1)
                add("bills", "id" to 1, "name" to "Rent", "amountMinor" to 50000, "currency" to "EGP", "accountId" to 2, "every" to "MONTH", "firstDay" to 20500, "onDay" to "ASK")
                add("bill_payments", "billId" to 1, "day" to 20500, "transactionId" to 1)
                old.version = version
                dump(tables.map { it.getString("tableName") }) { sql -> old.rawQuery(sql, null) }
            }
            open()
            val now = database.openHelper.writableDatabase
            fun query(sql: String) = now.query(sql)
            query("PRAGMA foreign_key_check").use { assertEquals("version $version", 0, it.count) }
            query("PRAGMA integrity_check").use { it.moveToFirst(); assertEquals("ok", it.getString(0)) }
            val after = dump(before.keys.filter { it != "installments" }, ::query)
            for ((table, rows) in after) {
                assertEquals("version $version, $table", before.getValue(table).size, rows.size)
                before.getValue(table).zip(rows).forEach { (old, new) -> assertEquals("version $version, $table", old, new.filterKeys { it in old }) }
            }
            assertEquals("version $version", 92000L - 5050 - 20000 + 3000, balance())
            assertEquals("version $version", 27000L, balances().single { it.account.type == AccountType.CASH }.balanceMinor)
            assertEquals("version $version", 8001L, balances().single { it.account.name == "Dollars" }.balanceMinor)
        }
    }

    private fun dump(tables: List<String>, query: (String) -> Cursor) = tables.associateWith { table ->
        query("SELECT * FROM $table ORDER BY rowid").use { all -> buildList { while (all.moveToNext()) add(all.columnNames.indices.associate { all.getColumnName(it) to all.getString(it) }) } }
    }

    /** With the key of the current data still there, and lost. */
    @Test
    fun aRestoreStoppedAtAnyStepIsFinishedTheNextTime() {
        class Stop : RuntimeException()
        fun stopsAt(prefs: String) = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) = if (name == prefs) throw Stop() else super.getSharedPreferences(name, mode)
        }
        val live = context.getDatabasePath(DaftarDatabase.FILE_NAME)
        fun safety(end: String) = File(live.path + ".before-restore" + end)
        val steps: List<Pair<String, () -> Unit>> = listOf(
            "nothing done" to {},
            "first file aside" to { live.renameTo(safety("")) },
            "all files aside" to { listOf("", "-wal", "-shm").forEach { File(live.path + it).renameTo(safety(it)) } },
            "key swapped" to { assertThrows(Stop::class.java) { Backup.finishRestore(stopsAt("capture"), live) } },
            "scan forgotten" to { assertThrows(Stop::class.java) { Backup.finishRestore(stopsAt("settings"), live) } },
        )
        for (isKeyLost in listOf(false, true)) for ((name, stop) in steps) {
            database.clearAllTables()
            sms(spent("80.00", "920.00"), start)
            val copy = Uri.fromFile(File(context.dir, "copy.db"))
            Backup(context).save(copy, "passphrase")
            sms(spent("20.00", "900.00"), start.plusSeconds(600))
            database.close()
            if (isKeyLost) assertTrue(File(context.dir, "database.key").delete())
            Backup(context).prepareRestore(copy, "passphrase")
            stop()
            open()
            assertEquals("$name, key lost: $isKeyLost", 1, rows().size)
            assertTrue("$name keeps the old data", safety("").length() > 0)
            assertFalse(Backup.isRestoreWaiting(context))
        }
    }
}
