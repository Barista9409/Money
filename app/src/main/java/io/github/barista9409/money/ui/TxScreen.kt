package io.github.barista9409.money.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 入出金：月ごとに、日付の見出し（その日の合計つき）でまとめた明細。
 * 検索語・大項目・口座を選ぶと、全期間から探す。
 */
@Composable
fun TxScreen(d: MoneyData, account: String?, onAccountChange: (String?) -> Unit, busy: Boolean, onSetTransfer: (Tx, Boolean) -> Unit) {
    var pick by remember { mutableStateOf<Tx?>(null) }
    var month by remember(d) { mutableStateOf(d.months.lastOrNull() ?: "") }
    var query by remember { mutableStateOf("") }
    var big by remember { mutableStateOf<String?>(null) }
    val bigs = remember(d) { d.transactions.map { it.big }.distinct().sorted() }
    val searching = query.isNotBlank() || big != null || account != null
    val rows = remember(d, month, query, big, account) {
        if (searching) d.search(query, null, big, account) else d.monthTransactions(month)
    }
    val shown = rows.take(500)
    val byDay = remember(shown) { shown.groupBy { it.date }.toList() }

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "消す") } },
                    placeholder = { Text("内容・品名・口座で検索") },
                    shape = RoundedCornerShape(50),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Picker(big, listOf<String?>(null) + bigs, { it ?: "すべての項目" }, { big = it })
                    Picker(account, listOf<String?>(null) + d.accountNames, { it ?: "すべての口座" }, onAccountChange)
                }
            }
        }
        item {
            if (!searching) {
                MonthSwitcher(month, d.months) { month = it }
                val f = d.house.monthFlow(month)
                val b = d.business.monthFlow(month)
                Section("家計の収支", subtitle = "明細を長押しすると、振替の判定を直せます") {
                    Column {
                        FlowSummary(f.income, f.expense)
                        if (b.income != 0L || b.expense != 0L) Note("ほかに事業の収入 ${Yen.yen(b.income)}・経費 ${Yen.yen(b.expense)}", Modifier.padding(top = 8.dp))
                    }
                }
            } else {
                val inc = rows.filter { it.inTotals && it.isIncome }.sumOf { it.amount }
                val exp = rows.filter { it.inTotals && !it.isIncome }.sumOf { it.spend }
                Section("全期間から ${Yen.fmt(rows.size.toLong())}件" + if (rows.size > shown.size) "（新しい順に${shown.size}件を表示）" else "") {
                    Column {
                        FlowSummary(inc, exp)
                        if (account != null) {
                            val flows = remember(d, account) { d.accountFlow(account).takeLast(24) }
                            Text("$account の月別の入金・出金（振替も含む）", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(top = 10.dp))
                            Bars(flows.map { it.month }, flows.map { it.income }, flows.map { it.expense }, "入金", "出金")
                        }
                    }
                }
            }
        }
        if (byDay.isEmpty()) item { Text("明細はありません", Modifier.padding(24.dp)) }
        byDay.forEach { (date, list) ->
            item(key = "h$date") { DayHeader(date, list) }
            items(list, key = { it.id }) { TxLine(it, onLongClick = { pick = it }) }
        }
        item { Spacer(Modifier.padding(24.dp)) }
    }

    // 長押しした明細の振替の判定を直す
    pick?.let { t ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text(if (t.transfer) "振替をはずしますか？" else "振替にしますか？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${t.date}　${t.content}", style = MaterialTheme.typography.bodyMedium)
                    if (t.item.isNotBlank()) Text("品名：${t.item}", style = MaterialTheme.typography.bodySmall)
                    Text("${Yen.signed(t.amount)}円・${t.account}", style = MaterialTheme.typography.bodySmall)
                    if (t.transfer && t.note.isNotBlank()) Note("今の判定：${t.note}")
                    Note(
                        (if (t.transfer) "収入・支出に数えるようになります。" else "自分の口座どうしの移動として、収入・支出に数えなくなります。") +
                            "\n直した結果は Money-data の corrections/manual.csv に書き込みます（GitHub の鍵に書き込みの許可が必要）。",
                    )
                    if (!t.counted) Note("この明細は計算対象外なので、直しても収入・支出には入りません。")
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { onSetTransfer(t, !t.transfer); pick = null }) {
                    Text(if (t.transfer) "振替をはずす" else "振替にする")
                }
            },
            dismissButton = { TextButton(onClick = { pick = null }) { Text("やめる") } },
        )
    }
}

@Composable
internal fun DayHeader(date: String, list: List<Tx>) {
    val total = list.filter { it.inTotals }.sumOf { it.amount }
    val label = runCatching {
        val ld = LocalDate.parse(date.replace('/', '-'))
        "${ld.monthValue}月${ld.dayOfMonth}日（${ld.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.JAPAN)}）"
    }.getOrDefault(date)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Yen.signed(total), style = MaterialTheme.typography.labelLarge, color = if (total > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 明細1行：項目のアイコン、内容、口座・項目、金額。長押しで onLongClick */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TxLine(t: Tx, compact: Boolean = false, onLongClick: (() -> Unit)? = null) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val muted = !t.inTotals
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onLongClick != null) base.combinedClickable(onClick = {}, onLongClick = onLongClick) else base)
            .padding(horizontal = if (compact) 0.dp else 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CatIcon(t.big, if (compact) 32 else 36)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.item.ifBlank { t.content }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (muted) dim else MaterialTheme.colorScheme.onSurface)
            Text(
                listOfNotNull(
                    if (compact) t.date.drop(5) else null, "${t.big}・${t.mid}", if (t.item.isNotBlank()) t.content else null, t.account,
                    t.memo.takeIf { it.isNotBlank() }, if (t.transfer) t.note.takeIf { it.isNotBlank() } else null, if (!t.counted) "計算対象外" else null,
                ).joinToString("　"),
                style = MaterialTheme.typography.labelSmall, color = dim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Yen.signed(t.amount), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                color = if (muted) dim else if (t.amount > 0) Good else MaterialTheme.colorScheme.onSurface)
            if (t.transfer) Badge("振替", MaterialTheme.colorScheme.secondary)
        }
    }
}
