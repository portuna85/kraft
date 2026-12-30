package com.kraft.web.api;

import com.kraft.config.logging.SecurityLog;
import com.kraft.service.AccountService;
import com.kraft.service.EmailVerificationService;
import com.kraft.web.api.dto.EmailCodeRequestDto;
import com.kraft.web.api.dto.EmailVerifyRequestDto;
import com.kraft.web.api.dto.NicknameRequestDto;
import com.kraft.web.error.ApiException;
import com.kraft.web.page.AccountController;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 가입 화면의 확인 버튼. 가입할 때 서버가 다시 검사한다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/signup")
public class SignupApiController {

    private final AccountService accountService;
    private final EmailVerificationService verification;

    @PostMapping("/email-code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void sendCode(@Valid @RequestBody EmailCodeRequestDto request) {
        if (accountService.emailTaken(request.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", "이미 가입된 이메일입니다.");
        }
        switch (verification.send(request.email())) {
            case SENT -> SecurityLog.emailCodeSent();
            case TOO_SOON -> throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "인증번호는 60초 뒤에 다시 받을 수 있습니다.");
            case FAILED -> throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_FAILED",
                    "메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    @PostMapping("/email-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@Valid @RequestBody EmailVerifyRequestDto request, HttpSession session) {
        if (!verification.verify(request.email(), request.code())) {
            SecurityLog.emailVerificationFailed();
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CODE",
                    "인증번호가 틀렸거나 만료됐습니다. 계속 안 되면 다시 받아 주세요.");
        }
        AccountController.markVerified(session, request.email());
        SecurityLog.emailVerified();
    }

    @PostMapping("/nickname-check")
    Map<String, Boolean> checkNickname(@Valid @RequestBody NicknameRequestDto request) {
        return Map.of("available", !accountService.nicknameTaken(request.nickname()));
    }
}
