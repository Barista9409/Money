package io.github.barista9409.money.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import io.github.barista9409.money.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.Yen
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.input.KeyboardType
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.sync.MfClient
import io.github.barista9409.money.sync.MfLoginActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.barista9409.money.sync.MfSyncWorker
import io.github.barista9409.money.update.UpdateInfo
import io.github.barista9409.money.update.UpdateWorker
import io.github.barista9409.money.update.Updater
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(vm: MainViewModel, onScreenshotsChanged: () -> Unit) {
    val ctx = LocalContext.current
    val s = vm.settings
    val scope = rememberCoroutineScope()
    val updater = remember { Updater(ctx) }
    var repo by remember { mutableStateOf(s.dataRepo) }
    var token by remember { mutableStateOf("") }
    var confirmForget by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<UpdateInfo?>(updater.pending()) }
    var checking by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    var autoCheck by remember { mutableStateOf(s.autoUpdateCheck) }
    var wifiOnly by remember { mutableStateOf(s.updateWifiOnly) }
    var noShots by remember { mutableStateOf(s.blockScreenshots) }
    val fmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN) }
    var mfState by rememberSaveable { mutableStateOf<String?>(null) }
    val mfLoginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        mfState = if (r.resultCode == android.app.Activity.RESULT_OK) "ログインしました" else null
    }
    var mfAuto by remember { mutableStateOf(s.mfAutoSync) }

    fun install(info: UpdateInfo) {
        if (!updater.canInstall()) {
            ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
            updateMsg = "「この提供元のアプリを許可」をオンにしてから、もう一度押してください"
            return
        }
        scope.launch {
            try { progress = 0f; updater.downloadAndInstall(info) { progress = it } }
            catch (e: Exception) { updateMsg = e.message }
            finally { progress = null }
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section("データの読み込み元（GitHub）") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "非公開リポジトリのデータを読みます（マネーフォワードから同期したときは書き込みます）。鍵は端末の中に暗号化して保存し、ほかには送りません。",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(repo, { repo = it }, Modifier.fillMaxWidth(), label = { Text("リポジトリ（owner/name）") }, singleLine = true)
                OutlinedTextField(
                    token, { token = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (vm.hasToken) "鍵（登録済み。変えるときだけ入力）" else "鍵（Fine-grained token）") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.saveConnection(repo, token); token = "" }) { Text("保存して読み込む") }
                    OutlinedButton(onClick = { vm.sync() }, enabled = vm.hasToken && !vm.syncing) { Text("今すぐ更新") }
                }
                if (vm.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "最後に読み込んだ日時：" + (if (s.lastSync > 0) fmt.format(Date(s.lastSync)) else "まだ") +
                        (vm.data?.let { "　データ：${it.snapshot} 取得、明細 ${it.transactions.size} 件" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    "鍵の作り方：GitHub の Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token。" +
                        "Repository access で ${s.dataRepo} だけを選び、Permissions の Contents を「Read and write」にします（マネーフォワードから同期しないなら「Read-only」で足ります）。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")))
                }) { Text("GitHub で鍵を作る") }
                TextButton(onClick = { confirmForget = true }) { Text("鍵と端末の中のデータを消す") }
            }
        }

        Section("マネーフォワードから同期") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "マネーフォワード（有料プラン）に一括更新を頼み、入出金・資産推移・保有資産・負債・口座の残高を読んで Money-data に書き込みます。" +
                        "ログインはこのアプリの中で一度だけ行い、パスワードは保存しません（ログイン状態だけを端末に残します）。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { mfLoginLauncher.launch(Intent(ctx, MfLoginActivity::class.java)) }) { Text("ログイン") }
                    Button(onClick = { vm.mfSync() }, enabled = vm.hasToken && !vm.mfSyncing) { Text("今すぐ同期") }
                    TextButton(onClick = { MfClient.logout(); mfState = "ログアウトしました" }) { Text("ログアウト") }
                }
                if (vm.mfSyncing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    vm.mfProgress?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                }
                mfState?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                Text(
                    "最後に同期した日時：" + (if (s.lastMfSync > 0) fmt.format(Date(s.lastMfSync)) else "まだ") +
                        (s.lastMfResult.takeIf { it.isNotBlank() && !vm.mfSyncing }?.let { "\n$it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                )
                ToggleRow("半日に1回自動で同期する", mfAuto) { mfAuto = it; s.mfAutoSync = it; MfSyncWorker.schedule(ctx) }
                Text(
                    "書き込みには、GitHub の鍵の Permissions で Contents を「Read and write」にしておく必要があります。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Section("アップデート") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("今の版：${updater.currentVersionName}", style = MaterialTheme.typography.bodyMedium)
                pending?.let { p ->
                    Text("新しい版 ${p.versionName} があります", style = MaterialTheme.typography.titleSmall)
                    if (p.notes.isNotBlank()) Text(p.notes, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { install(p) }, enabled = progress == null) { Text("アップデートする") }
                }
                progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                OutlinedButton(onClick = {
                    checking = true
                    scope.launch {
                        try {
                            pending = updater.check()
                            updateMsg = if (pending == null) "最新の版です" else null
                            // 新しい版があれば、そのまま受け取って入れる
                            pending?.let { install(it) }
                        } catch (e: Exception) { updateMsg = e.message } finally { checking = false }
                    }
                }, enabled = !checking) { Text(if (checking) "確認中…" else "今すぐ確認") }
                updateMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                ToggleRow("1日1回自動で確認する", autoCheck) { autoCheck = it; s.autoUpdateCheck = it; UpdateWorker.schedule(ctx) }
                ToggleRow("Wi-Fi のときだけ確認する", wifiOnly) { wifiOnly = it; s.updateWifiOnly = it; UpdateWorker.schedule(ctx) }
                Text(
                    "新しい版は https://github.com/Barista9409/Money の Releases から受け取り、ファイルの SHA-256 と署名が今のアプリと同じかを確かめてから入れます。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AllocationTargets(vm)

        ManualLoans(vm)

        Section("プライバシー") {
            ToggleRow("スクリーンショットを禁止する", noShots) { noShots = it; s.blockScreenshots = it; onScreenshotsChanged() }
        }
    }

    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { Text("消しますか？") },
        text = { Text("この端末に保存した鍵と、読み込んだデータを消します。GitHub のデータはそのままです。") },
        confirmButton = { TextButton(onClick = { confirmForget = false; vm.forget(); repo = s.dataRepo }) { Text("消す") } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("やめる") } },
    )
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

/** 資産配分の目標（種類ごとの％）。合計が100%のときだけ保存できる */
@Composable
private fun AllocationTargets(vm: MainViewModel) {
    val s = vm.settings
    val init = remember { s.allocationTargets }
    var isDefault by remember { mutableStateOf(s.allocationIsDefault) }
    val values = remember { mutableStateMapOf<String, String>().apply { KINDS.forEach { k -> put(k, init[k]?.toString().orEmpty()) } } }
    var saved by remember { mutableStateOf<String?>(null) }
    Section("資産配分の目標", subtitle = "資産タブの「計画」で、今の比率とのずれと動かす額を出します") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isDefault) Note("いまは代表的な目安（現金25%・投資信託45%・個別株10%・年金20%）です。年齢や収入の安定さ、取れるリスクに合わせて変えてください")
            KINDS.forEach { k ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(kindColor(k), 10)
                    Text(k, Modifier.weight(1f).padding(start = 10.dp))
                    OutlinedTextField(
                        values[k].orEmpty(), { v -> values[k] = v.filter { it.isDigit() }.take(3); saved = null },
                        Modifier.width(110.dp), singleLine = true, suffix = { Text("%") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
            val sum = KINDS.sumOf { values[it]?.toIntOrNull() ?: 0 }
            Text("合計 $sum%", style = MaterialTheme.typography.labelLarge, color = if (sum == 100 || sum == 0) MaterialTheme.colorScheme.onSurface else Bad)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = sum == 100, onClick = {
                    s.allocationTargets = KINDS.associateWith { values[it]?.toIntOrNull() ?: 0 }
                    isDefault = false; vm.targetsChanged(); saved = "保存しました"
                }) { Text("保存") }
                if (!isDefault) TextButton(onClick = {
                    s.resetAllocationTargets(); isDefault = true
                    KINDS.forEach { k -> values[k] = Settings.DEFAULT_TARGETS[k]?.toString().orEmpty() }
                    vm.targetsChanged(); saved = "代表的な目安に戻しました"
                }) { Text("目安に戻す") }
            }
            if (sum != 100) Note("合計を100%にすると保存できます")
            saved?.let { Note(it) }
        }
    }
}

/** マネーフォワードにないローン：名前・金融機関・残高・基準日・返済の明細の内容を手で入れる */
@Composable
private fun ManualLoans(vm: MainViewModel) {
    val d = vm.data ?: return
    val list = d.liabilities.filter { it.manual }
    var editing by remember { mutableStateOf<Int?>(null) }  // -1 なら新しく足す
    Section("マネーフォワードにないローン", subtitle = "残高は純資産に、返済は完済の見込みに入ります。保存先は Money-data の app/liabilities.csv") {
        Column {
            list.forEachIndexed { i, l ->
                Row(Modifier.fillMaxWidth().clickable { editing = i }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name)
                        Note("${l.institution}・${l.asOf} 時点・返済「${l.payee}」")
                    }
                    Text(Yen.yen(l.balance), fontWeight = FontWeight.SemiBold)
                }
            }
            if (list.isEmpty()) Note("まだありません")
            TextButton(onClick = { editing = -1 }, enabled = !vm.savingGroups) { Text("ローンを足す") }
            Note("残高は年に1回ほど（残高証明書が届いたときなど）直してください。返済が進んでも自動では減りません")
        }
    }
    editing?.let { idx ->
        val cur = list.getOrNull(idx)
        LoanDialog(d, cur, onDismiss = { editing = null },
            onSave = { l ->
                val next = if (cur == null) list + l else list.map { if (it === cur) l else it }
                vm.saveManualLiabilities(next, if (cur == null) "「${l.name}」を足す" else "「${l.name}」を直す"); editing = null
            },
            onDelete = { vm.saveManualLiabilities(list.filter { it !== cur }, "「${cur?.name}」を消す"); editing = null })
    }
}

@Composable
private fun LoanDialog(d: io.github.barista9409.money.data.MoneyData, cur: io.github.barista9409.money.data.Liability?,
                       onDismiss: () -> Unit, onSave: (io.github.barista9409.money.data.Liability) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(cur?.name ?: "住宅ローン") }
    var inst by remember { mutableStateOf(cur?.institution ?: "") }
    var balance by remember { mutableStateOf(cur?.balance?.toString() ?: "") }
    var asOf by remember { mutableStateOf(cur?.asOf ?: java.time.LocalDate.now().toString()) }
    var payee by remember { mutableStateOf(cur?.payee ?: "") }
    // 返済の候補：毎月同じくらいの額を払っている明細（内容と口座）
    val candidates = remember(d) {
        Insights.recurring(d, java.time.LocalDate.now()).take(8).mapNotNull { r ->
            d.transactions.firstOrNull { Insights.payKey(it.content) == Insights.payKey(r.name) }?.let { it.content to it.account }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cur == null) "ローンを足す" else "ローンを直す") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it.replace(",", "") }, label = { Text("名前") }, singleLine = true)
                OutlinedTextField(balance, { v -> balance = v.filter { it.isDigit() }.take(12) }, label = { Text("残高（円）") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(asOf, { asOf = it.take(10) }, label = { Text("残高の基準日（YYYY-MM-DD）") }, singleLine = true)
                OutlinedTextField(payee, { payee = it.replace(",", "") }, label = { Text("返済の明細の内容") }, singleLine = true)
                OutlinedTextField(inst, { inst = it.replace(",", "") }, label = { Text("返済する口座") }, singleLine = true)
                if (candidates.isNotEmpty()) {
                    Note("毎月の支払いから選ぶ（押すと内容と口座が入ります）")
                    candidates.forEach { (c, a) ->
                        Text("$c（$a）", Modifier.fillMaxWidth().clickable { payee = c; inst = a }.padding(vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && balance.isNotBlank(), onClick = {
                onSave(io.github.barista9409.money.data.Liability(cur?.id ?: "m", "ローン", name.trim(), inst.trim(), balance.toLongOrNull() ?: 0,
                    manual = true, asOf = asOf.trim(), payee = payee.trim()))
            }) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (cur != null) TextButton(onClick = onDelete) { Text("消す", color = Bad) }
                TextButton(onClick = onDismiss) { Text("やめる") }
            }
        },
    )
}
