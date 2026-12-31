package dev.ahmedashraaff.daftar.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import dev.ahmedashraaff.daftar.data.DatabaseKey.inRawForm
import java.io.File
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * Copies of the whole database, locked with a passphrase that is stored nowhere. For copies made by itself
 * Daftar keeps a key worked out from the passphrase, which opens those copies and says nothing about the passphrase.
 */
class Backup(private val context: Context) {

    class WrongPassphrase : Exception()
    class TooNew : Exception()

    private val live = context.getDatabasePath(DaftarDatabase.FILE_NAME)

    /** Writes a backup to [target], which the user picked. */
    fun save(target: Uri, passphrase: String) {
        // SQLCipher takes an empty key to mean no encryption at all.
        require(passphrase.isNotEmpty()) { "A backup needs a passphrase" }
        write(target, passphrase.toByteArray())
    }

    /** Writes a backup to [target] that opens with the passphrase [key] was worked out from. */
    fun saveWithKey(target: Uri, key: ByteArray) = write(target, key.inRawForm())

    /** The key that SQLCipher would work out from [passphrase], for [saveWithKey]. */
    fun keyFrom(passphrase: String): ByteArray = withTemporary { proof ->
        require(passphrase.isNotEmpty()) { "A backup needs a passphrase" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            .generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, KEY_ROUNDS, KEY_BITS)).encoded + salt
        // A backup that its passphrase does not open is worth nothing, so that is tried before the first one.
        create(proof, key.inRawForm()) { it.execSQL("CREATE TABLE transactions (id INTEGER)") }
        check(proof, passphrase)
        key
    }

    fun keepKey(key: ByteArray) = DatabaseKey.keep(context, KEY, key)

    fun keptKey(): ByteArray = DatabaseKey.kept(context, KEY) ?: error("No key for backups")

    fun forgetKey() = DatabaseKey.forget(context, KEY)

    private fun write(target: Uri, key: ByteArray) = withTemporary { copy ->
        create(copy, key) { it.copyFrom(live, DatabaseKey.loadOrCreate(context, databaseExists = true)) }
        val stream = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write there")
        stream.use { output -> copy.inputStream().use { it.copyTo(output) } }
    }

    /**
     * Checks the backup in [source] and puts it ready. It takes the place of the current data the next
     * time the database is opened, so the app has to restart after this.
     */
    fun prepareRestore(source: Uri, passphrase: String) = withTemporary { copy ->
        val stream = context.contentResolver.openInputStream(source) ?: error("Cannot read it")
        stream.use { input -> copy.outputStream().use { input.copyTo(it) } }
        check(copy, passphrase)
        val ready = File(live.path + READY)
        val unfinished = File(ready.path + ".part")
        SQLiteDatabase.deleteDatabase(unfinished)
        SQLiteDatabase.deleteDatabase(ready)
        DatabaseKey.forgetNext(context)
        create(unfinished, usableKey()) { it.copyFrom(copy, passphrase.toByteArray()) }
        check(unfinished.renameTo(ready)) { "Could not save the restored data" }
    }

    private fun check(copy: File, passphrase: String) {
        val version = try {
            SQLiteDatabase.openDatabase(copy.path, passphrase.toByteArray(), null, SQLiteDatabase.OPEN_READWRITE, null, null).use { database ->
                database.rawQuery("SELECT COUNT(*) FROM transactions", null).use { it.moveToFirst() }
                database.version
            }
        } catch (_: android.database.SQLException) {
            throw WrongPassphrase()
        }
        if (version > DaftarDatabase.VERSION) throw TooNew()
    }

    /** The current key, or a new one when the old one is what broke. The new one is only used once the restore is finished. */
    private fun usableKey(): ByteArray = try {
        DatabaseKey.loadOrCreate(context, databaseExists = live.exists())
    } catch (_: Exception) {
        DatabaseKey.createNext(context)
    }

    private fun create(file: File, key: ByteArray, fill: (SQLiteDatabase) -> Unit) {
        System.loadLibrary("sqlcipher")
        SQLiteDatabase.openDatabase(
            file.path, key, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null, null,
        ).use(fill)
    }

    private fun SQLiteDatabase.copyFrom(other: File, key: ByteArray) {
        execSQL("ATTACH DATABASE ? AS other KEY ?", arrayOf<Any>(other.path, String(key)))
        try {
            rawQuery("SELECT sqlcipher_export('main', 'other')", null).use { it.moveToFirst() }
            version = rawQuery("PRAGMA other.user_version", null).use { it.moveToFirst(); it.getInt(0) }
        } finally {
            execSQL("DETACH DATABASE other")
        }
    }

    private fun <T> withTemporary(block: (File) -> T): T {
        System.loadLibrary("sqlcipher")
        val file = File.createTempFile("backup", ".db", context.cacheDir).also { it.delete() }
        try {
            return block(file)
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    companion object {
        private const val READY = ".restored"
        private const val KEY = "backup.key"

        // What SQLCipher 4 does with a passphrase. The salt is the start of the file, so any phone finds the same key.
        private const val KEY_ROUNDS = 256_000
        private const val KEY_BITS = 256
        private const val SALT_BYTES = 16
        private const val SAFETY_COPY = ".before-restore"

        fun isRestoreWaiting(context: Context) = File(context.getDatabasePath(DaftarDatabase.FILE_NAME).path + READY).exists()

        /**
         * Puts a prepared restore in place and keeps the data it replaces. Every step can be
         * repeated, so being stopped halfway loses nothing.
         */
        fun finishRestore(context: Context, live: File) {
            val ready = File(live.path + READY)
            if (!ready.exists()) return
            val parts = listOf("", "-wal", "-shm")
            if (live.exists()) parts.forEach { File(live.path + SAFETY_COPY + it).delete() }
            parts.forEach { File(live.path + it).renameTo(File(live.path + SAFETY_COPY + it)) }
            check(parts.none { File(live.path + it).exists() }) { "Could not set the old data aside" }
            DatabaseKey.useNext(context)
            // Messages that arrived after the backup was made have to be read again.
            context.getSharedPreferences("capture", Context.MODE_PRIVATE).edit(commit = true) { clear() }
            // The numbers in it belong to the data that was replaced. Without a version, what updates do to older data is done again.
            // Automatic backups of the replaced data may be all that is left of it, so they are no longer Daftar's to delete.
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit(commit = true) { remove("imports").remove("lastVersion").remove("backups") }
            check(ready.renameTo(live)) { "Could not put the restored data in place" }
        }
    }
}
