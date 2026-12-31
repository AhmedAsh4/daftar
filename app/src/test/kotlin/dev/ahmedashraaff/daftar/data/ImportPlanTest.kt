package dev.ahmedashraaff.daftar.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ImportPlanTest {

    private val cairo = ZoneId.of("Africa/Cairo")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(cairo).toInstant().toEpochMilli()

    private fun payment(time: String, amount: Long = 100, account: String? = "Cash", other: String? = null, type: TransactionType = TransactionType.EXPENSE) =
        FilePayment(account, other, null, amount, "EGP", null, type, null, at(time))

    private fun own(id: Long, time: String, amount: Long = 999, account: Long? = 1) =
        Transaction(id = id, accountId = account, amountMinor = amount, currency = "EGP", type = TransactionType.EXPENSE, merchant = null, time = at(time), state = TransactionState.CONFIRMED)

    private fun wallet(vararg payments: FilePayment) = PaymentFile(FileSource.WALLET, payments.toList())
    private fun choices(vararg accounts: Pair<String, Target>, isAll: Boolean = false) = ImportChoices(mapOf(*accounts), emptyMap(), isAll)
    private fun PaymentFile.added(choices: ImportChoices, own: OwnRecord) = toAdd(choices, own, cairo)

    private val record = ownRecord(listOf(own(1, "2026-03-10T15:00:00"), own(2, "2026-03-12T10:00:00", account = 2)), setOf(1, 2)) { false }

    @Test
    fun `payments stop at the start of the day Daftar's record starts`() {
        val file = wallet(payment("2026-03-09T23:59:59"), payment("2026-03-10T00:00:00"), payment("2026-03-20T10:00:00"))
        val none = choices("Cash" to Target.None)
        assertEquals(listOf(file.payments[0]), file.added(none, record))
        assertEquals(at("2026-03-10T00:00:00"), file.stopOf("Cash", none, record, cairo))
        assertEquals(3, file.added(none.copy(isAll = true), record).size)
        assertEquals(1, record.overlap(file.payments))
    }

    @Test
    fun `an empty Daftar takes everything`() {
        val file = wallet(payment("2026-03-09T10:00:00"), payment("2026-12-09T10:00:00"))
        assertEquals(2, file.added(choices("Cash" to Target.None), ownRecord(emptyList(), emptySet()) { false }).size)
    }

    @Test
    fun `the record starts with the first message, not with a payment typed in for an earlier day`() {
        val typed = own(3, "2024-01-01T10:00:00")
        assertEquals(at("2026-03-10T15:00:00"), ownRecord(listOf(typed, own(1, "2026-03-10T15:00:00")), setOf(1)) { false }.start)
        assertEquals(at("2024-01-01T10:00:00"), ownRecord(listOf(typed), emptySet()) { false }.start)
    }

    @Test
    fun `an earlier import doesn't move the start`() {
        assertNull(ownRecord(listOf(own(5, "2024-01-01T10:00:00")), emptySet()) { it == 5L }.start)
        assertEquals(at("2024-01-01T10:00:00"), ownRecord(listOf(own(5, "2024-01-01T10:00:00")), setOf(5)) { it == 5L }.start, "A message has joined it")
    }

    @Test
    fun `a file from before fees were split has the total of a payment that is there already`() {
        val sent = own(1, "2026-03-10T15:00:00", amount = 5000)
        val record = ownRecord(listOf(sent, sent.copy(id = 2, amountMinor = 50, feeOfId = 1)), setOf(1)) { false }
        fun added(vararg amounts: Long) = PaymentFile(FileSource.DAFTAR, amounts.map { payment("2026-03-10T15:00:00", it) }).added(choices("Cash" to Target.New), record).map { it.amountMinor }
        assertEquals(listOf(6000L), added(5050, 6000))
        assertEquals(emptyList<Long>(), added(5000, 50))
    }

    @Test
    fun `with several accounts each stops where its own record starts`() {
        val file = wallet(
            payment("2026-03-11T10:00:00", account = "A"), payment("2026-03-11T11:00:00", account = "B"),
            payment("2026-03-11T12:00:00", account = "New"), payment("2026-03-11T13:00:00", account = "Out"),
        )
        val all = choices("A" to Target.Existing(1), "B" to Target.Existing(2), "New" to Target.New, "Out" to Target.LeaveOut)
        assertEquals(listOf("B", "New"), file.added(all, record).map { it.account })
    }

    @Test
    fun `one account for everything stops with the whole record, whichever account it goes to`() {
        val file = wallet(payment("2026-03-11T10:00:00"))
        assertEquals(0, file.added(choices("Cash" to Target.Existing(2)), record).size)
    }

    @Test
    fun `the same file twice adds nothing, and two equal payments are two`() {
        val file = wallet(payment("2026-01-01T10:00:00"), payment("2026-01-01T10:00:00"), payment("2026-01-01T10:00:00", amount = 200))
        val none = choices("Cash" to Target.None, isAll = true)
        fun has(vararg amounts: Long) = ownRecord(amounts.mapIndexed { index, it -> own(index + 1L, "2026-01-01T10:00:00", it, null) }, emptySet()) { true }
        assertEquals(3, file.added(none, has()).size)
        assertEquals(listOf(100L, 200L), file.added(none, has(100)).map { it.amountMinor })
        assertEquals(0, file.added(none, has(100, 100, 200)).size)
    }

    @Test
    fun `a move counts only when it reaches an account of the user`() {
        val file = wallet(payment("2026-01-01T10:00:00", account = "A", other = "B", type = TransactionType.TRANSFER))
        val empty = ownRecord(emptyList(), emptySet()) { false }
        fun count(a: Target, b: Target) = file.added(choices("A" to a, "B" to b), empty).size
        assertEquals(0, count(Target.None, Target.None))
        assertEquals(0, count(Target.LeaveOut, Target.LeaveOut))
        assertEquals(0, count(Target.Existing(1), Target.Existing(1)))
        assertEquals(1, count(Target.Existing(1), Target.Existing(2)))
        assertEquals(1, count(Target.New, Target.LeaveOut))
    }

    @Test
    fun `Daftar's own file never stops early, and skips only what is there`() {
        val file = PaymentFile(FileSource.DAFTAR, listOf(payment("2026-03-10T15:00:00", amount = 999), payment("2026-03-15T10:00:00")))
        assertEquals(listOf(file.payments[1]), file.added(choices("Cash" to Target.Existing(1)), record))
    }

    @Test
    fun `accounts begin with the one of the same name`() {
        val accounts = listOf(Account(id = 1, name = "TEST BANK", last4 = "4321", type = AccountType.BANK, currency = "EGP"), Account(id = 2, name = "", type = AccountType.CASH, currency = "EGP"))
        val names = setOf("Cash", "كاش")
        val file = wallet(payment("2026-01-01T10:00:00", account = "كاش"), payment("2026-01-01T10:00:00", account = "test bank 4321"), payment("2026-01-01T10:00:00", account = "Other"))
        assertEquals(listOf(Target.Existing(2), Target.Existing(1), Target.New), file.suggestedAccounts(accounts, names).values.toList())
        assertEquals(mapOf("Cash" to Target.None), wallet(payment("2026-01-01T10:00:00")).suggestedAccounts(accounts, names))
    }

    @Test
    fun `a category matches by its number, then by its name, and otherwise goes to Other`() {
        assertEquals(1L, FileCategory("بقالة", 1).matchIn(STARTER_CATEGORIES))
        assertEquals(STARTER_CATEGORIES[4].id, FileCategory(STARTER_CATEGORIES[4].nameEn.uppercase()).matchIn(STARTER_CATEGORIES))
        assertNull(FileCategory("Camel rides").matchIn(STARTER_CATEGORIES))
        assertEquals("Other", STARTER_CATEGORIES.first { it.id == STARTER_CATEGORIES.other() }.nameEn)
    }

    @Test
    fun `an import is kept as one line of text`() {
        listOf(emptyList(), listOf(7L, 8L)).forEach { accounts ->
            val import = Import(10, 19, 10, 1234567, FileSource.WALLET, accounts)
            assertEquals(import, Import.read(import.write()))
            assertTrue(10L in import && 19L in import && 20L !in import)
        }
        assertNull(Import.read("broken"))
    }

    @Test
    fun `Daftar's own file adds nothing from the hour that comes twice`() {
        val second = Instant.parse("2026-10-29T21:30:00Z") // 23:30 in Cairo, for the second time.
        val record = ownRecord(listOf(own(1, "2026-10-29T12:00:00").copy(time = second.toEpochMilli())), emptySet()) { false }
        val file = PaymentFile(FileSource.DAFTAR, listOf(payment("2026-10-29T23:30:00", amount = 999)), zone = cairo)
        assertEquals(emptyList<FilePayment>(), file.added(choices("Cash" to Target.None, isAll = true), record))
    }

    @Test
    fun `a file without a zone takes the one in which its payments are here already`() {
        // Two of these are in the weeks when only one of Cairo and Athens has summer time.
        val times = listOf("2026-02-03T14:05:09", "2026-04-10T09:11:12", "2026-07-03T20:21:22", "2026-10-30T10:31:32")
        val record = ownRecord(times.mapIndexed { index, time -> own(index + 1L, time) }, emptySet()) { false }
        val new = payment("2026-07-04T08:00:00", amount = 5)
        for (id in listOf("Asia/Dubai", "Europe/Athens", "America/New_York", "Africa/Cairo")) {
            val phone = ZoneId.of(id)
            // What the phone makes of the clock times in the file.
            fun FilePayment.misread() = copy(time = Instant.ofEpochMilli(time).atZone(cairo).toLocalDateTime().atZone(phone).toInstant().toEpochMilli())
            val file = PaymentFile(FileSource.DAFTAR, (times.map { payment(it, 999) } + new).map { it.misread() }, zone = phone)
            assertEquals(listOf(new), file.inItsZone(record).toAdd(choices("Cash" to Target.New), record, phone), id)
            // One payment that happens to fit says nothing about a file of others.
            val strange = file.copy(payments = times.mapIndexed { index, time -> payment(time, if (index == 0) 999 else 7).misread() })
            assertEquals(strange, strange.inItsZone(record), id)
            val empty = ownRecord(emptyList(), emptySet()) { false }
            assertEquals(file, file.inItsZone(empty), id)
        }
    }
}
