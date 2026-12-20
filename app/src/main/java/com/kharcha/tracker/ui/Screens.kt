package com.kharcha.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kharcha.parser.BankParsers
import com.kharcha.tracker.R

@Composable
fun OnboardingScreen(onGrant: () -> Unit, onBattery: () -> Unit, onContinue: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.onb_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.onb_intro))
        Perm(R.string.onb_receive_sms_title, R.string.onb_receive_sms_body)
        Perm(R.string.onb_read_sms_title, R.string.onb_read_sms_body)
        Perm(R.string.onb_notif_title, R.string.onb_notif_body)
        Perm(R.string.onb_battery_title, R.string.onb_battery_body)
        Button(onClick = onGrant, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_grant)) }
        OutlinedButton(onClick = onBattery, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_battery_btn)) }
        TextButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_continue)) }
    }
}

@Composable
private fun Perm(title: Int, body: Int) {
    SurfaceCard {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body))
    }
}

/** Sender IDs, history import and the "test an SMS" box (inside Settings). */
@Composable
fun SendersSection(vm: MainViewModel) {
    val senders by vm.senders.collectAsState()
    val status by vm.status.collectAsState()
    var newSender by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("90") }
    var testSender by remember { mutableStateOf("") }
    var testBody by remember { mutableStateOf("") }

    SurfaceCard {
        Text("Sender IDs", style = MaterialTheme.typography.titleMedium)
        Text("Only SMS from these senders are read. Everything else is ignored and never stored.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(newSender, { newSender = it }, label = { Text("Sender (e.g. HBL, 8258)") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { vm.addSender(newSender); newSender = "" }) { Text("Add") }
        }
        senders.forEach { s ->
            var open by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(s.senderId, style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { open = true }) { Text("Parser: ${BankParsers.available.firstOrNull { it.id == s.parserId }?.name ?: s.parserId}") }
                    DropdownMenu(open, { open = false }) {
                        BankParsers.available.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { vm.setParser(s, it.id); open = false }) }
                    }
                }
                TextButton(onClick = { vm.removeSender(s) }) { Text("Remove") }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Import history", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(days, { days = it.filter(Char::isDigit) }, label = { Text("Days back") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { vm.importHistory(days.toIntOrNull() ?: 90) }) { Text("Import") }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Test an SMS", style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.demo_banner), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(testSender, { testSender = it }, label = { Text("Sender (must be added above)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(testBody, { testBody = it }, label = { Text("SMS text") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        Button(onClick = { vm.simulate(testSender, testBody) }) { Text("Run through parser") }
        status?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
    }
}
