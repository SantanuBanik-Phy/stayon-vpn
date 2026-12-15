package app.openlane.vpn.system

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.openlane.vpn.MainActivity
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quick Settings tile: one tap to connect or disconnect from the notification shade. */
class QuickTileService : TileService() {
    private var job: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        job = CoroutineScope(Dispatchers.Main).launch {
            VpnController.status.collect { render() }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        super.onStopListening()
    }

    private fun render() {
        val tile = qsTile ?: return
        val st = VpnController.status.value
        tile.state = if (st.isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Openlane"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (st.phase) {
                Phase.CONNECTED -> st.server?.let { "${it.flag} ${it.countryName.ifBlank { it.name }}" } ?: "On"
                Phase.CONNECTING, Phase.RECONNECTING -> "Connecting…"
                Phase.PAUSED -> "Paused"
                else -> "Off"
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (VpnController.status.value.isActive) {
            VpnController.disconnect(this)
            return
        }
        if (VpnService.prepare(this) != null) {
            // Needs the one-time VPN permission: open the app.
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(i)
            }
            return
        }
        if (Settings.homeMode.value == app.openlane.vpn.data.HomeMode.PROXY && Settings.proxy.value.enabled) {
            VpnController.startProxy(this)
            return
        }
        val target = Settings.lastTarget.value?.let { Target.decode(it) } ?: Target.Best
        VpnController.connect(this, target)
    }
}
