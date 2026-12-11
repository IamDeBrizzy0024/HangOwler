package com.hangowler.nativebeta

import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Failure raised by the NativeBeta updater. [message] is always safe to show to a person and is
 * written as an English key that [appText] can localize. [retryable] is true only for transient
 * network or service failures, never for integrity or signature failures.
 */
class OrionUpdateException(
    message: String,
    val retryable: Boolean = false,
    cause: Throwable? = null
) : Exception(message, cause)

/** Pure, Android-free update rules so they can be unit tested on the JVM. */
object OrionPolicy {
    const val MAX_APK_BYTES: Long = 1024L * 1024L * 1024L
    const val MAX_ATTEMPTS: Int = 3
    const val SNOOZE_MILLIS: Long = 24L * 60L * 60L * 1000L

    private val SHA256 = Regex("[a-f0-9]{64}")

    /** Parses and validates a manifest. Throws [OrionUpdateException] if anything is missing or unsafe. */
    fun parseManifest(text: String): OrionRelease {
        val data = try {
            JSONObject(text.removePrefix("﻿").trim())
        } catch (failure: Exception) {
            throw OrionUpdateException("The Orion release manifest is incomplete or invalid.", cause = failure)
        }
        val versionCode = data.optInt("versionCode", 0)
        val versionName = data.optString("versionName").trim()
        val sha256 = data.optString("sha256").lowercase()
        val sizeBytes = data.optLong("sizeBytes", 0L)
        if (versionCode <= 0 || versionName.isBlank() || !SHA256.matches(sha256) ||
            sizeBytes <= 0L || sizeBytes > MAX_APK_BYTES) {
            throw OrionUpdateException("The Orion release manifest is incomplete or invalid.")
        }
        return OrionRelease(
            versionCode = versionCode,
            versionName = versionName,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            releaseNotes = data.optString("releaseNotes", data.optString("notes", "A new HangOwler release is ready.")),
            publishedAt = data.optString("publishedAt")
        )
    }

    /** True when [release] is still a valid upgrade over [installedVersionCode]. */
    fun isInstallable(release: OrionRelease, installedVersionCode: Int): Boolean =
        release.versionCode > 0 && release.versionCode > installedVersionCode &&
            release.versionName.isNotBlank() &&
            SHA256.matches(release.sha256.lowercase()) &&
            release.sizeBytes in 1..MAX_APK_BYTES

    /**
     * Wi-Fi only means "never spend cellular data". Wi-Fi and Ethernet qualify; so does any
     * unmetered network (for example a VPN riding on Wi-Fi). Cellular and metered hotspots do not.
     */
    fun allowedUnderWifiOnly(isWifi: Boolean, isEthernet: Boolean, isCellular: Boolean, isMetered: Boolean): Boolean =
        !isCellular && (isWifi || isEthernet || !isMetered)

    /**
     * "Remind me later" snoozes one specific version for 24 hours. A newer release always
     * notifies again, and the snooze expires on its own so updates can never be silenced forever.
     */
    fun shouldNotify(snoozedVersionCode: Int, snoozedUntilMillis: Long, release: OrionRelease, nowMillis: Long): Boolean =
        !(snoozedVersionCode == release.versionCode && nowMillis < snoozedUntilMillis)

    /** Exponential backoff between download attempts: 1.5s, 3s, 6s... capped at 12s. */
    fun backoffMillis(attempt: Int): Long = (1500L shl (attempt - 1).coerceIn(0, 3)).coerceAtMost(12_000L)

    /** Maps any failure to a short message a person can act on. Never leaks stack text or class names. */
    fun friendlyMessage(failure: Throwable): String = when (failure) {
        is OrionUpdateException -> failure.message ?: "Could not update HangOwler."
        is SecurityException -> failure.message ?: "The update could not be verified. Your installed app was not changed."
        is UnknownHostException -> "No internet connection. Connect and try again."
        is SocketTimeoutException -> "The update server took too long to respond. Try again."
        is SSLException -> "A secure connection to the update server could not be made."
        is IOException -> "The download was interrupted. Try again."
        is IllegalStateException -> failure.message ?: "Could not update HangOwler."
        else -> "Could not update HangOwler."
    }

    fun isRetryable(failure: Throwable): Boolean = when (failure) {
        is OrionUpdateException -> failure.retryable
        is SecurityException -> false
        is IOException -> true
        else -> false
    }
}
