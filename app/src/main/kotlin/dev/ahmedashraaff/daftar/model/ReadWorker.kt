package dev.ahmedashraaff.daftar.model

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration

/** Lets the model the user imported improve guesses about messages no parser reads. They still wait for the user. */
class ReadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    /** Both kinds of run keep the same notes, so they take turns. */
    override suspend fun doWork(): Result = turn.withLock { readGuesses() }

    private suspend fun readGuesses(): Result {
        val app = applicationContext as DaftarApp
        val settings = app.settings
        val file = app.models.file(ModelKind.READER) ?: return Result.success()
        if (settings.readerCrashes >= MOST_CRASHES) return Result.success()
        // Another model may read what this one could not, so each keeps its own list.
        val version = file.lastModified()
        val keys = app.database.ledger().openGuesses().associateBy { "$version:${it.id}" }
        val since = if (inputData.getBoolean(ONLY_NEW, false)) System.currentTimeMillis() - JUST_ARRIVED.toMillis() else 0
        val waiting = keys.filter { (key, message) -> key !in settings.readByModel && message.arrivedAt >= since }.entries.take(MOST_AT_ONCE)
        if (waiting.isEmpty()) return Result.success()
        settings.readByModel = settings.readByModel intersect keys.keys

        // A broken model ends the whole app, and would again at every start. Only getting past it clears this.
        settings.readerCrashes++
        val model = LanguageModel.open(file)
        if (model == null) settings.readerCrashes = MOST_CRASHES
        model?.use {
            for ((key, message) in waiting) {
                if (isStopped) break
                // Noted first: a message the model cannot survive is then skipped the next time.
                settings.readByModel += key
                settings.readerCrashes = maxOf(settings.readerCrashes, 1)
                try {
                    read(app, model, message)
                } catch (e: CancellationException) {
                    settings.readByModel -= key
                    throw e
                } catch (e: Exception) {
                    Log.e("Daftar", "Could not read with the model: ${e.javaClass.simpleName}")
                } finally {
                    settings.readerCrashes = 0
                }
            }
            settings.readerCrashes = 0
        }
        return Result.success()
    }

    private suspend fun read(app: DaftarApp, model: LanguageModel, message: Message) {
        val answers = answersAbout(message.text) ?: return
        val reading = model.answer(questionAbout(message.text), answers)?.let { readAnswer(it, message.text) } ?: return
        app.ledger.improve(message.id, reading)?.let { show(app, it) }
    }

    private suspend fun show(app: DaftarApp, transactionId: Long) {
        if (app.notifications.isShown(transactionId)) app.database.books().row(transactionId).first()?.let { app.notifications.review(it) }
    }

    companion object {
        const val MOST_CRASHES = 2

        /** A large backlog is spread over several runs, to keep the phone cool. The newest come first. */
        private const val MOST_AT_ONCE = 40
        private const val NEW = "read"
        private const val WAITING = "read-waiting"
        private const val ONLY_NEW = "onlyNew"
        private val JUST_ARRIVED: Duration = Duration.ofHours(1)
        private val turn = Mutex()

        /** Reads what has just arrived, while the user may still be looking at its notification. */
        fun readNew(app: DaftarApp) = enqueue(
            app, NEW, ExistingWorkPolicy.APPEND_OR_REPLACE, onlyNew = true, Constraints.Builder().setRequiresBatteryNotLow(true).build(),
        )

        /** Reads everything older. Nothing uses more battery, so that waits for the charger. */
        fun readWaiting(app: DaftarApp, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) =
            enqueue(app, WAITING, policy, onlyNew = false, Constraints.Builder().setRequiresCharging(true).build())

        private fun enqueue(app: DaftarApp, name: String, policy: ExistingWorkPolicy, onlyNew: Boolean, constraints: Constraints) {
            if (app.models.file(ModelKind.READER) == null) return
            WorkManager.getInstance(app).enqueueUniqueWork(
                name,
                policy,
                OneTimeWorkRequestBuilder<ReadWorker>()
                    .setInputData(workDataOf(ONLY_NEW to onlyNew))
                    .setConstraints(constraints)
                    .build(),
            )
        }

        /** For a new model, in place of whatever the last one was doing. */
        fun startOver(app: DaftarApp) {
            app.settings.readerCrashes = 0
            readWaiting(app, ExistingWorkPolicy.REPLACE)
        }

        fun stop(app: DaftarApp) = listOf(NEW, WAITING).forEach { WorkManager.getInstance(app).cancelUniqueWork(it) }
    }
}
