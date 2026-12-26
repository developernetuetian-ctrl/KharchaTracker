package com.kharcha.tracker.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kharcha.parser.Channel
import com.kharcha.parser.Direction
import com.kharcha.parser.FixedOrVariable
import com.kharcha.parser.NeedWantSaving
import com.kharcha.parser.TxType

enum class TxStatus { PENDING, CATEGORIZED, UNPARSED }
enum class CategoryKind { EXPENSE, OWN_TRANSFER, INCOME }

/** Money is stored as integer minor units (paisa). Times are epoch millis. */

@Entity(tableName = "raw_sms", indices = [Index("hash", unique = true), Index("senderKey")])
data class RawSmsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val senderKey: String,
    val body: String,
    val receivedAt: Long,
    val hash: String,
    val source: String, // LIVE | IMPORT | MANUAL_TEST
    val createdAt: Long,
)

@Entity(tableName = "sender_configs", indices = [Index("senderKey", unique = true)])
data class SenderConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderId: String,
    val senderKey: String,
    val parserId: String,
    val enabled: Boolean = true,
)

@Entity(tableName = "parser_rules")
data class ParserRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parserId: String,
    val name: String,
    val channel: Channel,
    val defaultDirection: Direction,
    val regex: String,
    val priority: Int = 0,
    val fixedPayee: String? = null,
    val enabled: Boolean = true,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorArgb: Long,
    val icon: String,
    val sortOrder: Int,
    val kind: CategoryKind = CategoryKind.EXPENSE,
    val archived: Boolean = false,
)

@Entity(
    tableName = "sub_categories",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("categoryId")],
)
data class SubCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val name: String,
    val sortOrder: Int,
    val archived: Boolean = false,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [ForeignKey(RawSmsEntity::class, ["id"], ["rawSmsId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("rawSmsId", unique = true), Index("dateTime"), Index("status"), Index("categoryId")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val currency: String,
    val type: TxType,
    val dateTime: Long,
    val payee: String?,
    val channel: Channel?,
    val reference: String?,
    val accountHint: String?,
    val beneficiaryAccount: String?,
    val balanceAfterMinor: Long?,
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val fixedOrVariable: FixedOrVariable? = null,
    val needWantSaving: NeedWantSaving? = null,
    val note: String? = null,
    val status: TxStatus,
    val rawSmsId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "splits",
    foreignKeys = [ForeignKey(TransactionEntity::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("transactionId")],
)
data class SplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val amountMinor: Long,
    val categoryId: Long?,
    val subCategoryId: Long?,
    val note: String? = null,
)

@Entity(tableName = "tags", indices = [Index("name", unique = true)])
data class TagEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transactionId", "tagId"],
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class TransactionTagCrossRef(val transactionId: Long, val tagId: Long)

@Entity(tableName = "rules", indices = [Index("priority")])
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val priority: Int = 0,
    val enabled: Boolean = true,
    // match fields (all non-null fields must match)
    val payeeContains: String? = null,
    val payeeEquals: String? = null,
    val beneficiaryAccount: String? = null,
    val accountHint: String? = null, // card last-4 (added in DB v2)
    val channel: Channel? = null,
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null,
    val bodyKeyword: String? = null,
    // actions
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val setType: TxType? = null,
    val fixedOrVariable: FixedOrVariable? = null,
    val needWantSaving: NeedWantSaving? = null,
)

@Entity(tableName = "beneficiaries", indices = [Index("account")])
data class BeneficiaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val account: String,
    val defaultCategoryId: Long? = null,
    val defaultSubCategoryId: Long? = null,
    val defaultType: TxType? = null,
)

/** A cash "wallet" opened from an ATM withdrawal; entries log what the cash was spent on (breakdown only, not double-counted). */
@Entity(tableName = "cash_wallets")
data class CashWalletEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val openedAt: Long,
    val initialMinor: Long,
    val sourceTxId: Long?,
    val closed: Boolean,
)

@Entity(
    tableName = "cash_entries",
    foreignKeys = [ForeignKey(CashWalletEntity::class, ["id"], ["walletId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("walletId")],
)
data class CashEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val walletId: Long,
    val amountMinor: Long,
    val dateTime: Long,
    val description: String,
    val categoryId: Long?,
    val subCategoryId: Long?,
)

@Entity(tableName = "budgets", indices = [Index("categoryId", unique = true)])
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val monthlyLimitMinor: Long,
)

@Entity(tableName = "scheduled_expenses")
data class ScheduledExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val currency: String = "PKR",
    val categoryId: Long?,
    val note: String?,
    val scheduledAt: Long, // epoch millis
    val notified: Boolean = false,
    val isMonthly: Boolean = false,
    val iconKey: String? = null, // widget icon chosen by the user; null = follow the category icon
)
