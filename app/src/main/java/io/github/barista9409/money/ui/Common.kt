package io.github.barista9409.money.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.barista9409.money.data.Yen

private val CardShape = RoundedCornerShape(24.dp)

/** 見出しつきのカード。暗い画面では細い枠線で区切る */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = if (money.dark) BorderStroke(1.dp, money.cardBorder) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (money.dark) 0.dp else 1.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                action?.invoke()
            }
            Box(Modifier.padding(top = 10.dp)) { content() }
        }
    }
}

/** オーロラのグラデーションの大きな数字のカード（中の文字は白） */
@Composable
fun HeroCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    brush: Brush = money.hero,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(28.dp)).background(brush),
    ) {
        // 右上にうっすら光の輪を重ねて、奥行きを出す
        Box(Modifier.align(Alignment.TopEnd).padding(top = 0.dp).height(140.dp).fillMaxWidth(0.55f)
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent))))
        CompositionLocalProvider(LocalContentColor provides money.onHero) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = money.onHeroDim)
                Text(value, style = MaterialTheme.typography.displaySmall, maxLines = 1)
                content()
            }
        }
    }
}

/** ヒーローカードの中の小さな説明 */
@Composable
fun HeroNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = money.onHeroDim)
}

/** ヒーローカードの中の、白く半透明の小さな札（前日比など） */
@Composable
fun HeroChip(label: String, value: String, up: Boolean?) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label + " ", style = MaterialTheme.typography.labelSmall, color = money.onHeroDim)
        Text((if (up == true) "▲ " else if (up == false) "▼ " else "") + value, style = MaterialTheme.typography.labelLarge, color = money.onHero)
    }
}

/** 小さな数字のカード（KPI） */
@Composable
fun Kpi(label: String, value: String, sub: String? = null, subColor: Color? = null, modifier: Modifier = Modifier, accent: Color? = null) {
    Card(
        modifier, shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (accent != null) Dot(accent)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = if (accent != null) 6.dp else 0.dp))
            }
            // 長い数字は小さめの字にして、3つ並べても切れないようにする
            Text(value, style = if (value.length > 6) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = subColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Dot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

/** 横長のメーター（予算の消化・目標への近さなど）。色は左から少し明るくなるグラデーション */
@Composable
fun Meter(progress: Float, color: Color, modifier: Modifier = Modifier, height: Int = 8, track: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    Box(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(track)) {
        val p = progress.coerceIn(0f, 1f)
        if (p > 0f) Box(
            Modifier.fillMaxWidth(p).height(height.dp).clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.75f), color))),
        )
    }
}

/** 予算の棒。予算までを color、超えた分を over の色で塗り、予算の位置に縦線を引く（超えたときは、棒の全体が使った額） */
@Composable
fun BudgetBar(used: Long, budget: Long, color: Color, modifier: Modifier = Modifier, over: Color = Bad, height: Int = 8,
              track: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    if (used <= budget || budget <= 0) { Meter(if (budget > 0) used.toFloat() / budget else 0f, color, modifier, height, track); return }
    val part = (budget.toFloat() / used).coerceIn(0.02f, 0.98f)
    Row(modifier.fillMaxWidth().height((height + 6).dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(part).height(height.dp).clip(RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp)).background(color))
        Box(Modifier.width(3.dp).height((height + 6).dp).background(LocalContentColor.current))
        Box(Modifier.weight(1f - part).height(height.dp).clip(RoundedCornerShape(topEnd = 50.dp, bottomEnd = 50.dp)).background(over))
    }
}

/** 小さな色つきの札 */
@Composable
fun Badge(text: String, color: Color) {
    Text(
        text, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
    )
}

/** 補足の小さな文字 */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 押すと選択肢が下に出るボタン（丸い札の形） */
@Composable
fun <T> Picker(value: T, options: List<T>, label: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.wrapContentSize(Alignment.TopStart)) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { open = true }.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label(value), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

/** 小さな切り替え（1年・3年・全期間など） */
@Composable
fun <T> Chips(value: T, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (v, s) ->
            val on = v == value
            Text(
                s,
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onPick(v) }.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 画面の上の切り替えタブ（横にずらせる丸い札） */
@Composable
fun PillTabs(selected: Int, labels: List<String>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, s ->
            val on = i == selected
            Text(
                s,
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onSelect(i) }.padding(horizontal = 16.dp, vertical = 9.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun Amount(v: Long, signed: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (!signed) MaterialTheme.colorScheme.onSurface else if (v > 0) Good else if (v < 0) Bad else MaterialTheme.colorScheme.onSurface
    Text(if (signed) Yen.signed(v) else Yen.fmt(v), modifier, color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun LineRow(left: String, right: @Composable () -> Unit, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(left, style = MaterialTheme.typography.bodyMedium)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        right()
    }
}

fun monthLabel(m: String): String = m.replace("-", "年") + "月"
