# Tasks: phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

**Input**: tài liệu thiết kế trong `specs/010-kafka-thanh-toan-nen/`: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md) (D130–D144), [data-model.md](data-model.md), [contracts/order-events.md](contracts/order-events.md), [quickstart.md](quickstart.md)

**Tests**: Có. Test viết **trước** mã: viết test, chạy thấy đỏ (hoặc không biên dịch được vì chưa có lớp), rồi cài đặt cho xanh. Kiểm đột biến thủ công **chỉ** ở bốn task **ĐỘT BIẾN** M1–M4 (hai điểm lõi của `docs/cat-giam-pham-vi.md` mục 6A cho spec 010, SC-008).

**Quy trình gọn** (`docs/cat-giam-pham-vi.md` mục 6):
- Implement chạy liền nhiều Phase, **chỉ dừng hai chỗ**: sau Phase 1 (điểm dừng 1) và cuối cùng.
- Converge một vòng.
- Smoke chế độ chạy từ máy host, cộng **một lần** chế độ Docker ở cuối (theo yêu cầu của sinh viên cho 010, vì có service mới và mọi Dockerfile bị sửa).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: làm song song được (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1 (P1: phát sự kiện, khung consumer), US2 (P2: payment-service COD) theo spec.md

## Quy ước dùng trong task

- **Đường dẫn viết tắt**:

  | Viết tắt | Đường dẫn |
  |---|---|
  | `<lib>` | `event-consumer-common/src/main/java/vn/giaodoan/event/consumer` |
  | `<libtest>` | `event-consumer-common/src/test/java/vn/giaodoan/event/consumer` |
  | `<omain>` | `order-service/src/main/java/vn/giaodoan/order` |
  | `<otest>` | `order-service/src/test/java/vn/giaodoan/order` |
  | `<pmain>` | `payment-service/src/main/java/vn/giaodoan/payment` |
  | `<ptest>` | `payment-service/src/test/java/vn/giaodoan/payment` |

- **Chạy test**: `.\mvnw.cmd -pl <module> test [-Dtest=...]`; payment-service dùng `-pl payment-service -am` để build cả thư viện. Chạy từ IDE thêm `-Duser.timezone=UTC`. Test cần Docker (Testcontainers: `postgres:16`, `redis:8`, `apache/kafka:4.3.1`).
- **Dependency**: chỉ thêm `spring-boot-starter-kafka` và `org.testcontainers:testcontainers-kafka` (research D130), không ghi phiên bản (BOM). Starter test khác cần cho thư viện thì **tra tên** theo mẫu `order-service/pom.xml` và start.spring.io, không đoán; cần thư viện nào ngoài Spring Kafka và Testcontainers thì **dừng và hỏi sinh viên**.
- **Không đổi cấu trúc bảng**, không tạo migration mới (D144). Cần chỉ mục thì **dừng và hỏi** trước khi tạo `V3`.
- **Kiểm đột biến** (chỉ các task **ĐỘT BIẾN**):
  1. **Trước** khi sửa, lấy mã băm của tệp sẽ đột biến, **sau khi bỏ CR**: `tr -d '\r' < <tệp> | git hash-object --stdin` (Git Bash, ở gốc kho mã).
  2. Sửa tạm **đúng một chỗ**; lấy mã băm lúc đột biến bằng cùng lệnh.
  3. Chạy test nêu trong task: **phải đỏ**.
  4. Hoàn nguyên **bằng sửa ngược đúng chỗ đã sửa**. **Không** dùng `git checkout`, `git restore`, `git stash`: mã 010 chưa commit sẽ mất.
  5. Lấy mã băm sau hoàn nguyên: **phải bằng mã trước**. Chạy lại test: **phải xanh**.
  6. Ghi dòng "Kết quả" ngay dưới task.
  - Đột biến mà test vẫn xanh (ca sống sót): **bổ sung test** cho tới khi đỏ, rồi làm lại các bước, không bỏ qua; ghi cả test đã thêm.
  - Không chạy song song hai đột biến.
  - Mẫu dòng Kết quả: `Kết quả (ngày): **đỏ** (<lớp test> <n> test, <m> trượt: <tên test>); đột biến: <mô tả>. Hoàn nguyên rồi chạy lại: <n> test, 0 lỗi. Mã băm (bỏ CR) <tệp>: trước <mã>, đang đột biến <mã>, sau hoàn nguyên <mã>.`
- **Git**:
  - Không commit, không `git add` khi sinh viên chưa yêu cầu.
  - Không dòng `Co-Authored-By`, không dòng "Generated with".
  - Khi được yêu cầu `git add`: chỉ thêm tệp của 010 **theo tên**. Không `git add -A`, không `git add .`.
  - Không đụng `.claude/settings.json`, `docs/dac-ta-use-case-chi-tiet-p4.md`, `docs/dac-ta-use-case-chi-tiet-p5.md`, `dishes-tmp.json`, `prompt-antigravity-anh-mau.md`.
  - Mỗi Phase có một **điểm commit gợi ý** (tiền tố tiếng Anh, thân tiếng Việt); chỉ commit khi sinh viên yêu cầu. Chưa push thì được viết lại lịch sử cục bộ; đã push thì không `--force`.
- **Hỏi sinh viên trước khi chạy** (không tự chạy): `docker compose up`, `docker compose --profile gateway up`, `docker compose stop kafka`/`start kafka`, `docker compose down` (mọi dạng), dựng image (`docker compose build`), dừng hay khởi động lại container đang chạy, `scripts/clean-test-data.ps1 -Apply`, `scripts/seed-sample-data.ps1`, `scripts/seed-sample-orders.ps1`, xóa topic hay xóa thông điệp Kafka, mọi câu SQL `UPDATE`/`DELETE` trên database dev, lần chạy đầu của order-service bản 010 trên `order_db` dev (phát 110 dòng cũ).

---

## Phase 1: Nền (module, khung service, Docker, Compose)

**Mục tiêu**: hai module mới build được; payment-service khởi động được với `payment_db` do Flyway `V1` tạo nguyên văn; mọi Dockerfile và Compose biết module mới. Chưa có nghiệp vụ.

- [X] T001 Sửa `pom.xml` gốc: thêm `<module>event-consumer-common</module>` (trước `payment-service`) và `<module>payment-service</module>` vào khối `<modules>`; không đổi gì khác (phiên bản Boot 4.1.2, Spring Cloud 2025.1.4 giữ nguyên).
- [X] T002 [P] Tạo `event-consumer-common/pom.xml` (research D136): parent `food-delivery-parent`, artifactId `event-consumer-common`, đóng gói `jar`, **không** khai báo `spring-boot-maven-plugin` (không đóng gói thành ứng dụng). Dependency `compile`: `org.springframework.kafka:spring-kafka`, `org.springframework:spring-jdbc`, `org.springframework:spring-tx`, `tools.jackson.core:jackson-databind`, `org.slf4j:slf4j-api` (đều qua BOM). Dependency `test`: `spring-boot-starter-kafka`, starter JDBC và starter test tương ứng (tra tên, xem Quy ước), `org.postgresql:postgresql`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`, `testcontainers-kafka`. `maven-surefire-plugin` với `<argLine>-Duser.timezone=UTC</argLine>` như `order-service/pom.xml`.
- [X] T003 [P] Tạo `payment-service/pom.xml` theo mẫu `order-service/pom.xml`: dependency `spring-boot-starter-webmvc` (chỉ để actuator có máy chủ web), `spring-boot-starter-data-jpa`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `postgresql` (`runtime`), `spring-boot-starter-actuator`, `spring-cloud-starter-netflix-eureka-client`, `spring-boot-starter-kafka`, `vn.giaodoan:event-consumer-common` (phiên bản `${project.version}`; kiểm groupId thật trong `pom.xml` gốc); test: các starter test như order-service, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`, `testcontainers-kafka`. Khối `<resources>` chép `${project.basedir}/../database/payment-service/V*.sql` vào `db/migration` (như order-service). `spring-boot-maven-plugin`; surefire `-Duser.timezone=UTC`. **Không** thêm OpenFeign, Redis, Security.
- [X] T004 [P] Tạo `<pmain>/PaymentServiceApplication.java` và `payment-service/src/main/resources/application.yml` (research D140, D141): `spring.application.name: payment-service`; datasource `${PAYMENT_DB_URL:jdbc:postgresql://localhost:5434/payment_db}`, user `payment_svc`, mật khẩu `${PAYMENT_DB_PASSWORD:payment_dev_pwd}` (chú thích "phải đổi trước khi demo" như order-service); `jpa.hibernate.ddl-auto: validate`, `open-in-view: false`, `hibernate.jdbc.time_zone: UTC`; `flyway.enabled: true`; `spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}`, `consumer.group-id: payment-service`, `consumer.auto-offset-reset: earliest`, `listener.ack-mode: record`; `app.consumer.retry.interval: 1s`, `app.consumer.retry.max-attempts: 3`; `server.port: 8090`; `management.server.port: 8091`; Eureka như order-service (`prefer-ip-address: true`). Chú thích đầu tệp: chạy từ IDE phải thêm `-Duser.timezone=UTC`; không có đường HTTP nghiệp vụ (C5).
- [X] T005 [P] Tạo hạ tầng test của payment-service: `<ptest>/support/PaymentIntegrationTest.java` (lớp cơ sở `@SpringBootTest`, profile `test`, `management.server.port=0`; PostgreSQL `postgres:16` và Kafka `org.testcontainers.kafka.KafkaContainer` image `apache/kafka:4.3.1` khởi động một lần cho cả JVM, `@DynamicPropertySource` đặt datasource và `spring.kafka.bootstrap-servers`; trước mỗi test xóa `payments`, `processed_events`) và `payment-service/src/test/resources/application-test.yml` (`eureka.client.enabled: false`).
- [X] T006 Viết **trước** `<ptest>/SchemaMigrationTest.java`: Flyway chạy `V1__init_schema.sql`, có đủ bảng `payments`, `payment_transactions`, `vnpay_ipn_logs`, `refunds`, `outbox_events`, `processed_events`; `flyway_schema_history` có đúng một bản ghi phiên bản `1`; ngữ cảnh Spring khởi động được với `ddl-auto=validate`. Chạy `.\mvnw.cmd -pl payment-service -am test`: xanh (ứng dụng rỗng). Ở T037, khi có entity, lớp này cũng kiểm entity khớp bảng.
- [X] T007 [P] Tạo khung test của thư viện:
  - `<libtest>/support/ConsumerTestApplication.java`: ứng dụng Spring Boot chỉ dùng trong test, **chưa có** `@Import` (lớp `EventConsumerConfiguration` chưa tồn tại; T017 bổ sung `@Import`).
  - `<libtest>/support/ConsumerIntegrationTest.java`: PostgreSQL và Kafka Testcontainers như T005; trước mỗi test xóa `processed_events` và bảng hiệu ứng thử.
  - `event-consumer-common/src/test/resources/processed-events.sql`:
    - câu `CREATE TABLE processed_events` **chép nguyên văn** từ `database/payment-service/V1__init_schema.sql`, kèm chú thích nguồn (bảng giống hệt ở mọi database);
    - câu tạo bảng hiệu ứng thử `test_effects` (`id` identity khóa chính, `event_id UUID NOT NULL` **không duy nhất**, `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`), kèm chú thích "chỉ dùng trong test của thư viện". Bộ xử lý thử của T013 ghi vào bảng này. `event_id` không duy nhất để lần xử lý trùng hiện thành hai dòng, không bị lỗi trùng khóa che mất (M1).
  - Cách chạy tệp SQL khi test khởi động: **script khởi tạo của container** (`withInitScript("processed-events.sql")`), chạy một lần khi container khởi động. Không dùng `spring.sql.init`: nó chạy lại ở mỗi ngữ cảnh Spring mới trên container dùng chung, và câu `CREATE TABLE` chép nguyên văn (không `IF NOT EXISTS`) lỗi ở ngữ cảnh thứ hai (đã chốt khi implement Phase 1).
- [X] T008 [P] Tạo `payment-service/Dockerfile` theo mẫu `order-service/Dockerfile` (research D141): tầng build `maven:3-eclipse-temurin-21`, chép `pom.xml` gốc và `pom.xml` của **mọi** module (gồm `event-consumer-common`, `payment-service`), chép `database/payment-service`, `event-consumer-common/src`, `payment-service/src`; `mvn -B -q -pl payment-service -am package -DskipTests`; tầng chạy `eclipse-temurin:21-jre`, người dùng `app`, `EXPOSE 8090`; chú thích: 8090 và 8091 không publish ra máy host.
- [X] T009 Sửa năm Dockerfile cũ `discovery-server/Dockerfile`, `api-gateway/Dockerfile`, `identity-service/Dockerfile`, `restaurant-service/Dockerfile`, `order-service/Dockerfile`: thêm `COPY event-consumer-common/pom.xml event-consumer-common/` và `COPY payment-service/pom.xml payment-service/` cạnh các dòng `COPY <module>/pom.xml` sẵn có (POM cha khai báo module mới). Không đổi gì khác. **Không dựng image ở task này** (dựng ở T055, hỏi sinh viên).
- [X] T010 Sửa `docker-compose.yml` (research D131, D141):
  - thêm dịch vụ `payment-service`: `profiles: ["gateway"]`, build context `.`, dockerfile `payment-service/Dockerfile`, `depends_on` postgres, kafka, discovery-server với `condition: service_healthy`; biến `PAYMENT_DB_URL: jdbc:postgresql://postgres:5432/payment_db`, `PAYMENT_DB_PASSWORD: ${PAYMENT_DB_PASSWORD:-payment_dev_pwd}`, `KAFKA_BOOTSTRAP_SERVERS: kafka:19092`, `EUREKA_URL: http://discovery-server:8761/eureka`; healthcheck `curl -fsS http://localhost:8091/actuator/health`; **không** `ports`.
  - `order-service`: thêm `KAFKA_BOOTSTRAP_SERVERS: kafka:19092` và `kafka: condition: service_healthy` trong `depends_on`.
  - Cập nhật chú thích đầu tệp (danh sách service của profile `gateway`, cổng 8090/8091 không publish).
- [X] T011 Kiểm build: `.\mvnw.cmd -pl event-consumer-common,payment-service -am test` (T006 xanh) và `.\mvnw.cmd -pl order-service test` (vẫn xanh, chưa sửa order-service). Ghi số test.
  - Kết quả (2026-12-09): `-pl event-consumer-common,payment-service -am test`: BUILD SUCCESS; event-consumer-common 0 test (chưa có lớp test, chỉ biên dịch khung test), payment-service 5 test (`SchemaMigrationTest`), 0 lỗi. `-pl order-service test`: BUILD SUCCESS, 394 test, 0 lỗi (2 phút 27 giây).
- [X] T012 **⏸ ĐIỂM DỪNG 1**: báo sinh viên: tệp đã tạo và sửa, kết quả T011, chỗ lệch plan (nếu có). **Không sang Phase 2 khi chưa được duyệt.**

**Điểm commit gợi ý (Phase 1):** `chore(010): module event-consumer-common, khung payment-service với Flyway V1, Dockerfile và Compose (Phase 1)`

---

## Phase 2: User Story 1 – Sự kiện đơn hàng được phát tin cậy lên Kafka (Priority: P1) 🎯 MVP

**Mục tiêu**: khung Idempotent Consumer trong thư viện; bộ phát outbox của order-service đưa `outbox_events` lên `order-events` đúng thứ tự, không mất khi Kafka ngừng, `FAILED` sau 10 lỗi của thông điệp và giữ các dòng sau của cùng đơn.

**Kiểm độc lập**: test của thư viện và bốn lớp `OutboxPublisher*Test` xanh với Kafka 4.3.1 thật; test cũ của 008 vẫn xanh (SC-009).

### Thư viện `event-consumer-common` (test trước)

- [X] T013 [P] [US1] Viết **trước** `<libtest>/IdempotentEventProcessorTest.java` (US1 kịch bản 9–12, FR-020–FR-023, SC-003; là test mục tiêu của M1, M2). Bộ xử lý thử **có đếm số lần gọi** và ghi một dòng hiệu ứng vào bảng thử `test_effects` (T007):
  - giao cùng `eventId` 10 lần tuần tự → bộ xử lý chạy 1 lần, `processed_events` 1 dòng (`event_id`, `topic`, `event_type` đúng);
  - 10 luồng giao cùng `eventId` đồng thời → 1 lần, không ngoại lệ trùng khóa nào lọt ra;
  - bộ xử lý ném lỗi ở lần đầu → sau lần đầu `processed_events` 0 dòng và bảng hiệu ứng 0 dòng; giao lại → bộ xử lý chạy, mỗi bảng 1 dòng;
  - phong bì sai (JSON hỏng, thiếu `eventId`, `eventId` không phải UUID, thiếu `eventType`) → `InvalidEventException`, không ghi gì;
  - gọi `ProcessedEventStore.tryMarkProcessed` ngoài giao dịch → lỗi giao dịch bắt buộc (`Propagation.MANDATORY`).
- [X] T014 [P] [US1] Viết **trước** `<libtest>/ConsumerErrorHandlersTest.java` (FR-022, research D138, SC-007), với `@KafkaListener` thử trên topic thử và nhóm `g`:
  - thông điệp phong bì sai → vào `<topic>.g.DLT` ngay ở lần thử đầu, giữ khóa và giá trị, có header `kafka_dlt-exception-fqcn`;
  - bộ xử lý ném lỗi tạm thời 2 lần rồi thành công → xử lý xong, không vào DLT;
  - bộ xử lý luôn ném lỗi tạm thời → đúng 3 lần thử rồi vào DLT;
  - thông điệp hợp lệ gửi ngay sau thông điệp hỏng → được xử lý trong vòng 5 giây.
- [X] T015 [US1] Cài `<lib>/EventEnvelope.java` (record `eventId` UUID, `eventType`, `topic`, nội dung `JsonNode`; `parse(topic, value, JsonMapper)` ném `InvalidEventException`), `<lib>/InvalidEventException.java`, `<lib>/EventHandler.java` (giao diện hàm `void handle(EventEnvelope)`).
- [X] T016 [US1] Cài `<lib>/ProcessedEventStore.java` (research D137): `@Transactional(propagation = MANDATORY)` `boolean tryMarkProcessed(UUID eventId, String topic, String eventType)` bằng `JdbcTemplate`: `INSERT INTO processed_events (event_id, topic, event_type) VALUES (?, ?, ?) ON CONFLICT (event_id) DO NOTHING`; trả `true` khi số dòng = 1.
- [X] T017 [US1] Cài `<lib>/IdempotentEventProcessor.java` (`@Transactional`: phân tích phong bì → `tryMarkProcessed` → trùng thì log `DEBUG` và trả về → gọi `EventHandler`), `<lib>/ConsumerErrorHandlers.java` (dựng `DefaultErrorHandler(new DeadLetterPublishingRecoverer(template, (rec, ex) -> new TopicPartition(rec.topic() + "." + groupId + ".DLT", rec.partition())), new FixedBackOff(interval, maxAttempts - 1))`, `addNotRetryableExceptions(InvalidEventException.class)`), `<lib>/EventConsumerConfiguration.java` (`@Configuration` khai báo **ba** bean `ProcessedEventStore`, `IdempotentEventProcessor`, `ConsumerErrorHandlers`; service dùng bằng `@Import`). Lý do: `ProcessedEventStore` phải là bean riêng để `@Transactional(propagation = MANDATORY)` chạy qua proxy; đột biến M2 (T047) và ca "gọi ngoài giao dịch" của T013 dựa vào proxy này. Bổ sung `@Import(EventConsumerConfiguration.class)` vào `<libtest>/support/ConsumerTestApplication.java` (T007 cố ý để trống).
- [X] T018 [US1] Chạy `.\mvnw.cmd -pl event-consumer-common test`: T013, T014 xanh. Ghi số test.
  - Kết quả (2026-12-09): `-pl event-consumer-common test`: BUILD SUCCESS, 18 test (`IdempotentEventProcessorTest` 14, `ConsumerErrorHandlersTest` 4), 0 lỗi. Tệp SQL của test chạy bằng `withInitScript` (T007).

### Bộ phát outbox của order-service (test trước)

- [X] T019 [US1] Sửa `order-service/pom.xml`: thêm `spring-boot-starter-kafka` và `testcontainers-kafka` (`test`). order-service **không** phụ thuộc `event-consumer-common` ở 010.
- [X] T020 [US1] Cấu hình (research D132, D133, D141):
  - `order-service/src/main/resources/application.yml`: `spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}`; `spring.kafka.producer.acks: all`; `spring.kafka.producer.properties`: `enable.idempotence: true`, `max.block.ms: 5000`, `request.timeout.ms: 5000`, `delivery.timeout.ms: 10000`; `app.outbox.publisher`: `enabled: true`, `interval: 1s`, `batch-size: 50`, `max-retries: 10`, `held-log-interval: 60s`; chú thích lý do từng giá trị.
  - `order-service/src/test/resources/application-test.yml`: `app.outbox.publisher.enabled: false`, `spring.kafka.admin.auto-create: false` (test cũ của 008 không cần Kafka và vẫn thấy outbox `PENDING`).
  - `<omain>/config/OutboxProperties.java` (`@ConfigurationProperties("app.outbox.publisher")`, kiểm: `interval` > 0, `batch-size` 1–500, `max-retries` ≥ 1, `held-log-interval` > 0) và `<omain>/config/KafkaTopicConfig.java` (bean `NewTopic` `order-events`, 3 partition, hệ số sao chép 1).
- [X] T021 [US1] Tạo hạ tầng test Kafka của order-service: `<otest>/support/KafkaTestSupport.java` (container `apache/kafka:4.3.1` dùng chung; hàm tạo container **riêng** cho lớp cần `pause`; hàm `pause`/`unpause` qua `getDockerClient().pauseContainerCmd(...)`/`unpauseContainerCmd(...)`; hàm đọc topic `order-events` từ đầu trả danh sách (khóa, giá trị, partition, offset)), `<otest>/support/OutboxFixtures.java` (chèn dòng `outbox_events` bằng JDBC với `created_at` tăng dần, kể cả `payload` lớn hơn 1024 byte có trường đệm), và lớp cơ sở `<otest>/support/OutboxKafkaIntegrationTest.java` kế thừa `OrderIntegrationTest`, đặt `spring.kafka.bootstrap-servers` qua `@DynamicPropertySource`, bật `spring.kafka.admin.auto-create`.
- [X] T022 [P] [US1] Viết **trước** `<otest>/outbox/SendFailureClassifierTest.java` (research D133): `TimeoutException`, `NetworkException` (kể cả khi bọc trong `ExecutionException`, `KafkaException`, `org.springframework.kafka.KafkaException`) → tạm thời; `RecordTooLargeException`, `SerializationException`, `InvalidTopicException`, lỗi không phải của Kafka → lỗi thông điệp.
- [X] T023 [P] [US1] Viết **trước** `<otest>/outbox/OutboxPublisherTest.java` (US1 kịch bản 1, 2, 5; FR-001–FR-003, FR-006; gọi trực tiếp một lượt):
  - một dòng `OrderCreated` của đơn 41 → trên topic có thông điệp khóa `"41"`, giá trị là nội dung JSON tương đương `payload` (**so cây JSON, không so chuỗi**), `eventId` = `id`; dòng `SENT`, `sent_at` khác null, `retry_count` 0;
  - đơn có ba dòng (`OrderCreated`, `OrderConfirmed`, `OrderDelivering`) → lượt 1 chỉ phát dòng đầu, lượt 2 dòng thứ hai, lượt 3 dòng thứ ba; trên topic đúng thứ tự, cùng partition;
  - nhiều đơn trong một lượt → mỗi đơn một dòng, tối đa `batch-size` dòng;
  - đánh `SENT` lỗi một lần (điểm chèn lỗi trong test, ném lỗi ở bước cập nhật) → giao dịch rollback, dòng còn `PENDING`; lượt sau phát lại → topic có 2 bản của sự kiện đó, dòng `SENT` (kịch bản 5);
  - tạo đơn thật qua API của 008 rồi chạy một lượt → thông điệp `OrderCreated` có đủ trường của hợp đồng 008.
- [X] T024 [P] [US1] Viết **trước** `<otest>/outbox/OutboxPublisherKafkaDownTest.java` (US1 kịch bản 3, 4; FR-005; SC-002; là test mục tiêu của M3, M4), dùng container Kafka **riêng**:
  - `pause` Kafka, chèn 5 dòng của 5 đơn, chạy **12 lượt** → mọi dòng `PENDING`, `retry_count = 0`, `last_error` null, không dòng `SENT`/`FAILED`; mỗi lượt kết thúc trong khoảng 15 giây (dừng gửi phần còn lại của lô khi gặp lỗi tạm thời đồng bộ);
  - `unpause`, chạy lượt cho tới khi hết hoặc tối đa 30 giây → cả 5 dòng `SENT`, cả 5 thông điệp có trên topic;
  - có dòng đã gửi trước khi `pause` (metadata đã có) rồi `pause` → dòng mới vẫn `PENDING`, không bị đánh `SENT`.
- [X] T025 [P] [US1] Viết **trước** `<otest>/outbox/OutboxPublisherMessageErrorTest.java` (US1 kịch bản 6; FR-004, FR-006; SC-011; research D143), lớp đặt `spring.kafka.producer.properties.max.request.size=1024`:
  - dòng A1 (đơn A) có `payload` > 1024 byte → mỗi lượt `retry_count` +1, `last_error` chứa `RecordTooLargeException` và dài ≤ 500 ký tự; lượt 10 → `FAILED`; lượt 11 không đổi;
  - dòng A2 tạo sau A1 (cùng đơn, `payload` bình thường) → không bao giờ lên topic khi A1 `PENDING` hoặc `FAILED`, `retry_count` của A2 luôn 0;
  - dòng B1 của đơn B tạo sau A2 → lên topic ngay lượt đầu;
  - sửa tay theo [quickstart.md](quickstart.md) mục 6 (chạy đúng câu `UPDATE ... WHERE id = ? AND status = 'FAILED'` trong test, sau khi thay `payload` của A1 bằng bản nhỏ **chỉ trong test**) → A1 rồi A2 lên topic đúng thứ tự; câu `UPDATE` trên dòng `SENT` trả 0 dòng;
  - nhật ký (FR-009): khi A1 thành `FAILED` có một dòng `WARN` chứa mã dòng A1, loại sự kiện và mã đơn A. Bắt nhật ký bằng `OutputCaptureExtension` (có sẵn trong `spring-boot-test`, không thêm thư viện). Các dòng nhật ký khác (`INFO` mỗi lượt, `WARN` tóm tắt đơn bị giữ) kiểm tay ở T051.
- [X] T026 [P] [US1] Viết **trước** `<otest>/outbox/OutboxPublisherConcurrencyTest.java` (US1 kịch bản 7; FR-007; SC-006): 100 dòng của 100 đơn; hai luồng cùng chạy lượt phát lặp lại tới khi hết `PENDING` → đọc topic từ đầu, mỗi `eventId` đúng 1 lần, 100 thông điệp; không luồng nào chờ khóa của luồng kia quá một lượt.
- [X] T027 [P] [US1] Viết **trước** `<otest>/outbox/OutboxPublisherScheduleTest.java` (FR-001, FR-008, SC-001): (a) bật bộ lập lịch thật (`app.outbox.publisher.enabled=true`, `interval=1s`): đặt đơn COD qua API rồi xác nhận, chuẩn bị, giao, hoàn tất → trong vòng 10 giây sau thao tác cuối mọi dòng của đơn `SENT`, trên topic đúng 4 sự kiện theo thứ tự; (b) bộ lập lịch bật nhưng `spring.kafka.bootstrap-servers` trỏ tới cổng không có Kafka: ngữ cảnh khởi động được, đặt đơn COD trả `201` trong thời gian bình thường, dòng outbox `PENDING`, `retry_count = 0` (FR-008).
- [X] T028 [US1] Cài `<omain>/outbox/SendFailureClassifier.java`: tháo các lớp bọc tới nguyên nhân gốc; `instanceof org.apache.kafka.common.errors.RetriableException` → `TEMPORARY`, còn lại → `MESSAGE`.
- [X] T029 [US1] Cài `<omain>/outbox/OutboxRelayRepository.java` (`JdbcTemplate`): câu chọn lô **đúng như research D132** (`NOT EXISTS` theo `aggregate_type`, `aggregate_id`, `status <> 'SENT'`, `(created_at, id)`; `ORDER BY o.created_at, o.id LIMIT ? FOR UPDATE OF o SKIP LOCKED`; `payload::text`); `markSent(id)` (`status = 'SENT'`, `sent_at = now()`); `recordMessageError(id, error, maxRetries)` (`retry_count = retry_count + 1`, `last_error` = lỗi cắt còn 500 ký tự, `status = CASE WHEN retry_count + 1 >= ? THEN 'FAILED' ELSE 'PENDING' END`); `countHeld()` (số đơn có dòng `FAILED` và số dòng `PENDING` bị giữ, kèm tối đa 10 mã đơn). Không đổi entity `OutboxEvent` của 008.
- [X] T030 [US1] Cài `<omain>/outbox/OutboxRelay.java` (research D132–D134): một lượt = một giao dịch (`TransactionTemplate`): chọn lô → gửi từng dòng bằng `KafkaTemplate.send(topic, aggregateId, payload)` (dừng gửi phần còn lại khi `send` ném lỗi tạm thời đồng bộ) → chờ từng kết quả → thành công thì `markSent`, `MESSAGE` thì `recordMessageError`, `TEMPORARY` thì không đổi → commit. Log `INFO` khi lượt có việc (số đã phát, số lỗi tạm thời, số lỗi thông điệp); log `WARN` khi một dòng thành `FAILED` (mã dòng, loại, mã đơn, `last_error`, câu "các sự kiện sau của đơn này bị giữ tới khi sửa tay"). Có điểm chèn lỗi chỉ dùng trong test cho bước `markSent` (T023), mặc định không làm gì.
- [X] T031 [US1] Cài `<omain>/outbox/OutboxPublisher.java` (`@ConditionalOnProperty(name = "app.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)`, `@Scheduled(fixedDelayString = "${app.outbox.publisher.interval}")` gọi `OutboxRelay`; mỗi `held-log-interval` gọi `countHeld()`, > 0 thì log `WARN` tóm tắt) và thêm `@EnableScheduling` vào `<omain>/OrderServiceApplication.java`.
- [X] T032 [US1] Chạy `.\mvnw.cmd -pl order-service test`: T022–T027 xanh **và mọi test cũ của 008 xanh** (SC-009). Ghi số test, thời gian một lượt phát đo được trong T026 (research D144).
  - Kết quả (2026-12-09): `-pl order-service clean test`: BUILD SUCCESS, 420 test (394 cũ của 008 + 26 mới: `SendFailureClassifierTest` 15, `OutboxPublisherTest` 5, `OutboxPublisherKafkaDownTest` 2, `OutboxPublisherMessageErrorTest` 1, `OutboxPublisherConcurrencyTest` 1, `OutboxPublisherScheduleTest` 1, `OutboxPublisherStartupWithoutKafkaTest` 1), 0 lỗi, 5 phút 02 giây. Một lượt phát 50 dòng khi Kafka chạy: 66–71 ms (T026, hai luồng, mỗi luồng 50 dòng); khi Kafka bị `pause`: khoảng 5 giây mỗi lượt (chờ metadata `max.block.ms`), lượt đầu sau khi đã có metadata khoảng 10 giây (`delivery.timeout.ms`); bộ lập lịch: 4 sự kiện `SENT` sau 3,9–4,3 giây kể từ thao tác cuối. Lần chạy đầu không `clean` lỗi 11 test vì IDE ghi lớp test biên dịch dở vào `target/test-classes`; chạy lại với `clean` thì xanh.

**Điểm commit gợi ý (Phase 2):** `feat(010): phát outbox order-events lên Kafka và khung Idempotent Consumer dùng chung (Phase 2, US1)`

---

## Phase 3: User Story 2 – payment-service ghi nhận thanh toán của đơn COD (Priority: P2)

**Mục tiêu**: payment-service nhận `order-events`, giữ đúng một bản ghi `payments` cho mỗi đơn COD theo bảng quy tắc research D139; bỏ qua đơn VNPay; thông điệp hỏng vào `order-events.payment-service.DLT`.

**Kiểm độc lập**: `CodPaymentRulesTest`, `PaymentConcurrencyTest`, `OrderEventsConsumerTest` xanh với PostgreSQL và Kafka 4.3.1 thật.

- [X] T033 [P] [US2] Viết **trước** `<ptest>/payment/CodPaymentRulesTest.java` (US2 kịch bản 1–7, 10–13; FR-033–FR-039; SC-004, SC-010), gọi `IdempotentEventProcessor` với `OrderEventHandler` thật (không qua Kafka):
  - **mọi ô** của bảng quy tắc research D139 (4 trạng thái × 5 loại sự kiện): trạng thái sau, `paid_at`, `version` (tăng 1 khi đổi, giữ khi không đổi), `updated_at` (đổi khi đổi trạng thái);
  - `OrderCreated` COD `totalAmount = 105000` → `order_id`, `order_code`, `customer_id`, `method = COD`, `amount = 105000`, `status = PENDING`, `paid_at` null, `refunded_at` null;
  - `paid_at` = `occurredAt` của `OrderCompleted` (giả định A3), cả khi tạo thẳng `PAID` (C2);
  - cả hai thứ tự đến (`OrderCreated` trước/sau `OrderCompleted`; trước/sau `OrderCancelled`) cho cùng trạng thái cuối và đúng 1 bản ghi (SC-010);
  - `OrderCancelled` khi `PAID` → giữ `PAID`, `paid_at` cũ (C3); `OrderCompleted` khi `CANCELLED` → giữ `CANCELLED` (FR-034);
  - sự kiện của đơn `VNPAY` (cả ba loại) → không có bản ghi, `processed_events` có `eventId` (C1);
  - `OrderConfirmed`, `OrderDelivering`, loại lạ → không đổi `payments`, `processed_events` có `eventId` (A2);
  - dữ liệu sai: `totalAmount` ≤ 0 hoặc thiếu khi cần tạo, thiếu `occurredAt` ở `OrderCompleted` khi cần `PAID`, `paymentMethod` lạ, thiếu `orderId` → `InvalidEventException`, không ghi gì;
  - payment-service không có bảng hay câu SQL nào chạm `orders` (FR-039: chỉ ghi `payments`, `processed_events`; kiểm `outbox_events` của `payment_db` vẫn rỗng, FR-031).
- [X] T034 [P] [US2] Viết **trước** `<ptest>/payment/PaymentConcurrencyTest.java` (US2 kịch bản 8; research D139; yêu cầu bắt buộc 4 của plan): hai luồng xử lý **đồng thời** `OrderCreated` và `OrderCompleted` (khác `eventId`) của cùng đơn, lặp 20 lần với đơn khác nhau → mỗi đơn đúng 1 bản ghi, trạng thái `PAID`, không ngoại lệ trùng khóa hay giao dịch bị hủy lọt ra; hai luồng cùng `OrderCompleted` trên bản ghi `PENDING` → một lần đổi, `version` tăng đúng 1.
- [X] T035 [P] [US2] Viết **trước** `<ptest>/event/OrderEventsConsumerTest.java` (US2 kịch bản 4, 9; FR-032; SC-003, SC-005, SC-007), qua Kafka thật (gửi thông điệp lên `order-events` bằng `KafkaTemplate` của test, khóa = mã đơn):
  - `OrderCreated` rồi `OrderCompleted` → bản ghi `PAID` trong vòng 10 giây;
  - `OrderCreated` rồi `OrderCancelled` → `CANCELLED`;
  - gửi cùng thông điệp 10 lần → 1 bản ghi, 1 dòng `processed_events`;
  - thông điệp JSON hỏng rồi một thông điệp hợp lệ cùng partition → hỏng vào `order-events.payment-service.DLT` (giữ khóa, giá trị), hợp lệ được xử lý trong vòng 5 giây;
  - dừng container bên nhận (`KafkaListenerEndpointRegistry`), gửi 3 thông điệp, chạy lại → cả 3 được xử lý (kịch bản 9);
  - topic `order-events` có 3 partition, topic DLT tồn tại (KafkaAdmin của payment-service tạo).
- [X] T036 [US2] Cài `<pmain>/payment/PaymentMethod.java` (`COD`, `VNPAY`), `<pmain>/payment/PaymentStatus.java` (`PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`), `<pmain>/payment/Payment.java`: entity ánh xạ **đủ** cột `payments` theo [data-model.md](data-model.md) mục 2 (`order_id` `BIGINT` duy nhất, `order_code` `VARCHAR(20)`, `customer_id` `BIGINT`, `method` `VARCHAR(10)`, `amount` `BIGINT` > 0, `status` `VARCHAR(12)`, `paid_at`, `refunded_at`, `created_at`, `updated_at` `TIMESTAMPTZ` ↔ `Instant`, `version` `INTEGER` với `@Version`), `@Enumerated(EnumType.STRING)`; không ghi qua `save()`.
- [X] T037 [US2] Bổ sung `<ptest>/SchemaMigrationTest.java`: ngữ cảnh khởi động với entity `Payment` và `ddl-auto=validate` (entity khớp bảng). Chạy: xanh.
- [X] T038 [US2] Cài `<pmain>/payment/PaymentRepository.java` (research D139): `int insertIfAbsent(orderId, orderCode, customerId, method, amount, status, paidAt)` = `INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at) VALUES (...) ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING`; `Optional<Payment> findByOrderId(orderId)`; `int changeStatus(id, expectedStatus, expectedVersion, newStatus, paidAt)` = `UPDATE payments SET status = ?, paid_at = ?, version = version + 1, updated_at = now() WHERE id = ? AND status = ? AND version = ?`; native query `@Modifying(clearAutomatically = true, flushAutomatically = true)`.
- [X] T039 [US2] Cài `<pmain>/payment/CodPaymentService.java` và `<pmain>/event/OrderEventHandler.java` (cài `EventHandler`): kiểm trường theo [contracts/order-events.md](contracts/order-events.md) mục 1 (sai → `InvalidEventException`); VNPay → log `WARN` (mã đơn, loại, `eventId`) và trả về; loại không xử lý → trả về; còn lại áp bảng D139: tạo bằng `insertIfAbsent`, 0 dòng thì đọc lại và áp quy tắc; đổi bằng `changeStatus`, 0 dòng thì đọc lại, tối đa 3 vòng, quá thì ném lỗi tạm thời; `WARN` cho hai ca phòng thủ (C3, FR-034).
- [X] T040 [US2] Cài `<pmain>/config/KafkaConsumerConfig.java` (`@Import(EventConsumerConfiguration.class)`; bean `NewTopic` `order-events` 3 partition hệ số 1 và `order-events.payment-service.DLT` 3 partition hệ số 1; container factory dùng `ConsumerErrorHandlers` với `app.consumer.retry.*`, khóa và giá trị `StringDeserializer`) và `<pmain>/event/OrderEventListener.java` (`@KafkaListener(topics = "order-events", groupId = "${spring.kafka.consumer.group-id}")` nhận chuỗi, gọi `IdempotentEventProcessor` với `OrderEventHandler`).
- [X] T041 [US2] Chạy `.\mvnw.cmd -pl payment-service -am test`: T033–T035, T037 xanh, test thư viện xanh. Ghi số test. Kiểm FR-031: tìm `@RestController` và `@Controller` trong `payment-service/src/main` (ví dụ `grep -rnE "@(Rest)?Controller" payment-service/src/main`): **phải không có kết quả**.
  - Kết quả (2026-12-09): `-pl payment-service -am clean test`: BUILD SUCCESS, 1 phút 09 giây. event-consumer-common 18 test (`IdempotentEventProcessorTest` 14, `ConsumerErrorHandlersTest` 4), 0 lỗi. payment-service 66 test (`CodPaymentRulesTest` 52, `OrderEventsConsumerTest` 6, `PaymentConcurrencyTest` 2, `SchemaMigrationTest` 6), 0 lỗi. Thông điệp hợp lệ sau thông điệp hỏng được xử lý sau 225–242 ms. `grep -rnE "@(Rest)?Controller" payment-service/src/main`: không có kết quả (FR-031).

**Điểm commit gợi ý (Phase 3):** `feat(010): payment-service nhận order-events, tạo và cập nhật thanh toán đơn COD (Phase 3, US2)`

---

## Phase 4: Hoàn thiện (smoke, dọn dữ liệu, đột biến, tài liệu, converge)

- [ ] T042 [P] Tạo `scripts/smoke-010.ps1` theo mẫu `scripts/smoke-008.ps1` (UTF-8 có BOM, CRLF; khách thử `smoke*@example.com` có hậu tố ngẫu nhiên, mật khẩu không in ra), các bước K0–K6 của [quickstart.md](quickstart.md) mục 5: K0 kiểm `payment_db.payments` và topic `order-events` tồn tại, và payment-service có mặt và `UP` trên Eureka (`http://localhost:8761/eureka/apps/PAYMENT-SERVICE`, FR-030) (thiếu điều nào thì thoát 2); K1 đơn A đi hết vòng đời; K2 đơn B khách hủy; K3 outbox `SENT` trong 10 giây; K4 thứ tự sự kiện theo khóa trên `order-events` (`kafka-console-consumer.sh` trong container, `--property print.key=true --timeout-ms 10000`); K5 `payments` của A `PAID` (`paid_at`, `amount` = tổng tiền), B `CANCELLED`, trong 10 giây; K6 phát lại `OrderCreated` của A bằng `kafka-console-producer.sh` (`parse.key=true`) → vẫn 1 bản ghi, 1 dòng `processed_events`. Mỗi bước in ĐẠT/TRƯỢT; mã thoát 0/1/2; cuối script **in** câu SQL xóa đơn của khách thử, **không tự chạy**. Script không dừng hạ tầng, không xóa topic.
- [ ] T043 [P] Sửa `scripts/clean-test-data.ps1` thêm `payment_db` (research D142): lấy danh sách mã tài khoản thử **trước** khi xóa ở `identity_db`; xem thử in số `payments` sẽ xóa (theo `customer_id` thuộc danh sách) và liệt kê **nghi vấn** các `payments` có `customer_id` không còn trong `identity_db.users` (không xóa); `-Apply`: sao lưu `payment_db` (`pg_dump -Fc` vào `data/backup/`, kiểm như hai database kia) rồi xóa trong một giao dịch, `DELETE` có điều kiện theo danh sách mã cụ thể; không đụng `processed_events`, không đụng `order_db`. Cập nhật phần `.DESCRIPTION`.
- [ ] T044 Chạy `scripts/clean-test-data.ps1` ở chế độ **xem thử** (không `-Apply`) để kiểm script đọc được `payment_db`; ghi số liệu in ra. `-Apply`: **hỏi sinh viên trước khi chạy**.
- [ ] T045 **Lần chạy đầu với dữ liệu outbox cũ** ([quickstart.md](quickstart.md) mục 3, research D142). **Hỏi sinh viên trước khi chạy** (phát 110 dòng cũ lên topic dev, tạo bản ghi trong `payment_db` dev; cần dừng order-service đang chạy bản cũ). Đếm trước bằng hai câu SQL của mục 3; chạy order-service và payment-service bản 010 (từ máy host, `-Duser.timezone=UTC`); chờ khoảng 15 giây; đếm sau. Kỳ vọng: mọi dòng outbox `SENT`; `payments` = số đơn COD, `PAID` = số đơn `COMPLETED`, `CANCELLED` = số đơn `CANCELLED`, còn lại `PENDING` (theo số ngày 2026-12-09: 46 = 10 + 15 + 21); Kafka UI: 110 thông điệp, nhóm `payment-service` độ trễ 0. Ghi số liệu vào `specs/010-kafka-thanh-toan-nen/ket-qua.md`.
  - Kết quả:
- [ ] T046 **ĐỘT BIẾN M1** (nhận trùng không xử lý hai lần). Tệp `<lib>/ProcessedEventStore.java`: `tryMarkProcessed` luôn trả `true` (bỏ kiểm trùng). Test phải đỏ: `IdempotentEventProcessorTest` (bộ xử lý thử đếm > 1). Theo đúng quy tắc "Kiểm đột biến" ở đầu tệp: sửa đúng một chỗ, test phải đỏ, hoàn nguyên bằng sửa ngược (không `git checkout`, `git restore`, `git stash`), mã băm (bỏ CR) trước, lúc đột biến và sau (trước = sau), chạy lại xanh, ca sống sót thì thêm test.
  - Kết quả:
- [ ] T047 **ĐỘT BIẾN M2** (nhận trùng không xử lý hai lần). Tệp `<lib>/ProcessedEventStore.java`: đổi `Propagation.MANDATORY` thành `Propagation.REQUIRES_NEW` (ghi `processed_events` ngoài giao dịch nghiệp vụ). Test phải đỏ: `IdempotentEventProcessorTest` (ca bộ xử lý lỗi lần đầu: `processed_events` còn 1 dòng sau rollback, lần giao lại bị coi là trùng, bảng hiệu ứng 0 dòng). Cùng quy tắc như T046.
  - Kết quả:
- [ ] T048 **ĐỘT BIẾN M3** (Kafka tạm lỗi thì sự kiện không mất). Tệp `<omain>/outbox/OutboxRelay.java`: đánh `SENT` ngay sau khi gọi `send`, không chờ kết quả. Test phải đỏ: `OutboxPublisherKafkaDownTest` (dòng thành `SENT` khi Kafka đang `pause`; sau `unpause` thông điệp không có trên topic). Cùng quy tắc như T046.
  - Kết quả:
- [ ] T049 **ĐỘT BIẾN M4** (Kafka tạm lỗi thì sự kiện không mất). Tệp `<omain>/outbox/SendFailureClassifier.java`: trả `MESSAGE` cho mọi lỗi (coi `RetriableException` là lỗi của thông điệp). Test phải đỏ: `OutboxPublisherKafkaDownTest` (sau 12 lượt khi Kafka `pause`, dòng `FAILED`, `retry_count` > 0) và `SendFailureClassifierTest`. Cùng quy tắc như T046.
  - Kết quả:
- [ ] T050 Cập nhật `docs/phien-ban-cong-nghe.md` mục 11 bằng cây phụ thuộc **thật**: `.\mvnw.cmd -pl event-consumer-common dependency:tree`, `-pl order-service`, `-pl payment-service`; ghi số dòng từng cây, phiên bản `spring-kafka`, `kafka-clients`, `testcontainers-kafka` thực sự được nạp (đối chiếu với bảng đã ghi ở bước plan, lệch thì sửa và ghi lý do); xác nhận cây **không có** `spring-kafka-test`, `kafka-server`, `spring-boot-starter-security`, `spring-webflux`; ghi rằng tương thích client 4.2.2 với broker 4.3.1 đã được kiểm bằng test T023–T027, T035 và smoke.
- [ ] T051 Chạy smoke chế độ **máy host** ([quickstart.md](quickstart.md) mục 5). **Hỏi sinh viên trước** khi dựng hạ tầng, dừng container service cũ hay khởi động lại service. Chạy `scripts/smoke-010.ps1`; kiểm Kafka UI (FR-011: topic, khóa, JSON, nhóm `payment-service` độ trễ 0, topic DLT rỗng); kiểm tay nhật ký order-service (FR-009: dòng `INFO` của lượt có việc ghi số đã phát, số lỗi tạm thời, số lỗi thông điệp; lượt rỗng không ghi). Ghi kết quả từng bước vào `specs/010-kafka-thanh-toan-nen/ket-qua.md`.
  - Kết quả:
- [ ] T052 Kiểm tay **Kafka ngừng** (SC-002) và **order-service khởi động khi Kafka tắt** (FR-008), theo [quickstart.md](quickstart.md) mục 5. **Hỏi sinh viên trước khi chạy** `docker compose stop kafka` (làm ngừng hạ tầng dùng chung) và trước khi dừng/khởi động lại order-service. Ghi: thời gian khởi động, mã phản hồi và thời gian đặt hàng khi Kafka tắt, `retry_count` (phải 0), thời gian từ khi Kafka healthy tới khi mọi dòng `SENT` (≤ 30 giây), số partition của `order-events` (phải 3). Bật lại Kafka sau khi xong. Ghi vào `ket-qua.md`.
  - Kết quả:
- [ ] T053 [P] Viết `specs/010-kafka-thanh-toan-nen/giai-thich-kiem-thu.md`, **một trang**: số liệu test từng module; bảng truy vết FR-001–FR-041 và SC-001–SC-011 tới lớp test, bước smoke hoặc kiểm tay; bảng đột biến M1–M4 (test đỏ, số trượt, ba mã băm) lấy từ T046–T049.
- [ ] T054 Chạy toàn bộ `.\mvnw.cmd test` (mọi module, gồm `event-consumer-common`, `payment-service`). Ghi số test từng module, 0 lỗi. Kiểm frontend không đổi (SC-009): `git --no-optional-locks diff --ignore-cr-at-eol --stat -- frontend` phải **rỗng** (không dùng `git status`). Đối chiếu SC-001 đến SC-011 với test và smoke, ghi bảng ngắn ở dòng Kết quả.
  - Kết quả:
- [ ] T055 **Dựng lại image mọi service và smoke Docker một lần**. **Hỏi sinh viên trước khi chạy** (dựng image, dừng service host, `docker compose --profile gateway up -d`). Chạy `docker compose --profile gateway build` cho **cả sáu** service có Dockerfile (`discovery-server`, `api-gateway`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`) để chắc các Dockerfile cũ không hỏng sau T009; ghi kết quả build từng image. Rồi `docker compose --profile gateway up -d`, chờ healthy, chạy `scripts/smoke-010.ps1` một lần nữa (chế độ container: Kafka qua `kafka:19092`, cổng 8090/8091 không publish). Ghi vào `ket-qua.md`.
  - Kết quả:
- [ ] T056 Viết `specs/010-kafka-thanh-toan-nen/ket-qua.md` hoàn chỉnh (tư liệu cho Chương 4, 5): ngày, lệnh, kết quả T044, T045, T051, T052, T055; và mục **Hạn chế đã biết**:
  - **mỗi lượt quét chỉ phát một sự kiện của một đơn** (giữ thứ tự, research D132): đơn có nhiều sự kiện tồn đọng cần nhiều lượt, mỗi lượt 1 giây;
  - **dữ liệu thanh toán của đơn thử còn lại sau khi dọn**: `clean-test-data.ps1` không dọn `order_db`; `payments` của khách thử đã bị xóa trước đó (ví dụ khách id 321) chỉ được liệt kê là nghi vấn, không xóa; `processed_events` không bị dọn;
  - **thứ tự có thể gãy khi phát tay** (phát lại bằng `kafka-console-producer`, hay sửa tay dòng `FAILED` khi các dòng sau đã được sửa khác đi): bên nhận đã có quy tắc C2 để kết quả cuối vẫn đúng với đơn COD, nhưng thứ tự thông điệp trên topic không còn bảo đảm;
  - truy vấn chọn dòng quét bảng `outbox_events` mỗi lượt, không có chỉ mục riêng (D144);
  - dòng `FAILED` chỉ sửa được bằng SQL tay (C4), không có công cụ phát lại; topic DLT không có công cụ phát lại.
- [ ] T057 [P] Cập nhật `docs/tien-do-thiet-ke-csdl.md` (CLAUDE.md bắt buộc khi xong tính năng): mục mới "20. Tính năng 010-kafka-thanh-toan-nen" gồm đã xong gì và số test; quyết định mới (thư viện `event-consumer-common` không phải service, topic 3 partition và DLT, cổng 8090/8091, phân loại lỗi theo `RetriableException`, mỗi lượt một sự kiện mỗi đơn, `paid_at` theo `occurredAt`, C1–C5); hạn chế (như T056); việc để lại cho 011 (VNPay, `payment-events`, order-service dùng thư viện để nhận) và ghi chú UC15 1a cho báo cáo (spec.md mục "Ghi chú cho báo cáo").
- [ ] T058 Gọi skill `speckit-converge` **bằng công cụ Skill** (quy trình gọn: **một vòng**), rồi báo cáo nêu rõ **đã gọi hay chưa** và kết quả. Nếu converge thêm task thì liệt kê, **không** tự implement khi sinh viên chưa yêu cầu.
  - Kết quả:
- [ ] T059 **⏸ DỪNG CUỐI**: báo sinh viên: số test từng module, bảng đột biến M1–M4, kết quả smoke host và Docker, kiểm tay Kafka ngừng, lần chạy đầu với dữ liệu cũ, kết quả converge (đã gọi hay chưa), hạn chế, tệp đã đổi, chỗ lệch plan.

**Điểm commit gợi ý (Phase 4):** `docs(010): smoke, dọn dữ liệu payment_db, đột biến, phiên bản, giải thích kiểm thử, kết quả và tiến độ (Phase 4)`

---

## Dependencies & Execution Order

- **Phase 1 (Nền)** → **⏸ T012** → **Phase 2 (US1)** → **Phase 3 (US2)** → **Phase 4**.
- Trong Phase 1: T001 trước mọi task khác; T002–T005, T007, T008 song song; T006 sau T003–T005; T009, T010 sau T001; T011 sau tất cả.
- Trong Phase 2: thư viện (T013–T018) trước bộ phát (T019–T032) chỉ vì thứ tự đọc; hai nhóm độc lập về mã. T013, T014 trước T015–T017. T019–T021 trước T022–T027; T022–T027 trước T028–T031.
- Phase 3 cần thư viện (T015–T017) và cấu trúc Phase 1; **không** cần bộ phát của order-service (test gửi thông điệp thẳng lên Kafka). T033–T035 trước T036–T040.
- Phase 4: T042, T043 song song; T045 cần Phase 2 và 3; T046–T049 tuần tự, không song song; T050, T053, T057 song song sau T049; T051, T052 sau T042; T055 sau T051; T056 sau T055; T058 sau mọi task khác trừ T059.

### Parallel Opportunities

- Phase 1: T002, T003, T004, T005, T007, T008 (khác tệp).
- Phase 2: T013 ‖ T014; T022 ‖ T023 ‖ T024 ‖ T025 ‖ T026 ‖ T027 (mỗi test một tệp).
- Phase 3: T033 ‖ T034 ‖ T035.
- Phase 4: T042 ‖ T043; T050 ‖ T053 ‖ T057.

## Implementation Strategy

- **MVP = Phase 1 + Phase 2 (US1)**: sự kiện đơn lên Kafka tin cậy và khung chống trùng; có thể dừng ở đây mà vẫn có hạ tầng sự kiện chạy được cho 011 và 015.
- **Tăng dần**: Phase 3 (US2) thêm bên nhận thật đầu tiên; Phase 4 khép lại bằng smoke, đột biến, tài liệu.
- Mỗi Phase có điểm commit gợi ý; hết token giữa chừng thì phần đã commit vẫn chạy được. **Không** cắt kiểm thử hay đột biến.
- **59 task**, dưới ngưỡng khoảng 80 của `docs/cat-giam-pham-vi.md` mục 6A → giữ một `tasks.md`, không đề xuất tách.
