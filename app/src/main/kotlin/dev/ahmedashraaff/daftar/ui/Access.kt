package dev.ahmedashraaff.daftar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.capture.NotificationRecorder

private val SMS_PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

fun Context.canReadSms() = SMS_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Older phones allow it without asking. */
fun Context.canNotify() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun Context.canReadNotifications() = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)

fun Context.canRunInBackground() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** Says once when access the app used to have is gone. */
fun DaftarApp.noticeLostAccess() {
    val now = buildSet {
        if (canReadSms()) add("sms")
        if (canReadNotifications()) add("notifications")
    }
    val lost = settings.knownAccess - now
    if ("sms" in lost) notifications.accessLost(R.string.lost_sms)
    if ("notifications" in lost) notifications.accessLost(R.string.lost_notifications)
    settings.knownAccess = now
    if ("sms" in now) settings.hasReadSms = true
}

/** What the app may read right now. Looks again whenever the user comes back to the app. */
data class Access(val sms: Boolean, val notifications: Boolean, val background: Boolean, val alerts: Boolean)

@Composable
fun rememberAccess(): Access {
    val context = LocalContext.current
    fun look() = Access(context.canReadSms(), context.canReadNotifications(), context.canRunInBackground(), context.canNotify())
    var access by remember { mutableStateOf(look()) }
    LifecycleResumeEffect(Unit) {
        val hadSms = access.sms
        access = look()
        if (access.sms && !hadSms) CatchUpWorker.runNow(context)
        onPauseOrDispose {}
    }
    return access
}

/** Asks for SMS access, and [withAlerts] to show notifications too. Opens App info once Android no longer shows the question. */
@Composable
fun rememberSmsRequest(withAlerts: Boolean = false, onAnswer: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val isBlocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS) == false
        when {
            context.canReadSms() -> { CatchUpWorker.runNow(context); onAnswer() }
            isBlocked -> context.opening { context.startActivity(appInfo(context)) }
            else -> onAnswer()
        }
    }
    val asksToNotify = withAlerts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    return { launcher.launch(if (asksToNotify) SMS_PERMISSIONS + Manifest.permission.POST_NOTIFICATIONS else SMS_PERMISSIONS) }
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

fun notificationAccess(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(context, NotificationRecorder::class.java).flattenToString(),
        )
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

/** Google Play forbids asking for this directly. Daftar is not on Google Play, and catching messages live needs it. */
@SuppressLint("BatteryLife")
fun backgroundRequest(context: Context) =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
