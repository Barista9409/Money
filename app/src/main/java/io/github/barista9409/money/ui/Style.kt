package io.github.barista9409.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Yen

/** 大項目ごとのアイコンと色（全体の配色に合わせた、彩度をそろえた色） */
data class CatStyle(val icon: ImageVector, val color: Color)

fun catStyle(big: String): CatStyle = when (big) {
    "食費" -> CatStyle(Icons.Default.Restaurant, Color(0xFFFF7A6B))
    "日用品" -> CatStyle(Icons.Default.ShoppingBasket, Color(0xFFFFB547))
    "趣味・娯楽" -> CatStyle(Icons.Default.SportsEsports, Color(0xFFA66BFF))
    "交際費" -> CatStyle(Icons.Default.People, Color(0xFFFF7EB6))
    "交通費" -> CatStyle(Icons.Default.Train, Color(0xFF3FB8E8))
    "衣服・美容" -> CatStyle(Icons.Default.Checkroom, Color(0xFFD38BFF))
    "健康・医療" -> CatStyle(Icons.Default.LocalHospital, Color(0xFF5ED39A))
    "自動車" -> CatStyle(Icons.Default.DirectionsCar, Color(0xFF6C7BFF))
    "教養・教育" -> CatStyle(Icons.Default.School, Color(0xFF34C3B5))
    "習いごと・学費" -> CatStyle(Icons.Default.School, Color(0xFF6FA8FF))
    "特別な支出" -> CatStyle(Icons.Default.Star, Color(0xFFFFD25E))
    "現金・カード" -> CatStyle(Icons.Default.CreditCard, Color(0xFF8FA3BF))
    "水道・光熱費" -> CatStyle(Icons.Default.Bolt, Color(0xFFFF9A4D))
    "通信費" -> CatStyle(Icons.Default.Wifi, Color(0xFF5B9BFF))
    "住宅" -> CatStyle(Icons.Default.Home, Color(0xFFC79A7A))
    "税・社会保障" -> CatStyle(Icons.Default.AccountBalance, Color(0xFFB08B6E))
    "ふるさと納税" -> CatStyle(Icons.Default.AccountBalance, Color(0xFF7FB2FF))
    "保険" -> CatStyle(Icons.Default.Shield, Color(0xFF4FD1E0))
    "収入" -> CatStyle(Icons.Default.Payments, Color(0xFF2FC79A))
    "事業収入" -> CatStyle(Icons.Default.Work, Color(0xFF2FC79A))
    "事業費" -> CatStyle(Icons.Default.Work, Color(0xFFE0A458))
    "その他" -> CatStyle(Icons.Default.MoreHoriz, Color(0xFF9AA8BE))
    "未分類" -> CatStyle(Icons.Default.HelpOutline, Color(0xFFA9B1C2))
    else -> CatStyle(Icons.Default.SwapHoriz, Color(0xFF9AA3B5))
}

/** 項目のアイコン（角の丸い四角に、うすい色の背景） */
@Composable
fun CatIcon(big: String, size: Int = 38) {
    val st = catStyle(big)
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp))
            .background(Brush.linearGradient(listOf(st.color.copy(alpha = 0.28f), st.color.copy(alpha = 0.14f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(st.icon, big, tint = st.color, modifier = Modifier.size((size * 0.55f).dp))
    }
}

/** ◀ 2026年12月 ▶ の月の切り替え */
@Composable
fun MonthSwitcher(month: String, months: List<String>, onChange: (String) -> Unit) {
    val i = months.indexOf(month)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "前の月", i > 0) { onChange(months[i - 1]) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(monthLabel(month), style = MaterialTheme.typography.titleLarge)
            if (i == months.lastIndex) Text("途中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "次の月", i in 0 until months.lastIndex) { onChange(months[i + 1]) }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { Icon(icon, desc) }
}

/** 収入・支出・収支の3つ並び */
@Composable
fun FlowSummary(income: Long, expense: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("収入", income, money.income), Triple("支出", expense, money.expense), Triple("収支", income - expense, if (income >= expense) Good else Bad))
            .forEach { (label, v, c) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.10f)).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (label == "収支") Yen.signed(v) else Yen.fmt(v), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = if (label == "支出") MaterialTheme.colorScheme.onSurface else c, maxLines = 1)
                }
            }
    }
}

/** 割合の横棒つきの1行（大項目・資産の種類など） */
@Composable
fun ShareRow(label: String, value: Long, total: Long, color: Color, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, sub: String? = null) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick) else base).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        else { Box(Modifier.size(10.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(Yen.yen(value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Meter(if (total > 0) value.toFloat() / total else 0f, color, Modifier.weight(1f), height = 6)
                Spacer(Modifier.width(8.dp))
                Text(if (total > 0) "${(value * 1000 / total) / 10.0}%" else "", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
