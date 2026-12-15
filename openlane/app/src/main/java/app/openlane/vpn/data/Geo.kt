package app.openlane.vpn.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * City and region of free servers, so a country with several servers shows where each one is
 * (Mumbai, Delhi, Chennai…). Only server addresses are looked up, never anything about the user,
 * and every answer is cached on the phone.
 */
object Geo {
    data class Place(val city: String, val region: String) {
        val label: String get() = listOf(city, region).filter { it.isNotBlank() }.distinct().joinToString(", ")
    }

    private lateinit var file: File
    private val _places = MutableStateFlow<Map<String, Place>>(emptyMap())
    val places: StateFlow<Map<String, Place>> = _places.asStateFlow()
    private val tried = HashSet<String>()
    private val lock = Mutex()

    fun init(context: Context) {
        file = File(context.filesDir, "server-places.txt")
        val map = HashMap<String, Place>()
        runCatching {
            if (file.exists()) file.forEachLine { line ->
                val f = line.split('|')
                if (f.size >= 3) map[f[0]] = Place(f[1], f[2])
            }
        }
        _places.value = map
    }

    /** Looks up the given server IPs that aren't known yet (a few at a time). */
    suspend fun lookup(ips: List<String>, max: Int = 12) = lock.withLock {
        val todo = ips.distinct().filter { it !in _places.value && it !in tried }.take(max)
        if (todo.isEmpty()) return@withLock
        val found = HashMap<String, Place>()
        withContext(Dispatchers.IO) {
            for (ip in todo) {
                tried += ip
                val place = fromIpWho(ip) ?: fromIpInfo(ip) ?: continue
                found[ip] = place
            }
        }
        if (found.isEmpty()) return@withLock
        _places.value = _places.value + found
        runCatching {
            file.writeText(_places.value.entries.joinToString("\n") { (ip, p) -> "$ip|${clean(p.city)}|${clean(p.region)}" })
        }
    }

    private fun clean(s: String) = s.replace('|', ' ').replace('\n', ' ').trim()

    private fun fromIpWho(ip: String): Place? = runCatching {
        val o = JSONObject(get("https://ipwho.is/$ip?fields=success,city,region"))
        if (!o.optBoolean("success", false)) null
        else Place(o.optString("city"), o.optString("region")).takeIf { it.city.isNotBlank() || it.region.isNotBlank() }
    }.getOrNull()

    private fun fromIpInfo(ip: String): Place? = runCatching {
        val o = JSONObject(get("https://ipinfo.io/$ip/json"))
        Place(o.optString("city"), o.optString("region")).takeIf { it.city.isNotBlank() || it.region.isNotBlank() }
    }.getOrNull()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 5000
        c.setRequestProperty("User-Agent", "Openlane")
        c.setRequestProperty("Accept", "application/json")
        return try {
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
