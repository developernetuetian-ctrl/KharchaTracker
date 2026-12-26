package com.kharcha.tracker.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.tracker.BuildConfig
import com.kharcha.tracker.data.AppPrefs
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.notify.TxNotifier
import com.kharcha.tracker.work.Scheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var prefs: AppPrefs
    private var unlocked = mutableStateOf(false)
    private var leftAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hides amounts in the recent-apps thumbnail (also blocks screenshots in release builds).
        if (!BuildConfig.DEBUG) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        Scheduler.scheduleReminder(this, prefs)
        val openScheduled = intent?.getStringExtra("open") == "scheduled"
        val openPending = intent?.getStringExtra("open") == "pending"
        val editId = intent?.getLongExtra("edit_id", 0L) ?: 0L
        setContent {
            KharchaTheme(prefs) {
                Surface(Modifier.fillMaxSize()) {
                    val lockOn by prefs.appLock.collectAsState()
                    if (lockOn && !unlocked.value) LockScreen { authenticate() } else Root(openPending, openScheduled, editId)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (prefs.appLock.value && (leftAt == 0L || System.currentTimeMillis() - leftAt > 30_000)) unlocked.value = false
        if (prefs.appLock.value && !unlocked.value) authenticate()
    }

    override fun onStop() { super.onStop(); leftAt = System.currentTimeMillis() }

    private fun authenticate() {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { unlocked.value = true; return } // nothing enrolled: do not lock the user out
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked.value = true }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock KharchaTracker").setAllowedAuthenticators(auth).build())
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Locked", style = MaterialTheme.typography.headlineMedium)
        Button(onClick = onUnlock, modifier = Modifier.padding(top = 16.dp)) { Text("Unlock") }
    }
}

private fun smsGranted(ctx: android.content.Context) =
    listOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS).all {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }

@Composable
private fun Root(openPending: Boolean, openScheduled: Boolean, editId: Long = 0L) {
    val ctx = LocalContext.current
    var onboarded by remember { mutableStateOf(smsGranted(ctx)) }
    if (!onboarded) {
        val perms = buildList {
            add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.READ_SMS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onboarded = smsGranted(ctx) }
        OnboardingScreen(
            onGrant = { launcher.launch(perms) },
            onBattery = { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            onContinue = { onboarded = true },
        )
    } else {
        Shell(openPending, openScheduled, editId)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(openPending: Boolean, openScheduled: Boolean, editId: Long = 0L, main: MainViewModel = hiltViewModel(), history: HistoryViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var stack by remember { mutableStateOf(
        when {
            openPending -> listOf(Route.Pending)
            openScheduled -> listOf(Route.Scheduled)
            else -> emptyList()
        }
    ) }
    var entry by remember { mutableStateOf<TransactionEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val heads by history.heads.collectAsState()
    val subs by history.subs.collectAsState()

    fun openTx(id: Long) { ctx.startActivity(Intent(ctx, CategorizeActivity::class.java).putExtra(TxNotifier.EXTRA_TX, id)) }
    val top = stack.lastOrNull()
    BackHandler(enabled = top != null || tab != 0) { if (top != null) stack = stack.dropLast(1) else tab = 0 }

    Scaffold(
        topBar = {
            if (top != null) TopAppBar(
                title = { Text(when (top) { Route.Pending -> "Pending inbox"; Route.Rules -> "Rules & beneficiaries"; Route.Budgets -> "Budgets"; Route.Scheduled -> "Scheduled expenses"; Route.Cash -> "Cash tracker"; Route.Recon -> "Reconciliation"; Route.Export -> "Export"; Route.Backup -> "Backup"; is Route.HeadDrill -> "Head details" }) },
                navigationIcon = { IconButton(onClick = { stack = stack.dropLast(1) }) { Icon(Icons.Filled.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            if (top == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                listOf(Icons.Filled.Home to "Home", Icons.Filled.History to "History", Icons.Filled.PieChart to "Stats", Icons.Filled.Settings to "Settings").forEachIndexed { i, (ic, l) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(ic, l) }, label = { Text(l, fontSize = 12.sp) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent, selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
                }
            }
        },
        floatingActionButton = {
            if (top == null && (tab == 0 || tab == 1)) FloatingActionButton(onClick = { adding = true }, shape = androidx.compose.foundation.shape.CircleShape, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Filled.Add, "Add transaction")
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            when (top) {
                null -> when (tab) {
                    0 -> HomeScreen(onRoute = { stack = stack + it }, onTab = { tab = it }, onTx = ::openTx)
                    1 -> HistoryScreen(onOpenTx = ::openTx, editRequest = { entry = it })
                    2 -> StatsScreen(onRoute = { stack = stack + it })
                    else -> SettingsScreen2(main, onRoute = { stack = stack + it })
                }
                Route.Pending -> PendingScreen(onOpenTx = ::openTx)
                Route.Rules -> ManageScreen()
                Route.Budgets -> BudgetScreen()
                Route.Scheduled -> ScheduledExpenseScreen(editId = editId)
                Route.Cash -> CashScreen()
                Route.Recon -> ReconScreen()
                Route.Export -> ExportScreen()
                Route.Backup -> BackupScreen()
                is Route.HeadDrill -> HeadDrillScreen(top.headId)
            }
        }
    }

    if (adding || entry != null) ManualEntryDialog(entry, heads, subs, onDismiss = { adding = false; entry = null }) { t, h, s -> history.saveManual(t, h, s) }
}
