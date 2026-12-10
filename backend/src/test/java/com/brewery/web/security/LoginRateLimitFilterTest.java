package com.brewery.web.security;

import io.github.bucket4j.TimeMeter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class LoginRateLimitFilterTest {
    private final ManualTime time = new ManualTime();
    private final LoginRateLimitFilter filter = new LoginRateLimitFilter(time);

    @Test
    void throttledClientCanRetryAfterTheAdvertisedDelayWithoutAffectingOtherClients() throws Exception {
        for (int attempt = 0; attempt < 10; attempt++) {
            assertAllowed("POST", "192.0.2.10");
        }

        var request = request("POST", "192.0.2.10");
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);
        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyNoInteractions(chain);
        long retrySeconds = Long.parseLong(response.getHeader("Retry-After"));
        assertThat(retrySeconds).isEqualTo(2L);

        assertAllowed("POST", "192.0.2.11");
        time.advance(Duration.ofSeconds(retrySeconds));
        assertAllowed("POST", "192.0.2.10");
    }

    @Test
    void viewingTheLoginPageDoesNotConsumeTheLoginBudget() throws Exception {
        for (int attempt = 0; attempt < 12; attempt++) {
            assertAllowed("GET", "192.0.2.10");
        }
        assertAllowed("POST", "192.0.2.10");
    }

    private void assertAllowed(String method, String address) throws Exception {
        var request = request(method, address);
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private static MockHttpServletRequest request(String method, String address) {
        var request = new MockHttpServletRequest(method, "/account/login");
        request.setRemoteAddr(address);
        return request;
    }

    private static final class ManualTime implements TimeMeter {
        private long nanos;

        @Override
        public long currentTimeNanos() {
            return nanos;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }

        void advance(Duration elapsed) {
            nanos += elapsed.toNanos();
        }
    }
}
