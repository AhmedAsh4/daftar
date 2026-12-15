// Copied from PennyWise AI (see NOTICE). Modified for Daftar on 2026-12-16: adds outgoing instant
// transfers, instant payments, refunds, and card messages without "عند".
package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.ParsedAvailableCredit
import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import java.math.BigDecimal

/**
 * Parser for National Bank of Egypt (NBE / البنك الأهلي المصري) Arabic SMS.
 *
 * Both "جم" and "EGP" are the same currency token, and the bank ships the
 * messages with inconsistent spacing (tokens are often glued to the value), so
 * every separator below is optional whitespace.
 *
 * Supported formats:
 * - Card spend (EXPENSE, isFromCard = true):
 *   "تم خصم <amount> جم من بطاقة الائتمان رقم <last4> عند <merchant> يوم <date>
 *    الساعة <time> المتاح <available> جم"
 *   - بطاقة الائتمان (credit card)      -> "المتاح" is the available limit  -> creditLimit
 *   - بطاقة الخصم المباشر (debit card)  -> "المتاح" is the account balance  -> balance
 * - Instant transfer in (INCOME, not a card):
 *   "تم إضافة تحويل لحظي لحسابكم رقم <last4> بمبلغ <amount> جم من <name>
 *    رقم مرجعي <reference> يوم <date> الساعة <time>"
 * - Instant transfer out (EXPENSE):
 *   "تم تنفيذ تحويل لحظي من حسابكم رقم <last4> بمبلغ <amount> جم إلى <name> رقم مرجعي <reference> يوم …"
 * - Instant payment (EXPENSE):
 *   "تم خصم مبلغ <amount> جم لحظيا باستخدام (شبكة المدفوعات اللحظية) من حسابكم رقم <last4> عند <merchant>
 *    يوم … رقم مرجعي|مرجع التاجر <reference>"
 * - Returned instant transfer (INCOME):
 *   "تم رد تحويل لحظي لحسابكم رقم <last4> بمبلغ <amount> جم رقم مرجعي <reference> يوم …"
 * - Debit card refund (INCOME, isFromCard = true):
 *   "تم رد مبلغ <amount> EGP لبطاقه الخصم المباشر رقم <last4> الساعه … يوم … الذي تم خصمه من <merchant>"
 *
 * Sender: "BanK-AlAhly" (and DLT-style variants containing ALAHLY).
 */
class NationalBankOfEgyptParser : BankParser() {

    override fun getBankName() = "National Bank of Egypt"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String): Boolean =
        sender.uppercase().replace(SENDER_SEPARATOR, "").contains("ALAHLY")

    private val cardPattern = Regex(
        """تم\s*خصم\s*([\d,]+(?:\.\d+)?)\s*(?:جم|EGP)\s*من\s*بطاقة\s*(الائتمان|الخصم\s*المباشر)\s*""" +
            """رقم\s*(\d{4})\s*(?:عند\s*)?(.+?)\s*يوم.*?المتاح\s*([\d,]+(?:\.\d+)?|\.\d+)""",
        RegexOption.DOT_MATCHES_ALL
    )

    private val transferPattern = Regex(
        """تم\s*[إا]ضافة\s*تحويل\s*لحظي\s*لحسابكم\s*رقم\s*(\d+)\s*بمبلغ\s*([\d,]+(?:\.\d+)?)\s*""" +
            """(?:جم|EGP)\s*من\s*(.+?)\s*رقم\s*مرجعي\s*(\d+)""",
        RegexOption.DOT_MATCHES_ALL
    )

    private class Shape(val regex: Regex, val type: TransactionType, val isFromCard: Boolean = false)

    private val addedShapes = listOf(
        Shape(
            Regex("""^\s*تم\s+تنفيذ\s+تحويل\s+لحظي\s+من\s+حسابكم\s+رقم\s*(?<acct>\d{4})\s+بمبلغ\s+$AMT\s+[إا]لى\s+(?<m>.+?)\s+رقم\s+مرجعي\s+(?<ref>\d+)"""),
            TransactionType.EXPENSE
        ),
        Shape(
            Regex("""^\s*تم\s+خصم\s+مبلغ\s+$AMT\s+لحظيا\s+.+?\s+من\s+حسابكم\s+رقم\s*(?<acct>\d{4})\s+عند\s+(?<m>.+?)\s+يوم.+?(?:رقم\s+مرجعي|مرجع\s+التاجر)\s+(?<ref>\d+)"""),
            TransactionType.EXPENSE
        ),
        Shape(
            Regex("""^\s*تم\s+رد\s+تحويل\s+لحظي\s+لحسابكم\s+رقم\s*(?<acct>\d{4})\s+بمبلغ\s+$AMT\s+رقم\s+مرجعي\s+(?<ref>\d+)(?<m>)"""),
            TransactionType.INCOME
        ),
        Shape(
            Regex("""^\s*تم\s+رد\s+مبلغ\s+$AMT\s+لبطاق[هة]\s+الخصم\s+المباشر\s+رقم\s*(?<acct>\d{4})\s.+?الذي\s+تم\s+خصمه\s+من\s+(?<m>.+?)\s*$(?<ref>)"""),
            TransactionType.INCOME,
            isFromCard = true
        )
    )

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        cardPattern.find(smsBody)?.let { m ->
            val isCreditCard = m.groupValues[2].startsWith("الائتمان")
            val availableField = checkNotNull(m.groups[5])
            val available = amount(availableField.value)
            val reportedCredit = available?.takeIf {
                isCreditCard && CREDIT_MONEY.matches(availableField.value) &&
                    EGP_SUFFIX.matchAt(smsBody, availableField.range.last + 1) != null &&
                    AVAILABLE_LABEL.findAll(smsBody).take(2).count() == 1
            }?.let { ParsedAvailableCredit(it, "EGP") }
            return ParsedTransaction(
                amount = amount(m.groupValues[1]) ?: return null,
                type = TransactionType.EXPENSE,
                merchant = m.groupValues[4].trim(),
                reference = null,
                accountLast4 = m.groupValues[3].takeLast(4),
                balance = if (isCreditCard) null else available,
                creditLimit = if (isCreditCard) available else null,
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                isFromCard = true,
                currency = getCurrency(),
                reportedAvailableCredit = reportedCredit
            )
        }

        transferPattern.find(smsBody)?.let { m ->
            return ParsedTransaction(
                amount = amount(m.groupValues[2]) ?: return null,
                type = TransactionType.INCOME,
                merchant = m.groupValues[3].trim(),
                reference = m.groupValues[4],
                accountLast4 = m.groupValues[1].takeLast(4),
                balance = null,
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                currency = getCurrency()
            )
        }

        for (shape in addedShapes) {
            val m = shape.regex.find(smsBody) ?: continue
            return ParsedTransaction(
                amount = amount(m.groups["amt"]!!.value) ?: return null,
                type = shape.type,
                merchant = m.groups["m"]!!.value.trim().ifEmpty { null },
                reference = m.groups["ref"]!!.value.ifEmpty { null },
                accountLast4 = m.groups["acct"]!!.value,
                balance = null,
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                isFromCard = shape.isFromCard,
                currency = getCurrency()
            )
        }

        return null
    }

    private fun amount(raw: String): BigDecimal? = raw.replace(",", "").toBigDecimalOrNull()

    private companion object {
        const val AMT = """(?<amt>\d[\d,]*(?:\.\d+)?)\s*(?:جم|EGP)"""
        val AVAILABLE_LABEL = Regex("المتاح")
        val EGP_SUFFIX = Regex("""\s*(?:جم|EGP)(?![\p{L}\p{N}]|\s+(?:[A-Z]{3}|جم)(?![\p{L}\p{N}]))""")
        val CREDIT_MONEY = Regex("""(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?""")
        val SENDER_SEPARATOR = Regex("""[\s\-_]""")
    }
}
