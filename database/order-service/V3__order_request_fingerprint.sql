-- Củng cố sau 011, việc 1: cùng Idempotency-Key nhưng thân yêu cầu khác phải trả 409 IDEMPOTENCY_KEY_REUSED.
-- Vân tay = SHA-256 (hex thường, 64 ký tự) của thân POST /orders đã chuẩn hóa. NULL cho đơn tạo trước V3 và đơn không có khóa.
ALTER TABLE orders ADD COLUMN request_fingerprint VARCHAR(64);
COMMENT ON COLUMN orders.request_fingerprint IS 'SHA-256 hex của thân yêu cầu đặt hàng đã chuẩn hóa; so khi gửi lại cùng Idempotency-Key; NULL = đơn cũ, coi như khớp';
