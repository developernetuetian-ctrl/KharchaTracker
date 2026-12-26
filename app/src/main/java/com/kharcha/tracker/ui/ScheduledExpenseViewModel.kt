package com.kharcha.tracker.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.ScheduledExpenseEntity
import com.kharcha.tracker.widget.ExpenseWidget
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ScheduledExpenseViewModel @Inject constructor(
    private val db: AppDatabase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val pending = db.scheduledExpenseDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val heads = db.categoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun schedule(amountMinor: Long, categoryId: Long?, note: String?, scheduledAt: Long, isMonthly: Boolean = false, notified: Boolean = false, id: Long = 0, iconKey: String? = null) {
        viewModelScope.launch {
            val entity = ScheduledExpenseEntity(
                id = id,
                amountMinor = amountMinor,
                categoryId = categoryId,
                note = note,
                scheduledAt = scheduledAt,
                isMonthly = isMonthly,
                notified = notified,
                iconKey = iconKey
            )
            if (id == 0L) {
                db.scheduledExpenseDao().insert(entity)
            } else {
                db.scheduledExpenseDao().update(entity)
            }
            updateWidget()
        }
    }

    fun markUnpaid(se: ScheduledExpenseEntity) {
        viewModelScope.launch {
            db.scheduledExpenseDao().update(se.copy(notified = false))
            updateWidget()
        }
    }

    fun delete(se: ScheduledExpenseEntity) {
        viewModelScope.launch {
            db.scheduledExpenseDao().delete(se)
            updateWidget()
        }
    }

    fun markPaid(se: ScheduledExpenseEntity) {
        viewModelScope.launch {
            db.scheduledExpenseDao().update(se.copy(notified = true))
            updateWidget()
        }
    }

    private fun updateWidget() = ExpenseWidget.refresh(context)
}
