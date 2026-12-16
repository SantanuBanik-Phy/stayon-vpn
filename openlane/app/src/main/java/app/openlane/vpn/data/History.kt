package app.openlane.vpn.data

import android.content.Context
import android.content.SharedPreferences
import app.openlane.vpn.vpn.Mode
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One finished connection. */
data class Session(
    val start: Long,
    val end: Long,
    val country: String,
    val place: String,
    val bytes: Long,
    val proxy: Boolean,
    val proton: Boolean,
) {
    val durationMs: Long get() = (end - start).coerceAtLeast(0)
}

/** The last 30 connections, kept only on this phone. Fed from the connection status in [OpenlaneApp]. */
object History {
    private lateinit var prefs: SharedPreferences
    private val _sessions = MutableStateFlow<List<Session>>(emptyList())
    val sessions: StateFlow<List<Session>> = _sessions.asStateFlow()
    /** The session that just ended (for the summary card on Home); cleared when dismissed or a new one starts. */
    private val _justEnded = MutableStateFlow<Session?>(null)
    val justEnded: StateFlow<Session?> = _justEnded.asStateFlow()

    /** Time protected per day (yyyyMMdd -> ms), last 70 days, for the weekly stats. */
    private val _daily = MutableStateFlow<Map<String, Long>>(emptyMap())
    val daily: StateFlow<Map<String, Long>> = _daily.asStateFlow()

    private var curStart = 0L
    private var curCountry = ""
    private var curPlace = ""
    private var curBytes = 0L
    private var curProxy = false
    private var curProton = false

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane_history", Context.MODE_PRIVATE)
        _sessions.value = runCatching { parse(prefs.getString("sessions", "[]") ?: "[]") }.getOrDefault(emptyList())
        _daily.value = runCatching {
            val o = JSONObject(prefs.getString("daily", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap())
        // First run with daily totals: seed them from the sessions we already have.
        if (_daily.value.isEmpty() && _sessions.value.isNotEmpty()) {
            _sessions.value.forEach { addDaily(it) }
            saveDaily()
        }
    }

    fun dayKey(ts: Long): String = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(ts))

    /** Splits a session over the days it covers. */
    private fun addDaily(s: Session) {
        val m = _daily.value.toMutableMap()
        var t = s.start
        val cal = java.util.Calendar.getInstance()
        while (t < s.end) {
            cal.timeInMillis = t
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            val stop = minOf(s.end, cal.timeInMillis)
            val k = dayKey(t)
            m[k] = (m[k] ?: 0L) + (stop - t)
            t = stop
        }
        _daily.value = m.entries.sortedByDescending { it.key }.take(70).associate { it.key to it.value }
    }

    private fun saveDaily() {
        val o = JSONObject(); _daily.value.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("daily", o.toString()).apply()
    }

    /** Called on every status change. */
    fun onStatus(st: VpnStatus) {
        when {
            st.phase == Phase.CONNECTED -> {
                if (curStart == 0L) {
                    curStart = if (st.connectedSince > 0) st.connectedSince else System.currentTimeMillis()
                    _justEnded.value = null
                }
                curProxy = st.mode == Mode.PROXY
                curProton = st.server?.proton == true
                curCountry = if (curProxy) "" else st.exit?.countryCode?.takeIf { it.length == 2 } ?: st.server?.countryCode ?: ""
                curPlace = when {
                    curProxy -> st.proxyLabel.ifBlank { "Proxy" }
                    else -> st.exit?.city?.takeIf { it.isNotBlank() } ?: st.server?.city?.takeIf { it.isNotBlank() } ?: st.server?.shortName ?: ""
                }
                curBytes = maxOf(curBytes, st.bytesIn + st.bytesOut)
            }
            !st.isActive && curStart != 0L -> {
                val s = Session(curStart, System.currentTimeMillis(), curCountry, curPlace, curBytes, curProxy, curProton)
                curStart = 0L; curBytes = 0L
                if (s.durationMs >= 5_000) {
                    _justEnded.value = s
                    val list = (listOf(s) + _sessions.value).take(30)
                    _sessions.value = list
                    prefs.edit().putString("sessions", write(list)).apply()
                    addDaily(s); saveDaily()
                }
            }
        }
    }

    fun dismissSummary() { _justEnded.value = null }

    fun clear() {
        _sessions.value = emptyList()
        _justEnded.value = null
        _daily.value = emptyMap()
        prefs.edit().remove("sessions").remove("daily").apply()
    }

    private fun write(list: List<Session>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("s", it.start).put("e", it.end).put("c", it.country).put("p", it.place)
                .put("b", it.bytes).put("x", it.proxy).put("pv", it.proton))
        }
    }.toString()

    private fun parse(text: String): List<Session> {
        val a = JSONArray(text)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Session(o.getLong("s"), o.getLong("e"), o.optString("c"), o.optString("p"), o.optLong("b"), o.optBoolean("x"), o.optBoolean("pv"))
        }
    }
}
