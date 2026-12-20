package com.kharcha.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.parser.Channel
import com.kharcha.parser.FixedOrVariable
import com.kharcha.parser.NeedWantSaving
import com.kharcha.parser.RegexBankParser
import com.kharcha.parser.TxType
import com.kharcha.tracker.data.db.BeneficiaryEntity
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.RuleEntity
import com.kharcha.tracker.data.db.SubCategoryEntity
import com.kharcha.tracker.data.db.TxWithRaw
import com.kharcha.tracker.util.Money

@Composable
fun ManageScreen(vm: ManageViewModel = hiltViewModel()) {
    var section by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Rules", "Beneficiaries", "Heads").forEachIndexed { i, s ->
                FilterChip(section == i, { section = i }, label = { Text(s) })
            }
        }
        when (section) {
            0 -> RulesSection(vm)
            1 -> BeneficiariesSection(vm)
            else -> HeadsSection(vm)
        }
    }
}

private fun headLabel(heads: List<CategoryEntity>, subs: List<SubCategoryEntity>, h: Long?, s: Long?): String =
    listOfNotNull(heads.firstOrNull { it.id == h }?.name, subs.firstOrNull { it.id == s }?.name).joinToString(" > ").ifEmpty { "—" }

// ---------------------------------------------------------------- rules

@Composable
private fun RulesSection(vm: ManageViewModel) {
    val rules by vm.rules.collectAsState()
    val heads by vm.heads.collectAsState()
    val subs by vm.subs.collectAsState()
    var editing by remember { mutableStateOf<RuleEntity?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { creating = true }) { Text("Add rule") }
        if (rules.isEmpty()) Text("No rules yet. They are created when you leave \"Always categorize…\" ticked, or add one here.")
        rules.forEach { r ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(describeMatch(r), style = MaterialTheme.typography.titleSmall)
                        Text("→ " + describeAction(r, heads, subs))
                        Text("priority ${r.priority}", style = MaterialTheme.typography.labelSmall)
                        Row {
                            TextButton(onClick = { editing = r }) { Text("Edit") }
                            TextButton(onClick = { vm.deleteRule(r) }) { Text("Delete") }
                        }
                    }
                    Switch(r.enabled, { vm.setRuleEnabled(r, it) })
                }
            }
        }
    }
    if (creating || editing != null) {
        RuleEditor(vm, editing, heads, subs, onClose = { creating = false; editing = null })
    }
}

private fun describeMatch(r: RuleEntity): String = listOfNotNull(
    r.payeeEquals?.let { "payee = $it" }, r.payeeContains?.let { "payee contains $it" },
    r.accountHint?.let { "card ••$it" }, r.beneficiaryAccount?.let { "account $it" }, r.channel?.let { "channel ${it.name}" },
    r.bodyKeyword?.let { "SMS has \"$it\"" },
    if (r.minAmountMinor != null || r.maxAmountMinor != null) "amount ${r.minAmountMinor?.let { Money.format(it) } ?: "…"} – ${r.maxAmountMinor?.let { Money.format(it) } ?: "…"}" else null,
).joinToString(" · ").ifEmpty { "(no conditions)" }

private fun describeAction(r: RuleEntity, heads: List<CategoryEntity>, subs: List<SubCategoryEntity>): String = listOfNotNull(
    r.categoryId?.let { headLabel(heads, subs, it, r.subCategoryId) },
    r.setType?.let { if (it == TxType.OWN_TRANSFER) "Own Transfer" else it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
    r.fixedOrVariable?.name?.lowercase(), r.needWantSaving?.name?.lowercase(),
).joinToString(", ").ifEmpty { "—" }

@Composable
fun <T> Pick(label: String, options: List<Pair<T?, String>>, selected: T?, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label: ", style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = { open = true }) { Text(options.firstOrNull { it.first == selected }?.second ?: "Any") }
        DropdownMenu(open, { open = false }) {
            options.forEach { (v, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(v); open = false }) }
        }
    }
}

private fun money(minor: Long?) = minor?.let { "%.2f".format(it / 100.0) }.orEmpty()

@Composable
private fun RuleEditor(vm: ManageViewModel, existing: RuleEntity?, heads: List<CategoryEntity>, subs: List<SubCategoryEntity>, onClose: () -> Unit) {
    var payeeEq by remember { mutableStateOf(existing?.payeeEquals.orEmpty()) }
    var payeeCont by remember { mutableStateOf(existing?.payeeContains.orEmpty()) }
    var card by remember { mutableStateOf(existing?.accountHint.orEmpty()) }
    var ben by remember { mutableStateOf(existing?.beneficiaryAccount.orEmpty()) }
    var channel by remember { mutableStateOf(existing?.channel) }
    var min by remember { mutableStateOf(money(existing?.minAmountMinor)) }
    var max by remember { mutableStateOf(money(existing?.maxAmountMinor)) }
    var kw by remember { mutableStateOf(existing?.bodyKeyword.orEmpty()) }
    var head by remember { mutableStateOf(existing?.categoryId) }
    var sub by remember { mutableStateOf(existing?.subCategoryId) }
    var setType by remember { mutableStateOf(existing?.setType) }
    var fv by remember { mutableStateOf(existing?.fixedOrVariable) }
    var nws by remember { mutableStateOf(existing?.needWantSaving) }
    var prio by remember { mutableStateOf((existing?.priority ?: 10).toString()) }
    var applyPast by remember { mutableStateOf(true) }
    var includeCat by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<List<TxWithRaw>?>(null) }
    var applied by remember { mutableStateOf<Int?>(null) }

    fun draft() = RuleEntity(
        id = existing?.id ?: 0, priority = prio.toIntOrNull() ?: 0, enabled = existing?.enabled ?: true,
        payeeEquals = payeeEq.trim().ifEmpty { null }, payeeContains = payeeCont.trim().ifEmpty { null },
        beneficiaryAccount = ben.trim().ifEmpty { null }, accountHint = card.trim().ifEmpty { null },
        channel = channel, minAmountMinor = RegexBankParser.toMinor(min), maxAmountMinor = RegexBankParser.toMinor(max),
        bodyKeyword = kw.trim().ifEmpty { null }, categoryId = head, subCategoryId = sub, setType = setType,
        fixedOrVariable = fv, needWantSaving = nws,
    )

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (existing == null) "New rule" else "Edit rule") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("When (all filled fields must match)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(payeeEq, { payeeEq = it }, label = { Text("Payee equals") }, singleLine = true)
                OutlinedTextField(payeeCont, { payeeCont = it }, label = { Text("Payee contains") }, singleLine = true)
                OutlinedTextField(card, { card = it.filter(Char::isDigit).take(4) }, label = { Text("Card last 4") }, singleLine = true)
                OutlinedTextField(ben, { ben = it }, label = { Text("Beneficiary account / IBAN") }, singleLine = true)
                Pick("Channel", listOf<Pair<Channel?, String>>(null to "Any") + Channel.entries.map { it to it.name }, channel) { channel = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(min, { min = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Min amount") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(max, { max = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Max amount") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(kw, { kw = it }, label = { Text("Keyword in SMS") }, singleLine = true)

                Text("Then", style = MaterialTheme.typography.titleSmall)
                Pick("Head", listOf<Pair<Long?, String>>(null to "None") + heads.filter { !it.archived }.map { it.id to it.name }, head) { head = it; sub = null }
                Pick("Sub-category", listOf<Pair<Long?, String>>(null to "None") + subs.filter { it.categoryId == head }.map { it.id to it.name }, sub) { sub = it }
                Pick("Mark as", listOf<Pair<TxType?, String>>(null to "No change", TxType.INCOME to "Income", TxType.OWN_TRANSFER to "Own Transfer"), setType) { setType = it }
                Pick("Fixed/variable", listOf<Pair<FixedOrVariable?, String>>(null to "No change") + FixedOrVariable.entries.map { it to it.name }, fv) { fv = it }
                Pick("Need/want", listOf<Pair<NeedWantSaving?, String>>(null to "No change") + NeedWantSaving.entries.map { it to it.name }, nws) { nws = it }
                OutlinedTextField(prio, { prio = it.filter(Char::isDigit) }, label = { Text("Priority (higher wins)") }, singleLine = true)

                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(applyPast, { applyPast = it }); Text("Apply to past pending transactions") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(includeCat, { includeCat = it }, enabled = applyPast); Text("…and already categorized ones") }

                TextButton(onClick = { vm.testRule(draft()) { testResult = it } }) { Text("Test rule on past transactions") }
                testResult?.let { list ->
                    Text("Matches ${list.size} transaction(s)", style = MaterialTheme.typography.titleSmall)
                    list.take(5).forEach { Text("• ${Money.format(it.tx.amountMinor)} ${it.tx.payee ?: it.tx.accountHint?.let { c -> "card ••$c" } ?: ""}", style = MaterialTheme.typography.bodySmall) }
                    if (list.size > 5) Text("…and ${list.size - 5} more", style = MaterialTheme.typography.bodySmall)
                }
                applied?.let { Text("Applied to $it past transaction(s)") }
            }
        },
        confirmButton = {
            val d = draft()
            val hasCond = listOf(d.payeeEquals, d.payeeContains, d.accountHint, d.beneficiaryAccount, d.bodyKeyword).any { it != null } ||
                d.channel != null || d.minAmountMinor != null || d.maxAmountMinor != null
            val hasAction = d.categoryId != null || d.setType != null || d.fixedOrVariable != null || d.needWantSaving != null
            TextButton(enabled = hasCond && hasAction, onClick = { vm.saveRule(d, applyPast, includeCat) { n -> applied = n; onClose() } }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- beneficiaries

@Composable
private fun BeneficiariesSection(vm: ManageViewModel) {
    val bens by vm.beneficiaries.collectAsState()
    val heads by vm.heads.collectAsState()
    val subs by vm.subs.collectAsState()
    var name by remember { mutableStateOf("") }
    var acct by remember { mutableStateOf("") }
    var head by remember { mutableStateOf<Long?>(null) }
    var sub by remember { mutableStateOf<Long?>(null) }
    var own by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Transfers to a stored account are categorized automatically (lowest priority, below your rules).")
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(acct, { acct = it }, label = { Text("Bank account / IBAN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(own, { own = it }); Text("  This is my own account / wallet") }
        if (!own) {
            Pick("Head", listOf<Pair<Long?, String>>(null to "None") + heads.filter { !it.archived }.map { it.id to it.name }, head) { head = it; sub = null }
            Pick("Sub-category", listOf<Pair<Long?, String>>(null to "None") + subs.filter { it.categoryId == head }.map { it.id to it.name }, sub) { sub = it }
        }
        Button(enabled = name.isNotBlank() && acct.isNotBlank() && (own || head != null), onClick = {
            vm.addBeneficiary(BeneficiaryEntity(name = name.trim(), account = acct.trim(), defaultCategoryId = if (own) null else head, defaultSubCategoryId = if (own) null else sub, defaultType = if (own) TxType.OWN_TRANSFER else null))
            name = ""; acct = ""; head = null; sub = null; own = false
        }) { Text("Add beneficiary") }

        bens.forEach { b ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.name, style = MaterialTheme.typography.titleSmall)
                        Text(com.kharcha.tracker.util.Mask.account(b.account).orEmpty())
                        Text("→ " + if (b.defaultType == TxType.OWN_TRANSFER) "Own Transfer" else headLabel(heads, subs, b.defaultCategoryId, b.defaultSubCategoryId))
                    }
                    TextButton(onClick = { vm.deleteBeneficiary(b) }) { Text("Delete") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- heads

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeadsSection(vm: ManageViewModel) {
    val heads by vm.heads.collectAsState()
    val subs by vm.subs.collectAsState()
    var newHead by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<CategoryEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var subFor by remember { mutableStateOf<CategoryEntity?>(null) }
    var subText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(newHead, { newHead = it }, label = { Text("New head") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { vm.addHead(newHead); newHead = "" }) { Text("Add") }
        }
        heads.forEach { h ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(h.name + if (h.archived) "  (archived)" else "", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        subs.filter { it.categoryId == h.id }.forEach { s -> FilterChip(false, {}, label = { Text(s.name) }) }
                    }
                    Row {
                        TextButton(onClick = { vm.move(h, -1) }) { Text("↑") }
                        TextButton(onClick = { vm.move(h, 1) }) { Text("↓") }
                        TextButton(onClick = { renaming = h; renameText = h.name }) { Text("Rename") }
                        TextButton(onClick = { subFor = h; subText = "" }) { Text("+ Sub") }
                        TextButton(onClick = { vm.setArchived(h, !h.archived) }) { Text(if (h.archived) "Restore" else "Archive") }
                    }
                }
            }
        }
    }
    renaming?.let { h ->
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text("Rename head") },
            text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.renameHead(h, renameText); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    subFor?.let { h ->
        AlertDialog(
            onDismissRequest = { subFor = null }, title = { Text("New sub-category in ${h.name}") },
            text = { OutlinedTextField(subText, { subText = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.addSub(h.id, subText); subFor = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { subFor = null }) { Text("Cancel") } },
        )
    }
}
