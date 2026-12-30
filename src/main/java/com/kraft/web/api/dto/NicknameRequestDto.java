package com.kraft.web.api.dto;

import com.kraft.web.validation.MaxCodePoints;
import jakarta.validation.constraints.NotBlank;

public record NicknameRequestDto(
        @NotBlank(message = "닉네임을 입력해 주세요.") @MaxCodePoints(30) String nickname) {

    public NicknameRequestDto {
        nickname = nickname == null ? null : nickname.strip();
    }
}
