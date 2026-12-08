package app.stayon.vpn.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stayon.vpn.data.Server
import app.stayon.vpn.data.VpnGate
import app.stayon.vpn.data.flagOf
import app.stayon.vpn.vpn.Phase
import app.stayon.vpn.vpn.VpnController
import app.stayon.vpn.vpn.VpnState
import app.stayon.vpn.vpn.WgEngine
import kotlinx.coroutines.launch

@Composable
fun ServersScreen(
    act: MainActivity,
    state: VpnState,
    personal: List<Server.Personal>,
    refreshPersonal: () -> Unit,
    onConnected: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(if (personal.isEmpty()) 1 else 0) }
    Column(Modifier.fillMaxSize()) {
        Text("Locations", fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(20.dp, 16.dp, 20.dp, 8.dp))
        TabRow(selectedTabIndex = tab, containerColor = Bg, contentColor = Mint) {
            Tab(tab == 0, { tab = 0 }, text = { Text("My private servers") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Free worldwide") })
        }
        val connect: (Server) -> Unit = { act.requestConnect(it); onConnected() }
        if (tab == 0) PersonalTab(act, state, personal, refreshPersonal, connect)
        else FreeTab(act, state, connect)
    }
}

@Composable
private fun PersonalTab(
    act: MainActivity, state: VpnState, personal: List<Server.Personal>,
    refresh: () -> Unit, connect: (Server) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Server.Personal?>(null) }
    val clip = LocalClipboardManager.current
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 12.dp, 16.dp, 96.dp)) {
            if (personal.isEmpty()) item {
                Card {
                    Text("No private server yet", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Your own WireGuard server is private and fast, and Oracle Cloud's Always Free plan runs one for \$0. " +
                            "See Settings → Free private server guide, then tap Add → Scan QR.",
                        color = TextDim, fontSize = 13.sp,
                    )
                }
            }
            items(personal, key = { it.id }) { s ->
                val active = state.server?.id == s.id && state.phase == Phase.CONNECTED
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (active) Mint.copy(alpha = .15f) else Surface1)
                        .clickable { connect(s) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(flagOf(s.countryCode), fontSize = 28.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, fontWeight = FontWeight.SemiBold)
                        Text(if (active) "Connected" else "Private · WireGuard", color = if (active) Mint else TextDim, fontSize = 13.sp)
                    }
                    IconButton({ confirmDelete = s }) { Icon(Icons.Filled.Delete, "Remove", tint = TextDim) }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            ExtendedFloatingActionButton(
                onClick = { menu = true }, containerColor = Mint, contentColor = Bg,
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add server") },
            )
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Scan QR code") }, { menu = false; act.scanQr() }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null) })
                DropdownMenuItem({ Text("Open .conf file") }, { menu = false; act.openFile() }, leadingIcon = { Icon(Icons.Filled.FileOpen, null) })
                DropdownMenuItem({ Text("Paste config") }, {
                    menu = false; act.importedConfig = clip.getText()?.text ?: ""
                }, leadingIcon = { Icon(Icons.Filled.ContentPaste, null) })
            }
        }
    }
    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            confirmButton = { TextButton({
                if (state.server?.id == s.id) VpnController.disconnect()
                VpnController.prefs.removePersonal(s.id); refresh(); confirmDelete = null
            }) { Text("Remove", color = Rose) } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } },
            title = { Text("Remove ${s.name}?") },
            text = { Text("You can add it again any time by scanning its QR code.") },
        )
    }
}

@Composable
private fun FreeTab(act: MainActivity, state: VpnState, connect: (Server) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(VpnGate.cached(ctx)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }

    fun reload() {
        loading = true; error = null
        scope.launch {
            runCatching { VpnGate.fetch(ctx) }
                .onSuccess { list = it }
                .onFailure { error = "Couldn't refresh the list (${it.message}). Showing saved servers." }
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    val countries = remember(list, query) {
        list.groupBy { it.countryCode }
            .map { (cc, servers) -> Triple(cc, servers.first().countryName, servers) }
            .filter { query.isBlank() || it.second.contains(query, true) || it.first.equals(query, true) }
            .sortedByDescending { it.third.size }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    query, { query = it }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Search country") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                if (loading) CircularProgressIndicator(Modifier.size(28.dp), color = Mint, strokeWidth = 3.dp)
                else IconButton({ reload() }) { Icon(Icons.Filled.Refresh, "Refresh", tint = Mint) }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Amber.copy(alpha = .10f)).padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Filled.Info, null, tint = Amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Free servers are run by volunteers for the VPN Gate project at the University of Tsukuba. " +
                        "They keep connection logs and speed varies. Fine for unblocking and public Wi-Fi; " +
                        "use your private server for anything sensitive.",
                    color = Amber, fontSize = 12.sp,
                )
            }
            error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Rose, fontSize = 12.sp) }
            Spacer(Modifier.height(6.dp))
            if (list.isNotEmpty()) Text("${countries.size} countries · ${list.size} servers", color = TextDim, fontSize = 12.sp)
        }
        items(countries, key = { it.first }) { (cc, name, servers) ->
            val best = VpnGate.fastest(servers)!!
            val open = expanded == cc
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp)).background(Surface1)) {
                Row(Modifier.fillMaxWidth().clickable { connect(best) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(flagOf(cc), fontSize = 28.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text("${servers.size} servers · best ${best.pingMs} ms · ${mbps(best.speedBps)}", color = TextDim, fontSize = 13.sp)
                    }
                    if (state.server?.countryCode == cc && state.phase == Phase.CONNECTED && state.server is Server.Free)
                        Text("ON", color = Mint, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
                    IconButton({ expanded = if (open) null else cc }) {
                        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Show servers", tint = TextDim)
                    }
                }
                if (open) servers.sortedBy { it.pingMs }.take(20).forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { connect(s) }.padding(horizontal = 56.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(s.name, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = Color.White)
                        Text("${s.pingMs} ms · ${mbps(s.speedBps)}", fontSize = 13.sp, color = TextDim)
                    }
                }
            }
        }
    }
}

@Composable
fun AddServerDialog(initialConfig: String, onDismiss: () -> Unit, onSaved: (Server.Personal) -> Unit) {
    var cfg by remember { mutableStateOf(initialConfig) }
    var name by remember { mutableStateOf("My server") }
    var cc by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add private server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(cc, { if (it.length <= 2) cc = it.uppercase() }, label = { Text("Country code (optional, e.g. IN)") }, singleLine = true)
                OutlinedTextField(
                    cfg, { cfg = it }, label = { Text("WireGuard config") },
                    modifier = Modifier.height(160.dp), textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                )
                err?.let { Text(it, color = Rose, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton({
                val problem = WgEngine.validate(cfg)
                if (problem != null) err = problem
                else onSaved(VpnController.prefs.addPersonal(name.ifBlank { "My server" }, cc, cfg))
            }) { Text("Save & connect") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
