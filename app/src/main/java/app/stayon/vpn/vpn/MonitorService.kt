package app.stayon.vpn.vpn

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.stayon.vpn.App
import app.stayon.vpn.R
import app.stayon.vpn.data.Net
import app.stayon.vpn.data.flagOf
import app.stayon.vpn.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps an ongoing status notification, checks every 20 seconds that traffic really flows,
 * and raises a loud alert the moment protection drops.
 */
class MonitorService : LifecycleService() {
    private var watchdog: Job? = null

    override fun onCreate() {
        super.onCreate()
        goForeground(buildStatus(VpnController.state.value))
        lifecycleScope.launch {
            VpnController.state.collect { st ->
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(ID_STATUS, buildStatus(st))
                if (st.phase == Phase.CONNECTED) startWatchdog() else { watchdog?.cancel(); watchdog = null }
                if (st.phase == Phase.DISCONNECTED || st.phase == Phase.ERROR) {
                    if (st.phase == Phase.DISCONNECTED) stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        goForeground(buildStatus(VpnController.state.value))
        return START_STICKY
    }

    private fun goForeground(n: Notification) {
        runCatching {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, ID_STATUS, n, type)
        }
    }

    private fun startWatchdog() {
        if (watchdog?.isActive == true) return
        watchdog = lifecycleScope.launch {
            delay(8000) // let the tunnel settle
            var fails = 0
            while (true) {
                if (VpnController.state.value.phase != Phase.CONNECTED) break
                fails = if (Net.reachable()) 0 else fails + 1
                if (fails >= 2) {
                    VpnController.onUnexpectedDrop("No traffic is getting through")
                    break
                }
                delay(if (fails > 0) 5000 else 20000)
            }
        }
    }

    private fun buildStatus(st: VpnState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val where = st.server?.let { "${flagOf(it.countryCode)} ${it.name}" } ?: ""
        val (title, text) = when (st.phase) {
            Phase.CONNECTED -> "Protected" to where
            Phase.CONNECTING -> "Connecting…" to where
            Phase.RECONNECTING -> "Reconnecting…" to (st.message ?: where)
            Phase.PAUSED -> "Paused – NOT protected" to "Turns back on automatically"
            Phase.ERROR -> "NOT protected" to (st.message ?: "Tap to fix")
            Phase.DISCONNECTED -> "Off" to ""
        }
        val b = NotificationCompat.Builder(this, App.CH_STATUS)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(st.phase != Phase.DISCONNECTED && st.phase != Phase.ERROR)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setColor(if (st.phase == Phase.CONNECTED) 0xFF2EE6A6.toInt() else 0xFFFF5C7A.toInt())
        if (st.phase == Phase.PAUSED) {
            b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(st.pausedUntil).setShowWhen(true)
            b.addAction(0, "Resume now", ActionReceiver.pi(this, ActionReceiver.RESUME))
        } else if (st.phase == Phase.CONNECTED) {
            b.setUsesChronometer(true).setWhen(st.connectedAt).setShowWhen(true)
            b.addAction(0, "Pause 15 min", ActionReceiver.pi(this, ActionReceiver.PAUSE15))
            b.addAction(0, "Disconnect", ActionReceiver.pi(this, ActionReceiver.STOP))
        } else if (st.phase != Phase.DISCONNECTED) {
            b.addAction(0, "Disconnect", ActionReceiver.pi(this, ActionReceiver.STOP))
        }
        return b.build()
    }

    companion object {
        private const val ID_STATUS = 1
        private const val ID_ALERT = 2

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java)) }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, MonitorService::class.java))
        }

        /** The loud "you are not protected" alert. */
        fun alertDrop(ctx: Context, reason: String) {
            if (!VpnController.prefs.dropAlerts) return
            val open = PendingIntent.getActivity(
                ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, App.CH_ALERT)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("⚠ VPN dropped – you are not protected")
                .setContentText(reason + if (VpnController.prefs.autoReconnect) ". Reconnecting…" else "")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVibrate(longArrayOf(0, 300, 150, 300))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n) }
        }
    }
}
