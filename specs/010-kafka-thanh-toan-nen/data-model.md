# Data Model: 010-kafka-thanh-toan-nen

010 **không tạo migration mới** và không đổi cấu trúc bảng nào. order-service dùng `outbox_events` đã có từ V1; payment-service tạo `payment_db` bằng `V1__init_schema.sql` nguyên văn (`database/payment-service/`). SQL là nguồn chuẩn; bảng dưới chỉ ghi phần 010 dùng.

## 1. `order_db.outbox_events` (order-service, đã có từ 008)

| Cột | Kiểu | 010 làm gì |
|---|---|---|
| `id` | `UUID` PK | đọc; cũng là `eventId` trong `payload` |
| `aggregate_type` | `VARCHAR(50)` | đọc (`Order`); dùng trong điều kiện giữ thứ tự |
| `aggregate_id` | `VARCHAR(50)` | đọc; **khóa thông điệp Kafka** |
| `event_type` | `VARCHAR(50)` | đọc (nhật ký) |
| `topic` | `VARCHAR(50)` | đọc (`order-events`); topic để gửi |
| `payload` | `JSONB` | đọc dạng văn bản; giá trị thông điệp (research D135) |
| `status` | `VARCHAR(10)` + `CHECK` (`PENDING`, `SENT`, `FAILED`) | cập nhật theo máy trạng thái dưới |
| `retry_count` | `SMALLINT` | tăng khi lỗi của thông điệp |
| `last_error` | `VARCHAR(500)` | ghi khi lỗi của thông điệp (cắt 500 ký tự) |
| `created_at` | `TIMESTAMPTZ` | đọc; thứ tự phát |
| `sent_at` | `TIMESTAMPTZ` | ghi khi `SENT` |

Chỉ mục dùng: `idx_outbox_events_pending (created_at) WHERE status = 'PENDING'`. Không thêm chỉ mục (research D144).

**Máy trạng thái của một dòng:**

```text
PENDING --(Kafka xác nhận)--------------------------------> SENT        (đặt sent_at)
PENDING --(lỗi tạm thời: RetriableException)--------------> PENDING     (không đổi gì)
PENDING --(lỗi của thông điệp, retry_count+1 < 10)--------> PENDING     (retry_count+1, last_error)
PENDING --(lỗi của thông điệp, retry_count+1 >= 10)-------> FAILED      (retry_count+1, last_error)
PENDING --(dòng trước của cùng đơn chưa SENT)-------------> PENDING     (không được chọn, không đổi gì)
FAILED  --(người vận hành sửa tay, quickstart mục 6)------> PENDING     (retry_count = 0; last_error giữ để tra cứu)
```

Không có bước từ `SENT` đi đâu. Entity JPA `OutboxEvent` của 008 giữ nguyên để ghi; bộ phát đọc và cập nhật bằng SQL (`JdbcTemplate`) vì cần `FOR UPDATE SKIP LOCKED` và `NOT EXISTS` (research D132).

## 2. `payment_db.payments` (payment-service, mới)

| Cột | Kiểu | Giá trị ở 010 |
|---|---|---|
| `id` | `BIGINT` identity | tự sinh |
| `order_id` | `BIGINT`, `uq_payments_order` | `orderId` của sự kiện |
| `order_code` | `VARCHAR(20)` | `orderCode` |
| `customer_id` | `BIGINT` | `customerId` |
| `method` | `VARCHAR(10)` + `CHECK` (`COD`, `VNPAY`) | chỉ `COD` ở 010 |
| `amount` | `BIGINT`, `> 0` | `totalAmount` |
| `status` | `VARCHAR(12)` + `CHECK` | `PENDING`, `PAID`, `CANCELLED` ở 010 (`FAILED`, `REFUNDED` cho 011) |
| `paid_at` | `TIMESTAMPTZ` | `occurredAt` của `OrderCompleted` khi `PAID`; trống ở trạng thái khác (`ck_payments_paid`) |
| `refunded_at` | `TIMESTAMPTZ` | luôn trống ở 010 |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | `now()`; `updated_at` đặt lại mỗi lần đổi trạng thái |
| `version` | `INTEGER` | khóa lạc quan; tăng 1 mỗi lần đổi trạng thái |

Ràng buộc liên quan: `uq_payments_order` (mỗi đơn một bản ghi), `ck_payments_amount`, `ck_payments_paid`, `ck_payments_cod_refund` (COD không bao giờ `REFUNDED`).

Enum Java: `PaymentMethod { COD, VNPAY }`, `PaymentStatus { PENDING, PAID, FAILED, CANCELLED, REFUNDED }`, ánh xạ `@Enumerated(EnumType.STRING)`.

**Máy trạng thái ở 010 (chỉ đơn COD; bảng đầy đủ ở research D139):**

```text
(chưa có) --OrderCreated-----> PENDING
(chưa có) --OrderCompleted---> PAID       (paid_at = occurredAt)     [C2]
(chưa có) --OrderCancelled---> CANCELLED                              [C2]
PENDING   --OrderCompleted---> PAID       (paid_at = occurredAt)
PENDING   --OrderCancelled---> CANCELLED
PAID      --OrderCancelled---> PAID       (giữ, log WARN)             [C3]
CANCELLED --OrderCompleted---> CANCELLED  (giữ, log WARN)             [FR-034]
mọi trạng thái --sự kiện trùng loại / OrderCreated muộn / OrderConfirmed / OrderDelivering--> giữ nguyên
```

Tạo: `INSERT ... ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING`. Đổi: `UPDATE ... WHERE id = ? AND status = ? AND version = ?` (research D139).

## 3. `processed_events` (mỗi service một bảng, cấu trúc giống nhau)

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `event_id` | `UUID` PK | `eventId` của thông điệp |
| `topic` | `VARCHAR(50)` | `order-events` |
| `event_type` | `VARCHAR(50)` | `eventType` |
| `processed_at` | `TIMESTAMPTZ` | `now()` |

010 chỉ ghi vào `payment_db.processed_events`, bằng `INSERT ... ON CONFLICT (event_id) DO NOTHING` trong cùng giao dịch với nghiệp vụ (research D137). `order_db.processed_events` chưa dùng (011). Mọi sự kiện có phong bì hợp lệ đều được ghi, kể cả loại bỏ qua.

## 4. Bảng của `payment_db` không dùng ở 010

`payment_transactions`, `vnpay_ipn_logs`, `refunds`: tạo bởi V1, để trống cho spec 011. `outbox_events` của `payment_db`: không ghi (010 không phát `payment-events`).

## 5. Topic Kafka

| Topic | Partition | Hệ số sao chép | Ai khai báo | Ghi | Đọc |
|---|---|---|---|---|---|
| `order-events` | 3 | 1 | order-service, payment-service | order-service (bộ phát outbox) | payment-service (nhóm `payment-service`) |
| `order-events.payment-service.DLT` | 3 | 1 | payment-service | payment-service (thông điệp hỏng) | người vận hành qua Kafka UI |

Nội dung thông điệp: `contracts/order-events.md`.
