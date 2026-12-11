package com.auth_service.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class AuthSessionsTest {
    @Test
    fun `a session expires at the lifetime boundary`() {
        val clock = SessionClock()
        val sessions = AuthSessions(clock)
        val token = sessions.create()
        val issuedAt = clock.now

        assertTrue(sessions.isAuthenticated(token))
        clock.now = issuedAt.plusSeconds(29 * 60 + 59)
        assertTrue(sessions.isAuthenticated(token))
        clock.now = issuedAt.plusSeconds(30 * 60)
        assertFalse(sessions.isAuthenticated(token))
    }

    @Test
    fun `signing in again replaces only the previous session`() {
        val sessions = AuthSessions(SessionClock())
        val previous = sessions.create()
        val otherSession = sessions.create()

        val replacement = sessions.create(previous)

        assertNotEquals(previous, replacement)
        assertFalse(sessions.isAuthenticated(previous))
        assertTrue(sessions.isAuthenticated(replacement))
        assertTrue(sessions.isAuthenticated(otherSession))
    }

    @Test
    fun `missing and unknown sessions are not authenticated`() {
        val sessions = AuthSessions(SessionClock())

        assertFalse(sessions.isAuthenticated(null))
        assertFalse(sessions.isAuthenticated("unknown-session"))
    }

    @Test
    fun `session cookies scope their lifetime and enforce HTTPS when requested`() {
        val secureCookie = AuthSessions.cookie("session-token", secure = true)
        val parts = secureCookie.split("; ")

        assertEquals("${AuthSessions.COOKIE_NAME}=session-token", parts.first())
        assertTrue(parts.containsAll(listOf("Path=/", "HttpOnly", "SameSite=Lax", "Max-Age=1800", "Secure")))
        assertFalse(AuthSessions.cookie("session-token", secure = false).split("; ").contains("Secure"))
    }

    @Test
    fun `a login is accepted only with a successful status and an affirmative response`() {
        val success = """{"success":true}""".encodeToByteArray()

        assertTrue(loginSucceeded(200, success))
        assertFalse(loginSucceeded(403, success))
        assertFalse(loginSucceeded(200, """{"success":false}""".encodeToByteArray()))
        assertFalse(loginSucceeded(200, "{}".encodeToByteArray()))
        assertFalse(loginSucceeded(200, "Service unavailable".encodeToByteArray()))
    }

    private class SessionClock(
        var now: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        private val zone: ZoneId = ZoneOffset.UTC
    ) : Clock() {
        override fun instant(): Instant = now
        override fun getZone(): ZoneId = zone
        override fun withZone(zone: ZoneId): Clock = SessionClock(now, zone)
    }
}