package com.kraft;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.domain.comment.Comment;
import com.kraft.domain.post.Post;
import com.kraft.service.CommentService;
import com.kraft.service.PostService;
import com.kraft.web.error.EditConflictException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EditConflictTest extends IntegrationTest {

    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired PlatformTransactionManager transactionManager;

    private ResultActions save(Long id, String title, String version) throws Exception {
        return mvc.perform(put("/api/v1/posts/" + id).with(as(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\",\"content\":\"본문\"" + version + "}"));
    }

    @Test
    @DisplayName("같은 버전에서 두 번째 저장은 거부한다")
    void secondSaveFromTheSameVersionIsRejected() throws Exception {
        Long id = posts.save(new Post(admin, "원래", "본문")).getId();
        save(id, "첫 저장", ",\"version\":0").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        save(id, "늦은 저장", ",\"version\":0").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EDIT_CONFLICT"));
        save(id, "버전 없음", "").andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/posts/" + id + "?version=0").with(as(admin)).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/posts/" + id).with(as(admin)).with(csrf())).andExpect(status().isBadRequest());
        assertThat(posts.findById(id).orElseThrow().getTitle()).isEqualTo("첫 저장");
    }

    @Test
    @DisplayName("조회와 커밋 사이의 동시 변경은 거부한다")
    void concurrentChangeBetweenReadAndCommitIsRejected() {
        login();
        Long id = posts.save(new Post(admin, "원래", "본문")).getId();
        var transaction = new TransactionTemplate(transactionManager);
        // 서비스와 같은 격리 수준이어야 버전 불일치로 드러난다.
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try (var other = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                Post stale = posts.findById(id).orElseThrow();
                run(other, () -> {
                    login();
                    postService.update(id, "먼저 커밋", "본문", 0);
                });
                stale.update("늦은 커밋", "본문");
            })).isInstanceOf(OptimisticLockingFailureException.class);
        }
        assertThat(posts.findById(id).orElseThrow().getTitle()).isEqualTo("먼저 커밋");
    }

    @Test
    @DisplayName("삭제된 댓글의 내용과 삭제 시각은 바뀌지 않는다")
    void deletedCommentKeepsContentAndDeletionTime() {
        var actor = login();
        Post post = posts.save(new Post(admin, "제목", "본문"));
        Long id = comments.save(new Comment(post, admin, "원문")).getId();
        commentService.delete(post.getId(), id, actor, 0);
        var deletedAt = comments.findById(id).orElseThrow().getDeletedAt();

        assertThatThrownBy(() -> commentService.update(post.getId(), id, actor, "뒤늦은 수정", 0))
                .isNotInstanceOf(EditConflictException.class).hasMessageContaining("댓글을 찾을 수 없습니다");
        assertThat(comments.findById(id).orElseThrow()).satisfies(comment -> {
            assertThat(comment.getContent()).isEqualTo("원문");
            assertThat(comment.getDeletedAt()).isEqualTo(deletedAt);
        });
    }

    @Test
    @DisplayName("등록한 댓글의 페이지는 삭제 표시 행까지 세어 알려 준다")
    void createdCommentReportsItsPageIncludingDeletedRows() throws Exception {
        Post post = posts.save(new Post(admin, "제목", "본문"));
        for (int i = 0; i < 19; i++) {
            var comment = new Comment(post, guest, "c" + i);
            if (i == 0) {
                comment.markDeleted();
            }
            comments.save(comment);
        }
        for (int expected : new int[]{1, 2}) { // 20번째, 21번째
            mvc.perform(post("/api/v1/posts/" + post.getId() + "/comments").with(as(guest)).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"새 댓글\"}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.page").value(expected));
        }
    }

    private AccountPrincipal login() {
        var principal = new AccountPrincipal(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        return principal;
    }

    private static void run(java.util.concurrent.ExecutorService executor, Runnable task) {
        try {
            executor.submit(task).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
