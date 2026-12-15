package app.openlane.vpn.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * A small speed test against Cloudflare's public speed endpoints.
 * Measures through whatever route the phone uses, so with the VPN on it tests the VPN.
 */
object SpeedTest {
    enum class Stage { PING, DOWNLOAD, UPLOAD, DONE }

    data class Progress(
        val stage: Stage,
        val pingMs: Int? = null,
        val jitterMs: Int? = null,
        val downBps: Long? = null,
        val upBps: Long? = null,
        val liveBps: Long = 0,
        val fraction: Float = 0f,
    )

    private const val BASE = "https://speed.cloudflare.com"

    // Big public test files, tried in order if Cloudflare refuses (shared VPN exits get rate-limited).
    private val DOWN_URLS = listOf(
        "$BASE/__down?bytes=25000000",
        "https://nbg1-speed.hetzner.com/100MB.bin",
        "https://proof.ovh.net/files/100Mb.dat",
    )
    private val PING_URLS = listOf("$BASE/__down?bytes=0", "https://connectivitycheck.gstatic.com/generate_204")
    private const val DOWN_MS = 9000L
    private const val UP_MS = 7000L

    suspend fun run(onProgress: (Progress) -> Unit): Progress = withContext(Dispatchers.IO) {
        var p = Progress(Stage.PING)
        onProgress(p)

        // Ping: time to first byte of an empty response, 6 tries, drop the first (TLS warm-up).
        val samples = mutableListOf<Long>()
        for (url in PING_URLS) {
            repeat(6) { i ->
                coroutineContext.ensureActive()
                val t0 = System.nanoTime()
                val ok = runCatching {
                    val c = open(url)
                    try {
                        check(c.responseCode in 200..299)
                        c.inputStream.use { it.read() }
                    } finally {
                        c.disconnect()
                    }
                }.isSuccess
                if (ok && i > 0) samples += (System.nanoTime() - t0) / 1_000_000
            }
            if (samples.size >= 3) break
            samples.clear()
        }
        if (samples.isEmpty()) throw java.io.IOException("Couldn't reach a speed test server. Check the connection and try again.")
        val sorted = samples.sorted()
        val ping = sorted[sorted.size / 2].toInt()
        val jitter = samples.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average().takeIf { !it.isNaN() }?.toInt() ?: 0
        p = p.copy(stage = Stage.DOWNLOAD, pingMs = ping, jitterMs = jitter)
        onProgress(p)

        // Download: pull large chunks back to back for a fixed time.
        var source = 0
        val down = timed(DOWN_MS, { bps, f -> onProgress(p.copy(liveBps = bps, fraction = f)) }) { deadline, count ->
            while (System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                if (source >= DOWN_URLS.size) throw java.io.IOException("The speed test servers refused the download. Try again in a minute or switch server.")
                val c = open(DOWN_URLS[source])
                try {
                    val code = runCatching { c.responseCode }.getOrDefault(-1)
                    if (code !in 200..299) {
                        source++
                        continue
                    }
                    c.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (System.currentTimeMillis() < deadline) {
                            val n = input.read(buf)
                            if (n < 0) break
                            count(n.toLong())
                        }
                    }
                } finally {
                    c.disconnect()
                }
            }
        }
        p = p.copy(stage = Stage.UPLOAD, downBps = down, liveBps = 0, fraction = 0f)
        onProgress(p)

        // Upload: stream random-ish bytes in 4 MB posts.
        val up = runCatching { timed(UP_MS, { bps, f -> onProgress(p.copy(liveBps = bps, fraction = f)) }) { deadline, count ->
            val chunk = ByteArray(64 * 1024) { (it * 31).toByte() }
            while (System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                val size = 4 * 1024 * 1024
                val c = open("$BASE/__up")
                c.requestMethod = "POST"
                c.doOutput = true
                c.setFixedLengthStreamingMode(size)
                c.setRequestProperty("Content-Type", "application/octet-stream")
                try {
                    c.outputStream.use { out: OutputStream ->
                        var sent = 0
                        while (sent < size) {
                            val n = minOf(chunk.size, size - sent)
                            out.write(chunk, 0, n)
                            sent += n
                            count(n.toLong())
                            if (System.currentTimeMillis() >= deadline) break
                        }
                    }
                    if (System.currentTimeMillis() < deadline) runCatching { c.inputStream.use { it.readBytes() } }
                } catch (_: Exception) {
                    // A cut-off post at the deadline is expected.
                } finally {
                    c.disconnect()
                }
            }
        } }.getOrNull()?.takeIf { it > 0 }
        p = p.copy(stage = Stage.DONE, upBps = up, liveBps = 0, fraction = 1f)
        onProgress(p)
        p
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.useCaches = false
        c.setRequestProperty("User-Agent", "OpenlaneVPN")
        return c
    }

    /** Runs [body] until a deadline, reporting a rolling rate. Returns the average in bytes per second. */
    private suspend fun timed(
        durationMs: Long,
        report: (Long, Float) -> Unit,
        body: suspend (deadline: Long, count: (Long) -> Unit) -> Unit,
    ): Long {
        val start = System.currentTimeMillis()
        val deadline = start + durationMs
        var total = 0L
        var lastReport = start
        // Skip the first 15% of the window for the average so TCP slow start doesn't drag it down.
        val warmUntil = start + durationMs * 15 / 100
        var warmBytes = 0L
        val count: (Long) -> Unit = { n ->
            total += n
            val now = System.currentTimeMillis()
            if (now < warmUntil) warmBytes = total
            if (now - lastReport > 250) {
                lastReport = now
                val el = (now - start).coerceAtLeast(1)
                report(total * 1000 / el, ((now - start).toFloat() / durationMs).coerceIn(0f, 1f))
            }
        }
        runCatching { body(deadline, count) }.onFailure { if (total == 0L) throw it }
        val end = minOf(System.currentTimeMillis(), deadline).coerceAtLeast(warmUntil + 1)
        val measured = total - warmBytes
        return if (measured > 0) measured * 1000 / (end - warmUntil) else total * 1000 / (end - start).coerceAtLeast(1)
    }
}
