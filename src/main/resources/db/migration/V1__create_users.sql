CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    username      VARCHAR(30)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(10)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    modified_at   DATETIME(6)  NOT NULL,
    -- ADMIN은 한 명만 허용한다. GUEST는 NULL이라 유일 제약에 걸리지 않는다.
    admin_marker  TINYINT AS (IF(role = 'ADMIN', 1, NULL)) STORED,
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_single_admin UNIQUE (admin_marker),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'GUEST'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
