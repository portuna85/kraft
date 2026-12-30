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
        switch (action) {
            case "create" -> {
                String email = valid("email", required("KRAFT_ADMIN_EMAIL").strip());
                String nickname = valid("nickname",
                        environment.getProperty("KRAFT_ADMIN_NICKNAME", "관리자").strip());
                accountService.createAdmin(email, nickname, valid("password", required("KRAFT_ADMIN_PASSWORD")));
            }
            // 재설정에는 닉네임이 필요 없다.
            case "reset-password" -> accountService.resetAdminPassword(
                    valid("email", required("KRAFT_ADMIN_EMAIL").strip()),
                    valid("password", required("KRAFT_ADMIN_PASSWORD")));
            default -> throw new IllegalStateException("KRAFT_ADMIN_ACTION은 create 또는 reset-password입니다.");
        }
        log.info("관리자 명령 완료 action={}", action);
    }

    /** 가입 화면과 같은 규칙을 필드별로 적용한다. */
    private String valid(String field, String value) {
        var violations = validator.validateValue(SignupForm.class, field, value);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("입력 오류: " + field + " "
                    + violations.stream().map(violation -> violation.getMessage()).toList());
        }
        return value;
    }

    private String required(String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 환경변수가 필요합니다.");
        }
        return value;
    }
}
