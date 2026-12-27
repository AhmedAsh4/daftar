package dev.ahmedashraaff.daftar.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

/** What recording and correcting transactions needs. Screens read through [BooksDao]. */
@Dao
interface LedgerDao {
    @Insert suspend fun insert(account: Account): Long
    @Insert suspend fun insert(transaction: Transaction): Long
    @Insert suspend fun insert(message: Message): Long
    @Update suspend fun update(account: Account)
    @Update suspend fun update(transaction: Transaction)
    @Update suspend fun update(message: Message)
    @Upsert suspend fun save(link: AccountLink)
    @Upsert suspend fun save(sender: IgnoredSender)
    @Upsert suspend fun save(merchant: MerchantCategory)
    @Delete suspend fun delete(account: Account)
    @Delete suspend fun delete(transaction: Transaction)
    @Delete suspend fun delete(sender: IgnoredSender)

    /** Only totals, so a debug build can be checked on a real phone without showing anything personal. */
    @Query(
        """
        SELECT 'accounts=' || (SELECT COUNT(*) FROM accounts)
            || ' transactions=' || (SELECT COUNT(*) FROM transactions)
            || ' transfers=' || (SELECT COUNT(*) FROM transactions WHERE type = 'TRANSFER')
            || ' recorded=' || (SELECT COUNT(*) FROM messages WHERE outcome = 'RECORDED')
            || ' unsure=' || (SELECT COUNT(*) FROM messages WHERE outcome = 'UNSURE')
            || ' ignored=' || (SELECT COUNT(*) FROM messages WHERE outcome = 'IGNORED')
        """,
    )
    suspend fun totals(): String

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun account(id: Long): Account?

    @Query("SELECT a.* FROM accounts a JOIN account_links l ON l.accountId = a.id WHERE l.name = :name AND l.last4 = :last4")
    suspend fun linkedAccount(name: String, last4: String): Account?

    @Query("SELECT * FROM accounts WHERE type = 'CASH' LIMIT 1")
    suspend fun cashAccount(): Account?

    /** Money received by an account that turns out to be a credit card was a card payment all along. */
    @Query(
        """
        UPDATE transactions SET type = 'TRANSFER', otherAccountId = accountId, accountId = NULL, categoryId = NULL
        WHERE type = 'INCOME' AND accountId = :cardId
        """,
    )
    suspend fun incomeToCardPayments(cardId: Long)

    @Query("UPDATE transactions SET accountId = :to WHERE accountId = :from")
    suspend fun moveMoneyOut(from: Long, to: Long)

    @Query("UPDATE transactions SET otherAccountId = :to WHERE otherAccountId = :from")
    suspend fun moveMoneyIn(from: Long, to: Long)

    @Query("UPDATE account_links SET accountId = :to WHERE accountId = :from")
    suspend fun moveLinks(from: Long, to: Long)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun transaction(id: Long): Transaction?

    @Query("SELECT * FROM transactions")
    suspend fun transactions(): List<Transaction>

    @Query("SELECT DISTINCT transactionId FROM messages WHERE transactionId IS NOT NULL")
    suspend fun idsWithMessages(): List<Long>

    @Query(
        """
        DELETE FROM transactions WHERE id BETWEEN :first AND :last
            AND id NOT IN (SELECT transactionId FROM messages WHERE transactionId IS NOT NULL)
        """,
    )
    suspend fun deleteWithoutMessages(first: Long, last: Long)

    @Query(
        """
        SELECT EXISTS (SELECT 1 FROM transactions WHERE accountId = :accountId OR otherAccountId = :accountId)
            OR EXISTS (SELECT 1 FROM account_links WHERE accountId = :accountId)
        """,
    )
    suspend fun isUsed(accountId: Long): Boolean

    @Query("SELECT * FROM transactions WHERE amountMinor = :amountMinor AND currency = :currency AND state != 'DISMISSED' AND duplicateOfId IS NULL")
    suspend fun transactionsOf(amountMinor: Long, currency: String): List<Transaction>

    @Query(MONEY_IN)
    suspend fun moneyIn(): List<Transaction>

    @Query("UPDATE transactions SET duplicateOfId = :to WHERE duplicateOfId = :from")
    suspend fun moveDuplicates(from: Long, to: Long)

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun message(id: Long): Message?

    @Query("SELECT * FROM messages WHERE transactionId IN (:transactionIds)")
    suspend fun messagesOf(transactionIds: List<Long>): List<Message>

    @Query("UPDATE messages SET transactionId = :to WHERE transactionId = :from")
    suspend fun moveMessages(from: Long, to: Long)

    @Query("SELECT * FROM messages WHERE source = :source AND sender = :sender AND text = :text")
    suspend fun sameText(source: Source, sender: String, text: String): List<Message>

    /** Messages behind guesses that nobody has checked and that name no place yet, newest first. */
    @Query(
        """
        SELECT * FROM messages WHERE transactionId IN (
            SELECT id FROM transactions WHERE state = 'NEEDS_CHECK' AND duplicateOfId IS NULL AND merchant IS NULL
        ) ORDER BY id DESC
        """,
    )
    suspend fun openGuesses(): List<Message>

    /** Changes whenever [answered] does, and is much cheaper to ask for. */
    @Query(
        """
        SELECT COUNT(*) || ' ' || COALESCE(SUM(m.id), 0) || ' ' || COALESCE(SUM(CASE WHEN t.state = 'DISMISSED' THEN m.id END), 0)
            || ' ' || COALESCE(SUM(t.state = 'DISMISSED'), 0)
        FROM messages m JOIN transactions t ON t.id = m.transactionId WHERE t.state != 'NEEDS_CHECK'
        """,
    )
    suspend fun answers(): String

    /** Messages whose transaction is settled, newest first: the dismissed ones, or those that count. */
    @Query(
        """
        SELECT m.* FROM messages m JOIN transactions t ON t.id = m.transactionId
        WHERE t.state != 'NEEDS_CHECK' AND (t.state = 'DISMISSED') = :isDismissed
        ORDER BY m.arrivedAt DESC, m.id DESC LIMIT :limit
        """,
    )
    suspend fun answered(isDismissed: Boolean, limit: Int): List<Message>

    @Query("SELECT * FROM messages WHERE outcome != 'RECORDED'")
    suspend fun unrecorded(): List<Message>

    @Query("DELETE FROM messages WHERE outcome = 'IGNORED' AND arrivedAt < :before")
    suspend fun deleteIgnored(before: Long)

    @Query("UPDATE messages SET outcome = 'IGNORED' WHERE outcome = 'UNSURE' AND sender = :sender")
    suspend fun ignoreUnsure(sender: String)

    @Query("SELECT EXISTS (SELECT 1 FROM ignored_senders WHERE sender = :sender)")
    suspend fun isIgnored(sender: String): Boolean

    @Query("SELECT categoryId FROM merchant_categories WHERE merchant = :merchant")
    suspend fun categoryOf(merchant: String): Long?

    @Query("SELECT EXISTS (SELECT 1 FROM categories WHERE id = :id)")
    suspend fun categoryExists(id: Long): Boolean

    @Query("SELECT egpRateMicros FROM currency_rates WHERE currency = :currency")
    suspend fun rate(currency: String): Long?
}
