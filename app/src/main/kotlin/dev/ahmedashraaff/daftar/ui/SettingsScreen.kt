package dev.ahmedashraaff.daftar.ui

import android.app.KeyguardManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Money
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Theme
import dev.ahmedashraaff.daftar.notify.CheckIn

private val THEMES = listOf(Theme.SYSTEM to R.string.like_phone, Theme.LIGHT to R.string.theme_light, Theme.DARK to R.string.theme_dark)

@Composable
fun SettingsScreen(open: (String) -> Unit, onTheme: (Theme) -> Unit) {
    val app = LocalApp.current
    val settings = app.settings
    val context = LocalContext.current
    val activity = LocalActivity.current
    val access = rememberAccess()
    val askForSms = rememberSmsRequest()
    var theme by remember { mutableStateOf(settings.theme) }
    var isCheckInOn by remember { mutableStateOf(settings.isCheckInOn) }
    var checkInAt by remember { mutableStateOf(settings.checkInAt) }
    var isLocked by remember { mutableStateOf(settings.isLocked) }
    var blocksScreenshots by remember { mutableStateOf(settings.blocksScreenshots) }
    var dialog by remember { mutableStateOf<Int?>(null) }
    val needsPin = !context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    when (dialog) {
        R.string.language -> Choice(R.string.language, languages(), settings.language, { dialog = null }) {
            settings.language = it
            app.notifications.createChannels()
            activity?.recreate()
        }
        R.string.theme -> Choice(R.string.theme, THEMES.map { it.first to stringResource(it.second) }, theme, { dialog = null }) {
            theme = it
            onTheme(it)
        }
        R.string.check_in_time -> TimeDialog(checkInAt, { dialog = null }) {
            checkInAt = it
            settings.checkInAt = it
            CheckIn.schedule(app)
        }
    }

    Page(stringResource(R.string.settings)) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Line(stringResource(R.string.accounts), icon = Icons.Filled.AccountBalanceWallet, onClick = { open(Screen.ACCOUNTS) })
                Line(stringResource(R.string.categories), icon = Icons.Filled.Category, onClick = { open(Screen.CATEGORIES) })
                Line(stringResource(R.string.exchange_rates), icon = Icons.Filled.CurrencyExchange, onClick = { open(Screen.RATES) })
                Line(stringResource(R.string.installments), icon = Icons.Filled.CalendarMonth, onClick = { open(Screen.INSTALLMENTS) })
                HorizontalDivider()
                Line(stringResource(R.string.supported_banks), icon = Icons.Filled.AccountBalance, onClick = { open(Screen.BANKS) })
                if (!access.sms) Line(stringResource(R.string.allow_sms), icon = Icons.Filled.Sms, onClick = askForSms)
                Line(stringResource(R.string.notification_apps), icon = Icons.Filled.NotificationsActive, onClick = { open(Screen.APPS) })
                Line(stringResource(R.string.models), icon = Icons.Filled.Memory, onClick = { open(Screen.MODELS) })
                if (!access.background) {
                    Line(stringResource(R.string.battery), icon = Icons.Filled.BatteryStd, onClick = { context.opening { context.startActivity(backgroundRequest(context)) } })
                }
                Toggle(stringResource(R.string.evening_check_in), Icons.Filled.Money, isCheckInOn) {
                    isCheckInOn = it
                    settings.isCheckInOn = it
                    CheckIn.answered(settings)
                    CheckIn.schedule(app)
                }
                if (isCheckInOn) {
                    Line(stringResource(R.string.check_in_time), icon = Icons.Filled.Schedule, onClick = { dialog = R.string.check_in_time }) {
                        Text(formatTime(checkInAt), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                HorizontalDivider()
                Line(stringResource(R.string.language), icon = Icons.Filled.Language, onClick = { dialog = R.string.language }) {
                    Text(languages().first { it.first == settings.language }.second, style = MaterialTheme.typography.bodyLarge)
                }
                Line(stringResource(R.string.theme), icon = Icons.Filled.DarkMode, onClick = { dialog = R.string.theme }) {
                    Text(stringResource(THEMES.first { it.first == theme }.second), style = MaterialTheme.typography.bodyLarge)
                }
                Toggle(
                    stringResource(R.string.app_lock), Icons.Filled.Lock, isLocked,
                    stringResource(if (needsPin) R.string.lock_needs_pin else R.string.app_lock_note), isOn = !needsPin || isLocked,
                ) { wanted ->
                    (activity as? MainActivity)?.authenticate {
                        isLocked = wanted
                        activity.setLocked(wanted)
                    }
                }
                Toggle(stringResource(R.string.block_screenshots), Icons.Filled.Screenshot, blocksScreenshots, stringResource(R.string.block_screenshots_note)) {
                    blocksScreenshots = it
                    (activity as? MainActivity)?.setBlocksScreenshots(it)
                }
                HorizontalDivider()
                Line(stringResource(R.string.backup), icon = Icons.Filled.Save, onClick = { open(Screen.BACKUP) })
                Line(stringResource(R.string.restore), icon = Icons.Filled.Restore, onClick = { open(Screen.RESTORE) })
                Line(stringResource(R.string.share_unreadable), icon = Icons.Filled.Share, onClick = { open(Screen.SHARE) })
                HorizontalDivider()
                Line(stringResource(R.string.version, isolate(BuildConfig.VERSION_NAME)), detail = stringResource(R.string.source_and_licence))
            }
        }
    }
}

/** Each language in its own words, so it can be found by someone who reads only that one. */
@Composable
fun languages() = listOf("" to stringResource(R.string.like_phone), "ar" to "العربية", "en" to "English")

@Composable
fun Toggle(title: String, icon: ImageVector?, isChecked: Boolean, detail: String? = null, isOn: Boolean = true, inset: Dp = 16.dp, onChange: (Boolean) -> Unit) = Line(
    title,
    Modifier.toggleable(isChecked, isOn, Role.Switch, onValueChange = onChange),
    detail, icon, inset = inset,
) { Switch(isChecked, null, enabled = isOn) }

@Composable
private fun <T> Choice(title: Int, options: List<Pair<T, String>>, selected: T, onClose: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(stringResource(title), style = MaterialTheme.typography.titleLarge) },
    text = {
        Column {
            options.forEach { (option, name) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(option == selected, role = Role.RadioButton) { onClose(); onPick(option) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(option == selected, null)
                    Text(name, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    },
    confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onClose,
        text = { TimePicker(state) },
        confirmButton = { TextButton({ onClose(); onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
