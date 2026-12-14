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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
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
import io.github.barista9409.money.ui.AssetsScreen
import io.github.barista9409.money.ui.BudgetScreen
import io.github.barista9409.money.ui.GroupsScreen
import io.github.barista9409.money.ui.KakeiboScreen
import io.github.barista9409.money.ui.MainViewModel
import io.github.barista9409.money.ui.OverviewScreen
import io.github.barista9409.money.ui.SettingsScreen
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
    Overview("概要", Icons.Default.Home),
    Kakeibo("家計簿", Icons.Default.ReceiptLong),
    Budget("予算", Icons.Default.Savings),
    Groups("グループ", Icons.Default.Groups),
    Assets("資産", Icons.Default.AccountBalance),
    Settings("設定", Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(vm: MainViewModel, openUpdate: Boolean, onScreenshots: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Overview) }
    var accountFilter by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    LaunchedEffect(openUpdate) { if (openUpdate) tab = Tab.Settings }
    // 起動時、前回の確認から12時間以上たっていれば新しい版を確認する
    LaunchedEffect(Unit) {
        val s = Settings(ctx)
        if (s.autoUpdateCheck && System.currentTimeMillis() - s.lastUpdateCheck > 12 * 3600_000L) {
            runCatching { Updater(ctx).check() }.getOrNull()?.let { vm.message = "新しい版 ${it.versionName} があります（設定 → アップデート）" }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tab == Tab.Overview) "Money" else tab.label) },
                actions = {
                    if (vm.syncing) CircularProgressIndicator(Modifier.padding(12.dp))
                    else IconButton(onClick = { vm.sync() }) { Icon(Icons.Default.Refresh, "更新") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t; if (t != Tab.Kakeibo) accountFilter = null },
                        icon = { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = vm.data
            if (tab == Tab.Settings) {
                SettingsScreen(vm, onScreenshots)
            } else if (d == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (vm.syncing) { CircularProgressIndicator(); Text("データを受け取っています…") }
                    else {
                        Text(if (vm.hasToken) "まだデータがありません" else "はじめに、設定で GitHub の鍵を入れてください",
                            style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { if (vm.hasToken) vm.sync() else tab = Tab.Settings }, Modifier.padding(top = 16.dp)) {
                            Text(if (vm.hasToken) "読み込む" else "設定を開く")
                        }
                    }
                }
            } else when (tab) {
                Tab.Overview -> OverviewScreen(d)
                Tab.Kakeibo -> KakeiboScreen(d, accountFilter)
                Tab.Budget -> BudgetScreen(d)
                Tab.Groups -> GroupsScreen(d)
                Tab.Assets -> AssetsScreen(d) { accountFilter = it; tab = Tab.Kakeibo }
                Tab.Settings -> {}
            }
        }
    }
}

@Composable
private fun MoneyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
