package io.github.barista9409.money.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 配色：夜空のような濃い紺を土台に、増える＝ミントグリーン、減る＝コーラル、
 * アクセントにインディゴ〜バイオレットを使う。大きな数字のカードは「オーロラ」のグラデーションにする。
 * 端末の壁紙の色（Material You）には合わせず、どの端末でも同じ見た目にする。
 */
@Immutable
data class MoneyColors(
    val good: Color,
    val bad: Color,
    val warn: Color,
    val income: Color,
    val expense: Color,
    val hero: Brush,
    val heroSoft: Brush,
    val onHero: Color,
    val onHeroDim: Color,
    val cardBorder: Color,
    val dark: Boolean,
)

private val Mint = Color(0xFF2FD3A0)
private val MintDeep = Color(0xFF0E9F78)
private val Coral = Color(0xFFFF6B6B)
private val CoralDeep = Color(0xFFE5484D)
private val Amber = Color(0xFFFFB547)
private val Indigo = Color(0xFF6C7BFF)
private val Violet = Color(0xFF9A6BFF)

private val LightScheme = lightColorScheme(
    primary = MintDeep, onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F7EA), onPrimaryContainer = Color(0xFF00382A),
    secondary = Color(0xFF4F5BD5), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E5FF), onSecondaryContainer = Color(0xFF151B6B),
    tertiary = Color(0xFFD9822B), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE8CC), onTertiaryContainer = Color(0xFF4A2800),
    error = CoralDeep, onError = Color.White,
    errorContainer = Color(0xFFFFE1E1), onErrorContainer = Color(0xFF5C0A0E),
    background = Color(0xFFF4F6FB), onBackground = Color(0xFF0D1424),
    surface = Color(0xFFF4F6FB), onSurface = Color(0xFF0D1424),
    surfaceVariant = Color(0xFFE6EAF2), onSurfaceVariant = Color(0xFF5A6478),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF0F2F8), surfaceContainerHigh = Color(0xFFE9ECF4),
    surfaceContainerHighest = Color(0xFFE3E7F0),
    outline = Color(0xFFB4BCCB), outlineVariant = Color(0xFFE3E7EF),
    inverseSurface = Color(0xFF1A2236), inverseOnSurface = Color(0xFFEEF1F8),
)

private val DarkScheme = darkColorScheme(
    primary = Mint, onPrimary = Color(0xFF00281D),
    primaryContainer = Color(0xFF0F3D33), onPrimaryContainer = Color(0xFFB8F5E0),
    secondary = Color(0xFF9AA4FF), onSecondary = Color(0xFF101660),
    secondaryContainer = Color(0xFF262C66), onSecondaryContainer = Color(0xFFE0E3FF),
    tertiary = Amber, onTertiary = Color(0xFF3D2300),
    tertiaryContainer = Color(0xFF4A3212), onTertiaryContainer = Color(0xFFFFE2BD),
    error = Coral, onError = Color(0xFF450006),
    errorContainer = Color(0xFF4A1A1F), onErrorContainer = Color(0xFFFFD9DA),
    background = Color(0xFF0A0F1E), onBackground = Color(0xFFE7EBF5),
    surface = Color(0xFF0A0F1E), onSurface = Color(0xFFE7EBF5),
    surfaceVariant = Color(0xFF1E2640), onSurfaceVariant = Color(0xFF8E98B0),
    surfaceContainerLowest = Color(0xFF070B16), surfaceContainerLow = Color(0xFF121932),
    surfaceContainer = Color(0xFF161E3A), surfaceContainerHigh = Color(0xFF1B2444),
    surfaceContainerHighest = Color(0xFF222B4E),
    outline = Color(0xFF3A4566), outlineVariant = Color(0xFF222B47),
    inverseSurface = Color(0xFFE7EBF5), inverseOnSurface = Color(0xFF121932),
)

private val LightMoney = MoneyColors(
    good = MintDeep, bad = CoralDeep, warn = Color(0xFFD9822B),
    income = MintDeep, expense = Color(0xFFF2626B),
    hero = Brush.linearGradient(listOf(Color(0xFF0E9F78), Color(0xFF1F7AC9), Color(0xFF5B49D6))),
    heroSoft = Brush.linearGradient(listOf(Color(0xFF14243F), Color(0xFF2A2F6B))),
    onHero = Color.White, onHeroDim = Color(0xCCFFFFFF),
    cardBorder = Color(0x00000000), dark = false,
)

private val DarkMoney = MoneyColors(
    good = Mint, bad = Coral, warn = Amber,
    income = Mint, expense = Color(0xFFFF7A85),
    hero = Brush.linearGradient(listOf(Color(0xFF0B7A62), Color(0xFF1B4FA0), Color(0xFF5A35C2))),
    heroSoft = Brush.linearGradient(listOf(Color(0xFF17204A), Color(0xFF2B2060))),
    onHero = Color.White, onHeroDim = Color(0xBFFFFFFF),
    cardBorder = Color(0xFF1F2847), dark = true,
)

val LocalMoneyColors = staticCompositionLocalOf { LightMoney }

/** アプリ独自の色（増減・グラデーションなど） */
val money: MoneyColors @Composable get() = LocalMoneyColors.current

/** 増えた（プラス）の色 */
val Good: Color @Composable get() = LocalMoneyColors.current.good
/** 減った（マイナス）の色 */
val Bad: Color @Composable get() = LocalMoneyColors.current.bad

/** 数字の桁がそろうよう、等幅の数字（tnum）を使う */
private fun TextStyle.num(weight: FontWeight? = null, size: Int? = null, spacing: Double? = null) = copy(
    fontFeatureSettings = "tnum",
    fontWeight = weight ?: fontWeight,
    fontSize = size?.sp ?: fontSize,
    letterSpacing = spacing?.sp ?: letterSpacing,
)

private fun typography(): Typography {
    val t = Typography()
    return Typography(
        displayLarge = t.displayLarge.num(FontWeight.Bold, spacing = -1.0),
        displayMedium = t.displayMedium.num(FontWeight.Bold, spacing = -0.8),
        displaySmall = t.displaySmall.num(FontWeight.Bold, 34, -0.6),
        headlineLarge = t.headlineLarge.num(FontWeight.Bold, spacing = -0.5),
        headlineMedium = t.headlineMedium.num(FontWeight.Bold, 28, -0.4),
        headlineSmall = t.headlineSmall.num(FontWeight.SemiBold, spacing = -0.2),
        titleLarge = t.titleLarge.num(FontWeight.SemiBold),
        titleMedium = t.titleMedium.num(FontWeight.SemiBold),
        titleSmall = t.titleSmall.num(FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.num(),
        bodyMedium = t.bodyMedium.num(),
        bodySmall = t.bodySmall.num(),
        labelLarge = t.labelLarge.num(FontWeight.SemiBold),
        labelMedium = t.labelMedium.num(FontWeight.Medium),
        labelSmall = t.labelSmall.num(FontWeight.Medium),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MoneyTheme(content: @Composable () -> Unit) = MoneyThemeFor(isSystemInDarkTheme(), content)

/** 明るい・暗いを決めて使う（端末の設定に合わせるときは MoneyTheme） */
@Composable
fun MoneyThemeFor(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMoneyColors provides if (dark) DarkMoney else LightMoney) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = typography(),
            shapes = AppShapes,
            content = content,
        )
    }
}
