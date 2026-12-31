package dev.ahmedashraaff.daftar

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Source
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
}
