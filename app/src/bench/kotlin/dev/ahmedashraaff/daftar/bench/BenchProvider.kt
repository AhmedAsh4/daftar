package dev.ahmedashraaff.daftar.bench

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Telephony.Sms
import androidx.core.content.edit
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.ask.grammar
import dev.ahmedashraaff.daftar.capture.Captured
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.data.Source
import dev.ahmedashraaff.daftar.model.LanguageModel
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.transcribe
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.widget.HomeWidget
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.random.Random

internal fun SupportSQLiteDatabase.rows(sql: String): String = query(sql).use { cursor ->
    generateSequence { if (cursor.moveToNext()) (0 until cursor.columnCount).joinToString("|") { cursor.getString(it).orEmpty() } else null }.joinToString("\n")
}

/** How tools/bench works the app: `adb shell content call --uri content://dev.ahmedashraaff.daftar.bench --method … --arg …`. */
class BenchProvider : ContentProvider() {

    private val app get() = checkNotNull(context).applicationContext as DaftarApp
    private val folder get() = File(app.filesDir, "bench").also { it.mkdirs() }

    /** Before the app itself starts, so nothing of its start is missed. */
    override fun onCreate(): Boolean {
        (checkNotNull(context).applicationContext as android.app.Application).registerActivityLifecycleCallbacks(Probe)
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val result = try {
            runBlocking { run(method, arg.orEmpty(), extras ?: Bundle.EMPTY) }
        } catch (e: Throwable) { // Told to the script, which stops there.
            mapOf("error" to e.stackTraceToString().take(1500))
        }
        return Bundle().apply { putString("out", JSONObject(result).toString()) }
    }

    private suspend fun run(method: String, arg: String, extras: Bundle): Map<String, Any> = when (method) {
        "seed" -> mapOf("totals" to Seed(app).run())
        "golden" -> save("golden.txt", app.golden())
        "replay" -> save("replay.txt", app.replay())
        "sql" -> save("sql.txt", app.database.openHelper.writableDatabase.rows(arg))
        "filled" -> mapOf("ms" to Probe.filled.await())
        "route" -> {
            val start = SystemClock.uptimeMillis()
            app.startActivity(Intent(app, MainActivity::class.java).putExtra(MainActivity.ROUTE, arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            val shown = Probe.awaitFrom(checkNotNull(extras.getString("marker")), start)
            // Something typed the moment the page is there, before what it reads can be.
            val then = extras.getString("then") ?: return mapOf("ms" to shown)
            mapOf("ms" to shown + Probe.go("type:$then", checkNotNull(extras.getString("thenMarker"))))
        }
        "go" -> mapOf("ms" to Probe.go(arg, checkNotNull(extras.getString("marker"))))
        "tree" -> save("tree.txt", Probe.tree())
        "scroll" -> mapOf("done" to Probe.scrollTo(arg.toInt()).let { true })
        "frames" -> Probe.takeFrames()
        "settle" -> settle().let { mapOf("cpuMs" to Process.getElapsedCpuTime()) }
        "sms" -> sms(arg, extras.getInt("n"))
        "inbox" -> inbox(arg.toInt())
        "scan" -> scan(isAgain = arg == "again")
        "widget" -> widget(isOn = arg != "off")
        "ask" -> ask(File(folder, arg), extras.getInt("n", 8))
        "voice" -> voice(File(folder, arg))
        else -> error("Unknown method $method")
    }

    private fun save(name: String, text: String): Map<String, Any> {
        File(folder, name).writeText(text)
        return mapOf("sha" to sha(text), "length" to text.length)
    }

    /** Waits until the app has done nothing for a second. */
    private suspend fun settle() {
        var quiet = 0
        var before = Process.getElapsedCpuTime()
        while (quiet < 10) {
            delay(100)
            val now = Process.getElapsedCpuTime()
            quiet = if (now - before <= 2) quiet + 1 else 0
            before = now
        }
    }

    private fun written() = File("/proc/self/io").readLines().first { it.startsWith("write_bytes") }.substringAfter(": ").toLong()

    /** Rows written since the database was opened. Asked in a transaction, because only one connection writes. */
    private fun changes(): Long {
        val database = app.database.openHelper.writableDatabase
        database.beginTransaction()
        return try { database.rows("SELECT total_changes()").toLong() } finally { database.endTransaction() }
    }

    private suspend fun measured(isWholeProcess: Boolean = false, work: suspend () -> Unit): Map<String, Any> {
        val changes = if (isWholeProcess) 0 else changes()
        val written = if (isWholeProcess) 0 else written()
        val cpu = if (isWholeProcess) 0 else Process.getElapsedCpuTime()
        val start = SystemClock.elapsedRealtimeNanos()
        work()
        val wall = (SystemClock.elapsedRealtimeNanos() - start) / 1e6
        settle()
        val result = mapOf("ms" to wall, "cpuMs" to Process.getElapsedCpuTime() - cpu, "writtenKb" to (written() - written) / 1024)
        return result + mapOf("rowsWritten" to changes() - changes)
    }

    /** One message, as if it came now. "bank", "unknown" or "advert", with "cold-" in front to count the start of the process too. */
    private suspend fun sms(kind: String, n: Int): Map<String, Any> {
        val isCold = kind.startsWith("cold-")
        if (!isCold) settle()
        val random = Random(1000 + n)
        val now = ZonedDateTime.now(ZONE)
        val minor = 100_000L + n * 137
        val (sender, text) = when (kind.removePrefix("cold-")) {
            "bank" -> Words.CA to Words.fromAccount(now, minor, Words.shop(random), 3_000_000L - n)
            "unknown" -> Words.UNKNOWN to Words.unknown(minor, Words.shop(random))
            else -> "PROMO$n" to Words.advert(random)
        }
        return measured(isWholeProcess = isCold) { app.capture(Captured(Source.SMS, sender, text, now.toInstant(), Instant.now())) }
    }

    /** Puts [count] messages of the last months in the phone's inbox. Needs `appops set … WRITE_SMS allow`. */
    private fun inbox(count: Int): Map<String, Any> {
        val values = invented(count, Random(99)).filter { it.source == Source.SMS }.map {
            ContentValues().apply {
                put(Sms.ADDRESS, it.sender)
                put(Sms.BODY, it.text)
                put(Sms.DATE, it.arrivedAt.toEpochMilli())
                put(Sms.DATE_SENT, it.arrivedAt.toEpochMilli())
                put(Sms.THREAD_ID, 1)
                put(Sms.READ, 1)
            }
        }
        val added = app.contentResolver.bulkInsert(Sms.Inbox.CONTENT_URI, values.toTypedArray())
        return mapOf("added" to added)
    }

    /** One catch-up scan of the last 90 days. The first finds everything new, the next one finds nothing. */
    private suspend fun scan(isAgain: Boolean): Map<String, Any> {
        // The app scans by itself as it starts. That one has to be over, or it would do the work before the clock runs.
        settle()
        val before = app.database.ledger().totals()
        val capture = app.getSharedPreferences("capture", Context.MODE_PRIVATE)
        capture.edit(commit = true) { putLong("scannedTo", NOW.minusDays(88).toInstant().toEpochMilli()) }
        val result = measured {
            CatchUpWorker.runNow(app)
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow("catch-up-now").first { all -> all.isNotEmpty() && all.all { it.state.isFinished } }
                .also { all -> check(all.last().state == WorkInfo.State.SUCCEEDED) { all.toString() } }
        }
        val after = app.database.ledger().totals()
        check(isAgain == (before == after)) { "From $before to $after" }
        return result + mapOf("totals" to after)
    }

    /** Needs `appwidget grantbind`. */
    private fun widget(isOn: Boolean): Map<String, Any> {
        val host = AppWidgetHost(app, 1)
        if (!isOn) return mapOf("id" to 0).also { host.deleteHost() }
        val id = host.allocateAppWidgetId()
        check(AppWidgetManager.getInstance(app).bindAppWidgetIdIfAllowed(id, ComponentName(app, HomeWidget::class.java))) { "Not allowed" }
        return mapOf("id" to id)
    }

    /** Answers the [n] first questions of a file with one on each line. */
    private fun ask(questions: File, n: Int): Map<String, Any> {
        val file = checkNotNull(app.models.file(ModelKind.ASK)) { "No model" }
        val start = SystemClock.elapsedRealtimeNanos()
        val model = checkNotNull(LanguageModel.open(file))
        val load = (SystemClock.elapsedRealtimeNanos() - start) / 1e6
        val answers = model.use {
            questions.readLines().take(n).map { question ->
                val asked = SystemClock.elapsedRealtimeNanos()
                val said = model.answer(question, grammar(question))
                (SystemClock.elapsedRealtimeNanos() - asked) / 1e6 to "$question\t${said?.text?.replace("\n", "; ")}\t${said?.sureness}"
            }
        }
        val times = answers.map { it.first }
        return save("answers.txt", answers.joinToString("\n") { it.second }) + mapOf("loadMs" to load, "firstMs" to times.first(), "medianMs" to times.sorted()[times.size / 2])
    }

    /** What is said in a file of 16 kHz mono 16-bit sound with the usual header of 44 bytes. */
    private fun voice(recording: File): Map<String, Any> {
        val sound = ByteBuffer.wrap(recording.readBytes().drop(44).toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = FloatArray(sound.remaining()) { sound[it] / 32768f }
        val model = checkNotNull(app.models.file(ModelKind.VOICE)) { "No model" }
        val finder = checkNotNull(app.models.speechFinder())
        // As fast as someone says it.
        var end = 0L
        val text = runBlocking {
            val sound = Channel<FloatArray>(Channel.UNLIMITED)
            val writing = async { transcribe(model, sound, "ar", finder) }
            samples.asList().chunked(1_600).forEach {
                delay(100)
                sound.send(it.toFloatArray())
            }
            sound.close()
            end = SystemClock.elapsedRealtimeNanos()
            checkNotNull(writing.await())
        }
        return save("voice.txt", text) + mapOf("ms" to (SystemClock.elapsedRealtimeNanos() - end) / 1e6, "soundMs" to samples.size / 16)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
