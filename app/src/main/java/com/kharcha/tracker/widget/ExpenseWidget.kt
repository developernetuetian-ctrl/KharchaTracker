package com.kharcha.tracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.kharcha.tracker.R
import com.kharcha.tracker.di.AppEntryPoint
import com.kharcha.tracker.ui.MainActivity
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** "Reminders" home-screen widget: a scrollable list backed by [ExpenseWidgetService]. */
class ExpenseWidget : AppWidgetProvider() {
    companion object {
        const val ACTION_TOGGLE_PAID = "com.kharcha.tracker.widget.ACTION_TOGGLE_PAID"
        const val ACTION_RESET = "com.kharcha.tracker.widget.ACTION_RESET"
        const val ACTION_REFRESH = "com.kharcha.tracker.widget.ACTION_REFRESH"
        const val EXTRA_SHOW_PAID = "show_paid"
        private const val PREFS_NAME = "com.kharcha.tracker.widget.prefs"
        private const val PREF_SHOW_PAID = "show_paid_"
        private const val IMMUTABLE = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun showPaid(ctx: Context, id: Int) = ctx.getSharedPreferences(PREFS_NAME, 0).getBoolean(PREF_SHOW_PAID + id, false)

        private fun ids(ctx: Context): IntArray =
            AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, ExpenseWidget::class.java))

        /** Re-query the list after any data change (app, dialog, worker). */
        fun refresh(ctx: Context) {
            val ids = ids(ctx)
            if (ids.isNotEmpty()) AppWidgetManager.getInstance(ctx).notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private fun build(ctx: Context, id: Int): RemoteViews {
            val showPaid = showPaid(ctx, id)
            val views = RemoteViews(ctx.packageName, R.layout.widget_layout)
            views.setTextViewText(R.id.widget_subtitle, if (showPaid) "Pending and paid" else "Pending")
            views.setImageViewResource(R.id.widget_show_paid, if (showPaid) R.drawable.ic_visibility else R.drawable.ic_visibility_off)
            views.setContentDescription(R.id.widget_show_paid, if (showPaid) "Hide paid reminders" else "Show paid reminders")

            val svc = Intent(ctx, ExpenseWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(EXTRA_SHOW_PAID, showPaid)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME)) // unique per widget so adapters are not shared
            }
            views.setRemoteAdapter(R.id.widget_list, svc)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            // Row taps carry fill-in extras (op + id) into this one template; explicit intent, so MUTABLE is safe.
            val template = Intent(ctx, WidgetEditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            views.setPendingIntentTemplate(R.id.widget_list, PendingIntent.getActivity(
                ctx, 0, template, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))

            val add = Intent(ctx, WidgetEditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            views.setOnClickPendingIntent(R.id.widget_add, PendingIntent.getActivity(ctx, 1, add, IMMUTABLE))

            val open = Intent(ctx, MainActivity::class.java).putExtra("open", "scheduled")
            views.setOnClickPendingIntent(R.id.widget_title_block, PendingIntent.getActivity(ctx, 2, open, IMMUTABLE))

            fun broadcast(action: String, req: Int) = PendingIntent.getBroadcast(ctx, req, Intent(ctx, ExpenseWidget::class.java).apply {
                this.action = action
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("widget://$id/$action") // distinct PendingIntent per widget and action
            }, IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_show_paid, broadcast(ACTION_TOGGLE_PAID, id))
            views.setOnClickPendingIntent(R.id.widget_reset, broadcast(ACTION_RESET, id))
            views.setOnClickPendingIntent(R.id.widget_refresh, broadcast(ACTION_REFRESH, id))
            return views
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { manager.updateAppWidget(it, build(context, it)) }
        manager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        when {
            intent.action == ACTION_TOGGLE_PAID && id != AppWidgetManager.INVALID_APPWIDGET_ID -> {
                val prefs = context.getSharedPreferences(PREFS_NAME, 0)
                prefs.edit().putBoolean(PREF_SHOW_PAID + id, !prefs.getBoolean(PREF_SHOW_PAID + id, false)).apply()
                onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
            }
            intent.action == ACTION_RESET -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java).db().scheduledExpenseDao().resetRecurringUnpaid() }
                    refresh(context)
                    pending.finish()
                }
            }
            intent.action == ACTION_REFRESH -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val e = context.getSharedPreferences(PREFS_NAME, 0).edit()
        appWidgetIds.forEach { e.remove(PREF_SHOW_PAID + it) }
        e.apply()
    }
}
