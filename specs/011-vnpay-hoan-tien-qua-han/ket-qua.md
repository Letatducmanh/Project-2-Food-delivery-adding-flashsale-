# Kết quả: 011 VNPay, hoàn tiền, hủy đơn quá hạn

Ngày 2026-12-15, nhánh `011-vnpay-hoan-tien-qua-han`. Kiểm thử và đột biến: [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md).

## 0. Trạng thái

- **Đã làm:** User Story 1 (trả bằng VNPay/Mock), User Story 2 (hoàn tiền) và User Story 3, **bộ hủy đơn quá hạn** (Phase 4, T100–T108; FR-301–FR-307; SC-006, SC-007). `order-service` quét định kỳ đơn `PENDING_PAYMENT` quá hạn thanh toán cộng ân hạn `G` (`PAYMENT_TIMEOUT`) và đơn `PENDING_CONFIRMATION` quá hạn xác nhận (`CONFIRMATION_TIMEOUT`, không có ân hạn). Test `order-service`: 591 (mục 1). Đột biến M12 (a, b, c), M13 (a, b) và M15a: đều bị test bắt (bảng ở [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md)).
- **Đã chạy thật (2026-12-15, chế độ host, Mock):** smoke T130 gồm cả `-Expiry` (V9, mục 4), kiểm tay T127, T128, T129, dọn dữ liệu thử (T125).
- **Chạy thật ở chế độ container (2026-12-15):** smoke T131 cùng `-Expiry` (mục 4), 85/85.
- **Chưa chạy thật:** thử sandbox (T126, do sinh viên làm).

## 1. Số test (T132)

**Chạy lại sau Phase 4 (2026-12-15, log `%TEMP%\t132-phase4.log`, kết thúc 21:19):** `.\mvnw.cmd clean test`, một lượt liền mạch cả dự án: **BUILD SUCCESS**, tổng thời gian **27 phút 45 giây**, **4230 test, 0 lỗi, 0 trượt, 4 bỏ qua**. Số từng module ở bảng dưới (tổng cộng các dòng "Tests run" của từng module trong log; module cha `food-delivery-parent` không có test).

Lịch sử: lượt T132 đầu tiên, chạy trước khi có Phase 4: `.\mvnw.cmd clean test`, **BUILD SUCCESS**, 20 phút 18 giây, 4183 test, 0 lỗi, 0 trượt, 4 bỏ qua (order-service 554, payment-service 453).

Sau đó thêm `V3` và một ca vào `SchemaMigrationTest`, rồi chạy lại `.\mvnw.cmd -pl payment-service -am clean test`: `payment-service` 454 test (bỏ qua 3), `event-consumer-common` 18, 0 lỗi.

Sau lần chạy smoke thật phát hiện lỗi `415` (T123b), sửa `PaymentController` và thêm 8 ca (3 trong `PaymentControllerTest`, 5 trong `PaymentLinkChunkedBodyTest`), chạy lại `.\mvnw.cmd -pl payment-service -am clean test`: `payment-service` **462** test (bỏ qua 3), `event-consumer-common` 18, 0 lỗi. Sau đó thêm một ca vào `RefundRetryScheduleTest` (T128): chạy riêng bốn lớp `RefundRetryScheduleTest`, `RefundSweeperTest`, `RefundExecutionTest`, `PaymentPropertiesTest` được 35 test, 0 lỗi; **chưa chạy lại toàn bộ** `payment-service` (kỳ vọng 463; lượt T132 chạy lại sau Phase 4 ở đầu mục này xác nhận 463). Các module khác không chạy lại (không tệp nào của chúng đổi).

| Module | Trước 011 | Sau 011 | Bỏ qua |
|---|---|---|---|
| `discovery-server` | 2 | 2 | 0 |
| `api-gateway` | 530 | 558 | 1 (`@Disabled` có sẵn) |
| `identity-service` | 174 | 174 | 0 |
| `restaurant-service` | 2424 | 2424 | 0 |
| `event-consumer-common` | 18 | 18 | 0 |
| `order-service` | 420 | 591 (sau Phase 4: 554 + 36 test hủy đơn quá hạn + 1 `SchedulingPoolTest`) | 0 |
| `payment-service` | 68 | **468** (463 của T132 + 5 của T143: 4 ca `OutboxPropertiesTest`, 1 ca `PaymentOutboxAckWaitTest`; chạy lại `.\mvnw.cmd -pl payment-service test` 2026-12-15, 9 phút 25 giây, 0 lỗi, 0 trượt) | 3 (`VnpaySandboxManualTest`) |
| **Tổng toàn dự án** | 3636 | **4230** (từ log T132 sau Phase 4, chưa tính T143); cộng 5 ca của T143 là **4235**, chưa chạy lại cả dự án | 4 |

Ba test "bỏ qua" của `payment-service` đều đến từ một tệp: `payment/manual/VnpaySandboxManualTest` (ba ca, mỗi ca một bước của T126). Lớp này chỉ chạy khi đặt `VNPAY_SANDBOX=1`; các lượt chạy đã ghi ở đây không đặt, không gọi VNPay. Tệp **chưa được Git theo dõi** (sinh viên quyết định theo dõi hay xóa, T144); trên bản đã commit lúc đó, `payment-service` là 451 test, 0 bỏ qua (chưa tính các ca thêm sau đó, chưa commit).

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
- Truy vấn đơn quá hạn (T103, Phase 4): `Index Scan using idx_orders_payment_deadline` và `idx_orders_confirm_deadline` trên 20 000 đơn đã xong + 3 000 + 3 000 đơn chờ, sau `ANALYZE`; không có `Seq Scan`, không cần `V3` cho order-service.

## 4. Smoke và kiểm tay

| Việc | Kết quả |
|---|---|
| T130 smoke host (`smoke-011.ps1 -CheckDb`, `-CheckDb -Expiry`, `smoke-008.ps1`) | **Đạt**: `smoke-011 -CheckDb -Expiry` 85/85 (V0–V9), `smoke-011 -CheckDb` 57/57 (V0–V8), `smoke-008` 31/31 (bên dưới) |
| T131 smoke container (`smoke-011.ps1 -CheckDb -Expiry`) | **Đạt**: 85/85, 128 s, năm service trong container (đoạn dưới) |
| `-Expiry`, bước V9 | **Đạt**: 28 kiểm V9 trong 85/85 (bên dưới); hạn ngắn đặt ở host, không phải mặc định |
| T127 Kafka ngừng | **Đạt** (bên dưới) |
| T128 hoàn tiền `FAILED` | **Đạt**, kèm một chỗ lệch lời đã sửa (bảng bên dưới) |
| T129 Gateway chặn | **Đạt**: `401`, `403`, `401` (bên dưới; `PaymentRoutesTest` kiểm tự động) |
| T125 dọn dữ liệu thử | **Đã chạy thật** (bên dưới) |
| T126 sandbox: U1, U2, U5 | **Chưa xác nhận** |

**T130 (2026-12-15, chế độ host, Mock)**: `smoke-011.ps1 -CheckDb` thoát `0`, **57 bước, 57 đạt, 0 trượt, 47 s**. Đo: lấy liên kết lần 1 sau 2,8 s; IPN thành công → đơn `PENDING_CONFIRMATION`/`PAID` sau 1,8 s (SC-001 ≤ 10 s); hủy do IPN thất bại 1,1 s; hoàn tiền (V6, V7) 1,8 s. `smoke-008.ps1` (không `-CheckDb`) thoát `0`, **31 kịch bản, 31 đạt, 0 trượt, 13 s**; E8 `PENDING_PAYMENT` và E10 `PAID` đúng sau T076, T077. Khối `-CheckDb` của `smoke-008` không chạy (kiểm outbox `PENDING`, trong khi bộ phát từ 010 chuyển `SENT`; suy ra từ mã). Các lượt trước trượt: hai lượt dừng ở V0 vì `401` khi đăng nhập `mau.quan01` (đã đặt lại mật khẩu 13 tài khoản mẫu ở dev do quên, sao lưu `identity_db` trước); một lượt trượt ở V2 với `415` (lỗi thật, T123b: Gateway chuyển POST không thân thành `Transfer-Encoding: chunked` rỗng; đã sửa `PaymentController`, giữ nguyên `smoke-011.ps1`). Phần `-Expiry` và V9 chạy sau Phase 4 (đoạn dưới).

**T130 `-Expiry`, V9 (2026-12-15, chế độ host, Mock, một lượt)**: `.\scripts\smoke-011.ps1 -CheckDb -Expiry` thoát `0`, **85 bước, 85 đạt, 0 trượt, 140 s** (V0–V8 57 bước chạy lại và vẫn đạt, V9 28 bước). Cấu hình: `order-service` với `ORDER_PAYMENT_TIMEOUT=1m`, `ORDER_CONFIRM_TIMEOUT=1m`, `ORDER_PAYMENT_GRACE=10s`, nhịp quét mặc định 10 s; `payment-service` `PAYMENT_MOCK_REFUND_MODE=accept`, provider Mock. Script tự kiểm cấu hình qua dữ liệu đơn: hạn trả V9a = `createdAt` + 60,0 s; hạn xác nhận còn 59 s ở V9b, V9c, V9d. Cận chờ (hạn + `G` + nhịp + 10 s + dung sai 5 s): đơn chưa trả 35 s sau hạn thanh toán; đơn chờ xác nhận 25 s sau hạn xác nhận (không có `G`).

| Ca | Kết quả | Từ hạn đến `CANCELLED` **theo `cancelledAt`** (order-service) | Thăm dò thấy sau | Cận |
|---|---|---|---|---|
| V9a đơn VNPAY không trả | `CANCELLED`/`PAYMENT_TIMEOUT`, `paymentStatus` `UNPAID`, lịch sử có bước `CANCELLED` do `SYSTEM` | 13,9 s (không sớm hơn `G` − 1 = 9 s: đạt) | 14,4 s | 35 s |
| V9b đơn đã trả, quán không xác nhận | `CANCELLED`/`CONFIRMATION_TIMEOUT`; hoàn tiền `REFUNDED` sau 1,1 s; đúng một lệnh hoàn `CONFIRMATION_TIMEOUT`/`SUCCESS`/80000; một `PaymentRefunded` `SENT`, một `PaymentCompleted` | 9,5 s | 10,3 s | 25 s |
| V9c đơn COD không xác nhận | `CANCELLED`/`CONFIRMATION_TIMEOUT`, `paymentStatus` `UNPAID` | 8,1 s | 11,9 s | 25 s |
| V9d đối chứng: đã trả, quán xác nhận kịp | vẫn `CONFIRMED`/`PAID`, không có `cancelReason`; kiểm 16,1 s sau hạn xác nhận (≥ nhịp quét 10 s) | không bị hủy | – | – |

Đọc số đo: cột "theo `cancelledAt`" là chênh giữa `cancelledAt` của order-service và hạn (`paymentDeadline` của payment-service cho V9a, `confirmDeadline` cho V9b, V9c); cột "thăm dò" là thời điểm script thấy `CANCELLED` bằng vòng hỏi mỗi 0,5 s, nên không nhỏ hơn số theo `cancelledAt`. V9c lớn hơn 3,8 s vì script chỉ bắt đầu chờ V9c sau khi V9a, V9b và kiểm hoàn tiền xong, lúc đó đơn đã bị hủy: số thăm dò của V9c phản ánh thứ tự chạy của script, không phải độ trễ của hệ thống; số đáng tin là số theo `cancelledAt`. Độ trễ phụ thuộc pha của nhịp quét 10 s: V9a nằm trong khoảng `G` đến `G` + 10 s (10–20 s), V9b và V9c trong khoảng 0–10 s; cả ba đều trong cận SC-006. Mỗi ca chỉ đo một lần, chưa lặp.

**T131 smoke chế độ container (2026-12-15, Mock, một lượt)**: sau `docker compose --profile gateway up -d --build` (một lần, build không lỗi), `.\scripts\smoke-011.ps1 -CheckDb -Expiry -Gateway http://localhost:8080 -Eureka http://localhost:8761` thoát `0`, **85 bước, 85 đạt, 0 trượt, 128 s** (V0–V8 57 bước, V9 28 bước). Cấu hình đặt trong tiến trình chạy Compose: `ORDER_PAYMENT_TIMEOUT=1m`, `ORDER_CONFIRM_TIMEOUT=1m`, `ORDER_PAYMENT_GRACE=10s`, `PAYMENT_MOCK_REFUND_MODE=accept`, provider Mock; `VNPAY_HASH_SECRET` ở User scope (không đọc, không in). Compose: payment-service không publish cổng, các biến truyền qua `${...}`. Sau smoke đã dừng đúng năm container ứng dụng (`stop`, không `down`, không đụng postgres, kafka, redis, discovery-server).

| Ca | Kết quả | Từ hạn đến `CANCELLED` theo `cancelledAt` | Thăm dò thấy sau | Cận | Cùng ca ở chế độ host |
|---|---|---|---|---|---|
| V9a đơn VNPAY không trả | `CANCELLED`/`PAYMENT_TIMEOUT`, `UNPAID`, có bước `SYSTEM`; không sớm hơn `G` − 1 | 17,9 s | 18,2 s | 35 s | 13,9 s |
| V9b đã trả, quán không xác nhận | `CANCELLED`/`CONFIRMATION_TIMEOUT`; `REFUNDED` sau 0,2 s; một lệnh hoàn; một `PaymentRefunded` `SENT` | 3,0 s | 13,8 s | 25 s | 9,5 s |
| V9c COD không xác nhận | `CANCELLED`/`CONFIRMATION_TIMEOUT`, `UNPAID` | 1,6 s | 14,4 s | 25 s | 8,1 s |
| V9d đối chứng | vẫn `CONFIRMED`/`PAID` sau hạn, kiểm lúc 15,4 s sau hạn xác nhận | không bị hủy | – | – | cũng không bị hủy |

Khác biệt container và host: (1) Các số V9 khác nhau giữa hai lần chỉ do pha của nhịp quét 10 s so với hạn của từng đơn: V9a nằm trong khoảng 10–20 s (`G` đến `G` + 10 s), V9b và V9c trong khoảng 0–10 s; cả hai lần đều trong cận. Mỗi ca chỉ đo một lần trong mỗi chế độ, chưa đủ để so độ trễ giữa hai chế độ. (2) Số "thăm dò thấy sau" của V9b, V9c lớn hơn số theo `cancelledAt` vì script chỉ bắt đầu chờ các ca này sau khi V9a xong, lúc đó đơn đã bị hủy (như ở host). (3) Eureka: các container báo `healthy` trước khi order-service và identity-service hiện trên Eureka (khoảng 40 s sau), và Gateway cần thêm thời gian cập nhật; đã chờ rồi mới chạy smoke. Eureka còn một bản ghi cũ của api-gateway chạy từ host ở trạng thái `DOWN` (không ảnh hưởng, script chỉ đếm bản `UP`). (4) V0–V8 kết quả giống host, kể cả hoàn tiền V6 (0,3 s) và V7 (1,1 s) bằng Mock. Không có khác biệt về hành vi nghiệp vụ. Smoke container dùng Mock, không gọi VNPay thật.

**T127 (2026-12-15)**: đơn 69, chỉ container `kafka` bị `pause` (sinh viên đồng ý), tổng 18,8 s. Trong lúc dừng: IPN thành công HTTP 200 `RspCode 00` (+0,1 s); `PaymentCompleted` `PENDING`, `retry_count = 0`, `last_error` rỗng (+0,1 s và +18,0 s); `payments` `PAID`. Sau `unpause`: `SENT` sau 0,5 s, `retry_count = 0`; đơn `PENDING_CONFIRMATION`/`PAID`; `kafka` `healthy`. FR-140 đạt. Không kiểm trực tiếp việc bộ phát có thử gửi trong lúc dừng.

**T129 (2026-12-15)**: qua Gateway thật, không token: `/api/payment-service/payments/orders/1` → `401`; `/api/payment-service/actuator/health` → `403`; `/api/payment-service/vnpay/return` → `401`.

**T128 (2026-12-15)**: Mock `refund-mode=fail`, `N = 5`, `T = 30 s`, bộ quét 5 s; đơn 70 (80000 đồng) đã trả rồi khách hủy. `refunds` đọc mỗi khoảng 1 giây (bảng không lưu mốc từng lần thử, nên sai số đo khoảng 1–1,5 s):

| Lần (`retry_count`) | Mốc từ lúc hủy | Cách lần trước | `status` |
|---|---|---|---|
| 1 | +0,6 s | – | `PENDING` |
| 2 | +36,1 s | 35,4 s | `PENDING` |
| 3 | +65,3 s | 29,2 s | `PENDING` |
| 4 | +95,7 s | 30,4 s | `PENDING` |
| 5 | +121,3 s | 25,6 s | `FAILED` |

Cuối: mã `99`, `last_error = Mock: từ chối 99`, lý do `CUSTOMER_CANCELLED`; `payments` `PAID`; đơn `CANCELLED`; không có `PaymentRefunded`; không có `SUCCESS`. **Kỳ vọng "cách nhau không dưới 30 s" của task T128 chưa chính xác, đã sửa lời:** lịch là mốc tuyệt đối `requested_at + (k−1)×T` (đúng spec FR-215, Q4), nên khoảng cách giữa hai lần có thể thấp hơn `T` tới một chu kỳ quét cộng thời gian thực thi. Hai khoảng ngắn hơn 30 s do lần 4 đến trễ khoảng 5,7 s so với mốc `+90 s` và lần 5 trễ khoảng 1 s so với mốc `+120 s`. Không sửa mã. Test mô tả hành vi: `RefundRetryScheduleTest.aLateRefundIsRetriedOnConsecutiveSweepsBecauseTheScheduleIsAbsolute`.

### Dữ liệu thử đã dọn (T125)

Sinh viên chạy thật `.\scripts\clean-test-data.ps1 -Apply` (2026-12-15), sau khi smoke và kiểm tay xong. Sao lưu ba bản (`identity_db`, `restaurant_db`, `payment_db`), cả ba qua `pg_restore --list`.

| Database | Đã xóa | Trước → sau |
|---|---|---|
| `payment_db` | 9 `vnpay_ipn_logs`, 3 `refunds`, 7 `outbox_events` (`Payment`), 12 `payments` (kéo 9 `payment_transactions` theo `CASCADE`) | `payments` 59→47; `payment_transactions` 9→0; `refunds` 3→0; `vnpay_ipn_logs` 10→1; `outbox_events` 7→0; `processed_events` 155→155 (giữ theo thiết kế) |
| `identity_db` | 8 tài khoản `smoke*` | `users` 25→17; `user_roles` 25→17; `refresh_tokens` 354→346; `outbox_events` 24→16 |
| `restaurant_db` và tệp | không đổi | 12 quán, 116 món, 24 giấy tờ |

Xem thử lần hai sau `-Apply`: 0 để xóa. Còn hai nghi vấn, giữ nguyên theo thiết kế: 1 nhật ký IPN mồ côi (ca mã lạ ở V4, `txn_ref` không thuộc giao dịch nào) và khách 321 (3 bản ghi cũ). Chưa dọn: `order_db` (đơn 59–70 của các khách thử đã xóa) và `vouchers.used_count` (mục 7).

**Lần dọn thứ hai (2026-12-15, 20:22, sau smoke `-Expiry`)**: sinh viên chạy `.\scripts\clean-test-data.ps1 -Apply`. Xóa 1 tài khoản `smoke*` (khách 336) và dữ liệu `payment_db` của đơn 71–79: 9 `payments`, 7 `payment_transactions` (theo `CASCADE`), 4 `refunds`, 9 `vnpay_ipn_logs`, 9 `outbox_events` (`Payment`). Sau dọn (đọc lại bằng truy vấn chỉ đọc): `payments` 60→51; `payment_transactions` 0; `refunds` 0; `vnpay_ipn_logs` 2; `outbox_events` 0. Nghi vấn giữ lại theo thiết kế: 7 bản ghi `payments` của 5 khách không còn trong `identity_db` (321, 330, 332, 333, 334) và 2 nhật ký IPN mồ côi (`NOSUCHREF…`, ca mã lạ ở V4 của hai lần chạy smoke, `txn_ref` không thuộc giao dịch nào). Đơn 71–79 còn trong `order_db`; không còn đơn nào ở `PENDING_PAYMENT`/`PENDING_CONFIRMATION` nên bộ quét hủy đơn quá hạn không đụng tới.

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

**Cập nhật sau 011 (củng cố, việc 2, 2026-12-15):** `queryTransaction` (U2 áp dụng cho `querydr`) nay được job đối soát của payment-service gọi (xem `docs/cung-co-sau-011-payment.md`). Vì `querydr` thật vẫn chưa được kiểm (T126), job chỉ áp dụng kết quả khi `vnp_ResponseCode` là `00` và `vnp_TransactionStatus` là `00` (thành công, số tiền khớp) hoặc `02` (thất bại); mọi kết quả khác, kể cả lỗi mạng hay chữ ký sai, giữ giao dịch ở `PENDING`. Mock có thêm `PAYMENT_MOCK_QUERY_MODE` (`success`, `failed`, `notfound`, `unknown`; mặc định `unknown`).

## 6. Ghi chú khác

- `PAYMENT_METHOD_NOT_SUPPORTED` **được giữ trong `ErrorCode`**, từ 011 không còn chỗ nào phát.
- Nhánh tạm `TEMP-P3` của Phase 2 đã thay hết (T095, T096); tìm trong mã chính: 0 kết quả.
- Bộ hủy đơn quá hạn đã làm (Phase 4): `ORDER_PAYMENT_GRACE` (khai ở `.env.example`, `docker-compose.yml`) và `app.order.expiry.*` do `OrderExpiryService`, `OrderExpiryScheduler`, `ExpiryProperties` của order-service đọc; không còn phần cấu hình thừa. Chạy với hạn ngắn (1 phút) chỉ để thử smoke; mặc định của hệ thống giữ nguyên.

## 7. Hạn chế đã biết

- Bộ hủy đơn quá hạn: đơn lỗi **không tính vào `batch-size`** (tránh một nhóm đơn lỗi vĩnh viễn chiếm hết lô). Hệ quả: mỗi lượt có thể thử lại mỗi đơn lỗi đúng một lần, nên chi phí một lượt cộng thêm số đơn lỗi (mỗi đơn một giao dịch thất bại). Đơn lỗi không bị loại khỏi lượt sau; chỉ nhật ký WARN báo.
- Container PostgreSQL của test order-service đặt `max_connections=300` (`OrderIntegrationTest`): mỗi ngữ cảnh Spring khác nhau về thuộc tính giữ một pool Hikari riêng suốt JVM test và mặc định 100 kết nối đã hết (lần chạy cả bộ lỗi 15 test `too many clients already`). Ngoài ra các lớp test hết hạn dùng chung một ngữ cảnh (`OrderExpiryIntegrationTest`).
- Một lượt quét chậm của bộ hủy đơn không còn làm bộ phát outbox chậm theo: `spring.task.scheduling.pool.size: 2` ở `application.yml` của order-service (như payment-service), có `SchedulingPoolTest`. Hai luồng chỉ đủ cho hai bộ lập lịch hiện có; thêm bộ `@Scheduled` thứ ba chạy lâu thì phải tăng.
- Route IPN không giới hạn tốc độ; `vnpay_ipn_logs` có thể đầy.
- Trang giả lập Mock: đã xong ở 012, xem specs/012-giao-dien-thanh-toan/ket-qua.md.
- `paymentDeadline` chưa có trong `OrderDetail`; 012 lấy từ `GET /payments/orders/{orderId}`.
- Không theo dõi tình trạng tất toán sau khi VNPay nhận lệnh hoàn.
- Lệnh hoàn `FAILED` không tự tạo lại; không có công cụ chạy lại.
- Lịch hoàn tiền theo mốc tuyệt đối `requested_at + (k−1)×T`: sau khi payment-service ngừng lâu hơn `(N−1)×T` khi còn lệnh `PENDING`, các lần thử còn lại nối nhau theo chu kỳ quét (5 s) rồi `FAILED` nhanh, không có khoảng chờ `T` giữa chúng. Ứng viên củng cố sau 011 (cùng nhóm với việc chạy lại hoàn tiền `FAILED`): tính mốc kế từ lần thử trước (`last_attempt_at + T`, cần cột mới nên cần `V4`), hoặc chấp nhận hành vi này. Tệp đang giữ danh sách việc củng cố sau 011 là `docs/cat-giam-pham-vi.md` mục 7.3 (chưa sửa ở 011; hai ứng viên bổ sung ghi ở `docs/tien-do-thiet-ke-csdl.md` mục 21.4, và mục 8 dưới đây).
- `scripts/clean-test-data.ps1` không dọn `order_db` và `vouchers.used_count`: đơn 59–70 và 71–79 của các khách thử còn trong `order_db`, mồ côi vì tài khoản đã bị xóa khỏi `identity_db` (không khóa ngoại giữa hai database). Script cũng không liệt kê đơn dùng voucher của khách thử (thông tin đó chỉ có ở `order_db`).
- Theo thiết kế, script giữ `processed_events` (155 dòng không đổi) và chỉ đếm là nghi vấn, không xóa: nhật ký IPN có `txn_ref` không thuộc giao dịch nào (sau lần dọn 20:22 còn 2 dòng, ca mã lạ ở V4 của hai lần chạy smoke), sự kiện `Payment` không còn thanh toán. Sau lần dọn đó `payment_db` có 51 `payments`, trong đó 7 bản ghi của 5 khách không còn ở `identity_db` (321, 330, 332, 333, 334) bị giữ làm nghi vấn. Bốn bản ghi `CANCELLED` của khách 330, 332, 333, 334 (đơn 59, 60, 66, 69) sinh ra lúc 12:45 UTC: bộ hủy đơn quá hạn của order-service chạy lần đầu hủy bốn đơn cũ còn treo (12:45:12 UTC), payment-service nhận `OrderCancelled` và tạo dòng `CANCELLED` (chưa có thì tạo, `VnpayPaymentService`) trong vòng 2 giây. Phần `payment_db` của script (T125) đã chạy thật ngày 2026-12-15 (mục 4).

**Đã xử lý ở lượt converge (2026-12-15; không còn là hạn chế):**

- **F1 (T142):** chú thích của `.env.example` và `docker-compose.yml` từng nói chế độ mock không cần khóa. Đã sửa đúng với mã: mock thiếu `VNPAY_HASH_SECRET` thì service vẫn khởi động (cảnh báo) nhưng lấy liên kết trả `503 PAYMENT_NOT_CONFIGURED` và IPN trả `97`; chạy demo hoặc smoke bằng mock phải đặt `VNPAY_HASH_SECRET` (giá trị ngẫu nhiên, qua biến môi trường); `VNPAY_TMN_CODE` để trống thì mock dùng `MOCK0001`. Chỉ đổi dòng chú thích (`git diff` của hai tệp chỉ có dòng bắt đầu bằng `#`).
- **F2 (T143, FR-112):** giới hạn chờ xác nhận của bộ phát outbox payment-service từng đặt cứng 15 giây trong `OutboxRelay`; nay là `app.outbox.publisher.ack-wait` (mặc định `15s`, phải dương, sai thì service không khởi động). Không có biến môi trường: các thuộc tính cùng nhóm `app.outbox.publisher.*` cũng không có. `ACK_WAIT` không còn được dùng ở nơi nào khác trong `payment-service`. Đột biến M16 ở `giai-thich-kiem-thu.md`.

## 8. Chỗ cần đổi trong docs/ chưa sửa trong 011

Ghi ngày 2026-12-15 khi đồng bộ T136–T138. Các tệp dưới đây **không sửa ở 011** (theo quyết định của sinh viên); sinh viên quyết định khi nào sửa. Số dòng là số dòng của tệp tại thời điểm ghi. Hai điểm đã kiểm lại bằng mã: (1) `/vnpay/return` **không còn route công khai riêng** (D158): gọi không có token bị `401` (T129), `vnp_ReturnUrl` trỏ thẳng về trang frontend, không qua Gateway, (2) khi chưa có bản ghi `payments`, `POST /payments/orders/{orderId}/payment-link` trả `200` với `paymentStatus = PREPARING` và `retryAfterSeconds` (không phải `404`; `404 PAYMENT_NOT_FOUND` chỉ dành cho thanh toán của khách khác: `PaymentLinkService.java:52`, `contracts/payment-api.md` dòng 25, 42, 50).

### 8.1 `docs/dac-ta-use-case-chi-tiet-p4.md`

- **UC14, bước 8 (dòng 51):** thêm tên biến cấu hình của X và Y: `ORDER_PAYMENT_TIMEOUT` (mặc định 10 phút), `ORDER_CONFIRM_TIMEOUT` (mặc định 7 phút). Phần "VNPay = `PENDING_PAYMENT`, `payment_deadline` = bây giờ + X" đã khớp mã. Bước 9 (dòng 52): `OrderCreated` mang `paymentDeadline` (D156).
- **UC15, hậu điều kiện (dòng 78) và bước 2 (dòng 83):** `payments` của đơn VNPAY có thêm `payment_deadline` (cột mới `V2`, chép từ `OrderCreated`).
- **UC15, bước 4 và 5 (dòng 85–86):** liên kết lấy bằng `POST /payments/orders/{orderId}/payment-link` (Gateway: `/api/payment-service/payments/orders/{orderId}/payment-link`); mỗi lần gọi một `payment_transactions` mới, được gọi nhiều lần đến hết hạn; `expires_at` và `vnp_ExpireDate` lấy theo `payment_deadline` của đơn (**không** cộng ân hạn G), không tính từ lúc bấm. Đoạn "đơn Flash Sale: H phút" không thuộc 011.
- **UC15, bước 7 và 8 (dòng 88–89):** backend **không có xử lý Return URL**; `/vnpay/return` không còn route công khai riêng ở Gateway (D158; gọi không có token bị `401`, T129); `vnp_ReturnUrl` trỏ thẳng về trang `/thanh-toan/ket-qua` của frontend, không qua Gateway; trang đó hỏi `GET /payments/orders/{orderId}`.
- **UC15, ngoại lệ 4a (dòng 93):** "payment-service chưa có `payments` thì trả 'đang chuẩn bị'" → ghi rõ: `200` với `paymentStatus = PREPARING` và `retryAfterSeconds` (mặc định 2 giây), không ghi gì, giống hệt cho mọi mã đơn chưa có bản ghi.
- **UC15, ngoại lệ 6a và E2 (dòng 94 và 97):** hủy bởi UC40 với `PAYMENT_TIMEOUT` khi `now ≥ payment_deadline + G` (G = 30 giây). "Thanh toán lại/thử lại: ĐM-02" → ĐM-02 đã chốt **không làm** (spec 011, Clarifications Q1): `PaymentFailed` hủy đơn ngay, không có đường thử lại.
- **UC41, bước 1 (dòng 115):** `vnpay_ipn_logs`: `txn_ref` cắt 50 ký tự hoặc NULL; `query_params` chỉ giữ tham số `vnp_`, tối đa 30, mỗi giá trị cắt 200 ký tự, `vnp_TmnCode` che thành `***`.
- **UC41, bước 5 (dòng 119):** thành công khi `vnp_ResponseCode` = `00` **và** `vnp_TransactionStatus` = `00`; mọi trường hợp khác là thất bại. Cập nhật qua `PaymentResultService.apply` (khóa dòng `payments` bằng `FOR UPDATE`).
- **UC41, bước 8 (dòng 122):** `PaymentCompleted` chỉ áp khi đơn còn `PENDING_PAYMENT`; `confirm_deadline` đặt tại lúc order-service xử lý (không theo `paidAt`).
- **UC41, ngoại lệ 5a (dòng 129):** lý do hoàn tiền của IPN đến muộn là `LATE_PAYMENT` (thay "ĐM-05"); hoàn tiền theo lịch tuyệt đối có thử lại; `PaymentRefunded` đặt `orders.payment_status = REFUNDED`, **không** đổi `status`, **không** ghi `order_status_history`.
- **UC17, bước 6 (dòng 152):** trình tự thật: `refunds` `PENDING` → `SUCCESS`, rồi `payments` `PAID` → `REFUNDED` và phát `PaymentRefunded` trong cùng giao dịch; không phải một bước.
- **UC17, ngoại lệ E1 (dòng 156):** `retry_count` đếm cả lần gọi đầu (`N = 5` nghĩa là gọi đúng 5 lần); lịch tuyệt đối `requested_at + (k−1)×T` (`T` mặc định 30 giây là nhịp, không phải khoảng chờ tối thiểu); `FAILED` thì `payments` vẫn `PAID`; "Admin xử lý tay" chưa có API (việc củng cố sau 011, `docs/cat-giam-pham-vi.md` mục 7.3 việc 3).
- **UC25, bước 4 nhánh từ chối (dòng 177):** không đổi nội dung; chỉ ghi chú hoàn tiền dùng chung `RefundService` với lý do `RESTAURANT_REJECTED`.

### 8.2 `docs/dac-ta-use-case-chi-tiet-p5.md`

- **UC40, bước 1 (dòng 192):** chu kỳ mặc định 10 giây (`app.order.expiry.interval`); bật hoặc tắt bằng `app.order.expiry.enabled` (mặc định bật).
- **UC40, bước 2 (dòng 193):** đơn `PENDING_PAYMENT` bị hủy khi `now ≥ payment_deadline + G` (G = 30 giây, `ORDER_PAYMENT_GRACE`); đơn `PENDING_CONFIRMATION` bị hủy khi `now ≥ confirm_deadline`, **không** có G; mỗi lượt tối đa 50 đơn mỗi loại (`batch-size`). Đơn Flash Sale (H = 5 phút) chưa thuộc 011.
- **UC40, bước 3 (dòng 194):** mỗi đơn một giao dịch (`TransactionTemplate`); chọn từng đơn bằng `ORDER BY hạn LIMIT 1 FOR UPDATE SKIP LOCKED`; tác nhân `SYSTEM`; đơn lỗi bị loại khỏi phần còn lại của lượt chạy và không tính vào `batch-size`; có nhật ký mã đơn và lý do.
- **UC40, bước 6 (dòng 197) và hậu điều kiện (dòng 188):** hoàn kho Flash Sale (UC40.1) **chưa làm ở 011**; ghi chú để không đọc nhầm.
- **UC40, ngoại lệ E2 (dòng 205):** hai instance cùng chạy: `SKIP LOCKED` cộng cập nhật có điều kiện (trạng thái và `version`) bảo đảm mỗi đơn hủy đúng một lần; pool lập lịch 2 luồng (`spring.task.scheduling.pool.size: 2`).
- **UC40, quy tắc (dòng 206):** "X, Y, H lưu thành hạn chót trên bản ghi" vẫn đúng; ân hạn G đọc lúc chạy từ cấu hình, không lưu trên đơn.
- **UC40, lưu ý triển khai (thêm):** lần đầu bộ quét được bật trên database có đơn tồn đọng thì hủy hết đơn quá hạn trong một lượt (đã quan sát 2026-12-15 12:45 UTC: đơn 59, 60, 66, 69).
- **UC16, bước 10 (dòng 165):** "quá hạn thì UC40 hủy đơn và hoàn suất": 011 hủy được đơn `FLASH_SALE` ở `PENDING_PAYMENT`, nhưng hoàn suất chưa làm; ghi "hoàn suất thuộc spec Flash Sale".

### 8.3 `docs/cat-giam-pham-vi.md` mục 7.3

- **Dòng 301:** câu "order-service đang ở `V2`; 011 có thể đã thêm" → "order-service ở `V2` (011 không thêm migration cho order_db); payment-service đã ở `V3` (011 thêm `V2`, `V3`)".
- **Mục 7.3 (hoặc ngay sau):** hai ứng viên bổ sung từ review 011, **chưa** vào 7.3: cột "lần thử kế tiếp" (kiểu `V4`) cho lịch hoàn tiền, và dọn `order_db` + `vouchers.used_count` của khách thử. Hiện chỉ ghi ở `docs/tien-do-thiet-ke-csdl.md` mục 21.4.

### 8.4 Lỗ hổng có từ 008 (không phải của 011)

`order_db` `V2` (008, `Idempotency-Key`) có ở `docs/tien-do-thiet-ke-csdl.md` mục 18 nhưng **không có** ở `docs/thiet-ke-csdl.md` (mục 3.3, 9.3) và `docs/ma-sql-tao-database.md` (mục 5.6). 011 không sửa; cần một lần đồng bộ riêng.

### 8.5 Trong thư mục spec này

- `giai-thich-kiem-thu.md` (không thuộc `docs/`, chưa sửa ở khối này): mục 2 hàng SC-006 ("Mốc thời gian thật đo ở smoke V9 (T107, chưa làm)") và hàng SC-012 ("Chưa chạy; phần quá hạn của smoke chưa viết") đã lỗi thời: V9 đã viết và chạy ở cả hai chế độ (mục 4 của tệp này, 85/85).
