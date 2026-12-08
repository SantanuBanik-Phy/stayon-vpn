package app.stayon.vpn.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import de.blinkt.openvpn.api.IOpenVPNAPIService
import de.blinkt.openvpn.api.IOpenVPNStatusCallback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Talks to the free, open-source "OpenVPN for Android" app through its public API,
 * so the worldwide VPN Gate servers (which only speak OpenVPN) work from inside this app.
 */
class OpenVpnBridge(private val ctx: Context, private val onState: (String, String) -> Unit) {
    private var service: IOpenVPNAPIService? = null
    private var ready = CompletableDeferred<IOpenVPNAPIService?>()

    private val callback = object : IOpenVPNStatusCallback.Stub() {
        override fun newStatus(uuid: String?, state: String?, message: String?, level: String?) {
            onState(state ?: "", message ?: "")
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = IOpenVPNAPIService.Stub.asInterface(binder)
            service = s
            runCatching { s.registerStatusCallback(callback) }
            ready.complete(s)
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            ready = CompletableDeferred()
        }
    }

    fun isInstalled(): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(PKG, 0); true
    }.getOrDefault(false)

    suspend fun bind(): IOpenVPNAPIService? {
        service?.let { return it }
        if (!isInstalled()) return null
        val i = Intent(IOpenVPNAPIService::class.java.name).setPackage(PKG)
        val ok = runCatching { ctx.bindService(i, conn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!ok) return null
        return withTimeoutOrNull(5000) { ready.await() }
    }

    /** Returns an Intent the user must approve first (API access or VPN permission), or null when ready. */
    suspend fun permissionIntent(): Intent? {
        val s = bind() ?: return null
        return runCatching { s.prepare(ctx.packageName) }.getOrNull()
            ?: runCatching { s.prepareVPNService() }.getOrNull()
    }

    suspend fun start(config: String): Boolean {
        val s = bind() ?: return false
        return runCatching { s.startVPN(fixConfig(config)); true }.getOrDefault(false)
    }

    fun stop() { runCatching { service?.disconnect() } }

    companion object {
        const val PKG = "de.blinkt.openvpn"

        /** VPN Gate configs are old-style; let newer OpenVPN clients negotiate their cipher. */
        fun fixConfig(cfg: String): String {
            var c = cfg.replace("\r\n", "\n")
            if (!c.contains("data-ciphers")) c += "\ndata-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC\n"
            return c
        }
    }
}
