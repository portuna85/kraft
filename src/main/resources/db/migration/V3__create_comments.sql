CREATE TABLE comments (
    id          BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id     BIGINT        NOT NULL,
    author_id   BIGINT        NOT NULL,
    content     VARCHAR(1000) NOT NULL,
    created_at  DATETIME(6)   NOT NULL,
    modified_at DATETIME(6)   NOT NULL,
    INDEX ix_comments_post_id (post_id, id),
    CONSTRAINT fk_comments_post FOREIGN KEY (post_id) REFERENCES posts (id) ON DELETE CASCADE,
    CONSTRAINT fk_comments_author FOREIGN KEY (author_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
