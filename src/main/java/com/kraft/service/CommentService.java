package com.kraft.service;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.config.logging.CommitLog;
import com.kraft.domain.comment.Comment;
import com.kraft.domain.comment.CommentRepository;
import com.kraft.domain.comment.CommentView;
import com.kraft.domain.post.Post;
import com.kraft.domain.post.PostRepository;
import com.kraft.domain.user.UserRepository;
import com.kraft.web.error.ApiException;
import com.kraft.web.error.EditConflictException;
import com.kraft.web.error.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class CommentService {

    public static final int PAGE_SIZE = 20;

    private final CommentRepository commentRepository;
    private final PostRepository postRepository;
    private final UserRepository userRepository;

    /** 댓글이 놓인 페이지. 삭제 표시 행도 자리를 차지한다. 등록 커밋 뒤에 호출한다. */
    public int pageOf(Long postId, CommentView comment) {
        long position = commentRepository.countUpTo(postId, comment.threadId(), comment.id());
        return (int) Math.max(1, (position + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUEST')")
    public CommentView add(Long postId, Long authorId, String content, Long parentId) {
        Post post = postRepository.findByIdForComment(postId).orElseThrow(PostService::notFound);
        var author = userRepository.findById(authorId).orElseThrow();
        Comment comment = commentRepository.save(parentId == null
                ? new Comment(post, author, content)
                : Comment.reply(findParent(postId, parentId), author, content));
        CommitLog.afterCommit(() -> log.info("댓글 등록 post={} comment={}", postId, comment.getId()));
        return view(comment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUEST')")
    public CommentView update(Long postId, Long commentId, AccountPrincipal actor, String content, long version) {
        Comment comment = findManageable(postId, commentId, actor);
        requireVersion(comment, version);
        comment.edit(content);
        commentRepository.flush(); // 응답에 갱신된 버전을 담는다.
        CommitLog.afterCommit(() -> log.info("댓글 수정 post={} comment={}", postId, commentId));
        return view(comment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUEST')")
    public void delete(Long postId, Long commentId, AccountPrincipal actor, long version) {
        Comment comment = findManageable(postId, commentId, actor);
        requireVersion(comment, version);
        comment.markDeleted();
        CommitLog.afterCommit(() -> log.info("댓글 삭제 post={} comment={}", postId, commentId));
    }

    /** 답글은 같은 글의 삭제되지 않은 일반 댓글에만 단다. */
    private Comment findParent(Long postId, Long parentId) {
        Comment parent = commentRepository.findByIdAndPostId(parentId, postId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(CommentService::notFound);
        if (parent.isReply()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PARENT", "답글에는 답글을 달 수 없습니다.");
        }
        return parent;
    }

    /** 관리자나 작성자 본인만 다룰 수 있고, 삭제된 댓글은 없는 것으로 본다. */
    private Comment findManageable(Long postId, Long commentId, AccountPrincipal actor) {
        Comment comment = commentRepository.findByIdAndPostId(commentId, postId)
                .orElseThrow(CommentService::notFound);
        if (!actor.isAdmin() && !comment.isWrittenBy(actor.getId())) {
            throw new AccessDeniedException("본인 댓글이 아닙니다.");
        }
        if (comment.isDeleted()) {
            throw notFound();
        }
        return comment;
    }

    private static void requireVersion(Comment comment, long version) {
        if (comment.getVersion() != version) {
            throw new EditConflictException();
        }
    }

    private static CommentView view(Comment comment) {
        var author = comment.getAuthor();
        var parent = comment.getParent();
        return new CommentView(comment.getId(), parent == null ? null : parent.getId(), author.getId(), author.getUsername(), comment.getContent(),
                comment.getCreatedAt(), comment.getDeletedAt(), comment.getVersion());
    }

    private static NotFoundException notFound() {
        return new NotFoundException("댓글을 찾을 수 없습니다.");
    }
}
