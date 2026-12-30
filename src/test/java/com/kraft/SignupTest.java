package com.kraft;

import com.kraft.domain.user.User;
import com.kraft.service.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SignupTest extends IntegrationTest {

    private final MockHttpSession session = new MockHttpSession();

    private ResultActions api(String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/signup/" + path).with(csrf()).session(session)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions signup(String email, String nickname, String confirm, MockHttpSession from) throws Exception {
        return mvc.perform(post("/signup").with(csrf()).session(from).param("email", email)
                .param("nickname", nickname).param("password", PASSWORD).param("passwordConfirm", confirm));
    }

    private static String codeIn(SimpleMailMessage message) {
        return message.getText().replaceAll("(?s)^인증번호: (\\d{6}).*", "$1");
    }

    @Test
    void verifiedEmailCanSignUpOnlyFromTheSameSession() throws Exception {
        String email = "flow@example.com";
        signup(email, "새회원", PASSWORD, session).andExpect(status().isBadRequest());

        api("email-code", "{\"email\":\"" + email + "\"}").andExpect(status().isNoContent());
        var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        String code = codeIn(sent.getValue());
        String wrong = code.equals("000000") ? "111111" : "000000";
        api("email-code", "{\"email\":\"" + email + "\"}").andExpect(status().isTooManyRequests());
        api("email-verification", "{\"email\":\"" + email + "\",\"code\":\"" + wrong + "\"}")
                .andExpect(status().isBadRequest());
        api("email-verification", "{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}")
                .andExpect(status().isNoContent());

        signup(email, "새회원", PASSWORD, new MockHttpSession()).andExpect(status().isBadRequest());
        signup(email, "새회원", "different-password", session).andExpect(status().isBadRequest());
        signup(email, "손님", PASSWORD, session).andExpect(status().isConflict());
        assertThat(users.count()).isEqualTo(2);
        signup(email, "새회원", PASSWORD, session).andExpect(redirectedUrl("/login?registered"));
        assertThat(users.count()).isEqualTo(3);
    }

    @Test
    void takenEmailAndNicknameAreReported() throws Exception {
        api("email-code", "{\"email\":\"GUEST@example.com\"}").andExpect(status().isConflict());
        api("nickname-check", "{\"nickname\":\" 손님 \"}").andExpect(jsonPath("$.available").value(false));
        api("nickname-check", "{\"nickname\":\"처음\"}").andExpect(jsonPath("$.available").value(true));
        users.save(User.guest("abc@example.com", "Abc", "x"));
        api("nickname-check", "{\"nickname\":\"ABC\"}").andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void codesExpireAndStopAfterFiveWrongTries() {
        JavaMailSender sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(sender);
        var clock = new MovingClock();
        var service = new EmailVerificationService(provider, "from@example.com", clock);
        var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);

        service.send("a@example.com");
        verify(sender).send(sent.capture());
        clock.now = clock.now.plus(Duration.ofMinutes(5));
        assertThat(service.verify("a@example.com", codeIn(sent.getValue()))).isFalse();

        service.send("a@example.com");
        verify(sender, org.mockito.Mockito.times(2)).send(sent.capture());
        String code = codeIn(sent.getValue());
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThat(service.verify("a@example.com", wrong)).isFalse();
        }
        assertThat(service.verify("a@example.com", code)).isFalse();
    }

    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
