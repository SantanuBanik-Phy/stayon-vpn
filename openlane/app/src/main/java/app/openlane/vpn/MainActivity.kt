package app.openlane.vpn

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.openlane.vpn.data.AutoTarget
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.Updater
import app.openlane.vpn.ui.theme.isDarkUi
import app.openlane.vpn.ui.AppRoot
import app.openlane.vpn.ui.theme.OpenlaneTheme
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        /** Opens a screen directly: home, servers, tools, settings, proxy, log or apps. */
        const val EXTRA_OPEN = "open"
    }

    private var pendingTarget: Target? = null
    private var pendingProxy = false

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val t = pendingTarget
        val proxy = pendingProxy
        pendingTarget = null
        pendingProxy = false
        if (res.resultCode == RESULT_OK && proxy) {
            VpnController.startProxy(this)
        } else if (res.resultCode == RESULT_OK && t != null) {
            VpnController.connect(this, t)
        } else if (t != null || proxy) {
            Toast.makeText(this, "Openlane needs the VPN permission to protect you.", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun requestConnect(target: Target) {
        val intent = try {
            VpnService.prepare(this)
        } catch (e: Exception) {
            Toast.makeText(this, "VPN is not available: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        if (intent != null) {
            pendingTarget = target
            vpnPermission.launch(intent)
        } else {
            VpnController.connect(this, target)
        }
    }

    /** Proxy-only mode needs the same one-time VPN permission. */
    fun requestProxy() {
        val intent = try {
            VpnService.prepare(this)
        } catch (e: Exception) {
            Toast.makeText(this, "VPN is not available: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        if (intent != null) {
            pendingProxy = true
            pendingTarget = null
            vpnPermission.launch(intent)
        } else {
            VpnController.startProxy(this)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { app.openlane.vpn.ui.Nav.open.value = it }
        app.openlane.vpn.ui.WgImport.handleIntent(this, intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) intent?.getStringExtra(EXTRA_OPEN)?.let { app.openlane.vpn.ui.Nav.open.value = it }
        if (savedInstanceState == null) app.openlane.vpn.ui.WgImport.handleIntent(this, intent)
        intent?.getIntExtra("intro_ms", 0)?.takeIf { it in 500..20000 }?.let { app.openlane.vpn.ui.IntroState.durationMs = it }
        enableEdgeToEdge()
        setContent {
            OpenlaneTheme {
                val dark = isDarkUi()
                DisposableEffect(dark) {
                    val t = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                        navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    )
                    onDispose { }
                }
                var intro by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(!app.openlane.vpn.ui.IntroState.shown) }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    AppRoot(onConnect = ::requestConnect, onProxy = ::requestProxy)
                    val onboarded by Settings.onboarded.collectAsState()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !onboarded && !intro,
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(400)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(350)) +
                            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(350), targetScale = 1.06f),
                    ) { app.openlane.vpn.ui.WelcomeTour { Settings.setOnboarded() } }
                    app.openlane.vpn.ui.WgImportDialog()
                    if (intro) app.openlane.vpn.ui.IntroOverlay { app.openlane.vpn.ui.IntroState.shown = true; intro = false }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch { runCatching { ServerRepository.refreshIfStale() } }
        lifecycleScope.launch { runCatching { app.openlane.vpn.data.ProtonServers.refreshIfStale() } }
        if (Settings.autoUpdate.value) lifecycleScope.launch { runCatching { Updater.check() } }
        if (savedInstanceState == null && Settings.connectOnLaunch.value && !VpnController.status.value.isActive &&
            Settings.homeMode.value == app.openlane.vpn.data.HomeMode.PROXY && Settings.proxy.value.enabled
        ) {
            requestProxy()
        } else if (savedInstanceState == null && Settings.connectOnLaunch.value && !VpnController.status.value.isActive) {
            val target = when (Settings.autoTarget.value) {
                AutoTarget.LAST -> Settings.lastTarget.value?.let { Target.decode(it) } ?: Target.Best
                AutoTarget.BEST -> Target.Best
                AutoTarget.FAVORITE -> Settings.favoriteTarget() ?: Target.Best
            }
            requestConnect(target)
        }
    }
}
