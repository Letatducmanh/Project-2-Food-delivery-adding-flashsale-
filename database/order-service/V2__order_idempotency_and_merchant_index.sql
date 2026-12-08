-- 008 (research.md D87): khóa chống đặt trùng theo khách. NULL cho đơn không có khóa (Flash Sale ở 015).
ALTER TABLE orders ADD COLUMN idempotency_key VARCHAR(64);
CREATE UNIQUE INDEX uq_orders_customer_idempotency ON orders (customer_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
COMMENT ON COLUMN orders.idempotency_key IS 'Header Idempotency-Key của yêu cầu đặt hàng; mỗi khách một đơn mỗi khóa';

-- 008 (research.md D95): danh sách đơn của quán lọc theo merchant_id (FR-040)
CREATE INDEX idx_orders_merchant_status ON orders (merchant_id, status, created_at);
