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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

@Composable
fun AssetsScreen(d: MoneyData, onOpenAccount: (String) -> Unit) {
    var kind by remember { mutableStateOf<String?>(null) }
    val kinds = remember(d) { d.holdings.map { it.kind }.distinct() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section("保有資産", action = { Picker(kind, listOf<String?>(null) + kinds, { it ?: "すべて" }, { kind = it }) }) {
            Column {
                val rows = d.holdings.filter { kind == null || it.kind == kind }.sortedByDescending { it.value }
                Text("合計 ${Yen.yen(rows.sumOf { it.value })}", style = MaterialTheme.typography.labelLarge)
                rows.forEach { h ->
                    LineRow(h.name, { Column {
                        Amount(h.value)
                        h.profit?.let { Text(Yen.signed(it), style = MaterialTheme.typography.labelSmall, color = if (it >= 0) Good else Bad) }
                    } }, sub = "${h.kind}・${h.institution}")
                    HorizontalDivider()
                }
            }
        }
        Section("登録口座（${d.accounts.size}件）") {
            Column {
                Text("押すと、その口座の入出金を家計簿で開きます", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                d.accounts.forEach { a ->
                    val name = d.accountNames.firstOrNull { it == a.name } ?: d.accountNames.firstOrNull { it.startsWith(a.name.substringBefore(" (")) }
                    Column(Modifier.fillMaxWidth().clickable(enabled = name != null) { name?.let(onOpenAccount) }) {
                        LineRow(a.name, { Text(a.balance?.let { Yen.yen(it) } ?: "—") }, sub = "${a.type}・登録 ${a.registered}")
                    }
                    HorizontalDivider()
                }
            }
        }
        Section("負債（合計 ${Yen.yen(d.totalDebt)}）") {
            Column {
                d.liabilities.forEach { l ->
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
