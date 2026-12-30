package com.kraft.config.ratelimit;

import com.kraft.config.logging.SecurityLog;
import com.kraft.web.error.ErrorResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** 접속 주소별 고정 창 방식 요청 제한. 서버 1대를 가정하며 재시작하면 초기화된다. */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Pattern COMMENT_PATH = Pattern.compile("/api/v1/posts/[^/]+/comments");
    private static final long CLEANUP_INTERVAL_MS = 60_000;
    /** 가득 차면 새 주소를 거절한다. 적용 중인 제한은 지우지 않는다. */
    private static final int MAX_WINDOWS = 100_000;

    private record Window(long resetAt, int count) {
    }

    private final RateLimitProperties properties;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong blocked = new AtomicLong();

    private final LongSupplier clock;
    private volatile long nextCleanup;

    public RateLimitFilter(RateLimitProperties properties) {
        this(properties, System::currentTimeMillis);
    }

    public RateLimitFilter(RateLimitProperties properties, LongSupplier clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(request.getMethod())) {
            String path = request.getServletPath();
            if (request.getPathInfo() != null) {
                path += request.getPathInfo();
            }
            long retryAfter = 0;
            if (path.equals("/login")) {
                retryAfter = acquire("login", properties.login(), request);
            } else if (path.equals("/signup")) {
                retryAfter = acquire("signup", properties.signup(), request);
            } else if (path.equals("/api/v1/signup/email-code")) {
                retryAfter = acquire("email", properties.email(), request);
            } else if (path.startsWith("/api/v1/signup/")) {
                retryAfter = acquire("check", properties.check(), request);
            } else if (COMMENT_PATH.matcher(path).matches()) {
                retryAfter = acquire("comment", properties.comment(), request);
            }
            if (retryAfter > 0) {
                SecurityLog.rateLimited(path, blocked.incrementAndGet());
                response.setHeader("Retry-After", Long.toString(retryAfter));
                ErrorResponses.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                        "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    int size() {
        return windows.size();
    }

    /** 허용하면 0, 막으면 다시 시도할 수 있을 때까지의 초를 돌려준다. */
    private long acquire(String name, RateLimitProperties.Limit limit, HttpServletRequest request) {
        long now = clock.getAsLong();
        if (now >= nextCleanup) {
            nextCleanup = now + CLEANUP_INTERVAL_MS;
            windows.values().removeIf(window -> window.resetAt() <= now);
        }
        String key = name + ':' + request.getRemoteAddr();
        if (windows.size() >= MAX_WINDOWS && !windows.containsKey(key)) {
            return CLEANUP_INTERVAL_MS / 1000;
        }
        Window window = windows.merge(key,
                new Window(now + limit.window().toMillis(), 1),
                (old, fresh) -> old.resetAt() <= now ? fresh
                        : new Window(old.resetAt(), Math.min(old.count() + 1, limit.requests() + 1)));
        return window.count() <= limit.requests() ? 0 : Math.max(1, (window.resetAt() - now + 999) / 1000);
    }
}
