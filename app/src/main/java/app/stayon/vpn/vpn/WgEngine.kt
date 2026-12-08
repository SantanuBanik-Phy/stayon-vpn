package app.stayon.vpn.vpn

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config

/** Runs your own WireGuard server through the official WireGuard Go backend. */
class WgEngine(ctx: Context, private val onDown: () -> Unit) {
    private val backend = GoBackend(ctx.applicationContext)
    @Volatile private var expectUp = false

    private val tunnel = object : Tunnel {
        override fun getName() = "stayon"
        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN && expectUp) {
                expectUp = false
                onDown()
            }
        }
    }

    /** Blocking. Call from a background thread. */
    fun up(configText: String, excludedApps: Set<String>) {
        val cfg = Config.parse(withExclusions(configText, excludedApps).byteInputStream())
        backend.setState(tunnel, Tunnel.State.DOWN, null)
        backend.setState(tunnel, Tunnel.State.UP, cfg)
        expectUp = true
    }

    fun down() {
        expectUp = false
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
    }

    fun isUp(): Boolean = runCatching { backend.getState(tunnel) == Tunnel.State.UP }.getOrDefault(false)

    fun rxTx(): Pair<Long, Long> = runCatching {
        val s = backend.getStatistics(tunnel); s.totalRx() to s.totalTx()
    }.getOrDefault(0L to 0L)

    companion object {
        /** Split tunnelling: apps listed here bypass the VPN. */
        fun withExclusions(cfg: String, apps: Set<String>): String {
            if (apps.isEmpty()) return cfg
            if (cfg.contains("ExcludedApplications", true) || cfg.contains("IncludedApplications", true)) return cfg
            val line = "ExcludedApplications = " + apps.joinToString(", ")
            return cfg.replaceFirst(Regex("(?im)^\\s*\\[Interface\\]\\s*$"), "[Interface]\n$line")
        }

        fun validate(cfg: String): String? = runCatching {
            Config.parse(cfg.trim().byteInputStream()); null
        }.getOrElse { it.message ?: "Not a valid WireGuard config" }
    }
}
