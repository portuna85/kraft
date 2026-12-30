package com.kraft.config.logging;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * kraft-security.log에 남기는 모든 이벤트. 형식은 "이벤트 key=value"이며
 * 이메일·비밀번호·토큰은 받지 않는다. 요청 ID·사용자 ID·IP는 로그 패턴이 붙인다.
 */
public final class SecurityLog {

    private static final Logger LOG = LoggerFactory.getLogger("kraft.security");

    private SecurityLog() {
    }

    public static void loginSucceeded(Long accountId) {
        LOG.info("로그인 성공 account={}", accountId);
    }

    public static void loginFailed(Exception cause) {
        LOG.warn("로그인 실패 reason={}", cause.getClass().getSimpleName());
    }

    public static void loggedOut(Long accountId) {
        LOG.info("로그아웃 account={}", accountId);
    }

    public static void signedUp(Long accountId) {
        LOG.info("가입 account={}", accountId);
    }

    public static void signUpRejected(String reason) {
        LOG.info("가입 거부 reason={}", reason);
    }

    public static void emailCodeSent() {
        LOG.info("인증 메일 발송");
    }

    public static void emailVerified() {
        LOG.info("이메일 인증 성공");
    }

    public static void emailVerificationFailed() {
        LOG.warn("이메일 인증 실패");
    }

    public static void adminCreated(Long accountId) {
        LOG.info("관리자 생성 account={}", accountId);
    }

    public static void adminPasswordReset(Long accountId) {
        LOG.info("관리자 비밀번호 재설정 account={}", accountId);
    }

    public static void authenticationRequired(HttpServletRequest request) {
        LOG.info("인증 필요 method={} path={}", clean(request.getMethod()), clean(request.getRequestURI()));
    }

    public static void accessDenied(HttpServletRequest request) {
        LOG.warn("권한 거부 method={} path={}", clean(request.getMethod()), clean(request.getRequestURI()));
    }

    public static void csrfRejected(HttpServletRequest request) {
        LOG.warn("CSRF 실패 method={} path={}", clean(request.getMethod()), clean(request.getRequestURI()));
    }

    public static void rateLimited(String path, long total) {
        LOG.warn("요청 제한 차단 path={} total={}", clean(path), total);
    }

    /** 사용자 입력이 섞인 값으로 로그 줄을 위조하지 못하게 한다. */
    static String clean(String value) {
        return value == null ? null : value.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", "_");
    }
}
