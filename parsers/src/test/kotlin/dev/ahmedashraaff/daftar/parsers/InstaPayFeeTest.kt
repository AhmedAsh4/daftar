package dev.ahmedashraaff.daftar.parsers

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class InstaPayFeeTest {

    private fun fee(total: String) = instaPayFee(total.toBigDecimal().movePointRight(2).longValueExact())

    @Test
    fun `a round amount with its fee is taken apart`() {
        val fees = mapOf(
            "50.50" to 50L, "1.50" to 50L, "500.50" to 50L, "750.75" to 75L, "1001.00" to 100L, "1501.50" to 150L, "2502.50" to 250L,
            "10010.00" to 1000L, "15015.00" to 1500L, "19519.50" to 1950L, "20020.00" to 2000L, "25020.00" to 2000L, "70020.00" to 2000L,
        )
        assertEquals(fees, fees.mapValues { (total) -> fee(total) })
    }

    @Test
    fun `a part of a piaster may be rounded either way`() {
        assertEquals(listOf(123L, 124L, 51L, 52L), listOf("1235.23", "1235.24", "515.51", "515.52").map { fee(it) })
    }

    @Test
    fun `what could be anything stays whole`() {
        val totals = listOf("0.50", "1.00", "50.00", "500.00", "123.95", "50.51", "50.25", "750.50", "1000.00", "1002.00", "2000.00", "1500.25", "20000.00", "20345.00", "25000.00", "100.10")
        assertEquals(emptyList<String>(), totals.filter { fee(it) != null })
    }

    @Test
    fun `every whole amount someone can send comes back, and its fee is what InstaPay takes`() {
        for (pounds in 1..70_000L) {
            val sent = pounds * 100
            val fee = Math.floorDiv(sent + 500, 1000L).coerceIn(50, 2000)
            val found = instaPayFee(sent + fee) ?: continue
            assertEquals(fee, found, "$pounds pounds")
        }
        // Nothing round is missed.
        assertEquals(emptyList<Long>(), (10..70_000L step 10).filter { pounds -> pounds < 20_000 || pounds % 100 == 0L }.filter { instaPayFee(it * 100 + (it / 10).coerceIn(50, 2000)) == null })
    }

    private val arrival = Instant.parse("2026-03-15T10:00:00Z")

    private fun read(sender: String, body: String, at: Instant = arrival) = readBankMessage(body, sender, at)!!.let { it.amountMinor to it.instaPayFeeMinor }

    @Test
    fun `transfers out of every bank that names them show their fee`() {
        val messages = listOf(
            "CA-Egypt" to "Your card/account 8765 was debited by EGP50.50 on 15/03 11:58 - IPN transfer to TEST P****** N*** ref 0a1b2c3d. For details check banki Mobile",
            "BanK-AlAhly" to "تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 50.50 جم إلى TEST P****** رقم مرجعي 100000000001 يوم 03-15 الساعة 11:45 للمزيد اتصل بـ 00000",
            "HDB t 19995" to "Dear Valued Customer, your IPN Transfer of EGP 50.50 with transaction no. FT00000FGHIJ on 2026-03-15 is done successfully, For any assistance, please call 00000.",
            "CIB" to "تم خصم مبلغ EGP \u061C50.50 من حساب ********1234 عبر شبكة المدفوعات اللحظية (IPN) بتاريخ 15-03-2026 11:30 إلى TEST PERSON برقم مرجعي 0a1b2c3d",
            "CIB" to "تم تنفيذ تحويل لحظي بمبلغ 50.50 جم من حسابك المنتهي بـ ****1234 برقم مرجعي 0a1b2c3d",
            "Mashreq NEO" to "قمت بتحويل لحظي من 5678  بمبلغ 50.50 جم عبر IPN يوم  15-03-2026 الساعة 11:36 رقم المعاملة 9f8e7d6c",
        )
        messages.forEach { (sender, body) -> assertEquals(5050L to 50L, read(sender, body), sender) }
    }

    @Test
    fun `money in, purchases, returned transfers and older transfers have none`() {
        val whole = 5050L to null
        assertEquals(whole, read("CA-Egypt", "Your card/account 8765 was credited by EGP50.50 on 15/03 11:58 - IPN transfer from TEST ref 1b2c3d4e. For details"))
        assertEquals(whole, read("CA-Egypt", "Your card/account 8765 was debited by EGP50.50 on 15/03 11:58 - IPN payment Mobile R******* ref 2c3d4e5f. For details"))
        assertEquals(whole, read("BanK-AlAhly", "تم خصم مبلغ 50.50 جم لحظيا باستخدام (شبكة المدفوعات اللحظية) من حسابكم رقم 8765 عند Mobile Recharge يوم 03-15 الساعة11:45 رقم مرجعي 1000000002"))
        assertEquals(whole, read("BanK-AlAhly", "تم رد تحويل لحظي لحسابكم رقم 8765 بمبلغ 50.50 جم رقم مرجعي 100000000001 يوم 03-15 الساعة 11:50"))
        assertEquals(whole, read("CIB", "تم تنفيذ عملية شراء لحظي من حسابك المنتهي بـ ****1234 بمبلغ 50.50 جم من TEST SHOP برقم مرجعي 0a1b2c3d"))
        assertEquals(whole, read("CA-Egypt", "خصم 50.50 جم  من حساب ***8765 فى 15/03 TEST CAFE الرصيد المتاح جم 1,920.00 يمكنك"))
        val before = "Your card/account 8765 was debited by EGP50.50 on 15/03 11:58 - IPN transfer to TEST ref 0a1b2c3d. For details"
        assertEquals(whole, read("CA-Egypt", before, Instant.parse("2025-03-15T10:00:00Z")))
    }

    @Test
    fun `a transfer whose total does not show a fee keeps it`() =
        assertNull(read("CA-Egypt", "Your card/account 8765 was debited by EGP1,250.00 on 15/03 11:58 - IPN transfer to TEST ref 0a1b2c3d. For details").second)
}
