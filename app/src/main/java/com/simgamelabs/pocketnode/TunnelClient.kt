package com.simgamelabs.pocketnode

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

enum class TunnelState { OFF, CONNECTING, ONLINE, RETRYING }

data class TunnelStatus(
    val state: TunnelState = TunnelState.OFF,
    val connectedSince: Long = 0,
    val reconnects: Int = 0,
    val lastError: String? = null
)

/**
 * Keeps one outbound TLS control connection to the VPS and opens a data connection for each
 * request the gateway asks for, piping it to the local web server. No inbound port is needed,
 * so it works behind CGNAT and on mobile data. Plain JVM code so it can be tested off-device.
 */
class TunnelClient(
    private val pairing: PairingCode,
    private val localPort: Int,
    private val onStatus: (TunnelStatus) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var control: Socket? = null
    @Volatile var status = TunnelStatus()
        private set

    private val monitor = Object()
    private var wakeNow = false
    private val slots = Semaphore(48)
    private val workers = Executors.newCachedThreadPool()
    private val open = java.util.Collections.synchronizedSet(mutableSetOf<Socket>())

    private val sslContext: SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(PinnedTrust(pairing.fingerprint)), null)
    }

    fun start() {
        if (running) return
        running = true
        thread(name = "pocketnode-tunnel") { loop() }
    }

    fun stop() {
        running = false
        runCatching { control?.close() }
        synchronized(open) { open.toList() }.forEach { runCatching { it.close() } }
        workers.shutdownNow()
        reconnectNow()
        update(TunnelStatus(TunnelState.OFF))
    }

    /** Call when the phone changes network: drop the old socket and retry at once. */
    fun reconnectNow() {
        runCatching { control?.close() }
        synchronized(monitor) { wakeNow = true; monitor.notifyAll() }
    }

    private fun update(next: TunnelStatus) {
        status = next
        onStatus(next)
    }

    private fun loop() {
        var backoff = 1_000L
        var reconnects = 0
        var error: String? = null
        while (running) {
            update(TunnelStatus(TunnelState.CONNECTING, 0, reconnects, error))
            try {
                val socket = connect()
                control = socket
                socket.use {
                    hello(socket, "PNT1 CONTROL ${pairing.deviceId} ${pairing.secret}")
                    // The gateway pings every 20 seconds, so silence means the link is gone.
                    socket.soTimeout = 60_000
                    backoff = 1_000L
                    update(TunnelStatus(TunnelState.ONLINE, System.currentTimeMillis(), reconnects))
                    while (running) {
                        val line = readLine(socket.getInputStream())
                        if (line == "PING") send(socket.getOutputStream(), "PONG")
                        else if (line.startsWith("OPEN ")) openData(line.removePrefix("OPEN "))
                    }
                }
                error = "Connection closed"
            } catch (e: Exception) {
                error = describe(e)
            }
            control = null
            if (!running) break
            reconnects++
            update(TunnelStatus(TunnelState.RETRYING, 0, reconnects, error))
            synchronized(monitor) {
                if (!wakeNow) monitor.wait(backoff)
                wakeNow = false
            }
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
        update(TunnelStatus(TunnelState.OFF))
    }

    private fun describe(e: Exception): String = when {
        e is javax.net.ssl.SSLException -> "TLS check failed. Pair again with a new code from the VPS."
        e is Rejected -> "The VPS rejected this pairing. Create a new pairing code."
        e is java.net.ConnectException -> "Cannot reach the VPS. Check that the gateway runs and port ${pairing.port} is open."
        e is java.net.SocketTimeoutException -> "The VPS did not answer in time."
        e is java.net.UnknownHostException -> "No internet connection."
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun connect(): SSLSocket {
        val raw = Socket()
        raw.connect(InetSocketAddress(pairing.host, pairing.port), 15_000)
        val tls = sslContext.socketFactory.createSocket(raw, pairing.host, pairing.port, true) as SSLSocket
        tls.soTimeout = 15_000
        tls.tcpNoDelay = true
        tls.startHandshake()
        return tls
    }

    private fun hello(socket: Socket, line: String) {
        send(socket.getOutputStream(), line)
        if (readLine(socket.getInputStream()) != "OK") throw Rejected()
    }

    private fun openData(connId: String) {
        if (!connId.matches(Regex("[a-f0-9]{1,64}")) || !slots.tryAcquire()) return
        workers.execute {
            var remote: Socket? = null
            var local: Socket? = null
            try {
                remote = connect().also { open.add(it) }
                hello(remote, "PNT1 DATA ${pairing.deviceId} ${pairing.secret} $connId")
                remote.soTimeout = 15 * 60_000
                local = Socket("127.0.0.1", localPort).also { open.add(it) }
                val source = remote
                val target = local
                val upstream = thread(name = "pocketnode-pipe") { pipe(source.getInputStream(), target) ; runCatching { source.close() } }
                pipe(target.getInputStream(), source)
                runCatching { source.close() }
                runCatching { target.close() }
                upstream.join(5_000)
            } catch (_: Exception) {
                // The gateway reports the failed request to the browser.
            } finally {
                listOfNotNull(remote, local).forEach { open.remove(it); runCatching { it.close() } }
                slots.release()
            }
        }
    }

    /** Copies until either side ends, then closes the destination. */
    private fun pipe(from: InputStream, to: Socket) {
        try {
            val buffer = ByteArray(32 * 1024)
            val out = to.getOutputStream()
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                out.flush()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { to.close() }
        }
    }

    private fun send(out: OutputStream, line: String) {
        out.write("$line\n".toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    // One byte at a time: whatever follows the newline belongs to the proxied request.
    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (line.length < 512) {
            val b = input.read()
            if (b < 0) throw java.io.EOFException("Connection closed by the VPS")
            if (b == '\n'.code) return line.toString().trimEnd('\r')
            line.append(b.toChar())
        }
        throw java.io.IOException("Unexpected reply from the VPS")
    }

    private class Rejected : Exception()

    /** Trusts exactly the certificate named in the pairing code, nothing else. */
    private class PinnedTrust(private val fingerprint: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("Not supported")

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
            val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                .joinToString("") { "%02x".format(it) }
            if (actual != fingerprint) throw CertificateException("Certificate does not match the pairing code")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
