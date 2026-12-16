package app.openlane.vpn.ui.screens

import android.content.Context
import android.telephony.TelephonyManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.WorldMap
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnStatus
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/** The phone's own country: the mobile network's, else the SIM's, else the phone's region setting. */
fun homeCountry(ctx: Context): String {
    val tm = runCatching { ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager }.getOrNull()
    val net = runCatching { tm?.networkCountryIso }.getOrNull()?.takeIf { it.length == 2 }
    val sim = runCatching { tm?.simCountryIso }.getOrNull()?.takeIf { it.length == 2 }
    return (net ?: sim ?: Locale.getDefault().country).uppercase(Locale.ROOT)
}

/**
 * A dotted world map with you and your server on it. While connected, a glowing route joins them and
 * light dashes run along it (your traffic going out through the tunnel).
 */
@Composable
fun RouteMapCard(st: VpnStatus, onOpen: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val pal = LocalPalette.current
    val home = remember { homeCountry(ctx) }
    val serverCc = st.server?.countryCode?.takeIf { st.isActive }
    val exitCc = st.exit?.countryCode?.takeIf { st.phase == Phase.CONNECTED && it.length == 2 }
    val dest = exitCc ?: serverCc
    val from = WorldMap.centre(home)
    val to = WorldMap.centre(dest)
    val on = st.phase == Phase.CONNECTED
    val flow by if (on) rememberInfiniteTransition(label = "route").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "flow",
    ) else remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val land = MaterialTheme.colorScheme.onSurface.copy(alpha = if (pal.dark) 0.16f else 0.14f)
    val dots = remember {
        buildList {
            WorldMap.rows.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> if (ch == '1') add(c to r) } }
        }
    }

    AppCard(onClick = onOpen) {
        Column(Modifier.padding(14.dp)) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(WorldMap.COLS / WorldMap.ROWS.toFloat())) {
                val cw = size.width / WorldMap.COLS
                val ch = size.height / WorldMap.ROWS
                fun pos(p: Pair<Float, Float>): Offset {
                    val (x, y) = WorldMap.xy(p.first, p.second)
                    return Offset(x * size.width, y * size.height)
                }
                val a = from?.let(::pos)
                val b = to?.let(::pos)
                val dotR = minOf(cw, ch) * 0.32f
                for ((c, r) in dots) {
                    val p = Offset((c + 0.5f) * cw, (r + 0.5f) * ch)
                    // dots near either end light up a little
                    val near = listOfNotNull(a, b).minOfOrNull { hypot(it.x - p.x, it.y - p.y) } ?: Float.MAX_VALUE
                    val glow = (1f - near / (cw * 6f)).coerceIn(0f, 1f)
                    drawCircle(if (glow > 0f) lerpColor(land, pal.accent, glow * 0.8f) else land, dotR, p)
                }
                if (a != null && b != null && on && hypot(a.x - b.x, a.y - b.y) > cw) {
                    // arc bending up (or down when it would leave the map)
                    val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                    val len = hypot(b.x - a.x, b.y - a.y)
                    val lift = len * 0.28f
                    val ctrl = Offset(mid.x, (mid.y - lift).let { if (it < 0f) mid.y + lift else it })
                    val path = Path().apply { moveTo(a.x, a.y); quadraticTo(ctrl.x, ctrl.y, b.x, b.y) }
                    val grad = Brush.linearGradient(listOf(pal.accent2, pal.accent, pal.accent3), a, b)
                    drawPath(path, grad, alpha = 0.25f, style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(path, grad, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                    val dash = 6.dp.toPx()
                    drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(
                        width = 2.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 2.2f), -flow * dash * 3.2f),
                    ))
                }
                a?.let { pin(it, pal.accent2, small = true) }
                if (b != null && st.isActive) pin(b, if (on) pal.accent else pal.accent.copy(alpha = 0.6f), small = false)
            }
            Spacer(Modifier.padding(top = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Countries.flag(home)} ${Countries.shortName(home)}", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (dest != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = pal.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${Countries.flag(dest)} ${Countries.shortName(dest)}", style = MaterialTheme.typography.labelLarge, color = pal.accent,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.width(8.dp))
                    Text(if (st.isActive) "Connecting…" else "You are here · pick a place and connect", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                if (on && from != null && to != null) {
                    Text("≈ ${distanceKm(from, to)} km", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onOpen != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.OpenInFull, "Open the world map", tint = pal.accent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.pin(p: Offset, color: Color, small: Boolean) {
    val r = (if (small) 4f else 5.5f) * density
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), p, r * 4f), r * 4f, p)
    drawCircle(color, r, p)
    drawCircle(Color.White, r * 0.45f, p)
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/** Great-circle distance, rounded to 10 km. */
private fun distanceKm(a: Pair<Float, Float>, b: Pair<Float, Float>): Int {
    val r = 6371.0
    val la1 = Math.toRadians(a.first.toDouble()); val la2 = Math.toRadians(b.first.toDouble())
    val dLa = la2 - la1; val dLo = Math.toRadians((b.second - a.second).toDouble())
    val h = Math.sin(dLa / 2).let { it * it } + Math.cos(la1) * Math.cos(la2) * Math.sin(dLo / 2).let { it * it }
    val km = 2 * r * Math.asin(Math.sqrt(h).coerceAtMost(1.0))
    return (abs(km) / 10).toInt() * 10
}
