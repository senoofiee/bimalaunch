package com.ren42377.bimalaunch.security

import java.security.MessageDigest

/**
 * Cryptographic utilities used to compute APK signature digests for the CBT WebView bridge.
 */
object CryptoUtils {

    /**
     * Computes a lowercase hexadecimal SHA-256 digest without byte separators.
     */
    fun sha256Hex(input: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
