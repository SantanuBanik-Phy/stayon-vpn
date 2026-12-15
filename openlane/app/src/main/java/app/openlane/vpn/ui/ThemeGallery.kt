package app.openlane.vpn.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.ThemeStyle
import app.openlane.vpn.ui.theme.Palette
import app.openlane.vpn.ui.theme.Palettes

/** A grid of live theme previews. Tapping one applies it straight away. */
@Composable
fun ThemeGallery(modifier: Modifier = Modifier, columns: Int = 3) {
    val current by Settings.style.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeStyle.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { style ->
                    ThemeSwatch(style, selected = style == current, modifier = Modifier.weight(1f)) { Settings.setStyle(style) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ThemeSwatch(style: ThemeStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1f else 0.96f, label = "swatch")
    val shape = RoundedCornerShape(18.dp)
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier.scale(scale).clip(shape).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.82f).clip(shape)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) primary else Color.White.copy(alpha = 0.18f), shape),
        ) {
            if (style == ThemeStyle.SYSTEM) {
                Row(Modifier.fillMaxSize()) {
                    MiniPreview(Palettes.getValue(ThemeStyle.AURORA), Modifier.weight(1f).fillMaxSize())
                    MiniPreview(Palettes.getValue(ThemeStyle.FROST), Modifier.weight(1f).fillMaxSize())
                }
                Icon(Icons.Rounded.Contrast, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(26.dp))
            } else {
                MiniPreview(Palettes.getValue(style), Modifier.fillMaxSize())
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            style.label, textAlign = TextAlign.Center, maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A tiny drawing of the theme: backdrop, two glows, a power orb and a glass card. */
@Composable
private fun MiniPreview(p: Palette, modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(p.base))
        val w = size.width
        val h = size.height
        fun glow(color: Color, x: Float, y: Float, r: Float) {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = p.glowAlpha), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
        }
        glow(p.glow[0], w * 0.5f, h * 0.2f, w * 0.75f)
        glow(p.glow[1], w * 0.05f, h * 0.65f, w * 0.6f)
        glow(p.glow[2], w * 0.95f, h * 0.85f, w * 0.55f)
        // power orb
        drawCircle(Brush.linearGradient(p.gradient, Offset(w * 0.3f, h * 0.2f), Offset(w * 0.7f, h * 0.55f)), w * 0.2f, Offset(w * 0.5f, h * 0.38f))
        // glass card
        val glassFill = if (p.dark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.75f)
        drawRoundRect(glassFill, Offset(w * 0.12f, h * 0.68f), androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.16f),
            androidx.compose.ui.geometry.CornerRadius(w * 0.06f))
        drawRoundRect(p.accent, Offset(w * 0.2f, h * 0.74f), androidx.compose.ui.geometry.Size(w * 0.3f, h * 0.04f),
            androidx.compose.ui.geometry.CornerRadius(h * 0.02f))
    }
}
