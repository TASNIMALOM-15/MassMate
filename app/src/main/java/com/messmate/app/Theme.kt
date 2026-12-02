package com.messmate.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Flow-এর ডিজাইন সিস্টেম (hydraTurquoise থিম) — MessMate-এর জন্য পোর্ট করা।

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

/** Flow-এর income/expense/semi রঙ; যেমন: FlowColors.current.income */
data class FlowCustomColors(val income: Color, val expense: Color, val semi: Color)

val LocalFlowColors = staticCompositionLocalOf {
    FlowCustomColors(Color(0xFF00A650), Color(0xFFE60000), Color(0xFF6A666D))
}

private val LightScheme = lightColorScheme(
    primary = Color(0xFF007B73), onPrimary = Color(0xFFF5F6FA),
    secondary = Color(0xFFCCFFFB), onSecondary = Color(0xFF004F3D),
    secondaryContainer = Color(0xFFCCFFFB), onSecondaryContainer = Color(0xFF004F3D),
    background = Color(0xFFF5F6FA), onBackground = Color(0xFF111111),
    surface = Color(0xFFF5F6FA), onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFCCFFFB), onSurfaceVariant = Color(0xFF6A666D),
    surfaceContainer = Color(0xFFCCFFFB), surfaceContainerHigh = Color(0xFFCCFFFB),
    surfaceContainerHighest = Color(0xFFCCFFFB), surfaceContainerLow = Color(0xFFE6FFFD),
    surfaceContainerLowest = Color(0xFFF5F6FA),
    outline = Color(0xFF6A666D), outlineVariant = Color(0x33007B73),
    error = Color(0xFFE60000),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFC0FFF9), onPrimary = Color(0xFF141414),
    secondary = Color(0xFF050505), onSecondary = Color(0xFFF5F6FA),
    secondaryContainer = Color(0xFF1A1A1D), onSecondaryContainer = Color(0xFFF5F6FA),
    background = Color(0xFF0E0E10), onBackground = Color(0xFFF5F6FA),
    surface = Color(0xFF0E0E10), onSurface = Color(0xFFF5F6FA),
    surfaceVariant = Color(0xFF050505), onSurfaceVariant = Color(0xFF97919B),
    surfaceContainer = Color(0xFF050505), surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = Color(0xFF2A2A2A), surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainerLowest = Color(0xFF000000),
    outline = Color(0xFF97919B), outlineVariant = Color(0x33C0FFF9),
    error = Color(0xFFFF3B3B),
)

private fun t(size: Int, w: FontWeight) =
    TextStyle(fontFamily = Poppins, fontSize = size.sp, fontWeight = w, lineHeight = (size * 1.4f).sp)

// Flow-এর text_theme.dart-এর হুবহু মাপ
private val FlowTypography = Typography(
    displayLarge = t(48, FontWeight.Medium), displayMedium = t(36, FontWeight.Medium),
    displaySmall = t(24, FontWeight.Medium),
    headlineLarge = t(26, FontWeight.Bold), headlineMedium = t(22, FontWeight.Bold),
    headlineSmall = t(18, FontWeight.Bold),
    titleLarge = t(24, FontWeight.Medium), titleMedium = t(20, FontWeight.Medium),
    titleSmall = t(16, FontWeight.Medium),
    bodyLarge = t(16, FontWeight.Normal), bodyMedium = t(13, FontWeight.Normal),
    bodySmall = t(10, FontWeight.Normal),
    labelLarge = t(14, FontWeight.Normal), labelMedium = t(12, FontWeight.Normal),
    labelSmall = t(10, FontWeight.Normal),
)

private val FlowShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
)

@Composable
fun FlowTheme(content: @Composable () -> Unit) {
    val dark = when (Prefs.themeMode) { 1 -> false; 2, 3 -> true; else -> isSystemInDarkTheme() }
    val a = ACCENTS[Prefs.accent]
    val custom = if (dark) FlowCustomColors(Color(0xFF00E676), Color(0xFFFF3B3B), Color(0xFF97919B))
    else FlowCustomColors(Color(0xFF00A650), Color(0xFFE60000), Color(0xFF6A666D))
    CompositionLocalProvider(LocalFlowColors provides custom) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme.copy(primary = a.dp, outlineVariant = a.dp.copy(alpha = 0.2f)).let {
                if (Prefs.themeMode != 3) it else it.copy(
                    background = Color.Black, surface = Color.Black, surfaceVariant = Color(0xFF050505),
                    secondaryContainer = Color(0xFF050505), surfaceContainer = Color.Black, surfaceContainerLow = Color.Black,
                    surfaceContainerHigh = Color(0xFF050505), surfaceContainerHighest = Color(0xFF0A0A0A))
            }
            else LightScheme.copy(primary = a.lp, secondary = a.tint, secondaryContainer = a.tint, onSecondaryContainer = a.onTint,
                surfaceVariant = a.tint, surfaceContainer = a.tint, surfaceContainerHigh = a.tint, surfaceContainerHighest = a.tint,
                surfaceContainerLow = a.tint.copy(alpha = 0.5f), outlineVariant = a.lp.copy(alpha = 0.2f)),
            typography = scaled(FlowTypography, Prefs.fontScale), shapes = FlowShapes, content = content,
        )
    }
}

/** সাদা লেখার নিচের গ্রেডিয়েন্টের জন্য: ডার্কে হালকা অ্যাকসেন্টকে গাঢ় করা হয়, লাইটে যেমন আছে। */
@Composable
fun onWhiteTone(): Color {
    val p = MaterialTheme.colorScheme.primary
    return if (MaterialTheme.colorScheme.background.red < 0.5f) androidx.compose.ui.graphics.lerp(p, Color.Black, 0.6f) else p
}

private fun scaled(t: Typography, f: Float): Typography {
    if (f == 1f) return t
    fun TextStyle.s() = copy(fontSize = fontSize * f, lineHeight = lineHeight * f)
    return t.copy(displayLarge = t.displayLarge.s(), displayMedium = t.displayMedium.s(), displaySmall = t.displaySmall.s(),
        headlineLarge = t.headlineLarge.s(), headlineMedium = t.headlineMedium.s(), headlineSmall = t.headlineSmall.s(),
        titleLarge = t.titleLarge.s(), titleMedium = t.titleMedium.s(), titleSmall = t.titleSmall.s(),
        bodyLarge = t.bodyLarge.s(), bodyMedium = t.bodyMedium.s(), bodySmall = t.bodySmall.s(),
        labelLarge = t.labelLarge.s(), labelMedium = t.labelMedium.s(), labelSmall = t.labelSmall.s())
}
