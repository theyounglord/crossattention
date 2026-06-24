package com.topicsync.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topicsync.ui.theme.*

@Composable
fun Eyebrow(text: String, color: Color = Accent) =
    Text(text.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 11.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, color = color)

@Composable
fun MonoLabel(text: String, color: Color = Faint) =
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)

@Composable
fun Pill(text: String, fg: Color, bg: Color) {
    Box(Modifier.clip(RoundedCornerShape(99.dp)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text(text.uppercase(), color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, letterSpacing = 0.4.sp)
    }
}

@Composable fun PriorityPill(p: String) = when (p) {
    "crit" -> Pill("crit", Color.White, Crit)
    "high" -> Pill("high", Color.White, High)
    else -> Pill("med", Color.White, Med)
}

@Composable fun TagPill(t: String) = Pill(t, Muted, Line2)

@Composable
fun ProgressMeter(answered: Int, total: Int, modifier: Modifier = Modifier) {
    val frac = if (total == 0) 0f else answered.toFloat() / total
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(99.dp))
            .background(Color(0xFFE2E8F0)).border(1.dp, Color(0xFFDBE2EA), RoundedCornerShape(99.dp))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(99.dp))
                .background(Brush.horizontalGradient(listOf(Accent, Teal))))
        }
        Spacer(Modifier.width(10.dp))
        Text("$answered/$total", fontFamily = FontFamily.Monospace, fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun ScreenHeader(eyebrow: String, title: String, sub: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(eyebrow)
                Spacer(Modifier.height(2.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            trailing?.invoke()
        }
    }
}

/** White card, 13dp radius, hairline border, soft shadow — the HTML .sec look. */
@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 1.dp) {
        Column(Modifier.padding(15.dp), content = content)
    }
}

/** Same card but with a 5px colored left rail (the HTML category accent). */
@Composable
fun SectionCard(accent: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 1.dp) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(15.dp), content = content)
        }
    }
}

@Composable fun CenterMessage(text: String) =
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium)
    }

/** Deterministic accent color per entity id, matching the HTML's per-category rails. */
fun accentFor(id: String): Color {
    val palette = listOf(Accent, Teal, Color(0xFFB45309), Color(0xFFBE123C), Color(0xFF7C3AED), Color(0xFF0891B2))
    val h = (id.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[h]
}
