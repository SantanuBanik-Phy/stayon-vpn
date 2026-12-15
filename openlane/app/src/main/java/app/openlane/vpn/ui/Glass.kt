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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.openlane.vpn.ui.theme.Azure
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.ui.theme.Mint
import app.openlane.vpn.ui.theme.Violet
import app.openlane.vpn.ui.theme.isDarkUi
import app.openlane.vpn.vpn.Phase
import kotlin.math.cos
import kotlin.math.sin

/** Frosted-glass surface: translucent fill, light edge, soft shadow. Looks best over [AuroraBackground]. */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), strong: Boolean = false): Modifier {
    val dark = isDarkUi()
    val fill = if (dark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) 0.16f else 0.11f), Color.White.copy(alpha = if (strong) 0.08f else 0.045f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) 0.92f else 0.78f), Color.White.copy(alpha = if (strong) 0.75f else 0.56f)))
    }
    val edge = if (dark) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f)))
    } else {
        Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.55f), Color(0xFFDDE3FF)))
    }
    return this
        .shadow(if (dark) 0.dp else 10.dp, shape, ambientColor = Color(0x223557D6), spotColor = Color(0x223557D6))
        .clip(shape)
        .background(fill)
        .border(1.dp, edge, shape)
}

/** The colourful, slowly drifting backdrop behind every screen. Its main colour follows the VPN state. */
@Composable
fun AuroraBackground(phase: Phase, modifier: Modifier = Modifier) {
    val dark = isDarkUi()
    val lead by animateColorAsState(
        when (phase) {
            Phase.CONNECTED -> Mint
            Phase.CONNECTING, Phase.RECONNECTING -> Amber
            Phase.FAILED -> Coral
            Phase.PAUSED -> Azure
            Phase.IDLE -> Violet
        }, tween(1200), label = "aurora",
    )
    val inf = rememberInfiniteTransition(label = "aurora")
    val t by inf.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(22_000, easing = LinearEasing)), label = "drift")
    val breathe by inf.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(5_000), RepeatMode.Reverse), label = "breathe")
    val base = if (dark) listOf(Color(0xFF050817), Color(0xFF0A0F2C), Color(0xFF120B2E)) else listOf(Color(0xFFEFF3FF), Color(0xFFF4F0FF), Color(0xFFEAF7FF))
    val a = if (dark) 0.55f else 0.38f

    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(base))
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val c = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.35f), Color.Transparent), c, r), r, c)
        }
        blob(lead, w * (0.5f + 0.18f * cos(t)), h * (0.22f + 0.05f * sin(t * 2)), w * 0.85f * breathe, a)
        blob(Azure, w * (0.05f + 0.12f * sin(t)), h * (0.55f + 0.08f * cos(t)), w * 0.75f, a * 0.8f)
        blob(Color(0xFFFF4FA3), w * (0.95f - 0.1f * cos(t)), h * (0.68f + 0.06f * sin(t)), w * 0.6f, a * 0.55f)
        blob(Violet, w * (0.7f + 0.1f * sin(t * 1.5f)), h * (0.95f - 0.05f * cos(t)), w * 0.8f, a * 0.7f)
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
                val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(22.dp))
                        .then(if (on) Modifier.background(Brush.linearGradient(listOf(Mint.copy(alpha = 0.22f), Azure.copy(alpha = 0.22f)))) else Modifier)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(item.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    Text(item.label, color = tint, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium))
                }
            }
        }
    }
}
