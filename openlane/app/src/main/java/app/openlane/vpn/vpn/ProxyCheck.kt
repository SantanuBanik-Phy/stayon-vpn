package app.openlane.vpn.vpn

import android.content.Context
import android.util.Base64
import app.openlane.vpn.data.ProxyConfig
import app.openlane.vpn.data.ProxyType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Tests a proxy the same way the VPN engine will use it: opens a TCP tunnel through it (HTTP CONNECT or
 * SOCKS5, with the login if one is set), then fetches Cloudflare's trace page over TLS through that tunnel
 * to learn the address the proxy exits from.
 */
object ProxyCheck {
    data class Result(val ok: Boolean, val message: String, val ip: String? = null, val country: String? = null, val ms: Long = 0)

    private const val HOST = "www.cloudflare.com"

    suspend fun test(context: Context, p: ProxyConfig): Result = withContext(Dispatchers.IO) {
        if (!p.enabled) return@withContext Result(false, "Enter the proxy address and port first.")
        val started = System.currentTimeMillis()
        val sock = Socket()
        try {
            // Go out on the real network, not through our own VPN, so the test means the same thing either way.
            runCatching { Net.underlying(context)?.bindSocket(sock) }
            sock.soTimeout = 10_000
            sock.connect(InetSocketAddress(p.host, p.port), 8_000)
            val handshake = when (p.type) {
                ProxyType.HTTP -> httpConnect(sock, p)
                ProxyType.SOCKS5 -> socksConnect(sock, p)
                ProxyType.OFF -> "Proxy is off."
            }
            if (handshake != null) return@withContext Result(false, handshake)
            val ms = System.currentTimeMillis() - started
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(sock, HOST, 443, true) as SSLSocket
            ssl.soTimeout = 10_000
            ssl.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(HOST, ssl.session)) {
                return@withContext Result(false, "The proxy tampered with the secure connection (certificate didn't match).")
            }
            ssl.outputStream.apply {
                write("GET /cdn-cgi/trace HTTP/1.1\r\nHost: $HOST\r\nUser-Agent: Openlane\r\nConnection: close\r\n\r\n".toByteArray())
                flush()
            }
            val body = ssl.inputStream.readBytes().toString(Charsets.UTF_8)
            ssl.close()
            val ip = Regex("(?m)^ip=(.+)$").find(body)?.groupValues?.get(1)?.trim()
            val loc = Regex("(?m)^loc=(.+)$").find(body)?.groupValues?.get(1)?.trim()
            if (ip == null) Result(false, "The proxy connected, but the test page didn't load through it.", ms = ms)
            else Result(true, "Proxy works", ip, loc, ms)
        } catch (e: UnknownHostException) {
            Result(false, "Couldn't find ${p.host}. Check the address.")
        } catch (e: SocketTimeoutException) {
            Result(false, "The proxy didn't answer in time.")
        } catch (e: IOException) {
            val m = e.message.orEmpty()
            Result(false, when {
                m.contains("ECONNREFUSED", true) || m.contains("refused", true) -> "Nothing is listening on ${p.host}:${p.port}."
                m.contains("ENETUNREACH", true) || m.contains("unreachable", true) -> "No internet connection."
                else -> "Proxy test failed: ${m.ifBlank { e.javaClass.simpleName }}"
            })
        } finally {
            runCatching { sock.close() }
        }
    }

    /** Returns null on success, or a message saying what went wrong. */
    private fun httpConnect(sock: Socket, p: ProxyConfig): String? {
        val req = StringBuilder("CONNECT $HOST:443 HTTP/1.1\r\nHost: $HOST:443\r\nUser-Agent: Mozilla/5.0\r\n")
        if (p.hasAuth) {
            val token = Base64.encodeToString("${p.user}:${p.pass}".toByteArray(), Base64.NO_WRAP)
            req.append("Proxy-Authorization: Basic ").append(token).append("\r\n")
        }
        req.append("\r\n")
        sock.getOutputStream().apply { write(req.toString().toByteArray()); flush() }
        val head = readHead(sock.getInputStream())
        val status = head.lineSequence().firstOrNull().orEmpty()
        val code = status.split(' ').getOrNull(1)?.toIntOrNull()
        return when (code) {
            200 -> null
            407 -> if (p.hasAuth) "The proxy rejected the username or password." else "This proxy needs a username and password."
            null -> if (head.isEmpty()) "The proxy closed the connection. Is it really an HTTP proxy?" else "That doesn't look like an HTTP proxy."
            else -> "The proxy refused the connection ($status)."
        }
    }

    private fun readHead(input: InputStream): String {
        val out = ByteArrayOutputStream()
        var last4 = 0
        while (out.size() < 16_384) {
            val b = input.read()
            if (b < 0) break
            out.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) break
        }
        return out.toString("ISO-8859-1")
    }

    private fun socksConnect(sock: Socket, p: ProxyConfig): String? {
        val o = sock.getOutputStream()
        val i = sock.getInputStream()
        o.write(if (p.hasAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0)); o.flush()
        val hello = readN(i, 2) ?: return "The proxy closed the connection. Is it really a SOCKS5 proxy?"
        if (hello[0].toInt() != 5) return "That doesn't look like a SOCKS5 proxy."
        when (hello[1].toInt() and 0xFF) {
            0 -> Unit
            2 -> {
                if (!p.hasAuth) return "This proxy needs a username and password."
                val u = p.user.toByteArray(); val pw = p.pass.toByteArray()
                if (u.size > 255 || pw.size > 255) return "Username or password is too long for SOCKS5."
                o.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(pw.size.toByte()) + pw); o.flush()
                val auth = readN(i, 2) ?: return "The proxy closed the connection during login."
                if (auth[1].toInt() != 0) return "The proxy rejected the username or password."
            }
            0xFF -> return if (p.hasAuth) "The proxy doesn't accept this kind of login." else "This proxy needs a username and password."
            else -> return "The proxy asked for a login method Openlane doesn't support."
        }
        val host = HOST.toByteArray()
        o.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()) + host + byteArrayOf((443 shr 8).toByte(), (443 and 0xFF).toByte())); o.flush()
        val rep = readN(i, 4) ?: return "The proxy closed the connection."
        if (rep[1].toInt() != 0) {
            return when (rep[1].toInt()) {
                2 -> "The proxy's rules don't allow this connection."
                3, 4 -> "The proxy can't reach the internet."
                5 -> "The site refused the proxy's connection."
                else -> "The proxy refused the connection (code ${rep[1]})."
            }
        }
        val skip = when (rep[3].toInt()) {
            1 -> 4 + 2
            4 -> 16 + 2
            3 -> (readN(i, 1)?.get(0)?.toInt()?.and(0xFF) ?: 0) + 2
            else -> 0
        }
        readN(i, skip)
        return null
    }

    private fun readN(i: InputStream, n: Int): ByteArray? {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = i.read(buf, off, n - off)
            if (r < 0) return null
            off += r
        }
        return buf
    }
}
