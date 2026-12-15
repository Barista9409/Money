package io.github.barista9409.money.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/**
 * ホーム：マネーフォワードのホームと同じ順に、資産総額 → 今月の収支 → 予算 → 支出の多い項目 → 最近の入出金 → 口座。
 * 各カードの「もっと見る」で、それぞれのタブに移る。
 */
@Composable
fun HomeScreen(d: MoneyData, onGo: (String) -> Unit, onOpenCategory: (String, String) -> Unit) {
    val month = d.months.lastOrNull() ?: ""
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        // 資産総額
        val last = d.latest
        HeroCard("資産総額", last?.let { Yen.yen(it.total) } ?: "—") {
            Spacer(Modifier.height(6.dp))
            val day = d.previousDay(); val mon = d.previousMonthEnd()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (last != null && day != null) Change("前日比", last.total - day.total)
                if (last != null && mon != null) Change("前月末比", last.total - mon.total)
            }
            Spacer(Modifier.height(6.dp))
            Text("負債 ${Yen.yen(d.totalDebt)}　純資産 ${Yen.yen(d.netWorth)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            last?.let { Text("${it.date} 時点", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            TextButton(onClick = { onGo("assets") }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("資産の内訳を見る") }
        }

        // 今月の収支
        val f = d.monthFlow(month)
        Section("今月の収支（${monthLabel(month)}）", action = { TextButton(onClick = { onGo("tx") }) { Text("入出金") } }) {
            Column {
                FlowSummary(f.income, f.expense)
                val (budget, used) = d.budgetTotal(month)
                if (budget > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row {
                        Text("予算", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("${Yen.fmt(used)} / ${Yen.fmt(budget)}円", style = MaterialTheme.typography.labelLarge)
                    }
                    LinearProgressIndicator(
                        progress = { (used.toFloat() / budget).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (used > budget) Bad else seriesColor(0), trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text(if (used <= budget) "残り ${Yen.yen(budget - used)}" else "${Yen.yen(used - budget)} 超過",
                        style = MaterialTheme.typography.labelSmall, color = if (used <= budget) MaterialTheme.colorScheme.onSurfaceVariant else Bad)
                }
            }
        }

        // 支出の多い項目
        val cats = d.expenseByCategory(month)
        if (cats.isNotEmpty()) Section("今月の支出が多い項目", action = { TextButton(onClick = { onGo("analysis") }) { Text("分析") } }) {
            Column {
                val total = cats.sumOf { it.second }
                cats.take(5).forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { onOpenCategory(month, k) })
                }
            }
        }

        // 最近の入出金
        Section("最近の入出金", action = { TextButton(onClick = { onGo("tx") }) { Text("すべて") } }) {
            Column {
                d.transactions.take(6).forEach { TxLine(it, compact = true) }
            }
        }

        // 資産の内訳（種類別）
        Section("資産の内訳", action = { TextButton(onClick = { onGo("assets") }) { Text("資産") } }) {
            Column {
                val kinds = d.holdingsByKind
                val total = kinds.sumOf { it.second }
                kinds.forEach { (k, v) -> ShareRow(k, v, total, seriesColor(KINDS.indexOf(k).coerceAtLeast(0))) }
            }
        }

        // 口座（種別ごとの合計）
        Section("口座", action = { TextButton(onClick = { onGo("assets") }) { Text("一覧") } }) {
            Column {
                d.accountGroups.forEach { (type, list) ->
                    val sum = list.sumOf { it.balance ?: 0L }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$type（${list.size}）", Modifier.weight(1f))
                        Text(if (type == "カード") "—" else Yen.yen(sum))
                    }
                    HorizontalDivider()
                }
            }
        }
        Text(
            "マネーフォワード ME から ${d.snapshot} に取得したデータ",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun Change(label: String, v: Long) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(Yen.signed(v) + "円", style = MaterialTheme.typography.titleSmall, color = if (v >= 0) Good else Bad)
    }
}
