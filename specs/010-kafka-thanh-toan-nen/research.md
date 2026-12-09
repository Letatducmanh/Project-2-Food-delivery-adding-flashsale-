# Research: 010-kafka-thanh-toan-nen

Ngày: 2026-12-09. Đánh số tiếp từ 009 (D128). Mỗi mục ghi **Quyết định**, **Lý do**, **Phương án đã loại**. P5, P7, P9 do sinh viên chọn (2026-12-09: P5 = A, P7 = A, P9 = A); các điểm còn lại plan tự chốt.

## D130. Phiên bản Spring Kafka và kafka-clients (điều kiện P1)

**Nguồn đã tra (2026-12-09):**

- start.spring.io `/metadata/client`: dependency `kafka` ("Spring for Apache Kafka") và `testcontainers`. `/pom.xml?bootVersion=4.1.3&dependencies=kafka,testcontainers` sinh ra: `spring-boot-starter-kafka`, `spring-boot-starter-kafka-test` (test), `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-kafka` (test). start.spring.io không còn cho chọn 4.1.2 (chỉ 4.1.3, 4.2.0…), nên POM được đổi parent về **4.1.2** (bản dự án đang dùng) rồi giải thật.
- Cây phụ thuộc Maven thật (`mvnw dependency:tree` trên dự án thử trong thư mục tạm, parent `spring-boot-starter-parent:4.1.2`, kho mã không đổi):
  - `spring-boot-starter-kafka:4.1.2` → `spring-boot-kafka:4.1.2` → `org.springframework.kafka:spring-kafka:4.1.2` → `org.apache.kafka:kafka-clients:4.2.2`.
  - `testcontainers-kafka:2.0.5` (cùng bản Testcontainers 2.0.5 đang dùng), có lớp `org.testcontainers.kafka.KafkaContainer` (image `apache/kafka`).
  - `spring-boot-starter-kafka-test` kéo `spring-kafka-test` và cả broker `kafka-server`, `kafka_2.13` 4.2.2: **không dùng** (D143).
- `spring-configuration-metadata.json` trong `spring-boot-kafka-4.1.2.jar`: có `spring.kafka.bootstrap-servers`, `spring.kafka.admin.auto-create` (mặc định `true`), `spring.kafka.admin.fail-fast` (mặc định `false`), `spring.kafka.producer.acks`, `spring.kafka.producer.properties.*`, `spring.kafka.consumer.group-id`, `spring.kafka.consumer.auto-offset-reset`, `spring.kafka.listener.ack-mode`, `spring.kafka.listener.auto-startup`.
- `javap` trên `kafka-clients-4.2.2.jar`: `TimeoutException extends RetriableException`; `NetworkException extends InvalidMetadataException` (nhánh của `RetriableException`); `RecordTooLargeException extends ApiException` (**không** phải `RetriableException`). `spring-kafka-4.1.2.jar` có `DeadLetterPublishingRecoverer(KafkaOperations, BiFunction<ConsumerRecord, Exception, TopicPartition>)` và `DefaultErrorHandler(ConsumerRecordRecoverer, BackOff)`.
- Tương thích client với broker: trang `https://kafka.apache.org/43/getting-started/compatibility/` chỉ có bảng cho broker 4.0 (client 3.x "Fully Compatible", 2.1–2.8 "Partially Compatible"); KIP-896 nêu Java client 4.x cần broker từ 2.1. **Không có câu nào nói riêng về client 4.2 với broker 4.3**. Cơ chế thương lượng phiên bản giao thức (ApiVersions) cho phép client cũ hơn broker, nhưng plan **không coi đó là bằng chứng**: test tích hợp chạy với broker `apache/kafka:4.3.1` thật (D143), và smoke chạy với Kafka 4.3.1 của Compose.

**Quyết định:**

| Dependency | Phiên bản | Dùng ở |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-kafka` | 4.1.2 (Boot) → `spring-kafka` 4.1.2, `kafka-clients` 4.2.2 | order-service, payment-service; thư viện `event-consumer-common` dùng `spring-kafka` |
| `org.testcontainers:testcontainers-kafka` | 2.0.5 | `test` ở order-service, payment-service, `event-consumer-common` |

Không ghi phiên bản trong `pom.xml` (Boot BOM quản lý). Không thêm thư viện nào khác. Ghi kết quả vào `docs/phien-ban-cong-nghe.md` mục 11 ngay ở bước plan; ở bước implement chạy lại `.\mvnw -pl <module> dependency:tree` trên module thật và cập nhật số dòng.

**Phương án đã loại:** ghim `kafka-clients` 4.3.x cho khớp broker (ra ngoài BOM của Boot, tự đoán tương thích với `spring-kafka` 4.1.2); `spring-boot-starter-kafka-test`/`@EmbeddedKafka` (broker 4.2.2, không phải 4.3.1; xem D143).

## D131. Topic `order-events` và topic thông điệp hỏng (điều kiện P3)

**Quyết định:**

- `order-events`: **3 partition**, hệ số sao chép 1 (một broker dev). Khai báo rõ bằng bean `NewTopic` (KafkaAdmin tạo nếu chưa có, bỏ qua nếu đã có) ở **cả** order-service (bên phát) **và** payment-service (bên nhận), cùng cấu hình.
- Topic thông điệp hỏng của payment-service: `order-events.payment-service.DLT`, 3 partition, hệ số 1, khai báo ở payment-service. Tên theo mẫu `<topic>.<group-id>.DLT` để mỗi nhóm bên nhận có topic riêng (flashsale-service ở 015 cũng đọc `order-events`).
- Docker Compose: order-service và payment-service `depends_on: kafka: condition: service_healthy` (chỉ để thứ tự khởi động; khi chạy, Kafka ngừng không làm order-service lỗi, FR-008).

**Lý do:** broker `apache/kafka` mặc định bật tự tạo topic với **1 partition**; nếu bên nhận hoặc producer chạm topic trước khi KafkaAdmin kịp tạo, topic sẽ có 1 partition. Hai bên cùng khai báo và chờ Kafka sẵn sàng thì cách tạo không phụ thuộc thứ tự khởi động. 3 partition giữ thứ tự theo khóa (mã đơn) và đủ cho tối đa 3 bản bên nhận song song; số nhỏ để dễ quan sát trên Kafka UI.

**Phương án đã loại:** để Kafka tự tạo (1 partition, phụ thuộc thứ tự khởi động); script tạo topic riêng (thêm bước tay); tắt `auto.create.topics.enable` ở Compose (đổi hạ tầng chung, và nếu KafkaAdmin lỗi lúc khởi động thì producer kẹt mãi); số partition lớn (không cần ở quy mô đồ án).

## D132. Job phát: chọn dòng, giữ thứ tự, nhiều bản, nhịp quét (điều kiện P2, FR-001, FR-006, FR-007)

**Quyết định:** mỗi lượt quét là **một giao dịch database** gồm: chọn lô, gửi, chờ xác nhận, cập nhật trạng thái, commit.

```sql
SELECT o.id, o.aggregate_id, o.event_type, o.topic, o.payload::text, o.retry_count
FROM outbox_events o
WHERE o.status = 'PENDING'
  AND NOT EXISTS (
      SELECT 1 FROM outbox_events p
      WHERE p.aggregate_type = o.aggregate_type
        AND p.aggregate_id   = o.aggregate_id
        AND p.status <> 'SENT'
        AND (p.created_at, p.id) < (o.created_at, o.id))
ORDER BY o.created_at, o.id
LIMIT :batchSize
FOR UPDATE OF o SKIP LOCKED
```

- **Thứ tự trong đơn (FR-006):** điều kiện `NOT EXISTS` chỉ cho chọn dòng **sớm nhất chưa `SENT`** của mỗi đơn. Vì vậy mỗi lượt phát tối đa **một** sự kiện của một đơn; dòng sau của đơn chỉ được chọn khi dòng trước đã `SENT`. Dòng trước `FAILED` thì dòng sau bị giữ (C4). Đơn có 5 sự kiện tồn đọng cần 5 lượt; với nhịp 1 giây là khoảng 5 giây, trong ngưỡng 10 giây của SC-001.
- **Nhiều bản (FR-007):** `FOR UPDATE ... SKIP LOCKED` cho một dòng chỉ một bản khóa được; bản khác bỏ qua dòng đang khóa, không chờ. Ở mức `READ COMMITTED`, nếu dòng vừa được bản khác chuyển `SENT` và commit, PostgreSQL kiểm lại điều kiện trên phiên bản mới nên dòng không bị chọn lại. Dòng sau của cùng đơn không bị bản khác chọn vì `NOT EXISTS` thấy dòng trước còn `PENDING`.
- **Nhịp và lô:** `fixedDelay` **1 giây** (lượt sau bắt đầu 1 giây sau khi lượt trước xong, không chồng lượt trong cùng bản), lô **50** dòng. Cấu hình `app.outbox.publisher.*` (D141).
- **Giao dịch dài:** khóa dòng được giữ trong lúc chờ Kafka xác nhận; thời gian này bị chặn trên bởi thời gian chờ của producer (D133, tối đa khoảng 10 giây). Chấp nhận vì không đổi được cấu trúc bảng (không có cột "đang giữ bởi") và job chạy luồng riêng, không chặn yêu cầu người dùng (FR-008).
- **Chuyển trạng thái:** gửi thành công → `UPDATE ... SET status='SENT', sent_at=now()`; lỗi theo D133. Cập nhật theo `id` trong cùng giao dịch đã khóa dòng.
- **Bộ lập lịch:** `@Scheduled` của Spring (có sẵn, không thêm thư viện), bật bằng `@EnableScheduling`; bean phát chỉ được tạo khi `app.outbox.publisher.enabled=true` (mặc định `true`, profile test đặt `false`).

**Rủi ro ghi lại:** hai dòng của cùng đơn có `created_at` trùng nhau tuyệt đối sẽ được xếp theo `id` (UUID ngẫu nhiên). Thực tế không xảy ra vì mỗi bước đổi trạng thái là một giao dịch riêng, cách nhau ít nhất vài mili giây, và `TIMESTAMPTZ` lưu tới micro giây; test dùng đồng hồ tiến dần cho các sự kiện của cùng đơn.

**Phương án đã loại:** gửi nhiều sự kiện của cùng đơn trong một lượt và dừng ở dòng lỗi đầu tiên (nhanh hơn nhưng phức tạp hơn khi gửi bất đồng bộ); khóa ứng dụng hay ShedLock (thêm thư viện, chỉ một bản chạy được); cột "lease" (đổi cấu trúc `outbox_events`, bị cấm).

## D133. Phân loại lỗi gửi và thời gian chờ (FR-003, FR-004, FR-005)

**Quyết định:**

- Gửi cả lô bất đồng bộ bằng `KafkaTemplate.send(topic, aggregate_id, payload)`, rồi chờ từng kết quả. Chỉ kết quả thành công (đã có `RecordMetadata`) mới được đánh `SENT` (FR-003).
- Lỗi được phân loại theo **lớp ngoại lệ gốc** (tháo các lớp bọc `ExecutionException`, `KafkaException` của Spring):
  - Là `org.apache.kafka.common.errors.RetriableException` (gồm `TimeoutException`, `NetworkException`, `NotLeaderOrFollowerException`…) → **lỗi kết nối/tạm thời**: dòng giữ nguyên `PENDING`, **không** tăng `retry_count`, không ghi `last_error` (FR-005).
  - Mọi lỗi khác (ví dụ `RecordTooLargeException`, `SerializationException`, `InvalidTopicException`) → **lỗi của thông điệp**: `retry_count = retry_count + 1`, `last_error` = tên lớp + thông điệp, cắt còn 500 ký tự; nếu `retry_count` mới ≥ `max-retries` (mặc định **10**) thì `status = 'FAILED'` (FR-004).
- Gặp lỗi tạm thời ngay lúc gọi `send` (khi chưa có metadata, `send` chặn tới `max.block.ms` rồi ném `TimeoutException`) thì **dừng gửi phần còn lại của lô** để một lượt không bị chặn 50 × 5 giây khi Kafka ngừng.
- Producer: `acks=all`, `enable.idempotence=true` (mặc định của client 4.x), `max.block.ms=5000`, `request.timeout.ms=5000`, `delivery.timeout.ms=10000`. Khóa và giá trị dùng `StringSerializer` (mặc định của Boot).

**Lý do:** Kafka tự phân loại lỗi nào nên thử lại bằng cây lớp `RetriableException`; dùng chính phân loại đó thay vì tự liệt kê. Thời gian chờ ngắn giữ giao dịch của D132 ngắn và giúp phát hiện Kafka ngừng trong vài giây.

**Phương án đã loại:** đếm mọi lỗi vào `retry_count` (Kafka ngừng lâu sẽ đẩy dòng tới `FAILED`, trái FR-005); kiểm sức khỏe broker trước mỗi lượt bằng AdminClient (thêm lời gọi, vẫn phải phân loại lỗi khi gửi).

## D134. Dòng `FAILED`, đơn bị giữ, nhật ký, sửa tay (C4, FR-004, FR-006, FR-009)

**Quyết định:**

- `max-retries` = 10 (`app.outbox.publisher.max-retries`).
- Khi một dòng chuyển `FAILED`: log `WARN` gồm mã dòng, loại sự kiện, mã đơn, `last_error`, kèm câu "các sự kiện sau của đơn này bị giữ tới khi sửa tay".
- Mỗi **60 giây** (`held-log-interval`), job đếm số đơn có dòng `FAILED` và số dòng `PENDING` bị giữ sau chúng; nếu > 0 thì log `WARN` một dòng tóm tắt kèm tối đa 10 mã đơn.
- Mỗi lượt có việc: log `INFO` số dòng đã phát, số lỗi tạm thời, số lỗi thông điệp. Lượt rỗng không log.
- Không có script hay đường phát lại (C4). Câu SQL sửa tay nằm ở `quickstart.md` mục 6.

## D135. Nội dung thông điệp (FR-002, A7)

**Quyết định:** khóa = `aggregate_id`; giá trị = `payload` đọc dạng văn bản (`payload::text`); **không thêm header**. Hợp đồng 008 giữ nguyên (`contracts/order-events.md`).

**Lưu ý:** cột `payload` là `JSONB`; PostgreSQL lưu JSONB đã chuẩn hóa (thứ tự khóa và khoảng trắng có thể khác chuỗi order-service đã ghi). Giá trị thông điệp vì vậy là nội dung JSON tương đương `payload` (thứ tự khóa và khoảng trắng có thể khác vì JSONB chuẩn hóa), đúng như FR-002 đã sửa. Bên nhận đọc theo tên trường nên không ảnh hưởng. Test so sánh bằng cây JSON, không so chuỗi.

## D136. Khung consumer dùng chung: module thư viện `event-consumer-common` (điều kiện P9, sinh viên chọn A)

**Quyết định:** module Maven mới `event-consumer-common` (đóng gói `jar`, **không phải service**: không có `main`, không Dockerfile, không đăng ký Eureka, không database riêng) trong `pom.xml` gốc. Gói `vn.giaodoan.event.consumer`. Nội dung:

| Thành phần | Vai trò |
|---|---|
| `EventEnvelope` | Đọc `eventId` (UUID), `eventType`, nội dung JSON từ giá trị thông điệp; thiếu hoặc sai thì ném `InvalidEventException` |
| `InvalidEventException` | Lỗi không thử lại (đi thẳng vào topic thông điệp hỏng) |
| `ProcessedEventStore` | `boolean tryMarkProcessed(eventId, topic, eventType)`: `INSERT INTO processed_events ... ON CONFLICT (event_id) DO NOTHING`, trả `true` nếu chèn được; bắt buộc chạy trong giao dịch đang có (`Propagation.MANDATORY`) |
| `IdempotentEventProcessor` | Một giao dịch (`@Transactional`): đọc phong bì → `tryMarkProcessed` → trùng thì log `DEBUG` và trả về; không trùng thì gọi `EventHandler` của service |
| `EventHandler` | Giao diện hàm do service cài (`void handle(EventEnvelope)`) |
| `ConsumerErrorHandlers` | Dựng `DefaultErrorHandler` với `DeadLetterPublishingRecoverer` tới `<topic>.<group-id>.DLT` (cùng partition), `FixedBackOff`, và đánh dấu `InvalidEventException` là không thử lại (D138) |
| `EventConsumerConfiguration` | `@Configuration` để service `@Import`; không dùng tự cấu hình ẩn |

Dùng `JdbcTemplate` (không entity JPA) để thư viện không phụ thuộc cách quét entity của từng service. Phụ thuộc: `spring-kafka`, `spring-jdbc`, `spring-tx`, Jackson 3 (`tools.jackson.core:jackson-databind`), đều qua BOM của Boot. Bảng `processed_events` giống hệt nhau ở mọi database (V1 của từng service).

Dockerfile: mọi Dockerfile thêm `COPY event-consumer-common/pom.xml` (POM cha khai báo module mới); Dockerfile của payment-service chép thêm `event-consumer-common/src` và build `-pl payment-service -am`. Ở 010 order-service **chưa** dùng thư viện (order-service chỉ phát; nhận `payment-events` ở 011).

**Hệ quả cho báo cáo:** hệ thống vẫn đúng 9 service (Nguyên tắc I); `event-consumer-common` là thư viện dùng chung, ghi rõ trong Chương 3.

## D137. Idempotent Consumer: chống trùng bằng `processed_events` (FR-020, FR-021, FR-023)

**Quyết định:** `tryMarkProcessed` chạy **trước** nghiệp vụ trong cùng giao dịch.

- Chèn được → xử lý nghiệp vụ → commit cả hai. Nghiệp vụ lỗi → rollback cả hai (dòng `processed_events` biến mất) → thông điệp được giao lại (FR-022).
- Hai lần giao cùng `eventId` đồng thời: câu `INSERT` thứ hai chờ khóa của chỉ mục khóa chính tới khi giao dịch thứ nhất kết thúc; thứ nhất commit thì thứ hai `DO NOTHING` (0 dòng) → bỏ qua; thứ nhất rollback thì thứ hai chèn được và xử lý. Không có lỗi trùng khóa nào làm hỏng giao dịch (FR-021).
- Mọi sự kiện có phong bì hợp lệ đều được ghi `processed_events`, kể cả `OrderConfirmed`, `OrderDelivering`, loại lạ và đơn VNPay (chốt A2: một quy tắc cho mọi loại, đơn giản hơn phân nhánh).
- Bên nhận xác nhận đã đọc theo từng thông điệp (`ack-mode: record`) sau khi phương thức nhận trả về, tức sau khi giao dịch đã commit (FR-023). Không dùng giao dịch Kafka.

**Phương án đã loại:** kiểm bằng `SELECT` rồi mới `INSERT` (hai luồng cùng thấy "chưa có", phải bắt lỗi trùng khóa làm hỏng giao dịch); ghi `processed_events` sau nghiệp vụ (đúng về kết quả nhưng nghiệp vụ trùng chạy dở rồi mới rollback).

## D138. Thông điệp lỗi ở bên nhận (điều kiện P4, FR-022, SC-007)

**Quyết định:**

- Bên nhận đọc giá trị dạng **chuỗi** (`StringDeserializer`) rồi tự phân tích JSON trong `EventEnvelope`; không dùng bộ giải mã JSON của Kafka. Vì vậy JSON hỏng là lỗi trong phương thức nhận, đi qua cùng một bộ xử lý lỗi, không cần `ErrorHandlingDeserializer`.
- `DefaultErrorHandler`: `FixedBackOff(1000 ms, 2)` = tối đa **3 lần thử** cho lỗi tạm thời (database lỗi, xung đột `version` lặp lại); hết lượt → `DeadLetterPublishingRecoverer` đẩy thông điệp (giữ nguyên khóa và giá trị đã nhận) sang `order-events.payment-service.DLT` (kèm header lỗi mà Spring Kafka tự thêm), rồi đi tiếp.
- `InvalidEventException` (JSON hỏng, thiếu `eventId`/`eventType`/`orderId`/`paymentMethod`, `totalAmount` không dương khi cần tạo bản ghi, `paymentMethod` lạ) là **không thử lại**: vào topic thông điệp hỏng ngay.
- Người vận hành xem thông điệp hỏng trên Kafka UI (topic `order-events.payment-service.DLT`, header `kafka_dlt-exception-message`). Không có công cụ phát lại tự động ở 010.
- Thời gian một thông điệp hỏng giữ partition tối đa khoảng 2 giây (SC-007).

**Phương án đã loại:** thử lại vô hạn (thông điệp độc chặn partition mãi); bỏ qua thông điệp lỗi không lưu (mất dấu vết); topic thử lại nhiều tầng (`@RetryableTopic`, phức tạp hơn nhu cầu).

## D139. payment-service: quy tắc xử lý và ghi `payments` an toàn (FR-033 đến FR-039, C1–C3)

**Quyết định:**

- **Tạo bản ghi** (`OrderCreated`, hoặc `OrderCompleted`/`OrderCancelled` khi chưa có bản ghi theo C2):
  `INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at) VALUES (...) ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING`.
  Chèn được 0 dòng nghĩa là bản ghi đã có (do sự kiện khác của cùng đơn, kể cả đang đồng thời): đọc lại bản ghi và áp quy tắc chuyển trạng thái bên dưới. `ON CONFLICT DO NOTHING` không làm hỏng giao dịch (yêu cầu bắt buộc 4). Với giao dịch đồng thời, câu `INSERT` thứ hai chờ giao dịch thứ nhất commit rồi mới trả 0 dòng; câu `SELECT` tiếp theo ở `READ COMMITTED` thấy bản ghi đã commit.
- **Đổi trạng thái:** `UPDATE payments SET status = :new, paid_at = :paidAt, version = version + 1, updated_at = now() WHERE id = :id AND status = :expected AND version = :version`. 0 dòng → đọc lại và áp lại quy tắc, tối đa 3 vòng; quá 3 vòng ném lỗi tạm thời (D138 thử lại).
- **Bảng quy tắc** (chỉ đơn `paymentMethod = COD`):

| Sự kiện | Chưa có bản ghi | `PENDING` | `PAID` | `CANCELLED` |
|---|---|---|---|---|
| `OrderCreated` | tạo `PENDING` | giữ | giữ | giữ |
| `OrderCompleted` | tạo `PAID`, `paid_at = occurredAt` | → `PAID`, `paid_at = occurredAt` | giữ (`paid_at` cũ) | giữ, log `WARN` |
| `OrderCancelled` | tạo `CANCELLED` | → `CANCELLED` | giữ, log `WARN` | giữ |
| `OrderConfirmed`, `OrderDelivering`, loại lạ | không làm gì | không làm gì | không làm gì | không làm gì |

- `paymentMethod = VNPAY` (mọi loại): không tạo, không đổi, log `WARN` (mã đơn, loại, `eventId`) (C1).
- `amount = totalAmount` khi tạo. `paid_at` lấy `occurredAt` (A3). `order_code`, `customer_id` lấy từ sự kiện (A4).
- Entity JPA `Payment` ánh xạ đủ cột của `payments` (để `ddl-auto=validate` kiểm), `@Version` trên `version`; mọi ghi đi qua hai câu SQL trên (`@Modifying` native query), không ghi qua `save()` của entity, để không lẫn hai cơ chế khóa lạc quan.

## D140. Cổng của payment-service (điều kiện P6)

**Quyết định:** cổng ứng dụng **8090**, cổng quản trị (actuator) **8091**. Đã kiểm (2026-12-09): 8080–8087, 8089 (Kafka UI), 8761 đang dùng; 8088 bị tránh theo `docs/tien-do-thiet-ke-csdl.md` (bảng quyết định hạ tầng, cột "Cổng ngoài": "Tránh … 8088 (bộ `exp-*`)"). Tìm `8090`, `8091` trong `docker-compose.yml`, `docs/`, mọi `application*.yml`, Dockerfile và script: không có kết quả nào (không dùng, không bị ghi chú tránh); máy host không có tiến trình nào đang nghe 8088, 8090, 8091. Không publish cổng nào ra máy host (Nguyên tắc III); healthcheck của Compose gọi `http://localhost:8091/actuator/health` trong container. payment-service không có đường HTTP nghiệp vụ (C5), cổng 8090 chỉ có vì máy chủ web nhúng chạy actuator.

**Phương án đã loại:** 8088 (bị tránh, bộ `exp-*`); 8088/8089 theo mẫu "cổng + 1" (8089 trùng Kafka UI).

## D141. Tích hợp dự án (điều kiện P8)

**Quyết định:**

- `pom.xml` gốc: thêm `<module>event-consumer-common</module>` và `<module>payment-service</module>`.
- Mọi Dockerfile (discovery-server, api-gateway, identity-service, restaurant-service, order-service, payment-service mới) thêm `COPY payment-service/pom.xml` và `COPY event-consumer-common/pom.xml`.
- `payment-service/Dockerfile` theo mẫu order-service: chép `database/payment-service` (Flyway lấy `V1__init_schema.sql` nguyên văn qua khối `resources`), `event-consumer-common/src`, `payment-service/src`; `mvn -pl payment-service -am package`.
- `docker-compose.yml`: dịch vụ `payment-service` ở profile `gateway`, `depends_on` postgres, kafka, discovery-server (healthy), biến `PAYMENT_DB_URL`, `PAYMENT_DB_PASSWORD` (mặc định `payment_dev_pwd`, khớp `database/postgres-init`), `KAFKA_BOOTSTRAP_SERVERS=kafka:19092`, `EUREKA_URL`; healthcheck cổng 8091. `server.port: 8090`, `management.server.port: 8091`. order-service thêm `KAFKA_BOOTSTRAP_SERVERS=kafka:19092` và `depends_on: kafka`. Cập nhật chú thích đầu tệp.
- Cấu hình Kafka mặc định cho chạy từ máy host: `spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}`.
- order-service: `app.outbox.publisher.enabled` (mặc định `true`), `interval` 1s, `batch-size` 50, `max-retries` 10, `held-log-interval` 60s; producer như D133. Profile test: `app.outbox.publisher.enabled: false`, `spring.kafka.admin.auto-create: false` (test cũ của 008 không cần Kafka và vẫn thấy outbox `PENDING`, SC-009).
- payment-service: `spring.kafka.consumer.group-id: payment-service`, `auto-offset-reset: earliest`, `spring.kafka.listener.ack-mode: record`, `app.consumer.retry.interval` 1s, `app.consumer.retry.max-attempts` 3; datasource `payment_db` (`localhost:5434`, user `payment_svc`); `ddl-auto: validate`; Flyway; Eureka như order-service; surefire `-Duser.timezone=UTC`.
- Gateway **không đổi** (không có đường công khai mới).
- Script: `scripts/smoke-010.ps1` (quickstart mục 5); `scripts/clean-test-data.ps1` thêm `payment_db` (D142).

## D142. Dữ liệu outbox cũ và dọn dữ liệu thử (điều kiện P7, sinh viên chọn A)

**Số liệu thật (2026-12-09, `order_db`):** 110 dòng `outbox_events`, tất cả `PENDING` (0 `SENT`, 0 `FAILED`), thuộc 46 đơn COD; theo loại: `OrderCreated` 46, `OrderConfirmed` 23, `OrderDelivering` 16, `OrderCompleted` 10, `OrderCancelled` 15; tạo từ 2026-12-07 19:03 đến 2026-12-08 14:58 UTC. 43 đơn của khách mẫu `mau.khach01@example.com` (id 324), 3 đơn của khách id 321 (tài khoản thử đã bị `clean-test-data.ps1` xóa, đơn còn lại vì script chưa dọn `order_db`). Trạng thái đơn: 8 `PENDING_CONFIRMATION`, 4 `CONFIRMED`, 3 `PREPARING`, 6 `DELIVERING`, 10 `COMPLETED`, 15 `CANCELLED`. Kafka chưa có topic; `payment_db` chưa có bảng.

**Quyết định (A, chấp nhận):** không dọn trước. Lần chạy đầu job phát cả 110 dòng (4 lượt trong thực tế (đơn dài nhất có 4 sự kiện, không có sự kiện OrderPreparing), vì mỗi lượt một sự kiện mỗi đơn); payment-service (nhóm mới, `auto-offset-reset: earliest`) tạo **46** bản ghi: **10 `PAID`, 15 `CANCELLED`, 21 `PENDING`** (khớp trạng thái đơn). Quickstart mục 3 có câu SQL đếm trước và sau để đối chiếu đúng các con số này.

**`clean-test-data.ps1` (plan tự chốt):** thêm `payment_db` vào script, giữ nguyên các nguyên tắc an toàn (mặc định xem thử; `-Apply` thì sao lưu `pg_dump -Fc` và kiểm bản sao lưu trước; xóa trong một giao dịch; `DELETE` có điều kiện theo danh sách mã cụ thể):
- Xóa `payments` có `customer_id` thuộc danh sách tài khoản thử mà script đã tìm theo email (danh sách lấy **trước** khi xóa tài khoản ở `identity_db`).
- Bản ghi `payments` có `customer_id` không còn trong `identity_db.users` (ví dụ khách 321) chỉ được **liệt kê là nghi vấn**, không xóa (như cách script xử lý tệp mồ côi).
- `processed_events` giữ nguyên (không gắn được với khách; giữ lại cũng ngăn xử lý lại thông điệp cũ).
- Không mở rộng sang `order_db` (ngoài phạm vi 010).

## D143. Kiểm thử có Kafka thật (điều kiện P5, sinh viên chọn A)

**Quyết định:**

- Testcontainers `org.testcontainers.kafka.KafkaContainer` với image **`apache/kafka:4.3.1`** (cùng Compose), khởi động một lần cho cả JVM test như PostgreSQL và Redis ở 008. PostgreSQL `postgres:16` qua Testcontainers như cũ.
- **Giả lập Kafka ngừng:** tạm dừng container bằng lệnh Docker `pause`/`unpause` qua `DockerClient` có sẵn trong Testcontainers (`getDockerClient().pauseContainerCmd(id)`). Không dừng rồi chạy lại container vì cổng ánh xạ đổi, client không nối lại được. Lớp test dùng `pause` phải có container Kafka **riêng** của lớp đó để không ảnh hưởng lớp khác (bài học từ `CartStoreRedisDownTest` của 008).
- **Gọi job trực tiếp:** test của order-service tắt bộ lập lịch (`app.outbox.publisher.enabled=false`) và gọi phương thức "chạy một lượt" của bộ phát để có kết quả xác định; một test riêng bật bộ lập lịch thật để kiểm nhịp quét.
- **Ép lỗi do chính thông điệp (FR-004, US1 kịch bản 6):** lớp test đặt `spring.kafka.producer.properties.max.request.size=1024`; nội dung sự kiện bình thường khoảng 450 byte nên vẫn đi qua. Test chèn thẳng (JDBC) một dòng outbox `PENDING` có `payload` lớn hơn 1024 byte (thêm một trường đệm) → client ném `RecordTooLargeException` (không phải `RetriableException`) ngay khi gửi, không cần broker từ chối → mỗi lượt tăng `retry_count`; lượt thứ 10 → `FAILED`. Cùng lớp test kiểm dòng sau của cùng đơn bị giữ, dòng của đơn khác vẫn đi, và sửa tay bằng câu SQL của quickstart thì cả đơn đi tiếp đúng thứ tự.
- **Nhiều bản (SC-006):** hai luồng cùng gọi "chạy một lượt" lặp lại trên cùng database tới khi hết dòng `PENDING`; đọc lại topic từ đầu, mỗi `eventId` xuất hiện đúng một lần.
- **Đột biến thủ công SC-008** (quickstart mục 4): M1, M2 ở thư viện; M3, M4 ở order-service; mỗi đột biến phải làm đỏ ít nhất một test có tên ghi sẵn.
- `giai-thich-kiem-thu.md` một trang cho 010 (quy trình gọn mục 6 điều 5), làm ở bước implement.

**Phương án đã loại:** Kafka của Docker Compose (B: phụ thuộc stack dev, ghi rác vào topic dev, `pause` ảnh hưởng mọi thứ đang chạy); `@EmbeddedKafka` (C: broker 4.2.2, không giả lập ngừng được, kéo nhiều jar broker); Toxiproxy (thêm thư viện).

## D144. Chỉ mục cho truy vấn chọn dòng (yêu cầu bắt buộc 3)

**Quyết định:** **không** thêm chỉ mục, **không** tạo `V3` cho order-service. Truy vấn D132 dùng chỉ mục một phần đã có `idx_outbox_events_pending (created_at) WHERE status = 'PENDING'` cho phần chọn và sắp xếp. Điều kiện `NOT EXISTS` (lọc `aggregate_id`, `status <> 'SENT'`) không có chỉ mục phù hợp nên PostgreSQL quét bảng `outbox_events` (thường bằng một phép anti-join băm, mỗi lượt quét một lần). Bảng hiện có 110 dòng; dòng `SENT` không bị xóa nên bảng lớn dần theo số đơn, nhưng ở quy mô đồ án (vài nghìn tới vài chục nghìn dòng) một lần quét mỗi giây vẫn ở mức mili giây. Test và smoke ghi lại thời gian một lượt. Số đo T061 (2026-12-09, câu thật của `OutboxRelayRepository`, `LIMIT 50`, container `postgres:16` tạm, 2.500 dòng `PENDING`): 50.000 dòng 31 ms, 200.000 dòng 45 đến 55 ms, kế hoạch là Nested Loop Anti Join chứ không phải anti-join băm, chi tiết ở `ket-qua.md` mục 8 điểm 4; quyết định không đổi, không tạo `V3`. Nếu load test cuối dự án cho thấy lượt quét chậm đáng kể, lúc đó dừng và hỏi sinh viên trước khi thêm chỉ mục bằng migration mới (ví dụ chỉ mục một phần theo `(aggregate_type, aggregate_id, created_at) WHERE status <> 'SENT'`).
