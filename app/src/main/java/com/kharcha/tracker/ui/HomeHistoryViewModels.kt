package com.kharcha.tracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.parser.Analytics
import com.kharcha.parser.Channel
import com.kharcha.parser.Period
import com.kharcha.parser.Periods
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.Records
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.BudgetEntity
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.SubCategoryEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.data.db.TxWithRaw
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class HeadSpend(val head: CategoryEntity?, val amount: Long, val prev: Long, val subNames: String)
data class BudgetLine(val head: CategoryEntity, val spent: Long, val limit: Long)

data class HomeState(
    val period: Period = Periods.containing(LocalDate.now(), 1),
    val spent: Long = 0, val prevSpent: Long = 0, val manual: Long = 0, val sms: Long = 0,
    val income: Long = 0, val headSpends: List<HeadSpend> = emptyList(), val budgets: List<BudgetLine> = emptyList(),
    val latest: List<TxWithRaw> = emptyList(), val pending: Int = 0, val unparsed: Int = 0,
    val heads: List<CategoryEntity> = emptyList(), val subs: List<SubCategoryEntity> = emptyList(),
)

private class HomeInputs(val recs: List<com.kharcha.parser.TxRec>, val all: List<TxWithRaw>, val heads: List<CategoryEntity>, val subs: List<SubCategoryEntity>, val budgets: List<BudgetEntity>)

@HiltViewModel
class HomeViewModel @Inject constructor(db: AppDatabase, records: Records, private val prefs: AppPrefs) : ViewModel() {
    private val zone = ZoneId.systemDefault()

    val state = combine(
        combine(records.records, db.transactionDao().observeAllWithRaw(), db.categoryDao().observeAll(), db.categoryDao().observeSubs(), db.budgetDao().observeAll(), ::HomeInputs),
        prefs.monthStartDay,
    ) { i, startDay ->
        val period = Periods.containing(LocalDate.now(), startDay)
        val prevP = Periods.shift(period, -1)
        val cur = i.recs.filter { period.contains(Analytics.date(it, zone)) }
        val prev = i.recs.filter { prevP.contains(Analytics.date(it, zone)) }
        val spending = Analytics.spendingOnly(cur)
        val byHead = Analytics.spendByHead(cur); val prevByHead = Analytics.spendByHead(prev)
        val headById = i.heads.associateBy { it.id }
        HomeState(
            period = period, spent = Analytics.totalSpent(cur), prevSpent = Analytics.totalSpent(prev),
            manual = spending.filter { it.isManual }.sumOf(Analytics::signed), sms = spending.filter { !it.isManual }.sumOf(Analytics::signed),
            income = Analytics.totalIncome(cur),
            headSpends = byHead.filterValues { it > 0 }.entries.sortedByDescending { it.value }.map { (id, amt) ->
                HeadSpend(id?.let(headById::get), amt, prevByHead[id] ?: 0, i.subs.filter { it.categoryId == id }.take(2).joinToString(" & ") { it.name })
            },
            budgets = i.budgets.mapNotNull { b -> headById[b.categoryId]?.let { BudgetLine(it, byHead[b.categoryId] ?: 0, b.monthlyLimitMinor) } },
            latest = i.all.take(5), pending = i.all.count { it.tx.status == TxStatus.PENDING }, unparsed = i.all.count { it.tx.status == TxStatus.UNPARSED },
            heads = i.heads, subs = i.subs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())
}

data class HistoryFilter(
    val query: String = "", val headId: Long? = null, val channel: Channel? = null, val status: TxStatus? = null,
    val minMinor: Long? = null, val maxMinor: Long? = null, val from: LocalDate? = null, val to: LocalDate? = null, val payee: String = "",
) {
    val active get() = copy(query = "") != HistoryFilter()
}

@HiltViewModel
class HistoryViewModel @Inject constructor(private val db: AppDatabase, private val categorizer: Categorizer) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val filter = MutableStateFlow(HistoryFilter())
    val heads = db.categoryDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val subs = db.categoryDao().observeSubs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rows = combine(db.transactionDao().observeAllWithRaw(), filter) { all, f ->
        all.filter { r ->
            val t = r.tx
            val d = java.time.Instant.ofEpochMilli(t.dateTime).atZone(zone).toLocalDate()
            (f.headId == null || t.categoryId == f.headId) && (f.channel == null || t.channel == f.channel) &&
                (f.status == null || t.status == f.status) && (f.minMinor == null || t.amountMinor >= f.minMinor) &&
                (f.maxMinor == null || t.amountMinor <= f.maxMinor) && (f.from == null || !d.isBefore(f.from)) &&
                (f.to == null || !d.isAfter(f.to)) && (f.payee.isBlank() || t.payee?.contains(f.payee.trim(), true) == true) &&
                (f.query.isBlank() || listOfNotNull(t.payee, t.note, t.reference, t.accountHint, r.raw?.body, t.amountMinor.div(100.0).toString())
                    .any { it.contains(f.query.trim(), true) })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun update(block: (HistoryFilter) -> HistoryFilter) = filter.update(block)
    fun delete(t: TransactionEntity) = viewModelScope.launch { db.transactionDao().delete(t) }
    fun saveManual(t: TransactionEntity, headId: Long?, subId: Long?) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val withHead = t.copy(categoryId = headId, subCategoryId = subId, updatedAt = now,
            status = if (t.type == TxType.OWN_TRANSFER || headId != null || t.type == TxType.INCOME) TxStatus.CATEGORIZED else TxStatus.PENDING)
        val id = if (t.id == 0L) db.transactionDao().insert(withHead.copy(createdAt = now)) else { db.transactionDao().update(withHead); t.id }
        if (withHead.status == TxStatus.PENDING) categorizer.autoCategorize(id)
    }
}
