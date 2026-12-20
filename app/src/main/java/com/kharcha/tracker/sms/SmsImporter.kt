package com.kharcha.tracker.sms

import android.content.Context
import android.provider.Telephony
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ImportReport(val scanned: Int, val saved: Int, val duplicates: Int, val ignored: Int)

@Singleton
class SmsImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ingestor: SmsIngestor,
) {
    /** Reads the inbox from [sinceMillis]; messages from non-configured senders are skipped without being stored. */
    suspend fun import(sinceMillis: Long): ImportReport {
        var scanned = 0; var saved = 0; var dup = 0; var ignored = 0
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(sinceMillis.toString()),
            "${Telephony.Sms.DATE} ASC",
        ) ?: return ImportReport(0, 0, 0, 0)
        cursor.use {
            while (it.moveToNext()) {
                scanned++
                val address = it.getString(0).orEmpty()
                val body = it.getString(1).orEmpty()
                when (ingestor.ingest(address, body, it.getLong(2), IngestSource.IMPORT)) {
                    is IngestOutcome.Saved -> saved++
                    IngestOutcome.Duplicate -> dup++
                    IngestOutcome.Ignored -> ignored++
                }
            }
        }
        return ImportReport(scanned, saved, dup, ignored)
    }
}
