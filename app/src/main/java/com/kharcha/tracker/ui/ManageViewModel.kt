package com.kharcha.tracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.BeneficiaryEntity
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.RuleEntity
import com.kharcha.tracker.data.db.SubCategoryEntity
import com.kharcha.tracker.data.db.TxWithRaw
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ManageViewModel @Inject constructor(
    private val db: AppDatabase,
    private val categorizer: Categorizer,
) : ViewModel() {
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(init: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val rules = db.ruleDao().observeAll().state(emptyList())
    val beneficiaries = db.beneficiaryDao().observeAll().state(emptyList())
    val heads = db.categoryDao().observeAll().state(emptyList())
    val subs = db.categoryDao().observeSubs().state(emptyList())

    // ---- rules ----
    fun saveRule(rule: RuleEntity, applyPast: Boolean, includeCategorized: Boolean, done: (Int) -> Unit) = viewModelScope.launch {
        val id = if (rule.id == 0L) db.ruleDao().insert(rule) else { db.ruleDao().update(rule); rule.id }
        val n = if (applyPast) categorizer.applyToPast(rule.copy(id = id), includeCategorized) else 0
        done(n)
    }

    fun setRuleEnabled(r: RuleEntity, enabled: Boolean) = viewModelScope.launch { db.ruleDao().update(r.copy(enabled = enabled)) }
    fun deleteRule(r: RuleEntity) = viewModelScope.launch { db.ruleDao().delete(r) }
    fun testRule(r: RuleEntity, result: (List<TxWithRaw>) -> Unit) = viewModelScope.launch { result(categorizer.testRule(r)) }

    // ---- beneficiaries ----
    fun addBeneficiary(b: BeneficiaryEntity) = viewModelScope.launch { db.beneficiaryDao().insert(b) }
    fun deleteBeneficiary(b: BeneficiaryEntity) = viewModelScope.launch { db.beneficiaryDao().delete(b) }

    // ---- heads ----
    fun addHead(name: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        db.categoryDao().insertCategory(
            CategoryEntity(name = name.trim(), colorArgb = 0xFF9E9E9E, icon = "category", sortOrder = db.categoryDao().nextSort())
        )
    }

    fun renameHead(c: CategoryEntity, name: String) = viewModelScope.launch { if (name.isNotBlank()) db.categoryDao().updateCategory(c.copy(name = name.trim())) }
    fun setArchived(c: CategoryEntity, archived: Boolean) = viewModelScope.launch { db.categoryDao().updateCategory(c.copy(archived = archived)) }

    /** Swaps sort order with the neighbour above (-1) or below (+1). */
    fun move(c: CategoryEntity, delta: Int) = viewModelScope.launch {
        val list = heads.value
        val i = list.indexOfFirst { it.id == c.id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@launch
        db.categoryDao().updateCategory(list[i].copy(sortOrder = list[j].sortOrder))
        db.categoryDao().updateCategory(list[j].copy(sortOrder = list[i].sortOrder))
    }

    fun addSub(headId: Long, name: String) = viewModelScope.launch {
        if (name.isNotBlank()) db.categoryDao().insertSub(SubCategoryEntity(categoryId = headId, name = name.trim(), sortOrder = subs.value.count { it.categoryId == headId }))
    }
}
