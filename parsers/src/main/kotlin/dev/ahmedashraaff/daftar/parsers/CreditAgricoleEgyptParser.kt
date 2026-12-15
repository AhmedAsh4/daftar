package dev.ahmedashraaff.daftar.parsers

import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.bank.BankParser

/**
 * Crédit Agricole Egypt SMS, sender "CA-Egypt". Every shape below was seen in real messages.
 *
 * Shapes are anchored to the start of the message: declined payments ("لم يتم خصم …",
 * "تم رفض معاملة …") and payment reminders ("يرجى سداد …") contain the same words and
 * must not match. "بطاقة" is the credit card and "حساب" the account, including purchases
 * made with the account's debit card.
 */
class CreditAgricoleEgyptParser : BankParser() {

    override fun getBankName() = "Crédit Agricole Egypt"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String) = sender.uppercase().replace(Regex("""[\s\-_]"""), "") == "CAEGYPT"

    private class Shape(val regex: Regex, val type: TransactionType, val isFromCard: Boolean = false, val label: String? = null)

    private val shapes = listOf(
        // خصم 100.00 جم من بطاقة ***1234 في 01/02 MERCHANT الرصيد المتاح جم 900.00 يمكنك متابعة …
        Shape(
            Regex("""^خصم $AMOUNT من بطاقة $ACCOUNT ف[يى] $DAY $MERCHANT الرصيد المتاح جم (?<balance>[\d,.]+\d)"""),
            TransactionType.CREDIT,
            isFromCard = true,
        ),
        // خصم 100.00 جم من حساب ***1234 فى 01/02 MERCHANT الرصيد المتاح جم 900.00 يمكنك متابعة …
        Shape(
            Regex("""^خصم $AMOUNT من حساب $ACCOUNT ف[يى] $DAY $MERCHANT الرصيد المتاح جم (?<balance>[\d,.]+\d)"""),
            TransactionType.EXPENSE,
            isFromCard = true,
        ),
        // خصم 1.00 جم من حساب ***1234 في 01/02 رسوم خدمة رسائل التنبيه
        Shape(Regex("""^خصم $AMOUNT من حساب $ACCOUNT ف[يى] $DAY (?<merchant>رسوم .+)$"""), TransactionType.EXPENSE),
        // خصم 100.00 دولار من حساب ***1234 فى 01/02 10:30 - banki Mobile
        Shape(Regex("""^خصم $AMOUNT من حساب $ACCOUNT ف[يى] $DAY $CLOCK ?- ?$MERCHANT$"""), TransactionType.EXPENSE),
        // تم خصم 1000.00 جم من حساب ***1234 يوم 01/02 - سحب banki ATM يمكنك … الرصيد المتاح جم 900.00
        Shape(
            Regex("""^تم خصم $AMOUNT من حساب $ACCOUNT يوم $DAY ?- ?سحب banki ATM.*?الرصيد المتاح جم (?<balance>[\d,.]+\d)"""),
            TransactionType.EXPENSE,
            label = "banki ATM",
        ),
        // تم خصم 1000.00 جم من حساب ***1234 يوم 01/02 10:30 - من خلال فرع
        Shape(Regex("""^تم خصم $AMOUNT من حساب $ACCOUNT يوم $DAY $CLOCK ?- ?$MERCHANT$"""), TransactionType.EXPENSE),
        // أضيف 1000.00 جم إلى بطاقتك ***1234 يوم 01/02 10:30 - خدمات الكترونية
        Shape(Regex("""^أضيف $AMOUNT إلى بطاقتك $ACCOUNT يوم $DAY $CLOCK ?- ?$MERCHANT$"""), TransactionType.TRANSFER, isFromCard = true),
        // تم اضافة 1000.00 جم إلى حساب ***1234 يوم 01/02 10:30 - تحويل مرتبات
        // تم تحويل 1000.00 جم إلى حساب ***1234 يوم 01/02 10:30 - banki Mobile
        Shape(
            Regex("""^تم (?:اضافة|تحويل) $AMOUNT إلى حساب $ACCOUNT يوم $DAY $CLOCK ?- ?$MERCHANT$"""),
            TransactionType.INCOME,
        ),
        // Your card/account 1234 was debited by EGP100.00 on 01/02 10:30 - IPN transfer to NAME ref ab12cd34. For details …
        // … - IPN payment MERCHANT ref ab12cd34. For details …
        Shape(
            Regex("""^Your card/account $ACCOUNT was debited by $IPN_AMOUNT on $DAY $CLOCK - IPN (?:transfer to|payment) $MERCHANT $REFERENCE"""),
            TransactionType.EXPENSE,
        ),
        Shape(
            Regex("""^Your card/account $ACCOUNT was credited by $IPN_AMOUNT on $DAY $CLOCK - IPN transfer from $MERCHANT $REFERENCE"""),
            TransactionType.INCOME,
        ),
    )

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        val body = smsBody.replace(INVISIBLE, "").replace(Regex("""[\s\u00A0]+"""), " ").trim()
        val (shape, match) = shapes.firstNotNullOfOrNull { s -> s.regex.find(body)?.let { s to it } } ?: return null
        val account = match.value("account")
        val available = match.valueOrNull("balance")?.replace(",", "")?.toBigDecimalOrNull()
        val onCreditCard = shape.type == TransactionType.CREDIT || shape.type == TransactionType.TRANSFER
        return ParsedTransaction(
            amount = match.value("amount").replace(",", "").toBigDecimalOrNull() ?: return null,
            type = shape.type,
            merchant = shape.label ?: match.value("merchant").trim(),
            reference = match.valueOrNull("reference"),
            accountLast4 = account,
            // On the credit card, "الرصيد المتاح" is what is left to spend, not a balance.
            balance = available.takeUnless { onCreditCard },
            creditLimit = available.takeIf { onCreditCard },
            smsBody = smsBody,
            sender = sender,
            timestamp = timestamp,
            bankName = getBankName(),
            isFromCard = shape.isFromCard,
            currency = if (match.value("currency") == "دولار") "USD" else "EGP",
            // These messages give the balance in pounds whatever the purchase was in.
            accountCurrency = "EGP".takeIf { available != null },
            toAccount = account.takeIf { shape.type == TransactionType.TRANSFER },
        )
    }

    private fun MatchResult.value(name: String) = groups[name]!!.value

    private fun MatchResult.valueOrNull(name: String) = runCatching { groups[name]?.value }.getOrNull()

    private companion object {
        const val NUMBER = """\d[\d,]*(?:\.\d+)?"""
        const val AMOUNT = """(?<amount>$NUMBER) (?<currency>جم|دولار)"""
        const val IPN_AMOUNT = """(?<currency>EGP) ?(?<amount>$NUMBER)"""
        const val ACCOUNT = """\**(?<account>\d{4})"""
        const val DAY = """\d{1,2}/\d{1,2}"""
        const val CLOCK = """\d{1,2}:\d{2}"""
        const val MERCHANT = """(?<merchant>.+?)"""
        const val REFERENCE = """ref (?<reference>\w+)"""
        val INVISIBLE = Regex("[\u200B-\u200F\u202A-\u202E\u2066-\u2069\u061C]")
    }
}
