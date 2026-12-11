package com.hangowler.nativebeta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class OrionUpdatePolicyTest {
    private val sha = "a".repeat(64)
    private fun manifest(
        code: String = "1300", name: String = "\"2.0.300\"", hash: String = "\"$sha\"", size: String = "1000"
    ) = """{"versionCode":$code,"versionName":$name,"sha256":$hash,"sizeBytes":$size,"releaseNotes":"Notes"}"""
    private fun release(code: Int = 1300, size: Long = 1000L, hash: String = sha, name: String = "2.0.300") =
        OrionRelease(code, name, hash, size, "n", "")

    @Test fun parsesValidManifestAndNormalizesHash() {
        val r = OrionPolicy.parseManifest(manifest(hash = "\"${sha.uppercase()}\""))
        assertEquals(1300, r.versionCode)
        assertEquals("2.0.300", r.versionName)
        assertEquals(sha, r.sha256)
        assertEquals(1000L, r.sizeBytes)
        assertEquals("Notes", r.releaseNotes)
    }

    @Test fun toleratesByteOrderMarkAndWhitespace() {
        assertEquals(1300, OrionPolicy.parseManifest("﻿  " + manifest() + "\n").versionCode)
    }

    @Test fun rejectsEveryMalformedManifestField() {
        val bad = listOf(
            manifest(code = "0"), manifest(code = "-5"), manifest(code = "\"abc\""),
            manifest(name = "\"  \""), manifest(hash = "\"abc\""), manifest(hash = "\"${"g".repeat(64)}\""),
            manifest(size = "0"), manifest(size = "-1"), manifest(size = "${OrionPolicy.MAX_APK_BYTES + 1}"),
            "not json", "", "[]"
        )
        for (text in bad) {
            try {
                OrionPolicy.parseManifest(text)
                fail("Accepted invalid manifest: $text")
            } catch (expected: OrionUpdateException) {
                assertFalse(expected.retryable)
            }
        }
    }

    @Test fun acceptsExactlyOneGibibyte() {
        assertEquals(OrionPolicy.MAX_APK_BYTES, OrionPolicy.parseManifest(manifest(size = "${OrionPolicy.MAX_APK_BYTES}")).sizeBytes)
    }

    @Test fun onlyStrictlyNewerVersionsAreInstallable() {
        assertTrue(OrionPolicy.isInstallable(release(1300), 1299))
        assertFalse(OrionPolicy.isInstallable(release(1300), 1300))
        assertFalse(OrionPolicy.isInstallable(release(1299), 1300))
        assertFalse(OrionPolicy.isInstallable(release(0), -1))
        assertFalse(OrionPolicy.isInstallable(release(size = 0), 1))
        assertFalse(OrionPolicy.isInstallable(release(hash = "xyz"), 1))
        assertFalse(OrionPolicy.isInstallable(release(name = " "), 1))
    }

    @Test fun wifiOnlyBlocksCellularAndMeteredNetworks() {
        assertTrue(OrionPolicy.allowedUnderWifiOnly(isWifi = true, isEthernet = false, isCellular = false, isMetered = false))
        assertTrue(OrionPolicy.allowedUnderWifiOnly(isWifi = false, isEthernet = true, isCellular = false, isMetered = false))
        assertTrue(OrionPolicy.allowedUnderWifiOnly(isWifi = true, isEthernet = false, isCellular = false, isMetered = true))
        assertTrue(OrionPolicy.allowedUnderWifiOnly(isWifi = false, isEthernet = false, isCellular = false, isMetered = false))
        assertFalse(OrionPolicy.allowedUnderWifiOnly(isWifi = false, isEthernet = false, isCellular = true, isMetered = true))
        assertFalse(OrionPolicy.allowedUnderWifiOnly(isWifi = true, isEthernet = false, isCellular = true, isMetered = false))
        assertFalse(OrionPolicy.allowedUnderWifiOnly(isWifi = false, isEthernet = false, isCellular = false, isMetered = true))
    }

    @Test fun snoozeCoversOnlyThatVersionAndExpires() {
        val r = release(1300)
        val now = 1_000_000L
        assertFalse(OrionPolicy.shouldNotify(1300, now + OrionPolicy.SNOOZE_MILLIS, r, now))
        assertTrue(OrionPolicy.shouldNotify(1300, now + OrionPolicy.SNOOZE_MILLIS, r, now + OrionPolicy.SNOOZE_MILLIS))
        assertTrue("a newer release must always notify", OrionPolicy.shouldNotify(1299, now + OrionPolicy.SNOOZE_MILLIS, r, now))
        assertTrue(OrionPolicy.shouldNotify(0, 0, r, now))
    }

    @Test fun backoffGrowsAndIsCapped() {
        assertEquals(1500L, OrionPolicy.backoffMillis(1))
        assertEquals(3000L, OrionPolicy.backoffMillis(2))
        assertEquals(6000L, OrionPolicy.backoffMillis(3))
        assertEquals(12_000L, OrionPolicy.backoffMillis(4))
        assertEquals(12_000L, OrionPolicy.backoffMillis(50))
        assertEquals(1500L, OrionPolicy.backoffMillis(0))
    }

    @Test fun networkFailuresAreRetryableAndIntegrityFailuresAreNot() {
        assertTrue(OrionPolicy.isRetryable(IOException("reset")))
        assertTrue(OrionPolicy.isRetryable(SocketTimeoutException()))
        assertTrue(OrionPolicy.isRetryable(OrionUpdateException("x", retryable = true)))
        assertFalse(OrionPolicy.isRetryable(OrionUpdateException("x")))
        assertFalse(OrionPolicy.isRetryable(SecurityException("signed with a different certificate")))
        assertFalse(OrionPolicy.isRetryable(IllegalStateException("x")))
    }

    @Test fun friendlyMessagesNeverLeakClassNamesOrStackText() {
        assertEquals("No internet connection. Connect and try again.", OrionPolicy.friendlyMessage(UnknownHostException("host")))
        assertEquals("The update server took too long to respond. Try again.", OrionPolicy.friendlyMessage(SocketTimeoutException("t")))
        assertEquals("The download was interrupted. Try again.", OrionPolicy.friendlyMessage(IOException("java.net.SocketException: Connection reset")))
        assertEquals("Could not update HangOwler.", OrionPolicy.friendlyMessage(RuntimeException("NullPointerException at Foo.kt:12")))
        assertEquals("custom", OrionPolicy.friendlyMessage(OrionUpdateException("custom")))
        assertTrue(OrionPolicy.friendlyMessage(SecurityException("The update is signed with a different certificate.")).contains("certificate"))
    }
}
