package dev.ahmedashraaff.daftar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.CatchUpWorker

private val SMS_PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

fun Context.canReadSms() = SMS_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Older phones allow it without asking. */
fun Context.canNotify() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun Context.canRunInBackground() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** Says once when access the app used to have is gone. */
fun DaftarApp.noticeLostAccess() {
    val now = buildSet {
        if (canReadSms()) add("sms")
    }
    val lost = settings.knownAccess - now
    if ("sms" in lost) notifications.accessLost(R.string.lost_sms)
    settings.knownAccess = now
    if ("sms" in now) settings.hasReadSms = true
}

/** What the app may read right now. Looks again whenever the user comes back to the app. */
data class Access(val sms: Boolean, val background: Boolean, val alerts: Boolean)

@Composable
fun rememberAccess(): Access {
    val context = LocalContext.current
    fun look() = Access(context.canReadSms(), context.canRunInBackground(), context.canNotify())
    var access by remember { mutableStateOf(look()) }
    LifecycleResumeEffect(Unit) {
        val hadSms = access.sms
        access = look()
        if (access.sms && !hadSms) CatchUpWorker.runNow(context)
        onPauseOrDispose {}
    }
    return access
}

/**
 * Android 15 and later refuse SMS access by themselves to an app that was installed from a file, until the user allows
 * its "restricted settings" in App info. No app can ask whether that is the case for it, only where it came from.
 */
private fun Context.canBeRestricted() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
    packageManager.getInstallSourceInfo(packageName).packageSource in
    setOf(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)

/**
 * Asks for SMS access, and [withAlerts] to show notifications too. When Android refuses by itself, a sheet says how to
 * change that, and Daftar asks again once the user has been there. Opens App info once Android no longer shows the question.
 */
@Composable
fun rememberSmsRequest(withAlerts: Boolean = false, onAnswer: () -> Unit = {}): () -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isRestricted by rememberSaveable { mutableStateOf(false) }
    var isInAppInfo by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val explains = activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS)
        val isBlocked = explains == false
        // Android wants a reason once the user has said no, but not after its own no.
        if (explains == true) app.settings.hasRefusedSms = true
        isRestricted = !context.canReadSms() && isBlocked && !app.settings.hasRefusedSms && !app.settings.hasReadSms && context.canBeRestricted()
        when {
            context.canReadSms() -> { CatchUpWorker.runNow(context); onAnswer() }
            isRestricted -> {}
            isBlocked -> context.opening { context.startActivity(appInfo(context)) }
            else -> onAnswer()
        }
    }
    LifecycleResumeEffect(Unit) {
        if (isInAppInfo) { isInAppInfo = false; launcher.launch(SMS_PERMISSIONS) }
        onPauseOrDispose {}
    }
    if (isRestricted) RestrictedSheet({ isRestricted = false }) { isInAppInfo = true; context.opening { context.startActivity(appInfo(context)) } }
    val asksToNotify = withAlerts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    return { launcher.launch(if (asksToNotify) SMS_PERMISSIONS + Manifest.permission.POST_NOTIFICATIONS else SMS_PERMISSIONS) }
}

/** Stays open while the user is in App info, to be there when they come back without having found it. */
@Composable
private fun RestrictedSheet(onClose: () -> Unit, openAppInfo: () -> Unit) {
    Sheet(onClose, stringResource(R.string.sms_restricted)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(R.string.restricted_step_1, R.string.restricted_step_2).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(AnnotatedString.fromHtml(stringResource(step)), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        MainButton(stringResource(R.string.open_app_info), openAppInfo, Modifier.padding(horizontal = 20.dp))
    }
}

/** Asks to show notifications, or opens their settings once Android no longer shows the question. */
@Composable
fun rememberAlertRequest(): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
        val isBlocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false
        if (!isAllowed && isBlocked) context.opening { context.startActivity(alertSettings(context)) }
    }
    return { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

/** Runs [open], which starts another app. A few phones have no app for some of these. */
fun Context.opening(open: () -> Unit) = try {
    open()
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, R.string.no_app_for_this, Toast.LENGTH_LONG).show()
}

fun appInfo(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

private fun alertSettings(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** Google Play forbids asking for this directly. Daftar is not on Google Play, and catching messages live needs it. */
@SuppressLint("BatteryLife")
fun backgroundRequest(context: Context) =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
