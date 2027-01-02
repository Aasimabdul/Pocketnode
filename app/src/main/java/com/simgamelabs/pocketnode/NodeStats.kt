package com.simgamelabs.pocketnode

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** Process-wide numbers shown on the phone and in the web dashboard. */
object NodeStats {
    @Volatile var startedAt = 0L
    @Volatile var tunnel = TunnelStatus()
    val bytesSent = AtomicLong()
    val bytesReceived = AtomicLong()

    fun reset() {
        startedAt = System.currentTimeMillis()
        bytesSent.set(0)
        bytesReceived.set(0)
    }

    fun network(context: Context): String {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
    }
}

/** A small rolling record of security-relevant events. No passwords, tokens or file contents. */
class AuditLog(context: Context) {
    private val file = File(context.filesDir, "audit.log")

    fun add(event: String, ip: String) = synchronized(LOCK) {
        runCatching {
            file.appendText("${System.currentTimeMillis()}\t${ip.take(45)}\t${event.replace('\n', ' ').replace('\t', ' ').take(200)}\n")
            if (file.length() > 64 * 1024) file.writeText(file.readLines().takeLast(200).joinToString("\n", postfix = "\n"))
        }
        Unit
    }

    /** Newest first: time, ip, event. */
    fun recent(limit: Int = 50): List<Triple<Long, String, String>> = synchronized(LOCK) {
        runCatching {
            file.readLines().takeLast(limit).reversed().mapNotNull {
                val p = it.split('\t')
                if (p.size == 3) Triple(p[0].toLong(), p[1], p[2]) else null
            }
        }.getOrDefault(emptyList())
    }

    private companion object { val LOCK = Any() }
}
