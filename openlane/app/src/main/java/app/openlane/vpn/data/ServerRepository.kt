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
 * server list. The list is cached on disk so the app still works when the list can't be fetched.
 */
object ServerRepository {
    private val SOURCES = listOf(
        "https://www.vpngate.net/api/iphone/",
        "http://www.vpngate.net/api/iphone/",
    )
    private const val MAX_AGE_MS = 45 * 60 * 1000L

    private lateinit var cacheFile: File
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

    fun init(context: Context) {
        cacheFile = File(context.filesDir, "vpngate.csv")
        if (cacheFile.exists()) {
            runCatching {
                _vpnGate.value = parse(cacheFile.readText())
                _updatedAt.value = cacheFile.lastModified()
            }
        }
    }

    fun all(): List<Server> = CustomProfiles.servers.value + _vpnGate.value

    fun find(id: String): Server? = all().firstOrNull { it.id == id }

    fun isStale(): Boolean = System.currentTimeMillis() - _updatedAt.value > MAX_AGE_MS || _vpnGate.value.isEmpty()

    suspend fun refreshIfStale() { if (isStale()) refresh() }

    suspend fun refresh(): Boolean = mutex.withLock {
        _loading.value = true
        _error.value = null
        try {
            var lastErr: Exception? = null
            for (src in SOURCES) {
                try {
                    val text = withContext(Dispatchers.IO) { download(src) }
                    val parsed = withContext(Dispatchers.Default) { parse(text) }
                    if (parsed.isNotEmpty()) {
                        withContext(Dispatchers.IO) { cacheFile.writeText(text) }
                        _vpnGate.value = parsed
                        _updatedAt.value = System.currentTimeMillis()
                        return@withLock true
                    }
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            _error.value = if (_vpnGate.value.isEmpty())
                "Couldn't load the free server list (${lastErr?.message ?: "no servers"}). Check your internet and try again."
            else "Couldn't refresh the list, showing the last saved one."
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

    fun parse(text: String): List<Server> {
        val out = ArrayList<Server>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue
            val f = line.split(',')
            if (f.size < 15) continue
            val b64 = f.last().trim()
            if (b64.isEmpty()) continue
            val config = runCatching { String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull() ?: continue
            val (proto, port) = protoAndPort(config) ?: continue
            val ip = f[1].trim()
            val cc = f[6].trim().uppercase()
            out += Server(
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
        }
        return out.distinctBy { it.id }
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
    private fun isBad(id: String) = synchronized(badUntil) { (badUntil[id] ?: 0) > System.currentTimeMillis() }

    /** Servers to try for a target, best first. Custom profiles are only used when picked directly. */
    /** Higher is better: fast, close, not crowded, well rated by VPN Gate. */
    fun rank(s: Server): Double {
        val ping = _livePing.value[s.id] ?: s.pingMs.takeIf { it > 0 } ?: 150
        val mbps = s.speedMbps.coerceIn(0.0, 500.0)
        val load = s.sessions.coerceAtMost(500)
        return mbps * 2.0 - ping * 0.6 - load * 0.15 + (s.score / 200_000.0).coerceAtMost(60.0)
    }

    fun candidates(target: Target, proto: ProtoPref, max: Int = 6): List<Server> {
        val pool = when (target) {
            is Target.Single -> return listOfNotNull(find(target.serverId)) +
                (find(target.serverId)?.takeIf { !it.custom }?.let { picked ->
                    _vpnGate.value.filter { it.countryCode == picked.countryCode && it.id != picked.id && !isBad(it.id) }
                        .sortedByDescending(::rank).take(max - 1)
                } ?: emptyList())
            is Target.Country -> _vpnGate.value.filter { it.countryCode == target.code }
            Target.Best -> _vpnGate.value
        }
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
