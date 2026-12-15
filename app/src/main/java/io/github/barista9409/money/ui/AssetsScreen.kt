package io.github.barista9409.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

@Composable
fun AssetsScreen(d: MoneyData, onOpenAccount: (String) -> Unit) {
    var openKind by remember { mutableStateOf<String?>(null) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        val last = d.latest
        HeroCard("資産総額", last?.let { Yen.yen(it.total) } ?: "—") {
            Text("負債 ${Yen.yen(d.totalDebt)}　純資産 ${Yen.yen(d.netWorth)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            val ya = d.yearAgoMonthEnd()
            if (last != null && ya != null) Text("1年前の月末から ${Yen.signed(last.total - ya.total)}円", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        HistorySection("資産推移", d, d.history)
        Section("資産の内訳") {
            Column {
                Text("種類を押すと、銘柄・口座ごとの明細を表示します", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                val kinds = d.holdingsByKind
                val total = kinds.sumOf { it.second }
                kinds.forEach { (k, v) ->
                    ShareRow(k, v, total, seriesColor(KINDS.indexOf(k).coerceAtLeast(0)), onClick = { openKind = if (openKind == k) null else k })
                    if (openKind == k) {
                        Column(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
                            d.holdings.filter { it.kind == k }.sortedByDescending { it.value }.forEach { h ->
                                LineRow(h.name, { Column(horizontalAlignment = Alignment.End) {
                                    Amount(h.value)
                                    h.profit?.let { Text("損益 " + Yen.signed(it), style = MaterialTheme.typography.labelSmall, color = if (it >= 0) Good else Bad) }
                                } }, sub = h.institution)
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
        Section("口座") {
            Column {
                Text("口座を押すと、その口座の入出金を表示します", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                d.accountGroups.forEach { (type, list) ->
                    Text(type + if (type != "カード") "　" + Yen.yen(list.sumOf { it.balance ?: 0L }) else "",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                    list.forEach { a ->
                        val name = d.accountNames.firstOrNull { it == a.name }
                        Column(Modifier.fillMaxWidth().clickable(enabled = name != null) { name?.let(onOpenAccount) }) {
                            LineRow(a.name, { Text(a.balance?.let { Yen.yen(it) } ?: "—") }, sub = "登録 ${a.registered}")
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        Section("負債 ${Yen.yen(d.totalDebt)}") {
            Column {
                d.liabilities.filter { it.balance != 0L }.forEach { l ->
                    LineRow(l.name, { Amount(l.balance) }, sub = "${l.kind}・${l.institution}")
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun GroupsScreen(d: MoneyData) {
    val names = remember(d) { d.groups.keys.sortedWith(compareBy<String> { it != "全体" }.thenByDescending { d.groups[it]?.lastOrNull()?.total ?: 0 }) }
    var group by remember(d) { mutableStateOf(if ("資産運用 子供" in names) "資産運用 子供" else names.firstOrNull() ?: "") }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section("グループごとの資産") {
            Column {
                Text("押すと下のグラフがそのグループに切り替わります。口座が重なるので、足しても総資産にはなりません",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                names.forEach { g ->
                    val pts = d.groups[g].orEmpty()
                    val last = pts.lastOrNull()
                    val ya = d.yearAgoMonthEnd(pts)
                    Column(Modifier.fillMaxWidth().clickable { group = g }) {
                        LineRow(g, {
                            Column {
                                Text(last?.let { Yen.yen(it.total) } ?: "—")
                                if (last != null && ya != null) {
                                    val c = last.total - ya.total
                                    Text("1年 ${Yen.signed(c)}", style = MaterialTheme.typography.labelSmall, color = if (c >= 0) Good else Bad)
                                }
                            }
                        }, sub = if (g == group) "表示中" else null)
                    }
                    HorizontalDivider()
                }
            }
        }
        val pts = d.groups[group].orEmpty()
        if (pts.isNotEmpty()) HistorySection("$group の資産推移", d, pts)
        Section("$group に含まれる口座") {
            Column {
                if (group == "全体") Text("登録しているすべての口座")
                d.members.filter { it.group == group }.forEach {
                    Text("${it.institution} — ${it.subAccount}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}
