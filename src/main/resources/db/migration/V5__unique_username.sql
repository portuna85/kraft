-- 중복 닉네임은 가장 먼저 만든 계정이 유지하고, 나머지는 뒤에 계정 번호를 붙인다.
UPDATE users u
    JOIN (SELECT username, MIN(id) AS keep_id FROM users GROUP BY username HAVING COUNT(*) > 1) d
    ON u.username = d.username AND u.id <> d.keep_id
SET u.username = CONCAT(LEFT(u.username, 30 - CHAR_LENGTH(u.id)), u.id);

ALTER TABLE users ADD CONSTRAINT uk_users_username UNIQUE (username);
