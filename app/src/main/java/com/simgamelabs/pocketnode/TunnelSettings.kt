package com.simgamelabs.pocketnode

import java.net.URI

/**
 * Accepts only a bare HTTPS origin for a user-owned public hostname.
 * No credentials, path, query, fragment, custom port, IP literal, or localhost.
 */
internal fun normalizePublicOrigin(value: String): String {
    val raw = value.trim()
    if (raw.isEmpty()) return ""
    val uri = try { URI(raw) } catch (_: Exception) {
        throw IllegalArgumentException("Enter a valid origin such as https://cloud.example.com")
    }
    val host = uri.host?.lowercase()
        ?: throw IllegalArgumentException("The HTTPS domain must include a valid hostname.")
    require(uri.scheme.equals("https", ignoreCase = true)) { "Public access requires https://." }
    require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
        "Do not include credentials, query strings, or fragments in the domain."
    }
    require(uri.path.isNullOrEmpty() || uri.path == "/") { "Enter only the domain, without a path." }
    require(uri.port == -1 || uri.port == 443) { "Use the standard HTTPS port (443)." }
    require(host.contains('.') && host != "localhost" && !host.matches(Regex("[0-9.]+"))) {
        "Use a DNS hostname, not localhost or an IP address."
    }
    return "https://$host"
}
