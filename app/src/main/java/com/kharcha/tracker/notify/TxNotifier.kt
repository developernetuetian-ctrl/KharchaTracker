package com.kharcha.tracker.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kharcha.parser.TxType
import com.kharcha.tracker.R
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.ui.CategorizeActivity
import com.kharcha.tracker.util.Money
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TxNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val categorizer: Categorizer,
) {
    private val nm get() = NotificationManagerCompat.from(ctx)

    fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val sys = ctx.getSystemService(NotificationManager::class.java)
        sys.createNotificationChannel(NotificationChannel(CH_AUTO, "Auto-categorized", NotificationManager.IMPORTANCE_LOW))
        sys.createNotificationChannel(NotificationChannel(CH_PENDING, "Needs categorizing", NotificationManager.IMPORTANCE_HIGH))
        sys.createNotificationChannel(NotificationChannel(CH_BUDGET, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT))
        sys.createNotificationChannel(NotificationChannel(CH_REMINDER, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun notifyBudget(id: Int, title: String, text: String) {
        val b = NotificationCompat.Builder(ctx, CH_BUDGET).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, id, Intent(ctx, com.kharcha.tracker.ui.MainActivity::class.java), flags))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        postRaw(id, b)
    }

    fun notifyReminder(pending: Int) {
        val b = NotificationCompat.Builder(ctx, CH_REMINDER).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$pending transaction${if (pending == 1) "" else "s"} to categorize")
            .setContentText("Tap to open the Pending inbox").setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 777, Intent(ctx, com.kharcha.tracker.ui.MainActivity::class.java).putExtra("open", "pending"), flags))
        postRaw(777_777, b)
    }

    private fun postRaw(id: Int, b: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try { nm.notify(id, b.build()) } catch (_: SecurityException) { }
    }

    suspend fun notifyPending(txId: Long) {
        val tx = db.transactionDao().getWithRaw(txId)?.tx ?: return
        val top = categorizer.topHeads(2)
        val b = base(CH_PENDING, tx, NotificationCompat.PRIORITY_HIGH)
            .setContentText("Tap a head to categorize")
        top.forEachIndexed { i, h ->
            b.addAction(0, h.name.take(18), categorizePi(tx.id, h.id, 10 + i))
        }
        // Android shows at most 3 action buttons, so: 2 most-used heads + "More…".
        b.addAction(0, "More…", openSheetPi(tx.id, 20))
        post(tx.id, b)
    }

    suspend fun showCategorized(txId: Long) {
        val tx = db.transactionDao().getWithRaw(txId)?.tx ?: return
        val path = categorizer.path(tx)
        val b = base(CH_AUTO, tx, NotificationCompat.PRIORITY_LOW)
            .setContentText("→ $path")
            .setOnlyAlertOnce(true)
            .addAction(0, "Change", openSheetPi(tx.id, 30))
        post(tx.id, b)
    }

    fun notifyUnparsed(txId: Long) {
        val b = NotificationCompat.Builder(ctx, CH_PENDING)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SMS could not be parsed")
            .setContentText("Saved to the Unparsed inbox")
            .setAutoCancel(true)
        post(txId, b)
    }

    fun notifyScheduledExpense(se: com.kharcha.tracker.data.db.ScheduledExpenseEntity) {
        val b = NotificationCompat.Builder(ctx, CH_REMINDER)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Scheduled Expense Due")
            .setContentText("${Money.format(se.amountMinor, se.currency)}: ${se.note ?: "No note"}")
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, se.id.toInt(), Intent(ctx, com.kharcha.tracker.ui.MainActivity::class.java), flags))
        postRaw(se.id.toInt() + 1000000, b)
    }

    fun cancel(txId: Long) = nm.cancel(txId.toInt())

    private fun base(channel: String, tx: TransactionEntity, prio: Int): NotificationCompat.Builder {
        val sign = if (tx.type == TxType.INCOME) "+" else ""
        val who = tx.payee ?: tx.accountHint?.let { "Card ••$it" } ?: tx.channel?.name ?: "Transaction"
        return NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$sign${Money.format(tx.amountMinor, tx.currency)} · $who")
            .setPriority(prio)
            .setAutoCancel(true)
            .setContentIntent(openSheetPi(tx.id, 1))
            // Lock screen shows nothing sensitive.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(ctx, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(ctx.getString(R.string.app_name)).setContentText("New transaction").build()
            )
    }

    private fun post(id: Long, b: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try { nm.notify(id.toInt(), b.build()) } catch (_: SecurityException) { }
    }

    private fun code(txId: Long, slot: Int) = (txId.toInt() * 100) + slot
    private val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun categorizePi(txId: Long, categoryId: Long, slot: Int): PendingIntent {
        val i = Intent(ctx, NotifActionReceiver::class.java).setAction(NotifActionReceiver.ACTION_CATEGORIZE)
            .putExtra(EXTRA_TX, txId).putExtra(EXTRA_CAT, categoryId)
        return PendingIntent.getBroadcast(ctx, code(txId, slot), i, flags)
    }

    private fun openSheetPi(txId: Long, slot: Int): PendingIntent {
        val i = Intent(ctx, CategorizeActivity::class.java).putExtra(EXTRA_TX, txId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, code(txId, slot), i, flags)
    }

    companion object {
        const val CH_AUTO = "auto"
        const val CH_PENDING = "pending"
        const val CH_BUDGET = "budget"
        const val CH_REMINDER = "reminder"
        const val EXTRA_TX = "txId"
        const val EXTRA_CAT = "categoryId"
    }
}
