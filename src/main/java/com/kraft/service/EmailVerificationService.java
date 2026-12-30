package com.kraft.service;

import com.kraft.domain.user.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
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

/**
 * 가입용 이메일 인증번호. 서버 1대를 가정해 메모리에 해시만 보관하며 재시작하면 사라진다.
 * 발송에 성공한 번호만 검증 대상이 되고, 재발송이 실패하면 직전 번호가 그대로 남는다.
 */
@Slf4j
@Service
public class EmailVerificationService {

    static final Duration TTL = Duration.ofMinutes(5);
    static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;
    private static final Duration CLEANUP_INTERVAL = Duration.ofMinutes(1);
    private static final int MAX_ENTRIES = 10_000;

    public enum SendResult { SENT, TOO_SOON, FAILED }

    private record Code(byte[] hash, Instant sentAt, int attempts) {
    }

    /** active는 발송에 성공한 번호, sending은 지금 진행 중인 발송 시도다. 둘 중 하나는 있다. */
    private record Entry(Code active, Object sending) {
    }

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private volatile Instant nextCleanup = Instant.MIN;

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
        removeExpired(now);
        if (entries.size() >= MAX_ENTRIES && !entries.containsKey(key)) {
            log.warn("인증번호 저장 공간이 가득 찼습니다.");
            return SendResult.FAILED;
        }
        Object attempt = new Object();
        Entry entry = entries.compute(key, (k, old) -> {
            if (old == null) {
                return new Entry(null, attempt);
            }
            boolean waiting = old.sending() != null
                    || old.active() != null && now.isBefore(old.active().sentAt().plus(RESEND_AFTER));
            return waiting ? old : new Entry(old.active(), attempt);
        });
        if (entry.sending() != attempt) {
            return SendResult.TOO_SOON;
        }
        String digits = "%06d".formatted(random.nextInt(1_000_000));
        boolean sent = false;
        try {
            var message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(key);
            message.setSubject("[Kraft] 이메일 인증번호");
            message.setText("인증번호: " + digits + "\n5분 안에 입력해 주세요.");
            mailSender.getObject().send(message);
            sent = true;
        } catch (MailException e) {
            // 예외 메시지에는 주소가 들어 있어 종류만 남긴다.
            log.warn("인증 메일 발송 실패 reason={}", e.getClass().getSimpleName());
        } finally {
            Code fresh = sent ? new Code(hash(digits), now, 0) : null;
            // 같은 시도가 남긴 상태만 마무리한다.
            entries.computeIfPresent(key, (k, current) -> {
                if (current.sending() != attempt) {
                    return current;
                }
                Code active = fresh != null ? fresh : current.active();
                return active == null ? null : new Entry(active, null);
            });
        }
        return sent ? SendResult.SENT : SendResult.FAILED;
    }

    /** 맞으면 인증번호를 폐기한다. 5회 틀리면 다시 받아야 한다. */
    public boolean verify(String email, String digits) {
        Instant now = clock.instant();
        byte[] given = hash(digits);
        boolean[] matched = {false};
        entries.computeIfPresent(User.normalizeEmail(email), (key, entry) -> {
            Code code = entry.active();
            if (code == null || expired(code, now) || code.attempts() >= MAX_ATTEMPTS) {
                return entry; // 재발송 대기 시간을 지키도록 남겨 둔다.
            }
            if (MessageDigest.isEqual(code.hash(), given)) {
                matched[0] = true;
                return entry.sending() == null ? null : new Entry(null, entry.sending());
            }
            return new Entry(new Code(code.hash(), code.sentAt(), code.attempts() + 1), entry.sending());
        });
        return matched[0];
    }

    int size() {
        return entries.size();
    }

    private void removeExpired(Instant now) {
        if (now.isBefore(nextCleanup)) {
            return;
        }
        nextCleanup = now.plus(CLEANUP_INTERVAL);
        entries.values().removeIf(entry -> entry.sending() == null && expired(entry.active(), now));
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
