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
    @Volatile private var session: Session? = null

    /** Our copy of the current tun. Holding it keeps traffic blocked while we reconnect. */
    @Volatile private var heldTun: ParcelFileDescriptor? = null
    @Volatile private var lastTunConfig: String? = null
    @Volatile private var userStopped = false
    private var currentTarget: Target = Target.Best
    private var lastNotifyAt = 0L

    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
                startConnect(currentTarget)
            }
            VpnController.ACTION_CONNECT -> startConnect(Target.decode(intent.getStringExtra(VpnController.EXTRA_TARGET)))
            else -> {
                // Started by Android's Always-on VPN, after boot, or restarted after being killed.
                VpnController.log("Started by the system (always-on or restart)")
                startConnect(autoTarget())
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        VpnController.log("VPN permission revoked or another VPN took over")
        stopVpn("Another VPN took over")
    }

    override fun onDestroy() {
        userStopped = true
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
        currentTarget = target
        pauseJob?.cancel()
        Settings.setLastTarget(target.encode())
        VpnController.update {
            it.copy(phase = Phase.CONNECTING, target = target, detail = "Finding the best server…", error = null,
                exit = null, pausedUntil = 0, attempt = 0, attempts = 0)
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

    private fun nextServer() {
        val st = VpnController.status.value
        val current = st.server
        if (current != null) ServerRepository.markBad(current.id, 5 * 60 * 1000L)
        val target = when (val t = currentTarget) {
            is Target.Single -> current?.takeIf { !it.custom }?.let { Target.Country(it.countryCode) } ?: t
            else -> t
        }
        VpnController.log("Switching to another server")
        startConnect(target)
    }

    private fun pause(minutes: Int) {
        userStopped = true
        loopJob?.cancel()
        session?.stop()
        closeTun()
        val until = System.currentTimeMillis() + minutes * 60_000L
        VpnController.update { it.copy(phase = Phase.PAUSED, pausedUntil = until, detail = "Paused", exit = null, rateIn = 0, rateOut = 0) }
        VpnController.log("Paused for $minutes min")
        notifyStatus(force = true)
        pauseJob?.cancel()
        pauseJob = scope.launch {
            delay(minutes * 60_000L)
            if (VpnController.status.value.phase == Phase.PAUSED) startConnect(currentTarget)
        }
    }

    private fun stopVpn(reason: String) {
        userStopped = true
        pauseJob?.cancel()
        loopJob?.cancel()
        session?.stop()
        session = null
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

    // ------------------------------------------------------------------ connect loop

    private suspend fun connectLoop(target: Target) {
        var rounds = 0
        while (!userStopped && rounds < 4) {
            rounds++
            if (heldTun == null && (target !is Target.Single || !target.serverId.startsWith("custom:"))) {
                VpnController.update { it.copy(detail = "Updating the free server list…") }
                runCatching { ServerRepository.refreshIfStale() }
            }
            val proxy = Settings.proxy.value.takeIf { it.enabled }
            // Pings go direct even with a proxy on: they still sort out servers that are switched off.
            // If the network blocks them all, the order simply stays as ranked.
            val canProbe = heldTun == null && target !is Target.Single
            // Test a wider set from the phone, then keep the 8 that answer fastest.
            var list = ServerRepository.candidates(target, Settings.protoPref.value, max = if (canProbe) 16 else 8, tcpOnly = proxy != null)
            if (list.isEmpty()) {
                fail(
                    if (proxy != null) "No TCP servers for this location right now. A proxy can only carry TCP servers: pick another country or turn the proxy off."
                    else ServerRepository.error.value ?: "No servers available for this location right now."
                )
                return
            }
            if (canProbe && list.size > 1) {
                // Measure the real round-trip from this phone, then re-rank: reachable servers first.
                VpnController.update { it.copy(detail = "Testing ${list.size} servers…") }
                runCatching { ServerRepository.measurePing(list) }
                val live = ServerRepository.livePing.value
                list = list.sortedWith(compareBy<Server>({ live[it.id] == null }, { -ServerRepository.rank(it) })).take(8)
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
                VpnController.log("Trying ${server.name} (${server.ip}:${server.port}/${server.proto}) ${server.countryName}" +
                    (proxy?.let { " via ${it.type.label} proxy ${it.host}:${it.port}" } ?: ""))
                val result = runSession(server)
                if (userStopped) return
                when (result) {
                    SessionResult.STOPPED -> return
                    SessionResult.FAILED -> {
                        ServerRepository.markBad(server.id)
                        if (!Settings.autoFailover.value || server.custom) {
                            fail("${server.shortName} didn't respond. Try another server.")
                            return
                        }
                    }
                    SessionResult.DROPPED -> {
                        ServerRepository.markBad(server.id, 10 * 60 * 1000L)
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
                fail("None of the ${list.size} servers answered. Try another country or refresh the list.")
                return
            }
        }
        if (!userStopped) fail("The connection kept dropping. Try another country.")
    }

    private suspend fun runSession(server: Server): SessionResult = withContext(Dispatchers.IO) {
        val s = Session(server)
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

    enum class SessionResult { FAILED, DROPPED, STOPPED }

    private sealed interface Ev {
        data class State(val name: String, val detail: String, val localIp: String) : Ev
        data class Hold(val wait: Int) : Ev
        data class AuthFailed(val msg: String) : Ev
        data class Exited(val code: Int) : Ev
        data object Unhealthy : Ev
        data object MgmtClosed : Ev
    }

    // ------------------------------------------------------------------ one OpenVPN run

    private inner class Session(val server: Server) : ManagementClient.Listener {
        /** The proxy this run goes through, fixed when the session starts. */
        private val proxy: ProxyConfig? = Settings.proxy.value.takeIf { it.enabled }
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

        suspend fun run(): SessionResult {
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
            val timeout = if (server.custom) 45_000L else if (proxy != null) 35_000L else if (server.proto == Proto.TCP) 22_000L else 18_000L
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
                        return SessionResult.FAILED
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

        fun stop() {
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
            }
            lastIn = inBytes
            lastOut = outBytes
            lastAt = now
            notifyStatus(force = false)
        }

        override fun onPassword(type: String): Pair<String, String>? = when {
            type.contains("Proxy", ignoreCase = true) -> proxy?.takeIf { it.hasAuth }?.let { it.user to it.pass }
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
                when (Settings.splitMode.value) {
                    SplitMode.EXCLUDE -> apps.filter { it != packageName }.forEach { pkg -> runCatching { b.addDisallowedApplication(pkg) } }
                    SplitMode.INCLUDE -> if (apps.isNotEmpty()) (apps + packageName).forEach { pkg -> runCatching { b.addAllowedApplication(pkg) } }
                    SplitMode.OFF -> Unit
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
        val where = st.server?.let { "${it.flag} ${it.countryName.ifBlank { it.name }}" } ?: "Finding a server"
        val (title, text) = when (st.phase) {
            Phase.CONNECTED -> "Protected · $where" to "↓ ${fmtRate(st.rateIn)}  ↑ ${fmtRate(st.rateOut)}  ·  ${fmtBytes(st.bytesIn + st.bytesOut)} used"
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
            b.addAction(0, "Next server", servicePi(VpnController.ACTION_NEXT, 11))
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

        fun fmtRate(bps: Long): String = fmtBytes(bps) + "/s"

        fun fmtBytes(b: Long): String = when {
            b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
            b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1L shl 20).toDouble())
            b >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", b / (1L shl 10).toDouble())
            else -> "$b B"
        }
    }
}
