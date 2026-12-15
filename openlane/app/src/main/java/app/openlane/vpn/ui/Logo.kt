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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp

/** Brand colours of the logo gem, top facet first, going clockwise (same as the launcher icon). */
val GemColors = listOf(
    Color(0xFF8BFFE9), Color(0xFF3EDCFF), Color(0xFF2F7BFF), Color(0xFF5B4DFF), Color(0xFFA64BFF), Color(0xFFFF5EC4),
)

/** Three colours for gradients that should feel like the logo. */
val LogoGradient = listOf(Color(0xFF3EDCFF), Color(0xFF5B4DFF), Color(0xFFFF5EC4))

private val LogoBg = listOf(Color(0xFF2A2F86), Color(0xFF11164A), Color(0xFF060820))

/** The six facets of the gem on the 108-unit launcher grid (hexagon ring, outer radius 30, inner 13). */
private val FACETS = listOf(
    "M54.00,24.00 L79.98,39.00 L65.26,47.50 L54.00,41.00 Z",
    "M79.98,39.00 L79.98,69.00 L65.26,60.50 L65.26,47.50 Z",
    "M79.98,69.00 L54.00,84.00 L54.00,67.00 L65.26,60.50 Z",
    "M54.00,84.00 L28.02,69.00 L42.74,60.50 L54.00,67.00 Z",
    "M28.02,69.00 L28.02,39.00 L42.74,47.50 L42.74,60.50 Z",
    "M28.02,39.00 L54.00,24.00 L54.00,41.00 L42.74,47.50 Z",
)

/** The inner (shaded) half of each facet, which gives the gem its depth. */
private val BEVELS = listOf(
    "M54.00,41.00 L65.26,47.50 L74.09,42.40 L54.00,30.80 Z",
    "M65.26,47.50 L65.26,60.50 L74.09,65.60 L74.09,42.40 Z",
    "M65.26,60.50 L54.00,67.00 L54.00,77.20 L74.09,65.60 Z",
    "M54.00,67.00 L42.74,60.50 L33.91,65.60 L54.00,77.20 Z",
    "M42.74,60.50 L42.74,47.50 L33.91,42.40 L33.91,65.60 Z",
    "M42.74,47.50 L54.00,41.00 L54.00,30.80 L33.91,42.40 Z",
)

private const val SPARK = "M54,46 C55.06,52.24 55.76,52.94 62,54 C55.76,55.06 55.06,55.76 54,62 C52.94,55.76 52.24,55.06 46,54 C52.24,52.94 52.94,52.24 54,46 Z"

/**
 * A heartbeat: "lub-dub" then rest. Returns 0 at rest and up to 1 at the first beat (the second beat is softer).
 * [t] runs 0..1 through one beat.
 */
fun heartbeat(t: Float): Float {
    fun bump(c: Float, w: Float): Float { val x = (t - c) / w; return exp(-x * x) }
    return maxOf(bump(0.10f, 0.06f), 0.7f * bump(0.32f, 0.065f))
}

/** A heartbeat that runs only while [active]; about 52 beats a minute. 0 when idle. */
@Composable
fun rememberHeartbeat(active: Boolean, periodMs: Int = 1150): State<Float> {
    if (!active) return remember { mutableFloatStateOf(0f) }
    val t = rememberInfiniteTransition(label = "heart").animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "beat",
    )
    return remember(t) { derivedStateOf { heartbeat(t.value) } }
}

/**
 * The Openlane logo: a six-colour hexagon gem, open in the middle, with a white spark at its heart,
 * on a deep night-blue tile. With [beat] the glow behind the gem beats like a heart (used while protected).
 */
@Composable
fun OpenlaneLogo(size: Dp = 40.dp, beat: Boolean = false, modifier: Modifier = Modifier) {
    val facets = remember { FACETS.map { PathParser().parsePathString(it).toPath() } }
    val bevels = remember { BEVELS.map { PathParser().parsePathString(it).toPath() } }
    val spark = remember { PathParser().parsePathString(SPARK).toPath() }
    val pulse by rememberHeartbeat(beat)
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val tile = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, CornerRadius(s * 0.3f))) }
        clipPath(tile) {
            drawRect(Brush.radialGradient(LogoBg, Offset(s / 2, s * 0.25f), s * 0.95f))
            val glow = 0.45f + 0.45f * pulse
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFF4F7BFF).copy(alpha = glow), Color.Transparent), Offset(s / 2, s / 2), s * (0.48f + 0.08f * pulse)),
                radius = s * 0.6f, center = Offset(s / 2, s / 2),
            )
            // Show the 108 grid from 16 to 92 (76 units), so the gem fills most of the tile.
            val k = s / 76f
            val grow = 1f + 0.06f * pulse
            scale(grow, pivot = Offset(s / 2, s / 2)) {
                translate(-16f * k, -16f * k) {
                    scale(k, pivot = Offset.Zero) {
                        facets.forEachIndexed { i, p -> drawPath(p, GemColors[i]) }
                        bevels.forEach { drawPath(it, Color.Black.copy(alpha = 0.14f)) }
                        drawPath(spark, Color.White)
                    }
                }
            }
        }
    }
}
