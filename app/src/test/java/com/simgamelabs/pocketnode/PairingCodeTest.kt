package com.simgamelabs.pocketnode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingCodeTest {
    private val id = "0123456789abcdef"
    private val key = "a".repeat(64)
    private val fp = "b".repeat(64)

    @Test
    fun parsesGatewayOutput() {
        val code = PairingCode.parse("  pocketnode://203.0.113.5:8443?id=$id&key=$key&fp=$fp\n")
        assertEquals("203.0.113.5", code.host)
        assertEquals(8443, code.port)
        assertEquals(id, code.deviceId)
        assertEquals("https://203.0.113.5", code.publicUrl)
        assertFalse(code.toString().contains(key))
    }

    @Test
    fun rejectsIncompleteOrForeignCodes() {
        listOf(
            "", "https://203.0.113.5", "pocketnode://203.0.113.5?id=$id&key=$key&fp=$fp",
            "pocketnode://203.0.113.5:8443?id=$id&key=short&fp=$fp",
            "pocketnode://203.0.113.5:8443?id=$id&key=$key"
        ).forEach { raw -> assertThrows(IllegalArgumentException::class.java) { PairingCode.parse(raw) } }
    }
}
