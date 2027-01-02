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
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Serves the dashboard and file API. LAN browsers connect directly over HTTP. Internet browsers
 * arrive through the VPS tunnel on loopback, marked with the pairing secret that only the
 * gateway knows; those requests are treated as HTTPS requests for the VPS address.
 */
class PocketNodeHttpServer(
    private val context: Context,
    private val credentials: NodeCredentials,
    private val treeUri: Uri,
    port: Int = 8080,
    private val pairing: () -> PairingCode? = { null }
) : NanoHTTPD("0.0.0.0", port) {
    private data class Session(val username: String, val expiresAt: Long, val createdAt: Long, val csrf: String)
    private data class Attempt(var failures: Int = 0, var blockedUntil: Long = 0, var lastSeen: Long = 0)
    private data class Client(val ip: String, val remote: Boolean)

    private val sessions = ConcurrentHashMap<String, Session>()
    private val accountAttempts = ConcurrentHashMap<String, Attempt>()
    private val ipAttempts = ConcurrentHashMap<String, Attempt>()
    private val uploads = ConcurrentHashMap<String, File>()
    private val random = SecureRandom()
    private val gateway get() = FolderGateway(context, treeUri)
    private val audit = AuditLog(context)
    private val sessionDuration = TimeUnit.MINUTES.toMillis(30)
    private val sessionLimit = TimeUnit.HOURS.toMillis(12)
    private val maxUploadBytes = 8L * 1024 * 1024 * 1024
    private val uploadPrefs get() = context.getSharedPreferences("pocketnode_uploads", Context.MODE_PRIVATE)

    init {
        cleanupStaleUploads()
    }

    /** Null means the request claims to come from the gateway but cannot prove it. */
    private fun client(s: IHTTPSession): Client? {
        val mark = s.headers["x-pn-tunnel"] ?: return Client(s.remoteIpAddress ?: "unknown", false)
        val code = pairing() ?: return null
        val local = s.remoteIpAddress == "127.0.0.1" || s.remoteIpAddress == "::1"
        if (!local || !MessageDigest.isEqual(mark.toByteArray(), code.secret.toByteArray())) return null
        return Client(s.headers["x-real-ip"]?.take(45) ?: "unknown", true)
    }

    private fun randomHex(bytes: Int) = ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    private fun cookie(value: String, maxAge: Int, remote: Boolean) =
        "pocketnode_session=$value; HttpOnly; SameSite=Strict; Path=/; Max-Age=$maxAge" + if (remote) "; Secure" else ""

    override fun serve(s: IHTTPSession): Response {
        val rawHost = s.headers["host"]
        val client = client(s) ?: return error(Response.Status.FORBIDDEN, "Invalid gateway request")
        val origin = s.headers["origin"]
        if (client.remote) {
            val host = pairing()?.host
            if (rawHost?.removeSuffix(":443") != host) return error(Response.Status.BAD_REQUEST, "Open PocketNode with the VPS address")
            if (origin != null && origin != "https://$host") return error(Response.Status.FORBIDDEN, "Cross-origin request rejected")
        } else {
            if (!HttpSecurity.isAllowedHost(rawHost, null)) return error(Response.Status.BAD_REQUEST, "Use the phone IP address shown in PocketNode")
            if (origin != null && !HttpSecurity.isAllowedOrigin(origin, rawHost, null)) return error(Response.Status.FORBIDDEN, "Cross-origin request rejected")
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
                    .put("version", VERSION)
                    .put("authConfigured", credentials.isConfigured())
                    .put("mode", if (client.remote) "https" else "lan")
            )
        }
        if (s.uri == "/api/login" && s.method == Method.POST) return login(s, client)
        if (s.uri == "/api/logout" && s.method == Method.POST) {
            token(s)?.let(sessions::remove)
            return json(Response.Status.OK, JSONObject().put("ok", true)).also {
                it.addHeader("Set-Cookie", cookie("", 0, client.remote))
            }
        }
        val user = authenticated(s) ?: return error(Response.Status.UNAUTHORIZED, "Authentication required")
        // Cookie-authenticated changes also need the token only our own page can read.
        val viaCookie = s.headers["authorization"] == null
        if (viaCookie && s.method != Method.GET && s.method != Method.HEAD && s.headers["x-csrf-token"] != user.csrf) {
            return error(Response.Status.FORBIDDEN, "Missing or invalid CSRF token. Reload the page.")
        }
        return try {
            when {
                s.uri == "/api/me" && s.method == Method.GET -> json(Response.Status.OK, JSONObject().put("username", user.username).put("csrfToken", user.csrf))
                s.uri == "/api/audit" && s.method == Method.GET -> auditEvents()
                s.uri == "/api/info" && s.method == Method.GET -> serverInfo(client, user.username)
                s.uri == "/api/sessions/revoke" && s.method == Method.POST -> {
                    val count = sessions.size
                    sessions.clear()
                    audit.add("Signed out all sessions", client.ip)
                    json(Response.Status.OK, JSONObject().put("ok", true).put("revoked", count)).also {
                        it.addHeader("Set-Cookie", cookie("", 0, client.remote))
                    }
                }
                s.uri == "/api/files" && s.method == Method.GET -> {
                    val parent = s.parameters["parent"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: gateway.rootId()
                    json(Response.Status.OK, JSONObject().put("rootId", gateway.rootId()).put("parentId", parent).put("items", gateway.list(parent)))
                }
                s.uri == "/api/folders" && s.method == Method.POST -> {
                    val b = body(s)
                    val parent = b.optString("parent").ifBlank { gateway.rootId() }
                    val id = gateway.createFolder(parent, b.getString("name"))
                    audit.add("Created folder ${b.getString("name")}", client.ip)
                    json(Response.Status.CREATED, JSONObject().put("id", id))
                }
                s.uri == "/api/rename" && s.method == Method.POST -> {
                    val b = body(s)
                    val id = gateway.rename(b.getString("id"), b.getString("name"))
                    audit.add("Renamed an item to ${b.getString("name")}", client.ip)
                    json(Response.Status.OK, JSONObject().put("id", id))
                }
                s.uri == "/api/move" && s.method == Method.POST -> {
                    val b = body(s)
                    val sourceParent = b.optString("sourceParent").takeIf { it.isNotBlank() }
                    val id = gateway.move(b.getString("id"), b.getString("destinationParent"), sourceParent)
                    audit.add("Moved an item", client.ip)
                    json(Response.Status.OK, JSONObject().put("id", id))
                }
                s.uri == "/api/delete" && s.method == Method.POST -> {
                    val id = body(s).getString("id")
                    val name = gateway.metadata(id)?.name ?: "item"
                    gateway.delete(id)
                    audit.add("Deleted $name", client.ip)
                    json(Response.Status.OK, JSONObject().put("ok", true))
                }
                s.uri == "/api/download" && s.method == Method.GET -> serveFile(s, inline = false).also {
                    if (s.headers["range"] == null) audit.add("Downloaded a file", client.ip)
                }
                s.uri == "/api/preview" && s.method == Method.GET -> serveFile(s, inline = true)
                s.uri == "/api/upload/start" && s.method == Method.POST -> startUpload(s)
                s.uri == "/api/upload/chunk" && s.method == Method.POST -> uploadChunk(s)
                s.uri == "/api/upload/finish" && s.method == Method.POST -> finishUpload(s).also { audit.add("Uploaded a file", client.ip) }
                s.uri == "/api/upload/cancel" && s.method == Method.POST -> cancelUpload(s)
                else -> error(Response.Status.NOT_FOUND, "Not found")
            }
        } catch (e: IllegalArgumentException) {
            error(Response.Status.BAD_REQUEST, e.message ?: "Invalid request")
        } catch (e: Exception) {
            error(Response.Status.BAD_REQUEST, e.message ?: "Request failed")
        }
    }

    private fun serverInfo(client: Client, username: String): Response {
        val (freeBytes, totalBytes) = try {
            val stats = StatFs(context.filesDir.absolutePath)
            stats.availableBytes to stats.totalBytes
        } catch (_: Exception) {
            -1L to -1L
        }
        val tunnel = NodeStats.tunnel
        val publicUrl = pairing()?.publicUrl.orEmpty()
        return json(
            Response.Status.OK,
            JSONObject()
                .put("username", username)
                .put("version", VERSION)
                .put("mode", if (client.remote) "https" else "lan")
                .put("publicOrigin", publicUrl)
                .put("rootId", gateway.rootId())
                .put("freeBytes", freeBytes)
                .put("totalBytes", totalBytes)
                .put("activeSessions", sessions.size)
                .put("uptimeMs", System.currentTimeMillis() - NodeStats.startedAt)
                .put("network", NodeStats.network(context))
                .put("bytesSent", NodeStats.bytesSent.get())
                .put("bytesReceived", NodeStats.bytesReceived.get())
                .put("yourIp", client.ip)
                .put("tunnel", JSONObject()
                    .put("paired", publicUrl.isNotEmpty())
                    .put("state", tunnel.state.name)
                    .put("connectedSince", tunnel.connectedSince)
                    .put("reconnects", tunnel.reconnects)
                    .put("lastError", tunnel.lastError ?: ""))
        )
    }

    private fun auditEvents(): Response {
        val events = org.json.JSONArray()
        audit.recent().forEach { (time, ip, event) -> events.put(JSONObject().put("time", time).put("ip", ip).put("event", event)) }
        return json(Response.Status.OK, JSONObject().put("events", events))
    }

    private fun login(s: IHTTPSession, client: Client): Response {
        val ip = client.ip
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
                audit.add("Failed sign-in", ip)
                return error(Response.Status.UNAUTHORIZED, "Invalid username or password")
            }
            acctState.failures = 0
            acctState.blockedUntil = 0
            synchronized(ipState) {
                ipState.failures = 0
                ipState.blockedUntil = 0
            }
            val key = randomHex(32)
            val csrf = randomHex(32)
            sessions[key] = Session(username, now + sessionDuration, now, csrf)
            audit.add("Signed in", ip)
            return json(Response.Status.OK, JSONObject().put("username", username).put("expiresIn", sessionDuration).put("csrfToken", csrf)).also {
                it.addHeader("Set-Cookie", cookie(key, (sessionLimit / 1000).toInt(), client.remote))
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
        if (found.expiresAt < now || now - found.createdAt > sessionLimit) {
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
        NodeStats.bytesReceived.addAndGet(chunk.length())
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

    companion object {
        const val VERSION = "0.5.0"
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
            if (n > 0) {
                remaining -= n
                NodeStats.bytesSent.addAndGet(n.toLong())
            }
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
