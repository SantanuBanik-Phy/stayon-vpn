package app.stayon.vpn.vpn

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Buttons on the status notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            STOP -> VpnController.disconnect()
            PAUSE15 -> VpnController.pause(15)
            RESUME -> VpnController.resumeNow()
        }
    }

    companion object {
        const val STOP = "app.stayon.vpn.STOP"
        const val PAUSE15 = "app.stayon.vpn.PAUSE15"
        const val RESUME = "app.stayon.vpn.RESUME"

        fun pi(ctx: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            ctx, action.hashCode(),
            Intent(ctx, ActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
