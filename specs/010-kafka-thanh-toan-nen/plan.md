# Implementation Plan: phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

**Branch**: `010-kafka-thanh-toan-nen` | **Date**: 2026-12-09 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/010-kafka-thanh-toan-nen/spec.md` (đã clarify C1–C5 ngày 2026-12-08)

Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6. Quyết định chi tiết và lý do ở [research.md](research.md) (D130–D144). P5, P7, P9 do sinh viên chọn ngày 2026-12-09 (đều phương án A).

## Summary

**P1 (order-service + thư viện):** một job định kỳ trong order-service khóa các dòng `outbox_events` `PENDING` bằng `FOR UPDATE SKIP LOCKED`, mỗi lượt chỉ lấy dòng sớm nhất chưa `SENT` của mỗi đơn (giữ thứ tự), gửi lên `order-events` với khóa = mã đơn, chờ Kafka xác nhận rồi mới đánh `SENT`. Lỗi được phân loại theo cây `RetriableException` của Kafka: lỗi kết nối không đếm, lỗi của thông điệp tăng `retry_count`, tới 10 lần thì `FAILED` và giữ các dòng sau của cùng đơn. Module thư viện mới `event-consumer-common` (không phải service) chứa khung Idempotent Consumer: chèn `processed_events` có xử lý xung đột trong cùng giao dịch với nghiệp vụ, và bộ xử lý lỗi có topic thông điệp hỏng.

**P2 (payment-service):** service mới, `payment_db` bằng `V1` nguyên văn, nhận `order-events` qua thư viện trên, áp bảng quy tắc COD (tạo bằng `INSERT ... ON CONFLICT DO NOTHING`, đổi trạng thái bằng `UPDATE` có điều kiện theo `version`), bỏ qua đơn VNPay. Không có đường HTTP nghiệp vụ, Gateway không đổi.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4 (không đổi)

**Primary Dependencies**: thêm `spring-boot-starter-kafka` 4.1.2 → `spring-kafka` 4.1.2, `kafka-clients` 4.2.2 (research D130). Còn lại như order-service: Spring Data JPA, Flyway, actuator, Eureka client. Không thêm thư viện nào khác.

**Storage**: PostgreSQL 16: `order_db.outbox_events` (đã có), `payment_db` (mới tạo bảng bằng V1, database và role đã có). Kafka 4.3.1 (KRaft) của Compose: topic `order-events`, `order-events.payment-service.DLT`.

**Testing**: JUnit 6, Testcontainers 2.0.5: `postgres:16`, `redis:8` (order-service như cũ), thêm `testcontainers-kafka` 2.0.5 với `apache/kafka:4.3.1` (research D143). Kafka ngừng giả lập bằng `pause`/`unpause`.

**Target Platform**: container Linux (profile `gateway` của Compose) và chạy từ máy host Windows (`-Duser.timezone=UTC`).

**Project Type**: microservices backend (Maven đa module).

**Performance Goals**: sự kiện lên Kafka trong vòng 10 giây sau thao tác (SC-001), bản ghi thanh toán trong vòng 10 giây (SC-005); tồn đọng sau khi Kafka trở lại hết trong 30 giây (SC-002). Nhịp quét 1 giây, lô 50.

**Constraints**: không đổi cấu trúc bảng và không tạo migration mới (D144); không đổi hợp đồng sự kiện 008; không đường HTTP mới; Gateway và frontend không đổi; không phát `payment-events`.

**Scale/Scope**: tồn đọng ban đầu 110 dòng của 46 đơn (D142); quy mô đồ án vài nghìn đơn. 59 task (dưới ngưỡng tách 80 của mục 6A).

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Nguyên tắc | Đối chiếu | Kết quả |
|---|---|---|
| **I. Ranh giới service và dữ liệu riêng** | Vẫn đúng 9 service: thêm `payment-service` (có trong danh sách 9). `event-consumer-common` là **thư viện jar**, không có `main`, Dockerfile, Eureka hay database (D136). payment-service chỉ dùng `payment_db`; order-service chỉ dùng `order_db`. Không khóa ngoại liên database; `payments.order_id`, `customer_id` là tham chiếu logic như V1. | Đạt |
| **II. Sự kiện cho ghi, REST cho đọc** | Ghi liên service duy nhất của 010 là sự kiện: Transactional Outbox ở bên gửi (`outbox_events` đã ghi cùng giao dịch từ 008, nay được phát), Idempotent Consumer ở bên nhận (`processed_events`, D137). Không có lời gọi HTTP liên service mới; không RestTemplate/WebClient. | Đạt |
| **III. Xác thực tập trung tại Gateway** | payment-service không có đường HTTP nghiệp vụ, không đọc JWT; không publish cổng 8090, 8091 ra máy host. Mật khẩu `payment_db` qua biến môi trường `PAYMENT_DB_PASSWORD` (mặc định dev như các service khác). Gateway không đổi. | Đạt |
| **IV. Schema do Flyway quản lý** | `payment_db` tạo bằng Flyway từ `database/payment-service/V1__init_schema.sql` nguyên văn; `ddl-auto=validate`. Không sửa V1, V2 của order-service, không tạo V3. Tiền `BIGINT`/`long`, thời gian `TIMESTAMPTZ`/`Instant`, trạng thái `VARCHAR + CHECK` ↔ `@Enumerated(STRING)`. | Đạt |
| **V. Spec-Driven, từng bước có duyệt** | Plan dừng chờ duyệt; không viết code. Tasks chia P1 (nền Kafka + thư viện) và P2 (payment-service); không làm VNPay, hoàn tiền, API trạng thái thanh toán. | Đạt |
| **VI. Hỏi, không đoán** | Phiên bản lấy từ start.spring.io và cây phụ thuộc Maven thật (D130); tương thích client 4.2.2 với broker 4.3.1 không có tài liệu nói thẳng, nên được **kiểm bằng test với broker 4.3.1 thật** thay vì đoán. P5, P7, P9 đã hỏi sinh viên. Không động tới điểm treo nào (QĐ9 giờ mở cửa không liên quan). | Đạt |

**Kiểm lại sau Phase 1:** data-model không thêm bảng, cột hay chỉ mục; contracts chỉ là topic Kafka, không có đường HTTP; thư viện dùng chung không phải service. **Đạt**, không có vi phạm cần biện minh.

## Quyết định cho các điều kiện P1–P9 của spec

| Điều kiện | Quyết định | Chi tiết |
|---|---|---|
| P1. Phiên bản | `spring-boot-starter-kafka` (Boot 4.1.2) → `spring-kafka` 4.1.2, `kafka-clients` 4.2.2; `testcontainers-kafka` 2.0.5. Đã ghi `docs/phien-ban-cong-nghe.md` mục 11 | D130 |
| P2. Chọn dòng, nhiều bản, nhịp | Một giao dịch mỗi lượt; `NOT EXISTS` giữ thứ tự (mỗi lượt một sự kiện mỗi đơn); `FOR UPDATE OF o SKIP LOCKED`; `fixedDelay` 1 giây, lô 50; phân loại lỗi theo `RetriableException`; producer `max.block.ms` 5s, `request.timeout.ms` 5s, `delivery.timeout.ms` 10s | D132, D133, D134 |
| P3. Topic | `order-events` 3 partition, hệ số 1, khai báo `NewTopic` ở cả order-service và payment-service; Compose cho hai service chờ Kafka healthy | D131 |
| P4. Lỗi ở bên nhận | Đọc chuỗi, tự phân tích JSON; `DefaultErrorHandler` 3 lần thử cách 1 giây; `InvalidEventException` không thử lại; `order-events.payment-service.DLT` | D138 |
| P5. Kiểm thử Kafka thật (**sinh viên: A**) | Testcontainers `apache/kafka:4.3.1`; `pause`/`unpause`; ép lỗi thông điệp bằng `max.request.size=1024` + `payload` lớn; đột biến M1–M5 | D143, quickstart mục 4 |
| P6. Cổng | payment-service 8090 (ứng dụng), 8091 (quản trị/actuator); không publish; 8088 bị tránh (bộ `exp-*`) | D140 |
| P7. Dữ liệu cũ (**sinh viên: A**) | Chấp nhận phát 110 dòng cũ; payment-service tạo 46 bản ghi (10 `PAID`, 15 `CANCELLED`, 21 `PENDING`); `clean-test-data.ps1` thêm `payment_db` | D142, quickstart mục 3 |
| P8. Tích hợp | `pom.xml` gốc thêm 2 module; mọi Dockerfile thêm 2 dòng `COPY pom`; Compose thêm `payment-service`, order-service thêm Kafka; Gateway không đổi; `smoke-010.ps1` | D141, quickstart mục 5 |
| P9. Khung consumer (**sinh viên: A**) | Module thư viện `event-consumer-common` | D136, D137 |

## Lệch so với spec.md (cần sinh viên duyệt)

1. **FR-002 (đã sửa spec 2026-12-09):** giá trị thông điệp là nội dung JSON tương đương `payload`; thứ tự khóa và khoảng trắng có thể khác vì `JSONB` chuẩn hóa (D135). Bên nhận đọc theo tên trường nên không ảnh hưởng; hợp đồng 008 không đổi.
2. **A2 đã chốt:** mọi sự kiện có phong bì hợp lệ đều ghi `processed_events`, kể cả `OrderConfirmed`, `OrderDelivering` và loại lạ (D137).
3. **Mỗi lượt tối đa một sự kiện của một đơn** (hệ quả của cách giữ thứ tự, D132): đơn có nhiều sự kiện tồn đọng cần nhiều lượt (mỗi lượt 1 giây); vẫn trong ngưỡng 10 giây của SC-001. Vì vậy US1 kịch bản 4 đã đổi từ "trong vòng một chu kỳ quét" thành "trong vòng 30 giây sau khi Kafka sẵn sàng (SC-002)" (sửa spec 2026-12-09).
4. **payment-service có ghi lên Kafka**, nhưng chỉ vào topic thông điệp hỏng `order-events.payment-service.DLT`, không phải `payment-events` (FR-031 chỉ cấm `payment-events` và giới hạn bảng ghi).
5. **order-service trong Compose chờ Kafka healthy** lúc khởi động (D131), để topic được tạo đúng 3 partition. Khi đang chạy, Kafka ngừng không làm order-service lỗi (FR-008).

## Project Structure

### Documentation (this feature)

```text
specs/010-kafka-thanh-toan-nen/
├── spec.md
├── plan.md              # tệp này
├── research.md          # D130–D144
├── data-model.md
├── quickstart.md
├── contracts/
│   └── order-events.md  # thông điệp Kafka, bên nhận, topic thông điệp hỏng (không có HTTP)
├── checklists/
│   └── requirements.md
└── tasks.md             # /speckit-tasks tạo
```

### Source Code (repository root)

```text
pom.xml                                   # + <module>event-consumer-common</module>, <module>payment-service</module>
docker-compose.yml                        # + payment-service (profile gateway); order-service + KAFKA_BOOTSTRAP_SERVERS, depends_on kafka
*/Dockerfile (5 module cũ)                # + COPY payment-service/pom.xml, COPY event-consumer-common/pom.xml

event-consumer-common/                    # MỚI: thư viện jar, không phải service (D136)
├── pom.xml
└── src/
    ├── main/java/vn/giaodoan/event/consumer/
    │   ├── EventEnvelope.java
    │   ├── InvalidEventException.java
    │   ├── EventHandler.java
    │   ├── ProcessedEventStore.java          # INSERT ... ON CONFLICT (event_id) DO NOTHING, MANDATORY
    │   ├── IdempotentEventProcessor.java     # một giao dịch: chống trùng + nghiệp vụ
    │   ├── ConsumerErrorHandlers.java        # DefaultErrorHandler + DLT <topic>.<group>.DLT
    │   └── EventConsumerConfiguration.java   # @Import ở service dùng
    └── test/java/vn/giaodoan/event/consumer/
        ├── IdempotentEventProcessorTest.java
        └── ConsumerErrorHandlersTest.java    # (+ ứng dụng thử và DDL processed_events chép từ V1 trong test resources)

order-service/
├── pom.xml                               # + spring-boot-starter-kafka, testcontainers-kafka (test)
└── src/
    ├── main/java/vn/giaodoan/order/
    │   ├── OrderServiceApplication.java      # + @EnableScheduling
    │   ├── config/KafkaTopicConfig.java      # NewTopic order-events
    │   ├── config/OutboxProperties.java      # app.outbox.publisher.*
    │   └── outbox/
    │       ├── OutboxPublisher.java          # @Scheduled, bật theo app.outbox.publisher.enabled
    │       ├── OutboxRelay.java              # một lượt: chọn, gửi, chờ, cập nhật (một giao dịch)
    │       ├── OutboxRelayRepository.java    # SQL D132 và các câu cập nhật (JdbcTemplate)
    │       └── SendFailureClassifier.java    # RetriableException → tạm thời; khác → lỗi thông điệp
    ├── main/resources/application.yml        # + spring.kafka.*, app.outbox.publisher.*
    └── test/
        ├── java/vn/giaodoan/order/outbox/    # SendFailureClassifierTest, OutboxPublisherTest, ...KafkaDownTest,
        │                                     # ...MessageErrorTest, ...ConcurrencyTest, ...ScheduleTest,
        │                                     # ...StartupWithoutKafkaTest (FR-008: khởi động khi không có Kafka)
        └── resources/application-test.yml    # + app.outbox.publisher.enabled=false, spring.kafka.admin.auto-create=false

payment-service/                          # MỚI (cổng 8090, quản trị/actuator 8091)
├── Dockerfile
├── pom.xml                               # starter-webmvc, data-jpa, flyway, postgresql, actuator, eureka-client,
│                                         # starter-kafka, event-consumer-common; test: testcontainers postgresql, kafka
└── src/
    ├── main/java/vn/giaodoan/payment/
    │   ├── PaymentServiceApplication.java
    │   ├── config/KafkaConsumerConfig.java   # NewTopic order-events + DLT, container factory, @Import thư viện
    │   ├── payment/Payment.java              # entity, @Version
    │   ├── payment/PaymentMethod.java, PaymentStatus.java
    │   ├── payment/PaymentRepository.java    # INSERT ... ON CONFLICT, UPDATE theo version (@Modifying native)
    │   ├── payment/CodPaymentService.java    # bảng quy tắc D139
    │   ├── event/OrderEventHandler.java      # cài EventHandler: kiểm trường, bỏ qua VNPay, gọi CodPaymentService
    │   └── event/OrderEventListener.java     # @KafkaListener order-events → IdempotentEventProcessor → OrderEventHandler
    ├── main/resources/application.yml        # Flyway lấy database/payment-service qua khối resources của pom
    └── test/java/vn/giaodoan/payment/        # SchemaMigrationTest, CodPaymentRulesTest, PaymentConcurrencyTest,
                                              # PaymentConflictTest (nhánh PaymentConflictException, D139), OrderEventsConsumerTest

scripts/
├── smoke-010.ps1                         # MỚI (quickstart mục 5)
└── clean-test-data.ps1                   # + payment_db (D142)

docs/phien-ban-cong-nghe.md               # + mục 11 (đã ghi ở bước plan; cập nhật số dòng cây phụ thuộc thật khi implement)
```

**Structure Decision**: giữ cấu trúc Maven đa module hiện có; thêm một service (`payment-service`) và một module thư viện (`event-consumer-common`). Gói và cách chia lớp theo mẫu order-service (`config/`, theo nghiệp vụ, `support/` cho test).

## Thứ tự implement (để tasks chia Phase)

1. **Nền:** `pom.xml` gốc, khung module `event-consumer-common` và `payment-service` (pom, ứng dụng rỗng chạy được với Flyway V1), cập nhật mọi Dockerfile, Compose. Điểm dừng 1 (quy trình gọn mục 6 điều 3).
2. **P1:** thư viện (test trước: `IdempotentEventProcessorTest`, `ConsumerErrorHandlersTest`), rồi bộ phát của order-service (test trước: sáu lớp `OutboxPublisher*Test` (`OutboxPublisherTest`, `...KafkaDownTest`, `...MessageErrorTest`, `...ConcurrencyTest`, `...ScheduleTest`, `...StartupWithoutKafkaTest`) cùng `SendFailureClassifierTest`), cấu hình Kafka, test cũ của 008 xanh. Commit Phase P1.
3. **P2:** payment-service: entity và repository, bảng quy tắc (test trước: `CodPaymentRulesTest`, `PaymentConcurrencyTest`), bên nhận Kafka (`OrderEventsConsumerTest`). Commit Phase P2.
4. **Hoàn thiện:** `smoke-010.ps1`, `clean-test-data.ps1`, lần chạy đầu với dữ liệu cũ (quickstart mục 3), đột biến M1–M5 (M5 thêm theo yêu cầu sinh viên: quy tắc phòng thủ `PAID` ↔ `CANCELLED` của D139, kiểm bằng `CodPaymentRulesTest`), `giai-thich-kiem-thu.md`, `docs/phien-ban-cong-nghe.md` cập nhật cây thật. Điểm dừng 2.

## Chiến lược kiểm thử (tóm tắt; chi tiết ở quickstart.md mục 2, 4, 5)

- Test viết trước cho quy tắc nghiệp vụ và hai điểm lõi (chống trùng, không mất sự kiện).
- Kafka và PostgreSQL thật qua Testcontainers; lớp nào `pause` Kafka thì dùng container Kafka riêng.
- Bộ phát được gọi trực tiếp từng lượt trong test để kết quả xác định; một test bật bộ lập lịch thật.
- Đột biến thủ công chỉ ở phần lõi: M1–M5 (quickstart mục 4). Hoàn nguyên bằng sửa ngược đúng chỗ đã sửa, không dùng `git checkout`, `git restore`, `git stash`; ghi mã băm tệp (bỏ CR rồi `git hash-object --stdin`) trước, lúc đột biến và sau hoàn nguyên; mã trước và sau phải bằng nhau; chạy lại test cho xanh.
- Smoke một lần ở cuối (chế độ chạy đang dùng), cộng kiểm tay Kafka ngừng (quickstart mục 5) và kiểm tay **khởi động order-service từ máy host khi Kafka đang tắt**: service vẫn lên, đặt hàng vẫn thành công, dòng outbox ở `PENDING` (FR-008; quickstart mục 5).

## Complexity Tracking

Không có vi phạm hiến chương cần biện minh. Ghi chú: module thứ hai không phải service (`event-consumer-common`) là lựa chọn của sinh viên (P9 = A), không làm tăng số service.
