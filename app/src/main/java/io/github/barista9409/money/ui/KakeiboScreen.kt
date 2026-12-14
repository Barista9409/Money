package io.github.barista9409.money.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Tx
import io.github.barista9409.money.data.Yen

@Composable
fun KakeiboScreen(d: MoneyData, initialAccount: String? = null) {
    val months = d.months.reversed()
    var month by remember(d) { mutableStateOf(months.getOrNull(1) ?: months.firstOrNull() ?: "") }
    var cat by remember(d) { mutableStateOf(d.expenseCategories.firstOrNull { it == "食費" } ?: d.expenseCategories.firstOrNull() ?: "") }
    var span by remember { mutableIntStateOf(24) }
    var query by remember { mutableStateOf("") }
    var year by remember { mutableStateOf<String?>(null) }
    var big by remember { mutableStateOf<String?>(null) }
    var account by remember(initialAccount) { mutableStateOf(initialAccount) }
    val years = remember(d) { d.transactions.map { it.date.take(4) }.distinct().sortedDescending() }
    val bigs = remember(d) { d.transactions.map { it.big }.distinct().sorted() }
    val found = remember(d, query, year, big, account) { d.search(query, year, big, account) }

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Section("支出の内訳", action = {
                Picker(month, months, { monthLabel(it) + if (it == months.firstOrNull()) "（途中）" else "" }, { month = it })
            }) { Donut(d.expenseByCategory(month)) }
        }
        item {
            Section("大項目ごとの支出の推移", action = {
                Picker(cat, d.expenseCategories, { it }, { cat = it })
            }) {
                Column {
                    Chips(span, listOf(12 to "1年", 24 to "2年", 0 to "全期間")) { span = it }
                    val t = d.categoryTrend(cat).let { if (span == 0) it else it.takeLast(span) }
                    Bars(t.map { it.first }, t.map { it.second }, aName = cat)
                }
            }
        }
        item {
            Section("年別の収支") {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        Text("年", Modifier.weight(0.6f), style = MaterialTheme.typography.labelMedium)
                        Text("収入", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text("支出", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text("収支", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    }
                    d.yearlyFlow().forEach { (y, inc, exp) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(y, Modifier.weight(0.6f))
                            Text(Yen.short(inc), Modifier.weight(1f))
                            Text(Yen.short(exp), Modifier.weight(1f))
                            Text(Yen.short(inc - exp), Modifier.weight(1f), color = if (inc >= exp) Good else Bad)
                        }
                    }
                }
            }
        }
        item {
            Section("入出金の明細") {
                Column {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("内容・メモ・口座で検索") },
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Picker(year, listOf<String?>(null) + years, { it?.let { y -> "${y}年" } ?: "すべての年" }, { year = it })
                        Picker(big, listOf<String?>(null) + bigs, { it ?: "すべての大項目" }, { big = it })
                        Picker(account, listOf<String?>(null) + d.accountNames, { it ?: "すべての口座" }, { account = it })
                    }
                    Text(
                        "${Yen.fmt(found.size.toLong())}件" + if (found.size > 300) "（新しい順に300件を表示）" else "",
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp),
                    )
                    if (account != null) {
                        val acc = account.orEmpty()
                        val flows = remember(d, acc) { d.accountFlow(acc).takeLast(24) }
                        Text("$acc の月別の入金・出金（振替も含む）", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                        Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "入金", "出金")
                    }
                }
            }
        }
        items(found.take(300), key = { it.id }) { TxRow(it) }
        item { Spacer(Modifier.padding(24.dp)) }
    }
}

@Composable
fun TxRow(t: Tx) {
    val muted = !t.inTotals
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.date.drop(2), style = MaterialTheme.typography.labelMedium, color = dim)
            Spacer(Modifier.width(8.dp))
            Text(t.content, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                color = if (muted) dim else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(8.dp))
            Text(Yen.signed(t.amount), fontWeight = FontWeight.Medium,
                color = if (muted) dim else if (t.amount > 0) Good else MaterialTheme.colorScheme.onSurface)
        }
        Text(
            listOf(t.account, "${t.big} / ${t.mid}", t.memo, if (t.transfer) "振替" else "", if (!t.counted) "計算対象外" else "")
                .filter { it.isNotBlank() }.joinToString("・"),
            style = MaterialTheme.typography.labelSmall, color = dim,
        )
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

@Composable
fun BudgetScreen(d: MoneyData) {
    val months = d.months.reversed().take(13)
    var month by remember(d) { mutableStateOf(months.firstOrNull() ?: "") }
    val rows = d.budgetRows(month)
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Section("予算と実績", action = {
                Picker(month, months, { monthLabel(it) + if (it == months.firstOrNull()) "（途中）" else "" }, { month = it })
            }) {
                Column {
                    if (rows.isEmpty()) Text("予算のデータ（budgets.csv）がありません")
                    val tb = rows.sumOf { it.budget }; val ta = rows.sumOf { it.actual }
                    if (rows.isNotEmpty()) {
                        Text("合計 ${Yen.yen(ta)} ／ 予算 ${Yen.yen(tb)}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (tb >= ta) "残り ${Yen.yen(tb - ta)}" else "${Yen.yen(ta - tb)} の使いすぎ",
                            color = if (tb >= ta) Good else Bad, style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    var lastKind = ""
                    rows.forEach { r ->
                        if (r.kind != lastKind) {
                            lastKind = r.kind
                            Text(r.kind, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                        }
                        val pct = if (r.budget > 0) r.actual.toFloat() / r.budget else if (r.actual > 0) 1.5f else 0f
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Row {
                                Text(r.big, Modifier.weight(1f))
                                Text("${Yen.fmt(r.actual)} / ${Yen.fmt(r.budget)}", style = MaterialTheme.typography.bodySmall)
                            }
                            LinearProgressIndicator(
                                progress = { pct.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                color = if (pct > 1f) Bad else seriesColor(1), trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                            Text(
                                if (r.left >= 0) "残り ${Yen.yen(r.left)}" else "${Yen.yen(-r.left)} 超過",
                                style = MaterialTheme.typography.labelSmall, color = if (r.left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else Bad,
                            )
                        }
                    }
                    Text(
                        "予算はマネーフォワードに設定していた値（月44万円）。実績は振替・計算対象外を除いた支出です。",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }
}

