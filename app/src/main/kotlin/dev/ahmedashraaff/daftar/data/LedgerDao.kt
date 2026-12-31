package dev.ahmedashraaff.daftar.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import dev.ahmedashraaff.daftar.capture.Movement

/** A message as the phone's inbox has it, without what became of it. */
data class StoredSms(val inboxId: Long, val sender: String, val text: String, val sentAt: Long?)

/** What recording and correcting transactions needs. Screens read through [BooksDao]. */
@Dao
interface LedgerDao {
    @Insert suspend fun insert(account: Account): Long
    @Insert suspend fun insert(transaction: Transaction): Long
    @Insert suspend fun insert(message: Message): Long
    @Insert suspend fun insert(repayment: Repayment)
    @Insert suspend fun insert(bill: Bill): Long
    @Update suspend fun update(account: Account)
    @Update suspend fun update(transaction: Transaction)
    @Update suspend fun update(message: Message)
    @Update suspend fun update(bill: Bill)
    @Upsert suspend fun save(link: AccountLink)
    @Upsert suspend fun save(sender: IgnoredSender)
    @Upsert suspend fun save(merchant: MerchantCategory)
    @Upsert suspend fun save(payment: BillPayment)
    @Upsert suspend fun save(refusal: BillRefusal)
    @Upsert suspend fun save(merchant: OneOffMerchant)
    @Delete suspend fun delete(account: Account)
    @Delete suspend fun delete(transaction: Transaction)
    @Delete suspend fun delete(sender: IgnoredSender)
    @Delete suspend fun delete(bill: Bill)
    @Delete suspend fun delete(refusal: BillRefusal)
    @Delete suspend fun delete(merchant: OneOffMerchant)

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

    @Query("SELECT id FROM accounts")
    suspend fun accountIds(): List<Long>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun account(id: Long): Account?

    @Query("SELECT a.* FROM accounts a JOIN account_links l ON l.accountId = a.id WHERE l.name = :name AND l.last4 = :last4")
    suspend fun linkedAccount(name: String, last4: String): Account?

    @Query("SELECT * FROM accounts WHERE type = 'CASH' LIMIT 1")
    suspend fun cashAccount(): Account?

    @Query("SELECT EXISTS (SELECT 1 FROM transactions WHERE otherAccountId = :accountId AND time = :time)")
    suspend fun isMovedInto(accountId: Long, time: Long): Boolean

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

    /** When the first bank message there is arrived. */
    @Query("SELECT MIN(arrivedAt) FROM messages WHERE source = 'SMS'")
    suspend fun oldestSms(): Long?

    @Query("SELECT DISTINCT transactionId FROM messages WHERE transactionId IS NOT NULL")
    suspend fun idsWithMessages(): List<Long>

    /** A bill paid by a payment that is about to go stays paid. Otherwise it would be asked about or written down again. */
    @Query(
        """
        UPDATE bill_payments SET transactionId = NULL WHERE transactionId BETWEEN :first AND :last
            AND transactionId NOT IN (SELECT transactionId FROM messages WHERE transactionId IS NOT NULL)
        """,
    )
    suspend fun keepBillsPaid(first: Long, last: Long)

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
            OR EXISTS (SELECT 1 FROM bills WHERE accountId = :accountId)
        """,
    )
    suspend fun isUsed(accountId: Long): Boolean

    /**
     * Payments of [amountMinor], or of [totalMinor] with their fee. Fees are no payments of their own. The + keeps SQLite
     * from going through everything that is no fee, instead of only the payments of that amount.
     */
    @Query(
        """
        SELECT * FROM transactions WHERE currency = :currency AND state != 'DISMISSED' AND +duplicateOfId IS NULL AND +feeOfId IS NULL
            AND (amountMinor IN (:amountMinor, :totalMinor) OR id IN (
                SELECT f.feeOfId FROM transactions f JOIN transactions t ON t.id = f.feeOfId WHERE t.amountMinor + f.amountMinor = :totalMinor))
        ORDER BY id
        """,
    )
    suspend fun transactionsOf(amountMinor: Long, totalMinor: Long, currency: String): List<Transaction>

    @Query("SELECT * FROM transactions WHERE feeOfId = :transactionId")
    suspend fun feeOf(transactionId: Long): Transaction?

    /** Brings every fee back in step with its transfer, after anything that may have changed one. */
    @Query(
        """
        UPDATE transactions SET
            accountId = (SELECT t.accountId FROM transactions t WHERE t.id = transactions.feeOfId),
            time = (SELECT t.time FROM transactions t WHERE t.id = transactions.feeOfId),
            state = (SELECT CASE WHEN t.state IN ('UNREVIEWED', 'CONFIRMED') THEN 'CONFIRMED' ELSE 'DISMISSED' END
                FROM transactions t WHERE t.id = transactions.feeOfId)
        WHERE feeOfId IS NOT NULL AND EXISTS (
            SELECT 1 FROM transactions t WHERE t.id = transactions.feeOfId AND (t.accountId IS NOT transactions.accountId
                OR t.time != transactions.time OR (t.state IN ('UNREVIEWED', 'CONFIRMED')) != (transactions.state = 'CONFIRMED')))
        """,
    )
    suspend fun feesFollow()

    @Query(MONEY_IN)
    suspend fun moneyIn(): List<Transaction>

    @Query("UPDATE transactions SET duplicateOfId = :to WHERE duplicateOfId = :from")
    suspend fun moveDuplicates(from: Long, to: Long)

    /** All that the money back for any of [purchaseIds] repays. */
    @Query("SELECT * FROM repayments WHERE refundId IN (SELECT refundId FROM repayments WHERE purchaseId IN (:purchaseIds))")
    suspend fun repaymentsLike(purchaseIds: List<Long>): List<Repayment>

    @Query("DELETE FROM repayments WHERE refundId = :refundId")
    suspend fun deleteRepayments(refundId: Long)

    // What cannot move is there already, or would repay itself. It goes when its old transaction does.
    @Query("UPDATE OR IGNORE repayments SET refundId = :to WHERE refundId = :from AND purchaseId != :to")
    suspend fun moveRefund(from: Long, to: Long)

    @Query("UPDATE OR IGNORE repayments SET purchaseId = :to WHERE purchaseId = :from AND refundId != :to")
    suspend fun movePurchase(from: Long, to: Long)

    @Query("SELECT * FROM bills")
    suspend fun bills(): List<Bill>

    @Query("SELECT * FROM bills WHERE id = :id")
    suspend fun bill(id: Long): Bill?

    @Query(PAID_BILLS)
    suspend fun billPayments(): List<PaidBill>

    @Query("DELETE FROM bill_payments WHERE transactionId = :transactionId")
    suspend fun unlinkBill(transactionId: Long)

    // One that pays a bill already keeps that. Then the other day is open again once its transaction is gone.
    @Query("UPDATE OR IGNORE bill_payments SET transactionId = :to WHERE transactionId = :from")
    suspend fun moveBillPayment(from: Long, to: Long)

    @Query("UPDATE bills SET accountId = :to WHERE accountId = :from")
    suspend fun moveBills(from: Long, to: Long)

    @Query("SELECT EXISTS (SELECT 1 FROM bill_refusals WHERE billId = :billId AND transactionId = :transactionId)")
    suspend fun isRefused(billId: Long, transactionId: Long): Boolean

    @Query("SELECT * FROM bill_refusals WHERE billId = :billId")
    suspend fun refusals(billId: Long): List<BillRefusal>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun message(id: Long): Message?

    @Query("SELECT inboxId, sender, text, sentAt FROM messages WHERE source = 'SMS' AND inboxId IS NOT NULL ORDER BY id DESC LIMIT :count")
    suspend fun lastFromInbox(count: Int): List<StoredSms>

    @Query("SELECT * FROM messages WHERE transactionId IN (:transactionIds)")
    suspend fun messagesOf(transactionIds: List<Long>): List<Message>

    /** Newest first, as [dev.ahmedashraaff.daftar.capture.Booking] would have read them last. */
    @Query(
        """
        SELECT m.* FROM messages m JOIN transactions t ON t.id = m.transactionId
        WHERE m.source = 'SMS' AND (t.accountId = :accountId OR t.otherAccountId = :accountId)
        ORDER BY m.transactionTime DESC, m.id DESC LIMIT :limit
        """,
    )
    suspend fun smsAbout(accountId: Long, limit: Int = -1): List<Message>

    /**
     * What counted in the account since [after], each payment together with its fee, as the bank's message has it.
     * One in another currency is left out: the bank's own rate is not known.
     */
    @Query(
        """
        SELECT transactionId, SUM(changeMinor) AS changeMinor, at, at AS earliest FROM (
            SELECT COALESCE(t.feeOfId, t.id) AS transactionId, $TIME_AT_THE_ACCOUNT AS at,
                CASE WHEN t.otherAccountId = a.id OR t.type IN ('INCOME', 'REFUND') THEN t.amountMinor ELSE -t.amountMinor END AS changeMinor
            FROM transactions t JOIN accounts a ON a.id = :accountId
            WHERE (t.accountId = a.id OR t.otherAccountId = a.id) AND t.accountId IS NOT t.otherAccountId
              AND t.currency = a.currency AND t.state IN ('UNREVIEWED', 'CONFIRMED')
        ) WHERE at > :after GROUP BY transactionId, at
        """,
    )
    suspend fun movements(accountId: Long, after: Long): List<Movement>

    @Query("UPDATE messages SET transactionId = :to WHERE transactionId = :from")
    suspend fun moveMessages(from: Long, to: Long)

    @Query("SELECT * FROM messages WHERE source = :source AND sender = :sender AND text = :text")
    suspend fun sameText(source: Source, sender: String, text: String): List<Message>

    /** Changes whenever [answered] does, and is much cheaper to ask for. */
    @Query(
        """
        SELECT COUNT(*) || ' ' || COALESCE(SUM(m.id), 0) || ' ' || COALESCE(SUM(CASE WHEN t.state = 'DISMISSED' THEN m.id END), 0)
            || ' ' || COALESCE(SUM(t.state = 'DISMISSED'), 0)
        FROM messages m JOIN transactions t ON t.id = m.transactionId WHERE t.state != 'NEEDS_CHECK'
        """,
    )
    suspend fun answers(): String

    /** Ids of the messages whose transaction is settled, newest first: the dismissed ones, or those that count. */
    @Query(
        """
        SELECT m.id FROM messages m JOIN transactions t ON t.id = m.transactionId
        WHERE t.state != 'NEEDS_CHECK' AND (t.state = 'DISMISSED') = :isDismissed
        ORDER BY m.arrivedAt DESC, m.id DESC LIMIT :limit
        """,
    )
    suspend fun answered(isDismissed: Boolean, limit: Int): List<Long>

    @Query("SELECT * FROM messages WHERE id IN (:ids)")
    suspend fun messages(ids: List<Long>): List<Message>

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

    /** The rate of the first of these accounts that is not in pounds. */
    @Query(
        """
        SELECT (SELECT r.egpRateMicros FROM currency_rates r WHERE r.currency = a.currency) FROM accounts a
        WHERE a.id IN (:accountId, :otherAccountId) AND a.currency != 'EGP' ORDER BY a.id = :accountId DESC LIMIT 1
        """,
    )
    suspend fun rateOfAccount(accountId: Long?, otherAccountId: Long?): Long?
}
