package com.hangowler.nativebeta

/**
 * Only invalidate a session when the unauthorized request used the cookie that is
 * still current. A delayed 401 must not erase a cookie restored by another request.
 */
internal fun shouldClearSessionCookie(cookieUsedForRequest: String?, currentSessionCookie: String?): Boolean =
    cookieUsedForRequest == currentSessionCookie
