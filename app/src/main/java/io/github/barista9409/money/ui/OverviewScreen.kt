package io.github.barista9409.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.HistoryPoint
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

@Composable
fun OverviewScreen(d: MoneyData) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        val last = d.latest
        val prev = d.previousMonthEnd()
        val yearAgo = d.yearAgoMonthEnd()
        if (last != null) {
            Text(
                "純資産 ${Yen.yen(d.netWorth)}（${last.date} 時点）",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("総資産", Yen.short(last.total), modifier = Modifier.weight(1f))
                Kpi("負債", Yen.short(d.totalDebt), modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val c1 = prev?.let { last.total - it.total }
                val c2 = yearAgo?.let { last.total - it.total }
                Kpi("前月末から", c1?.let { Yen.signed(it) + "円" } ?: "—", prev?.label, modifier = Modifier.weight(1f),
                    subColor = null)
                Kpi("1年前の月末から", c2?.let { Yen.signed(it) + "円" } ?: "—", yearAgo?.label, modifier = Modifier.weight(1f))
            }
        }
        HistorySection("資産推移（種類別・月末）", d, d.history)
        Section("資産構成（最新）") {
            Donut(d.holdings.groupBy { it.kind }.map { (k, v) -> k to v.sumOf { it.value } }.filter { it.second > 0 })
        }
        var span by remember { mutableIntStateOf(12) }
        Section("月別の収入と支出", action = { Chips(span, listOf(12 to "12か月", 36 to "3年", 0 to "全期間")) { span = it } }) {
            val flows = d.monthlyFlow.let { if (span == 0) it else it.takeLast(span) }
            Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "収入", "支出")
        }
        Text(
            "マネーフォワード ME から ${d.snapshot} に取得したデータ。振替と計算対象外の明細は収支に入れていません。",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** 資産推移の積み上げグラフ（期間を選べる） */
@Composable
fun HistorySection(title: String, d: MoneyData, points: List<HistoryPoint>) {
    var years by remember(points) { mutableIntStateOf(0) }
    Section(title, action = { Chips(years, listOf(1 to "1年", 3 to "3年", 0 to "全期間")) { years = it } }) {
        val all = d.chartPoints(points)
        val shown = if (years == 0 || all.isEmpty()) all else {
            val lastYm = all.last().date.take(7)
            val cut = (lastYm.take(4).toInt() - years).toString() + lastYm.drop(4)
            all.filter { it.date.take(7) >= cut }
        }
        val kinds = KINDS.filter { k -> shown.any { (it.parts[k] ?: 0) > 0 } }
        StackedArea(
            labels = shown.map { it.label },
            series = kinds.map { k -> shown.map { it.parts[k] ?: 0L } },
            names = kinds,
            colors = kinds.map { seriesColor(KINDS.indexOf(it)) },
            axisLabel = { shown[it].date.take(4) },
        )
    }
}
