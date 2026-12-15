package app.openlane.vpn.vpn

/**
 * JNI bridge to hev-socks5-tunnel (heiher/hev-socks5-tunnel, MIT), a small tun-to-SOCKS5 engine
 * built from source in CI. It reads the phone's packets from the VPN interface and sends every
 * TCP connection (and UDP, where the proxy allows it) through a SOCKS5 proxy. DNS is answered
 * locally with mapped addresses, so the proxy resolves names itself.
 *
 * The native library registers these methods on this exact class name (set at build time with
 * -DPKGNAME=app/openlane/vpn/vpn -DCLSNAME=TProxy), so it must not be renamed or moved.
 */
object TProxy {
    val available: Boolean by lazy {
        runCatching { System.loadLibrary("hev-socks5-tunnel"); true }.getOrElse {
            VpnController.log("Proxy engine not available: ${it.message}")
            false
        }
    }

    @JvmStatic external fun TProxyStartService(configPath: String, fd: Int): Boolean
    @JvmStatic external fun TProxyStopService(): Boolean
    @JvmStatic external fun TProxyIsRunning(): Boolean
    /** [tx packets, tx bytes, rx packets, rx bytes] of the tunnel interface. */
    @JvmStatic external fun TProxyGetStats(): LongArray?
}
