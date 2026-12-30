package com.kraft.web.page;

import com.kraft.config.auth.AccountPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** 화면에서 로그인 상태를 표시하기 위한 값. 권한 검사는 보안 설정과 서비스에서 한다. */
@ControllerAdvice(basePackages = "com.kraft.web.page")
public class CurrentUserAdvice {

    @ModelAttribute("me")
    AccountPrincipal me(@AuthenticationPrincipal AccountPrincipal principal) {
        return principal;
    }

    @ModelAttribute("isAdmin")
    boolean isAdmin(@AuthenticationPrincipal AccountPrincipal principal) {
        return principal != null && principal.isAdmin();
    }
}
