package com.hangowler.nativebeta

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieRecoveryTest {
    @Test
    fun staleUnauthorizedResponseCannotClearANewerSessionCookie() {
        assertFalse(shouldClearSessionCookie("expired-cookie", "fresh-cookie"))
    }

    @Test
    fun unauthorizedResponseCanClearTheCookieItActuallyUsed() {
        assertTrue(shouldClearSessionCookie("expired-cookie", "expired-cookie"))
    }

    @Test
    fun requestWithoutCookieCannotClearAConcurrentSuccessfulLogin() {
        assertFalse(shouldClearSessionCookie(null, "fresh-login-cookie"))
    }

    @Test
    fun unauthorizedUnauthenticatedRequestDoesNotInventAReplacementCookie() {
        assertTrue(shouldClearSessionCookie(null, null))
    }
}
