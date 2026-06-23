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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topicsync.ui.theme.*

@Composable fun MonoLabel(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)

@Composable fun Pill(text: String, fg: Color, bg: Color) {
    Box(Modifier.clip(RoundedCornerShape(99.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, color = fg, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable fun PriorityPill(p: String) = when (p) {
    "crit" -> Pill("crit", Color(0xFFB91C1C), Color(0xFFFEE2E2))
    "high" -> Pill("high", Color(0xFF92600A), Color(0xFFFEF3C7))
    else -> Pill("med", Color(0xFF0F766E), Color(0xFFCCFBF1))
}

@Composable fun TagPill(t: String) = when (t) {
    "asked" -> Pill("asked", Slate, Color(0xFFEEF2F7))
    "new" -> Pill("new", Color(0xFF4338CA), Color(0xFFE0E7FF))
    else -> Pill(t, Color(0xFF475569), Color(0xFFF1F5F9))
}

@Composable fun ProgressMeter(answered: Int, total: Int, modifier: Modifier = Modifier) {
    val frac = if (total == 0) 0f else answered.toFloat() / total
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(99.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(99.dp)).background(MaterialTheme.colorScheme.primary))
        }
        Spacer(Modifier.width(10.dp))
        MonoLabel("$answered/$total", MaterialTheme.colorScheme.onSurface)
    }
}

@Composable fun ScreenHeader(eyebrow: String, title: String, sub: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(16.dp, 14.dp, 16.dp, 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MonoLabel(eyebrow.uppercase(), MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.invoke()
        }
    }
}

@Composable fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable fun CenterMessage(text: String) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
