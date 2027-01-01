package com.simgamelabs.pocketnode

import android.content.Context
import android.net.Uri
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** HTTP origin for LAN use; a configured exact HTTPS origin may be served through a trusted tunnel. */
class PocketNodeHttpServer(
    private val context: Context,
    private val credentials: NodeCredentials,
    private val treeUri: Uri,
    port: Int = 8080,
    publicOrigin: String? = null
) : NanoHTTPD("0.0.0.0", port) {
    private data class Session(val username: String, val expiresAt: Long)
    private data class Attempt(var failures: Int = 0, var blockedUntil: Long = 0)
    private val sessions = ConcurrentHashMap<String, Session>()
    private val attempts = ConcurrentHashMap<String, Attempt>()
    private val uploads = ConcurrentHashMap<String, File>()
    private val random = SecureRandom()
    private val gateway get() = FolderGateway(context, treeUri)
    private val sessionDuration = TimeUnit.MINUTES.toMillis(30)
    private val uploadPrefs get() = context.getSharedPreferences("pocketnode_uploads", Context.MODE_PRIVATE)
    private val publicOriginUri: URI? = publicOrigin?.takeIf { it.isNotBlank() }?.let { URI(normalizePublicOrigin(it)) }

    override fun serve(s: IHTTPSession): Response {
        val rawHost = s.headers["host"]
        if (!isAllowedHost(rawHost)) return error(Response.Status.BAD_REQUEST, "Use the configured phone address or public hostname")
        val origin = s.headers["origin"]
        if (origin != null && !isAllowedOrigin(origin, rawHost)) {
            return error(Response.Status.FORBIDDEN, "Cross-origin request rejected")
        }
        if (s.uri == "/" || s.uri == "/index.html") {
            if (s.method != Method.GET) return error(Response.Status.METHOD_NOT_ALLOWED, "Method not allowed")
            val html = context.assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html).also {
                it.addHeader("Cache-Control", "no-store")
                it.addHeader("Content-Security-Policy", "default-src 'self'; connect-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'")
                it.addHeader("X-Content-Type-Options", "nosniff")
                it.addHeader("X-Frame-Options", "DENY")
            }
        }
        if (s.method == Method.OPTIONS) return error(Response.Status.METHOD_NOT_ALLOWED, "Cross-origin requests are not supported")
        if (s.uri == "/api/health" && s.method == Method.GET) return json(Response.Status.OK, JSONObject().put("ok", true).put("authConfigured", credentials.isConfigured()))
        if (s.uri == "/api/login" && s.method == Method.POST) return login(s)
        if (s.uri == "/api/logout" && s.method == Method.POST) { token(s)?.let(sessions::remove); return json(Response.Status.OK, JSONObject().put("ok", true)) }
        val user = authenticated(s) ?: return error(Response.Status.UNAUTHORIZED, "Authentication required")
        return try {
            when {
                s.uri == "/api/me" && s.method == Method.GET -> json(Response.Status.OK, JSONObject().put("username", user.username))
                s.uri == "/api/files" && s.method == Method.GET -> {
                    val parent = s.parameters["parent"]?.firstOrNull() ?: gateway.rootId()
                    json(Response.Status.OK, JSONObject().put("rootId", gateway.rootId()).put("items", gateway.list(parent)))
                }
                s.uri == "/api/folders" && s.method == Method.POST -> { val b = body(s); json(Response.Status.CREATED, JSONObject().put("id", gateway.createFolder(b.optString("parent", gateway.rootId()), b.getString("name")))) }
                s.uri == "/api/rename" && s.method == Method.POST -> { val b = body(s); json(Response.Status.OK, JSONObject().put("id", gateway.rename(b.getString("id"), b.getString("name")))) }
                s.uri == "/api/move" && s.method == Method.POST -> { val b = body(s); json(Response.Status.OK, JSONObject().put("id", gateway.move(b.getString("id"), b.getString("destinationParent")))) }
                s.uri == "/api/delete" && s.method == Method.POST -> { gateway.delete(body(s).getString("id")); json(Response.Status.OK, JSONObject().put("ok", true)) }
                s.uri == "/api/download" && s.method == Method.GET -> download(s)
                s.uri == "/api/upload/start" && s.method == Method.POST -> startUpload(s)
                s.uri == "/api/upload/chunk" && s.method == Method.POST -> uploadChunk(s)
                s.uri == "/api/upload/finish" && s.method == Method.POST -> finishUpload(s)
                s.uri == "/api/upload/cancel" && s.method == Method.POST -> cancelUpload(s)
                else -> error(Response.Status.NOT_FOUND, "Not found")
            }
        } catch (e: Exception) { error(Response.Status.BAD_REQUEST, e.message ?: "Request failed") }
    }

    private fun isAllowedOriginHost(host: String?): Boolean {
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

    private fun hostOnly(rawHost: String?): String? {
        val value = rawHost?.trim()?.lowercase() ?: return null
        if (value.isEmpty() || value.contains('@') || value.contains('/') || value.contains('\\')) return null
        return value.substringBefore(':').takeIf { it.isNotBlank() }
    }

    private fun isAllowedHost(rawHost: String?): Boolean {
        val host = hostOnly(rawHost) ?: return false
        if (publicOriginUri?.host?.equals(host, ignoreCase = true) == true) {
            val raw = rawHost?.trim() ?: return false
            val explicitPort = raw.substringAfterLast(':', "").toIntOrNull()
            return !raw.contains(':') || explicitPort == 443
        }
        return isAllowedOriginHost(host)
    }

    private fun isAllowedOrigin(origin: String, rawHost: String?): Boolean {
        val uri = try { URI(origin) } catch (_: Exception) { return false }
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            !(uri.path.isNullOrEmpty() || uri.path == "/")) return false

        val requestHost = hostOnly(rawHost) ?: return false
        val publicUri = publicOriginUri
        if (publicUri != null &&
            uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.equals(publicUri.host, ignoreCase = true) == true &&
            (uri.port == -1 || uri.port == 443) &&
            requestHost.equals(publicUri.host, ignoreCase = true)) return true

        if (!uri.scheme.equals("http", ignoreCase = true) ||
            !uri.host.equals(requestHost, ignoreCase = true)) return false
        val requestPort = rawHost?.substringAfterLast(':', "80")?.toIntOrNull() ?: 80
        val originPort = if (uri.port == -1) 80 else uri.port
        return requestPort == originPort
    }

    private fun isPublicRequest(rawHost: String?): Boolean =
        publicOriginUri?.host?.equals(hostOnly(rawHost), ignoreCase = true) == true

    private fun login(s: IHTTPSession): Response {
        val ip = s.remoteIpAddress ?: "unknown"
        val a = attempts.computeIfAbsent(ip) { Attempt() }
        synchronized(a) {
            val now = System.currentTimeMillis()
            if (a.blockedUntil > now) return error(Response.Status.TOO_MANY_REQUESTS, "Too many attempts; wait five minutes")
            val b = try { body(s) } catch (_: Exception) { return error(Response.Status.BAD_REQUEST, "Invalid login request") }
            val username = b.optString("username")
            if (!credentials.verify(username, b.optString("password").toCharArray())) {
                a.failures++
                if (a.failures >= 5) { a.failures = 0; a.blockedUntil = now + TimeUnit.MINUTES.toMillis(5) }
                return error(Response.Status.UNAUTHORIZED, "Invalid username or password")
            }
            a.failures = 0; a.blockedUntil = 0
            val key = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            sessions[key] = Session(username, now + sessionDuration)
            val secure = if (isPublicRequest(s.headers["host"])) "; Secure" else ""
            return json(Response.Status.OK, JSONObject().put("username", username).put("expiresIn", sessionDuration)).also {
                it.addHeader("Set-Cookie", "pocketnode_session=$key; HttpOnly; SameSite=Strict; Path=/; Max-Age=1800$secure")
            }
        }
    }

    private fun authenticated(s: IHTTPSession): Session? {
        val key = token(s) ?: return null
        val found = sessions[key] ?: return null
        if (found.expiresAt < System.currentTimeMillis()) { sessions.remove(key); return null }
        val refreshed = found.copy(expiresAt = System.currentTimeMillis() + sessionDuration)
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

    private fun download(s: IHTTPSession): Response {
        val id = s.parameters["id"]?.firstOrNull() ?: error("Missing file id")
        val input = gateway.open(id)
        return newChunkedResponse(Response.Status.OK, "application/octet-stream", input).also {
            it.addHeader("Cache-Control", "no-store")
            it.addHeader("Content-Disposition", "attachment")
            it.addHeader("X-Content-Type-Options", "nosniff")
        }
    }

    private fun startUpload(s: IHTTPSession): Response {
        val b = body(s); val name = b.getString("name"); val size = b.optLong("size", -1)
        require(size in 0..(8L * 1024 * 1024 * 1024)) { "Maximum upload size is 8 GiB" }
        require(name.isNotBlank() && name.length <= 180 && !name.contains('/') && !name.contains('\\')) { "Invalid filename" }
        val id = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        uploads[id] = File(context.cacheDir, "pn-upload-$id.part")
        uploadPrefs.edit().putString(id, JSONObject().put("name", name).put("parent", b.optString("parent", gateway.rootId())).put("size", size).toString()).apply()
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
        require(file.length() + chunk.length() <= 8L * 1024 * 1024 * 1024) { "Upload too large" }
        FileInputStream(chunk).use { input -> FileOutputStream(file, true).use { output -> input.copyTo(output, 65536) } }
        uploads[id] = file
        return json(Response.Status.OK, JSONObject().put("received", file.length()))
    }

    private fun finishUpload(s: IHTTPSession): Response {
        val id = body(s).getString("uploadId"); require(id.matches(Regex("[a-f0-9]{32}")))
        val meta = JSONObject(uploadPrefs.getString(id, null) ?: error("Unknown upload"))
        val file = uploads[id] ?: File(context.cacheDir, "pn-upload-$id.part")
        val expected = meta.getLong("size")
        require(file.length() == expected) { "Upload incomplete: ${file.length()} / $expected bytes" }
        val (_, output) = gateway.createFile(meta.getString("parent"), meta.getString("name"), "application/octet-stream")
        FileInputStream(file).use { input -> output.use { input.copyTo(it, 65536) } }
        file.delete(); uploads.remove(id); uploadPrefs.edit().remove(id).apply()
        return json(Response.Status.CREATED, JSONObject().put("ok", true).put("size", expected))
    }

    private fun cancelUpload(s: IHTTPSession): Response {
        val id = body(s).getString("uploadId"); require(id.matches(Regex("[a-f0-9]{32}")))
        uploads.remove(id)?.delete(); uploadPrefs.edit().remove(id).apply()
        return json(Response.Status.OK, JSONObject().put("ok", true))
    }

    private fun json(status: Response.Status, data: JSONObject) = newFixedLengthResponse(status, "application/json; charset=utf-8", data.toString()).also {
        it.addHeader("Cache-Control", "no-store")
        it.addHeader("X-Content-Type-Options", "nosniff")
        it.addHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")
    }

    private fun error(status: Response.Status, message: String) = json(status, JSONObject().put("error", message))
    override fun stop() { sessions.clear(); uploads.values.forEach { it.delete() }; uploads.clear(); super.stop() }
}
