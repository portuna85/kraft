package com.kraft.web.page;

import com.kraft.web.validation.MaxCodePoints;
import com.kraft.web.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 이메일, 닉네임, 비밀번호만 받는다. BCrypt는 72바이트까지만 사용한다. */
public record SignupForm(
        @NotBlank(message = "이메일을 입력해 주세요.") @Email(message = "이메일 형식이 아닙니다.")
        @Size(max = 254, message = "이메일이 너무 깁니다.") String email,
        @NotBlank(message = "닉네임을 입력해 주세요.") @MaxCodePoints(30) String nickname,
        @NotBlank(message = "비밀번호를 입력해 주세요.") @Size(min = 8, message = "8자 이상 입력해 주세요.")
        @MaxUtf8Bytes(72) String password,
        String passwordConfirm) {

    public SignupForm {
        email = email == null ? null : email.strip();
        nickname = nickname == null ? null : nickname.strip();
    }

    @Override
    public String toString() {
        return "SignupForm"; // 비밀번호가 로그에 남지 않게 한다.
    }
}
