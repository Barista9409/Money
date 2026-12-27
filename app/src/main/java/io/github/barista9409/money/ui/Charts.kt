package io.github.barista9409.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.data.Yen

/**
 * 系列の色。暗い背景でも明るい背景でも見分けやすい、彩度をそろえた12色
 * （ミント・インディゴ・バイオレット・アンバー・スカイ・ピンク・コーラル・ライム…）
 */
val SeriesColors = listOf(
    Color(0xFF2FC79A), Color(0xFF6C7BFF), Color(0xFFA66BFF), Color(0xFFFFB547),
    Color(0xFF3FB8E8), Color(0xFFFF7EB6), Color(0xFFFF7A6B), Color(0xFF9BD65D),
    Color(0xFFFFD25E), Color(0xFF5EC8C0), Color(0xFFC48BFF), Color(0xFF8FA3BF),
)
fun seriesColor(i: Int): Color = SeriesColors[((i % SeriesColors.size) + SeriesColors.size) % SeriesColors.size]

/** 資産の種類の色（預金＝ミント、株式＝インディゴ、投資信託＝バイオレット、暗号資産＝アンバー、年金＝スカイ、ポイント＝ピンク） */
fun kindColor(kind: String): Color = when (val i = KINDS.indexOf(kind)) {
    -1 -> if (kind == "債券") seriesColor(9) else seriesColor(11)
    else -> seriesColor(i)
}

/** 指で選んだ位置の上に出す吹き出し。x は 0〜1 の位置 */
@Composable
private fun Tooltip(x: Float, lines: List<Pair<String, Color?>>) {
    val bg = MaterialTheme.colorScheme.inverseSurface
    val fg = MaterialTheme.colorScheme.inverseOnSurface
    Column(
        Modifier
            .layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0))
                layout(c.maxWidth, p.height) {
                    val px = (x * c.maxWidth - p.width / 2f).toInt().coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0))
                    p.place(px, 0)
                }
            }
            .shadow(6.dp, RoundedCornerShape(12.dp))
            .background(bg, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        lines.forEachIndexed { i, (s, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(6.dp)) }
                Text(s, style = if (i == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall,
                    color = if (i == 0) fg else fg.copy(alpha = 0.85f), maxLines = 1)
            }
        }
    }
}

/** 指で触れた・なぞった位置（0〜n-1）を返すタッチ操作 */
private fun Modifier.scrub(n: Int, slots: Boolean, onSel: (Int?) -> Unit): Modifier = this
    .pointerInput(n) {
        detectTapGestures { o ->
            onSel(if (slots) ((o.x / size.width) * n).toInt().coerceIn(0, n - 1) else ((o.x / size.width) * (n - 1) + 0.5f).toInt().coerceIn(0, n - 1))
        }
    }
    .pointerInput(n) {
        detectDragGestures(onDragEnd = { onSel(null) }, onDragCancel = { onSel(null) }) { change, _ ->
            val x = change.position.x
            onSel(if (slots) ((x / size.width) * n).toInt().coerceIn(0, n - 1) else ((x / size.width) * (n - 1) + 0.5f).toInt().coerceIn(0, n - 1))
        }
    }

private fun DrawScope.grid(color: Color, lines: Int = 4) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
    for (g in 1..lines) {
        val y = size.height - size.height * g / lines
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.5f, pathEffect = dash)
    }
}

/** 点を滑らかに結ぶ（単調な3次曲線に近い、なだらかな線） */
private fun smoothPath(pts: List<Offset>, p: Path = Path(), moveFirst: Boolean = true): Path {
    if (pts.isEmpty()) return p
    if (moveFirst) p.moveTo(pts[0].x, pts[0].y) else p.lineTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]
        val mx = (a.x + b.x) / 2
        p.cubicTo(mx, a.y, mx, b.y, b.x, b.y)
    }
    return p
}

@Composable
private fun AxisRow(first: String, mid: String?, last: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val st = MaterialTheme.typography.labelSmall
        val c = MaterialTheme.colorScheme.onSurfaceVariant
        Text(first, style = st, color = c)
        if (mid != null) Text(mid, style = st, color = c)
        Text(last, style = st, color = c)
    }
}

/**
 * 積み上げの面グラフ。series[k][i] は i 番目の点の k 番目の系列の値。
 * 指でなぞると、その時点の内訳を吹き出しで出す。
 */
@Composable
fun StackedArea(
    labels: List<String>,
    series: List<List<Long>>,
    names: List<String>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 210.dp,
    axisLabel: (Int) -> String = { labels[it].take(4) },
    legend: (@Composable () -> Unit)? = null,
) {
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    val n = labels.size
    if (n < 2 || series.isEmpty()) { Text("データがありません", modifier.padding(16.dp)); return }
    val totals = (0 until n).map { i -> series.sumOf { it[i].coerceAtLeast(0) } }
    val max = (totals.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat() * 1.08f
    val grid = MaterialTheme.colorScheme.outlineVariant
    val guide = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier) {
        Box(Modifier.fillMaxWidth()) {
            Column {
                Column(Modifier.height(48.dp)) {
                    if (sel == null) {
                        Text(Yen.yen(totals[n - 1]), style = MaterialTheme.typography.titleLarge)
                        Text("${labels[n - 1]} 時点・なぞると内訳", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Canvas(Modifier.fillMaxWidth().height(height).scrub(n, false) { sel = it }) {
                    val w = size.width; val h = size.height
                    grid(grid)
                    val x = { k: Int -> w * k / (n - 1f) }
                    val base = FloatArray(n)
                    for (k in series.indices) {
                        val top = FloatArray(n) { base[it] + series[k][it].coerceAtLeast(0).toFloat() }
                        val upper = (0 until n).map { Offset(x(it), h - h * top[it] / max) }
                        val lower = (n - 1 downTo 0).map { Offset(x(it), h - h * base[it] / max) }
                        val p = smoothPath(upper)
                        smoothPath(lower, p, moveFirst = false)
                        p.close()
                        drawPath(p, Brush.verticalGradient(listOf(colors[k].copy(alpha = 0.95f), colors[k].copy(alpha = 0.55f))))
                        drawPath(smoothPath(upper), colors[k], style = Stroke(2.5f))
                        for (j in 0 until n) base[j] = top[j]
                    }
                    sel?.let { s ->
                        drawLine(guide.copy(alpha = 0.5f), Offset(x(s), 0f), Offset(x(s), h), 2f)
                        val y = h - h * totals[s] / max
                        drawCircle(surface, 9f, Offset(x(s), y)); drawCircle(guide, 6f, Offset(x(s), y))
                    }
                }
            }
            sel?.let { s ->
                Tooltip(s / (n - 1f), listOf("${labels[s]}  ${Yen.yen(totals[s])}" to null) +
                    names.indices.filter { series[it][s] != 0L }.reversed().map { "${names[it]} ${Yen.short(series[it][s])}" to colors[it] })
            }
        }
        AxisRow(axisLabel(0), axisLabel(n / 2), axisLabel(n - 1))
        if (legend != null) legend() else Legend(names, colors)
    }
}

/** 押して表示・非表示を切り替える凡例。消した項目は丸を抜いて薄く出す */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ToggleLegend(names: List<String>, colors: List<Color>, hidden: Set<String>, onToggle: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { i, s ->
            val on = s !in hidden
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) colors[i].copy(alpha = 0.14f) else Color.Transparent)
                    .border(1.dp, colors[i].copy(alpha = if (on) 0.5f else 0.25f), RoundedCornerShape(50))
                    .clickable { onToggle(s) }.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) colors[i] else Color.Transparent)
                    .border(1.5.dp, colors[i].copy(alpha = if (on) 1f else 0.5f), CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(s, style = MaterialTheme.typography.labelMedium,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            }
        }
    }
}

/**
 * 棒グラフ（1本または2本ずつ）。マイナスの値は0の線より下に出す。
 * 指で触れた・なぞった棒の値を吹き出しで出す。
 */
@Composable
fun Bars(
    labels: List<String>,
    a: List<Long>,
    b: List<Long>? = null,
    aName: String,
    bName: String? = null,
    aColor: Color = seriesColor(1),
    bColor: Color = seriesColor(6),
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    format: (Long) -> String = { Yen.yen(it) },
) {
    val n = labels.size
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    if (n == 0) { Text("データがありません", modifier.padding(16.dp)); return }
    val all = a + (b ?: emptyList())
    val hi = (all.maxOrNull() ?: 0L).coerceAtLeast(0L).toFloat()
    val lo = (all.minOrNull() ?: 0L).coerceAtMost(0L).toFloat()
    val pad = (hi - lo).coerceAtLeast(1f) * 0.08f
    val span = hi - lo + pad
    val grid = MaterialTheme.colorScheme.outlineVariant
    val zero = MaterialTheme.colorScheme.outline
    Column(modifier) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(height).padding(top = 40.dp).scrub(n, true) { sel = it }) {
                val w = size.width; val h = size.height
                grid(grid)
                val y0 = h * (hi + pad) / span
                val slot = w / n
                val gap = slot * (if (n > 40) 0.12f else 0.22f)
                val bw = if (b == null) slot - gap * 2 else (slot - gap * 2) / 2
                val r = CornerRadius((bw / 2).coerceAtMost(10f))
                fun bar(x0: Float, v: Long, c: Color, on: Boolean) {
                    val hh = h * kotlin.math.abs(v) / span
                    if (hh <= 0f) return
                    val top = if (v >= 0) y0 - hh else y0
                    val rr = if (v >= 0) RoundRect(x0, top, x0 + bw, top + hh, r, r, CornerRadius.Zero, CornerRadius.Zero)
                    else RoundRect(x0, top, x0 + bw, top + hh, CornerRadius.Zero, CornerRadius.Zero, r, r)
                    val p = Path().apply { addRoundRect(rr) }
                    drawPath(p, if (on) c else c.copy(alpha = if (sel == null) 0.9f else 0.4f))
                }
                for (k in 0 until n) {
                    val x0 = slot * k + gap
                    bar(x0, a[k], aColor, sel == k)
                    if (b != null) bar(x0 + bw, b[k], bColor, sel == k)
                }
                if (lo < 0) drawLine(zero, Offset(0f, y0), Offset(w, y0), 2f)
            }
            val i = sel ?: (n - 1)
            Tooltip((i + 0.5f) / n, listOfNotNull(
                labels[i] to null,
                "$aName ${format(a[i])}" to aColor,
                if (b != null && bName != null) "$bName ${format(b[i])}" to bColor else null,
            ))
        }
        AxisRow(labels.first(), if (n > 2) labels[n / 2] else null, labels.last())
        if (b != null && bName != null) Legend(listOf(aName, bName), listOf(aColor, bColor))
    }
}

/** 積み上げの棒グラフ。series[k][i] は i 番目の棒の k 番目の値。extra は吹き出しに足す行 */
@Composable
fun StackedBars(
    labels: List<String>,
    series: List<List<Long>>,
    names: List<String>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 190.dp,
    extra: (Int) -> String? = { null },
) {
    val n = labels.size
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    if (n == 0 || series.isEmpty()) { Text("データがありません", modifier.padding(16.dp)); return }
    val totals = (0 until n).map { i -> series.sumOf { it[i].coerceAtLeast(0) } }
    val max = (totals.maxOrNull() ?: 1L).coerceAtLeast(1L) * 1.08f
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Note("なぞると月ごとの内訳")
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(height).padding(top = 12.dp).scrub(n, true) { sel = it }) {
                val w = size.width; val h = size.height
                grid(grid)
                val slot = w / n
                val gap = slot * (if (n > 40) 0.12f else 0.2f)
                val bw = slot - gap * 2
                val r = CornerRadius((bw / 2).coerceAtMost(10f))
                for (i in 0 until n) {
                    var y = h
                    val x0 = slot * i + gap
                    val top = series.indices.lastOrNull { series[it][i] > 0 }
                    for (k in series.indices) {
                        val v = series[k][i].coerceAtLeast(0)
                        if (v == 0L) continue
                        val hh = h * v / max
                        val rr = if (k == top) RoundRect(x0, y - hh, x0 + bw, y, r, r, CornerRadius.Zero, CornerRadius.Zero)
                        else RoundRect(x0, y - hh, x0 + bw, y, CornerRadius.Zero, CornerRadius.Zero, CornerRadius.Zero, CornerRadius.Zero)
                        drawPath(Path().apply { addRoundRect(rr) }, if (sel == null || sel == i) colors[k] else colors[k].copy(alpha = 0.35f))
                        y -= hh + 1.5f
                    }
                }
            }
            sel?.let { i ->
                Tooltip((i + 0.5f) / n, listOfNotNull("${labels[i]}  ${Yen.yen(totals[i])}" to null) +
                    series.indices.reversed().map { "${names[it]} ${Yen.yen(series[it][i])}" to colors[it] } +
                    listOfNotNull(extra(i)?.let { it to null }))
            }
        }
        AxisRow(labels.first(), if (n > 2) labels[n / 2] else null, labels.last())
        Legend(names, colors)
    }
}

/**
 * 折れ線グラフ（複数の系列）。最初の系列の下をグラデーションで塗る。
 * 指でなぞった点の値を吹き出しで出す。base を渡すと、その値に点線を引く（目安など）
 */
@Composable
fun Lines(
    labels: List<String>,
    series: List<List<Double>>,
    names: List<String>,
    colors: List<Color>,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    base: Double? = null,
    fromZero: Boolean = true,
    axisLabel: (Int) -> String = { labels[it] },
) {
    val n = labels.size
    var sel by remember(labels) { mutableStateOf<Int?>(null) }
    if (n < 2 || series.isEmpty()) { Text("データがありません", modifier.padding(16.dp)); return }
    val vals = series.flatten() + listOfNotNull(base)
    val hi0 = vals.maxOrNull() ?: 1.0
    val lo0 = vals.minOrNull() ?: 0.0
    // fromZero が false なら、値の幅に合わせて上下に少し余白をとる（小さな値動きも見えるように）
    val pad = if (fromZero) 0.0 else ((hi0 - lo0).takeIf { it > 0 } ?: kotlin.math.abs(hi0).coerceAtLeast(1.0)) * 0.15
    val hi = hi0 + pad
    val lo = if (fromZero) lo0.coerceAtMost(0.0) else lo0 - pad
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    val grid = MaterialTheme.colorScheme.outlineVariant
    val guide = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val zeroC = MaterialTheme.colorScheme.outline
    Column(modifier) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(height).padding(top = 40.dp, bottom = 4.dp).scrub(n, false) { sel = it }) {
                val w = size.width; val h = size.height
                grid(grid)
                val x = { i: Int -> w * i / (n - 1f) }
                val y = { v: Double -> (h - h * ((v - lo) / (span * 1.05))).toFloat() }
                if (lo < 0 && hi > 0) drawLine(zeroC, Offset(0f, y(0.0)), Offset(w, y(0.0)), 1.5f)
                base?.let { drawLine(zeroC, Offset(0f, y(it)), Offset(w, y(it)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))) }
                series.forEachIndexed { k, s ->
                    val pts = s.indices.map { Offset(x(it), y(s[it])) }
                    if (k == 0) {
                        val fill = smoothPath(pts).apply { lineTo(pts.last().x, h); lineTo(pts.first().x, h); close() }
                        drawPath(fill, Brush.verticalGradient(listOf(colors[k].copy(alpha = 0.35f), colors[k].copy(alpha = 0f))))
                    }
                    drawPath(smoothPath(pts), colors[k], style = Stroke(5f, cap = StrokeCap.Round))
                }
                val s = sel ?: (n - 1)
                if (sel != null) drawLine(guide.copy(alpha = 0.4f), Offset(x(s), 0f), Offset(x(s), h), 2f)
                series.forEachIndexed { k, v ->
                    drawCircle(surface, 10f, Offset(x(s), y(v[s]))); drawCircle(colors[k], 7f, Offset(x(s), y(v[s])))
                }
            }
            val i = sel ?: (n - 1)
            Tooltip(i / (n - 1f), listOf(labels[i] to null) + series.indices.map { "${names[it]} ${format(series[it][i])}" to colors[it] })
        }
        AxisRow(axisLabel(0), axisLabel(n / 2), axisLabel(n - 1))
        if (series.size > 1) Legend(names, colors)
    }
}

/**
 * ドーナツ（割合）。真ん中に合計、左右に項目の名前と割合（引き出し線つき）。触れた項目を真ん中に出す。
 * showAmount なら名前の下に金額も書く。1.5%より小さい項目と、入りきらない項目の名前は書かない（下の一覧で見る）
 */
@Composable
fun Donut(items: List<Pair<String, Long>>, modifier: Modifier = Modifier, showAmount: Boolean = false, colorOf: (Int, String) -> Color = { i, _ -> seriesColor(i) }) {
    val total = items.sumOf { it.second.coerceAtLeast(0) }
    if (total <= 0) { Text("データがありません", modifier.padding(16.dp)); return }
    var sel by remember(items) { mutableStateOf<Int?>(null) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val measurer = rememberTextMeasurer()
    val nameStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    val pctStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    BoxWithConstraints(modifier.fillMaxWidth().height(270.dp), contentAlignment = Alignment.Center) {
        val ring = minOf(180.dp, maxWidth * 0.5f)
        Canvas(Modifier.fillMaxSize().pointerInput(items) {
            detectTapGestures { o ->
                val c = Offset(size.width / 2f, size.height / 2f)
                var ang = Math.toDegrees(kotlin.math.atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())).toFloat() + 90f
                if (ang < 0) ang += 360f
                var acc = 0f
                sel = items.indices.firstOrNull { i -> acc += 360f * items[i].second.coerceAtLeast(0) / total; ang <= acc }
                    .takeIf { it != sel }
            }
        }) {
            val d = ring.toPx()
            val stroke = d * 0.17f
            val tl = Offset(center.x - (d - stroke) / 2, center.y - (d - stroke) / 2)
            val sz = Size(d - stroke, d - stroke)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(stroke))
            var start = -90f
            val mids = FloatArray(items.size)
            items.forEachIndexed { i, (k, v) ->
                val sweep = 360f * v.coerceAtLeast(0) / total
                val g = if (sweep > 4f) 1.6f else 0f
                val on = sel == null || sel == i
                drawArc(colorOf(i, k).copy(alpha = if (on) 1f else 0.3f), start + g / 2, (sweep - g).coerceAtLeast(0.1f), false,
                    topLeft = tl, size = sz, style = Stroke(if (sel == i) stroke * 1.18f else stroke, cap = StrokeCap.Butt))
                mids[i] = Math.toRadians((start + sweep / 2).toDouble()).toFloat()
                start += sweep
            }
            // 項目の名前：右半分の項目は右、左半分は左に、重ならないように縦に並べる
            val gap = 14.dp.toPx()
            val room = (size.width / 2 - d / 2 - gap).toInt().coerceAtLeast(1)
            val texts = items.mapIndexed { i, (k, v) ->
                measurer.measure(k, nameStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = room)) to
                    measurer.measure((if (showAmount) Yen.short(v) + "\n" else "") + "${(v * 1000 / total) / 10.0}%", pctStyle.copy(textAlign = if (kotlin.math.cos(mids[i]) >= 0) TextAlign.Start else TextAlign.End), maxLines = 2)
            }
            val lineH = texts.maxOf { (a, b) -> a.size.height + b.size.height }.toFloat()
            for (right in listOf(true, false)) {
                val side = items.indices.filter { items[it].second * 1000 >= total * 15 && (kotlin.math.cos(mids[it]) >= 0) == right }
                    .sortedByDescending { items[it].second }.take((size.height / lineH).toInt())
                    .sortedBy { kotlin.math.sin(mids[it]) }
                val ys = labelCenters(side.map { center.y + kotlin.math.sin(mids[it]) * d * 0.56f }, lineH, size.height)
                side.forEachIndexed { n, i ->
                    val (name, pct) = texts[i]
                    val color = colorOf(i, items[i].first)
                    val alpha = if (sel == null || sel == i) 1f else 0.35f
                    val dir = if (right) 1f else -1f
                    val y = ys[n]
                    val from = Offset(center.x + kotlin.math.cos(mids[i]) * d / 2, center.y + kotlin.math.sin(mids[i]) * d / 2)
                    val edge = center.x + dir * (d / 2 + gap - 4.dp.toPx())
                    drawLine(color.copy(alpha = alpha), from, Offset(edge, y), 1.2.dp.toPx())
                    fun x(w: Int) = if (right) edge + 4.dp.toPx() else edge - 4.dp.toPx() - w
                    drawText(name, topLeft = Offset(x(name.size.width), y - lineH / 2), alpha = alpha)
                    drawText(pct, color = color, topLeft = Offset(x(pct.size.width), y - lineH / 2 + name.size.height), alpha = alpha)
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val s = sel
            Text(if (s == null) "合計" else items[s].first, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(Yen.short(if (s == null) total else items[s].second), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (s != null) Text("${(items[s].second * 1000 / total) / 10.0}%", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * 縦に並べる名前の中心の位置。wanted（上から順）になるべく近く、h ずつ空け、0〜height からはみ出さないようにする。
 * 上から詰めた並びと下から詰めた並びの真ん中を取り、片側に寄らないようにする
 */
internal fun labelCenters(wanted: List<Float>, h: Float, height: Float): List<Float> {
    fun down(y: FloatArray) { for (i in y.indices) y[i] = maxOf(y[i], if (i == 0) h / 2 else y[i - 1] + h) }
    fun up(y: FloatArray) { for (i in y.indices.reversed()) y[i] = minOf(y[i], if (i == y.lastIndex) height - h / 2 else y[i + 1] - h) }
    val a = wanted.toFloatArray().also { down(it); up(it) }
    val b = wanted.toFloatArray().also { up(it); down(it) }
    return a.indices.map { (a[it] + b[it]) / 2 }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Legend(names: List<String>, colors: List<Color>) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i]))
                Spacer(Modifier.width(6.dp))
                Text(s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
