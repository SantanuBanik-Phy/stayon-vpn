package app.openlane.vpn.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.openlane.vpn.ui.theme.LocalPalette

/**
 * The Openlane logo, drawn live so it follows the theme: an open ring (the "O") whose ends flow into a
 * lane leading to a bright destination. Same shapes as the launcher icon (108-unit grid, centre 54).
 * [glow] makes the destination star pulse gently (used while connected).
 */
@Composable
fun OpenlaneLogo(size: Dp = 36.dp, tile: Boolean = true, glow: Boolean = false, modifier: Modifier = Modifier) {
    val pal = LocalPalette.current
    val pulse by if (glow) rememberInfiniteTransition(label = "logo").animateFloat(
        0.85f, 1.15f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "star",
    ) else androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 108f
        if (tile) {
            drawRoundRect(
                Brush.linearGradient(listOf(Color(0xFF1B2160), Color(0xFF060918)), Offset.Zero, Offset(this.size.width, this.size.height)),
                cornerRadius = CornerRadius(this.size.minDimension * 0.3f),
            )
            drawCircle(Brush.radialGradient(listOf(pal.accent.copy(alpha = 0.32f), Color.Transparent), Offset(54 * u, 46 * u), 34 * u),
                radius = 34 * u, center = Offset(54 * u, 46 * u))
        }
        // When drawn without a tile, zoom in so the mark fills the space.
        val z = if (tile) 1f else 1.45f
        scale(z, pivot = Offset(54 * u, 58 * u)) {
            val lane = Path().apply {
                moveTo(45 * u, 64 * u); cubicTo(43 * u, 72 * u, 39 * u, 80 * u, 34 * u, 88 * u)
                lineTo(74 * u, 88 * u); cubicTo(69 * u, 80 * u, 65 * u, 72 * u, 63 * u, 64 * u); close()
            }
            drawPath(lane, Brush.verticalGradient(listOf(pal.accent2, pal.accent3.copy(alpha = 0f)), 64 * u, 88 * u))
            listOf(Triple(53.4f, 67.5f, 3.2f), Triple(53.2f, 73.5f, 3.8f), Triple(53f, 80f, 4.5f)).forEach { (x, y, h) ->
                val w = (54f - x) * 2
                drawRect(Color.White.copy(alpha = 0.9f), Offset(x * u, y * u), Size(w * u, h * u))
            }
            drawArc(
                Brush.linearGradient(listOf(pal.accent, pal.accent2, pal.accent3), Offset(33 * u, 26 * u), Offset(75 * u, 68 * u)),
                startAngle = 119.3f, sweepAngle = 301.4f, useCenter = false,
                topLeft = Offset(34 * u, 27.2f * u), size = Size(40 * u, 40 * u),
                style = Stroke(width = 7 * u, cap = StrokeCap.Round),
            )
            scale(pulse, pivot = Offset(54 * u, 44.5f * u)) {
                val star = Path().apply {
                    moveTo(54 * u, 37.5f * u)
                    cubicTo(54.8f * u, 42.6f * u, 55.9f * u, 43.7f * u, 61 * u, 44.5f * u)
                    cubicTo(55.9f * u, 45.3f * u, 54.8f * u, 46.4f * u, 54 * u, 51.5f * u)
                    cubicTo(53.2f * u, 46.4f * u, 52.1f * u, 45.3f * u, 47 * u, 44.5f * u)
                    cubicTo(52.1f * u, 43.7f * u, 53.2f * u, 42.6f * u, 54 * u, 37.5f * u); close()
                }
                if (glow) drawCircle(pal.accent.copy(alpha = 0.35f), 6.5f * u, Offset(54 * u, 44.5f * u))
                drawPath(star, Color.White)
            }
        }
    }
}
