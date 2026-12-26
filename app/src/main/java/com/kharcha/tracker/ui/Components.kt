package com.kharcha.tracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kharcha.tracker.util.Money

fun iconFor(name: String): ImageVector = when (name) {
    "shopping_cart" -> Icons.Filled.ShoppingCart
    "home" -> Icons.Filled.Home
    "school" -> Icons.Filled.School
    "family" -> Icons.Filled.People
    "account_balance" -> Icons.Filled.AccountBalance
    "smartphone" -> Icons.Filled.Smartphone
    "bolt" -> Icons.Filled.Bolt
    "directions_car" -> Icons.Filled.DirectionsCar
    "medical_services" -> Icons.Filled.MedicalServices
    "movie" -> Icons.Filled.Movie
    "volunteer_activism" -> Icons.Filled.VolunteerActivism
    "savings" -> Icons.Filled.Savings
    "swap_horiz" -> Icons.Filled.SwapHoriz
    else -> Icons.Filled.Category
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun Caption(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text.uppercase(), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)

@Composable
fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        trailing?.invoke()
    }
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

data class Slice(val label: String, val value: Long, val color: Color)

/** Donut with a centre label, as in the mock. */
@Composable
fun Donut(slices: List<Slice>, centerTop: String, centerBottom: String, modifier: Modifier = Modifier, size: Dp = 200.dp) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = size.toPx() * 0.075f
            val d = this.size.minDimension - stroke
            val tl = Offset(stroke / 2, stroke / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
            var start = -90f
            slices.filter { it.value > 0 }.forEach {
                val sweep = 360f * it.value / total
                drawArc(it.color, start, (sweep - 1.5f).coerceAtLeast(0.5f), false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTop, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            Caption(centerBottom)
        }
    }
}

@Composable
fun Legend(slices: List<Slice>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        slices.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEach { s ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(s.color))
                        Text("  ${s.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(color))
    }
}

/** Simple line chart; values are minor units. */
@Composable
fun LineChart(values: List<Long>, labels: List<String>, color: Color, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            if (values.size < 2) return@Canvas
            val max = (values.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
            val w = size.width; val h = size.height
            for (i in 0..3) drawLine(grid, Offset(0f, h * i / 3), Offset(w, h * i / 3), 1f)
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = w * i / (values.size - 1); val y = h - h * v / max
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(4f, cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
            Text("peak ${Money.format((values.maxOrNull() ?: 0L))}", style = MaterialTheme.typography.labelSmall)
            labels.lastOrNull()?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
fun BarRow(label: String, value: Long, max: Long, color: Color, trailing: String = Money.format(value)) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, maxLines = 1, modifier = Modifier.weight(1f))
            Text(trailing, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
        }
        ProgressBar(if (max > 0) value.toFloat() / max else 0f, color)
    }
}

fun Long.toColor() = Color(this.toInt())

/** One stacked column per entry: label + segments (color, minor units). */
@Composable
fun StackedBars(columns: List<Pair<String, List<Pair<Color, Long>>>>, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val max = columns.maxOfOrNull { c -> c.second.sumOf { it.second } }?.coerceAtLeast(1L)?.toFloat() ?: 1f
            val n = columns.size.coerceAtLeast(1)
            val slot = size.width / n; val bw = slot * 0.56f
            for (i in 0..3) drawLine(grid, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
            columns.forEachIndexed { i, (_, segs) ->
                var y = size.height
                segs.forEach { (c, v) ->
                    val h = size.height * v / max
                    if (h > 0f) drawRect(c, Offset(slot * i + (slot - bw) / 2, y - h), Size(bw, h))
                    y -= h
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            columns.forEach { Text(it.first, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center) }
        }
    }
}

/** Grouped vertical bars: one group per label, one bar per series. */
@Composable
fun GroupedBars(labels: List<String>, series: List<List<Long>>, colors: List<Color>, modifier: Modifier = Modifier, highlight: Int? = null) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val max = series.maxOfOrNull { it.maxOrNull() ?: 0L }?.coerceAtLeast(1L)?.toFloat() ?: 1f
            val n = labels.size.coerceAtLeast(1)
            val slot = size.width / n; val gap = slot * 0.2f
            val bw = (slot - gap) / series.size.coerceAtLeast(1)
            for (i in 0..3) drawLine(grid, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
            labels.indices.forEach { i ->
                series.forEachIndexed { s, vals ->
                    val h = size.height * (vals.getOrElse(i) { 0L }) / max
                    val c = if (highlight != null && highlight == i) colors[s] else colors[s].copy(alpha = if (highlight == null) 1f else 0.55f)
                    drawRect(c, Offset(slot * i + gap / 2 + bw * s, size.height - h), Size(bw, h))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center) }
        }
    }
}
