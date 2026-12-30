package com.kraft.service;

import com.kraft.config.logging.CommitLog;
import com.kraft.domain.post.Post;
import com.kraft.domain.post.PostRepository;
import com.kraft.domain.post.PostSummary;
import com.kraft.domain.user.UserRepository;
import com.kraft.web.api.dto.PostResponseDto;
import com.kraft.web.error.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class PostService {

    public static final int PAGE_SIZE = 10;

    private final PostRepository postRepository;
    private final UserRepository userRepository;

    public Page<PostSummary> list(int page) {
        return postRepository.findSummaries(PageRequest.of(page - 1, PAGE_SIZE));
    }

    public PostResponseDto get(Long id) {
        return postRepository.findWithAuthorById(id).map(PostResponseDto::from).orElseThrow(PostService::notFound);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public Long create(Long authorId, String title, String content) {
        var author = userRepository.findById(authorId).orElseThrow();
        Long id = postRepository.save(new Post(author, title, content)).getId();
        CommitLog.afterCommit(() -> log.info("글 등록 post={}", id));
        return id;
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public PostResponseDto update(Long id, String title, String content) {
        Post post = postRepository.findWithAuthorById(id).orElseThrow(PostService::notFound);
        post.update(title, content);
        postRepository.flush(); // 응답에 갱신된 수정 시각을 담는다.
        CommitLog.afterCommit(() -> log.info("글 수정 post={}", id));
        return PostResponseDto.from(post);
    }

    /** 댓글은 DB의 ON DELETE CASCADE로 함께 삭제된다. */
    // 동시에 등록된 댓글까지 지우려면 MariaDB 스냅숏 충돌이 없는 격리 수준이 필요하다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(Long id) {
        postRepository.delete(postRepository.findById(id).orElseThrow(PostService::notFound));
        CommitLog.afterCommit(() -> log.info("글 삭제 post={}", id));
    }

    static NotFoundException notFound() {
        return new NotFoundException("글을 찾을 수 없습니다.");
    }
}
