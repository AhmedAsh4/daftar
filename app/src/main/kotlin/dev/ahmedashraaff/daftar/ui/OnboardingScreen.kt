package dev.ahmedashraaff.daftar.ui

import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R

private enum class Step { LANGUAGE, SMS, APPS, ALERTS, CASH, BATTERY, LOCK }

/** One question per page. Everything can be refused, and Daftar still works as a notebook filled in by hand. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val activity = LocalActivity.current as? MainActivity
    val access = rememberAccess()
    var index by rememberSaveable { mutableIntStateOf(0) }
    val canLock = context.getSystemService(KeyguardManager::class.java).isDeviceSecure
    val next: () -> Unit = { if (index < (if (canLock) Step.LOCK else Step.BATTERY).ordinal) index++ else onDone() }
    BackHandler(index > 0) { index-- }
    val askForSms = rememberSmsRequest(next)
    val askToPost = rememberPostRequest(next)

    when (Step.entries[index]) {
        Step.LANGUAGE -> StepPage(stringResource(R.string.language)) {
            languages().forEach { (tag, name) ->
                SideButton(name, {
                    val isChanged = app.settings.language != tag
                    app.settings.language = tag
                    next()
                    if (isChanged) { app.notifications.createChannels(); activity?.recreate() }
                }, Modifier.fillMaxWidth())
            }
        }

        Step.SMS -> StepPage(
            stringResource(R.string.welcome_sms), stringResource(R.string.welcome_sms_detail),
            stringResource(if (access.sms) R.string.next else R.string.allow), if (access.sms) next else askForSms, next.takeIf { !access.sms },
        )

        Step.APPS -> StepPage(
            stringResource(R.string.welcome_apps), stringResource(R.string.welcome_apps_detail),
            stringResource(if (access.notifications) R.string.next else R.string.open_access_settings),
            { if (access.notifications) next() else context.opening { context.startActivity(notificationAccess(context)) } },
            next.takeIf { !access.notifications },
        ) {
            AppChoices(onlyLikely = true)
            if (!access.notifications) RestrictedSteps()
        }

        Step.ALERTS -> StepPage(
            stringResource(R.string.welcome_alerts), stringResource(R.string.welcome_alerts_detail),
            stringResource(R.string.allow), askToPost, next,
        )

        Step.CASH -> {
            var text by rememberSaveable { mutableStateOf("") }
            val cash = readAmount(text)?.takeIf { it >= 0 }
            StepPage(
                stringResource(R.string.welcome_cash), null, stringResource(R.string.next),
                { app.change { startCash(cash ?: 0) }; next() }, isOn = cash != null,
                onSkip = { app.change { startCash(0) }; next() },
            ) { AmountField(stringResource(R.string.amount), text, { text = it }, isBig = true) }
        }

        Step.BATTERY -> StepPage(
            stringResource(R.string.welcome_battery), stringResource(R.string.welcome_battery_detail),
            stringResource(if (access.background) R.string.next else R.string.allow),
            { if (access.background) next() else context.opening { context.startActivity(backgroundRequest(context)) } },
            next.takeIf { !access.background },
        )

        Step.LOCK -> StepPage(
            stringResource(R.string.welcome_lock), stringResource(R.string.app_lock_note), stringResource(R.string.app_lock),
            { activity?.authenticate { activity.setLocked(true); next() } }, next,
        )
    }
}

/** Cash is counted from this moment. Withdrawals imported from before it never change the balance. */
private suspend fun dev.ahmedashraaff.daftar.DaftarApp.startCash(amountMinor: Long) {
    corrections.save(corrections.cashAccount().copy(openingBalanceMinor = amountMinor, openingAt = System.currentTimeMillis()))
}

@Composable
private fun StepPage(
    title: String,
    detail: String? = null,
    button: String? = null,
    onButton: () -> Unit = {},
    onSkip: (() -> Unit)? = null,
    isOn: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        KeypadBox(Modifier.weight(1f)) { keypad ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, Modifier.padding(top = 32.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyLarge)
                content()
                if (keypad.isOpen) Spacer(Modifier.height(KEYPAD_ROOM))
            }
        }
        if (button != null) MainButton(button, onButton, isOn = isOn)
        if (onSkip != null) TextButton(onSkip, Modifier.fillMaxWidth()) { Text(stringResource(R.string.not_now)) }
    }
}

/** Android greys out notification access for apps from outside a store until the user allows it here. */
@Composable
fun RestrictedSteps() = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val context = LocalContext.current
    Text(stringResource(R.string.restricted_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    listOf(R.string.restricted_step_1, R.string.restricted_step_2, R.string.restricted_step_3).forEachIndexed { index, step ->
        Text("${index + 1}. ${stringResource(step)}", style = MaterialTheme.typography.bodyLarge)
    }
    SideButton(stringResource(R.string.open_app_info), { context.opening { context.startActivity(appInfo(context)) } })
}
