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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Balance
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen
import java.time.LocalDate
import kotlin.math.abs

/** 同期の状態（ホームの上に出す） */
data class SyncStatus(val lastMfSync: Long, val lastMfResult: String, val lastDataSync: Long, val syncing: Boolean)

/**
 * ホーム：今月の予算と実績 → 項目ごとの表（明細つき） → 今月の収支（家計・事業） → 最近の変化 → 同期の状態（困りごとがあれば先頭に出す）。
 * 明細・家計の健康・資産は、それぞれのタブにあるので出さない。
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
        // 同期がうまくいっているときは、いちばん下に小さく出す
        val trouble = status.syncing || status.lastMfResult.startsWith("失敗") || status.lastMfSync <= 0
        if (trouble) SyncBanner(status, onOpenSettings)

        // 今月あと使える額。固定費は月の途中で動かせないので入れない（項目ごとは下の表）
        val budget = remember(d) { Insights.budgetView(d, today) }
        if (budget != null && budget.budget > 0) HeroCard("今月の変動費の残り", (if (budget.left < 0) "−" else "") + Yen.yen(abs(budget.left))) {
            Spacer(Modifier.height(10.dp))
            val max = maxOf(budget.budget, budget.used, 1L).toFloat()
            HeroBar("予算", budget.budget, max, Color.White.copy(alpha = 0.55f))
            HeroBar("実績", budget.used, max, if (budget.left >= 0) Color.White else Color(0xFFFF9C9C))
            Spacer(Modifier.height(6.dp))
            HeroNote("予算の${Insights.pct(budget.used.toDouble() / budget.budget)}を使いました（固定費は入れていません）")
        }

        // 項目ごとの予算と実績（押すと、その項目の今月の明細）
        if (budget != null) Section("項目ごとの予算と実績", subtitle = "押すと何に使ったかが出ます") {
            Column {
                BudgetHeader()
                BudgetGroup("変動費：予算を超えた項目", budget.over, d, today, onOpenCategory)
                BudgetGroup("変動費：予算内の項目", budget.within, d, today, onOpenCategory)
                BudgetGroup("固定費 ${Yen.yen(budget.fixed.sumOf { it.actual })}（予算 ${Yen.yen(budget.fixed.sumOf { it.budget })}）", budget.fixed, d, today, onOpenCategory)
                BudgetGroup("予算を決めていない項目（変動費の残りに入れていません）", budget.unplanned, d, today, onOpenCategory)
            }
        }

        // 今月の収支。家計（貯蓄を含む）と事業を分ける
        val b = remember(d, month) { Balance.of(d, month) }
        val biz = d.business.monthFlow(month)
        Section("今月の収支", subtitle = monthLabel(month) + "（途中）", action = { TextButton(onClick = { onGo("analysis") }) { Text("分析") } }) {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    listOf("", "収入", "支出", "残り").forEach {
                        Text(it, Modifier.weight(if (it.isEmpty()) 0.6f else 1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                    }
                }
                FlowRow("家計", b.income, b.out) { onOpenCategory(month, "") }
                if (biz.income != 0L || biz.expense != 0L) FlowRow("事業", biz.income, biz.expense) { onOpenCategory(month, Business.BIG) }
                val parts = listOf("貯蓄（積立）" to b.saving, Balance.FURUSATO to b.furusato).filter { it.second > 0 }
                if (parts.isNotEmpty()) Note("家計の支出のうち、" + parts.joinToString("、") { "${it.first}${Yen.yen(it.second)}" }, Modifier.padding(top = 6.dp))
            }
        }

        // 予算と比べられないとき（予算がない・グループを選んでいる）は、支出の多い項目
        val cats = d.living.expenseByCategory(month)
        if (budget == null && cats.isNotEmpty()) Section("今月の支出が多い項目", action = { TextButton(onClick = { onGo("analysis") }) { Text("分析") } }) {
            Column {
                val total = cats.sumOf { it.second }
                cats.take(5).forEach { (k, v) ->
                    ShareRow(k, v, total, catStyle(k).color, leading = { CatIcon(k) }, onClick = { onOpenCategory(month, k) })
                }
            }
        }

        // ひとことの変化
        val hl = remember(d) { Insights.highlights(d.house, today) }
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

        if (!trouble) SyncBanner(status, onOpenSettings)
        Note("マネーフォワード ME のデータ（${d.snapshot} 取得分まで）", Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}

/** 見出しカードの中の、名前・棒・金額の1行（予算と実績を同じ物差しで並べる） */
@Composable
private fun HeroBar(label: String, v: Long, max: Float, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(38.dp), style = MaterialTheme.typography.labelLarge, color = Color.White)
        Meter(v / max, color, Modifier.weight(1f), height = 12, track = Color.White.copy(alpha = 0.12f))
        Text(Yen.yen(v), Modifier.width(96.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
    }
}

/** 家計・事業の収入・支出・残りの1行 */
@Composable
private fun FlowRow(label: String, income: Long, out: Long, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 9.dp)) {
        Text(label, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        listOf(income to money.income, out to MaterialTheme.colorScheme.onSurface, (income - out) to if (income >= out) Good else Bad).forEachIndexed { i, (v, c) ->
            Text(if (i == 2) Yen.signed(v) else Yen.fmt(v), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = c, textAlign = TextAlign.End, maxLines = 1)
        }
    }
}

/** 予算と実績の表の列の幅（項目・予算・実績・残り） */
private const val NAME_W = 1.35f

@Composable
private fun BudgetHeader() {
    Row(Modifier.fillMaxWidth().padding(start = 42.dp)) {
        listOf("項目" to NAME_W, "予算" to 1f, "実績" to 1f, "残り" to 1f).forEach { (t, w) ->
            Text(t, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = if (t == "項目") TextAlign.Start else TextAlign.End)
        }
    }
}

/** 項目ごとの予算と実績のまとまり。項目を押すと、今月の明細（額の大きい順）を開け閉めする */
@Composable
private fun BudgetGroup(title: String, rows: List<BudgetRow>, d: MoneyData, today: LocalDate, onMore: (String, String) -> Unit) {
    if (rows.isEmpty()) return
    var open by remember(d) { mutableStateOf<String?>(null) }
    val month = "%04d-%02d".format(today.year, today.monthValue)
    Text(title, Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    rows.forEach { r ->
        val over = r.budget > 0 && r.left < 0
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { open = if (open == r.big) null else r.big }.padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CatIcon(r.big, 32)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val st = MaterialTheme.typography.bodySmall
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.big, Modifier.weight(NAME_W), style = st, maxLines = 1)
                    Text(if (r.budget > 0) Yen.fmt(r.budget) else "—", Modifier.weight(1f), style = st, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                    Text(Yen.fmt(r.actual), Modifier.weight(1f), style = st, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                    Text(if (r.budget <= 0) "—" else if (over) "−" + Yen.fmt(-r.left) else Yen.fmt(r.left), Modifier.weight(1f), style = st, fontWeight = FontWeight.SemiBold,
                        color = if (over) Bad else if (r.budget > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                }
                if (r.budget > 0) {
                    Spacer(Modifier.height(4.dp))
                    BudgetBar(r.actual, r.budget, catStyle(r.big).color, height = 5)
                }
            }
        }
        if (open == r.big) Column(Modifier.padding(start = 42.dp, bottom = 8.dp)) {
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
