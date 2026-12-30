package com.kraft.web.api.dto;

import com.kraft.web.validation.MaxCodePoints;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CommentUpdateRequestDto(
        @NotBlank(message = "댓글을 입력해 주세요.") @MaxCodePoints(1000) String content,
        @NotNull(message = "편집 버전이 없습니다. 새로고침해 주세요.") Long version) {
}
