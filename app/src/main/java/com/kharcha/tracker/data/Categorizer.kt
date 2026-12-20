package com.kharcha.tracker.data

import androidx.room.withTransaction
import com.kharcha.parser.FixedOrVariable
import com.kharcha.parser.NeedWantSaving
import com.kharcha.parser.RuleActions
import com.kharcha.parser.RuleEngine
import com.kharcha.parser.RuleSpec
import com.kharcha.parser.TxFacts
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.CategoryKind
import com.kharcha.tracker.data.db.RuleEntity
import com.kharcha.tracker.data.db.SplitEntity
import com.kharcha.tracker.data.db.TagEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TransactionTagCrossRef
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.util.Money
import javax.inject.Inject
import javax.inject.Singleton

fun RuleEntity.toSpec() = RuleSpec(
    id = id, priority = priority, enabled = enabled, payeeContains = payeeContains, payeeEquals = payeeEquals,
    beneficiaryAccount = beneficiaryAccount, accountHint = accountHint, channel = channel,
    minAmountMinor = minAmountMinor, maxAmountMinor = maxAmountMinor, bodyKeyword = bodyKeyword,
    actions = RuleActions(categoryId, subCategoryId, setType, fixedOrVariable, needWantSaving),
)

fun TxWithRaw.facts() = TxFacts(tx.payee, tx.beneficiaryAccount, tx.accountHint, tx.channel, tx.amountMinor, raw?.body)

data class ManualChoice(
    val categoryId: Long?,
    val subCategoryId: Long? = null,
    val type: TxType? = null,
    val fixedOrVariable: FixedOrVariable? = null,
    val needWantSaving: NeedWantSaving? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val alwaysRule: Boolean = false,
)

data class SplitPart(val amountMinor: Long, val categoryId: Long?, val subCategoryId: Long?, val note: String? = null)

@Singleton
class Categorizer @Inject constructor(private val db: AppDatabase) {

    /** Rules by priority, then beneficiary-book entries as lowest-priority account rules. */
    private suspend fun specs(): List<RuleSpec> {
        val rules = db.ruleDao().all().map { it.toSpec() }
        val bens = db.beneficiaryDao().all().map {
            RuleSpec(
                id = -it.id, priority = -1000, beneficiaryAccount = it.account,
                actions = RuleActions(it.defaultCategoryId, it.defaultSubCategoryId, it.defaultType),
            )
        }
        return rules + bens
    }

    private fun apply(tx: TransactionEntity, a: RuleActions): TransactionEntity {
        val resolves = a.categoryId != null || a.setType != null
        return tx.copy(
            categoryId = a.categoryId ?: tx.categoryId,
            subCategoryId = if (a.categoryId != null) a.subCategoryId else tx.subCategoryId,
            type = a.setType ?: tx.type,
            fixedOrVariable = a.fixedOrVariable ?: tx.fixedOrVariable,
            needWantSaving = a.needWantSaving ?: tx.needWantSaving,
            status = if (resolves) TxStatus.CATEGORIZED else tx.status,
            updatedAt = System.currentTimeMillis(),
        )
    }

    /** Applies the best matching rule to a pending transaction. True if it was categorized. */
    suspend fun autoCategorize(txId: Long): Boolean {
        val row = db.transactionDao().getWithRaw(txId) ?: return false
        if (row.tx.status != TxStatus.PENDING) return false
        val match = RuleEngine.firstMatch(specs(), row.facts()) ?: return false
        val updated = apply(row.tx, match.actions)
        db.transactionDao().update(updated)
        return updated.status == TxStatus.CATEGORIZED
    }

    suspend fun testRule(rule: RuleEntity): List<TxWithRaw> {
        val spec = rule.toSpec().copy(enabled = true)
        return db.transactionDao().allParsedWithRaw().filter { RuleEngine.matches(spec, it.facts()) }
    }

    /** Re-applies a rule to past transactions. Returns how many were changed. */
    suspend fun applyToPast(rule: RuleEntity, includeCategorized: Boolean): Int {
        val matches = testRule(rule).filter { includeCategorized || it.tx.status == TxStatus.PENDING }
        db.withTransaction { matches.forEach { db.transactionDao().update(apply(it.tx, rule.toSpec().actions)) } }
        return matches.size
    }

    suspend fun applyManual(txId: Long, c: ManualChoice) = db.withTransaction {
        val tx = db.transactionDao().getWithRaw(txId)?.tx ?: return@withTransaction
        val type = c.type ?: tx.type
        db.transactionDao().update(
            tx.copy(
                categoryId = c.categoryId, subCategoryId = c.subCategoryId, type = type,
                fixedOrVariable = c.fixedOrVariable ?: tx.fixedOrVariable,
                needWantSaving = c.needWantSaving ?: tx.needWantSaving,
                note = c.note?.takeIf { it.isNotBlank() } ?: tx.note,
                status = TxStatus.CATEGORIZED, updatedAt = System.currentTimeMillis(),
            )
        )
        setTags(txId, c.tags)
        db.splitDao().deleteFor(txId)
        if (c.alwaysRule) createRuleFrom(tx, c)
    }

    suspend fun saveSplits(txId: Long, parts: List<SplitPart>, note: String?, tags: List<String>) = db.withTransaction {
        val tx = db.transactionDao().getWithRaw(txId)?.tx ?: return@withTransaction
        db.splitDao().deleteFor(txId)
        db.splitDao().insertAll(parts.map { SplitEntity(transactionId = txId, amountMinor = it.amountMinor, categoryId = it.categoryId, subCategoryId = it.subCategoryId, note = it.note) })
        db.transactionDao().update(
            tx.copy(categoryId = null, subCategoryId = null, note = note?.takeIf { it.isNotBlank() } ?: tx.note,
                status = TxStatus.CATEGORIZED, updatedAt = System.currentTimeMillis())
        )
        setTags(txId, tags)
    }

    private suspend fun setTags(txId: Long, names: List<String>) {
        val dao = db.tagDao()
        dao.deleteRefs(txId)
        names.map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.forEach { n ->
            val id = dao.findByName(n)?.id ?: dao.insertTag(TagEntity(name = n))
            dao.insertRef(TransactionTagCrossRef(txId, id))
        }
    }

    /**
     * Payee known -> match the payee. Payee-less SMS (card "ending with" messages) -> match the
     * card last-4 plus the exact amount, so a recurring fixed amount is learned but other amounts are not.
     */
    private suspend fun createRuleFrom(tx: TransactionEntity, c: ManualChoice) {
        val payee = tx.payee?.takeIf { it.isNotBlank() }
        val byAmount = payee == null
        val rule = RuleEntity(
            priority = 10,
            payeeEquals = payee,
            accountHint = if (byAmount) tx.accountHint else null,
            beneficiaryAccount = if (byAmount && tx.accountHint == null) tx.beneficiaryAccount else null,
            minAmountMinor = if (byAmount) tx.amountMinor else null,
            maxAmountMinor = if (byAmount) tx.amountMinor else null,
            categoryId = c.categoryId, subCategoryId = c.subCategoryId,
            setType = c.type?.takeIf { it != TxType.EXPENSE },
            fixedOrVariable = c.fixedOrVariable, needWantSaving = c.needWantSaving,
        )
        val existing = db.ruleDao().all().firstOrNull {
            it.payeeEquals == rule.payeeEquals && it.accountHint == rule.accountHint &&
                it.minAmountMinor == rule.minAmountMinor && it.maxAmountMinor == rule.maxAmountMinor &&
                it.beneficiaryAccount == rule.beneficiaryAccount
        }
        if (existing != null) db.ruleDao().update(rule.copy(id = existing.id, priority = existing.priority))
        else db.ruleDao().insert(rule)
    }

    /** Top-N most used expense heads; padded with the first heads so a fresh install still has buttons. */
    suspend fun topHeads(n: Int): List<CategoryEntity> {
        val dao = db.categoryDao()
        val used = db.transactionDao().topCategoryIds(n).mapNotNull { dao.get(it) }.filter { !it.archived && it.kind == CategoryKind.EXPENSE }
        val fill = dao.active().filter { it.kind == CategoryKind.EXPENSE && used.none { u -> u.id == it.id } }
        return (used + fill).take(n)
    }

    suspend fun path(tx: TransactionEntity): String = when {
        tx.type == TxType.OWN_TRANSFER -> "Own Transfer"
        tx.categoryId == null -> if (tx.type == TxType.INCOME) "Income" else "Split / uncategorized"
        else -> {
            val head = db.categoryDao().get(tx.categoryId)?.name ?: "?"
            val sub = tx.subCategoryId?.let { db.categoryDao().getSub(it)?.name }
            if (sub != null) "$head > $sub" else head
        }
    }

    companion object {
        /** Label for the "Always categorize ..." checkbox. */
        fun ruleLabel(tx: TransactionEntity): String =
            tx.payee?.takeIf { it.isNotBlank() }
                ?: listOfNotNull(tx.accountHint?.let { "card ••$it" }, Money.format(tx.amountMinor, tx.currency)).joinToString(" at ")
    }
}
