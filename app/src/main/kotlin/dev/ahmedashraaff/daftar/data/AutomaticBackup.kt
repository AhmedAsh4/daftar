package dev.ahmedashraaff.daftar.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import java.time.Duration
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/** A backup every week in a folder the user picked, wherever that is. Only the last few are kept, and nothing else there is touched. */
object AutomaticBackup {

    const val KEPT = 3

    /** Makes the first backup in [folder], and only then goes on by itself. Without a [passphrase] the one from before stays. */
    @Synchronized
    fun turnOn(app: DaftarApp, folder: Uri, passphrase: String?) {
        val settings = app.settings
        val before = settings.backupFolder
        app.contentResolver.takePersistableUriPermission(folder, ACCESS)
        try {
            if (passphrase != null) Backup(app).keepKey(passphrase)
            val first = write(app, folder)
            settings.backupFolder = folder.toString()
            remember(app, if (before == folder.toString()) settings.backups + first else listOf(first))
        } catch (e: Exception) {
            if (before != folder.toString()) release(app, folder)
            if (before == null) Backup(app).forgetKey()
            throw e
        }
        if (before != null && before != folder.toString()) release(app, before.toUri())
        BackupWorker.schedule(app, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)
    }

    /** The backups made so far stay where they are. */
    @Synchronized
    fun turnOff(app: DaftarApp) {
        BackupWorker.stop(app)
        app.settings.backupFolder?.let { release(app, it.toUri()) }
        app.settings.backupFolder = null
        app.settings.backups = emptyList()
        Backup(app).forgetKey()
    }

    /** Makes one now. Does nothing when this is off. */
    @Synchronized
    fun run(app: DaftarApp) {
        val folder = app.settings.backupFolder ?: return
        // A restore that waits is put in place first.
        app.database.openHelper.writableDatabase
        remember(app, app.settings.backups + write(app, folder.toUri()))
    }

    private fun write(app: DaftarApp, folder: Uri): String {
        val parent = documentOf(folder)
        val file = DocumentsContract.createDocument(app.contentResolver, parent, BACKUP_TYPE, backupName()) ?: error("Cannot write there")
        try {
            Backup(app).saveWithKey(file)
        } catch (e: Exception) {
            // Half a backup would look like a whole one.
            delete(app, file)
            throw e
        }
        return file.toString()
    }

    /** Keeps the last of [backups], and only then lets go of older ones. */
    private fun remember(app: DaftarApp, backups: List<String>) {
        app.settings.backups = backups.takeLast(KEPT)
        app.settings.backedUpAt = System.currentTimeMillis()
        backups.dropLast(KEPT).forEach { delete(app, it.toUri()) }
    }

    /** The user may have moved or deleted it, which is theirs to do. */
    private fun delete(app: DaftarApp, file: Uri) {
        try {
            DocumentsContract.deleteDocument(app.contentResolver, file)
        } catch (e: Exception) {
            Log.w("Daftar", "Could not delete an old backup: ${e.javaClass.simpleName}")
        }
    }

    private fun release(app: DaftarApp, folder: Uri) {
        try {
            app.contentResolver.releasePersistableUriPermission(folder, ACCESS)
        } catch (_: SecurityException) {
            // Android took it back already.
        }
    }

    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
}

const val BACKUP_TYPE = "application/octet-stream"

fun backupName(today: LocalDate = LocalDate.now()) = "daftar-$today.db"

/** The folder itself, for asking its name or adding to it. */
fun documentOf(folder: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

/** Makes the weekly backup, and says so when it could not after a few tries. */
class BackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        return try {
            AutomaticBackup.run(app)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Daftar", "Automatic backup failed: ${e.javaClass.simpleName}")
            if (runAttemptCount < TRIES) return Result.retry()
            app.notifications.backupFailed()
            // Failing would end the weekly work. The next week is another chance.
            Result.success()
        }
    }

    companion object {
        private const val NAME = "backup"
        private const val TRIES = 3
        private val WEEK: Duration = Duration.ofDays(7)

        /** Plans the next one a week after the last. When the app merely starts, the plan is kept. */
        fun schedule(app: DaftarApp, policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP) {
            if (app.settings.backupFolder == null) return
            val since = Duration.ofMillis(System.currentTimeMillis() - app.settings.backedUpAt)
            val request = PeriodicWorkRequestBuilder<BackupWorker>(WEEK).setInitialDelay((WEEK - since).coerceIn(Duration.ZERO, WEEK)).build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(NAME, policy, request)
        }

        fun stop(app: DaftarApp) {
            WorkManager.getInstance(app).cancelUniqueWork(NAME)
        }
    }
}
