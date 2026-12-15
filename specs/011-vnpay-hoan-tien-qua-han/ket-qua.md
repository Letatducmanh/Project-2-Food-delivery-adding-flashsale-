# Kết quả: 011 VNPay, hoàn tiền (đơn quá hạn chưa làm)

Ngày 2026-12-15, nhánh `011-vnpay-hoan-tien-qua-han`. Kiểm thử và đột biến: [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md).

## 0. Trạng thái

- **Đã làm:** User Story 1 (trả bằng VNPay/Mock) và User Story 2 (hoàn tiền).
- **Chưa làm:** User Story 3, **đơn quá hạn tự hủy** (Phase 4, T100–T108; FR-301–FR-307; SC-006, SC-007; M12, M13). Hiện đơn `PENDING_PAYMENT` và `PENDING_CONFIRMATION` **không bao giờ tự hủy**.
- **Chưa chạy thật:** smoke (T130, T131), kiểm tay (T127–T129), thử sandbox (T126).

## 1. Số test (T132)

`.\mvnw.cmd clean test`, một lượt liền mạch cả dự án: **BUILD SUCCESS**, 20 phút 18 giây, **4183 test, 0 lỗi, 0 trượt, 4 bỏ qua**.

Sau đó thêm `V3` và một ca vào `SchemaMigrationTest`, rồi chạy lại `.\mvnw.cmd -pl payment-service -am clean test`: `payment-service` **454** test (bỏ qua 3), `event-consumer-common` 18, 0 lỗi. Các module khác không chạy lại (không tệp nào của chúng đổi).

| Module | Trước 011 | Sau 011 | Bỏ qua |
|---|---|---|---|
| `discovery-server` | 2 | 2 | 0 |
| `api-gateway` | 530 | 558 | 1 (`@Disabled` có sẵn) |
| `identity-service` | 174 | 174 | 0 |
| `restaurant-service` | 2424 | 2424 | 0 |
| `event-consumer-common` | 18 | 18 | 0 |
| `order-service` | 420 | 554 | 0 |
| `payment-service` | 68 | 454 | 3 (`VnpaySandboxManualTest`) |

`payment/manual/VnpaySandboxManualTest` **chưa được Git theo dõi**: trên bản đã commit, `payment-service` là 451 test, 0 bỏ qua. Lớp này chỉ chạy khi đặt `VNPAY_SANDBOX=1`; lượt này không đặt, không gọi VNPay.

## 2. SC-009: không phá cái cũ (T133, so với `main`)

- `frontend/`: không đổi.
- `database/`: chỉ thêm hai tệp `payment-service/V2__vnpay_late_refund_reason_and_payment_deadline.sql` và `payment-service/V3__refunds_payment_id_index.sql` (`V3` thêm sau `EXPLAIN`, mục 3). Không sửa `V1` của payment, `V1`/`V2` của order.
- Test: không tệp nào bị xóa hay đổi tên. Tệp cũ bị sửa: các tệp trong bảng D160 và hai `application-test.yml` của order-service, payment-service (chỉ thêm dòng cấu hình).
- Kỳ vọng cũ đổi đúng danh sách D160 (gồm các phương thức đổi tên, đã ghi trong tasks.md). `PublicVnpayRouteTest` tách hai ca tham số hóa thành ca riêng vì `/vnpay/return` không còn công khai.
- `scripts/smoke-008.ps1` sửa E8, E10; thêm `scripts/smoke-011.ps1`.

## 3. `EXPLAIN` (T124)

PostgreSQL 16 trong container tạm (đã xóa; không đụng database dev), schema `V1` + `V2` của payment-service (hai dòng cuối bảng đo lại với `V3`), `EXPLAIN (ANALYZE, BUFFERS)`. Dữ liệu: `payments` 100.000, `payment_transactions` 100.000, `outbox_events` 100.000 (200 `PENDING`), `refunds` 5.050 (50 `PENDING`). Một lượt đo, bộ đệm ấm.

| Truy vấn | Kế hoạch | Thời gian chạy |
|---|---|---|
| Giao dịch theo `txn_ref` | Index Scan `uq_payment_transactions_txn_ref` | 0,03 ms |
| `payments` theo `order_id` | Index Scan `uq_payments_order` | 0,03 ms |
| Giao dịch gần nhất | Index Scan `idx_payment_transactions_payment` + Incremental Sort | 0,05 ms |
| `EXISTS` giao dịch `SUCCESS` | Index Only Scan `uq_payment_transactions_success` | 0,07 ms |
| Giao dịch `SUCCESS` (lấy cột) | Index Scan `uq_payment_transactions_success` | 0,09 ms |
| Lệnh hoàn tới hạn | Index Scan `idx_refunds_retry` | 0,05 ms |
| Chọn lô outbox | Index Scan `idx_outbox_events_pending` phía ngoài; Seq Scan toàn bảng phía trong (lọc `status <> 'SENT'`) | 13,5 ms |
| Lệnh hoàn mới nhất theo `payment_id` | Index Scan `idx_refunds_payment` (trước `V3`: Seq Scan, 0,44 ms) | 0,03 ms |
| `NOT EXISTS` lệnh hoàn theo `payment_id` | Index Only Scan `idx_refunds_payment` (trước `V3`: Seq Scan, 0,62 ms) | 0,08 ms |

- Outbox: cùng hình dạng đã đo ở 010 (T061), dưới ngưỡng 100 ms.
- Lần đo đầu phát hiện `refunds` không có chỉ mục dùng được theo `payment_id` (`uq_refunds_active` là chỉ mục một phần, hai truy vấn không lọc `status`). Sinh viên duyệt thêm `V3`: `idx_refunds_payment (payment_id)`; `SchemaMigrationTest` kiểm chỉ mục này.
- Truy vấn đơn quá hạn: chưa có (Phase 4).

## 4. Smoke và kiểm tay

| Việc | Kết quả |
|---|---|
| T130 smoke host (`smoke-011.ps1`, `smoke-008.ps1`) | **Chưa chạy** |
| T131 smoke container | **Chưa chạy** |
| `-Expiry`, bước V9 | **Chưa viết** (Phase 4) |
| T127 Kafka ngừng | **Chưa làm** |
| T128 hoàn tiền `FAILED` | **Chưa làm** |
| T129 Gateway chặn | **Chưa làm** tay (`PaymentRoutesTest` kiểm tự động) |
| T126 sandbox: U1, U2, U5 | **Chưa xác nhận** |

Vì T126 chưa xác nhận, `refund` và `queryTransaction` của cổng VNPay thật **chưa tính là xong**. Mock không bị ảnh hưởng.

## 5. Điểm tài liệu VNPay chưa rõ

| Điểm | Đang làm theo |
|---|---|
| U1 `vnp_Amount` của `refund` | nhân 100 (giả định) |
| U2 chữ ký `refund`, `querydr` | HMAC-SHA512, cùng khóa, chuỗi `|` không mã hóa URL (giả định) |
| U3 hai bảng mã `refund` mâu thuẫn | `00` là thành công, mọi mã khác là một lần thất bại |
| U4 sandbox có hoàn tiền không | chưa biết |
| U5 `vnp_RequestId` | dùng lại mã đã lưu khi thử lại (giả định) |
| U7 tên miền | cấu hình `VNPAY_URL`, `VNPAY_API_URL`; mặc định `sandbox.vnpayment.vn` |
| U8 `vnp_OrderType` | cấu hình, mặc định `other` |

## 6. Ghi chú khác

- `PAYMENT_METHOD_NOT_SUPPORTED` **được giữ trong `ErrorCode`**, từ 011 không còn chỗ nào phát.
- Nhánh tạm `TEMP-P3` của Phase 2 đã thay hết (T095, T096); tìm trong mã chính: 0 kết quả.
- Phần thừa do chưa làm Phase 4: `ORDER_PAYMENT_GRACE` đã khai ở `.env.example` và `docker-compose.yml`, `app.order.expiry.enabled` đã có trong `application-test.yml` của order-service; **chưa mã nào đọc**.

## 7. Hạn chế đã biết

- Route IPN không giới hạn tốc độ; `vnpay_ipn_logs` có thể đầy.
- Trang giả lập Mock thuộc 012.
- `paymentDeadline` chưa có trong `OrderDetail`; 012 lấy từ `GET /payments/orders/{orderId}`.
- Không theo dõi tình trạng tất toán sau khi VNPay nhận lệnh hoàn.
- Lệnh hoàn `FAILED` không tự tạo lại; không có công cụ chạy lại.
- `scripts/clean-test-data.ps1` chưa dọn `order_db` và `vouchers.used_count`. Script cũng không liệt kê đơn dùng voucher của khách thử (thông tin đó chỉ có ở `order_db`).
- Phần `payment_db` mới của script (T125) mới kiểm cú pháp, **chưa chạy**. Script giữ `processed_events`, nhật ký IPN có `txn_ref` lạ và sự kiện `Payment` không còn thanh toán.
