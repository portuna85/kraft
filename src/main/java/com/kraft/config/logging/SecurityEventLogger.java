package com.kraft.config.logging;

import com.kraft.config.auth.AccountPrincipal;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class SecurityEventLogger {

    @EventListener
    void loggedIn(InteractiveAuthenticationSuccessEvent event) {
        SecurityLog.loginSucceeded(accountId(event.getAuthentication()));
    }

    @EventListener
    void loginFailed(AbstractAuthenticationFailureEvent event) {
        // 입력한 이메일은 남기지 않는다.
        SecurityLog.loginFailed(event.getException());
    }

    @EventListener
    void loggedOut(LogoutSuccessEvent event) {
        SecurityLog.loggedOut(accountId(event.getAuthentication()));
    }

    private Long accountId(Authentication authentication) {
        return authentication.getPrincipal() instanceof AccountPrincipal principal ? principal.getId() : null;
    }
}
