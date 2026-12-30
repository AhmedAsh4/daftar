package dev.ahmedashraaff.daftar.capture

import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.TransactionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SpokenTest {

    // A Thursday.
    private val today = LocalDate.of(2026, 12, 17)
    private val cash = Account(1, "", AccountType.CASH, "EGP")
    private val nbe = Account(2, "National Bank of Egypt", AccountType.BANK, "EGP", last4 = "1234")
    private val card = Account(3, "Crédit Agricole Egypt", AccountType.CARD, "EGP", last4 = "5678")
    private val wallet = Account(4, "TEST WALLET", AccountType.WALLET, "EGP")
    private val accounts = listOf(cash, nbe, card, wallet)

    private fun read(said: String, accounts: List<Account> = this.accounts) = readSpoken(said, accounts, STARTER_CATEGORIES, today)

    private fun category(name: String) = STARTER_CATEGORIES.first { it.nameEn == name }.id

    @Test
    fun `the example in the issue fills every field`() {
        val spoken = read("Spent 250 EGP on groceries at TEST MARKET yesterday from my credit card")
        assertEquals(
            Spoken(25000, "EGP", TransactionType.EXPENSE, card.id, null, "TEST MARKET", category("Groceries"), today.minusDays(1)),
            spoken,
        )
    }

    @Test
    fun `mixed Egyptian Arabic and English`() {
        val spoken = read("دفعت 50 جنية cash للtaxi")
        assertEquals(5000L, spoken.amountMinor)
        assertEquals("EGP", spoken.currency)
        assertEquals(TransactionType.EXPENSE, spoken.type)
        assertEquals(cash.id, spoken.accountId)
        assertEquals("taxi", spoken.merchant)
        assertEquals(category("Transport"), spoken.categoryId)
        assertNull(spoken.date)
    }

    @Test
    fun `Arabic with the bank's everyday name`() {
        val spoken = read("صرفت ١٢٠ جنيه في كارفور امبارح من الأهلي")
        assertEquals(12000L, spoken.amountMinor)
        assertEquals(nbe.id, spoken.accountId)
        assertEquals("كارفور", spoken.merchant)
        assertEquals(category("Groceries"), spoken.categoryId)
        assertEquals(today.minusDays(1), spoken.date)
    }

    @Test
    fun `numbers said in words`() {
        assertEquals(25000L, read("two hundred and fifty pounds for lunch").amountMinor)
        assertEquals(25000L, read("دفعت ميتين وخمسين جنيه").amountMinor)
        assertEquals(15000L, read("ميه وخمسين جنيه غدا").amountMinor)
        assertEquals(350000L, read("تلات تلاف وخمسميه جنيه ايجار").amountMinor)
        assertEquals(500000L, read("5 آلاف جنيه").amountMinor)
        assertEquals(200000L, read("2k on rent").amountMinor)
        assertEquals(2000L, read("twenty dollars").amountMinor)
        assertEquals("USD", read("twenty dollars").currency)
    }

    @Test
    fun `a small number word without a currency is not an amount`() {
        val spoken = read("one coffee for 45")
        assertEquals(4500L, spoken.amountMinor)
        assertEquals(category("Eating out"), spoken.categoryId)
        // "ست" is also a woman, and "تمن" a price.
        assertEquals(30000L, read("اديت الست 300 جنيه").amountMinor)
    }

    @Test
    fun `currencies by symbol, code and name`() {
        assertEquals(1200L to "USD", read("paid \$12 for netflix").let { it.amountMinor to it.currency })
        assertEquals(990L to "EUR", read("9.90 euros on spotify").let { it.amountMinor to it.currency })
        assertEquals(50000L to "SAR", read("500 ريال").let { it.amountMinor to it.currency })
        assertEquals(5000L to "EGP", read("50ج مواصلات").let { it.amountMinor to it.currency })
        assertEquals(125000L to null, read("lunch 1,250").let { it.amountMinor to it.currency })
    }

    @Test
    fun `income, refunds and transfers`() {
        val salary = read("received 15000 salary in my NBE account")
        assertEquals(TransactionType.INCOME, salary.type)
        assertEquals(nbe.id, salary.accountId)
        assertNull(salary.categoryId)

        val fromPerson = read("قبضت 500 من TEST PERSON")
        assertEquals(TransactionType.INCOME, fromPerson.type)
        assertEquals("TEST PERSON", fromPerson.merchant)

        assertEquals(TransactionType.REFUND, read("got a refund of 300 from TEST SHOP").type)

        val transfer = read("transferred 1000 from NBE to my credit card")
        assertEquals(TransactionType.TRANSFER, transfer.type)
        assertEquals(nbe.id, transfer.accountId)
        assertEquals(card.id, transfer.otherAccountId)
        assertNull(transfer.merchant)

        val withdrawal = read("سحبت 2000 من الأهلي")
        assertEquals(TransactionType.TRANSFER, withdrawal.type)
        assertEquals(nbe.id, withdrawal.accountId)
        assertEquals(cash.id, withdrawal.otherAccountId)

        val arabicTransfer = read("حولت 500 من البنك للكاش")
        assertEquals(TransactionType.TRANSFER, arabicTransfer.type)
        assertEquals(nbe.id, arabicTransfer.accountId)
        assertEquals(cash.id, arabicTransfer.otherAccountId)

        val toAhly = read("حولت 500 جنيه للأهلي")
        assertEquals(TransactionType.TRANSFER, toAhly.type)
        assertEquals(nbe.id, toAhly.otherAccountId)
        assertNull(toAhly.merchant)
    }

    @Test
    fun `sending money to a person is spending`() {
        val spoken = read("sent 200 to TEST PERSON")
        assertEquals(TransactionType.EXPENSE, spoken.type)
        assertEquals("TEST PERSON", spoken.merchant)
    }

    @Test
    fun `accounts by last four digits and by kind`() {
        assertEquals(card.id, read("paid 90 with the card ending 5678").accountId)
        assertEquals(90_00L, read("paid 90 with the card ending 5678").amountMinor)
        assertEquals(wallet.id, read("دفعت 100 فودافون كاش").accountId)
        assertEquals(nbe.id, read("100 from my debit card", listOf(cash, nbe)).accountId)
        // Two cards and no name: nobody can tell which.
        val twoCards = accounts + Account(5, "CIB Egypt", AccountType.CARD, "EGP", last4 = "9999")
        assertNull(read("paid 100 by card", twoCards).accountId)
        assertEquals(5L, read("paid 100 with my CIB card", twoCards).accountId)
    }

    @Test
    fun `days in both languages`() {
        assertEquals(today, read("lunch 120 today").date)
        assertEquals(today.minusDays(2), read("غدا 120 اول امبارح").date)
        assertEquals(today.minusDays(2), read("lunch 120 the day before yesterday").date)
        assertEquals(today.minusDays(3), read("taxi 40 three days ago").date)
        assertEquals(today.minusDays(3), read("تاكسي 40 من تلات ايام").date)
        assertEquals(today.minusDays(2), read("تاكسي 40 من يومين").date)
        // Today is a Thursday.
        assertEquals(LocalDate.of(2026, 12, 12), read("100 on saturday").date)
        assertEquals(LocalDate.of(2026, 12, 10), read("100 last thursday").date)
        assertEquals(today, read("100 on thursday").date)
        assertEquals(LocalDate.of(2026, 12, 11), read("غدا 100 يوم الجمعة اللي فاتت").date)
        assertEquals(LocalDate.of(2026, 12, 3), read("rent 5000 on december 3rd").date)
        assertEquals(LocalDate.of(2026, 12, 3), read("ايجار 5000 يوم 3 ديسمبر").date)
        assertEquals(LocalDate.of(2025, 12, 20), read("100 on 20 december").date)
        assertEquals(LocalDate.of(2026, 11, 5), read("100 on 5/11").date)
        assertEquals(5000_00L, read("rent 5000 on december 3rd").amountMinor)
    }

    @Test
    fun `the date is not the amount`() {
        val spoken = read("ايجار يوم 3 ديسمبر 5000")
        assertEquals(500000L, spoken.amountMinor)
        assertEquals(LocalDate.of(2026, 12, 3), spoken.date)
    }

    @Test
    fun `a category said by its name, even with no place`() {
        val spoken = read("spent 300 on bills")
        assertEquals(category("Bills"), spoken.categoryId)
        assertNull(spoken.merchant)
        assertEquals(category("Eating out"), read("مطاعم 200").categoryId)
        assertEquals(category("Gifts and charity"), read("charity 500").categoryId)
        // Part of a name that is also a thing to buy is not the category.
        assertEquals(TransactionType.EXPENSE, read("bought a phone case 150 at TEST SHOP").type)
        assertNull(read("bought a phone case 150 at TEST SHOP").categoryId)
    }

    @Test
    fun `what was not said stays empty`() {
        assertEquals(Spoken(), read(""))
        val spoken = read("lunch 120")
        assertEquals(Spoken(amountMinor = 12000, merchant = "lunch", categoryId = category("Eating out")), spoken)
    }

    @Test
    fun `gold is never the account`() {
        val gold = Account(9, "TEST GOLD", AccountType.GOLD, "XAU21")
        assertNull(read("100 from TEST GOLD", listOf(cash, gold)).accountId)
    }

    // What TinyASR's Arabic model wrote for ten recordings, mistakes and full stops included. The comment is what was said.

    @Test
    fun `heard by TinyASR and filled in as it was meant`() {
        // دفعت 50 جنيه كاش للتاكسي
        assertEquals(
            Spoken(50_00, "EGP", TransactionType.EXPENSE, cash.id, null, "تاكسي", category("Transport")),
            read("رفعت 50 جنيه كاش للتاكسي."),
        )
        // صرفت 120 جنيه في كارفور امبارح من الأهلي
        assertEquals(
            Spoken(120_00, "EGP", TransactionType.EXPENSE, nbe.id, null, "كارفور", category("Groceries"), today.minusDays(1)),
            read("صرفت 120 جنيه في كارفور إمبارح من الأهلي."),
        )
        // بنزين 400 جنيه امبارح, where the category says it all
        assertEquals(
            Spoken(400_00, "EGP", categoryId = category("Fuel"), date = today.minusDays(1)),
            read("بنزين 400 جنيه امبارح."),
        )
        // حولت 500 من البنك للكاش
        assertEquals(Spoken(500_00, null, TransactionType.TRANSFER, nbe.id, cash.id), read("حولت 500 من البنك كاش."))
        // سحبت 2000 من الأهلي
        assertEquals(Spoken(2000_00, null, TransactionType.TRANSFER, nbe.id, cash.id), read("سحبت 2000 من الأهلي."))
        // قبضت 15000 مرتب
        assertEquals(Spoken(15_000_00, null, TransactionType.INCOME), read("هبطت 15 ألف مرتب."))
    }

    @Test
    fun `heard wrong by TinyASR, and only partly right`() {
        // غدا 85 جنيه: another word, so there is nothing to tell the category from.
        assertEquals(Spoken(85_00, "EGP", merchant = "رياضة"), read("رياضة 85 جنيه."))
        // اشتريت شاحن ب 350 جنيه من TEST SHOP: the shop as it sounds, and the charger is lost.
        assertEquals(Spoken(350_00, "EGP", TransactionType.EXPENSE, merchant = "تيست شغل"), read("اشتريت شاخن ب350 جنيه من تيست شغل."))
        // spent 250 EGP on groceries at TEST MARKET yesterday from my credit card: it only knows Arabic.
        assertEquals(
            Spoken(250_00, "EGP", TransactionType.EXPENSE, categoryId = category("Groceries")),
            read("سبنت 250 جنيه اتست ماركت يا ستردي والمايكرو."),
        )
    }

    @Test
    fun `a transfer from one of two banks leaves the bank to pick`() {
        val twoBanks = accounts + Account(5, "CIB Egypt", AccountType.BANK, "EGP", last4 = "9999")
        assertEquals(Spoken(500_00, null, TransactionType.TRANSFER, null, cash.id), read("حولت 500 من البنك كاش.", twoBanks))
        assertEquals(Spoken(500_00, null, TransactionType.TRANSFER, 5, cash.id), read("حولت 500 من سي اي بي كاش", twoBanks))
        // Without a word for moving money it is a payment, as before.
        assertEquals(cash.id, read("دفعت 500 كاش مش من البنك", twoBanks).accountId)
        assertEquals(TransactionType.EXPENSE, read("paid 100 from TEST WALLET by bank", twoBanks).type)
    }

    @Test
    fun `a name that sounds like a verb stays a name`() {
        assertEquals("رفعت", read("اديت رفعت 200").merchant)
        assertEquals("شاحن", read("اشتريت شاحن ب 350").merchant)
    }
}
