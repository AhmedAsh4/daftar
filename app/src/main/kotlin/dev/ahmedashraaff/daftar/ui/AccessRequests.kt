package dev.ahmedashraaff.daftar.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.capture.NotificationRecorder
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber

private val SMS_PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

private fun Context.canReadSms() = SMS_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private fun Context.canReadNotifications() = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)

/** A button for each kind of access that is missing. Each can be left off. */
@Composable
fun AccessRequests() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var sms by remember { mutableStateOf(context.canReadSms()) }
    var notifications by remember { mutableStateOf(context.canReadNotifications()) }
    LifecycleResumeEffect(Unit) {
        val hadSms = sms
        sms = context.canReadSms()
        notifications = context.canReadNotifications()
        if (sms && !hadSms) CatchUpWorker.runNow(context)
        onPauseOrDispose {}
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val blocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS) == false
        if (!context.canReadSms() && blocked) {
            // Android no longer shows the dialog, so the switch in App info is the only way left.
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }
    }
    if (!sms) AccessRequest(R.string.allow_sms) { request.launch(SMS_PERMISSIONS) }
    if (!notifications) AccessRequest(R.string.allow_instapay) { context.startActivity(notificationAccess(context)) }
}

@Composable
private fun AccessRequest(label: Int, onClick: () -> Unit) = Button(
    onClick,
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    colors = ButtonDefaults.buttonColors(containerColor = MarigoldAmber, contentColor = DeepInk),
) { Text(stringResource(label)) }

private fun notificationAccess(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(context, NotificationRecorder::class.java).flattenToString(),
        )
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
