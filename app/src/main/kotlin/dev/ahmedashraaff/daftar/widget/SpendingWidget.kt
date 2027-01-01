package dev.ahmedashraaff.daftar.widget

import android.os.Bundle
import android.widget.RemoteViews
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.formatMonth
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.ringArcs
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The ring on Home: the month, with its three biggest categories in their colours. */
class SpendingWidget : DaftarWidget<MonthFace>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<MonthFace> {
        val month = YearMonth.from(today)
        return combine(books.between(month.startMillis(), month.plusMonths(1).startMillis()), books.categories(), books.repayments()) { transactions, categories, links ->
            monthFace(month, totalsOf(transactions, sharesOf(links)), categories)
        }
    }

    override fun views(look: Look, face: MonthFace, options: Bundle): RemoteViews {
        // How big each part is says something about the amounts.
        val top = if (look.isHidden) emptyList() else face.top
        val rest = look.app.getColor(R.color.widget_track)
        val arcs = if (look.isHidden) emptyList() else ringArcs(face.spentMinor, top.map { it.second })
            .mapIndexed { index, arc -> (top.getOrNull(index)?.first?.color ?: rest) to arc }
        val ring = ringBitmap(look.app, RING_DP, LINE_DP, rest.takeIf { arcs.isEmpty() }, arcs)
        return sized(options) { isTall ->
            look.views(R.layout.widget_spending, Screen.SPENDING).apply {
                setImageViewBitmap(R.id.widget_ring, ring)
                setTextViewText(R.id.widget_month, formatMonth(face.month, look.locale))
                setTextViewText(R.id.widget_spent, look.money(face.spentMinor))
                shows(R.id.widget_rows, isTall && top.isNotEmpty())
                ICONS.forEachIndexed { index, icon ->
                    shows(icon, index < top.size)
                    val (category) = top.getOrNull(index) ?: return@forEachIndexed
                    setImageViewBitmap(icon, category.bitmap(look.app))
                    setInt(icon, "setColorFilter", category.color)
                    setContentDescription(icon, category.name(look.resources))
                }
                tellHidden(look)
            }
        }
    }

    private companion object {
        const val RING_DP = 120
        const val LINE_DP = 12
        val ICONS = listOf(R.id.widget_icon_1, R.id.widget_icon_2, R.id.widget_icon_3)
    }
}
