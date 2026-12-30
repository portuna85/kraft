package com.kraft.domain.post;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PostRepository extends JpaRepository<Post, Long> {
    @Query(value = """
            select new com.kraft.domain.post.PostSummary(p.id, p.title, a.username, p.createdAt)
            from Post p join p.author a order by p.id desc""",
            countQuery = "select count(p) from Post p")
    Page<PostSummary> findSummaries(Pageable pageable);

    @EntityGraph(attributePaths = "author")
    Optional<Post> findWithAuthorById(Long id);

    /** 댓글 등록 중에 글이 삭제되지 않도록 공유 잠금을 건다. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select p from Post p where p.id = :id")
    Optional<Post> findByIdForComment(@Param("id") Long id);
}
