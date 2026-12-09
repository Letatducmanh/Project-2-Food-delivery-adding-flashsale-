# Kết quả tính năng 010 – Phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

Ngày kiểm: 2026-12-09 (giờ UTC). Bản này ghi số liệu thật của T044, T045, T051, T052 (chế độ máy host). T055 (smoke trong container) và phần **Hạn chế đã biết** sẽ được bổ sung ở T056.

**Môi trường.** Docker Compose dev đang chạy: `postgres:16`, `redis`, `kafka` (`apache/kafka:4.3.1`, cổng máy `9094`), `kafka-ui` (`http://localhost:8089`), `discovery-server`. Năm service chạy từ máy host bằng jar vừa đóng gói (`.\mvnw.cmd -pl api-gateway,identity-service,restaurant-service,order-service,payment-service -am clean package -DskipTests`), lệnh `java -Duser.timezone=UTC -jar <module>/target/<module>-0.0.1-SNAPSHOT.jar`. Cổng: api-gateway 8080/8081, identity-service 8082/8083, restaurant-service 8084/8085, order-service 8086/8087, payment-service 8090/8091. Khóa JWT đọc từ `secrets/` qua `JWT_PRIVATE_KEY_LOCATION`, `JWT_PUBLIC_KEY_LOCATION`. Trước khi kiểm, không có service nào chạy trên máy host (không có order-service bản cũ để dừng).

**Test tự động trước khi kiểm:** `.\mvnw.cmd -pl payment-service -am clean test`: BUILD SUCCESS, 1 phút 20 giây; `event-consumer-common` 18 test, `payment-service` 68 test (`OrderEventsConsumerTest` 6, `CodPaymentRulesTest` 52, `PaymentConcurrencyTest` 2, `PaymentConflictTest` 2, `SchemaMigrationTest` 6), 0 lỗi. `PaymentConflictTest` (bên nhận Kafka tắt, ngữ cảnh riêng) chạy cùng cả bộ không làm lớp nào trượt.

## 1. T044 – `clean-test-data.ps1` xem thử

Lệnh: `.\scripts\clean-test-data.ps1` (không `-Apply`). Không xóa gì.

| Lần | Lúc | Kết quả |
|---|---|---|
| 1 | trước T045 (`payment_db` có database, chưa có bảng) | thoát 0; tài khoản xóa 0, giữ 17; quán xóa 0, giữ 12; tệp xóa 0; `payment_db chưa có bảng payments (payment-service chưa chạy Flyway): bỏ qua phần thanh toán.`; khóa đệm Redis sẽ xóa 1 (`cuisine-types::all`) |
| 2 | sau T045 (bảng đã có, 46 bản ghi) | thoát 0; thanh toán sẽ xóa 0 (+ 0 `payment_transactions`, 0 `refunds`); **nghi vấn**: khách 321 (không còn trong `identity_db.users`), 3 bản ghi (`CANCELLED`, `PAID`; đơn 1–3), giữ lại; `payment_db` hiện có: `payments` 46, `payment_transactions` 0, `refunds` 0, `processed_events` 110 |

Khách 321 khớp research D142 (tài khoản thử đã bị xóa ở lần dọn trước, đơn của khách còn trong `order_db`).

## 2. T045 – Lần chạy đầu với dữ liệu outbox cũ

**Trước** (quickstart mục 3): `outbox_events` 110 dòng, tất cả `PENDING`: `OrderCreated` 46, `OrderConfirmed` 23, `OrderDelivering` 16, `OrderCompleted` 10, `OrderCancelled` 15; 46 đơn khác nhau, dòng mới nhất 2026-12-08 14:58:39 UTC. Đơn COD theo trạng thái: `PENDING_CONFIRMATION` 8, `CONFIRMED` 4, `PREPARING` 3, `DELIVERING` 6, `COMPLETED` 10, `CANCELLED` 15. Kafka chưa có topic, chưa có nhóm tiêu thụ. Khớp số liệu D142.

**Chạy:** payment-service trước (khởi động 11,8 giây, Flyway V1 chạy trên `payment_db`, tạo `order-events` và `order-events.payment-service.DLT` cùng **3 partition**, nhóm `payment-service` nhận đủ 3 partition); rồi order-service lúc 04:04:58,6 (khởi động 19,3 giây).

| Đo | Giá trị |
|---|---|
| Từ lệnh chạy order-service đến khi 110/110 dòng `SENT` | 24,5 giây (khoảng 4 giây sau dòng `Started`) |
| Số lượt phát | 4 lượt, cách nhau khoảng 1,1 giây: 46, 38, 16, 10 dòng (mỗi lượt một sự kiện mỗi đơn; đơn dài nhất có 4 sự kiện) |
| `FAILED`, `retry_count` > 0 | 0, 0 |
| Thông điệp trên `order-events` | 110 (partition 0: 44, 1: 46, 2: 20); Kafka UI cũng báo 110 |
| Nhóm `payment-service` | `STABLE`, độ trễ 0 ở cả 3 partition |
| Thông điệp trong DLT | 0 |
| `payments` theo trạng thái | `PAID` 10, `CANCELLED` 15, `PENDING` 21 (tổng 46, đều COD; 10 bản `PAID` đều có `paid_at`) |
| `processed_events` (payment_db) | 110 |

**Sau:** `outbox_events` 110 dòng `SENT`. Mọi con số khớp kỳ vọng của D142 (46 = 10 + 15 + 21).

Nhật ký order-service (FR-009) có đúng 4 dòng `INFO` cho 4 lượt có việc, ví dụ `Lượt phát outbox: 46 dòng được chọn, 46 đã phát, 0 lỗi tạm thời, 0 lỗi thông điệp, 0 chưa gửi`; lượt rỗng không ghi.

## 3. T051 – Smoke chế độ máy host

Lệnh: `.\scripts\smoke-010.ps1 -MarkdownOut <tệp>` (mật khẩu chủ quán mẫu lấy từ biến môi trường `SEED_PASSWORD`, không in ra). Chạy một lần, **đạt cả 22 bước, không sửa script**. Mã thoát 0, 50 giây.

| Bước | Kiểm | Thực tế | Kết quả |
|---|---|---|---|
| K0 | `payment_db.payments` có; topic `order-events` có; payment-service `UP` trên Eureka; Gateway trả lời | `t`; có; 200, 1 bản `UP`; 200 | ĐẠT (4) |
| K1 | khách thử `smoke10772650@example.com` (id 325) đặt đơn A, quán 01 xác nhận, chuẩn bị, giao, hoàn tất | 201, 200, 200, 200, 200, 200, 200 | ĐẠT (8) |
| K2 | đặt đơn B rồi hủy | 201, 200 `CANCELLED` | ĐẠT (2) |
| K3 | 6 dòng outbox của A, B là `SENT` | 6/6 sau 0,9 giây | ĐẠT |
| K4 | thứ tự theo khóa trên `order-events` | khóa 47: `OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted`; khóa 48: `OrderCreated, OrderCancelled` | ĐẠT (2) |
| K5 | `payments` của A, B | `47:PAID:80000:paid_at có:version 1`; `48:CANCELLED:80000:version 1`, sau 0,8 giây | ĐẠT (2) |
| K6 | phát lại `OrderCreated` của A (eventId `3c5f4173-f81d-435a-a50a-296b921b11ee`) | producer thoát 0; A vẫn `1:PAID:version 1`; `processed_events` 1 dòng | ĐẠT (3) |

Đơn A: id 47, mã `DH2612090001`, tổng 80 000 đồng. Đơn B: id 48, mã `DH2612090002`.

**Kafka UI (FR-011), kiểm qua API của kafka-ui:** topic `order-events` 3 partition, 117 thông điệp (110 + 6 của A, B + 1 phát lại ở K6); thông điệp khóa `47` ở partition 0, khóa và giá trị dạng chuỗi (`String`), giá trị là JSON có `eventId`, `eventType`; theo thứ tự offset: `OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted, OrderCreated` (bản cuối là thông điệp phát lại). Nhóm `payment-service` `STABLE`, độ trễ 0. `order-events.payment-service.DLT` 0 thông điệp.

**Nhật ký order-service (FR-009):** các lượt của smoke ghi `1 dòng được chọn, 1 đã phát…` (4 lượt) và `2 dòng được chọn, 2 đã phát…` (1 lượt), 0 lỗi; không có dòng cho lượt rỗng.

## 4. T052 – Kafka ngừng (SC-002) và order-service khởi động khi Kafka tắt (FR-008)

Gộp hai kịch bản của quickstart mục 5 vào một lần dừng Kafka. Khách thử `smoke52421431@example.com` (id 326), món 631 của quán 185.

| Bước | Đo |
|---|---|
| Đơn mốc khi Kafka còn chạy | đơn 49: `201`, 0,196 giây |
| `docker compose stop kafka` (04:09:58 UTC) | dừng |
| 5 đơn COD khi Kafka tắt (order-service đang chạy) | đơn 50–54: cả 5 `201 PENDING_CONFIRMATION`, 0,139–0,208 giây |
| Outbox sau 15 giây | 5 dòng `PENDING`, `retry_count = 0`, 0 `FAILED`; nhật ký: `Lượt phát outbox: 5 dòng được chọn, 0 đã phát, 1 lỗi tạm thời, 0 lỗi thông điệp, 4 chưa gửi` |
| Dừng order-service, khởi động lại khi Kafka tắt | `Started OrderServiceApplication in 84.716 seconds` (bình thường 19,3 giây); health `http://localhost:8087/actuator/health` `UP`; Eureka `UP`. Nhật ký có 1 dòng mức `ERROR` `KafkaAdmin : Could not configure topics` và các cảnh báo `NetworkClient` không nối được `localhost:9094`; ứng dụng không dừng |
| Đặt đơn sau khi khởi động lại | đơn 55: `201`, 0,465 giây (yêu cầu đầu tiên sau khởi động) |
| Outbox | 6 dòng `PENDING`, `retry_count = 0` |
| `docker compose start kafka` | healthy sau 7,4 giây |
| Từ Kafka healthy đến khi hết `PENDING` | ≤ 0,5 giây (lần kiểm đầu sau healthy đã thấy 0 dòng); từ lệnh `start` đến hết `PENDING`: 8,7 giây |
| Sau khi phục hồi | 123 dòng outbox `SENT`, `retry_count` lớn nhất 0; `order-events` **3 partition** (Kafka UI và `kafka-topics.sh --describe`), 124 thông điệp; nhóm `payment-service` độ trễ 0; DLT 0; payment-service tự nối lại, 7 bản ghi `PENDING` cho đơn 49–55 |

Kafka đã chạy lại (healthy). Năm service máy host đã được dừng sau khi kiểm.

## 5. Dữ liệu thử còn lại sau các lần kiểm

- Khách thử `smoke10772650@example.com` (id 325, đơn 47, 48) và `smoke52421431@example.com` (id 326, đơn 49–55): tài khoản và bản ghi `payments` dọn được bằng `scripts/clean-test-data.ps1 -Apply` (khớp mẫu `smoke*@example.com`; **hỏi sinh viên trước khi chạy**).
- Đơn trong `order_db` của hai khách này: script chưa dọn `order_db`. Lệnh xóa riêng (in ra, **chưa chạy**):
  `docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('47','48','49','50','51','52','53','54','55'); DELETE FROM orders WHERE customer_id IN (325, 326) AND id IN (47,48,49,50,51,52,53,54,55);"`
- Thông điệp trên `order-events` (124) và `processed_events` trong `payment_db` giữ nguyên (không xóa topic).
