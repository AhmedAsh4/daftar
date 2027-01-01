package dev.ahmedashraaff.daftar

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.data.Free
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.widget.AskWidget
import dev.ahmedashraaff.daftar.widget.DaftarWidget
import dev.ahmedashraaff.daftar.widget.FreeWidget
import dev.ahmedashraaff.daftar.widget.HomeWidget
import dev.ahmedashraaff.daftar.widget.Limit
import dev.ahmedashraaff.daftar.widget.LimitsWidget
import dev.ahmedashraaff.daftar.widget.Look
import dev.ahmedashraaff.daftar.widget.MonthFace
import dev.ahmedashraaff.daftar.widget.RecentWidget
import dev.ahmedashraaff.daftar.widget.SpendingWidget
import dev.ahmedashraaff.daftar.widget.WidgetFace
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every widget as a launcher draws it, from invented amounts. Nothing here reads or changes what Daftar knows. */
class WidgetsTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext
    private val today = LocalDate.now()

    private fun category(id: Long) = STARTER_CATEGORIES.first { it.id == id }

    private val home = WidgetFace(2_660_00, 5_000_00, 230_00, listOf(category(1) to 1_365_00L, category(2) to 690_00L, category(3) to 605_00L), 17_000_00)
    private val free = Free(LocalDate.of(2027, 1, 31), true, 14_600_00, 2, 2_400_00)
    private val limits = listOf(Limit(category(2), 690_00, 800_00), Limit(category(1), 2_150_00, 2_000_00), Limit(null, 2_660_00, 5_000_00))
    private val month = MonthFace(YearMonth.of(2027, 1), 2_660_00, listOf(category(1) to 1_300_00L, category(2) to 650_00L, category(3) to 400_00L))
    private val recent = listOf(
        row(145_00, "Corner Cafe", TransactionType.EXPENSE, 2), row(250_00, "Sara", TransactionType.REFUND, null),
        row(38_00, "A shop with a name that goes on and on", TransactionType.EXPENSE, null, TransactionState.NEEDS_CHECK),
    )

    private fun row(minor: Long, merchant: String, type: TransactionType, categoryId: Long?, state: TransactionState = TransactionState.CONFIRMED) = TransactionRow(
        Transaction(accountId = null, amountMinor = minor, currency = "EGP", type = type, merchant = merchant, categoryId = categoryId, time = System.currentTimeMillis(), state = state),
        null, null, null, null, null, null, categoryId?.let(::category), null,
    )

    private fun look(language: String, isHidden: Boolean) = Look(
        app, app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }).resources, isHidden,
    )

    /** What is to be read on it at this size, in dp. */
    private fun <T : Any> DaftarWidget<T>.read(face: T, width: Int, height: Int, language: String = "en", isHidden: Boolean = false): List<String> {
        val density = app.resources.displayMetrics.density
        fun pixels(dp: Int) = (dp * density).toInt()
        var texts = emptyList<String>()
        instrumentation.runOnMainSync {
            val size = Bundle().apply { putInt("appWidgetMinWidth", width); putInt("appWidgetMaxHeight", height) }
            val views = views(look(language, isHidden), face, size)
            // Only since Android 12 does the phone pick between two sizes by itself.
            val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AppWidgetHostView(app).apply { updateAppWidget(views) }
                else FrameLayout(app).apply { addView(views.apply(app, this)) }
            repeat(2) {
                host.measure(View.MeasureSpec.makeMeasureSpec(pixels(width), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pixels(height), View.MeasureSpec.EXACTLY))
                host.layout(0, 0, pixels(width), pixels(height))
            }
            val shown = host.texts()
            run {
                val edge = pixels(10)
                val picture = android.graphics.Bitmap.createBitmap(pixels(width) + 2 * edge, pixels(height) + 2 * edge, android.graphics.Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(picture).apply { drawColor(0xFF35566B.toInt()); translate(edge.toFloat(), edge.toFloat()); host.draw(this) }
                val dir = java.io.File(app.getExternalFilesDir(null), "pictures").apply { mkdirs() }
                java.io.File(dir, "${this@read.javaClass.simpleName}-${width}x$height-$language${if (isHidden) "-hidden" else ""}-${System.nanoTime() % 1000}.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            val name = "${javaClass.simpleName} $width×$height $language"
            shown.forEach { view ->
                assertTrue("$name: no room for ${view.text}", view.height > 0 && view.width > 0)
                // Only a name somebody else gave can be too long.
                val isCut = view.layout.run { (0 until lineCount).any { getEllipsisCount(it) > 0 } }
                assertFalse("$name: ${view.text} is cut off", isCut && "A shop" !in view.text)
            }
            texts = shown.map { it.text.toString().filter { c -> c !in '\u2066'..'\u2069' } }
        }
        return texts
    }

    private fun View.texts(): List<TextView> = when {
        visibility != View.VISIBLE -> emptyList()
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> listOfNotNull((this as? TextView)?.takeIf { it.text.isNotEmpty() })
    }

    @Test
    fun saysWhatItIsFor() {
        assertEquals(listOf("You have", "17,000", "Left", "2,340", "Today", "230", "Groceries", "1,365", "Eating out", "690", "Transport", "605"), HomeWidget().read(home, 340, 180))
        assertEquals(listOf("Ask Daftar"), AskWidget().read(Unit, 340, 72))
        assertEquals(listOf("Free until 31 Jan", "14,600"), FreeWidget().read(free, 160, 80))
        assertEquals(listOf("110", "left", "150", "over", "2,340", "left"), LimitsWidget().read(limits, 160, 180))
        assertEquals(listOf("2,660"), SpendingWidget().read(month, 160, 180).drop(1))
        assertEquals(listOf("Corner Cafe", "Today", "145", "Sara", "Today", "+250", "A shop with a name that goes on and on", "Today", "38"), RecentWidget().read(recent, 340, 180))
    }

    @Test
    fun fitsTheSmallestSizesInBothLanguages() = listOf("en", "ar").forEach { language ->
        HomeWidget().read(home, 110, 110, language)
        AskWidget().read(Unit, 250, 50, language)
        FreeWidget().read(free, 110, 50, language)
        FreeWidget().read(free.copy(minor = -123_456_78), 110, 50, language)
        assertEquals(4, LimitsWidget().read(limits, 110, 110, language).size)
        SpendingWidget().read(month.copy(spentMinor = 1_234_567_89), 110, 110, language)
        assertEquals(6, RecentWidget().read(recent, 250, 110, language).size)
    }

    @Test
    fun tellsNothingWhileTheAppIsLocked() {
        val all = listOf(
            HomeWidget().read(home, 340, 180, isHidden = true), FreeWidget().read(free, 160, 80, isHidden = true), LimitsWidget().read(limits, 160, 180, isHidden = true),
            SpendingWidget().read(month, 160, 180, isHidden = true), RecentWidget().read(recent, 340, 180, isHidden = true),
        )
        // The day of the next salary is no amount.
        all.flatten().filter { it != "Free until 31 Jan" }.forEach { text -> assertFalse(text, text.any { it.isDigit() }) }
        assertEquals(listOf("Amounts are hidden. Opens Daftar"), all.last())
    }

    @Test
    fun saysWhatIsMissing() {
        assertEquals(listOf("Set a limit"), LimitsWidget().read(emptyList(), 160, 180))
        assertEquals(listOf("No transactions yet"), RecentWidget().read(emptyList(), 340, 180))
        assertEquals(listOf("0"), SpendingWidget().read(MonthFace(YearMonth.from(today), 0, emptyList()), 160, 180).drop(1))
    }

    @Test
    fun picturesInArabic() {
        HomeWidget().read(home, 340, 180, "ar"); AskWidget().read(Unit, 340, 72, "ar"); FreeWidget().read(free, 160, 80, "ar")
        LimitsWidget().read(limits, 160, 180, "ar"); SpendingWidget().read(month, 160, 180, "ar"); RecentWidget().read(recent, 340, 180, "ar")
    }
}
