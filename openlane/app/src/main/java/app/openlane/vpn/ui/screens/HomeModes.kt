package app.openlane.vpn.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.HomeMode
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.openlane.vpn.data.ProtonPlan
import app.openlane.vpn.data.ProxyConfig
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.VpnProvider
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.Pill
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.glass
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

/** Proton's brand-like violet, used only to mark Proton servers. */
val ProtonViolet = Color(0xFF8A6EFF)

/** The big two-way switch at the top of Home: VPN or Proxy only. */
@Composable
fun ModeSwitch(mode: HomeMode, onMode: (HomeMode) -> Unit) {
    val pal = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().height(54.dp).glass(shape, strong = true).padding(5.dp)) {
        val half = maxWidth / 2
        val x by animateDpAsState(if (mode == HomeMode.VPN) 0.dp else half, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), label = "mode")
        Box(
            Modifier.offset(x = x).width(half).fillMaxHeight().clip(RoundedCornerShape(17.dp))
                .background(Brush.linearGradient(listOf(pal.accent, pal.accent2)))
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            ModeOption(Modifier.weight(1f), Icons.Rounded.Shield, "VPN", "by country", mode == HomeMode.VPN) { onMode(HomeMode.VPN) }
            ModeOption(Modifier.weight(1f), Icons.Rounded.Router, "Proxy only", "whole phone", mode == HomeMode.PROXY) { onMode(HomeMode.PROXY) }
        }
    }
}

@Composable
private fun ModeOption(modifier: Modifier, icon: ImageVector, title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val fg by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, tween(250), label = "fg")
    Row(
        modifier.fillMaxHeight().clip(RoundedCornerShape(17.dp))
            .semantics { role = Role.Tab; selected = on }
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

/** Which servers the VPN uses: Openlane's free servers or Proton VPN free. */
@Composable
fun ProviderSwitch(provider: VpnProvider, onProvider: (VpnProvider) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProviderChip(Modifier.weight(1f), "⚡", "Free servers", "No account", provider == VpnProvider.FREE, MaterialTheme.colorScheme.primary) {
            onProvider(VpnProvider.FREE)
        }
        ProviderChip(Modifier.weight(1f), "🟣", "Proton VPN", "Your own login", provider == VpnProvider.PROTON, ProtonViolet) {
            onProvider(VpnProvider.PROTON)
        }
    }
}

@Composable
private fun ProviderChip(modifier: Modifier, emoji: String, title: String, sub: String, on: Boolean, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val edge by animateColorAsState(if (on) color else Color.Transparent, tween(250), label = "edge")
    Row(
        modifier.glass(shape, strong = on).border(1.5.dp, edge, shape)
            .background(if (on) color.copy(alpha = 0.10f) else Color.Transparent)
            .semantics { role = Role.Tab; selected = on }
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (on) color else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Shown on Home (Proton tab) before a Proton login is saved. */
@Composable
fun ProtonSetupCard(openProton: () -> Unit) {
    AppCard(onClick = openProton) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Key, ProtonViolet, 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Add your Proton VPN login", style = MaterialTheme.typography.titleMedium)
                    Text("Proton Free: 10 countries, including Singapore and Japan. A paid Proton plan unlocks every country, India and UK too.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Stays encrypted on this phone. Never uploaded.", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Button(onClick = openProton) { Text("Add login") }
            }
        }
    }
}

/** Proton countries as tiles with live ping; tap one to connect to its fastest server. A paid plan unlocks every country. */
@Composable
fun ProtonCountryGrid(onConnect: (Target) -> Unit, active: Boolean) {
    val servers by ProtonServers.servers.collectAsState()
    val ping by ProtonServers.ping.collectAsState()
    val pinging by ProtonServers.pinging.collectAsState()
    val plan by ProtonAccount.plan.collectAsState()
    val scope = rememberCoroutineScope()
    val groups = ProtonServers.countries(servers, ping)
    var showAll by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(servers.size, plan) {
        if (!active && servers.isNotEmpty()) runCatching { ProtonServers.measure() }
    }
    val pick: (ProtonServers.CountryGroup) -> Unit = { g ->
        if (g.paidOnly && plan == ProtonPlan.FREE) locked = g.code else onConnect(Target.Proton(g.code))
    }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Proton locations", style = MaterialTheme.typography.titleSmall)
            Text("${groups.size} countries · tap for the fastest",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlanPill(plan)
        if (pinging) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(18.dp), strokeWidth = 2.dp)
        else IconButton(onClick = { scope.launch { runCatching { ProtonServers.measure() } } }) {
            Icon(Icons.Rounded.NetworkCheck, "Test ping", tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (servers.isEmpty()) {
        Text("Loading Proton's server list…", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
        return
    }
    val best = groups.filter { !it.paidOnly || plan == ProtonPlan.PAID }.mapNotNull { g -> g.bestPing?.let { g to it } }.minByOrNull { it.second }
    ProtonTile(Modifier.fillMaxWidth(), "⚡", "Fastest Proton server",
        best?.let { "Right now: ${Countries.shortName(it.first.code)}" } ?: "Picked by ping from your phone", best?.second, highlight = true) {
        onConnect(Target.Proton(null))
    }
    Spacer(Modifier.height(10.dp))
    val byCode = groups.associateBy { it.code }
    val tiles: List<ProtonServers.CountryGroup>
    val extra: List<ProtonServers.CountryGroup>
    if (plan == ProtonPlan.PAID) {
        tiles = (ProtonServers.PAID_FIRST + ProtonServers.FREE_COUNTRIES).distinct().mapNotNull { byCode[it] }.take(12)
        extra = emptyList()
    } else {
        tiles = groups.filter { !it.paidOnly }
        extra = ProtonServers.PAID_FIRST.mapNotNull { byCode[it] }.filter { it.paidOnly }.take(6)
    }
    TileGrid(tiles, plan, pick)
    if (extra.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (plan == ProtonPlan.FREE) Icons.Rounded.Lock else Icons.Rounded.WorkspacePremium, null, tint = PlusGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text("With a paid Proton plan", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (plan == ProtonPlan.FREE) "Your login is on Proton Free. Upgrade at Proton to unlock these."
                    else "Have Plus or Unlimited? Tap one: it unlocks everything by itself.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TileGrid(extra, plan, pick)
    }
    val total = groups.size
    if (total > tiles.size + extra.size) {
        OutlinedButton(onClick = { showAll = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Public, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("All $total Proton countries")
        }
    }
    if (showAll) ProtonAllCountries(groups, plan, onDismiss = { showAll = false }) { g -> showAll = false; pick(g) }
    locked?.let { code ->
        AlertDialog(
            onDismissRequest = { locked = null },
            title = { Text("${Countries.name(code)} needs Proton Plus") },
            text = {
                Text("This login connected on Proton Free, and Proton only lets paid plans (VPN Plus, Unlimited) use ${Countries.name(code)}. " +
                    "If you have upgraded, tap \"I have a paid plan\" and Openlane will try again.")
            },
            confirmButton = {
                TextButton(onClick = { locked = null; ProtonAccount.setPlan(ProtonPlan.UNKNOWN); onConnect(Target.Proton(code)) }) { Text("I have a paid plan") }
            },
            dismissButton = { TextButton(onClick = { locked = null }) { Text("OK") } },
        )
    }
}

/** Gold used for "paid plan" marks. */
val PlusGold = Color(0xFFF5B83D)

@Composable
fun PlanPill(plan: ProtonPlan) {
    when (plan) {
        ProtonPlan.PAID -> Pill("PLUS", PlusGold)
        ProtonPlan.FREE -> Pill("FREE PLAN", ProtonViolet)
        ProtonPlan.UNKNOWN -> Pill("PROTON", ProtonViolet)
    }
}

@Composable
private fun TileGrid(list: List<ProtonServers.CountryGroup>, plan: ProtonPlan, pick: (ProtonServers.CountryGroup) -> Unit) {
    list.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { g ->
                ProtonTile(
                    Modifier.weight(1f), Countries.flag(g.code), Countries.shortName(g.code),
                    g.cities.take(2).joinToString(" · ").ifBlank { "${g.servers.size} servers" }, g.bestPing,
                    count = g.servers.size, plus = g.paidOnly && plan != ProtonPlan.PAID, locked = g.paidOnly && plan == ProtonPlan.FREE,
                ) { pick(g) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
    }
}

/** Every Proton country in a searchable sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProtonAllCountries(
    groups: List<ProtonServers.CountryGroup>, plan: ProtonPlan, onDismiss: () -> Unit, onPick: (ProtonServers.CountryGroup) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val shown = remember(q, groups) {
        val t = q.trim()
        if (t.isEmpty()) groups else groups.filter {
            Countries.name(it.code).contains(t, true) || it.code.equals(t, true) || it.cities.any { c -> c.contains(t, true) }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Proton countries", style = MaterialTheme.typography.titleLarge)
            Text(
                when (plan) {
                    ProtonPlan.PAID -> "Your paid plan can use all of them."
                    ProtonPlan.FREE -> "Free plan: the ones without a lock. The rest need Proton Plus."
                    ProtonPlan.UNKNOWN -> "Gold ones need a paid Proton plan. Openlane learns your plan the first time you connect."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Search country or city") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                items(shown, key = { it.code }) { g ->
                    val lockedRow = g.paidOnly && plan == ProtonPlan.FREE
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(g) }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Countries.flag(g.code), fontSize = 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Countries.name(g.code), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(g.cities.take(3).joinToString(" · ").ifBlank { "${g.servers.size} servers" },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (g.paidOnly && plan != ProtonPlan.PAID) {
                            Icon(if (lockedRow) Icons.Rounded.Lock else Icons.Rounded.WorkspacePremium, "Needs a paid plan", tint = PlusGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(g.bestPing?.let { "$it ms" } ?: "– ms", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = pingColor(g.bestPing))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProtonTile(
    modifier: Modifier, flag: String, title: String, sub: String, ping: Int?,
    highlight: Boolean = false, count: Int = 0, plus: Boolean = false, locked: Boolean = false, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.glass(shape, strong = highlight)
            .then(if (highlight) Modifier.background(Brush.linearGradient(listOf(ProtonViolet.copy(alpha = 0.22f), Color.Transparent))) else Modifier)
            .then(if (plus) Modifier.border(1.dp, PlusGold.copy(alpha = 0.55f), shape) else Modifier)
            .clickable(onClick = onClick).padding(12.dp)
            .alpha(if (locked) 0.6f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(flag, fontSize = 26.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (plus) {
                    Spacer(Modifier.width(4.dp))
                    Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.WorkspacePremium, "Needs a paid plan", tint = PlusGold, modifier = Modifier.size(14.dp))
                }
            }
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalBars(ping)
                Spacer(Modifier.width(6.dp))
                Text(if (ping != null) "$ping ms" else "– ms", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = pingColor(ping))
                if (count > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text("· $count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (highlight) Icon(Icons.Rounded.Bolt, null, tint = ProtonViolet)
    }
}

/** Proxy mode: the saved proxy, with a button to change it. */
@Composable
fun ProxyCard(cfg: ProxyConfig, openProxy: () -> Unit) {
    AppCard(onClick = openProxy) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Router, MaterialTheme.colorScheme.secondary, 46)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (cfg.enabled) {
                    Text("${cfg.type.label} proxy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${cfg.host}:${cfg.port}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (cfg.hasAuth) Pill("Login saved", MaterialTheme.colorScheme.primary)
                        Pill(if (cfg.type.name == "SOCKS5") "TCP + UDP" else "TCP", MaterialTheme.colorScheme.secondary)
                    }
                } else {
                    Text("No proxy yet", style = MaterialTheme.typography.titleMedium)
                    Text("Add an HTTP or SOCKS5 proxy, then tap the button above.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.Rounded.Edit, if (cfg.enabled) "Change proxy" else "Set up proxy", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Plain-words note under proxy mode. */
@Composable
fun ProxyNote() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp).alpha(0.8f))
        Spacer(Modifier.width(8.dp))
        Text(
            "Proxy only changes the address apps are seen from. Unlike the VPN it adds no encryption of its own, " +
                "so it's best with HTTPS sites and apps (most are).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A small "who you are signed in as" line for Proton, used on Home. */
@Composable
fun ProtonAccountLine(openProton: () -> Unit) {
    val info by ProtonAccount.info.collectAsState()
    if (!info.saved) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = openProton).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.VerifiedUser, null, tint = ProtonViolet, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Proton login ${info.maskedUser}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("encrypted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}


/** One line on Home when split tunnelling is on, so it's never a surprise. Tap to change. */
@Composable
fun SplitLine(openApps: () -> Unit) {
    val mode by app.openlane.vpn.data.Settings.splitMode.collectAsState()
    val apps by app.openlane.vpn.data.Settings.splitApps.collectAsState()
    if (mode == app.openlane.vpn.data.SplitMode.OFF || apps.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = openApps).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.CallSplit, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        val n = apps.size
        Text(
            if (mode == app.openlane.vpn.data.SplitMode.EXCLUDE) "Split tunnelling: $n ${if (n == 1) "app skips" else "apps skip"} the VPN"
            else "Split tunnelling: only $n ${if (n == 1) "app uses" else "apps use"} the VPN",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text("Change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Four one-tap shortcuts under the location card. */
@Composable
fun QuickActions(openTools: () -> Unit, openApps: () -> Unit) {
    val kill by app.openlane.vpn.data.Settings.killSwitch.collectAsState()
    val usage by app.openlane.vpn.data.Usage.totals.collectAsState()
    val splitMode by app.openlane.vpn.data.Settings.splitMode.collectAsState()
    val splitApps by app.openlane.vpn.data.Settings.splitApps.collectAsState()
    val pal = app.openlane.vpn.ui.theme.LocalPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickTile(Modifier.weight(1f), Icons.Rounded.Speed, "Speed", "test", pal.accent, onClick = openTools)
        QuickTile(Modifier.weight(1f), Icons.AutoMirrored.Rounded.CallSplit, "Apps",
            if (splitMode == app.openlane.vpn.data.SplitMode.OFF || splitApps.isEmpty()) "all" else "${splitApps.size} split",
            pal.accent2, onClick = openApps)
        QuickTile(Modifier.weight(1f), if (kill) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Kill switch",
            if (kill) "on" else "off", if (kill) pal.accent else MaterialTheme.colorScheme.outline,
            onClick = { app.openlane.vpn.data.Settings.setKillSwitch(!kill) })
        QuickTile(Modifier.weight(1f), Icons.Rounded.DataUsage, "Today", app.openlane.vpn.ui.Fmt.bytes(usage.today), pal.accent3, onClick = openTools)
    }
}

@Composable
private fun QuickTile(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String,
                      tint: Color, onClick: () -> Unit) {
    app.openlane.vpn.ui.AppCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
