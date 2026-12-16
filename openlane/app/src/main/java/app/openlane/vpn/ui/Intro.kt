package app.openlane.vpn.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.sqrt

/** Shown once each time the app starts (not when coming back to it). */
object IntroState {
    @Volatile var shown = false
    /** Length of the intro; the phone test slows it down to take pictures of it. */
    @Volatile var durationMs = 2100
}

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)
private fun easeOut(x: Float) = 1f - (1f - clamp01(x)).pow(3)
private fun back(x: Float): Float {
    val t = clamp01(x) - 1f
    val c1 = 1.9f
    return 1f + (c1 + 1f) * t * t * t + c1 * t * t
}
/** 0..1 progress of [t] inside the window [from]..[to]. */
private fun win(t: Float, from: Float, to: Float) = clamp01((t - from) / (to - from))

/**
 * The opening animation: the six facets of the gem fly in and lock together, the spark at its heart
 * lights up with a ring of light, a shine sweeps across, the corner glint twinkles and the name rises in.
 * About 2 seconds; a tap skips it.
 */
@Composable
fun IntroOverlay(onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(IntroState.durationMs, easing = LinearEasing))
        onDone()
    }
    val facets = remember { FACETS.map { PathParser().parsePathString(it).toPath() } }
    val bevels = remember { BEVELS.map { PathParser().parsePathString(it).toPath() } }
    val spokes = remember { PathParser().parsePathString(SPOKES).toPath() }
    val hex = remember { PathParser().parsePathString(HEX).toPath() }
    val spark = remember { PathParser().parsePathString(SPARK).toPath() }
    val glint = remember { PathParser().parsePathString(GLINT).toPath() }
    // Direction each facet flies in from: from the gem's centre out through the facet's middle.
    val dirs = remember {
        BOXES.map { b ->
            val dx = (b[0] + b[2]) / 2 - 54f
            val dy = (b[1] + b[3]) / 2 - 54f
            val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            Offset(dx / l, dy / l)
        }
    }
    val v = t.value
    val fadeOut = 1f - win(v, 0.9f, 1f)

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = fadeOut }
            .background(Brush.radialGradient(LogoBg, radius = 1600f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(200.dp)) {
                val s = size.minDimension
                val c = Offset(s / 2, s / 2)
                // halo that grows behind the gem
                val halo = easeOut(win(v, 0.1f, 0.6f))
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xB37A6BFF).copy(alpha = 0.7f * halo), Color(0x2E3EDCFF), Color.Transparent), c, s * 0.5f),
                    radius = s * 0.5f, center = c,
                )
                // burst ring when the spark lights up
                val burst = win(v, 0.42f, 0.8f)
                if (burst in 0.001f..0.999f) {
                    drawCircle(
                        Brush.sweepGradient(LogoGradient + LogoGradient.first(), c), radius = s * (0.18f + 0.34f * easeOut(burst)), center = c,
                        alpha = (1f - burst) * 0.9f, style = Stroke(width = (6f * (1f - burst) + 1f).dp.toPx()),
                    )
                }
                val k = s / 76f
                translate(-16f * k, -16f * k) {
                    scale(k, pivot = Offset.Zero) {
                        val centre = Offset(54f, 54f)
                        facets.forEachIndexed { i, p ->
                            val pi = back(win(v, 0.04f + i * 0.045f, 0.34f + i * 0.045f))
                            val a = clamp01(win(v, 0.04f + i * 0.045f, 0.2f + i * 0.045f))
                            if (a <= 0f) return@forEachIndexed
                            val off = dirs[i] * (46f * (1f - pi))
                            translate(off.x, off.y) {
                                rotate(-70f * (1f - pi), pivot = centre) {
                                    val b = BOXES[i]
                                    drawPath(p, Brush.linearGradient(listOf(FACET_COLORS[i].first, FACET_COLORS[i].second), Offset(b[0], b[1]), Offset(b[2], b[3])), alpha = a)
                                }
                            }
                        }
                        val settled = win(v, 0.4f, 0.55f)
                        if (settled > 0f) {
                            bevels.forEach { drawPath(it, Color.Black.copy(alpha = 0.16f * settled)) }
                            drawPath(spokes, Color.White.copy(alpha = 0.35f * settled), style = Stroke(0.6f))
                            clipPath(hex) {
                                drawPath(Path().apply { moveTo(20f, 52f); lineTo(52f, 20f); lineTo(62f, 20f); lineTo(20f, 62f); close() },
                                    Color.White.copy(alpha = 0.38f * settled))
                                val sw = win(v, 0.55f, 0.85f)
                                if (sw in 0.001f..0.999f) {
                                    val x = 10f + sw * 90f
                                    drawRect(Brush.linearGradient(
                                        listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent),
                                        Offset(x - 14f, x - 14f), Offset(x + 14f, x + 14f)))
                                }
                            }
                            drawPath(hex, Color.White.copy(alpha = 0.45f * settled), style = Stroke(0.9f, join = StrokeJoin.Round))
                        }
                        // spark pops in with a little overshoot
                        val sp = back(win(v, 0.42f, 0.62f))
                        if (sp > 0f) {
                            scale(sp, pivot = centre) {
                                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.6f), Color.Transparent), centre, 13f), 13f, centre)
                                drawPath(spark, Color.White)
                            }
                        }
                        // corner glint twinkles
                        val gl = win(v, 0.66f, 0.82f)
                        if (gl > 0f) {
                            val g = Offset(76f, 31f)
                            val tw = if (gl < 0.6f) back(gl / 0.6f) * 1.25f else 1.25f - 0.25f * ((gl - 0.6f) / 0.4f)
                            scale(tw, pivot = g) {
                                rotate(90f * (1f - gl), pivot = g) {
                                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.66f), Color.Transparent), g, 9f), 9f, g)
                                    drawPath(glint, Color.White)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val name = easeOut(win(v, 0.5f, 0.78f))
            androidx.compose.material3.Text(
                "Openlane",
                style = MaterialTheme.typography.displaySmall.copy(
                    brush = Brush.linearGradient(listOf(Color(0xFF8FF0FF), Color(0xFFB8A8FF), Color(0xFFFF9AD8))),
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                ),
                modifier = Modifier.graphicsLayer { alpha = name; translationY = (1f - name) * 40f },
            )
            val tag = easeOut(win(v, 0.62f, 0.86f))
            Text(
                "Free VPN · no sign-up",
                style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 2.sp),
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.graphicsLayer { alpha = tag; translationY = (1f - tag) * 24f },
            )
        }
    }
}
