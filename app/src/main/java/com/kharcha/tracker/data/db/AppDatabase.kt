package com.kharcha.tracker.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    version = 6,
    exportSchema = true,
    entities = [
        RawSmsEntity::class, SenderConfigEntity::class, ParserRuleEntity::class,
        CategoryEntity::class, SubCategoryEntity::class, TransactionEntity::class,
        SplitEntity::class, TagEntity::class, TransactionTagCrossRef::class,
        RuleEntity::class, BeneficiaryEntity::class, BudgetEntity::class,
        CashWalletEntity::class, CashEntryEntity::class, ScheduledExpenseEntity::class,
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun rawSmsDao(): RawSmsDao
    abstract fun senderConfigDao(): SenderConfigDao
    abstract fun parserRuleDao(): ParserRuleDao
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ruleDao(): RuleDao
    abstract fun beneficiaryDao(): BeneficiaryDao
    abstract fun splitDao(): SplitDao
    abstract fun tagDao(): TagDao
    abstract fun budgetDao(): BudgetDao
    abstract fun cashDao(): CashDao
    abstract fun scheduledExpenseDao(): ScheduledExpenseDao
}

/** Add `Migration(from, to)` objects here when bumping the version; never use destructive fallback. */
object Migrations {
    private val V1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE rules ADD COLUMN accountHint TEXT")
        }
    }
    private val V2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `cash_wallets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `openedAt` INTEGER NOT NULL, `initialMinor` INTEGER NOT NULL, `sourceTxId` INTEGER, `closed` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `cash_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `walletId` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, `dateTime` INTEGER NOT NULL, `description` TEXT NOT NULL, `categoryId` INTEGER, `subCategoryId` INTEGER, FOREIGN KEY(`walletId`) REFERENCES `cash_wallets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_entries_walletId` ON `cash_entries` (`walletId`)")
        }
    }
    private val V3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `scheduled_expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `categoryId` INTEGER, `note` TEXT, `scheduledAt` INTEGER NOT NULL, `notified` INTEGER NOT NULL)")
        }
    }
    private val V4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE scheduled_expenses ADD COLUMN isMonthly INTEGER NOT NULL DEFAULT 0")
        }
    }
    private val V5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE scheduled_expenses ADD COLUMN iconKey TEXT")
        }
    }
    val ALL: Array<Migration> = arrayOf(V1_2, V2_3, V3_4, V4_5, V5_6)
}
