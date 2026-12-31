package dev.ahmedashraaff.daftar

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Source
import java.time.Instant
import java.time.ZoneId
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
}
