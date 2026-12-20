package com.kharcha.tracker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.kharcha.parser.Channel
import com.kharcha.parser.RegexBankParser
import com.kharcha.parser.RegexSuggester
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.util.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dtFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PendingScreen(onOpenTx: (Long) -> Unit, vm: PendingViewModel = hiltViewModel()) {
    val pending by vm.pending.collectAsState()
    val unparsed by vm.unparsed.collectAsState()
    var fixing by remember { mutableStateOf<TxWithRaw?>(null) }
    var ruling by remember { mutableStateOf<TxWithRaw?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Pending (${pending.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (pending.isEmpty()) Text("All caught up.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        pending.forEach { p ->
            val t = p.row.tx
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Money.format(t.amountMinor, t.currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(t.payee ?: t.accountHint?.let { "Card ••$it" } ?: t.channel?.name ?: "—")
                        Text(dtFmt.format(Instant.ofEpochMilli(t.dateTime)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.delete(t) }) { Icon(Icons.Filled.Delete, "Delete") }
                }
                Text("Suggested heads — one tap to categorize", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.suggestions.forEach { h -> AssistChip(onClick = { vm.categorize(t.id, h.id) }, label = { Text(h.name) }) }
                    AssistChip(onClick = { onOpenTx(t.id) }, label = { Text("More…") })
                }
            }
        }

        Text("Unparsed (${unparsed.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        if (unparsed.isEmpty()) Text("Every SMS was understood.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        unparsed.forEach { r ->
            SurfaceCard {
                Text(r.raw?.body ?: "(no raw text)", style = MaterialTheme.typography.bodyMedium)
                Text(dtFmt.format(Instant.ofEpochMilli(r.tx.dateTime)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton(onClick = { fixing = r }) { Text("Enter manually") }
                    TextButton(onClick = { ruling = r }) { Text("Create parsing rule") }
                    TextButton(onClick = { vm.delete(r.tx) }) { Text("Delete") }
                }
            }
        }
        info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }

    fixing?.let { r ->
        var amount by remember { mutableStateOf("") }
        var payee by remember { mutableStateOf("") }
        var credit by remember { mutableStateOf(false) }
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        val minor = RegexBankParser.toMinor(amount)
        val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
        AlertDialog(
            onDismissRequest = { fixing = null }, title = { Text("Fix manually") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(r.raw?.body.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, singleLine = true)
                    OutlinedTextField(payee, { payee = it }, label = { Text("Payee") }, singleLine = true)
                    OutlinedTextField(date, { date = it }, label = { Text("Date (yyyy-mm-dd)") }, singleLine = true, isError = d == null)
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(credit, { credit = it }); Text("Money received (credit)") }
                }
            },
            confirmButton = {
                TextButton(enabled = minor != null && minor > 0 && d != null, onClick = {
                    vm.fixUnparsed(r.tx, minor!!, payee, credit, d!!.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()); fixing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { fixing = null }) { Text("Cancel") } },
        )
    }

    ruling?.let { r ->
        val body = r.raw?.body.orEmpty()
        var regex by remember { mutableStateOf(RegexSuggester.suggest(body.removePrefix("[demo] "))) }
        var channel by remember { mutableStateOf(Channel.OTHER) }
        var credit by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { ruling = null }, title = { Text("New parsing rule") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Edit the pattern so that amount (and optionally date, payee, account…) are captured by named groups.", style = MaterialTheme.typography.bodySmall)
                    Text(body, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(regex, { regex = it }, label = { Text("Regex") }, minLines = 3)
                    Pick("Channel", Channel.entries.map { it to it.name }, channel) { channel = it ?: Channel.OTHER }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(credit, { credit = it }); Text("This is money received") }
                    TextButton(onClick = { result = vm.testRegex(body, regex, channel, credit) }) { Text("Test on this SMS") }
                    if (result.isNotEmpty()) Text(result)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.saveParserRule(r, regex, channel, credit) { n -> info = "Rule saved; $n unparsed SMS now parsed" }; ruling = null }) { Text("Save rule") }
            },
            dismissButton = { TextButton(onClick = { ruling = null }) { Text("Cancel") } },
        )
    }
}
