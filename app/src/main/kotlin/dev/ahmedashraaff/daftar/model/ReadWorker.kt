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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Lets the model the user imported improve guesses about messages no parser reads. They still wait for the user. */
class ReadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DaftarApp
        val settings = app.settings
        val file = app.models.file(ModelKind.READER) ?: return Result.success()
        if (settings.readerCrashes >= MOST_CRASHES) return Result.success()
        return try {
            val waiting = app.database.ledger().guessesAfter(settings.readUpTo)
            if (waiting.isEmpty()) return Result.success()
            // A broken model ends the whole app, and would again at every start. Only coming back from it clears this.
            settings.readerCrashes++
            val model = LanguageModel.open(file)
            if (model == null) settings.readerCrashes = MOST_CRASHES
            model?.use {
                for (message in waiting) {
                    if (isStopped) break
                    val reading = answersAbout(message.text)
                        ?.let { answers -> model.answer(questionAbout(message.text), answers) }
                        ?.let { answer -> readAnswer(answer, message.text) }
                    if (reading != null) app.ledger.improve(message.id, reading)?.let { id -> show(app, id) }
                    settings.readUpTo = message.id
                }
                settings.readerCrashes = 0
            }
            Result.success()
        } catch (e: CancellationException) {
            settings.readerCrashes = 0
            throw e
        } catch (e: Exception) {
            Log.e("Daftar", "Could not read with the model: ${e.javaClass.simpleName}")
            settings.readerCrashes = 0
            Result.failure()
        }
    }

    private suspend fun show(app: DaftarApp, transactionId: Long) {
        if (app.notifications.isShown(transactionId)) app.database.books().row(transactionId).first()?.let(app.notifications::review)
    }

    companion object {
        const val MOST_CRASHES = 2

        fun run(app: DaftarApp) {
            if (app.models.file(ModelKind.READER) == null) return
            WorkManager.getInstance(app).enqueueUniqueWork(
                "read",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<ReadWorker>()
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }

        /** A new model may read what the last one could not. */
        fun startOver(app: DaftarApp) {
            app.settings.readUpTo = 0
            app.settings.readerCrashes = 0
            run(app)
        }
    }
}
