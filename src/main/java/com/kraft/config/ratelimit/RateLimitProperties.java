package com.kraft.config.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

@ConfigurationProperties("kraft.rate-limit")
public record RateLimitProperties(Limit login, Limit signup, Limit comment, Limit email, Limit check) {

    public RateLimitProperties {
        Objects.requireNonNull(login, "kraft.rate-limit.login 설정이 없습니다.");
        Objects.requireNonNull(signup, "kraft.rate-limit.signup 설정이 없습니다.");
        Objects.requireNonNull(comment, "kraft.rate-limit.comment 설정이 없습니다.");
        Objects.requireNonNull(email, "kraft.rate-limit.email 설정이 없습니다.");
        Objects.requireNonNull(check, "kraft.rate-limit.check 설정이 없습니다.");
    }

    public record Limit(int requests, Duration window) {

        public Limit {
            if (requests <= 0 || window == null || window.isZero() || window.isNegative()) {
                throw new IllegalArgumentException("kraft.rate-limit의 requests와 window는 0보다 커야 합니다.");
            }
        }
    }
}
