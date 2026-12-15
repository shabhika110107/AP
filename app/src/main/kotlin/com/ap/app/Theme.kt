package com.ap.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** AccessPath identity: deep navy, warm ivory, antique gold. Classic, calm, high contrast. */
object ApColors {
    val Navy = Color(0xFF123B6D)
    val NavyDeep = Color(0xFF0B2547)
    val Ivory = Color(0xFFF7F5F0)
    val Gold = Color(0xFFC8963E)
    val GoldSoft = Color(0xFFF3E6CC)
    val Sage = Color(0xFF2F7D5B)
    val Amber = Color(0xFFD98A1F)
    val Brick = Color(0xFFB3382C)
}

class ApExtra(val good: Color, val warn: Color, val bad: Color, val gold: Color, val goldContainer: Color, val route: Color, val routeAlt: Color)

val LocalApExtra = staticCompositionLocalOf {
    ApExtra(ApColors.Sage, ApColors.Amber, ApColors.Brick, ApColors.Gold, ApColors.GoldSoft, Color(0xFF1A73E8), Color(0xFF8AB4F8))
}

private val LightScheme = lightColorScheme(
    primary = ApColors.Navy, onPrimary = Color.White, primaryContainer = Color(0xFFDCE7F7), onPrimaryContainer = ApColors.NavyDeep,
    secondary = ApColors.Gold, onSecondary = Color(0xFF2B1D00), secondaryContainer = ApColors.GoldSoft, onSecondaryContainer = Color(0xFF3B2800),
    background = ApColors.Ivory, onBackground = Color(0xFF1B1D22), surface = Color.White, onSurface = Color(0xFF1B1D22),
    surfaceVariant = Color(0xFFEDEAE2), onSurfaceVariant = Color(0xFF55585F), outline = Color(0xFFC9C5BA),
    error = ApColors.Brick, errorContainer = Color(0xFFFADAD5), onErrorContainer = Color(0xFF5C1109),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9CC1F5), onPrimary = Color(0xFF062447), primaryContainer = Color(0xFF1B4A82), onPrimaryContainer = Color(0xFFDCE7F7),
    secondary = Color(0xFFE3B766), onSecondary = Color(0xFF2B1D00), secondaryContainer = Color(0xFF4A3510), onSecondaryContainer = Color(0xFFF3E6CC),
    background = Color(0xFF0F131A), onBackground = Color(0xFFE6E4DE), surface = Color(0xFF1A1F28), onSurface = Color(0xFFE6E4DE),
    surfaceVariant = Color(0xFF272D38), onSurfaceVariant = Color(0xFFB4B7BE), outline = Color(0xFF454B57),
    error = Color(0xFFF0897E), errorContainer = Color(0xFF5C1109), onErrorContainer = Color(0xFFFADAD5),
)

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: Int) = Font(R.font.jakarta, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Jakarta = FontFamily(jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800))

private fun ts(size: Int, weight: Int, line: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = Jakarta, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp)

private val ApTypography = Typography(
    displaySmall = ts(32, 800, 38, -0.5), headlineLarge = ts(28, 800, 34, -0.3), headlineMedium = ts(24, 700, 30, -0.2),
    headlineSmall = ts(20, 700, 26), titleLarge = ts(20, 700, 26), titleMedium = ts(16, 600, 22, 0.1), titleSmall = ts(14, 600, 20, 0.1),
    bodyLarge = ts(16, 400, 24), bodyMedium = ts(14, 400, 21), bodySmall = ts(12, 400, 17),
    labelLarge = ts(14, 600, 20, 0.1), labelMedium = ts(12, 600, 16, 0.3), labelSmall = ts(11, 600, 14, 0.4),
)

private val ApShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun isDark(themeMode: Int) = when (themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

@Composable
fun ApTheme(themeMode: Int, largeText: Boolean, content: @Composable () -> Unit) {
    val dark = isDark(themeMode)
    val d = LocalDensity.current
    val extra = if (dark) ApExtra(Color(0xFF6FCF9B), Color(0xFFF2B655), Color(0xFFF0897E), Color(0xFFE3B766), Color(0xFF4A3510), Color(0xFF8AB4F8), Color(0xFF4A6FA5))
    else ApExtra(ApColors.Sage, ApColors.Amber, ApColors.Brick, ApColors.Gold, ApColors.GoldSoft, Color(0xFF1A73E8), Color(0xFF8AB4F8))
    CompositionLocalProvider(
        LocalDensity provides Density(d.density, if (largeText) maxOf(d.fontScale, 1.25f) else d.fontScale),
        LocalApExtra provides extra,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = ApTypography, shapes = ApShapes, content = content)
    }
}
