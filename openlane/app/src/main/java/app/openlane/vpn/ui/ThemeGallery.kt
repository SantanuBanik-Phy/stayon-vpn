package app.openlane.vpn.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import app.openlane.vpn.ui.theme.ThemeChoices
import app.openlane.vpn.ui.theme.palette
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.data.Appearance
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.ui.graphics.vector.ImageVector

/** Dark, light or follow the phone: one compact segmented switch. */
@Composable
fun AppearancePicker(modifier: Modifier = Modifier) {
    val current by Settings.appearance.collectAsState()
    val pal = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        modifier.fillMaxWidth().height(44.dp).clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
            Triple(Appearance.LIGHT, Icons.Rounded.LightMode, "Light"),
            Triple(Appearance.DARK, Icons.Rounded.DarkMode, "Dark"),
            Triple(Appearance.SYSTEM, Icons.Rounded.BrightnessAuto, "Auto"),
        ).forEach { (a, icon, label) ->
            val on = a == current
            Row(
                Modifier.weight(1f).fillMaxSize().clip(shape)
                    .then(if (on) Modifier.background(Brush.linearGradient(pal.gradient.map { it.copy(alpha = 0.85f) })) else Modifier)
                    .clickable { Settings.setAppearance(a) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                Icon(icon, null, tint = if (!on && a == Appearance.LIGHT) Color(0xFFF59E0B) else fg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = fg)
            }
        }
    }
}

/** Small round colour swatches, five to a row, in the current dark or light look. Tapping one applies it straight away. */
@Composable
fun ThemeGallery(modifier: Modifier = Modifier, columns: Int = 5) {
    val current by Settings.style.collectAsState()
    val dark = LocalPalette.current.dark
    val appearance by Settings.appearance.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The signature look: green and white, with drifting silk light.
        JadeButton(current == ThemeStyle.JADE) { Settings.setStyle(ThemeStyle.JADE); Settings.setAppearance(Appearance.LIGHT) }
        // One-tap plain looks: pure white or plain dark, no colour glow.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlainButton(Modifier.weight(1f), "Plain white", Color.White, Color(0xFF12152B),
                current == ThemeStyle.PLAIN && appearance == Appearance.LIGHT) {
                Settings.setStyle(ThemeStyle.PLAIN); Settings.setAppearance(Appearance.LIGHT)
            }
            PlainButton(Modifier.weight(1f), "Plain dark", Color(0xFF0F1014), Color.White,
                current == ThemeStyle.PLAIN && appearance == Appearance.DARK) {
                Settings.setStyle(ThemeStyle.PLAIN); Settings.setAppearance(Appearance.DARK)
            }
        }
        ThemeChoices.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { style ->
                    ThemeSwatch(style, dark, selected = style == current, modifier = Modifier.weight(1f)) { Settings.setStyle(style) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ThemeSwatch(style: ThemeStyle, dark: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1f else 0.92f, label = "swatch")
    val primary = MaterialTheme.colorScheme.primary
    val p = palette(style, dark)
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(46.dp).scale(scale), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val c = Offset(r, r)
                drawCircle(Brush.verticalGradient(p.base), r, c)
                drawCircle(Brush.radialGradient(listOf(p.glow[0].copy(alpha = p.glowAlpha), Color.Transparent), Offset(r, r * 0.5f), r), r, c)
                drawCircle(Brush.linearGradient(p.gradient, Offset(r * 0.5f, r * 0.5f), Offset(r * 1.5f, r * 1.5f)), r * 0.48f, c)
                drawCircle(Color.White.copy(alpha = 0.35f), r * 0.16f, Offset(r * 0.82f, r * 0.8f))
            }
            Box(
                Modifier.fillMaxSize().border(if (selected) 2.5.dp else 1.dp, if (selected) primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape).background(primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(11.dp)) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            style.label, textAlign = TextAlign.Center, maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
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


@Composable
private fun PlainButton(modifier: Modifier, label: String, bg: Color, fg: Color, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.height(44.dp).clip(shape).background(bg)
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0x33808080), shape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** Big featured button for the Jade theme: a white-to-mint card with light gliding across it. */
@Composable
private fun JadeButton(selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "jadeBtn")
    val x by inf.animateFloat(-0.4f, 1.4f, androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween(2600, easing = androidx.compose.animation.core.LinearEasing)), label = "sheen")
    Box(
        Modifier.fillMaxWidth().height(56.dp).clip(shape)
            .background(Brush.linearGradient(listOf(Color.White, Color(0xFFD7FBEA), Color(0xFF6EE7B7), Color(0xFF10B981))))
            .border(if (selected) 2.5.dp else 1.dp, if (selected) Color(0xFF047857) else Color(0x5534D399), shape)
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * x
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                Offset(cx - size.height * 1.5f, 0f), Offset(cx + size.height * 1.5f, size.height)))
            for (k in 0 until 7) {
                val px = size.width * (0.08f + k * 0.13f)
                val py = size.height * (0.25f + 0.5f * ((k * 0.37f) % 1f))
                drawCircle(Color.White.copy(alpha = 0.7f), 1.6.dp.toPx(), Offset(px, py))
            }
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF34D399), Color(0xFF047857)))),
                contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Jade", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color(0xFF064E3B))
                Text("Green and white, with drifting silk light", style = MaterialTheme.typography.labelSmall, color = Color(0xFF065F46))
            }
            if (!selected) Text("Try it", style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}
