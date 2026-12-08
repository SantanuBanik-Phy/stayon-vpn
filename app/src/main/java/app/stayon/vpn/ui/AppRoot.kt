package app.stayon.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stayon.vpn.data.Server
import app.stayon.vpn.vpn.VpnController

@Composable
fun AppRoot(act: MainActivity) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val state by VpnController.state.collectAsStateWithLifecycle()
    var personal by remember { mutableStateOf(VpnController.prefs.personalServers()) }
    val refreshPersonal = { personal = VpnController.prefs.personalServers() }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Surface1) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Bg, indicatorColor = Mint,
                    unselectedIconColor = TextDim, unselectedTextColor = TextDim, selectedTextColor = Mint,
                )
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Shield, null) }, label = { Text("VPN") }, colors = colors)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.Public, null) }, label = { Text("Servers") }, colors = colors)
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") }, colors = colors)
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().background(BgBrush).padding(pad)) {
            when (tab) {
                0 -> HomeScreen(act, state, personal, onPickServer = { tab = 1 })
                1 -> ServersScreen(act, state, personal, refreshPersonal, onConnected = { tab = 0 })
                else -> SettingsScreen(act)
            }
        }
    }

    act.importedConfig?.let { cfg ->
        AddServerDialog(
            initialConfig = cfg,
            onDismiss = { act.importedConfig = null },
            onSaved = { s: Server.Personal ->
                act.importedConfig = null; refreshPersonal(); tab = 0; act.requestConnect(s)
            },
        )
    }

    if (act.showInstallOpenVpn) {
        AlertDialog(
            onDismissRequest = { act.showInstallOpenVpn = false },
            confirmButton = { TextButton({ act.showInstallOpenVpn = false; act.openOpenVpnStore() }) { Text("Install (free)") } },
            dismissButton = { TextButton({ act.showInstallOpenVpn = false }) { Text("Later") } },
            title = { Text("One free helper app needed") },
            text = {
                Text(
                    "The worldwide free servers use the OpenVPN protocol. StayOn drives them through " +
                        "\"OpenVPN for Android\", a free, open-source app. Install it once, come back, " +
                        "and tap the server again. You never need to open it yourself."
                )
            },
        )
    }
}
