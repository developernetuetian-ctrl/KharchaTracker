package com.kharcha.tracker.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.db.rollPaidMonthly
import com.kharcha.tracker.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

private fun entry(ctx: Context) = EntryPointAccessors.fromApplication(ctx.applicationContext, AppEntryPoint::class.java)

/** Daily nudge when the Pending queue is not empty. */
class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ep = entry(applicationContext)
        if (ep.prefs().reminder.value.first) {
            val n = ep.db().transactionDao().pendingCount()
            if (n > 0) ep.notifier().notifyReminder(n)
        }
        return Result.success()
    }
}

/** Writes an encrypted backup into the user-chosen folder. */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        if (runCatching { entry(applicationContext).backup().runScheduled() }.getOrDefault(false)) Result.success() else Result.retry()
}

/** Checks for due scheduled expenses and notifies. */
class ScheduledExpenseWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ep = entry(applicationContext)
        val now = System.currentTimeMillis()
        ep.db().scheduledExpenseDao().rollPaidMonthly(now)
        val due = ep.db().scheduledExpenseDao().getDue(now)
        due.forEach { se ->
            ep.notifier().notifyScheduledExpense(se)
            if (se.isMonthly) {
                // Reschedule for next month
                val next = LocalDateTime.ofInstant(Instant.ofEpochMilli(se.scheduledAt), ZoneId.systemDefault())
                    .plusMonths(1)
                ep.db().scheduledExpenseDao().update(
                    se.copy(
                        scheduledAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                        notified = false
                    )
                )
            } else {
                ep.db().scheduledExpenseDao().update(se.copy(notified = true))
            }
        }
        return Result.success()
    }
}

object Scheduler {
    private const val REMINDER = "daily_reminder"
    private const val BACKUP = "scheduled_backup"
    private const val SCHEDULED_EXPENSES = "scheduled_expenses"

    fun scheduleScheduledExpenseCheck(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork(
            SCHEDULED_EXPENSES, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ScheduledExpenseWorker>(15, TimeUnit.MINUTES).build()
        )
    }

    /** Re-registers the reminder for the configured time (cancelled when disabled). Call after changing the time. */
    fun scheduleReminder(ctx: Context, prefs: AppPrefs) {
        val wm = WorkManager.getInstance(ctx)
        val (on, h, m) = prefs.reminder.value
        if (!on) { wm.cancelUniqueWork(REMINDER); return }
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(h, m)
        if (!next.isAfter(now)) next = next.plusDays(1)
        wm.enqueueUniquePeriodicWork(
            REMINDER, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build(),
        )
    }

    fun scheduleBackup(ctx: Context, prefs: AppPrefs) {
        val wm = WorkManager.getInstance(ctx)
        val days = prefs.backupIntervalDays
        if (days <= 0 || prefs.backupFolderUri == null) { wm.cancelUniqueWork(BACKUP); return }
        wm.enqueueUniquePeriodicWork(
            BACKUP, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<BackupWorker>(days.toLong(), TimeUnit.DAYS).build(),
        )
    }
}
