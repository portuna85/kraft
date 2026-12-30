package com.kraft.service;

import com.kraft.domain.user.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 가입용 이메일 인증번호. 서버 1대를 가정해 메모리에 해시만 보관하며 재시작하면 사라진다. */
@Slf4j
@Service
public class EmailVerificationService {

    static final Duration TTL = Duration.ofMinutes(5);
    static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;
    private static final int CLEANUP_THRESHOLD = 10_000;

    public enum SendResult { SENT, TOO_SOON, FAILED }

    private record Code(byte[] hash, Instant sentAt, int attempts) {
    }

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Code> codes = new ConcurrentHashMap<>();

    @Autowired
    public EmailVerificationService(ObjectProvider<JavaMailSender> mailSender,
                                    @Value("${kraft.mail.from}") String from) {
        this(mailSender, from, Clock.systemUTC());
    }

    public EmailVerificationService(ObjectProvider<JavaMailSender> mailSender, String from, Clock clock) {
        this.mailSender = mailSender;
        this.from = from;
        this.clock = clock;
    }

    public SendResult send(String email) {
        String key = User.normalizeEmail(email);
        Instant now = clock.instant();
        if (codes.size() > CLEANUP_THRESHOLD) {
            codes.values().removeIf(code -> expired(code, now));
        }
        String digits = "%06d".formatted(random.nextInt(1_000_000));
        Code fresh = new Code(hash(digits), now, 0);
        Code stored = codes.compute(key, (k, old) ->
                old != null && now.isBefore(old.sentAt().plus(RESEND_AFTER)) ? old : fresh);
        if (stored != fresh) {
            return SendResult.TOO_SOON;
        }
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(key);
        message.setSubject("[Kraft] 이메일 인증번호");
        message.setText("인증번호: " + digits + "\n5분 안에 입력해 주세요.");
        try {
            mailSender.getObject().send(message);
        } catch (MailException e) {
            codes.remove(key, fresh);
            // 예외 메시지에는 주소가 들어 있어 종류만 남긴다.
            log.warn("인증 메일 발송 실패 reason={}", e.getClass().getSimpleName());
            return SendResult.FAILED;
        }
        return SendResult.SENT;
    }

    /** 맞으면 인증번호를 폐기한다. 5회 틀리면 다시 받아야 한다. */
    public boolean verify(String email, String digits) {
        Instant now = clock.instant();
        byte[] given = hash(digits);
        boolean[] matched = {false};
        codes.computeIfPresent(User.normalizeEmail(email), (key, code) -> {
            if (expired(code, now) || code.attempts() >= MAX_ATTEMPTS) {
                return code; // 재발송 대기 시간을 지키도록 남겨 둔다.
            }
            if (MessageDigest.isEqual(code.hash(), given)) {
                matched[0] = true;
                return null;
            }
            return new Code(code.hash(), code.sentAt(), code.attempts() + 1);
        });
        return matched[0];
    }

    private static boolean expired(Code code, Instant now) {
        return !now.isBefore(code.sentAt().plus(TTL));
    }

    private static byte[] hash(String digits) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(digits.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
