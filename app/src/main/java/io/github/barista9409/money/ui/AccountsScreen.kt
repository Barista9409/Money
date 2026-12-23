package io.github.barista9409.money.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import java.time.LocalDate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Account
import io.github.barista9409.money.data.AccountView
import io.github.barista9409.money.data.Holding
import io.github.barista9409.money.data.Tx
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/**
 * 口座タブ（マネーフォワードの「口座」と同じ作り）。
 * 種類ごとにまとめた口座の札（押すと開く）→ 押すと口座の画面（証券などは全体推移・内訳、銀行などは利用履歴・残高推移）
 */
@Composable
fun AccountsScreen(d: MoneyData) {
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    val a = account?.let { n -> d.accounts.firstOrNull { it.name == n } }
    if (a != null) { BackHandler { account = null }; AccountDetail(d, a) { account = null } }
    else AccountList(d) { account = it.name }
}

/** 種類（銀行・証券・年金・カードなど）ごとに、口座の札を並べる */
@Composable
private fun AccountList(d: MoneyData, onOpen: (Account) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        if (d.accounts.isEmpty()) Note("口座がまだありません（マネーフォワードから同期すると出ます）", Modifier.padding(16.dp))
        var open by rememberSaveable { mutableStateOf(listOf<String>()) }
        d.accountGroups.forEach { (type, list) ->
            val isOpen = type in open
            val total = if (type == "カード") list.sumOf { AccountView.cardDebt(d, it.name) ?: 0L } else list.sumOf { AccountView.balance(d, it) ?: 0L }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable { open = if (isOpen) open - type else open + type }
                .padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(type, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                Note("${list.size}口座")
                Spacer(Modifier.weight(1f))
                Text((if (type == "カード") "利用残高 " else "") + Yen.yen(total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (isOpen) list.forEach { a ->
                val debt = if (type == "カード") AccountView.cardDebt(d, a.name) else null
                AccountCard(a.name, if (type == "カード") null else AccountView.balance(d, a), debt) { onOpen(a) }
            }
        }
    }
}

@Composable
private fun AccountCard(name: String, balance: Long?, debt: Long?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        val on = MaterialTheme.colorScheme.onPrimaryContainer
        Text(name, style = MaterialTheme.typography.titleMedium, color = on, maxLines = 1)
        if (balance != null) Text(Yen.yen(balance), Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, color = on, textAlign = TextAlign.End)
        if (debt != null) Text("利用残高 ${Yen.yen(debt)}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
            color = on, textAlign = TextAlign.End)
    }
}

/** 戻るボタンつきの見出し */
@Composable
private fun TopRow(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
    }
}

/** 前日比の小さな行（増えたら Good、減ったら Bad） */
@Composable
private fun DayChange(v: Long?, color: Color? = null) {
    if (v == null) return
    Text("前日比：${Yen.signed(v)}円", style = MaterialTheme.typography.bodyMedium,
        color = color ?: if (v > 0) Good else if (v < 0) Bad else MaterialTheme.colorScheme.onSurfaceVariant)
}

private val SPANS: List<Pair<Long?, String>> = listOf(30L to "1か月", 91L to "3か月", 182L to "6か月", 365L to "1年", null to "全期間")

/** 口座の画面：全体推移と内訳 */
@Composable
private fun AccountDetail(d: MoneyData, a: Account, onBack: () -> Unit) {
    val holdings = remember(d, a) { AccountView.holdingsOf(d, a.name) }
    val hasInside = holdings.any { it.kind != "預金・現金" }
    val tx = remember(d, a) { AccountView.txOf(d, a.name) }
    var tab by rememberSaveable(a.name) { mutableStateOf(0) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        TopRow(a.name, onBack)
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.End) {
            val on = MaterialTheme.colorScheme.onPrimaryContainer
            if (a.type == "カード") {
                // マネーフォワードと同じく、今月の利用額を大きく、利用残高（引き落とし前の額）を上に
                Text("利用残高：${Yen.yen(AccountView.cardDebt(d, a.name) ?: 0)}", style = MaterialTheme.typography.bodyMedium, color = on)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("今月の利用額 ", style = MaterialTheme.typography.titleMedium, color = on)
                    Text(Yen.yen(AccountView.monthUse(tx)), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = on)
                }
            } else {
                Text(AccountView.balance(d, a)?.let { Yen.yen(it) } ?: "—", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = on)
                DayChange(AccountView.dayChange(d, a.name), on)
            }
        }
        // 証券など中身のある口座は「全体推移・内訳」、銀行などは「利用履歴・残高推移」（マネーフォワードと同じ）
        val tabs = when {
            a.type == "カード" -> listOf("利用履歴", "内訳")
            hasInside || a.type == "証券" || a.type == "年金" -> listOf("全体推移") + (if (hasInside) listOf("内訳") else emptyList())
            tx.isNotEmpty() -> listOf("利用履歴", "残高推移")
            else -> listOf("残高推移")
        }
        val t = tabs.getOrElse(tab) { tabs.first() }
        TabRow2(tabs, tabs.indexOf(t)) { tab = it }
        when (t) {
            "全体推移" -> if (a.type == "年金") {
                val pts = remember(d) { AccountView.pensionTotal(d) }
                TimeChart(pts, synced = false, note = "確定拠出年金は口座ごとの過去の記録がないため、マネーフォワードの資産推移の「年金」の合計（年金の口座すべて＝2人分の合計）を出しています")
            } else { val pts = remember(d, a) { AccountView.series(d, a.name) }; TimeChart(pts, synced = true) }
            "内訳" -> if (a.type == "カード") CardInside(tx) else Inside(holdings)
            "利用履歴" -> UseHistory(tx)
            else -> { val pts = remember(d, a) { AccountView.balanceSeries(d, a) }; TimeChart(pts, synced = false) }
        }
    }
}

/** 二つの切り替え（全体推移・内訳）。選んだほうに下線 */
@Composable
private fun TabRow2(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)) {
        labels.forEachIndexed { i, s ->
            Column(Modifier.weight(1f).clickable { onSelect(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (i == selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.Transparent))
            }
        }
    }
}

/**
 * 期間を選べる推移のグラフ。横軸は日付で、選んだ期間の幅をとる（記録がその期間より短ければ、記録のない左側は空く）。
 * 触れた日の値を出す。synced が true なら同期した日ごとの記録、false なら明細からさかのぼった残高
 */
@Composable
private fun TimeChart(points: List<Pair<String, Long>>, synced: Boolean, note: String? = null) {
    var span by rememberSaveable { mutableStateOf<Long?>(91L) }
    val last = points.lastOrNull()?.first?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val first = points.firstOrNull()?.first?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Chips(span, SPANS) { span = it } }
        Spacer(Modifier.height(8.dp))
        if (last == null || first == null) { Note("まだ記録がありません"); return@Column }
        val from = span?.let { last.minusDays(it) } ?: first
        val shown = remember(points, span) { AccountView.thin(points.filter { it.first >= from.toString() }, 300) }
        val days = (last.toEpochDay() - from.toEpochDay()).coerceAtLeast(1).toFloat()
        val xs = shown.map { (LocalDate.parse(it.first).toEpochDay() - from.toEpochDay()) / days }
        val lo0 = shown.minOfOrNull { it.second } ?: 0L
        val hi0 = shown.maxOfOrNull { it.second } ?: 0L
        val pad = ((hi0 - lo0).takeIf { it > 0 } ?: kotlin.math.abs(hi0).coerceAtLeast(1L)) * 0.15
        val lo = lo0 - pad; val hi = hi0 + pad
        var sel by remember(shown) { mutableStateOf<Int?>(null) }
        val line = seriesColor(2)
        val grid = MaterialTheme.colorScheme.outlineVariant
        val i = sel ?: (shown.size - 1)
        if (shown.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(shown[i].first.replace('-', '/'), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Yen.yen(shown[i].second), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Canvas(Modifier.fillMaxWidth().height(200.dp).padding(vertical = 8.dp).pointerInput(shown) {
            fun pick(x: Float) { val f = x / size.width; sel = xs.indices.minByOrNull { kotlin.math.abs(xs[it] - f) } }
            detectTapGestures { pick(it.x) }
        }.pointerInput(shown) {
            fun pick(x: Float) { val f = x / size.width; sel = xs.indices.minByOrNull { kotlin.math.abs(xs[it] - f) } }
            detectHorizontalDragGestures(onDragEnd = { }) { c, _ -> pick(c.position.x) }
        }) {
            val w = size.width; val h = size.height
            for (k in 0..3) { val y = h * k / 3f; drawLine(grid, Offset(0f, y), Offset(w, y), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) }
            val y = { v: Long -> (h - h * ((v - lo) / (hi - lo))).toFloat() }
            val pts = shown.indices.map { Offset(xs[it] * w, y(shown[it].second)) }
            if (pts.size >= 2) {
                val p = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                val fill = Path().apply { addPath(p); lineTo(pts.last().x, h); lineTo(pts.first().x, h); close() }
                drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.3f), line.copy(alpha = 0f))))
                drawPath(p, line, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            pts.getOrNull(i)?.let { drawLine(grid, Offset(it.x, 0f), Offset(it.x, h), 2f); drawCircle(line, 7f, it) }
        }
        val fmt = { d: LocalDate -> if (days > 200) "${d.year}/${d.monthValue}" else "${d.monthValue}/${d.dayOfMonth}" }
        Row(Modifier.fillMaxWidth()) {
            Note(fmt(from)); Spacer(Modifier.weight(1f)); Note(fmt(from.plusDays((days / 2).toLong()))); Spacer(Modifier.weight(1f)); Note(fmt(last))
        }
        val f = "${first.year}/${first.monthValue}/${first.dayOfMonth}"
        if (note != null) Note(note)
        else if (synced) Note("記録は${f}から（マネーフォワードから毎日同期した日の分）。それより前はマネーフォワードから取れないので、空いています")
        else Note("今の残高から入出金の明細をさかのぼって出しています（${f}から）")
    }
}

/** 利用履歴：支出・収入の月ごとの棒（押すとその月）と、その月の明細 */
@Composable
private fun UseHistory(tx: List<Tx>) {
    var income by rememberSaveable { mutableStateOf(false) }
    val months = remember(tx, income) { AccountView.monthly(tx, income) }
    var sel by rememberSaveable(income) { mutableStateOf<String?>(null) }
    val month = sel ?: months.lastOrNull()?.first
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            Chips(income, listOf(false to "支出", true to "収入")) { income = it }
        }
        if (tx.isEmpty()) { Note("明細がありません", Modifier.padding(16.dp)); return }
        val max = months.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
        val c = if (income) Good else Bad
        Row(Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            months.forEach { (m, v) ->
                Box(Modifier.weight(1f).fillMaxHeight((v.toFloat() / max).coerceIn(0.01f, 1f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(if (m == month) c else c.copy(alpha = 0.35f)).clickable { sel = m })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            months.forEach { (m, _) ->
                Text("${m.takeLast(2).trimStart('0')}月", Modifier.weight(1f).clickable { sel = m }, style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center, color = if (m == month) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val list = tx.filter { month != null && it.date.startsWith(month) && (if (income) it.amount > 0 else it.amount < 0) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).background(c.copy(alpha = 0.15f)).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${month?.replace("/", "年")}月 合計", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("${Yen.signed(list.filter { !it.transfer }.sumOf { it.amount })}円", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (list.isEmpty()) Note("この月の${if (income) "収入" else "支出"}はありません", Modifier.padding(16.dp))
        list.groupBy { it.date }.forEach { (day, l) ->
            DayHeader(day, l)
            l.forEach { TxLine(it) }
        }
    }
}

/** カードの内訳：月ごとの利用を項目（大項目）ごとに円グラフと一覧で。◀ ▶ で月を切り替え */
@Composable
private fun CardInside(tx: List<Tx>) {
    val months = remember(tx) { tx.map { it.date.take(7) }.distinct().sortedDescending() }
    var idx by rememberSaveable { mutableStateOf(0) }
    val month = months.getOrNull(idx)
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        if (month == null) { Note("明細がありません", Modifier.padding(8.dp)); return@Column }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { idx++ }, enabled = idx < months.size - 1) { Text("◀") }
            Text(month.replace("/", "年") + "月", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            TextButton(onClick = { idx-- }, enabled = idx > 0) { Text("▶") }
        }
        val cats = remember(tx, month) { AccountView.byCategory(tx, month) }
        val total = cats.sumOf { it.second }
        if (cats.isEmpty()) { Note("この月の利用はありません", Modifier.padding(8.dp)); return@Column }
        Donut(cats, Modifier.padding(vertical = 8.dp), colorOf = { _, k -> catStyle(k).color })
        cats.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(catStyle(k).color, 10)
                Spacer(Modifier.width(10.dp))
                Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Note("${v * 100 / total}%")
                Spacer(Modifier.width(12.dp))
                Text(Yen.yen(v), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider()
        }
    }
}

/** 内訳：種類ごとに銘柄の評価額と評価損益 */
@Composable
private fun Inside(holdings: List<Holding>) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        holdings.groupBy { it.kind }.forEach { (kind, list) ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
                Text(kind, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Note("評価額/評価損益")
            }
            list.sortedByDescending { it.value }.forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val p = h.profit
                    val c = if (p == null) MaterialTheme.colorScheme.onSurfaceVariant else if (p >= 0) Good else Bad
                    Box(Modifier.size(28.dp).clip(CircleShape).background(c.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Icon(if ((p ?: 0) >= 0) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null, Modifier.size(18.dp), tint = c)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(h.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 3)
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Yen.yen(h.value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (p != null) Text("${Yen.signed(p)}円（${rate(p, h.value - p)}）", style = MaterialTheme.typography.labelMedium, color = c)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

private fun rate(profit: Long, cost: Long): String =
    if (cost <= 0) "—" else (if (profit >= 0) "+" else "−") + "%.2f%%".format(kotlin.math.abs(profit * 100.0 / cost))
