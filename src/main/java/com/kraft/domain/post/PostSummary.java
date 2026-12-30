package com.kraft.domain.post;

import java.time.Instant;

/** 목록 한 건의 요약. 본문은 읽지 않는다. */
public record PostSummary(Long id, String title, String authorName, Instant createdAt) {
}
