package dev.ahmedashraaff.daftar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.widget.HomeWidget
import dev.ahmedashraaff.daftar.widget.WidgetFace
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Draws the widget with its real code, the way a launcher inflates it. */
@RunWith(AndroidJUnit4::class)
class WidgetPictures {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as DaftarApp
    private val top = listOf("Eating out" to 310000L, "Entertainment" to 145000L, "Transport" to 90000L)
    private val long = listOf("Gifts and charity" to 310000L, "Entertainment" to 145000L, "Subscriptions" to 12345050L)
    private fun face(spent: Long, limit: Long, rows: List<Pair<String, Long>>, have: Long = 1750000, today: Long = 6000) =
        WidgetFace(spent, limit, today, rows.map { (n, a) -> STARTER_CATEGORIES.first { it.nameEn == n } to a }, have)

    @Test fun pictures() {
        app.settings.language = "en"
        picture("spent", face(800000, 0, top), true, 317, 172)
        picture("left", face(800000, 1500000, top), true, 317, 172)
        picture("long", face(1234550, 0, long, have = 23456700, today = 125050), true, 317, 172)
        picture("over", face(16630050, 15000000, long, have = -123450, today = 95000), true, 300, 150)
        picture("small", face(800000, 1500000, top), false, 151, 172)
        app.settings.language = "ar"
        picture("arabic", face(800000, 1500000, top), true, 317, 172)
        app.settings.language = "en"; app.settings.isLocked = true
        picture("locked", face(800000, 1500000, top), true, 317, 172)
        app.settings.isLocked = false
    }

    private fun picture(name: String, face: WidgetFace, isWide: Boolean, w: Int, h: Int) {
        val views = HomeWidget.Companion::class.java.getDeclaredMethod("views", DaftarApp::class.java, WidgetFace::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(HomeWidget.Companion, app, face, isWide) as RemoteViews
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val d = app.resources.displayMetrics.density
            val pw = (w * d).toInt(); val ph = (h * d).toInt()
            val view = views.apply(app, FrameLayout(app))
            repeat(2) {
                view.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, pw, ph)
            }
            val bitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            app.openFileOutput("widget-$name.png", 0).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (isWide) listOf(R.id.widget_name_1, R.id.widget_name_2, R.id.widget_name_3, R.id.widget_left_name, R.id.widget_left, R.id.widget_today_name, R.id.widget_today, R.id.widget_have).forEach { id ->
                val text = view.findViewById<TextView>(id)
                assertEquals("$name: ${text.text} is cut off at ${text.textSize / d}", 0, text.layout.getEllipsisCount(0))
            }
        }
    }
}
