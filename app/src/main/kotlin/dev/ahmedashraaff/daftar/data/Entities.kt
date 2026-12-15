package dev.ahmedashraaff.daftar.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Times are epoch milliseconds. Amounts are in the currency's smallest unit.

enum class AccountType { BANK, CARD, WALLET, CASH }

@Entity(tableName = "accounts", indices = [Index("bank", "last4", unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val currency: String,
    /** Name of the bank whose messages mention this account; null for Cash. */
    val bank: String?,
    val last4: String?,
    val reportedBalanceMinor: Long? = null,
    val reportedBalanceAt: Long? = null,
)

enum class TransactionType { EXPENSE, INCOME, TRANSFER, REFUND }

enum class TransactionState { UNREVIEWED, CONFIRMED, NEEDS_CHECK, DISMISSED }

/** For a transfer, money left [accountId] and reached [otherAccountId]; either may be unknown. */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(Account::class, ["id"], ["accountId"]),
        ForeignKey(Account::class, ["id"], ["otherAccountId"]),
        ForeignKey(Transaction::class, ["id"], ["duplicateOfId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("accountId"), Index("otherAccountId"), Index("duplicateOfId"), Index("amountMinor", "currency"), Index("time")],
)
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val otherAccountId: Long?,
    val amountMinor: Long,
    val currency: String,
    val type: TransactionType,
    val merchant: String?,
    val time: Long,
    val state: TransactionState,
    val isCardPurchase: Boolean,
    /** Set with NEEDS_CHECK when this may be the same payment as another one. Not counted until settled. */
    val duplicateOfId: Long? = null,
)

enum class Source { SMS, NOTIFICATION }

enum class Outcome { RECORDED, NOT_READ }

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(Transaction::class, ["id"], ["transactionId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("transactionId"), Index("sender", "arrivedAt")],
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
    val notificationKey: String?,
    val transactionTime: Long? = null,
    val reference: String? = null,
    /** Which side of the transaction this message reported. */
    val isMoneyOut: Boolean? = null,
    val transactionId: Long? = null,
    val outcome: Outcome,
)
