package com.hangowler.nativebeta

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentIntegrityTest {
    @Test
    fun matchesKnownSha256WithoutLoadingTheFileIntoMemory() {
        val file = File.createTempFile("hangowler-attachment-", ".bin")
        try {
            file.writeText("hello", Charsets.UTF_8)
            assertTrue(sha256FileMatches(file, "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsWrongOrMalformedChecksums() {
        val file = File.createTempFile("hangowler-attachment-", ".bin")
        try {
            file.writeText("hello", Charsets.UTF_8)
            assertFalse(sha256FileMatches(file, "0000000000000000000000000000000000000000000000000000000000000000"))
            assertFalse(sha256FileMatches(file, "not-a-sha256"))
        } finally {
            file.delete()
        }
    }
}
