-- Chỉ dùng trong test của thư viện event-consumer-common; chạy bằng script khởi tạo của container PostgreSQL
-- (ConsumerIntegrationTest, withInitScript), một lần khi container khởi động.

-- Chép NGUYÊN VĂN từ database/payment-service/V1__init_schema.sql (bảng processed_events giống hệt ở mọi database).
-- Nguồn chuẩn là SQL của từng service; sửa ở đó thì chép lại ở đây.
CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Bảng hiệu ứng thử: chỉ dùng trong test của thư viện. Bộ xử lý thử (IdempotentEventProcessorTest, tasks.md T013) ghi
-- một dòng mỗi lần nghiệp vụ chạy, để test thấy nghiệp vụ có bị chạy hai lần hay bị rollback không. event_id KHÔNG duy
-- nhất: nếu duy nhất, lần chạy trùng sẽ lỗi trùng khóa và rollback, che mất lỗi "xử lý hai lần" (đột biến M1).
CREATE TABLE test_effects (
    id         BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id   UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
