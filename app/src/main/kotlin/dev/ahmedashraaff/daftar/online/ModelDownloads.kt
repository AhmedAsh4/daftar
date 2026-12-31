package dev.ahmedashraaff.daftar.online

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.model.ImportProblem
import dev.ahmedashraaff.daftar.model.ModelKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** [share] is how much has arrived, from 0 to 1. */
data class Download(val share: Float, val isWaiting: Boolean, val isFinished: Boolean, val hasFailed: Boolean)

/** Fetches recommended models with Android's own download service, which goes on when Daftar is closed. */
class ModelDownloads(private val app: DaftarApp) {

    private val service = app.getSystemService(DownloadManager::class.java)
    private val preferences = app.settings.preferences

    /** Returns what is in the way, or null when the download has begun. */
    @Synchronized
    fun start(model: OnlineModel): ImportProblem? {
        if (progress(model.kind)?.hasFailed == false) return null
        if (model.kind == ModelKind.VOICE && app.models.lacksSpeechFinder) {
            SpeechFinderWorker.run(app)
            return null
        }
        val target = file(model.kind) ?: return ImportProblem.NO_SPACE
        cancel(model.kind)
        app.models.problemWith(model.size, copies = 2)?.let { return it }
        val request = DownloadManager.Request(model.address.toUri())
            .setTitle(model.name)
            .setDestinationUri(target.toUri())
            // A model would eat into a mobile bundle.
            .setAllowedOverMetered(false)
            .addRequestHeader("User-Agent", "Daftar")
        val id = try {
            service.enqueue(request)
        } catch (e: RuntimeException) {
            // Some people switch the phone's download service off.
            Log.w("Daftar", "Could not start a download: ${e.javaClass.simpleName}")
            return ImportProblem.DOWNLOAD_FAILED
        }
        preferences.edit { putLong(key(model.kind), id) }
        return null
    }

    /** Null when nothing is being fetched. */
    @Synchronized
    fun progress(kind: ModelKind): Download? {
        val id = id(kind) ?: return null
        return service.query(DownloadManager.Query().setFilterById(id))?.use {
            if (!it.moveToFirst()) return@use null
            fun number(column: String) = it.getLong(it.getColumnIndexOrThrow(column))
            val status = number(DownloadManager.COLUMN_STATUS).toInt()
            val size = RECOMMENDED.first { model -> model.kind == kind }.size
            Download(
                share = (number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).toFloat() / size).coerceIn(0f, 1f),
                isWaiting = status == DownloadManager.STATUS_PAUSED || status == DownloadManager.STATUS_PENDING,
                isFinished = status == DownloadManager.STATUS_SUCCESSFUL,
                hasFailed = status == DownloadManager.STATUS_FAILED,
            )
            // Removed in the phone's own list of downloads.
        } ?: null.also { cancel(kind) }
    }

    /** Also clears away what has arrived. */
    @Synchronized
    fun cancel(kind: ModelKind) {
        id(kind)?.let { service.remove(it) }
        preferences.edit { remove(key(kind)) }
        file(kind)?.delete()
    }

    /** Puts every finished download to use. */
    fun setUp() = RECOMMENDED.forEach { model ->
        val download = progress(model.kind) ?: return@forEach
        if (!download.isFinished && !download.hasFailed) return@forEach
        if (download.isFinished && model.kind == ModelKind.VOICE && app.models.speechFinder() == null) return@forEach SpeechFinderWorker.run(app)
        val file = file(model.kind)
        if (download.hasFailed || file == null) app.models.report(model.kind, ImportProblem.DOWNLOAD_FAILED)
        else app.models.import(model, file)
        cancel(model.kind)
    }

    /**
     * Versions up to 0.5.0 offered a second model, of more than a gigabyte, to read messages. This takes what is left
     * of it off the phone. The settings go last, so a run that was cut short is made up for at the next start.
     */
    fun clearReader() {
        val files = listOfNotNull(
            File(app.filesDir, "models/reader.gguf"), File(app.filesDir, "models/reader.gguf.part"),
            app.getExternalFilesDir(null)?.let { File(it, "reader.gguf.download") },
        )
        if (READER_SETTINGS.none(preferences::contains) && files.none(File::exists)) return
        listOf("read", "read-waiting").forEach { WorkManager.getInstance(app).cancelUniqueWork(it) }
        val id = preferences.getLong("download READER", NONE)
        // Throws where the phone's download service is switched off. Then nothing is coming either.
        if (id != NONE) runCatching { service.remove(id) }
        files.forEach(File::delete)
        preferences.edit { READER_SETTINGS.forEach(::remove) }
    }

    private fun id(kind: ModelKind) = preferences.getLong(key(kind), NONE).takeIf { it != NONE }

    private fun key(kind: ModelKind) = "download ${kind.name}"

    private fun file(kind: ModelKind): File? = app.getExternalFilesDir(null)?.let { File(it, "${kind.fileName}.download") }

    private companion object {
        const val NONE = -1L
        val READER_SETTINGS = listOf("reader.gguf", "readByModel", "readerCrashes", "download READER")
    }
}

/** Copying and checking a model can outlast a broadcast. */
class SetUpWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        withContext(Dispatchers.IO) { (applicationContext as DaftarApp).downloads.setUp() }
        return Result.success()
    }

    companion object {
        fun run(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "set-up-models", ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<SetUpWorker>().build(),
            )
        }
    }
}

/** Fetches what the voice model needs beside it, over Wi-Fi like the model, and then sets the model up. */
class SpeechFinderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val models = (applicationContext as DaftarApp).models
        try {
            withContext(Dispatchers.IO) { if (models.speechFinder() == null) models.keepSpeechFinder(fetchSpeechFinder()) }
        } catch (e: IOException) {
            Log.w("Daftar", "Could not fetch the speech finder: ${e.javaClass.simpleName}")
            return Result.retry()
        }
        SetUpWorker.run(applicationContext)
        return Result.success()
    }

    companion object {
        fun run(context: Context) {
            val request = OneTimeWorkRequestBuilder<SpeechFinderWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("speech-finder", ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** Told by the download service. Anyone could send this, so it only makes Daftar look at its own downloads. */
class DownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == DownloadManager.ACTION_DOWNLOAD_COMPLETE) SetUpWorker.run(context)
    }
}
