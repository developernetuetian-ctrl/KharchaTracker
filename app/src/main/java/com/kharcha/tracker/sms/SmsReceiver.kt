package com.kharcha.tracker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Wakes on every incoming SMS (even with the app closed); non-configured senders are dropped in [SmsIngestor]. */
@AndroidEntryPoint
class SmsReceiver : BroadcastReceiver() {
    @Inject lateinit var ingestor: SmsIngestor

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val bySender = parts.groupBy { it.originatingAddress.orEmpty() }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                bySender.forEach { (sender, segments) ->
                    // Multipart messages arrive as several segments: join before parsing.
                    val body = segments.joinToString("") { it.messageBody.orEmpty() }
                    ingestor.ingest(sender, body, segments.first().timestampMillis, IngestSource.LIVE)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
