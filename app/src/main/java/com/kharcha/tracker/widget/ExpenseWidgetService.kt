package com.kharcha.tracker.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.ContextCompat
import com.kharcha.tracker.R
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.ScheduledExpenseEntity
import com.kharcha.tracker.data.db.rollPaidMonthly
import com.kharcha.tracker.di.AppEntryPoint
import com.kharcha.tracker.util.Money
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class ExpenseWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Factory(applicationContext, intent.getBooleanExtra(ExpenseWidget.EXTRA_SHOW_PAID, false),
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID))

    private class Factory(private val ctx: Context, private val showPaid: Boolean, private val widgetId: Int) : RemoteViewsFactory {
        private var items: List<ScheduledExpenseEntity> = emptyList()
        private var heads: Map<Long, CategoryEntity> = emptyMap()
        private val dayFmt = DateTimeFormatter.ofPattern("dd MMM")
        private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

        // Runs on a binder thread, so blocking here is the standard pattern (never on main).
        override fun onDataSetChanged() {
            runCatching {
                runBlocking {
                    val db = EntryPointAccessors.fromApplication(ctx, AppEntryPoint::class.java).db()
                    val dao = db.scheduledExpenseDao()
                    dao.rollPaidMonthly()
                    val all = dao.observeAll().first()
                    items = if (showPaid) all.sortedWith(compareBy<ScheduledExpenseEntity> { it.notified }.thenBy { it.scheduledAt })
                    else all.filter { !it.notified }
                    val cur = all.firstOrNull()?.currency ?: "PKR"
                    val (paid, unpaid) = all.partition { it.notified }
                    val sub = (if (showPaid) "Pending and paid" else "Pending") + " · Paid ${Money.format(paid.sumOf { it.amountMinor }, cur)}"
                    AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(widgetId,
                        RemoteViews(ctx.packageName, R.layout.widget_layout).apply {
                            setTextViewText(R.id.widget_subtitle, sub)
                            setTextViewText(R.id.widget_due, "${unpaid.size} due")
                            setViewVisibility(R.id.widget_due, if (unpaid.isEmpty()) View.GONE else View.VISIBLE)
                        })
                    heads = db.categoryDao().observeAll().first().associateBy { it.id }
                }
            }.onFailure { android.util.Log.e("ExpenseWidget", "load failed", it); items = emptyList() }
        }

        override fun getCount() = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_item)
            val se = items.getOrNull(position) ?: return v
            val zone = ZoneId.systemDefault()
            val due = LocalDateTime.ofInstant(Instant.ofEpochMilli(se.scheduledAt), zone)
            val days = ChronoUnit.DAYS.between(LocalDate.now(zone), due.toLocalDate())

            val (label, colorRes) = when {
                se.notified -> "Paid" to R.color.widget_muted
                days < 0 -> "Overdue · ${due.format(dayFmt)}" to R.color.widget_danger
                days == 0L -> "Today, ${due.format(timeFmt)}" to R.color.widget_warn
                days == 1L -> "Tomorrow, ${due.format(timeFmt)}" to R.color.widget_warn
                days <= 4 -> "${due.format(dayFmt)} · in $days days" to R.color.widget_accent
                days <= 7 -> "${due.format(dayFmt)} · in $days days" to R.color.widget_text_secondary
                else -> due.format(dayFmt) to R.color.widget_text_secondary
            }
            val color = ContextCompat.getColor(ctx, colorRes)

            val muted = ContextCompat.getColor(ctx, R.color.widget_muted)
            val body = if (se.notified) muted else ContextCompat.getColor(ctx, R.color.widget_text)
            val body2 = if (se.notified) muted else ContextCompat.getColor(ctx, R.color.widget_text_secondary)
            // Heading is the note (falls back to category, then amount); amount moves to the detail line.
            val amountText = Money.format(se.amountMinor, se.currency)
            val heading = se.note?.takeIf { it.isNotBlank() } ?: heads[se.categoryId]?.name ?: amountText
            v.setTextColor(R.id.item_amount, body)
            v.setTextColor(R.id.item_note, body2)
            v.setTextViewText(R.id.item_amount, heading)
            v.setInt(R.id.item_amount, "setPaintFlags", Paint.ANTI_ALIAS_FLAG or if (se.notified) Paint.STRIKE_THRU_TEXT_FLAG else 0)
            v.setTextViewText(R.id.item_due, if (se.isMonthly) "$label · Monthly" else label)
            v.setTextColor(R.id.item_due, color)
            val head = heads[se.categoryId]
            v.setImageViewResource(R.id.item_dot, WidgetIcons.byKey(se.iconKey)?.drawable ?: WidgetIcons.forCategory(head?.icon))
            v.setInt(R.id.item_dot, "setColorFilter", if (se.notified) muted else head?.colorArgb?.toInt() ?: color)

            val detail = listOfNotNull(amountText, heads[se.categoryId]?.name).joinToString(" · ")
            v.setTextViewText(R.id.item_note, detail)

            v.setTextViewText(R.id.item_paid, if (se.notified) "Paid" else "Unpaid")
            v.setTextColor(R.id.item_paid, ContextCompat.getColor(ctx, if (se.notified) R.color.widget_muted else R.color.widget_text))
            v.setInt(R.id.item_paid, "setBackgroundResource", if (se.notified) R.drawable.paid_button_background_done else R.drawable.paid_button_background)
            v.setContentDescription(R.id.item_paid, if (se.notified) "Mark unpaid" else "Mark paid")

            v.setOnClickFillInIntent(R.id.item_card, fill(WidgetEditActivity.OP_EDIT, se.id))
            v.setOnClickFillInIntent(R.id.item_paid, fill(WidgetEditActivity.OP_TOGGLE_PAID, se.id))
            return v
        }

        private fun fill(op: String, id: Long) = Intent().putExtra(WidgetEditActivity.EXTRA_OP, op).putExtra(WidgetEditActivity.EXTRA_ID, id)

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.id ?: position.toLong()
        override fun hasStableIds() = true
        override fun onCreate() {}
        override fun onDestroy() { items = emptyList() }
    }
}
