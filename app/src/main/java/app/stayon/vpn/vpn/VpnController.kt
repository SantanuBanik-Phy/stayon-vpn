package app.stayon.vpn.vpn

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.VpnService
import app.stayon.vpn.data.Prefs
import app.stayon.vpn.data.Server
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, PAUSED, ERROR }

data class VpnState(
    val phase: Phase = Phase.DISCONNECTED,
    val server: Server? = null,
    val connectedAt: Long = 0,
    val pausedUntil: Long = 0,
    val message: String? = null,
)

@SuppressLint("StaticFieldLeak")
object VpnController {
    private lateinit var app: Context
    lateinit var prefs: Prefs
        private set
    private val _state = MutableStateFlow(VpnState())
    val state: StateFlow<VpnState> = _state
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var wg: WgEngine
    lateinit var ovpn: OpenVpnBridge
        private set
    private var pauseJob: Job? = null
    private var ovpnActive = false

    fun init(ctx: Context) {
        app = ctx.applicationContext
        prefs = Prefs(app)
        wg = WgEngine(app) { scope.launch { onUnexpectedDrop("WireGuard tunnel stopped") } }
        ovpn = OpenVpnBridge(app) { st, msg -> scope.launch { onOpenVpnState(st, msg) } }
        // Android "Always-on VPN" starts us with no screen open: bring the last server back up.
        GoBackend.setAlwaysOnCallback {
            scope.launch {
                val last = prefs.lastServer as? Server.Personal ?: prefs.personalServers().firstOrNull()
                if (last != null && _state.value.phase != Phase.CONNECTED) connect(last)
            }
        }
    }

    /** Non-null when Android must ask the user for VPN permission first (WireGuard servers). */
    fun vpnPermissionIntent(): Intent? = VpnService.prepare(app)

    fun connect(server: Server) {
        pauseJob?.cancel()
        prefs.lastServer = server
        _state.value = VpnState(Phase.CONNECTING, server)
        MonitorService.start(app)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    // Only one engine at a time.
                    if (server is Server.Personal) {
                        if (ovpnActive) { ovpn.stop(); ovpnActive = false }
                        wg.up(server.wgConfig, prefs.excludedApps); true
                    } else {
                        wg.down()
                        ovpnActive = true
                        ovpn.start((server as Server.Free).ovpnConfig)
                    }
                }.onFailure { e -> _state.update { it.copy(message = e.message) } }.getOrDefault(false)
            }
            when {
                !ok -> _state.update { it.copy(phase = Phase.ERROR, message = it.message ?: "Could not start the VPN") }
                server is Server.Personal -> _state.update { it.copy(phase = Phase.CONNECTED, connectedAt = now(), message = null) }
                // OpenVPN reports CONNECTED through its status callback.
                else -> Unit
            }
        }
    }

    fun disconnect() {
        pauseJob?.cancel()
        val s = _state.value.server
        scope.launch(Dispatchers.IO) {
            wg.down()
            if (ovpnActive) { ovpn.stop(); ovpnActive = false }
        }
        _state.value = VpnState(Phase.DISCONNECTED, s)
        MonitorService.stop(app)
    }

    fun toggle() {
        when (_state.value.phase) {
            Phase.CONNECTED, Phase.CONNECTING, Phase.RECONNECTING -> disconnect()
            else -> (_state.value.server ?: prefs.lastServer ?: prefs.personalServers().firstOrNull())?.let { connect(it) }
        }
    }

    /** Turn protection off for a while, then back on automatically. */
    fun pause(minutes: Int) {
        val s = _state.value.server ?: return
        scope.launch(Dispatchers.IO) {
            wg.down()
            if (ovpnActive) { ovpn.stop(); ovpnActive = false }
        }
        val until = now() + minutes * 60_000L
        _state.value = VpnState(Phase.PAUSED, s, pausedUntil = until)
        MonitorService.start(app) // keeps the timer alive and shows "Resume now"
        pauseJob?.cancel()
        pauseJob = scope.launch {
            delay(until - now())
            if (_state.value.phase == Phase.PAUSED) connect(s)
        }
    }

    fun resumeNow() { _state.value.server?.let { connect(it) } }

    /** Called by the watchdog when traffic stops flowing. */
    fun onUnexpectedDrop(reason: String) {
        val st = _state.value
        if (st.phase != Phase.CONNECTED && st.phase != Phase.CONNECTING) return
        MonitorService.alertDrop(app, reason)
        val s = st.server
        if (prefs.autoReconnect && s != null) {
            _state.value = st.copy(phase = Phase.RECONNECTING, message = reason)
            scope.launch { delay(1500); if (_state.value.phase == Phase.RECONNECTING) connect(s) }
        } else {
            _state.value = st.copy(phase = Phase.ERROR, message = reason)
        }
    }

    private fun onOpenVpnState(st: String, msg: String) {
        if (!ovpnActive) return
        val cur = _state.value
        when (st) {
            "CONNECTED" -> if (cur.phase != Phase.CONNECTED)
                _state.value = cur.copy(phase = Phase.CONNECTED, connectedAt = now(), message = null)
            "AUTH_FAILED" -> { ovpnActive = false; _state.value = cur.copy(phase = Phase.ERROR, message = "Server refused the login") }
            "NOPROCESS", "EXITING" -> if (cur.phase == Phase.CONNECTED) onUnexpectedDrop("Free server disconnected")
            "NONETWORK" -> if (cur.phase == Phase.CONNECTED) _state.value = cur.copy(message = "Waiting for network…")
            "RECONNECTING", "CONNECTRETRY" -> if (cur.phase == Phase.CONNECTED) _state.value = cur.copy(phase = Phase.RECONNECTING, message = msg)
        }
    }

    fun stats(): Pair<Long, Long> = if (_state.value.server is Server.Personal) wg.rxTx() else 0L to 0L

    private fun now() = System.currentTimeMillis()
}
