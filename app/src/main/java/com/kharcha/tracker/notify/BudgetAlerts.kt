package com.kharcha.tracker.notify

import com.kharcha.parser.Analytics
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.Records
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.util.Money
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Notifies once per period when a head reaches 80% and again at 100% of its monthly budget. */
@Singleton
class BudgetAlerts @Inject constructor(
    private val db: AppDatabase,
    private val records: Records,
    private val prefs: AppPrefs,
    private val notifier: TxNotifier,
) {
    suspend fun check() {
        val budgets = db.budgetDao().all()
        if (budgets.isEmpty()) return
        val zone = ZoneId.systemDefault()
        val period = prefs.currentPeriod()
        val spent = Analytics.spendByHead(records.snapshot().filter { period.contains(Analytics.date(it, zone)) })
        for (b in budgets) {
            if (b.monthlyLimitMinor <= 0) continue
            val s = spent[b.categoryId] ?: 0L
            val pct = s * 100 / b.monthlyLimitMinor
            val name = db.categoryDao().get(b.categoryId)?.name ?: continue
            val level = when {
                pct >= 100 && !prefs.alertSent(period.start, b.categoryId, 100) -> 100
                pct in 80..99 && !prefs.alertSent(period.start, b.categoryId, 80) -> 80
                else -> continue
            }
            prefs.markAlertSent(period.start, b.categoryId, level)
            if (level == 100) prefs.markAlertSent(period.start, b.categoryId, 80)
            notifier.notifyBudget(
                1_000_000 + b.categoryId.toInt() * 10 + (if (level == 100) 1 else 0),
                if (level == 100) "$name budget exceeded" else "$name budget at 80%",
                "${Money.format(s)} of ${Money.format(b.monthlyLimitMinor)} spent this period",
            )
        }
    }
}
