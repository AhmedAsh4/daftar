package dev.ahmedashraaff.daftar.capture

import android.content.Context
import android.database.Cursor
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
import androidx.work.workDataOf
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Backup
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.ui.canReadSms
import dev.ahmedashraaff.daftar.ui.noticeLostAccess
import kotlinx.coroutines.CancellationException
import java.io.File
import java.time.Duration
import java.time.Instant

/** Reads the SMS inbox for anything the live receiver missed. Messages from before Daftar was there are left alone until the user asks for them. */
class CatchUpWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    private val capture = preferences(context)

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        return try {
            app.noticeLostAccess()
            if (app.settings.lastVersion != BuildConfig.VERSION_CODE) {
                app.ledger.readAgain()
                app.ledger.categoriseAgain()
                app.ledger.settleAgain()
                app.settings.lastVersion = BuildConfig.VERSION_CODE
            }
            app.ledger.forgetOldIgnored()
            if (app.canReadSms()) {
                scan(app)
                if (inputData.getBoolean(WITH_OLDER, false)) readOlder(app)
            }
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

    private suspend fun scan(app: DaftarApp) {
        val scannedTo = capture.getLong(SCANNED_TO, 0)
        val now = System.currentTimeMillis()
        val isFirst = scannedTo == 0L
        if (isFirst && !hasOlder(app)) {
            val start = startOfRecord(now, app.database.ledger().oldestSms())
            if (start > now - HISTORY.toMillis()) capture.edit { putLong(STARTS_AT, start) }
        }
        val startsAt = capture.getLong(STARTS_AT, 0)
        val since = if (isFirst) maxOf(startsAt, now - HISTORY.toMillis()) else maxOf(startsAt, scannedTo - OVERLAP.toMillis())
        val (read, failed) = read(app, since, Long.MAX_VALUE, isHistory = isFirst)
        // Saved only after a full pass. A message dated in the future must not hide later ones.
        // An inbox with nothing in it was still read, so what comes next is news and not history.
        val newest = maxOf(scannedTo, read).takeIf { it != 0L || failed != null } ?: now
        capture.edit {
            putLong(SCANNED_TO, minOf(newest, System.currentTimeMillis()))
            if (failed == null) putLong(SCANNED_AT, now)
        }
        failed?.let { throw it }
    }

    /** Reads what was already in the inbox when Daftar started, because the user asked for it. */
    private suspend fun readOlder(app: DaftarApp) {
        val startsAt = capture.getLong(STARTS_AT, 0).takeIf { it > 0 } ?: return
        read(app, System.currentTimeMillis() - HISTORY.toMillis(), startsAt, isHistory = true).second?.let { throw it }
        capture.edit { remove(STARTS_AT) }
    }

    /** Reads the messages from [since] up to [until]. Returns when the last one saved arrived, and what went wrong with the first that was not. */
    private suspend fun read(app: DaftarApp, since: Long, until: Long, isHistory: Boolean): Pair<Long, Exception?> {
        val cursor = applicationContext.contentResolver.query(
            Sms.Inbox.CONTENT_URI,
            arrayOf(Sms._ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.DATE_SENT),
            "${Sms.DATE} >= ? AND ${Sms.DATE} < ?",
            arrayOf(since.toString(), until.toString()),
            "${Sms.DATE} ASC",
        ) ?: error("The SMS inbox is not available")
        var newest = 0L
        var failed: Exception? = null
        // What has not been saved yet, with when it arrived. One without anything to save counts as read all the same.
        val waiting = mutableListOf<Pair<Long, Captured?>>()

        suspend fun one(arrivedAt: Long, captured: Captured?) {
            // One message that cannot be saved must not hide the ones after it, and is tried again next time.
            if (failed == null) newest = maxOf(newest, arrivedAt)
            try {
                if (captured != null) app.capture(captured)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = failed ?: e
            }
        }

        suspend fun save() {
            val all = waiting.toList()
            waiting.clear()
            try {
                app.ledger.recordAll(all.mapNotNull { it.second })
                if (failed == null) all.forEach { (arrivedAt) -> newest = maxOf(newest, arrivedAt) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing of it was saved. One by one, only the message that is to blame is not.
                all.forEach { (arrivedAt, captured) -> one(arrivedAt, captured) }
            }
        }

        cursor.use {
            val stored = app.ledger.lastFromInbox(it.count)
            while (it.moveToNext()) {
                val captured = it.captured(isHistory)
                val isStored = captured?.inboxId != null && stored[captured.inboxId]?.let { old ->
                    old.sentAt != null && old.sentAt == captured.sentAt?.toEpochMilli() && old.sender == captured.sender && old.text == captured.text
                } == true
                // The user is told about news one by one, and in between everything before it has to be there.
                if (captured != null && !isStored && app.isNews(captured)) {
                    save()
                    one(it.getLong(3), captured)
                } else {
                    waiting += it.getLong(3) to captured.takeUnless { isStored }
                    if (waiting.size == AT_ONCE) save()
                }
            }
            save()
        }
        return newest to failed
    }

    private fun Cursor.captured(isHistory: Boolean): Captured? = Captured(
        source = Source.SMS,
        sender = getString(1) ?: return null,
        text = getString(2) ?: return null,
        sentAt = getLong(4).takeIf { it > 0 }?.let(Instant::ofEpochMilli),
        arrivedAt = Instant.ofEpochMilli(getLong(3)),
        inboxId = getLong(0),
        isHistory = isHistory,
    )

    companion object {
        private const val SCANNED_TO = "scannedTo"
        private const val SCANNED_AT = "scannedAt"
        private const val STARTS_AT = "startsAt"
        private const val WITH_OLDER = "withOlder"

        /** Messages saved together. Fewer than [Booking.settle] looks at, so that it finds the last balance among them. */
        private const val AT_ONCE = 40

        /** The live receiver misses few messages, so the app can be opened again this soon without another scan. */
        private val STILL_FRESH: Duration = Duration.ofMinutes(15)

        // Messages can be added to the inbox out of order. Reading some again is harmless.
        private val OVERLAP: Duration = Duration.ofDays(2)

        private fun preferences(context: Context) = context.getSharedPreferences("capture", Context.MODE_PRIVATE)

        /** Whether the inbox may hold payments from before Daftar started, which it has not read. */
        fun hasOlder(context: Context) = preferences(context).contains(STARTS_AT)

        /** Reads the last 90 days too. */
        fun readOlder(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "catch-up-older",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<CatchUpWorker>().setInputData(workDataOf(WITH_OLDER to true)).build(),
            )
        }

        /** Scans unless that happened a moment ago or is about to. An update or a restored backup always needs one. */
        fun runIfDue(app: DaftarApp) {
            val scannedAt = preferences(app).getLong(SCANNED_AT, 0)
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

/** How far back the inbox is read when the user asks for older payments, or restores a backup. */
internal val HISTORY: Duration = Duration.ofDays(90)

/**
 * When a record that has not been kept up to date starts. A new one starts [now], at zero. One from a backup starts with
 * its oldest message, so that what arrived since the backup is read and what came before Daftar stays out.
 */
internal fun startOfRecord(now: Long, oldestMessage: Long?): Long = maxOf(oldestMessage ?: now, now - HISTORY.toMillis())
