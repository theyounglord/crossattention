package com.topicsync.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Indigo = Color(0xFF4338CA)
val Teal = Color(0xFF0D9488)
val Amber = Color(0xFFB45309)
val Danger = Color(0xFFDC2626)
val Ink = Color(0xFF0F172A)
val Slate = Color(0xFF64748B)
val Decided = Color(0xFF15803D)

private val Light = lightColorScheme(
    primary = Indigo, onPrimary = Color.White,
    secondary = Teal, onSecondary = Color.White,
    tertiary = Amber, error = Danger,
    background = Color(0xFFF5F7FA), onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFEEF2F7), onSurfaceVariant = Slate,
    outline = Color(0xFFE4E8EF)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF818CF8), onPrimary = Color(0xFF0B1020),
    secondary = Color(0xFF2DD4BF), onSecondary = Color(0xFF06201C),
    tertiary = Color(0xFFFBBF24), error = Color(0xFFF87171),
    background = Color(0xFF0B1220), onBackground = Color(0xFFE5E9F0),
    surface = Color(0xFF111827), onSurface = Color(0xFFE5E9F0),
    surfaceVariant = Color(0xFF1B2435), onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155)
)

private val AppType = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
)

@Composable
fun TopicSyncTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppType, content = content)
}
