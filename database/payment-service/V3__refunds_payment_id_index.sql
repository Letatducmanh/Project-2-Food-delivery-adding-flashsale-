-- =====================================================================
-- payment_db  ·  payment-service  ·  V3__refunds_payment_id_index.sql
-- Tính năng 011 (VNPay, hoàn tiền). Không sửa V1, V2.
-- =====================================================================

-- Hai truy vấn đọc refunds theo payment_id mà không lọc status (lệnh hoàn mới nhất của thanh toán; "thanh toán đã từng có
-- lệnh hoàn chưa"), nên không dùng được chỉ mục một phần uq_refunds_active.
CREATE INDEX idx_refunds_payment ON refunds (payment_id);

COMMENT ON INDEX idx_refunds_payment IS 'Tra lệnh hoàn theo thanh toán, mọi trạng thái';
