package com.kraft;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mariadb.MariaDBContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 기존 회원이 있는 DB를 V5 이후로 올리는 경우를 검사한다. 점검 SQL은 운영 안내의 것을 그대로 쓴다. */
class MigrationTest {

    private static final MariaDBContainer DB = new MariaDBContainer("mariadb:11.8");

    private static JdbcTemplate jdbc;
    private static String collisionQuery;

    @BeforeAll
    static void start() throws IOException {
        DB.start();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
        var block = Pattern.compile("(?s)```sql\\R(WITH ranked AS.*?);\\R```")
                .matcher(Files.readString(Path.of("docs/operations.md")));
        assertThat(block.find()).isTrue();
        collisionQuery = block.group(1);
    }

    @AfterAll
    static void stop() {
        DB.stop();
    }

    @BeforeEach
    void migrateToV4() {
        flyway("4").clean();
        flyway("4").migrate();
    }

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword())
                .target(target).cleanDisabled(false).load();
    }

    private static void member(long id, String username) {
        jdbc.update("""
                INSERT INTO users (id, email, username, password_hash, role, created_at, modified_at)
                VALUES (?, ?, ?, 'x', 'GUEST', NOW(6), NOW(6))""", id, "m" + id + "@example.com", username);
    }

    private static List<String> collisions() {
        return jdbc.query(collisionQuery, (row, i) -> "%s / %d / %d / %d".formatted(row.getString("next_name"),
                row.getInt("member_count"), row.getLong("first_id"), row.getLong("last_id")));
    }

    private static List<String> names() {
        return jdbc.queryForList("SELECT username FROM users ORDER BY id", String.class);
    }

    @Test
    @DisplayName("빈 DB는 충돌 없이 마이그레이션한다")
    void emptyDatabaseMigratesWithoutCollisions() {
        assertThat(collisions()).isEmpty();
        flyway("latest").migrate();
    }

    @Test
    @DisplayName("만들어진 닉네임이 겹치면 정리해야 마이그레이션된다")
    void generatedNameCollidesUntilCleanedUp() {
        member(1, "abc");
        member(2, "abc");
        member(3, "abc2");
        assertThat(collisions()).containsExactly("abc2 / 2 / 2 / 3");

        jdbc.update("UPDATE users SET username = 'abc_2' WHERE id = 2");
        assertThat(collisions()).isEmpty();
        flyway("latest").migrate();
        assertThat(names()).containsExactly("abc", "abc_2", "abc2");
    }

    @Test
    @DisplayName("닉네임 충돌로 중단돼도 이미 바뀐 이름은 남는다")
    void collisionStopsMigrationAfterNamesAlreadyChanged() {
        member(1, "abc");
        member(2, "abc");
        member(3, "abc2");
        assertThatThrownBy(() -> flyway("latest").migrate()).hasMessageContaining("Duplicate entry");
        // 실패해도 UPDATE는 남는다. 원래 이름이 보존된다고 가정하면 안 된다.
        assertThat(names()).containsExactly("abc", "abc2", "abc2");
    }

    @Test
    @DisplayName("긴 이름, 대소문자 변형, 여러 중복 그룹을 안전하게 바꾼다")
    void longNamesCaseVariantsAndSeveralGroupsAreRenamedSafely() {
        String longName = "가".repeat(30);
        member(1, longName);
        member(2, longName);
        member(3, "Kim");
        member(4, "kim");
        member(5, "lee");
        member(6, "lee");
        member(7, "lee");
        assertThat(collisions()).isEmpty();

        flyway("latest").migrate();
        assertThat(names()).containsExactly(longName, "가".repeat(29) + "2", "Kim", "kim4", "lee", "lee6", "lee7");
    }
}
