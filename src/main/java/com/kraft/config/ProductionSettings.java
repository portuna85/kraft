package com.kraft.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 운영 설정이 빠진 채 DB에 접속하지 않도록 먼저 확인한다. 오류에는 설정 키만 담는다. */
@Configuration
@Profile("prod")
public class ProductionSettings {

    @Bean
    static BeanFactoryPostProcessor requireProductionSettings(Environment environment) {
        return beanFactory -> check(environment);
    }

    static void check(Environment environment) {
        if (environment.matchesProfiles("local")) {
            throw new IllegalStateException("prod와 local 프로필은 함께 쓸 수 없습니다.");
        }
        List<String> missing = new ArrayList<>();
        require(environment, missing, Map.of("spring.datasource.url", "KRAFT_DB_URL",
                "spring.datasource.username", "KRAFT_DB_USERNAME",
                "spring.datasource.password", "KRAFT_DB_PASSWORD"));
        // 관리자 명령은 메일을 보내지 않는다.
        if (!environment.matchesProfiles("admin")) {
            require(environment, missing, Map.of("spring.mail.host", "KRAFT_MAIL_HOST",
                    "spring.mail.username", "KRAFT_MAIL_USERNAME",
                    "spring.mail.password", "KRAFT_MAIL_PASSWORD",
                    "kraft.mail.from", "KRAFT_MAIL_FROM"));
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("운영 설정이 없습니다: " + missing.stream().sorted().toList());
        }
    }

    private static void require(Environment environment, List<String> missing, Map<String, String> keys) {
        keys.forEach((property, variable) -> {
            String value;
            try {
                value = environment.getProperty(property);
            } catch (IllegalArgumentException unresolved) {
                value = null;
            }
            if (value == null || value.isBlank() || value.startsWith("${")) {
                missing.add(variable);
            }
        });
    }
}
