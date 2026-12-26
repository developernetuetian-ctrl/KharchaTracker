package com.kharcha.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.parser.Period
import com.kharcha.tracker.R
import com.kharcha.tracker.util.Money
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

sealed interface Route {
    data object Pending : Route
    data object Rules : Route
    data object Budgets : Route
    data object Scheduled : Route
    data object Cash : Route
    data object Recon : Route
    data object Export : Route
    data object Backup : Route
    data class HeadDrill(val headId: Long?) : Route
}

fun periodTitle(p: Period, startDay: Int): String =
    if (startDay <= 1) p.start.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + p.start.year
    else DateTimeFormatter.ofPattern("d MMM").format(p.start) + " – " + DateTimeFormatter.ofPattern("d MMM yyyy").format(p.endExclusive.minusDays(1))

private val palette = listOf(0xFF4DDCC6, 0xFFF2771C, 0xFFFFB95C, 0xFF62E58B, 0xFF9AD0FF, 0xFFFFB4A8).map { Color(it) }

@Composable
fun HomeScreen(onRoute: (Route) -> Unit, onTab: (Int) -> Unit, onTx: (Long) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val title = periodTitle(s.period, s.period.start.dayOfMonth)
    val cs = MaterialTheme.colorScheme
    val today = java.time.LocalDate.now()
    val last = minOf(today, s.period.endExclusive.minusDays(1))
    val range = DateTimeFormatter.ofPattern("MMM d").format(s.period.start) + " – " +
        (if (last.month == s.period.start.month) last.dayOfMonth.toString() else DateTimeFormatter.ofPattern("MMM d").format(last))

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ---- top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                RoundIconButton(Icons.Filled.Menu, "Menu") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    listOf("Pending inbox" to Route.Pending, "Rules & beneficiaries" to Route.Rules, "Budgets" to Route.Budgets, "Cash tracker" to Route.Cash,
                        "Reconciliation" to Route.Recon, "Export & share" to Route.Export, "Backup & restore" to Route.Backup)
                        .forEach { (l, r) -> DropdownMenuItem(text = { Text(l) }, onClick = { menu = false; onRoute(r) }) }
                }
            }
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 12.dp))
            val badge = s.pending + s.unparsed
            Box {
                RoundIconButton(Icons.Filled.Notifications, "Pending") { onRoute(Route.Pending) }
                if (badge > 0) Text(if (badge > 99) "99+" else "$badge", color = cs.onTertiary, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp).background(cs.tertiary, CircleShape).padding(horizontal = 5.dp, vertical = 1.dp))
            }
            Spacer(Modifier.width(8.dp))
            RoundIconButton(Icons.Filled.Settings, "Settings") { onTab(3) }
        }
        HorizontalDivider(color = cs.outlineVariant)

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Caption("This period", cs.primary)
                    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.padding(bottom = 6.dp).clip(CircleShape).background(cs.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CalendarToday, null, Modifier.size(13.dp), tint = cs.onSurfaceVariant)
                    Text("  $range", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            // ---- hero
            val change = if (s.prevSpent > 0) ((s.spent - s.prevSpent) * 100 / s.prevSpent).toInt() else null
            SurfaceCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Total spent this period", Modifier.weight(1f), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    change?.let {
                        val up = it >= 0
                        val c = if (up) cs.secondary else cs.primary
                        Row(Modifier.clip(CircleShape).background(c.copy(alpha = 0.18f)).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (up) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null, Modifier.size(13.dp), tint = c)
                            Text(" ${kotlin.math.abs(it)}%", color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(Money.format(s.spent), fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 6.dp))
                if (s.prevSpent > 0) Text("Compared to ${Money.format(s.prevSpent)} last period", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onTab(2) }, Modifier.weight(1f).height(44.dp), colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)) {
                        Icon(Icons.Filled.BarChart, null, Modifier.size(18.dp)); Text("  View report", fontWeight = FontWeight.SemiBold)
                    }
                    Button(onClick = { onTab(1) }, Modifier.weight(1f).height(44.dp), colors = ButtonDefaults.buttonColors(containerColor = cs.surfaceContainerHigh, contentColor = cs.onSurface)) {
                        Text("Details", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // ---- sms / net saved
            val net = s.income - s.spent
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { StatCard("SMS-tracked", Money.format(s.sms), "Manual: ${Money.format(s.manual)}", Icons.Filled.Sms, cs.primary, cs.onSurface) }
                Box(Modifier.weight(1f)) { StatCard("Net saved", Money.format(net), "Income: ${Money.format(s.income)}", Icons.Filled.AccountBalanceWallet, cs.error, if (net < 0) cs.error else cs.income) }
            }

            if (s.pending + s.unparsed > 0) {
                SurfaceCard(Modifier.clickable { onRoute(Route.Pending) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(cs.tertiary), contentAlignment = Alignment.Center) { Icon(Icons.Filled.MoveToInbox, null, tint = cs.onTertiary) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text("Pending inbox", fontWeight = FontWeight.SemiBold)
                            Text("${s.pending} to categorize" + if (s.unparsed > 0) ", ${s.unparsed} unparsed" else "", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Open", color = cs.primary, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // ---- tabs
            HomeTabs(listOf("Categories", "Budgets", "Activity"), tab) { tab = it }

            when (tab) {
                0 -> CategoriesTab(s, onRoute, onTab)
                1 -> BudgetsTab(s, onRoute)
                else -> ActivityTab(s, onTab, onTx)
            }
            Box(Modifier.size(72.dp)) // room for the FAB
        }
    }
}

@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(18.dp))
    }
}

@Composable
private fun HomeTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)).padding(4.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) cs.primary else Color.Transparent).clickable { onSelect(i) }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(l, color = if (on) cs.onPrimary else cs.onSurfaceVariant, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun CategoriesTab(s: HomeState, onRoute: (Route) -> Unit, onTab: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SurfaceCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Spending distribution", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text("${s.headSpends.size} groups", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val top = s.headSpends.take(3)
                val other = s.headSpends.drop(3).sumOf { it.amount }
                val slices = top.mapIndexed { i, h -> Slice(h.head?.name ?: "Uncategorized", h.amount, palette[i % palette.size]) } +
                    listOfNotNull(if (other > 0) Slice("Other", other, cs.surfaceContainerHighest) else null)
                Donut(slices, compactMoney(s.spent), "Total")
                Box(Modifier.padding(top = 18.dp)) { Legend(slices) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Category breakdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("View all", color = cs.primary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable { onTab(2) })
        }
        if (s.headSpends.isEmpty()) Text("No spending yet this period.", color = cs.onSurfaceVariant)
        s.headSpends.take(6).forEach { h ->
            SurfaceCard(Modifier.clickable { onRoute(Route.HeadDrill(h.head?.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(iconFor(h.head?.icon ?: "category"), h.head?.colorArgb?.toColor() ?: cs.primary, size = 40.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(h.head?.name ?: "Uncategorized", fontWeight = FontWeight.SemiBold)
                        Text(if (h.subNames.isNotEmpty()) h.subNames else "Needs triage", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Money.format(h.amount), fontWeight = FontWeight.SemiBold)
                        if (h.prev > 0) {
                            val p = ((h.amount - h.prev) * 100 / h.prev).toInt()
                            Text("${if (p >= 0) "+" else ""}$p% vs last", color = if (p > 0) cs.secondary else cs.primary, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetsTab(s: HomeState, onRoute: (Route) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { onRoute(Route.Budgets) }, Modifier.weight(1f)) { Text("Manage budgets") }
            OutlinedButton(onClick = { onRoute(Route.Scheduled) }, Modifier.weight(1f)) { Text("Scheduled") }
        }
        if (s.budgets.isEmpty()) SurfaceCard { Text("No budgets set. Track your monthly limits here.", color = cs.onSurfaceVariant) }
        s.budgets.forEach { b ->
            val f = if (b.limit > 0) b.spent.toFloat() / b.limit else 0f
            val c = if (f >= 1f) cs.error else if (f >= 0.8f) cs.secondary else cs.primary
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(iconFor(b.head.icon), b.head.colorArgb.toColor(), size = 40.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(b.head.name, fontWeight = FontWeight.SemiBold)
                        Text("${Money.format(b.spent)} of ${Money.format(b.limit)}", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${(f * 100).toInt()}%", color = c, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.padding(top = 12.dp)) { ProgressBar(f, c) }
            }
        }
    }
}

@Composable
private fun ActivityTab(s: HomeState, onTab: (Int) -> Unit, onTx: (Long) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Latest transactions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("History", color = cs.primary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable { onTab(1) })
        }
        if (s.latest.isEmpty()) Text("No transactions yet.", color = cs.onSurfaceVariant)
        s.latest.forEach { TxRow(it, s.heads, s.subs) { onTx(it.tx.id) } }
    }
}

@Composable
private fun StatCard(label: String, value: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, iconTint: Color, valueColor: Color) {
    val cs = MaterialTheme.colorScheme
    SurfaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), Modifier.weight(1f), color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
            Icon(icon, null, Modifier.size(16.dp), tint = iconTint)
        }
        Text(value, color = valueColor, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
        Text(sub, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

fun compactMoney(minor: Long): String {
    val v = minor / 100.0
    return when {
        v >= 1_000_000 -> "%.1fM".format(v / 1_000_000)
        v >= 1_000 -> "%.1fk".format(v / 1_000)
        else -> "%.0f".format(v)
    }
}
