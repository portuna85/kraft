package com.kraft.web.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record EmailVerifyRequestDto(
        @NotBlank(message = "이메일을 입력해 주세요.") String email,
        @NotBlank(message = "인증번호를 입력해 주세요.")
        @Pattern(regexp = "\\d{6}", message = "인증번호는 숫자 6자리입니다.") String code) {

    public EmailVerifyRequestDto {
        email = email == null ? null : email.strip();
        code = code == null ? null : code.strip();
    }
}
