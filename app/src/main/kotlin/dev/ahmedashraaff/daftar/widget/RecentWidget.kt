package dev.ahmedashraaff.daftar.widget

import android.os.Bundle
import android.widget.RemoteViews
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.isCounted
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.formatDay
import dev.ahmedashraaff.daftar.ui.image
import dev.ahmedashraaff.daftar.ui.isolate
import dev.ahmedashraaff.daftar.ui.localDate
import dev.ahmedashraaff.daftar.ui.shortTitle
import dev.ahmedashraaff.daftar.ui.sign
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** The last transactions, each a tap away from its page. */
class RecentWidget : DaftarWidget<List<TransactionRow>>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<List<TransactionRow>> = books.latest(ROWS.size)

    override fun views(look: Look, face: List<TransactionRow>, options: Bundle): RemoteViews = sized(options) { isTall ->
        look.views(R.layout.widget_recent, Screen.TRANSACTIONS).apply {
            // Where somebody was says as much as what it cost.
            val shown = if (look.isHidden) emptyList() else face.take(if (isTall) ROWS.size else ROWS.size - 1)
            shows(R.id.widget_note, shown.isEmpty())
            setTextViewText(R.id.widget_note, look.resources.getString(if (look.isHidden) R.string.widget_hidden else R.string.no_transactions))
            ROWS.forEachIndexed { index, row -> shows(row.row, index < shown.size) }
            shown.zip(ROWS).forEach { (one, row) ->
                val transaction = one.transaction
                val color = when {
                    !transaction.isCounted -> R.color.widget_pending
                    transaction.type == TransactionType.INCOME || transaction.type == TransactionType.REFUND -> R.color.widget_good
                    else -> R.color.widget_ink
                }
                setImageViewBitmap(row.icon, one.image.bitmap(look.app))
                // Without this, a name in the other language starts at the other end.
                setTextViewText(row.name, isolate(one.shortTitle(look.resources)))
                setTextViewText(row.day, formatDay(localDate(transaction.time), look.locale, look.resources))
                setTextViewText(row.amount, look.money(transaction.amountMinor, transaction.currency, one.sign))
                setTextColor(row.amount, look.app.getColor(color))
                setOnClickPendingIntent(row.row, look.open(Screen.edit(transaction.id)))
            }
        }
    }

    private class Row(val row: Int, val icon: Int, val name: Int, val day: Int, val amount: Int)

    private companion object {
        val ROWS = listOf(
            Row(R.id.widget_row_1, R.id.widget_icon_1, R.id.widget_name_1, R.id.widget_day_1, R.id.widget_amount_1),
            Row(R.id.widget_row_2, R.id.widget_icon_2, R.id.widget_name_2, R.id.widget_day_2, R.id.widget_amount_2),
            Row(R.id.widget_row_3, R.id.widget_icon_3, R.id.widget_name_3, R.id.widget_day_3, R.id.widget_amount_3),
        )
    }
}
