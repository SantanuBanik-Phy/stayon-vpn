package app.openlane.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.VpnProvider
import app.openlane.vpn.data.WorldMap
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** One country you can connect to, as a pin on the map. */
private data class MapPin(val code: String, val servers: Int, val ping: Int?, val lat: Float, val lon: Float)

/**
 * Full-screen world map: every country with a server is a glowing pin. Pinch to zoom, drag to move,
 * tap a pin to see it and connect. The route to the server you are on is drawn live.
 */
@Composable
fun MapScreen(onBack: () -> Unit, onConnect: (Target) -> Unit, openProton: () -> Unit) {
    val pal = LocalPalette.current
    val ctx = LocalContext.current
    val st by VpnController.status.collectAsState()
    val provider by Settings.provider.collectAsState()
    val free by ServerRepository.vpnGate.collectAsState()
    val live by ServerRepository.livePing.collectAsState()
    val proton by ProtonServers.servers.collectAsState()
    val protonPing by ProtonServers.ping.collectAsState()
    val account by ProtonAccount.info.collectAsState()
    val plan by ProtonAccount.plan.collectAsState()
    val isProton = provider == VpnProvider.PROTON
    val home = remember { homeCountry(ctx) }

    val pins = remember(isProton, free, live, proton, protonPing, plan) {
        if (isProton) {
            ProtonServers.countries(proton, protonPing).filter { !it.paidOnly || plan == app.openlane.vpn.data.ProtonPlan.PAID }.mapNotNull { g ->
                WorldMap.centre(g.code)?.let { (la, lo) -> MapPin(g.code, g.servers.size, g.bestPing, la, lo) }
            }
        } else {
            free.groupBy { it.countryCode }.mapNotNull { (cc, list) ->
                val ping = list.mapNotNull { s -> live[s.id] ?: s.pingMs.takeIf { it > 0 } }.minOrNull()
                WorldMap.centre(cc)?.let { (la, lo) -> MapPin(cc, list.size, ping, la, lo) }
            }
        }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    val pinColor = if (isProton) ProtonViolet else pal.accent
    val dest = (st.exit?.countryCode?.takeIf { st.phase == Phase.CONNECTED && it.length == 2 } ?: st.server?.countryCode)?.takeIf { st.isActive }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).glass(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("World map", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${pins.size} countries · ${if (isProton) "Proton VPN" else "Free servers"}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ---- The map ----
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp)).glass(RoundedCornerShape(28.dp))) {
            val density = LocalDensity.current
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            // At zoom 1 the map is about twice the screen wide (drag sideways); pinch for more.
            val baseH = minOf(hPx * 0.62f, wPx * 0.9f)
            val baseW = baseH * WorldMap.COLS / WorldMap.ROWS
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val flagStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
            val scope = rememberCoroutineScope()
            val zoom = remember { Animatable(1f) }
            val panX = remember { Animatable(0f) }
            val panY = remember { Animatable(0f) }
            fun clampX(x: Float, z: Float): Float {
                val mw = baseW * z
                return if (mw <= wPx) (wPx - mw) / 2 else x.coerceIn(wPx - mw, 0f)
            }
            fun clampY(y: Float, z: Float): Float {
                val mh = baseH * z
                return if (mh <= hPx) (hPx - mh) / 2 else y.coerceIn(hPx - mh, 0f)
            }
            fun mapPoint(lat: Float, lon: Float, z: Float = zoom.value, px: Float = panX.value, py: Float = panY.value): Offset {
                val (x, y) = WorldMap.xy(lat, lon)
                return Offset(px + x * baseW * z, py + y * baseH * z)
            }
            /** Glide so that [lat]/[lon] sits in the middle, at zoom [z]. */
            fun focus(lat: Float, lon: Float, z: Float) {
                val (x, y) = WorldMap.xy(lat, lon)
                val tx = clampX(wPx / 2 - x * baseW * z, z)
                val ty = clampY(hPx / 2 - y * baseH * z, z)
                scope.launch { zoom.animateTo(z, tween(650, easing = FastOutSlowInEasing)) }
                scope.launch { panX.animateTo(tx, tween(650, easing = FastOutSlowInEasing)) }
                scope.launch { panY.animateTo(ty, tween(650, easing = FastOutSlowInEasing)) }
            }
            // A quick-pick chip was tapped: glide there.
            LaunchedEffect(pendingFocus) {
                val c = pendingFocus?.let { WorldMap.centre(it) } ?: return@LaunchedEffect
                focus(c.first, c.second, maxOf(zoom.value, 2.2f))
                pendingFocus = null
            }
            // Open centred on where you are (or the server you are on).
            LaunchedEffect(Unit) {
                // Connected: centre between you and the server so the whole route shows.
                val h = WorldMap.centre(home); val d = dest?.let { WorldMap.centre(it) }
                val c = if (h != null && d != null) ((h.first + d.first) / 2 to (h.second + d.second) / 2) else (d ?: h ?: (20f to 10f))
                val (x, y) = WorldMap.xy(c.first, c.second)
                panX.snapTo(clampX(wPx / 2 - x * baseW, 1f))
                panY.snapTo(clampY(hPx / 2 - y * baseH, 1f))
            }

            val inf = rememberInfiniteTransition(label = "pins")
            val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
            val on = st.phase == Phase.CONNECTED
            val flow by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "flow")
            val land = MaterialTheme.colorScheme.onSurface.copy(alpha = if (pal.dark) 0.17f else 0.15f)
            val dots = remember {
                buildList { WorldMap.rows.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> if (ch == '1') add(c to r) } } }
            }

            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(baseW, baseH) {
                        detectTransformGestures { centroid, pan, gz, _ ->
                            val z0 = zoom.value
                            val z = (z0 * gz).coerceIn(1f, 5f)
                            // keep the point under the fingers still while zooming
                            val nx = centroid.x - (centroid.x - panX.value) * (z / z0) + pan.x
                            val ny = centroid.y - (centroid.y - panY.value) * (z / z0) + pan.y
                            scope.launch { zoom.snapTo(z); panX.snapTo(clampX(nx, z)); panY.snapTo(clampY(ny, z)) }
                        }
                    }
                    .pointerInput(pins) {
                        detectTapGestures(
                            onDoubleTap = { p ->
                                val z = if (zoom.value < 2.5f) zoom.value * 1.8f else 1f
                                val lon = ((p.x - panX.value) / (baseW * zoom.value)) * 360f - 180f
                                val lat = WorldMap.TOP_LAT - ((p.y - panY.value) / (baseH * zoom.value)) * WorldMap.SPAN_LAT
                                focus(lat, lon, z.coerceIn(1f, 5f))
                            },
                        ) { p ->
                            val hit = pins.minByOrNull { val q = mapPoint(it.lat, it.lon); hypot(q.x - p.x, q.y - p.y) }
                            val q = hit?.let { mapPoint(it.lat, it.lon) }
                            if (hit != null && q != null && hypot(q.x - p.x, q.y - p.y) < 28.dp.toPx()) {
                                selected = hit.code
                                focus(hit.lat, hit.lon, maxOf(zoom.value, 2.2f))
                            } else selected = null
                        }
                    },
            ) {
                val z = zoom.value
                val cw = baseW * z / WorldMap.COLS
                val ch = baseH * z / WorldMap.ROWS
                // fine dots that stay small when zoomed, so the map reads as a crisp dot-matrix
                val dotR = minOf(minOf(cw, ch) * 0.3f, 2.6.dp.toPx())
                val px = panX.value; val py = panY.value
                for ((c, r) in dots) {
                    val p = Offset(px + (c + 0.5f) * cw, py + (r + 0.5f) * ch)
                    if (p.x < -cw || p.x > size.width + cw || p.y < -ch || p.y > size.height + ch) continue
                    drawCircle(land, dotR, p)
                }
                val you = WorldMap.centre(home)?.let { mapPoint(it.first, it.second) }
                val there = dest?.let { WorldMap.centre(it) }?.let { mapPoint(it.first, it.second) }
                if (you != null && there != null && on && hypot(you.x - there.x, you.y - there.y) > cw) {
                    val mid = Offset((you.x + there.x) / 2, (you.y + there.y) / 2)
                    val len = hypot(there.x - you.x, there.y - you.y)
                    val ctrl = Offset(mid.x, mid.y - len * 0.28f)
                    val path = Path().apply { moveTo(you.x, you.y); quadraticTo(ctrl.x, ctrl.y, there.x, there.y) }
                    val grad = Brush.linearGradient(listOf(pal.accent2, pal.accent, pal.accent3), you, there)
                    drawPath(path, grad, alpha = 0.25f, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(path, grad, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                    val dash = 7.dp.toPx()
                    drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(
                        width = 2.5.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 2.2f), -flow * dash * 3.2f),
                    ))
                }
                val r = 5.dp.toPx()
                pins.forEachIndexed { i, pin ->
                    val p = mapPoint(pin.lat, pin.lon)
                    if (p.x < -40 || p.x > size.width + 40 || p.y < -40 || p.y > size.height + 40) return@forEachIndexed
                    val sel = pin.code == selected
                    val current = pin.code == dest
                    val col = if (current) pal.accent else pinColor
                    // a soft ring that keeps expanding outwards, staggered per pin
                    val t = (pulse + i * 0.137f) % 1f
                    drawCircle(col.copy(alpha = (1f - t) * 0.45f), r * (1.4f + t * 2.6f), p, style = Stroke(width = 1.5.dp.toPx()))
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f), Color.Transparent), p, r * 3.2f), r * 3.2f, p)
                    drawCircle(col, if (sel) r * 1.5f else r, p)
                    drawCircle(Color.White, (if (sel) r * 1.5f else r) * 0.42f, p)
                    // the country's flag just above its pin
                    if (z >= 1.4f || sel || current) {
                        val tl = measurer.measure(Countries.flag(pin.code), flagStyle)
                        drawText(tl, topLeft = Offset(p.x - tl.size.width / 2f, p.y - r * 2.2f - tl.size.height))
                    }
                }
                you?.let {
                    drawCircle(pal.accent2.copy(alpha = 0.3f), r * 2.6f, it)
                    drawCircle(pal.accent2, r * 0.9f, it)
                    drawCircle(Color.White, r * 0.4f, it)
                }
            }

            // zoom buttons
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MapButton(Icons.Rounded.Add, "Zoom in") {
                    val z = (zoom.value * 1.6f).coerceAtMost(5f)
                    val cx = wPx / 2; val cy = hPx / 2
                    val lon = ((cx - panX.value) / (baseW * zoom.value)) * 360f - 180f
                    val lat = WorldMap.TOP_LAT - ((cy - panY.value) / (baseH * zoom.value)) * WorldMap.SPAN_LAT
                    focus(lat, lon, z)
                }
                MapButton(Icons.Rounded.Remove, "Zoom out") {
                    val z = (zoom.value / 1.6f).coerceAtLeast(1f)
                    val cx = wPx / 2; val cy = hPx / 2
                    val lon = ((cx - panX.value) / (baseW * zoom.value)) * 360f - 180f
                    val lat = WorldMap.TOP_LAT - ((cy - panY.value) / (baseH * zoom.value)) * WorldMap.SPAN_LAT
                    focus(lat, lon, z)
                }
                MapButton(Icons.Rounded.CenterFocusStrong, "Where I am") {
                    WorldMap.centre(dest ?: home)?.let { focus(it.first, it.second, 2.2f) }
                }
            }
        }

        // ---- Quick picks: the countries with the best ping ----
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            pins.sortedWith(compareBy({ it.ping ?: Int.MAX_VALUE }, { -it.servers })).take(12).forEach { p ->
                val on = p.code == selected
                Row(
                    Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50), strong = on)
                        .then(if (on) Modifier.background(pinColor.copy(alpha = 0.18f)) else Modifier)
                        .clickable { selected = p.code; pendingFocus = p.code }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Countries.flag(p.code), fontSize = 16.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(Countries.shortName(p.code), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    if (p.ping != null) {
                        Spacer(Modifier.width(6.dp))
                        Text("${p.ping} ms", style = MaterialTheme.typography.labelSmall, color = pingColor(p.ping))
                    }
                }
            }
        }

        // ---- Selected country ----
        val pick = pins.firstOrNull { it.code == selected }
        AnimatedContent(
            targetState = pick,
            transitionSpec = {
                (fadeIn(tween(260)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 }) togetherWith
                    (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 3 })
            },
            label = "pick",
            modifier = Modifier.navigationBarsPadding(),
        ) { p ->
            if (p == null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp).glass(RoundedCornerShape(24.dp)).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.TouchApp, null, tint = pinColor)
                    Spacer(Modifier.width(10.dp))
                    Text("Tap a glowing pin to connect there. Pinch or double-tap to zoom.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp).glass(RoundedCornerShape(24.dp), strong = true).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.openlane.vpn.ui.FlagBubble(Countries.flag(p.code), 46)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Countries.name(p.code), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(
                            "${p.servers} server${if (p.servers == 1) "" else "s"}" + (p.ping?.let { " · best $it ms" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = {
                        when {
                            isProton && !account.saved -> openProton()
                            isProton -> onConnect(Target.Proton(p.code))
                            else -> onConnect(Target.Country(p.code))
                        }
                    }) { Text(if (dest == p.code && st.isActive) "Reconnect" else "Connect here") }
                }
            }
        }
    }
}

/** Set by the quick-pick chips; the map glides to it. */
private var pendingFocus by mutableStateOf<String?>(null)

@Composable
private fun MapButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).glass(CircleShape, strong = true).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}
