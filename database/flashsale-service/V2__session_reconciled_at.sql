-- database/flashsale-service/V2__session_reconciled_at.sql
-- Tính năng 015: đánh dấu phiên đã xử lý đối soát xong, để job không quét lại (UC39.2; research.md D238).
ALTER TABLE flash_sale_sessions
    ADD COLUMN reconciled_at TIMESTAMPTZ;

ALTER TABLE flash_sale_sessions
    ADD CONSTRAINT ck_flash_sale_sessions_reconciled
        CHECK (reconciled_at IS NULL OR status = 'ENDED');

-- Phiên đã kết thúc trước 015 (013, 014): khóa Redis có thể đã hết hạn, không đối soát lại được.
UPDATE flash_sale_sessions
SET reconciled_at = now()
WHERE status = 'ENDED';

CREATE INDEX idx_flash_sale_sessions_unreconciled
    ON flash_sale_sessions (end_at)
    WHERE status = 'ENDED' AND reconciled_at IS NULL;

COMMENT ON COLUMN flash_sale_sessions.reconciled_at IS
    'Thời điểm xử lý xong đối soát (gồm cả dọn Redis nếu khớp); NULL = chưa xong. Phiên ENDED trước V2 được đánh dấu lúc chạy V2 và có thể không có dòng đối soát';
