package io.github.barista9409.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.barista9409.money.data.Groups
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/** 画面の上に置く、見るグループの切り替え（全体／グループ） */
@Composable
fun GroupPicker(current: String, names: List<String>, onPick: (String) -> Unit, onEdit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val on = current.isNotBlank()
    Box(Modifier.wrapContentSize(Alignment.TopStart)) {
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { open = true }.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val c = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Icon(Icons.Default.FilterAlt, null, Modifier.padding(end = 4.dp), tint = c)
            Text(current.ifBlank { "全体" }, Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.labelLarge,
                color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, null, tint = c)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf("") + names).forEach { g ->
                DropdownMenuItem(
                    text = { Text(g.ifBlank { "全体（すべての口座）" }, fontWeight = if (g == current) FontWeight.Bold else null) },
                    onClick = { open = false; onPick(g) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("グループを編集…") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { open = false; onEdit() })
        }
    }
}

/** その他 → グループ：見るグループを選ぶ・中身を変える・足す・消す */
@Composable
fun GroupsScreen(vm: MainViewModel) {
    val d = vm.data ?: return
    val groups = vm.groups
    var editing by remember { mutableStateOf<String?>(null) }   // 編集中のグループ名（"" なら新しく足す）
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp)) {
        Section("見るグループ", subtitle = "選ぶと、ホーム・入出金・分析・資産のすべてが、そのグループの口座だけで計算されます") {
            Column {
                GroupRow("全体", "すべての口座", d.latest?.total, vm.group.isBlank(), onClick = { vm.selectGroup("") })
                groups.forEach { (g, acc) ->
                    val value = remember(d, acc) { Groups.holdingsOf(d, acc.toSet()).sumOf { it.value } }
                    GroupRow(g, "口座 ${acc.size}件", value, vm.group == g, onClick = { vm.selectGroup(g) }, onEdit = { editing = g })
                }
                Spacer(Modifier.padding(4.dp))
                OutlinedButton(onClick = { editing = "" }, enabled = !vm.savingGroups) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("グループを足す")
                }
                if (vm.savingGroups) Note("保存しています…", Modifier.padding(top = 6.dp))
                Note(
                    (if (d.appGroups == null) "いまはマネーフォワードのグループをもとにしています。変えると Money-data の app/groups.csv に保存します。" else "") +
                        "口座が重なってもかまいません（足しても総資産にはなりません）",
                    Modifier.padding(top = 8.dp),
                )
            }
        }
        val v = vm.view
        if (vm.group.isNotBlank() && v != null && v.history.isNotEmpty()) {
            HistorySection("${vm.group} の資産推移", v, v.history)
            Note("マネーフォワードから書き出したグループの推移（同じ名前・同じ口座のとき）と、同期した日ごとの保有資産から作ります",
                Modifier.padding(horizontal = 20.dp))
        }
    }

    editing?.let { name ->
        GroupEditor(d, name, groups, busy = vm.savingGroups, onDismiss = { editing = null },
            onSave = { newName, acc ->
                val next = LinkedHashMap<String, List<String>>()
                if (name.isEmpty()) { next.putAll(groups); next[newName] = acc }
                else groups.forEach { (k, l) -> if (k == name) next[newName] = acc else next[k] = l }
                vm.saveGroups(next, if (name.isEmpty()) "「$newName」を足す" else "「$newName」を変える",
                    select = if (name.isNotEmpty() && vm.group == name) newName else null)
                editing = null
            },
            onDelete = {
                vm.saveGroups(groups.filterKeys { it != name }, "「$name」を消す")
                editing = null
            })
    }
}

@Composable
private fun GroupRow(name: String, sub: String, value: Long?, selected: Boolean, onClick: () -> Unit, onEdit: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Bold else null)
            Note(if (selected) "$sub・表示中" else sub)
        }
        Text(value?.let { Yen.short(it) } ?: "—", fontWeight = FontWeight.SemiBold)
        if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "変える") } else Spacer(Modifier.width(12.dp))
    }
}

/** グループの名前と口座を変える（name が空なら新しく足す） */
@Composable
private fun GroupEditor(
    d: MoneyData, name: String, groups: Map<String, List<String>>, busy: Boolean,
    onDismiss: () -> Unit, onSave: (String, List<String>) -> Unit, onDelete: () -> Unit,
) {
    var newName by remember { mutableStateOf(name) }
    val picked = remember { mutableStateListOf<String>().apply { addAll(groups[name].orEmpty()) } }
    var confirmDelete by remember { mutableStateOf(false) }
    val uni = remember(d) { Groups.universe(d) }
    val typeOf = remember(d) { d.accounts.associate { it.name to it.type } }
    val order = listOf("銀行", "証券", "年金", "電子マネー", "ポイント", "暗号資産", "カード")
    val byType = remember(d) { uni.groupBy { typeOf[it] ?: "その他" }.toList().sortedBy { (k, _) -> order.indexOf(k).let { if (it < 0) 99 else it } } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.9f), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(if (name.isEmpty()) "グループを足す" else "グループを変える", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.padding(4.dp))
                OutlinedTextField(newName, { newName = it.replace(",", "").take(30) }, Modifier.fillMaxWidth(), label = { Text("名前") }, singleLine = true)
                val dup = newName.trim() != name && newName.trim() in groups
                if (dup) Note("同じ名前のグループがあります")
                Text("口座（${picked.size}件）", Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    byType.forEach { (type, list) ->
                        Text(type, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        list.forEach { a ->
                            val on = a in picked
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { if (on) picked.remove(a) else picked.add(a) },
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(on, { if (it) picked.add(a) else picked.remove(a) })
                                Text(a, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (name.isNotEmpty()) TextButton(onClick = { confirmDelete = true }, enabled = !busy) { Text("消す", color = Bad) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("やめる") }
                    Button(onClick = { onSave(newName.trim(), uni.filter { it in picked }) },
                        enabled = !busy && newName.isNotBlank() && !dup && picked.isNotEmpty()) { Text("保存") }
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("「$name」を消しますか？") },
        text = { Text("グループの決まりだけを消します。口座や明細はそのままです。") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("消す", color = Bad) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } },
    )
}
