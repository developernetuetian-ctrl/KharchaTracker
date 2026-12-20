package com.kharcha.tracker.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.ManualChoice
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Handles the one-tap head buttons on the "needs categorizing" notification. */
@AndroidEntryPoint
class NotifActionReceiver : BroadcastReceiver() {
    @Inject lateinit var categorizer: Categorizer
    @Inject lateinit var notifier: TxNotifier
    @Inject lateinit var budgetAlerts: BudgetAlerts

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CATEGORIZE) return
        val txId = intent.getLongExtra(TxNotifier.EXTRA_TX, -1)
        val catId = intent.getLongExtra(TxNotifier.EXTRA_CAT, -1)
        if (txId < 0 || catId < 0) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                categorizer.applyManual(txId, ManualChoice(categoryId = catId))
                budgetAlerts.check()
                notifier.showCategorized(txId) // replaces the alert with a quiet confirmation + "Change"
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_CATEGORIZE = "com.kharcha.tracker.CATEGORIZE"
    }
}
