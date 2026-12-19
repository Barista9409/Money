package io.github.barista9409.money.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** その他：グループ別の資産と設定 */
@Composable
fun MoreScreen(vm: MainViewModel, openSettings: Boolean, onScreenshots: () -> Unit) {
    var view by remember(openSettings) { mutableIntStateOf(if (openSettings || vm.data == null) 1 else 0) }
    Column(Modifier.fillMaxWidth()) {
        PillTabs(view, listOf("グループ別の資産", "設定"), { view = it })
        val d = vm.data
        if (view == 0 && d != null) GroupsScreen(d) else SettingsScreen(vm, onScreenshots)
    }
}
