package dev.ahmedashraaff.daftar.widget

import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.ui.Arc
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.image
import dev.ahmedashraaff.daftar.ui.name
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The limits that are closest to their end, each as a ring that fills up. */
class LimitsWidget : DaftarWidget<List<Limit>>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<List<Limit>> {
        val month = YearMonth.from(today)
        return combine(
            books.between(month.startMillis(), month.plusMonths(1).startMillis()), books.categories(), books.budgets(), books.repayments(),
        ) { transactions, categories, budgets, links -> limitsOf(totalsOf(transactions, sharesOf(links)), categories, budgets) }
    }

    override fun views(look: Look, face: List<Limit>, options: Bundle): RemoteViews = sized(options) { isTall ->
        look.views(R.layout.widget_limits, Screen.BUDGETS).apply {
            shows(R.id.widget_note, face.isEmpty())
            setTextViewText(R.id.widget_note, look.resources.getString(R.string.set_limit))
            val shown = face.take(if (isTall) ROWS.size else ROWS.size - 1)
            ROWS.forEachIndexed { index, row -> shows(row.row, index < shown.size) }
            shown.zip(ROWS).forEach { (limit, row) -> fill(look, limit, row) }
            tellHidden(look)
        }
    }

    private fun RemoteViews.fill(look: Look, limit: Limit, row: Row) {
        val isHidden = look.isHidden
        val isOver = limit.isOver && !isHidden
        val color = look.app.getColor(if (isOver) R.color.widget_bad else if (limit.isNear) R.color.marigold_amber else R.color.widget_ink)
        val sweep = limit.share.coerceIn(0.0, 1.0).toFloat() * 360f
        val arcs = if (isHidden || sweep <= 0f) emptyList() else listOf(color to Arc(0f, sweep))
        setImageViewBitmap(row.ring, ringBitmap(look.app, RING_DP, LINE_DP, look.app.getColor(R.color.widget_track), arcs, isRound = true))
        setImageViewBitmap(row.icon, (limit.category?.image ?: Icons.Filled.CalendarMonth).bitmap(look.app))
        val name = limit.category?.name(look.resources) ?: look.resources.getString(R.string.month_limit)
        val amount = look.money(abs(limit.leftMinor))
        val word = look.resources.getString(if (isOver) R.string.over else R.string.left)
        setTextViewText(row.amount, amount)
        setTextViewText(row.word, word)
        setTextColor(row.amount, look.app.getColor(if (isOver) R.color.widget_bad else R.color.widget_ink))
        setContentDescription(row.row, if (isHidden) name else look.resources.getString(R.string.amount_and_name, name, "$amount $word"))
    }

    private class Row(val row: Int, val ring: Int, val icon: Int, val amount: Int, val word: Int)

    private companion object {
        const val RING_DP = 42
        const val LINE_DP = 5

        val ROWS = listOf(
            Row(R.id.widget_row_1, R.id.widget_ring_1, R.id.widget_icon_1, R.id.widget_amount_1, R.id.widget_name_1),
            Row(R.id.widget_row_2, R.id.widget_ring_2, R.id.widget_icon_2, R.id.widget_amount_2, R.id.widget_name_2),
            Row(R.id.widget_row_3, R.id.widget_ring_3, R.id.widget_icon_3, R.id.widget_amount_3, R.id.widget_name_3),
        )
    }
}
