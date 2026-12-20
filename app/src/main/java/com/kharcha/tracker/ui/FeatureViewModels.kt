package com.kharcha.tracker.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.kharcha.parser.Analytics
import com.kharcha.parser.BankParsers
import com.kharcha.parser.Channel
import com.kharcha.parser.Direction
import com.kharcha.parser.DuplicateRec
import com.kharcha.parser.GapRec
import com.kharcha.parser.LeakRec
import com.kharcha.parser.ParseResult
import com.kharcha.parser.Period
import com.kharcha.parser.PatternRule
import com.kharcha.parser.Periods
import com.kharcha.parser.Reconciliation
import com.kharcha.parser.RecurringRec
import com.kharcha.parser.SpikeRec
import com.kharcha.parser.TxRec
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.BackupService
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.DataAdmin
import com.kharcha.tracker.data.DemoSeeder
import com.kharcha.tracker.data.ExportService
import com.kharcha.tracker.data.Records
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.BudgetEntity
import com.kharcha.tracker.data.db.CashEntryEntity
import com.kharcha.tracker.data.db.CashWalletEntity
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.ParserRuleEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.work.Scheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

private fun <T> kotlinx.coroutines.flow.Flow<T>.st(scope: kotlinx.coroutines.CoroutineScope, init: T) =
    stateIn(scope, SharingStarted.WhileSubscribed(5000), init)

// ================================================================= Pending

data class PendingRow(val row: TxWithRaw, val suggestions: List<CategoryEntity>)

@HiltViewModel
class PendingViewModel @Inject constructor(
    private val db: AppDatabase, private val categorizer: Categorizer,
    private val budgetAlerts: com.kharcha.tracker.notify.BudgetAlerts,
) : ViewModel() {
    val pending = combine(db.transactionDao().observeAllWithRaw(), db.categoryDao().observeAll()) { all, heads ->
        val headById = heads.filter { !it.archived }.associateBy { it.id }
        val done = all.filter { it.tx.status == TxStatus.CATEGORIZED && it.tx.categoryId != null }
        val global = done.groupingBy { it.tx.categoryId!! }.eachCount().entries.sortedByDescending { it.value }.mapNotNull { headById[it.key] }
        val fallback = (global + heads.filter { !it.archived && it.kind.name == "EXPENSE" }).distinctBy { it.id }
        all.filter { it.tx.status == TxStatus.PENDING }.sortedByDescending { it.tx.dateTime }.map { r ->
            val t = r.tx
            val same = done.filter { d ->
                (t.payee != null && d.tx.payee.equals(t.payee, true)) ||
                    (t.payee == null && t.accountHint != null && d.tx.accountHint == t.accountHint && d.tx.amountMinor == t.amountMinor)
            }
            val fromHistory = same.groupingBy { it.tx.categoryId!! }.eachCount().entries.sortedByDescending { it.value }.mapNotNull { headById[it.key] }
            PendingRow(r, (fromHistory + fallback).distinctBy { it.id }.take(4))
        }
    }.st(viewModelScope, emptyList())

    val unparsed = db.transactionDao().observeAllWithRaw()
        .map { list -> list.filter { r -> r.tx.status == TxStatus.UNPARSED } }.st(viewModelScope, emptyList())

    fun categorize(txId: Long, headId: Long) = viewModelScope.launch {
        categorizer.applyManual(txId, com.kharcha.tracker.data.ManualChoice(categoryId = headId))
        budgetAlerts.check()
    }

    /** Manual fix for an unparsed SMS: becomes a normal pending transaction. */
    fun fixUnparsed(t: TransactionEntity, amountMinor: Long, payee: String?, credit: Boolean, dateMillis: Long) = viewModelScope.launch {
        db.transactionDao().update(
            t.copy(amountMinor = amountMinor, payee = payee?.takeIf { it.isNotBlank() }, type = if (credit) TxType.INCOME else TxType.EXPENSE,
                dateTime = dateMillis, channel = Channel.OTHER, status = TxStatus.PENDING, updatedAt = System.currentTimeMillis())
        )
        categorizer.autoCategorize(t.id)
    }

    /** Saves a user parsing rule for the sender's parser and re-parses every Unparsed SMS with it. Returns fixed count. */
    fun saveParserRule(raw: TxWithRaw, regex: String, channel: Channel, credit: Boolean, done: (Int) -> Unit) = viewModelScope.launch {
        val parserId = raw.raw?.senderKey?.let { db.senderConfigDao().findByKey(it)?.parserId } ?: BankParsers.GENERIC_PK
        db.parserRuleDao().insert(ParserRuleEntity(parserId = parserId, name = "User rule", channel = channel, defaultDirection = if (credit) Direction.CREDIT else Direction.DEBIT, regex = regex, priority = 0))
        done(reparseUnparsed(parserId))
    }

    private suspend fun reparseUnparsed(parserId: String): Int {
        val rules = db.parserRuleDao().forParser(parserId).map { PatternRule("user-${it.id}", it.channel, it.defaultDirection, it.regex, it.priority, it.fixedPayee) }
        val parser = BankParsers.create(parserId, rules)
        var fixed = 0
        val zone = ZoneId.systemDefault()
        for (r in db.transactionDao().allUnparsedWithRaw()) {
            val raw = r.raw ?: continue
            val at = java.time.Instant.ofEpochMilli(raw.receivedAt).atZone(zone).toLocalDateTime()
            val res = parser.parse(raw.body.removePrefix("[demo] "), at) as? ParseResult.Success ?: continue
            val p = res.tx
            db.transactionDao().update(
                r.tx.copy(
                    amountMinor = p.amountMinor, currency = p.currency, type = if (p.direction == Direction.CREDIT) TxType.INCOME else TxType.EXPENSE,
                    dateTime = p.dateTime.atZone(zone).toInstant().toEpochMilli(), payee = p.payee, channel = p.channel, reference = p.reference,
                    accountHint = p.accountHint, beneficiaryAccount = p.beneficiaryAccount, balanceAfterMinor = p.balanceMinor,
                    status = TxStatus.PENDING, updatedAt = System.currentTimeMillis(),
                )
            )
            categorizer.autoCategorize(r.tx.id)
            fixed++
        }
        return fixed
    }

    fun testRegex(body: String, regex: String, channel: Channel, credit: Boolean): String {
        val rule = PatternRule("test", channel, if (credit) Direction.CREDIT else Direction.DEBIT, regex, 5000)
        return when (val r = BankParsers.create("test", listOf(rule)).parse(body.removePrefix("[demo] "), LocalDateTime.now())) {
            is ParseResult.Success -> "✔ amount ${r.tx.amountMinor / 100.0}, payee ${r.tx.payee ?: "—"}, date ${r.tx.dateTime.toLocalDate()}, card ${r.tx.accountHint ?: "—"}"
            is ParseResult.Failure -> "✘ ${r.reason}"
        }
    }

    fun delete(t: TransactionEntity) = viewModelScope.launch { db.transactionDao().delete(t) }
}

// ================================================================= Stats

data class StatsState(
    val period: Period = Periods.containing(LocalDate.now(), 1),
    val heads: Map<Long, CategoryEntity> = emptyMap(),
    val spent: Long = 0, val income: Long = 0,
    val byHead: List<Pair<Long?, Long>> = emptyList(), val prevByHead: Map<Long?, Long> = emptyMap(),
    val daily: List<Pair<LocalDate, Long>> = emptyList(), val weekly: List<Pair<LocalDate, Long>> = emptyList(),
    val topPayees: List<Pair<String, Long>> = emptyList(), val largest: List<TxRec> = emptyList(),
    val fixedVar: Triple<Long, Long, Long> = Triple(0, 0, 0),
    val nws: Map<com.kharcha.parser.NeedWantSaving?, Long> = emptyMap(),
    val channels: Map<Channel?, Long> = emptyMap(),
    val leaks: List<LeakRec> = emptyList(), val recurring: List<RecurringRec> = emptyList(),
    val spikes: List<SpikeRec> = emptyList(), val duplicates: List<DuplicateRec> = emptyList(),
    val periodRecs: List<TxRec> = emptyList(),
    /** Oldest first; the last entry is the selected period. */
    val history: List<HistPoint> = emptyList(),
    /** Average per head over the 3 periods before the selected one. */
    val avg3: Map<Long?, Long> = emptyMap(),
)

data class HistPoint(val start: LocalDate, val byHead: Map<Long?, Long>, val spent: Long, val income: Long)

@HiltViewModel
class StatsViewModel @Inject constructor(db: AppDatabase, records: Records, prefs: AppPrefs) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val offset = MutableStateFlow(0)
    fun shift(d: Int) = offset.update { (it + d).coerceAtMost(0) }

    val state = combine(records.records, db.categoryDao().observeAll(), prefs.monthStartDay, offset) { recs, heads, startDay, off ->
        val period = Periods.shift(Periods.containing(LocalDate.now(), startDay), off)
        fun inP(p: Period) = recs.filter { p.contains(Analytics.date(it, zone)) }
        val cur = inP(period)
        val byHead = Analytics.spendByHead(cur)
        val history = (5 downTo 0).map { k ->
            val p = Periods.shift(period, -k); val r = inP(p)
            HistPoint(p.start, Analytics.spendByHead(r).filterValues { it > 0 }, Analytics.totalSpent(r), Analytics.totalIncome(r))
        }
        val prev3 = (1..3).map { Analytics.spendByHead(inP(Periods.shift(period, -it))) }
        val avg3 = prev3.flatMap { it.keys }.distinct().associateWith { id -> prev3.sumOf { it[id] ?: 0L } / 3 }
        StatsState(
            history = history, avg3 = avg3,
            period = period, heads = heads.associateBy { it.id }, spent = Analytics.totalSpent(cur), income = Analytics.totalIncome(cur),
            byHead = byHead.filterValues { it > 0 }.toList().sortedByDescending { it.second },
            prevByHead = Analytics.spendByHead(inP(Periods.shift(period, -1))),
            daily = Analytics.dailyTrend(cur, period, zone), weekly = Analytics.weeklyTrend(cur, period, zone),
            topPayees = Analytics.topPayees(cur), largest = Analytics.largest(cur),
            fixedVar = Analytics.fixedVsVariable(cur), nws = Analytics.needWantSaving(cur), channels = Analytics.channelBreakdown(cur),
            leaks = Analytics.smallLeaks(cur, 1_000_00), recurring = Analytics.recurring(recs, zone),
            spikes = Analytics.spikes(byHead, (1..3).map { Analytics.spendByHead(inP(Periods.shift(period, -it))) }),
            duplicates = Analytics.duplicates(cur), periodRecs = cur,
        )
    }.st(viewModelScope, StatsState())
}

// ================================================================= Budgets

data class BudgetUi(val head: CategoryEntity, val limit: Long?, val spent: Long, val suggestion: Long?)

@HiltViewModel
class BudgetViewModel @Inject constructor(private val db: AppDatabase, records: Records, prefs: AppPrefs) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val items = combine(records.records, db.categoryDao().observeActive(), db.budgetDao().observeAll(), prefs.monthStartDay) { recs, heads, budgets, startDay ->
        val p = Periods.containing(LocalDate.now(), startDay)
        fun inP(x: Period) = recs.filter { x.contains(Analytics.date(it, zone)) }
        val spent = Analytics.spendByHead(inP(p))
        val sug = Analytics.suggestBudgets((1..3).map { Analytics.spendByHead(inP(Periods.shift(p, -it))) })
        heads.filter { it.kind.name == "EXPENSE" }.map { h -> BudgetUi(h, budgets.firstOrNull { it.categoryId == h.id }?.monthlyLimitMinor, spent[h.id] ?: 0, sug[h.id]) }
    }.st(viewModelScope, emptyList())

    fun set(headId: Long, limitMinor: Long?) = viewModelScope.launch {
        if (limitMinor == null || limitMinor <= 0) db.budgetDao().deleteFor(headId) else db.budgetDao().upsert(BudgetEntity(categoryId = headId, monthlyLimitMinor = limitMinor))
    }

    fun applyAllSuggestions() = viewModelScope.launch {
        items.value.filter { it.limit == null && it.suggestion != null }.forEach { db.budgetDao().upsert(BudgetEntity(categoryId = it.head.id, monthlyLimitMinor = it.suggestion!!)) }
    }
}

// ================================================================= Cash

data class WalletUi(val wallet: CashWalletEntity, val entries: List<CashEntryEntity>) {
    val remaining get() = wallet.initialMinor - entries.sumOf { it.amountMinor }
}

@HiltViewModel
class CashViewModel @Inject constructor(private val db: AppDatabase) : ViewModel() {
    val wallets = combine(db.cashDao().observeWallets(), db.cashDao().observeEntries()) { w, e -> w.map { WalletUi(it, e.filter { x -> x.walletId == it.id }) } }.st(viewModelScope, emptyList())
    val offers = combine(db.transactionDao().observeAllWithRaw(), db.cashDao().observeWallets()) { all, w ->
        all.map { it.tx }.filter { it.channel == Channel.ATM && it.type == TxType.EXPENSE && w.none { x -> x.sourceTxId == it.id } }
    }.st(viewModelScope, emptyList())
    val heads = db.categoryDao().observeActive().st(viewModelScope, emptyList())

    fun open(tx: TransactionEntity) = viewModelScope.launch {
        db.cashDao().insertWallet(CashWalletEntity(name = "Cash from ATM " + java.time.Instant.ofEpochMilli(tx.dateTime).atZone(ZoneId.systemDefault()).toLocalDate(), openedAt = tx.dateTime, initialMinor = tx.amountMinor, sourceTxId = tx.id, closed = false))
    }

    fun addEntry(walletId: Long, amountMinor: Long, desc: String, headId: Long?) = viewModelScope.launch {
        db.cashDao().insertEntry(CashEntryEntity(walletId = walletId, amountMinor = amountMinor, dateTime = System.currentTimeMillis(), description = desc, categoryId = headId, subCategoryId = null))
    }

    fun deleteEntry(e: CashEntryEntity) = viewModelScope.launch { db.cashDao().deleteEntry(e) }
    fun setClosed(w: CashWalletEntity, closed: Boolean) = viewModelScope.launch { db.cashDao().setClosed(w.id, closed) }
}

// ================================================================= Reconciliation

data class ReconState(val period: Period, val opening: Long?, val summary: Reconciliation?, val gaps: List<GapRec>, val txs: Map<Long, TxRec>)

@HiltViewModel
class ReconViewModel @Inject constructor(records: Records, private val prefs: AppPrefs) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val refresh = MutableStateFlow(0)
    val state = combine(records.records, prefs.monthStartDay, refresh) { recs, startDay, _ ->
        val p = Periods.containing(LocalDate.now(), startDay)
        val inP = recs.filter { p.contains(Analytics.date(it, zone)) }
        val opening = prefs.openingBalance(p.start)
        ReconState(p, opening, opening?.let { Analytics.reconcile(it, inP) }, Analytics.balanceGaps(recs).filter { g -> inP.any { it.id == g.afterTxId } }, recs.associateBy { it.id })
    }.st(viewModelScope, ReconState(Periods.containing(LocalDate.now(), 1), null, null, emptyList(), emptyMap()))

    fun setOpening(p: Period, minor: Long?) { prefs.setOpeningBalance(p.start, minor); refresh.update { it + 1 } }
}

// ================================================================= Settings / export / backup

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context, private val db: AppDatabase, val prefs: AppPrefs,
    private val export: ExportService, private val backup: BackupService, private val admin: DataAdmin, private val demo: DemoSeeder,
) : ViewModel() {
    val message = MutableStateFlow<String?>(null)
    private val zone = ZoneId.systemDefault()

    private suspend fun txsFor(period: Period?): List<TransactionEntity> = db.transactionDao().parsed().filter {
        period == null || period.contains(java.time.Instant.ofEpochMilli(it.dateTime).atZone(zone).toLocalDate())
    }.sortedByDescending { it.dateTime }

    private fun io(msg: String, block: suspend () -> Unit) = viewModelScope.launch {
        message.value = try { withContext(Dispatchers.IO) { block() }; msg } catch (e: Exception) { "Failed: ${e.message}" }
    }

    fun exportCsv(uri: Uri, all: Boolean) = io("CSV saved") { ctx.contentResolver.openOutputStream(uri)!!.use { export.writeCsv(it, txsFor(if (all) null else prefs.currentPeriod())) } }
    fun exportXlsx(uri: Uri, all: Boolean) = io("Excel file saved") { ctx.contentResolver.openOutputStream(uri)!!.use { export.writeXlsx(it, txsFor(if (all) null else prefs.currentPeriod())) } }
    fun exportPdf(uri: Uri) = io("PDF saved") { val p = prefs.currentPeriod(); ctx.contentResolver.openOutputStream(uri)!!.use { export.writePdf(it, "Monthly summary ${p.start} – ${p.endExclusive.minusDays(1)}", txsFor(p), prefs.currency) } }

    /** Writes the PDF to cache and returns a content URI via FileProvider for sharing. */
    suspend fun pdfForShare(): Uri = withContext(Dispatchers.IO) {
        val f = java.io.File(ctx.cacheDir, "shared/summary.pdf").also { it.parentFile!!.mkdirs() }
        val p = prefs.currentPeriod()
        f.outputStream().use { export.writePdf(it, "Monthly summary ${p.start} – ${p.endExclusive.minusDays(1)}", txsFor(p), prefs.currency) }
        androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    }

    fun backupTo(uri: Uri, pw: String) = io("Encrypted backup saved") { ctx.contentResolver.openOutputStream(uri)!!.use { backup.backupTo(it, pw) } }
    fun restoreFrom(uri: Uri, pw: String) = io("Backup restored") { ctx.contentResolver.openInputStream(uri)!!.use { backup.restoreFrom(it, pw) } }

    fun setBackupFolder(uri: Uri, pw: String, days: Int) {
        ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs.backupFolderUri = uri.toString(); backup.rememberPassword(pw); prefs.backupIntervalDays = days
        Scheduler.scheduleBackup(ctx, prefs); message.value = "Scheduled backup every $days day(s)"
    }

    fun stopScheduledBackup() { prefs.backupIntervalDays = 0; Scheduler.scheduleBackup(ctx, prefs); message.value = "Scheduled backup off" }
    fun setReminder(on: Boolean, h: Int, m: Int) { prefs.setReminder(on, h, m); Scheduler.scheduleReminder(ctx, prefs) }
    fun seedDemo() = io("Demo data added (tag \"demo\")") { demo.seed() }
    fun removeDemo() = io("Demo data removed") { demo.remove() }
    fun deleteAll() = io("All data deleted") { admin.deleteEverything() }
}
