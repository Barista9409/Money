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
    Section(title, action = { Chips(years, listOf(1 to "1年", 3 to "3年", 0 to "全期間")) { years = it } }) {
        // 月末の点が少ない（新しく作ったグループなど）ときは、同期した日ごとの点をそのまま使う
        val all = d.chartPoints(points).let { if (it.size < 2) points else it }
        val shown = if (years == 0 || all.isEmpty()) all else {
            val lastYm = all.last().date.take(7)
            val cut = (lastYm.take(4).toInt() - years).toString() + lastYm.drop(4)
            all.filter { it.date.take(7) >= cut }
        }
        val kinds = KINDS.filter { k -> shown.any { (it.parts[k] ?: 0) > 0 } }
        StackedArea(
            labels = shown.map { it.label },
            series = kinds.map { k -> shown.map { it.parts[k] ?: 0L } },
            names = kinds,
            colors = kinds.map { kindColor(it) },
            axisLabel = { shown[it].date.take(4) },
        )
    }
}
