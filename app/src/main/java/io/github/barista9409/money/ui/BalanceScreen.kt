package io.github.barista9409.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Balance
import io.github.barista9409.money.data.Business
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen
import java.time.LocalDate
import kotlin.math.abs

private const val SAVING = "貯蓄（積立）"

/** その月の支出と貯蓄：黒字・赤字 → 合わせた額と割合 → 収入からの引き算 → 貯蓄の中身 → 月ごとの表 */
@Composable
fun SavingBalance(d: MoneyData) {
    var month by remember(d) { mutableStateOf(d.months.getOrNull(d.months.size - 2) ?: d.months.lastOrNull() ?: "") }
    val b = remember(d, month) { Balance.of(d, month) }
    val houseC = seriesColor(1)
    val bizC = catStyle(Business.BIG).color
    val saveC = Good
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, d.months) { month = it }
        HeroCard(if (b.left >= 0) "黒字（収入の残り）" else "赤字（収入を超えた額）", Yen.yen(abs(b.left))) {
            HeroNote("収入 ${Yen.yen(b.income)} − 使った額と貯蓄 ${Yen.yen(b.out)}")
            if (b.income > 0) HeroNote("収入の${Insights.pct(b.out.toDouble() / b.income)}を支出と貯蓄に回しました")
            if (b.left < 0 && b.income >= b.expense) HeroNote("支出だけなら収入の範囲内です（残り ${Yen.yen(b.income - b.expense)}）")
        }
        val items = listOf("家計費" to b.house, Business.BIG to b.business, SAVING to b.saving).filter { it.second > 0 }
        val color = { k: String -> when (k) { SAVING -> saveC; Business.BIG -> bizC; else -> houseC } }
        Section("支出と貯蓄の合計 ${Yen.yen(b.out)}") {
            Column {
                Donut(items, showAmount = true, colorOf = { _, k -> color(k) })
                Spacer(Modifier.height(8.dp))
                items.forEach { (k, v) -> ShareRow(k, v, b.out, color(k)) }
            }
        }
        Section("収入からの残り", subtitle = "右は収入に対する割合") {
            Column {
                Line("収入", b.income, b.income, money.income)
                Line("− 家計費", b.house, b.income)
                if (b.business > 0) Line("− 事業費", b.business, b.income)
                Line("− 貯蓄（積立）", b.saving, b.income)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Line(if (b.left >= 0) "黒字" else "赤字", b.left, b.income, if (b.left >= 0) Good else Bad)
            }
        }
        Section("貯蓄の中身", subtitle = "証券口座の積立と iDeCo の掛金") {
            Column {
                if (b.saving == 0L) Note("この月の積立はありません")
                b.savings.forEach { TxLine(it, compact = true) }
                if (b.extra > 0) Line("積立のほかの買付", b.extra, 0)
                val outside = d.plans.filter { it.pay == "給与天引き" || it.pay == "掛金" }.sumOf { it.monthly }
                Note((if (outside > 0) "ほかに、給与から先に引かれる積立（持株会・会社の確定拠出年金）が今の設定で月${Yen.yen(outside)}あります。手取りに入らないため、この計算には入れていません。" else "") +
                    "毎月1日の積立は、引き落としが前の月末でも、その月の分に数えます", Modifier.padding(top = 8.dp))
            }
        }
        Section("月ごとの支出と貯蓄", subtitle = "直近1年。残りがマイナスなら赤字") {
            val list = remember(d) { d.months.takeLast(12).reversed().map { Balance.of(d, it) } }
            Column {
                val cols = listOf("月" to 0.7f, "収入" to 1f, "支出" to 1f, "貯蓄" to 1f, "残り" to 1f)
                Row(Modifier.fillMaxWidth()) {
                    cols.forEach { (t, w) -> Text(t, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                list.forEach { m ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        val st = MaterialTheme.typography.bodySmall
                        Text(m.month.takeLast(2).trimStart('0') + "月", Modifier.weight(0.7f), style = st)
                        listOf(m.income, m.expense, m.saving).forEach { Text(Yen.short(it), Modifier.weight(1f), style = st) }
                        Text(Yen.short(m.left), Modifier.weight(1f), style = st, color = if (m.left >= 0) Good else Bad)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 名前・金額・収入に対する割合の1行 */
@Composable
private fun Line(label: String, v: Long, income: Long, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(Yen.yen(v), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
        if (income > 0) Text(Insights.pct(v.toDouble() / income), Modifier.padding(start = 10.dp).weight(0.28f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** アドバイス：直近1年の平均を、家計の黄金比（子育て世帯の目安）と比べる */
@Composable
fun Advice(d: MoneyData) {
    val g = remember(d) { Balance.golden(d, LocalDate.now()) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (g == null) { Section("家計の黄金比との比較") { Note("収入のデータがありません") }; return@Column }
        Section("ひとこと", subtitle = "直近${g.months}か月（終わった月）の平均と、家計の黄金比の比較") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                g.advice.forEach { Text("・$it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Section("家計の黄金比との比較", subtitle = "棒の縦線が目安。100%＝月${Yen.yen(g.base)}（収入から事業費を引いた額）") {
            Column {
                g.rows.forEach { r ->
                    val ideal = r.ideal
                    val save = r.name == Balance.SAVE
                    // 貯蓄は多いほど良く、ほかは少ないほど良い
                    val good = r.diff?.let { if (save) it >= 0 else it <= 0 }
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(r.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(Insights.pct(r.share) + (r.percent?.let { " ／ 目安 $it%" } ?: ""), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                color = when (good) { false -> if (save) money.warn else Bad; else -> MaterialTheme.colorScheme.onSurface })
                        }
                        Spacer(Modifier.height(5.dp))
                        if (ideal != null) BudgetBar(r.actual.coerceAtLeast(0), ideal, if (save) Good else seriesColor(0), over = if (save) Good else Bad)
                        Note("月${Yen.yen(r.actual)}" + (r.diff?.let { "（目安 ${Yen.yen(ideal ?: 0)}より ${Yen.yen(abs(it))}${if (it >= 0) "多い" else "少ない"}）" } ?: "（目安なし）"),
                            Modifier.padding(top = 3.dp))
                    }
                }
                Note("目安の出どころ：${Balance.IDEAL_SOURCE}。公の基準ではなく、世帯や地域で変わります。「その他・こづかい」には自動車・交通費・医療・税金・特別な支出などを入れています。貯蓄は積立と手元に残ったお金の合計です",
                    Modifier.padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
