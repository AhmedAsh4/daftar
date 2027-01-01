package dev.ahmedashraaff.daftar

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.data.Budget
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.widget.WIDGETS
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only for this emulator: placed by the phone, drawn by the providers from the app's own database. */
class PlacedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as DaftarApp

    private val placed = mutableMapOf<String, AppWidgetHostView>()

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().readText()

    private fun picture(name: String) {
        Thread.sleep(2500)
        val dir = File(app.getExternalFilesDir(null), "pictures").apply { mkdirs() }
        File(dir, "screen-$name.png").outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun View.texts(): List<String> = when {
        visibility != View.VISIBLE -> emptyList()
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> listOfNotNull((this as? TextView)?.text?.toString()?.filter { c -> c !in '\u2066'..'\u2069' }?.ifEmpty { null })
    }

    private fun seen(): List<String> {
        fun read(node: android.view.accessibility.AccessibilityNodeInfo?): List<String> =
            if (node == null) emptyList() else listOfNotNull((node.text ?: node.contentDescription)?.toString()) + (0 until node.childCount).flatMap { read(node.getChild(it)) }
        return read(instrumentation.uiAutomation.rootInActiveWindow).take(14)
    }

    private fun wait(what: String, isSo: () -> Boolean) {
        repeat(60) { if (isSo()) return; Thread.sleep(500) }
        throw AssertionError("Never: $what, but ${placed.mapValues { (_, view) -> view.texts() }}")
    }

    @Test
    fun placedAndKeptUpToDate() {
        app.settings.isOnboarded = true
        println(shell("appwidget grantbind --package ${app.packageName} --user 0"))
        var now = 0L
        runBlocking {
            val cash = app.corrections.cashAccount().id
            // Cash counts from the moment there is an account for it.
            Thread.sleep(6000); now = System.currentTimeMillis()
            app.corrections.addAll(listOf(
                Edit(20_000_00, "EGP", TransactionType.INCOME, cash, null, "Salary", null, now - 5000),
                Edit(1_365_00, "EGP", TransactionType.EXPENSE, cash, null, "Carrefour", 1, now - 4000),
                Edit(690_00, "EGP", TransactionType.EXPENSE, cash, null, "Corner Cafe", 2, now - 3000),
            ))
            app.database.books().save(Budget(0, 5_000_00)); app.database.books().save(Budget(1, 2_000_00)); app.database.books().save(Budget(2, 800_00))
        }
        val manager = AppWidgetManager.getInstance(app)
        val views = placed
        val activity = instrumentation.startActivitySync(Intent(app, dev.ahmedashraaff.daftar.widget.QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val density = app.resources.displayMetrics.density
        lateinit var host: AppWidgetHost
        instrumentation.runOnMainSync {
            host = AppWidgetHost(app, 7)
            val page = FrameLayout(activity).apply { setBackgroundColor(0xFF35566B.toInt()) }
            var top = 60
            WIDGETS.forEach { widget ->
                val id = host.allocateAppWidgetId()
                assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(app, widget.javaClass)))
                val info = manager.getAppWidgetInfo(id)
                println("LABEL ${info.loadLabel(app.packageManager)} ${info.minWidth / density}x${info.minHeight / density}")
                val (w, h) = when (widget.javaClass.simpleName) { "HomeWidget", "RecentWidget" -> 360 to 180; "AskWidget" -> 360 to 76; "FreeWidget" -> 172 to 84; else -> 172 to 150 }
                val view = host.createView(app, id, info)
                view.setPadding(0, 0, 0, 0)
                view.updateAppWidgetSize(Bundle(), w, h, w, h)
                page.addView(view, FrameLayout.LayoutParams((w * density).toInt(), (h * density).toInt()).apply { leftMargin = ((if (widget.javaClass.simpleName == "SpendingWidget") 200 else 16) * density).toInt(); topMargin = (top * density).toInt() })
                if (widget.javaClass.simpleName != "LimitsWidget") top += h + 10
                views[widget.javaClass.simpleName] = view
            }
            activity.setContentView(page)
            host.startListening()
        }
        fun texts(name: String): List<String> { var all = emptyList<String>(); instrumentation.runOnMainSync { all = views.getValue(name).texts() }; return all }
        wait("drawn") { texts("RecentWidget").contains("Corner Cafe") && texts("SpendingWidget").contains("2,055") && texts("LimitsWidget").contains("110") && texts("FreeWidget").contains("17,945") && texts("HomeWidget").contains("17,945") }
        picture("placed")
        runBlocking { app.corrections.add(Edit(74_00, "EGP", TransactionType.EXPENSE, app.corrections.cashAccount().id, null, "Uber", 3, now)) }
        wait("the new one") { texts("RecentWidget").first() == "Uber" && texts("SpendingWidget").contains("2,129") && texts("FreeWidget").contains("17,871") && texts("HomeWidget").contains("17,871") }
        app.settings.language = "ar"
        wait("Arabic") { texts("AskWidget") == listOf("اسأل دفتر") && texts("RecentWidget").contains("اليوم") }
        picture("placed-ar")
        app.settings.language = "en"
        app.settings.isLocked = true
        wait("hidden") { texts("RecentWidget") == listOf("Amounts are hidden. Opens Daftar") && texts("FreeWidget").last() == "••••" && texts("SpendingWidget").last() == "••••" }
        picture("placed-hidden")
        app.settings.isLocked = false
        wait("shown") { texts("FreeWidget").contains("17,871") }
        // What a tap opens. One of Daftar's own pages is always in front, as the phone lets only those open another.
        listOf("AskWidget" to android.R.id.background, "FreeWidget" to android.R.id.background, "LimitsWidget" to android.R.id.background,
            "SpendingWidget" to android.R.id.background, "RecentWidget" to android.R.id.background, "RecentWidget" to R.id.widget_row_1,
            "HomeWidget" to android.R.id.background, "AskWidget" to R.id.widget_add, "AskWidget" to R.id.widget_speak).forEachIndexed { index, (name, id) ->
            instrumentation.runOnMainSync { assertTrue("$name $id", views.getValue(name).findViewById<View>(id).performClick()) }
            Thread.sleep(3500)
            picture("tap-$index-$name")
            println("TAP $index $name ${seen()}")
        }
        println("SHORTCUTS " + app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.rank }.map { "${it.rank} ${it.id} ${it.shortLabel} ${it.intent}" })
        assertEquals(listOf("add", "speak", "ask"), app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.rank }.map { it.id })
        instrumentation.runOnMainSync { app.startActivity(app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.first { it.id == "ask" }.intent) }
        Thread.sleep(3500); picture("tap-9-shortcut"); println("TAP shortcut ${seen()}")
        host.deleteHost()
    }
}
