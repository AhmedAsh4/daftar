package dev.ahmedashraaff.daftar.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Source
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Reads notifications of the apps the user picked, and no others.
 * It only listens: it never opens an app, taps anything or dismisses a notification.
 */
class NotificationRecorder : NotificationListenerService() {

    override fun onListenerConnected() {
        // Covers notifications posted while the service was not running.
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(notification: StatusBarNotification) {
        val app = application as DaftarApp
        if (notification.packageName !in app.settings.notificationApps) return
        if (notification.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.notification.extras
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        // Android 15 hides content it considers sensitive. Nothing to read, nothing to keep.
        if (body.isNullOrBlank() || body.toString() in HIDDEN) return
        val captured = Captured(
            source = Source.NOTIFICATION,
            sender = notification.packageName,
            text = listOfNotNull(extras.getCharSequence(Notification.EXTRA_TITLE), body).joinToString("\n"),
            sentAt = null,
            arrivedAt = Instant.ofEpochMilli(notification.postTime),
            notificationKey = notification.key,
        )
        app.scope.launch {
            try {
                app.capture(captured)
            } catch (e: Throwable) { // A missing native library is an Error.
                Log.e("Daftar", "Could not record a notification: ${e.javaClass.simpleName}")
            }
        }
    }
}

/** What Android 15 shows instead of content it considers sensitive. */
private val HIDDEN = setOf("Sensitive notification content hidden", "تم إخفاء محتوى الإشعار الحساس")
