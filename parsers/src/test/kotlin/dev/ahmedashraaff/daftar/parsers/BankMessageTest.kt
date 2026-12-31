package dev.ahmedashraaff.daftar.parsers

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Wording is real; every name, merchant, amount, date, card digit and reference is invented. */
class BankMessageTest {

    private val arrival = cairo(2026, 3, 15, 12, 0)

    private fun cairo(y: Int, mo: Int, d: Int, h: Int, mi: Int): Instant =
        LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.of("Africa/Cairo")).toInstant()

    private fun ca(body: String) = readBankMessage(body, "CA-Egypt", arrival)
    private fun nbe(body: String) = readBankMessage(body, "BanK-AlAhly", arrival)

    private fun BankTransaction?.summary() =
        this?.let { listOf(kind, amountMinor, currency, accountLast4, isCreditCard, merchant, reference) }

    // Crédit Agricole Egypt

    @Test
    fun `credit card purchase is an expense and the available limit is not a balance`() {
        val read = ca("خصم 245.50 جم  من بطاقة ***4321 في 15/03 TEST MARKET  - CAIRO  الرصيد المتاح جم 9,754.50 يمكنك متابعة معاملات بطاقتك من خلال banki Mobile")
        assertEquals("EGP", read?.accountCurrency)
        assertEquals(listOf(Kind.EXPENSE, 24550L, "EGP", "4321", true, "TEST MARKET - CAIRO", null), read.summary())
        assertNull(read!!.balanceMinor)
        assertEquals(975450L, read.availableCreditMinor)
        assertEquals(arrival, read.occurredAt)
    }

    @Test
    fun `account purchase keeps the balance`() {
        val read = ca("خصم 80.00 جم  من حساب ***8765 فى 15/03 TEST CAFE   00001  Z الرصيد المتاح جم 1,920.00 يمكنك متابعة معاملات بطاقتك من خلال banki Mobile")
        assertEquals(listOf(Kind.EXPENSE, 8000L, "EGP", "8765", false, "TEST CAFE 00001 Z", null), read.summary())
        assertEquals(192000L, read!!.balanceMinor)
        assertNull(read.availableCreditMinor)
    }

    @Test
    fun `ATM withdrawal is not spending`() {
        val read = ca("تم خصم 1500.00 جم من حساب ***8765 يوم 15/03  - سحب banki ATM  يمكنك متابعة معاملات بطاقتك من خلال banki Mobile الرصيد المتاح جم 420.00")
        assertEquals(listOf(Kind.CASH_WITHDRAWAL, 150000L, "EGP", "8765", false, "banki ATM", null), read.summary())
    }

    @Test
    fun `money paid into the credit card is a transfer, never income`() {
        val read = ca("أضيف 3000.00 جم إلى بطاقتك ***4321 يوم 15/03 11:20 - خدمات الكترونية")
        assertEquals(listOf(Kind.TRANSFER_IN, 300000L, "EGP", "4321", true, "خدمات الكترونية", null), read.summary())
        assertEquals(cairo(2026, 3, 15, 11, 20), read!!.occurredAt)
    }

    @Test
    fun `salary, dollars, branch debit and alert fee`() {
        assertEquals(
            listOf(Kind.INCOME, 1200000L, "EGP", "8765", false, "تحويل مرتبات", null),
            ca("تم اضافة 12000.00 جم إلى حساب ***8765 يوم 15/03 09:00  - تحويل مرتبات").summary(),
        )
        assertEquals(
            listOf(Kind.EXPENSE, 10000L, "USD", "2468", false, "banki Mobile", null),
            ca("خصم 100.00 دولار  من حساب  ***2468  فى  15/03 11:00 - banki Mobile").summary(),
        )
        assertEquals(
            listOf(Kind.EXPENSE, 700000L, "EGP", "8765", false, "من خلال فرع", null),
            ca("تم خصم 7000.00 جم من حساب ***8765 يوم 15/03 11:00  - من خلال فرع").summary(),
        )
        assertEquals(
            listOf(Kind.EXPENSE, 250L, "EGP", "8765", false, "رسوم خدمة رسائل التنبيه", null),
            ca("خصم 2.50 جم  من حساب ***8765 في  15/03 رسوم خدمة رسائل التنبيه").summary(),
        )
    }

    @Test
    fun `IPN transfers and payments keep the reference`() {
        assertEquals(
            listOf(Kind.EXPENSE, 125000L, "EGP", "8765", false, "TEST P****** N***", "0a1b2c3d"),
            ca("Your card/account 8765 was debited by EGP1,250.00 on 15/03 11:58 - IPN transfer to TEST P****** N*** ref 0a1b2c3d. For details check banki Mobile").summary(),
        )
        assertEquals(
            listOf(Kind.INCOME, 5000L, "EGP", "8765", false, "تجربة ا***", "1b2c3d4e"),
            ca("Your card/account 8765 was credited by EGP50.00 on 15/03 11:58 - IPN transfer from تجربة ا*** ref 1b2c3d4e. For details check banki Mobile").summary(),
        )
        assertEquals(
            listOf(Kind.EXPENSE, 1500L, "EGP", "8765", false, "Mobile R*******", "2c3d4e5f"),
            ca("Your card/account 8765 was debited by EGP15.00 on 15/03 11:58 - IPN payment Mobile R******* ref 2c3d4e5f. For details check banki Mobile").summary(),
        )
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "لم يتم خصم 300.00 جم من  بطاقه  ***4321 -15/03 - TEST SHOP عطل فنى-يرجى المحاوله لاحقا",
            "تم رفض معاملة 300.00 من بطاقه ***4321 فى 15/03 11:00- TEST SHOP لتخطي حد الاستخدام المسموح",
            "تم رفض معاملة300.00 جم من بطاقه ***4321 - 15/03 11:00–رقم سرى غيرصحيح",
            "يرجى سداد 500.00 جم كحد ادنى من9000.00جم مديونية الشهر لبطاقة4321 قبل25-03للمزيد ادخل على بنكي موبايل تجاهل الرسالة فى حالة السداد",
            "Please use the below code 000000 to confirm a payment of EGP 300.00",
        ],
    )
    fun `Crédit Agricole messages where no money moved`(body: String) = assertNull(ca(body))

    // National Bank of Egypt: shapes added to the copied parser

    @Test
    fun `instant transfer out uses month-day dates`() {
        val read = nbe("تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 640.00 جم إلى TEST P****** رقم مرجعي 100000000001 يوم 03-15 الساعة 11:45 للمزيد اتصل بـ 00000")
        assertEquals(listOf(Kind.EXPENSE, 64000L, "EGP", "8765", false, "TEST P******", "100000000001"), read.summary())
        assertEquals(cairo(2026, 3, 15, 11, 45), read!!.occurredAt)
    }

    @Test
    fun `instant payment with either reference label`() {
        for (label in listOf("رقم مرجعي", "مرجع التاجر")) {
            assertEquals(
                listOf(Kind.EXPENSE, 2600L, "EGP", "8765", false, "Mobile Recharge", "1000000002"),
                nbe("تم خصم مبلغ 26.00 جم لحظيا باستخدام (شبكة المدفوعات اللحظية) من حسابكم رقم 8765 عند Mobile Recharge يوم 03-15 الساعة11:45 $label 1000000002 للمزيد اتصل بـ 00000.").summary(),
            )
        }
    }

    @Test
    fun `returned transfer and card refund are refunds, not income`() {
        assertEquals(
            listOf(Kind.REFUND, 64000L, "EGP", "8765", false, null, "100000000001"),
            nbe("تم رد تحويل لحظي لحسابكم رقم 8765 بمبلغ 640.00 جم رقم مرجعي 100000000001 يوم 03-15 الساعة 11:50 للمزيد اتصل بـ 00000").summary(),
        )
        assertEquals(
            listOf(Kind.REFUND, 9900L, "EGP", "4321", false, "TEST SHOP GIZ", null),
            nbe("تم رد مبلغ 99.00EGP لبطاقه الخصم المباشر رقم 4321 الساعه 11:50 يوم 15/03 الذي تم خصمه من TEST SHOP GIZ").summary(),
        )
    }

    @Test
    fun `card message without the word at, glued digits and a balance under one pound`() {
        val read = nbe("تم خصم 120 EGP من بطاقة الخصم المباشر رقم4321 TEST SHOP C يوم15/03/26 الساعة114500 المتاح.75EGP  للمزيد اتصل ب 00000")
        assertEquals(listOf(Kind.EXPENSE, 12000L, "EGP", "4321", false, "TEST SHOP C", null), read.summary())
        assertEquals(75L, read!!.balanceMinor)
        assertEquals(cairo(2026, 3, 15, 11, 45), read.occurredAt)
    }

    @Test
    fun `NBE ATM purchase text is a withdrawal`() {
        val read = nbe("تم خصم 500.00EGP من بطاقة الخصم المباشر رقم 4321 عند NBE ATM000 يوم 15/03 الساعه 11:45 المتاح 100.00 للمزيد إتصل ب 00000")
        assertEquals(Kind.CASH_WITHDRAWAL, read!!.kind)
    }

    // Housing & Development Bank and Egypt Post

    @Test
    fun `HDB instant transfers never name the account`() {
        fun hdb(body: String) = readBankMessage(body, "HDB t 19995", arrival).summary()
        assertEquals(
            listOf(Kind.INCOME, 75050L, "EGP", "", false, "TEST PERSON", "FT00000ABCDE"),
            hdb("Dear Valued Customer, you have received an IPN Transfer of EGP 750.50 from TEST PERSON with transaction no. FT00000ABCDE on 2026-03-15. Should you require further information, please call 00000."),
        )
        assertEquals(
            listOf(Kind.EXPENSE, 200000L, "EGP", "", false, null, "FT00000FGHIJ"),
            hdb("Dear Valued Customer, your IPN Transfer of EGP 2,000.00 with transaction no. FT00000FGHIJ on 2026-03-15 is done successfully, For any assistance, please call 00000. T and C’s applied."),
        )
    }

    @Test
    fun `Egypt Post purchases with and without a balance, and in dollars`() {
        fun post(body: String) = readBankMessage(body, "EGYPT POST", arrival)
        val read = post("تم خصم 79EGP من البطاقة رقم 4321 عند TEST Prime EG يوم 15-03 الساعة 11:45 المتاح 20.50 جم للمزيد اتصل ب 00000")
        assertEquals(listOf(Kind.EXPENSE, 7900L, "EGP", "4321", false, "TEST Prime EG", null), read.summary())
        assertEquals(2050L, read!!.balanceMinor)
        assertEquals(cairo(2026, 3, 15, 11, 45), read.occurredAt)
        assertEquals(
            listOf(Kind.EXPENSE, 1250L, "USD", "4321", false, "TEST *SHOP", null),
            post("تم خصم 12.5USD من بطاقة الخصم المباشر رقم 4321 عند TEST *SHOP يوم 15-03 الساعة 11:45 للمزيد اتصل ب 00000").summary(),
        )
        assertNull(post("برنامج WIN من البريد المصري - لقد تم إضافة 10 وين في محفظتك بنجاح."))
    }

    // Shared rules

    @Test
    fun `a merchant that merely starts with ATM is spending`() {
        val read = nbe("تم خصم 80.00EGP من بطاقة الخصم المباشر رقم 4321 عند ATMOSPHERE CAFE يوم 15/03 الساعه 11:45 المتاح 100.00")
        assertEquals(Kind.EXPENSE, read!!.kind)
    }

    @Test
    fun `a date without a clock keeps late messages on their own day`() {
        assertEquals(cairo(2026, 3, 31, 23, 59), transactionTime("في 31/03 TEST", cairo(2026, 4, 1, 0, 3)))
        assertEquals(arrival, transactionTime("في 15/03 TEST", arrival))
        assertEquals(arrival, transactionTime("في 16/03 TEST", arrival))
    }

    @Test
    fun `a huge message is not read`() =
        assertNull(ca("خصم 80.00 جم  من حساب ***8765 فى 15/03 TEST الرصيد المتاح جم 1,920.00" + " ".repeat(5000)))

    @Test
    fun `a year is inferred across new year`() {
        val justAfterMidnight = cairo(2027, 1, 1, 0, 3)
        assertEquals(cairo(2026, 12, 31, 23, 58), transactionTime("يوم 12-31 الساعة 23:58", justAfterMidnight))
        assertEquals(cairo(2026, 12, 31, 23, 58), transactionTime("on 31/12 23:58", justAfterMidnight))
    }

    @Test
    fun `an implausible or missing time falls back to arrival`() {
        assertEquals(arrival, transactionTime("on 01/01 10:00", arrival))
        assertEquals(arrival, transactionTime("في 15/03 TEST", arrival))
        assertEquals(arrival, transactionTime("on 45/13 10:00", arrival))
    }

    @Test
    fun `only payments at a merchant by card count as card purchases`() {
        assertEquals(true, ca("خصم 80.00 جم  من حساب ***8765 فى 15/03 TEST CAFE الرصيد المتاح جم 1,920.00 يمكنك")!!.isCardPurchase)
        assertEquals(true, nbe("تم خصم 80.00EGP من بطاقة الخصم المباشر رقم 4321 عند TEST CAFE يوم 15/03 الساعه 11:45 المتاح 100.00")!!.isCardPurchase)
        assertEquals(false, ca("Your card/account 8765 was debited by EGP15.00 on 15/03 11:58 - IPN transfer to TEST ref 2c3d4e5f. For")!!.isCardPurchase)
        assertEquals(false, ca("أضيف 3000.00 جم إلى بطاقتك ***4321 يوم 15/03 11:20 - خدمات الكترونية")!!.isCardPurchase)
    }

    @Test
    fun `unknown senders are not read`() =
        assertNull(readBankMessage("تم خصم 10.00EGP", "01000000000", arrival))

    /** Summer time ends in the night after 29 October 2026, so the hour from 23:00 comes again. */
    @Test
    fun `an hour that comes twice is the one the message came in`() {
        for (time in listOf("2026-10-29T20:30:00Z", "2026-10-29T21:30:00Z").map(Instant::parse)) {
            assertEquals(time, transactionTime("on 29/10 23:30", time.plusSeconds(20)))
        }
    }
}
