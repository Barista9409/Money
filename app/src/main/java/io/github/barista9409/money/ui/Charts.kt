package io.github.barista9409.money.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import io.github.barista9409.money.data.Yen

/** 系列の色（種類・大項目の順に使う） */
val SeriesColors = listOf(
    Color(0xFF2E7D6B), Color(0xFF3B6FB6), Color(0xFFE0A030), Color(0xFF8E5BB5),
    Color(0xFFD0605E), Color(0xFF5AA9C9), Color(0xFF8A9A3B), Color(0xFFB07AA1),
    Color(0xFF6D7F8F), Color(0xFFCC8B5C), Color(0xFF4E9A5F), Color(0xFF9C6B4E),
)
fun seriesColor(i: Int): Color = SeriesColors[((i % SeriesColors.size) + SeriesColors.size) % SeriesColors.size]

/**
 * 積み上げの面グラフ。series[k][i] は i 番目の点の k 番目の系列の値。
 * 指で触れた点の値を上に出す。
 */
@Composable
fun StackedArea(
    labels: List<String>,
    series: List<List<Long>>,
    names: List<String>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    axisLabel: (Int) -> String = { labels[it].take(4) },
) {
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    val n = labels.size
    if (n < 2 || series.isEmpty()) { Text("データがありません", modifier.padding(16.dp)); return }
    val totals = (0 until n).map { i -> series.sumOf { it[i].coerceAtLeast(0) } }
    val max = (totals.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(40.dp)) {
            val i = sel ?: (n - 1)
            Column {
                Text("${labels[i]}  合計 ${Yen.yen(totals[i])}", style = MaterialTheme.typography.labelLarge)
                Text(
                    names.indices.filter { series[it][i] != 0L }.joinToString("　") { "${names[it]} ${Yen.short(series[it][i])}" },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(200.dp)
                .pointerInput(n) {
                    detectTapGestures { o -> sel = ((o.x / size.width) * (n - 1)).toInt().coerceIn(0, n - 1) }
                }
                .pointerInput(n) {
                    detectDragGestures(onDragEnd = {}) { change, _ ->
                        sel = ((change.position.x / size.width) * (n - 1)).toInt().coerceIn(0, n - 1)
                    }
                }
        ) {
            val w = size.width; val h = size.height
            for (g in 1..4) { val y = h - h * g / 4f; drawLine(grid, Offset(0f, y), Offset(w, y), 1f) }
            val x = { i: Int -> w * i / (n - 1f) }
            val base = FloatArray(n)
            for (k in series.indices) {
                val top = FloatArray(n) { base[it] + series[k][it].coerceAtLeast(0).toFloat() }
                val p = Path()
                p.moveTo(x(0), h - h * top[0] / max)
                for (i in 1 until n) p.lineTo(x(i), h - h * top[i] / max)
                for (i in n - 1 downTo 0) p.lineTo(x(i), h - h * base[i] / max)
                p.close()
                drawPath(p, colors[k].copy(alpha = 0.85f))
                for (i in 0 until n) base[i] = top[i]
            }
            sel?.let { drawLine(onSurface.copy(alpha = 0.6f), Offset(x(it), 0f), Offset(x(it), h), 2f) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(axisLabel(0), style = MaterialTheme.typography.labelSmall)
            Text(axisLabel(n / 2), style = MaterialTheme.typography.labelSmall)
            Text(axisLabel(n - 1), style = MaterialTheme.typography.labelSmall)
        }
        Legend(names, colors)
    }
}

/** 棒グラフ（1本または2本ずつ）。触れた棒の値を上に出す */
@Composable
fun Bars(
    labels: List<String>,
    a: List<Long>,
    b: List<Long>? = null,
    aName: String,
    bName: String? = null,
    aColor: Color = seriesColor(1),
    bColor: Color = seriesColor(4),
    modifier: Modifier = Modifier,
) {
    val n = labels.size
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    if (n == 0) { Text("データがありません", modifier.padding(16.dp)); return }
    val max = (listOfNotNull(a.maxOrNull(), b?.maxOrNull()).maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        val i = sel ?: (n - 1)
        Text(
            labels[i] + "　$aName ${Yen.yen(a[i])}" + (if (b != null && bName != null) "　$bName ${Yen.yen(b[i])}" else ""),
            style = MaterialTheme.typography.labelLarge, modifier = Modifier.height(24.dp),
        )
        Canvas(
            Modifier.fillMaxWidth().height(180.dp)
                .pointerInput(n) { detectTapGestures { o -> sel = ((o.x / size.width) * n).toInt().coerceIn(0, n - 1) } }
                .pointerInput(n) {
                    detectDragGestures { change, _ -> sel = ((change.position.x / size.width) * n).toInt().coerceIn(0, n - 1) }
                }
        ) {
            val w = size.width; val h = size.height
            for (g in 1..4) { val y = h - h * g / 4f; drawLine(grid, Offset(0f, y), Offset(w, y), 1f) }
            val slot = w / n
            val bw = if (b == null) slot * 0.7f else slot * 0.38f
            for (k in 0 until n) {
                val x0 = slot * k + slot * 0.12f
                val ha = h * a[k] / max
                drawRect(if (sel == k) aColor else aColor.copy(alpha = 0.8f), Offset(x0, h - ha), Size(bw, ha))
                if (b != null) {
                    val hb = h * b[k] / max
                    drawRect(if (sel == k) bColor else bColor.copy(alpha = 0.8f), Offset(x0 + bw, h - hb), Size(bw, hb))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels.first(), style = MaterialTheme.typography.labelSmall)
            if (n > 2) Text(labels[n / 2], style = MaterialTheme.typography.labelSmall)
            Text(labels.last(), style = MaterialTheme.typography.labelSmall)
        }
        if (b != null && bName != null) Legend(listOf(aName, bName), listOf(aColor, bColor))
    }
}

/** ドーナツ（割合）。真ん中に合計 */
@Composable
fun Donut(items: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val total = items.sumOf { it.second.coerceAtLeast(0) }
    if (total <= 0) { Text("データがありません", modifier.padding(16.dp)); return }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(200.dp)) {
                var start = -90f
                val stroke = size.minDimension * 0.18f
                items.forEachIndexed { i, (_, v) ->
                    val sweep = 360f * v.coerceAtLeast(0) / total
                    drawArc(seriesColor(i), start, sweep, false,
                        topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke))
                    start += sweep
                }
            }
            Text(Yen.short(total), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(seriesColor(i)))
                    Spacer(Modifier.width(8.dp))
                    Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text("${(v * 1000 / total) / 10.0}%", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(Yen.yen(v), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Legend(names: List<String>, colors: List<Color>) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        names.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(colors[i]))
                Spacer(Modifier.width(4.dp))
                Text(s, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
