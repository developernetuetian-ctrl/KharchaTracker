package com.kharcha.tracker.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.parser.FixedOrVariable
import com.kharcha.parser.NeedWantSaving
import com.kharcha.parser.RegexBankParser
import com.kharcha.parser.TxType
import com.kharcha.tracker.BuildConfig
import com.kharcha.tracker.data.Categorizer
import com.kharcha.tracker.data.ManualChoice
import com.kharcha.tracker.data.SplitPart
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.notify.TxNotifier
import com.kharcha.tracker.util.Money
import dagger.hilt.android.AndroidEntryPoint

/** Translucent host for the categorize bottom sheet; opened from notifications and from the list. */
@AndroidEntryPoint
class CategorizeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.DEBUG) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val txId = intent.getLongExtra(TxNotifier.EXTRA_TX, -1)
        if (txId < 0) { finish(); return }
        setContent { KharchaTheme { CategorizeSheet(txId) { finish() } } }
    }
}

private class SplitRow(amount: String = "", head: Long? = null, sub: Long? = null) {
    var amount by mutableStateOf(amount)
    var head by mutableStateOf(head)
    var sub by mutableStateOf(sub)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategorizeSheet(txId: Long, vm: CategorizeViewModel = hiltViewModel(), onDone: () -> Unit) {
    LaunchedEffect(txId) { vm.load(txId) }
    val row by vm.tx.collectAsState()
    val heads by vm.heads.collectAsState()
    val subs by vm.subs.collectAsState()
    val tags by vm.existingTags.collectAsState()
    val tx = row?.tx ?: return

    var type by remember(tx.id) { mutableStateOf(tx.type) }
    var head by remember(tx.id) { mutableStateOf(tx.categoryId) }
    var sub by remember(tx.id) { mutableStateOf(tx.subCategoryId) }
    var fv by remember(tx.id) { mutableStateOf(tx.fixedOrVariable) }
    var nws by remember(tx.id) { mutableStateOf(tx.needWantSaving) }
    var note by remember(tx.id) { mutableStateOf(tx.note.orEmpty()) }
    var tagText by remember(tx.id, tags) { mutableStateOf(tags.joinToString(", ")) }
    var always by remember { mutableStateOf(true) }
    var split by remember { mutableStateOf(false) }
    var headExpanded by remember { mutableStateOf(false) }
    var subExpanded by remember { mutableStateOf(false) }
    val parts = remember { mutableStateListOf(SplitRow(), SplitRow()) }

    val headName = heads.firstOrNull { it.id == head }?.name
    val splitSum = parts.sumOf { RegexBankParser.toMinor(it.amount) ?: 0L }
    val splitOk = parts.size >= 2 && splitSum == tx.amountMinor && parts.all { it.head != null }
    val needsHead = type == TxType.EXPENSE || type == TxType.REFUND
    val canSave = if (split) splitOk else (!needsHead || head != null)

    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(Money.format(tx.amountMinor, tx.currency), style = MaterialTheme.typography.headlineSmall)
            Text(listOfNotNull(tx.payee, tx.accountHint?.let { "card ••$it" }, tx.channel?.name).joinToString(" · "))
            row?.raw?.body?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(TxType.EXPENSE to "Expense", TxType.INCOME to "Income", TxType.OWN_TRANSFER to "Own transfer", TxType.REFUND to "Refund").forEach { (t, label) ->
                    FilterChip(type == t, { type = t }, label = { Text(label) })
                }
            }

            if (!split && needsHead) {
                ExposedDropdownMenuBox(
                    expanded = headExpanded,
                    onExpandedChange = { headExpanded = !headExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = headName ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = headExpanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = headExpanded,
                        onDismissRequest = { headExpanded = false }
                    ) {
                        heads.filter { it.kind.name == "EXPENSE" }.forEach { h ->
                            DropdownMenuItem(
                                text = { Text(h.name) },
                                onClick = {
                                    head = h.id
                                    sub = null
                                    headExpanded = false
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                        }
                    }
                }

                val mySubs = subs.filter { it.categoryId == head }
                if (mySubs.isNotEmpty() || sub != null) {
                    ExposedDropdownMenuBox(
                        expanded = subExpanded,
                        onExpandedChange = { subExpanded = !subExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = subs.firstOrNull { it.id == sub }?.name ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Sub-category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = subExpanded) },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = subExpanded,
                            onDismissRequest = { subExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("None") },
                                onClick = {
                                    sub = null
                                    subExpanded = false
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                            mySubs.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.name) },
                                    onClick = {
                                        sub = s.id
                                        subExpanded = false
                                    },
                                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                                )
                            }
                        }
                    }
                }
            }

            if (needsHead) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(split, { split = it })
                    Text("  Split this transaction")
                }
            }
            if (split) {
                Text("Total ${Money.format(tx.amountMinor)} · assigned ${Money.format(splitSum)}", style = MaterialTheme.typography.labelLarge)
                parts.forEachIndexed { idx, p ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(p.amount, { p.amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") }, singleLine = true, modifier = Modifier.weight(1f))
                        var open by remember { mutableStateOf(false) }
                        Column(Modifier.weight(1f)) {
                            TextButton(onClick = { open = true }) { Text(heads.firstOrNull { it.id == p.head }?.name ?: "Pick head") }
                            DropdownMenu(open, { open = false }) {
                                heads.filter { it.kind.name == "EXPENSE" }.forEach { h ->
                                    DropdownMenuItem(text = { Text(h.name) }, onClick = { p.head = h.id; open = false })
                                }
                            }
                        }
                        if (parts.size > 2) TextButton(onClick = { parts.removeAt(idx) }) { Text("✕") }
                    }
                }
                TextButton(onClick = { parts.add(SplitRow()) }) { Text("Add part") }
            }

            Text("Fixed or variable", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FixedOrVariable.entries.forEach { v -> FilterChip(fv == v, { fv = if (fv == v) null else v }, label = { Text(v.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
            }
            Text("Need / want / saving", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeedWantSaving.entries.forEach { v -> FilterChip(nws == v, { nws = if (nws == v) null else v }, label = { Text(v.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
            }

            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(tagText, { tagText = it }, label = { Text("Tags (comma separated, e.g. reimbursable)") }, modifier = Modifier.fillMaxWidth())

            if (!split && tx.status != TxStatus.UNPARSED) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(always, { always = it })
                    Text(
                        "Always categorize ${Categorizer.ruleLabel(tx)} as ${when { type == TxType.OWN_TRANSFER -> "Own Transfer"; type == TxType.INCOME -> "Income"; else -> headName ?: "this head" }}?",
                        Modifier.weight(1f),
                    )
                }
            }

            Button(
                enabled = canSave, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val tagList = tagText.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                    if (split) {
                        vm.saveSplit(tx.id, parts.map { SplitPart(RegexBankParser.toMinor(it.amount) ?: 0, it.head, it.sub) }, note, tagList, onDone)
                    } else {
                        vm.save(
                            tx.id,
                            ManualChoice(
                                categoryId = if (needsHead) head else null, subCategoryId = if (needsHead) sub else null,
                                type = type, fixedOrVariable = fv, needWantSaving = nws, note = note, tags = tagList, alwaysRule = always,
                            ),
                            onDone,
                        )
                    }
                },
            ) { Text("Save") }
        }
    }
}
