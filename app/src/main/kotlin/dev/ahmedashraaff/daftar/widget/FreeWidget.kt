package dev.ahmedashraaff.daftar.widget

import android.os.Bundle
import android.widget.RemoteViews
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.Free
import dev.ahmedashraaff.daftar.data.freeOf
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.formatShortDay
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** One number: what can be spent before the next salary, after the bills that are due until then. */
class FreeWidget : DaftarWidget<Free>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<Free> =
        combine(books.accounts(), books.rates(), books.moneyIn(), books.plans()) { accounts, rates, received, plans ->
            val prices = rates.associate { it.currency to it.egpRateMicros }
            freeOf(moneyOf(accounts, prices), received, plans, prices, today)
        }

    override fun views(look: Look, face: Free, options: Bundle): RemoteViews = look.views(R.layout.widget_free, Screen.BILLS).apply {
        setTextViewText(R.id.widget_free_name, look.resources.getString(R.string.free_until, formatShortDay(face.until, look.locale)))
        setTextViewText(R.id.widget_free, look.money(face.minor))
        setTextColor(R.id.widget_free, look.app.getColor(if (face.minor < 0 && !look.isHidden) R.color.widget_bad else R.color.widget_ink))
        tellHidden(look)
    }
}
