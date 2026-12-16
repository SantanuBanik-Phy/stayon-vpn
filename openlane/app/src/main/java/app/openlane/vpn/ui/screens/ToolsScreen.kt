package app.openlane.vpn.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.openlane.vpn.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.Fmt
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.Pill
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.SettingRow
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.vpn.ExitInfo
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.Probes
import app.openlane.vpn.vpn.SpeedTest
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ToolsScreen(openLog: () -> Unit, openProxy: () -> Unit, openProton: () -> Unit = {}, openApps: () -> Unit = {}) {
    val splitMode by app.openlane.vpn.data.Settings.splitMode.collectAsState()
    val splitApps by app.openlane.vpn.data.Settings.splitApps.collectAsState()
    val protonInfo by app.openlane.vpn.data.ProtonAccount.info.collectAsState()
    val st by VpnController.status.collectAsState()
    val proxy by app.openlane.vpn.data.Settings.proxy.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var speed by remember { mutableStateOf<SpeedTest.Progress?>(null) }
    var speedErr by remember { mutableStateOf<String?>(null) }
    var speedJob by remember { mutableStateOf<Job?>(null) }
    var speedVia by remember { mutableStateOf("") }

    var ipInfo by remember { mutableStateOf<ExitInfo?>(null) }
    var ipBusy by remember { mutableStateOf(false) }
    var ipErr by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Tools", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 2.dp))

        // ---- Speed test ----
        SectionTitle("Speed test")
        AppCard {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val running = speedJob?.isActive == true
                val p = speed
                SpeedGauge(
                    value = when {
                        p == null -> 0L
                        p.stage == SpeedTest.Stage.DONE -> p.downBps ?: 0
                        else -> p.liveBps
                    },
                    label = when (p?.stage) {
                        null -> "Ready"
                        SpeedTest.Stage.PING -> "Measuring ping…"
                        SpeedTest.Stage.DOWNLOAD -> "Download"
                        SpeedTest.Stage.UPLOAD -> "Upload"
                        SpeedTest.Stage.DONE -> "Download"
                    },
                    fraction = p?.fraction ?: 0f,
                    color = if (p?.stage == SpeedTest.Stage.UPLOAD) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Metric(Icons.Rounded.Timer, "Ping", p?.pingMs?.let { "$it ms" } ?: "–", Amber)
                    Metric(Icons.Rounded.ArrowDownward, "Down", p?.downBps?.let { Fmt.rate(it) } ?: "–", MaterialTheme.colorScheme.primary)
                    Metric(Icons.Rounded.ArrowUpward, "Up", p?.upBps?.let { Fmt.rate(it) } ?: "–", MaterialTheme.colorScheme.secondary)
                }
                if (p?.jitterMs != null) {
                    Text("Jitter ${p.jitterMs} ms", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                speedErr?.let { Text(it, color = Coral, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(12.dp))
                if (running) {
                    OutlinedButton(onClick = { speedJob?.cancel(); speedJob = null }) { Text("Stop") }
                } else {
                    Button(onClick = {
                        speedErr = null
                        speed = null
                        speedVia = if (st.phase == Phase.CONNECTED) "through ${st.server?.countryName ?: "the VPN"}" else "without the VPN"
                        speedJob = scope.launch {
                            try {
                                SpeedTest.run { pr -> speed = pr }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                val m = e.message.orEmpty()
                                speedErr = if (m.startsWith("Couldn't") || m.startsWith("The speed")) m
                                    else "Speed test failed. Check the connection and try again."
                            } finally {
                                speedJob = null
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(if (p?.stage == SpeedTest.Stage.DONE) "Test again" else "Start test")
                    }
                }
                if (speedVia.isNotEmpty()) {
                    Text("Tested $speedVia · Cloudflare speed servers", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }

        // ---- IP check ----
        SectionTitle("Protection check")
        ProtectionCheckCard()

        SectionTitle("What websites see")
        AppCard {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.MyLocation, MaterialTheme.colorScheme.secondary, 44)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        val info = ipInfo
                        Text(info?.ip ?: "Check your public IP", style = MaterialTheme.typography.titleMedium)
                        Text(
                            info?.let { listOf(it.city, it.country).filter { s -> s.isNotBlank() }.joinToString(", ") + if (it.isp.isNotBlank()) " · ${it.isp}" else "" }
                                ?: "See the address and location websites get from you",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ipInfo?.let { info ->
                        IconButton(onClick = { clipboard.setText(AnnotatedString(info.ip)) }) { Icon(Icons.Rounded.ContentCopy, "Copy IP") }
                    }
                }
                ipErr?.let { Text(it, color = Coral, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                val conn = st.server
                val info = ipInfo
                if (info != null && st.phase == Phase.CONNECTED && conn != null && !conn.custom) {
                    val ok = info.countryCode.equals(conn.countryCode, ignoreCase = true)
                    Row(Modifier.padding(top = 10.dp)) {
                        Pill(if (ok) "Matches ${conn.countryName}" else "Server says ${conn.countryName}", if (ok) MaterialTheme.colorScheme.primary else Amber)
                    }
                } else if (info != null && st.phase != Phase.CONNECTED) {
                    Row(Modifier.padding(top = 10.dp)) { Pill("VPN is off: this is your real address", Coral) }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(enabled = !ipBusy, onClick = {
                    ipBusy = true; ipErr = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Probes.exitInfo(null) }
                        if (r == null) ipErr = "Couldn't reach the IP lookup services." else ipInfo = r
                        ipBusy = false
                    }
                }) {
                    if (ipBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(if (ipInfo == null) "Check now" else "Check again")
                }
            }
        }

        // ---- Connection details ----
        SectionTitle("Data used")
        UsageCard()

        SectionTitle("This week")
        WeeklyStatsCard()
        SectionTitle("Recent connections")
        HistoryCard()

        SectionTitle("Connection")
        AppCard {
            Column(Modifier.padding(vertical = 4.dp)) {
                val s = st.server
                if (!st.isActive || s == null) {
                    Text("Not connected. Details about the tunnel show here while the VPN is on.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp))
                } else {
                    Detail(Icons.Rounded.Router, "Server", "${s.flag} ${s.countryName} · ${s.ip}:${s.port} ${s.proto}")
                    if (st.localIp.isNotBlank()) Detail(Icons.Rounded.Lan, "Tunnel address", st.localIp)
                    if (st.dns.isNotEmpty()) Detail(Icons.Rounded.Dns, "DNS", st.dns.joinToString(", "))
                    if (st.connectedSince > 0) Detail(Icons.Rounded.Timer, "Connected for", Fmt.duration(System.currentTimeMillis() - st.connectedSince))
                    Detail(Icons.Rounded.ArrowDownward, "Downloaded", Fmt.bytes(st.bytesIn))
                    Detail(Icons.Rounded.ArrowUpward, "Uploaded", Fmt.bytes(st.bytesOut))
                    if (!s.custom && s.operator.isNotBlank()) {
                        Text("Volunteer note: ${s.operator.take(160)}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (st.isActive && st.mode == app.openlane.vpn.vpn.Mode.PROXY) Detail(Icons.Rounded.Router, "Proxy-only mode", st.proxyLabel)
                else if (st.isActive && app.openlane.vpn.data.Settings.vpnProxy() != null) Detail(Icons.Rounded.Router, "Through proxy", proxy.label)
                SettingRow(Icons.Rounded.Router, "Proxy", if (proxy.enabled) "Saved · ${proxy.label}" else "Not set up · proxy-only mode, or networks that block VPNs", onClick = openProxy)
                SettingRow(Icons.Rounded.Router, "Proton VPN account",
                    if (protonInfo.saved) "Login saved · ${protonInfo.maskedUser}" else "Add your Proton login (free or paid)", onClick = openProton)
                SettingRow(Icons.AutoMirrored.Rounded.CallSplit, "Split tunnelling", when {
                    splitMode == app.openlane.vpn.data.SplitMode.OFF || splitApps.isEmpty() -> "All apps use Openlane · tap to pick apps"
                    splitMode == app.openlane.vpn.data.SplitMode.EXCLUDE -> "${splitApps.size} ${if (splitApps.size == 1) "app skips" else "apps skip"} the VPN"
                    else -> "Only ${splitApps.size} ${if (splitApps.size == 1) "app uses" else "apps use"} the VPN"
                }, onClick = openApps)
                SettingRow(Icons.AutoMirrored.Rounded.ReceiptLong, "Connection log", "See every step, copy it for help", onClick = openLog)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SpeedGauge(value: Long, label: String, fraction: Float, color: androidx.compose.ui.graphics.Color) {
    val mbps = value * 8 / 1_000_000f
    // Log-ish scale so 1 Mbps and 300 Mbps both move the needle.
    val target = (kotlin.math.ln(1f + mbps) / kotlin.math.ln(1f + 500f)).coerceIn(0f, 1f)
    val sweep by animateFloatAsState(target, tween(400), label = "gauge")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(210.dp, 150.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.size(200.dp)) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 150f, 240f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(
                Brush.sweepGradient(listOf(color.copy(alpha = 0.5f), color, color.copy(alpha = 0.5f))),
                150f, 240f * sweep, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (fraction > 0f && fraction < 1f) {
                drawArc(color.copy(alpha = 0.35f), 150f, 240f * fraction, false,
                    Offset(inset + stroke * 1.2f, inset + stroke * 1.2f),
                    Size(arcSize.width - stroke * 2.4f, arcSize.height - stroke * 2.4f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Column(Modifier.padding(bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (mbps >= 100) "%.0f".format(mbps) else "%.1f".format(mbps), fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
            Text("Mbps · $label", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Metric(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, tint: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Detail(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}


/** Data through Openlane today, this month, and a 7-day bar chart. Counted on the phone only. */
@Composable
private fun UsageCard() {
    val u by app.openlane.vpn.data.Usage.totals.collectAsState()
    val pal = app.openlane.vpn.ui.theme.LocalPalette.current
    AppCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Today", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.bytes(u.today), style = MaterialTheme.typography.headlineSmall)
                }
                Column(Modifier.weight(1f)) {
                    Text("This month", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.bytes(u.month), style = MaterialTheme.typography.headlineSmall)
                }
            }
            Spacer(Modifier.height(14.dp))
            val max = (u.days.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                u.days.forEachIndexed { i, (day, bytes) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val frac = (bytes.toFloat() / max).coerceIn(0.04f, 1f)
                        Box(
                            Modifier.fillMaxWidth().height((52 * frac).dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                                .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                                    if (i == u.days.lastIndex) listOf(pal.accent, pal.accent2) else listOf(pal.accent2.copy(alpha = 0.55f), pal.accent3.copy(alpha = 0.35f))))
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(dayLabel(day), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Counted on this phone only, for the VPN and proxy-only mode.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun dayLabel(yyyymmdd: String): String = runCatching {
    val d = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).parse(yyyymmdd)!!
    java.text.SimpleDateFormat("EEE", app.openlane.vpn.data.I18n.locale()).format(d)
}.getOrDefault("")
