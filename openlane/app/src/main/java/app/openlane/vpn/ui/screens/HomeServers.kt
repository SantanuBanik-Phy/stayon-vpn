package app.openlane.vpn.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.openlane.vpn.ui.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.Geo
import app.openlane.vpn.data.Server
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.ui.theme.isDarkUi
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

/** Ping colour: green when quick, amber when usable, red when slow. */
@Composable
fun pingColor(ms: Int?): Color {
    val dark = isDarkUi()
    return when {
        ms == null -> MaterialTheme.colorScheme.onSurfaceVariant
        ms <= 120 -> if (dark) Color(0xFF34E39A) else Color(0xFF128A4F)
        ms <= 250 -> if (dark) Color(0xFFFFC145) else Color(0xFFB26A00)
        else -> if (dark) Color(0xFFFF6B81) else Color(0xFFC81E45)
    }
}

/** Four little bars that fill up with a better ping. */
@Composable
fun SignalBars(ms: Int?, modifier: Modifier = Modifier) {
    val level = when {
        ms == null -> 0
        ms <= 80 -> 4
        ms <= 150 -> 3
        ms <= 250 -> 2
        else -> 1
    }
    val on = pingColor(ms)
    val off = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(Modifier.width(4.dp).height((3 * i).dp).clip(RoundedCornerShape(1.5.dp)).background(if (i <= level) on else off))
        }
    }
}

@Composable
fun PingPill(ms: Int?) {
    val c = pingColor(ms)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SignalBars(ms)
        Spacer(Modifier.width(6.dp))
        Text(ms?.let { "$it ms" } ?: "– ms", color = c, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
    }
}

/**
 * "Fastest in India" on the home screen: a country picker and that country's free servers, each with
 * its city, live ping from this phone and speed. Tap one to connect to exactly that server.
 */
@Composable
fun FastestServers(onConnect: (Target) -> Unit) {
    val country by Settings.homeCountry.collectAsState()
    val all by ServerRepository.vpnGate.collectAsState()
    val live by ServerRepository.livePing.collectAsState()
    val places by Geo.places.collectAsState()
    val watch by Settings.watch.collectAsState()
    val st by VpnController.status.collectAsState()
    val loading by ServerRepository.loading.collectAsState()
    val scope = rememberCoroutineScope()
    var pinging by remember { mutableStateOf(false) }

    val counts = remember(all) { all.groupingBy { it.countryCode }.eachCount() }
    val chips = remember(counts) {
        (ServerRepository.FEATURED + counts.entries.sortedByDescending { it.value }.map { it.key }).distinct().take(14)
    }
    val list = remember(all, live, country) {
        all.filter { it.countryCode == country }
            .sortedWith(compareBy<Server>({ live[it.id] == null }, { live[it.id] ?: 0 }, { -ServerRepository.rank(it) }))
    }
    val shown = list.take(6)

    suspend fun refresh() {
        pinging = true
        // Pings from inside the tunnel would measure the VPN, not the server, so only ping while disconnected.
        if (!VpnController.status.value.isActive) runCatching { ServerRepository.measurePing(list.take(12)) }
        runCatching { Geo.lookup(list.take(12).map { it.ip }) }
        pinging = false
    }
    LaunchedEffect(country, list.size) { if (list.isNotEmpty()) refresh() }

    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fastest in ${Countries.flag(country)} ${Countries.shortName(country)}", style = MaterialTheme.typography.titleMedium)
                val online = list.count { live[it.id] != null || System.currentTimeMillis() - it.lastSeen < 90 * 60_000L }
                Text(
                    if (list.isEmpty() && (loading || all.isEmpty())) "Finding free servers…"
                    else if (list.isEmpty()) "No free server online right now"
                    else "$online online · ${list.size} known · sorted by ping from your phone",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { if (!pinging) scope.launch { refresh() } }) {
                if (pinging) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.NetworkCheck, "Measure ping", tint = MaterialTheme.colorScheme.primary)
            }
        }

        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { cc ->
                CountryChip(cc, counts[cc] ?: 0, cc == country) { Settings.setHomeCountry(cc) }
            }
        }

        AppCard {
            if (shown.isEmpty() && (loading || all.isEmpty())) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Loading the free server list…", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (shown.isEmpty()) {
                val watched = country in watch
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${Countries.name(country)} is offline for now", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Free volunteer servers come and go. Openlane checks the list all the time" +
                                if (watched) " and will alert you when one appears." else ". Turn on the alert to hear when one appears.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { Settings.toggleWatch(country) }) {
                        Icon(if (watched) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                            if (watched) "Alert on" else "Alert me", tint = if (watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Column(Modifier.padding(vertical = 4.dp)) {
                    shown.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 62.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ServerLine(
                            s, live[s.id], places[s.ip], fastest = i == 0 && live[s.id] != null,
                            connected = st.isActive && st.server?.id == s.id,
                        ) { onConnect(Target.Single(s.id)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryChip(cc: String, n: Int, selected: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .then(
                if (selected) Modifier.background(Brush.linearGradient(listOf(pal.accent.copy(alpha = 0.35f), pal.accent2.copy(alpha = 0.35f))))
                else Modifier.glass(RoundedCornerShape(50))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Countries.flag(cc), fontSize = 16.sp, modifier = Modifier.alpha(if (n > 0) 1f else 0.5f))
        Spacer(Modifier.width(6.dp))
        Text(Countries.shortName(cc), style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.clip(CircleShape).background(if (n > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text("$n", style = MaterialTheme.typography.labelSmall,
                color = if (n > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ServerLine(s: Server, ping: Int?, place: Geo.Place?, fastest: Boolean, connected: Boolean, onClick: () -> Unit) {
    val stale = ping == null && s.lastSeen > 0 && System.currentTimeMillis() - s.lastSeen > 90 * 60_000L
    val pal = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(if (fastest || connected) Brush.linearGradient(pal.gradient) else Brush.linearGradient(listOf(
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)))),
            contentAlignment = Alignment.Center,
        ) { Text(s.flag, fontSize = 17.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    place?.city?.takeIf { it.isNotBlank() } ?: place?.region?.takeIf { it.isNotBlank() } ?: s.shortName,
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (connected) { Spacer(Modifier.width(6.dp)); TagPill("Connected", MaterialTheme.colorScheme.primary) }
                else if (fastest) { Spacer(Modifier.width(6.dp)); TagPill("Fastest", MaterialTheme.colorScheme.primary) }
            }
            Text(
                buildString {
                    val region = place?.region?.takeIf { it.isNotBlank() && it != place?.city }
                    if (region != null) append(region).append(" · ")
                    append(s.proto.name)
                    if (s.speedMbps >= 1) append(" · ${"%.0f".format(s.speedMbps)} Mbps")
                    if (stale) append(" · seen ${app.openlane.vpn.ui.Fmt.ago(s.lastSeen)}")
                    else if (s.sessions > 0) append(" · ${s.sessions} users")
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        PingPill(ping)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.PlayArrow, "Connect to ${place?.city ?: s.shortName}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun TagPill(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
    }
}
