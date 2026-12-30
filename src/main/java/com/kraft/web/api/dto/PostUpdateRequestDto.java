package com.kraft.web.api.dto;

import com.kraft.web.validation.MaxCodePoints;
import com.kraft.web.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record PostUpdateRequestDto(
        @NotBlank(message = "제목을 입력해 주세요.") @MaxCodePoints(100) String title,
        @NotBlank(message = "본문을 입력해 주세요.") @MaxUtf8Bytes(60_000) String content,
        @NotNull(message = "편집 버전이 없습니다. 새로고침해 주세요.") Long version) {
}
