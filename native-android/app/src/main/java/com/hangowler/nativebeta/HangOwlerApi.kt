package com.hangowler.nativebeta

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.io.InputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okio.BufferedSink

private const val MAX_CLOUD_ATTACHMENT_BYTES = 8L * 1024L * 1024L * 1024L
private const val ATTACHMENT_IO_BUFFER_BYTES = 1024 * 1024

/**
 * Advance an attachment stream efficiently when its provider supports skipping/seeking.
 * Pipe-backed and other non-seekable providers safely fall back to bounded reads.
 */
private fun skipAttachmentBytes(input: InputStream, byteCount: Long, buffer: ByteArray) {
    var remaining = byteCount
    while (remaining > 0L) {
        val skipped = input.skip(remaining)
        if (skipped > 0L) {
            remaining -= skipped
        } else {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("The selected file changed or ended while resuming upload.")
            if (count == 0) continue
            remaining -= count
        }
    }
}

/**
 * Native transport for the existing HangOwler Worker API.
 * The Worker issues an HttpOnly session cookie after Firebase token verification.
 * The cookie and Firebase refresh token are persisted encrypted with an Android
 * Keystore-backed AES-GCM key. Expired Worker sessions are silently restored and
 * the original API request is retried once.
 */
class HangOwlerApi(
    context: Context,
    private val baseUrl: String = "https://hangowler.iamdebrizzy.workers.dev"
) {
    private val appContext = context.applicationContext
    /**
     * The Worker rejects every non-GET /api/ request whose Origin header is not its own origin
     * ("Cross-origin request blocked", HTTP 403). Native clients send no Origin by default, so state
     * the Worker's own origin explicitly. Only used for Worker requests, never for Google endpoints.
     */
    private val workerOrigin: String = URL(baseUrl).let { u ->
        "${u.protocol}://${u.host}" + if (u.port != -1 && u.port != u.defaultPort) ":${u.port}" else ""
    }
    @Volatile private var sessionCookie: String? = SessionVault.read(appContext)
    // Firebase refresh tokens rotate. Serialize concurrent 401 recovery so parallel API calls
    // cannot race token rotation or overwrite a newly restored Worker session.
    private val sessionRestoreMutex = Mutex()
    // Reuse TLS connections between multipart parts; OkHttp negotiates HTTP/2 when supported.
    // Automatic body replay is disabled because content-URI streams are one-shot.
    private val attachmentHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
    // Dedicated live-message client. WebSockets stay open while a conversation is visible.
    private val liveSocketClient by lazy {
        OkHttpClient.Builder()
            .pingInterval(25, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun signInWithFirebaseIdToken(idToken: String): ApiResult =
        request("/api/auth/firebase", "POST", JSONObject().put("idToken", idToken))

    /** Store Firebase's rotating refresh token encrypted with the Android Keystore key. */
    fun rememberFirebaseRefreshToken(refreshToken: String) {
        if (refreshToken.isNotBlank()) SessionVault.writeRefreshToken(appContext, refreshToken)
    }

    /**
     * Restore an expired Worker session using Firebase's refresh-token endpoint.
     * The refresh token is rotated by Firebase and the replacement is persisted before
     * exchanging the fresh ID token for a new HttpOnly Worker session cookie.
     */
    private suspend fun restoreFirebaseSession(): Boolean = sessionRestoreMutex.withLock {
        // Another request may already have restored the session while this request waited.
        if (!sessionCookie.isNullOrBlank()) return@withLock true
        val savedRefreshToken = SessionVault.readRefreshToken(appContext) ?: return@withLock false
        val refreshed = withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val endpoint = URL("https://securetoken.googleapis.com/v1/token?key=$firebaseApiKey")
                val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(savedRefreshToken, "UTF-8")
                connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    doOutput = true
                    outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val parsed = runCatching { JSONObject(response) }.getOrNull()
                if (code !in 200..299) {
                    if (parsed?.optJSONObject("error")?.optString("message").orEmpty() in setOf("TOKEN_EXPIRED", "INVALID_REFRESH_TOKEN", "USER_DISABLED")) {
                        SessionVault.clearRefreshToken(appContext)
                    }
                    null
                } else {
                    val idToken = parsed?.optString("id_token").orEmpty()
                    val rotatedRefreshToken = parsed?.optString("refresh_token").orEmpty()
                    if (idToken.isBlank()) null else {
                        if (rotatedRefreshToken.isNotBlank()) SessionVault.writeRefreshToken(appContext, rotatedRefreshToken)
                        idToken
                    }
                }
            } catch (_: Exception) {
                null
            } finally {
                connection?.disconnect()
            }
        } ?: return@withLock false
        signInWithFirebaseIdToken(refreshed).isSuccess
    }

    // Always use the API key generated from this Android app's google-services.json.
    // A separately hard-coded key drifted from the Firebase project config and caused
    // native password sign-in, Google token exchange, and refresh-token restoration to fail.
    private val firebaseApiKey: String
        get() = appContext.getString(R.string.google_api_key).also { key ->
            check(key.isNotBlank()) { "Firebase Android API key is missing from google-services.json." }
        }

    suspend fun firebaseSignUp(email: String, password: String): ApiResult =
        firebaseAuthRequest("accounts:signUp", JSONObject().put("email", email.trim()).put("password", password).put("returnSecureToken", true))

    suspend fun firebaseSignIn(email: String, password: String): ApiResult =
        firebaseAuthRequest("accounts:signInWithPassword", JSONObject().put("email", email.trim()).put("password", password).put("returnSecureToken", true))

    /** Compatibility sign-in for accounts created before Firebase authentication was introduced. */
    /** Firebase-linked accounts authenticate by public username without exposing their private email. */
    suspend fun legacySignIn(identifier: String, password: String): ApiResult {
        val payload = JSONObject().put("username", identifier.trim()).put("password", password)
        val firebase = request("/api/auth/username-login", "POST", payload)
        if (firebase.isSuccess) {
            rememberFirebaseRefreshToken(firebase.json?.optString("refreshToken").orEmpty())
            return firebase
        }
        // Preserve access to pre-Firebase accounts. A throttled or unavailable Firebase
        // username endpoint must not be bypassed by falling back to legacy password auth.
        if (firebase.status != 401) return firebase
        return request("/api/auth/login", "POST", payload)
    }

    suspend fun sendVerificationEmail(idToken: String): ApiResult =
        firebaseAuthRequest("accounts:sendOobCode", JSONObject().put("requestType", "VERIFY_EMAIL").put("idToken", idToken))

    /** Exchanges a Google ID token (from Credential Manager) for a Firebase ID token. */
    suspend fun firebaseSignInWithGoogle(googleIdToken: String): ApiResult =
        firebaseAuthRequest("accounts:signInWithIdp", JSONObject()
            .put("postBody", "id_token=" + URLEncoder.encode(googleIdToken, "UTF-8") + "&providerId=google.com")
            .put("requestUri", "http://localhost")
            .put("returnIdpCredential", true)
            .put("returnSecureToken", true))

    /** Firebase password sign-in does not include emailVerified; query the account record. */
    suspend fun firebaseAccountInfo(idToken: String): ApiResult =
        firebaseAuthRequest("accounts:lookup", JSONObject().put("idToken", idToken))

    suspend fun sendPasswordResetEmail(email: String): ApiResult =
        firebaseAuthRequest("accounts:sendOobCode", JSONObject()
            .put("requestType", "PASSWORD_RESET")
            .put("email", email.trim()))

    private suspend fun firebaseAuthRequest(endpoint: String, payload: JSONObject): ApiResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL("https://identitytoolkit.googleapis.com/v1/$endpoint?key=$firebaseApiKey")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed = runCatching { JSONObject(body) }.getOrNull()
            val message = parsed?.optJSONObject("error")?.optString("message")
            ApiResult(code, message?.takeIf { it.isNotBlank() } ?: body, parsed)
        } catch (error: Exception) {
            ApiResult(0, error.message ?: "Firebase authentication failed", null)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun registerFcmToken(token: String): ApiResult =
        request("/api/push/fcm/register", "POST", JSONObject().put("token", token))

    suspend fun unregisterFcmToken(token: String? = null): ApiResult =
        request("/api/push/fcm/unregister", "POST", JSONObject().apply { if (!token.isNullOrBlank()) put("token", token) })

    suspend fun deviceSessions(): ApiResult = request("/api/auth/sessions")
    suspend fun revokeOtherDeviceSessions(): ApiResult =
        request("/api/auth/sessions/revoke-others", "POST", JSONObject())
    suspend fun revokeDeviceSession(sessionId: String): ApiResult =
        request("/api/auth/sessions/${URLEncoder.encode(sessionId, "UTF-8")}", "DELETE")

    suspend fun currentUser(): ApiResult = request("/api/auth/me")
    suspend fun setUsername(username: String): ApiResult =
        request("/api/profile/username", "PATCH", JSONObject().put("username", username))

    suspend fun updateProfile(displayName: String, bio: String, visibility: String, status: String): ApiResult =
        request("/api/auth/me", "PATCH", JSONObject()
            .put("displayName", displayName)
            .put("bio", bio)
            .put("profileVisibility", visibility)
            .put("status", status))

    suspend fun searchUsers(query: String): ApiResult =
        request("/api/users/search?q=" + URLEncoder.encode(query, "UTF-8"))

    suspend fun sendCallSignal(conversationId: String, targetId: String, signal: JSONObject): ApiResult =
        request("/api/conversations/$conversationId/call-signal", "POST",
            JSONObject().put("targetId", targetId).put("signal", signal))

    suspend fun callHistory(): ApiResult = request("/api/calls/history")
    suspend fun pendingCallInvitations(): ApiResult = request("/api/calls/pending")

    /** Fetches short-lived ICE server credentials; the TURN master secret remains server-side. */
    suspend fun turnIceServers(): ApiResult = request("/api/calls/turn-credentials")

    suspend fun saveCallHistory(
        callId: String, conversationId: String, peerId: String, media: String,
        direction: String, startedAt: Long, connectedAt: Long?, endedAt: Long, error: String? = null
    ): ApiResult = request("/api/calls/history", "POST", JSONObject()
        .put("callId", callId)
        .put("conversationId", conversationId)
        .put("peerId", peerId)
        .put("media", media)
        .put("direction", direction)
        .put("startedAt", startedAt)
        .put("connectedAt", connectedAt ?: JSONObject.NULL)
        .put("endedAt", endedAt)
        .put("error", error ?: JSONObject.NULL))

    suspend fun heartbeatPresence(): ApiResult =
      request("/api/presence/heartbeat", "POST", JSONObject())

  suspend fun conversationPresence(conversationId: String): ApiResult =
      request("/api/conversations/$conversationId/presence")

  fun callInboxUrl(): String = baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/api/calls/live"
    fun sessionCookieHeader(): String? = sessionCookie

    fun connectConversationLive(
        conversationId: String,
        onMessage: () -> Unit,
        onDisconnected: (Throwable?) -> Unit = {}
    ): WebSocket? {
        val cookie = sessionCookieHeader()?.takeIf { it.isNotBlank() } ?: return null
        val socketUrl = baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
            "/api/conversations/$conversationId/live"
        val request = Request.Builder()
            .url(socketUrl)
            .header("Cookie", cookie)
            .header("Sec-WebSocket-Protocol", "hangowler")
            .build()
        return liveSocketClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val packet = runCatching { JSONObject(text) }.getOrNull() ?: return
                // Chat messages are persisted objects with an id. Ignore typing hints and
                // private call-signalling packets; they have their own UI/session path.
                if (packet.optString("id").isNotBlank() && packet.optString("conversationId") == conversationId) {
                    HangOwlerNotifications.playInChatSound(appContext)
                    onMessage()
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onDisconnected(t)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onDisconnected(null)
            }
        })
    }

    suspend fun askOwlerAi(messages: org.json.JSONArray): ApiResult =
        request("/api/ai/chat", "POST", JSONObject().put("model", "cloudflare-workers-ai").put("messages", messages))

    suspend fun conversations(): ApiResult = request("/api/conversations")
    suspend fun conversationMessages(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/messages")
    suspend fun scheduledMessages(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/scheduled-messages")
    suspend fun scheduleMessage(conversationId: String, text: String, sendAt: String): ApiResult =
        request("/api/conversations/$conversationId/scheduled-messages", "POST",
            JSONObject().put("text", text).put("sendAt", sendAt))
    suspend fun cancelScheduledMessage(messageId: String): ApiResult =
        request("/api/scheduled-messages/$messageId", "DELETE")
    suspend fun conversationPolls(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/polls")
    suspend fun createPoll(conversationId: String, question: String, options: List<String>,
                           isQuiz: Boolean = false, correctIndex: Int = -1, explanation: String = ""): ApiResult {
        val values = org.json.JSONArray()
        options.forEach { values.put(it) }
        val body = JSONObject().put("question", question).put("options", values).put("isQuiz", isQuiz)
        if (isQuiz) body.put("correctIndex", correctIndex).put("explanation", explanation)
        return request("/api/conversations/$conversationId/polls", "POST", body)
    }
    suspend fun votePoll(pollId: String, optionId: String): ApiResult =
        request("/api/polls/$pollId/vote", "POST", JSONObject().put("optionId", optionId))
    /**
     * Uploads an arbitrary content URI in provider-sized multipart parts using a fixed
     * 1 MiB memory buffer; the original file is streamed without Base64 conversion.
     * Progress reports bytes acknowledged by the Worker, not a server-verified digest.
     */
    suspend fun uploadCloudAttachment(
        conversationId: String,
        uri: Uri,
        messageText: String = "",
        resumeUploadId: String? = null,
        onSession: (String) -> Unit = {},
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): ApiResult = withContext(Dispatchers.IO) {
        try {
            val resolver = appContext.contentResolver
            var filename = "attachment"
            var size = -1L
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (nameIndex >= 0) filename = cursor.getString(nameIndex) ?: filename
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
            if (size <= 0L) return@withContext ApiResult(400, "File size is unavailable or invalid.", null)
            if (size > MAX_CLOUD_ATTACHMENT_BYTES) return@withContext ApiResult(413, "This file exceeds HangOwler’s current 8 GiB cloud-storage limit.", null)
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            val storageStatus = request("/api/attachments/storage-status")
            if (!storageStatus.isSuccess) return@withContext storageStatus
            val cloudReady = storageStatus.json?.optBoolean("configured", false) == true
                && storageStatus.json?.optBoolean("migrationReady", false) == true
            if (!cloudReady) {
                val legacyTypes = setOf("image/png","image/jpeg","image/gif","image/webp","video/mp4","video/webm","video/quicktime","audio/mp4","application/pdf","text/plain")
                if (size > 1_000_000L || mimeType !in legacyTypes) {
                    return@withContext ApiResult(503, "Cloud storage is not ready. Only the existing supported attachment types up to 1 MB can be sent for now.", null)
                }
                val legacyBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext ApiResult(400, "Cannot open the selected file.", null)
                if (legacyBytes.size > 1_000_000) return@withContext ApiResult(413, "The existing attachment limit is 1 MB until cloud storage is configured.", null)
                val dataUrl = "data:$mimeType;base64," + Base64.encodeToString(legacyBytes, Base64.NO_WRAP)
                return@withContext sendMessage(conversationId, messageText, filename, dataUrl)
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var hashedBytes = 0L
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(ATTACHMENT_IO_BUFFER_BYTES)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) {
                        val single = input.read()
                        if (single < 0) break
                        digest.update(single.toByte())
                        hashedBytes++
                    } else {
                        digest.update(buffer, 0, count)
                        hashedBytes += count
                    }
                    if (hashedBytes > size) {
                        return@withContext ApiResult(409, "The selected file changed while it was being prepared. Please select it again.", null)
                    }
                }
            } ?: return@withContext ApiResult(400, "Cannot open the selected file.", null)
            if (hashedBytes != size) {
                return@withContext ApiResult(409, "The selected file changed or ended before its declared size. Please select it again.", null)
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val initialized: ApiResult
            if (!resumeUploadId.isNullOrBlank()) {
                val resumed = request("/api/attachments/uploads/$resumeUploadId")
                // Upload sessions expire after 24 hours. If the saved session is gone,
                // transparently start a fresh session instead of making the user reselect
                // the same file and manually retry.
                val savedExpiry = resumed.json?.optString("expiresAt").orEmpty()
                val sessionExpired = resumed.json?.optString("status") == "expired" || (savedExpiry.isNotBlank() &&
                    runCatching { java.time.Instant.parse(savedExpiry).toEpochMilli() <= System.currentTimeMillis() }
                        .getOrDefault(false))
                initialized = if (resumed.status == 404 || (resumed.isSuccess && sessionExpired)) {
                    request("/api/attachments/uploads", "POST",
                        JSONObject().put("conversationId", conversationId).put("filename", filename)
                            .put("mimeType", mimeType).put("sizeBytes", size).put("sha256", sha256))
                } else resumed
            } else {
                initialized = request("/api/attachments/uploads", "POST",
                    JSONObject().put("conversationId", conversationId).put("filename", filename)
                        .put("mimeType", mimeType).put("sizeBytes", size).put("sha256", sha256))
            }
            if (!initialized.isSuccess) return@withContext initialized
            val init = initialized.json ?: return@withContext ApiResult(502, "Upload session response was invalid.", null)
            val uploadId = init.optString("uploadId")
            val chunkSize = init.optInt("chunkSizeBytes")
            val totalParts = init.optInt("totalParts")
            if (uploadId.isBlank() || chunkSize <= 0 || totalParts <= 0
                || init.optString("conversationId") != conversationId
                || init.optString("filename") != filename
                || init.optString("mimeType") != mimeType
                || init.optLong("sizeBytes") != size
                || !init.optString("sha256").equals(sha256, ignoreCase = true)
                || init.optString("status") != "uploading") {
                return@withContext ApiResult(409, "This saved upload does not match the selected file or is no longer active.", init)
            }
            onSession(uploadId)
            val received = init.optJSONArray("receivedParts")
            val receivedParts = mutableMapOf<Int, Int>()
            if (received != null) {
                for (index in 0 until received.length()) {
                    val part = received.optJSONObject(index) ?: continue
                    val number = part.optInt("part_number")
                    val bytes = part.optInt("size_bytes")
                    if (number in 1..totalParts && bytes > 0) receivedParts[number] = bytes
                }
            }
            val transferBuffer = ByteArray(ATTACHMENT_IO_BUFFER_BYTES)

            // SAF providers may expose a seekable file descriptor or a pipe. Probe once;
            // only enable parallel ranges when independent descriptors can seek reliably.
            fun openSeekableRange(offset: Long): InputStream? {
                val descriptor = try { resolver.openAssetFileDescriptor(uri, "r") } catch (_: Exception) { null }
                    ?: return null
                return try {
                    // Use the raw descriptor so startOffset is applied exactly once.
                    // AssetFileDescriptor.createInputStream() may already position at
                    // startOffset, making a second absolute seek provider-dependent.
                    val input = java.io.FileInputStream(descriptor.parcelFileDescriptor.fileDescriptor)
                    input.channel.position(descriptor.startOffset + offset)
                    object : java.io.FilterInputStream(input) {
                        override fun close() {
                            try {
                                super.close()
                            } finally {
                                runCatching { descriptor.close() }
                            }
                        }
                    }
                } catch (_: Exception) {
                    runCatching { descriptor.close() }
                    null
                }
            }
            val seekProbe = openSeekableRange(0L)
            val supportsParallelRanges = seekProbe != null
            seekProbe?.close()

            if (supportsParallelRanges) {
                val acknowledgedBytes = receivedParts.entries.sumOf { (number, bytes) ->
                    val expected = minOf(chunkSize.toLong(), size - (number - 1L) * chunkSize).toInt()
                    if (bytes == expected) expected.toLong() else 0L
                }
                val sentBytes = java.util.concurrent.atomic.AtomicLong(acknowledgedBytes)
                val progressLock = Any()
                onProgress(acknowledgedBytes, size)

                suspend fun uploadPart(partNumber: Int): ApiResult {
                    val partLength = minOf(chunkSize.toLong(), size - (partNumber - 1L) * chunkSize).toInt()
                    val partOffset = (partNumber - 1L) * chunkSize
                    var lastFailure: Exception? = null
                    var lastResponse: ApiResult? = null
                    for (attempt in 1..3) {
                        var input: InputStream? = null
                        try {
                            input = openSeekableRange(partOffset)
                                ?: throw java.io.IOException("The selected file provider stopped supporting seekable reads.")
                            val bodyInput = input
                            val partBuffer = ByteArray(ATTACHMENT_IO_BUFFER_BYTES)
                            val requestBody = object : RequestBody() {
                                override fun contentType() = "application/octet-stream".toMediaType()
                                override fun contentLength() = partLength.toLong()
                                override fun writeTo(sink: BufferedSink) {
                                    var remaining = partLength
                                    while (remaining > 0) {
                                        val count = bodyInput.read(partBuffer, 0, minOf(partBuffer.size, remaining))
                                        if (count < 0) throw java.io.EOFException("The selected file changed or ended during upload.")
                                        if (count == 0) continue
                                        sink.write(partBuffer, 0, count)
                                        remaining -= count
                                    }
                                }
                            }
                            val builder = Request.Builder()
                                .url("$baseUrl/api/attachments/uploads/$uploadId/parts/$partNumber")
                                .put(requestBody)
                                .header("Content-Type", "application/octet-stream")
                                .header("Content-Length", partLength.toString())
                                .header("Origin", workerOrigin)
                            sessionCookie?.let { builder.header("Cookie", it) }
                            val result = attachmentHttpClient.newCall(builder.build()).execute().use { http ->
                                val body = http.body?.string().orEmpty()
                                ApiResult(http.code, body, runCatching { JSONObject(body) }.getOrNull())
                            }
                            lastResponse = result
                            if (result.isSuccess) {
                                synchronized(progressLock) {
                                    onProgress(sentBytes.addAndGet(partLength.toLong()), size)
                                }
                                return result
                            }
                            if (result.status in 400..499) return result
                        } catch (error: Exception) {
                            lastFailure = error
                        } finally {
                            runCatching { input?.close() }
                        }
                        if (attempt < 3) Thread.sleep(500L * attempt)
                    }
                    return lastResponse ?: ApiResult(0,
                        lastFailure?.message ?: "Part $partNumber failed after retries.",
                        JSONObject().put("uploadId", uploadId).put("failedPart", partNumber))
                }

                val pendingParts = (1..totalParts).filter { partNumber ->
                    val expected = minOf(chunkSize.toLong(), size - (partNumber - 1L) * chunkSize).toInt()
                    receivedParts[partNumber] != expected
                }
                for (batch in pendingParts.chunked(3)) {
                    val results = coroutineScope {
                        batch.map { partNumber -> async(Dispatchers.IO) { partNumber to uploadPart(partNumber) } }.awaitAll()
                    }
                    val failed = results.firstOrNull { !it.second.isSuccess }
                    if (failed != null) {
                        val (partNumber, result) = failed
                        val details = JSONObject().put("uploadId", uploadId).put("failedPart", partNumber)
                            .put("error", result.errorMessage ?: "Part upload failed.")
                        return@withContext ApiResult(result.status, result.raw, details)
                    }
                }
            } else {
                // Non-seekable SAF sources (including cloud-provider pipes) keep the
                // original ordered streaming path; no unsafe random access or full buffering.
                var sent = 0L
                onProgress(sent, size)
                var source: java.io.InputStream? = resolver.openInputStream(uri)
                    ?: return@withContext ApiResult(400, "Cannot open the selected file.", JSONObject().put("uploadId", uploadId))
                try {
                    for (partNumber in 1..totalParts) {
                    val partLength = minOf(chunkSize.toLong(), size - (partNumber - 1L) * chunkSize).toInt()
                    val partOffset = (partNumber - 1L) * chunkSize
                    if (receivedParts[partNumber] == partLength) {
                        try {
                            skipAttachmentBytes(source!!, partLength.toLong(), transferBuffer)
                        } catch (_: java.io.EOFException) {
                            return@withContext ApiResult(400, "The selected file changed or ended during upload.", JSONObject().put("uploadId", uploadId))
                        }
                        sent += partLength
                        onProgress(sent, size)
                        continue
                    }
                    var response: ApiResult? = null
                    var lastFailure: Exception? = null
                    // Stream directly from the content URI with a bounded 1 MiB buffer.
                    // If a request fails, reopen the URI and seek forward to this part for retry;
                    // large parts are never materialized as a single in-memory byte array.
                    for (attempt in 1..3) {
                        var attemptInput: java.io.InputStream? = null
                        try {
                            if (attempt == 1) {
                                attemptInput = source
                            } else {
                                source?.close()
                                source = null
                                attemptInput = resolver.openInputStream(uri)
                                    ?: throw java.io.IOException("Cannot reopen the selected file.")
                                skipAttachmentBytes(attemptInput, partOffset, transferBuffer)
                            }
                            val bodyInput = attemptInput
                                ?: throw java.io.IOException("Cannot open the selected file.")
                            val requestBody = object : RequestBody() {
                                override fun contentType() = "application/octet-stream".toMediaType()
                                override fun contentLength() = partLength.toLong()
                                override fun writeTo(sink: BufferedSink) {
                                    var remaining = partLength
                                    while (remaining > 0) {
                                        val count = bodyInput.read(transferBuffer, 0, minOf(transferBuffer.size, remaining))
                                        if (count < 0) throw java.io.EOFException("The selected file changed or ended during upload.")
                                        if (count == 0) continue
                                        sink.write(transferBuffer, 0, count)
                                        remaining -= count
                                    }
                                }
                            }
                            val requestBuilder = Request.Builder()
                                .url("$baseUrl/api/attachments/uploads/$uploadId/parts/$partNumber")
                                .put(requestBody)
                                .header("Content-Type", "application/octet-stream")
                                .header("Content-Length", partLength.toString())
                                .header("Origin", workerOrigin)
                            sessionCookie?.let { requestBuilder.header("Cookie", it) }
                            val result = attachmentHttpClient.newCall(requestBuilder.build()).execute().use { http ->
                                val text = http.body?.string().orEmpty()
                                ApiResult(http.code, text, runCatching { JSONObject(text) }.getOrNull())
                            }
                            response = result
                            if (result.isSuccess) {
                                source = attemptInput
                                attemptInput = null
                                break
                            }
                            if (result.status in 400..499) break
                        } catch (failure: Exception) {
                            lastFailure = failure
                        } finally {
                            attemptInput?.close()
                            if (attemptInput === source) source = null
                        }
                        if (attempt < 3) Thread.sleep(500L * attempt)
                    }
                    val partResult = response
                    if (partResult == null || !partResult.isSuccess) {
                        val details = JSONObject().put("uploadId", uploadId).put("failedPart", partNumber)
                            .put("error", partResult?.errorMessage ?: lastFailure?.message ?: "Part upload failed after retries.")
                        return@withContext ApiResult(partResult?.status ?: 0, partResult?.raw ?: details.toString(), details)
                    }
                    sent += partLength
                    onProgress(sent, size)
                    }
                } finally {
                    source?.close()
                }
            }
            request("/api/attachments/uploads/$uploadId/complete", "POST", JSONObject().put("text", messageText))
        } catch (error: Exception) {
            ApiResult(0, error.message ?: "Cloud attachment upload failed.", null)
        }
    }

    /** Downloads to durable app-private storage using bounded-memory streaming and an atomic final rename. */
    suspend fun downloadCloudAttachment(attachmentId: String): ApiResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        var partialFile: java.io.File? = null
        try {
            val safeId = attachmentId.replace(Regex("[^A-Za-z0-9_-]"), "").take(48)
            if (safeId.isBlank()) return@withContext ApiResult(400, "Invalid attachment identifier.", null)
            val directory = java.io.File(appContext.filesDir, "cloud-attachments")
            if (!directory.exists() && !directory.mkdirs()) {
                return@withContext ApiResult(500, "Cannot prepare private attachment storage.", null)
            }
            val destination = java.io.File(directory, "hangowler-cloud-$safeId")
            val partial = java.io.File(directory, "hangowler-cloud-$safeId.part")
            partialFile = partial
            val resumeOffset = if (partial.isFile) partial.length() else 0L
            val activeConnection = URL("$baseUrl/api/attachments/$safeId/download").openConnection() as HttpURLConnection
            connection = activeConnection
            activeConnection.apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 120_000
                sessionCookie?.let { setRequestProperty("Cookie", it) }
                if (resumeOffset > 0L) setRequestProperty("Range", "bytes=$resumeOffset-")
            }
            val code = activeConnection.responseCode
            val expectedSha256 = activeConnection.getHeaderField("x-attachment-sha256")?.trim()?.lowercase().orEmpty()
            if (code == 416 && resumeOffset > 0L) {
                val unsatisfiedRange = activeConnection.getHeaderField("Content-Range")
                val totalMatch = Regex("^bytes \\*/(\\d+)$").matchEntire(unsatisfiedRange.orEmpty())
                val total = totalMatch?.groupValues?.get(1)?.toLongOrNull()
                if (total != null && total == resumeOffset && partial.isFile) {
                    if (!isValidSha256(expectedSha256) || !sha256FileMatches(partial, expectedSha256)) {
                        partial.delete()
                        partialFile = null
                        return@withContext ApiResult(502, "The downloaded attachment failed its SHA-256 integrity check.", null)
                    }
                    // The previous attempt may have received every byte but been interrupted
                    // before publishing the completed file. Finalize that already-complete part.
                    android.system.Os.rename(partial.absolutePath, destination.absolutePath)
                    partialFile = null
                    return@withContext ApiResult(200, "Downloaded", JSONObject()
                        .put("path", destination.absolutePath)
                        .put("mimeType", "application/octet-stream")
                        .put("sizeBytes", destination.length()))
                }
            }
            if (code !in 200..299) {
                val text = activeConnection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                return@withContext ApiResult(code, text, runCatching { JSONObject(text) }.getOrNull())
            }
            val append: Boolean
            val expectedTotal: Long
            if (code == HttpURLConnection.HTTP_PARTIAL) {
                val rangeHeader = activeConnection.getHeaderField("Content-Range")
                val range = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$").matchEntire(rangeHeader.orEmpty())
                    ?: throw java.io.IOException("Server returned an invalid byte range.")
                val rangeStart = range.groupValues[1].toLong()
                val rangeEnd = range.groupValues[2].toLong()
                expectedTotal = range.groupValues[3].toLong()
                if (rangeStart != resumeOffset || rangeEnd < rangeStart || rangeEnd >= expectedTotal) {
                    throw java.io.IOException("Server returned a mismatched byte range.")
                }
                append = true
            } else {
                // A server that does not honor Range must restart from byte zero, never append
                // a full response to an existing partial file.
                append = false
                expectedTotal = activeConnection.contentLengthLong
                if (partial.exists() && !partial.delete()) {
                    throw java.io.IOException("Cannot restart the incomplete attachment download.")
                }
            }
            val mimeType = activeConnection.contentType?.substringBefore(";") ?: "application/octet-stream"
            val expectedSegmentLength = activeConnection.contentLengthLong
            var receivedBytes = 0L
            java.io.FileOutputStream(partial, append).buffered(ATTACHMENT_IO_BUFFER_BYTES).use { output ->
                activeConnection.inputStream.use { input ->
                    val buffer = ByteArray(ATTACHMENT_IO_BUFFER_BYTES)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        receivedBytes += count
                    }
                }
            }
            if (expectedSegmentLength >= 0L && receivedBytes != expectedSegmentLength) {
                throw java.io.EOFException("Downloaded attachment segment is incomplete; it can be resumed.")
            }
            if (expectedTotal >= 0L && partial.length() != expectedTotal) {
                throw java.io.EOFException("Downloaded attachment is incomplete; it can be resumed.")
            }
            if (!isValidSha256(expectedSha256) || !sha256FileMatches(partial, expectedSha256)) {
                partial.delete()
                partialFile = null
                return@withContext ApiResult(502, "The downloaded attachment failed its SHA-256 integrity check.", null)
            }
            // Same-directory POSIX rename atomically publishes the completed private file.
            try {
                android.system.Os.rename(partial.absolutePath, destination.absolutePath)
            } catch (error: Exception) {
                throw java.io.IOException("Cannot atomically save the completed attachment.", error)
            }
            partialFile = null
            ApiResult(200, "Downloaded", JSONObject().put("path", destination.absolutePath)
                .put("mimeType", mimeType).put("sizeBytes", partial.length().takeIf { it > 0L } ?: destination.length()))
        } catch (error: Exception) {
            // Keep the .part file: the next attempt resumes from its current byte length.
            ApiResult(0, error.message ?: "Cloud attachment download failed.", null)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun sendMessage(conversationId: String, text: String, attachmentName: String? = null,
                            attachmentDataUrl: String? = null, replyToMessageId: String? = null): ApiResult {
        val payload = JSONObject().put("text", text)
        attachmentName?.let { payload.put("attachmentName", it) }
        attachmentDataUrl?.let { payload.put("attachmentDataUrl", it) }
        replyToMessageId?.let { payload.put("replyToMessageId", it) }
        return request("/api/conversations/$conversationId/messages", "POST", payload)
    }
    suspend fun editMessage(conversationId: String, messageId: String, text: String): ApiResult =
        request("/api/conversations/$conversationId/messages/$messageId", "PATCH", JSONObject().put("text", text))
    suspend fun deleteMessage(conversationId: String, messageId: String): ApiResult =
        request("/api/conversations/$conversationId/messages/$messageId", "DELETE")
    suspend fun pinMessage(conversationId: String, messageId: String, pinned: Boolean): ApiResult =
        request("/api/conversations/$conversationId/messages/$messageId/pin", if (pinned) "POST" else "DELETE", JSONObject())
    suspend fun forwardMessage(sourceConversationId: String, messageId: String, destinationConversationId: String): ApiResult =
        request("/api/conversations/$sourceConversationId/messages/$messageId/forward", "POST",
            JSONObject().put("destinationConversationId", destinationConversationId))
    suspend fun reactToMessage(conversationId: String, messageId: String, emoji: String): ApiResult =
        request("/api/conversations/$conversationId/messages/$messageId/reactions", "POST", JSONObject().put("emoji", emoji))
    suspend fun removeMessageReaction(conversationId: String, messageId: String): ApiResult =
        request("/api/conversations/$conversationId/messages/$messageId/reactions", "DELETE")

    suspend fun markConversationRead(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/read", "POST", JSONObject())
    suspend fun clearConversationRead(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/read", "DELETE")
    suspend fun setDisappearingMessages(conversationId: String, seconds: Int): ApiResult =
        request("/api/conversations/$conversationId/disappearing", "PUT", JSONObject().put("seconds", seconds))
    suspend fun disappearingMessages(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/disappearing")
    suspend fun createConversation(title: String, isGroup: Boolean): ApiResult =
        request("/api/conversations", "POST", JSONObject()
            .put("title", title)
            .put("isGroup", isGroup)
            .put("maxParticipants", 250))

    suspend fun channels(): ApiResult = request("/api/channels")
    suspend fun createChannel(title: String, username: String, description: String = "", isPublic: Boolean = true): ApiResult =
        request("/api/channels", "POST", JSONObject().put("title", title).put("username", username)
            .put("description", description).put("isPublic", isPublic))
    suspend fun subscribeChannel(channelId: String): ApiResult =
        request("/api/channels/$channelId/subscribe", "POST", JSONObject())
    suspend fun unsubscribeChannel(channelId: String): ApiResult =
        request("/api/channels/$channelId/subscribe", "DELETE")
    suspend fun inviteToChannel(channelId: String, username: String): ApiResult =
        request("/api/channels/$channelId/invites", "POST", JSONObject().put("username", username))
    suspend fun channelPosts(channelId: String): ApiResult =
        request("/api/channels/$channelId/posts")
    suspend fun createChannelPost(channelId: String, text: String): ApiResult =
        request("/api/channels/$channelId/posts", "POST", JSONObject().put("text", text))
    suspend fun groupMembers(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/members")
    suspend fun inviteToGroup(conversationId: String, username: String): ApiResult =
        request("/api/conversations/$conversationId/members", "POST", JSONObject().put("username", username))
    suspend fun reportGroup(conversationId: String, reason: String): ApiResult =
        request("/api/conversations/$conversationId/report", "POST", JSONObject().put("reason", reason))
    // The Worker removes only the caller's membership; other members keep their history.
    suspend fun leaveConversation(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId", "DELETE")

    suspend fun groupInvites(): ApiResult = request("/api/group-invites")
    suspend fun matchContacts(emails: List<String>): ApiResult =
        request("/api/contacts/match", "POST", JSONObject().put("emails", org.json.JSONArray(emails.take(100))))

    suspend fun requestLocationConsent(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/locations/requests", "POST", JSONObject())
    suspend fun pendingLocationRequests(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/locations/requests")
    suspend fun decideLocationRequest(conversationId: String, ownerId: String, approve: Boolean): ApiResult =
        request("/api/conversations/$conversationId/locations/requests/$ownerId", "POST",
            JSONObject().put("decision", if (approve) "approve" else "decline"))
    suspend fun sharedLocations(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/locations")
    suspend fun publishLocation(conversationId: String, latitude: Double, longitude: Double,
                                accuracy: Double? = null, durationMinutes: Int = 60): ApiResult =
        request("/api/conversations/$conversationId/locations", "POST", JSONObject()
            .put("latitude", latitude).put("longitude", longitude)
            .put("accuracy", accuracy ?: JSONObject.NULL).put("durationMinutes", durationMinutes))
    suspend fun stopLocationSharing(conversationId: String): ApiResult =
        request("/api/conversations/$conversationId/locations", "DELETE")

    suspend fun blockedUsers(): ApiResult = request("/api/blocks")
    suspend fun blockUser(userId: String): ApiResult =
        request("/api/blocks", "POST", JSONObject().put("userId", userId))
    suspend fun unblockUser(userId: String): ApiResult = request("/api/blocks/$userId", "DELETE")
    suspend fun privacySettings(): ApiResult = request("/api/privacy")
    suspend fun setLastSeenVisibility(visible: Boolean): ApiResult =
        request("/api/privacy", "PUT", JSONObject().put("lastSeen", if (visible) "everyone" else "nobody"))
    suspend fun conversationPreferences(): ApiResult = request("/api/conversation-prefs")
    suspend fun updateConversationPreferences(conversationId: String, mutedUntil: String? = null,
                                              archived: Boolean? = null, isFavorite: Boolean? = null,
                                              folderName: String? = null, clearFolder: Boolean = false): ApiResult {
        val body = JSONObject().put("conversationId", conversationId)
        if (mutedUntil != null) body.put("mutedUntil", mutedUntil)
        if (archived != null) body.put("archived", archived)
        if (isFavorite != null) body.put("isFavorite", isFavorite)
        if (folderName != null) body.put("folderName", folderName)
        else if (clearFolder) body.put("folderName", JSONObject.NULL)
        return request("/api/conversations/$conversationId/prefs", "PUT", body)
    }

    suspend fun logout(): ApiResult {
        val fcmToken = HangOwlerNotifications.savedFcmToken(appContext)
        var tokenUnregistered = false
        if (!fcmToken.isNullOrBlank()) {
            val unregister = runCatching { unregisterFcmToken(fcmToken) }.getOrNull()
            tokenUnregistered = unregister?.isSuccess == true
            if (!tokenUnregistered) {
                android.util.Log.w("HangOwlerPush", "Could not unregister this device's FCM token before logout.")
            }
        }

        val result = request("/api/auth/logout", "POST", JSONObject())
        // Keep the local session if logout failed due to a transient network/server error.
        // If we already unregistered this device, restore its token when the session remains active.
        if (result.isSuccess || result.isUnauthorized) {
            sessionCookie = null
            SessionVault.clear(appContext)
            SessionVault.clearRefreshToken(appContext)
            HangOwlerNotifications.clearFcmToken(appContext)
        } else if (tokenUnregistered && !fcmToken.isNullOrBlank()) {
            runCatching { registerFcmToken(fcmToken) }
                .onFailure { android.util.Log.w("HangOwlerPush", "Could not restore FCM registration after failed logout.", it) }
        }
        return result
    }

    private suspend fun request(
        path: String,
        method: String = "GET",
        payload: JSONObject? = null
    ): ApiResult {
        val cookieUsedForFirstAttempt = sessionCookie
        val firstAttempt = requestOnce(path, method, payload, cookieUsedForFirstAttempt)
        // Any authenticated API call can encounter the 30-day Worker session expiry.
        // Never attempt Firebase restoration for sign-in, logout, or legacy login requests.
        if (!firstAttempt.isUnauthorized ||
            path == "/api/auth/firebase" ||
            path == "/api/auth/logout" ||
            path == "/api/auth/login" ||
            path == "/api/auth/username-login") return firstAttempt
        // A delayed 401 from an older request must not erase a cookie another request
        // has already refreshed and persisted.
        if (shouldClearSessionCookie(cookieUsedForFirstAttempt, sessionCookie)) {
            sessionCookie = null
            SessionVault.clear(appContext)
        }
        if (!restoreFirebaseSession()) return firstAttempt
        return requestOnce(path, method, payload, sessionCookie)
    }

    private suspend fun requestOnce(
        path: String,
        method: String,
        payload: JSONObject?,
        cookieForRequest: String?
    ): ApiResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Origin", workerOrigin)
                cookieForRequest?.let { setRequestProperty("Cookie", it) }
                if (payload != null) {
                    doOutput = true
                    outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = connection.responseCode
            connection.getHeaderField("Set-Cookie")?.substringBefore(";")?.let { cookie ->
                if (cookie.startsWith("__Host-hangowler_session=")) { sessionCookie = cookie; SessionVault.write(appContext, cookie) }
            }
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            ApiResult(code, text, runCatching { JSONObject(text) }.getOrNull())
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ApiResult(0, error.message ?: "Network request failed", null)
        } finally {
            connection?.disconnect()
        }
    }
}

data class ApiResult(val status: Int, val raw: String, val json: JSONObject?) {
    val isSuccess: Boolean get() = status in 200..299
    val isUnauthorized: Boolean get() = status == 401
    val usernameRequired: Boolean get() = json?.optBoolean("usernameRequired", false) == true
    val errorMessage: String
        get() {
            val serverMessage = json?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json?.optString("error")?.takeIf { it.isNotBlank() }
                ?: raw.takeIf { status == 0 && it.isNotBlank() }
                ?: "Request failed ($status)"
            val firebaseCode = serverMessage.substringAfterLast(':').trim().uppercase()
            return when (firebaseCode) {
                "EMAIL_EXISTS" -> "An account already exists with this email. Sign in instead."
                "INVALID_EMAIL" -> "Enter a valid email address."
                "WEAK_PASSWORD" -> "Choose a stronger password with at least 6 characters."
                "EMAIL_NOT_FOUND", "INVALID_PASSWORD", "INVALID_LOGIN_CREDENTIALS" ->
                    "Email or password is incorrect. Check your details and try again."
                "USER_DISABLED" -> "This account has been disabled. Contact support."
                "TOO_MANY_ATTEMPTS_TRY_LATER" -> "Too many attempts. Wait a little and try again."
                "OPERATION_NOT_ALLOWED" -> "Email and password sign-in is not enabled for this Firebase project."
                else -> serverMessage
            }
        }
}


private object SessionVault {
    private const val PREFS = "hangowler_secure_session"
    private const val VALUE = "cookie"
    private const val REFRESH_VALUE = "firebase_refresh_token"
    private const val KEY_ALIAS = "hangowler_session_aes_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun write(context: Context, value: String) {
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val packed = cipher.iv + encrypted
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(VALUE, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
        }
    }

    fun read(context: Context): String? = runCatching {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(VALUE, null)
            ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
    }.getOrElse {
        clear(context)
        null
    }

    fun writeRefreshToken(context: Context, value: String) {
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val packed = cipher.iv + encrypted
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(REFRESH_VALUE, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
        }
    }

    fun readRefreshToken(context: Context): String? = runCatching {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(REFRESH_VALUE, null)
            ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
    }.getOrElse {
        clearRefreshToken(context)
        null
    }

    fun clearRefreshToken(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(REFRESH_VALUE).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(VALUE).apply()
    }
}
