-- =====================================================================
-- payment_db  ·  payment-service  ·  V4__payment_transactions_reconcile.sql
-- Củng cố sau 011, việc 2: job đối soát giao dịch VNPay còn PENDING khi IPN thất lạc. Không sửa V1, V2, V3.
-- =====================================================================

-- Số lần đã hỏi cổng về giao dịch này và lần hỏi gần nhất: chặn hỏi vô tận (tối đa 10 lần, cách nhau tối thiểu 5 phút;
-- hai giá trị này cấu hình được ở app.payment.reconcile.*)
ALTER TABLE payment_transactions ADD COLUMN reconcile_attempts  INT         NOT NULL DEFAULT 0;
ALTER TABLE payment_transactions ADD COLUMN last_reconciled_at  TIMESTAMPTZ;
ALTER TABLE payment_transactions ADD CONSTRAINT ck_payment_transactions_reconcile_attempts CHECK (reconcile_attempts >= 0);

-- Job chỉ đọc giao dịch PENDING quá hạn: chỉ mục một phần theo hạn, nhỏ vì phần lớn giao dịch đã xong
CREATE INDEX idx_payment_transactions_reconcile ON payment_transactions (expires_at) WHERE status = 'PENDING';

COMMENT ON COLUMN payment_transactions.reconcile_attempts IS 'Số lần job đối soát đã hỏi cổng về giao dịch PENDING này (tăng khi job chọn giao dịch, kể cả khi cổng lỗi)';
COMMENT ON COLUMN payment_transactions.last_reconciled_at IS 'Lần job đối soát chọn giao dịch này gần nhất; NULL nếu chưa lần nào';
COMMENT ON INDEX idx_payment_transactions_reconcile IS 'Job đối soát chọn giao dịch PENDING theo hạn thanh toán';
