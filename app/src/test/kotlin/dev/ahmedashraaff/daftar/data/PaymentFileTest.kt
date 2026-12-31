package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** The columns are the real ones. Every line is invented. */
class PaymentFileTest {

    private val cairo = ZoneId.of("Africa/Cairo")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(cairo).toInstant().toEpochMilli()

    private val header = "account;category;currency;amount;ref_currency_amount;type;payment_type;payment_type_local;note;date;" +
        "gps_latitude;gps_longitude;gps_accuracy_in_meters;warranty_in_month;transfer;payee;labels;envelope_id;custom_category"

    private fun line(
        category: String, amount: String, type: String, number: Int, account: String = "Cash", currency: String = "EGP", reference: String = amount,
        note: String = "", date: String = "2026-02-03 14:05:09", isTransfer: Boolean = false, payee: String = "", isOwn: Boolean = false,
    ) = "$account;$category;$currency;$amount;$reference;$type;CASH;Cash;$note;$date;;;;0;$isTransfer;$payee;;$number;$isOwn"

    private fun read(vararg lines: String) = readPaymentFile((listOf(header) + lines).joinToString("\n"), cairo)!!

    @Test
    fun `spending from Wallet keeps its amount, time, shop and category`() {
        val file = read(line("Groceries", "-245.50", "Expenses", 1000, note = "TEST MARKET"))
        assertEquals(FileSource.WALLET, file.source)
        assertEquals(
            FilePayment("Cash", null, FileCategory("Groceries", 1), 24550, "EGP", null, TransactionType.EXPENSE, "TEST MARKET", at("2026-02-03T14:05:09")),
            file.payments.single(),
        )
        assertEquals(listOf("Cash"), file.accounts)
        assertEquals(0, file.unreadable)
    }

    @Test
    fun `money in is income, or money back when its category is one for spending`() {
        val (wage, back) = read(
            line("Wage, invoices", "9000.00", "Income", 10000, date = "2026-02-01 09:00:00"),
            line("Groceries", "40.00", "Income", 1000, date = "2026-02-02 09:00:00"),
        ).payments
        assertEquals(TransactionType.INCOME to null, wage.type to wage.category)
        assertEquals(TransactionType.REFUND to FileCategory("Groceries", 1), back.type to back.category)
    }

    @Test
    fun `a category is known by its number in any language, and one of the user's own only by its name`() {
        val (known, own) = read(line("بقالة", "-10", "مصروف", 1000), line("Camel rides", "-20", "مصروف", 1000, isOwn = true)).payments
        assertEquals(FileCategory("بقالة", 1), known.category)
        assertEquals(FileCategory("Camel rides", null), own.category)
    }

    @Test
    fun `the website's file has no signs, no numbers and its time in UTC`() {
        val text = """
            account,category,currency,amount,ref_currency_amount,type,payment_type,note,date,transfer,payee,labels,gps_latitude
            Cash,"Bar, cafe",EGP,60.00,60.00,Expense,Cash,,2026-02-03T12:05:09.000Z,false,TEST CAFE,,
            Cash,"Wage, invoices",EGP,9000.00,9000.00,Income,Cash,,2026-02-04T12:00:00.000Z,false,,,
        """.trimIndent()
        val (spent, wage) = readPaymentFile(text, cairo)!!.payments
        assertEquals(FilePayment("Cash", null, FileCategory("Bar, cafe", 2), 6000, "EGP", null, TransactionType.EXPENSE, "TEST CAFE", at("2026-02-03T14:05:09")), spent)
        assertEquals(TransactionType.INCOME, wage.type)
    }

    @Test
    fun `a transfer is two lines in Wallet and one here`() {
        val file = read(
            line("Transfer, withdraw", "-500", "Expenses", 20001, account = "Bank", isTransfer = true),
            line("Transfer, withdraw", "500", "Income", 20001, isTransfer = true),
            line("Transfer, withdraw", "-70", "Expenses", 20001, account = "Bank", isTransfer = true, date = "2026-02-05 10:00:00"),
        )
        assertEquals(
            listOf(Triple("Bank", "Cash", 50000L), Triple("Bank", null, 7000L)),
            file.payments.map { Triple(it.account, it.otherAccount, it.amountMinor) },
        )
        assertEquals(setOf(TransactionType.TRANSFER), file.payments.map { it.type }.toSet())
    }

    @Test
    fun `another currency brings its rate only when Wallet counted in pounds`() {
        val dollars = line("Internet", "-10.00", "Expenses", 7002, currency = "USD", reference = "-500.00")
        val inPounds = read(dollars, line("Groceries", "-5", "Expenses", 1000)).payments.first { it.currency == "USD" }
        assertEquals(1000L to 50_000_000L, inPounds.amountMinor to inPounds.egpRateMicros)
        assertNull(read(dollars, line("Groceries", "-50", "Expenses", 1000, reference = "-1")).payments.first { it.currency == "USD" }.egpRateMicros)
    }

    @Test
    fun `amounts are read with either decimal mark`() {
        val amounts = listOf("-9,40", "-1,240.50", "-1.240,50", "-2500", "-٢٥٫٥")
        val file = read(*amounts.map { line("Groceries", it, "Expenses", 1000) }.toTypedArray())
        assertEquals(listOf(940L, 124050L, 124050L, 250000L, 2550L), file.payments.map { it.amountMinor })
    }

    @Test
    fun `a line that makes no sense is counted, and the rest is kept`() {
        val file = read(line("Groceries", "-5", "Expenses", 1000), line("Groceries", "lots", "Expenses", 1000), line("Groceries", "-5", "Expenses", 1000, date = "soon"), "Cash;half")
        assertEquals(1 to 3, file.payments.size to file.unreadable)
    }

    @Test
    fun `any other file is refused`() {
        listOf("", "\n\n", "name,phone\nA,1", "%PDF-1.7\n\u0000\u0001", "{\"a\": 1}").forEach { assertNull(readPaymentFile(it, cairo), it) }
        assertEquals(0, readPaymentFile(header, cairo)?.payments?.size)
        assertNull(readPaymentFile("$header\nnothing", cairo), "Not one line could be read")
    }

    @Test
    fun `quotes, line ends and separators inside a field survive`() {
        val lines = listOf(listOf("a", "b"), listOf("one, two", "say \"hi\"\nthere"), listOf("", "سوق"))
        assertEquals(lines, readCsv(writeCsv(lines)))
        assertEquals(listOf(listOf("5\" pipe", "x")), readCsv("5\" pipe;x\r\n"))
    }

    private fun row(transaction: Transaction, account: String? = "TEST BANK", last4: String? = "4321", type: AccountType? = AccountType.BANK, category: Category? = null) =
        TransactionRow(
            transaction, accountName = account, accountLast4 = last4, accountType = type, otherName = null, otherLast4 = null, otherType = null,
            category = category, messageCount = 0, sender = null, text = null, isHistory = false,
        )

    private fun transaction(amount: Long, type: TransactionType = TransactionType.EXPENSE, merchant: String? = null, currency: String = "EGP", rate: Long? = null) =
        Transaction(accountId = 1, amountMinor = amount, currency = currency, egpRateMicros = rate, type = type, merchant = merchant, time = at("2026-02-03T14:05:09"), state = TransactionState.CONFIRMED)

    @Test
    fun `Daftar reads back the file it wrote`() {
        val groceries = STARTER_CATEGORIES.first()
        val text = exportedFile(
            listOf(
                row(transaction(24550, merchant = "سوق, تجريبي"), category = groceries),
                row(transaction(1000, merchant = "=1+1", currency = "USD", rate = 50_000_000), account = "", last4 = null, type = AccountType.CASH),
                row(transaction(300, TransactionType.REFUND), account = null, last4 = null, type = null),
            ),
            cash = "Cash", { it.nameAr }, cairo,
        )
        val file = readPaymentFile(text, cairo)!!
        val time = at("2026-02-03T14:05:09")
        assertEquals(FileSource.DAFTAR, file.source)
        assertEquals(
            listOf(
                FilePayment("TEST BANK 4321", null, FileCategory(groceries.nameAr), 24550, "EGP", null, TransactionType.EXPENSE, "سوق, تجريبي", time),
                FilePayment("Cash", null, null, 1000, "USD", 50_000_000, TransactionType.EXPENSE, "=1+1", time),
                FilePayment(null, null, null, 300, "EGP", null, TransactionType.REFUND, null, time),
            ),
            file.payments,
        )
        assertEquals(groceries.id, file.payments[0].category!!.matchIn(STARTER_CATEGORIES))
    }

    @Test
    fun `Daftar's file means the same moments on a phone in another time zone`() {
        // Also in the hour that the clock shows twice when summer time ends in Cairo.
        val times = listOf("2026-02-03T12:05:09Z", "2026-07-03T12:05:09Z", "2026-10-29T20:30:00Z", "2026-10-29T21:30:00Z").map { Instant.parse(it).toEpochMilli() }
        val text = exportedFile(times.map { row(transaction(100).copy(time = it)) }, "Cash", { it.nameEn }, cairo)
        for (zone in listOf("Africa/Cairo", "Asia/Dubai", "America/New_York", "UTC")) assertEquals(times, readPaymentFile(text, ZoneId.of(zone))!!.payments.map { it.time }, zone)
    }

    @Test
    fun `a file from before the offset was written has the clock of the phone`() {
        val text = "Date,Time,Type,Amount,Currency,In pounds,Account,To account,Category,Where\r\n2026-02-03,14:05:09,Spending,1.00,EGP,1.00,Cash,,,\r\n"
        assertEquals(at("2026-02-03T14:05:09"), readPaymentFile(text, cairo)!!.payments.single().time)
    }

    @Test
    fun `a shop's name can not become a formula`() {
        val text = exportedFile(listOf(row(transaction(100, merchant = "=HYPERLINK(1)"))), "Cash", { it.nameEn }, cairo)
        assertEquals("'=HYPERLINK(1)", readCsv(text).let { (names, fields) -> fields[names.indexOf("Where")] })
    }
}
