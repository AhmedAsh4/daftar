package dev.ahmedashraaff.daftar

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class Theme { SYSTEM, LIGHT, DARK }

/** The user's choices, and the few things the app remembers between runs. Nothing here is about money. */
class Settings(context: Context) {

    val preferences: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** "ar", "en", or empty to follow the phone. */
    var language: String
        get() = preferences.getString("language", "").orEmpty()
        set(value) = preferences.edit { putString("language", value) }

    var theme: Theme
        get() = Theme.entries.firstOrNull { it.name == preferences.getString("theme", null) } ?: Theme.SYSTEM
        set(value) = preferences.edit { putString("theme", value.name) }

    var isOnboarded by flag("onboarded", false)
    var isLocked by flag("lock", false)

    /** Whether the home screen widget still shows amounts while the app is locked. */
    var showsWidgetAmounts by flag("widgetAmounts", false)

    var isCheckInOn by flag("checkIn", true)

    /** Minutes after midnight. */
    var checkInAt by number("checkInAt", 21 * 60)

    /** Day of the last check-in, as an epoch day. */
    var lastCheckIn by number("lastCheckIn", 0)
    var isCheckInAnswered by flag("checkInAnswered", true)

    /** Check-ins ignored in a row. */
    var ignoredCheckIns by number("ignoredCheckIns", 0)

    /** Tiles on Home, in order, with their sizes. Null until the user changes them. */
    var homeTiles: String?
        get() = preferences.getString("tiles", null)
        set(value) = preferences.edit { putString("tiles", value) }

    /** Kinds of access the app has had, so losing one can be told from never having it. */
    var knownAccess by names("knownAccess")

    /** Whether SMS was ever readable. Never having allowed it is a choice, and no reason for a warning. */
    var hasReadSms by flag("hasReadSms", false)

    /** Whether the user, and not Android by itself, ever said no to SMS access. */
    var hasRefusedSms by flag("hasRefusedSms", false)

    var lastVersion by number("lastVersion", 0)

    /** Day the jobs that run by themselves were last seen to, as an epoch day. */
    var plannedOn by number("plannedOn", 0)

    /** Which transactions came from which file, so an import can be taken back. Written at once, because the app may be about to die. */
    var imports: Set<String>
        get() = preferences.getStringSet("imports", null).orEmpty()
        set(value) = preferences.edit(commit = true) { putStringSet("imports", value) }

    /** The folder that gets a backup every week, or null while that is off. */
    var backupFolder: String?
        get() = preferences.getString("backupFolder", null)
        set(value) = preferences.edit { putString("backupFolder", value) }

    /** The backups in it that Daftar made by itself, oldest first. */
    var backups: List<String>
        get() = preferences.getString("backups", null)?.lines().orEmpty()
        set(value) = preferences.edit { putString("backups", value.joinToString("\n").ifEmpty { null }) }

    /** The backup being written. Saved at once, because it is for when the app is stopped in the middle. */
    var unfinishedBackup: String?
        get() = preferences.getString("unfinishedBackup", null)
        set(value) = preferences.edit(commit = true) { putString("unfinishedBackup", value) }

    /** When the last backup was made, by hand or not. 0 when there was none. */
    var backedUpAt: Long
        get() = preferences.getLong("backedUpAt", 0)
        set(value) = preferences.edit { putLong("backedUpAt", value) }

    /** Something now, and again whenever one of [keys] was written. */
    fun changes(keys: Set<String>): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key in keys) trySend(Unit) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun flag(key: String, default: Boolean) =
        property({ getBoolean(key, default) }) { putBoolean(key, it) }

    private fun number(key: String, default: Int) =
        property({ getInt(key, default) }) { putInt(key, it) }

    private fun names(key: String) =
        property({ getStringSet(key, null).orEmpty().toSet() }) { putStringSet(key, it) }

    private fun <T> property(read: SharedPreferences.() -> T, write: SharedPreferences.Editor.(T) -> Unit) =
        object : ReadWriteProperty<Settings, T> {
            override fun getValue(thisRef: Settings, property: KProperty<*>): T = preferences.read()
            override fun setValue(thisRef: Settings, property: KProperty<*>, value: T) = preferences.edit { write(value) }
        }
}

/** This context in the language chosen inside the app. */
fun Context.inChosenLanguage(): Context {
    val language = Settings(this).language.ifEmpty { return this }
    val configuration = Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
    return createConfigurationContext(configuration)
}
