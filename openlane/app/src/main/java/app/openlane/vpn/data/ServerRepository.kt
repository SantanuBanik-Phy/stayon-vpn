package app.openlane.vpn.data

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * Free servers come from VPN Gate (University of Tsukuba's volunteer network), via its public
 * server list. That list only shows about 100 servers at a time and rotates, so Openlane keeps
 * every server it has seen in the last day and a half (most are still running), and also reads
 * Openlane's own collector list, which gathers VPN Gate servers around the clock.
 */
object ServerRepository {
    private val SOURCES = listOf(
        "https://www.vpngate.net/api/iphone/",
        "http://www.vpngate.net/api/iphone/",
    )
    const val COLLECTOR_URL = "https://github.com/SantanuBanik-Phy/stayon-vpn/releases/download/openlane-v1.0.8/servers.csv"
    private const val MAX_AGE_MS = 30 * 60 * 1000L
    private const val KEEP_MS = 36 * 3600 * 1000L
    /** India, UK, Bangladesh and USA are rare on VPN Gate, so their servers are remembered for a week. */
    private const val PRIORITY_KEEP_MS = 7 * 24 * 3600 * 1000L
    val PRIORITY = setOf("IN", "GB", "BD", "US")

    /** Countries people ask for most; shown first even when no free server is online there. */
    val FEATURED = listOf("IN", "US", "GB", "BD", "JP", "SG", "KR", "DE")

    private lateinit var cacheFile: File
    private lateinit var legacyCache: File
    /** id -> (lastSeen, raw CSV line). */
    private val seen = HashMap<String, Pair<Long, String>>()
    private val mutex = Mutex()

    private val _vpnGate = MutableStateFlow<List<Server>>(emptyList())
    val vpnGate: StateFlow<List<Server>> = _vpnGate.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _updatedAt = MutableStateFlow(0L)
    val updatedAt: StateFlow<Long> = _updatedAt.asStateFlow()

    /** Round-trip time measured from this phone (TCP handshake), by server id. */
    private val _livePing = MutableStateFlow<Map<String, Int>>(emptyMap())
    val livePing: StateFlow<Map<String, Int>> = _livePing.asStateFlow()

    /** Servers that failed recently are skipped by smart connect for a while. */
    private val badUntil = HashMap<String, Long>()

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
        cacheFile = File(context.filesDir, "servers-seen.csv")
        legacyCache = File(context.filesDir, "vpngate.csv")
        runCatching {
            when {
                cacheFile.exists() -> mergeText(cacheFile.readText(), 0L)
                legacyCache.exists() -> mergeText(legacyCache.readText(), legacyCache.lastModified())
            }
            publish()
            _updatedAt.value = if (cacheFile.exists()) cacheFile.lastModified() else 0L
        }
    }

    /** Adds lines from a VPN Gate CSV ("csv") or a collector list ("lastSeen|csv"). */
    private fun mergeText(text: String, defaultSeen: Long): Int {
        var n = 0
        val cutoff = System.currentTimeMillis() - KEEP_MS
        for (raw in text.lineSequence()) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue
            var at = defaultSeen
            val bar = line.indexOf('|')
            if (bar in 1..20 && line.indexOf(',') > bar) {
                at = line.substring(0, bar).toLongOrNull() ?: defaultSeen
                line = line.substring(bar + 1)
            }
            val srv = parseLine(line) ?: continue
            if (at in 1 until cutoff && !(srv.countryCode in PRIORITY && at > System.currentTimeMillis() - PRIORITY_KEEP_MS)) continue
            val prev = seen[srv.id]
            if (prev == null || prev.first < at) seen[srv.id] = at to line
            n++
        }
        return n
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        val parsed = seen.entries.mapNotNull { e -> parseLine(e.value.second)?.let { e.key to it.copy(lastSeen = e.value.first) } }
        val keep = parsed.filter { (_, srv) ->
            val at = srv.lastSeen
            at <= 0 || now - at < (if (srv.countryCode in PRIORITY) PRIORITY_KEEP_MS else KEEP_MS)
        }
        val keepIds = keep.map { it.first }.toSet()
        seen.keys.retainAll(keepIds)
        _vpnGate.value = keep.map { it.second }.distinctBy { it.id }
    }

    private fun save() {
        val sb = StringBuilder("# Openlane seen servers\n")
        for ((at, line) in seen.values) sb.append(at).append('|').append(line).append('\n')
        cacheFile.writeText(sb.toString())
    }

    private fun notifyAppeared(codes: List<String>) {
        val names = codes.joinToString(", ") { "${Countries.flag(it)} ${Countries.name(it)}" }
        val open = android.app.PendingIntent.getActivity(
            appContext, 7, android.content.Intent(appContext, app.openlane.vpn.MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = androidx.core.app.NotificationCompat.Builder(appContext, app.openlane.vpn.OpenlaneApp.CHANNEL_ALERTS)
            .setSmallIcon(app.openlane.vpn.R.drawable.ic_tile)
            .setContentTitle("Free server online: $names")
            .setContentText("Open Openlane to connect while it's available.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(appContext).notify(30, n) }
    }

    /** Servers in a country, live or remembered. */
    fun countryCount(code: String): Int = _vpnGate.value.count { it.countryCode == code }

    fun all(): List<Server> = CustomProfiles.servers.value + _vpnGate.value

    fun find(id: String): Server? = if (id.startsWith("wg:")) WgProfiles.byId(id) else if (ProtonServers.isProtonId(id)) ProtonServers.byId(id) else all().firstOrNull { it.id == id }

    fun isStale(): Boolean = System.currentTimeMillis() - _updatedAt.value > MAX_AGE_MS || _vpnGate.value.isEmpty()

    suspend fun refreshIfStale() { if (isStale()) refresh() }

    suspend fun refresh(): Boolean = mutex.withLock {
        _loading.value = true
        _error.value = null
        try {
            val now = System.currentTimeMillis()
            var gotDirect = false
            var lastErr: Exception? = null
            for (src in SOURCES) {
                try {
                    val text = withContext(Dispatchers.IO) { download(src) }
                    val added = withContext(Dispatchers.Default) { synchronized(seen) { mergeText(text, now) } }
                    if (added > 0) { gotDirect = true; break }
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            // The collector list adds servers the official list isn't showing right now.
            val gotCollector = try {
                val text = withContext(Dispatchers.IO) { download(COLLECTOR_URL) }
                withContext(Dispatchers.Default) { synchronized(seen) { mergeText(text, now - 30 * 60 * 1000L) } } > 0
            } catch (e: Exception) {
                false
            }
            val before = _vpnGate.value.map { it.countryCode }.toSet()
            withContext(Dispatchers.Default) { synchronized(seen) { publish() } }
            val appeared = Settings.watch.value.filter { it !in before && _vpnGate.value.any { s -> s.countryCode == it } }
            if (appeared.isNotEmpty() && before.isNotEmpty()) notifyAppeared(appeared)
            if (gotDirect || gotCollector) {
                withContext(Dispatchers.IO) { runCatching { synchronized(seen) { save() } } }
                _updatedAt.value = System.currentTimeMillis()
                return@withLock true
            }
            _error.value = if (_vpnGate.value.isEmpty())
                "Couldn't load the free server list (${lastErr?.message ?: "no servers"}). Check your internet and try again."
            else "Couldn't refresh the list, showing the servers seen earlier."
            false
        } finally {
            _loading.value = false
        }
    }

    private fun download(src: String): String {
        val c = URL(src).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) OpenlaneVPN")
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun parse(text: String): List<Server> =
        text.lineSequence().mapNotNull { parseLine(it.trim().substringAfter('|')) }.distinctBy { it.id }.toList()

    private val lineCache = HashMap<String, Server>()

    fun parseLine(line: String): Server? {
        if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) return null
        synchronized(lineCache) { lineCache[line]?.let { return it } }
        val f = line.split(',')
        if (f.size < 15) return null
        val b64 = f.last().trim()
        if (b64.isEmpty()) return null
        val config = runCatching { String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull() ?: return null
        val (proto, port) = protoAndPort(config) ?: return null
        val ip = f[1].trim()
        val cc = f[6].trim().uppercase()
        val srv = Server(
            id = "vg:$ip:$port:${proto.name.lowercase()}",
            name = f[0].trim(),
            ip = ip,
            port = port,
            proto = proto,
            countryCode = cc,
            countryName = Countries.name(cc, f[5].trim()),
            score = f[2].trim().toLongOrNull() ?: 0,
            pingMs = f[3].trim().toIntOrNull() ?: 0,
            speedBps = f[4].trim().toLongOrNull() ?: 0,
            sessions = f[7].trim().toIntOrNull() ?: 0,
            uptimeMs = f[8].trim().toLongOrNull() ?: 0,
            operator = f.subList(12, f.size - 2).joinToString(",").trim(),
            config = config,
        )
        synchronized(lineCache) { if (lineCache.size < 4000) lineCache[line] = srv }
        return srv
    }

    private val REMOTE = Regex("""(?m)^\s*remote\s+(\S+)\s+(\d+)(?:\s+(\w+))?""")
    private val PROTO = Regex("""(?m)^\s*proto\s+(\w+)""")

    fun protoAndPort(config: String): Pair<Proto, Int>? {
        val r = REMOTE.find(config) ?: return null
        val port = r.groupValues[2].toIntOrNull() ?: return null
        val p = (r.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() } ?: PROTO.find(config)?.groupValues?.get(1) ?: "udp").lowercase()
        return (if (p.startsWith("tcp")) Proto.TCP else Proto.UDP) to port
    }

    fun remoteHost(config: String): String? = REMOTE.find(config)?.groupValues?.get(1)

    // ---- smart selection ----

    fun markBad(id: String, forMs: Long = 20 * 60 * 1000L) { synchronized(badUntil) { badUntil[id] = System.currentTimeMillis() + forMs } }
    fun isBad(id: String) = synchronized(badUntil) { (badUntil[id] ?: 0) > System.currentTimeMillis() }

    /** Servers to try for a target, best first. Custom profiles are only used when picked directly. */
    /** Higher is better: fast, close, not crowded, well rated by VPN Gate. */
    fun rank(s: Server): Double {
        val ping = _livePing.value[s.id] ?: s.pingMs.takeIf { it > 0 } ?: 150
        val mbps = s.speedMbps.coerceIn(0.0, 500.0)
        val load = s.sessions.coerceAtMost(500)
        val ageH = if (s.lastSeen > 0) (System.currentTimeMillis() - s.lastSeen) / 3_600_000.0 else 0.0
        val stale = when {
            _livePing.value.containsKey(s.id) -> 0.0 // answered from this phone just now
            ageH < 1.5 -> 0.0
            ageH < 6 -> 25.0
            else -> 50.0
        }
        return mbps * 2.0 - ping * 0.6 - load * 0.15 + (s.score / 200_000.0).coerceAtMost(60.0) - stale
    }

    /** Servers to try for [target], best first. [tcpOnly] is used when a proxy is on (proxies carry TCP only). */
    fun candidates(target: Target, proto: ProtoPref, max: Int = 6, tcpOnly: Boolean = false): List<Server> {
        val pool = when (target) {
            is Target.Single -> if (ProtonServers.isProtonId(target.serverId)) return ProtonServers.candidates(target, proto, tcpOnly, max)
                else return (listOfNotNull(find(target.serverId)) +
                (find(target.serverId)?.takeIf { !it.custom }?.let { picked ->
                    _vpnGate.value.filter {
                        it.countryCode == picked.countryCode && it.id != picked.id && !isBad(it.id) && (!tcpOnly || it.proto == Proto.TCP)
                    }.sortedByDescending(::rank).take(max - 1)
                } ?: emptyList())).filter { !tcpOnly || it.proto == Proto.TCP || it.custom }
            is Target.Country -> _vpnGate.value.filter { it.countryCode == target.code }
            Target.Best -> _vpnGate.value
            is Target.Proton -> return ProtonServers.candidates(target, proto, tcpOnly, max)
        }.filter { !tcpOnly || it.proto == Proto.TCP }
        val filtered = pool.filter {
            when (proto) {
                ProtoPref.ANY -> true
                ProtoPref.TCP -> it.proto == Proto.TCP
                ProtoPref.UDP -> it.proto == Proto.UDP
            }
        }.ifEmpty { pool }
        val good = filtered.filterNot { isBad(it.id) }.ifEmpty { filtered }
        return good.sortedByDescending(::rank).take(max)
    }

    // ---- live ping from the phone ----

    suspend fun measurePing(servers: List<Server>) = coroutineScope {
        val sem = Semaphore(12)
        val results = servers.map { s ->
            async(Dispatchers.IO) {
                sem.withPermit { s.id to tcpPing(s.ip, if (s.proto == Proto.TCP) s.port else 443) }
            }
        }.awaitAll()
        val map = _livePing.value.toMutableMap()
        results.forEach { (id, ms) -> if (ms != null) map[id] = ms else map.remove(id) }
        _livePing.value = map
    }

    fun tcpPing(host: String, port: Int, timeoutMs: Int = 2500): Int? = try {
        Socket().use { s ->
            val t0 = System.nanoTime()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(1)
        }
    } catch (_: Exception) {
        null
    }
}
