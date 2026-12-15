package dev.ahmedashraaff.daftar.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dev.ahmedashraaff.daftar.BuildConfig
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Source
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Keeps the text of InstaPay notifications so a parser can be written from real ones.
 * It only listens: it never opens InstaPay, taps anything or dismisses a notification.
 */
class NotificationRecorder : NotificationListenerService() {

    override fun onListenerConnected() {
        // Covers notifications posted while the service was not running.
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(notification: StatusBarNotification) {
        if (notification.packageName !in RECORDED_APPS) return
        if (notification.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.notification.extras
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        // Android 15 hides content it considers sensitive. Nothing to read, nothing to keep.
        if (body.isNullOrBlank()) return
        val captured = Captured(
            source = Source.NOTIFICATION,
            sender = notification.packageName,
            text = listOfNotNull(extras.getCharSequence(Notification.EXTRA_TITLE), body).joinToString("\n"),
            sentAt = null,
            arrivedAt = Instant.ofEpochMilli(notification.postTime),
            notificationKey = notification.key,
        )
        val app = application as DaftarApp
        app.scope.launch {
            try {
                app.ledger.record(captured)
            } catch (e: Exception) {
                Log.e("Daftar", "Could not record a notification: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        val RECORDED_APPS = buildSet {
            add("com.egyptianbanks.instapay")
            // `adb shell cmd notification post`, so the recorder can be tested without InstaPay.
            if (BuildConfig.DEBUG) add("com.android.shell")
        }
    }
}
