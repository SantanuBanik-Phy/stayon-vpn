package app.stayon.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stayon.vpn.data.IpInfo
import app.stayon.vpn.data.Net
import app.stayon.vpn.data.Server
import app.stayon.vpn.data.VpnGate
import app.stayon.vpn.data.flagOf
import app.stayon.vpn.vpn.Phase
import app.stayon.vpn.vpn.VpnController
import app.stayon.vpn.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun HomeScreen(act: MainActivity, state: VpnState, personal: List<Server.Personal>, onPickServer: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ip by remember { mutableStateOf<IpInfo?>(null) }
    var ipLoading by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var speed by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(state.phase) {
        if (state.phase == Phase.CONNECTED || state.phase == Phase.DISCONNECTED || state.phase == Phase.PAUSED) {
            ipLoading = true; delay(1200); ip = Net.ipInfo(); ipLoading = false
            // Fill in the country of your own server automatically from where it really exits.
            val s = state.server
            if (state.phase == Phase.CONNECTED && s is Server.Personal && s.countryCode.isBlank() && ip != null) {
                VpnController.prefs.savePersonal(VpnController.prefs.personalServers().map {
                    if (it.id == s.id) it.copy(countryCode = ip!!.countryCode) else it
                })
            }
        }
        if (state.phase != Phase.CONNECTED) speed = null
    }

    val server = state.server ?: VpnController.prefs.lastServer ?: personal.firstOrNull()
    val on = state.phase == Phase.CONNECTED
    val busy = state.phase == Phase.CONNECTING || state.phase == Phase.RECONNECTING

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("StayOn", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(" VPN", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Mint)
            Spacer(Modifier.weight(1f))
            StatusPill(state.phase)
        }
        Spacer(Modifier.height(28.dp))

        PowerButton(state.phase) {
            when {
                on || busy -> VpnController.disconnect()
                state.phase == Phase.PAUSED -> VpnController.resumeNow()
                server != null -> act.requestConnect(server)
                else -> scope.launch { quickFree(act) }
            }
        }

        Spacer(Modifier.height(18.dp))
        val headline = when (state.phase) {
            Phase.CONNECTED -> "You're protected"
            Phase.CONNECTING -> "Connecting…"
            Phase.RECONNECTING -> "Reconnecting…"
            Phase.PAUSED -> "Paused · back on in ${clock(state.pausedUntil - now).removePrefix("00:")}"
            Phase.ERROR -> "Not protected"
            Phase.DISCONNECTED -> "Tap to connect"
        }
        Text(headline, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (on) Mint else Color.White)
        val sub = when (state.phase) {
            Phase.CONNECTED -> clock(now - state.connectedAt)
            Phase.ERROR, Phase.RECONNECTING -> state.message ?: ""
            else -> ""
        }
        if (sub.isNotEmpty()) Text(sub, color = if (state.phase == Phase.ERROR) Rose else TextDim, fontSize = 15.sp, textAlign = TextAlign.Center)

        if (on) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 15, 60).forEach { m ->
                    AssistChip(
                        onClick = { VpnController.pause(m) },
                        label = { Text("Pause $m min") },
                        colors = AssistChipDefaults.assistChipColors(containerColor = Surface2, labelColor = Color.White),
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        ServerCard(server, onPickServer)
        Spacer(Modifier.height(12.dp))
        IpCard(ip, ipLoading, state, server)

        if (on) {
            Spacer(Modifier.height(12.dp))
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Speed, null, tint = Sky)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Speed test", fontWeight = FontWeight.SemiBold)
                        val (rx, tx) = remember(now / 2000) { VpnController.stats() }
                        Text(
                            speed ?: if (rx + tx > 0) "↓ ${bytes(rx)}   ↑ ${bytes(tx)}" else "Check your real download speed",
                            color = TextDim, fontSize = 13.sp,
                        )
                    }
                    OutlinedButton(enabled = !testing, onClick = {
                        testing = true
                        scope.launch { speed = speedTest(); testing = false }
                    }) { Text(if (testing) "Testing…" else "Test") }
                }
            }
        }

        if (personal.isEmpty() && !on) {
            Spacer(Modifier.height(12.dp))
            Card(border = Mint.copy(alpha = .4f)) {
                Text("Get your own private, fast server for \$0", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Free worldwide servers work right away. For a private server only you use, " +
                        "follow the 15-minute Oracle Cloud guide in Settings, then scan its QR code.",
                    color = TextDim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { quickFree(act) } }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) {
                        Text("Fastest free server", color = Bg)
                    }
                    OutlinedButton(onClick = { act.scanQr() }) { Text("Scan QR") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Connects to the best free VPN Gate server right now. */
suspend fun quickFree(act: MainActivity) {
    var list = VpnGate.cached(act)
    if (list.isEmpty()) list = runCatching { VpnGate.fetch(act) }.getOrDefault(emptyList())
    val best = VpnGate.fastest(list)
    if (best == null) act.toast("Couldn't load free servers. Check your internet.") else act.requestConnect(best)
}

private suspend fun speedTest(): String = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = 25_000_000
        val c = URL("https://speed.cloudflare.com/__down?bytes=$bytes").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000
        val t0 = System.nanoTime()
        var total = 0L
        c.inputStream.use { s ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf); if (n < 0) break
                total += n
                if (System.nanoTime() - t0 > 10_000_000_000L) break
            }
        }
        c.disconnect()
        val secs = (System.nanoTime() - t0) / 1e9
        "↓ %.1f Mbps".format(total * 8 / secs / 1e6)
    }.getOrElse { "Speed test failed" }
}

@Composable
private fun StatusPill(phase: Phase) {
    val (txt, col) = when (phase) {
        Phase.CONNECTED -> "PROTECTED" to Mint
        Phase.CONNECTING, Phase.RECONNECTING -> "CONNECTING" to Amber
        Phase.PAUSED -> "PAUSED" to Amber
        else -> "UNPROTECTED" to Rose
    }
    Text(
        txt, color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(col.copy(alpha = .15f)).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun PowerButton(phase: Phase, onClick: () -> Unit) {
    val on = phase == Phase.CONNECTED
    val busy = phase == Phase.CONNECTING || phase == Phase.RECONNECTING
    val col by animateColorAsState(
        when { on -> Mint; busy || phase == Phase.PAUSED -> Amber; phase == Phase.ERROR -> Rose; else -> Sky },
        label = "col",
    )
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "s")

    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            if (on || busy) {
                drawCircle(col.copy(alpha = (1 - pulse) * .35f), radius = r * (.62f + .38f * pulse))
            }
            drawCircle(col.copy(alpha = .10f), radius = r * .78f)
            if (busy) {
                drawArc(col, spin, 90f, false, style = Stroke(10f),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width / 2 - r * .74f, size.height / 2 - r * .74f),
                    size = androidx.compose.ui.geometry.Size(r * 1.48f, r * 1.48f))
            }
        }
        Box(
            Modifier.size(150.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(col.copy(alpha = .9f), col.copy(alpha = .55f))))
                .border(3.dp, Color.White.copy(alpha = .15f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PowerSettingsNew, "Connect", tint = Bg, modifier = Modifier.size(70.dp))
        }
    }
}

@Composable
private fun ServerCard(server: Server?, onPick: () -> Unit) {
    Card(Modifier.clickable(onClick = onPick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(server?.let { flagOf(it.countryCode) } ?: "🌐", fontSize = 30.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (server) {
                        is Server.Free -> server.countryName
                        is Server.Personal -> server.name
                        null -> "Choose a location"
                    },
                    fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                )
                Text(
                    when (server) {
                        is Server.Free -> "Free worldwide · ${server.pingMs} ms · ${mbps(server.speedBps)}"
                        is Server.Personal -> "My private server · WireGuard"
                        null -> "Private or free worldwide servers"
                    },
                    color = TextDim, fontSize = 13.sp,
                )
            }
            Icon(Icons.Filled.ChevronRight, null, tint = TextDim)
        }
    }
}

@Composable
private fun IpCard(ip: IpInfo?, loading: Boolean, state: VpnState, server: Server?) {
    Card {
        Text("What websites see", color = TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        if (loading) { Text("Checking…", color = TextDim); return@Card }
        if (ip == null) { Text("Couldn't check right now", color = TextDim); return@Card }
        Text("${flagOf(ip.countryCode)}  ${ip.ip}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(listOf(ip.city, ip.country).filter { it.isNotBlank() }.joinToString(", ") + if (ip.isp.isNotBlank()) " · ${ip.isp}" else "", color = TextDim, fontSize = 13.sp)
        if (state.phase == Phase.CONNECTED && server != null && server.countryCode.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            val match = server.countryCode.equals(ip.countryCode, true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (match) Icons.Filled.VerifiedUser else Icons.Filled.Warning, null, tint = if (match) Mint else Amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (match) "Verified: you really exit in ${ip.country}"
                    else "Server is listed as ${server.countryCode} but you exit in ${ip.countryCode}",
                    color = if (match) Mint else Amber, fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    border: Color? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    var m = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
    if (border != null) m = m.border(1.dp, border, RoundedCornerShape(18.dp))
    Column(m.padding(16.dp), content = content)
}
