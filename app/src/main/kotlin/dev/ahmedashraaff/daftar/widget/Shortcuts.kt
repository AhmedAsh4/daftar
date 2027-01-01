package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.Screen

/** Offers the quickest ways in when Daftar's icon is held, in the language of [context]. The first is the nearest to the finger. */
fun offerShortcuts(context: Context) {
    fun add(speaks: Boolean) = Intent(context, QuickAddActivity::class.java).setAction(Intent.ACTION_INSERT).putExtra(QuickAddActivity.SPEAK, speaks)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    val ask = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra(MainActivity.ROUTE, Screen.ASK)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val shortcuts = listOf(
        Shortcut("add", R.string.add_transaction, R.drawable.shortcut_add, add(speaks = false)),
        Shortcut("speak", R.string.speak, R.drawable.shortcut_speak, add(speaks = true)),
        Shortcut("ask", R.string.ask_daftar, R.drawable.shortcut_ask, ask),
    ).mapIndexed { rank, it ->
        ShortcutInfo.Builder(context, it.id).setShortLabel(context.getString(it.name)).setIntent(it.intent)
            .setIcon(Icon.createWithResource(context, it.icon)).setRank(rank).build()
    }
    try {
        context.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = shortcuts
    } catch (_: IllegalStateException) {
        // The phone is still locked after a restart. The next opening offers them.
    }
}

private class Shortcut(val id: String, val name: Int, val icon: Int, val intent: Intent)
