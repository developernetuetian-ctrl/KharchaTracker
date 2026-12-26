package com.kharcha.tracker.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen2(mainVm: MainViewModel, onRoute: (Route) -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val msg by vm.message.collectAsState()
    val theme by vm.prefs.theme.collectAsState()
    val startDay by vm.prefs.monthStartDay.collectAsState()
    val lock by vm.prefs.appLock.collectAsState()
    val (remOn, remH, remM) = vm.prefs.reminder.collectAsState().value
    var confirmDelete by remember { mutableStateOf(false) }
    var currency by remember { mutableStateOf(vm.prefs.currency) }

    Column(Modifier.verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        SurfaceCard {
            Text("Appearance & periods", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (k, l) -> FilterChip(theme == k, { vm.prefs.setTheme(k) }, label = { Text(l) }) }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val dynamic by vm.prefs.dynamicColor.collectAsState()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dynamic color (wallpaper)", Modifier.weight(1f))
                    Switch(dynamic, { vm.prefs.setDynamicColor(it) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Month starts on day", Modifier.weight(1f))
                TextButton(onClick = { vm.prefs.setMonthStartDay(startDay - 1) }, enabled = startDay > 1) { Text("−") }
                Text("$startDay", fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.prefs.setMonthStartDay(startDay + 1) }, enabled = startDay < 28) { Text("+") }
            }
            Text("Use your salary day (e.g. 25) to get salary-cycle months.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(currency, { currency = it.uppercase().take(3); if (it.length >= 3) vm.prefs.currency = it }, label = { Text("Default currency") }, singleLine = true)
        }

        SurfaceCard {
            Text("Reminder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily nudge if the Pending queue is not empty", Modifier.weight(1f))
                Switch(remOn, { vm.setReminder(it, remH, remM) })
            }
            TextButton(onClick = {
                TimePickerDialog(ctx, { _, h, m -> vm.setReminder(remOn, h, m) }, remH, remM, true).show()
            }) { Text("Time: %02d:%02d".format(remH, remM)) }
        }

        SurfaceCard {
            Text("Security", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lock app (fingerprint / face / device PIN)", Modifier.weight(1f))
                Switch(lock, { vm.prefs.setAppLock(it) })
            }
            Text("Amounts are hidden in the recent-apps screen (release builds). The database is encrypted with SQLCipher; its key never leaves the Android Keystore. There is no internet permission.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Battery optimization (keep SMS capture reliable)") }
        }

        SendersSection(mainVm)

        SurfaceCard {
            Text("Data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onRoute(Route.Export) }) { Text("Export & share") }
                OutlinedButton(onClick = { onRoute(Route.Backup) }) { Text("Backup & restore") }
            }
            Text("Demo mode", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Text("Adds ~4 months of sample transactions, all tagged \"demo\" with a [demo] note, so you can try every screen without real SMS.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.seedDemo() }) { Text("Add demo data") }
                OutlinedButton(onClick = { vm.removeDemo() }) { Text("Remove demo data") }
            }
            Button(onClick = { confirmDelete = true }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) { Text("Delete all data") }
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false }, title = { Text("Delete ALL data?") },
        text = { Text("Every transaction, rule, budget and stored SMS is erased from this phone. This cannot be undone. Default heads are re-created.") },
        confirmButton = { TextButton(onClick = { vm.deleteAll(); confirmDelete = false }) { Text("Delete everything") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
fun ExportScreen(vm: SettingsViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val msg by vm.message.collectAsState()
    var all by remember { mutableStateOf(false) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u -> u?.let { vm.exportCsv(it, all) } }
    val xlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { u -> u?.let { vm.exportXlsx(it, all) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u -> u?.let { vm.exportPdf(it) } }
    val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Export & share", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!all, { all = false }, label = { Text("Current month") }); FilterChip(all, { all = true }, label = { Text("All time") })
        }
        SurfaceCard {
            Text("CSV — Transactions", fontWeight = FontWeight.Bold)
            Button(onClick = { csv.launch("kharcha-$stamp.csv") }) { Text("Save CSV") }
        }
        SurfaceCard {
            Text("Excel — sheets: Transactions, Summary by Head, Top Expenses, Credits, Rules", fontWeight = FontWeight.Bold)
            Button(onClick = { xlsx.launch("kharcha-$stamp.xlsx") }) { Text("Save Excel (.xlsx)") }
        }
        SurfaceCard {
            Text("Monthly summary PDF", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pdf.launch("kharcha-summary-$stamp.pdf") }) { Text("Save PDF") }
                OutlinedButton(onClick = {
                    scope.launch {
                        val uri: Uri = vm.pdfForShare()
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share summary"))
                    }
                }) { Text("Share PDF") }
            }
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun BackupScreen(vm: SettingsViewModel = hiltViewModel()) {
    val msg by vm.message.collectAsState()
    var pw by remember { mutableStateOf("") }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var days by remember { mutableStateOf(7) }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> u?.let { vm.backupTo(it, pw) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> restoreUri = u }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> u?.let { vm.setBackupFolder(it, pw, days) } }
    val last = vm.prefs.lastBackupMillis

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Backup & restore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Backups are encrypted with a password you choose. Keep it safe: it cannot be recovered.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(pw, { pw = it }, label = { Text("Backup password (min 6 characters)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        SurfaceCard {
            Text("Manual backup", fontWeight = FontWeight.Bold)
            Button(enabled = pw.length >= 6, onClick = { create.launch("kharcha-$stamp.kbak") }) { Text("Create encrypted backup") }
        }
        SurfaceCard {
            Text("Restore (replaces current data)", fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Choose backup file") }
        }
        SurfaceCard {
            Text("Scheduled backup", fontWeight = FontWeight.Bold)
            Text("Writes a new file to a folder you choose and keeps the 7 newest. The password is stored encrypted by the Android Keystore.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 7, 30).forEach { d -> FilterChip(days == d, { days = d }, label = { Text(if (d == 1) "Daily" else if (d == 7) "Weekly" else "Monthly") }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = pw.length >= 6, onClick = { folder.launch(null) }) { Text("Choose folder & enable") }
                if (vm.prefs.backupIntervalDays > 0) OutlinedButton(onClick = { vm.stopScheduledBackup() }) { Text("Turn off") }
            }
            if (last > 0) Text("Last scheduled backup: ${SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(last))}", style = MaterialTheme.typography.bodySmall)
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) }
    }
    restoreUri?.let { u ->
        AlertDialog(
            onDismissRequest = { restoreUri = null }, title = { Text("Restore this backup?") },
            text = { Text("All current data will be replaced using the password entered above (${if (pw.length >= 6) "entered" else "missing"}).") },
            confirmButton = { TextButton(enabled = pw.isNotEmpty(), onClick = { vm.restoreFrom(u, pw); restoreUri = null }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } },
        )
    }
}
