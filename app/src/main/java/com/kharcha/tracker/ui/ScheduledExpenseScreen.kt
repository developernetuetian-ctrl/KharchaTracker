package com.kharcha.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.tracker.data.db.ScheduledExpenseEntity
import com.kharcha.tracker.util.Money
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kharcha.tracker.widget.WidgetIcons
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduledExpenseScreen(vm: ScheduledExpenseViewModel = hiltViewModel(), editId: Long = 0L) {
    val pending by vm.pending.collectAsState()
    val heads by vm.heads.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ScheduledExpenseEntity?>(null) }

    LaunchedEffect(editId) {
        if (editId != 0L) {
            // Find the expense to edit if it exists
            // Since pending is a state flow, we wait for it to be populated
        }
    }

    // Automatically trigger edit if editId is provided
    if (editId != 0L && editingExpense == null) {
        val toEdit = pending.find { it.id == editId }
        if (toEdit != null) {
            editingExpense = toEdit
            showAddDialog = true
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { 
                editingExpense = null
                showAddDialog = true 
            }) {
                Icon(Icons.Default.Add, "Schedule Expense")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = pad.calculateTopPadding() + 16.dp,
                bottom = pad.calculateBottomPadding() + 80.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("Scheduled Expenses", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(16.dp))
            }
            if (pending.isEmpty()) {
                item { Text("No scheduled expenses.") }
            } else {
                items(pending) { se ->
                    ScheduledExpenseItem(
                        se = se,
                        headName = heads.find { it.id == se.categoryId }?.name,
                        onDelete = { vm.delete(se) },
                        onMarkPaid = { vm.markPaid(se) },
                        onMarkUnpaid = { vm.markUnpaid(se) },
                        onEdit = { 
                            editingExpense = se
                            showAddDialog = true
                        }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddScheduledExpenseDialog(
            heads = heads, 
            editingExpense = editingExpense,
            onDismiss = { 
                showAddDialog = false
                editingExpense = null
            },
            onDelete = {
                editingExpense?.let { vm.delete(it) }
                showAddDialog = false
                editingExpense = null
            }
        ) { amount, headId, note, time, isMonthly, notified, iconKey ->
            vm.schedule(amount, headId, note, time, isMonthly, notified, editingExpense?.id ?: 0L, iconKey)
            showAddDialog = false
            editingExpense = null
        }
    }
}

@Composable
private fun ScheduledExpenseItem(
    se: ScheduledExpenseEntity,
    headName: String?,
    onDelete: () -> Unit,
    onMarkPaid: () -> Unit,
    onMarkUnpaid: () -> Unit,
    onEdit: () -> Unit
) {
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(se.scheduledAt), ZoneId.systemDefault())
    val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm")
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Money.format(se.amountMinor, se.currency), style = MaterialTheme.typography.titleLarge)
                if (se.notified) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text("Paid") },
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                Text(headName ?: "No Category", style = MaterialTheme.typography.bodyMedium)
                Text(se.note ?: "No note", style = MaterialTheme.typography.bodySmall)
                val freq = if (se.isMonthly) " (Monthly)" else ""
                Text("Due: ${dt.format(fmt)}$freq", style = MaterialTheme.typography.labelSmall)
            }
            
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, "Edit")
            }

            if (!se.notified) {
                IconButton(onClick = onMarkPaid) {
                    Icon(Icons.Default.Check, "Mark Paid")
                }
            } else {
                IconButton(onClick = onMarkUnpaid) {
                    Icon(Icons.Default.Close, "Mark Unpaid")
                }
            }

            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Delete")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddScheduledExpenseDialog(
    heads: List<com.kharcha.tracker.data.db.CategoryEntity>,
    editingExpense: ScheduledExpenseEntity? = null,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (Long, Long?, String?, Long, Boolean, Boolean, String?) -> Unit
) {
    var amount by remember { 
        mutableStateOf(editingExpense?.amountMinor?.let { (it / 100.0).toString() } ?: "") 
    }
    var headId by remember { mutableStateOf<Long?>(editingExpense?.categoryId) }
    var note by remember { mutableStateOf(editingExpense?.note ?: "") }
    var isMonthly by remember { mutableStateOf(editingExpense?.isMonthly ?: false) }
    var notified by remember { mutableStateOf(editingExpense?.notified ?: false) }
    var iconKey by remember { mutableStateOf(editingExpense?.iconKey) }
    var expanded by remember { mutableStateOf(false) }

    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = editingExpense?.scheduledAt ?: System.currentTimeMillis()
    )
    
    val initialTime = editingExpense?.scheduledAt?.let { 
        LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())
    } ?: LocalDateTime.now()

    val timePickerState = rememberTimePickerState(
        initialHour = initialTime.hour,
        initialMinute = initialTime.minute
    )
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd MMM yyyy") }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }

    val expenseHeads = remember(heads) {
        heads.filter { it.kind == com.kharcha.tracker.data.db.CategoryKind.EXPENSE }
    }
    
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Schedule Expense", style = MaterialTheme.typography.headlineSmall)
            
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Amount") },
                placeholder = { Text("0.00") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = expenseHeads.find { it.id == headId }?.name ?: "Select Category",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Category") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    expenseHeads.forEach { h ->
                        DropdownMenuItem(
                            text = { Text(h.name) },
                            onClick = {
                                headId = h.id
                                expanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                }
            }
            
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (Optional)") },
                modifier = Modifier.fillMaxWidth()
            )

            Text("Widget icon", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // First tile = automatic (follows the category's icon).
                val autoSel = iconKey == null
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(if (autoSel) 2.dp else 1.dp, if (autoSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .clickable { iconKey = null }, contentAlignment = Alignment.Center) { Text("Auto", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                WidgetIcons.all.forEach { wi ->
                    val sel = iconKey == wi.key
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(if (sel) 2.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { iconKey = wi.key }, contentAlignment = Alignment.Center) {
                        Icon(androidx.compose.ui.res.painterResource(wi.drawable), wi.label, tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { notified = !notified }) {
                Checkbox(checked = notified, onCheckedChange = { notified = it })
                Text("Mark as Paid", style = MaterialTheme.typography.bodyMedium)
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { isMonthly = !isMonthly }) {
                Checkbox(checked = isMonthly, onCheckedChange = { isMonthly = it })
                Text("Recurring Monthly", style = MaterialTheme.typography.bodyMedium)
            }
            
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = datePickerState.selectedDateMillis?.let {
                            Instant.ofEpochMilli(it).atZone(ZoneId.of("UTC")).toLocalDate().format(dateFormatter)
                        } ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Date") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(modifier = Modifier.matchParentSize().clickable { showDatePicker = true })
                }
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = LocalTime.of(timePickerState.hour, timePickerState.minute).format(timeFormatter),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Time") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(modifier = Modifier.matchParentSize().clickable { showTimePicker = true })
                }
            }
            
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                enabled = amount.isNotEmpty(),
                onClick = {
                    val amt = com.kharcha.parser.RegexBankParser.toMinor(amount) ?: 0L
                    val date = Instant.ofEpochMilli(datePickerState.selectedDateMillis ?: System.currentTimeMillis())
                        .atZone(ZoneId.of("UTC")).toLocalDate()
                    val t = LocalTime.of(timePickerState.hour, timePickerState.minute)
                    val scheduledAt = date.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    onSave(amt, headId, note.ifBlank { null }, scheduledAt, isMonthly, notified, iconKey)
                }
            ) { Text(if (editingExpense == null) "Schedule" else "Update") }

            if (editingExpense != null && onDelete != null) {
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = onDelete
                ) { Text("Delete expense") }
            }
            
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        Dialog(onDismissRequest = { showTimePicker = false }) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp,
                modifier = Modifier.width(IntrinsicSize.Min).height(IntrinsicSize.Min).background(MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp), text = "Select Time", style = MaterialTheme.typography.labelMedium)
                    TimePicker(state = timePickerState)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
                        TextButton(onClick = { showTimePicker = false }) { Text("OK") }
                    }
                }
            }
        }
    }
}
