package com.simgamelabs.pocketnode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TunnelSettingsTest {
    @Test
    fun normalizesHttpsOrigin() {
        assertEquals("https://cloud.example.com", normalizePublicOrigin(" https://Cloud.Example.com/ "))
    }

    @Test
    fun allowsClearingOptionalOrigin() {
        assertEquals("", normalizePublicOrigin("  "))
    }

    @Test
    fun rejectsPlainHttp() {
        assertThrows(IllegalArgumentException::class.java) {
            normalizePublicOrigin("http://cloud.example.com")
        }
    }

    @Test
    fun rejectsPaths() {
        assertThrows(IllegalArgumentException::class.java) {
            normalizePublicOrigin("https://cloud.example.com/files")
        }
    }

    @Test
    fun rejectsNonStandardPorts() {
        assertThrows(IllegalArgumentException::class.java) {
            normalizePublicOrigin("https://cloud.example.com:8443")
        }
    }

    @Test
    fun rejectsIpAddresses() {
        assertThrows(IllegalArgumentException::class.java) {
            normalizePublicOrigin("https://192.168.1.2")
        }
    }

    @Test
    fun rejectsCredentialsInOrigin() {
        assertThrows(IllegalArgumentException::class.java) {
            normalizePublicOrigin("https://user:password@cloud.example.com")
        }
    }
}
