-- 삭제한 댓글은 행을 남기고 "삭제된 댓글입니다."로 표시한다.
ALTER TABLE comments ADD COLUMN deleted_at DATETIME(6) NULL;
