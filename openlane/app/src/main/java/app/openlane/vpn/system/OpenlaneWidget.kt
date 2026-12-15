package app.openlane.vpn.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import app.openlane.vpn.MainActivity
import app.openlane.vpn.R
import app.openlane.vpn.data.HomeMode
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.vpn.Mode
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnController
import app.openlane.vpn.vpn.VpnStatus

/** Home screen widget: status at a glance and a one-tap power button. */
class OpenlaneWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context, VpnController.status.value)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TOGGLE) return
        val st = VpnController.status.value
        when {
            st.isActive -> VpnController.disconnect(context)
            VpnService.prepare(context) != null -> context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Settings.homeMode.value == HomeMode.PROXY && Settings.proxy.value.enabled -> VpnController.startProxy(context)
            else -> VpnController.connect(context, Settings.lastTarget.value?.let { Target.decode(it) } ?: Target.Best)
        }
    }

    companion object {
        const val ACTION_TOGGLE = "app.openlane.vpn.WIDGET_TOGGLE"

        /** Redraws every Openlane widget. Cheap; called when the status changes. */
        fun refresh(context: Context, st: VpnStatus) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(context, OpenlaneWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val v = views(context, st)
            ids.forEach { runCatching { mgr.updateAppWidget(it, v) } }
        }

        private fun views(context: Context, st: VpnStatus): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_openlane)
            val status = when (st.phase) {
                Phase.CONNECTED -> if (st.mode == Mode.PROXY) I18n.tr("Proxy on")
                    else "${st.server?.flag ?: ""} ${I18n.tr("Protected")} · ${st.server?.countryName ?: ""}".trim()
                Phase.CONNECTING, Phase.RECONNECTING -> I18n.tr("Connecting…")
                Phase.PAUSED -> I18n.tr("Paused")
                Phase.FAILED -> I18n.tr("Not connected")
                Phase.IDLE -> I18n.tr("Not protected")
            }
            v.setTextViewText(R.id.widget_status, status)
            v.setTextColor(R.id.widget_status, if (st.phase == Phase.CONNECTED) 0xFF3DF5C8.toInt() else 0xB3FFFFFF.toInt())
            v.setInt(R.id.widget_button, "setBackgroundResource",
                if (st.isActive) R.drawable.widget_btn_on else R.drawable.widget_btn_off)
            val toggle = PendingIntent.getBroadcast(context, 1,
                Intent(context, OpenlaneWidget::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val open = PendingIntent.getActivity(context, 2,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_button, toggle)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }
    }
}
