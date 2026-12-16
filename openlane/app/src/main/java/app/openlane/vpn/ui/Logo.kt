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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Three colours for gradients that should feel like the logo. */
val LogoGradient = listOf(Color(0xFF3FE6C8), Color(0xFF4A2EE0), Color(0xFFF0369E))

internal val LogoBg = listOf(Color(0xFF2E2A8C), Color(0xFF120F48), Color(0xFF05061C))

/*
 * The 3.1 logo on the 108-unit launcher grid: a shield (protection) holding a globe (the whole world), with an
 * open lane, a road running up through it to a bright star: your private path to anywhere.
 */
internal const val SHIELD = "M54,21 C62,26.5 71.5,28.5 80.5,28.5 L80.5,52 C80.5,69.5 69.5,80.5 54,88 C38.5,80.5 27.5,69.5 27.5,52 L27.5,28.5 C36.5,28.5 46,26.5 54,21 Z"
internal const val LANE = "M45,90 L63,90 L55.3,40 L52.7,40 Z"
internal const val STAR = "M54,30 C54.8,35.3 55.7,36.2 61,37 C55.7,37.8 54.8,38.7 54,44 C53.2,38.7 52.3,37.8 47,37 C52.3,36.2 53.2,35.3 54,30 Z"
internal val ShieldColors = listOf(Color(0xFF5CF2D6), Color(0xFF1FB8F0), Color(0xFF4A2EE0), Color(0xFF8A2BE8), Color(0xFFF0369E))
internal val StarCentre = Offset(54f, 37f)

/** Parsed paths, made once. */
internal object LogoPaths {
    val shield: Path = PathParser().parsePathString(SHIELD).toPath()
    val lane: Path = PathParser().parsePathString(LANE).toPath()
    val star: Path = PathParser().parsePathString(STAR).toPath()
}

/**
 * Draws the mark in 108-grid units (call inside a scale so that 108 units fit). Every part can be animated:
 * [shield] alpha, [globe] 0..1 (the globe's meridian swings round as it appears), [lane] 0..1 (the road grows up
 * from the bottom), [dash] moves the road's centre dashes, [star] scale, [sweep] the band of light (-1 = none).
 */
internal fun DrawScope.drawOpenlaneMark(
    shield: Float = 1f, globe: Float = 1f, lane: Float = 1f, dash: Float = 0f, star: Float = 1f, sweep: Float = -1f, glow: Float = 1f,
) {
    val p = LogoPaths
    if (glow > 0f) drawCircle(
        Brush.radialGradient(listOf(Color(0x806B5CFF).copy(alpha = 0.5f * glow), Color(0x262E3EDC), Color.Transparent), Offset(54f, 54f), 46f),
        46f, Offset(54f, 54f),
    )
    if (shield <= 0f) return
    drawPath(p.shield, Brush.linearGradient(ShieldColors, Offset(30f, 22f), Offset(80f, 88f)), alpha = shield)
    clipPath(p.shield) {
        drawPath(Path().apply { moveTo(20f, 20f); lineTo(62f, 20f); lineTo(20f, 62f); close() }, Color.White.copy(alpha = 0.18f * shield))
        if (globe > 0f) {
            val line = Color.White.copy(alpha = 0.38f * globe)
            val st = Stroke(1.3f)
            val c = Offset(54f, 53f)
            drawCircle(line, 19f * (0.6f + 0.4f * globe), c, style = st)
            // the meridian swings from the edge to its place, like the globe turning
            val rx = 8.5f + (19f - 8.5f) * (1f - globe)
            drawOval(line, topLeft = Offset(54f - rx, 34f), size = androidx.compose.ui.geometry.Size(rx * 2, 38f), style = st)
            drawLine(line, Offset(35f, 53f), Offset(73f, 53f), 1.3f)
            drawPath(Path().apply { moveTo(37.5f, 44f); cubicTo(46f, 46.5f, 62f, 46.5f, 70.5f, 44f) }, line, style = st)
            drawPath(Path().apply { moveTo(37.5f, 62f); cubicTo(46f, 59.5f, 62f, 59.5f, 70.5f, 62f) }, line, style = st)
        }
        if (lane > 0f) {
            // the road grows up from the bottom of the shield
            val top = 90f - 50f * lane
            clipRect(0f, top, 108f, 108f) {
                drawPath(p.lane, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White), startY = 38f, endY = 86f))
                val dashes = Path()
                var y = 86f + (1f - (dash % 1f)) * 9f
                while (y > 54f) {
                    val len = 2.2f + (y - 54f) * 0.12f
                    dashes.moveTo(54f, y); dashes.lineTo(54f, y - len)
                    y -= len * 1.9f + 1f
                }
                drawPath(dashes, Color(0xFF4A2EE0), style = Stroke(1.4f, cap = StrokeCap.Round))
            }
        }
        if (sweep > -0.5f) {
            val x = 20f + sweep * 70f
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                Offset(x - 14f, x - 14f), Offset(x + 14f, x + 14f)))
        }
    }
    drawPath(p.shield, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.5f)),
        Offset(28f, 22f), Offset(80f, 88f)), alpha = shield, style = Stroke(1.6f, join = StrokeJoin.Round))
    if (star > 0f) {
        scale(star, pivot = StarCentre) {
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), Color(0x80C8FFF4), Color.Transparent), StarCentre, 12f), 12f, StarCentre)
            drawPath(p.star, Color.White)
        }
    }
}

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
 * The Openlane logo: a glossy shield holding the globe, with an open lane running up to a bright star, on a deep
 * night-indigo tile. With [shine] a band of light sweeps across it and the road's dashes flow (used while protected).
 */
@Composable
fun OpenlaneLogo(size: Dp = 40.dp, shine: Boolean = false, modifier: Modifier = Modifier) {
    val sweep by rememberShine(shine)
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val tile = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, CornerRadius(s * 0.3f))) }
        clipPath(tile) {
            drawRect(Brush.radialGradient(LogoBg, Offset(s / 2, s * 0.25f), s * 0.95f))
            // Show the 108 grid from 17 to 91 (74 units), so the shield fills most of the tile.
            val k = s / 74f
            translate(-17f * k, -17.5f * k) {
                scale(k, pivot = Offset.Zero) {
                    drawOpenlaneMark(sweep = sweep, dash = if (sweep > -0.5f) sweep + 1f else 0f)
                }
            }
        }
    }
}
