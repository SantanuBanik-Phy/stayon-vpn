package app.openlane.vpn.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import app.openlane.vpn.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.ui.glass
import app.openlane.vpn.data.CustomProfiles
import app.openlane.vpn.data.Proto
import app.openlane.vpn.data.Server
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.FlagBubble
import app.openlane.vpn.ui.Fmt
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.Pill
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.Coral
import kotlinx.coroutines.launch

private enum class Sort(val label: String) { BEST("Best"), PING("Ping"), SPEED("Speed"), NAME("A–Z") }
private enum class Filter(val label: String) { ALL("All"), FAV("Favourites"), TCP("TCP"), UDP("UDP") }

private data class CountryGroup(val code: String, val name: String, val flag: String, val servers: List<Server>, val bestPing: Int?, val bestMbps: Double)

@Composable
fun ServersScreen(onConnect: (Target) -> Unit) {
    val servers by ServerRepository.vpnGate.collectAsState()
    val custom by CustomProfiles.servers.collectAsState()
    val loading by ServerRepository.loading.collectAsState()
    val error by ServerRepository.error.collectAsState()
    val updatedAt by ServerRepository.updatedAt.collectAsState()
    val live by ServerRepository.livePing.collectAsState()
    val favorites by Settings.favorites.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Sort.BEST) }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var pinging by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importUri = uri }

    // Only show ping measured from this phone. The list's own ping figure is measured from Japan.
    fun ping(s: Server): Int? = live[s.id]

    suspend fun pingSample() {
        pinging = true
        val sample = servers.groupBy { it.countryCode }.values.flatMap { l -> l.sortedByDescending { ServerRepository.rank(it) }.take(4) }.take(80)
        runCatching { ServerRepository.measurePing(sample) }
        pinging = false
    }

    LaunchedEffect(servers.isNotEmpty()) {
        if (servers.isNotEmpty() && live.isEmpty() && !pinging) pingSample()
    }

    val groups = remember(servers, query, sort, filter, favorites, live) {
        val q = query.trim().lowercase()
        servers.asSequence()
            .filter { s ->
                when (filter) {
                    Filter.ALL -> true
                    Filter.FAV -> "server:${s.id}" in favorites || "country:${s.countryCode}" in favorites
                    Filter.TCP -> s.proto == Proto.TCP
                    Filter.UDP -> s.proto == Proto.UDP
                }
            }
            .filter { s -> q.isEmpty() || s.countryName.lowercase().contains(q) || s.countryCode.lowercase() == q || s.name.lowercase().contains(q) || s.ip.contains(q) }
            .groupBy { it.countryCode }
            .map { (cc, list) ->
                val sorted = when (sort) {
                    Sort.BEST, Sort.NAME -> list.sortedByDescending { ServerRepository.rank(it) }
                    Sort.PING -> list.sortedBy { ping(it) ?: 9999 }
                    Sort.SPEED -> list.sortedByDescending { it.speedBps }
                }
                CountryGroup(cc, Countries.name(cc, list.first().countryName), list.first().flag, sorted,
                    list.mapNotNull { ping(it) }.minOrNull(), list.maxOf { it.speedMbps })
            }
            .let { gs ->
                when (sort) {
                    Sort.NAME -> gs.sortedBy { it.name }
                    Sort.PING -> gs.sortedBy { it.bestPing ?: 9999 }
                    Sort.SPEED -> gs.sortedByDescending { it.bestMbps }
                    Sort.BEST -> gs.sortedWith(compareByDescending<CountryGroup> { "country:${it.code}" in favorites }.thenByDescending { it.servers.size })
                }
            }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Locations", style = MaterialTheme.typography.headlineSmall)
                Text("${servers.size} free servers in ${servers.map { it.countryCode }.distinct().size} countries · updated ${Fmt.ago(updatedAt)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { app.openlane.vpn.ui.Nav.open.value = "map" }) {
                Icon(Icons.Rounded.Map, "World map", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = {
                if (!pinging) scope.launch { pingSample() }
            }) {
                if (pinging) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.NetworkCheck, "Measure ping")
            }
            IconButton(onClick = { scope.launch { ServerRepository.refresh() } }) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Refresh, "Refresh list")
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Search country, city code or IP") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Filter.entries.toList()) { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) },
                    leadingIcon = if (f == Filter.FAV) ({ Icon(Icons.Rounded.Star, null, Modifier.size(16.dp)) }) else null)
            }
            item { Spacer(Modifier.width(8.dp)) }
            items(Sort.entries.toList()) { s ->
                FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(s.label) })
            }
        }
        if (error != null) {
            Text(error ?: "", color = if (servers.isEmpty()) Coral else Amber, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        val proxy by app.openlane.vpn.data.Settings.proxy.collectAsState()
        val viaProxy by app.openlane.vpn.data.Settings.vpnViaProxy.collectAsState()
        if (proxy.enabled && viaProxy) {
            Text("Proxy on (${proxy.label}): only TCP servers are used.", color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }

        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val protonCount by app.openlane.vpn.data.ProtonServers.servers.collectAsState()
                AppCard(onClick = { app.openlane.vpn.ui.Nav.open.value = "proton" }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🟣", fontSize = 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Proton VPN servers", style = MaterialTheme.typography.titleMedium)
                            Text("${protonCount.map { it.cc }.distinct().size} countries incl. India, UK, Singapore · free plan 10, paid plans all · your own login",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Open", style = MaterialTheme.typography.labelLarge, color = ProtonViolet)
                    }
                }
            }
            item {
                val watch by Settings.watch.collectAsState()
                val counts = remember(servers) { servers.groupingBy { it.countryCode }.eachCount() }
                Text("Most wanted", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ServerRepository.FEATURED.take(4).forEach { cc ->
                        val n = counts[cc] ?: 0
                        WantedTile(cc, n, cc in watch, Modifier.weight(1f)) {
                            if (n > 0) onConnect(Target.Country(cc)) else Settings.toggleWatch(cc)
                        }
                    }
                }
                if (ServerRepository.FEATURED.take(4).any { (counts[it] ?: 0) == 0 }) {
                    Text("Free servers come and go during the day. Tap an offline country to get an alert when one comes online.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                }
            }
            item {
                AppCard(onClick = { onConnect(Target.Best) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Bolt, MaterialTheme.colorScheme.primary, 44)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Fastest available", style = MaterialTheme.typography.titleMedium)
                            Text("Tests the top servers from your phone and picks the best", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Text("My servers", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Import .ovpn")
                    }
                }
            }
            if (custom.isEmpty()) {
                item {
                    Text("Have your own server, or a Proton VPN free account? Import its OpenVPN file for a private, non-volunteer connection.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
            items(custom, key = { it.id }) { s ->
                AppCard(onClick = { onConnect(Target.Single(s.id)) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.VpnKey, MaterialTheme.colorScheme.secondary, 44)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${s.ip}:${s.port} · ${s.proto}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { CustomProfiles.remove(s.id) }) { Icon(Icons.Rounded.Delete, "Remove") }
                    }
                }
            }
            item {
                Text("Free servers by country", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, top = 10.dp))
            }
            if (servers.isEmpty() && loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            items(groups, key = { it.code }) { g ->
                val isOpen = g.code in expanded
                val favKey = "country:${g.code}"
                AppCard {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { onConnect(Target.Country(g.code)) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FlagBubble(g.flag, 44)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.name, style = MaterialTheme.typography.titleMedium)
                                Text(buildString {
                                    append("${g.servers.size} server${if (g.servers.size == 1) "" else "s"}")
                                    g.bestPing?.let { append(" · $it ms") }
                                    if (g.bestMbps > 0) append(" · up to ${"%.0f".format(g.bestMbps)} Mbps")
                                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { Settings.toggleFavorite(favKey) }) {
                                if (favKey in favorites) Icon(Icons.Rounded.Star, "Unfavourite", tint = Amber)
                                else Icon(Icons.Rounded.StarBorder, "Favourite")
                            }
                            IconButton(onClick = { expanded = if (isOpen) expanded - g.code else expanded + g.code }) {
                                Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "Show servers")
                            }
                        }
                        if (isOpen) {
                            g.servers.forEach { s ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                ServerRow(s, ping(s), "server:${s.id}" in favorites, onClick = { onConnect(Target.Single(s.id)) },
                                    onStar = { Settings.toggleFavorite("server:${s.id}") })
                            }
                        }
                    }
                }
            }
            if (groups.isEmpty() && servers.isNotEmpty()) {
                item {
                    Text("Nothing matches. Try another name or clear the filter.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp))
                }
            }
            item {
                Text("Free servers are run by volunteers through the VPN Gate project (University of Tsukuba). Great for changing country; for strong privacy from the server operator, import your own server.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
        }
    }

    importUri?.let { uri ->
        ImportDialog(uri, onDone = { importUri = null }, onConnect = onConnect)
    }
}

@Composable
private fun WantedTile(cc: String, count: Int, watched: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val on = count > 0
    Column(
        modifier.glass(RoundedCornerShape(20.dp), strong = on).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(Countries.flag(cc), fontSize = 26.sp, modifier = Modifier.alpha(if (on) 1f else 0.45f))
        Text(Countries.shortName(cc), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!on) {
                Icon(if (watched) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, null,
                    Modifier.size(12.dp), tint = if (watched) Amber else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(3.dp))
            }
            Text(if (on) "$count online" else if (watched) "Alert on" else "Offline",
                style = MaterialTheme.typography.labelSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ServerRow(s: Server, ping: Int?, fav: Boolean, onClick: () -> Unit, onStar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.shortName, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(8.dp))
                Pill(s.proto.name, if (s.proto == Proto.TCP) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
            }
            Text(buildString {
                append(ping?.let { "$it ms" } ?: "– ms")
                append(" · ${"%.0f".format(s.speedMbps)} Mbps")
                append(" · ${s.sessions} users")
                val days = s.uptimeMs / 86_400_000
                if (days > 0) append(" · up ${days}d")
                if (s.lastSeen > 0 && ping == null && System.currentTimeMillis() - s.lastSeen > 90 * 60_000L) append(" · seen ${Fmt.ago(s.lastSeen)}")
            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onStar) {
            if (fav) Icon(Icons.Rounded.Star, "Unfavourite", tint = Amber) else Icon(Icons.Rounded.StarBorder, "Favourite")
        }
    }
}

@Composable
private fun ImportDialog(uri: Uri, onDone: () -> Unit, onConnect: (Target) -> Unit) {
    val ctx = LocalContext.current
    val text = remember(uri) {
        runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }
    val defaultName = remember(uri) { uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "My server" }
    var name by remember { mutableStateOf(defaultName) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val needsLogin = text != null && CustomProfiles.needsCredentials(text)

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Import server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (text == null || ServerRepository.protoAndPort(text) == null) {
                    Text("This doesn't look like an OpenVPN (.ovpn) file.", color = Coral)
                } else {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                    if (needsLogin) {
                        Text("This server needs a login.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true)
                        OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    }
                    err?.let { Text(it, color = Coral) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text != null && ServerRepository.protoAndPort(text) != null, onClick = {
                val s = CustomProfiles.add(name, text ?: "", user.takeIf { needsLogin }, pass.takeIf { needsLogin })
                if (s == null) err = "Couldn't read the server address from this file." else {
                    onDone()
                    onConnect(Target.Single(s.id))
                }
            }) { Text("Save & connect") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
