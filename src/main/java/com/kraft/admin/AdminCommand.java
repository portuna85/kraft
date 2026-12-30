package com.kraft.admin;

import com.kraft.service.AccountService;
import com.kraft.web.page.SignupForm;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 운영 전용 일회성 명령. admin 프로필에서만 동작한다.
 * 비밀번호는 명령줄 인자가 아닌 환경변수로만 받는다.
 */
@Slf4j
@Profile("admin")
@RequiredArgsConstructor
@Component
public class AdminCommand implements ApplicationRunner {

    private final AccountService accountService;
    private final Validator validator;
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) {
        String action = environment.getProperty("KRAFT_ADMIN_ACTION", "create");
        SignupForm form = new SignupForm(required("KRAFT_ADMIN_EMAIL"),
                environment.getProperty("KRAFT_ADMIN_NICKNAME", "관리자"), required("KRAFT_ADMIN_PASSWORD"), null);
        var violations = validator.validate(form);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("입력 오류: " + violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage()).toList());
        }
        switch (action) {
            case "create" -> accountService.createAdmin(form.email(), form.nickname(), form.password());
            case "reset-password" -> accountService.resetAdminPassword(form.email(), form.password());
            default -> throw new IllegalStateException("KRAFT_ADMIN_ACTION은 create 또는 reset-password입니다.");
        }
        log.info("관리자 명령 완료 action={}", action);
    }

    private String required(String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 환경변수가 필요합니다.");
        }
        return value;
    }
}
