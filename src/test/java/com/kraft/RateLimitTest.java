package com.kraft;

import com.kraft.config.ratelimit.RateLimitFilter;
import com.kraft.config.ratelimit.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitTest {

    private final RateLimitProperties.Limit two = new RateLimitProperties.Limit(2, Duration.ofMinutes(1));
    private final RateLimitFilter filter = new RateLimitFilter(new RateLimitProperties(two, two, two, two, two));

    private int call(String path, String address) throws Exception {
        var request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        request.setRemoteAddr(address);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void blocksPerAddressAndEndpoint() throws Exception {
        String comments = "/api/v1/posts/1/comments";
        assertThat(call(comments, "10.0.0.1")).isEqualTo(200);
        assertThat(call(comments, "10.0.0.1")).isEqualTo(200);
        try (var security = new LogCapture("kraft.security")) {
            assertThat(call(comments, "10.0.0.1")).isEqualTo(429);
            assertThat(security.messages()).anyMatch(m -> m.startsWith("요청 제한 차단"));
        }
        assertThat(call(comments, "10.0.0.2")).isEqualTo(200);
        assertThat(call("/login", "10.0.0.1")).isEqualTo(200);
    }
}
