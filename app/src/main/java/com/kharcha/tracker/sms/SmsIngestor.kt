package com.kharcha.tracker.sms

import androidx.room.withTransaction
import com.kharcha.parser.BankParsers
import com.kharcha.parser.Direction
import com.kharcha.parser.ParseResult
import com.kharcha.parser.PatternRule
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.RawSmsEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.parser.TxType
import com.kharcha.tracker.notify.TxFlow
import com.kharcha.tracker.util.Hashing
import com.kharcha.tracker.util.Logx
import com.kharcha.tracker.util.SenderKey
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

enum class IngestSource { LIVE, IMPORT, MANUAL_TEST }

sealed interface IngestOutcome {
    data object Ignored : IngestOutcome
    data object Duplicate : IngestOutcome
    data class Saved(val transactionId: Long, val parsed: Boolean) : IngestOutcome
}

/** Single entry point for every SMS (live receiver, history import, manual test). */
@Singleton
class SmsIngestor @Inject constructor(private val db: AppDatabase, private val flow: TxFlow) {

    suspend fun ingest(sender: String, body: String, receivedAtMillis: Long, source: IngestSource): IngestOutcome {
        val key = SenderKey.of(sender)
        val config = db.senderConfigDao().findByKey(key)
        if (config == null || !config.enabled) return IngestOutcome.Ignored // never stored

        // Imported copies carry the inbox timestamp, live ones the network timestamp: they can differ by
        // a few seconds, so for imports also treat "same sender + body within 2 minutes" as a duplicate.
        if (source == IngestSource.IMPORT &&
            db.rawSmsDao().countNear(key, body, receivedAtMillis - NEAR_MS, receivedAtMillis + NEAR_MS) > 0
        ) return IngestOutcome.Duplicate

        val raw = RawSmsEntity(
            sender = sender, senderKey = key, body = body, receivedAt = receivedAtMillis,
            hash = Hashing.sha256("$sender|$body|$receivedAtMillis"),
            source = source.name, createdAt = System.currentTimeMillis(),
        )
        val userRules = db.parserRuleDao().forParser(config.parserId).map {
            PatternRule("user-${it.id}", it.channel, it.defaultDirection, it.regex, it.priority, it.fixedPayee)
        }
        val parser = BankParsers.create(config.parserId, userRules)
        val zone = ZoneId.systemDefault()
        val result = parser.parse(body, Instant.ofEpochMilli(receivedAtMillis).atZone(zone).toLocalDateTime())
        val now = System.currentTimeMillis()

        val outcome = db.withTransaction {
            val rawId = db.rawSmsDao().insert(raw)
            if (rawId == -1L) return@withTransaction IngestOutcome.Duplicate // identical hash already stored
            val tx = when (result) {
                is ParseResult.Success -> result.tx.let {
                    TransactionEntity(
                        amountMinor = it.amountMinor, currency = it.currency,
                        type = if (it.direction == Direction.CREDIT) TxType.INCOME else TxType.EXPENSE,
                        dateTime = it.dateTime.atZone(zone).toInstant().toEpochMilli(),
                        payee = it.payee, channel = it.channel, reference = it.reference,
                        accountHint = it.accountHint, beneficiaryAccount = it.beneficiaryAccount,
                        balanceAfterMinor = it.balanceMinor, status = TxStatus.PENDING,
                        rawSmsId = rawId, createdAt = now, updatedAt = now,
                    )
                }
                is ParseResult.Failure -> TransactionEntity(
                    amountMinor = 0, currency = "PKR", type = TxType.EXPENSE, dateTime = receivedAtMillis,
                    payee = null, channel = null, reference = null, accountHint = null,
                    beneficiaryAccount = null, balanceAfterMinor = null, status = TxStatus.UNPARSED,
                    rawSmsId = rawId, createdAt = now, updatedAt = now,
                )
            }
            val id = db.transactionDao().insert(tx)
            Logx.d("SmsIngestor", "saved tx=$id status=${tx.status}") // never log the SMS text
            IngestOutcome.Saved(id, parsed = result is ParseResult.Success)
        }
        if (outcome is IngestOutcome.Saved) flow.onSaved(outcome.transactionId, outcome.parsed, notify = source != IngestSource.IMPORT)
        return outcome
    }

    private companion object {
        const val NEAR_MS = 2 * 60 * 1000L
    }
}
