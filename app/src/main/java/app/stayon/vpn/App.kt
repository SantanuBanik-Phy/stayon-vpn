package app.stayon.vpn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import app.stayon.vpn.vpn.VpnController

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_STATUS, "VPN status", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "Protection alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    description = "Tells you the moment the VPN stops protecting you"
                }
            )
        }
        VpnController.init(this)
    }

    companion object {
        const val CH_STATUS = "status"
        const val CH_ALERT = "alerts"
    }
}
