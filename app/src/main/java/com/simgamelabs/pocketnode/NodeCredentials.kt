package com.simgamelabs.pocketnode

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class NodeCredentials(context: Context) {
    private val prefs = context.getSharedPreferences("pocketnode_auth", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    @Synchronized fun isConfigured(): Boolean =
        prefs.contains("username") && prefs.contains("salt") && prefs.contains("password_hash")

    @Synchronized fun username(): String? = prefs.getString("username", null)

    @Synchronized fun configure(username: String, password: CharArray) {
        require(username.matches(Regex("[A-Za-z0-9_.-]{3,32}"))) { "Username must be 3–32 safe characters." }
        require(password.size >= 12) { "Password must be at least 12 characters." }
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = derive(password, salt)
        prefs.edit()
            .putString("username", username)
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("password_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
        password.fill(Char.MIN_VALUE)
    }

    @Synchronized fun verify(username: String, password: CharArray): Boolean {
        val saved = prefs.getString("username", null)
        val salt = prefs.getString("salt", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        val expected = prefs.getString("password_hash", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        if (saved == null || salt == null || expected == null) {
            password.fill(Char.MIN_VALUE)
            return false
        }
        val actual = derive(password, salt)
        password.fill(Char.MIN_VALUE)
        return username == saved && MessageDigest.isEqual(expected, actual)
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, 210000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
