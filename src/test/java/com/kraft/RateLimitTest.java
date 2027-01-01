package com.kraft;

import com.kraft.config.ratelimit.RateLimitFilter;
import com.kraft.config.ratelimit.RateLimitProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitTest {

    private final RateLimitProperties.Limit two = new RateLimitProperties.Limit(2, Duration.ofMinutes(1));
    private final RateLimitFilter filter = new RateLimitFilter(new RateLimitProperties(two, two, two, two, two));

    private int call(String path, String address) throws Exception {
        return send(filter, path, address).getStatus();
    }

    private static MockHttpServletResponse send(RateLimitFilter target, String path, String address)
            throws Exception {
        var request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        request.setRemoteAddr(address);
        var response = new MockHttpServletResponse();
        target.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    @DisplayName("제한 시간이 지나면 다시 허용하고 만료 항목을 지운다")
    void windowResetsAndExpiredEntriesAreDropped() throws Exception {
        var now = new AtomicLong(1_000);
        var timed = new RateLimitFilter(new RateLimitProperties(two, two, two, two, two), now::get);
        assertThat(send(timed, "/login", "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(send(timed, "/login", "10.0.0.1").getStatus()).isEqualTo(200);
        now.addAndGet(59_999);
        var blocked = send(timed, "/api/v1/posts/1/comments", "10.0.0.2");
        assertThat(blocked.getStatus()).isEqualTo(200);
        var response = send(timed, "/login", "10.0.0.1");
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        now.addAndGet(1);
        assertThat(send(timed, "/login", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("API 요청 제한 응답은 공통 오류 형식을 쓴다")
    void apiRejectionsUseTheCommonErrorShape() throws Exception {
        String path = "/api/v1/posts/1/comments";
        var request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        send(filter, path, "127.0.0.1");
        send(filter, path, "127.0.0.1");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString())
                .contains("\"code\":\"TOO_MANY_REQUESTS\"", "\"message\":", "\"fieldErrors\":[]");
    }

    @Test
    @DisplayName("잘못된 제한 설정은 기동에 실패한다")
    void invalidLimitsFailAtStartup() {
        assertThatThrownBy(() -> new RateLimitProperties.Limit(0, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RateLimitProperties.Limit(1, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RateLimitProperties(two, two, null, two, two))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("요청 제한은 주소와 경로별로 적용한다")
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
