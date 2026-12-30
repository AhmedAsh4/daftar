package dev.ahmedashraaff.daftar.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.Settings
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Asks once in the evening what cash was spent on, because cash sends no message. */
class CheckIn(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        try {
            ask(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed worker would take the next check-ins down with it.
            Log.e("Daftar", "Could not ask about cash: ${e.javaClass.simpleName}")
        }
        // Replacing would cancel this very worker.
        schedule(app, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private suspend fun ask(app: DaftarApp) {
        val settings = app.settings
        // A phone that slept through the evening is not asked about it in the middle of the night.
        val late = Duration.between(settings.checkInTime(), LocalTime.now())
        if (late.isNegative || late > LATEST) return
        val cash = app.database.books().accounts().first().cash()
        val today = LocalDate.now().toEpochDay().toInt()
        val ignored = if (settings.isCheckInAnswered) 0 else settings.ignoredCheckIns + 1
        if (!settings.isCheckInOn || !isCheckInDue(today, settings.lastCheckIn, ignored, cash?.balanceMinor?.takeIf { it != 0L || cash.transactionCount > 0 })) return
        settings.ignoredCheckIns = ignored
        settings.isCheckInAnswered = false
        settings.lastCheckIn = today
        app.notifications.askAboutCash(cash?.balanceMinor)
    }

    companion object {
        private const val NAME = "check-in"
        private val LATEST: Duration = Duration.ofHours(2)

        private fun Settings.checkInTime(): LocalTime = LocalTime.ofSecondOfDay(checkInAt * 60L)

        /**
         * Plans the next check-in. Call again after its time has changed. When the app merely starts, the plan
         * is kept: at check-in time that start is for the planned worker itself, and replacing would cancel it.
         */
        fun schedule(app: DaftarApp, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
            val work = WorkManager.getInstance(app)
            if (!app.settings.isCheckInOn) {
                if (policy == ExistingWorkPolicy.REPLACE) work.cancelUniqueWork(NAME)
                return
            }
            val now = ZonedDateTime.now()
            val today = now.with(app.settings.checkInTime())
            val next = if (today > now) today else today.plusDays(1)
            val request = OneTimeWorkRequestBuilder<CheckIn>().setInitialDelay(Duration.between(now, next)).build()
            work.enqueueUniqueWork(NAME, policy, request)
        }

        fun answered(settings: Settings) {
            settings.isCheckInAnswered = true
            settings.ignoredCheckIns = 0
        }
    }
}

fun List<AccountRow>.cash(): AccountRow? = firstOrNull { it.account.type == AccountType.CASH }

/**
 * Daily while answered, weekly after three ignored in a row, and never about pocket change. [cashMinor] is null while
 * nobody has written any cash down, and below zero when more was spent than Daftar knows of. Days are epoch days.
 */
fun isCheckInDue(today: Int, lastCheckIn: Int, ignoredInARow: Int, cashMinor: Long?): Boolean =
    (cashMinor == null || cashMinor !in 0..SMALL_CHANGE_MINOR) && today - lastCheckIn >= if (ignoredInARow >= 3) 7 else 1

private const val SMALL_CHANGE_MINOR = 50_00L
