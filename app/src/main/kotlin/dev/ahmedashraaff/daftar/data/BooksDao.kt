package dev.ahmedashraaff.daftar.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A transaction with the names a screen shows next to it. */
data class TransactionRow(
    @Embedded val transaction: Transaction,
    val accountName: String?,
    val accountLast4: String?,
    val accountType: AccountType?,
    val otherName: String?,
    val otherLast4: String?,
    val otherType: AccountType?,
    @Embedded(prefix = "c_") val category: Category?,
    /** Sender of the first message, or null when entered by hand. */
    val sender: String?,
)

/** A transaction to ask about. [text] is what its first message said, and [isHistory] whether any came with old messages. */
data class ReviewRow(@Embedded val row: TransactionRow, val text: String?, val isHistory: Boolean)

/** Who sent the first message about a transaction. */
data class FirstSender(val transactionId: Long, val sender: String, val arrivedAt: Long)

/** [movedMinor] is what transactions since the last known balance add up to, in the account's own currency. */
data class AccountRow(@Embedded val account: Account, val movedMinor: Long, val transactionCount: Int) {

    /** Null for a bank account that never reported a balance: a sum of some movements would only look like one. */
    val balanceMinor: Long?
        get() = account.reportedBalanceMinor?.plus(movedMinor)
            ?: (account.openingBalanceMinor + movedMinor).takeIf { account.type == AccountType.CASH || account.openingAt > 0 }
}

/** What screens read, and the simple settings they change. */
@Dao
interface BooksDao {

    @Query("$ROWS WHERE t.state != 'DISMISSED' AND t.time >= :from AND t.time < :until $NEWEST_FIRST")
    fun rows(from: Long, until: Long): Flow<List<TransactionRow>>

    /** The last [count] of them, whenever they were. */
    @Query("$ROWS WHERE t.state != 'DISMISSED' $NEWEST_FIRST LIMIT :count")
    fun latest(count: Int): Flow<List<TransactionRow>>

    /** The transactions of [rows], for sums that need no names. */
    @Query("SELECT * FROM transactions t WHERE t.state != 'DISMISSED' AND t.time >= :from AND t.time < :until $NEWEST_FIRST")
    fun between(from: Long, until: Long): Flow<List<Transaction>>

    /**
     * Every transaction, newest first. The names are looked up here and not joined to each row, so rows share them.
     * ponytail: searched and filtered in memory, which is fine for years of one person's spending.
     */
    @androidx.room.Transaction
    suspend fun allRows(): List<TransactionRow> {
        val accounts = allAccounts().associateBy { it.id }
        val categories = allCategories().associateBy { it.id }
        val senders = firstSenders().associate { it.transactionId to it.sender }
        return newestFirst().map {
            val account = accounts[it.accountId]
            val other = accounts[it.otherAccountId]
            TransactionRow(
                it, account?.name, account?.last4, account?.type, other?.name, other?.last4, other?.type, categories[it.categoryId], senders[it.id],
            )
        }
    }

    /** The first of [allRows], to show while the rest is read: at least [count] of them, up to the end of a moment. */
    @Query("$ROWS WHERE t.time >= COALESCE((SELECT time FROM transactions ORDER BY time DESC LIMIT 1 OFFSET :count), -9223372036854775808) $NEWEST_FIRST")
    suspend fun newestRows(count: Int): List<TransactionRow>

    @Query("SELECT * FROM transactions t $NEWEST_FIRST")
    suspend fun newestFirst(): List<Transaction>

    @Query("SELECT * FROM accounts")
    suspend fun allAccounts(): List<Account>

    @Query("SELECT * FROM categories")
    suspend fun allCategories(): List<Category>

    /** SQLite takes the sender from the row that has the minimum. */
    @Query("SELECT transactionId, sender, MIN(arrivedAt) AS arrivedAt FROM messages WHERE transactionId IS NOT NULL GROUP BY transactionId")
    suspend fun firstSenders(): List<FirstSender>

    /** What was guessed, and received money that may pay the user back. Whatever else is counted needs no answer. */
    @Query("SELECT r.*, $FIRST_TEXT, $IS_HISTORY AS isHistory FROM ($ROWS WHERE t.state = 'NEEDS_CHECK' OR (t.state = 'UNREVIEWED' AND t.type = 'INCOME')) r ORDER BY r.time DESC")
    fun toReview(): Flow<List<ReviewRow>>

    /** How many of [toReview] were guessed from a new message. */
    @Query("SELECT COUNT(*) FROM transactions r WHERE r.state = 'NEEDS_CHECK' AND NOT $IS_HISTORY")
    fun newGuesses(): Flow<Int>

    @Query(MONEY_IN)
    fun moneyIn(): Flow<List<Transaction>>

    /** Money back that nobody has said the purchase of, newest first. In any category but [people] it was given one on purpose. */
    @Query(
        """
        $ROWS WHERE t.type = 'REFUND' AND t.state IN ('UNREVIEWED', 'CONFIRMED') AND (t.categoryId IS NULL OR t.categoryId = :people)
            AND NOT EXISTS (SELECT 1 FROM repayments r WHERE r.refundId = t.id)
        ORDER BY t.time DESC, t.id DESC
        """,
    )
    fun unmatchedRefunds(people: Long): Flow<List<TransactionRow>>

    /** Every link, for [sharesOf]. There are only as many as paybacks the user has matched. */
    @androidx.room.Transaction
    @Query("SELECT * FROM repayments")
    fun repayments(): Flow<List<Repaid>>

    @Query("$ROWS WHERE t.id IN (:ids) ORDER BY t.time DESC")
    fun rowsOf(ids: List<Long>): Flow<List<TransactionRow>>

    @Query("$ROWS WHERE t.id = :id")
    fun row(id: Long): Flow<TransactionRow?>

    @Query("SELECT * FROM messages WHERE transactionId = :transactionId ORDER BY arrivedAt")
    fun messages(transactionId: Long): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE outcome = :outcome ORDER BY arrivedAt DESC")
    fun messages(outcome: Outcome): Flow<List<Message>>

    /**
     * A balance the bank reported has everything up to its own payment in it. Whether a payment came later goes by the
     * time its own bank gave, because the user may have typed it in, or moved it to another day. A fee goes by its transfer. A payment in another
     * currency than the account's counts at its stored rate, and not at all while there is none.
     */
    fun accounts(): Flow<List<AccountRow>> = accounts(inThousandths = currenciesWith(3), whole = currenciesWith(0))

    /** The currencies are the ones whose smallest unit is not a hundredth. */
    @Query(
        """
        SELECT a.*, COALESCE((
            SELECT SUM(CASE
                WHEN t.accountId = t.otherAccountId THEN 0
                WHEN t.otherAccountId = a.id THEN 1
                WHEN t.type IN ('INCOME', 'REFUND') THEN 1
                ELSE -1 END * $IN_THE_ACCOUNTS_CURRENCY)
            FROM transactions t
            WHERE (t.accountId = a.id OR t.otherAccountId = a.id)
              AND t.state IN ('UNREVIEWED', 'CONFIRMED')
              AND CASE WHEN a.reportedBalanceAt IS NULL THEN t.time >= a.openingAt ELSE $TIME_AT_THE_ACCOUNT > a.reportedBalanceAt END
            ), 0) AS movedMinor,
            (SELECT COUNT(*) FROM transactions t WHERE t.accountId = a.id OR t.otherAccountId = a.id) AS transactionCount
        FROM accounts a ORDER BY a.type = 'CASH' DESC, transactionCount DESC, a.id
        """,
    )
    fun accounts(inThousandths: List<String>, whole: List<String>): Flow<List<AccountRow>>

    @Query("SELECT * FROM account_links WHERE accountId = :accountId ORDER BY name, last4")
    fun links(accountId: Long): Flow<List<AccountLink>>

    @Delete suspend fun delete(link: AccountLink)

    @Query("SELECT * FROM categories ORDER BY id")
    fun categories(): Flow<List<Category>>

    @Query("SELECT * FROM budgets")
    fun budgets(): Flow<List<Budget>>

    @Query("SELECT * FROM currency_rates ORDER BY currency")
    fun rates(): Flow<List<CurrencyRate>>

    @Query("SELECT currency FROM transactions WHERE currency != 'EGP' UNION SELECT currency FROM accounts WHERE currency != 'EGP' ORDER BY currency")
    fun foreignCurrencies(): Flow<List<String>>

    @Query("SELECT sender FROM ignored_senders ORDER BY sender")
    fun ignoredSenders(): Flow<List<String>>

    @Upsert suspend fun save(category: Category)
    @Upsert suspend fun save(budget: Budget)
    @Upsert suspend fun save(rate: CurrencyRate)

    @Query("SELECT * FROM bills ORDER BY id")
    fun bills(): Flow<List<Bill>>

    @Query(PAID_BILLS)
    fun billPayments(): Flow<List<PaidBill>>

    @Query("SELECT * FROM bill_refusals")
    fun billRefusals(): Flow<List<BillRefusal>>

    @Query("SELECT merchant FROM one_off_merchants")
    fun oneOffMerchants(): Flow<List<String>>

    @Query(
        """
        SELECT t.*, EXISTS (SELECT 1 FROM messages m WHERE m.transactionId = t.id) AS isHeard FROM transactions t
        WHERE t.type = 'EXPENSE' AND t.state != 'DISMISSED' AND t.duplicateOfId IS NULL AND t.feeOfId IS NULL AND t.time >= :from ORDER BY t.time DESC
        """,
    )
    fun spentSince(from: Long): Flow<List<Spent>>

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteBudget(categoryId: Long)

    /**
     * A first rate also covers what was bought before it was known. Later rates never change the past. Pounds that moved
     * in or out of an account in [currency] keep its rate, see [Transaction.egpRateMicros].
     */
    @Query(
        """
        UPDATE transactions SET egpRateMicros = :egpRateMicros
        WHERE egpRateMicros IS NULL AND (currency = :currency OR currency = 'EGP' AND :currency = COALESCE(
            (SELECT a.currency FROM accounts a WHERE a.id = accountId AND a.currency != 'EGP'),
            (SELECT a.currency FROM accounts a WHERE a.id = otherAccountId AND a.currency != 'EGP')))
        """,
    )
    suspend fun fillMissingRates(currency: String, egpRateMicros: Long)

    @Query("SELECT * FROM transactions WHERE categoryId IS NULL AND merchant IS NOT NULL AND type IN ('EXPENSE', 'REFUND')")
    suspend fun uncategorised(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE categoryId = :categoryId AND merchant IS NOT NULL AND type IN ('EXPENSE', 'REFUND') AND state != 'DISMISSED'")
    suspend fun namedIn(categoryId: Long): List<Transaction>
}

/** Every payment of a bill, with what is known about its transaction. */
const val PAID_BILLS = """
    SELECT p.*, t.amountMinor AS amountMinor, t.time AS time, t.state AS state,
        EXISTS (SELECT 1 FROM messages m WHERE m.transactionId = p.transactionId) AS isHeard
    FROM bill_payments p LEFT JOIN transactions t ON t.id = p.transactionId"""

private const val ROWS = """
    SELECT t.*,
        a.name AS accountName, a.last4 AS accountLast4, a.type AS accountType,
        o.name AS otherName, o.last4 AS otherLast4, o.type AS otherType,
        c.id AS c_id, c.nameEn AS c_nameEn, c.nameAr AS c_nameAr, c.icon AS c_icon, c.color AS c_color, c.parentId AS c_parentId,
        (SELECT m.sender FROM messages m WHERE m.transactionId = t.id ORDER BY m.arrivedAt LIMIT 1) AS sender
    FROM transactions t
    LEFT JOIN accounts a ON a.id = t.accountId
    LEFT JOIN accounts o ON o.id = t.otherAccountId
    LEFT JOIN categories c ON c.id = t.categoryId"""

private const val FIRST_TEXT = "(SELECT m.text FROM messages m WHERE m.transactionId = r.id ORDER BY m.arrivedAt LIMIT 1) AS text"
private const val IS_HISTORY = "EXISTS (SELECT 1 FROM messages m WHERE m.transactionId = r.id AND m.isHistory)"

/** A fee comes right after its transfer. */
private const val NEWEST_FIRST = "ORDER BY t.time DESC, COALESCE(t.feeOfId, t.id) DESC, t.feeOfId IS NOT NULL"

/** When the bank of account a says that transaction t happened. A fee has the messages of its transfer. */
const val TIME_AT_THE_ACCOUNT = """COALESCE(
    (SELECT MIN(m.transactionTime) FROM messages m WHERE m.transactionId = COALESCE(t.feeOfId, t.id) AND m.isMoneyOut = (t.accountId = a.id)),
    (SELECT MIN(m.transactionTime) FROM messages m WHERE m.transactionId = COALESCE(t.feeOfId, t.id)),
    t.time)"""

/** What transaction t is in the currency of account a: over pounds, at the rate of that day where one was stored. */
private const val IN_THE_ACCOUNTS_CURRENCY = """
    CASE WHEN t.currency = a.currency THEN t.amountMinor ELSE CAST(ROUND(
        1.0 * t.amountMinor
        * CASE t.currency WHEN 'EGP' THEN 1000000 ELSE COALESCE(t.egpRateMicros, (SELECT r.egpRateMicros FROM currency_rates r WHERE r.currency = t.currency)) END
        * CASE WHEN a.currency IN (:inThousandths) THEN 1000 WHEN a.currency IN (:whole) THEN 1 ELSE 100 END
        / CASE WHEN t.currency IN (:inThousandths) THEN 1000 WHEN t.currency IN (:whole) THEN 1 ELSE 100 END
        / CASE a.currency WHEN 'EGP' THEN 1000000 ELSE COALESCE(
            CASE WHEN t.currency = 'EGP' AND (t.accountId IS NULL OR t.accountId = a.id
                OR (SELECT f.currency FROM accounts f WHERE f.id = t.accountId) IN ('EGP', a.currency)) THEN t.egpRateMicros END,
            (SELECT r.egpRateMicros FROM currency_rates r WHERE r.currency = a.currency)) END
    ) AS INTEGER) END"""
