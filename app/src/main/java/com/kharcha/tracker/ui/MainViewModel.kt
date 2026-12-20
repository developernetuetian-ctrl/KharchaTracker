package com.kharcha.tracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.parser.BankParsers
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.SenderConfigEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.sms.IngestOutcome
import com.kharcha.tracker.sms.IngestSource
import com.kharcha.tracker.sms.SmsImporter
import com.kharcha.tracker.sms.SmsIngestor
import com.kharcha.tracker.util.SenderKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val db: AppDatabase,
    private val ingestor: SmsIngestor,
    private val importer: SmsImporter,
) : ViewModel() {

    val senders = db.senderConfigDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions = db.transactionDao().observeRecent(300)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val heads = db.categoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val subs = db.categoryDao().observeSubs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val unparsedCount = db.transactionDao().observeCount(TxStatus.UNPARSED)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    fun addSender(raw: String, parserId: String = BankParsers.GENERIC_PK) {
        val id = raw.trim()
        if (id.isEmpty()) return
        viewModelScope.launch {
            db.senderConfigDao().upsert(SenderConfigEntity(senderId = id, senderKey = SenderKey.of(id), parserId = parserId))
        }
    }

    fun removeSender(c: SenderConfigEntity) = viewModelScope.launch { db.senderConfigDao().delete(c) }

    fun setParser(c: SenderConfigEntity, parserId: String) = viewModelScope.launch { db.senderConfigDao().setParser(c.id, parserId) }

    fun importHistory(days: Int) {
        viewModelScope.launch {
            _status.value = "Importing…"
            _status.value = try {
                val r = importer.import(System.currentTimeMillis() - days * 86_400_000L)
                "Scanned ${r.scanned}: ${r.saved} new, ${r.duplicates} duplicates, ${r.ignored} ignored (other senders)"
            } catch (e: SecurityException) {
                "READ_SMS permission not granted"
            }
        }
    }

    /** Feeds a pasted message through the full pipeline, marked "[demo]" so it is recognisable later. */
    fun simulate(sender: String, body: String) {
        viewModelScope.launch {
            val out = ingestor.ingest(sender, "[demo] $body",System.currentTimeMillis(), IngestSource.MANUAL_TEST)
            _status.value = when (out) {
                IngestOutcome.Ignored -> "Ignored: '$sender' is not a configured sender"
                IngestOutcome.Duplicate -> "Duplicate"
                is IngestOutcome.Saved -> if (out.parsed) "Saved and parsed" else "Saved as Unparsed"
            }
        }
    }
}
