package app.openlane.vpn.ui.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.DnsMode
import app.openlane.vpn.data.History
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.WorldMap
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.theme.LocalPalette
import kotlin.math.hypot

/** A short name for a place you connected to. */
private fun label(t: Target): Pair<String, String> = when (t) {
    is Target.Country -> Countries.flag(t.code) to Countries.shortName(t.code)
    is Target.Proton -> if (t.code == null) "⚡" to "Fastest" else Countries.flag(t.code) to Countries.shortName(t.code)
    is Target.Single -> ServerRepository.find(t.serverId)?.let { it.flag to Countries.shortName(it.countryCode) } ?: ("⚡" to "Fastest")
    Target.Best -> "⚡" to "Fastest"
}

/**
 * Recent places (newest first) with pinned ones up front, like the big VPN apps do.
 * Tap to connect; long-press to pin or unpin.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentRow(proton: Boolean, onConnect: (Target) -> Unit) {
    val sessions by History.sessions.collectAsState()
    val pinned by Settings.pinned.collectAsState()
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val pal = LocalPalette.current
    val items = remember(sessions, pinned, proton) {
        val pins = pinned.map { Target.decode(it) }.filter { it.isProton == proton }
        val recent = sessions.filter { !it.proxy && it.proton == proton && it.country.length == 2 }
            .map { if (proton) Target.Proton(it.country) else Target.Country(it.country) }
        (pins + recent).distinctBy { it.encode() }.take(8).map { it to (it.encode() in pinned) }
    }
    if (items.isEmpty()) return
    SectionTitle("Recent")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (t, isPinned) ->
            val (flag, name) = label(t)
            Row(
                Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50), strong = isPinned)
                    .combinedClickable(
                        onClick = { onConnect(t) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            Settings.togglePinned(t.encode())
                            val msg = if (t.encode() in Settings.pinned.value) "Pinned $name" else "Unpinned $name"
                            Toast.makeText(ctx, I18n.tr(msg), Toast.LENGTH_SHORT).show()
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(flag, fontSize = 17.sp)
                Spacer(Modifier.width(7.dp))
                Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (isPinned) {
                    Spacer(Modifier.width(5.dp))
                    Icon(Icons.Rounded.PushPin, "Pinned", tint = pal.accent, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
    Text("Long-press a place to pin it", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(start = 6.dp, top = 6.dp))
}

/**
 * Smart connect: one tap picks the right server for what you are about to do.
 * Streaming → United States, Gaming → the lowest ping, Privacy → kill switch + ad blocking on, Near me → closest country.
 */
@Composable
fun SmartConnect(proton: Boolean, onConnect: (Target) -> Unit, openProton: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPalette.current
    val account by ProtonAccount.info.collectAsState()
    fun say(msg: String) = Toast.makeText(ctx, I18n.tr(msg), Toast.LENGTH_SHORT).show()
    fun go(t: Target) { if (proton && !account.saved && app.openlane.vpn.data.WgProfiles.forTarget(t).isEmpty()) openProton() else onConnect(t) }

    fun freeCountries(): Set<String> = ServerRepository.vpnGate.value.map { it.countryCode }.toSet()
    fun protonCountries(): Set<String> = ProtonServers.countries().filter { !it.paidOnly || ProtonAccount.plan.value == app.openlane.vpn.data.ProtonPlan.PAID }.map { it.code }.toSet()
    fun nearest(from: String, among: Set<String>): String? {
        if (from in among) return from
        val c = WorldMap.centre(from) ?: return null
        return among.mapNotNull { cc -> WorldMap.centre(cc)?.let { cc to hypot(it.first - c.first, (it.second - c.second) * 0.8f) } }
            .minByOrNull { it.second }?.first
    }

    SectionTitle("Smart connect")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmartTile(Modifier.weight(1f), Icons.Rounded.Movie, "Streaming", listOf(Color(0xFFFF6B8B), Color(0xFFFF9F5A))) {
            val have = if (proton) protonCountries() else freeCountries()
            val cc = listOf("US", "GB", "JP", "CA").firstOrNull { it in have }
            say(if (cc != null) "Streaming: connecting to ${Countries.name(cc)}" else "Streaming: no streaming country online, using the fastest")
            go(when { cc == null && proton -> Target.Proton(null); cc == null -> Target.Best; proton -> Target.Proton(cc); else -> Target.Country(cc) })
        }
        SmartTile(Modifier.weight(1f), Icons.Rounded.SportsEsports, "Gaming", listOf(Color(0xFF3FE6C8), Color(0xFF1FB8F0))) {
            if (proton) { say("Gaming: lowest-ping Proton server"); go(Target.Proton(null)) }
            else {
                val live = ServerRepository.livePing.value
                val best = ServerRepository.vpnGate.value.mapNotNull { s -> (live[s.id] ?: s.pingMs.takeIf { it > 0 })?.let { s to it } }.minByOrNull { it.second }
                if (best != null) {
                    say("Gaming: ${Countries.name(best.first.countryCode)}, ${best.second} ms")
                    go(Target.Single(best.first.id))
                } else { say("Gaming: fastest server"); go(Target.Best) }
            }
        }
        SmartTile(Modifier.weight(1f), Icons.Rounded.Security, "Privacy", listOf(Color(0xFF8C7DFF), Color(0xFF4A2EE0))) {
            Settings.setKillSwitch(true)
            Settings.setDnsMode(DnsMode.ADBLOCK)
            say("Privacy: kill switch and ad & tracker blocking on")
            go(if (proton) Target.Proton(null) else Target.Best)
        }
        SmartTile(Modifier.weight(1f), Icons.Rounded.MyLocation, "Near me", listOf(Color(0xFFFFD166), Color(0xFFF0369E))) {
            val home = homeCountry(ctx)
            val cc = nearest(home, if (proton) protonCountries() else freeCountries())
            say(if (cc != null) "Near me: ${Countries.name(cc)}" else "Near me: fastest server")
            go(when { cc == null && proton -> Target.Proton(null); cc == null -> Target.Best; proton -> Target.Proton(cc); else -> Target.Country(cc) })
        }
    }
}

@Composable
private fun SmartTile(modifier: Modifier, icon: ImageVector, title: String, colors: List<Color>, onClick: () -> Unit) {
    app.openlane.vpn.ui.AppCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(colors)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(7.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
