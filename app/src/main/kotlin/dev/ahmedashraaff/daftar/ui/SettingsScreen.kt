package dev.ahmedashraaff.daftar.ui

import android.app.KeyguardManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Theme
import dev.ahmedashraaff.daftar.notify.CheckIn
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber

private val THEMES = listOf(Theme.SYSTEM to R.string.like_phone, Theme.LIGHT to R.string.theme_light, Theme.DARK to R.string.theme_dark)

@Composable
fun SettingsScreen(open: (String) -> Unit, onTheme: (Theme) -> Unit, onArrange: () -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val settings = app.settings
    val context = LocalContext.current
    val activity = LocalActivity.current
    val access = rememberAccess()
    val askForSms = rememberSmsRequest()
    val askToNotify = rememberAlertRequest()
    var theme by remember { mutableStateOf(settings.theme) }
    var isCheckInOn by remember { mutableStateOf(settings.isCheckInOn) }
    var checkInAt by remember { mutableStateOf(settings.checkInAt) }
    var isLocked by remember { mutableStateOf(settings.isLocked) }
    var showsWidgetAmounts by remember { mutableStateOf(settings.showsWidgetAmounts) }
    var dialog by remember { mutableStateOf<Int?>(null) }
    val needsPin = !context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    Page(stringResource(R.string.settings), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Block {
                Line(stringResource(R.string.accounts), onClick = { open(Screen.ACCOUNTS) })
                Line(stringResource(R.string.categories), onClick = { open(Screen.CATEGORIES) })
                Line(stringResource(R.string.bills_and_installments), onClick = { open(Screen.BILLS) })
                Line(stringResource(R.string.exchange_rates), onClick = { open(Screen.RATES) })
            }
            Block {
                if (!access.sms) Line(stringResource(R.string.allow_sms), onClick = askForSms)
                if (!access.alerts) Line(stringResource(R.string.allow_alerts), onClick = askToNotify)
                if (!access.background) {
                    Line(stringResource(R.string.battery), onClick = { context.opening { context.startActivity(backgroundRequest(context)) } })
                }
                Line(stringResource(R.string.ignored_messages), onClick = { open(Screen.MESSAGES) })
                Line(stringResource(R.string.models), onClick = { open(Screen.MODELS) })
            }
            Block {
                Line(stringResource(R.string.home_cards), onClick = onArrange)
                Line(stringResource(R.string.evening_check_in), onClick = { dialog = R.string.evening_check_in }) {
                    Value(if (isCheckInOn) formatTime(checkInAt) else stringResource(R.string.off), isSoft = true)
                }
            }
            Block {
                Line(stringResource(R.string.backup), onClick = { open(Screen.BACKUP) }) {
                    if (settings.backedUpAt > 0) Value(formatDay(localDate(settings.backedUpAt), locale, context.resources), isSoft = true)
                }
                Line(stringResource(R.string.csv_import), onClick = { open(Screen.IMPORT) })
                Line(stringResource(R.string.csv_export), onClick = { open(Screen.EXPORT) })
            }
            Block {
                Line(stringResource(R.string.language), onClick = { dialog = R.string.language }) {
                    Value(languages().first { it.first == settings.language }.second, isSoft = true)
                }
                Line(stringResource(R.string.theme), onClick = { dialog = R.string.theme }) {
                    Value(stringResource(THEMES.first { it.first == theme }.second), isSoft = true)
                }
                Toggle(
                    stringResource(R.string.app_lock), isLocked,
                    if (needsPin) stringResource(R.string.lock_needs_pin) else null, isOn = !needsPin || isLocked,
                ) { wanted ->
                    (activity as? MainActivity)?.authenticate {
                        isLocked = wanted
                        activity.setLocked(wanted)
                    }
                }
                if (isLocked) {
                    Toggle(stringResource(R.string.show_widget_amounts), showsWidgetAmounts) {
                        showsWidgetAmounts = it
                        settings.showsWidgetAmounts = it
                    }
                }
            }
            Text(
                stringResource(R.string.version, isolate(BuildConfig.VERSION_NAME)) + " · " + stringResource(R.string.source_and_licence),
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = soft, textAlign = TextAlign.Center,
            )
        }
    }

    val close = { dialog = null }
    when (dialog) {
        R.string.language -> PickSheet(stringResource(R.string.language), languages(), languages().first { it.first == settings.language }, { it.second }, close) {
            if (it.first == settings.language) return@PickSheet
            settings.language = it.first
            app.notifications.createChannels()
            activity?.recreate()
        }
        R.string.theme -> PickSheet(stringResource(R.string.theme), THEMES, THEMES.first { it.first == theme }, { stringResource(it.second) }, close) {
            theme = it.first
            onTheme(it.first)
        }
        R.string.evening_check_in -> CheckInSheet(checkInAt, close) { minutes ->
            isCheckInOn = minutes != null
            settings.isCheckInOn = minutes != null
            if (minutes != null) {
                checkInAt = minutes
                settings.checkInAt = minutes
            }
            CheckIn.answered(settings)
            CheckIn.schedule(app)
        }
    }
}

/** Each language in its own words, so it can be found by someone who reads only that one. */
@Composable
fun languages() = listOf("" to stringResource(R.string.like_phone), "ar" to "العربية", "en" to "English")

/** When to ask about cash in the evening. Null is never. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInSheet(minutes: Int, onClose: () -> Unit, onPick: (Int?) -> Unit) = Sheet(onClose, stringResource(R.string.evening_check_in)) { close ->
    val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        TimePicker(
            state,
            colors = TimePickerDefaults.colors(
                clockDialColor = MaterialTheme.colorScheme.background, selectorColor = MarigoldAmber, clockDialSelectedContentColor = DeepInk,
                timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary, timeSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
                timeSelectorUnselectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetButton(stringResource(R.string.off), { close { onPick(null) } }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
        SheetButton(stringResource(R.string.save), { close { onPick(state.hour * 60 + state.minute) } }, MarigoldAmber, DeepInk)
    }
}
