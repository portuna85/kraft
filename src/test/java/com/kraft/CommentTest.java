package com.kraft;

import com.kraft.domain.comment.Comment;
import com.kraft.domain.post.Post;
import com.kraft.service.CommentService;
import com.kraft.service.PostService;
import com.kraft.web.error.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CommentTest extends IntegrationTest {

    @Autowired CommentService commentService;
    @Autowired PostService postService;

    Post post;

    @BeforeEach
    void createPost() {
        post = posts.save(new Post(admin, "제목", "본문"));
    }

    private MockHttpServletRequestBuilder comment(Long postId, String content) {
        return post("/api/v1/posts/" + postId + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"" + content + "\"}");
    }

    @Test
    void c01_onlyMembersComment() throws Exception {
        mvc.perform(comment(post.getId(), "방문자").with(csrf()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(comment(post.getId(), "손님 댓글").with(csrf()).with(as(guest)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.authorName").value("손님"));
        mvc.perform(comment(post.getId(), "주인 답글").with(csrf()).with(as(admin)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.authorName").value("주인"));
        assertThat(comments.count()).isEqualTo(2);
    }

    @Test
    void c02_onlyAuthorOrAdminEditsAndDeletes() throws Exception {
        Comment own = comments.save(new Comment(post, guest, "내 댓글"));
        Comment others = comments.save(new Comment(post, admin, "남 댓글"));
        Post otherPost = posts.save(new Post(admin, "다른 글", "본문"));
        String base = "/api/v1/posts/" + post.getId() + "/comments/";

        mvc.perform(edit(base + others.getId(), "가로채기", 0).with(as(guest)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete(base + others.getId() + "?version=0").with(as(guest)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/posts/" + otherPost.getId() + "/comments/" + own.getId() + "?version=0")
                .with(as(admin)).with(csrf())).andExpect(status().isNotFound());

        mvc.perform(edit(base + own.getId(), "고친 댓글", 0).with(as(guest)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value("고친 댓글"));
        mvc.perform(edit(base + own.getId(), "  ", 1).with(as(guest)).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(edit(base + own.getId(), "관리자 수정", 1).with(as(admin)).with(csrf())).andExpect(status().isOk());

        mvc.perform(delete(base + own.getId() + "?version=2").with(as(guest)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete(base + others.getId() + "?version=0").with(as(admin)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(edit(base + own.getId(), "되살리기", 3).with(as(guest)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete(base + own.getId() + "?version=3").with(as(admin)).with(csrf())).andExpect(status().isNotFound());

        assertThat(comments.count()).isEqualTo(2);
        mvc.perform(get("/posts/" + post.getId()).with(as(admin)))
                .andExpect(content().string(containsString("삭제된 댓글입니다.")))
                .andExpect(content().string(containsString(">댓글 0</h2>")))
                .andExpect(content().string(containsString("글과 댓글 0개")))
                .andExpect(content().string(not(containsString("관리자 수정"))))
                .andExpect(content().string(not(containsString("남 댓글"))))
                .andExpect(content().string(not(containsString("comments/" + own.getId()))));
    }

    @Test
    void commentButtonsVisibleToOwnerOrAdminOnly() throws Exception {
        Comment others = comments.save(new Comment(post, admin, "남 댓글"));
        String url = "/api/v1/posts/" + post.getId() + "/comments/" + others.getId();
        mvc.perform(get("/posts/" + post.getId()).with(as(guest)))
                .andExpect(content().string(not(containsString(url))));
        mvc.perform(get("/posts/" + post.getId()).with(as(admin)))
                .andExpect(content().string(containsString(url)));
    }

    private MockHttpServletRequestBuilder edit(String url, String content, long version) {
        return put(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"" + content + "\",\"version\":" + version + "}");
    }

    @Test
    void c03_missingAndDeletedPosts() throws Exception {
        mvc.perform(comment(999999L, "x").with(csrf()).with(as(guest))).andExpect(status().isNotFound());
        comments.save(new Comment(post, guest, "함께 삭제"));
        mvc.perform(delete("/api/v1/posts/" + post.getId() + "?version=0").with(as(admin)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(comments.count()).isZero();
    }

    @Test
    void c03_concurrentDeleteAndCommentLeaveNoOrphans() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 20; i++) {
                Long id = posts.save(new Post(admin, "경쟁", "본문")).getId();
                var start = new CountDownLatch(1);
                Future<?> add = pool.submit(() -> {
                    asRole("ROLE_GUEST");
                    start.await();
                    try {
                        commentService.add(id, guest.getId(), "동시 댓글", null);
                    } catch (NotFoundException deletedFirst) {
                        // 삭제가 먼저 끝난 경우의 정상 결과
                    }
                    return null;
                });
                Future<?> remove = pool.submit(() -> {
                    asRole("ROLE_ADMIN");
                    start.await();
                    postService.delete(id, 0);
                    return null;
                });
                start.countDown();
                add.get();
                remove.get();
                assertThat(posts.existsById(id)).isFalse();
            }
        }
        assertThat(comments.count()).isZero();
    }

    private static void asRole(String role) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("t", null, role));
    }

    @Test
    void s01_missingCsrfTokenIsRejected() throws Exception {
        mvc.perform(post("/api/v1/posts").with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"content\":\"c\"}")).andExpect(status().isForbidden());
        mvc.perform(comment(post.getId(), "x").with(as(guest))).andExpect(status().isForbidden());
        assertThat(posts.count()).isEqualTo(1);
        assertThat(comments.count()).isZero();
    }

    @Test
    void s02_scriptIsTextAndLengthLimitsHold() throws Exception {
        String script = "<script>alert(1)</script>";
        mvc.perform(comment(post.getId(), script).with(csrf()).with(as(guest))).andExpect(status().isCreated());
        mvc.perform(get("/posts/" + post.getId()))
                .andExpect(content().string(not(containsString(script))))
                .andExpect(content().string(containsString("&lt;script&gt;")));
        for (String bad : new String[]{"", "   ", "가".repeat(1001), "😀".repeat(1001)}) {
            mvc.perform(comment(post.getId(), bad).with(csrf()).with(as(guest))).andExpect(status().isBadRequest());
        }
        for (String good : new String[]{"가".repeat(1000), "😀".repeat(1000)}) {
            mvc.perform(comment(post.getId(), good).with(csrf()).with(as(guest))).andExpect(status().isCreated());
        }
        assertThat(comments.count()).isEqualTo(3);

        postLength("😀".repeat(100), "가".repeat(20_000), 201); // 100자, 60,000바이트
        postLength("가".repeat(101), "본문", 400);
        postLength("제목", "가".repeat(20_000) + "a", 400);
        postLength("  ", "본문", 400);
    }

    private void postLength(String title, String content, int expected) throws Exception {
        mvc.perform(post("/api/v1/posts").with(as(admin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"content\":\"" + content + "\"}"))
                .andExpect(status().is(expected));
    }

    private MockHttpServletRequestBuilder reply(Long postId, Long parentId) {
        return post("/api/v1/posts/" + postId + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"답글\",\"parentId\":" + parentId + "}");
    }

    @Test
    void repliesAreAllowedOnlyUnderLiveTopLevelCommentsOfTheSamePost() throws Exception {
        Comment root = comments.save(new Comment(post, admin, "부모"));
        Comment child = comments.save(Comment.reply(root, guest, "자식"));
        Comment deleted = new Comment(post, guest, "지운 댓글");
        deleted.markDeleted();
        comments.save(deleted);
        Post otherPost = posts.save(new Post(admin, "다른 글", "본문"));

        mvc.perform(reply(post.getId(), root.getId()).with(csrf()).with(as(guest))).andExpect(status().isCreated());
        mvc.perform(reply(post.getId(), child.getId()).with(csrf()).with(as(guest)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARENT"));
        mvc.perform(reply(post.getId(), deleted.getId()).with(csrf()).with(as(guest))).andExpect(status().isNotFound());
        mvc.perform(reply(otherPost.getId(), root.getId()).with(csrf()).with(as(guest))).andExpect(status().isNotFound());
        assertThat(comments.count()).isEqualTo(4);

        // 답글 버튼은 로그인한 회원에게, 삭제되지 않은 일반 댓글에만 보인다.
        mvc.perform(get("/posts/" + post.getId()))
                .andExpect(content().string(not(containsString("data-reply"))));
        mvc.perform(get("/posts/" + post.getId()).with(as(guest)))
                .andExpect(content().string(containsString("data-parent=\"" + root.getId() + "\"")))
                .andExpect(content().string(not(containsString("data-parent=\"" + child.getId() + "\""))))
                .andExpect(content().string(not(containsString("data-parent=\"" + deleted.getId() + "\""))));

        // 부모를 지워도 답글은 남고, 글을 지우면 함께 지워진다.
        mvc.perform(delete("/api/v1/posts/" + post.getId() + "/comments/" + root.getId() + "?version=0")
                .with(as(admin)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/posts/" + post.getId()))
                .andExpect(content().string(containsString("자식")))
                .andExpect(content().string(not(containsString("부모"))));
        mvc.perform(delete("/api/v1/posts/" + post.getId() + "?version=0").with(as(admin)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(comments.count()).isZero();
    }

    @Test
    void repliesFollowTheirParentAcrossPages() throws Exception {
        Comment first = null;
        Comment last = null;
        for (int i = 1; i <= 20; i++) {
            last = comments.save(new Comment(post, guest, "댓글-%02d".formatted(i)));
            if (first == null) {
                first = last;
            }
        }
        // 첫 댓글의 답글은 1페이지에 끼어들고, 스무 번째 댓글은 2페이지로 밀린다.
        mvc.perform(reply(post.getId(), first.getId()).with(csrf()).with(as(guest)))
                .andExpect(jsonPath("$.page").value(1));
        mvc.perform(get("/posts/" + post.getId()))
                .andExpect(content().string(matchesPattern("(?s).*댓글-01.*↳ 답글.*댓글-02.*")))
                .andExpect(content().string(not(containsString("댓글-20"))));
        mvc.perform(reply(post.getId(), last.getId()).with(csrf()).with(as(guest)))
                .andExpect(jsonPath("$.page").value(2));
        mvc.perform(get("/posts/" + post.getId()).param("commentPage", "2"))
                .andExpect(content().string(matchesPattern("(?s).*댓글-20.*↳ 답글.*")));
    }

    @Test
    void commentsArePagedOldestFirst() throws Exception {
        for (int i = 1; i <= 21; i++) {
            comments.save(new Comment(post, guest, "댓글-%02d".formatted(i)));
        }
        mvc.perform(get("/posts/" + post.getId())).andExpect(content().string(containsString("댓글-20")))
                .andExpect(content().string(not(containsString("댓글-21"))));
        mvc.perform(get("/posts/" + post.getId()).param("commentPage", "2"))
                .andExpect(content().string(containsString("댓글-21")));
    }
}
