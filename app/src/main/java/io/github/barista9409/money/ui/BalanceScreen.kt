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

/** 家計費のうちの貯蓄の呼び名 */
internal const val SAVING = "貯蓄"

/** 家計：黒字・赤字 → 収入からの引き算 → 家計費の内訳（貯蓄も含む） */
@Composable
internal fun HouseTab(d: MoneyData, month: String, onMonth: (String) -> Unit, startMonth: String?, startCat: String?) {
    val b = remember(d, month) { Balance.of(d, month) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, d.months, onMonth)
        HeroCard(if (b.left >= 0) "家計の黒字" else "家計の赤字", Yen.yen(abs(b.left))) {
            if (b.income > 0) HeroNote("収入の${Insights.pct(b.out.toDouble() / b.income)}を使いました（貯蓄を含む）")
            if (b.left < 0 && b.saving > 0) (b.left + b.saving).let { HeroNote(if (it >= 0) "貯蓄を除けば ${Yen.yen(it)} の黒字です" else "貯蓄を除いても ${Yen.yen(-it)} の赤字です") }
        }
        Section("収入の使いみち", subtitle = "右は収入に対する割合。事業の分は入れていません") {
            Column {
                Line("収入", b.income, b.income, money.income)
                Line("− 生活費", b.living, b.income)
                Line("− 貯蓄", b.saving, b.income)
                if (b.furusato > 0) Line("− ふるさと納税", b.furusato, b.income)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Line(if (b.left >= 0) "黒字" else "赤字", b.left, b.income, if (b.left >= 0) Good else Bad)
            }
        }
        HouseBreakdown(d, month, startMonth, startCat)
        Furusato(d, month.take(4))
        Spacer(Modifier.height(24.dp))
    }
}

/** ふるさと納税の1年の合計。控除の上限は人ごとなので、払った口座・カードごとに分けて出す。押すと明細 */
@Composable
private fun Furusato(d: MoneyData, year: String) {
    val all = remember(d) { d.house.transactions.filter { it.big == Balance.FURUSATO && it.inTotals && !it.isIncome } }
    val list = all.filter { it.date.startsWith(year) }
    if (list.isEmpty()) return
    var open by remember(d, year) { mutableStateOf<String?>(null) }
    val total = list.sumOf { it.spend }
    val before = (year.toInt() - 1).toString()
    val last = all.filter { it.date.startsWith(before) }.sumOf { it.spend }
    Section("${year}年のふるさと納税 ${Yen.yen(total)}", subtitle = "払った口座・カードごと。押すと明細が出ます") {
        Column {
            list.groupBy { it.account }.map { (k, l) -> k to l }.sortedByDescending { (_, l) -> l.sumOf { it.spend } }.forEach { (k, l) ->
                ShareRow(k, l.sumOf { it.spend }, total, catStyle(Balance.FURUSATO).color, onClick = { open = if (open == k) null else k })
                if (open == k) Column(Modifier.padding(start = 20.dp, bottom = 8.dp)) { l.forEach { TxLine(it, compact = true) } }
            }
            Note((if (last > 0) "${before}年は${Yen.yen(last)}。" else "") + "翌年の税金が減る前払いとみて、家計費と予算には入れていません。家計の残りと貯蓄率からは引いています。控除の上限は寄付した人ごとに決まります",
                Modifier.padding(top = 8.dp))
        }
    }
}

/** 貯蓄の明細（積立と、そのほかの買付） */
@Composable
internal fun SavingDetail(d: MoneyData, b: Balance.Month) {
    Column(Modifier.padding(start = 20.dp, bottom = 8.dp)) {
        b.savings.forEach { TxLine(it, compact = true) }
        if (b.extra > 0) Line("積立のほかの買付", b.extra, 0)
        val outside = d.plans.filter { it.pay == "給与天引き" || it.pay == "掛金" }.sumOf { it.monthly }
        Note((if (outside > 0) "ほかに、給与から先に引かれる積立（持株会・会社の確定拠出年金）が今の設定で月${Yen.yen(outside)}あります。手取りに入らないため、入れていません。" else "") +
            "毎月1日の積立は、引き落としが前の月末でも、その月の分に数えます", Modifier.padding(top = 8.dp))
    }
}

/** 事業：その月と直近1年の収支 → 収入の明細 → 経費（科目ごと） → 推移 → 年別 */
@Composable
internal fun BusinessTab(all: MoneyData, month: String, onMonth: (String) -> Unit) {
    val d = all.business
    val f = d.monthFlow(month)
    var open by remember(all, month) { mutableStateOf<String?>(null) }
    var span by remember { mutableStateOf(12) }
    // 会計ソフトの控えがある期間（収入が最初に出る年から）だけを推移と年別に出す
    val since = remember(all) { d.monthlyFlow.firstOrNull { it.income > 0 }?.month?.take(4) ?: "" }
    val year = remember(all) { all.months.takeLast(12).map { d.monthFlow(it) } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MonthSwitcher(month, all.months, onMonth)
        if (d.transactions.isEmpty()) { Section("事業") { Note("事業の収入と経費はまだありません") }; return@Column }
        HeroCard(if (f.balance >= 0) "事業の黒字" else "事業の赤字", Yen.yen(abs(f.balance))) {
            HeroNote("収入 ${Yen.yen(f.income)} − 経費 ${Yen.yen(f.expense)}")
            val (yi, ye) = year.sumOf { it.income } to year.sumOf { it.expense }
            HeroNote("直近1年は ${if (yi >= ye) "黒字" else "赤字"} ${Yen.yen(abs(yi - ye))}")
        }
        Section("収入 ${Yen.yen(f.income)}") {
            Column {
                val list = d.monthTransactions(month).filter { it.isIncome && it.inTotals }
                if (list.isEmpty()) Note("この月の事業の収入はありません")
                list.forEach { TxLine(it, compact = true) }
            }
        }
        val items = remember(all, month) { d.midBreakdown(month, Business.BIG) }
        Section("経費 ${Yen.yen(f.expense)}", subtitle = "押すと明細が出ます") {
            Column {
                if (items.isEmpty()) Note("この月の経費はありません") else Donut(items)
                Spacer(Modifier.height(8.dp))
                items.forEachIndexed { i, (k, v) ->
                    ShareRow(k, v, items.sumOf { it.second }, seriesColor(i), onClick = { open = if (open == k) null else k })
                    if (open == k) Column(Modifier.padding(start = 20.dp, bottom = 8.dp)) {
                        d.monthTransactions(month).filter { it.big == Business.BIG && it.mid == k && it.inTotals && !it.isIncome }.forEach { TxLine(it, compact = true) }
                    }
                }
            }
        }
        Section("収入と経費の推移", action = { Chips(span, listOf(12 to "1年", 24 to "2年")) { span = it } }) {
            val ms = all.months.takeLast(span).filter { it >= since }.map { d.monthFlow(it) }
            Bars(ms.map { it.month }, ms.map { it.income }, ms.map { it.expense }, "収入", "経費", aColor = money.income, bColor = money.expense)
        }
        Section("年別の事業", subtitle = "今年は途中") {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    listOf("年", "収入", "経費", "残り").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                d.yearlyFlow().filter { it.first >= since }.forEach { (y, inc, exp) ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        listOf(y, Yen.short(inc), Yen.short(exp)).forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) }
                        Text(Yen.short(inc - exp), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (inc >= exp) Good else Bad)
                    }
                }
                Note("家計の口座の入出金と、会計ソフトの記帳が一致した分だけです。現金払いなどは入らないので、確定申告の数字とは違います", Modifier.padding(top = 8.dp))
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
        Text(if (v < 0) "−" + Yen.yen(-v) else Yen.yen(v), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
        if (income > 0) Text(Insights.pct(v.toDouble() / income), Modifier.padding(start = 10.dp).weight(0.28f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** アドバイス：家計の健康（生活防衛資金・貯蓄率）と、直近1年の平均を家計の黄金比（子育て世帯の目安）と比べる */
@Composable
fun Advice(d: MoneyData) {
    val g = remember(d) { Balance.golden(d, LocalDate.now()) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Health(d)
        if (g == null) { Section("家計の黄金比との比較") { Note("収入のデータがありません") }; return@Column }
        Section("ひとこと", subtitle = "直近${g.months}か月（終わった月）の平均と、家計の黄金比の比較") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                g.advice.forEach { Text("・$it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Section("家計の黄金比との比較", subtitle = "棒の縦線が目安。100%＝月${Yen.yen(g.income)}（家計の収入の平均）") {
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
                Note("目安の出どころ：${Balance.IDEAL_SOURCE}。公の基準ではなく、世帯や地域で変わります。「その他・こづかい」には自動車・交通費・医療・税金・特別な支出などを入れています。ふるさと納税は税の前払いとして分けています。貯蓄は積立と手元に残ったお金の合計です。事業の収入と経費は入れていません",
                    Modifier.padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 家計の健康：生活防衛資金と貯蓄率 */
@Composable
private fun Health(all: MoneyData) {
    val d = all.house
    val today = remember { LocalDate.now() }
    val em = remember(d) { Insights.emergency(d.living, today) }
    val year = remember(d) { Insights.completeFlows(d, today, 12) }
    val rate = remember(year) { Insights.savingsRate(year) }
    if (em != null || rate != null) Section("家計の健康", subtitle = "直近1年（終わった月）の平均から") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (em != null) {
                val ok = em.months >= 6
                Kpi("生活防衛資金", "%.1fか月分".format(em.months),
                    sub = "月の生活費 ${Yen.short(em.monthlyLiving)}\n" +
                        when { em.months < 3 -> "目安の6か月より少なめ"; em.months < 6 -> "目安は6か月分"; em.months > 24 -> "多め・運用の余地あり"; else -> "目安の6か月以上" },
                    subColor = if (ok) Good else money.warn, modifier = Modifier.weight(1f), accent = if (ok) Good else money.warn)
            }
            if (rate != null) {
                Kpi("貯蓄率", Insights.pct(rate), sub = "収入のうち残せた割合\n" + if (rate >= 0.2) "目安（20%）以上" else "目安は20%",
                    subColor = if (rate >= 0.2) Good else money.warn, modifier = Modifier.weight(1f), accent = if (rate >= 0.2) Good else money.warn)
            }
        }
    }
}
