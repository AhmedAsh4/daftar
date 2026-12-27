package dev.ahmedashraaff.daftar.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.BillPlan
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.plans
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first

/** Every morning, writes down the bills that are due and speaks of those the user wants to hear about. */
class BillWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        try {
            // A phone that was off in the morning can catch up late, but not in the middle of the night.
            if (LocalTime.now() >= MORNING) lookAt(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed worker would take the next mornings down with it.
            Log.e("Daftar", "Could not look at the bills: ${e.javaClass.simpleName}")
        }
        // Replacing would cancel this very worker.
        schedule(app, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val NAME = "bills"
        private val MORNING: LocalTime = LocalTime.of(9, 0)

        /** Plans the next morning. When the app merely starts, the plan is kept, as for the evening check-in. */
        fun schedule(app: DaftarApp, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val now = ZonedDateTime.now()
            val today = now.with(MORNING)
            val next = if (today > now) today else today.plusDays(1)
            val request = OneTimeWorkRequestBuilder<BillWorker>().setInitialDelay(Duration.between(now, next)).build()
            WorkManager.getInstance(app).enqueueUniqueWork(NAME, policy, request)
        }

        /** Called when a bill has changed, as it may be due already. */
        suspend fun lookAtNow(app: DaftarApp) {
            if (LocalTime.now() >= MORNING) lookAt(app)
        }

        private suspend fun lookAt(app: DaftarApp, today: LocalDate = LocalDate.now()) {
            val books = app.database.books()
            app.corrections.writeDueBills(today).forEach { id -> books.row(id).first()?.let(app.notifications::billWritten) }
            val categories = books.categories().first()
            val accounts = books.accounts().first().map { it.account }
            books.plans().first().filter { it.isWorthTelling(today) }.forEach { plan ->
                val bill = plan.bill
                app.notifications.billDue(plan, categories.firstOrNull { it.id == bill.categoryId }, accounts.firstOrNull { it.id == bill.accountId }, today)
                app.corrections.save(bill.copy(toldAbout = today.toEpochDay()))
            }
            app.checkBudgets()
        }
    }
}

/** Whether to speak of this bill [today]: the day before, if the user wants that, or once on the day to ask if it is paid. */
fun BillPlan.isWorthTelling(today: LocalDate): Boolean {
    val told = LocalDate.ofEpochDay(bill.toldAbout)
    val day = next ?: return false
    if (bill.onDay == OnDay.ASK && day <= today) {
        val askFrom = maxOf(day, LocalDate.ofEpochDay(bill.askAgainOn))
        if (today >= askFrom && told < askFrom) return true
    }
    return bill.isReminded && told < today && open().takeWhile { it <= today.plusDays(1) }.lastOrNull() == today.plusDays(1)
}
