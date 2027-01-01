package dev.ahmedashraaff.daftar

import android.app.Application
import androidx.work.ExistingWorkPolicy
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.capture.Classifier
import dev.ahmedashraaff.daftar.capture.Judge
import dev.ahmedashraaff.daftar.capture.Ledger
import dev.ahmedashraaff.daftar.data.BackupWorker
import dev.ahmedashraaff.daftar.data.Corrections
import dev.ahmedashraaff.daftar.data.DaftarDatabase
import dev.ahmedashraaff.daftar.data.Imports
import dev.ahmedashraaff.daftar.data.OVERALL
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.alertDue
import dev.ahmedashraaff.daftar.data.answerAbout
import dev.ahmedashraaff.daftar.data.isUncheckedIncome
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.spentOn
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.model.Models
import dev.ahmedashraaff.daftar.notify.BillWorker
import dev.ahmedashraaff.daftar.notify.CheckIn
import dev.ahmedashraaff.daftar.notify.Notifications
import dev.ahmedashraaff.daftar.online.ModelDownloads
import dev.ahmedashraaff.daftar.online.RateWorker
import dev.ahmedashraaff.daftar.online.SpeechFinderWorker
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.widget.DaftarWidget
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

class DaftarApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings by lazy { Settings(this) }
    val notifications by lazy { Notifications(this) }

    /** Opened on first use, off the main thread. Throws if the stored key cannot open it. */
    val database by lazy { DaftarDatabase.open(this) }

    /** Everything there is. Pages share it, so going from one to the next does not read it again. */
    val history by lazy { database.history().shareIn(scope, SharingStarted.WhileSubscribed(KEPT_MS, replayExpirationMillis = 0), replay = 1) }
    val models by lazy { Models(this) }
    val downloads by lazy { ModelDownloads(this) }
    val corrections by lazy { Corrections(database) }
    val imports by lazy { Imports(database, settings) }
    val ledger by lazy {
        val judge = Judge(database.ledger(), Classifier.load(this))
        Ledger(database, judge::forget, judge::looksLikePayment)
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        CatchUpWorker.runIfDue(this)
        planJobs()
        scope.launch { DaftarWidget.followAll(this@DaftarApp) }
        scope.launch {
            downloads.clearReader()
            if (models.lacksSpeechFinder) SpeechFinderWorker.run(this@DaftarApp)
        }
    }

    /**
     * Android keeps the jobs once they are planned, so most starts, like the one for a message, have nothing to plan. Once
     * a day it is done again, in case one was lost, and after an update or a restored backup, which may want others.
     */
    private fun planJobs() {
        val today = LocalDate.now().toEpochDay().toInt()
        if (settings.plannedOn == today && settings.lastVersion == BuildConfig.VERSION_CODE) return
        CatchUpWorker.runDaily(this)
        RateWorker.runDaily(this)
        CheckIn.schedule(this, ExistingWorkPolicy.KEEP)
        BillWorker.schedule(this)
        BackupWorker.schedule(this)
        settings.plannedOn = today
    }

    fun isNews(captured: Captured) = !captured.isHistory && Duration.between(captured.arrivedAt, Instant.now()) < STILL_NEWS

    /** Records a message and tells the user about it, unless it is old news. */
    suspend fun capture(captured: Captured) {
        val id = ledger.record(captured) ?: return
        if (!isNews(captured)) return
        // The same payment heard about twice needs no second answer.
        database.books().row(id).first()?.takeIf { it.transaction.state != TransactionState.CONFIRMED }?.let { row ->
            val isAsked = row.transaction.isUncheckedIncome &&
                database.books().moneyIn().first().answerAbout(row.transaction.merchant) != TransactionType.INCOME
            val plan = database.books().plans().first().firstOrNull { plan -> plan.paid.any { it.payment.transactionId == id } }
            val expected = plan?.takeIf { !it.isVarying }?.paid?.first { it.payment.transactionId == id }?.payment?.expectedMinor
            notifications.review(row, isAsked, expected.takeIf { it != row.transaction.amountMinor })
        }
        checkBudgets()
    }

    /** Warns at 80% and at 100% of each limit, once a month each. */
    suspend fun checkBudgets() {
        val books = database.books()
        val budgets = books.budgets().first().ifEmpty { return }
        val month = YearMonth.now()
        val transactions = books.between(month.startMillis(), month.plusMonths(1).startMillis()).first()
        val totals = totalsOf(transactions, shares = sharesOf(books.repayments().first()))
        val categories = books.categories().first()
        val resources = inChosenLanguage().resources
        budgets.forEach { budget ->
            val spent = totals.spentOn(budget, categories)
            val percent = budget.alertDue(spent, month) ?: return@forEach
            val name = if (budget.categoryId == OVERALL) resources.getString(R.string.month_limit)
                else categories.firstOrNull { it.id == budget.categoryId }?.name(resources) ?: return@forEach
            notifications.budgetReached(budget.categoryId, name, percent, spent, budget.limitMinor)
            books.save(budget.copy(lastAlert = "$month $percent"))
        }
    }

    private companion object {
        /** How long [history] stays in memory after the last page that shows it. */
        const val KEPT_MS = 5_000L

        val STILL_NEWS: Duration = Duration.ofDays(1)
    }
}
