package io.github.barista9409.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.HistoryPoint
import io.github.barista9409.money.data.KINDS
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Yen

/** 資産推移の積み上げグラフ（期間を選べる） */
@Composable
fun HistorySection(title: String, d: MoneyData, points: List<HistoryPoint>) {
    var years by remember(points) { mutableIntStateOf(0) }
    // 押して消した種類（残りだけで積み上げるので、1つだけ残せばその種類の推移になる）
    var hidden by remember { mutableStateOf(setOf<String>()) }
    Section(title, action = { Chips(years, listOf(1 to "1年", 3 to "3年", 0 to "全期間")) { years = it } }) { Column {
        // 月末の点が少ない（新しく作ったグループなど）ときは、同期した日ごとの点をそのまま使う
        val all = d.chartPoints(points).let { if (it.size < 2) points else it }
        val shown = if (years == 0 || all.isEmpty()) all else {
            val lastYm = all.last().date.take(7)
            val cut = (lastYm.take(4).toInt() - years).toString() + lastYm.drop(4)
            all.filter { it.date.take(7) >= cut }
        }
        val kinds = KINDS.filter { k -> shown.any { (it.parts[k] ?: 0) > 0 } }
        val visible = kinds.filter { it !in hidden }
        StackedArea(
            labels = shown.map { it.label },
            series = visible.map { k -> shown.map { it.parts[k] ?: 0L } },
            names = visible,
            colors = visible.map { kindColor(it) },
            axisLabel = { shown[it].date.take(4) },
            legend = {
                ToggleLegend(kinds, kinds.map { kindColor(it) }, hidden) { k ->
                    // 全部は消さない（最後の1つは残す）
                    hidden = if (k in hidden) hidden - k else if (visible.size > 1) hidden + k else hidden
                }
            },
        )
        Note(if (hidden.isEmpty()) "種類を押すと、グラフから外せます" else "外した種類：${hidden.filter { it in kinds }.joinToString("・")}（押すと戻ります）",
            Modifier.padding(top = 4.dp))
    } }
}
