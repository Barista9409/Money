package io.github.barista9409.money.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Account
import io.github.barista9409.money.data.AccountView
import io.github.barista9409.money.data.Holding
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/**
 * 口座タブ（マネーフォワードの「口座」と同じ作り）。
 * 種類ごとの口座の札 → 押すと口座の画面（全体推移・内訳）→ 銘柄を押すと銘柄の画面（評価額と取得価額の推移）
 */
@Composable
fun AccountsScreen(d: MoneyData, onOpenTx: (String) -> Unit) {
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var holding by rememberSaveable { mutableStateOf<String?>(null) }
    val a = account?.let { n -> d.accounts.firstOrNull { it.name == n } }
    val h = holding?.let { k -> d.holdings.firstOrNull { it.key == k } }
    when {
        a != null && h != null -> { BackHandler { holding = null }; HoldingDetail(d, a, h) { holding = null } }
        a != null -> { BackHandler { account = null }; AccountDetail(d, a, { account = null }, { holding = it.key }, onOpenTx) }
        else -> AccountList(d) { account = it.name }
    }
}

/** 種類（銀行・証券・年金・カードなど）ごとに、口座の札を並べる */
@Composable
private fun AccountList(d: MoneyData, onOpen: (Account) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        if (d.accounts.isEmpty()) Note("口座がまだありません（マネーフォワードから同期すると出ます）", Modifier.padding(16.dp))
        d.accountGroups.forEach { (type, list) ->
            Text(type, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
            list.forEach { a ->
                val debt = if (type == "カード") AccountView.cardDebt(d, a.name) else null
                AccountCard(a.name, if (type == "カード") null else AccountView.balance(d, a), debt) { onOpen(a) }
            }
        }
    }
}

@Composable
private fun AccountCard(name: String, balance: Long?, debt: Long?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        val on = MaterialTheme.colorScheme.onPrimaryContainer
        Text(name, style = MaterialTheme.typography.titleMedium, color = on, maxLines = 1)
        if (balance != null) Text(Yen.yen(balance), Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, color = on, textAlign = TextAlign.End)
        if (debt != null) Text("利用残高 ${Yen.yen(debt)}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
            color = on, textAlign = TextAlign.End)
    }
}

/** 戻るボタンつきの見出し */
@Composable
private fun TopRow(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
    }
}

/** 前日比の小さな行（増えたら Good、減ったら Bad） */
@Composable
private fun DayChange(v: Long?, color: Color? = null) {
    if (v == null) return
    Text("前日比：${Yen.signed(v)}円", style = MaterialTheme.typography.bodyMedium,
        color = color ?: if (v > 0) Good else if (v < 0) Bad else MaterialTheme.colorScheme.onSurfaceVariant)
}

private val SPANS: List<Pair<Long?, String>> = listOf(30L to "1か月", 91L to "3か月", 182L to "6か月", 365L to "1年", null to "全期間")

/** 口座の画面：全体推移と内訳 */
@Composable
private fun AccountDetail(d: MoneyData, a: Account, onBack: () -> Unit, onHolding: (Holding) -> Unit, onOpenTx: (String) -> Unit) {
    val holdings = remember(d, a) { AccountView.holdingsOf(d, a.name) }
    val hasInside = holdings.any { it.kind != "預金・現金" }
    var tab by rememberSaveable(a.name) { mutableStateOf(0) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        TopRow(a.name, onBack)
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.End) {
            val on = MaterialTheme.colorScheme.onPrimaryContainer
            if (a.type == "カード") {
                Text("利用残高", style = MaterialTheme.typography.labelMedium, color = on)
                Text(Yen.yen(AccountView.cardDebt(d, a.name) ?: 0), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = on)
            } else {
                Text(AccountView.balance(d, a)?.let { Yen.yen(it) } ?: "—", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = on)
                DayChange(AccountView.dayChange(d, a.name), on)
            }
        }
        val tabs = listOf("全体推移") + (if (hasInside) listOf("内訳") else emptyList())
        if (tabs.size > 1) TabRow2(tabs, tab) { tab = it }
        if (tab == 0 || !hasInside) Trend(AccountView.series(d, a.name).map { it.first to listOf(it.second) }, listOf("残高"))
        else Inside(holdings, onHolding)
        if (d.accountNames.contains(a.name)) TextButton(onClick = { onOpenTx(a.name) }, Modifier.padding(horizontal = 8.dp)) { Text("この口座の入出金を見る") }
    }
}

/** 二つの切り替え（全体推移・内訳）。選んだほうに下線 */
@Composable
private fun TabRow2(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)) {
        labels.forEachIndexed { i, s ->
            Column(Modifier.weight(1f).clickable { onSelect(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (i == selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.Transparent))
            }
        }
    }
}

/** 期間を選べる推移のグラフ。series は日付と値（1つ目の系列の下を塗る） */
@Composable
private fun Trend(points: List<Pair<String, List<Long>>>, names: List<String>) {
    var span by rememberSaveable { mutableStateOf<Long?>(91L) }
    val shown = remember(points, span) { AccountView.within(points, { it.first }, span) }
    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Chips(span, SPANS) { span = it } }
        Spacer(Modifier.height(8.dp))
        if (shown.size >= 2) {
            val colors = listOf(seriesColor(2), MaterialTheme.colorScheme.outline)
            Lines(shown.map { it.first }, names.indices.map { k -> shown.map { it.second[k].toDouble() } }, names, colors.take(names.size),
                { Yen.short(it.toLong()) }, height = 220.dp, fromZero = false, axisLabel = { shown[it].first.drop(5).replace('-', '/') })
        }
        val from = points.firstOrNull()?.first
        Note(if (points.size < 2) "推移は、マネーフォワードから毎日同期した日の分からたまっていきます" +
            (from?.let { "（記録は${it.drop(5).replace('-', '/')}から）" } ?: "")
        else "記録は${from!!.drop(5).replace('-', '/')}から（マネーフォワードから同期した日の分）")
    }
}

/** 内訳：種類ごとに銘柄の評価額と評価損益 */
@Composable
private fun Inside(holdings: List<Holding>, onHolding: (Holding) -> Unit) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        holdings.groupBy { it.kind }.forEach { (kind, list) ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
                Text(kind, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Note("評価額/評価損益")
            }
            list.sortedByDescending { it.value }.forEach { h ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onHolding(h) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val p = h.profit
                    val c = if (p == null) MaterialTheme.colorScheme.onSurfaceVariant else if (p >= 0) Good else Bad
                    Box(Modifier.size(28.dp).clip(CircleShape).background(c.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Icon(if ((p ?: 0) >= 0) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null, Modifier.size(18.dp), tint = c)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(h.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 3)
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Yen.yen(h.value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (p != null) Text("${Yen.signed(p)}円（${rate(p, h.value - p)}）", style = MaterialTheme.typography.labelMedium, color = c)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

private fun rate(profit: Long, cost: Long): String =
    if (cost <= 0) "—" else (if (profit >= 0) "+" else "−") + "%.2f%%".format(kotlin.math.abs(profit * 100.0 / cost))

/** 銘柄の画面：評価額・前日比・評価額と取得価額の推移・評価損益・取得価額 */
@Composable
private fun HoldingDetail(d: MoneyData, a: Account, h: Holding, onBack: () -> Unit) {
    val pts = remember(d, h) { AccountView.holdingSeries(d, h) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        TopRow("詳細", onBack)
        Column(Modifier.padding(horizontal = 18.dp)) {
            (d.holdingHistory.maxOfOrNull { it.first } ?: d.latest?.date)?.let { Note("最終取得日：$it", Modifier.fillMaxWidth()) }
            Spacer(Modifier.height(8.dp))
            Text(a.name, style = MaterialTheme.typography.bodyMedium)
            Text(h.name, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("評価額", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Column(horizontalAlignment = Alignment.End) {
                    Text(Yen.yen(h.value), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    DayChange(h.dayChange)
                }
            }
        }
        val withCost = pts.all { it.cost != null }
        Trend(pts.map { p -> p.date to listOfNotNull(p.value, p.cost) }, if (withCost) listOf("評価額", "取得価額") else listOf("評価額"))
        Column(Modifier.padding(horizontal = 18.dp)) {
            val p = h.profit
            if (p != null) {
                val cost = h.value - p
                BigRow("評価損益", "${Yen.signed(p)}円", "評価損益率：${rate(p, cost)}", if (p >= 0) Good else Bad)
                BigRow("取得価額", Yen.yen(cost))
            }
            Note("取得価額は、評価額から評価損益を引いた額です。単価・保有数はマネーフォワードから読んでいないので出していません", Modifier.padding(top = 12.dp))
            if (d.holdings.count { it.key == h.key } > 1) Note("※ 同じ口座に同じ名前の銘柄が複数あるので、推移はその合計です", Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun BigRow(label: String, value: String, sub: String? = null, color: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Column(horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color ?: MaterialTheme.colorScheme.onSurface)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelMedium, color = color ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider()
}
