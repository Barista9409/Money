package io.github.barista9409.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
 * ホーム：今月あと使える額 → 同期の状態 → ひとことの変化 → 資産総額 → 家計の健康 → 今月の収支 → 支出の多い項目 → 最近の入出金 → 資産の内訳 → 口座。
 */
@OptIn(ExperimentalLayoutApi::class)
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

        // 今月あと使える額（予算の残り ÷ 残りの日数）
        val allow = remember(d) { Insights.allowance(d, today) }
        val last = d.latest
        if (allow != null) {
            HeroCard("今日から使える額（1日あたり・変動費）", Yen.yen(allow.perDay)) {
                Spacer(Modifier.height(8.dp))
                HeroNote(if (allow.left >= 0) "変動費の予算の残り ${Yen.yen(allow.left)}・あと${allow.daysLeft}日" else "変動費の予算を ${Yen.yen(-allow.left)} 超えています")
                Spacer(Modifier.height(10.dp))
                Meter(allow.used.toFloat() / allow.budget, if (allow.left >= 0) Color.White else Color(0xFFFFB4B4),
                    track = Color.White.copy(alpha = 0.18f))
                Spacer(Modifier.height(4.dp))
                HeroNote("食費・日用品などに使った額 ${Yen.yen(allow.used)} ／ 予算 ${Yen.yen(allow.budget)}")
                if (allow.fixedBudget > 0) HeroNote("固定費（住宅・保険など）は別：予算 ${Yen.yen(allow.fixedBudget)}・今月の支払い ${Yen.yen(allow.fixedUsed)}")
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

        // 資産総額
        HeroCard("資産総額", last?.let { Yen.yen(it.total) } ?: "—", brush = money.heroSoft) {
            Spacer(Modifier.height(8.dp))
            val day = d.previousDay(); val mon = d.previousMonthEnd()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (last != null && day != null) (last.total - day.total).let { HeroChip("前日比", Yen.signed(it), it >= 0) }
                if (last != null && mon != null) (last.total - mon.total).let { HeroChip("前月末比", Yen.signed(it), it >= 0) }
            }
            Spacer(Modifier.height(10.dp))
            HeroNote("負債 ${Yen.yen(d.totalDebt)}　純資産 ${Yen.yen(d.netWorth)}")
            last?.let { HeroNote("${it.date} 時点") }
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).clickable { onGo("assets") }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("資産の内訳を見る", style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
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

        // 今月の収支
        val f = d.monthFlow(month)
        Section("今月の収支", subtitle = monthLabel(month), action = { TextButton(onClick = { onGo("tx") }) { Text("入出金") } }) {
            FlowSummary(f.income, f.expense)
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
            Column { d.transactions.take(6).forEach { TxLine(it, compact = true) } }
        }

        // 資産の内訳（種類別）
        Section("資産の内訳", action = { TextButton(onClick = { onGo("assets") }) { Text("資産") } }) {
            Column {
                val kinds = d.holdingsByKind
                val total = kinds.sumOf { it.second }
                kinds.forEach { (k, v) -> ShareRow(k, v, total, kindColor(k)) }
            }
        }

        // 口座（種別ごとの合計）
        Section("口座", action = { TextButton(onClick = { onGo("assets") }) { Text("一覧") } }) {
            Column {
                d.accountGroups.forEach { (type, list) ->
                    val sum = list.sumOf { it.balance ?: 0L }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(type, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(6.dp))
                        Badge("${list.size}", MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.weight(1f))
                        Text(if (type == "カード") "—" else Yen.yen(sum), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Note("マネーフォワード ME のデータ（${d.snapshot} 取得分まで）", Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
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
