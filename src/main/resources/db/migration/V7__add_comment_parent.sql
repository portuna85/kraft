-- 답글은 일반 댓글 아래 한 단계만 둔다. 기존 댓글은 parent_id가 NULL인 일반 댓글이 된다.
ALTER TABLE comments
    ADD COLUMN parent_id BIGINT NULL,
    ADD CONSTRAINT fk_comments_parent FOREIGN KEY (parent_id) REFERENCES comments (id) ON DELETE CASCADE;
