package app.openlane.vpn.data

import android.content.Context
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
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One of Proton VPN's OpenVPN servers. [paid] ones need a paid Proton plan (Plus, Unlimited...). */
data class ProtonServer(
    val name: String,
    val cc: String,
    val city: String,
    val host: String,
    val ip: String,
    val tcp: Boolean,
    val udp: Boolean,
    val paid: Boolean = false,
)

/**
 * Proton VPN's servers: the free ones (10 countries) and, for paid logins, every other country. The list ships inside the app and is refreshed from
 * Openlane's update channel. It holds no secrets: just addresses plus Proton's public CA and
 * tls-crypt key, which are the same in every Proton OpenVPN file. To connect, the person adds
 * their own Proton OpenVPN login ([ProtonAccount]).
 */
object ProtonServers {
    const val CHANNEL_URL = "https://github.com/SantanuBanik-Phy/stayon-vpn/releases/download/openlane-v1.0.8/proton.json"
    /** Countries on Proton's free plan, nearest to South Asia first. */
    val FREE_COUNTRIES = listOf("SG", "JP", "NL", "US", "CA", "RO", "PL", "NO", "CH", "MX")
    /** Paid countries shown first (the ones people here ask for most). */
    val PAID_FIRST = listOf("IN", "BD", "GB", "SG", "US", "AE", "HK", "MY", "TH", "DE", "FR", "AU")
    /** Hubs tried for "fastest anywhere" with a paid login (pinging all 100+ countries would take too long). */
    private val PAID_HUBS = listOf("IN", "SG", "HK", "JP", "AE", "MY", "DE", "NL", "GB", "FR", "CH", "US", "CA", "AU")
    private const val UDP_PORT = 51820
    private const val TCP_PORT = 443
    private const val MAX_AGE_MS = 24 * 3600 * 1000L

    private lateinit var cache: File
    private lateinit var appContext: Context
    private val mutex = Mutex()

    private val _servers = MutableStateFlow<List<ProtonServer>>(emptyList())
    val servers: StateFlow<List<ProtonServer>> = _servers.asStateFlow()
    private val _ping = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Round-trip from this phone by server name (TCP handshake to port 443). */
    val ping: StateFlow<Map<String, Int>> = _ping.asStateFlow()
    private val _pinging = MutableStateFlow(false); val pinging: StateFlow<Boolean> = _pinging.asStateFlow()
    private val _updatedAt = MutableStateFlow(0L); val updatedAt: StateFlow<Long> = _updatedAt.asStateFlow()

    private var ca = ""
    private var tlsCrypt = ""
    private val badUntil = HashMap<String, Long>()

    fun init(context: Context) {
        appContext = context.applicationContext
        cache = File(context.filesDir, "proton.json")
        val fromCache = runCatching { if (cache.exists()) load(cache.readText()) else 0L }.getOrDefault(0L)
        val bundled = runCatching { context.assets.open("proton.json").bufferedReader().use { it.readText() } }.getOrNull()
        if (bundled != null) {
            val stamp = runCatching { JSONObject(bundled).optLong("updated") * 1000 }.getOrDefault(0L)
            if (fromCache == 0L || stamp > fromCache) runCatching { load(bundled) }
        }
    }

    /** Parses a proton.json; returns its timestamp (ms) or throws. */
    private fun load(text: String): Long {
        val o = JSONObject(text)
        val list = ArrayList<ProtonServer>()
        // "servers" = free servers (all that apps before 1.8 know about); "paid" = servers for paid plans.
        for ((key, paid) in listOf("servers" to false, "paid" to true)) {
            val arr = o.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                list += ProtonServer(
                    s.getString("name"), s.getString("cc").uppercase(), s.optString("city"), s.optString("host"),
                    s.getString("ip"), s.optBoolean("tcp", true), s.optBoolean("udp", true), paid,
                )
            }
        }
        val newCa = o.getString("ca")
        val newKey = o.getString("tlsCrypt")
        require(list.size >= 10 && "BEGIN CERTIFICATE" in newCa && "OpenVPN Static key" in newKey) { "bad Proton list" }
        ca = newCa; tlsCrypt = newKey
        _servers.value = list
        val at = o.optLong("updated") * 1000
        _updatedAt.value = at
        return at
    }

    val ready: Boolean get() = _servers.value.isNotEmpty() && ca.isNotEmpty()

    suspend fun refreshIfStale() {
        if (System.currentTimeMillis() - _updatedAt.value > MAX_AGE_MS || !ready) refresh()
    }

    suspend fun refresh(): Boolean = mutex.withLock {
        val text = withContext(Dispatchers.IO) { runCatching { download(CHANNEL_URL) }.getOrNull() } ?: return@withLock false
        val ok = withContext(Dispatchers.Default) {
            val before = _updatedAt.value
            runCatching { load(text) }.isSuccess && _updatedAt.value >= before
        }
        if (ok) withContext(Dispatchers.IO) { runCatching { cache.writeText(text) } }
        ok
    }

    private fun download(src: String): String {
        val c = URL(src).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "OpenlaneVPN")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ---- grouping and ping ----

    /** A country's Proton servers. [paidOnly] = no free servers there (needs a paid plan). */
    data class CountryGroup(val code: String, val servers: List<ProtonServer>, val bestPing: Int?, val cities: List<String>, val paidOnly: Boolean)

    /** Countries in display order: free countries first, then paid ones (India, Bangladesh, UK... first). */
    fun countries(list: List<ProtonServer> = _servers.value, ping: Map<String, Int> = _ping.value): List<CountryGroup> {
        val by = list.groupBy { it.cc }
        val rest = by.keys.filter { it !in FREE_COUNTRIES && it !in PAID_FIRST }.sortedBy { Countries.name(it) }
        val order = (FREE_COUNTRIES + PAID_FIRST + rest).distinct()
        return order.mapNotNull { cc ->
            val s = by[cc] ?: return@mapNotNull null
            CountryGroup(cc, s, s.mapNotNull { ping[it.name] }.minOrNull(), s.map { it.city }.filter { it.isNotBlank() }.distinct(), s.all { it.paid })
        }
    }

    /** Whether the saved login may use [s]: free servers always; paid ones unless the plan is known to be free. */
    fun usable(s: ProtonServer, plan: ProtonPlan = ProtonAccount.plan.value) = !s.paid || plan != ProtonPlan.FREE

    val paidCount: Int get() = _servers.value.count { it.paid }
    val countryCount: Int get() = _servers.value.map { it.cc }.distinct().size

    /** Pings servers from this phone; by default up to 4 per country so every country gets a number quickly. */
    suspend fun measure(only: List<ProtonServer>? = null) = coroutineScope {
        val plan = ProtonAccount.plan.value
        // Free countries: up to 4 each. Paid-only countries: 2 each, and only when the plan may use them.
        val pick = only ?: _servers.value.filter { usable(it, plan) }.groupBy { it.cc }.values
            .flatMap { g -> g.shuffled().take(if (g.all { it.paid }) 2 else 4) }
        if (pick.isEmpty()) return@coroutineScope
        _pinging.value = true
        try {
            val sem = Semaphore(12)
            val res = pick.map { s ->
                async(Dispatchers.IO) { sem.withPermit { s.name to ServerRepository.tcpPing(s.ip, TCP_PORT, 2000) } }
            }.awaitAll()
            val map = _ping.value.toMutableMap()
            res.forEach { (n, ms) -> if (ms != null) map[n] = ms else map.remove(n) }
            _ping.value = map
        } finally {
            _pinging.value = false
        }
    }

    fun markBad(name: String, forMs: Long = 10 * 60 * 1000L) { synchronized(badUntil) { badUntil[name] = System.currentTimeMillis() + forMs } }
    private fun isBad(name: String) = synchronized(badUntil) { (badUntil[name] ?: 0) > System.currentTimeMillis() }

    // ---- servers for the VPN engine ----

    fun isProtonId(id: String) = id.startsWith("pv:")

    fun byId(id: String): Server? {
        if (!isProtonId(id)) return null
        val rest = id.removePrefix("pv:")
        val name = rest.substringBeforeLast(':')
        val tcp = rest.substringAfterLast(':') == "tcp"
        return _servers.value.firstOrNull { it.name == name }?.let { toServer(it, tcp) }
    }

    fun nameOf(server: Server): String = server.name

    fun toServer(p: ProtonServer, tcp: Boolean): Server {
        val port = if (tcp) TCP_PORT else UDP_PORT
        val cfg = buildString {
            append("client\n")
            append("dev tun\n")
            append("proto ").append(if (tcp) "tcp-client" else "udp").append('\n')
            append("remote ").append(p.ip).append(' ').append(port).append('\n')
            append("nobind\n")
            append("persist-key\n")
            append("cipher AES-256-GCM\n")
            append("auth SHA512\n")
            append("remote-cert-tls server\n")
            append("auth-user-pass\n")
            append("reneg-sec 0\n")
            append("tun-mtu 1500\n")
            append("mssfix 1450\n")
            append("<ca>\n").append(ca.trim()).append("\n</ca>\n")
            append("<tls-crypt>\n").append(tlsCrypt.trim()).append("\n</tls-crypt>\n")
        }
        return Server(
            id = "pv:${p.name}:${if (tcp) "tcp" else "udp"}",
            name = p.name,
            ip = p.ip,
            port = port,
            proto = if (tcp) Proto.TCP else Proto.UDP,
            countryCode = p.cc,
            countryName = Countries.name(p.cc),
            pingMs = _ping.value[p.name] ?: 0,
            config = cfg,
            proton = true,
            city = p.city,
            protonPaid = p.paid,
        )
    }

    /**
     * Servers to try for [target], fastest first. With [ProtoPref.ANY] each server is tried over
     * UDP and then TCP (some networks block one of them). A proxy carries TCP only.
     */
    fun candidates(target: Target, pref: ProtoPref, tcpOnly: Boolean, max: Int = 6): List<Server> {
        val all = _servers.value
        val ping = _ping.value
        val first: Server? = (target as? Target.Single)?.let { byId(it.serverId) }
        val code = when (target) {
            is Target.Proton -> target.code
            is Target.Single -> first?.countryCode
            else -> null
        }
        val plan = ProtonAccount.plan.value
        val inPlace = all.filter { (code == null || it.cc == code) && it.name != first?.name }
        // Paid plan: every server. Otherwise free servers, unless the country only has paid ones
        // (then try them: a paid login gets in and the plan is learnt, a free one gets a clear message).
        val pool = when {
            plan == ProtonPlan.PAID -> if (code == null) inPlace.filter { it.cc in PAID_HUBS || !it.paid } else inPlace
            else -> inPlace.filter { !it.paid }.ifEmpty { if (code != null) inPlace else emptyList() }
        }
        val good = pool.filterNot { isBad(it.name) }.ifEmpty { pool }
        // Known-fast first, then unmeasured ones in random order (spreads people over servers).
        val ranked = good.filter { ping[it.name] != null }.sortedBy { ping[it.name] } + good.filter { ping[it.name] == null }.shuffled()
        val protos: List<Boolean> = when {
            tcpOnly || pref == ProtoPref.TCP -> listOf(true)
            pref == ProtoPref.UDP -> listOf(false)
            else -> listOf(false, true)
        }
        val out = ArrayList<Server>()
        if (first != null) {
            if (!tcpOnly || first.proto == Proto.TCP) out += first
            else all.firstOrNull { it.name == first.name }?.let { out += toServer(it, true) }
        }
        for (p in ranked) {
            for (tcp in protos) {
                if ((tcp && !p.tcp) || (!tcp && !p.udp)) continue
                if (out.size >= max) break
                out += toServer(p, tcp)
            }
            if (out.size >= max) break
        }
        return out
    }

    /** The servers [candidates] would start from, for pinging just before connecting. */
    fun poolFor(target: Target): List<ProtonServer> {
        val code = when (target) {
            is Target.Proton -> target.code
            is Target.Single -> byId(target.serverId)?.countryCode
            else -> null
        }
        val plan = ProtonAccount.plan.value
        val inPlace = _servers.value.filter { code == null || it.cc == code }
        val pool = when {
            plan == ProtonPlan.PAID -> if (code == null) inPlace.filter { it.cc in PAID_HUBS || !it.paid } else inPlace
            else -> inPlace.filter { !it.paid }.ifEmpty { if (code != null) inPlace else emptyList() }
        }
        return if (code == null) pool.groupBy { it.cc }.values.flatMap { it.shuffled().take(if (plan == ProtonPlan.PAID) 2 else 3) } else pool.shuffled().take(16)
    }
}
