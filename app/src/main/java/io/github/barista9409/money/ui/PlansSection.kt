package io.github.barista9409.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Plans
import io.github.barista9409.money.data.Plans.Plan
import io.github.barista9409.money.data.Yen

/** 積立の設定を直すための入口。all は絞り込む前の全部（保存はいつも全部を書く） */
class PlansEdit(val all: List<Plan>, val saving: Boolean, val save: (List<Plan>, String) -> Unit)

/** 毎月の積立：どこで・誰が・どの銘柄に・毎月いくら */
@Composable
fun PlansSection(d: MoneyData, edit: PlansEdit?) {
    val list = d.plans
    var editing by remember { mutableStateOf<Plan?>(null) }
    var adding by remember { mutableStateOf(false) }
    val owners = remember(list) { Plans.byOwner(list) }
    val ownerColor = { o: String -> seriesColor(owners.indexOfFirst { it.first == o }.coerceAtLeast(0)) }
    val total = list.sumOf { it.monthly }
    Section("毎月の積立", subtitle = "楽天証券・持株会・確定拠出年金で毎月決まって買っているもの",
        action = edit?.let { e -> { TextButton(onClick = { adding = true }, enabled = !e.saving) { Text("足す") } } }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (list.isEmpty()) Note("まだありません。「足す」から入れるか、下の「保有資産から見えた積立」から選んでください")
            if (list.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi("毎月の合計", Yen.yen(total), modifier = Modifier.weight(1f))
                Kpi("1年で", Yen.yen(total * 12), modifier = Modifier.weight(1f))
            }
            if (list.isNotEmpty()) Text("人ごと", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
            owners.forEach { (o, v) -> ShareRow(o.ifEmpty { "（名義なし）" }, v, total, ownerColor(o)) }
            Plans.byPlace(list).forEach { (place, items) ->
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(place.ifEmpty { "（口座なし）" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("月 " + Yen.yen(items.sumOf { it.monthly }), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                items.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .let { m -> if (edit != null) m.clickable { editing = p } else m }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (p.owner.isNotEmpty()) { Badge(p.owner, ownerColor(p.owner)); Spacer(Modifier.width(6.dp)) }
                                Note(listOf(p.pay, p.memo).filter { it.isNotEmpty() }.joinToString("・"))
                            }
                        }
                        Text(Yen.yen(p.monthly), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            BuysBlock(d, list, edit)
            Spacer(Modifier.height(4.dp))
            Note("証券会社などの設定はマネーフォワードから読めないので、変えたときはここで直してください（押すと直せます）。保存先は Money-data の app/plans.csv")
        }
    }
    val e = edit ?: return
    if (adding || editing != null) {
        val cur = editing
        PlanDialog(d, e.all, cur, onDismiss = { adding = false; editing = null },
            onSave = { p ->
                val next = if (cur == null) e.all + p else e.all.map { if (it == cur) p else it }
                e.save(next, if (cur == null) "「${p.name}」を足す" else "「${p.name}」を直す"); adding = false; editing = null
            },
            onDelete = { e.save(e.all.filter { it != cur }, "「${cur?.name}」を消す"); editing = null })
    }
}

/** 保有資産の取得額の増え方から見えた、積立らしいものと最近の買い付け */
@Composable
private fun BuysBlock(d: MoneyData, plans: List<Plan>, edit: PlansEdit?) {
    val buys = remember(d) { Plans.buys(d.holdingHistory) }
    val since = remember(d) { d.holdingHistory.maxOfOrNull { it.first }?.let { runCatching { java.time.LocalDate.parse(it).minusDays(45).toString() }.getOrNull() } }
    val guesses = remember(buys, plans) { Plans.guesses(buys, since).filter { !Plans.planned(plans, it.owner, it.name) } }
    HorizontalDivider(Modifier.padding(vertical = 6.dp))
    Text("保有資産から見えた積立", style = MaterialTheme.typography.titleSmall)
    val from = d.holdingHistory.minOfOrNull { it.first }
    Note("同期した日ごとの取得額（評価額 − 評価損益）が増えた分を買い付けとみなしています。" +
        (from?.let { "記録は${it.drop(5).replace('-', '/')}から。" } ?: "") + "毎月の積立がそろって見えるのは、記録が1か月たまってからです（楽天証券・持株会・確定拠出年金）")
    if (guesses.isEmpty()) Note(if (buys.isEmpty()) "まだ記録がたまっていません（マネーフォワードの同期を毎日続けると見えてきます）" else "設定にないものは見つかっていません")
    guesses.forEach { g ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Note(listOf(g.place, g.owner, if (g.months >= 2) "${g.months}か月続けて" else "1回（まとめ買いかも）").filter { it.isNotEmpty() }.joinToString("・"))
            }
            Text("月 約" + Yen.yen(g.monthly), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (edit != null) TextButton(onClick = {
                val p = Plan(g.place, g.owner, g.name, g.monthly, "", "保有資産の取得額から推定")
                edit.save(edit.all + p, "「${g.name}」を足す")
            }, enabled = !edit.saving) { Text("入れる") }
        }
    }
    val recent = buys.takeLast(8).reversed()
    if (recent.isNotEmpty()) {
        Text("最近の買い付け", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        recent.forEach { b ->
            LineRow(b.name, { Text(Yen.yen(b.amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold) },
                sub = listOf(b.date.drop(5).replace('-', '/'), b.place, b.owner).filter { it.isNotEmpty() }.joinToString("・"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(items: List<String>, onPick: (String) -> Unit) {
    if (items.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { c ->
            Text(c, Modifier.clip(RoundedCornerShape(50)).clickable { onPick(c) }.padding(horizontal = 6.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PlanDialog(d: MoneyData, all: List<Plan>, cur: Plan?, onDismiss: () -> Unit, onSave: (Plan) -> Unit, onDelete: () -> Unit) {
    var place by remember { mutableStateOf(cur?.place ?: Plans.PLACES.first()) }
    var owner by remember { mutableStateOf(cur?.owner ?: "") }
    var name by remember { mutableStateOf(cur?.name ?: "") }
    var monthly by remember { mutableStateOf(cur?.monthly?.toString() ?: "") }
    var pay by remember { mutableStateOf(cur?.pay ?: "") }
    var memo by remember { mutableStateOf(cur?.memo ?: "") }
    // 名義の候補：口座の名前の最後の語（「見本証券 太郎」なら「太郎」）と、入れたことのある名義
    val owners = remember(d, all) {
        (all.map { it.owner } + d.accounts.map { it.name.trim().substringAfterLast(' ', "") }.filter { it.length in 1..6 })
            .filter { it.isNotEmpty() }.distinct()
    }
    // 銘柄の候補：持っている投資信託・株・年金の名前
    val names = remember(d, place, name) {
        val kinds = setOf("投資信託", "株式(現物)", "年金")
        d.holdings.filter { it.kind in kinds }.map { it.name }.distinct()
            .filter { name.isBlank() || it.contains(name, ignoreCase = true) }.take(8)
    }
    val fix = { s: String -> s.replace("\n", " ") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cur == null) "積立を足す" else "積立を直す") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(place, { place = fix(it) }, label = { Text("口座") }, singleLine = true)
                Choices(Plans.PLACES) { place = it }
                OutlinedTextField(owner, { owner = fix(it) }, label = { Text("名義（誰の分）") }, singleLine = true)
                Choices(owners) { owner = it }
                OutlinedTextField(name, { name = fix(it) }, label = { Text("銘柄") })
                if (names.isNotEmpty()) { Note("持っている銘柄から選ぶ"); Choices(names) { name = it } }
                OutlinedTextField(monthly, { v -> monthly = v.filter { it.isDigit() }.take(9) }, label = { Text("毎月の額（円）") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(pay, { pay = fix(it) }, label = { Text("払い方") }, singleLine = true)
                Choices(Plans.PAYS) { pay = it }
                OutlinedTextField(memo, { memo = fix(it) }, label = { Text("メモ（任意）") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(Plan(place.trim(), owner.trim(), name.trim(), monthly.toLong(), pay.trim(), memo.trim())) },
                enabled = name.isNotBlank() && monthly.isNotEmpty()) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (cur != null) TextButton(onClick = onDelete) { Text("消す", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("やめる") }
            }
        },
    )
}
