package app.openlane.vpn.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import app.openlane.vpn.data.AutoTarget
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.vpn.VpnController

/** Reconnects after the phone restarts, if the user turned that on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Settings.connectOnBoot.value) return
        if (VpnService.prepare(context) != null) return
        if (Settings.homeMode.value == app.openlane.vpn.data.HomeMode.PROXY && Settings.proxy.value.enabled) {
            runCatching { VpnController.startProxy(context) }
            return
        }
        val target = when (Settings.autoTarget.value) {
            AutoTarget.LAST -> Settings.lastTarget.value?.let { Target.decode(it) } ?: Target.Best
            AutoTarget.BEST -> Target.Best
            AutoTarget.FAVORITE -> Settings.favoriteTarget() ?: Target.Best
        }
        runCatching { VpnController.connect(context, target) }
    }
}
