package com.kraft;

import com.kraft.domain.post.Post;
import com.kraft.service.PostService;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.persistence.EntityManagerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PostTest extends IntegrationTest {

    @Autowired PostService postService;
    @Autowired EntityManagerFactory emf;

    private static final String BODY = """
            {"title":"새 제목","content":"새 본문","version":0,"authorId":999999}""";

    private Post savedPost() {
        return posts.save(new Post(admin, "원래 제목", "원래 본문"));
    }

    @Test
    @DisplayName("글은 누구나 읽고 관리 도구는 관리자에게만 보인다")
    void everyoneReadsPostsButOnlyAdminSeesTools() throws Exception {
        Long id = savedPost().getId();
        for (var request : new org.springframework.test.web.servlet.request.RequestPostProcessor[]{
                r -> r, as(guest)}) {
            mvc.perform(get("/").with(request)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("원래 제목")))
                    .andExpect(content().string(not(containsString("글쓰기"))));
            mvc.perform(get("/posts/" + id).with(request)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("원래 본문")))
                    .andExpect(content().string(not(containsString("글 삭제"))));
        }
        mvc.perform(get("/posts/" + id).with(as(admin)))
                .andExpect(content().string(containsString("글 삭제")))
                .andExpect(content().string(containsString("글쓰기")));
        mvc.perform(get("/admin/posts/" + id + "/edit").with(as(admin)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("원래 본문")));
        mvc.perform(get("/admin/posts/new").with(as(guest))).andExpect(status().isForbidden());
        mvc.perform(get("/posts/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/posts/abc")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("일반 회원은 글을 변경할 수 없다")
    void guestCannotChangePosts() throws Exception {
        Post post = posts.findById(savedPost().getId()).orElseThrow();
        String url = "/api/v1/posts/" + post.getId();
        for (var request : new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[]{
                post("/api/v1/posts"), put(url), delete(url + "?version=0")}) {
            mvc.perform(request.with(as(guest)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        assertThat(posts.count()).isEqualTo(1);
        assertThat(posts.findById(post.getId()).orElseThrow()).satisfies(after -> {
            assertThat(after.getTitle()).isEqualTo("원래 제목");
            assertThat(after.getModifiedAt()).isEqualTo(post.getModifiedAt());
        });
    }

    @Test
    @DisplayName("웹 계층 없이도 서비스가 일반 회원을 거부한다")
    void serviceRejectsGuestWithoutWebLayer() {
        Long id = savedPost().getId();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("guest", null, "ROLE_GUEST"));
        assertThatThrownBy(() -> postService.create(guest.getId(), "t", "c")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> postService.update(id, "t", "c", 0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> postService.delete(id, 0)).isInstanceOf(AccessDeniedException.class);
        assertThat(posts.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("관리자는 글을 작성하고 수정하고 삭제한다")
    void adminCreatesUpdatesAndDeletesPosts() throws Exception {
        mvc.perform(post("/api/v1/posts").with(as(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber());
        Post post = posts.findAll().getFirst();
        assertThat(posts.findWithAuthorById(post.getId()).orElseThrow().getAuthor().getId()).isEqualTo(admin.getId());

        mvc.perform(put("/api/v1/posts/" + post.getId()).with(as(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"고친 제목","content":"고친 본문","version":0}"""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("고친 제목"));
        mvc.perform(delete("/api/v1/posts/" + post.getId() + "?version=1").with(as(admin)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/posts/" + post.getId() + "?version=1").with(as(admin)).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(posts.count()).isZero();
    }

    @Test
    @DisplayName("마지막을 넘는 페이지는 404다")
    void pagesBeyondTheLastOneAreMissing() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        Long id = savedPost().getId();
        for (String page : new String[]{"0", "-1", "1"}) {
            mvc.perform(get("/").param("page", page)).andExpect(status().isOk());
            mvc.perform(get("/posts/" + id).param("commentPage", page)).andExpect(status().isOk());
        }
        for (String page : new String[]{"2", "2147483647", "99999999999"}) {
            mvc.perform(get("/").param("page", page)).andExpect(status().isNotFound());
            mvc.perform(get("/posts/" + id).param("commentPage", page)).andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("글 목록은 작성자별 추가 조회 없이 페이지를 나눈다")
    void postListPagesWithoutPerAuthorQueries() throws Exception {
        for (int i = 1; i <= 12; i++) {
            posts.save(new Post(i % 2 == 0 ? admin : guest, "글-%02d".formatted(i), "본문"));
        }
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        mvc.perform(get("/")).andExpect(content().string(containsString("글-12")))
                .andExpect(content().string(containsString("글-03")))
                .andExpect(content().string(not(containsString("글-02"))));
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2); // 목록 + 건수
        mvc.perform(get("/").param("page", "2")).andExpect(content().string(containsString("글-02")))
                .andExpect(content().string(containsString("글-01")))
                .andExpect(content().string(not(containsString("글-03"))));
    }
}
