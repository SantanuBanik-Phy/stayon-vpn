package app.openlane.vpn.vpn

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.openlane.vpn.BuildConfig
import app.openlane.vpn.MainActivity
import app.openlane.vpn.OpenlaneApp
import app.openlane.vpn.R
import app.openlane.vpn.data.AutoTarget
import app.openlane.vpn.data.HomeMode
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import app.openlane.vpn.data.Proto
import app.openlane.vpn.data.Server
import app.openlane.vpn.data.ServerRepository
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.ProxyConfig
import app.openlane.vpn.data.ProxyType
import app.openlane.vpn.data.SplitMode
import app.openlane.vpn.data.Target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileDescriptor
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * The VPN itself. Picks servers, runs the bundled OpenVPN binary for each attempt, builds the
 * Android tun interface when OpenVPN asks for it, fails over to the next server when one does not
 * work, and keeps traffic blocked between attempts when the kill switch is on.
 */
class OpenlaneVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var pauseJob: Job? = null
    @Volatile private var session: Running? = null

    /** Our copy of the current tun. Holding it keeps traffic blocked while we reconnect. */
    @Volatile private var heldTun: ParcelFileDescriptor? = null
    @Volatile private var lastTunConfig: String? = null
    @Volatile private var userStopped = false
    private var currentTarget: Target = Target.Best
    private var lastNotifyAt = 0L
    /** Proxy-only mode run (no VPN server), when that mode is on. */
    @Volatile private var proxyRun: ProxyRun? = null
    @Volatile private var proxyMode = false

    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            VpnController.alwaysOn.value = isAlwaysOn
            VpnController.lockdown.value = isLockdownEnabled
        }
        when (intent?.action) {
            VpnController.ACTION_DISCONNECT -> {
                stopVpn("Disconnected")
                return START_NOT_STICKY
            }
            VpnController.ACTION_NEXT -> {
                if (!VpnController.status.value.isActive) { stopSelfIfIdle(); return START_NOT_STICKY }
                nextServer()
            }
            VpnController.ACTION_PAUSE -> {
                if (!VpnController.status.value.isActive) { stopSelfIfIdle(); return START_NOT_STICKY }
                pause(intent.getIntExtra(VpnController.EXTRA_MINUTES, 15))
            }
            VpnController.ACTION_RESUME -> {
                pauseJob?.cancel()
                if (proxyMode) startProxy() else startConnect(currentTarget)
            }
            VpnController.ACTION_CONNECT -> startConnect(Target.decode(intent.getStringExtra(VpnController.EXTRA_TARGET)))
            VpnController.ACTION_PROXY -> startProxy()
            else -> {
                // Started by Android's Always-on VPN, after boot, or restarted after being killed.
                VpnController.log("Started by the system (always-on or restart)")
                if (Settings.homeMode.value == HomeMode.PROXY && Settings.proxy.value.enabled) startProxy() else startConnect(autoTarget())
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        // WireGuard runs in its own VPN service of this app; Android may revoke ours when that one starts.
        if (session is WgSession) { VpnController.log("Handed the tunnel to WireGuard"); return }
        VpnController.log("VPN permission revoked or another VPN took over")
        stopVpn("Another VPN took over")
    }

    override fun onDestroy() {
        userStopped = true
        app.openlane.vpn.data.Usage.flush()
        proxyRun?.stop()
        proxyRun = null
        session?.stop()
        closeTun()
        scope.cancel()
        super.onDestroy()
    }

    private fun autoTarget(): Target = when (Settings.autoTarget.value) {
        AutoTarget.LAST -> Settings.lastTarget.value?.let { Target.decode(it) } ?: Target.Best
        AutoTarget.BEST -> Target.Best
        AutoTarget.FAVORITE -> Settings.favoriteTarget() ?: Target.Best
    }

    // ------------------------------------------------------------------ control

    private fun startConnect(target: Target) {
        userStopped = false
        fallbackServer = null
        currentTarget = target
        pauseJob?.cancel()
        if (proxyMode || proxyRun != null) {
            proxyRun?.stop(); proxyRun = null
            proxyMode = false
            VpnController.clearHistory()
        }
        Settings.setLastTarget(target.encode())
        VpnController.update {
            it.copy(phase = Phase.CONNECTING, target = target, detail = if (target.isProton) "Finding the fastest Proton server…" else "Finding the best server…",
                error = null, exit = null, pausedUntil = 0, attempt = 0, attempts = 0, mode = Mode.VPN, proxyLabel = "",
                connectedSince = 0)
        }
        goForeground()
        if (prepare(this) != null) {
            fail("VPN permission is needed. Open Openlane and tap Connect once.")
            return
        }
        val previous = loopJob
        loopJob = scope.launch {
            session?.stop()
            previous?.cancel()
            previous?.join()
            connectLoop(target)
        }
    }

    @Volatile private var fallbackServer: Server? = null

    private fun nextServer() {
        val st = VpnController.status.value
        if (proxyMode) return
        val current = st.server
        if (current != null) {
            ServerRepository.markBad(current.id, 5 * 60 * 1000L)
            if (current.proton) ProtonServers.markBad(current.name, 5 * 60 * 1000L)
        }
        val target = when (val t = currentTarget) {
            is Target.Single -> current?.takeIf { !it.custom }?.let {
                if (it.wg) app.openlane.vpn.data.WgProfiles.nextAfter(it.id)?.let { n -> Target.Single(n.id) } ?: t
                else if (it.proton) Target.Proton(it.countryCode) else Target.Country(it.countryCode)
            } ?: t
            else -> t
        }
        VpnController.log("Switching to another server")
        startConnect(target)
        // If no other server answers, go back to the one that was working instead of leaving the user offline.
        fallbackServer = current?.takeIf { st.phase == Phase.CONNECTED }
    }

    private fun pause(minutes: Int) {
        userStopped = true
        loopJob?.cancel()
        session?.stop()
        proxyRun?.stop(); proxyRun = null
        closeTun()
        val until = System.currentTimeMillis() + minutes * 60_000L
        VpnController.update { it.copy(phase = Phase.PAUSED, pausedUntil = until, detail = "Paused", exit = null, rateIn = 0, rateOut = 0) }
        VpnController.log("Paused for $minutes min")
        notifyStatus(force = true)
        pauseJob?.cancel()
        pauseJob = scope.launch {
            delay(minutes * 60_000L)
            if (VpnController.status.value.phase == Phase.PAUSED) { if (proxyMode) startProxy() else startConnect(currentTarget) }
        }
    }

    private fun stopVpn(reason: String) {
        userStopped = true
        pauseJob?.cancel()
        loopJob?.cancel()
        session?.stop()
        session = null
        proxyRun?.stop(); proxyRun = null
        closeTun()
        VpnController.update { VpnStatus(phase = Phase.IDLE, detail = reason, target = it.target) }
        VpnController.clearHistory()
        VpnController.log(reason)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopSelfIfIdle() {
        if (!VpnController.status.value.isActive) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun fail(message: String) {
        session?.stop()
        session = null
        proxyRun?.stop(); proxyRun = null
        closeTun()
        VpnController.update { it.copy(phase = Phase.FAILED, error = message, detail = message, rateIn = 0, rateOut = 0) }
        VpnController.log("Failed: $message")
        alert("Openlane couldn't connect", message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTun() {
        heldTun?.let { runCatching { it.close() } }
        heldTun = null
        lastTunConfig = null
        VpnController.update { it.copy(blocking = false) }
    }

    // ------------------------------------------------------------------ proxy-only mode

    /** Sends every app on the phone through the saved proxy. No VPN server is involved. */
    private fun startProxy() {
        userStopped = false
        proxyMode = true
        pauseJob?.cancel()
        val cfg = Settings.proxy.value
        VpnController.update {
            VpnStatus(phase = Phase.CONNECTING, mode = Mode.PROXY, proxyLabel = cfg.label, detail = "Checking your proxy…")
        }
        VpnController.clearHistory()
        goForeground()
        if (prepare(this) != null) {
            fail("VPN permission is needed. Open Openlane and tap Connect once.")
            return
        }
        val previous = loopJob
        loopJob = scope.launch {
            session?.stop()
            previous?.cancel()
            previous?.join()
            proxyRun?.stop(); proxyRun = null
            closeTun()
            runProxy(cfg)
        }
    }

    private suspend fun runProxy(cfg: ProxyConfig) {
        if (!cfg.enabled) {
            fail("Set up a proxy first: Proxy → enter its address and port.")
            return
        }
        if (!TProxy.available) {
            fail("Proxy-only mode isn't available on this phone (engine didn't load). VPN mode still works.")
            return
        }
        VpnController.log("Proxy mode: checking ${cfg.type.label} proxy ${cfg.host}:${cfg.port}")
        val check = ProxyCheck.test(this, cfg)
        if (userStopped) return
        if (!check.ok) {
            app.openlane.vpn.data.ProxyStore.record(cfg, false, 0, null, null)
            fail("Your proxy didn't work: ${check.message}")
            return
        }
        VpnController.log("Proxy works, exit ${check.ip} (${check.country ?: "?"}), ${check.ms} ms")
        app.openlane.vpn.data.ProxyStore.remember(cfg)
        app.openlane.vpn.data.ProxyStore.record(cfg, true, check.ms, check.ip, check.country)
        VpnController.update { it.copy(detail = "Starting…") }
        val run = ProxyRun(cfg)
        proxyRun = run
        val err = withContext(Dispatchers.IO) { run.start() }
        if (userStopped) { run.stop(); return }
        if (err != null) {
            fail(err)
            return
        }
        val now = System.currentTimeMillis()
        VpnController.update {
            it.copy(
                phase = Phase.CONNECTED, detail = "All apps go through your proxy", connectedSince = now, error = null,
                exit = check.ip?.let { ip ->
                    ExitInfo(ip, check.country ?: "", check.country?.let { c -> app.openlane.vpn.data.Countries.name(c) } ?: "", "", "", null)
                },
                localIp = TUN4, latencyMs = check.ms,
            )
        }
        VpnController.pushLatency(check.ms)
        VpnController.log("Proxy mode on: every app goes through ${cfg.label}")
        notifyStatus(force = true)
        // Traffic counters, a watch on the engine, and a live latency check on the proxy every 10 s.
        var lastTx = -1L
        var lastRx = -1L
        var tick = 0
        var misses = 0
        var warned = false
        while (!userStopped && proxyRun === run) {
            delay(1000)
            if (++tick % 10 == 0) {
                val ms = withContext(Dispatchers.IO) { proxyPing(cfg) }
                if (userStopped || proxyRun !== run) return
                VpnController.pushLatency(ms ?: -1)
                VpnController.update { it.copy(latencyMs = ms ?: -1) }
                if (ms != null) { misses = 0; warned = false } else misses++
                if (misses >= 3) {
                    val next = app.openlane.vpn.data.ProxyStore.next(cfg)?.takeIf { Settings.proxyFailover.value }
                    if (next != null) {
                        VpnController.log("Proxy ${cfg.host}:${cfg.port} stopped answering, switching to ${next.cfg.label}")
                        app.openlane.vpn.data.ProxyStore.record(cfg, false, 0, null, null)
                        Settings.setProxy(next.cfg)
                        startProxy()
                        VpnController.update { it.copy(switchedFrom = cfg.label) }
                        return
                    }
                    if (!warned) {
                        warned = true
                        VpnController.log("Proxy ${cfg.host}:${cfg.port} isn't answering")
                        if (Settings.dropAlert.value) alert("Your proxy isn't answering", "Apps may not load. Tap to open Openlane.")
                    }
                }
            }
            if (!run.running()) {
                if (!userStopped && proxyRun === run) fail("The proxy tunnel stopped. Tap to start it again.")
                return
            }
            val st = runCatching { TProxy.TProxyGetStats() }.getOrNull() ?: continue
            if (st.size < 4) continue
            // tx = written to the phone's apps (download), rx = read from them (upload)
            val tx = st[1]; val rx = st[3]
            if (lastTx >= 0) {
                val dIn = (tx - lastTx).coerceAtLeast(0); val dOut = (rx - lastRx).coerceAtLeast(0)
                VpnController.update { it.copy(bytesIn = tx, bytesOut = rx, rateIn = dIn, rateOut = dOut) }
                VpnController.pushRate(dIn, dOut)
                app.openlane.vpn.data.Usage.add(dIn + dOut)
                notifyStatus(force = false)
            }
            lastTx = tx; lastRx = rx
        }
    }

    /** Time to open a TCP connection to the proxy, on the real network (null when it doesn't answer). */
    private fun proxyPing(cfg: ProxyConfig): Long? = try {
        java.net.Socket().use { sock ->
            runCatching { Net.underlying(this)?.bindSocket(sock) }
            val t0 = System.nanoTime()
            sock.connect(java.net.InetSocketAddress(cfg.host, cfg.port), 4000)
            ((System.nanoTime() - t0) / 1_000_000).coerceAtLeast(1)
        }
    } catch (e: Exception) {
        null
    }

    private inner class ProxyRun(val cfg: ProxyConfig) {
        private var pfd: ParcelFileDescriptor? = null
        private var bridge: HttpSocksBridge? = null
        @Volatile private var started = false

        fun running(): Boolean = started && runCatching { TProxy.TProxyIsRunning() }.getOrDefault(false)

        /** Builds the tunnel and starts the engine. Returns an error message, or null when it's up. */
        fun start(): String? {
            val ip = Net.resolve(this@OpenlaneVpnService, cfg.host) ?: return "Couldn't find the proxy ${cfg.host}. Check the address."
            val (socksHost, socksPort, user, pass) = when (cfg.type) {
                ProxyType.HTTP -> {
                    val b = try { HttpSocksBridge(ip, cfg.port, cfg.user, cfg.pass).start() } catch (e: Exception) {
                        return "Couldn't start the HTTP proxy helper: ${e.message}"
                    }
                    bridge = b
                    Quad("127.0.0.1", b.port, "", "")
                }
                ProxyType.SOCKS5 -> Quad(ip, cfg.port, cfg.user, cfg.pass)
                ProxyType.OFF -> return "The proxy is off."
            }
            val b = Builder()
            b.setSession("Openlane · Proxy")
            b.setConfigureIntent(
                PendingIntent.getActivity(this@OpenlaneVpnService, 0, Intent(this@OpenlaneVpnService, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            try {
                b.setMtu(TUN_MTU)
                b.addAddress(TUN4, 32)
                b.addRoute("0.0.0.0", 0)
                runCatching { b.addAddress(TUN6, 128); b.addRoute("::", 0) }
                b.addDnsServer(MAPPED_DNS)
                if (Settings.allowLan.value && Build.VERSION.SDK_INT >= 33) {
                    for ((net, len) in LAN_RANGES) runCatching { b.excludeRoute(IpPrefix(InetAddress.getByName(net), len)) }
                }
                val apps = Settings.splitApps.value.filter { it != packageName }
                if (Settings.splitMode.value == SplitMode.INCLUDE && apps.isNotEmpty()) {
                    // Only the chosen apps use the proxy (Openlane itself never does: it talks to the proxy).
                    apps.forEach { pkg -> runCatching { b.addAllowedApplication(pkg) } }
                } else {
                    // Openlane reaches the proxy directly, outside the tunnel.
                    b.addDisallowedApplication(packageName)
                    if (Settings.splitMode.value == SplitMode.EXCLUDE) {
                        apps.forEach { pkg -> runCatching { b.addDisallowedApplication(pkg) } }
                    }
                }
                if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
                pfd = b.establish() ?: return "Android refused to create the VPN interface (permission missing?)"
            } catch (e: Exception) {
                return "Couldn't build the tunnel: ${e.message}"
            }
            runCatching { File(noBackupFilesDir, "tproxy.log").delete() }
            val conf = File(noBackupFilesDir, "tproxy.yml")
            conf.writeText(buildString {
                append("tunnel:\n")
                append("  mtu: ").append(TUN_MTU).append("\n")
                append("  ipv4: ").append(TUN4).append("\n")
                append("  ipv6: '").append(TUN6).append("'\n")
                append("socks5:\n")
                append("  port: ").append(socksPort).append("\n")
                append("  address: '").append(socksHost).append("'\n")
                append("  udp: 'udp'\n")
                if (user.isNotEmpty()) {
                    append("  username: ").append(yaml(user)).append("\n")
                    append("  password: ").append(yaml(pass)).append("\n")
                }
                append("mapdns:\n")
                append("  address: ").append(MAPPED_DNS).append("\n")
                append("  port: 53\n")
                append("  network: 100.64.0.0\n")
                append("  netmask: 255.192.0.0\n")
                append("  cache-size: 10000\n")
                append("misc:\n")
                append("  connect-timeout: 10000\n")
                append("  log-file: '").append(File(noBackupFilesDir, "tproxy.log").path).append("'\n")
                append("  log-level: warn\n")
            })
            runCatching { TProxy.TProxyStopService() }
            val ok = runCatching { TProxy.TProxyStartService(conf.path, pfd!!.fd) }.getOrDefault(false)
            if (!ok) {
                conf.delete()
                return "The proxy engine didn't start."
            }
            started = true
            // The engine reads its settings (with the proxy login) at start-up; don't leave them on disk.
            scope.launch { delay(4000); runCatching { conf.delete() } }
            VpnController.log("Proxy tunnel up (${cfg.type.label}${if (cfg.hasAuth) ", with login" else ""}), DNS mapped at $MAPPED_DNS")
            return null
        }

        fun stop() {
            if (started) {
                runCatching { TProxy.TProxyGetStats() }.getOrNull()?.takeIf { it.size >= 4 }?.let { st ->
                    VpnController.log("Proxy mode off: ${st[2]} packets out (${st[3] / 1024} KB), ${st[0]} packets in (${st[1] / 1024} KB)")
                }
                runCatching { TProxy.TProxyStopService() }
                // Engine warnings go to logcat only (they can name the sites apps visited), then the file is removed.
                runCatching {
                    val f = File(noBackupFilesDir, "tproxy.log")
                    if (f.exists()) {
                        f.readLines().takeLast(40).forEach { android.util.Log.w("OpenlaneEngine", it) }
                        f.delete()
                    }
                }
            }
            started = false
            bridge?.close(); bridge = null
            pfd?.let { runCatching { it.close() } }; pfd = null
            runCatching { File(noBackupFilesDir, "tproxy.yml").delete() }
        }

        private fun yaml(v: String) = "'" + v.replace("'", "''") + "'"
    }

    private data class Quad(val host: String, val port: Int, val user: String, val pass: String)

    // ------------------------------------------------------------------ connect loop

    private suspend fun connectLoop(target: Target) {
        var rounds = 0
        val proton = target.isProton
        // WireGuard profiles the person imported go first: they connect faster than OpenVPN.
        val wgFirst = app.openlane.vpn.data.WgProfiles.forTarget(target)
        val wgOnly = target is Target.Single && target.serverId.startsWith("wg:")
        val hasLogin = ProtonAccount.login() != null
        if (proton && !hasLogin && wgFirst.isEmpty()) {
            fail(PROTON_NO_LOGIN)
            return
        }
        // OpenVPN servers too (as backups after WireGuard), unless only WireGuard can work here.
        val ovpn = !wgOnly && (!proton || hasLogin)
        while (!userStopped && rounds < 4) {
            rounds++
            if (!ovpn) {
                Unit
            } else if (proton) {
                if (heldTun == null) {
                    VpnController.update { it.copy(detail = "Loading Proton servers…") }
                    runCatching { ProtonServers.refreshIfStale() }
                }
                if (!ProtonServers.ready && wgFirst.isEmpty()) {
                    fail("Proton's server list isn't loaded yet. Check your internet and try again.")
                    return
                }
            } else if (heldTun == null && (target !is Target.Single || !target.serverId.startsWith("custom:"))) {
                VpnController.update { it.copy(detail = "Updating the free server list…") }
                runCatching { ServerRepository.refreshIfStale() }
            }
            val proxy = Settings.vpnProxy()
            // Pings go direct even with a proxy on: they still sort out servers that are switched off.
            // If the network blocks them all, the order simply stays as ranked.
            val canProbe = heldTun == null && target !is Target.Single
            if (ovpn && proton && canProbe) {
                VpnController.update { it.copy(detail = "Testing Proton servers…") }
                runCatching { ProtonServers.measure(ProtonServers.poolFor(target)) }
            }
            // Test a wider set from the phone, then keep the 8 that answer fastest.
            var list = if (!ovpn) emptyList()
                else ServerRepository.candidates(target, Settings.protoPref.value, max = if (proton) 6 else if (canProbe) 16 else 8, tcpOnly = proxy != null)
            if (!proton && canProbe && list.size > 1) {
                // Measure the real round-trip from this phone, then re-rank: reachable servers first.
                VpnController.update { it.copy(detail = "Testing ${list.size} servers…") }
                runCatching { ServerRepository.measurePing(list) }
                val live = ServerRepository.livePing.value
                list = list.sortedWith(compareBy<Server>({ live[it.id] == null }, { -ServerRepository.rank(it) })).take(8)
            }
            if (wgFirst.isNotEmpty()) {
                var wg = wgFirst.filterNot { ServerRepository.isBad(it.id) }.ifEmpty { wgFirst }
                if (wg.size > 1 && target !is Target.Single) {
                    VpnController.update { it.copy(detail = "Testing your WireGuard servers…") }
                    wg = runCatching { app.openlane.vpn.data.WgProfiles.sortByPing(wg) }.getOrDefault(wg)
                }
                if (proxy != null) VpnController.log("WireGuard doesn't go through a proxy; it connects directly")
                list = (wg.take(4) + list).take(8)
            }
            if (list.isEmpty()) {
                fail(
                    if (proxy != null) "No TCP servers for this location right now. A proxy can only carry TCP servers: pick another country or turn the proxy off."
                    else ServerRepository.error.value ?: "No servers available for this location right now."
                )
                return
            }
            var droppedAfterConnect = false
            for ((i, server) in list.withIndex()) {
                if (userStopped) return
                VpnController.update {
                    it.copy(phase = Phase.CONNECTING, server = server, attempt = i + 1, attempts = list.size,
                        detail = "Connecting to ${server.flag} ${server.countryName}…", exit = null, error = null,
                        blocking = heldTun != null)
                }
                notifyStatus(force = true)
                VpnController.log("Trying ${server.name} (${server.ip}:${server.port}/${if (server.wg) "WireGuard" else server.proto.name}) ${server.countryName}" +
                    (proxy?.takeIf { !server.wg }?.let { " via ${it.type.label} proxy ${it.host}:${it.port}" } ?: ""))
                val result = runSession(server)
                if (userStopped) return
                when (result) {
                    SessionResult.STOPPED -> return
                    SessionResult.AUTH -> {
                        if (server.proton) {
                            // A wrong login fails on every server: stop here instead of trying them all.
                            if (server.protonPaid && ProtonAccount.plan.value != app.openlane.vpn.data.ProtonPlan.PAID) {
                                if (ProtonAccount.loginWorks) {
                                    // This login works on free servers, so the refusal is the plan.
                                    ProtonAccount.setPlan(app.openlane.vpn.data.ProtonPlan.FREE)
                                    VpnController.log("Proton: ${server.countryName} needs a paid plan; this login is on Proton Free")
                                    fail(PROTON_NEEDS_PAID)
                                } else fail(PROTON_AUTH_FAILED_PAID)
                                return
                            }
                            fail(PROTON_AUTH_FAILED)
                            return
                        }
                        ServerRepository.markBad(server.id)
                        if (!Settings.autoFailover.value || server.custom) {
                            fail("${server.shortName} rejected the login.")
                            return
                        }
                    }
                    SessionResult.FAILED -> {
                        ServerRepository.markBad(server.id)
                        if (server.proton) ProtonServers.markBad(server.name)
                        if (!Settings.autoFailover.value || server.custom) {
                            fail("${server.shortName} didn't respond. Try another server.")
                            return
                        }
                    }
                    SessionResult.DROPPED -> {
                        ServerRepository.markBad(server.id, 10 * 60 * 1000L)
                        if (server.proton) ProtonServers.markBad(server.name)
                        if (Settings.dropAlert.value) {
                            alert("VPN connection dropped",
                                if (Settings.autoFailover.value && !server.custom) "Switching to another server…" else "Tap to reconnect.")
                        }
                        if (!Settings.autoFailover.value || server.custom) {
                            fail("The connection to ${server.shortName} dropped.")
                            return
                        }
                        droppedAfterConnect = true
                        break
                    }
                }
            }
            if (!droppedAfterConnect) {
                val fb = fallbackServer
                fallbackServer = null
                if (fb != null && !userStopped) {
                    VpnController.log("No other server answered, going back to ${fb.shortName}")
                    connectLoop(Target.Single(fb.id))
                    return
                }
                fail("None of the ${list.size} servers answered. Try another country or refresh the list.")
                return
            }
        }
        if (!userStopped) fail("The connection kept dropping. Try another country.")
    }

    private suspend fun runSession(server: Server): SessionResult = withContext(Dispatchers.IO) {
        val s: Running = if (server.wg) WgSession(server) else Session(server)
        session = s
        try {
            s.run()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            VpnController.log("Session error: ${e.message}")
            SessionResult.FAILED
        } finally {
            s.stop()
            if (session === s) session = null
        }
    }

    enum class SessionResult { FAILED, DROPPED, STOPPED, AUTH }

    private sealed interface Ev {
        data class State(val name: String, val detail: String, val localIp: String) : Ev
        data class Hold(val wait: Int) : Ev
        data class AuthFailed(val msg: String) : Ev
        data class Exited(val code: Int) : Ev
        data object Unhealthy : Ev
        data object MgmtClosed : Ev
    }

    // ------------------------------------------------------------------ one OpenVPN run

    /** One connection attempt: an OpenVPN run ([Session]) or a WireGuard one ([WgSession]). */
    private interface Running {
        suspend fun run(): SessionResult
        fun stop()
    }

    private inner class Session(val server: Server) : ManagementClient.Listener, Running {
        /** The proxy this run goes through, fixed when the session starts. */
        private val proxy: ProxyConfig? = Settings.vpnProxy()
        private val events = Channel<Ev>(Channel.UNLIMITED)

        /** OpenVPN directives for the proxy. Its login goes in a private file the engine reads, never in the log. */
        private fun proxyDirectives(p: ProxyConfig): String? {
            val host = if (Net.isIp(p.host)) p.host else Net.resolve(this@OpenlaneVpnService, p.host)
            if (host == null) {
                VpnController.log("Could not resolve the proxy ${p.host}")
                return null
            }
            val auth = File(noBackupFilesDir, "proxy-auth.txt")
            if (p.hasAuth) auth.writeText(p.user + "\n" + p.pass + "\n") else auth.delete()
            return when (p.type) {
                ProxyType.HTTP -> "http-proxy $host ${p.port}" + (if (p.hasAuth) " ${auth.path} basic" else "") + "\n" +
                    "http-proxy-option AGENT Mozilla/5.0\n"
                ProxyType.SOCKS5 -> "socks-proxy $host ${p.port}" + (if (p.hasAuth) " ${auth.path}" else "") + "\n"
                ProxyType.OFF -> ""
            }
        }
        private var process: Process? = null
        private var mgmt: ManagementClient? = null
        @Volatile private var stopping = false
        @Volatile private var holds = 0
        private var connectedOnce = false

        // Tun settings collected from NEED-OK requests
        private var ip4: String? = null
        private var prefix4 = 32
        private var mtu = 1500
        private var ip6: String? = null
        private var prefix6 = 64
        private val pushedDns = mutableListOf<String>()
        private val domains = mutableListOf<String>()

        // Traffic counters
        private var lastIn = -1L
        private var lastOut = -1L
        private var lastAt = 0L
        @Volatile var totalIn = 0L
        @Volatile var totalOut = 0L

        override suspend fun run(): SessionResult {
            val exe = File(applicationInfo.nativeLibraryDir, "libovpnexec.so")
            if (!exe.exists()) {
                VpnController.log("OpenVPN engine missing at ${exe.path}")
                return SessionResult.FAILED
            }
            val socketPath = File(cacheDir, "mgmt").path
            var srv = server
            val host = ServerRepository.remoteHost(server.config)
            if (host != null && !Net.isIp(host)) {
                val ip = Net.resolve(this@OpenlaneVpnService, host)
                if (ip == null) {
                    VpnController.log("Could not resolve $host")
                    return SessionResult.FAILED
                }
                srv = server.copy(config = server.config.replace(Regex("""(?m)^(\s*remote\s+)\Q$host\E(\s)"""), "$1$ip$2"))
            }
            val cfg = File(noBackupFilesDir, "session.ovpn")
            val proxyLines = proxy?.let { proxyDirectives(it) ?: return SessionResult.FAILED } ?: ""
            cfg.writeText(OvpnConfig.build(srv, socketPath, BuildConfig.VERSION_NAME) + "ping 10\nping-restart 60\n" + proxyLines)

            val m = ManagementClient(socketPath, this)
            mgmt = m
            m.open()
            m.start()

            val pb = ProcessBuilder(exe.path, "--config", cfg.path).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = applicationInfo.nativeLibraryDir
            pb.environment()["TMPDIR"] = cacheDir.path
            val p = pb.start()
            process = p
            thread(name = "openlane-ovpn-out", isDaemon = true) {
                try {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        VpnController.log(LOG_PREFIX.replace(line, ""))
                    }
                } catch (_: Exception) {
                }
                val code = runCatching { p.waitFor() }.getOrDefault(-1)
                events.trySend(Ev.Exited(code))
            }

            // Phase 1: wait for the tunnel to come up.
            // Give up on a silent server sooner, so the next (faster) one gets its turn: Proton answers in a
            // second or two when it is reachable.
            val timeout = when {
                server.custom -> 45_000L
                proxy != null -> 35_000L
                server.proton && server.proto == Proto.UDP -> 10_000L
                server.proton -> 14_000L
                server.proto == Proto.TCP -> 20_000L
                else -> 14_000L
            }
            val deadline = System.currentTimeMillis() + timeout
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) {
                    VpnController.log("No answer in ${timeout / 1000}s, giving up on this server")
                    return SessionResult.FAILED
                }
                val ev = withTimeoutOrNull(left) { events.receive() } ?: continue
                when (ev) {
                    is Ev.State -> {
                        if (ev.name == "CONNECTED") {
                            onConnected(ev.localIp)
                            break
                        }
                        stateDetail(ev.name)?.let { d -> VpnController.update { it.copy(detail = d) } }
                    }
                    is Ev.Hold -> {
                        VpnController.log("Server didn't accept the connection, moving on")
                        return SessionResult.FAILED
                    }
                    is Ev.AuthFailed -> {
                        VpnController.log("Login rejected: ${ev.msg}")
                        return SessionResult.AUTH
                    }
                    is Ev.Exited -> {
                        VpnController.log("OpenVPN exited (${ev.code}) before connecting")
                        return if (stopping) SessionResult.STOPPED else SessionResult.FAILED
                    }
                    Ev.MgmtClosed -> return if (stopping) SessionResult.STOPPED else SessionResult.FAILED
                    Ev.Unhealthy -> Unit
                }
            }

            // Phase 2: connected. Watch it until it ends.
            val watchers = CoroutineScope(Dispatchers.IO + SupervisorJob())
            if (Settings.verifyExit.value) watchers.launch { verifyExit() }
            if (Settings.healthCheck.value) watchers.launch { healthLoop() }
            try {
                var reconnectDeadline = 0L
                while (true) {
                    val wait = if (reconnectDeadline > 0) (reconnectDeadline - System.currentTimeMillis()).coerceAtLeast(1) else Long.MAX_VALUE
                    val ev = withTimeoutOrNull(wait) { events.receive() }
                    if (ev == null) {
                        VpnController.log("Server stopped answering, switching")
                        return SessionResult.DROPPED
                    }
                    when (ev) {
                        is Ev.State -> when (ev.name) {
                            "CONNECTED" -> {
                                reconnectDeadline = 0
                                onConnected(ev.localIp)
                            }
                            "RECONNECTING" -> {
                                VpnController.log("Reconnecting (${ev.detail})")
                                VpnController.update { it.copy(phase = Phase.RECONNECTING, detail = "Reconnecting…") }
                                notifyStatus(force = true)
                                if (reconnectDeadline == 0L) reconnectDeadline = System.currentTimeMillis() + 30_000L
                            }
                            "EXITING" -> Unit
                            else -> Unit
                        }
                        is Ev.Hold -> {
                            // OpenVPN restarted after a ping timeout: let it try again for a moment.
                            scope.launch { delay(ev.wait.coerceIn(0, 3) * 1000L); mgmt?.releaseHold() }
                            if (reconnectDeadline == 0L) reconnectDeadline = System.currentTimeMillis() + 30_000L
                        }
                        is Ev.AuthFailed -> return SessionResult.DROPPED
                        is Ev.Exited -> return if (stopping) SessionResult.STOPPED else SessionResult.DROPPED
                        Ev.MgmtClosed -> return if (stopping) SessionResult.STOPPED else SessionResult.DROPPED
                        Ev.Unhealthy -> {
                            VpnController.log("Connected but pages don't load, switching server")
                            return SessionResult.DROPPED
                        }
                    }
                }
            } finally {
                watchers.cancel()
            }
        }

        private fun stateDetail(state: String): String? = when (state) {
            "RESOLVE" -> "Finding the server…"
            "TCP_CONNECT" -> "Reaching the server…"
            "WAIT" -> "Waiting for the server…"
            "AUTH" -> "Securing the tunnel…"
            "GET_CONFIG" -> "Getting settings…"
            "ASSIGN_IP" -> "Applying protection…"
            "ADD_ROUTES" -> "Routing your traffic…"
            else -> null
        }

        private fun onConnected(localIp: String) {
            connectedOnce = true
            val now = System.currentTimeMillis()
            VpnController.update {
                it.copy(phase = Phase.CONNECTED, detail = "Protected", localIp = localIp,
                    connectedSince = if (it.phase == Phase.RECONNECTING && it.connectedSince > 0) it.connectedSince else now,
                    error = null, blocking = false)
            }
            VpnController.log("Connected to ${server.name} (${server.countryName}), tunnel IP $localIp")
            if (server.proton) {
                val before = ProtonAccount.plan.value
                ProtonAccount.connected(server.protonPaid)
                if (before != ProtonAccount.plan.value) VpnController.log("Proton: paid plan detected, all countries unlocked")
            }
            notifyStatus(force = true)
        }

        private suspend fun verifyExit() {
            delay(1200)
            VpnController.update { it.copy(checkingExit = true) }
            val info = Probes.exitInfo(server.countryCode.takeIf { !server.custom })
            // The lookup can outlive the session (user disconnected or switched): then it measured
            // the wrong network, so drop it.
            if (stopping || session !== this) {
                VpnController.update { it.copy(checkingExit = false) }
                return
            }
            VpnController.update { it.copy(exit = info ?: it.exit, checkingExit = false) }
            if (info != null) {
                VpnController.log("Exit verified: ${info.ip} ${info.city}, ${info.country} (${info.isp})")
                if (info.matches == false) VpnController.log("Note: exit country ${info.countryCode} differs from ${server.countryCode}")
            } else {
                VpnController.log("Could not verify the exit location")
            }
        }

        /** Spots "connected but nothing loads": traffic goes out and nothing comes back. */
        private suspend fun healthLoop() {
            delay(4000)
            if (!Probes.internetWorks()) {
                delay(3000)
                if (!Probes.internetWorks()) { events.trySend(Ev.Unhealthy); return }
            }
            var prevIn = totalIn
            var prevOut = totalOut
            var strikes = 0
            while (true) {
                delay(30_000)
                val dIn = totalIn - prevIn
                val dOut = totalOut - prevOut
                prevIn = totalIn
                prevOut = totalOut
                if (dOut > 4_000 && dIn < 500) {
                    if (!Probes.internetWorks()) strikes++ else strikes = 0
                    if (strikes >= 2) { events.trySend(Ev.Unhealthy); return }
                } else {
                    strikes = 0
                }
            }
        }

        override fun stop() {
            if (stopping) return
            stopping = true
            val m = mgmt
            val p = process
            if (m != null) m.send("signal SIGTERM\n")
            if (p != null) {
                thread(isDaemon = true) {
                    try {
                        Thread.sleep(1200)
                    } catch (_: InterruptedException) {
                    }
                    runCatching { p.destroy() }
                }
            }
            m?.close()
        }

        // ---- ManagementClient.Listener (called on the management thread) ----

        override fun onHold(waitSeconds: Int) {
            holds++
            if (holds == 1) mgmt?.releaseHold() else events.trySend(Ev.Hold(waitSeconds))
        }

        override fun onState(state: String, detail: String, localIp: String, remoteIp: String) {
            events.trySend(Ev.State(state, detail, localIp))
        }

        override fun onByteCount(inBytes: Long, outBytes: Long) {
            val now = System.currentTimeMillis()
            totalIn = inBytes
            totalOut = outBytes
            if (lastIn >= 0 && now > lastAt) {
                val secs = (now - lastAt) / 1000.0
                val rIn = ((inBytes - lastIn).coerceAtLeast(0) / secs).toLong()
                val rOut = ((outBytes - lastOut).coerceAtLeast(0) / secs).toLong()
                VpnController.update { it.copy(bytesIn = inBytes, bytesOut = outBytes, rateIn = rIn, rateOut = rOut) }
                VpnController.pushRate(rIn, rOut)
                app.openlane.vpn.data.Usage.add((inBytes - lastIn).coerceAtLeast(0) + (outBytes - lastOut).coerceAtLeast(0))
            }
            lastIn = inBytes
            lastOut = outBytes
            lastAt = now
            notifyStatus(force = false)
        }

        override fun onPassword(type: String): Pair<String, String>? = when {
            type.contains("Proxy", ignoreCase = true) -> proxy?.takeIf { it.hasAuth }?.let { it.user to it.pass }
            server.proton -> ProtonAccount.login()
            server.username != null -> server.username to (server.password ?: "")
            !server.custom -> "vpn" to "vpn"
            else -> null
        }

        override fun onAuthFailed(message: String) {
            events.trySend(Ev.AuthFailed(message))
        }

        override fun onFatal(message: String) {
            VpnController.log("OpenVPN fatal: $message")
        }

        override fun onClosed() {
            events.trySend(Ev.MgmtClosed)
        }

        override fun onNeedOk(type: String, message: String, fd: FileDescriptor?): ManagementClient.NeedOkReply {
            val msg = message.trim()
            when (type) {
                "PROTECTFD" -> {
                    if (fd != null) {
                        try {
                            val dup = ParcelFileDescriptor.dup(fd)
                            if (!protect(dup.fd)) VpnController.log("Could not protect the VPN socket")
                            dup.close()
                        } catch (e: Exception) {
                            VpnController.log("Protect failed: ${e.message}")
                        } finally {
                            runCatching { Os.close(fd) }
                        }
                    }
                }
                "IFCONFIG" -> {
                    // 10.211.1.10 255.255.255.0 1500 subnet
                    val p = msg.split(' ')
                    ip4 = p.getOrNull(0)
                    mtu = p.getOrNull(2)?.toIntOrNull() ?: 1500
                    prefix4 = when (p.getOrNull(3)) {
                        "net30" -> 30
                        "p2p" -> 32
                        else -> p.getOrNull(1)?.let { Net.maskToPrefix(it) }?.takeIf { it in 1..32 } ?: 32
                    }
                }
                "IFCONFIG6" -> {
                    // 2001:db8::2/64 1500
                    val p = msg.split(' ')
                    val a = p.getOrNull(0)?.split('/')
                    ip6 = a?.getOrNull(0)
                    prefix6 = a?.getOrNull(1)?.toIntOrNull() ?: 64
                    p.getOrNull(1)?.toIntOrNull()?.let { mtu = it }
                }
                "ROUTE", "ROUTE6" -> Unit // We always route everything through the tunnel.
                "DNSSERVER", "DNS6SERVER" -> if (msg.isNotEmpty()) pushedDns += msg
                "DNSDOMAIN" -> if (msg.isNotEmpty()) domains += msg
                "PERSIST_TUN_ACTION" -> {
                    val same = lastTunConfig != null && tunConfigString() == lastTunConfig
                    return ManagementClient.NeedOkReply(if (same) "NOACTION" else "OPEN_BEFORE_CLOSE")
                }
                "OPENTUN" -> {
                    val pfd = openTun() ?: return ManagementClient.NeedOkReply("cancel")
                    val keep = Settings.killSwitch.value
                    val old = heldTun
                    heldTun = if (keep) pfd else null
                    if (old != null && old !== pfd) runCatching { old.close() }
                    VpnController.update { it.copy(blocking = false) }
                    return ManagementClient.NeedOkReply("ok", pfd, keepFd = keep)
                }
                "HTTPPROXY" -> Unit
                else -> VpnController.log("Unhandled request $type: $msg")
            }
            return ManagementClient.NeedOkReply("ok")
        }

        private fun tunConfigString(): String =
            "$ip4/$prefix4 $ip6/$prefix6 mtu=$mtu dns=${effectiveDns()} dom=$domains split=${Settings.splitMode.value}:${Settings.splitApps.value.sorted()} lan=${Settings.allowLan.value}"

        private fun effectiveDns(): List<String> {
            val chosen = Settings.dnsServers()
            val base = chosen.ifEmpty { pushedDns.toList() }.ifEmpty { listOf("1.1.1.1", "1.0.0.1") }
            // Without an IPv6 address, only use IPv4 DNS so IPv6 stays fully blocked (no leaks).
            return if (ip6 == null) base.filter { !it.contains(':') }.ifEmpty { listOf("1.1.1.1") } else base
        }

        private fun openTun(): ParcelFileDescriptor? {
            val addr = ip4 ?: run {
                VpnController.log("Server didn't assign an address")
                return null
            }
            val b = Builder()
            b.setSession("Openlane · ${server.countryName.ifBlank { server.name }}")
            b.setConfigureIntent(
                PendingIntent.getActivity(this@OpenlaneVpnService, 0, Intent(this@OpenlaneVpnService, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            try {
                b.addAddress(addr, prefix4)
                b.setMtu(mtu.coerceIn(1280, 1500))
                b.addRoute("0.0.0.0", 0)
                ip6?.let { v6 ->
                    runCatching { b.addAddress(v6, prefix6); b.addRoute("::", 0) }
                        .onFailure { VpnController.log("IPv6 setup skipped: ${it.message}") }
                }
                if (Settings.allowLan.value && Build.VERSION.SDK_INT >= 33) {
                    for ((net, len) in LAN_RANGES) runCatching { b.excludeRoute(IpPrefix(InetAddress.getByName(net), len)) }
                }
                val dns = effectiveDns()
                dns.forEach { d -> runCatching { b.addDnsServer(d) } }
                domains.forEach { d -> runCatching { b.addSearchDomain(d) } }
                val apps = Settings.splitApps.value
                var applied = 0
                when (Settings.splitMode.value) {
                    SplitMode.EXCLUDE -> apps.filter { it != packageName }.forEach { pkg -> if (runCatching { b.addDisallowedApplication(pkg) }.isSuccess) applied++ }
                    SplitMode.INCLUDE -> if (apps.isNotEmpty()) (apps + packageName).forEach { pkg -> if (runCatching { b.addAllowedApplication(pkg) }.isSuccess && pkg != packageName) applied++ }
                    SplitMode.OFF -> Unit
                }
                if (Settings.splitMode.value != SplitMode.OFF && apps.isNotEmpty()) {
                    VpnController.log("Split tunnelling: ${Settings.splitMode.value.name.lowercase()} $applied of ${apps.size} chosen app(s)")
                }
                if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
                val pfd = b.establish()
                if (pfd == null) {
                    VpnController.log("Android refused to create the VPN interface (permission missing?)")
                    return null
                }
                lastTunConfig = tunConfigString()
                VpnController.update { it.copy(dns = dns) }
                VpnController.log("Tunnel up: $addr/$prefix4 mtu $mtu, DNS ${dns.joinToString()}")
                return pfd
            } catch (e: Exception) {
                VpnController.log("Could not build the tunnel: ${e.message}")
                return null
            }
        }
    }

    // ------------------------------------------------------------------ one WireGuard run

    /**
     * A WireGuard connection, run by the official WireGuard library (its own VPN service inside this app).
     * This service stays in charge: it picks the server, shows the notification, counts traffic, checks
     * the exit location and switches server when the connection dies.
     */
    private inner class WgSession(val server: Server) : Running {
        @Volatile private var stopping = false
        @Volatile var totalIn = 0L
        @Volatile var totalOut = 0L
        private val events = Channel<String>(Channel.UNLIMITED)
        private val tunnel = object : com.wireguard.android.backend.Tunnel {
            override fun getName() = "openlane"
            override fun onStateChange(newState: com.wireguard.android.backend.Tunnel.State) {
                if (newState == com.wireguard.android.backend.Tunnel.State.DOWN && !stopping) events.trySend("down")
            }
        }

        private fun handshakeAt(stats: com.wireguard.android.backend.Statistics): Long =
            stats.peers().maxOfOrNull { stats.peer(it)?.latestHandshakeEpochMillis() ?: 0L } ?: 0L

        override suspend fun run(): SessionResult {
            val backend = WgEngine.backend(this@OpenlaneVpnService)
            val dns = Settings.dnsServers()
            val cfg = try {
                app.openlane.vpn.data.WgProfiles.runConfig(server.config, Settings.splitMode.value, Settings.splitApps.value, dns, packageName)
            } catch (e: Exception) {
                VpnController.log("This WireGuard profile can't be used: ${e.javaClass.simpleName}")
                return SessionResult.FAILED
            }
            // Our own tun (kill switch between attempts) has to go: WireGuard brings its own.
            closeTun()
            VpnController.update { it.copy(detail = "Starting WireGuard…") }
            try {
                backend.setState(tunnel, com.wireguard.android.backend.Tunnel.State.UP, cfg)
            } catch (e: Exception) {
                VpnController.log("WireGuard couldn't start: ${e.message ?: e.javaClass.simpleName}")
                return SessionResult.FAILED
            }
            try {
                return watch(backend, cfg)
            } finally {
                stopping = true
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    runCatching { backend.setState(tunnel, com.wireguard.android.backend.Tunnel.State.DOWN, null) }
                }
            }
        }

        private suspend fun watch(backend: com.wireguard.android.backend.GoBackend, cfg: com.wireguard.config.Config): SessionResult {
            // Phase 1: wait for the handshake. A little traffic makes WireGuard start it at once.
            VpnController.update { it.copy(detail = "Securing the tunnel…") }
            val nudge = scope.launch(Dispatchers.IO) { runCatching { Probes.internetWorks() } }
            val started = System.currentTimeMillis()
            while (true) {
                if (stopping || userStopped) { nudge.cancel(); return SessionResult.STOPPED }
                if (events.tryReceive().isSuccess) { nudge.cancel(); return SessionResult.FAILED }
                val hs = runCatching { handshakeAt(backend.getStatistics(tunnel)) }.getOrDefault(0L)
                if (hs > 0) break
                if (System.currentTimeMillis() - started > 12_000) {
                    nudge.cancel()
                    VpnController.log("No WireGuard handshake in 12s, giving up on this server")
                    return SessionResult.FAILED
                }
                delay(200)
            }
            val ms = System.currentTimeMillis() - started
            val addr = cfg.`interface`.addresses.firstOrNull { it.address is java.net.Inet4Address }?.address?.hostAddress
                ?: cfg.`interface`.addresses.firstOrNull()?.address?.hostAddress ?: ""
            val dnsUsed = cfg.`interface`.dnsServers.mapNotNull { it.hostAddress }
            VpnController.log("WireGuard handshake done in ${ms} ms")
            VpnController.update {
                it.copy(phase = Phase.CONNECTED, detail = "Protected", localIp = addr, dns = dnsUsed,
                    connectedSince = System.currentTimeMillis(), error = null, blocking = false)
            }
            VpnController.log("Connected to ${server.name} (${server.countryName}), tunnel IP $addr")
            notifyStatus(force = true)

            // Phase 2: connected. Count traffic every second and watch for the tunnel dying.
            val watchers = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val unhealthy = Channel<Unit>(Channel.CONFLATED)
            if (Settings.verifyExit.value) watchers.launch { verifyExit() }
            if (Settings.healthCheck.value) watchers.launch { if (!healthy()) unhealthy.trySend(Unit) }
            try {
                var lastIn = -1L
                var lastOut = -1L
                var lastAt = 0L
                var quietSince = 0L
                while (true) {
                    if (stopping || userStopped) return SessionResult.STOPPED
                    if (events.tryReceive().isSuccess) {
                        if (VpnService.prepare(this@OpenlaneVpnService) != null) {
                            scope.launch { stopVpn("Another VPN took over") }
                            return SessionResult.STOPPED
                        }
                        VpnController.log("WireGuard stopped unexpectedly")
                        return SessionResult.DROPPED
                    }
                    if (unhealthy.tryReceive().isSuccess) {
                        VpnController.log("Connected but pages don't load, switching server")
                        return SessionResult.DROPPED
                    }
                    val st = runCatching { backend.getStatistics(tunnel) }.getOrNull()
                    if (st != null) {
                        val now = System.currentTimeMillis()
                        val rx = st.totalRx()
                        val tx = st.totalTx()
                        totalIn = rx; totalOut = tx
                        if (lastIn >= 0 && now > lastAt) {
                            val secs = (now - lastAt) / 1000.0
                            val dIn = (rx - lastIn).coerceAtLeast(0)
                            val dOut = (tx - lastOut).coerceAtLeast(0)
                            val rIn = (dIn / secs).toLong()
                            val rOut = (dOut / secs).toLong()
                            VpnController.update { it.copy(bytesIn = rx, bytesOut = tx, rateIn = rIn, rateOut = rOut) }
                            VpnController.pushRate(rIn, rOut)
                            app.openlane.vpn.data.Usage.add(dIn + dOut)
                            // Sending but nothing back, and no fresh handshake for 3 minutes: the server is gone.
                            if (dOut > 0 && dIn == 0L) { if (quietSince == 0L) quietSince = now } else if (dIn > 0) quietSince = 0L
                            val hs = handshakeAt(st)
                            if (quietSince > 0 && now - quietSince > 45_000 && hs > 0 && now - hs > 180_000) {
                                VpnController.log("WireGuard server stopped answering, switching")
                                return SessionResult.DROPPED
                            }
                        }
                        lastIn = rx; lastOut = tx; lastAt = now
                        notifyStatus(force = false)
                    }
                    delay(1000)
                }
            } finally {
                watchers.cancel()
            }
        }

        private suspend fun verifyExit() {
            delay(800)
            VpnController.update { it.copy(checkingExit = true) }
            val info = Probes.exitInfo(server.countryCode.takeIf { it.isNotBlank() })
            if (stopping || session !== this) {
                VpnController.update { it.copy(checkingExit = false) }
                return
            }
            VpnController.update { it.copy(exit = info ?: it.exit, checkingExit = false) }
            if (info != null) VpnController.log("Exit verified: ${info.ip} ${info.city}, ${info.country} (${info.isp})")
            else VpnController.log("Could not verify the exit location")
        }

        /** True when pages load through the tunnel (checked twice before giving up). */
        private suspend fun healthy(): Boolean {
            delay(4000)
            if (Probes.internetWorks()) return true
            delay(3000)
            return Probes.internetWorks()
        }

        override fun stop() {
            if (stopping) return
            stopping = true
            thread(isDaemon = true) {
                runCatching { WgEngine.backend(this@OpenlaneVpnService).setState(tunnel, com.wireguard.android.backend.Tunnel.State.DOWN, null) }
            }
        }
    }

    // ------------------------------------------------------------------ notifications

    private fun goForeground() {
        val n = buildStatusNotification()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_STATUS, n, type)
    }

    private fun notifyStatus(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifyAt < 4000) return
        lastNotifyAt = now
        if (!VpnController.status.value.isActive) return
        runCatching { nm.notify(NOTIF_STATUS, buildStatusNotification()) }
    }

    private fun servicePi(action: String, code: Int, minutes: Int = 0): PendingIntent =
        PendingIntent.getService(this, code,
            Intent(this, OpenlaneVpnService::class.java).setAction(action).putExtra(VpnController.EXTRA_MINUTES, minutes),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun buildStatusNotification(): Notification {
        val st = VpnController.status.value
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val where = if (st.mode == Mode.PROXY) st.proxyLabel else st.server?.let { "${it.flag} ${it.countryName.ifBlank { it.name }}" } ?: "Finding a server"
        val (title, text) = when (st.phase) {
            Phase.CONNECTED -> (if (st.mode == Mode.PROXY) "Proxy on · ${st.proxyLabel}" else "Protected · $where") to "↓ ${fmtRate(st.rateIn)}  ↑ ${fmtRate(st.rateOut)}  ·  ${fmtBytes(st.bytesIn + st.bytesOut)} used"
            Phase.CONNECTING -> "Connecting · $where" to (if (st.attempts > 1) "Server ${st.attempt} of ${st.attempts} · ${st.detail}" else st.detail)
            Phase.RECONNECTING -> "Reconnecting · $where" to "Traffic is held until the tunnel is back."
            Phase.PAUSED -> "VPN paused" to "Resumes at ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(st.pausedUntil))}"
            else -> "Openlane VPN" to st.detail
        }
        val b = NotificationCompat.Builder(this, OpenlaneApp.CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (st.phase == Phase.CONNECTED && st.connectedSince > 0) {
            b.setUsesChronometer(true).setWhen(st.connectedSince).setShowWhen(true)
        }
        if (st.phase == Phase.PAUSED) {
            b.addAction(0, "Resume now", servicePi(VpnController.ACTION_RESUME, 13))
        } else {
            if (st.mode == Mode.VPN) b.addAction(0, "Next server", servicePi(VpnController.ACTION_NEXT, 11))
            b.addAction(0, "Pause 15 min", servicePi(VpnController.ACTION_PAUSE, 12, 15))
        }
        b.addAction(0, "Disconnect", servicePi(VpnController.ACTION_DISCONNECT, 10))
        return b.build()
    }

    private fun alert(title: String, text: String) {
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, OpenlaneApp.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .build()
        runCatching { nm.notify(NOTIF_ALERT, n) }
    }

    companion object {
        private const val NOTIF_STATUS = 1
        private const val NOTIF_ALERT = 2
        private val LOG_PREFIX = Regex("""^\d+(\.\d+)?\s+[0-9a-fA-F]+\s+""")
        private val LAN_RANGES = listOf("10.0.0.0" to 8, "172.16.0.0" to 12, "192.168.0.0" to 16, "169.254.0.0" to 16)
        private const val TUN4 = "198.18.0.1"
        private const val TUN6 = "fc00::1"
        private const val MAPPED_DNS = "198.18.0.2"
        private const val TUN_MTU = 8500
        const val PROTON_NO_LOGIN = "Add your Proton VPN login first: Settings → Proton VPN account. Proton's free servers need your own free Proton account."
        const val PROTON_AUTH_FAILED = "Proton didn't accept your login. Use the OpenVPN / IKEv2 username and password from account.protonvpn.com (not your Proton email). " +
            "A free account can only be connected on one device at a time."

        const val PROTON_NEEDS_PAID = "This country needs a paid Proton plan (VPN Plus or Unlimited). Your login works on Proton's free countries: " +
            "Singapore, Japan, USA, Netherlands and more. If you upgrade, tap \"I have a paid plan\" in Proton VPN account."
        const val PROTON_AUTH_FAILED_PAID = "Proton didn't let this login in. This country needs a paid Proton plan (VPN Plus or Unlimited), " +
            "or the login is wrong: use the OpenVPN / IKEv2 username and password from account.protonvpn.com (not your Proton email)."

        fun fmtRate(bps: Long): String = fmtBytes(bps) + "/s"

        fun fmtBytes(b: Long): String = when {
            b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
            b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1L shl 20).toDouble())
            b >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", b / (1L shl 10).toDouble())
            else -> "$b B"
        }
    }
}
