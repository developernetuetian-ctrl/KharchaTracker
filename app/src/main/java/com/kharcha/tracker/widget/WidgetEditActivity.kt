package com.kharcha.tracker.widget

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.kharcha.tracker.BuildConfig
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.ScheduledExpenseEntity
import com.kharcha.tracker.ui.AddScheduledExpenseDialog
import com.kharcha.tracker.ui.KharchaTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Translucent host opened from the widget: edits/adds one reminder in a bottom sheet over the home screen
 * (own task, so the main app is never brought forward), or toggles paid and closes at once.
 */
@AndroidEntryPoint
class WidgetEditActivity : FragmentActivity() {
    companion object {
        const val EXTRA_OP = "widget_op"
        const val EXTRA_ID = "widget_id"
        const val OP_EDIT = "edit"
        const val OP_TOGGLE_PAID = "toggle_paid"
    }

    @Inject lateinit var db: AppDatabase
    @Inject lateinit var prefs: AppPrefs
    private val unlocked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.DEBUG) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        val dao = db.scheduledExpenseDao()

        if (intent.getStringExtra(EXTRA_OP) == OP_TOGGLE_PAID) {
            lifecycleScope.launch {
                dao.getById(id)?.let {
                    dao.update(it.copy(notified = !it.notified))
                    Toast.makeText(applicationContext, if (it.notified) "Marked unpaid" else "Marked paid", Toast.LENGTH_SHORT).show()
                }
                ExpenseWidget.refresh(applicationContext)
                finish()
            }
            return
        }

        if (prefs.appLock.value) authenticate() else unlocked.value = true

        setContent {
            KharchaTheme(prefs) {
                if (!unlocked.value) return@KharchaTheme
                val heads by db.categoryDao().observeAll().collectAsState(emptyList())
                // null = loading, Some(null) = add mode, Some(x) = edit x
                val loaded by produceState<Loaded?>(null, id) { value = Loaded(if (id == 0L) null else dao.getById(id)) }
                val l = loaded ?: return@KharchaTheme
                if (id != 0L && l.item == null) { LaunchedEffect(Unit) { finish() }; return@KharchaTheme } // deleted meanwhile
                AddScheduledExpenseDialog(heads = heads, editingExpense = l.item, onDismiss = { finish() }, onDelete = {
                    lifecycleScope.launch {
                        l.item?.let { dao.delete(it) }
                        ExpenseWidget.refresh(applicationContext)
                        finish()
                    }
                }) { amount, headId, note, time, monthly, paid, iconKey ->
                    lifecycleScope.launch {
                        val e = ScheduledExpenseEntity(id = l.item?.id ?: 0L, amountMinor = amount, currency = l.item?.currency ?: "PKR",
                            categoryId = headId, note = note, scheduledAt = time, notified = paid, isMonthly = monthly, iconKey = iconKey)
                        if (e.id == 0L) dao.insert(e) else dao.update(e)
                        ExpenseWidget.refresh(applicationContext)
                        finish()
                    }
                }
            }
        }
    }

    private class Loaded(val item: ScheduledExpenseEntity?)

    private fun authenticate() {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { unlocked.value = true; return }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked.value = true }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { finish() }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock KharchaTracker").setAllowedAuthenticators(auth).build())
    }
}
