package app.openlane.vpn.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.ProxyConfig
import app.openlane.vpn.data.ProxyStore
import app.openlane.vpn.data.ProxyType
import app.openlane.vpn.data.SavedProxy
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.SplitMode
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.SettingRow
import app.openlane.vpn.ui.SwitchRow
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.ProxyCheck
import app.openlane.vpn.vpn.VpnController
import app.openlane.vpn.vpn.VpnStatus
import kotlinx.coroutines.launch

/**
 * Proxy mode's main card: the route your traffic takes (phone → proxy → internet) drawn live, with the
 * proxy's latency, where it exits and whether the secure connection through it checked out. "Test now"
 * runs a full check on demand.
 */
@Composable
fun ProxyRouteCard(cfg: ProxyConfig, st: VpnStatus, openProxy: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pal = LocalPalette.current
    val saved by ProxyStore.list.collectAsState()
    val info = saved.firstOrNull { it.key == SavedProxy.keyOf(cfg) }
    val latency by VpnController.latency.collectAsState()
    var testing by remember { mutableStateOf(false) }
    val on = st.phase == Phase.CONNECTED
    val green = if (pal.dark) Color(0xFF34E39A) else Color(0xFF0E9F6E)

    if (!cfg.enabled) {
        AppCard(onClick = openProxy) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Router, MaterialTheme.colorScheme.secondary, 46)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("No proxy yet", style = MaterialTheme.typography.titleMedium)
                    Text("Add an HTTP or SOCKS5 proxy. Openlane tests it, remembers it and shows its speed here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.Add, "Set up proxy", tint = MaterialTheme.colorScheme.primary)
            }
        }
        return
    }

    val ms = when {
        on && st.latencyMs != 0L -> st.latencyMs
        else -> info?.ms ?: 0L
    }
    val exitCc = (if (on) st.exit?.countryCode else null)?.takeIf { it.isNotBlank() } ?: info?.country.orEmpty()
    val exitIp = (if (on) st.exit?.ip else null) ?: info?.ip.orEmpty()

    AppCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (cfg.type == ProxyType.SOCKS5) "SOCKS5 proxy" else "HTTP proxy",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${cfg.host}:${cfg.port}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                StatusChip(
                    when {
                        on -> "Live"
                        st.phase == Phase.CONNECTING -> "Checking"
                        st.phase == Phase.PAUSED -> "Paused"
                        else -> "Ready"
                    },
                    if (on) green else MaterialTheme.colorScheme.onSurfaceVariant,
                    pulse = on,
                )
            }
            Spacer(Modifier.height(14.dp))
            RouteStrip(on, green, cfg, ms, exitCc, exitIp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(Modifier.weight(1f), Icons.Rounded.Speed, "Latency",
                    when { ms > 0 -> "$ms ms"; ms < 0 -> I18n.tr("No answer"); else -> "—" },
                    pingColor(ms.takeIf { it > 0 }?.toInt()), spark = if (on) latency else emptyList())
                MetricTile(Modifier.weight(1f), Icons.Rounded.Public, "Exit",
                    if (exitCc.isNotBlank()) "${Countries.flag(exitCc)} ${Countries.shortName(exitCc)}" else "—", MaterialTheme.colorScheme.secondary)
                MetricTile(Modifier.weight(1f), Icons.Rounded.GppGood, "Secure link",
                    when (info?.ok) { true -> I18n.tr("Verified"); false -> I18n.tr("Failed"); null -> "—" },
                    if (info?.ok == false) MaterialTheme.colorScheme.error else green)
            }
            if (st.switchedFrom.isNotBlank() && on) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Switched here because ${st.switchedFrom} stopped answering",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        testing = true
                        scope.launch {
                            val r = ProxyCheck.test(ctx, cfg)
                            ProxyStore.remember(cfg)
                            ProxyStore.record(cfg, r.ok, r.ms, r.ip, r.country)
                            testing = false
                            Toast.makeText(ctx, if (r.ok) I18n.tr("Proxy works") + " · ${r.ms} ms" else I18n.tr(r.message), Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !testing,
                ) {
                    if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Test now")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = openProxy) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit proxy")
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color, pulse: Boolean) {
    val inf = rememberInfiniteTransition(label = "chip")
    val a by inf.animateFloat(0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "dot")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color.copy(alpha = if (pulse) a else 0.7f)))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

/** Phone → proxy → internet, with light flowing along the line while it's on. */
@Composable
private fun RouteStrip(on: Boolean, green: Color, cfg: ProxyConfig, ms: Long, exitCc: String, exitIp: String) {
    val pal = LocalPalette.current
    val inf = rememberInfiniteTransition(label = "route")
    val flow by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "flow")
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.fillMaxWidth().height(86.dp)) {
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val y = size.height / 2
            val xs = listOf(size.width / 6f, size.width / 2f, size.width * 5f / 6f)
            for (i in 0..1) {
                val a = xs[i] + 26.dp.toPx(); val b = xs[i + 1] - 26.dp.toPx()
                if (on) {
                    drawLine(Brush.horizontalGradient(listOf(pal.accent.copy(alpha = 0.5f), green.copy(alpha = 0.5f)), a, b),
                        Offset(a, y), Offset(b, y), 3.dp.toPx(), StrokeCap.Round)
                    for (k in 0..2) {
                        val f = (flow + k / 3f) % 1f
                        val x = a + (b - a) * f
                        drawCircle(Brush.radialGradient(listOf(Color.White, green.copy(alpha = 0.9f), Color.Transparent), Offset(x, y), 7.dp.toPx()),
                            7.dp.toPx(), Offset(x, y))
                    }
                } else {
                    drawLine(line, Offset(a, y), Offset(b, y), 2.dp.toPx(), StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx())))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            RouteNode(Modifier.weight(1f), Icons.Rounded.Smartphone, "This phone", I18n.tr("All apps"), on, pal.accent)
            RouteNode(Modifier.weight(1f), Icons.Rounded.Router, cfg.type.label,
                if (ms > 0) "$ms ms" else cfg.host.take(16), on, pal.accent2)
            RouteNode(Modifier.weight(1f), null, if (exitCc.isNotBlank()) Countries.shortName(exitCc) else I18n.tr("Internet"),
                exitIp.ifBlank { I18n.tr("Not checked") }, on, green, flag = exitCc)
        }
    }
}

@Composable
private fun RouteNode(modifier: Modifier, icon: ImageVector?, title: String, sub: String, on: Boolean, tint: Color, flag: String = "") {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(46.dp).clip(CircleShape)
                .background(if (on) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                .border(1.5.dp, if (on) tint.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (flag.isNotBlank()) Text(Countries.flag(flag), fontSize = 22.sp)
            else Icon(icon ?: Icons.Rounded.Public, null, tint = if (on) tint else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MetricTile(modifier: Modifier, icon: ImageVector, label: String, value: String, color: Color, spark: List<Long> = emptyList()) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.09f))
            .border(1.dp, color.copy(alpha = 0.18f), RoundedCornerShape(16.dp)).padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (spark.size >= 2) {
            Spacer(Modifier.height(4.dp))
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val vals = spark.map { if (it < 0) 0f else it.toFloat() }
                val max = (vals.maxOrNull() ?: 1f).coerceAtLeast(1f)
                val p = Path()
                vals.forEachIndexed { i, v ->
                    val x = size.width * i / (vals.size - 1)
                    val y = size.height * (1f - v / max * 0.9f)
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

/** Every proxy you've used, newest first: tap to switch, long-press to forget. Plus "Add". */
@Composable
fun SavedProxiesRow(current: ProxyConfig, active: Boolean, openProxy: () -> Unit) {
    val ctx = LocalContext.current
    val list by ProxyStore.list.collectAsState()
    SectionTitle("Your proxies")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        list.forEach { s ->
            val selected = s.key == SavedProxy.keyOf(current) && current.enabled
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.width(150.dp).glass(shape)
                    .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                    .combinedClickable(
                        onClick = {
                            if (!selected) {
                                Settings.setProxy(s.cfg)
                                ProxyStore.remember(s.cfg)
                                if (active) VpnController.startProxy(ctx)
                                Toast.makeText(ctx, I18n.tr("Using") + " ${s.cfg.host}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onLongClick = {
                            if (!selected) {
                                ProxyStore.remove(s.cfg)
                                Toast.makeText(ctx, I18n.tr("Removed from your proxies"), Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.country.isNotBlank()) Text(Countries.flag(s.country), fontSize = 20.sp)
                    else Icon(Icons.Rounded.Router, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.weight(1f))
                    PingPill(s.ms.takeIf { it > 0 && s.ok != false }?.toInt())
                }
                Spacer(Modifier.height(6.dp))
                Text(s.cfg.host, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${s.cfg.type.label} · ${s.cfg.port}" + if (s.cfg.hasAuth) " · 🔒" else "",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
                if (selected) {
                    Spacer(Modifier.height(4.dp))
                    Text(if (active) "In use" else "Selected", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.width(110.dp).height(if (list.isEmpty()) 80.dp else 104.dp).clip(shape)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape)
                .combinedClickable(onClick = openProxy).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
            Text("Add proxy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (list.size > 1) {
        Text("Tap to switch · long-press to forget", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
    }
}

/** The switches that matter in proxy mode, in one place. */
@Composable
fun ProxyOptionsCard(openApps: () -> Unit) {
    val failover by Settings.proxyFailover.collectAsState()
    val viaProxy by Settings.vpnViaProxy.collectAsState()
    val split by Settings.splitMode.collectAsState()
    val apps by Settings.splitApps.collectAsState()
    SectionTitle("Proxy options")
    AppCard {
        Column {
            SwitchRow(Icons.Rounded.SwapHoriz, "Auto-switch proxy",
                "If this proxy stops answering for 30 s, move to your next saved proxy.", failover, onChange = Settings::setProxyFailover)
            SettingRow(Icons.AutoMirrored.Rounded.CallSplit, "Apps that use the proxy",
                when {
                    split == SplitMode.OFF || apps.isEmpty() -> I18n.tr("All apps")
                    split == SplitMode.INCLUDE -> "${apps.size} " + I18n.tr("apps only")
                    else -> I18n.tr("All apps except") + " ${apps.size}"
                },
                onClick = openApps,
            ) {}
            SwitchRow(Icons.Rounded.Shield, "Send the VPN through this proxy too",
                "For networks that block VPNs. Only TCP servers can be used this way.", viaProxy, onChange = Settings::setVpnViaProxy)
        }
    }
}
