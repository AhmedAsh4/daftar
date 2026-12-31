package dev.ahmedashraaff.daftar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        Account::class, AccountLink::class, Transaction::class, Message::class, IgnoredSender::class,
        Category::class, MerchantCategory::class, Budget::class, CurrencyRate::class, Repayment::class,
        Bill::class, BillPayment::class, BillRefusal::class, OneOffMerchant::class,
    ],
    version = DaftarDatabase.VERSION,
)
abstract class DaftarDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun books(): BooksDao

    /** All transactions with what a screen shows next to them, newest first, again after each change. */
    fun history(): Flow<List<TransactionRow>> =
        invalidationTracker.createFlow("transactions", "messages", "accounts", "categories").map { books().allRows() }

    companion object {
        const val FILE_NAME = "daftar.db"
        const val VERSION = 6

        fun open(context: Context, name: String = FILE_NAME): DaftarDatabase {
            System.loadLibrary("sqlcipher")
            val file = context.getDatabasePath(name)
            Backup.finishRestore(context, file)
            val key = DatabaseKey.loadOrCreate(context, databaseExists = file.exists())
            return Room.databaseBuilder(context, DaftarDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addCallback(StarterCategories)
                .addMigrations(AddInstallments, AddRepayments, AddBills, AddCreditLimit, AddInstaPayFees)
                .build()
        }
    }
}

private object AddInstallments : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS `installments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
            "`monthlyMinor` INTEGER NOT NULL, `firstDay` INTEGER NOT NULL, `months` INTEGER NOT NULL)",
    )
}

private object AddRepayments : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `repayments` (`refundId` INTEGER NOT NULL, `purchaseId` INTEGER NOT NULL, " +
                "PRIMARY KEY(`refundId`, `purchaseId`), " +
                "FOREIGN KEY(`refundId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`purchaseId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_repayments_purchaseId` ON `repayments` (`purchaseId`)")
    }
}

/** Installments become bills with an end. What was due before today stays paid, as it was taken to be until now. */
private object AddBills : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bills` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `accountId` INTEGER, `categoryId` INTEGER, " +
                "`every` TEXT NOT NULL, `firstDay` INTEGER NOT NULL, `payments` INTEGER, `settledUntil` INTEGER NOT NULL, " +
                "`onDay` TEXT NOT NULL, `isReminded` INTEGER NOT NULL, `shop` TEXT, `askAgainOn` INTEGER NOT NULL, `toldAbout` INTEGER NOT NULL, " +
                "FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bills_accountId` ON `bills` (`accountId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bills_categoryId` ON `bills` (`categoryId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bill_payments` (`billId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `transactionId` INTEGER, " +
                "`expectedMinor` INTEGER NOT NULL, PRIMARY KEY(`billId`, `day`), " +
                "FOREIGN KEY(`billId`) REFERENCES `bills`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_payments_transactionId` ON `bill_payments` (`transactionId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bill_refusals` (`billId` INTEGER NOT NULL, `transactionId` INTEGER NOT NULL, " +
                "PRIMARY KEY(`billId`, `transactionId`), " +
                "FOREIGN KEY(`billId`) REFERENCES `bills`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_refusals_transactionId` ON `bill_refusals` (`transactionId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `one_off_merchants` (`merchant` TEXT NOT NULL, PRIMARY KEY(`merchant`))")
        db.execSQL(
            "INSERT INTO bills (id, name, amountMinor, currency, every, firstDay, payments, settledUntil, onDay, isReminded, askAgainOn, toldAbout) " +
                "SELECT id, name, monthlyMinor, 'EGP', 'MONTH', firstDay, months, ?, 'WAIT', 0, 0, 0 FROM installments",
            arrayOf<Any?>(LocalDate.now().toEpochDay()),
        )
        db.execSQL("DROP TABLE installments")
    }
}

private object AddCreditLimit : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE `accounts` ADD COLUMN `creditLimitMinor` INTEGER")
}

private object AddInstaPayFees : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `feeOfId` INTEGER REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_feeOfId` ON `transactions` (`feeOfId`)")
    }
}

private object StarterCategories : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        STARTER_CATEGORIES.sortedBy { it.parentId ?: 0 }.forEach {
            db.execSQL(
                "INSERT INTO categories (id, nameEn, nameAr, icon, color, parentId) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(it.id, it.nameEn, it.nameAr, it.icon, it.color, it.parentId),
            )
        }
    }
}
