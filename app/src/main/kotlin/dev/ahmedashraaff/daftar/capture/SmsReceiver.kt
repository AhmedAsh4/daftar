package dev.ahmedashraaff.daftar.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Source
import kotlinx.coroutines.launch
import java.time.Instant

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        // One broadcast carries all the parts of one message.
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        val first = parts.firstOrNull() ?: return
        val captured = Captured(
            source = Source.SMS,
            sender = first.displayOriginatingAddress ?: return,
            text = parts.joinToString("") { it.displayMessageBody.orEmpty() },
            sentAt = first.timestampMillis.takeIf { it > 0 }?.let(Instant::ofEpochMilli),
            arrivedAt = Instant.now(),
        )
        val app = context.applicationContext as DaftarApp
        val pending = goAsync()
        app.scope.launch {
            try {
                app.capture(captured)
            } catch (e: Throwable) { // A missing native library is an Error.
                // The message is still in the inbox, so the next catch-up scan picks it up.
                Log.e("Daftar", "Could not record a live SMS: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }
}
