package dev.ahmedashraaff.daftar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        Account::class, AccountLink::class, Transaction::class, Message::class, IgnoredSender::class,
        Category::class, MerchantCategory::class, Budget::class, CurrencyRate::class,
    ],
    version = DaftarDatabase.VERSION,
)
abstract class DaftarDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun books(): BooksDao

    companion object {
        const val FILE_NAME = "daftar.db"
        const val VERSION = 1

        fun open(context: Context, name: String = FILE_NAME): DaftarDatabase {
            System.loadLibrary("sqlcipher")
            val file = context.getDatabasePath(name)
            Backup.finishRestore(context, file)
            val key = DatabaseKey.loadOrCreate(context, databaseExists = file.exists())
            return Room.databaseBuilder(context, DaftarDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addCallback(StarterCategories)
                .build()
        }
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
