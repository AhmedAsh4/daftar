package dev.ahmedashraaff.daftar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Settings
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.formatMoney
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Every kind of widget there is. */
val WIDGETS: List<DaftarWidget<*>> = listOf(HomeWidget(), AskWidget(), FreeWidget(), LimitsWidget(), SpendingWidget(), RecentWidget())

/**
 * One kind of widget on the phone's home screen. [T] is what it says, before it is put into words. Android makes another
 * of these for every broadcast, so it remembers nothing.
 */
abstract class DaftarWidget<T : Any> : AppWidgetProvider() {

    /** What to show on [today], and again whenever that changes. */
    abstract fun faces(books: BooksDao, today: LocalDate): Flow<T>

    /** [options] has the size, for Android before 12. */
    abstract fun views(look: Look, face: T, options: Bundle): RemoteViews

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = redraw(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = redraw(context)

    override fun onDisabled(context: Context) {
        if (WIDGETS.none { it.isPlaced(context) }) WorkManager.getInstance(context).cancelUniqueWork(MIDNIGHT)
    }

    /** Draws before the process may be stopped again, which [follow] alone could not promise. */
    private fun redraw(context: Context) {
        val app = context.applicationContext as DaftarApp
        val pending = goAsync()
        app.scope.launch {
            try { draw(app) } finally { pending.finish() }
            startOver(listOf(this@DaftarWidget))
        }
        planMidnight(app)
    }

    private fun ids(context: Context): IntArray =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, javaClass)) ?: IntArray(0)

    private fun isPlaced(context: Context) = ids(context).isNotEmpty()

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(app: DaftarApp) = combine(drawn.map { it[javaClass] }.distinctUntilChanged(), app.settings.changes(LOOKS)) { _, _ -> }
        .flatMapLatest { if (isPlaced(app)) read(app).distinctUntilChanged() else emptyFlow() }
        .conflate()
        .collectLatest { show(app, it) }

    /** Null when the database cannot be opened. */
    private fun read(app: DaftarApp): Flow<T?> = flow<T?> { emitAll(faces(app.database.books(), LocalDate.now())) }.catch { e ->
        Log.e("Daftar", "Could not read for the widget: ${e.javaClass.simpleName}")
        emit(null)
    }

    /** Draws it once, now. */
    private suspend fun draw(app: DaftarApp) = show(app, read(app).first())

    private fun show(app: DaftarApp, face: T?) {
        val manager = AppWidgetManager.getInstance(app)
        val look = Look(app)
        ids(app).forEach { id ->
            try {
                manager.updateAppWidget(id, if (face == null) look.views(R.layout.widget_empty) else views(look, face, manager.getAppWidgetOptions(id)))
            } catch (e: RuntimeException) {
                // A launcher that takes no update must not take the app down.
                Log.e("Daftar", "Could not draw the widget: ${e.javaClass.simpleName}")
            }
        }
    }

    /** What [draw] makes for a widget of at least [width] dp where three rows fit, and for a smaller one. */
    protected fun sized(options: Bundle, width: Int = SMALL_DP, draw: (isBig: Boolean) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(mapOf(SizeF(SMALL_DP.toFloat(), SMALL_DP.toFloat()) to draw(false), SizeF(width.toFloat(), TALL_DP.toFloat()) to draw(true)))
        }
        // Upright, a widget is as narrow and as tall as it gets.
        return draw(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width) >= width &&
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, TALL_DP) >= TALL_DP,
        )
    }

    companion object {
        private const val MIDNIGHT = "widget-midnight"
        private const val SMALL_DP = 110

        /** The height from which three rows fit. */
        private const val TALL_DP = 148

        /** Goes up when a widget was added or a new day began, for [follow] to start over. */
        private val drawn = MutableStateFlow(emptyMap<Class<*>, Int>())

        private fun startOver(widgets: List<DaftarWidget<*>>) =
            drawn.update { old -> old + widgets.associate { it.javaClass to (old[it.javaClass] ?: 0) + 1 } }

        /**
         * Keeps the widgets the same as the app for as long as Daftar runs, whatever changed: a new message,
         * something entered by hand, a limit, or a setting. Reads nothing for a widget that is not placed.
         */
        suspend fun followAll(app: DaftarApp) = coroutineScope { WIDGETS.forEach { launch { it.follow(app) } } }

        /** "Today" starts over at midnight. */
        internal suspend fun beginDay(app: DaftarApp) {
            val placed = WIDGETS.filter { it.isPlaced(app) }.ifEmpty { return }
            placed.forEach { it.draw(app) }
            startOver(placed)
            // Replacing would cancel the very worker this runs in.
            planMidnight(app, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }

        /** The delay is not exact, and at that hour need not be. */
        private fun planMidnight(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val now = ZonedDateTime.now()
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val request = OneTimeWorkRequestBuilder<HomeWidget.Midnight>().setInitialDelay(Duration.between(now, midnight).plusMinutes(1)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(MIDNIGHT, policy, request)
        }

        /** The settings that change how widgets look. */
        private val LOOKS = setOf("language", "lock", "widgetAmounts")
    }
}

/** How widgets write things and what they open. */
class Look(
    val app: Context,
    /** In the app's language, which need not be the phone's. */
    val resources: Resources = app.inChosenLanguage().resources,
    /** Anyone holding the phone can see the home screen, so an app that is locked keeps its amounts to itself. */
    val isHidden: Boolean = Settings(app).run { isLocked && !showsWidgetAmounts },
) {
    val locale: Locale = resources.configuration.locales[0]

    fun money(amountMinor: Long, currency: String = "EGP", sign: String = ""): String = if (isHidden) DOTS else formatMoney(amountMinor, currency, sign)

    /** [layout], opening the screen at [route], or the app as it was left. */
    fun views(layout: Int, route: String? = null) = RemoteViews(app.packageName, layout).apply {
        setInt(android.R.id.background, "setLayoutDirection", resources.configuration.layoutDirection)
        setOnClickPendingIntent(android.R.id.background, open(route))
    }

    fun open(route: String? = null): PendingIntent = PendingIntent.getActivity(
        app, 0,
        // The address keeps one screen apart from another, which an extra alone does not.
        Intent(app, MainActivity::class.java).setData((if (route == null) "daftar:widget" else "daftar:widget/$route").toUri())
            .putExtra(MainActivity.ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The sheet that adds a payment. [address] keeps one button's apart from another's. */
    fun add(address: String, fill: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getActivity(
        app, 0,
        Intent(app, QuickAddActivity::class.java).setData("daftar:$address".toUri()).apply(fill)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val DOTS = "••••"
    }
}

/** Says why there are dots, to who cannot see them. */
internal fun RemoteViews.tellHidden(look: Look) {
    if (look.isHidden) setContentDescription(android.R.id.background, look.resources.getString(R.string.widget_hidden))
}

internal fun RemoteViews.shows(id: Int, isShown: Boolean) = setViewVisibility(id, if (isShown) View.VISIBLE else View.GONE)
