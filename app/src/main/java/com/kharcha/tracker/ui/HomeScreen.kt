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

private val palette = listOf(0xFFB9C3FF, 0xFFFFB4A8, 0xFFC8C6C5, 0xFF7ED4A5, 0xFFFFD27D, 0xFF9AD0FF).map { Color(it) }

@Composable
fun HomeScreen(onRoute: (Route) -> Unit, onTab: (Int) -> Unit, onTx: (Long) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val title = periodTitle(s.period, s.period.start.dayOfMonth)
    val cs = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // ---- top bar
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Menu, "Menu") }
                DropdownMenu(menu, { menu = false }) {
                    listOf("Pending inbox" to Route.Pending, "Rules & beneficiaries" to Route.Rules, "Budgets" to Route.Budgets, "Cash tracker" to Route.Cash,
                        "Reconciliation" to Route.Recon, "Export & share" to Route.Export, "Backup & restore" to Route.Backup)
                        .forEach { (l, r) -> DropdownMenuItem(text = { Text(l) }, onClick = { menu = false; onRoute(r) }) }
                }
            }
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = { onRoute(Route.Pending) }) {
                BadgedBox(badge = { if (s.pending + s.unparsed > 0) Badge { Text("${s.pending + s.unparsed}") } }) { Icon(Icons.Filled.Notifications, "Pending") }
            }
            IconButton(onClick = { onTab(3) }) { Icon(Icons.Filled.Settings, "Settings") }
        }

        Column {
            Caption("This period", cs.tertiary)
            Text("$title Dashboard", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        }

        // ---- hero
        val change = if (s.prevSpent > 0) ((s.spent - s.prevSpent) * 100 / s.prevSpent).toInt() else null
        Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = Color.Transparent)) {
            Column(Modifier.background(Brush.verticalGradient(listOf(HeroGradientTop, HeroGradientBottom))).padding(24.dp)) {
                Text("Total spent this period", color = HeroInk.copy(alpha = 0.7f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Money.format(s.spent), color = HeroInk, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
                    change?.let { Text("  ${if (it >= 0) "↗" else "↘"} ${kotlin.math.abs(it)}%", color = Color(0xFFB3261E), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp)) }
                }
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onTab(2) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111111), contentColor = Color.White)) { Text("View Report") }
                    Button(onClick = { onTab(1) }, colors = ButtonDefaults.buttonColors(containerColor = Color.Black.copy(alpha = 0.12f), contentColor = HeroInk)) { Text("Details") }
                }
            }
        }

        // ---- manual vs SMS
        StatCard("Manual expenses", Money.format(s.manual), Icons.Filled.Edit, cs.errorContainer, cs.onErrorContainer)
        StatCard("SMS-tracked", Money.format(s.sms), Icons.Filled.Notifications, cs.primaryContainer, cs.onPrimaryContainer)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { SurfaceCard { Caption("Income"); Text(Money.format(s.income), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) } }
            Box(Modifier.weight(1f)) {
                SurfaceCard {
                    Caption("Net saved")
                    val net = s.income - s.spent
                    Text(Money.format(net), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (net < 0) cs.error else cs.onSurface)
                }
            }
        }

        if (s.pending + s.unparsed > 0) {
            SurfaceCard(Modifier.clickable { onRoute(Route.Pending) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Caption("Pending inbox", cs.tertiary)
                        Text("${s.pending} to categorize" + if (s.unparsed > 0) ", ${s.unparsed} unparsed" else "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { onRoute(Route.Pending) }) { Text("Open") }
                }
            }
        }

        // ---- distribution
        SurfaceCard {
            Text("Spending Distribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val top = s.headSpends.take(3)
                val other = s.headSpends.drop(3).sumOf { it.amount }
                val slices = top.mapIndexed { i, h -> Slice(h.head?.name ?: "Uncategorized", h.amount, h.head?.colorArgb?.toColor() ?: palette[i % palette.size]) } +
                    listOfNotNull(if (other > 0) Slice("Other", other, cs.surfaceContainerHighest) else null)
                Donut(slices, compactMoney(s.spent), "Total")
                Box(Modifier.padding(top = 16.dp)) { Legend(slices) }
            }
        }

        // ---- category breakdown
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Category Breakdown", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = { onTab(2) }) { Text("View All") }
        }
        if (s.headSpends.isEmpty()) Text("No spending yet this period.", color = cs.onSurfaceVariant)
        s.headSpends.take(4).forEach { h ->
            SurfaceCard(Modifier.clickable { onRoute(Route.HeadDrill(h.head?.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(iconFor(h.head?.icon ?: "category"), h.head?.colorArgb?.toColor() ?: cs.primary, size = 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(h.head?.name ?: "Uncategorized", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        if (h.subNames.isNotEmpty()) Text(h.subNames, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Money.format(h.amount), fontWeight = FontWeight.Bold)
                        if (h.prev > 0) {
                            val p = ((h.amount - h.prev) * 100 / h.prev).toInt()
                            Text("${if (p >= 0) "+" else ""}$p% vs last", color = if (p > 0) cs.tertiary else cs.primary, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }

        // ---- budgets
        SurfaceCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Budgets & Planning", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row {
                    TextButton(onClick = { onRoute(Route.Budgets) }) { Text("Budgets") }
                    TextButton(onClick = { onRoute(Route.Scheduled) }) { Text("Scheduled") }
                }
            }
            if (s.budgets.isEmpty()) {
                Text("No budgets set. Track your monthly limits here.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            s.budgets.forEach { b ->
                    val f = if (b.limit > 0) b.spent.toFloat() / b.limit else 0f
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(b.head.name); Text("${Money.format(b.spent)} / ${Money.format(b.limit)}", style = MaterialTheme.typography.bodySmall)
                        }
                        ProgressBar(f, if (f >= 1f) cs.error else if (f >= 0.8f) cs.tertiary else cs.primary)
                    }
                }
            }

        // ---- latest
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Latest Transactions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = { onTab(1) }) { Text("History") }
        }
        s.latest.forEach { TxRow(it, s.heads, s.subs) { onTx(it.tx.id) } }
        Box(Modifier.size(72.dp)) // room for the FAB
    }
}

@Composable
private fun StatCard(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, container: Color, onContainer: Color) {
    SurfaceCard {
        Box(Modifier.size(44.dp).background(container, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) { Icon(icon, null, tint = onContainer) }
        Column(Modifier.padding(top = 14.dp)) {
            Caption(label, MaterialTheme.colorScheme.tertiary.takeIf { label.startsWith("Manual") } ?: MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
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
