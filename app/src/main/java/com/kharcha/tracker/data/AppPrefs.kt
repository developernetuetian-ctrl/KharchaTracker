package com.kharcha.tracker.data

import android.content.Context
import com.kharcha.parser.Period
import com.kharcha.parser.Periods
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** Small settings store. Anything secret goes through [SecretBox] first. */
@Singleton
class AppPrefs @Inject constructor(@ApplicationContext ctx: Context) {
    private val p = ctx.getSharedPreferences("kharcha_settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(p.getString("theme", "dark") ?: "dark")
    val theme: StateFlow<String> = _theme // system | light | dark
    fun setTheme(v: String) { p.edit().putString("theme", v).apply(); _theme.value = v }

    private val _dynamic = MutableStateFlow(p.getBoolean("dynamic_color", false))
    val dynamicColor: StateFlow<Boolean> = _dynamic
    fun setDynamicColor(v: Boolean) { p.edit().putBoolean("dynamic_color", v).apply(); _dynamic.value = v }

    private val _startDay = MutableStateFlow(p.getInt("month_start_day", 1))
    val monthStartDay: StateFlow<Int> = _startDay
    fun setMonthStartDay(v: Int) { val d = v.coerceIn(1, 28); p.edit().putInt("month_start_day", d).apply(); _startDay.value = d }

    private val _lock = MutableStateFlow(p.getBoolean("app_lock", false))
    val appLock: StateFlow<Boolean> = _lock
    fun setAppLock(v: Boolean) { p.edit().putBoolean("app_lock", v).apply(); _lock.value = v }

    private val _reminder = MutableStateFlow(Triple(p.getBoolean("rem_on", true), p.getInt("rem_h", 20), p.getInt("rem_m", 0)))
    val reminder: StateFlow<Triple<Boolean, Int, Int>> = _reminder
    fun setReminder(on: Boolean, h: Int, m: Int) {
        p.edit().putBoolean("rem_on", on).putInt("rem_h", h).putInt("rem_m", m).apply(); _reminder.value = Triple(on, h, m)
    }

    var currency: String
        get() = p.getString("currency", "PKR") ?: "PKR"
        set(v) { p.edit().putString("currency", v.uppercase().take(3)).apply() }

    fun currentPeriod(today: LocalDate = LocalDate.now()): Period = Periods.containing(today, monthStartDay.value)

    // ---- reconciliation opening balances, keyed by period start ----
    fun openingBalance(periodStart: LocalDate): Long? = p.getString("open_$periodStart", null)?.toLongOrNull()
    fun setOpeningBalance(periodStart: LocalDate, minor: Long?) {
        p.edit().apply { if (minor == null) remove("open_$periodStart") else putString("open_$periodStart", minor.toString()) }.apply()
    }

    // ---- budget alert de-duplication ----
    fun alertSent(periodStart: LocalDate, categoryId: Long, level: Int) = p.getBoolean("alert_${periodStart}_${categoryId}_$level", false)
    fun markAlertSent(periodStart: LocalDate, categoryId: Long, level: Int) { p.edit().putBoolean("alert_${periodStart}_${categoryId}_$level", true).apply() }

    // ---- scheduled backup ----
    var backupFolderUri: String?
        get() = p.getString("backup_uri", null)
        set(v) { p.edit().putString("backup_uri", v).apply() }
    var backupPasswordWrapped: String?
        get() = p.getString("backup_pw", null)
        set(v) { p.edit().putString("backup_pw", v).apply() }
    var backupIntervalDays: Int
        get() = p.getInt("backup_days", 0)
        set(v) { p.edit().putInt("backup_days", v).apply() }
    var lastBackupMillis: Long
        get() = p.getLong("backup_last", 0)
        set(v) { p.edit().putLong("backup_last", v).apply() }

    fun clearAll() { p.edit().clear().apply(); _theme.value = "system"; _startDay.value = 1; _lock.value = false }

    @Suppress("unused") fun month(): YearMonth = YearMonth.now()
}
