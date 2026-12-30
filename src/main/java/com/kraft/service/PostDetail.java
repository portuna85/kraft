package com.kraft.service;

import com.kraft.domain.comment.CommentView;
import com.kraft.web.api.dto.PostResponseDto;
import org.springframework.data.domain.Page;

/** 상세 화면에 필요한 값. 한 트랜잭션에서 읽어 목록과 건수가 어긋나지 않는다. */
public record PostDetail(PostResponseDto post, Page<CommentView> comments, long commentCount) {
}
