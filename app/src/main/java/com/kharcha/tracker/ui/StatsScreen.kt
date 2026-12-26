package com.kharcha.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kharcha.parser.Analytics
import com.kharcha.parser.NeedWantSaving
import com.kharcha.tracker.util.Money
import java.time.format.DateTimeFormatter
import java.time.ZoneId

private val series = listOf(0xFFB9C3FF, 0xFFFFB4A8, 0xFF7ED4A5, 0xFFFFD27D, 0xFF9AD0FF, 0xFFD0A8FF, 0xFFC8C6C5).map { Color(it) }

@Composable
fun StatsScreen(onRoute: (Route) -> Unit, vm: StatsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val off by vm.offset.collectAsState()
    var weekly by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    fun headName(id: Long?) = id?.let { s.heads[it]?.name } ?: "Uncategorized"
    val zone = ZoneId.systemDefault()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { vm.shift(-1) }) { Text("‹") }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Caption("Analysis", cs.tertiary)
                Text(periodTitle(s.period, s.period.start.dayOfMonth), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { vm.shift(1) }, enabled = off < 0) { Text("›") }
        }

        fun headColor(id: Long?, i: Int) = s.heads[id]?.colorArgb?.toColor() ?: series[i % series.size]

        // ---- 0a. where to improve: heads above their own 3-period average
        SurfaceCard {
            Text("Where to improve", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Heads vs their average of the 3 previous periods", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            val rows = s.byHead.map { (id, v) -> Triple(id, v, v - (s.avg3[id] ?: 0L)) }
            val over = rows.filter { it.third > 0 && (s.avg3[it.first] ?: 0L) > 0 }.sortedByDescending { it.third }.take(6)
            val under = rows.filter { it.third < 0 }.sortedBy { it.third }.take(3)
            val newHeads = rows.filter { (s.avg3[it.first] ?: 0L) == 0L }.sortedByDescending { it.second }.take(3)
            if (over.isEmpty() && under.isEmpty()) Text("Not enough history yet — needs at least one earlier period.", Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant)
            val maxOver = over.firstOrNull()?.third ?: 1L
            over.forEach { (id, v, d) ->
                val avg = s.avg3[id] ?: 1L
                BarRow("▲ ${headName(id)}  (+${d * 100 / avg}%)", d, maxOver, cs.error, "+${Money.format(d)}  (${Money.format(v)} vs avg ${Money.format(avg)})")
            }
            if (over.isNotEmpty()) Text("Bringing these back to average would save ${Money.format(over.sumOf { it.third })}.", Modifier.padding(top = 6.dp), fontWeight = FontWeight.SemiBold)
            if (newHeads.isNotEmpty()) Text("No history for: ${newHeads.joinToString { headName(it.first) }}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (under.isNotEmpty()) {
                Text("Doing better than usual", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.income)
                under.forEach { (id, v, d) -> BarRow("▼ ${headName(id)}", -d, -(under.first().third), MaterialTheme.colorScheme.income, "${Money.format(d)}  (${Money.format(v)})") }
            }
        }

        // ---- 0b. income vs spending, last 6 periods
        SurfaceCard {
            Text("Income vs spending", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val h = s.history
            val mf = DateTimeFormatter.ofPattern("MMM")
            GroupedBars(h.map { it.start.format(mf) }, listOf(h.map { it.income }, h.map { it.spent }), listOf(MaterialTheme.colorScheme.income, cs.primary), Modifier.padding(top = 10.dp), highlight = h.lastIndex)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                Text("■ Income", color = MaterialTheme.colorScheme.income, style = MaterialTheme.typography.labelSmall)
                Text("■ Spending", color = cs.primary, style = MaterialTheme.typography.labelSmall)
            }
            val avgSpent = h.dropLast(1).filter { it.spent > 0 }.let { l -> if (l.isEmpty()) 0L else l.sumOf { it.spent } / l.size }
            if (avgSpent > 0) Text("Selected period is ${Money.format(kotlin.math.abs(s.spent - avgSpent))} ${if (s.spent >= avgSpent) "above" else "below"} your average (${Money.format(avgSpent)}).", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
        }

        // ---- 0c. head mix over time (stacked)
        SurfaceCard {
            Text("Category mix, last 6 periods", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val topIds = s.history.flatMap { it.byHead.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
                .entries.sortedByDescending { it.value }.take(5).map { it.key }
            val mf = DateTimeFormatter.ofPattern("MMM")
            val cols = s.history.map { hp ->
                val segs = topIds.mapIndexed { i, id -> headColor(id, i) to (hp.byHead[id] ?: 0L) } +
                    listOf(cs.surfaceContainerHighest to hp.byHead.filterKeys { it !in topIds }.values.sum())
                hp.start.format(mf) to segs
            }
            StackedBars(cols, Modifier.padding(top = 10.dp))
            Column(Modifier.padding(top = 8.dp)) {
                topIds.forEachIndexed { i, id -> Text("■ ${headName(id)}", color = headColor(id, i), style = MaterialTheme.typography.labelSmall) }
                Text("■ Other", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }

        // ---- 0d. weekday pattern
        SurfaceCard {
            Text("Spending by weekday", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val byDay = Analytics.spendingOnly(s.periodRecs).groupBy { Analytics.date(it, zone).dayOfWeek }.mapValues { e -> e.value.sumOf { Analytics.signed(it) } }
            val days = java.time.DayOfWeek.values().toList()
            val vals = days.map { byDay[it] ?: 0L }
            val peak = vals.indices.maxByOrNull { vals[it] }?.takeIf { vals[it] > 0 }
            GroupedBars(days.map { it.name.take(1) }, listOf(vals), listOf(cs.tertiary), Modifier.padding(top = 10.dp), highlight = peak)
            peak?.let { Text("Heaviest day: ${days[it].name.lowercase().replaceFirstChar(Char::uppercase)} (${Money.format(vals[it])})", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall) }
        }

        // ---- 1. spending by head
        SurfaceCard {
            Text("Spending by head", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val slices = s.byHead.mapIndexed { i, (id, v) -> Slice(headName(id), v, s.heads[id]?.colorArgb?.toColor() ?: series[i % series.size]) }
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Donut(slices, compactMoney(s.spent), "Spent")
            }
            if (s.byHead.isEmpty()) Text("No spending in this period.", color = cs.onSurfaceVariant)
            val total = s.byHead.sumOf { it.second }.coerceAtLeast(1)
            s.byHead.forEachIndexed { i, (id, v) ->
                Box(Modifier.clickable { onRoute(Route.HeadDrill(id)) }) {
                    BarRow("${i + 1}.  ${headName(id)}", v, s.byHead.first().second, headColor(id, i), "${Money.format(v)}  ·  ${"%.1f".format(v * 100.0 / total)}%")
                }
            }
            Text("Tap a head to drill down to payees and transactions.", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }

        // ---- 2. month over month
        SurfaceCard {
            Text("Month over month", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val heads = (s.byHead.map { it.first } + s.prevByHead.keys).distinct()
            val max = heads.maxOfOrNull { maxOf(s.byHead.firstOrNull { h -> h.first == it }?.second ?: 0, s.prevByHead[it] ?: 0) } ?: 1
            heads.forEach { id ->
                val cur = s.byHead.firstOrNull { it.first == id }?.second ?: 0; val prev = s.prevByHead[id] ?: 0
                val delta = if (prev > 0) "${if (cur >= prev) "+" else ""}${(cur - prev) * 100 / prev}%" else "new"
                BarRow(headName(id) + "  ($delta)", cur, max, cs.primary, "${Money.format(cur)} vs ${Money.format(prev)}")
            }
            if (heads.isEmpty()) Text("Nothing to compare yet.", color = cs.onSurfaceVariant)
        }

        // ---- 3. trend
        SurfaceCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Spending trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!weekly, { weekly = false }, label = { Text("Daily") }); FilterChip(weekly, { weekly = true }, label = { Text("Weekly") })
                }
            }
            val data = if (weekly) s.weekly else s.daily
            val fmt = DateTimeFormatter.ofPattern("d MMM")
            LineChart(data.map { it.second }, data.map { it.first.format(fmt) }, cs.primary, Modifier.padding(top = 10.dp))
        }

        // ---- 4. top payees / largest
        SurfaceCard {
            Text("Top 10 payees", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val max = s.topPayees.firstOrNull()?.second ?: 1
            s.topPayees.forEach { (k, v) -> BarRow(k, v, max, cs.tertiary) }
        }
        SurfaceCard {
            Text("Top 10 largest expenses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            s.largest.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${Analytics.date(t, zone).format(DateTimeFormatter.ofPattern("d MMM"))}  ${Analytics.payeeKey(t)}", Modifier.weight(1f), maxLines = 1)
                    Text(Money.format(t.amountMinor), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ---- 5. fixed vs variable, 6. needs/wants/savings
        SurfaceCard {
            Text("Fixed vs variable", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val (f, v, u) = s.fixedVar; val max = maxOf(f, v, u, 1)
            BarRow("Fixed", f, max, cs.primary); BarRow("Variable", v, max, cs.tertiary); BarRow("Not marked", u, max, cs.outline)
        }
        SurfaceCard {
            Text("Needs, wants, savings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val base = s.income.coerceAtLeast(1)
            listOf(NeedWantSaving.NEED to "Needs", NeedWantSaving.WANT to "Wants", NeedWantSaving.SAVING to "Savings", null to "Not marked").forEach { (k, label) ->
                val v = s.nws[k] ?: 0
                BarRow(label, v, base, cs.primary, "${Money.format(v)}  (${if (s.income > 0) "${v * 100 / base}% of income" else "no income"})")
            }
            Text("Left over after all spending: ${Money.format(s.income - s.spent)}", style = MaterialTheme.typography.bodySmall)
        }

        // ---- 7. channels
        SurfaceCard {
            Text("Payment channels", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val max = s.channels.values.maxOrNull() ?: 1
            s.channels.entries.sortedByDescending { it.value }.forEach { (k, v) -> BarRow(k?.name?.replace('_', ' ') ?: "Cash / manual", v, max, cs.primary) }
        }

        // ---- 8-11. detectors
        SurfaceCard {
            Text("Small leaks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Visited 3+ times for ${Money.format(100000)} or less each", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (s.leaks.isEmpty()) Text("None found.")
            s.leaks.forEach { Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("${it.key} × ${it.count}", Modifier.weight(1f)); Text(Money.format(it.totalMinor), fontWeight = FontWeight.SemiBold) } }
        }
        SurfaceCard {
            Text("Recurring payments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Same payee, similar amount, 3+ months — likely fixed", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (s.recurring.isEmpty()) Text("None detected yet.")
            s.recurring.forEach { Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("${it.key} (${it.months} mo)", Modifier.weight(1f)); Text("≈ ${Money.format(it.typicalMinor)}", fontWeight = FontWeight.SemiBold) } }
        }
        SurfaceCard {
            Text("Unusual spikes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Head above 1.5× its 3-month average", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (s.spikes.isEmpty()) Text("No spikes.")
            s.spikes.forEach { Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("⚠ ${headName(it.categoryId)}", Modifier.weight(1f), color = cs.tertiary); Text("${Money.format(it.currentMinor)} vs avg ${Money.format(it.averageMinor)}") } }
        }
        SurfaceCard {
            Text("Possible duplicates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Near-identical expenses within 24 hours", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (s.duplicates.isEmpty()) Text("None.")
            val byId = s.periodRecs.associateBy { it.id }
            s.duplicates.forEach { d -> byId[d.secondId]?.let { Text("⚠ ${Money.format(it.amountMinor)} at ${Analytics.payeeKey(it)} on ${Analytics.date(it, zone)}", color = cs.tertiary) } }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.padding(40.dp))
    }
}

/** Payees and transactions behind one head for the selected period. */
@Composable
fun HeadDrillScreen(headId: Long?, vm: StatsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val zone = ZoneId.systemDefault()
    val rel = s.periodRecs.filter { t ->
        com.kharcha.parser.Analytics.spendingOnly(listOf(t)).isNotEmpty() &&
            (if (t.splits.isNotEmpty()) t.splits.any { it.categoryId == headId } else t.categoryId == headId)
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(headId?.let { s.heads[it]?.name } ?: "Uncategorized", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(periodTitle(s.period, s.period.start.dayOfMonth), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SurfaceCard {
            Text("Payees", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Analytics.topPayees(rel, 50).forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(k, Modifier.weight(1f)); Text(Money.format(v), fontWeight = FontWeight.SemiBold) } }
        }
        SurfaceCard {
            Text("Transactions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            rel.sortedByDescending { it.dateMillis }.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${Analytics.date(t, zone).format(DateTimeFormatter.ofPattern("d MMM"))}  ${Analytics.payeeKey(t)}", Modifier.weight(1f), maxLines = 1)
                    Text(Money.format(t.amountMinor))
                }
            }
        }
    }
}
