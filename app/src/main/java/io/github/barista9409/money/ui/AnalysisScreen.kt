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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/** 分析：支出の内訳（項目を押すと中項目と明細）、収支の推移、予算 */
@Composable
fun AnalysisScreen(d: MoneyData, startMonth: String?, startCat: String?) {
    var view by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            listOf("支出の内訳", "収支の推移", "予算").forEachIndexed { i, s ->
                SegmentedButton(selected = view == i, onClick = { view = i }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(s) }
            }
        }
        when (view) {
            0 -> Breakdown(d, startMonth, startCat)
            1 -> Trend(d)
            else -> Budget(d)
        }
    }
}

@Composable
private fun Breakdown(d: MoneyData, startMonth: String?, startCat: String?) {
    val defaultMonth = d.months.getOrNull(d.months.size - 2) ?: d.months.lastOrNull() ?: ""
    var month by remember(d, startMonth) { mutableStateOf(startMonth ?: defaultMonth) }
    var open by remember(d, startCat) { mutableStateOf(startCat) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, d.months) { month = it; open = null }
        val cats = d.expenseByCategory(month)
        val total = cats.sumOf { it.second }
        Section("支出 ${Yen.yen(total)}") {
            Column {
                Donut(cats)
                Spacer(Modifier.height(8.dp))
                Text("項目を押すと、中項目と明細を表示します", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                cats.forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { open = if (open == k) null else k })
                    if (open == k) {
                        Column(Modifier.padding(start = 46.dp, bottom = 8.dp)) {
                            d.midBreakdown(month, k).forEach { (mid, mv) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text(mid, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(Yen.yen(mv), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            d.monthTransactions(month).filter { it.big == k && it.inTotals && !it.isIncome }.forEach { TxLine(it, compact = true) }
                            Text("${k}の月別の推移", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                            val t = d.categoryTrend(k).takeLast(24)
                            Bars(t.map { it.first }, t.map { it.second }, aName = k, aColor = catStyle(k).color)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Trend(d: MoneyData) {
    var span by remember { mutableIntStateOf(12) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Section("月別の収入と支出", action = { Chips(span, listOf(12 to "1年", 36 to "3年", 0 to "全期間")) { span = it } }) {
            val flows = d.monthlyFlow.let { if (span == 0) it else it.takeLast(span) }
            Column {
                Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "収入", "支出", aColor = Good, bColor = seriesColor(4))
                val avgI = if (flows.isNotEmpty()) flows.sumOf { it.income } / flows.size else 0
                val avgE = if (flows.isNotEmpty()) flows.sumOf { it.expense } / flows.size else 0
                Text("月平均　収入 ${Yen.yen(avgI)}　支出 ${Yen.yen(avgE)}", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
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

@Composable
private fun Budget(d: MoneyData) {
    val months = d.months.takeLast(13)
    var month by remember(d) { mutableStateOf(months.lastOrNull() ?: "") }
    val rows = d.budgetRows(month)
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, months) { month = it }
        if (rows.isEmpty()) { Text("予算のデータ（budgets.csv）がありません", Modifier.padding(16.dp)); return@Column }
        val tb = rows.sumOf { it.budget }; val ta = rows.sumOf { it.actual }
        HeroCard("予算の残り", if (tb >= ta) Yen.yen(tb - ta) else "−" + Yen.yen(ta - tb)) {
            Text("使った額 ${Yen.yen(ta)} ／ 予算 ${Yen.yen(tb)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            LinearProgressIndicator(
                progress = { if (tb > 0) (ta.toFloat() / tb).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = if (ta > tb) Bad else seriesColor(0), trackColor = MaterialTheme.colorScheme.surface,
            )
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
                                LinearProgressIndicator(
                                    progress = { pct.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    color = if (pct > 1f) Bad else catStyle(r.big).color, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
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
