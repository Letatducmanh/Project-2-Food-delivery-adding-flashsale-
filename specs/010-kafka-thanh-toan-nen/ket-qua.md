# Kết quả tính năng 010 – Phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

Ngày kiểm: 2026-12-09 (giờ UTC). Bản này ghi số liệu thật của T044 (mục 1), T045 (mục 2), T051 (mục 3), T052 (mục 4), dữ liệu thử còn lại (mục 5), T055 (mục 6, dựng image và smoke container), T055b (mục 7, dọn dữ liệu thử) và **Hạn chế đã biết** (mục 8). Mỗi con số thời gian là **một lần đo**, không phải thống kê.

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

## 6. T055 – Docker: dựng lại mọi image và smoke chế độ container

Ngày 2026-12-09, sinh viên đồng ý trước khi chạy. Dịch vụ chạy từ máy host đã dừng từ trước. Không `docker compose down`, không xóa volume, không xóa topic.

**Dựng image** (`docker compose --profile gateway build <service>`, từng service một, exit code đọc từ từng lần):

| Image | Kết quả | Thời gian |
|---|---|---|
| discovery-server | thành công (exit 0) | 20 giây |
| api-gateway | thành công (exit 0) | 14 giây |
| identity-service | thành công (exit 0) | 55 giây |
| restaurant-service | thành công (exit 0) | 24 giây |
| order-service | thành công (exit 0) | 44 giây |
| payment-service | thành công (exit 0) | 18 giây |

Cả sáu Dockerfile dựng được (cả sáu đã được sửa ở Phase 1 để chép thêm module mới `event-consumer-common` vào ngữ cảnh Maven). Ngày tạo của `api-gateway`, `restaurant-service`, `identity-service` và `discovery-server` ở `docker images` không đổi (15 giờ, 35 giờ, 3 tuần, 4 tuần trước) nên các image này dùng lại tầng đệm của Docker; chỉ `order-service` và `payment-service` có image mới (3 phút trước). Kết quả chứng minh các Dockerfile dựng được với cây mã hiện tại; không chứng minh dựng từ đầu (`--no-cache` không chạy).

**Khởi động** (`docker compose --profile gateway up -d`): 10 container, tất cả `healthy` trong khoảng 1 phút 10 giây. Eureka có đủ `API-GATEWAY`, `IDENTITY-SERVICE`, `ORDER-SERVICE`, `PAYMENT-SERVICE`, `RESTAURANT-SERVICE` (order-service vào Eureka sau khoảng 20 giây nữa vì `Started ... in 76,8 giây`; container chạy chậm hơn máy host, 19,3 giây). `payment-service` trong container nối Kafka qua `kafka:19092` (cổng 8090 và 8091 không publish). Compose tạo lại cả `postgres` và `redis` (thời gian chạy của chúng về 0); dữ liệu còn nguyên vì volume giữ: `payments` vẫn 55 dòng ngay trước khi chạy smoke. Nhật ký `payment-service` và `order-service`: 0 dòng `ERROR`, một cảnh báo `LoadBalancerCaffeineWarnLogger` mỗi service.

**Smoke chế độ container** (`.\scripts\smoke-010.ps1`, không sửa script, Gateway `localhost:8080`, Kafka đọc qua `docker compose exec kafka`): **22/22 bước đạt, thoát 0, 37 giây**.

| Bước | Kết quả |
|---|---|
| K0 | `payments` có bảng, topic `order-events` có, `payment-service` UP trên Eureka |
| K1 | đơn A (id 56, `DH2612090010`, 80 000 đồng) đặt, xác nhận, chuẩn bị, giao, hoàn tất: mọi bước `200` |
| K2 | đơn B (id 57) đặt rồi khách hủy: `201`, `200` |
| K3 | 6 dòng outbox của A và B đều `SENT` sau **1,5 giây** (host: 0,9 giây) |
| K4 | khóa 56: `OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted`; khóa 57: `OrderCreated, OrderCancelled`; đọc 131 thông điệp từ đầu |
| K5 | đơn 56 `PAID` 80 000, có `paid_at`, version 1; đơn 57 `CANCELLED`, version 1; sau **0,5 giây** |
| K6 | phát lại `OrderCreated` (eventId `70c57a28-75a0-4b21-855b-fa814a637d88`): vẫn 1 bản ghi `PAID` version 1, `processed_events` 1 dòng |

Sau smoke: `order-events` 131 thông điệp (59/48/24), nhóm `payment-service` độ trễ 0 ở cả ba partition, DLT 0 ở cả ba partition; outbox 129 `SENT`; `payments` 57 (17 `CANCELLED`, 12 `PAID`, 28 `PENDING`), `processed_events` 129.

Dữ liệu thử mới: khách `smoke10695991@example.com` (id 327), đơn 56 và 57. Lệnh xóa riêng đơn (in bởi smoke, chưa chạy): `docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('56','57'); DELETE FROM orders WHERE customer_id = 327 AND id IN (56,57);"`.

## 7. T055b – Dọn dữ liệu thử sau smoke Docker

Ngày 2026-12-09. Mỗi bước hỏi sinh viên trước khi chạy; sinh viên đồng ý cả hai (`-Apply` và xóa đơn trong `order_db`, có sao lưu).

| Bước | Lệnh | Số liệu |
|---|---|---|
| 1. Xem thử | `.\scripts\clean-test-data.ps1` (thoát 0) | tài khoản xóa 3 (325, 326, 327), giữ 17; quán xóa 0, giữ 12; thanh toán xóa 11 (`CANCELLED` 2, `PAID` 2, `PENDING` 7; tổng 880 000 đồng); nghi vấn: khách 321, 3 bản ghi, giữ; `payments` 57, `processed_events` 129; khóa đệm Redis sẽ xóa 2 |
| 2. Xóa | `.\scripts\clean-test-data.ps1 -Apply` (đúng một lần, thoát 0) | tự sao lưu `identity_db`, `restaurant_db`, `payment_db` ra `data/backup/*-20261209-125443.dump` (Git bỏ qua); `payments` 57 → 46 (xóa 11), `payment_transactions` 0 → 0, `refunds` 0 → 0, `processed_events` 129 → 129; tài khoản 3 bị xóa; Redis xóa 2 khóa |
| 3. Xem thử lại | cùng lệnh xem thử (thoát 0) | tài khoản sẽ xóa 0, giữ 17; thanh toán sẽ xóa 0; `payments` còn 46; **khách 321 vẫn nghi vấn với 3 bản ghi** (`CANCELLED`, `PAID`), không xóa |
| 4. Xóa đơn thử trong `order_db` | sao lưu `pg_dump -Fc` ra `data/backup/order_db-20261209-130033.dump` (61 446 byte, `pg_restore --list` thấy 7 bảng dữ liệu, Git bỏ qua), rồi một giao dịch hai câu `DELETE` (dòng outbox của đơn 47 đến 57, rồi `orders` có `customer_id IN (325, 326, 327)` và `id IN (47..57)`) | trước: `orders` 57, `outbox_events` 129, `order_items` 78, `order_status_history` 150; xóa 19 dòng outbox và 11 đơn; sau: `orders` **46**, `outbox_events` **110**, `order_items` 67, `order_status_history` 129. Đơn của khách 324 (43) và 321 (3) không đổi |

Xem thử trước khi xóa `order_db` (chỉ đọc): đúng 11 đơn của ba khách thử (325: 47 `COMPLETED`, 48 `CANCELLED`; 326: 49 đến 55 `PENDING_CONFIRMATION`; 327: 56 `COMPLETED`, 57 `CANCELLED`) và 19 dòng outbox đi kèm.

Trạng thái sau dọn: `order_db` 46 đơn và 110 dòng outbox (đúng như trước T045); `payment_db` 46 `payments` (10 `PAID`, 15 `CANCELLED`, 21 `PENDING` của 46 đơn thật, khớp D142); còn lại không dọn được theo thiết kế: 131 thông điệp trên `order-events` (có thông điệp của đơn thử) và 129 dòng `processed_events` (xem mục Hạn chế).

Mục 5 ở trên mô tả dữ liệu thử còn lại trước T055b; khách 325, 326, 327, các đơn 47 đến 57 và `payments` của họ nay đã xóa.

## 8. Hạn chế đã biết

1. **Mỗi lượt quét chỉ phát một sự kiện của mỗi đơn** (giữ thứ tự, research D132). Đơn có nhiều sự kiện tồn đọng cần nhiều lượt, mỗi lượt 1 giây. Lần chạy đầu với dữ liệu cũ (mục 2) đúng như vậy: 110 dòng phát hết sau 4 lượt (46, 38, 16, 10 dòng), 24,5 giây từ lệnh chạy order-service. Đơn có số sự kiện tồn đọng lớn hơn bốn thì lâu hơn tương ứng.
2. **Dữ liệu thanh toán của đơn thử còn lại sau khi dọn.** `clean-test-data.ps1` không dọn `order_db` (T055b dọn tay đơn 47 đến 57 bằng SQL in sẵn). `payments` của khách đã bị xóa từ trước (khách 321, 3 bản ghi) chỉ được liệt kê là nghi vấn, không xóa. `processed_events` (129 dòng) và các thông điệp đã phát trên `order-events` (131, gồm thông điệp của đơn thử) không bị dọn; không xóa topic.
3. **Thứ tự có thể gãy khi phát tay.** Phát lại bằng `kafka-console-producer` hoặc sửa tay dòng `FAILED` (khi các dòng sau của đơn đã được xử lý khác đi) làm thứ tự thông điệp trên topic không còn được bảo đảm. Bên nhận có quy tắc C2 (bảng quy tắc D139) nên kết quả cuối của đơn COD vẫn đúng, nhưng chỉ bên nhận được bảo vệ, topic thì không.
4. **Truy vấn chọn dòng cho bộ phát quét bảng `outbox_events` mỗi lượt, không có chỉ mục riêng** (D144). Đo T061 (2026-12-09, `EXPLAIN (ANALYZE, BUFFERS)` câu `SELECT_BATCH` với `LIMIT 50`, container `postgres:16` tạm, cấu hình mặc định `shared_buffers` 128 MB, dữ liệu nằm hết trong bộ đệm, 2.500 dòng `PENDING` của 1.000 đơn, còn lại `SENT`): Execution Time 50.000 dòng (16 MB gồm chỉ mục): 31,5, 31,1 và 30,7 ms (ba lần chạy liên tiếp); 200.000 dòng (64 MB): 44,8, 54,5 và 47,6 ms; kế hoạch ở cả hai cỡ là **Nested Loop Anti Join** (không phải anti-join băm như dự đoán ở D144) với `Materialize` trên một lần `Seq Scan` toàn bảng lọc `status <> 'SENT'`, phía ngoài đọc `idx_outbox_events_pending`. Thời gian tăng chậm theo cỡ bảng (khoảng 1,5 đến 1,7 lần khi bảng lớn gấp 4) và dưới ngưỡng 100 ms của T061; phần tốn là quét toàn bảng một lần mỗi lượt và vòng lặp lồng theo số dòng `PENDING`, nên số dòng chưa gửi ảnh hưởng nhiều hơn cỡ bảng (lượt đo có 2.500 dòng chưa gửi, nhiều hơn mức bình thường). **Chưa đo:** bộ đệm lạnh hoặc đĩa thật, ít dòng `PENDING` (mức vận hành bình thường), nhiều bản order-service chạy cùng lúc, bảng lớn hơn 200.000 dòng. Thêm chỉ mục cần migration `V3` của order-service, ngoài phạm vi 010.
5. **Dòng `FAILED` chỉ sửa được bằng SQL tay** (quickstart mục 6, C4); **không có công cụ phát lại** dòng `FAILED`, và **không có công cụ phát lại thông điệp ở topic DLT** (`order-events.payment-service.DLT`, 3 partition). Hai topic này rỗng trong mọi lần kiểm.
6. **order-service khởi động chậm khi Kafka tắt.** Đo một lần (T052): `Started ... in 84.716 seconds`, so với 19,3 giây khi Kafka chạy (chênh khoảng 65 giây). Nguyên nhân: `KafkaAdmin` (khai báo topic `order-events` lúc khởi động) chờ siêu dữ liệu từ broker cho tới hết thời gian chờ của client rồi mới đi tiếp; thời gian chênh khớp với mặc định 60 giây của client Kafka, chưa chỉnh cấu hình. Khi hết thời gian chờ, nhật ký có đúng **một dòng `ERROR`** `KafkaAdmin : Could not configure topics` (cùng các cảnh báo `NetworkClient`), ứng dụng không dừng, health và Eureka `UP`, đặt hàng `201` ngay sau đó (0,465 giây). FR-008 chỉ yêu cầu order-service lên được và đặt hàng không bị chậm hay hỏng; điều đó đạt, nhưng "lên được" mất khoảng 85 giây chứ không phải tức thì. Hệ quả: nếu Kafka tắt mà order-service phải khởi động lại thì có khoảng 85 giây chưa nhận yêu cầu; dòng `ERROR` đó không phải lỗi của ứng dụng.
7. **Mọi con số thời gian trong tài liệu này là một lần đo** (một máy, một lần chạy): 0,9 giây và 1,5 giây (K3), 24,5 giây (lần chạy đầu), 8,7 giây (Kafka phục hồi), 84,7 giây (khởi động khi Kafka tắt), 76,8 giây (order-service khởi động trong container). Không dùng làm số liệu thống kê.
8. **Đã có một lần `.\mvnw.cmd clean test` liền mạch xanh** (T060, 2026-12-09, 06:14:57 đến 06:36:33 UTC): BUILD SUCCESS, **3636 test, 0 lỗi, 1 bỏ qua**, Maven báo 21 phút 17 giây (từng module: `discovery-server` 2, `api-gateway` 530, `identity-service` 174, `restaurant-service` 2424, `order-service` 420, `event-consumer-common` 18, `payment-service` 68). Trước đó, ở T054, lần đầu trượt hai test đếm token theo giây của `api-gateway` khi máy tải và phải chạy hai lượt ghép lại; lần liền mạch này không trượt, nhưng hai test đó vẫn nhạy với tải máy (chạy một lần, không phải bằng chứng chúng ổn định).
9. **Hai bản order-service chạy thật chưa được thử**: `OutboxPublisherConcurrencyTest` dùng hai luồng cùng gọi lượt phát trong một tiến trình, trên một database; khóa dòng bỏ qua dòng đang bị khóa (`FOR UPDATE SKIP LOCKED`) do PostgreSQL bảo đảm, nhưng smoke không chạy hai tiến trình.
