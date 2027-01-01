package dev.ahmedashraaff.daftar.widget

import android.os.Bundle
import android.widget.RemoteViews
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.ui.Screen
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The bar at the foot of Home: a way to ask, to speak and to add. It knows nothing about money. */
class AskWidget : DaftarWidget<Unit>() {

    override fun faces(books: BooksDao, today: LocalDate): Flow<Unit> = flowOf(Unit)

    override fun views(look: Look, face: Unit, options: Bundle): RemoteViews = look.views(R.layout.widget_ask, Screen.ASK).apply {
        setTextViewText(R.id.widget_ask, look.resources.getString(R.string.ask_daftar))
        setContentDescription(R.id.widget_speak, look.resources.getString(R.string.speak))
        setContentDescription(R.id.widget_add, look.resources.getString(R.string.add))
        setOnClickPendingIntent(R.id.widget_speak, look.add("speak") { putExtra(QuickAddActivity.SPEAK, true) })
        setOnClickPendingIntent(R.id.widget_add, look.add("add"))
    }
}
