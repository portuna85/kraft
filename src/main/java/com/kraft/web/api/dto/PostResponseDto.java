package com.kraft.web.api.dto;

import com.kraft.domain.post.Post;

import java.time.Instant;

public record PostResponseDto(Long id, String title, String content, String authorName,
                              Instant createdAt, Instant modifiedAt, long version) {

    public static PostResponseDto from(Post post) {
        return new PostResponseDto(post.getId(), post.getTitle(), post.getContent(),
                post.getAuthor().getUsername(), post.getCreatedAt(), post.getModifiedAt(), post.getVersion());
    }
}
