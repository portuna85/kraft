package com.kraft.config.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashSet;
import java.util.UUID;

import static com.kraft.config.logging.SecurityLog.clean;

/** 보안 필터보다 먼저 실행되어 401·403·429까지 기록한다. 쿼리 문자열과 본문은 남기지 않는다. */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLogFilter extends OncePerRequestFilter {

    static final String REQUEST_ID = "requestId";
    static final String USER_ID = "userId";
    static final String IP = "ip";

    private static final Logger ACCESS = LoggerFactory.getLogger("kraft.access");

    /** 정적 파일은 접근 로그만 생략한다. 예외는 똑같이 기록한다. */
    private static boolean isStatic(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/css/") || path.startsWith("/js/") || path.startsWith("/images/")
                || path.equals("/favicon.ico");
    }

    /** 예외 메시지에는 입력값이 섞일 수 있어 종류와 위치만 남긴다. */
    static String traceWithoutMessages(Throwable thrown) {
        var out = new StringBuilder();
        var seen = new HashSet<Throwable>();
        for (Throwable cause = thrown; cause != null && seen.add(cause); cause = cause.getCause()) {
            out.append(cause == thrown ? "" : "Caused by: ").append(cause.getClass().getName()).append('\n');
            for (StackTraceElement frame : cause.getStackTrace()) {
                out.append("\tat ").append(frame).append('\n');
            }
        }
        return out.toString();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        MDC.put(REQUEST_ID, requestId);
        MDC.put(IP, request.getRemoteAddr());
        response.setHeader("X-Request-Id", requestId);
        long start = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } catch (IOException | ServletException | RuntimeException e) {
            log.error("처리되지 않은 예외 method={} path={}\n{}", clean(request.getMethod()),
                    clean(request.getRequestURI()), traceWithoutMessages(e));
            throw e;
        } finally {
            if (failed || !isStatic(request)) {
                ACCESS.info("method={} path={} status={} ms={}", clean(request.getMethod()),
                        clean(request.getRequestURI()), failed ? 500 : response.getStatus(),
                        (System.nanoTime() - start) / 1_000_000);
            }
            MDC.remove(REQUEST_ID);
            MDC.remove(USER_ID);
            MDC.remove(IP);
        }
    }
}
