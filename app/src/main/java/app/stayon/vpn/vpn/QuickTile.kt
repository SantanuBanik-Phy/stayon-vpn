package app.stayon.vpn.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.stayon.vpn.ui.MainActivity

/** One-tap on/off from the Quick Settings panel. */
class QuickTile : TileService() {
    override fun onStartListening() { refresh() }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val needsUi = VpnController.vpnPermissionIntent() != null ||
            (VpnController.state.value.server ?: VpnController.prefs.lastServer) == null
        if (needsUi) {
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION") startActivityAndCollapse(i)
            }
            return
        }
        VpnController.toggle()
        refresh()
    }

    private fun refresh() {
        val t = qsTile ?: return
        val ph = VpnController.state.value.phase
        t.state = if (ph == Phase.CONNECTED || ph == Phase.CONNECTING || ph == Phase.RECONNECTING) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = when (ph) {
            Phase.CONNECTED -> "Protected"; Phase.PAUSED -> "Paused"; Phase.CONNECTING, Phase.RECONNECTING -> "Connecting"; else -> "Off"
        }
        t.updateTile()
    }
}
