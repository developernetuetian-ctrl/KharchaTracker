package com.kharcha.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.parser.RegexBankParser
import com.kharcha.tracker.util.Money
import java.time.Instant
import java.time.ZoneId

// ================================================================= Budgets

@Composable
fun BudgetScreen(vm: BudgetViewModel = hiltViewModel()) {
    val items by vm.items.collectAsState()
    var editing by remember { mutableStateOf<BudgetUi?>(null) }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Monthly budgets", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("You are alerted at 80% and again at 100% of a head's budget. Suggestions use the average of the last 3 periods.", color = cs.onSurfaceVariant)
        Button(onClick = { vm.applyAllSuggestions() }) { Text("Use suggestions for heads without a budget") }
        items.forEach { b ->
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(iconFor(b.head.icon), b.head.colorArgb.toColor())
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(b.head.name, fontWeight = FontWeight.Bold)
                        Text(if (b.limit != null) "${Money.format(b.spent)} of ${Money.format(b.limit)}" else "Spent ${Money.format(b.spent)} · no budget", style = MaterialTheme.typography.bodySmall)
                        b.suggestion?.let { Text("Suggested ${Money.format(it)}", style = MaterialTheme.typography.labelSmall, color = cs.tertiary) }
                    }
                    TextButton(onClick = { editing = b }) { Text(if (b.limit == null) "Set" else "Edit") }
                }
                if (b.limit != null && b.limit > 0) {
                    val f = b.spent.toFloat() / b.limit
                    ProgressBar(f, if (f >= 1f) cs.error else if (f >= 0.8f) cs.tertiary else cs.primary, Modifier.padding(top = 8.dp))
                }
            }
        }
    }
    editing?.let { b ->
        var text by remember { mutableStateOf((b.limit ?: b.suggestion)?.let { "%.0f".format(it / 100.0) }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null }, title = { Text("Budget for ${b.head.name}") },
            text = { OutlinedTextField(text, { text = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Monthly limit") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.set(b.head.id, RegexBankParser.toMinor(text)); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { vm.set(b.head.id, null); editing = null }) { Text("Remove") } },
        )
    }
}

// ================================================================= Cash tracker

@Composable
fun CashScreen(vm: CashViewModel = hiltViewModel()) {
    val wallets by vm.wallets.collectAsState()
    val offers by vm.offers.collectAsState()
    val heads by vm.heads.collectAsState()
    var adding by remember { mutableStateOf<WalletUi?>(null) }
    val cs = MaterialTheme.colorScheme
    val dayFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM")

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Cash tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Log what ATM cash was spent on until the wallet runs out. This is only a breakdown — the withdrawal itself is already counted in your spending.", color = cs.onSurfaceVariant)
        if (offers.isNotEmpty()) {
            Text("ATM withdrawals without a wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            offers.forEach { t ->
                SurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${Money.format(t.amountMinor)} on ${Instant.ofEpochMilli(t.dateTime).atZone(ZoneId.systemDefault()).toLocalDate()}", Modifier.weight(1f))
                        Button(onClick = { vm.open(t) }) { Text("Open wallet") }
                    }
                }
            }
        }
        wallets.forEach { w ->
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(w.wallet.name, fontWeight = FontWeight.Bold)
                        Text("Remaining ${Money.format(w.remaining)} of ${Money.format(w.wallet.initialMinor)}", color = if (w.remaining < 0) cs.error else cs.onSurface)
                    }
                    TextButton(onClick = { vm.setClosed(w.wallet, !w.wallet.closed) }) { Text(if (w.wallet.closed) "Reopen" else "Close") }
                }
                ProgressBar(if (w.wallet.initialMinor > 0) (w.wallet.initialMinor - w.remaining).toFloat() / w.wallet.initialMinor else 0f, cs.primary, Modifier.padding(vertical = 8.dp))
                w.entries.forEach { e ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${Instant.ofEpochMilli(e.dateTime).atZone(ZoneId.systemDefault()).format(dayFmt)}  ${e.description}" + (e.categoryId?.let { id -> heads.firstOrNull { it.id == id }?.name?.let { " · $it" } } ?: ""), Modifier.weight(1f))
                        Text(Money.format(e.amountMinor))
                        TextButton(onClick = { vm.deleteEntry(e) }) { Text("✕") }
                    }
                }
                if (!w.wallet.closed) TextButton(onClick = { adding = w }) { Text("+ Log spending") }
            }
        }
    }
    adding?.let { w ->
        var amount by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var head by remember { mutableStateOf<Long?>(null) }
        AlertDialog(
            onDismissRequest = { adding = null }, title = { Text("Log cash spending") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, singleLine = true)
                    OutlinedTextField(desc, { desc = it }, label = { Text("What for (maid, vegetables…)") }, singleLine = true)
                    Pick("Head", listOf<Pair<Long?, String>>(null to "None") + heads.filter { it.kind.name == "EXPENSE" }.map { it.id to it.name }, head) { head = it }
                }
            },
            confirmButton = {
                TextButton(enabled = (RegexBankParser.toMinor(amount) ?: 0) > 0, onClick = { vm.addEntry(w.wallet.id, RegexBankParser.toMinor(amount)!!, desc.ifBlank { "Cash spending" }, head); adding = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("Cancel") } },
        )
    }
}

// ================================================================= Reconciliation

@Composable
fun ReconScreen(vm: ReconViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    var text by remember(s.opening) { mutableStateOf(s.opening?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Reconciliation", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(periodTitle(s.period, s.period.start.dayOfMonth), color = cs.onSurfaceVariant)
        SurfaceCard {
            Text("Monthly summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(text, { text = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Opening balance (from your statement)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.setOpening(s.period, RegexBankParser.toMinor(text)) }, modifier = Modifier.padding(top = 6.dp)) { Text("Save opening balance") }
            s.summary?.let {
                Column(Modifier.padding(top = 10.dp)) {
                    Text("Opening   ${Money.format(it.openingMinor)}")
                    Text("+ Credits  ${Money.format(it.creditsMinor)}")
                    Text("− Debits   ${Money.format(it.debitsMinor)}")
                    Text("= Closing  ${Money.format(it.closingMinor)}", fontWeight = FontWeight.Bold)
                    Text("Compare with the closing balance on your statement. A difference means a missing or duplicated transaction.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
        SurfaceCard {
            Text("Possible missing SMS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (s.gaps.isEmpty()) Text("No balance gaps found. (Only messages that include an available balance can be checked — your current card SMS format has none.)", style = MaterialTheme.typography.bodySmall)
            s.gaps.forEach { g ->
                val t = s.txs[g.afterTxId]
                Text("⚠ Before ${t?.payee ?: "a transaction"} (${Money.format(t?.amountMinor ?: 0)}): expected balance ${Money.format(g.expectedMinor)}, SMS says ${Money.format(g.actualMinor)} — difference ${Money.format(g.actualMinor - g.expectedMinor)}. Add the missing transaction manually (＋ on Home).", color = cs.tertiary, modifier = Modifier.padding(vertical = 4.dp))
            }
        }
    }
}
