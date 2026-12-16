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
                val burst = win(v, 0.58f, 0.9f)
                if (burst in 0.001f..0.999f) {
                    drawCircle(
                        Brush.sweepGradient(LogoGradient + LogoGradient.first(), c), radius = s * (0.18f + 0.34f * easeOut(burst)), center = c,
                        alpha = (1f - burst) * 0.9f, style = Stroke(width = (6f * (1f - burst) + 1f).dp.toPx()),
                    )
                }
                // The shield lands with a little bounce, the globe turns into place, the lane grows up to the star,
                // the star pops with a ring of light, then a shine sweeps across.
                val k = s / 74f
                translate(-17f * k, -17.5f * k) {
                    scale(k, pivot = Offset.Zero) {
                        val centre = Offset(54f, 54f)
                        val land = back(win(v, 0.02f, 0.32f))
                        val shieldA = clamp01(win(v, 0.02f, 0.18f))
                        scale(0.55f + 0.45f * land, pivot = centre) {
                            rotate(-12f * (1f - land), pivot = centre) {
                                drawOpenlaneMark(
                                    shield = shieldA,
                                    globe = easeOut(win(v, 0.16f, 0.5f)),
                                    lane = easeOut(win(v, 0.34f, 0.62f)),
                                    dash = v * 4f,
                                    star = back(win(v, 0.56f, 0.74f)),
                                    sweep = win(v, 0.62f, 0.9f).let { if (it in 0.001f..0.999f) -0.3f + it * 1.6f else -1f },
                                    glow = halo,
                                )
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
