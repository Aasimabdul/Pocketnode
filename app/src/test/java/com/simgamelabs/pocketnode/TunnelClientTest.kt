package com.simgamelabs.pocketnode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread

/** Runs the real Kotlin client against the real Go gateway. Needs POCKETNODE_GATEWAY=<binary>. */
class TunnelClientTest {
    private val binary = System.getenv("POCKETNODE_GATEWAY").orEmpty()

    private fun freePort() = ServerSocket(0).use { it.localPort }

    /** Answers every request with a fixed body, one request per connection. */
    private fun localServer(): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    socket.use {
                        val reader = it.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        val body = "x".repeat(200_000)
                        it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                        it.getOutputStream().flush()
                    }
                }
            }
        }
        return server
    }

    private fun await(what: String, condition: () -> Boolean) {
        repeat(200) { if (condition()) return; Thread.sleep(50) }
        throw AssertionError("Timed out waiting for $what")
    }

    @Test
    fun servesRequestsThroughRealGatewayAndReconnects() {
        assumeTrue("gateway binary not provided", binary.isNotEmpty())
        val data = File.createTempFile("pocketnode", "").apply { delete(); mkdirs() }
        val tunnelPort = freePort()
        val webPort = freePort()
        val adminPort = freePort()
        val pairOutput = ProcessBuilder(binary, "pair", "-data", data.path, "-public-host", "127.0.0.1", "-tunnel-port", "$tunnelPort")
            .start().inputStream.bufferedReader().readText()
        val code = PairingCode.parse(pairOutput.lines().first { it.startsWith("pocketnode://") })
        fun startGateway() = ProcessBuilder(
            binary, "serve", "-data", data.path, "-tunnel-port", "$tunnelPort",
            "-http", "127.0.0.1:$webPort", "-admin", "127.0.0.1:$adminPort"
        ).redirectErrorStream(true).redirectOutput(File(data, "gateway.log")).start()

        val local = localServer()
        var gateway = startGateway()
        val client = TunnelClient(code, local.localPort) {}
        try {
            client.start()
            fun fetch(): Int {
                val connection = URL("http://127.0.0.1:$webPort/file").openConnection() as HttpURLConnection
                return if (connection.responseCode == 200) connection.inputStream.readBytes().size else -connection.responseCode
            }
            await("first connection") { client.status.state == TunnelState.ONLINE }
            repeat(5) { assertEquals(200_000, fetch()) }

            gateway.destroy(); gateway.waitFor()
            await("disconnect") { client.status.state != TunnelState.ONLINE }
            gateway = startGateway()
            await("reconnect") { client.status.state == TunnelState.ONLINE }
            assertEquals(200_000, fetch())
            assertTrue(client.status.reconnects >= 0)
        } finally {
            client.stop()
            gateway.destroy()
            local.close()
            data.deleteRecursively()
        }
    }

    @Test
    fun refusesAGatewayWithTheWrongCertificate() {
        assumeTrue("gateway binary not provided", binary.isNotEmpty())
        val data = File.createTempFile("pocketnode", "").apply { delete(); mkdirs() }
        val tunnelPort = freePort()
        val pairOutput = ProcessBuilder(binary, "pair", "-data", data.path, "-public-host", "127.0.0.1", "-tunnel-port", "$tunnelPort")
            .start().inputStream.bufferedReader().readText()
        val code = PairingCode.parse(pairOutput.lines().first { it.startsWith("pocketnode://") })
        val gateway = ProcessBuilder(
            binary, "serve", "-data", data.path, "-tunnel-port", "$tunnelPort",
            "-http", "127.0.0.1:${freePort()}", "-admin", "127.0.0.1:${freePort()}"
        ).redirectErrorStream(true).redirectOutput(File(data, "gateway.log")).start()
        val client = TunnelClient(code.copy(fingerprint = "0".repeat(64)), 1) {}
        try {
            client.start()
            await("TLS failure") { client.status.lastError?.contains("TLS") == true }
        } finally {
            client.stop()
            gateway.destroy()
            data.deleteRecursively()
        }
    }
}
