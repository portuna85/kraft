package com.kraft;

import com.kraft.admin.AdminCommand;
import com.kraft.domain.user.Role;
import com.kraft.service.AccountService;
import com.kraft.web.page.AccountController;
import jakarta.validation.Validator;
import org.springframework.mock.env.MockEnvironment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountTest extends IntegrationTest {

    @Autowired AccountService accountService;
    @Autowired Validator validator;

    private int signups;

    private org.springframework.test.web.servlet.ResultActions signup(String email, String password) throws Exception {
        var session = new MockHttpSession();
        AccountController.markVerified(session, email);
        return mvc.perform(post("/signup").with(csrf()).session(session)
                .param("email", email).param("nickname", "회원" + ++signups).param("password", password)
                .param("passwordConfirm", password)
                .param("role", "ADMIN"));
    }

    @Test
    @DisplayName("가입은 요청한 역할을 무시하고 중복을 거부한다")
    void signupIgnoresRequestedRoleAndRejectsDuplicates() throws Exception {
        signup("  New@Example.com ", PASSWORD).andExpect(redirectedUrl("/login?registered"));
        assertThat(users.findByEmail("new@example.com")).get()
                .satisfies(u -> {
                    assertThat(u.getRole()).isEqualTo(Role.GUEST);
                    assertThat(u.getPasswordHash()).doesNotContain(PASSWORD);
                });
        signup("NEW@example.com", PASSWORD).andExpect(status().isConflict());
        signup("short@example.com", "1234").andExpect(status().isBadRequest());
        signup("long@example.com", "가".repeat(25)).andExpect(status().isBadRequest());
        assertThat(users.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("관리자 생성은 기존 계정을 승격하거나 중복 생성하지 않는다")
    void adminBootstrapNeverPromotesOrDuplicates() {
        assertThatThrownBy(() -> accountService.createAdmin("other@example.com", "둘", PASSWORD))
                .isInstanceOf(IllegalStateException.class);
        users.delete(admin);
        assertThatThrownBy(() -> accountService.createAdmin("guest@example.com", "둘", PASSWORD))
                .isInstanceOf(IllegalStateException.class);
        assertThat(users.findByEmail("guest@example.com").orElseThrow().getRole()).isEqualTo(Role.GUEST);

        accountService.createAdmin("owner@example.com", "주인", PASSWORD);
        assertThatThrownBy(() -> accountService.createAdmin("owner2@example.com", "둘", PASSWORD))
                .isInstanceOf(IllegalStateException.class);
        // 동시 실행이 서비스 검사를 통과해도 DB가 두 번째 관리자를 거부한다.
        assertThatThrownBy(() -> users.saveAndFlush(
                com.kraft.domain.user.User.admin("race@example.com", "둘", "x")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("로그인 실패는 계정 존재를 알리지 않고 로그아웃하면 세션이 끝난다")
    void loginFailureHidesAccountExistenceAndLogoutEndsSession() throws Exception {
        for (String email : new String[]{"guest@example.com", "nobody@example.com"}) {
            mvc.perform(post("/login").with(csrf()).param("email", email).param("password", "wrong-password"))
                    .andExpect(redirectedUrl("/login?error")).andExpect(unauthenticated());
        }
        var session = (MockHttpSession) mvc.perform(post("/login").with(csrf())
                        .param("email", "ADMIN@example.com").param("password", PASSWORD))
                .andExpect(authenticated().withRoles("ADMIN"))
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/admin/posts/new").session(session)).andExpect(status().isOk());

        mvc.perform(post("/logout").with(csrf()).session(session)).andExpect(redirectedUrl("/"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/admin/posts/new")).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("비밀번호 재설정은 닉네임 없이 되고 다른 정보는 바꾸지 않는다")
    void passwordResetNeedsNoNicknameAndChangesNothingElse() {
        run("reset-password", "admin@example.com", "new-password-1");
        assertThat(encoder.matches("new-password-1",
                users.findById(admin.getId()).orElseThrow().getPasswordHash())).isTrue();

        for (String[] bad : new String[][]{
                {"reset-password", "guest@example.com"}, {"reset-password", "nobody@example.com"},
                {"create", "another@example.com"}, {"delete", "admin@example.com"}}) {
            assertThatThrownBy(() -> run(bad[0], bad[1], "new-password-2"))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(users.count()).isEqualTo(2);
        assertThat(encoder.matches(PASSWORD, users.findById(guest.getId()).orElseThrow().getPasswordHash())).isTrue();
    }

    private void run(String action, String email, String password) {
        var environment = new MockEnvironment().withProperty("KRAFT_ADMIN_ACTION", action)
                .withProperty("KRAFT_ADMIN_EMAIL", email).withProperty("KRAFT_ADMIN_PASSWORD", password)
                .withProperty("KRAFT_ADMIN_NICKNAME", action.equals("create") ? "관리2" : "가".repeat(99));
        new AdminCommand(accountService, validator, environment).run(null);
    }

    @Test
    @DisplayName("일반 로그인은 이전 글을 잊고 실패 후 재시도는 유지한다")
    void plainLoginForgetsThePostButRetryKeepsIt() throws Exception {
        var session = new MockHttpSession();
        mvc.perform(get("/login").param("postId", "7").param("commentPage", "3").session(session));
        mvc.perform(get("/login").param("error", "").session(session));
        mvc.perform(post("/login").with(csrf()).session(session)
                        .param("email", "guest@example.com").param("password", PASSWORD))
                .andExpect(redirectedUrl("/posts/7?commentPage=3"));

        var other = new MockHttpSession();
        mvc.perform(get("/login").param("postId", "7").session(other));
        mvc.perform(get("/login").session(other));
        mvc.perform(post("/login").with(csrf()).session(other)
                        .param("email", "guest@example.com").param("password", PASSWORD))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    @DisplayName("로그인하면 보던 글로 돌아간다")
    void loginReturnsToThePostTheVisitorCameFrom() throws Exception {
        var session = new MockHttpSession();
        mvc.perform(get("/login").param("postId", "7").session(session)).andExpect(status().isOk());
        mvc.perform(post("/login").with(csrf()).session(session)
                        .param("email", "guest@example.com").param("password", PASSWORD))
                .andExpect(redirectedUrl("/posts/7"));
    }
}
