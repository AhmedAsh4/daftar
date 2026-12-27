package dev.ahmedashraaff.daftar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        Account::class, AccountLink::class, Transaction::class, Message::class, IgnoredSender::class,
        Category::class, MerchantCategory::class, Budget::class, CurrencyRate::class, Installment::class, Repayment::class,
    ],
    version = DaftarDatabase.VERSION,
)
abstract class DaftarDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun books(): BooksDao

    companion object {
        const val FILE_NAME = "daftar.db"
        const val VERSION = 3

        fun open(context: Context, name: String = FILE_NAME): DaftarDatabase {
            System.loadLibrary("sqlcipher")
            val file = context.getDatabasePath(name)
            Backup.finishRestore(context, file)
            val key = DatabaseKey.loadOrCreate(context, databaseExists = file.exists())
            return Room.databaseBuilder(context, DaftarDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addCallback(StarterCategories)
                .addMigrations(AddInstallments, AddRepayments)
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
