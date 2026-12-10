package com.hangowler.nativebeta

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class OrionRelease(
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotes: String,
    val publishedAt: String
)

sealed class OrionCheck {
    data class Available(val release: OrionRelease) : OrionCheck()
    data object Current : OrionCheck()
    data object NotPublished : OrionCheck()
}

object OrionUpdateEngine {
    // Prevent an invalid or compromised update manifest from filling device storage.
    private const val MAX_APK_BYTES = 1024L * 1024L * 1024L
    private const val BASE_URL = "https://hangowler.iamdebrizzy.workers.dev"
    private const val UPDATE_FEED = "$BASE_URL/api/nativebeta/app-update"
    private const val APK_FEED = "$BASE_URL/api/nativebeta/app-update/apk"

    fun installedVersion(context: Context): Pair<Int, String> {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        return code to (info.versionName ?: "Unknown")
    }

    suspend fun check(context: Context): OrionCheck = withContext(Dispatchers.IO) {
        val connection = (URL("$UPDATE_FEED?ts=${System.currentTimeMillis()}").openConnection() as HttpURLConnection)
        try {
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            connection.setRequestProperty("Cache-Control", "no-cache")
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            if (status == 404) return@withContext OrionCheck.NotPublished
            if (status != 200) throw IllegalStateException("Update service returned HTTP $status.")
            val data = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val versionCode = data.optInt("versionCode", 0)
            val versionName = data.optString("versionName").trim()
            val sha256 = data.optString("sha256").lowercase()
            val sizeBytes = data.optLong("sizeBytes", 0L)
            if (versionCode <= 0 || versionName.isBlank() || !sha256.matches(Regex("[a-f0-9]{64}")) ||
                sizeBytes <= 0L || sizeBytes > MAX_APK_BYTES) {
                throw IllegalStateException("The Orion release manifest is incomplete or invalid.")
            }
            val installed = installedVersion(context).first
            if (versionCode <= installed) return@withContext OrionCheck.Current
            OrionCheck.Available(OrionRelease(
                versionCode, versionName, sha256, sizeBytes,
                data.optString("releaseNotes", data.optString("notes", "A new HangOwler release is ready.")),
                data.optString("publishedAt")
            ))
        } finally { connection.disconnect() }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun isOnWifi(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    suspend fun downloadAndInstall(context: Context, release: OrionRelease, wifiOnly: Boolean,
                                   onProgress: (Int) -> Unit): Unit = withContext(Dispatchers.IO) {
        // Revalidate the release at install time as well as at check time. A saved
        // update prompt can outlive an app restart or a newer installed version.
        if (context.packageName != "com.hangowler.beta") {
            throw SecurityException("This updater is only for com.hangowler.beta.")
        }
        if (release.versionCode <= 0 || release.versionCode <= installedVersion(context).first ||
            release.versionName.isBlank() ||
            !release.sha256.matches(Regex("[a-fA-F0-9]{64}")) ||
            release.sizeBytes <= 0L || release.sizeBytes > MAX_APK_BYTES) {
            throw SecurityException("This Orion update is invalid or is no longer newer than the installed app.")
        }
        if (wifiOnly && !isOnWifi(context)) throw IllegalStateException("Wi-Fi only is enabled. Connect to Wi-Fi or change the download preference.")
        val apk = File(context.cacheDir, "orion-hangowler-${release.versionCode}.apk")
        val connection = (URL(APK_FEED).openConnection() as HttpURLConnection)
        try {
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Cache-Control", "no-cache")
            connection.setRequestProperty("User-Agent", "HangOwler-OrionStore/1")
            val status = connection.responseCode
            if (status != 200) throw IllegalStateException("APK download failed (HTTP $status).")
            val contentLength = connection.contentLengthLong
            if (contentLength >= 0L && contentLength != release.sizeBytes) {
                throw SecurityException("The APK download size does not match the Orion release manifest.")
            }
            // Some valid R2 responses are streamed without Content-Length. The
            // signed-off manifest already supplies the exact expected byte count,
            // so keep progress accurate instead of leaving the UI at 0% throughout.
            val progressTotal = if (contentLength > 0L) contentLength else release.sizeBytes
            var received = 0L
            var lastProgress = -1
            connection.inputStream.use { input ->
                FileOutputStream(apk).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        if (received > release.sizeBytes || received > MAX_APK_BYTES) {
                            throw SecurityException("The APK download exceeded its verified size limit.")
                        }
                        output.write(buffer, 0, count)
                        val progress = ((received * 100) / progressTotal).toInt().coerceIn(0, 99)
                        if (progress != lastProgress) {
                            lastProgress = progress
                            withContext(Dispatchers.Main) { onProgress(progress) }
                        }
                    }
                    output.fd.sync()
                }
            }
            if (received != release.sizeBytes) {
                apk.delete()
                throw SecurityException("The APK download ended before the complete verified file was received.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            apk.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(release.sha256, ignoreCase = true)) {
                apk.delete()
                throw SecurityException("The downloaded APK failed its SHA-256 integrity check.")
            }
            verifyNativeBetaPackageAndSigner(context, apk, release)
            // Compose observes progress on the UI thread; completion must use Main too.
            withContext(Dispatchers.Main) { onProgress(100) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk)
            val install = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            withContext(Dispatchers.Main) { context.startActivity(install) }
        } catch (failure: Exception) {
            if (apk.exists()) apk.delete()
            throw failure
        } finally { connection.disconnect() }
    }

    /**
     * Fail closed before invoking Android's package installer. This prevents a
     * wrong-package APK or a differently signed build from being offered as an
     * in-place NativeBeta update.
     */
    private fun verifyNativeBetaPackageAndSigner(context: Context, apk: File, release: OrionRelease) {
        if (context.packageName != "com.hangowler.beta") {
            throw SecurityException("This updater is only for com.hangowler.beta.")
        }
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            android.content.pm.PackageManager.GET_SIGNATURES
        }
        val manager = context.packageManager
        val archive = if (Build.VERSION.SDK_INT >= 33) {
            manager.getPackageArchiveInfo(apk.absolutePath, android.content.pm.PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(apk.absolutePath, flags)
        } ?: throw SecurityException("The downloaded file is not a valid Android APK.")
        if (archive.packageName != context.packageName) {
            throw SecurityException("The update APK belongs to a different Android app.")
        }
        val archiveVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode.toInt() else {
            @Suppress("DEPRECATION")
            archive.versionCode
        }
        if (archiveVersion != release.versionCode) {
            throw SecurityException("The APK version does not match the Orion release manifest.")
        }
        val installed = if (Build.VERSION.SDK_INT >= 33) {
            manager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(context.packageName, flags)
        }
        val installedSigners = if (Build.VERSION.SDK_INT >= 28) {
            installed.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            installed.signatures
        } ?: emptyArray()
        val archiveSigners = if (Build.VERSION.SDK_INT >= 28) {
            archive.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            archive.signatures
        } ?: emptyArray()
        if (installedSigners.isEmpty() || archiveSigners.isEmpty() ||
            installedSigners.size != archiveSigners.size ||
            installedSigners.any { current -> archiveSigners.none { candidate -> current.toByteArray().contentEquals(candidate.toByteArray()) } }) {
            throw SecurityException("The update is signed with a different certificate. Your installed app was not changed.")
        }
    }
}
