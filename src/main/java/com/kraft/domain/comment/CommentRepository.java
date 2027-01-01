package com.kraft.domain.comment;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CommentRepository extends JpaRepository<Comment, Long> {
    @Query(value = """
            select new com.kraft.domain.comment.CommentView(
                c.id, c.parent.id, a.id, a.username, c.content, c.createdAt, c.deletedAt, c.version)
            from Comment c join c.author a where c.post.id = :postId
            order by coalesce(c.parent.id, c.id), c.id""",
            countQuery = "select count(c) from Comment c where c.post.id = :postId")
    Page<CommentView> findViews(@Param("postId") Long postId, Pageable pageable);

    long countByPostIdAndDeletedAtIsNull(Long postId);

    /** 화면 순서에서 해당 댓글까지의 행 수. */
    @Query("""
            select count(c) from Comment c where c.post.id = :postId
            and (coalesce(c.parent.id, c.id) < :threadId
                 or (coalesce(c.parent.id, c.id) = :threadId and c.id <= :commentId))""")
    long countUpTo(@Param("postId") Long postId, @Param("threadId") Long threadId,
                   @Param("commentId") Long commentId);

    Optional<Comment> findByIdAndPostId(Long id, Long postId);
}
