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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Brand colours of the logo (same as the launcher icon). */
val LogoGradient = listOf(Color(0xFF19E3C4), Color(0xFF3B6BFF), Color(0xFFB33CFF))

/** The logo's white mark on a 108-unit grid: a shield with an open lane running to a star (lane and star cut out). */
private const val MARK = "M54,27 L76,35.5 L76,53 C76,67.5 66.5,78.5 54,84 C41.5,78.5 32,67.5 32,53 L32,35.5 Z M50.6,44 L57.4,44 L65.19,76.80 C61.95,79.76 58.14,82.18 54.00,84.00 C49.86,82.18 46.05,79.76 42.81,76.80 Z M53.3,49h1.4v4.5h-1.4z M53.1,58h1.8v6h-1.8z M52.8,69h2.4v7.5h-2.4z M54,32.5 C54.6,36.4 55.4,37.2 59.3,37.8 C55.4,38.4 54.6,39.2 54,43.1 C53.4,39.2 52.6,38.4 48.7,37.8 C52.6,37.2 53.4,36.4 54,32.5 Z"

/**
 * The Openlane logo: a bright gradient tile with a white shield whose open lane runs up to a star.
 * [shine] sweeps a band of light across it (used while protected).
 */
@Composable
fun OpenlaneLogo(size: Dp = 40.dp, shine: Boolean = false, modifier: Modifier = Modifier) {
    val mark = remember { PathParser().parsePathString(MARK).toPath().apply { fillType = PathFillType.EvenOdd } }
    val sweep by if (shine) rememberInfiniteTransition(label = "logo").animateFloat(
        -1f, 2f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "sheen",
    ) else remember { androidx.compose.runtime.mutableFloatStateOf(-2f) }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val tile = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, CornerRadius(s * 0.3f))) }
        clipPath(tile) {
            drawRect(Brush.linearGradient(LogoGradient, Offset(s * 0.1f, 0f), Offset(s * 0.9f, s)))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), Offset(s * 0.3f, s * 0.2f), s * 0.55f),
                radius = s * 0.55f, center = Offset(s * 0.3f, s * 0.2f))
            // The mark fills the middle of the tile (the launcher icon's safe zone is 66 of 108 units).
            val k = s / 66f
            // Mark centre (54, 55.5) to the tile centre, at 0.85 of the icon's scale.
            translate(-12.9f * k, -14.175f * k) {
                scale(k * 0.85f, pivot = Offset.Zero) {
                    drawPath(mark, Color(0x33000040).copy(alpha = 0.18f))
                }
            }
            translate(-12.9f * k, -15.2f * k) {
                scale(k * 0.85f, pivot = Offset.Zero) {
                    drawPath(mark, Color.White)
                }
            }
            if (sweep > -1.5f) {
                val x = sweep * s
                drawRect(Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent),
                    Offset(x - s * 0.35f, 0f), Offset(x + s * 0.35f, s)))
            }
        }
    }
}
