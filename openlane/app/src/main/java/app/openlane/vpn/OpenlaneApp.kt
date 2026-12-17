package app.openlane.vpn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import app.openlane.vpn.data.CustomProfiles
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class OpenlaneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        app.openlane.vpn.data.Usage.init(this)
        CustomProfiles.init(this)
        app.openlane.vpn.data.WgProfiles.init(this)
        app.openlane.vpn.data.ProxyStore.init(this)
        ServerRepository.init(this)
        app.openlane.vpn.data.ProtonAccount.init(this)
        app.openlane.vpn.data.ProtonServers.init(this)
        app.openlane.vpn.data.Geo.init(this)
        app.openlane.vpn.data.History.init(this)
        createChannels()
        // Keep home-screen widgets in step with the connection.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            app.openlane.vpn.vpn.VpnController.status
                .map { Triple(it.phase, it.mode, it.server?.id) }
                .distinctUntilChanged()
                .collect { runCatching { app.openlane.vpn.system.OpenlaneWidget.refresh(this@OpenlaneApp, app.openlane.vpn.vpn.VpnController.status.value) } }
        }
        // Connection history: every status change (bytes included, so a session's data is known when it ends).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            app.openlane.vpn.vpn.VpnController.status.collect { runCatching { app.openlane.vpn.data.History.onStatus(it) } }
        }
        // Rotating IP: while the VPN is connected, move to a fresh server every N minutes (if turned on).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            var lastRotate = 0L
            while (true) {
                kotlinx.coroutines.delay(15_000)
                val min = Settings.rotateMinutes.value
                val st = app.openlane.vpn.vpn.VpnController.status.value
                if (min <= 0 || st.phase != app.openlane.vpn.vpn.Phase.CONNECTED || st.mode != app.openlane.vpn.vpn.Mode.VPN) continue
                val since = maxOf(st.connectedSince, lastRotate)
                if (since > 0 && System.currentTimeMillis() - since >= min * 60_000L) {
                    lastRotate = System.currentTimeMillis()
                    app.openlane.vpn.vpn.VpnController.log("Rotating IP: moving to a fresh server (every $min min)")
                    runCatching { app.openlane.vpn.vpn.VpnController.next(this@OpenlaneApp) }
                }
            }
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        val status = NotificationChannel(CHANNEL_STATUS, "VPN status", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows while the VPN is on. Silent."
            setShowBadge(false)
        }
        val alerts = NotificationChannel(CHANNEL_ALERTS, "VPN alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tells you right away if the VPN drops or can't connect."
            enableVibration(true)
        }
        nm.createNotificationChannel(status)
        nm.createNotificationChannel(alerts)
    }

    companion object {
        const val CHANNEL_STATUS = "vpn_status"
        const val CHANNEL_ALERTS = "vpn_alerts"
    }
}
