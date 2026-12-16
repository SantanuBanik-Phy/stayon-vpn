package app.openlane.vpn.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.SectionTitle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.ThemeGallery
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.openlane.vpn.ui.theme.LocalPalette
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import app.openlane.vpn.ui.FlagBubble
import app.openlane.vpn.ui.Fmt
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.Pill
import app.openlane.vpn.ui.StatTile
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.Azure
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.Mode
import app.openlane.vpn.data.HomeMode
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import app.openlane.vpn.data.VpnProvider
import androidx.compose.material.icons.rounded.Router
import app.openlane.vpn.vpn.VpnController
import app.openlane.vpn.vpn.VpnStatus
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onConnect: (Target) -> Unit,
    onProxy: () -> Unit,
    openServers: () -> Unit,
    openProxy: () -> Unit,
    openProton: () -> Unit,
    openApps: () -> Unit = {},
    openTools: () -> Unit = {},
) {
    val st by VpnController.status.collectAsState()
    val mode by Settings.homeMode.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 18.dp),
    ) {
        Header(st)
        Spacer(Modifier.height(12.dp))
        ModeSwitch(mode) { Settings.setHomeMode(it) }
        Spacer(Modifier.height(8.dp))
        when (mode) {
            HomeMode.VPN -> VpnHome(st, onConnect, openServers, openProton, openApps, openTools)
            HomeMode.PROXY -> ProxyHome(st, onProxy, openProxy)
        }
        Text(
            "No ads · No account needed · No time limits",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        )
    }
}

@Composable
private fun VpnHome(st: VpnStatus, onConnect: (Target) -> Unit, openServers: () -> Unit, openProton: () -> Unit, openApps: () -> Unit, openTools: () -> Unit) {
    val lastTarget by Settings.lastTarget.collectAsState()
    val favorites by Settings.favorites.collectAsState()
    val servers by ServerRepository.vpnGate.collectAsState()
    val provider by Settings.provider.collectAsState()
    val proton by ProtonAccount.info.collectAsState()
    val ctx = LocalContext.current
    // While proxy-only mode runs, the VPN side shows as off.
    val vst = if (st.mode == Mode.VPN) st else VpnStatus()
    LaunchedEffect(vst.target, vst.isActive) {
        val t = vst.target
        if (vst.isActive && t != null) Settings.setProvider(if (t.isProton) VpnProvider.PROTON else VpnProvider.FREE)
    }
    val last = lastTarget?.let { Target.decode(it) }
    val selected: Target = when {
        vst.isActive && vst.target != null -> vst.target
        provider == VpnProvider.PROTON -> last?.takeIf { it.isProton } ?: Target.Proton(null)
        else -> last?.takeIf { !it.isProton } ?: Target.Best
    }
    val needsProtonLogin = selected.isProton && !proton.saved

    ProviderSwitch(provider) { Settings.setProvider(it) }
    Spacer(Modifier.height(6.dp))
    if (st.mode == Mode.PROXY && st.isActive) {
        Banner(Icons.Rounded.Router, Azure, "Proxy-only mode is on", "Connecting the VPN switches proxy mode off.")
    }
    PowerHero(vst, HeroText.VPN) {
        when {
            vst.phase == Phase.PAUSED -> VpnController.resume(ctx)
            vst.isActive -> VpnController.disconnect(ctx)
            needsProtonLogin -> openProton()
            else -> onConnect(selected)
        }
    }
    Spacer(Modifier.height(18.dp))

    if (vst.blocking && vst.phase != Phase.CONNECTED) {
        Banner(Icons.Rounded.Lock, Amber, "Kill switch on", "Internet is held until a server answers, so nothing leaks.")
        Spacer(Modifier.height(12.dp))
    }
    if (vst.phase == Phase.FAILED && vst.error != null) {
        FailedCard(vst.error ?: "", onRetry = { onConnect(selected) },
            alt = if (selected.isProton) "Fastest Proton" else "Fastest anywhere",
            onAlt = { if (selected.isProton) { if (proton.saved) onConnect(Target.Proton(null)) else openProton() } else onConnect(Target.Best) },
            extra = if (selected.isProton) ("Proton login" to openProton) else null)
        Spacer(Modifier.height(12.dp))
    }

    if (!vst.isActive) {
        SessionSummaryCard()
        if (app.openlane.vpn.data.History.justEnded.collectAsState().value != null) Spacer(Modifier.height(12.dp))
    }
    LocationCard(vst, selected, onClick = if (selected.isProton) openProton else openServers)
    if (selected.isProton) ProtonAccountLine(openProton)
    SplitLine(openApps)
    Spacer(Modifier.height(12.dp))

    ConnectedDetails(vst, Mode.VPN)

    if (vst.isActive) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = { VpnController.next(ctx) }, modifier = Modifier.weight(1f), enabled = vst.phase != Phase.PAUSED) {
                Icon(Icons.Rounded.SkipNext, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Next server")
            }
            if (vst.phase == Phase.PAUSED) {
                FilledTonalButton(onClick = { VpnController.resume(ctx) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Resume")
                }
            } else {
                FilledTonalButton(onClick = { VpnController.pause(ctx, 15) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pause 15 min")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    RouteMapCard(vst)
    Spacer(Modifier.height(4.dp))
    // Shortcuts sit below the live connection details, so Next server / Pause stay right under the location.
    SectionTitle("Shortcuts")
    QuickActions(openTools, openApps)
    Spacer(Modifier.height(18.dp))

    when (provider) {
        VpnProvider.FREE -> {
            if (!vst.isActive) {
                QuickConnect(favorites, servers.map { it.countryCode }.toSet(), onConnect)
                Spacer(Modifier.height(18.dp))
            }
            FastestServers(onConnect)
        }
        VpnProvider.PROTON -> {
            if (!proton.saved) {
                ProtonSetupCard(openProton)
                Spacer(Modifier.height(16.dp))
            }
            ProtonCountryGrid(onConnect = { t -> if (proton.saved) onConnect(t) else openProton() }, active = vst.isActive)
        }
    }
}

@Composable
private fun ProxyHome(st: VpnStatus, onProxy: () -> Unit, openProxy: () -> Unit) {
    val cfg by Settings.proxy.collectAsState()
    val ctx = LocalContext.current
    val pst = if (st.mode == Mode.PROXY) st else VpnStatus(mode = Mode.PROXY)
    Spacer(Modifier.height(6.dp))
    if (st.mode == Mode.VPN && st.isActive) {
        Banner(Icons.Rounded.Shield, Azure, "The VPN is on", "Starting proxy-only mode switches the VPN off.")
    }
    PowerHero(pst, HeroText.PROXY) {
        when {
            pst.phase == Phase.PAUSED -> VpnController.resume(ctx)
            pst.isActive -> VpnController.disconnect(ctx)
            !cfg.enabled -> openProxy()
            else -> onProxy()
        }
    }
    Spacer(Modifier.height(18.dp))
    if (pst.phase == Phase.FAILED && pst.error != null) {
        FailedCard(pst.error ?: "", onRetry = onProxy, alt = "Edit proxy", onAlt = openProxy)
        Spacer(Modifier.height(12.dp))
    }
    ProxyCard(cfg, openProxy)
    Spacer(Modifier.height(12.dp))
    ConnectedDetails(pst, Mode.PROXY)
    if (pst.isActive) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (pst.phase == Phase.PAUSED) {
                FilledTonalButton(onClick = { VpnController.resume(ctx) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Resume")
                }
            } else {
                FilledTonalButton(onClick = { VpnController.pause(ctx, 15) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pause 15 min")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    ProxyNote()
}

@Composable
private fun ConnectedDetails(st: VpnStatus, mode: Mode) {
    AnimatedVisibility(visible = st.phase == Phase.CONNECTED) {
        Column {
            ExitCard(st, viaProxy = mode == Mode.PROXY)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Modifier.weight(1f), Icons.Rounded.ArrowDownward, "Download", Fmt.rate(st.rateIn), MaterialTheme.colorScheme.primary)
                StatTile(Modifier.weight(1f), Icons.Rounded.ArrowUpward, "Upload", Fmt.rate(st.rateOut), MaterialTheme.colorScheme.secondary)
                StatTile(Modifier.weight(1f), Icons.Rounded.DataUsage, "Used", Fmt.bytes(st.bytesIn + st.bytesOut), Amber)
            }
            Spacer(Modifier.height(12.dp))
            TrafficGraph()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FailedCard(error: String, onRetry: () -> Unit, alt: String, onAlt: () -> Unit, extra: Pair<String, () -> Unit>? = null) {
    AppCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = Coral)
                Spacer(Modifier.width(8.dp))
                Text("Couldn't connect", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRetry, modifier = Modifier.weight(1f)) { Text("Try again", maxLines = 1) }
                OutlinedButton(onClick = onAlt, modifier = Modifier.weight(1f)) { Text(alt, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            extra?.let { (label, go) ->
                TextButton(onClick = go, modifier = Modifier.fillMaxWidth()) { Text(label, maxLines = 1) }
            }
        }
    }
}

/** Words on the big button, per mode. */
private enum class HeroText(
    val connected: String, val connecting: String, val idle: String, val idleSub: String,
    val actionOn: String, val actionOff: String,
) {
    VPN("Protected", "Connecting…", "Not protected", "Tap to connect", "Connect", "Disconnect"),
    PROXY("Proxy on", "Starting proxy…", "Proxy off", "Tap to send every app through your proxy", "Start proxy", "Stop proxy"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Header(st: VpnStatus) {
    val pal = LocalPalette.current
    var themes by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        app.openlane.vpn.ui.OpenlaneLogo(size = 42.dp, shine = st.phase == Phase.CONNECTED)
        Spacer(Modifier.width(10.dp))
        Column {
            Text("Openlane", style = MaterialTheme.typography.titleLarge.copy(
                brush = Brush.linearGradient(pal.gradient), fontWeight = FontWeight.Bold))
            Text(
                when {
                    st.phase == Phase.CONNECTED && st.mode == Mode.PROXY -> "Proxy on"
                    st.phase == Phase.CONNECTED -> "Protected · ${st.server?.countryName ?: ""}"
                    st.isActive -> "Connecting…"
                    else -> "Free VPN · no sign-up"
                },
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        if (st.isActive && st.mode == Mode.PROXY) { Pill("PROXY", MaterialTheme.colorScheme.secondary); Spacer(Modifier.width(6.dp)) }
        else if (st.isActive && st.server?.proton == true) { Pill("PROTON", ProtonViolet); Spacer(Modifier.width(6.dp)) }
        // One tap between dark and light.
        Box(
            Modifier.size(38.dp).glass(CircleShape).clickable {
                Settings.setAppearance(if (pal.dark) app.openlane.vpn.data.Appearance.LIGHT else app.openlane.vpn.data.Appearance.DARK)
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (pal.dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = if (pal.dark) "Light mode" else "Dark mode",
                tint = if (pal.dark) Color(0xFFFFD166) else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(38.dp).glass(CircleShape).clickable { themes = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Palette, contentDescription = "Themes", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
    }
    if (themes) {
        ModalBottomSheet(onDismissRequest = { themes = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
                Text("Choose a theme", style = MaterialTheme.typography.titleLarge)
                Text("Applies instantly. More options in Settings.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                app.openlane.vpn.ui.AppearancePicker()
                Spacer(Modifier.height(14.dp))
                ThemeGallery(columns = 5)
            }
        }
    }
}

@Composable
private fun PowerHero(st: VpnStatus, words: HeroText, onToggle: () -> Unit) {
    val pal = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val target = when (st.phase) {
        Phase.CONNECTED -> pal.accent
        Phase.CONNECTING, Phase.RECONNECTING -> Amber
        // Not connected (idle, paused or after a failure): the bright brand colour, never a dim red.
        Phase.PAUSED, Phase.FAILED, Phase.IDLE -> pal.accent2
    }
    val color by animateColorAsState(target, tween(600), label = "ring")
    var lastPhase by remember { mutableStateOf(st.phase) }
    LaunchedEffect(st.phase) {
        if (st.phase == Phase.CONNECTED && lastPhase != Phase.CONNECTED) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        lastPhase = st.phase
    }
    val busy = st.phase == Phase.CONNECTING || st.phase == Phase.RECONNECTING
    val connected = st.phase == Phase.CONNECTED
    val inf = rememberInfiniteTransition(label = "spin")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spin")
    // While protected the button shines: a band of light glides across it. No pulsing.
    val shine by app.openlane.vpn.ui.rememberShine(connected)

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(236.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension / 2
                val ring = Brush.sweepGradient(pal.gradient + pal.gradient.first(), c)
                // steady soft glow
                drawCircle(
                    Brush.radialGradient(listOf(color.copy(alpha = if (connected) 0.40f else 0.20f), Color.Transparent), c, r),
                    radius = r, center = c,
                )
                drawCircle(color.copy(alpha = 0.10f), radius = r * 0.94f, center = c, style = Stroke(width = 1.dp.toPx()))
                when {
                    busy -> {
                        drawCircle(color.copy(alpha = 0.18f), radius = r * 0.80f, center = c, style = Stroke(width = 2.dp.toPx()))
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, color), c),
                            startAngle = spin, sweepAngle = 260f, useCenter = false,
                            topLeft = Offset(c.x - r * 0.80f, c.y - r * 0.80f),
                            size = androidx.compose.ui.geometry.Size(r * 1.6f, r * 1.6f),
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    connected -> {
                        drawCircle(ring, radius = r * 0.80f, center = c, alpha = 0.30f, style = Stroke(width = 14.dp.toPx()))
                        drawCircle(ring, radius = r * 0.80f, center = c, style = Stroke(width = 4.dp.toPx()))
                        drawCircle(Color.White.copy(alpha = 0.45f), radius = r * 0.80f, center = c, style = Stroke(width = 1.dp.toPx()))
                    }
                    else -> {
                        drawCircle(ring, radius = r * 0.80f, center = c, alpha = 0.18f, style = Stroke(width = 10.dp.toPx()))
                        drawCircle(ring, radius = r * 0.80f, center = c, alpha = 0.9f, style = Stroke(width = 3.dp.toPx()))
                    }
                }
            }
            Box(
                Modifier.size(140.dp)
                    .then(
                        if (connected) Modifier.clip(CircleShape).background(Brush.linearGradient(pal.gradient))
                        else Modifier.glass(CircleShape, strong = true)
                            .border(2.dp, Brush.sweepGradient(pal.gradient + pal.gradient.first()), CircleShape)
                    )
                    .drawWithContent {
                        val w = size.width
                        val mid = Offset(w / 2, w / 2)
                        if (!connected) {
                            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), mid, w * 0.5f), w / 2, mid)
                        }
                        drawContent()
                        if (connected) {
                            // glossy top highlight, and a band of light gliding across
                            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                                Offset(w * 0.32f, w * 0.25f), w * 0.5f), radius = w / 2, center = mid)
                            if (shine > -0.5f) {
                                val x = shine * w
                                drawCircle(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                                    Offset(x - w * 0.28f, x - w * 0.28f), Offset(x + w * 0.28f, x + w * 0.28f)), radius = w / 2, center = mid)
                            }
                        }
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggle()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, contentDescription = if (st.isActive) words.actionOff else words.actionOn,
                    tint = if (connected) MaterialTheme.colorScheme.onPrimary else color,
                    modifier = Modifier.size(64.dp),
                )
            }
        }
        val title = when (st.phase) {
            Phase.CONNECTED -> words.connected
            Phase.CONNECTING -> words.connecting
            Phase.RECONNECTING -> "Reconnecting…"
            Phase.PAUSED -> "Paused"
            Phase.FAILED -> if (words == HeroText.PROXY) words.idle else "Not connected"
            Phase.IDLE -> words.idle
        }
        Text(title, style = MaterialTheme.typography.headlineMedium,
            color = if (st.phase == Phase.IDLE || st.phase == Phase.FAILED) MaterialTheme.colorScheme.onSurface else color)
        Spacer(Modifier.height(4.dp))
        if (st.phase == Phase.CONNECTED) {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(st.connectedSince) {
                while (true) { now = System.currentTimeMillis(); delay(1000) }
            }
            Text(Fmt.duration(now - st.connectedSince), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val sub = when (st.phase) {
                Phase.CONNECTING -> buildString {
                    append(st.detail)
                    if (st.attempts > 1) append("  ·  ${st.attempt}/${st.attempts}")
                }
                Phase.PAUSED -> "Tap to resume now"
                Phase.IDLE -> words.idleSub
                // The card below explains what went wrong; keep the hero short.
                Phase.FAILED -> if (st.error != null) "Tap to try again" else st.detail
                else -> st.detail
            }
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun LocationCard(st: VpnStatus, selected: Target, onClick: () -> Unit) {
    val live by ServerRepository.livePing.collectAsState()
    val protonPing by ProtonServers.ping.collectAsState()
    val places by app.openlane.vpn.data.Geo.places.collectAsState()
    val server = st.server?.takeIf { st.isActive }
    val (flag, title, sub) = when {
        server != null -> Triple(
            server.flag,
            if (server.custom) server.name else Countries.name(server.countryCode, server.countryName.ifBlank { server.name }),
            buildString {
                append(
                    if (server.proton) listOf(server.city, server.shortName).filter { it.isNotBlank() }.joinToString(" · ")
                    else places[server.ip]?.label?.takeIf { it.isNotBlank() } ?: server.shortName
                )
                append(" · "); append(server.proto.name)
            },
        )
        selected is Target.Proton && selected.code != null -> Triple(Countries.flag(selected.code), Countries.name(selected.code), "Proton · fastest server in this country")
        selected is Target.Proton -> Triple("⚡", "Fastest Proton server", "Proton VPN · picked by ping")
        selected is Target.Country -> Triple(Countries.flag(selected.code), Countries.name(selected.code), "Best server in this country")
        selected is Target.Single -> ServerRepository.find(selected.serverId)?.let { s ->
            Triple(s.flag, if (s.custom) s.name else Countries.name(s.countryCode, s.countryName.ifBlank { s.name }), s.shortName)
        } ?: Triple("⚡", "Fastest location", "Picked by speed, ping and load")
        else -> Triple("⚡", "Fastest location", "Picked by speed, ping and load")
    }
    AppCard(onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            FlagBubble(flag, 46)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (st.isActive) "Connected location" else "Selected location", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (server != null) {
                PingPill(if (server.proton) protonPing[server.name] else live[server.id] ?: server.pingMs.takeIf { it > 0 })
                Spacer(Modifier.width(6.dp))
            } else {
                Text("Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Icon(Icons.Rounded.KeyboardArrowRight, "Change location", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ExitCard(st: VpnStatus, viaProxy: Boolean = false) {
    val exit = st.exit
    AppCard {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                exit == null -> IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.onSurfaceVariant)
                exit.matches == false -> IconBadge(Icons.Rounded.Warning, Amber)
                else -> IconBadge(Icons.Rounded.CheckCircle, MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (exit == null) {
                    Text(if (st.checkingExit) "Checking your new location…" else "Location check unavailable", style = MaterialTheme.typography.titleSmall)
                    Text("Tunnel address ${st.localIp}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(if (viaProxy) "Apps are seen at  ${exit.ip}" else "Your IP  ${exit.ip}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOf(exit.city, exit.country).filter { it.isNotBlank() }.joinToString(", ") +
                            (if (exit.isp.isNotBlank()) "  ·  ${exit.isp}" else ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    )
                }
            }
            if (exit != null) {
                when (exit.matches) {
                    true -> Pill("Verified", MaterialTheme.colorScheme.primary)
                    false -> Pill("Differs", Amber)
                    null -> Pill("Checked", MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

@Composable
private fun TrafficGraph() {
    val history by VpnController.history.collectAsState()
    val down = MaterialTheme.colorScheme.primary
    val up = MaterialTheme.colorScheme.secondary
    AppCard {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Live traffic", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(8.dp).clip(CircleShape).background(down)); Spacer(Modifier.width(4.dp))
                Text("down", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(8.dp).clip(CircleShape).background(up)); Spacer(Modifier.width(4.dp))
                Text("up", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                if (history.size < 2) return@Canvas
                val max = history.maxOf { maxOf(it.first, it.second) }.coerceAtLeast(1024L).toFloat()
                val step = size.width / 59f
                fun series(sel: (Pair<Long, Long>) -> Long, col: Color) {
                    val line = Path()
                    val area = Path()
                    val start = 60 - history.size
                    history.forEachIndexed { i, p ->
                        val x = (start + i) * step
                        val y = size.height - (sel(p) / max) * size.height * 0.92f
                        if (i == 0) { line.moveTo(x, y); area.moveTo(x, size.height); area.lineTo(x, y) } else { line.lineTo(x, y); area.lineTo(x, y) }
                    }
                    area.lineTo((start + history.size - 1) * step, size.height)
                    area.close()
                    drawPath(area, Brush.verticalGradient(listOf(col.copy(alpha = 0.28f), Color.Transparent)))
                    drawPath(line, col, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
                series({ it.second }, up)
                series({ it.first }, down)
            }
        }
    }
}

@Composable
private fun QuickConnect(favorites: Set<String>, available: Set<String>, onConnect: (Target) -> Unit) {
    val watch by Settings.watch.collectAsState()
    val ctx = LocalContext.current
    val servers by ServerRepository.vpnGate.collectAsState()
    val counts = remember(servers) { servers.groupingBy { it.countryCode }.eachCount() }
    val live by ServerRepository.livePing.collectAsState()
    val bestPing = remember(servers, live) {
        servers.mapNotNull { s -> live[s.id]?.let { s.countryCode to it } }.groupBy({ it.first }, { it.second }).mapValues { it.value.min() }
    }
    val favCountries = favorites.filter { it.startsWith("country:") }.map { it.removePrefix("country:") }
    val popular = counts.entries.sortedByDescending { it.value }.map { it.key }
    val show = (ServerRepository.FEATURED.take(4) + favCountries + ServerRepository.FEATURED.drop(4) + popular).distinct().take(14)
    Text("Top locations", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LocationTile("⚡", "Fastest", "Best right now", true, false, bestPing.values.minOrNull()) { onConnect(Target.Best) }
        show.forEach { cc ->
            val n = counts[cc] ?: 0
            val on = cc in available && n > 0
            LocationTile(
                Countries.flag(cc), Countries.shortName(cc),
                when {
                    on -> "$n server${if (n == 1) "" else "s"}"
                    cc in watch -> "Offline · alert on"
                    else -> "Offline now"
                },
                on, cc in favCountries, bestPing[cc],
            ) {
                if (on) onConnect(Target.Country(cc)) else {
                    Settings.toggleWatch(cc)
                    val msg = if (cc in Settings.watch.value) "We'll alert you when a free ${Countries.name(cc)} server is online."
                        else "Alerts for ${Countries.name(cc)} turned off."
                    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun LocationTile(flag: String, name: String, sub: String, on: Boolean, fav: Boolean, ping: Int? = null, onClick: () -> Unit) {
    Column(
        Modifier.width(112.dp).glass(androidx.compose.foundation.shape.RoundedCornerShape(22.dp), strong = on)
            .clickable(onClick = onClick).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(flag, fontSize = 26.sp, modifier = Modifier.alpha(if (on) 1f else 0.45f))
            Spacer(Modifier.weight(1f))
            if (fav) Icon(Icons.Rounded.Star, null, Modifier.size(14.dp), tint = Amber)
            else if (!on) Icon(Icons.Rounded.NotificationsNone, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(sub, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SignalBars(if (on) ping else null)
            Spacer(Modifier.width(6.dp))
            Text(if (on && ping != null) "$ping ms" else if (on) "– ms" else "offline", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = pingColor(if (on) ping else null))
        }
    }
}

@Composable
private fun Banner(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, text: String) {
    Row(
        Modifier.fillMaxWidth().glass(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.10f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
