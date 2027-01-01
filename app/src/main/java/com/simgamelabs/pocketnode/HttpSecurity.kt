package com.simgamelabs.pocketnode

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure JVM HTTP, origin, filename, range, and preview security helpers.
 * Kept free of Android framework types so every rule is unit-tested in CI.
 */
internal object HttpSecurity {
    private val SAFE_PREVIEW_MIMES = setOf(
        "image/png",
        "image/jpeg",
        "image/gif",
        "image/webp",
        "video/mp4",
        "video/webm",
        "audio/mpeg",
        "audio/mp4",
        "audio/ogg",
        "audio/wav",
        "audio/x-wav",
        "text/plain",
        "application/pdf"
    )

    private val EXTENSION_PREVIEW_MIMES = mapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "webm" to "video/webm",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "wav" to "audio/wav",
        "txt" to "text/plain",
        "md" to "text/plain",
        "log" to "text/plain",
        "csv" to "text/plain",
        "json" to "text/plain",
        "pdf" to "application/pdf"
    )

    fun hostOnly(rawHost: String?): String? {
        val value = rawHost?.trim()?.lowercase() ?: return null
        if (value.isEmpty() || value.contains('@') || value.contains('/') || value.contains('\\')) return null
        if (value.startsWith('[')) return null
        return value.substringBefore(':').takeIf { it.isNotBlank() }
    }

    fun isAllowedOriginHost(host: String?, publicOriginUri: URI?): Boolean {
        if (host.isNullOrBlank()) return false
        val normalized = host.lowercase()
        if (publicOriginUri?.host?.equals(normalized, ignoreCase = true) == true) return true
        if (normalized == "localhost") return true
        if (!normalized.all { it.isDigit() || it == '.' } || normalized.count { it == '.' } != 3) return false
        val octets = normalized.split(".").map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 10 || octets[0] == 127 ||
            (octets[0] == 192 && octets[1] == 168) ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 169 && octets[1] == 254) ||
            (octets[0] == 100 && octets[1] in 64..127)
    }

    fun isAllowedHost(rawHost: String?, publicOriginUri: URI?): Boolean {
        val host = hostOnly(rawHost) ?: return false
        val raw = rawHost?.trim() ?: return false
        if (publicOriginUri?.host?.equals(host, ignoreCase = true) == true) {
            if (!raw.contains(':')) return true
            val explicitPort = raw.substringAfterLast(':', "").toIntOrNull()
            return explicitPort == 443
        }
        if (raw.contains(':')) {
            val portPart = raw.substringAfterLast(':', "")
            val port = portPart.toIntOrNull() ?: return false
            if (port !in 1..65535) return false
        }
        return isAllowedOriginHost(host, publicOriginUri)
    }

    fun isAllowedOrigin(origin: String, rawHost: String?, publicOriginUri: URI?): Boolean {
        val uri = try { URI(origin) } catch (_: Exception) { return false }
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            !(uri.path.isNullOrEmpty() || uri.path == "/")) return false

        val requestHost = hostOnly(rawHost) ?: return false
        if (publicOriginUri != null &&
            uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.equals(publicOriginUri.host, ignoreCase = true) == true &&
            (uri.port == -1 || uri.port == 443) &&
            requestHost.equals(publicOriginUri.host, ignoreCase = true)) {
            return true
        }

        if (!uri.scheme.equals("http", ignoreCase = true) ||
            !uri.host.equals(requestHost, ignoreCase = true)) return false
        val requestPort = if (rawHost?.contains(':') == true) {
            rawHost.substringAfterLast(':', "").toIntOrNull() ?: return false
        } else {
            80
        }
        val originPort = if (uri.port == -1) 80 else uri.port
        return requestPort == originPort
    }

    fun isPublicRequest(rawHost: String?, publicOriginUri: URI?): Boolean =
        publicOriginUri?.host?.equals(hostOnly(rawHost), ignoreCase = true) == true

    fun isSafeFilename(name: String): Boolean {
        if (name.isBlank() || name.length > 180) return false
        if (name == "." || name == "..") return false
        if (name.contains('/') || name.contains('\\')) return false
        if (name.any { it.code < 32 || it.code == 127 }) return false
        return true
    }

    /**
     * Builds a safe RFC 5987 Content-Disposition header value without header-injection characters.
     */
    fun contentDisposition(name: String, inline: Boolean = false): String {
        val type = if (inline) "inline" else "attachment"
        val cleaned = name
            .replace(Regex("[\\r\\n\\u0000-\\u001F\\u007F/\\\\]"), "_")
            .trim()
            .ifEmpty { "download" }
            .take(180)
        val asciiFallback = cleaned
            .replace(Regex("[^A-Za-z0-9._()\\- ]"), "_")
            .replace('"', '_')
            .trim()
            .ifEmpty { "download" }
        val encoded = URLEncoder.encode(cleaned, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "$type; filename=\"$asciiFallback\"; filename*=UTF-8''$encoded"
    }

    /**
     * Returns an allowlisted MIME type safe for inline preview, or null if the file must be downloaded.
     * Deliberately excludes HTML, SVG, XML, and JavaScript to prevent stored XSS.
     */
    fun safePreviewMimeType(name: String, declaredMime: String?): String? {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "html" || ext == "htm" || ext == "svg" || ext == "xhtml" || ext == "xml" || ext == "js" || ext == "mjs") {
            return null
        }
        val normalized = declaredMime?.substringBefore(';')?.trim()?.lowercase()
        if (normalized != null && normalized in SAFE_PREVIEW_MIMES) {
            return if (normalized == "audio/x-wav") "audio/wav" else normalized
        }
        return EXTENSION_PREVIEW_MIMES[ext]
    }

    /**
     * Parses a single HTTP byte range header (e.g. "bytes=0-1023", "bytes=100-", "bytes=-500").
     * Returns null if header is missing, multi-range, malformed, or unsatisfiable.
     */
    fun parseSingleByteRange(rangeHeader: String?, totalSize: Long): LongRange? {
        if (rangeHeader.isNullOrBlank() || totalSize <= 0) return null
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val spec = trimmed.substring(6).trim()
        if (spec.isEmpty() || spec.contains(',')) return null
        val dash = spec.indexOf('-')
        if (dash < 0) return null

        val startPart = spec.substring(0, dash).trim()
        val endPart = spec.substring(dash + 1).trim()
        return when {
            startPart.isEmpty() && endPart.isEmpty() -> null
            startPart.isEmpty() -> {
                val suffix = endPart.toLongOrNull() ?: return null
                if (suffix <= 0) return null
                val start = (totalSize - suffix).coerceAtLeast(0L)
                start until totalSize
            }
            endPart.isEmpty() -> {
                val start = startPart.toLongOrNull() ?: return null
                if (start < 0 || start >= totalSize) return null
                start until totalSize
            }
            else -> {
                val start = startPart.toLongOrNull() ?: return null
                val end = endPart.toLongOrNull() ?: return null
                if (start < 0 || end < start || start >= totalSize) return null
                start..end.coerceAtMost(totalSize - 1L)
            }
        }
    }
}
