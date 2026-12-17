package app.openlane.vpn.vpn

import android.content.Context
import android.content.Intent
import android.os.Build
import app.openlane.vpn.data.Server
import app.openlane.vpn.data.Target
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Phase { IDLE, CONNECTING, CONNECTED, RECONNECTING, PAUSED, FAILED }

/** VPN = through a VPN server (free or Proton). PROXY = the whole phone through the saved proxy, no VPN server. */
enum class Mode { VPN, PROXY }

data class ExitInfo(
    val ip: String,
    val countryCode: String,
    val country: String,
    val city: String,
    val isp: String,
    val matches: Boolean?,
)

data class VpnStatus(
    val phase: Phase = Phase.IDLE,
    val server: Server? = null,
    val target: Target? = null,
    val detail: String = "",
    val attempt: Int = 0,
    val attempts: Int = 0,
    val connectedSince: Long = 0,
    val bytesIn: Long = 0,
    val bytesOut: Long = 0,
    val rateIn: Long = 0,
    val rateOut: Long = 0,
    val localIp: String = "",
    val dns: List<String> = emptyList(),
    val exit: ExitInfo? = null,
    val checkingExit: Boolean = false,
    val error: String? = null,
    val pausedUntil: Long = 0,
    val blocking: Boolean = false,
    val mode: Mode = Mode.VPN,
    /** In proxy mode: "HTTP host:port" of the proxy in use. */
    val proxyLabel: String = "",
    /** In proxy mode: round trip to the proxy in ms, measured every few seconds (-1 = not answering, 0 = not yet). */
    val latencyMs: Long = 0,
    /** In proxy mode: the proxy was switched to a saved one because the previous stopped answering. */
    val switchedFrom: String = "",
) {
    val isActive: Boolean get() = phase == Phase.CONNECTING || phase == Phase.CONNECTED || phase == Phase.RECONNECTING || phase == Phase.PAUSED
}

/** Shared state between the VPN service and the UI, plus the commands the UI sends. */
object VpnController {
    /** Android's "Always-on VPN" for Openlane: true/false once the VPN service has run, null before that. */
    val alwaysOn = MutableStateFlow<Boolean?>(null)
    /** Android's "Block connections without VPN" for Openlane (same rule as [alwaysOn]). */
    val lockdown = MutableStateFlow<Boolean?>(null)
    private val _status = MutableStateFlow(VpnStatus())
    val status: StateFlow<VpnStatus> = _status.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    /** Download/upload rate samples (bytes per second), newest last, for the live graph. */
    private val _history = MutableStateFlow<List<Pair<Long, Long>>>(emptyList())
    val history: StateFlow<List<Pair<Long, Long>>> = _history.asStateFlow()

    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun log(msg: String) {
        val line = "${fmt.format(Date())}  $msg"
        android.util.Log.i("Openlane", msg)
        _log.update { (it + line).takeLast(600) }
    }

    fun clearLog() { _log.value = emptyList() }

    internal fun update(f: (VpnStatus) -> VpnStatus) = _status.update(f)

    internal fun pushRate(inRate: Long, outRate: Long) = _history.update { (it + (inRate to outRate)).takeLast(60) }
    internal fun clearHistory() { _history.value = emptyList(); _latency.value = emptyList() }

    /** Proxy round-trip samples (ms, -1 when it didn't answer), newest last, for the latency graph. */
    private val _latency = MutableStateFlow<List<Long>>(emptyList())
    val latency: StateFlow<List<Long>> = _latency.asStateFlow()
    internal fun pushLatency(ms: Long) = _latency.update { (it + ms).takeLast(40) }

    // ---- commands ----

    const val ACTION_CONNECT = "app.openlane.vpn.CONNECT"
    const val ACTION_DISCONNECT = "app.openlane.vpn.DISCONNECT"
    const val ACTION_NEXT = "app.openlane.vpn.NEXT"
    const val ACTION_PAUSE = "app.openlane.vpn.PAUSE"
    const val ACTION_RESUME = "app.openlane.vpn.RESUME"
    const val ACTION_PROXY = "app.openlane.vpn.PROXY"
    const val EXTRA_TARGET = "target"
    const val EXTRA_MINUTES = "minutes"

    fun connect(context: Context, target: Target) {
        start(context, Intent(context, OpenlaneVpnService::class.java)
            .setAction(ACTION_CONNECT).putExtra(EXTRA_TARGET, target.encode()))
    }

    /** Proxy-only mode: sends every app through the saved proxy (no VPN server). */
    fun startProxy(context: Context) {
        start(context, Intent(context, OpenlaneVpnService::class.java).setAction(ACTION_PROXY))
    }

    fun disconnect(context: Context) {
        if (!_status.value.isActive && _status.value.phase != Phase.FAILED) {
            update { it.copy(phase = Phase.IDLE) }
            return
        }
        context.startService(Intent(context, OpenlaneVpnService::class.java).setAction(ACTION_DISCONNECT))
    }

    fun next(context: Context) = context.startService(Intent(context, OpenlaneVpnService::class.java).setAction(ACTION_NEXT))

    fun pause(context: Context, minutes: Int) = context.startService(
        Intent(context, OpenlaneVpnService::class.java).setAction(ACTION_PAUSE).putExtra(EXTRA_MINUTES, minutes))

    fun resume(context: Context) = context.startService(Intent(context, OpenlaneVpnService::class.java).setAction(ACTION_RESUME))

    private fun start(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
    }
}
