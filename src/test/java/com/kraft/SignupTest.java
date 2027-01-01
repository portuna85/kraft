package com.kraft;

import com.kraft.domain.user.User;
import com.kraft.service.AccountService;
import com.kraft.service.EmailVerificationService;
import com.kraft.service.EmailVerificationService.SendResult;
import com.kraft.web.page.AccountController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.junit.jupiter.api.DisplayName;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SignupTest extends IntegrationTest {

    private final MockHttpSession session = new MockHttpSession();

    @Autowired AccountService accountService;
    @MockitoSpyBean PasswordEncoder passwords;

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
    @DisplayName("인증한 이메일은 같은 세션에서만 가입할 수 있다")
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
    @DisplayName("이미 쓰는 이메일과 닉네임을 알려 준다")
    void takenEmailAndNicknameAreReported() throws Exception {
        api("email-code", "{\"email\":\"GUEST@example.com\"}").andExpect(status().isConflict());
        api("nickname-check", "{\"nickname\":\" 손님 \"}").andExpect(jsonPath("$.available").value(false));
        api("nickname-check", "{\"nickname\":\"처음\"}").andExpect(jsonPath("$.available").value(true));
        users.save(User.guest("abc@example.com", "Abc", "x"));
        api("nickname-check", "{\"nickname\":\"ABC\"}").andExpect(jsonPath("$.available").value(false));
    }

    @Test
    @DisplayName("발송과 확인은 같은 잘못된 이메일을 거부한다")
    void sendAndVerifyRejectTheSameInvalidEmails() throws Exception {
        String tooLong = "a".repeat(64) + "@" + ("b".repeat(63) + ".").repeat(3) + "com";
        for (String email : List.of("not-an-email", tooLong)) {
            api("email-code", "{\"email\":\"" + email + "\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
            api("email-verification", "{\"email\":\"" + email + "\",\"code\":\"123456\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        }
    }

    @Test
    @DisplayName("인증번호는 만료되고 다섯 번 틀리면 쓸 수 없다")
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

    @Test
    @DisplayName("재발송에 실패해도 이미 받은 인증번호는 유지한다")
    void failedResendKeepsTheCodeAlreadyDelivered() {
        JavaMailSender sender = mock(JavaMailSender.class);
        var clock = new MovingClock();
        var service = service(sender, clock);
        var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        assertThat(service.send("a@example.com")).isEqualTo(SendResult.SENT);
        verify(sender).send(sent.capture());
        String code = codeIn(sent.getValue());
        String wrong = code.equals("000000") ? "111111" : "000000";
        clock.now = clock.now.plusSeconds(60);

        // 발송이 끝나기 전에 오답과 재요청이 들어온 뒤 발송이 실패한다.
        doAnswer(call -> {
            assertThat(service.verify("a@example.com", wrong)).isFalse();
            assertThat(service.send("a@example.com")).isEqualTo(SendResult.TOO_SOON);
            throw new MailSendException("x");
        }).when(sender).send(any(SimpleMailMessage.class));
        assertThat(service.send("a@example.com")).isEqualTo(SendResult.FAILED);

        assertThat(service.verify("a@example.com", code)).isTrue();
    }

    @Test
    @DisplayName("첫 발송에 실패하면 바로 다시 보낼 수 있다")
    void firstFailureAllowsImmediateRetry() {
        JavaMailSender sender = mock(JavaMailSender.class);
        var service = service(sender, new MovingClock());
        doThrow(new MailSendException("x")).doNothing().when(sender).send(any(SimpleMailMessage.class));
        assertThat(service.send("a@example.com")).isEqualTo(SendResult.FAILED);
        assertThat(service.send("a@example.com")).isEqualTo(SendResult.SENT);
    }

    @Test
    @DisplayName("이메일 인증은 10분 동안 유효하다")
    void verificationIsValidForTenMinutes() throws Exception {
        var expired = new MockHttpSession();
        AccountController.markVerified(expired, "late@example.com", Instant.now().minus(Duration.ofMinutes(10)));
        signup("late@example.com", "늦음", PASSWORD, expired).andExpect(status().isBadRequest());
        var fresh = new MockHttpSession();
        AccountController.markVerified(fresh, "ontime@example.com", Instant.now().minus(Duration.ofSeconds(590)));
        signup("ontime@example.com", "제때", PASSWORD, fresh).andExpect(redirectedUrl("/login?registered"));
    }

    /** 사전 검사를 함께 통과한 동시 가입은 DB 유일 제약에 따라 분류한다. */
    @Test
    @DisplayName("동시 가입 충돌은 제약 조건에 따라 구분한다")
    void concurrentSignupsAreClassifiedByConstraint() throws Exception {
        assertThat(race("same@example.com", "하나", "same@example.com", "둘"))
                .containsExactlyInAnyOrder("ok", "DuplicateEmailException");
        assertThat(race("x@example.com", "같은이름", "y@example.com", "같은이름"))
                .containsExactlyInAnyOrder("ok", "DuplicateNicknameException");
    }

    private List<String> race(String email1, String name1, String email2, String name2) throws Exception {
        var barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            barrier.await(5, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(passwords).encode(any());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<String>();
            for (var future : pool.invokeAll(List.of(attempt(email1, name1), attempt(email2, name2)))) {
                results.add(future.get());
            }
            return results;
        }
    }

    private Callable<String> attempt(String email, String nickname) {
        return () -> {
            try {
                accountService.signUp(email, nickname, PASSWORD);
                return "ok";
            } catch (RuntimeException e) {
                return e.getClass().getSimpleName();
            }
        };
    }

    private static EmailVerificationService service(JavaMailSender sender, Clock clock) {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(sender);
        return new EmailVerificationService(provider, "from@example.com", clock);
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
