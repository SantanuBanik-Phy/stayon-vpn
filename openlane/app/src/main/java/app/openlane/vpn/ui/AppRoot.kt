package app.openlane.vpn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.openlane.vpn.data.Target
import app.openlane.vpn.vpn.VpnController
import app.openlane.vpn.ui.screens.AppsScreen
import app.openlane.vpn.ui.screens.HomeScreen
import app.openlane.vpn.ui.screens.LogScreen
import app.openlane.vpn.ui.screens.ProxyScreen
import app.openlane.vpn.ui.screens.ProtonScreen
import app.openlane.vpn.ui.screens.ServersScreen
import app.openlane.vpn.ui.screens.SettingsScreen
import app.openlane.vpn.ui.screens.ToolsScreen

/** Screen requests from outside Compose (launcher shortcuts, notifications, tests). */
object Nav {
    val open = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

private val TABS = listOf(
    NavItem("home", "VPN", Icons.Rounded.Shield),
    NavItem("servers", "Locations", Icons.Rounded.Public),
    NavItem("tools", "Tools", Icons.Rounded.Build),
    NavItem("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
fun AppRoot(onConnect: (Target) -> Unit, onProxy: () -> Unit = {}) {
    var tab by rememberSaveable { mutableStateOf("home") }
    var sub by rememberSaveable { mutableStateOf<String?>(null) }
    val st by VpnController.status.collectAsState()

    BackHandler(enabled = sub != null || tab != "home") {
        if (sub != null) sub = null else tab = "home"
    }

    val openRequest by Nav.open.collectAsState()
    LaunchedEffect(openRequest) {
        when (val r = openRequest) {
            "home", "servers", "tools", "settings" -> { tab = r; sub = null }
            "proxy", "log", "apps", "proton", "map" -> sub = r
        }
        Nav.open.value = null
    }

    val connectAndShow: (Target) -> Unit = { t ->
        onConnect(t)
        tab = "home"
        sub = null
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(st.phase)
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (sub == null) GlassNavBar(TABS, tab) { tab = it }
            },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                AnimatedContent(targetState = sub ?: tab, transitionSpec = {
                    val order = listOf("home", "servers", "tools", "settings")
                    val from = order.indexOf(initialState)
                    val to = order.indexOf(targetState)
                    val ease = androidx.compose.animation.core.FastOutSlowInEasing
                    when {
                        // Opening a sub-screen slides it in from the side; closing slides it back out.
                        to < 0 -> (slideInHorizontally(tween(320, easing = ease)) { it / 4 } + fadeIn(tween(240))) togetherWith
                            fadeOut(tween(160))
                        from < 0 -> fadeIn(tween(240, delayMillis = 40)) togetherWith
                            (slideOutHorizontally(tween(280, easing = ease)) { it / 4 } + fadeOut(tween(200)))
                        // Between tabs: a short glide in the direction of the tab.
                        else -> (slideInHorizontally(tween(300, easing = ease)) { (if (to > from) 1 else -1) * it / 10 } +
                            fadeIn(tween(240, delayMillis = 40))) togetherWith fadeOut(tween(140))
                    }
                }, label = "nav") { route ->
                    when (route) {
                        "home" -> HomeScreen(
                            onConnect = connectAndShow,
                            onProxy = { onProxy(); tab = "home"; sub = null },
                            openServers = { tab = "servers" },
                            openProxy = { sub = "proxy" },
                            openProton = { sub = "proton" },
                            openApps = { sub = "apps" },
                            openTools = { tab = "tools" },
                            openMap = { sub = "map" },
                        )
                        "servers" -> ServersScreen(onConnect = connectAndShow)
                        "tools" -> ToolsScreen(openLog = { sub = "log" }, openProxy = { sub = "proxy" }, openProton = { sub = "proton" }, openApps = { sub = "apps" })
                        "settings" -> SettingsScreen(openApps = { sub = "apps" }, openLog = { sub = "log" }, openProxy = { sub = "proxy" },
                            openProton = { sub = "proton" })
                        "apps" -> AppsScreen(onBack = { sub = null })
                        "log" -> LogScreen(onBack = { sub = null })
                        "proxy" -> ProxyScreen(onBack = { sub = null })
                        "proton" -> ProtonScreen(onBack = { sub = null }, onConnect = connectAndShow)
                        "map" -> app.openlane.vpn.ui.screens.MapScreen(onBack = { sub = null }, onConnect = connectAndShow, openProton = { sub = "proton" })
                    }
                }
            }
        }
        UpdateBanner()
    }
}
