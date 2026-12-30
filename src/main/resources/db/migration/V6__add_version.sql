-- 편집 충돌을 판별하는 낙관적 잠금 버전. 기존 행은 0에서 시작한다.
ALTER TABLE posts ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE comments ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
