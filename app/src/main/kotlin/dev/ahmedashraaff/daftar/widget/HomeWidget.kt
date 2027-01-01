package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.ui.formatMoney
import dev.ahmedashraaff.daftar.ui.name
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** The money there is, the month so far, and the categories most is spent on with a way to add to each. */
class HomeWidget : DaftarWidget<WidgetFace>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<WidgetFace> {
        val month = YearMonth.from(today)
        val faces = combine(
            books.between(month.minusMonths(1).startMillis(), month.plusMonths(1).startMillis()), books.categories(), books.budgets(), books.repayments(),
        ) { transactions, categories, budgets, links -> widgetFace(transactions, categories, budgets, sharesOf(links), today) }
        return combine(faces, books.accounts(), books.rates()) { face, accounts, rates ->
            face.copy(haveMinor = moneyOf(accounts, rates.associate { it.currency to it.egpRateMicros }))
        }
    }

    /** When small, only the money, the month and one button fit. */
    override fun views(look: Look, face: WidgetFace, options: Bundle): RemoteViews = sized(options, WIDE_DP) { isWide -> views(look, face, isWide) }

    private fun views(look: Look, face: WidgetFace, isWide: Boolean): RemoteViews {
        val resources = look.resources
        val isHidden = look.isHidden
        val isOver = face.isOver && !isHidden
        val (head, shortHead) = when {
            face.limitMinor <= 0 -> R.string.widget_spent to R.string.widget_short_spent
            isOver -> R.string.widget_over to R.string.widget_short_over
            else -> R.string.widget_left to R.string.widget_short_left
        }
        val have = look.money(face.haveMinor)
        val left = look.money(if (face.limitMinor > 0) abs(face.leftMinor) else face.spentMinor)
        val today = look.money(face.todayMinor)

        return look.views(R.layout.widget).apply {
            setContentDescription(
                R.id.widget_month,
                if (isHidden) resources.getString(R.string.widget_hidden)
                else resources.getString(
                    R.string.widget_month, resources.getString(R.string.widget_have), have, resources.getString(head), left, resources.getString(R.string.today), today,
                ),
            )
            setTextViewText(R.id.widget_have_name, resources.getString(R.string.widget_have))
            setTextViewText(R.id.widget_have, have)
            setTextViewText(R.id.widget_left_name, resources.getString(shortHead))
            setTextViewText(R.id.widget_left, left)
            setTextColor(R.id.widget_left_name, look.app.getColor(if (isOver) R.color.widget_bad else R.color.widget_soft))
            setTextColor(R.id.widget_left, look.app.getColor(if (isOver) R.color.widget_bad else R.color.widget_ink))
            setTextViewText(R.id.widget_today_name, resources.getString(R.string.today))
            setTextViewText(R.id.widget_today, today)

            val share = if (face.limitMinor > 0) (face.spentMinor.toDouble() / face.limitMinor).coerceIn(0.0, 1.0) else 0.0
            val hasBar = face.limitMinor > 0 && !isHidden
            val isNear = share >= NEAR
            shows(R.id.widget_bar, hasBar && !isOver && !isNear)
            shows(R.id.widget_bar_near, hasBar && !isOver && isNear)
            shows(R.id.widget_bar_over, isOver)
            listOf(R.id.widget_bar, R.id.widget_bar_near, R.id.widget_bar_over).forEach { setProgressBar(it, BAR_STEPS, (share * BAR_STEPS).toInt(), false) }

            shows(R.id.widget_rows, isWide)
            shows(R.id.widget_day, isWide)
            shows(R.id.widget_add, !isWide)
            if (!isWide) {
                setOnClickPendingIntent(R.id.widget_add, add(look, face, 0))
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
                setImageViewBitmap(row.icon, category.bitmap(look.app))
                setOnClickPendingIntent(row.row, add(look, face, category.id))
                setContentDescription(row.row, if (isHidden) addTo else resources.getString(R.string.amount_and_name, addTo, formatMoney(amount)))
            }
        }
    }

    private fun add(look: Look, face: WidgetFace, categoryId: Long) = look.add("add/$categoryId") {
        putExtra(QuickAddActivity.CATEGORY, categoryId)
        putExtra(QuickAddActivity.CATEGORIES, face.top.map { (category) -> category.id }.toLongArray())
    }

    /** Draws every widget again. It is named here because jobs that were planned before there were others look for it by this name. */
    class Midnight(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            DaftarWidget.beginDay(applicationContext as DaftarApp)
            return Result.success()
        }
    }

    companion object {
        private const val WIDE_DP = 250
        private const val BAR_STEPS = 1000

        private class Row(val row: Int, val icon: Int, val name: Int, val amount: Int)

        private val ROWS = listOf(
            Row(R.id.widget_row_1, R.id.widget_icon_1, R.id.widget_name_1, R.id.widget_amount_1),
            Row(R.id.widget_row_2, R.id.widget_icon_2, R.id.widget_name_2, R.id.widget_amount_2),
            Row(R.id.widget_row_3, R.id.widget_icon_3, R.id.widget_name_3, R.id.widget_amount_3),
        )

        /** The categories it offers to add to. Throws when the database cannot be opened. */
        suspend fun topCategories(app: DaftarApp): List<Long> =
            HomeWidget().faces(app.database.books(), LocalDate.now()).first().top.map { (category) -> category.id }
    }
}
