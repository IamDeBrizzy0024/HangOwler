package com.hangowler.nativebeta

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Thin native client for the existing HangOwler Worker API.
 * Session cookies are held in memory for this preview; durable secure storage is added
 * with the native sign-in flow before a distributable beta.
 */
class HangOwlerApi(
    private val baseUrl: String = "https://test-firebase-auth-verification-hangowler.iamdebrizzy.workers.dev"
) {
    @Volatile private var sessionCookie: String? = null

    suspend fun currentUser(): ApiResult = request("/api/auth/me")

    suspend fun searchUsers(query: String): ApiResult =
        request("/api/users/search?q=" + java.net.URLEncoder.encode(query, "UTF-8"))

    suspend fun conversations(): ApiResult = request("/api/conversations")

    suspend fun calls(): ApiResult = request("/api/calls/live")

    suspend fun request(path: String): ApiResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                sessionCookie?.let { setRequestProperty("Cookie", it) }
            }
            val code = connection.responseCode
            connection.getHeaderField("Set-Cookie")?.substringBefore(";")?.let { cookie ->
                if (cookie.startsWith("__Host-hangowler_session=")) sessionCookie = cookie
            }
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            ApiResult(code, text, runCatching { JSONObject(text) }.getOrNull())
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
}
