package com.reverfyx.wave.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign

val WaveBg = Color(0xFF05070D)
val WaveDeep = Color(0xFF02040A)
val WaveSurface = Color(0xFF0D1422)
val WaveSurfaceHi = Color(0xFF141D2E)
val WavePrimary = Color(0xFF35E0C0)
val WaveAccent = Color(0xFF5B8CFF)
val WaveViolet = Color(0xFF8A6BFF)
val WaveText = Color(0xFFEAF1FB)
val WaveMuted = Color(0xFF8FA0B8)
val WaveDanger = Color(0xFFFF6B7A)

private val WaveColors = darkColorScheme(
    primary = WavePrimary,
    onPrimary = Color(0xFF04120F),
    secondary = WaveAccent,
    onSecondary = Color.White,
    tertiary = WaveViolet,
    background = WaveBg,
    onBackground = WaveText,
    surface = WaveSurface,
    onSurface = WaveText,
    surfaceVariant = WaveSurfaceHi,
    onSurfaceVariant = WaveMuted,
    error = WaveDanger,
)

@Composable
fun WaveTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WaveColors, typography = Typography(), content = content)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = WaveSurface.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun GradientButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(WavePrimary, WaveAccent))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF1A2433), Color(0xFF1A2433)))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (enabled) Color(0xFF04120F) else WaveMuted, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                color = if (enabled) Color(0xFF04120F) else WaveMuted,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
            )
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = WaveMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.4.sp,
    )
}

@Composable
fun TypeBadge(text: String, color: Color = WavePrimary) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text.uppercase(),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun Avatar(name: String, size: Dp = 40.dp) {
    val initial = name.trim().take(1).uppercase().ifEmpty { "?" }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(WaveViolet, WaveAccent))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(18.dp),
        color = WaveSurfaceHi.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, color = WaveMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(value, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text = text,
        color = WaveMuted,
        fontSize = 13.sp,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

@Composable
fun PillButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) WavePrimary.copy(alpha = 0.16f) else WaveSurfaceHi,
        border = BorderStroke(1.dp, if (selected) WavePrimary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.05f)),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text,
            color = if (selected) WavePrimary else WaveMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun KeyValueRow(title: String, subtitle: String? = null, value: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = WaveMuted, fontSize = 12.sp)
            }
        }
        if (value != null) {
            Text(value, color = WaveMuted, fontSize = 13.sp)
        }
    }
}

@Composable
fun WaveBackground(content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "bg")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
        label = "shift",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1B2B), WaveBg, WaveDeep))),
    ) {
        Box(
            Modifier
                .size(560.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(WavePrimary.copy(alpha = 0.11f + 0.05f * shift), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(120f + 80f * shift, 40f),
                        radius = 760f,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(WaveAccent.copy(alpha = 0.10f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(900f, 1500f),
                        radius = 900f,
                    ),
                ),
        )
        content()
    }
}

@Composable
fun ThemedSurface(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) { content() }
}
