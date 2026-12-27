package dev.ahmedashraaff.daftar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Theme
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.formatMoney
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.onDark
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import kotlin.math.abs

/** The widget on the phone's home screen: what is left this month, and the categories most is spent on with a way to add to each. */
class HomeWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = redraw(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = redraw(context)

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(MIDNIGHT)
    }

    /** Draws before the process may be stopped again, which [follow] alone could not promise. */
    private fun redraw(context: Context) {
        val app = context.applicationContext as DaftarApp
        val pending = goAsync()
        app.scope.launch {
            try { draw(app) } finally { pending.finish() }
            drawn.update { it + 1 }
        }
        planMidnight(app)
    }

    companion object {
        private const val MIDNIGHT = "widget-midnight"

        /** Goes up when a widget was added or a new day began, for [follow] to start over. */
        private val drawn = MutableStateFlow(0)

        /** Below these sizes only the month and one button fit. */
        private const val WIDE_DP = 250
        private const val TALL_DP = 148

        private val ROOTS = mapOf(Theme.SYSTEM to R.layout.widget, Theme.LIGHT to R.layout.widget_light, Theme.DARK to R.layout.widget_dark)

        private class Row(val row: Int, val icon: Int, val name: Int, val amount: Int)

        private val ROWS = listOf(
            Row(R.id.widget_row_1, R.id.widget_icon_1, R.id.widget_name_1, R.id.widget_amount_1),
            Row(R.id.widget_row_2, R.id.widget_icon_2, R.id.widget_name_2, R.id.widget_amount_2),
            Row(R.id.widget_row_3, R.id.widget_icon_3, R.id.widget_name_3, R.id.widget_amount_3),
        )

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, HomeWidget::class.java)) ?: IntArray(0)

        /**
         * Keeps the widget the same as the app for as long as Daftar runs, whatever changed: a new message,
         * something entered by hand, a limit, or a setting. Reads nothing while no widget is placed.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        suspend fun follow(app: DaftarApp) = combine(drawn, app.settings.changes(LOOKS)) { _, _ -> }
            .flatMapLatest { if (ids(app).isEmpty()) emptyFlow() else faces(app, LocalDate.now()) }
            .conflate()
            .collectLatest { show(app, it) }

        /** Null when the database cannot be opened. */
        private fun faces(app: DaftarApp, today: LocalDate): Flow<WidgetFace?> = flow<WidgetFace?> {
            val books = app.database.books()
            val month = YearMonth.from(today)
            emitAll(combine(
                books.rows(month.minusMonths(1).startMillis(), month.plusMonths(1).startMillis()), books.categories(), books.budgets(), books.repayments(),
            ) { rows, categories, budgets, links -> widgetFace(rows.map { it.transaction }, categories, budgets, sharesOf(links), today) })
        }.catch { e ->
            Log.e("Daftar", "Could not read for the widget: ${e.javaClass.simpleName}")
            emit(null)
        }

        /** Draws it once, now. */
        private suspend fun draw(app: DaftarApp) = show(app, faces(app, LocalDate.now()).first())

        private fun show(app: DaftarApp, face: WidgetFace?) {
            val manager = AppWidgetManager.getInstance(app)
            ids(app).forEach { id ->
                try {
                    manager.updateAppWidget(id, views(app, face, manager.getAppWidgetOptions(id)))
                } catch (e: RuntimeException) {
                    // A launcher that takes no update must not take the app down.
                    Log.e("Daftar", "Could not draw the widget: ${e.javaClass.simpleName}")
                }
            }
        }

        private fun views(app: DaftarApp, face: WidgetFace?, options: Bundle): RemoteViews {
            if (face == null) return RemoteViews(app.packageName, R.layout.widget_empty).apply { setOnClickPendingIntent(android.R.id.background, openApp(app)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                return RemoteViews(mapOf(SizeF(110f, 110f) to views(app, face, isWide = false), SizeF(WIDE_DP.toFloat(), TALL_DP.toFloat()) to views(app, face, isWide = true)))
            }
            // Upright, a widget is as narrow and as tall as it gets.
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WIDE_DP)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, TALL_DP)
            return views(app, face, isWide = width >= WIDE_DP && height >= TALL_DP)
        }

        private fun views(app: DaftarApp, face: WidgetFace, isWide: Boolean): RemoteViews {
            val settings = app.settings
            val context = app.inChosenLanguage()
            val resources = context.resources
            // Anyone holding the phone can see the home screen, so an app that is locked keeps its amounts to itself.
            val isHidden = settings.isLocked && !settings.showsWidgetAmounts
            val isOver = face.isOver && !isHidden
            val head = resources.getString(
                when {
                    face.limitMinor <= 0 -> R.string.widget_spent
                    isOver -> R.string.widget_over
                    else -> R.string.widget_left
                },
            )
            val big = if (isHidden) DOTS else formatMoney(if (face.limitMinor > 0) abs(face.leftMinor) else face.spentMinor)
            val today = if (isHidden) DOTS else formatMoney(face.todayMinor)

            return RemoteViews(app.packageName, ROOTS.getValue(settings.theme)).apply {
                // The app's language need not be the phone's.
                setInt(android.R.id.background, "setLayoutDirection", resources.configuration.layoutDirection)
                setOnClickPendingIntent(android.R.id.background, openApp(app))
                setContentDescription(
                    R.id.widget_month,
                    if (isHidden) resources.getString(R.string.widget_hidden)
                    else resources.getString(R.string.widget_month, head, big, resources.getString(R.string.today), today),
                )
                setTextViewText(R.id.widget_head, head)
                setTextViewText(R.id.widget_head_over, head)
                setTextViewText(R.id.widget_big, big)
                setTextViewText(R.id.widget_big_over, big)
                setTextViewText(R.id.widget_today_name, resources.getString(R.string.today))
                setTextViewText(R.id.widget_today, today)
                shows(R.id.widget_head, !isOver)
                shows(R.id.widget_big, !isOver)
                shows(R.id.widget_head_over, isOver)
                shows(R.id.widget_big_over, isOver)

                val share = if (face.limitMinor > 0) (face.spentMinor.toDouble() / face.limitMinor).coerceIn(0.0, 1.0) else 0.0
                val hasBar = face.limitMinor > 0 && !isHidden
                val isNear = share >= NEAR
                shows(R.id.widget_bar, hasBar && !isOver && !isNear)
                shows(R.id.widget_bar_near, hasBar && !isOver && isNear)
                shows(R.id.widget_bar_over, isOver)
                listOf(R.id.widget_bar, R.id.widget_bar_near, R.id.widget_bar_over).forEach { setProgressBar(it, BAR_STEPS, (share * BAR_STEPS).toInt(), false) }

                shows(R.id.widget_rows, isWide)
                shows(R.id.widget_add, !isWide)
                if (!isWide) {
                    setOnClickPendingIntent(R.id.widget_add, add(app, face, 0))
                    setContentDescription(R.id.widget_add, resources.getString(R.string.add))
                    return@apply
                }
                ROWS.forEachIndexed { index, row ->
                    val (category, amount) = face.top.getOrNull(index) ?: return@forEachIndexed setViewVisibility(row.row, View.INVISIBLE)
                    val name = category.name(resources)
                    val addTo = resources.getString(R.string.widget_add_to, name)
                    setTextViewText(row.name, name)
                    setTextViewText(row.amount, formatMoney(amount))
                    shows(row.amount, !isHidden)
                    setImageViewBitmap(row.icon, category.bitmap(app))
                    tint(row.icon, category.color, settings.theme, app)
                    setOnClickPendingIntent(row.row, add(app, face, category.id))
                    setContentDescription(row.row, if (isHidden) addTo else resources.getString(R.string.amount_and_name, addTo, formatMoney(amount)))
                }
            }
        }

        private fun RemoteViews.shows(id: Int, isShown: Boolean) = setViewVisibility(id, if (isShown) View.VISIBLE else View.GONE)

        /** The rest of the colours are in the layouts' themes, but a category can have any colour. */
        private fun RemoteViews.tint(id: Int, color: Int, theme: Theme, app: DaftarApp) {
            val light = if (theme == Theme.DARK) onDark(color).toArgb() else color
            val dark = if (theme == Theme.LIGHT) color else onDark(color).toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return setColorInt(id, "setColorFilter", light, dark)
            val isNight = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            setInt(id, "setColorFilter", if (isNight) dark else light)
        }

        private fun openApp(app: DaftarApp): PendingIntent = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java).setData("daftar:widget".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun add(app: DaftarApp, face: WidgetFace, categoryId: Long): PendingIntent = PendingIntent.getActivity(
            app, 0,
            // The address keeps one row's button apart from another's.
            Intent(app, QuickAddActivity::class.java).setData("daftar:add/$categoryId".toUri())
                .putExtra(QuickAddActivity.CATEGORY, categoryId)
                .putExtra(QuickAddActivity.CATEGORIES, face.top.map { (category) -> category.id }.toLongArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** "Today" starts over at midnight. The delay is not exact, and at that hour need not be. */
        private fun planMidnight(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val now = ZonedDateTime.now()
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val request = OneTimeWorkRequestBuilder<Midnight>().setInitialDelay(Duration.between(now, midnight).plusMinutes(1)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(MIDNIGHT, policy, request)
        }

        private const val DOTS = "••••"
        private const val NEAR = 0.8
        private const val BAR_STEPS = 1000

        /** The settings that change how the widget looks. */
        private val LOOKS = setOf("language", "theme", "lock", "widgetAmounts")
    }

    class Midnight(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            val app = applicationContext as DaftarApp
            if (ids(app).isEmpty()) return Result.success()
            draw(app)
            drawn.update { it + 1 }
            // Replacing would cancel this very worker.
            planMidnight(app, ExistingWorkPolicy.APPEND_OR_REPLACE)
            return Result.success()
        }
    }
}
