package dev.ahmedashraaff.daftar.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Times are epoch milliseconds. Amounts are in the currency's smallest unit.

/** [GOLD] is weighed in grams; its currency is one of [dev.ahmedashraaff.daftar.data.GOLD]. */
enum class AccountType { BANK, CARD, WALLET, CASH, GOLD }

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val currency: String,
    val last4: String? = null,
    /** What the account held at [openingAt]. Older transactions never change the balance. */
    val openingBalanceMinor: Long = 0,
    val openingAt: Long = 0,
    /** What the bank last said it held, at the time of that payment. Below zero is owed. */
    val reportedBalanceMinor: Long? = null,
    val reportedBalanceAt: Long? = null,
    /** All a credit card may owe, from the user. Banks only tell what is left of it, so without this the debt is unknown. */
    val creditLimitMinor: Long? = null,
)

/**
 * Which account a message is about. [name] is the parser's bank name with the last four
 * digits, or an SMS sender or app with empty digits once the user has picked its account.
 */
@Entity(
    tableName = "account_links",
    primaryKeys = ["name", "last4"],
    foreignKeys = [ForeignKey(Account::class, ["id"], ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId")],
)
data class AccountLink(val name: String, val last4: String, val accountId: Long)

/** [CORRECTION] adjusts a balance without being spending or income. Its sides work as in a transfer. */
enum class TransactionType { EXPENSE, INCOME, TRANSFER, REFUND, CORRECTION }

/** Only [UNREVIEWED] and [CONFIRMED] count in totals. */
enum class TransactionState { UNREVIEWED, CONFIRMED, NEEDS_CHECK, DISMISSED }

/** For a transfer, money left [accountId] and reached [otherAccountId]; either may be unknown. */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(Account::class, ["id"], ["accountId"]),
        ForeignKey(Account::class, ["id"], ["otherAccountId"]),
        ForeignKey(Category::class, ["id"], ["categoryId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(Transaction::class, ["id"], ["duplicateOfId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(Transaction::class, ["id"], ["feeOfId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [
        Index("accountId"), Index("otherAccountId"), Index("categoryId"), Index("duplicateOfId"), Index("feeOfId"),
        Index("amountMinor", "currency"), Index("time"),
    ],
)
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val otherAccountId: Long? = null,
    val amountMinor: Long,
    val currency: String,
    /**
     * Pounds for one unit of [currency] when this was recorded, in millionths. Null until a rate is known. For pounds
     * that moved in or out of an account in another currency, it is the rate of that account's, for its balance.
     */
    val egpRateMicros: Long? = null,
    val type: TransactionType,
    val merchant: String?,
    val categoryId: Long? = null,
    val time: Long,
    val state: TransactionState,
    val isCardPurchase: Boolean = false,
    /** Set with NEEDS_CHECK when this may be the same payment as another one. Not counted until settled. */
    val duplicateOfId: Long? = null,
    /** The transfer that this is InstaPay's fee for. It is paid from the same account at the same time, and counts when that one does. */
    val feeOfId: Long? = null,
)

/** Money back [refundId] repays purchase [purchaseId]. How much of it goes to each purchase follows from [sharesOf]. */
@Entity(
    tableName = "repayments",
    primaryKeys = ["refundId", "purchaseId"],
    foreignKeys = [
        ForeignKey(Transaction::class, ["id"], ["refundId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Transaction::class, ["id"], ["purchaseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("purchaseId")],
)
data class Repayment(val refundId: Long, val purchaseId: Long)

/** Up to 0.6.0 Daftar also read notifications of apps the user picked. What came from them is still in the records. */
enum class Source { SMS, NOTIFICATION }

/** [UNSURE] has an amount but does not look like a payment. [IGNORED] is kept for 30 days. */
enum class Outcome { RECORDED, UNSURE, IGNORED }

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(Transaction::class, ["id"], ["transactionId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("transactionId"), Index("sender", "arrivedAt"), Index("outcome")],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: Source,
    /** SMS sender name, or the package name of the app that posted the notification. */
    val sender: String,
    val text: String,
    /** Service-centre time of an SMS; null when the phone did not keep it. */
    val sentAt: Long?,
    val arrivedAt: Long,
    /** Row in the phone's SMS inbox, once the message has been seen there. */
    val inboxId: Long?,
    val seenLive: Boolean,
    /** Imported on the first run, before the user had the app. */
    val isHistory: Boolean,
    /** Only on messages from a [Source.NOTIFICATION]. */
    val notificationKey: String? = null,
    val transactionTime: Long? = null,
    val reference: String? = null,
    /** Which side of the transaction this message reported. */
    val isMoneyOut: Boolean? = null,
    val transactionId: Long? = null,
    val outcome: Outcome,
)

/** The user said messages from here are never payments. Bank parsers still read them. */
@Entity(tableName = "ignored_senders")
data class IgnoredSender(@PrimaryKey val sender: String)

@Entity(
    tableName = "categories",
    foreignKeys = [ForeignKey(Category::class, ["id"], ["parentId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("parentId")],
)
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameEn: String,
    val nameAr: String,
    val icon: String,
    val color: Int,
    val parentId: Long? = null,
)

/** The category last chosen for a merchant, by [merchantKey]. */
@Entity(
    tableName = "merchant_categories",
    foreignKeys = [ForeignKey(Category::class, ["id"], ["categoryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("categoryId")],
)
data class MerchantCategory(@PrimaryKey val merchant: String, val categoryId: Long)

/** A monthly limit in pounds. [categoryId] is 0 for the overall limit. */
@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey val categoryId: Long,
    val limitMinor: Long,
    /** Month and percentage last warned about, such as "2026-12 80", so each warning is given once. */
    val lastAlert: String? = null,
)

/** Entered by hand. Transactions keep the rate they were recorded with. */
@Entity(tableName = "currency_rates")
data class CurrencyRate(@PrimaryKey val currency: String, val egpRateMicros: Long, val setAt: Long)
