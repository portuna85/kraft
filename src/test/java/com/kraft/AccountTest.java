package com.kraft;

import com.kraft.domain.user.Role;
import com.kraft.service.AccountService;
import com.kraft.web.page.AccountController;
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
    void a01_signupIgnoresRoleAndRejectsDuplicates() throws Exception {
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
    void a02_adminBootstrapNeverPromotesOrDuplicates() {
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
    void a03_loginAndLogout() throws Exception {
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
    void loginReturnsToThePostTheVisitorCameFrom() throws Exception {
        var session = new MockHttpSession();
        mvc.perform(get("/login").param("postId", "7").session(session)).andExpect(status().isOk());
        mvc.perform(post("/login").with(csrf()).session(session)
                        .param("email", "guest@example.com").param("password", PASSWORD))
                .andExpect(redirectedUrl("/posts/7"));
    }
}
