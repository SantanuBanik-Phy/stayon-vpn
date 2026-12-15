package app.openlane.vpn.vpn

import android.util.Base64
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * A tiny SOCKS5 server on 127.0.0.1 that forwards each connection through an HTTP proxy with
 * CONNECT. The tun engine only speaks SOCKS5, so this lets proxy-only mode use HTTP proxies too.
 * HTTP proxies carry TCP only; UDP requests are refused (DNS is handled by the engine itself).
 */
class HttpSocksBridge(
    private val upstreamHost: String,
    private val upstreamPort: Int,
    user: String,
    pass: String,
) {
    private val auth: String? = if (user.isEmpty()) null
        else Base64.encodeToString("$user:$pass".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    private val server = ServerSocket(0, 256, InetAddress.getByName("127.0.0.1"))
    private val pool: ExecutorService = Executors.newCachedThreadPool { r -> Thread(r, "openlane-bridge").apply { isDaemon = true } }
    @Volatile private var closed = false
    @Volatile var failures = 0
        private set

    val port: Int get() = server.localPort

    fun start(): HttpSocksBridge {
        thread(name = "openlane-bridge-accept", isDaemon = true) {
            while (!closed) {
                val c = try { server.accept() } catch (_: Exception) { break }
                try { pool.execute { handle(c) } } catch (_: Exception) { runCatching { c.close() } }
            }
        }
        return this
    }

    fun close() {
        closed = true
        runCatching { server.close() }
        pool.shutdownNow()
    }

    private fun handle(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 30_000
            client.tcpNoDelay = true
            val cin = client.getInputStream()
            val cout = client.getOutputStream()
            // Greeting: VER NMETHODS METHODS... -> no login needed on the loopback side.
            if (cin.read() != 5) return
            val n = cin.read()
            if (n < 0) return
            readFully(cin, n)
            cout.write(byteArrayOf(5, 0)); cout.flush()
            // Request: VER CMD RSV ATYP ADDR PORT
            val head = readFully(cin, 4)
            val host = when (head[3].toInt()) {
                1 -> readFully(cin, 4).joinToString(".") { (it.toInt() and 0xff).toString() }
                3 -> String(readFully(cin, cin.read()), Charsets.US_ASCII)
                4 -> "[" + InetAddress.getByAddress(readFully(cin, 16)).hostAddress + "]"
                else -> { reply(cout, 8); return }
            }
            val pb = readFully(cin, 2)
            val port = ((pb[0].toInt() and 0xff) shl 8) or (pb[1].toInt() and 0xff)
            if (head[1].toInt() != 1) { reply(cout, 7); return } // only CONNECT

            val up = Socket()
            upstream = up
            up.tcpNoDelay = true
            up.connect(InetSocketAddress(upstreamHost, upstreamPort), 12_000)
            up.soTimeout = 20_000
            val uout = up.getOutputStream()
            val uin = up.getInputStream()
            val req = buildString {
                append("CONNECT ").append(host).append(':').append(port).append(" HTTP/1.1\r\n")
                append("Host: ").append(host).append(':').append(port).append("\r\n")
                if (auth != null) append("Proxy-Authorization: Basic ").append(auth).append("\r\n")
                append("User-Agent: Mozilla/5.0\r\nProxy-Connection: keep-alive\r\n\r\n")
            }
            uout.write(req.toByteArray(Charsets.ISO_8859_1)); uout.flush()
            val status = readStatus(uin)
            if (status != 200) {
                failures++
                if (failures <= 5) VpnController.log("Proxy refused $host:$port (HTTP $status)")
                reply(cout, if (status == 407 || status == 403) 2 else 5)
                return
            }
            reply(cout, 0)
            client.soTimeout = 0
            up.soTimeout = 0
            val back = thread(isDaemon = true, name = "openlane-bridge-down") { pump(uin, cout, client) }
            pump(cin, uout, up)
            back.join()
        } catch (_: Exception) {
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    /** Reads the proxy's reply headers and returns its status code (or -1). */
    private fun readStatus(input: InputStream): Int {
        val buf = StringBuilder()
        var last4 = 0
        while (buf.length < 16_384) {
            val b = input.read()
            if (b < 0) break
            buf.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0d0a0d0a) break
        }
        val first = buf.lineSequence().firstOrNull() ?: return -1
        return first.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
    }

    private fun pump(from: InputStream, to: OutputStream, toSocket: Socket) {
        val buf = ByteArray(32 * 1024)
        try {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { toSocket.shutdownOutput() }
        }
    }

    private fun reply(out: OutputStream, code: Int) {
        runCatching { out.write(byteArrayOf(5, code.toByte(), 0, 1, 0, 0, 0, 0, 0, 0)); out.flush() }
    }

    private fun readFully(input: InputStream, n: Int): ByteArray {
        require(n in 0..255) { "bad length" }
        val b = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(b, off, n - off)
            if (r < 0) error("closed")
            off += r
        }
        return b
    }
}
