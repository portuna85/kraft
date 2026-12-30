package com.kraft.web.api.dto;

public record CommentResponseDto(Long id, String authorName, String content, String createdAtText, long version,
                                 Integer page) {
}
