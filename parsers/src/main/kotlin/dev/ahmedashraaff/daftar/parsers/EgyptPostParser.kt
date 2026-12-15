package dev.ahmedashraaff.daftar.parsers

import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.bank.BankParser

/**
 * Egypt Post card purchases, sender "EGYPT POST". Only shapes seen in real messages:
 *
 * - تم خصم 100EGP من البطاقة رقم 1234 عند MERCHANT يوم 01-02 الساعة 10:30 المتاح 900 جم للمزيد …
 * - تم خصم 100EGP من بطاقة الخصم المباشر رقم 1234 عند MERCHANT يوم 01-02 الساعة 10:30 للمزيد …
 */
class EgyptPostParser : BankParser() {

    override fun getBankName() = "Egypt Post"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String) = sender.trim().equals("EGYPT POST", ignoreCase = true)

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        val match = PURCHASE.find(smsBody.replace(Regex("""\s+"""), " ").trim()) ?: return null
        fun number(name: String) = match.groups[name]?.value?.replace(",", "")?.toBigDecimalOrNull()
        return ParsedTransaction(
            amount = number("amount") ?: return null,
            type = TransactionType.EXPENSE,
            merchant = match.groups["merchant"]!!.value,
            reference = null,
            accountLast4 = match.groups["card"]!!.value,
            balance = number("balance"),
            smsBody = smsBody,
            sender = sender,
            timestamp = timestamp,
            bankName = getBankName(),
            isFromCard = true,
            currency = match.groups["currency"]!!.value,
            accountCurrency = getCurrency(),
        )
    }

    private companion object {
        val PURCHASE = Regex(
            """^تم خصم (?<amount>\d[\d,]*(?:\.\d+)?) ?(?<currency>[A-Z]{3}) من (?:البطاقة|بطاقة الخصم المباشر) رقم (?<card>\d{4}) """ +
                """عند (?<merchant>.+?) يوم \d{1,2}-\d{1,2} الساعة \d{1,2}:\d{2}(?: المتاح (?<balance>\d[\d,]*(?:\.\d+)?) جم)?""",
        )
    }
}
