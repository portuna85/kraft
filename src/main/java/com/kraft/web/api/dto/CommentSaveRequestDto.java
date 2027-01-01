package com.kraft.web.api.dto;

import com.kraft.web.validation.MaxCodePoints;
import jakarta.validation.constraints.NotBlank;

public record CommentSaveRequestDto(
        @NotBlank(message = "댓글을 입력해 주세요.") @MaxCodePoints(1000) String content,
        Long parentId) {
}
