package app.openlane.vpn.vpn

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.util.ArrayDeque

/**
 * Talks to the bundled OpenVPN process over its management socket (a unix socket in the app's
 * private cache). OpenVPN connects to us ("management-client"), asks for the tun device, socket
 * protection, routes and DNS through NEED-OK requests, and reports state and traffic counters.
 */
class ManagementClient(private val socketPath: String, private val listener: Listener) {

    interface Listener {
        /** Return the reply status (usually "ok"). For OPENTUN return a tun to send, via [NeedOkReply]. */
        fun onNeedOk(type: String, message: String, fd: FileDescriptor?): NeedOkReply
        fun onPassword(type: String): Pair<String, String>?
        fun onAuthFailed(message: String)
        fun onHold(waitSeconds: Int)
        fun onState(state: String, detail: String, localIp: String, remoteIp: String)
        fun onByteCount(inBytes: Long, outBytes: Long)
        fun onFatal(message: String)
        fun onClosed()
    }

    /** [sendFd] goes to OpenVPN with the reply; it is closed afterwards unless [keepFd]. */
    data class NeedOkReply(val status: String, val sendFd: ParcelFileDescriptor? = null, val keepFd: Boolean = false)

    private var bindSocket: LocalSocket? = null
    private var server: LocalServerSocket? = null
    @Volatile private var socket: LocalSocket? = null
    private val pendingFds = ArrayDeque<FileDescriptor>()
    private val writeLock = Any()
    @Volatile private var closed = false

    /** Must be called before OpenVPN starts, so the socket exists when it tries to connect. */
    fun open() {
        File(socketPath).delete()
        val s = LocalSocket()
        s.bind(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
        bindSocket = s
        server = LocalServerSocket(s.fileDescriptor)
    }

    fun start(): Thread = Thread({ loop() }, "openlane-mgmt").apply { isDaemon = true; start() }

    private fun loop() {
        try {
            val sock = server!!.accept()
            if (closed) {
                runCatching { sock.close() }
                return
            }
            socket = sock
            runCatching { server?.close() }
            send("version 3\n")
            val input = sock.inputStream
            val buf = ByteArray(4096)
            val pending = StringBuilder()
            while (!closed) {
                val n = input.read(buf)
                if (n < 0) break
                sock.ancillaryFileDescriptors?.let { fds -> synchronized(pendingFds) { fds.forEach { pendingFds.add(it) } } }
                pending.append(String(buf, 0, n, Charsets.UTF_8))
                while (true) {
                    val idx = pending.indexOf("\n")
                    if (idx < 0) break
                    val line = pending.substring(0, idx).trimEnd('\r')
                    pending.delete(0, idx + 1)
                    try {
                        handle(line)
                    } catch (e: Exception) {
                        VpnController.log("Management: error handling '$line': ${e.message}")
                    }
                }
            }
        } catch (e: IOException) {
            if (!closed) VpnController.log("Management socket closed: ${e.message}")
        } finally {
            closePendingFds()
            listener.onClosed()
        }
    }

    private fun handle(line: String) {
        if (line.startsWith("PROTECTFD:")) {
            // Older style: just protect the fd that came with this message.
            val fd = pollFd()
            listener.onNeedOk("PROTECTFD", "", fd)
            return
        }
        if (!line.startsWith(">")) return
        val colon = line.indexOf(':')
        if (colon < 0) return
        val cmd = line.substring(1, colon)
        val arg = line.substring(colon + 1)
        when (cmd) {
            "INFO" -> Unit
            "LOG" -> Unit
            "HOLD" -> listener.onHold(arg.substringAfterLast(':', "0").trim().toIntOrNull() ?: 0)
            "BYTECOUNT" -> {
                val p = arg.split(',')
                if (p.size >= 2) listener.onByteCount(p[0].toLongOrNull() ?: 0, p[1].toLongOrNull() ?: 0)
            }
            "STATE" -> {
                // >STATE:1700000000,CONNECTED,SUCCESS,10.211.1.10,219.100.37.1,443,,
                val p = arg.split(',')
                listener.onState(p.getOrElse(1) { "" }, p.getOrElse(2) { "" }, p.getOrElse(3) { "" }, p.getOrElse(4) { "" })
            }
            "PASSWORD" -> handlePassword(arg)
            "NEED-OK" -> handleNeedOk(arg)
            "FATAL" -> listener.onFatal(arg)
            else -> VpnController.log("Management: $line")
        }
    }

    private fun handlePassword(arg: String) {
        // Need 'Auth' username/password   |   Verification Failed: 'Auth'
        val q1 = arg.indexOf('\'')
        val q2 = arg.indexOf('\'', q1 + 1)
        if (q1 < 0 || q2 < 0) return
        val type = arg.substring(q1 + 1, q2)
        if (arg.startsWith("Verification Failed")) {
            listener.onAuthFailed(arg)
            return
        }
        val creds = listener.onPassword(type)
        if (creds == null) {
            listener.onAuthFailed("No login saved for this server")
            return
        }
        if (arg.contains("username")) send("username '$type' ${escape(creds.first)}\n")
        send("password '$type' ${escape(creds.second)}\n")
    }

    private fun handleNeedOk(arg: String) {
        // Need 'IFCONFIG' confirmation MSG:10.211.1.10 255.255.255.0 1500 subnet
        val q1 = arg.indexOf('\'')
        val q2 = arg.indexOf('\'', q1 + 1)
        if (q1 < 0 || q2 < 0) return
        val type = arg.substring(q1 + 1, q2)
        val msg = arg.substringAfter("MSG:", "")
        val fd = if (type == "PROTECTFD") pollFd() else null
        val reply = listener.onNeedOk(type, msg, fd)
        val cmd = "needok '$type' ${reply.status}\n"
        val sendFd = reply.sendFd
        if (sendFd != null) {
            synchronized(writeLock) {
                val s = socket ?: return
                try {
                    s.setFileDescriptorsForSend(arrayOf(sendFd.fileDescriptor))
                    s.outputStream.write(cmd.toByteArray())
                    s.outputStream.flush()
                } finally {
                    s.setFileDescriptorsForSend(null)
                    if (!reply.keepFd) runCatching { sendFd.close() }
                }
            }
        } else {
            send(cmd)
        }
    }

    private fun pollFd(): FileDescriptor? = synchronized(pendingFds) { pendingFds.pollFirst() }

    private fun closePendingFds() {
        synchronized(pendingFds) {
            while (pendingFds.isNotEmpty()) runCatching { Os.close(pendingFds.pollFirst()) }
        }
    }

    fun send(cmd: String): Boolean = synchronized(writeLock) {
        val s = socket ?: return false
        try {
            s.outputStream.write(cmd.toByteArray())
            s.outputStream.flush()
            true
        } catch (_: IOException) {
            false
        }
    }

    fun releaseHold() {
        send("state on\n")
        send("bytecount 2\n")
        send("hold release\n")
    }

    fun close() {
        closed = true
        if (socket == null) {
            // Wake up a blocked accept() so the thread can exit.
            runCatching {
                LocalSocket().apply {
                    connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
                    close()
                }
            }
        }
        runCatching { socket?.shutdownInput() }
        runCatching { socket?.close() }
        runCatching { server?.close() }
        runCatching { bindSocket?.close() }
        File(socketPath).delete()
    }

    companion object {
        fun escape(s: String): String {
            if (s.isEmpty()) return "\"\""
            val needs = s.any { it.isWhitespace() || it == '"' || it == '\\' || it == '\'' || it == '#' }
            if (!needs) return s
            return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }
    }
}
