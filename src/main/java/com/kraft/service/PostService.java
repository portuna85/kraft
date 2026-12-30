package com.kraft.service;

import com.kraft.config.logging.CommitLog;
import com.kraft.domain.comment.CommentRepository;
import com.kraft.domain.post.Post;
import com.kraft.domain.post.PostRepository;
import com.kraft.domain.post.PostSummary;
import com.kraft.domain.user.UserRepository;
import com.kraft.web.api.dto.PostResponseDto;
import com.kraft.web.error.EditConflictException;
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

    /** 이보다 큰 페이지 번호는 DB에 묻지 않고 없는 것으로 본다. */
    private static final int MAX_PAGE = 1_000_000;

    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;

    public Page<PostSummary> list(int page) {
        return existing(postRepository.findSummaries(request(page, PAGE_SIZE)));
    }

    public PostDetail detail(Long id, int commentPage) {
        PostResponseDto post = get(id);
        var comments = existing(commentRepository.findViews(id, request(commentPage, CommentService.PAGE_SIZE)));
        return new PostDetail(post, comments, commentRepository.countByPostIdAndDeletedAtIsNull(id));
    }

    /** 1 미만은 첫 페이지로 본다. */
    private static PageRequest request(int page, int size) {
        if (page > MAX_PAGE) {
            throw pageNotFound();
        }
        return PageRequest.of(Math.max(page, 1) - 1, size);
    }

    /** 빈 첫 페이지는 정상이고, 마지막을 넘는 페이지는 없는 화면이다. */
    private static <T> Page<T> existing(Page<T> page) {
        if (page.getNumber() > 0 && !page.hasContent()) {
            throw pageNotFound();
        }
        return page;
    }

    private static NotFoundException pageNotFound() {
        return new NotFoundException("페이지를 찾을 수 없습니다.");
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

    // READ_COMMITTED에서는 동시 변경이 MariaDB 스냅숏 오류가 아닌 버전 불일치로 드러난다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasRole('ADMIN')")
    public PostResponseDto update(Long id, String title, String content, long version) {
        Post post = postRepository.findWithAuthorById(id).orElseThrow(PostService::notFound);
        requireVersion(post, version);
        post.update(title, content);
        postRepository.flush(); // 응답에 갱신된 수정 시각을 담는다.
        CommitLog.afterCommit(() -> log.info("글 수정 post={}", id));
        return PostResponseDto.from(post);
    }

    /** 댓글은 DB의 ON DELETE CASCADE로 함께 삭제된다. */
    // 동시에 등록된 댓글까지 지우려면 MariaDB 스냅숏 충돌이 없는 격리 수준이 필요하다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(Long id, long version) {
        Post post = postRepository.findById(id).orElseThrow(PostService::notFound);
        requireVersion(post, version);
        postRepository.delete(post);
        CommitLog.afterCommit(() -> log.info("글 삭제 post={}", id));
    }

    private static void requireVersion(Post post, long version) {
        if (post.getVersion() != version) {
            throw new EditConflictException();
        }
    }

    static NotFoundException notFound() {
        return new NotFoundException("글을 찾을 수 없습니다.");
    }
}
