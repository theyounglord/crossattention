package com.topicsync.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Palette lifted from the discovery-questions HTML tool.
val Ink = Color(0xFF0F172A)
val Muted = Color(0xFF64748B)
val Faint = Color(0xFF94A3B8)
val Paper = Color(0xFFF5F7FA)
val CardBg = Color(0xFFFFFFFF)
val Line = Color(0xFFE4E8EF)
val Line2 = Color(0xFFEEF2F7)
val Accent = Color(0xFF1D4ED8)   // royal blue — eyebrows, links, progress start
val Teal = Color(0xFF0D9488)     // progress end / secondary
val Crit = Color(0xFFDC2626)
val High = Color(0xFFB45309)
val Med = Color(0xFF0D9488)
val Decided = Color(0xFF15803D)
val DecidedBg = Color(0xFFEAFAF1)

private val Light = lightColorScheme(
    primary = Ink, onPrimary = Color.White,            // .btn.primary = ink
    secondary = Teal, onSecondary = Color.White,
    tertiary = Accent, onTertiary = Color.White,
    error = Crit, onError = Color.White,
    background = Paper, onBackground = Ink,
    surface = CardBg, onSurface = Ink,
    surfaceVariant = Line2, onSurfaceVariant = Muted,
    outline = Line, outlineVariant = Line2
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE2E8F0), onPrimary = Color(0xFF0B1220),
    secondary = Color(0xFF2DD4BF), onSecondary = Color(0xFF06201C),
    tertiary = Color(0xFF93B4FF), onTertiary = Color(0xFF0B1220),
    background = Color(0xFF0B1220), onBackground = Color(0xFFE5E9F0),
    surface = Color(0xFF111827), onSurface = Color(0xFFE5E9F0),
    surfaceVariant = Color(0xFF1B2435), onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155), outlineVariant = Color(0xFF273449)
)

private val Mono = FontFamily.Monospace

private val AppType = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = (-0.01).em),
    titleLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.01).em),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.5.sp, letterSpacing = (-0.01).em),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp)
)

@Composable
fun TopicSyncTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppType, content = content)
}
