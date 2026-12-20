package com.kharcha.tracker.notify

import com.kharcha.tracker.data.Categorizer
import javax.inject.Inject
import javax.inject.Singleton

/** What happens after a new SMS has been saved: auto-categorize, then notify. */
@Singleton
class TxFlow @Inject constructor(
    private val categorizer: Categorizer,
    private val notifier: TxNotifier,
    private val budgetAlerts: BudgetAlerts,
) {
    /** [notify] is false for history imports so old messages don't spam notifications. */
    suspend fun onSaved(txId: Long, parsed: Boolean, notify: Boolean) {
        if (!parsed) {
            if (notify) notifier.notifyUnparsed(txId)
            return
        }
        val applied = categorizer.autoCategorize(txId)
        if (applied) budgetAlerts.check()
        if (!notify) return
        if (applied) notifier.showCategorized(txId) else notifier.notifyPending(txId)
    }
}
