package app.openlane.vpn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import app.openlane.vpn.data.Target
import app.openlane.vpn.ui.screens.AppsScreen
import app.openlane.vpn.ui.screens.HomeScreen
import app.openlane.vpn.ui.screens.LogScreen
import app.openlane.vpn.ui.screens.ServersScreen
import app.openlane.vpn.ui.screens.SettingsScreen
import app.openlane.vpn.ui.screens.ToolsScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "VPN", Icons.Rounded.Shield),
    Tab("servers", "Locations", Icons.Rounded.Public),
    Tab("tools", "Tools", Icons.Rounded.Build),
    Tab("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
fun AppRoot(onConnect: (Target) -> Unit) {
    var tab by rememberSaveable { mutableStateOf("home") }
    var sub by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = sub != null || tab != "home") {
        if (sub != null) sub = null else tab = "home"
    }

    val connectAndShow: (Target) -> Unit = { t ->
        onConnect(t)
        tab = "home"
        sub = null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (sub == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TABS.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t.route,
                            onClick = { tab = t.route },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            AnimatedContent(targetState = sub ?: tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { route ->
                when (route) {
                    "home" -> HomeScreen(onConnect = connectAndShow, openServers = { tab = "servers" })
                    "servers" -> ServersScreen(onConnect = connectAndShow)
                    "tools" -> ToolsScreen(openLog = { sub = "log" })
                    "settings" -> SettingsScreen(openApps = { sub = "apps" }, openLog = { sub = "log" })
                    "apps" -> AppsScreen(onBack = { sub = null })
                    "log" -> LogScreen(onBack = { sub = null })
                }
            }
        }
    }
}
