package dev.ahmedashraaff.daftar.parsers

import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.bank.BankParserFactory
import java.time.Instant
import java.util.Currency

/** [TRANSFER_OUT] and [TRANSFER_IN] are moves between the user's own accounts, stated by the message itself. */
enum class Kind(val isMoneyOut: Boolean) {
    EXPENSE(true),
    INCOME(false),
    REFUND(false),
    TRANSFER_OUT(true),
    TRANSFER_IN(false),
    CASH_WITHDRAWAL(true),
}

/** One bank message in Daftar's terms. Amounts are in the currency's smallest unit. */
data class BankTransaction(
    val bank: String,
    val kind: Kind,
    val amountMinor: Long,
    val currency: String,
    /** Currency the account is kept in; differs from [currency] for a foreign purchase. */
    val accountCurrency: String,
    /** Empty when the bank never names the account, so all its messages are about the same one. */
    val accountLast4: String?,
    /** The user's other account, when a transfer message names both. */
    val otherAccountLast4: String?,
    /** True when the message itself shows the account is a credit card. */
    val isCreditCard: Boolean,
    /** Paid by card at a merchant, as opposed to sent to a person or account. */
    val isCardPurchase: Boolean,
    val merchant: String?,
    val reference: String?,
    val occurredAt: Instant,
    /** When it can have been at the earliest: the start of that day when the message tells no more than the day. */
    val earliestAt: Instant,
    val balanceMinor: Long?,
    /** What a credit card may still spend, in [accountCurrency]. */
    val availableCreditMinor: Long?,
    /** The part of [amountMinor] that InstaPay kept, where the amount shows it. */
    val instaPayFeeMinor: Long?,
)

/** Whether any bank parser claims this sender. */
fun isBankSender(sender: String): Boolean = BankParserFactory.getParser(sender) != null

/** Reads a message from a known bank, or returns null when no parser recognises it. */
fun readBankMessage(body: String, sender: String, arrivedAt: Instant): BankTransaction? {
    if (body.length > LONGEST_MESSAGE) return null
    // A parser crash counts as "no match", so one odd message never stops capture.
    val parsed = runCatching {
        BankParserFactory.parse(body, sender, arrivedAt.toEpochMilli())
    }.getOrNull() ?: return null
    val isCreditCard = parsed.type == TransactionType.CREDIT ||
        parsed.creditLimit != null ||
        (parsed.type == TransactionType.TRANSFER && parsed.isFromCard) ||
        parsed.reportedAvailableCredit != null ||
        (parsed.isFromCard && CREDIT_CARD.containsMatchIn(body))
    val kind = kindOf(parsed, body, isCreditCard) ?: return null
    val amountMinor = minorUnits(parsed.amount, parsed.currency) ?: return null
    val occurredAt = transactionTime(body, arrivedAt)
    val mayHaveFee = kind == Kind.EXPENSE && !parsed.isFromCard && parsed.currency == "EGP" &&
        hasInstaPayFees(occurredAt) && isInstaPayTransfer(body)
    return BankTransaction(
        bank = parsed.bankName,
        kind = kind,
        amountMinor = amountMinor,
        currency = parsed.currency,
        accountCurrency = parsed.accountCurrency ?: parsed.currency,
        accountLast4 = parsed.accountLast4,
        otherAccountLast4 = (if (kind == Kind.TRANSFER_OUT) parsed.toAccount else parsed.fromAccount)
            ?.takeIf { it != parsed.accountLast4 },
        isCreditCard = isCreditCard,
        isCardPurchase = kind == Kind.EXPENSE && parsed.isFromCard,
        merchant = parsed.merchant?.takeIf(String::isNotBlank),
        reference = parsed.reference?.takeIf(String::isNotBlank),
        occurredAt = occurredAt,
        earliestAt = if (tellsOnlyTheDay(body)) startOfDay(occurredAt) else occurredAt,
        balanceMinor = parsed.balance?.let { minorUnits(it, parsed.accountCurrency ?: parsed.currency) },
        // PennyWise's creditLimit is what is left of the limit.
        availableCreditMinor = parsed.creditLimit?.takeIf { isCreditCard }?.let { minorUnits(it, parsed.accountCurrency ?: parsed.currency) },
        instaPayFeeMinor = if (mayHaveFee) instaPayFee(amountMinor) else null,
    )
}

private fun kindOf(parsed: ParsedTransaction, body: String, isCreditCard: Boolean): Kind? = when (parsed.type) {
    // PennyWise's CREDIT means "spent on a credit card".
    TransactionType.EXPENSE, TransactionType.CREDIT, TransactionType.INVESTMENT ->
        if (isWithdrawal(parsed, body)) Kind.CASH_WITHDRAWAL else Kind.EXPENSE
    TransactionType.INCOME -> when {
        REFUND.containsMatchIn(body) -> Kind.REFUND
        isCreditCard -> Kind.TRANSFER_IN
        else -> Kind.INCOME
    }
    TransactionType.TRANSFER -> if (parsed.fromAccount != null) Kind.TRANSFER_OUT else Kind.TRANSFER_IN
    TransactionType.BALANCE_UPDATE -> null
}

private fun isWithdrawal(parsed: ParsedTransaction, body: String) =
    ATM.containsMatchIn(parsed.merchant.orEmpty()) || WITHDRAWN.containsMatchIn(body)

private fun minorUnits(amount: java.math.BigDecimal, currency: String): Long? = runCatching {
    amount.movePointRight(Currency.getInstance(currency).defaultFractionDigits).longValueExact()
}.getOrNull()?.takeIf { it >= 0 }

/** Far longer than any bank message. Some copied patterns slow down badly on huge texts. */
private const val LONGEST_MESSAGE = 2000

private val CREDIT_CARD = Regex("""الائتمان|credit\s+card""", RegexOption.IGNORE_CASE)
private val REFUND = Regex("""(?<!\p{L})(?:تم\s+رد|[إا]?سترداد)(?!\p{L})|\brefund(?:ed)?\b""", RegexOption.IGNORE_CASE)
private val ATM = Regex("""\bATM(?!\p{L})""", RegexOption.IGNORE_CASE)
private val WITHDRAWN = Regex("""(?<!\p{L})و?تم\s+سحب(?!\p{L})|\bwithdrawn\b""", RegexOption.IGNORE_CASE)
