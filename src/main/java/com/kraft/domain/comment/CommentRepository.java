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
                c.id, a.id, a.username, c.content, c.createdAt, c.deletedAt, c.version)
            from Comment c join c.author a where c.post.id = :postId order by c.id asc""",
            countQuery = "select count(c) from Comment c where c.post.id = :postId")
    Page<CommentView> findViews(@Param("postId") Long postId, Pageable pageable);

    long countByPostIdAndDeletedAtIsNull(Long postId);

    long countByPostIdAndIdLessThanEqual(Long postId, Long id);

    Optional<Comment> findByIdAndPostId(Long id, Long postId);
}
