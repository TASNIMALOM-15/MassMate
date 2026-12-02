package com.messmate.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** দুই থিমেই পড়া যায় এমন রঙের তালিকা। */
val ChartColors = listOf(
    Color(0xFF14B8A6), Color(0xFFF59E0B), Color(0xFF6366F1), Color(0xFFEC4899),
    Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFF0EA5E9), Color(0xFFA855F7),
)

/** ডোনাট (পাই) চার্ট + ডান পাশে লেজেন্ড। slices = (নাম, মান)। */
@Composable
fun DonutChart(slices: List<Pair<String, Long>>, centerText: String, format: (Long) -> String = { it.toString() }) {
    val data = slices.filter { it.second > 0 }.sortedByDescending { it.second }
    val sum = data.sumOf { it.second }.coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 22.dp.toPx()
                val box = Size(size.width - w, size.height - w)
                drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                var start = -90f
                data.forEachIndexed { i, (_, v) ->
                    val sweep = 360f * v / sum
                    drawArc(ChartColors[i % ChartColors.size], start, (sweep - 1.5f).coerceAtLeast(0.5f), false,
                        Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Butt))
                    start += sweep
                }
            }
            Text(centerText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            data.forEachIndexed { i, (name, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(ChartColors[i % ChartColors.size], CircleShape))
                    Text(" $name", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text("${100 * v / sum}%", style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
                }
            }
        }
    }
}

/** নিচের অক্ষের লেবেল (বেশি হলে ৫টির মধ্যে একটি)। */
@Composable
private fun ChartAxis(values: List<Pair<String, Long>>) = Row(Modifier.fillMaxWidth()) {
    val step = if (values.size > 16) 5 else 1
    values.forEachIndexed { i, (l, _) ->
        Text(if (i % step == 0 || i == values.lastIndex && step == 1) l else "", Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi,
            maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** সর্বোচ্চ মানের ছোট ক্যাপশন (ডান পাশে)। */
@Composable
private fun PeakLabel(values: List<Pair<String, Long>>, format: (Long) -> String) {
    val peak = values.maxByOrNull { it.second } ?: return
    if (peak.second <= 0) return
    Text(peak.first + " → " + format(peak.second), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium,
        color = LocalFlowColors.current.semi, textAlign = androidx.compose.ui.text.style.TextAlign.End)
}

/** বার চার্ট: values = (লেবেল, মান)। সর্বোচ্চ বার গাঢ়, বাকিগুলো হালকা; ৩টি গ্রিড-লাইন। */
@Composable
fun BarChart(
    values: List<Pair<String, Long>>, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary, format: (Long) -> String = { it.toString() },
) {
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1)
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PeakLabel(values, format)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            if (values.isEmpty()) return@Canvas
            for (g in 0..2) drawLine(grid, Offset(0f, size.height * g / 2), Offset(size.width, size.height * g / 2), 1.dp.toPx())
            val slot = size.width / values.size
            val bar = (slot * 0.6f).coerceAtMost(18.dp.toPx())
            values.forEachIndexed { i, (_, v) ->
                if (v <= 0) return@forEachIndexed
                val h = (size.height * v / max).coerceAtLeast(2.dp.toPx())
                drawRoundRect(if (v == max) color else color.copy(alpha = 0.55f), Offset(slot * i + (slot - bar) / 2, size.height - h),
                    Size(bar, h), androidx.compose.ui.geometry.CornerRadius(bar / 3))
            }
        }
        ChartAxis(values)
    }
}

/** লাইন চার্ট (এরিয়াসহ): values = (লেবেল, মান), সাধারণত ক্রমযোজিত মান। */
@Composable
fun LineChart(
    values: List<Pair<String, Long>>, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary, format: (Long) -> String = { it.toString() },
) {
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1)
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PeakLabel(values, format)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            for (g in 0..2) drawLine(grid, Offset(0f, size.height * g / 2), Offset(size.width, size.height * g / 2), 1.dp.toPx())
            if (values.size < 2) return@Canvas
            val stepX = size.width / (values.size - 1)
            fun pt(i: Int) = Offset(stepX * i, size.height - size.height * values[i].second / max)
            val line = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until values.size) lineTo(pt(i).x, pt(i).y) }
            val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent)))
            drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(color, 4.dp.toPx(), pt(values.lastIndex))
        }
        ChartAxis(values)
    }
}

/** দুই বা বেশি ভিউ বদলের চিপ (Flow-এর stats-এর মতো)। */
@Composable
fun ChartToggle(options: List<String>, selected: Int, onSelect: (Int) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            FilterChip(selected == i, { onSelect(i) }, { Text(label, style = MaterialTheme.typography.labelLarge) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
        }
    }
