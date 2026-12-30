package com.kraft.config.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("kraft.rate-limit")
public record RateLimitProperties(Limit login, Limit signup, Limit comment, Limit email, Limit check) {

    public record Limit(int requests, Duration window) {
    }
}
