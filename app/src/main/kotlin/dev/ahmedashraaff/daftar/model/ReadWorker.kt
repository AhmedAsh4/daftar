package dev.ahmedashraaff.daftar.model

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Lets the model the user imported improve guesses about messages no parser reads. They still wait for the user. */
class ReadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        val settings = app.settings
        val file = app.models.file(ModelKind.READER) ?: return Result.success()
        if (settings.readerCrashes >= MOST_CRASHES) return Result.success()
        // Another model may read what this one could not, so each keeps its own list.
        val version = file.lastModified()
        val keys = app.database.ledger().openGuesses().associateBy { "$version:${it.id}" }
        val waiting = keys.filterKeys { it !in settings.readByModel }.entries.take(MOST_AT_ONCE)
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
        if (app.notifications.isShown(transactionId)) app.database.books().row(transactionId).first()?.let(app.notifications::review)
    }

    companion object {
        const val MOST_CRASHES = 2

        /** A large backlog is spread over several runs, to spare the battery. The newest come first. */
        private const val MOST_AT_ONCE = 40
        private const val NAME = "read"

        fun run(app: DaftarApp, policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE) {
            if (app.models.file(ModelKind.READER) == null) return
            WorkManager.getInstance(app).enqueueUniqueWork(
                NAME,
                policy,
                OneTimeWorkRequestBuilder<ReadWorker>()
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }

        /** For a new model, in place of whatever the last one was doing. */
        fun startOver(app: DaftarApp) {
            app.settings.readerCrashes = 0
            run(app, ExistingWorkPolicy.REPLACE)
        }

        fun stop(app: DaftarApp) = WorkManager.getInstance(app).cancelUniqueWork(NAME)
    }
}
