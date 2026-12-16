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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Light and deep colour of each gem facet, top facet first, going clockwise (same as the launcher icon). */
internal val FACET_COLORS = listOf(
    Color(0xFFC8FFF4) to Color(0xFF3FE6C8),
    Color(0xFF8FF0FF) to Color(0xFF1FB8F0),
    Color(0xFF6FA8FF) to Color(0xFF2453F0),
    Color(0xFF8C7DFF) to Color(0xFF4A2EE0),
    Color(0xFFD08BFF) to Color(0xFF8A2BE8),
    Color(0xFFFF9AD8) to Color(0xFFF0369E),
)

/** Three colours for gradients that should feel like the logo. */
val LogoGradient = listOf(Color(0xFF3FE6C8), Color(0xFF4A2EE0), Color(0xFFF0369E))

internal val LogoBg = listOf(Color(0xFF2E2A8C), Color(0xFF120F48), Color(0xFF05061C))

/** The six facets of the gem on the 108-unit launcher grid (hexagon ring, outer radius 30, inner 13). */
internal val FACETS = listOf(
    "M54.00,24.00 L79.98,39.00 L65.26,47.50 L54.00,41.00 Z",
    "M79.98,39.00 L79.98,69.00 L65.26,60.50 L65.26,47.50 Z",
    "M79.98,69.00 L54.00,84.00 L54.00,67.00 L65.26,60.50 Z",
    "M54.00,84.00 L28.02,69.00 L42.74,60.50 L54.00,67.00 Z",
    "M28.02,69.00 L28.02,39.00 L42.74,47.50 L42.74,60.50 Z",
    "M28.02,39.00 L54.00,24.00 L54.00,41.00 L42.74,47.50 Z",
)

/** Bounding box of each facet (its gradient runs corner to corner). */
internal val BOXES = listOf(
    floatArrayOf(54.00f, 24.00f, 79.98f, 47.50f),
    floatArrayOf(65.26f, 39.00f, 79.98f, 69.00f),
    floatArrayOf(54.00f, 60.50f, 79.98f, 84.00f),
    floatArrayOf(28.02f, 60.50f, 54.00f, 84.00f),
    floatArrayOf(28.02f, 39.00f, 42.74f, 69.00f),
    floatArrayOf(28.02f, 24.00f, 54.00f, 47.50f),
)

/** The inner (shaded) half of each facet, which gives the gem its depth. */
internal val BEVELS = listOf(
    "M54.00,41.00 L65.26,47.50 L74.09,42.40 L54.00,30.80 Z",
    "M65.26,47.50 L65.26,60.50 L74.09,65.60 L74.09,42.40 Z",
    "M65.26,60.50 L54.00,67.00 L54.00,77.20 L74.09,65.60 Z",
    "M54.00,67.00 L42.74,60.50 L33.91,65.60 L54.00,77.20 Z",
    "M42.74,60.50 L42.74,47.50 L33.91,42.40 L33.91,65.60 Z",
    "M42.74,47.50 L54.00,41.00 L54.00,30.80 L33.91,42.40 Z",
)

internal const val SPOKES = "M54.00,24.00 L54.00,41.00 M79.98,39.00 L65.26,47.50 M79.98,69.00 L65.26,60.50 M54.00,84.00 L54.00,67.00 M28.02,69.00 L42.74,60.50 M28.02,39.00 L42.74,47.50"
internal const val HEX = "M54.00,24.00 L79.98,39.00 L79.98,69.00 L54.00,84.00 L28.02,69.00 L28.02,39.00 Z"
internal const val SPARK = "M54,45 C54.97,52.38 55.62,53.03 63,54 C55.62,54.97 54.97,55.62 54,63 C53.03,55.62 52.38,54.97 45,54 C52.38,53.03 53.03,52.38 54,45 Z"
internal const val GLINT = "M76,24 C76.59,30.02 76.98,30.41 83,31 C76.98,31.59 76.59,31.98 76,38 C75.41,31.98 75.02,31.59 69,31 C75.02,30.41 75.41,30.02 76,24 Z"

/**
 * A light that sweeps across while [active]: 0..1 is the band's trip from top-left to bottom-right,
 * then it rests for a moment. -1 when idle.
 */
@Composable
fun rememberShine(active: Boolean, periodMs: Int = 2800): State<Float> {
    if (!active) return remember { mutableFloatStateOf(-1f) }
    return rememberInfiniteTransition(label = "shine").animateFloat(
        -0.4f, 1.6f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "sweep",
    )
}

/**
 * The Openlane logo: a glossy six-colour hexagon gem with a light band, a glowing spark at its heart and a
 * glint at its corner, on a deep night-indigo tile. With [shine] a band of light sweeps across it (used while protected).
 */
@Composable
fun OpenlaneLogo(size: Dp = 40.dp, shine: Boolean = false, modifier: Modifier = Modifier) {
    val facets = remember { FACETS.map { PathParser().parsePathString(it).toPath() } }
    val bevels = remember { BEVELS.map { PathParser().parsePathString(it).toPath() } }
    val spokes = remember { PathParser().parsePathString(SPOKES).toPath() }
    val hex = remember { PathParser().parsePathString(HEX).toPath() }
    val spark = remember { PathParser().parsePathString(SPARK).toPath() }
    val glint = remember { PathParser().parsePathString(GLINT).toPath() }
    val sweep by rememberShine(shine)
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val tile = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, CornerRadius(s * 0.3f))) }
        clipPath(tile) {
            drawRect(Brush.radialGradient(LogoBg, Offset(s / 2, s * 0.25f), s * 0.95f))
            drawCircle(
                Brush.radialGradient(listOf(Color(0xB37A6BFF), Color(0x2E3EDCFF), Color.Transparent), Offset(s / 2, s / 2), s * 0.55f),
                radius = s * 0.6f, center = Offset(s / 2, s / 2),
            )
            // Show the 108 grid from 16 to 92 (76 units), so the gem fills most of the tile.
            val k = s / 76f
            translate(-16f * k, -16f * k) {
                scale(k, pivot = Offset.Zero) {
                    facets.forEachIndexed { i, p ->
                        val b = BOXES[i]
                        drawPath(p, Brush.linearGradient(listOf(FACET_COLORS[i].first, FACET_COLORS[i].second), Offset(b[0], b[1]), Offset(b[2], b[3])))
                    }
                    bevels.forEach { drawPath(it, Color.Black.copy(alpha = 0.16f)) }
                    drawPath(spokes, Color.White.copy(alpha = 0.35f), style = Stroke(0.6f))
                    clipPath(hex) {
                        // Fixed gloss band, plus a moving one while shining.
                        drawPath(Path().apply { moveTo(20f, 52f); lineTo(52f, 20f); lineTo(62f, 20f); lineTo(20f, 62f); close() }, Color.White.copy(alpha = 0.38f))
                        if (sweep > -0.5f) {
                            val x = 24f + sweep * 60f
                            drawRect(Brush.linearGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                                Offset(x - 12f, x - 12f), Offset(x + 12f, x + 12f)))
                        }
                    }
                    drawPath(hex, Color.White.copy(alpha = 0.45f), style = Stroke(0.9f, join = StrokeJoin.Round))
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.52f), Color.Transparent), Offset(54f, 54f), 11f), 11f, Offset(54f, 54f))
                    drawPath(spark, Color.White)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.66f), Color.Transparent), Offset(76f, 31f), 9f), 9f, Offset(76f, 31f))
                    drawPath(glint, Color.White)
                }
            }
        }
    }
}
