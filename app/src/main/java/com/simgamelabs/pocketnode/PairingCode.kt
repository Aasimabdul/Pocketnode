package com.simgamelabs.pocketnode

import java.net.URI

/** What `pocketnode-gateway pair` prints: pocketnode://IP:PORT?id=..&key=..&fp=.. */
data class PairingCode(
    val host: String,
    val port: Int,
    val deviceId: String,
    val secret: String,
    val fingerprint: String
) {
    /** The address to open in a browser. */
    val publicUrl: String get() = "https://$host"

    override fun toString() = "PairingCode($host:$port)" // never print the secret

    companion object {
        fun parse(raw: String): PairingCode {
            val message = "That is not a PocketNode pairing code."
            val uri = try { URI(raw.trim()) } catch (_: Exception) { throw IllegalArgumentException(message) }
            require(uri.scheme == "pocketnode") { message }
            val host = requireNotNull(uri.host) { message }.lowercase()
            require(host.matches(Regex("[a-z0-9.-]{1,253}"))) { message }
            require(uri.port in 1..65535) { message }
            val query = uri.rawQuery.orEmpty().split("&").associate {
                it.substringBefore("=") to it.substringAfter("=", "")
            }
            val id = query["id"].orEmpty()
            val key = query["key"].orEmpty()
            val fp = query["fp"].orEmpty().lowercase()
            require(id.matches(Regex("[a-f0-9]{16}"))) { message }
            require(key.matches(Regex("[a-f0-9]{64}"))) { message }
            require(fp.matches(Regex("[a-f0-9]{64}"))) { message }
            return PairingCode(host, uri.port, id, key, fp)
        }
    }
}
