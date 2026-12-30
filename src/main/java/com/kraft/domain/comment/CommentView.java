package com.kraft.domain.comment;

import java.time.Instant;

/** 화면에 내보내는 댓글. 삭제된 댓글은 작성자와 내용을 담지 않는다. */
public record CommentView(Long id, Long authorId, String authorName, String content, Instant createdAt,
                          Instant deletedAt, long version) {

    public CommentView {
        if (deletedAt != null) {
            authorId = null;
            authorName = null;
            content = null;
        }
    }

    public boolean deleted() {
        return deletedAt != null;
    }
}
