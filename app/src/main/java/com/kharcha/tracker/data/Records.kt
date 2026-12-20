package com.kharcha.tracker.data

import com.kharcha.parser.SplitRec
import com.kharcha.parser.TxRec
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.SplitEntity
import com.kharcha.tracker.data.db.TransactionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

fun TransactionEntity.toRec(splits: List<SplitEntity>) = TxRec(
    id = id, amountMinor = amountMinor, type = type, dateMillis = dateTime, payee = payee, accountHint = accountHint,
    channel = channel, categoryId = categoryId, fixedOrVariable = fixedOrVariable, needWantSaving = needWantSaving,
    splits = splits.map { SplitRec(it.amountMinor, it.categoryId) }, isManual = rawSmsId == null, balanceAfterMinor = balanceAfterMinor,
)

/** Live, DB-free transaction records for the analysis engine. Unparsed SMS are excluded. */
@Singleton
class Records @Inject constructor(private val db: AppDatabase) {
    val records: Flow<List<TxRec>> = combine(db.transactionDao().observeParsed(), db.splitDao().observeAll()) { txs, splits ->
        val by = splits.groupBy { it.transactionId }
        txs.map { it.toRec(by[it.id].orEmpty()) }
    }

    suspend fun snapshot(): List<TxRec> {
        val by = db.splitDao().all().groupBy { it.transactionId }
        return db.transactionDao().parsed().map { it.toRec(by[it.id].orEmpty()) }
    }
}
