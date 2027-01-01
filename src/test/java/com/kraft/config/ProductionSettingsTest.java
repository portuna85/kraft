package com.kraft.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionSettingsTest {

    private static MockEnvironment database(String... profiles) {
        var environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:mariadb://db/kraft")
                .withProperty("spring.datasource.username", "kraft")
                .withProperty("spring.datasource.password", "secret-value");
        environment.setActiveProfiles(profiles);
        return environment;
    }

    @Test
    @DisplayName("웹 서버는 메일 설정이 필요하고 관리자 명령은 필요 없다")
    void webNeedsMailButAdminCommandDoesNot() {
        assertThatThrownBy(() -> ProductionSettings.check(database("prod")))
                .hasMessageContaining("KRAFT_MAIL_HOST").hasMessageContaining("KRAFT_MAIL_PASSWORD")
                .message().doesNotContain("secret-value");
        assertThatCode(() -> ProductionSettings.check(database("prod", "admin"))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("치환되지 않은 값은 누락으로 본다")
    void unresolvedPlaceholdersCountAsMissing() {
        var environment = database("prod", "admin")
                .withProperty("spring.datasource.url", "${KRAFT_DB_URL}");
        assertThatThrownBy(() -> ProductionSettings.check(environment)).hasMessageContaining("KRAFT_DB_URL");
    }

    @Test
    @DisplayName("local 프로필은 함께 쓸 수 없다")
    void localProfileCannotBeMixedIn() {
        assertThatThrownBy(() -> ProductionSettings.check(database("prod", "local")))
                .hasMessageContaining("local");
    }
}
