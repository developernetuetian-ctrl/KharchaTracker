package com.kharcha.parser

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** Flat, DB-free view of a transaction used by every analysis function (pure Kotlin, unit-tested). */
data class SplitRec(val amountMinor: Long, val categoryId: Long?)

data class TxRec(
    val id: Long,
    val amountMinor: Long,
    val type: TxType,
    val dateMillis: Long,
    val payee: String? = null,
    val accountHint: String? = null,
    val channel: Channel? = null,
    val categoryId: Long? = null,
    val fixedOrVariable: FixedOrVariable? = null,
    val needWantSaving: NeedWantSaving? = null,
    val splits: List<SplitRec> = emptyList(),
    val isManual: Boolean = false,
    val balanceAfterMinor: Long? = null,
)

data class Period(val start: LocalDate, val endExclusive: LocalDate) {
    fun contains(d: LocalDate) = !d.isBefore(start) && d.isBefore(endExclusive)
    val days: Long get() = endExclusive.toEpochDay() - start.toEpochDay()
}

object Periods {
    /** Period (month, or salary cycle when [startDay] > 1) that contains [date]. */
    fun containing(date: LocalDate, startDay: Int): Period {
        val sd = startDay.coerceIn(1, 28)
        val start = if (date.dayOfMonth >= sd) date.withDayOfMonth(sd) else date.minusMonths(1).withDayOfMonth(sd)
        return Period(start, start.plusMonths(1))
    }

    fun shift(p: Period, months: Int): Period = Period(p.start.plusMonths(months.toLong()), p.endExclusive.plusMonths(months.toLong()))
}

data class LeakRec(val key: String, val count: Int, val totalMinor: Long)
data class RecurringRec(val key: String, val typicalMinor: Long, val months: Int)
data class SpikeRec(val categoryId: Long?, val currentMinor: Long, val averageMinor: Long)
data class DuplicateRec(val firstId: Long, val secondId: Long)
data class GapRec(val afterTxId: Long, val expectedMinor: Long, val actualMinor: Long)
data class Reconciliation(val openingMinor: Long, val creditsMinor: Long, val debitsMinor: Long) {
    val closingMinor get() = openingMinor + creditsMinor - debitsMinor
}

object Analytics {
    fun date(t: TxRec, zone: ZoneId): LocalDate = Instant.ofEpochMilli(t.dateMillis).atZone(zone).toLocalDate()

    fun payeeKey(t: TxRec): String =
        t.payee?.takeIf { it.isNotBlank() } ?: t.accountHint?.let { "Card ••$it" } ?: t.channel?.name ?: "Unknown"

    /** Own transfers are excluded; refunds count negative. */
    fun spendingOnly(txs: List<TxRec>) = txs.filter { it.type == TxType.EXPENSE || it.type == TxType.REFUND }
    fun signed(t: TxRec): Long = if (t.type == TxType.REFUND) -t.amountMinor else t.amountMinor

    fun totalSpent(txs: List<TxRec>) = spendingOnly(txs).sumOf { signed(it) }
    fun totalIncome(txs: List<TxRec>) = txs.filter { it.type == TxType.INCOME }.sumOf { it.amountMinor }

    /** Per head (null = uncategorized); split transactions are distributed by their parts. */
    fun spendByHead(txs: List<TxRec>): Map<Long?, Long> {
        val m = HashMap<Long?, Long>()
        for (t in spendingOnly(txs)) {
            val sign = if (t.type == TxType.REFUND) -1 else 1
            if (t.splits.isNotEmpty()) t.splits.forEach { m.merge(it.categoryId, sign * it.amountMinor, Long::plus) }
            else m.merge(t.categoryId, sign * t.amountMinor, Long::plus)
        }
        return m
    }

    fun topPayees(txs: List<TxRec>, n: Int = 10): List<Pair<String, Long>> =
        spendingOnly(txs).groupBy(::payeeKey).mapValues { e -> e.value.sumOf { signed(it) } }
            .toList().sortedByDescending { it.second }.take(n)

    fun largest(txs: List<TxRec>, n: Int = 10): List<TxRec> =
        txs.filter { it.type == TxType.EXPENSE }.sortedByDescending { it.amountMinor }.take(n)

    /** Returns fixed, variable, unspecified. */
    fun fixedVsVariable(txs: List<TxRec>): Triple<Long, Long, Long> {
        val s = spendingOnly(txs)
        return Triple(
            s.filter { it.fixedOrVariable == FixedOrVariable.FIXED }.sumOf(::signed),
            s.filter { it.fixedOrVariable == FixedOrVariable.VARIABLE }.sumOf(::signed),
            s.filter { it.fixedOrVariable == null }.sumOf(::signed),
        )
    }

    /** Key null = not tagged. Savings can also come from INCOME-less "saving" tags on expenses. */
    fun needWantSaving(txs: List<TxRec>): Map<NeedWantSaving?, Long> =
        spendingOnly(txs).groupBy { it.needWantSaving }.mapValues { e -> e.value.sumOf(::signed) }

    fun channelBreakdown(txs: List<TxRec>): Map<Channel?, Long> =
        spendingOnly(txs).groupBy { it.channel }.mapValues { e -> e.value.sumOf(::signed) }

    fun dailyTrend(txs: List<TxRec>, p: Period, zone: ZoneId): List<Pair<LocalDate, Long>> {
        val byDay = spendingOnly(txs).groupBy { date(it, zone) }.mapValues { e -> e.value.sumOf(::signed) }
        return generateSequence(p.start) { it.plusDays(1) }.takeWhile { it.isBefore(p.endExclusive) }
            .map { it to (byDay[it] ?: 0L) }.toList()
    }

    /** Weeks start on Monday; the first/last bucket may be partial. */
    fun weeklyTrend(txs: List<TxRec>, p: Period, zone: ZoneId): List<Pair<LocalDate, Long>> {
        val daily = dailyTrend(txs, p, zone)
        return daily.groupBy { it.first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            .map { (wk, v) -> wk to v.sumOf { it.second } }.sortedBy { it.first }
    }

    /** Payees visited often for small amounts. */
    fun smallLeaks(txs: List<TxRec>, maxAmountMinor: Long, minVisits: Int = 3): List<LeakRec> =
        txs.filter { it.type == TxType.EXPENSE && it.amountMinor <= maxAmountMinor }
            .groupBy(::payeeKey).filter { it.value.size >= minVisits }
            .map { (k, v) -> LeakRec(k, v.size, v.sumOf { it.amountMinor }) }
            .sortedByDescending { it.totalMinor }

    /** Same payee (or card) in >= [minMonths] distinct months with similar amounts (within +-[tolerance] of the median). */
    fun recurring(all: List<TxRec>, zone: ZoneId, minMonths: Int = 3, tolerance: Double = 0.15): List<RecurringRec> =
        all.filter { it.type == TxType.EXPENSE }.groupBy(::payeeKey).mapNotNull { (k, v) ->
            val sorted = v.map { it.amountMinor }.sorted()
            val median = sorted[sorted.size / 2]
            val similar = v.filter { abs(it.amountMinor - median) <= median * tolerance }
            val months = similar.map { YearMonth.from(date(it, zone)) }.distinct().size
            if (months >= minMonths) RecurringRec(k, median, months) else null
        }.sortedByDescending { it.typicalMinor }

    /** Heads whose current spending exceeds [factor] x the average of the given earlier periods. */
    fun spikes(current: Map<Long?, Long>, earlier: List<Map<Long?, Long>>, factor: Double = 1.5): List<SpikeRec> {
        if (earlier.isEmpty()) return emptyList()
        return current.mapNotNull { (head, cur) ->
            val avg = earlier.sumOf { it[head] ?: 0L } / earlier.size
            if (avg > 0 && cur > avg * factor) SpikeRec(head, cur, avg) else null
        }.sortedByDescending { it.currentMinor - it.averageMinor }
    }

    /** Two near-identical expenses (same amount and payee/card) within 24 hours. */
    fun duplicates(txs: List<TxRec>): List<DuplicateRec> {
        val out = ArrayList<DuplicateRec>()
        val groups = txs.filter { it.type == TxType.EXPENSE }.groupBy { Triple(it.amountMinor, payeeKey(it), it.accountHint) }
        for (g in groups.values) {
            val s = g.sortedBy { it.dateMillis }
            for (i in 1 until s.size) if (s[i].dateMillis - s[i - 1].dateMillis <= DAY_MS) out += DuplicateRec(s[i - 1].id, s[i].id)
        }
        return out
    }

    /**
     * Walks transactions that carry an available balance in time order; if the balance change does not equal the
     * recorded movement, an SMS was probably missed. Own transfers are treated as debits (direction unknown).
     */
    fun balanceGaps(txs: List<TxRec>): List<GapRec> {
        val withBal = txs.filter { it.balanceAfterMinor != null }.sortedBy { it.dateMillis }
        val gaps = ArrayList<GapRec>()
        for (i in 1 until withBal.size) {
            val prev = withBal[i - 1].balanceAfterMinor!!
            val cur = withBal[i]
            val expected = if (cur.type == TxType.INCOME || cur.type == TxType.REFUND) prev + cur.amountMinor else prev - cur.amountMinor
            if (expected != cur.balanceAfterMinor) gaps += GapRec(cur.id, expected, cur.balanceAfterMinor!!)
        }
        return gaps
    }

    fun reconcile(opening: Long, txs: List<TxRec>): Reconciliation = Reconciliation(
        opening,
        txs.filter { it.type == TxType.INCOME || it.type == TxType.REFUND }.sumOf { it.amountMinor },
        txs.filter { it.type == TxType.EXPENSE || it.type == TxType.OWN_TRANSFER }.sumOf { it.amountMinor },
    )

    /** Average monthly spend per head over the given earlier periods (rounded to whole currency units). */
    fun suggestBudgets(earlier: List<Map<Long?, Long>>): Map<Long, Long> {
        if (earlier.isEmpty()) return emptyMap()
        return earlier.flatMap { it.keys }.filterNotNull().distinct().associateWith { h ->
            val avg = earlier.sumOf { it[h] ?: 0L } / earlier.size
            (avg + 50) / 100 * 100
        }.filterValues { it > 0 }
    }

    private const val DAY_MS = 24 * 60 * 60 * 1000L
}
