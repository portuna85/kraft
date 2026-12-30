package com.kraft.config.logging;

import com.kraft.config.auth.AccountPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 보안 필터 체인 안에서 로그인 사용자 ID를 MDC에 넣는다. 제거는 RequestLogFilter가 한다. */
public class UserIdLogFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            MDC.put(RequestLogFilter.USER_ID, String.valueOf(principal.getId()));
        }
        chain.doFilter(request, response);
    }
}
