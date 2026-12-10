package com.hangowler.nativebeta

import java.io.File
import java.security.MessageDigest

internal fun isValidSha256(value: String): Boolean =
    value.matches(Regex("^[a-f0-9]{64}$"))

/** Hashes from disk with bounded memory; large attachments are never loaded into a byte array. */
internal fun sha256FileMatches(file: File, expected: String): Boolean {
    if (!isValidSha256(expected) || !file.isFile) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered(64 * 1024).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) digest.update(buffer, 0, count)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    return MessageDigest.isEqual(
        actual.toByteArray(Charsets.US_ASCII),
        expected.toByteArray(Charsets.US_ASCII)
    )
}
