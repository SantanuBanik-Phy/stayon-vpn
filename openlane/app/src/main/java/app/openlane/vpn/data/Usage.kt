package app.openlane.vpn.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Data used through Openlane (VPN or proxy), today and this month. Kept only on the phone. */
object Usage {
    data class Totals(val today: Long = 0, val month: Long = 0, val days: List<Pair<String, Long>> = emptyList())

    private lateinit var prefs: SharedPreferences
    private val _totals = MutableStateFlow(Totals())
    val totals: StateFlow<Totals> = _totals.asStateFlow()
    private var pending = 0L
    private var lastSave = 0L

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane_usage", Context.MODE_PRIVATE)
        publish()
    }

    private fun dayKey(t: Long = System.currentTimeMillis()) = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(t))

    /** Adds [bytes] (down + up) to today's total. Called often; writes to disk at most every 15 s. */
    @Synchronized
    fun add(bytes: Long) {
        if (bytes <= 0 || !::prefs.isInitialized) return
        pending += bytes
        val now = System.currentTimeMillis()
        if (now - lastSave > 15_000) flush() else {
            val t = _totals.value
            _totals.value = t.copy(today = t.today + bytes, month = t.month + bytes)
        }
    }

    @Synchronized
    fun flush() {
        if (!::prefs.isInitialized || pending == 0L) return
        val key = "d" + dayKey()
        prefs.edit().putLong(key, prefs.getLong(key, 0) + pending).apply()
        pending = 0
        lastSave = System.currentTimeMillis()
        prune()
        publish()
    }

    @Synchronized
    fun reset() {
        if (!::prefs.isInitialized) return
        prefs.edit().clear().apply()
        pending = 0
        publish()
    }

    private fun prune() {
        val keep = (0 until 62).map { "d" + dayKey(System.currentTimeMillis() - it * 86_400_000L) }.toSet()
        val drop = prefs.all.keys.filter { it.startsWith("d") && it !in keep }
        if (drop.isNotEmpty()) prefs.edit().apply { drop.forEach { remove(it) } }.apply()
    }

    private fun publish() {
        val today = dayKey()
        val month = today.substring(0, 6)
        var m = 0L
        val days = mutableListOf<Pair<String, Long>>()
        for ((k, v) in prefs.all) {
            if (!k.startsWith("d") || v !is Long) continue
            if (k.substring(1, 7) == month) m += v
        }
        for (i in 6 downTo 0) {
            val d = dayKey(System.currentTimeMillis() - i * 86_400_000L)
            days += d to prefs.getLong("d$d", 0)
        }
        _totals.value = Totals(today = prefs.getLong("d$today", 0) + pending, month = m + pending, days = days)
    }
}
