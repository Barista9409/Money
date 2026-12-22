package io.github.barista9409.money

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.ui.AnalysisScreen
import io.github.barista9409.money.ui.AccountsScreen
import io.github.barista9409.money.ui.AssetsScreen
import io.github.barista9409.money.ui.PlansEdit
import io.github.barista9409.money.ui.GroupPicker
import io.github.barista9409.money.ui.HomeScreen
import io.github.barista9409.money.ui.MainViewModel
import io.github.barista9409.money.ui.MoneyTheme
import io.github.barista9409.money.ui.MoreScreen
import io.github.barista9409.money.ui.SyncStatus
import androidx.compose.foundation.layout.size
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.font.FontWeight
import io.github.barista9409.money.ui.TxScreen
import io.github.barista9409.money.update.Updater

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var openUpdate by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyScreenshotSetting()
        openUpdate = intent?.getBooleanExtra(EXTRA_OPEN_UPDATE, false) == true
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { MoneyTheme { Root(vm, openUpdate, ::applyScreenshotSetting) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) openUpdate = true
    }

    private fun applyScreenshotSetting() {
        if (Settings(this).blockScreenshots) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    companion object { const val EXTRA_OPEN_UPDATE = "open_update" }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("ホーム", Icons.Default.Home),
    Tx("入出金", Icons.AutoMirrored.Filled.ReceiptLong),
    Analysis("分析", Icons.Default.PieChart),
    Accounts("口座", Icons.Default.AccountBalanceWallet),
    Assets("資産", Icons.Default.AccountBalance),
    /** 下の並びには出さず、右上のボタンから開く */
    More("その他", Icons.Default.Menu),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(vm: MainViewModel, openUpdate: Boolean, onScreenshots: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var txAccount by remember { mutableStateOf<String?>(null) }
    var anMonth by remember { mutableStateOf<String?>(null) }
    var anCat by remember { mutableStateOf<String?>(null) }
    var openSettings by remember { mutableStateOf(false) }
    var openGroups by remember { mutableStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    LaunchedEffect(openUpdate) { if (openUpdate) { tab = Tab.More; openSettings = true } }
    LaunchedEffect(vm.hasToken) { if (!vm.hasToken && vm.data == null) { tab = Tab.More; openSettings = true } }
    // 起動時、前回の確認から12時間以上たっていれば新しい版を確認する
    LaunchedEffect(Unit) {
        val s = Settings(ctx)
        if (s.autoUpdateCheck && System.currentTimeMillis() - s.lastUpdateCheck > 12 * 3600_000L) {
            runCatching { Updater(ctx).check() }.getOrNull()?.let { vm.message = "新しい版 ${it.versionName} があります（その他 → 設定）" }
        }
    }
    fun go(t: Tab) { tab = t; if (t != Tab.Tx) txAccount = null; if (t != Tab.Analysis) { anMonth = null; anCat = null }; if (t != Tab.More) openSettings = false }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (tab == Tab.Home) "Money" else tab.label, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                },
                actions = {
                    if (vm.data != null && vm.groups.isNotEmpty())
                        GroupPicker(vm.group, vm.groups.keys.toList(), vm::selectGroup, onEdit = { go(Tab.More); openSettings = false; openGroups++ })
                    if (vm.syncing || vm.mfSyncing || vm.correcting || vm.savingGroups) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.5.dp)
                    else IconButton(onClick = { vm.sync() }) { Icon(Icons.Default.Refresh, "更新") }
                    IconButton(onClick = { go(Tab.More) }) {
                        Icon(Icons.Default.Menu, "その他", tint = if (tab == Tab.More) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                Tab.entries.filter { it != Tab.More }.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { go(t) },
                        icon = { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = vm.view
            if (tab == Tab.More) {
                androidx.compose.runtime.key(openGroups) { MoreScreen(vm, openSettings, onScreenshots) }
            } else if (d == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (vm.syncing) { CircularProgressIndicator(); Text("データを受け取っています…") }
                    else {
                        Text(if (vm.hasToken) "まだデータがありません" else "はじめに、設定で GitHub の鍵を入れてください",
                            style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { if (vm.hasToken) vm.sync() else { tab = Tab.More; openSettings = true } }, Modifier.padding(top = 16.dp)) {
                            Text(if (vm.hasToken) "読み込む" else "設定を開く")
                        }
                    }
                }
            } else when (tab) {
                Tab.Home -> HomeScreen(d,
                    status = SyncStatus(vm.settings.lastMfSync, vm.settings.lastMfResult, vm.settings.lastSync, vm.syncing || vm.mfSyncing),
                    onGo = { when (it) { "tx" -> go(Tab.Tx); "analysis" -> go(Tab.Analysis); else -> go(Tab.Assets) } },
                    onOpenCategory = { m, c -> go(Tab.Analysis); anMonth = m; anCat = c },
                    onOpenSettings = { go(Tab.More); openSettings = true })
                Tab.Tx -> TxScreen(d, txAccount, { txAccount = it }, vm.correcting, vm::setTransfer)
                Tab.Analysis -> AnalysisScreen(d, anMonth, anCat)
                Tab.Accounts -> AccountsScreen(d) { go(Tab.Tx); txAccount = it }
                Tab.Assets -> AssetsScreen(d, vm.targets, vm.targetsDefault, { go(Tab.More); openSettings = true },
                    PlansEdit(vm.data?.plans.orEmpty(), vm.savingGroups) { l, w -> vm.savePlans(l, w) })
                Tab.More -> {}
            }
        }
    }
}
