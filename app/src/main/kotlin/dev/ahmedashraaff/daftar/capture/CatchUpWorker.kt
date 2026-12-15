package dev.ahmedashraaff.daftar.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Source
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.Instant

/** Reads the SMS inbox for anything the live receiver missed. The first run imports 90 days. */
class CatchUpWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        if (applicationContext.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return Result.success()
        }
        return try {
            scan()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Daftar", "Catch-up scan failed: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }

    private suspend fun scan() {
        val ledger = (applicationContext as DaftarApp).ledger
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
                )
                try {
                    ledger.record(captured)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = failed ?: e
                }
            }
        }
        // Saved only after a full pass. A message dated in the future must not hide later ones.
        preferences.edit { putLong(SCANNED_TO, minOf(newest, System.currentTimeMillis())) }
        failed?.let { throw it }
    }

    companion object {
        private const val SCANNED_TO = "scannedTo"
        private val FIRST_IMPORT: Duration = Duration.ofDays(90)

        // Messages can be added to the inbox out of order. Reading some again is harmless.
        private val OVERLAP: Duration = Duration.ofDays(2)

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "catch-up-now",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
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
