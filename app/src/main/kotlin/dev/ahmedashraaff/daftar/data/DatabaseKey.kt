package dev.ahmedashraaff.daftar.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A random database key, stored wrapped by a key that never leaves the Android Keystore.
 * The Keystore key does not need the user to unlock it, because messages arrive while the
 * phone is locked.
 */
object DatabaseKey {

    /** Returns the key in SQLCipher's raw form, `x'<64 hex digits>'`. */
    fun loadOrCreate(context: Context, databaseExists: Boolean): ByteArray {
        val file = AtomicFile(File(context.noBackupFilesDir, "database.key"))
        val stored = file.baseFile.takeIf { it.exists() }?.let {
            // Without a database, a key that was cut off while being saved can simply be replaced.
            try { unwrap(file.readFully()) } catch (e: Exception) { if (databaseExists) throw e else null }
        }
        val key = stored ?: run {
            // A new key could never open the old data, and would hide that it is still there.
            check(!databaseExists) { "The database exists but its key is missing" }
            ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it); file.write(wrap(it)) }
        }
        return key.inRawForm()
    }

    /** Keeps [bytes] in the file [name], wrapped like the database key. */
    fun keep(context: Context, name: String, bytes: ByteArray) = AtomicFile(File(context.noBackupFilesDir, name)).write(wrap(bytes))

    /** What [keep] was given, or null when there is nothing. Throws when it can no longer be read. */
    fun kept(context: Context, name: String): ByteArray? =
        AtomicFile(File(context.noBackupFilesDir, name)).takeIf { it.baseFile.exists() }?.let { unwrap(it.readFully()) }

    fun forget(context: Context, name: String) = AtomicFile(File(context.noBackupFilesDir, name)).delete()

    /** As SQLCipher takes a key that is not a passphrase. */
    internal fun ByteArray.inRawForm() = joinToString("", "x'", "'") { "%02x".format(it) }.toByteArray(Charsets.US_ASCII)

    /** A new key for data restored from a backup, when the old one no longer works. It waits for [useNext]. */
    fun createNext(context: Context): ByteArray {
        val key = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        AtomicFile(next(context)).write(wrap(key))
        return key.inRawForm()
    }

    fun forgetNext(context: Context) = AtomicFile(next(context)).delete()

    /** Switches to the key from [createNext], if there is one. The old key is set aside, never deleted. */
    fun useNext(context: Context) {
        val next = next(context)
        if (!next.exists()) return
        val file = File(context.noBackupFilesDir, "database.key")
        if (file.exists()) {
            check(file.renameTo(File(file.path + ".broken-${System.currentTimeMillis()}"))) { "Could not set the broken key aside" }
        }
        check(next.renameTo(file)) { "Could not switch to the new key" }
    }

    private fun next(context: Context) = File(context.noBackupFilesDir, "database.key.next")

    private fun AtomicFile.write(bytes: ByteArray) {
        val stream = startWrite()
        try {
            stream.write(bytes)
            finishWrite(stream)
        } catch (e: Exception) {
            failWrite(stream)
            throw e
        }
    }

    private fun wrap(key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, existingWrappingKey() ?: createWrappingKey()) }
        return cipher.iv + cipher.doFinal(key)
    }

    private fun unwrap(wrapped: ByteArray): ByteArray {
        val wrappingKey = existingWrappingKey() ?: error("The Keystore key is missing")
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(TAG_BITS, wrapped, 0, IV_BYTES))
        }
        return cipher.doFinal(wrapped, IV_BYTES, wrapped.size - IV_BYTES)
    }

    private fun existingWrappingKey() = KeyStore.getInstance(PROVIDER).apply { load(null) }.getKey(ALIAS, null) as? SecretKey

    /** Replaces any key with the same alias, so it is only for when there is none. */
    private fun createWrappingKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }

    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "daftar-database"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
}
