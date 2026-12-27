package io.github.barista9409.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.barista9409.money.data.BudgetRow
import io.github.barista9409.money.data.Business
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen
import java.time.LocalDate

/** 同期の状態（ホームの上に出す） */
data class SyncStatus(val lastMfSync: Long, val lastMfResult: String, val lastDataSync: Long, val syncing: Boolean)

/**
 * ホーム：同期の状態 → 今月の予算 → 項目ごとの予算（明細つき） → 今月の収支 → ひとことの変化 → 家計の健康 → 最近の入出金。
 * 資産総額・資産の内訳・口座は、それぞれのタブにあるので出さない。
 */
@Composable
fun HomeScreen(
    d: MoneyData,
    status: SyncStatus,
    onGo: (String) -> Unit,
    onOpenCategory: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val month = d.months.lastOrNull() ?: ""
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp)) {
        SyncBanner(status, onOpenSettings)

        // 今月の予算（合計。項目ごとの対比は下）
        val budget = remember(d) { Insights.budgetView(d, today) }
        if (budget != null) HeroCard(if (budget.left >= 0) "今月の予算の残り" else "今月の予算を超えた額", Yen.yen(kotlin.math.abs(budget.left))) {
            Spacer(Modifier.height(8.dp))
            BudgetBar(budget.used, budget.budget, Color.White, over = Color(0xFFFF9C9C), track = Color.White.copy(alpha = 0.18f))
            Spacer(Modifier.height(6.dp))
            HeroNote("使った額 ${Yen.yen(budget.used)} ／ 予算 ${Yen.yen(budget.budget)}")
            if (budget.unplanned.isNotEmpty()) HeroNote("ほかに、予算を決めていない項目 ${Yen.yen(budget.unplanned.sumOf { it.actual })}")
        }

        // 項目ごとの予算の対比（押すと、その項目の今月の明細）
        if (budget != null) Section("項目ごとの予算", subtitle = "押すと何に使ったかが出ます。棒の縦線が予算") {
            Column {
                BudgetGroup("予算を超えた項目", budget.over, d, today, onOpenCategory)
                BudgetGroup("予算内の項目", budget.within, d, today, onOpenCategory)
                BudgetGroup("予算を決めていない項目", budget.unplanned, d, today, onOpenCategory)
            }
        }

        // 今月の収支
        val f = d.monthFlow(month)
        Section("今月の収支", subtitle = monthLabel(month), action = { TextButton(onClick = { onGo("tx") }) { Text("入出金") } }) {
            Column {
                FlowSummary(f.income, f.expense)
                val biz = d.midBreakdown(month, Business.BIG).sumOf { it.second }
                if (biz > 0) Note("支出のうち 家計費 ${Yen.yen(f.expense - biz)}・事業費 ${Yen.yen(biz)}", Modifier.padding(top = 8.dp))
            }
        }

        // 予算と比べられないとき（予算がない・グループを選んでいる）は、支出の多い項目
        val cats = d.expenseByCategory(month)
        if (budget == null && cats.isNotEmpty()) Section("今月の支出が多い項目", action = { TextButton(onClick = { onGo("analysis") }) { Text("分析") } }) {
            Column {
                val total = cats.sumOf { it.second }
                cats.take(5).forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { onOpenCategory(month, k) })
                }
            }
        }

        // ひとことの変化
        val hl = remember(d) { Insights.highlights(d, today) }
        if (hl.isNotEmpty()) Section("最近の変化") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hl.forEach { h ->
                    val c = when (h.good) { true -> Good; false -> Bad; null -> MaterialTheme.colorScheme.secondary }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            Icon(when (h.good) { true -> Icons.AutoMirrored.Filled.TrendingUp; false -> Icons.AutoMirrored.Filled.TrendingDown; null -> Icons.Default.Insights },
                                null, tint = c, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(h.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // 家計の健康（生活防衛資金・貯蓄率）
        val em = remember(d) { Insights.emergency(d, today) }
        val year = remember(d) { Insights.completeFlows(d, today, 12) }
        val rate = remember(year) { Insights.savingsRate(year) }
        if (em != null || rate != null) Section("家計の健康", subtitle = "直近1年（終わった月）の平均から") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (em != null) {
                    val ok = em.months >= 6
                    Kpi("生活防衛資金", "%.1fか月分".format(em.months),
                        sub = "月の支出 ${Yen.short(em.monthlyLiving)}\n" +
                            when { em.months < 3 -> "目安の6か月より少なめ"; em.months < 6 -> "目安は6か月分"; em.months > 24 -> "多め・運用の余地あり"; else -> "目安の6か月以上" },
                        subColor = if (ok) Good else money.warn, modifier = Modifier.weight(1f), accent = if (ok) Good else money.warn)
                }
                if (rate != null) {
                    Kpi("貯蓄率", Insights.pct(rate), sub = "収入のうち残せた割合\n" + if (rate >= 0.2) "目安（20%）以上" else "目安は20%",
                        subColor = if (rate >= 0.2) Good else money.warn, modifier = Modifier.weight(1f), accent = if (rate >= 0.2) Good else money.warn)
                }
            }
        }

        // 最近の入出金
        Section("最近の入出金", action = { TextButton(onClick = { onGo("tx") }) { Text("すべて") } }) {
            Column { d.transactions.take(6).forEach { TxLine(it, compact = true) } }
        }

        Note("マネーフォワード ME のデータ（${d.snapshot} 取得分まで）", Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}

/** 項目ごとの予算の対比のまとまり。項目を押すと、今月の明細（額の大きい順）を開け閉めする */
@Composable
private fun BudgetGroup(title: String, rows: List<BudgetRow>, d: MoneyData, today: LocalDate, onMore: (String, String) -> Unit) {
    if (rows.isEmpty()) return
    var open by remember(d) { mutableStateOf<String?>(null) }
    val month = "%04d-%02d".format(today.year, today.monthValue)
    Text(title, Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    rows.forEach { r ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { open = if (open == r.big) null else r.big }.padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CatIcon(r.big)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.big, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(if (r.budget <= 0) Yen.yen(r.actual) else if (r.left < 0) "${Yen.yen(-r.left)} 超過" else "残り ${Yen.yen(r.left)}",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        color = if (r.budget > 0 && r.left < 0) Bad else MaterialTheme.colorScheme.onSurface)
                }
                if (r.budget > 0) {
                    Spacer(Modifier.height(5.dp))
                    BudgetBar(r.actual, r.budget, catStyle(r.big).color)
                    Spacer(Modifier.height(3.dp))
                    Note("使った額 ${Yen.yen(r.actual)} ／ 予算 ${Yen.yen(r.budget)}")
                }
            }
            Icon(if (open == r.big) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
                Modifier.padding(start = 6.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open == r.big) Column(Modifier.padding(start = 50.dp, bottom = 8.dp)) {
            val list = d.monthTransactions(month).filter { it.big == r.big && it.inTotals && !it.isIncome }.sortedBy { it.amount }
            if (list.isEmpty()) Note("今月の支出はありません")
            list.take(8).forEach { TxLine(it, compact = true) }
            if (list.isNotEmpty()) TextButton(onClick = { onMore(month, r.big) }) { Text(if (list.size > 8) "ほか${list.size - 8}件と推移を見る" else "推移を見る") }
        }
    }
}

/** 最後に同期した日時。失敗やログイン切れのときは赤く出し、押すと設定を開く */
@Composable
private fun SyncBanner(s: SyncStatus, onOpen: () -> Unit) {
    val failed = s.lastMfResult.startsWith("失敗")
    val c = if (failed) Bad else Good
    val text = when {
        s.syncing -> "同期しています…"
        failed -> if (s.lastMfResult.contains("ログイン")) "マネーフォワードのログインが切れています" else "同期に失敗しました"
        s.lastMfSync > 0 -> "最終同期 " + ago(s.lastMfSync) + "（マネーフォワード）"
        s.lastDataSync > 0 -> "データの受け取り " + ago(s.lastDataSync) + "（マネーフォワードとはまだ同期していません）"
        else -> "まだ同期していません"
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(50))
            .background(c.copy(alpha = if (failed) 0.14f else 0.08f)).clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(when { s.syncing -> Icons.Default.Sync; failed -> Icons.Default.CloudOff; else -> Icons.Default.CloudDone }, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = if (failed) Bad else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        if (failed) Text("直す", style = MaterialTheme.typography.labelLarge, color = Bad)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/** 「今日 7:02」「昨日 21:10」「12/15 8:00」 */
fun ago(ms: Long): String {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    val days = java.time.temporal.ChronoUnit.DAYS.between(t.toLocalDate(), LocalDate.now())
    val hm = "%d:%02d".format(t.hour, t.minute)
    return when (days) { 0L -> "今日 $hm"; 1L -> "昨日 $hm"; else -> "${t.monthValue}/${t.dayOfMonth} $hm" }
}
