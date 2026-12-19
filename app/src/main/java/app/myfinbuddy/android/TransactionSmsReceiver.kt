package app.myfinbuddy.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class TransactionSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val importer = (context.applicationContext as BuddyApp).smsImport
        val consent = importer.activeConsent() ?: return
        val parts = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (_: RuntimeException) {
            return
        }
        val first = parts.firstOrNull() ?: return
        val sender = first.originatingAddress ?: return
        if (!isFinancialSmsSender(sender) || parts.any { it == null || it.originatingAddress != sender }) return
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        val delivery = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000) {
                    importer.capture(TransactionSms(sender, body, first.timestampMillis), consent)
                }
            } catch (_: Exception) {
                // A malformed alert or unavailable storage must never expose SMS contents in diagnostics.
            } finally {
                delivery.finish()
            }
        }
    }
}
