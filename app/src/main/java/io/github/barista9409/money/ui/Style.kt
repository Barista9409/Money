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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Yen

/** 大項目ごとのアイコンと色（マネーフォワードの見た目に近い色分け） */
data class CatStyle(val icon: ImageVector, val color: Color)

fun catStyle(big: String): CatStyle = when (big) {
    "食費" -> CatStyle(Icons.Default.Restaurant, Color(0xFFE57373))
    "日用品" -> CatStyle(Icons.Default.ShoppingBasket, Color(0xFFFFB74D))
    "趣味・娯楽" -> CatStyle(Icons.Default.SportsEsports, Color(0xFF9575CD))
    "交際費" -> CatStyle(Icons.Default.People, Color(0xFFF06292))
    "交通費" -> CatStyle(Icons.Default.Train, Color(0xFF4FC3F7))
    "衣服・美容" -> CatStyle(Icons.Default.Checkroom, Color(0xFFBA68C8))
    "健康・医療" -> CatStyle(Icons.Default.LocalHospital, Color(0xFF81C784))
    "自動車" -> CatStyle(Icons.Default.DirectionsCar, Color(0xFF7986CB))
    "教養・教育" -> CatStyle(Icons.Default.School, Color(0xFF4DB6AC))
    "特別な支出" -> CatStyle(Icons.Default.Star, Color(0xFFFFD54F))
    "現金・カード" -> CatStyle(Icons.Default.CreditCard, Color(0xFF90A4AE))
    "水道・光熱費" -> CatStyle(Icons.Default.Bolt, Color(0xFFFF8A65))
    "通信費" -> CatStyle(Icons.Default.Wifi, Color(0xFF64B5F6))
    "住宅" -> CatStyle(Icons.Default.Home, Color(0xFFA1887F))
    "税・社会保障" -> CatStyle(Icons.Default.AccountBalance, Color(0xFF8D6E63))
    "保険" -> CatStyle(Icons.Default.Shield, Color(0xFF4DD0E1))
    "収入" -> CatStyle(Icons.Default.Payments, Color(0xFF43A047))
    "その他" -> CatStyle(Icons.Default.MoreHoriz, Color(0xFFB0BEC5))
    "未分類" -> CatStyle(Icons.Default.HelpOutline, Color(0xFFBDBDBD))
    else -> CatStyle(Icons.Default.SwapHoriz, Color(0xFF9E9E9E))
}

@Composable
fun CatIcon(big: String, size: Int = 36) {
    val st = catStyle(big)
    Box(Modifier.size(size.dp).clip(CircleShape).background(st.color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(st.icon, big, tint = st.color, modifier = Modifier.size((size * 0.58f).dp))
    }
}

/** ◀ 2026年12月 ▶ の月の切り替え */
@Composable
fun MonthSwitcher(month: String, months: List<String>, onChange: (String) -> Unit) {
    val i = months.indexOf(month)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { if (i > 0) onChange(months[i - 1]) }, enabled = i > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "前の月")
        }
        Text(
            monthLabel(month) + if (i == months.lastIndex) "（途中）" else "",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium,
        )
        IconButton(onClick = { if (i in 0 until months.lastIndex) onChange(months[i + 1]) }, enabled = i in 0 until months.lastIndex) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "次の月")
        }
    }
}

/** 色つきの大きな見出しカード（ホームの資産総額など） */
@Composable
fun HeroCard(title: String, value: String, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    Card(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            content()
        }
    }
}

/** 収入・支出・収支の3つ並び */
@Composable
fun FlowSummary(income: Long, expense: Long) {
    Row(Modifier.fillMaxWidth()) {
        listOf(Triple("収入", income, Good), Triple("支出", expense, MaterialTheme.colorScheme.onSurface), Triple("収支", income - expense, if (income >= expense) Good else Bad))
            .forEach { (label, v, c) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (label == "収支") Yen.signed(v) else Yen.fmt(v), style = MaterialTheme.typography.titleMedium, color = c)
                }
            }
    }
}

/** 割合の横棒つきの1行（大項目・資産の種類など） */
@Composable
fun ShareRow(label: String, value: Long, total: Long, color: Color, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(Yen.yen(value), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { if (total > 0) (value.toFloat() / total).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(if (total > 0) "${(value * 1000 / total) / 10.0}%" else "", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
