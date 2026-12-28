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
import io.github.barista9409.money.data.Balance
import io.github.barista9409.money.data.Business
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.MonthFlow
import java.time.LocalDate
import io.github.barista9409.money.data.Yen

/**
 * 分析：家計（収入・生活費・貯蓄と内訳）、事業（収入と経費）、家計の推移、アドバイス（家計の健康と黄金比）。
 * 家計と事業は混ぜない。貯蓄（積立）は家計費の1つとして扱う。
 */
@Composable
fun AnalysisScreen(d: MoneyData, startMonth: String?, startCat: String?) {
    var view by remember { mutableIntStateOf(if (startCat == Business.BIG) 1 else 0) }
    // 家計と事業で同じ月を見比べられるよう、選んだ月は共通にする
    var month by remember(d, startMonth) { mutableStateOf(startMonth ?: d.months.getOrNull(d.months.size - 2) ?: d.months.lastOrNull() ?: "") }
    Column(Modifier.fillMaxWidth()) {
        PillTabs(view, listOf("家計", "事業", "推移", "アドバイス"), { view = it })
        when (view) {
            0 -> HouseTab(d, month, { month = it }, startMonth, startCat)
            1 -> BusinessTab(d, month) { month = it }
            2 -> Trend(d)
            else -> Advice(d)
        }
    }
}

/** 変動費・固定費・貯蓄・その他の色 */
private fun kindTone(kind: String): Color = when (kind) { "固定費" -> seriesColor(1); "変動費" -> seriesColor(3); SAVING -> Color(0xFF2FC79A); else -> seriesColor(11) }

/** 項目の月別の推移（1年・2年・全期間） */
@Composable
internal fun TrendBars(d: MoneyData, big: String) {
    var span by remember(big) { mutableIntStateOf(24) }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${big}の月別の推移", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Chips(span, listOf(12 to "1年", 24 to "2年", 0 to "全期間")) { span = it }
    }
    val t = d.categoryTrend(big).let { if (span == 0) it else it.takeLast(span) }
    Bars(t.map { it.first }, t.map { it.second }, aName = big, aColor = catStyle(big).color)
}

/** 家計費の内訳（変動費・固定費・貯蓄・その他）。貯蓄は積立の明細 */
@Composable
internal fun HouseBreakdown(d: MoneyData, month: String, startMonth: String?, startCat: String?) {
    var open by remember(d, startCat, month) { mutableStateOf(startCat.takeIf { startMonth == null || month == startMonth }) }
    // 変動費・固定費・その他（予算の区分）で分けて見る。kind が空なら全部
    val kinds = remember(d, month) { Insights.expenseByKind(d, month) }
    var pick by rememberSaveable(startMonth, startCat) { mutableStateOf("") }
    val kind = pick.takeIf { p -> kinds.any { it.first == p } }.orEmpty()
    val bal = remember(d, month) { Balance.of(d, month) }
    val budgets = remember(d, month) { if (d.group == null) d.budgetRows(month).filter { it.budget > 0 }.associateBy { it.big } else emptyMap() }
    val groups = kinds.filter { kind.isEmpty() || it.first == kind }
    val cats = groups.flatMap { it.second }.sortedByDescending { it.second }
    val saving = if (kind.isEmpty()) bal.saving else 0L
    val total = cats.sumOf { it.second } + saving
    // 「まとめ」では区分ごとにまとめ、押すと中の項目を開く（最初は閉じておく。ホームから項目を選んで来たときは、その区分を開く）
    val grouped = kind.isEmpty() && kinds.size > 1
    var openKinds by remember(d, startMonth, startCat) {
        mutableStateOf(setOfNotNull(kinds.firstOrNull { (_, l) -> l.any { it.first == startCat } }?.first))
    }
    Section((kind.ifEmpty { "家計費" }) + " ${Yen.yen(total)}", subtitle = "円グラフや項目を押すと詳しく") {
        Column {
            if (kinds.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Chips(kind, listOf("" to "まとめ") + kinds.map { it.first to it.first }) { pick = it; open = null }
            }
            if (grouped) Donut(kinds.map { (g, l) -> g to l.sumOf { it.second } } + listOf(SAVING to saving).filter { it.second > 0 }, showAmount = true, colorOf = { _, g -> kindTone(g) })
            else Donut(cats, colorOf = { _, k -> catStyle(k).color })
            Spacer(Modifier.height(8.dp))
            groups.forEach { (g, list) ->
                val isOpen = !grouped || g in openKinds
                if (grouped) ShareRow(g, list.sumOf { it.second }, total, kindTone(g), leading = {
                    Icon(if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (isOpen) "閉じる" else "開く", tint = kindTone(g))
                }, onClick = { openKinds = if (isOpen) openKinds - g else openKinds + g }, sub = list.take(3).joinToString("・") { it.first } + if (list.size > 3) " など${list.size}項目" else "")
                if (isOpen) list.forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { open = if (open == k) null else k },
                        sub = budgets[k]?.let { b -> "予算 ${Yen.yen(b.budget)}・" + "残り " + (if (b.left < 0) "−" else "") + Yen.yen(kotlin.math.abs(b.left)) })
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
            if (saving > 0) {
                val isOpen = SAVING in openKinds
                ShareRow(SAVING, saving, total, kindTone(SAVING), leading = {
                    Icon(if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (isOpen) "閉じる" else "開く", tint = kindTone(SAVING))
                }, onClick = { openKinds = if (isOpen) openKinds - SAVING else openKinds + SAVING }, sub = "証券口座の積立・iDeCo の掛金")
                if (isOpen) SavingDetail(d, bal)
            }
        }
    }
}

@Composable
private fun Trend(all: MoneyData) {
    val d = all.house
    var span by remember { mutableIntStateOf(12) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Section("月別の収入と生活費", action = { Chips(span, listOf(12 to "1年", 36 to "3年", 0 to "全期間")) { span = it } }) {
            val flows = all.living.monthlyFlow.let { if (span == 0) it else it.takeLast(span) }
            Column {
                Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "収入", "生活費", aColor = money.income, bColor = money.expense)
                val avgI = if (flows.isNotEmpty()) flows.sumOf { it.income } / flows.size else 0
                val avgE = if (flows.isNotEmpty()) flows.sumOf { it.expense } / flows.size else 0
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Kpi("月平均の収入", Yen.short(avgI), modifier = Modifier.weight(1f), accent = money.income)
                    Kpi("月平均の生活費", Yen.short(avgE), modifier = Modifier.weight(1f), accent = money.expense)
                }
            }
        }
        ExpenseMixSection(d, span)
        SavingsRate(d, span)
        Section("年別の家計", subtitle = "押すと月別。残り＝収入−生活費−貯蓄−ふるさと納税") {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    listOf("年" to 0.75f, "収入" to 1f, "生活費" to 1f, "貯蓄" to 1f, "残り" to 1f).forEach { (s, w) ->
                        Text(s, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                var openYears by remember(d) { mutableStateOf(setOf<String>()) }
                all.living.yearlyFlow().forEach { (y, inc, exp) ->
                    val isOpen = y in openYears
                    val ms = all.balances.values.filter { it.month.startsWith(y) }.sortedByDescending { it.month }
                    val sav = ms.sumOf { it.saving }
                    val left = inc - exp - sav - ms.sumOf { it.furusato }
                    val small = MaterialTheme.typography.bodySmall
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { openYears = if (isOpen) openYears - y else openYears + y }
                            .padding(vertical = 6.dp),
                    ) {
                        Text((if (isOpen) "▾" else "▸") + y, Modifier.weight(0.75f), style = small)
                        listOf(inc, exp, sav).forEach { Text(Yen.short(it), Modifier.weight(1f), style = small) }
                        Text(Yen.short(left), Modifier.weight(1f), style = small, color = if (left >= 0) Good else Bad)
                    }
                    if (isOpen) {
                        // その年の月別（新しい月から）
                        ms.forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text("　" + m.month.takeLast(2).trimStart('0') + "月", Modifier.weight(0.75f), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                listOf(m.income, m.living, m.saving).forEach { Text(Yen.short(it), Modifier.weight(1f), style = small) }
                                Text(Yen.short(m.left), Modifier.weight(1f), style = small, color = if (m.left >= 0) Good else Bad)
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
    Section("固定費と変動費の推移", subtitle = "予算の区分（固定費・変動費）で分けた生活費。その他は現金・カード、特別な支出など。ふるさと納税は入れていません") {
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
    Section("貯蓄率の推移", subtitle = "（収入−生活費−ふるさと納税）÷ 収入。点線は期間全体の貯蓄率") {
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
