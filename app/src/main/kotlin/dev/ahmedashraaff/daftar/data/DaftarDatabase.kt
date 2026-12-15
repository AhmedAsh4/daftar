package dev.ahmedashraaff.daftar.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

data class TransactionRow(
    val id: Long,
    val amountMinor: Long,
    val currency: String,
    val type: TransactionType,
    val merchant: String?,
    val time: Long,
    val state: TransactionState,
    val accountName: String?,
    val accountLast4: String?,
    val otherName: String?,
    val otherLast4: String?,
    val otherType: AccountType?,
    val messageCount: Int,
)

@Dao
interface LedgerDao {
    @Insert suspend fun insert(account: Account): Long
    @Insert suspend fun insert(transaction: Transaction): Long
    @Insert suspend fun insert(message: Message): Long
    @Update suspend fun update(account: Account)
    @Update suspend fun update(transaction: Transaction)
    @Update suspend fun update(message: Message)

    @Query("SELECT * FROM accounts WHERE bank = :bank AND last4 = :last4")
    suspend fun account(bank: String, last4: String): Account?

    @Query("SELECT * FROM accounts WHERE type = 'CASH' LIMIT 1")
    suspend fun cashAccount(): Account?

    /** Money received by an account that turns out to be a credit card was a card payment all along. */
    @Query("UPDATE transactions SET type = 'TRANSFER', otherAccountId = accountId, accountId = NULL WHERE type = 'INCOME' AND accountId = :cardId")
    suspend fun incomeToCardPayments(cardId: Long)

    @Query("SELECT * FROM transactions WHERE amountMinor = :amountMinor AND currency = :currency AND state != 'DISMISSED' AND duplicateOfId IS NULL")
    suspend fun transactionsOf(amountMinor: Long, currency: String): List<Transaction>

    @Query("SELECT * FROM messages WHERE transactionId IN (:transactionIds)")
    suspend fun messagesOf(transactionIds: List<Long>): List<Message>

    @Query("SELECT * FROM messages WHERE source = :source AND sender = :sender AND text = :text")
    suspend fun sameText(source: Source, sender: String, text: String): List<Message>

    @Query(
        """
        SELECT t.id, t.amountMinor, t.currency, t.type, t.merchant, t.time, t.state,
               a.name AS accountName, a.last4 AS accountLast4,
               o.name AS otherName, o.last4 AS otherLast4, o.type AS otherType,
               (SELECT COUNT(*) FROM messages m WHERE m.transactionId = t.id) AS messageCount
        FROM transactions t
        LEFT JOIN accounts a ON a.id = t.accountId
        LEFT JOIN accounts o ON o.id = t.otherAccountId
        ORDER BY t.time DESC, t.id DESC
        """,
    )
    fun transactionRows(): Flow<List<TransactionRow>>

    @Query("SELECT * FROM messages WHERE outcome = 'NOT_READ' ORDER BY arrivedAt DESC")
    fun notRead(): Flow<List<Message>>
}

@Database(entities = [Account::class, Transaction::class, Message::class], version = 1)
abstract class DaftarDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao

    companion object {
        private const val FILE_NAME = "daftar.db"

        fun open(context: Context, name: String = FILE_NAME): DaftarDatabase {
            System.loadLibrary("sqlcipher")
            val key = DatabaseKey.loadOrCreate(context, databaseExists = context.getDatabasePath(name).exists())
            return Room.databaseBuilder(context, DaftarDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }
    }
}
