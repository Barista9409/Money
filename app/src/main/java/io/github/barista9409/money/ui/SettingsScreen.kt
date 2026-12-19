package io.github.barista9409.money.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import io.github.barista9409.money.Settings
import androidx.compose.foundation.layout.Arrangement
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
                        (s.lastMfResult.takeIf { it.isNotBlank() }?.let { "\n$it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                )
                ToggleRow("1日1回自動で同期する", mfAuto) { mfAuto = it; s.mfAutoSync = it; MfSyncWorker.schedule(ctx) }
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
