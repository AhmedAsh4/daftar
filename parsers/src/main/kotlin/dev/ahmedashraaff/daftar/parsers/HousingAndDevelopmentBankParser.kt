package dev.ahmedashraaff.daftar.parsers

import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.bank.BankParser

/**
 * Housing & Development Bank (Egypt) instant transfers, sender "HDB t 19995". Only the two
 * shapes seen in real messages. They never name the account.
 */
class HousingAndDevelopmentBankParser : BankParser() {

    override fun getBankName() = "Housing & Development Bank"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String) = sender.trim().uppercase().let { it == "HDB" || it.startsWith("HDB ") }

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        val body = smsBody.replace(Regex("""\s+"""), " ").trim()
        val sent = SENT.find(body)
        val match = sent ?: RECEIVED.find(body) ?: return null
        return ParsedTransaction(
            amount = match.groups["amount"]!!.value.replace(",", "").toBigDecimalOrNull() ?: return null,
            type = if (sent != null) TransactionType.EXPENSE else TransactionType.INCOME,
            merchant = if (sent != null) null else match.groups["name"]!!.value,
            reference = match.groups["reference"]!!.value,
            accountLast4 = "",
            balance = null,
            smsBody = smsBody,
            sender = sender,
            timestamp = timestamp,
            bankName = getBankName(),
            currency = getCurrency(),
        )
    }

    private companion object {
        const val AMOUNT = """EGP ?(?<amount>\d[\d,]*(?:\.\d+)?)"""
        const val REFERENCE = """with transaction no\. (?<reference>\w+)"""

        // Dear Valued Customer, your IPN Transfer of EGP 100.00 with transaction no. FT00000AAAAA on 2026-01-02 is done successfully, …
        val SENT = Regex("""^Dear Valued Customer, your IPN Transfer of $AMOUNT $REFERENCE on \S+ is done successfully""")

        // Dear Valued Customer, you have received an IPN Transfer of EGP 100.00 from NAME with transaction no. FT00000AAAAA on 2026-01-02. …
        val RECEIVED = Regex("""^Dear Valued Customer, you have received an IPN Transfer of $AMOUNT from (?<name>.+?) $REFERENCE""")
    }
}
