# Quickstart: kiểm phát sự kiện Kafka và payment-service (010)

Lệnh viết cho Windows PowerShell 5.1 (dùng `;`, không dùng `&&`), chạy ở thư mục gốc kho mã. Truy vấn database chạy bằng `psql` trong container PostgreSQL: `docker compose exec -T postgres psql -U postgres -d <db> -c "<SQL>"`.

## 1. Điều kiện

- Docker đang chạy; `docker compose up -d` (postgres, redis, kafka, kafka-ui, discovery-server healthy).
- Chạy service từ máy host: thêm `-Duser.timezone=UTC`. order-service đọc `KAFKA_BOOTSTRAP_SERVERS` (mặc định `localhost:9094`); payment-service cũng vậy, cổng 8090 (ứng dụng) và 8091 (quản trị/actuator).
- Chạy trong container: `docker compose --profile gateway up -d --build` (dựng thêm api-gateway, identity-service, restaurant-service, order-service, payment-service; nối Kafka bằng `kafka:19092`).
- Dữ liệu mẫu của `scripts/seed-sample-data.ps1` đã nạp (chủ quán `mau.quan01`, `mau.quan02`).
- Kafka UI: `http://localhost:8089`.

## 2. Test tự động

```powershell
.\mvnw -pl event-consumer-common test
.\mvnw -pl order-service test
.\mvnw -pl payment-service -am test
```

Cần Docker (Testcontainers khởi động `postgres:16`, `redis:8`, `apache/kafka:4.3.1`). Lớp test chính (tên chốt ở tasks):

| Module | Lớp test | Kiểm |
|---|---|---|
| `event-consumer-common` | `IdempotentEventProcessorTest` | giao 10 lần cùng `eventId` (tuần tự và đồng thời) → bộ xử lý thử chạy đúng 1 lần, 1 dòng `processed_events` (SC-003); bộ xử lý ném lỗi lần đầu → rollback cả hai, giao lại thì xử lý xong (FR-022) |
| `event-consumer-common` | `ConsumerErrorHandlersTest` | thông điệp hỏng vào `<topic>.<group>.DLT` ngay; lỗi tạm thời thử 3 lần rồi vào DLT; thông điệp hợp lệ phía sau vẫn được xử lý (SC-007) |
| `order-service` | `SendFailureClassifierTest` | `TimeoutException`, `NetworkException` (kể cả khi bị bọc) → lỗi tạm thời; `RecordTooLargeException`, `SerializationException`, `InvalidTopicException`, lỗi không phải của Kafka → lỗi thông điệp (research D133) |
| `order-service` | `OutboxPublisherTest` | US1 kịch bản 1, 2, 5 (kịch bản 8 là kiểm tay Kafka UI ở T051): khóa = mã đơn, nội dung JSON tương đương `payload` (so cây JSON, không so chuỗi), `SENT` + `sent_at`, thứ tự trong đơn, phát lại khi đánh `SENT` lỗi (điểm chèn lỗi trong test) |
| `order-service` | `OutboxPublisherKafkaDownTest` | Kafka bị `pause`: 12 lượt liền, mọi dòng vẫn `PENDING`, `retry_count = 0`, không dòng nào `SENT`; `unpause` → mọi dòng `SENT` trong vài lượt (US1 kịch bản 3, 4; SC-002) |
| `order-service` | `OutboxPublisherMessageErrorTest` | `max.request.size=1024` + dòng có `payload` > 1024 byte: mỗi lượt `retry_count` +1, lượt 10 → `FAILED`; dòng sau của cùng đơn bị giữ, đơn khác vẫn đi; sửa tay theo mục 6 → cả đơn đi tiếp đúng thứ tự (US1 kịch bản 6; SC-011) |
| `order-service` | `OutboxPublisherConcurrencyTest` | hai luồng cùng chạy lượt phát trên 100 dòng → mỗi `eventId` xuất hiện đúng 1 lần trên topic (SC-006) |
| `order-service` | `OutboxPublisherScheduleTest` | bộ lập lịch thật (nhịp 1 giây): đơn COD đi hết vòng đời → mọi dòng `SENT` trong 10 giây, đúng 4 sự kiện theo thứ tự (SC-001) |
| `order-service` | `OutboxPublisherStartupWithoutKafkaTest` | khởi động khi không có Kafka → ngữ cảnh lên, đặt đơn trả `201`, dòng `PENDING`, `retry_count = 0` (FR-008); mất khoảng 55 giây vì `KafkaAdmin` chờ metadata |
| `order-service` | test cũ của 008 | vẫn xanh; bộ phát tắt ở profile test (SC-009) |
| `payment-service` | `SchemaMigrationTest` | Flyway V1 chạy, `ddl-auto=validate` đạt |
| `payment-service` | `CodPaymentRulesTest` | mọi ô của bảng quy tắc research D139, VNPay bỏ qua, US2 kịch bản 1–7, 10–13; cả hai thứ tự đến của mỗi sự kiện kết thúc (SC-010) |
| `payment-service` | `PaymentConcurrencyTest` | `OrderCreated` và `OrderCompleted` của cùng đơn xử lý đồng thời → 1 bản ghi, `PAID`; không lỗi trùng khóa (US2 kịch bản 8) |
| `payment-service` | `PaymentConflictTest` | `@MockitoSpyBean` trên `PaymentRepository`, `changeStatus` luôn trả 0 với bản ghi `PENDING` → `apply` đọc và thử đúng 3 vòng rồi ném `PaymentConflictException`, bản ghi không đổi; qua `IdempotentEventProcessor` thì `processed_events` không có dòng của sự kiện (nhánh xung đột của D139) |
| `payment-service` | `OrderEventsConsumerTest` | đầu-cuối qua Kafka thật: tạo, hoàn tất, hủy, giao trùng, thông điệp hỏng vào `order-events.payment-service.DLT`, dừng bên nhận rồi chạy lại thì đọc tiếp (US2 kịch bản 9) |

## 3. Lần chạy đầu với dữ liệu outbox cũ (research D142)

> **Hỏi sinh viên trước khi chạy.** Lần chạy đầu phát 110 dòng cũ lên topic dev và tạo bản ghi trong `payment_db` dev; cần dừng order-service đang chạy bản cũ. Khó hoàn tác.

Đếm **trước** khi chạy order-service bản 010 lần đầu:

```powershell
docker compose exec -T postgres psql -U postgres -d order_db -c "SELECT status, event_type, count(*) FROM outbox_events GROUP BY 1, 2 ORDER BY 1, 2;"
docker compose exec -T postgres psql -U postgres -d order_db -c "SELECT status, count(*) FROM orders WHERE payment_method = 'COD' GROUP BY 1 ORDER BY 1;"
```

Số liệu ngày 2026-12-09: 110 dòng `PENDING` (46 `OrderCreated`) của 46 đơn COD; đơn 10 `COMPLETED`, 15 `CANCELLED`, còn lại 21. Nếu đã tạo thêm đơn sau ngày đó thì dùng số mới.

Chạy order-service và payment-service, chờ khoảng 15 giây, rồi đếm **sau**:

```powershell
docker compose exec -T postgres psql -U postgres -d order_db -c "SELECT status, count(*) FROM outbox_events GROUP BY 1;"
docker compose exec -T postgres psql -U postgres -d payment_db -c "SELECT status, count(*) FROM payments GROUP BY 1 ORDER BY 1;"
```

Kỳ vọng: mọi dòng outbox `SENT`; `payments` có số bản ghi = số đơn COD, với `PAID` = số đơn `COMPLETED`, `CANCELLED` = số đơn `CANCELLED`, `PENDING` = phần còn lại (theo số liệu trên: 10, 15, 21). Trên Kafka UI, topic `order-events` có 110 thông điệp, nhóm `payment-service` có độ trễ 0.

## 4. Kiểm đột biến thủ công (SC-008, quy trình gọn mục 6 điều 2)

Quy tắc của dự án (như 006–008), làm lần lượt từng đột biến, không chạy song song hai đột biến:

1. **Trước** đột biến: ghi mã băm tệp sẽ sửa, bỏ CR trước khi băm để kết quả không phụ thuộc kiểu xuống dòng (chạy trong Git Bash, ở thư mục gốc kho mã):
   ```bash
   tr -d '\r' < <tệp> | git hash-object --stdin
   ```
2. Sửa đúng một chỗ theo bảng dưới; ghi mã băm **lúc đột biến** (cùng lệnh); chạy lớp test ghi bên cạnh, **phải đỏ**.
3. Hoàn nguyên bằng **sửa ngược đúng chỗ đã sửa**. **Không** dùng `git checkout`, `git restore` hay `git stash` (mất mã chưa commit).
4. Ghi mã băm **sau** hoàn nguyên; mã trước và sau **phải bằng nhau** (lệch thì chưa hoàn nguyên xong, sửa lại rồi băm lại).
5. Chạy lại lớp test, **phải xanh**.
6. Ghi vào `giai-thich-kiem-thu.md` (và dòng "Kết quả" của task): đột biến, test đỏ (số test, số trượt), ba mã băm, kết quả chạy lại. Đột biến không làm test đỏ thì **bổ sung test** rồi kiểm lại, không bỏ qua.

| Mã | Điểm lõi | Đột biến | Test phải đỏ |
|---|---|---|---|
| M1 | Nhận trùng không xử lý hai lần | `ProcessedEventStore.tryMarkProcessed` luôn trả `true` (bỏ kiểm trùng) | `IdempotentEventProcessorTest` (bộ xử lý thử đếm 10 lần thay vì 1). **Lưu ý:** test của payment-service có thể vẫn xanh vì quy tắc thanh toán tự nó không đổi khi lặp; vì vậy điểm lõi này được kiểm bằng bộ xử lý thử **có đếm** ở thư viện |
| M2 | Nhận trùng không xử lý hai lần | ghi `processed_events` ngoài giao dịch nghiệp vụ (`Propagation.REQUIRES_NEW` thay cho `MANDATORY`) | `IdempotentEventProcessorTest` (bộ xử lý lỗi lần đầu: dòng `processed_events` còn lại sau rollback, lần giao lại bị coi là trùng, hiệu ứng nghiệp vụ không bao giờ có) |
| M3 | Kafka tạm lỗi thì sự kiện không mất | đánh `SENT` ngay sau khi gọi `send`, không chờ Kafka xác nhận | `OutboxPublisherKafkaDownTest` (dòng thành `SENT` khi Kafka đang `pause`, sau `unpause` thông điệp không có trên topic) |
| M4 | Kafka tạm lỗi thì sự kiện không mất | coi `RetriableException` là lỗi của thông điệp (tăng `retry_count`) | `OutboxPublisherKafkaDownTest` (khi Kafka `pause`, `retry_count` > 0 ngay lượt đầu, dòng không còn `PENDING` nguyên vẹn; thực tế đỏ 2/2) và `SendFailureClassifierTest` (6 ca `retriableKafkaErrorsAreTemporaryEvenWhenWrapped` trượt) |
| M5 | Quy tắc phòng thủ của thanh toán COD (D139) | trong `CodPaymentService.target()`, hai lần riêng: (a) `OrderCancelled` đổi cả bản ghi `PAID` thành `CANCELLED`; (b) `OrderCompleted` đổi cả bản ghi `CANCELLED` thành `PAID` | `CodPaymentRulesTest` (cả hai lần đỏ, mỗi lần 2 trượt trên 52 test) |

Đột biến thêm, không bắt buộc: bỏ điều kiện `NOT EXISTS` (thứ tự trong đơn) → `OutboxPublisherMessageErrorTest` đỏ (dòng sau của đơn bị giữ vẫn được phát).

## 5. Đầu-cuối và smoke

**Smoke tự động** `.\scripts\smoke-010.ps1` (điều kiện như smoke-008: Gateway cổng 8080 và đủ service đang chạy, cả payment-service; script không tự khởi động service). Mã thoát 0 đạt, 1 có bước không đạt, 2 sai điều kiện tiên quyết.

| Bước | Làm | Kỳ vọng |
|---|---|---|
| K0 | Kiểm `payment_db` có bảng `payments` (Flyway đã chạy), topic `order-events` tồn tại, và payment-service có mặt và `UP` trên Eureka (`http://localhost:8761/eureka/apps/PAYMENT-SERVICE`, FR-030) | có; thiếu điều nào thì thoát 2 |
| K1 | Khách thử mới (`smoke*@example.com`) đặt đơn A COD; chủ quán `mau.quan01` xác nhận, chuẩn bị, giao, hoàn tất | các API trả 2xx |
| K2 | Khách thử đặt đơn B rồi hủy | 2xx |
| K3 | Chờ tối đa 10 giây: mọi dòng outbox của A và B là `SENT` | đạt (SC-001) |
| K4 | Đọc `order-events` từ đầu (`kafka-console-consumer.sh --property print.key=true --timeout-ms 10000` trong container kafka), lọc khóa A, B | A: `OrderCreated`, `OrderConfirmed`, `OrderDelivering`, `OrderCompleted` đúng thứ tự; B: `OrderCreated`, `OrderCancelled` |
| K5 | Chờ tối đa 10 giây, đọc `payment_db` | A: 1 bản ghi `PAID`, `paid_at` có, `amount` = tổng tiền đơn; B: 1 bản ghi `CANCELLED` (SC-004, SC-005) |
| K6 | Phát lại thông điệp `OrderCreated` của A bằng `kafka-console-producer.sh` (`parse.key=true`, cùng khóa và giá trị) rồi chờ 5 giây | vẫn 1 bản ghi `PAID`; `processed_events` có đúng 1 dòng với `eventId` đó (SC-003) |

Cuối script in câu SQL xóa đơn của khách thử (không tự chạy), như smoke-008. Tài khoản thử được `clean-test-data.ps1` dọn; bản ghi `payments` của khách thử cũng được dọn (research D142).

**Kiểm tay Kafka ngừng (SC-002), không nằm trong script vì làm ngừng hạ tầng dùng chung:**

> **Hỏi sinh viên trước khi chạy** `docker compose stop kafka` (làm ngừng hạ tầng dùng chung).

```powershell
docker compose stop kafka
# đặt 5 đơn COD qua giao diện (spec 009) hoặc API: cả 5 đặt thành công
docker compose exec -T postgres psql -U postgres -d order_db -c "SELECT status, retry_count, count(*) FROM outbox_events WHERE status <> 'SENT' GROUP BY 1, 2;"
# kỳ vọng: 5 dòng PENDING, retry_count = 0, không dòng FAILED
docker compose start kafka
# chờ Kafka healthy, tối đa 30 giây sau đó: chạy lại câu SELECT, kỳ vọng 0 dòng
```

**Kiểm tay order-service khởi động khi Kafka đang tắt (FR-008), chạy từ máy host:**

> **Hỏi sinh viên trước khi chạy** `docker compose stop kafka` và trước khi dừng hay khởi động lại order-service.

```powershell
docker compose stop kafka
# Dừng order-service đang chạy (nếu có), rồi khởi động lại từ máy host:
.\mvnw -pl order-service spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
# (hoặc chạy từ IDE với VM option -Duser.timezone=UTC)
```

Kỳ vọng:

1. Service khởi động xong và đăng ký Eureka, nhưng **chậm**: đo ngày 2026-12-09 mất khoảng **85 giây** (bình thường khoảng 19 giây) vì `KafkaAdmin` chờ metadata của Kafka trước khi bỏ cuộc. Log có **một dòng `ERROR`** của `KafkaAdmin` (`Could not configure topics`; ứng dụng không dừng) cùng các cảnh báo `NetworkClient` không nối được Kafka (gửi); không có lỗi nào khác làm dừng ứng dụng. `http://localhost:8087/actuator/health` trả `UP`.
2. Đặt một đơn COD qua Gateway (giao diện 009 hoặc API): thành công như ở 008, thời gian phản hồi không chậm đi rõ rệt.
3. Dòng outbox của đơn đó ở `PENDING`, `retry_count = 0`:
   ```powershell
   docker compose exec -T postgres psql -U postgres -d order_db -c "SELECT event_type, status, retry_count FROM outbox_events ORDER BY created_at DESC LIMIT 3;"
   ```
4. `docker compose start kafka`; khi Kafka healthy, trong vòng 30 giây dòng đó chuyển `SENT`. Kiểm trên Kafka UI rằng `order-events` có **3 partition** (nếu order-service chưa tạo được topic lúc khởi động, payment-service tạo khi nó khởi động; nếu topic do broker tự tạo với 1 partition thì ghi lại là lỗi cần sửa).

**Kafka UI** (`http://localhost:8089`, cụm `local`): topic `order-events` (3 partition) có thông điệp, xem được khóa và JSON; nhóm `payment-service` độ trễ 0; topic `order-events.payment-service.DLT` rỗng trong luồng bình thường (FR-011).

## 6. Sửa tay dòng outbox `FAILED` (C4, FR-004)

> **Hỏi sinh viên trước khi chạy** câu `UPDATE` trên `order_db` dev. Các câu xem trước (`SELECT`) chạy được không cần hỏi.

**Điều kiện an toàn (đọc hết trước khi chạy):**

1. Tìm và khắc phục nguyên nhân trước (đọc `last_error` và log của order-service). Đặt lại khi nguyên nhân còn nguyên thì dòng sẽ hỏng tiếp 10 lần và quay về `FAILED`.
2. Chỉ đặt lại **từng dòng**, theo `id`, và chỉ khi dòng đang `FAILED`. Không bao giờ đụng dòng `SENT` (sẽ phát trùng) và không sửa `payload`, `topic`, `aggregate_id` (hợp đồng 008). Nếu nguyên nhân nằm ở chính `payload`, **dừng và hỏi** trước khi sửa.
3. Chạy trong một giao dịch và chỉ `COMMIT` khi `UPDATE` báo đúng 1 dòng.
4. Không cần dừng order-service: dòng được chọn ở lượt quét kế tiếp; các dòng bị giữ của cùng đơn đi tiếp đúng thứ tự sau đó.

**Xem trước:**

```sql
-- Các dòng FAILED
SELECT id, aggregate_id, event_type, retry_count, last_error, created_at
FROM outbox_events
WHERE status = 'FAILED'
ORDER BY created_at;

-- Các dòng PENDING đang bị giữ sau một dòng FAILED của cùng đơn
SELECT p.aggregate_id, count(*) AS so_dong_bi_giu
FROM outbox_events p
WHERE p.status = 'PENDING'
  AND EXISTS (SELECT 1 FROM outbox_events f
              WHERE f.status = 'FAILED'
                AND f.aggregate_type = p.aggregate_type
                AND f.aggregate_id = p.aggregate_id
                AND f.created_at < p.created_at)
GROUP BY p.aggregate_id;
```

**Sửa (thay `<id>` bằng mã dòng lấy ở trên):**

```sql
BEGIN;
UPDATE outbox_events
SET status = 'PENDING', retry_count = 0
WHERE id = '<id>' AND status = 'FAILED';
-- psql phải in "UPDATE 1". Khác 1 thì chạy ROLLBACK; và dừng.
COMMIT;
```

`last_error` được giữ để tra cứu. Sau vài giây, chạy lại câu xem trước: dòng đã `SENT` (hoặc `FAILED` lại nếu nguyên nhân còn).

Chạy bằng PowerShell: `docker compose exec -T postgres psql -U postgres -d order_db`, rồi dán từng câu.
