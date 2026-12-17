package app.openlane.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.data.Settings
import app.openlane.vpn.ui.theme.isDarkUi
import app.openlane.vpn.vpn.Phase
import kotlin.math.cos
import kotlin.math.sin

/**
 * Frosted-glass surface: translucent fill, light edge, soft shadow. Looks best over [AuroraBackground].
 * Settings can make it more solid (transparency slider) or turn glass off for plain solid cards.
 */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), strong: Boolean = false): Modifier {
    val dark = isDarkUi()
    val on by Settings.glassOn.collectAsState()
    val opacity by Settings.glassOpacity.collectAsState()
    val solid = if (strong) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer
    // The Plain theme always uses clean solid cards with a hairline edge.
    val plain = LocalPalette.current.style == app.openlane.vpn.data.ThemeStyle.PLAIN
    if (plain && !dark) {
        return this
            .shadow(4.dp, shape, ambientColor = Color(0x1A0B1220), spotColor = Color(0x1A0B1220))
            .clip(shape)
            .background(if (strong) Color(0xFFF5F7FA) else Color.White)
            .border(1.dp, Color(0xFFE6E8EE), shape)
    }
    if (!on || plain) {
        return this
            .shadow(if (dark) 0.dp else 6.dp, shape, ambientColor = Color(0x223557D6), spotColor = Color(0x223557D6))
            .clip(shape)
            .background(solid)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), shape)
    }
    val fill = if (dark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) 0.16f else 0.11f), Color.White.copy(alpha = if (strong) 0.08f else 0.045f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) 0.92f else 0.78f), Color.White.copy(alpha = if (strong) 0.75f else 0.56f)))
    }
    val jade = LocalPalette.current.style == app.openlane.vpn.data.ThemeStyle.JADE
    val edge = when {
        dark && jade -> Brush.linearGradient(listOf(Color(0x80B8FFE0), Color.White.copy(alpha = 0.05f), Color(0x4D3DFFB0)))
        dark -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f)))
        jade -> Brush.linearGradient(listOf(Color.White, Color(0xFFC9F7E3), Color.White, Color(0xFFA7F3D0)))
        else -> Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.55f), Color(0xFFDDE3FF)))
    }
    val shade = if (jade) Color(0x2610B981) else Color(0x223557D6)
    return this
        .shadow(if (dark) 0.dp else 10.dp, shape, ambientColor = shade, spotColor = shade)
        .clip(shape)
        .then(if (opacity > 0.01f) Modifier.background(solid.copy(alpha = (opacity * 0.95f).coerceIn(0f, 0.95f))) else Modifier)
        .background(fill)
        .border(1.dp, edge, shape)
}

/** The colourful, slowly drifting backdrop behind every screen. Colours come from the theme; the main glow follows the VPN state. */
@Composable
fun AuroraBackground(phase: Phase, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val lead by animateColorAsState(
        when (phase) {
            Phase.CONNECTED -> p.accent
            Phase.CONNECTING, Phase.RECONNECTING -> Amber
            Phase.PAUSED -> p.accent2
            Phase.FAILED, Phase.IDLE -> p.glow[0]
        }, tween(1200), label = "aurora",
    )
    val g1 by animateColorAsState(p.glow[1], tween(900), label = "g1")
    val g2 by animateColorAsState(p.glow[2], tween(900), label = "g2")
    val g3 by animateColorAsState(p.glow[3], tween(900), label = "g3")
    val b0 by animateColorAsState(p.base[0], tween(700), label = "b0")
    val b1 by animateColorAsState(p.base[1], tween(700), label = "b1")
    val b2 by animateColorAsState(p.base[2], tween(700), label = "b2")
    val motion by Settings.motion.collectAsState()
    val tState: State<Float>
    val breatheState: State<Float>
    if (motion) {
        val inf = rememberInfiniteTransition(label = "aurora")
        tState = inf.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(22_000, easing = LinearEasing)), label = "drift")
        breatheState = inf.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(5_000), RepeatMode.Reverse), label = "breathe")
    } else {
        tState = remember { mutableFloatStateOf(0.9f) }
        breatheState = remember { mutableFloatStateOf(1f) }
    }
    val a = p.glowAlpha
    val jade = p.style == app.openlane.vpn.data.ThemeStyle.JADE
    val sparkState: State<Float> = if (motion && jade) {
        rememberInfiniteTransition(label = "jade").animateFloat(0f, 1f, infiniteRepeatable(tween(36_000, easing = LinearEasing)), label = "spark")
    } else remember { mutableFloatStateOf(0.3f) }

    Canvas(modifier.fillMaxSize()) {
        val t = tState.value
        val breathe = breatheState.value
        drawRect(Brush.verticalGradient(listOf(b0, b1, b2)))
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val c = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.35f), Color.Transparent), c, r), r, c)
        }
        blob(lead, w * (0.5f + 0.18f * cos(t)), h * (0.22f + 0.05f * sin(t * 2)), w * 0.85f * breathe, a)
        blob(g1, w * (0.05f + 0.12f * sin(t)), h * (0.55f + 0.08f * cos(t)), w * 0.75f, a * 0.8f)
        blob(g2, w * (0.95f - 0.1f * cos(t)), h * (0.68f + 0.06f * sin(t)), w * 0.6f, a * 0.55f)
        blob(g3, w * (0.7f + 0.1f * sin(t * 1.5f)), h * (0.95f - 0.05f * cos(t)), w * 0.8f, a * 0.7f)
        if (jade) drawJadeSilk(t, sparkState.value, p.dark)
    }
}

data class NavItem(val route: String, val label: String, val icon: ImageVector)

/** Floating glass tab bar. */
@Composable
fun GlassNavBar(items: List<NavItem>, selected: String, onSelect: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(66.dp).glass(RoundedCornerShape(28.dp), strong = true).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val on = item.route == selected
                val pal = LocalPalette.current
                val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(22.dp))
                        .then(if (on) Modifier.background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.24f), pal.accent2.copy(alpha = 0.24f)))) else Modifier)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(item.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val bar by androidx.compose.animation.core.animateDpAsState(if (on) 18.dp else 0.dp, label = "bar")
                    Box(Modifier.width(bar).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Brush.horizontalGradient(pal.gradient)))
                    Spacer(Modifier.height(4.dp))
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    Text(item.label, color = tint, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium))
                }
            }
        }
    }
}

/**
 * Jade's signature effect: ribbons of white and mint light that drift slowly across the screen like silk,
 * with a few tiny sparkles floating up. Gentle enough to sit behind text.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawJadeSilk(t: Float, spark: Float, dark: Boolean) {
    val w = size.width
    val h = size.height
    val white = Color.White
    val mint = Color(0xFF6EE7B7)
    val ribbons = listOf(
        // centre (0..1 of height), thickness, wave height, speed, colour, alpha
        floatArrayOf(0.30f, 0.07f, 0.045f, 1f), floatArrayOf(0.48f, 0.05f, 0.06f, -0.7f), floatArrayOf(0.74f, 0.09f, 0.04f, 0.5f),
    )
    ribbons.forEachIndexed { i, r ->
        val cy = h * r[0]
        val thick = h * r[1]
        val amp = h * r[2]
        val ph = t * r[3] + i * 1.7f
        val top = androidx.compose.ui.graphics.Path()
        val steps = 28
        for (k in 0..steps) {
            val x = w * k / steps
            val y = cy + amp * sin(x / w * 2.4f * Math.PI.toFloat() + ph) - thick / 2 * (0.6f + 0.4f * cos(x / w * 3f + ph))
            if (k == 0) top.moveTo(x, y) else top.lineTo(x, y)
        }
        for (k in steps downTo 0) {
            val x = w * k / steps
            val y = cy + amp * sin(x / w * 2.4f * Math.PI.toFloat() + ph + 0.35f) + thick / 2 * (0.6f + 0.4f * sin(x / w * 2.2f + ph))
            top.lineTo(x, y)
        }
        top.close()
        val c = if (i % 2 == 0) white else mint
        val alpha = if (dark) 0.07f + 0.03f * i else 0.42f - 0.08f * i
        drawPath(top, Brush.horizontalGradient(listOf(Color.Transparent, c.copy(alpha = alpha), c.copy(alpha = alpha * 0.6f), Color.Transparent)))
    }
    // Sparkles: fixed columns, rising slowly and twinkling.
    for (k in 0 until 16) {
        val seed = (k * 0.618034f) % 1f
        val x = w * ((seed * 7.31f) % 1f)
        val y = h * (1.05f - ((spark + seed) % 1f) * 1.1f)
        val tw = 0.5f + 0.5f * sin(spark * 40f + k * 2.1f)
        val r = (1.2f + 1.8f * seed) * density
        val col = if (dark) Color(0xFFD7FFEE) else Color(0xFF34D399)
        drawCircle(col.copy(alpha = (if (dark) 0.55f else 0.45f) * tw), r, Offset(x, y))
    }
}
