package dev.ahmedashraaff.daftar.ui

import android.content.res.Resources
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Bill
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.INSTAPAY_FEE
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionType

// What things are called, for screens and notifications alike.

fun TransactionRow.title(resources: Resources): String {
    val merchant = transaction.merchant
    return when (transaction.type) {
        TransactionType.TRANSFER -> resources.getString(
            when {
                otherType == AccountType.CASH -> R.string.cash_withdrawal
                otherType == AccountType.CARD -> R.string.card_payment
                else -> R.string.transfer
            },
        )
        TransactionType.REFUND ->
            merchant?.let { resources.getString(R.string.refund_from, isolate(it)) } ?: resources.getString(R.string.refund)
        TransactionType.EXPENSE -> if (merchant == INSTAPAY_FEE) resources.getString(R.string.instapay_fee) else merchant ?: sender ?: resources.getString(R.string.spending)
        TransactionType.INCOME -> merchant ?: resources.getString(R.string.money_in)
        TransactionType.CORRECTION -> resources.getString(R.string.balance_correction)
    }
}

/** [title] where a sign and a colour already say that money came back. */
fun TransactionRow.shortTitle(resources: Resources): String =
    transaction.merchant?.takeIf { transaction.type == TransactionType.REFUND }?.let(::isolate) ?: title(resources)

/** What goes before the amount. */
val TransactionRow.sign: String get() = when (transaction.type) {
    TransactionType.EXPENSE, TransactionType.TRANSFER -> ""
    TransactionType.INCOME, TransactionType.REFUND -> "+"
    TransactionType.CORRECTION -> if (transaction.accountId == null) "+" else "−"
}

/** The account it happened on, or both ends of a transfer. */
fun TransactionRow.accountsText(resources: Resources): String? {
    val from = accountLabel(resources, accountName, accountLast4, accountType)
    val to = if (otherType == AccountType.CASH) null else accountLabel(resources, otherName, otherLast4, otherType)
    return when {
        from != null && to != null -> resources.getString(R.string.from_to, from, to)
        to != null -> resources.getString(R.string.to_account, to)
        else -> from
    }
}

/** A bill made from a payment without a name goes by its category. */
fun Bill.label(category: Category?, resources: Resources): String =
    name.ifEmpty { category?.name(resources) ?: resources.getString(R.string.spending) }

fun Account.label(resources: Resources): String = accountLabel(resources, name, last4, type).orEmpty()

private fun accountLabel(resources: Resources, name: String?, last4: String?, type: AccountType?): String? = when {
    name == null -> null
    // The cash account has no name of its own, so it follows the app's language.
    type == AccountType.CASH && name.isEmpty() -> resources.getString(R.string.cash)
    else -> isolate(listOfNotNull(name, last4).joinToString(" "))
}

/** "USD", or "21 karat gold". */
fun currencyName(currency: String, resources: Resources): String =
    GOLD[currency]?.let { resources.getString(R.string.karat_gold, it.toString()) } ?: currency

fun Category.name(resources: Resources): String =
    if (resources.configuration.locales[0].language == "ar") nameAr else nameEn
