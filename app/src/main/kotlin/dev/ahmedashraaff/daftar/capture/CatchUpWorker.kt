package dev.ahmedashraaff.daftar.capture

import android.content.Context
import android.provider.Telephony.Sms
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.model.ReadWorker
import dev.ahmedashraaff.daftar.ui.canReadSms
import dev.ahmedashraaff.daftar.ui.noticeLostAccess
import kotlinx.coroutines.CancellationException
import java.io.File
import java.time.Duration
import java.time.Instant

/** Reads the SMS inbox for anything the live receiver missed. The first run imports 90 days. */
class CatchUpWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        return try {
            app.noticeLostAccess()
            if (app.settings.lastVersion != BuildConfig.VERSION_CODE) {
                app.ledger.readAgain()
                app.ledger.categoriseAgain()
                app.settings.lastVersion = BuildConfig.VERSION_CODE
            }
            app.ledger.forgetOldIgnored()
            if (app.canReadSms()) scan()
            ReadWorker.readWaiting(app)
            // In a file, because some phones silence every app's log.
            if (BuildConfig.DEBUG) File(app.filesDir, "totals.txt").writeText(app.database.ledger().totals())
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Daftar", "Catch-up scan failed: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }

    private suspend fun scan() {
        val app = applicationContext as DaftarApp
        val preferences = applicationContext.getSharedPreferences("capture", Context.MODE_PRIVATE)
        val scannedTo = preferences.getLong(SCANNED_TO, 0)
        val since = if (scannedTo == 0L) Instant.now().minus(FIRST_IMPORT).toEpochMilli() else scannedTo - OVERLAP.toMillis()

        val cursor = applicationContext.contentResolver.query(
            Sms.Inbox.CONTENT_URI,
            arrayOf(Sms._ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.DATE_SENT),
            "${Sms.DATE} >= ?",
            arrayOf(since.toString()),
            "${Sms.DATE} ASC",
        ) ?: error("The SMS inbox is not available")
        val startedAt = System.currentTimeMillis()
        var newest = scannedTo
        var failed: Exception? = null
        cursor.use {
            while (it.moveToNext()) {
                val arrivedAt = it.getLong(3)
                // One message that cannot be saved must not hide the ones after it, and is tried again next time.
                if (failed == null) newest = maxOf(newest, arrivedAt)
                val sender = it.getString(1) ?: continue
                val text = it.getString(2) ?: continue
                val captured = Captured(
                    source = Source.SMS,
                    sender = sender,
                    text = text,
                    sentAt = it.getLong(4).takeIf { sent -> sent > 0 }?.let(Instant::ofEpochMilli),
                    arrivedAt = Instant.ofEpochMilli(arrivedAt),
                    inboxId = it.getLong(0),
                    isHistory = scannedTo == 0L,
                )
                try {
                    app.capture(captured)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = failed ?: e
                }
            }
        }
        // Saved only after a full pass. A message dated in the future must not hide later ones.
        // An inbox with nothing in it was still read, so what comes next is news and not history.
        if (newest == 0L && failed == null) newest = startedAt
        preferences.edit {
            putLong(SCANNED_TO, minOf(newest, System.currentTimeMillis()))
            if (failed == null) putLong(SCANNED_AT, startedAt)
        }
        failed?.let { throw it }
    }

    companion object {
        private const val SCANNED_TO = "scannedTo"
        private const val SCANNED_AT = "scannedAt"

        /** The live receiver misses few messages, so the app can be opened again this soon without another scan. */
        private val STILL_FRESH: Duration = Duration.ofMinutes(15)
        private val FIRST_IMPORT: Duration = Duration.ofDays(90)

        // Messages can be added to the inbox out of order. Reading some again is harmless.
        private val OVERLAP: Duration = Duration.ofDays(2)

        /** Scans unless that happened a moment ago or is about to. An update or a restored backup always needs one. */
        fun runIfDue(app: DaftarApp) {
            val scannedAt = app.getSharedPreferences("capture", Context.MODE_PRIVATE).getLong(SCANNED_AT, 0)
            val isFresh = System.currentTimeMillis() - scannedAt in 0 until STILL_FRESH.toMillis()
            if (isFresh && app.settings.lastVersion == BuildConfig.VERSION_CODE && !Backup.isRestoreWaiting(app)) return
            runNow(app, ExistingWorkPolicy.KEEP)
        }

        fun runNow(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "catch-up-now",
                policy,
                OneTimeWorkRequestBuilder<CatchUpWorker>().build(),
            )
        }

        fun runDaily(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "catch-up-daily",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CatchUpWorker>(Duration.ofDays(1)).build(),
            )
        }
    }
}
