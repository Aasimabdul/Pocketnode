package com.simgamelabs.pocketnode

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * HTTP origin for LAN use; when a bare HTTPS origin is configured, serves that exact hostname
 * through a trusted HTTPS tunnel with Secure cookies and strict Host/Origin validation.
 */
class PocketNodeHttpServer(
    private val context: Context,
    private val credentials: NodeCredentials,
    private val treeUri: Uri,
    port: Int = 8080,
    publicOrigin: String? = null
) : NanoHTTPD("0.0.0.0", port) {
    private data class Session(val username: String, val expiresAt: Long)
    private data class Attempt(var failures: Int = 0, var blockedUntil: Long = 0, var lastSeen: Long = 0)

    private val sessions = ConcurrentHashMap<String, Session>()
    private val accountAttempts = ConcurrentHashMap<String, Attempt>()
    private val ipAttempts = ConcurrentHashMap<String, Attempt>()
    private val uploads = ConcurrentHashMap<String, File>()
    private val random = SecureRandom()
    private val gateway get() = FolderGateway(context, treeUri)
    private val sessionDuration = TimeUnit.MINUTES.toMillis(30)
    private val maxUploadBytes = 8L * 1024 * 1024 * 1024
    private val uploadPrefs get() = context.getSharedPreferences("pocketnode_uploads", Context.MODE_PRIVATE)
    private val publicOriginValue: String = publicOrigin?.takeIf { it.isNotBlank() }?.let(::normalizePublicOrigin) ?: ""
    private val publicOriginUri: URI? = publicOriginValue.takeIf { it.isNotBlank() }?.let(::URI)

    init {
        cleanupStaleUploads()
    }

    override fun serve(s: IHTTPSession): Response {
        val rawHost = s.headers["host"]
        if (!HttpSecurity.isAllowedHost(rawHost, publicOriginUri)) {
            return error(Response.Status.BAD_REQUEST, "Use the configured phone address or public hostname")
        }
        val origin = s.headers["origin"]
        if (origin != null && !HttpSecurity.isAllowedOrigin(origin, rawHost, publicOriginUri)) {
            return error(Response.Status.FORBIDDEN, "Cross-origin request rejected")
        }
        val fetchSite = s.headers["sec-fetch-site"]?.lowercase()
        if (s.method != Method.GET && s.method != Method.HEAD && fetchSite == "cross-site") {
            return error(Response.Status.FORBIDDEN, "Cross-site request rejected")
        }
        if (s.method == Method.OPTIONS) {
            return error(Response.Status.METHOD_NOT_ALLOWED, "Cross-origin requests are not supported")
        }
        if (s.uri == "/" || s.uri == "/index.html") {
            if (s.method != Method.GET) return error(Response.Status.METHOD_NOT_ALLOWED, "Method not allowed")
            val html = context.assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html).also {
                it.addHeader("Cache-Control", "no-store")
                it.addHeader(
                    "Content-Security-Policy",
                    "default-src 'self'; connect-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; " +
                        "frame-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; " +
                        "base-uri 'none'; frame-ancestors 'none'"
                )
                it.addHeader("X-Content-Type-Options", "nosniff")
                it.addHeader("X-Frame-Options", "DENY")
                it.addHeader("Referrer-Policy", "no-referrer")
            }
        }
        if (s.uri == "/favicon.svg" && s.method == Method.GET) {
            val svg = try {
                context.assets.open("pocketnode-icon.svg").bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (_: Exception) {
                return error(Response.Status.NOT_FOUND, "Not found")
            }
            return newFixedLengthResponse(Response.Status.OK, "image/svg+xml; charset=utf-8", svg).also {
                it.addHeader("Cache-Control", "public, max-age=86400")
                it.addHeader("X-Content-Type-Options", "nosniff")
                it.addHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")
            }
        }
        if (s.uri == "/api/health" && s.method == Method.GET) {
            return json(
                Response.Status.OK,
                JSONObject()
                    .put("ok", true)
                    .put("version", "0.4.0")
                    .put("authConfigured", credentials.isConfigured())
                    .put("mode", if (HttpSecurity.isPublicRequest(rawHost, publicOriginUri)) "https" else "lan")
            )
        }
        if (s.uri == "/api/login" && s.method == Method.POST) return login(s)
        if (s.uri == "/api/logout" && s.method == Method.POST) {
            token(s)?.let(sessions::remove)
            val secure = if (HttpSecurity.isPublicRequest(rawHost, publicOriginUri)) "; Secure" else ""
            return json(Response.Status.OK, JSONObject().put("ok", true)).also {
                it.addHeader("Set-Cookie", "pocketnode_session=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0$secure")
            }
        }
        val user = authenticated(s) ?: return error(Response.Status.UNAUTHORIZED, "Authentication required")
        return try {
            when {
                s.uri == "/api/me" && s.method == Method.GET -> json(Response.Status.OK, JSONObject().put("username", user.username))
                s.uri == "/api/info" && s.method == Method.GET -> serverInfo(rawHost, user.username)
                s.uri == "/api/sessions/revoke" && s.method == Method.POST -> {
                    val count = sessions.size
                    sessions.clear()
                    val secure = if (HttpSecurity.isPublicRequest(rawHost, publicOriginUri)) "; Secure" else ""
                    json(Response.Status.OK, JSONObject().put("ok", true).put("revoked", count)).also {
                        it.addHeader("Set-Cookie", "pocketnode_session=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0$secure")
                    }
                }
                s.uri == "/api/files" && s.method == Method.GET -> {
                    val parent = s.parameters["parent"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: gateway.rootId()
                    json(Response.Status.OK, JSONObject().put("rootId", gateway.rootId()).put("parentId", parent).put("items", gateway.list(parent)))
                }
                s.uri == "/api/folders" && s.method == Method.POST -> {
                    val b = body(s)
                    val parent = b.optString("parent").ifBlank { gateway.rootId() }
                    json(Response.Status.CREATED, JSONObject().put("id", gateway.createFolder(parent, b.getString("name"))))
                }
                s.uri == "/api/rename" && s.method == Method.POST -> {
                    val b = body(s)
                    json(Response.Status.OK, JSONObject().put("id", gateway.rename(b.getString("id"), b.getString("name"))))
                }
                s.uri == "/api/move" && s.method == Method.POST -> {
                    val b = body(s)
                    val sourceParent = b.optString("sourceParent").takeIf { it.isNotBlank() }
                    json(Response.Status.OK, JSONObject().put("id", gateway.move(b.getString("id"), b.getString("destinationParent"), sourceParent)))
                }
                s.uri == "/api/delete" && s.method == Method.POST -> {
                    gateway.delete(body(s).getString("id"))
                    json(Response.Status.OK, JSONObject().put("ok", true))
                }
                s.uri == "/api/download" && s.method == Method.GET -> serveFile(s, inline = false)
                s.uri == "/api/preview" && s.method == Method.GET -> serveFile(s, inline = true)
                s.uri == "/api/upload/start" && s.method == Method.POST -> startUpload(s)
                s.uri == "/api/upload/chunk" && s.method == Method.POST -> uploadChunk(s)
                s.uri == "/api/upload/finish" && s.method == Method.POST -> finishUpload(s)
                s.uri == "/api/upload/cancel" && s.method == Method.POST -> cancelUpload(s)
                else -> error(Response.Status.NOT_FOUND, "Not found")
            }
        } catch (e: IllegalArgumentException) {
            error(Response.Status.BAD_REQUEST, e.message ?: "Invalid request")
        } catch (e: Exception) {
            error(Response.Status.BAD_REQUEST, e.message ?: "Request failed")
        }
    }

    private fun serverInfo(rawHost: String?, username: String): Response {
        val (freeBytes, totalBytes) = try {
            val stats = StatFs(context.filesDir.absolutePath)
            stats.availableBytes to stats.totalBytes
        } catch (_: Exception) {
            -1L to -1L
        }
        val mode = if (HttpSecurity.isPublicRequest(rawHost, publicOriginUri)) "https" else "lan"
        return json(
            Response.Status.OK,
            JSONObject()
                .put("username", username)
                .put("version", "0.4.0")
                .put("mode", mode)
                .put("publicOrigin", publicOriginValue)
                .put("rootId", gateway.rootId())
                .put("freeBytes", freeBytes)
                .put("totalBytes", totalBytes)
                .put("activeSessions", sessions.size)
        )
    }

    private fun login(s: IHTTPSession): Response {
        val ip = s.remoteIpAddress ?: "unknown"
        val now = System.currentTimeMillis()
        pruneAttempts(now)

        val ipState = ipAttempts.computeIfAbsent(ip) { Attempt(lastSeen = now) }
        synchronized(ipState) {
            ipState.lastSeen = now
            if (ipState.blockedUntil > now) {
                return error(Response.Status.TOO_MANY_REQUESTS, "Too many attempts; wait five minutes")
            }
        }

        val b = try { body(s) } catch (_: Exception) { return error(Response.Status.BAD_REQUEST, "Invalid login request") }
        val username = b.optString("username").trim().take(64)
        val acctKey = "$ip|$username"
        val acctState = accountAttempts.computeIfAbsent(acctKey) { Attempt(lastSeen = now) }

        synchronized(acctState) {
            acctState.lastSeen = now
            if (acctState.blockedUntil > now) {
                return error(Response.Status.TOO_MANY_REQUESTS, "Too many attempts; wait five minutes")
            }
            if (!credentials.verify(username, b.optString("password").toCharArray())) {
                acctState.failures++
                if (acctState.failures >= 5) {
                    acctState.failures = 0
                    acctState.blockedUntil = now + TimeUnit.MINUTES.toMillis(5)
                }
                synchronized(ipState) {
                    ipState.failures++
                    if (ipState.failures >= 20) {
                        ipState.failures = 0
                        ipState.blockedUntil = now + TimeUnit.MINUTES.toMillis(5)
                    }
                }
                return error(Response.Status.UNAUTHORIZED, "Invalid username or password")
            }
            acctState.failures = 0
            acctState.blockedUntil = 0
            synchronized(ipState) {
                ipState.failures = 0
                ipState.blockedUntil = 0
            }
            val key = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            sessions[key] = Session(username, now + sessionDuration)
            val secure = if (HttpSecurity.isPublicRequest(s.headers["host"], publicOriginUri)) "; Secure" else ""
            return json(Response.Status.OK, JSONObject().put("username", username).put("expiresIn", sessionDuration)).also {
                it.addHeader("Set-Cookie", "pocketnode_session=$key; HttpOnly; SameSite=Strict; Path=/; Max-Age=1800$secure")
            }
        }
    }

    private fun pruneAttempts(now: Long) {
        if (accountAttempts.size < 256 && ipAttempts.size < 256) return
        val cutoff = now - TimeUnit.MINUTES.toMillis(15)
        accountAttempts.entries.removeIf { it.value.lastSeen < cutoff && it.value.blockedUntil < now }
        ipAttempts.entries.removeIf { it.value.lastSeen < cutoff && it.value.blockedUntil < now }
    }

    private fun authenticated(s: IHTTPSession): Session? {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { it.value.expiresAt < now }
        val key = token(s) ?: return null
        val found = sessions[key] ?: return null
        if (found.expiresAt < now) {
            sessions.remove(key)
            return null
        }
        val refreshed = found.copy(expiresAt = now + sessionDuration)
        sessions[key] = refreshed
        return refreshed
    }

    private fun token(s: IHTTPSession): String? {
        s.headers["authorization"]?.takeIf { it.startsWith("Bearer ", true) }?.substringAfter(' ')
            ?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }?.let { return it }
        return s.cookies.read("pocketnode_session")?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
    }

    private fun body(s: IHTTPSession): JSONObject {
        val files = HashMap<String, String>()
        s.parseBody(files)
        val raw = files["postData"] ?: "{}"
        require(raw.length <= 65536) { "Request too large" }
        return JSONObject(raw)
    }

    private fun serveFile(s: IHTTPSession, inline: Boolean): Response {
        val id = s.parameters["id"]?.firstOrNull() ?: error("Missing file id")
        val meta = gateway.metadata(id)
        if (meta != null && meta.directory) {
            return error(Response.Status.BAD_REQUEST, "Cannot download a folder")
        }
        val name = meta?.name ?: "download"
        val declaredMime = meta?.mimeType
        val mimeType = if (inline) {
            HttpSecurity.safePreviewMimeType(name, declaredMime)
                ?: return error(Response.Status.BAD_REQUEST, "Inline preview is not supported for this file type")
        } else {
            "application/octet-stream"
        }

        val pfd = gateway.openDescriptor(id)
        val totalSize = when {
            pfd != null && pfd.statSize >= 0L -> pfd.statSize
            meta != null && meta.size >= 0L -> meta.size
            else -> -1L
        }
        val rangeHeader = s.headers["range"]
        if (pfd != null && totalSize > 0L) {
            if (!rangeHeader.isNullOrBlank()) {
                val range = HttpSecurity.parseSingleByteRange(rangeHeader, totalSize)
                if (range == null) {
                    pfd.close()
                    return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain; charset=utf-8", "Range not satisfiable").also {
                        it.addHeader("Content-Range", "bytes */$totalSize")
                        it.addHeader("Cache-Control", "no-store")
                    }
                }
                val start = range.first
                val length = (range.last - range.first) + 1L
                val stream = DescriptorRangeInputStream(pfd, start, length)
                return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mimeType, stream, length).also {
                    it.addHeader("Accept-Ranges", "bytes")
                    it.addHeader("Content-Range", "bytes $start-${range.last}/$totalSize")
                    applyFileHeaders(it, name, inline)
                }
            }
            val stream = DescriptorRangeInputStream(pfd, 0L, totalSize)
            return newFixedLengthResponse(Response.Status.OK, mimeType, stream, totalSize).also {
                it.addHeader("Accept-Ranges", "bytes")
                applyFileHeaders(it, name, inline)
            }
        }
        pfd?.close()
        val input = gateway.open(id)
        return newChunkedResponse(Response.Status.OK, mimeType, input).also {
            applyFileHeaders(it, name, inline)
        }
    }

    private fun applyFileHeaders(res: Response, name: String, inline: Boolean) {
        res.addHeader("Cache-Control", "no-store")
        res.addHeader("Content-Disposition", HttpSecurity.contentDisposition(name, inline))
        res.addHeader("X-Content-Type-Options", "nosniff")
        res.addHeader("Referrer-Policy", "no-referrer")
        res.addHeader("Content-Security-Policy", "default-src 'none'; sandbox")
    }

    private fun startUpload(s: IHTTPSession): Response {
        val b = body(s)
        val name = b.getString("name").trim()
        val size = b.optLong("size", -1)
        val parent = b.optString("parent").ifBlank { gateway.rootId() }
        require(size in 0..maxUploadBytes) { "Maximum upload size is 8 GiB" }
        require(HttpSecurity.isSafeFilename(name)) { "Invalid filename" }
        // Verify destination folder belongs to selected tree before allocating a temp file.
        gateway.verifyId(parent)
        val usable = context.cacheDir.usableSpace
        if (usable > 0 && size + (16L * 1024 * 1024) > usable) {
            throw IllegalArgumentException("Not enough free space on phone for this upload")
        }
        val id = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        uploads[id] = File(context.cacheDir, "pn-upload-$id.part")
        uploadPrefs.edit().putString(
            id,
            JSONObject()
                .put("name", name)
                .put("parent", parent)
                .put("size", size)
                .put("createdAt", System.currentTimeMillis())
                .toString()
        ).apply()
        return json(Response.Status.CREATED, JSONObject().put("uploadId", id).put("chunkBytes", 1048576))
    }

    private fun uploadChunk(s: IHTTPSession): Response {
        val id = s.headers["x-upload-id"] ?: s.parameters["uploadId"]?.firstOrNull() ?: error("Missing upload id")
        require(id.matches(Regex("[a-f0-9]{32}"))) { "Invalid upload id" }
        val meta = JSONObject(uploadPrefs.getString(id, null) ?: error("Unknown upload"))
        val file = uploads[id] ?: File(context.cacheDir, "pn-upload-$id.part")
        val tmp = HashMap<String, String>()
        s.parseBody(tmp)
        val path = tmp["chunk"] ?: tmp["content"] ?: error("Missing chunk body")
        val chunk = File(path)
        require(file.length() + chunk.length() <= meta.getLong("size")) { "Chunk exceeds declared upload size" }
        require(file.length() + chunk.length() <= maxUploadBytes) { "Upload too large" }
        FileInputStream(chunk).use { input -> FileOutputStream(file, true).use { output -> input.copyTo(output, 65536) } }
        uploads[id] = file
        return json(Response.Status.OK, JSONObject().put("received", file.length()))
    }

    private fun finishUpload(s: IHTTPSession): Response {
        val id = body(s).getString("uploadId")
        require(id.matches(Regex("[a-f0-9]{32}"))) { "Invalid upload id" }
        val meta = JSONObject(uploadPrefs.getString(id, null) ?: error("Unknown upload"))
        val file = uploads[id] ?: File(context.cacheDir, "pn-upload-$id.part")
        val expected = meta.getLong("size")
        require(file.length() == expected) { "Upload incomplete: ${file.length()} / $expected bytes" }
        val (_, output) = gateway.createFile(meta.getString("parent"), meta.getString("name"), "application/octet-stream")
        try {
            if (expected > 0L) {
                FileInputStream(file).use { input -> output.use { input.copyTo(it, 65536) } }
            } else {
                output.close()
            }
        } finally {
            file.delete()
            uploads.remove(id)
            uploadPrefs.edit().remove(id).apply()
        }
        return json(Response.Status.CREATED, JSONObject().put("ok", true).put("size", expected))
    }

    private fun cancelUpload(s: IHTTPSession): Response {
        val id = body(s).getString("uploadId")
        require(id.matches(Regex("[a-f0-9]{32}"))) { "Invalid upload id" }
        val file = uploads.remove(id) ?: File(context.cacheDir, "pn-upload-$id.part")
        file.delete()
        uploadPrefs.edit().remove(id).apply()
        return json(Response.Status.OK, JSONObject().put("ok", true))
    }

    private fun cleanupStaleUploads() {
        try {
            context.cacheDir.listFiles { f -> f.name.startsWith("pn-upload-") && f.name.endsWith(".part") }
                ?.forEach { it.delete() }
            uploadPrefs.edit().clear().apply()
        } catch (_: Exception) {
        }
    }

    private fun json(status: Response.Status, data: JSONObject) = newFixedLengthResponse(status, "application/json; charset=utf-8", data.toString()).also {
        it.addHeader("Cache-Control", "no-store")
        it.addHeader("X-Content-Type-Options", "nosniff")
        it.addHeader("Referrer-Policy", "no-referrer")
        it.addHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")
    }

    private fun error(status: Response.Status, message: String) = json(status, JSONObject().put("error", message))

    override fun stop() {
        sessions.clear()
        accountAttempts.clear()
        ipAttempts.clear()
        uploads.values.forEach { it.delete() }
        uploads.clear()
        cleanupStaleUploads()
        super.stop()
    }

    private class DescriptorRangeInputStream(
        private val pfd: ParcelFileDescriptor,
        start: Long,
        private var remaining: Long
    ) : FilterInputStream(FileInputStream(pfd.fileDescriptor)) {
        init {
            if (start > 0L) {
                var skipped = 0L
                while (skipped < start) {
                    val n = super.skip(start - skipped)
                    if (n <= 0L) break
                    skipped += n
                }
            }
        }

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = super.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val maxRead = len.toLong().coerceAtMost(remaining).toInt()
            val n = super.read(b, off, maxRead)
            if (n > 0) remaining -= n
            return n
        }

        override fun close() {
            try {
                super.close()
            } finally {
                try { pfd.close() } catch (_: Exception) {}
            }
        }
    }
}
