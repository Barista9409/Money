package io.github.barista9409.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.barista9409.money.data.Business
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.MonthFlow
import java.time.LocalDate
import io.github.barista9409.money.data.Yen

/** 分析：支出の内訳（項目を押すと中項目と明細）、支出と貯蓄のバランス、家計の黄金比との比較、収支の推移（貯蓄率も）、予算、固定費、年払い */
@Composable
fun AnalysisScreen(d: MoneyData, startMonth: String?, startCat: String?) {
    var view by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        PillTabs(view, listOf("支出の内訳", "支出と貯蓄", "アドバイス", "収支の推移", "予算", "固定費", "年払い"), { view = it })
        when (view) {
            0 -> Breakdown(d, startMonth, startCat)
            1 -> SavingBalance(d)
            2 -> Advice(d)
            3 -> Trend(d)
            4 -> Budget(d)
            5 -> FixedCosts(d)
            else -> Yearly(d)
        }
    }
}

/** 変動費・固定費・その他の色 */
private fun kindTone(kind: String): Color = when (kind) { "固定費" -> seriesColor(1); "変動費" -> seriesColor(3); else -> seriesColor(11) }

/** 支出の内訳で見る範囲 */
private const val HOUSE = "家計費"
private const val ALL = "すべて"

/** 支出の内訳。家計費（変動費・固定費・その他）、事業費（科目ごと）、その両方のどれかを選んで見る */
@Composable
private fun Breakdown(d: MoneyData, startMonth: String?, startCat: String?) {
    val defaultMonth = d.months.getOrNull(d.months.size - 2) ?: d.months.lastOrNull() ?: ""
    var month by remember(d, startMonth) { mutableStateOf(startMonth ?: defaultMonth) }
    var scope by rememberSaveable(startMonth, startCat) { mutableStateOf(if (startCat == Business.BIG) Business.BIG else HOUSE) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, d.months) { month = it }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
            Chips(scope, listOf(HOUSE to HOUSE, Business.BIG to Business.BIG, ALL to ALL)) { scope = it }
        }
        when (scope) {
            HOUSE -> HouseBreakdown(d, month, startMonth, startCat)
            Business.BIG -> BusinessBreakdown(d, month)
            else -> AllBreakdown(d, month) { scope = it }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 家計費と事業費の金額と割合。押すと、それぞれの内訳へ */
@Composable
private fun AllBreakdown(d: MoneyData, month: String, onPick: (String) -> Unit) {
    val house = remember(d, month) { Insights.expenseByKind(d, month) }
    val biz = remember(d, month) { d.midBreakdown(month, Business.BIG) }
    val items = listOf(HOUSE to house.sumOf { (_, l) -> l.sumOf { it.second } }, Business.BIG to biz.sumOf { it.second }).filter { it.second > 0 }
    val total = items.sumOf { it.second }
    val houseColor = seriesColor(0)
    val color = { k: String -> if (k == HOUSE) houseColor else catStyle(k).color }
    Section("支出 ${Yen.yen(total)}", subtitle = "押すと内訳が出ます") {
        Column {
            Donut(items, showAmount = true, colorOf = { _, k -> color(k) })
            Spacer(Modifier.height(8.dp))
            items.forEach { (k, v) ->
                val names = if (k == HOUSE) house.map { it.first } else biz.map { it.first }
                ShareRow(k, v, total, color(k), leading = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "内訳を見る", tint = color(k)) },
                    onClick = { onPick(k) }, sub = names.take(3).joinToString("・") + if (names.size > 3) " など${names.size}項目" else "")
            }
        }
    }
}

/** 事業費を科目ごとに。押すと明細 */
@Composable
private fun BusinessBreakdown(d: MoneyData, month: String) {
    val items = remember(d, month) { d.midBreakdown(month, Business.BIG) }
    var open by remember(d, month) { mutableStateOf<String?>(null) }
    val total = items.sumOf { it.second }
    Section("事業費 ${Yen.yen(total)}", subtitle = "家計の口座から払った、事業の経費") {
        Column {
            if (items.isEmpty()) Note("この月の事業費はありません") else Donut(items)
            Spacer(Modifier.height(8.dp))
            items.forEachIndexed { i, (k, v) ->
                ShareRow(k, v, total, seriesColor(i), onClick = { open = if (open == k) null else k })
                if (open == k) Column(Modifier.padding(start = 20.dp, bottom = 8.dp)) {
                    d.monthTransactions(month).filter { it.big == Business.BIG && it.mid == k && it.inTotals && !it.isIncome }.forEach { TxLine(it, compact = true) }
                }
            }
            TrendBars(d, Business.BIG)
        }
    }
}

/** 項目の月別の推移（1年・2年・全期間） */
@Composable
private fun TrendBars(d: MoneyData, big: String) {
    var span by remember(big) { mutableIntStateOf(24) }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${big}の月別の推移", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Chips(span, listOf(12 to "1年", 24 to "2年", 0 to "全期間")) { span = it }
    }
    val t = d.categoryTrend(big).let { if (span == 0) it else it.takeLast(span) }
    Bars(t.map { it.first }, t.map { it.second }, aName = big, aColor = catStyle(big).color)
}

/** 家計費（事業費を除く支出） */
@Composable
private fun HouseBreakdown(d: MoneyData, month: String, startMonth: String?, startCat: String?) {
    var open by remember(d, startCat, month) { mutableStateOf(startCat.takeIf { startMonth == null || month == startMonth }) }
    // 変動費・固定費・その他（予算の区分）で分けて見る。kind が空なら全部
    val kinds = remember(d, month) { Insights.expenseByKind(d, month) }
    var pick by rememberSaveable(startMonth, startCat) { mutableStateOf("") }
    val kind = pick.takeIf { p -> kinds.any { it.first == p } }.orEmpty()
    val groups = kinds.filter { kind.isEmpty() || it.first == kind }
    val cats = groups.flatMap { it.second }.sortedByDescending { it.second }
    val total = cats.sumOf { it.second }
    // 「まとめ」では3つの区分にまとめ、押すと中の項目を開く（最初は閉じておく。ホームから項目を選んで来たときは、その区分を開く）
    val grouped = kind.isEmpty() && kinds.size > 1
    var openKinds by remember(d, startMonth, startCat) {
        mutableStateOf(setOfNotNull(kinds.firstOrNull { (_, l) -> l.any { it.first == startCat } }?.first))
    }
    Section((kind.ifEmpty { HOUSE }) + " ${Yen.yen(total)}", subtitle = "円グラフや項目を押すと詳しく") {
        Column {
            if (kinds.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Chips(kind, listOf("" to "まとめ") + kinds.map { it.first to it.first }) { pick = it; open = null }
            }
            if (grouped) Donut(kinds.map { (g, l) -> g to l.sumOf { it.second } }, showAmount = true, colorOf = { _, g -> kindTone(g) })
            else Donut(cats, colorOf = { _, k -> catStyle(k).color })
            Spacer(Modifier.height(8.dp))
            groups.forEach { (g, list) ->
                val isOpen = !grouped || g in openKinds
                if (grouped) ShareRow(g, list.sumOf { it.second }, total, kindTone(g), leading = {
                    Icon(if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (isOpen) "閉じる" else "開く", tint = kindTone(g))
                }, onClick = { openKinds = if (isOpen) openKinds - g else openKinds + g }, sub = list.take(3).joinToString("・") { it.first } + if (list.size > 3) " など${list.size}項目" else "")
                if (isOpen) list.forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { open = if (open == k) null else k })
                    if (open == k) {
                        Column(Modifier.padding(start = 50.dp, bottom = 8.dp)) {
                            d.midBreakdown(month, k).forEach { (mid, mv) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text(mid, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(Yen.yen(mv), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            d.monthTransactions(month).filter { it.big == k && it.inTotals && !it.isIncome }.forEach { TxLine(it, compact = true) }
                            TrendBars(d, k)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Trend(d: MoneyData) {
    var span by remember { mutableIntStateOf(12) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Section("月別の収入と支出", action = { Chips(span, listOf(12 to "1年", 36 to "3年", 0 to "全期間")) { span = it } }) {
            val flows = d.monthlyFlow.let { if (span == 0) it else it.takeLast(span) }
            Column {
                Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "収入", "支出", aColor = money.income, bColor = money.expense)
                val avgI = if (flows.isNotEmpty()) flows.sumOf { it.income } / flows.size else 0
                val avgE = if (flows.isNotEmpty()) flows.sumOf { it.expense } / flows.size else 0
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Kpi("月平均の収入", Yen.short(avgI), modifier = Modifier.weight(1f), accent = money.income)
                    Kpi("月平均の支出", Yen.short(avgE), modifier = Modifier.weight(1f), accent = money.expense)
                }
            }
        }
        ExpenseMixSection(d, span)
        SavingsRate(d, span)
        Section("年別の収支") {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    listOf("年" to 0.6f, "収入" to 1f, "支出" to 1f, "収支" to 1f).forEach { (s, w) ->
                        Text(s, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                var openYears by remember(d) { mutableStateOf(setOf<String>()) }
                d.yearlyFlow().forEach { (y, inc, exp) ->
                    val isOpen = y in openYears
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { openYears = if (isOpen) openYears - y else openYears + y }
                            .padding(vertical = 6.dp),
                    ) {
                        Text((if (isOpen) "▾ " else "▸ ") + y, Modifier.weight(0.6f))
                        Text(Yen.short(inc), Modifier.weight(1f))
                        Text(Yen.short(exp), Modifier.weight(1f))
                        Text(Yen.short(inc - exp), Modifier.weight(1f), color = if (inc >= exp) Good else Bad)
                    }
                    if (isOpen) {
                        // その年の月別（新しい月から）
                        d.monthlyFlow.filter { it.month.startsWith(y) }.sortedByDescending { it.month }.forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text("　" + m.month.takeLast(2).trimStart('0') + "月", Modifier.weight(0.6f),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(Yen.short(m.income), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                Text(Yen.short(m.expense), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                Text(Yen.short(m.income - m.expense), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                    color = if (m.income >= m.expense) Good else Bad)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 固定費・変動費・その他の支出の推移（予算の区分で分ける）と、収入に対する割合 */
@Composable
private fun ExpenseMixSection(d: MoneyData, span: Int) {
    val today = remember { LocalDate.now() }
    val mix = remember(d, span) { Insights.expenseMix(d, today, span) }
    if (mix.isEmpty() || d.budgets.isEmpty()) return
    val fixedC = MaterialTheme.colorScheme.secondary
    val varC = money.expense
    val otherC = MaterialTheme.colorScheme.outline
    Section("固定費と変動費の推移", subtitle = "予算の区分（固定費・変動費）で分けた支出。その他は現金・カード、特別な支出、事業費など") {
        Column {
            StackedBars(mix.map { it.month }, listOf(mix.map { it.fixed }, mix.map { it.variable }, mix.map { it.other }),
                listOf("固定費", "変動費", "その他"), listOf(fixedC, varC, otherC),
                extra = { i -> mix[i].savingsRate?.let { "貯蓄率 ${Insights.pct(it)}" } })
            val inc = mix.sumOf { it.income }.coerceAtLeast(1)
            val n = mix.size
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("固定費", mix.sumOf { it.fixed }, fixedC), Triple("変動費", mix.sumOf { it.variable }, varC), Triple("その他", mix.sumOf { it.other }, otherC))
                    .forEach { (k, v, c) ->
                        Kpi(k, Yen.short(v / n), sub = "月平均・収入の${Insights.pct(v.toDouble() / inc)}", modifier = Modifier.weight(1f), accent = c)
                    }
            }
            Note("固定費は収入の3割以内、固定費＋変動費は7〜8割以内がひとつの目安です", Modifier.padding(top = 8.dp))
            // 年ごとの表
            val years = mix.groupBy { it.month.take(4) }.toSortedMap().entries.reversed()
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                listOf("年" to 0.7f, "固定費" to 1f, "変動費" to 1f, "その他" to 1f, "貯蓄率" to 0.8f).forEach { (t, w) ->
                    Text(t, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            years.forEach { (y, v) ->
                HorizontalDivider()
                val m = v.size
                val r = Insights.savingsRate(v.map { MonthFlow(it.month, it.income, it.expense) })
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(y, Modifier.weight(0.7f), style = MaterialTheme.typography.bodySmall)
                    Text(Yen.short(v.sumOf { it.fixed } / m), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(Yen.short(v.sumOf { it.variable } / m), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(Yen.short(v.sumOf { it.other } / m), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(r?.let { Insights.pct(it) } ?: "—", Modifier.weight(0.8f), style = MaterialTheme.typography.bodySmall,
                        color = if ((r ?: 0.0) >= 0.2) Good else if ((r ?: 0.0) < 0) Bad else MaterialTheme.colorScheme.onSurface)
                }
            }
            Note("年ごとの固定費・変動費・その他は月平均", Modifier.padding(top = 4.dp))
        }
    }
}

/** 貯蓄率の推移（終わった月だけ）。点線は期間全体の貯蓄率 */
@Composable
private fun SavingsRate(d: MoneyData, span: Int) {
    val today = remember { LocalDate.now() }
    val flows = remember(d, span) { Insights.completeFlows(d, today, span) }
    val rates = remember(flows) { Insights.savingsRates(flows) }
    val avg = Insights.savingsRate(flows)
    Section("貯蓄率の推移", subtitle = "（収入−支出）÷ 収入。点線は期間全体の貯蓄率") {
        Column {
            if (rates.size < 2 || avg == null) { Note("データがありません"); return@Column }
            // 極端な月（収入がとても少ない月など）でグラフがつぶれないよう、−100%〜100% に収める
            Lines(rates.map { it.first }, listOf(rates.map { it.second.coerceIn(-1.0, 1.0) * 100 }), listOf("貯蓄率"),
                listOf(MaterialTheme.colorScheme.primary), { "%.0f%%".format(it) }, base = avg * 100)
            val years = flows.groupBy { it.month.take(4) }.toSortedMap().entries.toList().takeLast(5)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                years.forEach { (y, v) ->
                    val r = Insights.savingsRate(v)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(y, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r?.let { Insights.pct(it) } ?: "—", style = MaterialTheme.typography.titleSmall,
                            color = if ((r ?: 0.0) >= 0.2) Good else if ((r ?: 0.0) < 0) Bad else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/** 毎月のように払っているもの（サブスク・保険・通信費など）を、年額の大きい順に */
@Composable
private fun FixedCosts(d: MoneyData) {
    val today = remember { LocalDate.now() }
    val list = remember(d) { Insights.recurring(d, today) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        if (list.isEmpty()) { Note("毎月の支払いは見つかりませんでした（1年分の明細が必要です）", Modifier.padding(20.dp)); return@Column }
        val year = list.sumOf { it.yearly }
        HeroCard("毎月の支払い（月あたり）", Yen.yen(year / 12)) {
            HeroNote("${list.size}件・1年で ${Yen.yen(year)}")
            HeroNote("1年の額が大きいものから見直すと効果が大きくなります")
        }
        Section("見直しの候補", subtitle = "直近1年で6割以上の月に、同じくらいの額を払っているもの") {
            Column {
                list.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CatIcon(r.big, 34)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Note("${r.big}・${r.mid}・直近1年で${r.months}か月")
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("月 " + Yen.yen(r.monthly), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Note("1年で ${Yen.yen(r.yearly)}")
                        }
                    }
                    Meter(r.yearly.toFloat() / list.first().yearly, catStyle(r.big).color, height = 4)
                }
            }
        }
    }
}

/** 年に1回など決まった時期に払っている大きな出費と、毎月積み立てておく額 */
@Composable
private fun Yearly(d: MoneyData) {
    val today = remember { LocalDate.now() }
    val list = remember(d) { Insights.seasonal(d, today) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        if (list.isEmpty()) { Note("決まった時期の出費は見つかりませんでした（2年分以上の明細が必要です）", Modifier.padding(20.dp)); return@Column }
        val reserve = list.sumOf { it.reserve }
        HeroCard("毎月積み立てておく額", Yen.yen(reserve)) {
            HeroNote("年に1回などの出費 ${list.size}件・年 ${Yen.yen(list.sumOf { it.perYear })}")
            HeroNote("この額を毎月よけておくと、出費の月に家計がへこみません")
        }
        // 月ごとの見込み（1月〜12月）
        val byMonth = (1..12).map { m -> list.filter { m in it.months }.sumOf { it.perYear / it.months.size.coerceAtLeast(1) } }
        Section("出費が集まる月", subtitle = "毎年の見込み（月ごと）") {
            Bars((1..12).map { "${it}月" }, byMonth, aName = "見込み", aColor = MaterialTheme.colorScheme.tertiary, height = 150.dp)
        }
        Section("決まった時期の出費", subtitle = "直近3年で、2年以上同じ時期に払っているもの") {
            Column {
                list.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CatIcon(s.big, 34)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Note("毎年 ${s.months.joinToString("・") { "${it}月" }}ごろ・${s.years}年分")
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Yen.yen(s.perYear), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Note("月 ${Yen.yen(s.reserve)}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Budget(d: MoneyData) {
    val months = d.months.takeLast(13)
    var month by remember(d) { mutableStateOf(months.lastOrNull() ?: "") }
    val rows = d.budgetRows(month)
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, months) { month = it }
        if (rows.isEmpty()) { Text("予算のデータ（budgets.csv）がありません", Modifier.padding(16.dp)); return@Column }
        if (d.group != null) Note("予算は家計全体のものです。ここではグループ「${d.group}」の口座の支出だけと比べています", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        // 予算を0円にしている項目は「決めていない」とみなし、合計に入れない（ホームと同じ）
        val planned = rows.filter { it.budget > 0 }
        val tb = planned.sumOf { it.budget }; val ta = planned.sumOf { it.actual }
        HeroCard("予算の残り", if (tb >= ta) Yen.yen(tb - ta) else "−" + Yen.yen(ta - tb)) {
            HeroNote("使った額 ${Yen.yen(ta)} ／ 予算 ${Yen.yen(tb)}")
            Spacer(Modifier.height(8.dp))
            Meter(if (tb > 0) ta.toFloat() / tb else 0f, if (ta > tb) Color(0xFFFFB4B4) else Color.White, track = Color.White.copy(alpha = 0.18f))
        }
        rows.groupBy { it.kind }.forEach { (kind, list) ->
            Section(kind) {
                Column {
                    list.forEach { r ->
                        val pct = if (r.budget > 0) r.actual.toFloat() / r.budget else if (r.actual > 0) 1.5f else 0f
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            CatIcon(r.big, 32)
                            Spacer(Modifier.padding(start = 10.dp))
                            Column(Modifier.weight(1f)) {
                                Row {
                                    Text(r.big, Modifier.weight(1f))
                                    Text("${Yen.fmt(r.actual)} / ${Yen.fmt(r.budget)}", style = MaterialTheme.typography.bodySmall)
                                }
                                Meter(pct, if (pct > 1f) Bad else catStyle(r.big).color, Modifier.padding(top = 5.dp), height = 6)
                                Text(if (r.left >= 0) "残り ${Yen.yen(r.left)}" else "${Yen.yen(-r.left)} 超過",
                                    style = MaterialTheme.typography.labelSmall, color = if (r.left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else Bad)
                            }
                        }
                    }
                }
            }
        }
        Text("予算はマネーフォワードに設定していた値。実績は振替・計算対象外を除いた支出です。",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
    }
}
