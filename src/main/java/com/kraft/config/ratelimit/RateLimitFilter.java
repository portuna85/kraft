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
import java.util.regex.Pattern;

/** 접속 주소별 고정 창 방식 요청 제한. 서버 1대를 가정하며 재시작하면 초기화된다. */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Pattern COMMENT_PATH = Pattern.compile("/api/v1/posts/[^/]+/comments");
    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Window(long resetAt, int count) {
    }

    private final RateLimitProperties properties;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong blocked = new AtomicLong();

    public RateLimitFilter(RateLimitProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(request.getMethod())) {
            String path = request.getServletPath();
            if (request.getPathInfo() != null) {
                path += request.getPathInfo();
            }
            boolean allowed = true;
            if (path.equals("/login")) {
                allowed = acquire("login", properties.login(), request);
            } else if (path.equals("/signup")) {
                allowed = acquire("signup", properties.signup(), request);
            } else if (path.equals("/api/v1/signup/email-code")) {
                allowed = acquire("email", properties.email(), request);
            } else if (path.startsWith("/api/v1/signup/")) {
                allowed = acquire("check", properties.check(), request);
            } else if (COMMENT_PATH.matcher(path).matches()) {
                allowed = acquire("comment", properties.comment(), request);
            }
            if (!allowed) {
                SecurityLog.rateLimited(path, blocked.incrementAndGet());
                ErrorResponses.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                        "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private boolean acquire(String name, RateLimitProperties.Limit limit, HttpServletRequest request) {
        long now = System.currentTimeMillis();
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(window -> window.resetAt() <= now);
        }
        Window window = windows.merge(name + ':' + request.getRemoteAddr(),
                new Window(now + limit.window().toMillis(), 1),
                (old, fresh) -> old.resetAt() <= now ? fresh
                        : new Window(old.resetAt(), Math.min(old.count() + 1, limit.requests() + 1)));
        return window.count() <= limit.requests();
    }
}
