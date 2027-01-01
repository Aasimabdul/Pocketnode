package com.simgamelabs.pocketnode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class HttpSecurityTest {
    private val publicOrigin = URI("https://cloud.example.com")

    @Test
    fun allowsPrivateLanAndConfiguredPublicHost() {
        assertTrue(HttpSecurity.isAllowedHost("localhost:8080", null))
        assertTrue(HttpSecurity.isAllowedHost("192.168.1.25:8080", null))
        assertTrue(HttpSecurity.isAllowedHost("10.0.0.4:8080", null))
        assertTrue(HttpSecurity.isAllowedHost("100.64.10.2:8080", null))
        assertTrue(HttpSecurity.isAllowedHost("cloud.example.com", publicOrigin))
        assertTrue(HttpSecurity.isAllowedHost("cloud.example.com:443", publicOrigin))
    }

    @Test
    fun rejectsUnconfiguredPublicHostAndWeirdPorts() {
        assertFalse(HttpSecurity.isAllowedHost("evil.example.com", publicOrigin))
        assertFalse(HttpSecurity.isAllowedHost("cloud.example.com:8080", publicOrigin))
        assertFalse(HttpSecurity.isAllowedHost("8.8.8.8:8080", publicOrigin))
        assertFalse(HttpSecurity.isAllowedHost("user@192.168.1.2:8080", publicOrigin))
        assertFalse(HttpSecurity.isAllowedHost("192.168.1.2:99999", publicOrigin))
        assertFalse(HttpSecurity.isAllowedHost("", publicOrigin))
    }

    @Test
    fun validatesSameOriginForLanAndHttpsTunnel() {
        assertTrue(HttpSecurity.isAllowedOrigin("http://192.168.1.25:8080", "192.168.1.25:8080", publicOrigin))
        assertTrue(HttpSecurity.isAllowedOrigin("https://cloud.example.com", "cloud.example.com", publicOrigin))
        assertTrue(HttpSecurity.isAllowedOrigin("https://cloud.example.com:443", "cloud.example.com", publicOrigin))

        assertFalse(HttpSecurity.isAllowedOrigin("http://cloud.example.com", "cloud.example.com", publicOrigin))
        assertFalse(HttpSecurity.isAllowedOrigin("https://evil.example.com", "cloud.example.com", publicOrigin))
        assertFalse(HttpSecurity.isAllowedOrigin("https://cloud.example.com/path", "cloud.example.com", publicOrigin))
        assertFalse(HttpSecurity.isAllowedOrigin("http://192.168.1.25:9999", "192.168.1.25:8080", publicOrigin))
        assertFalse(HttpSecurity.isAllowedOrigin("not-a-uri", "192.168.1.25:8080", publicOrigin))
    }

    @Test
    fun detectsPublicRequestsOnlyForConfiguredHost() {
        assertTrue(HttpSecurity.isPublicRequest("cloud.example.com", publicOrigin))
        assertTrue(HttpSecurity.isPublicRequest("CLOUD.EXAMPLE.COM:443", publicOrigin))
        assertFalse(HttpSecurity.isPublicRequest("192.168.1.25:8080", publicOrigin))
        assertFalse(HttpSecurity.isPublicRequest("cloud.example.com", null))
    }

    @Test
    fun validatesFilenamesStrictly() {
        assertTrue(HttpSecurity.isSafeFilename("photo 01.jpg"))
        assertTrue(HttpSecurity.isSafeFilename("தமிழ்.pdf"))
        assertFalse(HttpSecurity.isSafeFilename(""))
        assertFalse(HttpSecurity.isSafeFilename("."))
        assertFalse(HttpSecurity.isSafeFilename(".."))
        assertFalse(HttpSecurity.isSafeFilename("a/b.txt"))
        assertFalse(HttpSecurity.isSafeFilename("a\\b.txt"))
        assertFalse(HttpSecurity.isSafeFilename("bad\nname.txt"))
        assertFalse(HttpSecurity.isSafeFilename("x".repeat(181)))
    }

    @Test
    fun sanitizesContentDispositionHeader() {
        val header = HttpSecurity.contentDisposition("my \"report\"\r\nfinal.pdf", inline = false)
        assertTrue(header.startsWith("attachment; filename=\""))
        assertFalse(header.contains("\r"))
        assertFalse(header.contains("\n"))
        assertTrue(header.contains("filename*=UTF-8''"))

        val inline = HttpSecurity.contentDisposition("cat.png", inline = true)
        assertTrue(inline.startsWith("inline; "))
    }

    @Test
    fun blocksActiveContentFromInlinePreview() {
        assertEquals("image/png", HttpSecurity.safePreviewMimeType("photo.png", "application/octet-stream"))
        assertEquals("video/mp4", HttpSecurity.safePreviewMimeType("clip.mp4", "video/mp4"))
        assertEquals("text/plain", HttpSecurity.safePreviewMimeType("notes.md", null))
        assertEquals("application/pdf", HttpSecurity.safePreviewMimeType("doc.pdf", "application/pdf"))

        assertNull(HttpSecurity.safePreviewMimeType("page.html", "text/html"))
        assertNull(HttpSecurity.safePreviewMimeType("xss.svg", "image/svg+xml"))
        assertNull(HttpSecurity.safePreviewMimeType("evil.js", "text/javascript"))
        assertNull(HttpSecurity.safePreviewMimeType("data.xml", "application/xml"))
        assertNull(HttpSecurity.safePreviewMimeType("archive.zip", "application/zip"))
    }

    @Test
    fun parsesSingleByteRangesSafely() {
        assertEquals(0L..99L, HttpSecurity.parseSingleByteRange("bytes=0-99", 1000))
        assertEquals(500L..999L, HttpSecurity.parseSingleByteRange("bytes=500-", 1000))
        assertEquals(900L..999L, HttpSecurity.parseSingleByteRange("bytes=-100", 1000))
        assertEquals(0L..999L, HttpSecurity.parseSingleByteRange("bytes=0-5000", 1000))

        assertNull(HttpSecurity.parseSingleByteRange(null, 1000))
        assertNull(HttpSecurity.parseSingleByteRange("items=0-10", 1000))
        assertNull(HttpSecurity.parseSingleByteRange("bytes=0-1, 2-3", 1000))
        assertNull(HttpSecurity.parseSingleByteRange("bytes=50-10", 1000))
        assertNull(HttpSecurity.parseSingleByteRange("bytes=1000-1200", 1000))
        assertNull(HttpSecurity.parseSingleByteRange("bytes=-0", 1000))
        assertNull(HttpSecurity.parseSingleByteRange("bytes=0-10", 0))
    }
}
