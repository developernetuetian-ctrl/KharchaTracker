package com.kharcha.tracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.ManualChoice
import com.kharcha.tracker.data.SplitPart
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.notify.TxNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CategorizeViewModel @Inject constructor(
    private val db: AppDatabase,
    private val categorizer: Categorizer,
    private val notifier: TxNotifier,
    private val budgetAlerts: com.kharcha.tracker.notify.BudgetAlerts,
) : ViewModel() {
    val heads = db.categoryDao().observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val subs = db.categoryDao().observeSubs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _tx = MutableStateFlow<TxWithRaw?>(null)
    val tx: StateFlow<TxWithRaw?> = _tx
    private val _tags = MutableStateFlow<List<String>>(emptyList())
    val existingTags: StateFlow<List<String>> = _tags

    fun load(id: Long) = viewModelScope.launch {
        _tx.value = db.transactionDao().getWithRaw(id)
        _tags.value = db.tagDao().namesFor(id)
    }

    fun save(txId: Long, choice: ManualChoice, done: () -> Unit) = viewModelScope.launch {
        categorizer.applyManual(txId, choice)
        budgetAlerts.check()
        notifier.showCategorized(txId)
        done()
    }

    fun saveSplit(txId: Long, parts: List<SplitPart>, note: String, tags: List<String>, done: () -> Unit) = viewModelScope.launch {
        categorizer.saveSplits(txId, parts, note, tags)
        budgetAlerts.check()
        notifier.showCategorized(txId)
        done()
    }
}
