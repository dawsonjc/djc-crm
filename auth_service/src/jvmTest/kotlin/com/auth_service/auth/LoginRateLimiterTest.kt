package com.auth_service.auth

import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.MutableHeaders
import com.varabyte.kobweb.api.http.MutableRequest
import com.varabyte.kobweb.api.http.Request
import io.github.bucket4j.TimeMeter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Duration

class LoginRateLimiterTest {
    @Test
    fun `a depleted client gets a retry response and can try again after refill`() {
        val clock = TestTimeMeter()
        val limiter = LoginRateLimiter(clock)
        val request = request(HttpMethod.POST, "192.0.2.10")

        repeat(10) { assertNull(limiter.check(request)) }

        val rejected = requireNotNull(limiter.check(request))
        assertEquals(429, rejected.status)
        assertEquals("2", rejected.headers["Retry-After"])
        assertEquals("no-store", rejected.headers["Cache-Control"])
        assertNotNull(rejected.body)

        clock.nanos += Duration.ofSeconds(2).toNanos()
        assertNull(limiter.check(request))
    }

    @Test
    fun `a depleted client bucket does not block another client`() {
        val limiter = LoginRateLimiter(TestTimeMeter())
        val first = request(HttpMethod.POST, "192.0.2.10")
        val second = request(HttpMethod.POST, "192.0.2.20")

        repeat(10) { assertNull(limiter.check(first)) }
        assertNotNull(limiter.check(first))
        assertNull(limiter.check(second))
    }

    @Test
    fun `non-POST requests do not consume the login allowance`() {
        val limiter = LoginRateLimiter(TestTimeMeter())
        val get = request(HttpMethod.GET, "192.0.2.10")
        val post = request(HttpMethod.POST, "192.0.2.10")

        repeat(11) { assertNull(limiter.check(get)) }
        repeat(10) { assertNull(limiter.check(post)) }
        assertNotNull(limiter.check(post))
        assertNull(limiter.check(get))
    }

    private fun request(method: HttpMethod, address: String): Request {
        val detail = Request.Connection.Details(
            "http", "HTTP/1.1", "192.0.2.1", "test-server", 80, address, address, 5000, "test-server", 80
        )
        return MutableRequest(Request.Connection(detail, detail), method, emptyMap(), emptyMap(), MutableHeaders(), emptyMap(), null)
    }

    private class TestTimeMeter(var nanos: Long = Duration.ofSeconds(1).toNanos()) : TimeMeter {
        override fun currentTimeNanos(): Long = nanos
        override fun isWallClockBased(): Boolean = false
    }
}