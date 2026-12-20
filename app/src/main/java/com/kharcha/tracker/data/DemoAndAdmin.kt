package com.kharcha.tracker.data

import android.app.NotificationManager
import android.content.Context
import com.kharcha.parser.Channel
import com.kharcha.parser.FixedOrVariable
import com.kharcha.parser.NeedWantSaving
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.TagEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TransactionTagCrossRef
import com.kharcha.tracker.data.db.TxStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** Clearly-marked demo data: every row carries the tag "demo" and a "[demo]" note. */
@Singleton
class DemoSeeder @Inject constructor(private val db: AppDatabase) {
    private data class P(val head: String, val payee: String, val min: Int, val max: Int, val perMonth: Int, val fixed: Boolean = false, val nws: NeedWantSaving = NeedWantSaving.NEED)

    private val plan = listOf(
        P("Groceries", "Imtiaz Super Market", 3000, 15000, 4),
        P("Groceries", "Milk Vendor", 900, 1100, 4, true),
        P("Utilities", "Lahore Electric Supply Company", 9000, 14000, 1, true),
        P("Utilities", "Sui Northern Gas", 1500, 3500, 1),
        P("Education", "City School Fees", 24000, 24000, 1, true),
        P("Transport", "Shell Petrol Pump", 3000, 6000, 3),
        P("Family & Personal", "Zeri And Meri", 1500, 8000, 2, nws = NeedWantSaving.WANT),
        P("Entertainment & Subscriptions", "Netflix", 1500, 1500, 1, true, NeedWantSaving.WANT),
        P("Health", "Naheed Chemist", 500, 4000, 2),
        P("Mobile & Online", "Tea Stall", 150, 400, 12, nws = NeedWantSaving.WANT),
        P("Household Expenses (Cash)", "ATM Cash Withdrawal", 10000, 20000, 2),
    )

    suspend fun seed(): Int {
        val heads = db.categoryDao().active().associateBy { it.name }
        val zone = ZoneId.systemDefault()
        val rnd = Random(42)
        val rows = ArrayList<TransactionEntity>()
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        for (monthsBack in 0..3) {
            val monthStart = today.withDayOfMonth(1).minusMonths(monthsBack.toLong())
            val lastDay = if (monthsBack == 0) today.dayOfMonth else monthStart.lengthOfMonth()
            for (p in plan) {
                val head = heads[p.head] ?: continue
                repeat(p.perMonth) {
                    val day = rnd.nextInt(1, lastDay + 1)
                    val amount = (p.min + rnd.nextInt(p.max - p.min + 1)).toLong() * 100
                    rows += demoTx(amount, monthStart.withDayOfMonth(day), p, head.id, zone, now)
                }
            }
            // a spike: extra groceries in the latest month, one near-duplicate, one salary
            if (monthsBack == 0) {
                heads["Groceries"]?.let { rows += demoTx(43_936_00, today, P("Groceries", "Imtiaz Super Market", 0, 0, 1), it.id, zone, now) }
                heads["Utilities"]?.let { rows += demoTx(1_234_00, today, P("Utilities", "Sui Northern Gas", 0, 0, 1), it.id, zone, now); rows += demoTx(1_234_00, today, P("Utilities", "Sui Northern Gas", 0, 0, 1), it.id, zone, now) }
            }
            rows += TransactionEntity(
                amountMinor = 250_000_00, currency = "PKR", type = TxType.INCOME,
                dateTime = monthStart.withDayOfMonth(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
                payee = "Salary", channel = Channel.IBFT, reference = null, accountHint = null, beneficiaryAccount = null,
                balanceAfterMinor = null, status = TxStatus.CATEGORIZED, note = "[demo]", rawSmsId = null, createdAt = now, updatedAt = now,
            )
        }
        // one pending item so the inbox is not empty
        rows += TransactionEntity(
            amountMinor = 1_581_00, currency = "PKR", type = TxType.EXPENSE, dateTime = now, payee = null, channel = Channel.CARD,
            reference = null, accountHint = "4702", beneficiaryAccount = null, balanceAfterMinor = null, status = TxStatus.PENDING,
            note = "[demo]", rawSmsId = null, createdAt = now, updatedAt = now,
        )
        val ids = db.transactionDao().insertAll(rows)
        val tagId = db.tagDao().findByName(TAG)?.id ?: db.tagDao().insertTag(TagEntity(name = TAG))
        ids.forEach { db.tagDao().insertRef(TransactionTagCrossRef(it, tagId)) }
        return rows.size
    }

    private fun demoTx(amount: Long, date: LocalDate, p: P, headId: Long, zone: ZoneId, now: Long) = TransactionEntity(
        amountMinor = amount, currency = "PKR", type = TxType.EXPENSE,
        dateTime = date.atTime(12 + (amount % 6).toInt(), 0).atZone(zone).toInstant().toEpochMilli(),
        payee = p.payee, channel = if (p.payee.startsWith("ATM")) Channel.ATM else Channel.CARD, reference = null,
        accountHint = "4702", beneficiaryAccount = null, balanceAfterMinor = null, categoryId = headId,
        fixedOrVariable = if (p.fixed) FixedOrVariable.FIXED else FixedOrVariable.VARIABLE, needWantSaving = p.nws,
        note = "[demo]", status = TxStatus.CATEGORIZED, rawSmsId = null, createdAt = now, updatedAt = now,
    )

    suspend fun remove() = db.transactionDao().deleteByTag(TAG)

    private companion object { const val TAG = "demo" }
}

@Singleton
class DataAdmin @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val seeder: DefaultsSeeder,
    private val prefs: AppPrefs,
) {
    /** "Delete all data": every table, settings, and notifications. Default heads are re-created. */
    suspend fun deleteEverything() {
        db.clearAllTables()
        prefs.clearAll()
        ctx.getSystemService(NotificationManager::class.java).cancelAll()
        seeder.seedIfEmpty()
    }
}
