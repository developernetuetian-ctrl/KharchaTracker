package com.kharcha.tracker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.SubCategoryEntity
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.util.Money
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val zone: ZoneId get() = ZoneId.systemDefault()
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

/** One transaction row: icon tile, title, meta, amount and category label. Used on Home and History. */
@Composable
fun TxRow(r: TxWithRaw, heads: List<CategoryEntity>, subs: List<SubCategoryEntity>, onClick: () -> Unit) {
    val t = r.tx
    val cs = MaterialTheme.colorScheme
    val head = heads.firstOrNull { it.id == t.categoryId }
    val label = when {
        t.status == TxStatus.UNPARSED -> "Unparsed"
        t.status == TxStatus.PENDING -> "Pending"
        t.type == TxType.OWN_TRANSFER -> "Own transfer"
        head != null -> listOfNotNull(head.name, subs.firstOrNull { it.id == t.subCategoryId }?.name).joinToString(" › ")
        t.type == TxType.INCOME -> "Income"
        else -> "Split"
    }
    val title = when {
        t.status == TxStatus.UNPARSED -> r.raw?.body?.take(40) ?: "Unparsed SMS"
        else -> t.payee ?: t.accountHint?.let { "Card ••$it" } ?: t.channel?.name ?: "Transaction"
    }
    SurfaceCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(iconFor(head?.icon ?: "category"), head?.colorArgb?.toColor() ?: cs.outline)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(label + " · " + timeFmt.format(Instant.ofEpochMilli(t.dateTime).atZone(zone)), style = MaterialTheme.typography.bodySmall,
                    color = if (t.status == TxStatus.PENDING) cs.tertiary else cs.onSurfaceVariant, maxLines = 1)
            }
            if (t.status != TxStatus.UNPARSED) {
                val income = t.type == TxType.INCOME || t.type == TxType.REFUND
                Text((if (income) "+" else "") + Money.format(t.amountMinor, t.currency), fontWeight = FontWeight.Bold, color = if (income) cs.primary else cs.onSurface)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onOpenTx: (Long) -> Unit, editRequest: (TransactionEntity) -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsState()
    val heads by vm.heads.collectAsState()
    val subs by vm.subs.collectAsState()
    val filter by vm.filter.collectAsState()
    var showFilters by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<TransactionEntity?>(null) }

    val grouped = remember(rows) { rows.groupBy { Instant.ofEpochMilli(it.tx.dateTime).atZone(zone).toLocalDate() }.toSortedMap(compareByDescending { it }) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                filter.query, { q -> vm.update { it.copy(query = q) } }, singleLine = true, placeholder = { Text("Search payee, note, SMS…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showFilters = true }) {
                Icon(Icons.Filled.FilterList, "Filters", tint = if (filter.active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
            }
        }
        if (rows.isEmpty()) Text("No transactions match.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grouped.forEach { (day, list) ->
                item(key = "h$day") {
                    val spent = list.filter { it.tx.type == TxType.EXPENSE }.sumOf { it.tx.amountMinor }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Caption(if (day == LocalDate.now()) "Today" else if (day == LocalDate.now().minusDays(1)) "Yesterday" else day.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")))
                        Caption(Money.format(spent))
                    }
                }
                items(list, key = { it.tx.id }) { r ->
                    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                        when (v) {
                            SwipeToDismissBoxValue.StartToEnd -> onOpenTx(r.tx.id)        // categorize / split
                            SwipeToDismissBoxValue.EndToStart -> toDelete = r.tx          // delete (confirmed)
                            else -> {}
                        }
                        false // always snap back
                    })
                    SwipeToDismissBox(state, backgroundContent = {
                        val dir = state.dismissDirection
                        Box(Modifier.fillMaxSize().background(if (dir == SwipeToDismissBoxValue.EndToStart) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium).padding(horizontal = 20.dp),
                            contentAlignment = if (dir == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart) {
                            Text(if (dir == SwipeToDismissBoxValue.EndToStart) "Delete" else "Categorize / split", fontWeight = FontWeight.Bold)
                        }
                    }) {
                        Box {
                            TxRow(r, heads, subs) { onOpenTx(r.tx.id) }
                            var menu by remember { mutableStateOf(false) }
                            Box(Modifier.align(Alignment.TopEnd)) {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", modifier = Modifier.padding(0.dp)) }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem(text = { Text("Categorize / split") }, onClick = { menu = false; onOpenTx(r.tx.id) })
                                    DropdownMenuItem(text = { Text("Edit details") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; editRequest(r.tx) })
                                    DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; toDelete = r.tx })
                                }
                            }
                        }
                    }
                }
            }
            item { Box(Modifier.padding(40.dp)) }
        }
    }

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null }, title = { Text("Delete transaction?") },
            text = { Text("${Money.format(t.amountMinor, t.currency)} ${t.payee ?: ""} will be removed. The stored SMS copy stays in the database.") },
            confirmButton = { TextButton(onClick = { vm.delete(t); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
    if (showFilters) FilterSheet(filter, heads.filter { !it.archived }, { showFilters = false }) { f -> vm.update { f.copy(query = it.query) } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(f: HistoryFilter, heads: List<CategoryEntity>, onClose: () -> Unit, onApply: (HistoryFilter) -> Unit) {
    var cur by remember { mutableStateOf(f) }
    var min by remember { mutableStateOf(f.minMinor?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    var max by remember { mutableStateOf(f.maxMinor?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    var from by remember { mutableStateOf(f.from?.toString().orEmpty()) }
    var to by remember { mutableStateOf(f.to?.toString().orEmpty()) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Filters", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = LocalDate.now()
                FilterChip(false, { from = today.withDayOfMonth(1).toString(); to = today.toString() }, label = { Text("This month") })
                FilterChip(false, { from = today.minusDays(30).toString(); to = today.toString() }, label = { Text("Last 30 days") })
                FilterChip(false, { from = ""; to = "" }, label = { Text("All time") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(from, { from = it }, label = { Text("From (yyyy-mm-dd)") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(to, { to = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Pick("Head", listOf<Pair<Long?, String>>(null to "Any") + heads.map { it.id to it.name }, cur.headId) { cur = cur.copy(headId = it) }
            Pick("Channel", listOf<Pair<Channel?, String>>(null to "Any") + Channel.entries.map { it to it.name }, cur.channel) { cur = cur.copy(channel = it) }
            Pick("Status", listOf<Pair<TxStatus?, String>>(null to "Any") + TxStatus.entries.map { it to it.name }, cur.status) { cur = cur.copy(status = it) }
            OutlinedTextField(cur.payee, { cur = cur.copy(payee = it) }, label = { Text("Payee contains") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(min, { min = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Min amount") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(max, { max = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Max amount") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onApply(HistoryFilter()); onClose() }) { Text("Clear") }
                Button(onClick = {
                    onApply(cur.copy(minMinor = RegexBankParser.toMinor(min), maxMinor = RegexBankParser.toMinor(max),
                        from = runCatching { LocalDate.parse(from.trim()) }.getOrNull(), to = runCatching { LocalDate.parse(to.trim()) }.getOrNull()))
                    onClose()
                }, modifier = Modifier.weight(1f)) { Text("Apply") }
            }
        }
    }
}

/** Add (existing == null) or edit a transaction by hand: cash purchases, missed SMS, corrections. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualEntryDialog(existing: TransactionEntity?, heads: List<CategoryEntity>, subs: List<SubCategoryEntity>, onDismiss: () -> Unit, onSave: (TransactionEntity, Long?, Long?) -> Unit) {
    val now = LocalDateTime.now()
    val initial = existing?.let { Instant.ofEpochMilli(it.dateTime).atZone(zone).toLocalDateTime() } ?: now
    var amount by remember { mutableStateOf(existing?.let { "%.2f".format(it.amountMinor / 100.0) }.orEmpty()) }
    var payee by remember { mutableStateOf(existing?.payee.orEmpty()) }
    var date by remember { mutableStateOf(initial.toLocalDate().toString()) }
    var time by remember { mutableStateOf(timeFmt.format(initial)) }
    var type by remember { mutableStateOf(existing?.type ?: TxType.EXPENSE) }
    var channel by remember { mutableStateOf(existing?.channel) }
    var head by remember { mutableStateOf(existing?.categoryId) }
    var sub by remember { mutableStateOf(existing?.subCategoryId) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    val minor = RegexBankParser.toMinor(amount)
    val dateTime = runCatching { LocalDate.parse(date.trim()).atTime(java.time.LocalTime.parse(time.trim())) }.getOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add transaction" else "Edit transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TxType.EXPENSE to "Expense", TxType.INCOME to "Income", TxType.OWN_TRANSFER to "Own transfer", TxType.REFUND to "Refund").forEach { (t, l) ->
                        FilterChip(type == t, { type = t }, label = { Text(l) })
                    }
                }
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, singleLine = true)
                OutlinedTextField(payee, { payee = it }, label = { Text("Payee / what for") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(date, { date = it }, label = { Text("Date") }, singleLine = true, isError = dateTime == null, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(time, { time = it }, label = { Text("Time") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Pick("Channel", listOf<Pair<Channel?, String>>(null to "Cash / manual") + Channel.entries.map { it to it.name }, channel) { channel = it }
                if (type == TxType.EXPENSE || type == TxType.REFUND) {
                    Pick("Head", listOf<Pair<Long?, String>>(null to "Decide later") + heads.filter { !it.archived && it.kind.name == "EXPENSE" }.map { it.id to it.name }, head) { head = it; sub = null }
                    if (head != null) Pick("Sub", listOf<Pair<Long?, String>>(null to "None") + subs.filter { it.categoryId == head }.map { it.id to it.name }, sub) { sub = it }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note") })
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0 && dateTime != null, onClick = {
                val t = (existing ?: TransactionEntity(
                    amountMinor = 0, currency = "PKR", type = type, dateTime = 0, payee = null, channel = null, reference = null, accountHint = null,
                    beneficiaryAccount = null, balanceAfterMinor = null, status = TxStatus.PENDING, rawSmsId = null, createdAt = 0, updatedAt = 0,
                )).copy(amountMinor = minor!!, type = type, dateTime = dateTime!!.atZone(zone).toInstant().toEpochMilli(), payee = payee.ifBlank { null }, channel = channel, note = note.ifBlank { null })
                onSave(t, if (type == TxType.EXPENSE || type == TxType.REFUND) head else null, if (type == TxType.EXPENSE || type == TxType.REFUND) sub else null)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
