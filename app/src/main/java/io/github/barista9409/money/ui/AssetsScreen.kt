package io.github.barista9409.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import io.github.barista9409.money.data.Insights
import java.time.LocalDate
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

@Composable
fun AssetsScreen(d: MoneyData, targets: Map<String, Int>, targetsDefault: Boolean, onOpenAccount: (String) -> Unit, onEditTargets: () -> Unit,
                 plans: PlansEdit? = null) {
    var view by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        PillTabs(view, listOf("資産", "有価証券", "計画"), { view = it })
        when (view) {
            0 -> AssetsMain(d, onOpenAccount)
            1 -> SecuritiesTab(d)
            else -> PlanTab(d, targets, targetsDefault, onEditTargets, plans)
        }
    }
}

/** 資産：資産総額・推移・内訳・口座・負債 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetsMain(d: MoneyData, onOpenAccount: (String) -> Unit) {
    var openKind by remember { mutableStateOf<String?>(null) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        val last = d.latest
        val day = d.dayPair
        HeroCard("資産総額", last?.let { Yen.yen(it.total) } ?: "—") {
            Spacer(Modifier.height(8.dp))
            val ya = d.yearAgoMonthEnd()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                day?.let { (a, b) -> (b.total - a.total).let { HeroChip("前日比（${dayLabel(a.date)}から）", Yen.signed(it), it >= 0) } }
                if (last != null && ya != null) (last.total - ya.total).let { HeroChip("1年前の月末から", Yen.signed(it), it >= 0) }
            }
            Spacer(Modifier.height(8.dp))
            HeroNote("負債 ${Yen.yen(d.totalDebt)}　純資産 ${Yen.yen(d.netWorth)}")
        }
        HistorySection("資産推移", d, d.history)
        Section("資産の内訳", subtitle = "円グラフに触れると割合。下の種類を押すと、銘柄ごとの評価額と損益率") {
            Column {
                val kinds = d.holdingsByKind
                val total = kinds.sumOf { it.second }
                Donut(kinds.filter { it.second > 0 }, Modifier.padding(bottom = 8.dp), colorOf = { _, k -> kindColor(k) })
                kinds.forEach { (k, v) ->
                    val profit = d.holdings.filter { it.kind == k }.mapNotNull { it.profit }.takeIf { it.isNotEmpty() }?.sum()
                    val dayDiff = day?.let { (a, b) -> (b.parts[k] ?: 0L) - (a.parts[k] ?: 0L) }
                    ShareRow(k, v, total, kindColor(k), onClick = { openKind = if (openKind == k) null else k },
                        sub = listOfNotNull(dayDiff?.let { "前日比 ${Yen.signed(it)}円" }, profit?.let { "損益 ${Yen.signed(it)}円" })
                            .joinToString("・").ifEmpty { null })
                    if (openKind == k) {
                        Column(Modifier.padding(start = 20.dp, bottom = 8.dp)) {
                            d.holdings.filter { it.kind == k }.sortedByDescending { it.value }.forEach { h ->
                                LineRow(h.name, {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Amount(h.value)
                                        h.dayChange?.takeIf { it != 0L }?.let { c ->
                                            Text("前日比 " + Yen.signed(c), style = MaterialTheme.typography.labelSmall, color = if (c >= 0) Good else Bad)
                                        }
                                        h.profit?.let { p ->
                                            val r = Insights.profitRate(h)
                                            Text(Yen.signed(p) + (r?.let { "（${if (it >= 0) "+" else "−"}${"%.1f".format(kotlin.math.abs(it) * 100)}%）" } ?: ""),
                                                style = MaterialTheme.typography.labelSmall, color = if (p >= 0) Good else Bad)
                                        }
                                    }
                                }, sub = h.institution)
                            }
                        }
                    }
                }
            }
        }

        Section("口座", subtitle = "種類を押すと開きます。口座を押すと、その口座の入出金") {
            Column {
                var openTypes by remember { mutableStateOf(setOf<String>()) }
                d.accountGroups.forEach { (type, list) ->
                    val isOpen = type in openTypes
                    GroupHeader(type, "${list.size}口座", if (type != "カード") list.sumOf { it.balance ?: 0L } else null, isOpen) {
                        openTypes = if (isOpen) openTypes - type else openTypes + type
                    }
                    if (isOpen) list.forEach { a ->
                        val name = d.accountNames.firstOrNull { it == a.name }
                        Column(Modifier.fillMaxWidth().padding(start = 12.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = name != null) { name?.let(onOpenAccount) }) {
                            LineRow(a.name, { Text(a.balance?.let { Yen.yen(it) } ?: "—", fontWeight = FontWeight.SemiBold) }, sub = "登録 ${a.registered}")
                        }
                    }
                }
            }
        }

        Section("負債 ${Yen.yen(d.totalDebt)}") {
            Column {
                var closed by remember { mutableStateOf(setOf<String>()) }
                Insights.debtGroups(d).forEach { (g, list) ->
                    val isOpen = g !in closed
                    GroupHeader(g, "${list.size}件", list.sumOf { it.balance }, isOpen) { closed = if (isOpen) closed + g else closed - g }
                    if (isOpen) list.forEach { l ->
                        Column(Modifier.padding(start = 12.dp)) {
                            // カードは名称が「ご利用残高」だけなので、カードの名前を見出しにする
                            val generic = l.name.isBlank() || l.name.contains("利用残高")
                            LineRow(if (generic) l.institution else l.name, { Amount(l.balance) },
                                sub = (if (generic) l.kind else "${l.kind}・${l.institution}") + (if (l.manual) "・手入力（${l.asOf} 時点）" else ""))
                        }
                    }
                }
                if (d.liabilities.any { it.manual }) Note("手入力の残高は、設定の「マネーフォワードにないローン」で直せます")
            }
        }
    }
}

/** 開け閉めできるまとまりの見出し（名前・件数・合計） */
@Composable
private fun GroupHeader(title: String, count: String, total: Long?, open: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (open) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Note(count)
        Spacer(Modifier.weight(1f))
        if (total != null) Text(Yen.yen(total), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** 有価証券：今の評価・最近の値動き・銘柄ごとの動き・入金と運用の成果・かたより・口座の種類 */
@Composable
private fun SecuritiesTab(d: MoneyData) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        SecuritiesSection(d)
        HoldingMovesSection(d)
        AttributionSection(d)
        val warn = remember(d) { Insights.concentration(d) }
        if (warn.isNotEmpty()) Section("かたよりの注意", subtitle = "個別株1銘柄が資産の10%超、1つの金融機関が50%超のとき") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                warn.forEach { w ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(money.warn.copy(alpha = 0.12f)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.WarningAmber, null, tint = money.warn)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${w.label}（${w.what}）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Note("資産総額の ${Insights.pct(w.share)}（${Yen.short(w.value)}）・目安は ${Insights.pct(w.limit)} まで")
                        }
                    }
                }
            }
        }

        val classes = remember(d) { Insights.accountClasses(d) }
        if (classes.isNotEmpty()) Section("口座の種類ごとの運用", subtitle = "株式・投資信託・年金を、制度と口座ごとに") {
            Column {
                val total = classes.sumOf { it.value }
                classes.forEachIndexed { i, c ->
                    ShareRow(c.label, c.value, total, seriesColor(i + 1),
                        sub = c.note + "・${c.items}銘柄" + (c.profit?.let { "・損益 ${Yen.signed(it)}円" } ?: ""))
                }
                Note("マネーフォワードのデータには NISA と課税口座の区別がないため、証券口座は口座ごとに分けています", Modifier.padding(top = 6.dp))
            }
        }

    }
}

/** 計画：積立状況・資産配分の目標・ローン完済・将来の見込み */
@Composable
private fun PlanTab(d: MoneyData, targets: Map<String, Int>, targetsDefault: Boolean, onEditTargets: () -> Unit, plans: PlansEdit?) {
    val today = remember { LocalDate.now() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        PlansSection(d, plans)
        AllocationSection(d, targets, targetsDefault, onEditTargets)
        LoanSection(d, today)
        ProjectionSection(d, today)
    }
}

/** 有価証券の今の評価と、最近の変化（評価額の推移） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecuritiesSection(d: MoneyData) {
    val s = remember(d) { Insights.securities(d) } ?: run { Note("有価証券のデータがありません", Modifier.padding(20.dp)); return }
    HeroCard("有価証券の評価額", Yen.yen(s.value)) {
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            s.profit?.let { p -> HeroChip("評価損益", Yen.signed(p) + (s.rate?.let { "（${signedPct(it)}）" } ?: ""), p >= 0) }
            s.dayChange?.let { HeroChip("前日比", Yen.signed(it), it >= 0) }
        }
        Spacer(Modifier.height(8.dp))
        s.cost?.let { HeroNote("取得額 ${Yen.yen(it)}・株式・投資信託・暗号資産（年金は除く）") }
        d.latest?.let { HeroNote("${it.date} 時点") }
    }
    var days by remember { mutableIntStateOf(90) }
    val trend = remember(d, days) { Insights.securitiesTrend(d, days.toLong()) }
    Section("最近の変化", subtitle = "評価額の増減（買い増し・売却の分を含む）",
        action = { Chips(days, listOf(30 to "1か月", 90 to "3か月", 365 to "1年")) { days = it } }) {
        Column {
            if (s.changes.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.changes.forEach { (k, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background((if (v >= 0) Good else Bad).copy(alpha = 0.10f)).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Yen.short(v).let { if (v > 0) "+$it" else it }, style = MaterialTheme.typography.labelLarge, color = if (v >= 0) Good else Bad, maxLines = 1)
                    }
                }
            }
            if (trend.size >= 2) {
                Spacer(Modifier.height(8.dp))
                Lines(trend.map { it.first }, listOf(trend.map { it.second.toDouble() }), listOf("評価額"), listOf(seriesColor(2)),
                    { Yen.short(it.toLong()) }, fromZero = false, axisLabel = { trend[it].first.drop(5) })
            }
        }
    }
}

/** 銘柄ごとの評価と値動き（評価損益の差なので、買い増し・売却の分は入らない） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoldingMovesSection(d: MoneyData) {
    val groups = remember(d) { Insights.securityGroups(d) }
    if (groups.isEmpty()) return
    val prevDate = groups.flatMap { it.items }.firstNotNullOfOrNull { it.prevDate }
    val monthDate = groups.flatMap { it.items }.firstNotNullOfOrNull { it.monthDate }
    var sort by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    var only by remember { mutableStateOf<Int?>(null) }  // 目安で絞る（null なら全部）
    Section("銘柄ごとの評価", subtitle = "同じ銘柄は口座をまたいでまとめます（年金の商品も含む）。押すと口座ごとの内訳と、持ち続けるかの目安",
        action = { Chips(sort, listOf(0 to "評価額", 1 to "損益率", 2 to "目安")) { sort = it } }) {
        Column {
            val list = when (sort) {
                1 -> groups.sortedByDescending { it.rate ?: Double.NEGATIVE_INFINITY }
                2 -> groups.sortedWith(compareByDescending<Insights.SecurityGroup> { it.risk.level }.thenByDescending { it.value })
                else -> groups
            }.filter { only == null || it.risk.level == only }
            val counts = groups.groupingBy { it.risk.level }.eachCount()
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 1, 2).forEach { l ->
                    val on = only == l
                    Kpi(listOf("続けやすい", "確かめたい", "見直し候補")[l], "${counts[l] ?: 0}銘柄",
                        sub = if (on) "絞り込み中" else "押すと絞る", subColor = if (on) riskColor(l) else null,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                            .then(if (on) Modifier.border(2.dp, riskColor(l), RoundedCornerShape(20.dp)) else Modifier)
                            .clickable { only = if (on) null else l },
                        accent = riskColor(l))
                }
            }
            if (only != null && list.isEmpty()) Note("この目安の銘柄はありません", Modifier.padding(vertical = 8.dp))
            val maxV = groups.maxOf { it.value }.coerceAtLeast(1)
            list.forEach { g ->
                val id = g.kind + "|" + g.name
                val isOpen = open == id
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (isOpen) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                    .clickable { open = if (isOpen) null else id }.padding(horizontal = 6.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(kindColor(g.kind), 10)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.bodyMedium, maxLines = if (isOpen) 3 else 1)
                            Note("${g.style.label}・値動き${g.style.swing}・" + (if (g.items.size > 1) "${g.items.size}口座" else g.items.first().h.institution))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Yen.yen(g.value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            g.profit?.let { p ->
                                Text(Yen.signed(p) + (g.rate?.let { "（${signedPct(it)}）" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall, color = if (p >= 0) Good else Bad)
                            }
                        }
                    }
                    Meter(g.value.toFloat() / maxV, kindColor(g.kind), Modifier.padding(start = 20.dp, top = 4.dp), height = 4)
                    val chips = listOfNotNull(
                        g.dayChange?.let { "前日比" to it },
                        g.prevMove?.takeIf { it != 0L }?.let { "前回（${prevDate?.drop(5)?.replace('-', '/')}）から" to it },
                        g.monthMove?.takeIf { it != 0L }?.let { "1か月前から" to it },
                    )
                    FlowRow(Modifier.padding(start = 20.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Badge(g.risk.label, riskColor(g.risk.level))
                        Badge("資産の${Insights.pct(g.share)}", MaterialTheme.colorScheme.onSurfaceVariant)
                        chips.forEach { (k, v) -> Badge("$k ${Yen.signed(v)}", if (v >= 0) Good else Bad) }
                    }
                    if (isOpen) {
                        Column(Modifier.padding(start = 20.dp, top = 8.dp)) {
                            g.risk.reasons.forEach { r ->
                                Row(Modifier.padding(vertical = 2.dp)) {
                                    Text("・", style = MaterialTheme.typography.bodySmall)
                                    Text(r, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (g.items.size > 1 || g.items.first().h.institution.isNotBlank()) {
                                Text("口座ごと", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                g.items.forEach { m ->
                                    val h = m.h
                                    LineRow(h.institution.ifBlank { "—" }, {
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(Yen.yen(h.value), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            h.profit?.let { p ->
                                                Text(Yen.signed(p) + (m.rate?.let { "（${signedPct(it)}）" } ?: ""),
                                                    style = MaterialTheme.typography.labelSmall, color = if (p >= 0) Good else Bad)
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
            Note(Insights.RISK_KINDS_NOTE + "。銘柄の型は名前から見分けています", Modifier.padding(top = 8.dp))
            if (prevDate == null && groups.none { it.dayChange != null }) {
                Note("値動きは、マネーフォワードから同期した日ごとの保有資産を比べて出します。同期を2回以上すると表示されます", Modifier.padding(top = 4.dp))
            } else if (monthDate == null) {
                Note("1か月前との比較は、同期を1か月続けると表示されます", Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun riskColor(level: Int): Color = when (level) { 0 -> Good; 1 -> money.warn; else -> Bad }

private fun signedPct(r: Double) = (if (r >= 0) "+" else "−") + "%.1f%%".format(kotlin.math.abs(r) * 100)

/** 運用の資産の増減を「入金」と「運用の成果」に分ける */
@Composable
private fun AttributionSection(d: MoneyData) {
    val all = remember(d) { Insights.attribution(d) }
    if (all.size < 2) return
    var span by remember { mutableIntStateOf(12) }
    Section("入金と運用の成果", subtitle = "株式・投資信託・暗号資産の増減の内訳",
        action = { Chips(span, listOf(12 to "1年", 36 to "3年", 0 to "全期間")) { span = it } }) {
        Column {
            val list = if (span == 0) all else all.takeLast(span)
            val c = list.sumOf { it.contribution }; val g = list.sumOf { it.gain }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi("入金で増えた", Yen.signed(c) + "円", modifier = Modifier.weight(1f), accent = seriesColor(1))
                Kpi("運用で増えた", Yen.signed(g) + "円", subColor = if (g >= 0) Good else Bad,
                    sub = if (c + g != 0L) "増えた分の ${Insights.pct(g.toDouble() / (c + g).coerceAtLeast(1))}" else null,
                    modifier = Modifier.weight(1f), accent = if (g >= 0) Good else Bad)
            }
            Spacer(Modifier.height(10.dp))
            Bars(list.map { it.month }, list.map { it.contribution }, list.map { it.gain }, "入金", "運用",
                aColor = seriesColor(1), bColor = money.good, format = { Yen.signed(it) + "円" })
            Note("入金は銀行・カード側の明細（証券口座への振込など）から数えます。給与天引きの積立（持株会など）は入金に入らないため、運用の成果に含まれます。年金は掛金が明細に出ないので入れていません",
                Modifier.padding(top = 8.dp))
        }
    }
}

/** 資産配分：今の比率と目標とのずれ、目標に戻すのに動かす額 */
@Composable
private fun AllocationSection(d: MoneyData, targets: Map<String, Int>, isDefault: Boolean, onEdit: () -> Unit) {
    val rows = remember(d, targets) { Insights.allocation(d, targets) }
    if (rows.isEmpty()) return
    val hasTarget = targets.values.sum() > 0
    Section("資産配分", subtitle = if (hasTarget) "今の比率と目標（点線）" + (if (isDefault) "。目標は代表的な目安（設定で変えられます）" else "") else "目標の比率を決めると、ずれと動かす額を出します",
        action = { TextButton(onClick = onEdit) { Text(if (hasTarget) "目標を変える" else "目標を決める") } }) {
        Column {
            // 今の配分を1本の帯で
            Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50))) {
                rows.filter { it.share > 0 }.forEach { r -> Box(Modifier.weight(r.share.toFloat()).height(14.dp).background(kindColor(r.kind))) }
            }
            Spacer(Modifier.height(10.dp))
            rows.forEach { r ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(kindColor(r.kind), 10)
                        Spacer(Modifier.width(8.dp))
                        Text(r.kind, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(Insights.pct(r.share), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        if (r.target != null) Text(" / ${Insights.pct(r.target)}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (r.target != null && r.move != null) {
                        TargetMeter(r.share, r.target, kindColor(r.kind))
                        val total = d.latest?.total ?: 0
                        val off = kotlin.math.abs(r.move) > total * 0.02
                        Note(
                            when { !off -> "目標どおり"; r.move > 0 -> "あと ${Yen.short(r.move)} 増やすと目標"; else -> "${Yen.short(-r.move)} 多い（目標より）" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetMeter(share: Double, target: Double, color: Color) {
    val line = MaterialTheme.colorScheme.onSurface
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.fillMaxWidth().height(14.dp).padding(vertical = 3.dp)) {
        val w = size.width; val h = size.height
        drawRoundRect(track, cornerRadius = CornerRadius(h / 2))
        drawRoundRect(color, size = Size((w * share.toFloat()).coerceIn(0f, w), h), cornerRadius = CornerRadius(h / 2))
        val x = (w * target.toFloat()).coerceIn(1f, w - 1f)
        drawLine(line, Offset(x, -4f), Offset(x, h + 4f), 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))
    }
}

/** 住宅ローンの完済の見込み */
@Composable
private fun LoanSection(d: MoneyData, today: LocalDate) {
    val loan = remember(d) { Insights.loan(d, today) } ?: return
    val each = remember(d) { Insights.loans(d, today) }
    Section("ローン完済の見込み", subtitle = "残高 ÷ 毎月の返済額（利息を除いた目安）") {
        Column {
            if (each.size > 1) {
                each.forEach { l ->
                    LineRow(l.name, {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${l.payoff.year}年${l.payoff.monthValue}月", fontWeight = FontWeight.SemiBold)
                            Note("月 ${Yen.short(l.monthly)}")
                        }
                    }, sub = "残高 ${Yen.short(l.balance)}" + (if (l.asOf.isNotBlank()) "（${l.asOf} 時点・手入力）" else ""))
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi(if (each.size > 1) "全部の完済" else "完済の目安", "${loan.payoff.year}年${loan.payoff.monthValue}月", sub = "あと約${loan.monthsLeft / 12}年${loan.monthsLeft % 12}か月",
                    modifier = Modifier.weight(1f), accent = MaterialTheme.colorScheme.secondary)
                Kpi("毎月の返済", Yen.short(loan.monthly), sub = "残高 ${Yen.short(loan.balance)}", modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            val paid = loan.paidTotal
            val progress = paid.toFloat() / (paid + loan.balance)
            Row { Text("返した額 ${Yen.short(paid)}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium); Text(Insights.pct(progress.toDouble()), style = MaterialTheme.typography.labelMedium) }
            Meter(progress, MaterialTheme.colorScheme.secondary, Modifier.padding(top = 4.dp), height = 10)
            Note("返した額は ${loan.since.replace("-", "年")}月からの返済の明細の合計（利息を含む）。実際の完済は利息の分だけ目安より少し遅くなります", Modifier.padding(top = 6.dp))
            if (loan.yearly.size >= 2) {
                Spacer(Modifier.height(8.dp))
                Bars(loan.yearly.map { it.first }, loan.yearly.map { it.second }, aName = "返済", aColor = MaterialTheme.colorScheme.secondary, height = 140.dp)
            }
        }
    }
}

/** 将来の資産の見込み（今の資産と毎月の積立、年利3・5・7%） */
@Composable
private fun ProjectionSection(d: MoneyData, today: LocalDate) {
    val start = d.latest?.total ?: return
    val monthly = remember(d) { Insights.monthlySaving(d, today) }
    var years by remember { mutableIntStateOf(20) }
    val rates = listOf(0.03, 0.05, 0.07)
    val lines = rates.map { Insights.project(start, monthly, it, years) }
    Section("将来の資産の見込み", subtitle = "今の資産 ${Yen.short(start)}＋毎月 ${Yen.short(monthly)} の積立",
        action = { Chips(years, listOf(10 to "10年", 20 to "20年", 30 to "30年")) { years = it } }) {
        Column {
            val colors = listOf(seriesColor(4), seriesColor(0), seriesColor(2))
            Lines((0..years).map { "${today.year + it}年" }, lines.map { l -> l.map { it.toDouble() } },
                rates.map { "年${(it * 100).toInt()}%" }, colors, { Yen.short(it.toLong()) }, height = 200.dp,
                axisLabel = { "${today.year + it}" })
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rates.forEachIndexed { i, r -> Kpi("年${(r * 100).toInt()}%", Yen.short(lines[i].last()), sub = "${years}年後", modifier = Modifier.weight(1f), accent = colors[i]) }
            }
            Note("毎月の積立は直近1年の（収入−支出）の平均。資産全体が同じ利回りで増えると仮定した単純な試算で、税金・インフレ・取り崩しは考えていません",
                Modifier.padding(top = 8.dp))
        }
    }
}

/** 「2026-12-19」→「12/19」 */
private fun dayLabel(date: String): String = date.drop(5).split('-').joinToString("/") { it.trimStart('0') }
