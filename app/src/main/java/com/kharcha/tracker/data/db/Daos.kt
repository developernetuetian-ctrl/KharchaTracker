package com.kharcha.tracker.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RawSmsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(raw: RawSmsEntity): Long

    @Query("SELECT COUNT(*) FROM raw_sms WHERE senderKey = :key AND body = :body AND receivedAt BETWEEN :from AND :to")
    suspend fun countNear(key: String, body: String, from: Long, to: Long): Int
}

@Dao
interface SenderConfigDao {
    @Query("SELECT * FROM sender_configs ORDER BY senderId")
    fun observeAll(): Flow<List<SenderConfigEntity>>

    @Query("SELECT * FROM sender_configs WHERE senderKey = :key LIMIT 1")
    suspend fun findByKey(key: String): SenderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(c: SenderConfigEntity): Long

    @Delete
    suspend fun delete(c: SenderConfigEntity)

    @Query("UPDATE sender_configs SET parserId = :parserId WHERE id = :id")
    suspend fun setParser(id: Long, parserId: String)
}

@Dao
interface ParserRuleDao {
    @Query("SELECT * FROM parser_rules WHERE parserId = :parserId AND enabled = 1")
    suspend fun forParser(parserId: String): List<ParserRuleEntity>

    @Insert
    suspend fun insert(r: ParserRuleEntity): Long
}

data class TxWithRaw(
    @Embedded val tx: TransactionEntity,
    @Relation(parentColumn = "rawSmsId", entityColumn = "id") val raw: RawSmsEntity?,
)

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(t: TransactionEntity): Long

    @Update
    suspend fun update(t: TransactionEntity)

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY dateTime DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TxWithRaw>>

    @Query("SELECT COUNT(*) FROM transactions WHERE status = :status")
    fun observeCount(status: TxStatus): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions WHERE status = 'PENDING'")
    suspend fun pendingCount(): Int

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getWithRaw(id: Long): TxWithRaw?

    @Delete
    suspend fun delete(t: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id IN (SELECT transactionId FROM transaction_tags x JOIN tags t ON t.id = x.tagId WHERE t.name = :tag)")
    suspend fun deleteByTag(tag: String)

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY dateTime DESC")
    fun observeAllWithRaw(): Flow<List<TxWithRaw>>

    @Transaction
    @Query("SELECT * FROM transactions WHERE status = 'UNPARSED'")
    suspend fun allUnparsedWithRaw(): List<TxWithRaw>

    @Query("SELECT * FROM transactions WHERE status != 'UNPARSED'")
    fun observeParsed(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE status != 'UNPARSED'")
    suspend fun parsed(): List<TransactionEntity>

    @Insert
    suspend fun insertAll(t: List<TransactionEntity>): List<Long>

    @Transaction
    @Query("SELECT * FROM transactions WHERE status != 'UNPARSED' ORDER BY dateTime DESC")
    suspend fun allParsedWithRaw(): List<TxWithRaw>

    /** Most-used heads among categorized transactions: feeds the notification quick buttons. */
    @Query("SELECT categoryId FROM transactions WHERE categoryId IS NOT NULL AND status = 'CATEGORIZED' GROUP BY categoryId ORDER BY COUNT(*) DESC LIMIT :limit")
    suspend fun topCategoryIds(limit: Int): List<Long>
}

@Dao
interface CategoryDao {
    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert
    suspend fun insertCategory(c: CategoryEntity): Long

    @Insert
    suspend fun insertSubCategories(s: List<SubCategoryEntity>)

    @Insert
    suspend fun insertSub(s: SubCategoryEntity): Long

    @Update
    suspend fun updateCategory(c: CategoryEntity)

    @Update
    suspend fun updateSub(s: SubCategoryEntity)

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY sortOrder")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY sortOrder")
    suspend fun active(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: Long): CategoryEntity?

    @Query("SELECT * FROM sub_categories WHERE archived = 0 ORDER BY sortOrder")
    fun observeSubs(): Flow<List<SubCategoryEntity>>

    @Query("SELECT * FROM sub_categories WHERE id = :id")
    suspend fun getSub(id: Long): SubCategoryEntity?

    @Query("SELECT * FROM categories")
    suspend fun observeAllOnce(): List<CategoryEntity>

    @Query("SELECT * FROM sub_categories")
    suspend fun allSubsOnce(): List<SubCategoryEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM categories")
    suspend fun nextSort(): Int
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY priority DESC, id")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules ORDER BY priority DESC, id")
    suspend fun all(): List<RuleEntity>

    @Insert
    suspend fun insert(r: RuleEntity): Long

    @Update
    suspend fun update(r: RuleEntity)

    @Delete
    suspend fun delete(r: RuleEntity)
}

@Dao
interface BeneficiaryDao {
    @Query("SELECT * FROM beneficiaries ORDER BY name")
    fun observeAll(): Flow<List<BeneficiaryEntity>>

    @Query("SELECT * FROM beneficiaries")
    suspend fun all(): List<BeneficiaryEntity>

    @Insert
    suspend fun insert(b: BeneficiaryEntity): Long

    @Delete
    suspend fun delete(b: BeneficiaryEntity)
}

@Dao
interface SplitDao {
    @Insert
    suspend fun insertAll(s: List<SplitEntity>)

    @Query("DELETE FROM splits WHERE transactionId = :txId")
    suspend fun deleteFor(txId: Long)

    @Query("SELECT * FROM splits WHERE transactionId = :txId")
    suspend fun forTx(txId: Long): List<SplitEntity>

    @Query("SELECT * FROM splits")
    fun observeAll(): Flow<List<SplitEntity>>

    @Query("SELECT * FROM splits")
    suspend fun all(): List<SplitEntity>
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun all(): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(b: BudgetEntity): Long

    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteFor(categoryId: Long)
}

@Dao
interface ScheduledExpenseDao {
    @Query("SELECT * FROM scheduled_expenses WHERE notified = 0 ORDER BY scheduledAt ASC")
    fun observePending(): Flow<List<ScheduledExpenseEntity>>

    @Query("SELECT * FROM scheduled_expenses ORDER BY scheduledAt ASC")
    fun observeAll(): Flow<List<ScheduledExpenseEntity>>

    @Query("SELECT * FROM scheduled_expenses WHERE notified = 0 ORDER BY scheduledAt ASC")
    suspend fun getPending(): List<ScheduledExpenseEntity>

    @Query("SELECT * FROM scheduled_expenses WHERE id = :id")
    suspend fun getById(id: Long): ScheduledExpenseEntity?

    @Query("SELECT * FROM scheduled_expenses WHERE scheduledAt <= :now AND notified = 0")
    suspend fun getDue(now: Long): List<ScheduledExpenseEntity>

    @Query("SELECT * FROM scheduled_expenses WHERE isMonthly = 1 AND notified = 1 AND scheduledAt <= :now")
    suspend fun getPaidMonthlyDue(now: Long): List<ScheduledExpenseEntity>

    @Query("UPDATE scheduled_expenses SET notified = 0 WHERE isMonthly = 1")
    suspend fun resetRecurringUnpaid()

    @Insert
    suspend fun insert(se: ScheduledExpenseEntity): Long

    @Update
    suspend fun update(se: ScheduledExpenseEntity)

    @Delete
    suspend fun delete(se: ScheduledExpenseEntity)
}

@Dao
interface CashDao {
    @Query("SELECT * FROM cash_wallets ORDER BY closed, openedAt DESC")
    fun observeWallets(): Flow<List<CashWalletEntity>>

    @Query("SELECT * FROM cash_entries ORDER BY dateTime DESC")
    fun observeEntries(): Flow<List<CashEntryEntity>>

    @Insert
    suspend fun insertWallet(w: CashWalletEntity): Long

    @Insert
    suspend fun insertEntry(e: CashEntryEntity): Long

    @Query("UPDATE cash_wallets SET closed = :closed WHERE id = :id")
    suspend fun setClosed(id: Long, closed: Boolean)

    @Delete
    suspend fun deleteEntry(e: CashEntryEntity)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert
    suspend fun insertTag(t: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRef(r: TransactionTagCrossRef)

    @Query("DELETE FROM transaction_tags WHERE transactionId = :txId")
    suspend fun deleteRefs(txId: Long)

    @Query("SELECT t.name FROM tags t JOIN transaction_tags x ON x.tagId = t.id WHERE x.transactionId = :txId ORDER BY t.name")
    suspend fun namesFor(txId: Long): List<String>
}

/** A paid monthly bill stays "paid" until its due date passes, then starts its next cycle unpaid. */
suspend fun ScheduledExpenseDao.rollPaidMonthly(now: Long = System.currentTimeMillis()) {
    val zone = java.time.ZoneId.systemDefault()
    val nowDt = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone)
    getPaidMonthlyDue(now).forEach { se ->
        val base = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(se.scheduledAt), zone)
        var k = 1L
        while (!base.plusMonths(k).isAfter(nowDt)) k++
        update(se.copy(scheduledAt = base.plusMonths(k).atZone(zone).toInstant().toEpochMilli(), notified = false))
    }
}
