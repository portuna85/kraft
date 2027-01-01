package com.kraft;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.service.PostService;
import com.kraft.web.page.AccountController;
import org.springframework.mock.web.MockHttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

class LoggingTest extends IntegrationTest {

    @Autowired PostService postService;
    @Autowired TransactionTemplate transaction;

    @Test
    @DisplayName("변경 기록은 커밋 후에만 남긴다")
    void changesAreLoggedOnlyAfterCommit() {
        var principal = new AccountPrincipal(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        try (var service = new LogCapture(PostService.class.getName())) {
            transaction.executeWithoutResult(status -> {
                postService.create(admin.getId(), "취소", "본문");
                status.setRollbackOnly();
            });
            assertThat(service.messages()).isEmpty();

            Long id = postService.create(admin.getId(), "저장", "본문");
            assertThat(service.messages()).containsExactly("글 등록 post=" + id);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("보안 이벤트는 인증 정보 없이 기록한다")
    void securityEventsAreLoggedWithoutCredentials() throws Exception {
        try (var security = new LogCapture("kraft.security")) {
            mvc.perform(post("/login").with(csrf()).param("email", "guest@example.com").param("password", "wrong-pass"));
            mvc.perform(post("/login").with(csrf()).param("email", "guest@example.com").param("password", PASSWORD));
            mvc.perform(delete("/api/v1/posts/1").with(as(guest)).with(csrf()));
            mvc.perform(delete("/api/v1/posts/1").with(as(admin)));
            var session = new MockHttpSession();
            AccountController.markVerified(session, "new@example.com");
            mvc.perform(post("/signup").with(csrf()).session(session).param("email", "new@example.com")
                    .param("nickname", "새회원").param("password", PASSWORD).param("passwordConfirm", PASSWORD));

            assertThat(security.messages())
                    .anyMatch(m -> m.startsWith("로그인 실패"))
                    .contains("로그인 성공 account=" + guest.getId())
                    .anyMatch(m -> m.startsWith("권한 거부"))
                    .anyMatch(m -> m.startsWith("CSRF 실패"))
                    .anyMatch(m -> m.startsWith("가입 account="))
                    .noneMatch(m -> m.contains("@example.com") || m.contains(PASSWORD) || m.contains("wrong-pass"));
        }
    }

    @Test
    @DisplayName("접근 로그에는 요청·사용자 ID를 남기고 쿼리 문자열은 남기지 않는다")
    void accessLogCarriesRequestAndUserIdButNoQueryString() throws Exception {
        try (var access = new LogCapture("kraft.access")) {
            mvc.perform(delete("/api/v1/posts/999?secret=1&version=0").with(as(admin)).with(csrf()))
                    .andExpect(header().exists("X-Request-Id"));

            assertThat(access.events()).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage())
                        .startsWith("method=DELETE path=/api/v1/posts/999 status=404")
                        .doesNotContain("secret");
                assertThat(event.getMDCPropertyMap())
                        .containsEntry("userId", admin.getId().toString())
                        .containsKeys("requestId", "ip");
            });
        }
    }

    @Test
    @DisplayName("로그를 종류별 파일에 남긴다")
    void writesEachLogFile() throws Exception {
        mvc.perform(post("/login").with(csrf()).param("email", "nobody@example.com").param("password", "wrong-pass"));

        Path dir = Path.of(System.getenv("KRAFT_LOG_DIR"));
        for (String name : new String[]{"kraft.log", "kraft-error.log", "kraft-access.log", "kraft-security.log"}) {
            assertThat(dir.resolve(name)).exists();
        }
        assertThat(Files.readString(dir.resolve("kraft-security.log"))).contains("로그인 실패");
    }
}
