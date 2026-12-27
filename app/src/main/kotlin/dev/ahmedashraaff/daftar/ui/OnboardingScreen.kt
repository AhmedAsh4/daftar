package dev.ahmedashraaff.daftar.ui

import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES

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
        Step.LANGUAGE -> StepPage(null) {
            Logo(Modifier.padding(bottom = 12.dp))
            Block {
                languages().forEach { (tag, name) ->
                    Line(name, onClick = {
                        val isChanged = app.settings.language != tag
                        app.settings.language = tag
                        next()
                        if (isChanged) { app.notifications.createChannels(); activity?.recreate() }
                    })
                }
            }
        }

        Step.SMS -> StepPage(
            stringResource(R.string.welcome_sms), stringResource(R.string.welcome_sms_detail),
            stringResource(if (access.sms) R.string.next else R.string.allow), if (access.sms) next else askForSms, next.takeIf { !access.sms },
        )

        Step.APPS -> StepPage(
            stringResource(R.string.welcome_apps), null,
            stringResource(if (access.notifications) R.string.next else R.string.open_access_settings),
            { if (access.notifications) next() else context.opening { context.startActivity(notificationAccess(context)) } },
            next.takeIf { !access.notifications },
        ) {
            Block { AppChoices(onlyLikely = true) }
            if (!access.notifications) Block { RestrictedLine() }
        }

        Step.ALERTS -> StepPage(stringResource(R.string.welcome_alerts), null, stringResource(R.string.allow), askToPost, next) { SampleAlert() }

        Step.CASH -> {
            var text by rememberSaveable { mutableStateOf("") }
            val cash = readAmount(text)?.takeIf { it >= 0 }
            StepPage(
                stringResource(R.string.welcome_cash), null, stringResource(R.string.next),
                { app.change { startCash(cash ?: 0) }; next() }, isOn = cash != null,
                onSkip = { app.change { startCash(0) }; next() },
                keypad = { Keypad(text, { text = it }, keys = MaterialTheme.colorScheme.surfaceVariant) },
            ) { TypedAmount(text, "EGP", isTyping = true) }
        }

        Step.BATTERY -> StepPage(
            stringResource(R.string.battery), null,
            stringResource(if (access.background) R.string.next else R.string.allow),
            { if (access.background) next() else context.opening { context.startActivity(backgroundRequest(context)) } },
            next.takeIf { !access.background },
        )

        Step.LOCK -> StepPage(
            stringResource(R.string.welcome_lock), stringResource(R.string.app_lock_note), stringResource(R.string.lock_it),
            { activity?.authenticate { activity.setLocked(true); next() } }, next,
        )
    }
}

/** Cash is counted from this moment. Withdrawals imported from before it never change the balance. */
private suspend fun dev.ahmedashraaff.daftar.DaftarApp.startCash(amountMinor: Long) {
    corrections.save(corrections.cashAccount().copy(openingBalanceMinor = amountMinor, openingAt = System.currentTimeMillis()))
}

/** A page with one question and its answers at the bottom. */
@Composable
fun StepPage(
    title: String?,
    detail: String? = null,
    button: String? = null,
    onButton: () -> Unit = {},
    onSkip: (() -> Unit)? = null,
    isOn: Boolean = true,
    keypad: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.safeDrawingPadding().padding(bottom = 12.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (title != null) Question(title, detail)
            content()
        }
        keypad()
        Buttons(button, isOn, onButton, if (onSkip != null) stringResource(R.string.not_now) else null) { onSkip?.invoke() }
    }
}

/** What a new payment looks like in the notifications, with invented numbers. */
@Composable
private fun SampleAlert() = Block {
    Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painterResource(R.drawable.logo), null, Modifier.size(36.dp))
        Column {
            Text(stringResource(R.string.sample_payment), style = MaterialTheme.typography.titleMedium)
            Text(STARTER_CATEGORIES[1].name(LocalContext.current.resources), style = MaterialTheme.typography.bodyMedium, color = soft)
        }
    }
    Row(Modifier.padding(start = 66.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf(R.string.correct, R.string.change).forEach { Text(stringResource(it), Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.labelLarge) }
    }
}

/** Android greys out notification access for apps from outside a store until the user allows it here. */
@Composable
fun RestrictedLine() {
    val context = LocalContext.current
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Line(stringResource(R.string.restricted_title), onClick = { isOpen = true })
    if (!isOpen) return
    Sheet({ isOpen = false }, stringResource(R.string.restricted_title)) { close ->
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(R.string.restricted_step_1, R.string.restricted_step_2, R.string.restricted_step_3).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(stringResource(step), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        MainButton(stringResource(R.string.open_app_info), { close { context.opening { context.startActivity(appInfo(context)) } } }, Modifier.padding(horizontal = 20.dp))
    }
}
