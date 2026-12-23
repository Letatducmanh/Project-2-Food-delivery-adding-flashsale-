# Implementation Plan: Giữ suất Flash Sale nguyên tử và phát sự kiện FlashSaleReserved

**Branch**: `014-fs-giu-suat` | **Date**: 2026-12-23 | **Spec**: [spec.md](spec.md)

**Input**: Đặc tả `specs/014-fs-giu-suat/spec.md` (đã clarify; sinh viên đã duyệt A11, A12, A13).

## Summary

014 thêm vào `flashsale-service` đường **mua** (UC16, phần service): `POST /reservations` giữ nguyên tử số suất của một món trong phiên đang mở, rồi ghi lượt giữ và sự kiện `FlashSaleReserved` trong **một** giao dịch PostgreSQL; bộ phát outbox đẩy mọi dòng `PENDING` (kể cả `FlashSaleSessionStarted` tích từ 013) lên topic `flashsale-events`.

Cách làm, theo thứ tự trên đường nóng ([research.md](research.md)):

1. Gateway: route riêng `flashsale-service-purchase` (2 yêu cầu/giây, dồn 5, theo khách), luật vai trò `CUSTOMER` (D205, D217).
2. Service: Bulkhead 20 lượt đồng thời, không chờ, quá thì `503` (D218); kiểm dữ liệu vào theo mẫu `PlaceOrderValidator` của 008 (D206).
3. **Một** script Lua `RESERVE` kiểm khung giờ, trạng thái, hạn mức, "đã mua", đủ suất rồi trừ kho và thêm khách vào `fs:buyers` (D207, D208).
4. Một giao dịch JDBC: `UPDATE flash_sale_items … FROM flash_sale_sessions WHERE s.status='ACTIVE' … RETURNING` (tăng `sold_quantity`, đòi phiên `ACTIVE`, lấy dữ liệu cho sự kiện, khóa dòng làm hàng rào), `INSERT` lượt giữ, `INSERT` outbox (D209, D213).
5. Lỗi sau khi đã trừ kho Redis: **đọc lại** lượt giữ qua hàng rào khóa dòng; có thì thành công, chắc chắn không có thì chạy script `ROLLBACK` nguyên tử, không đọc được thì không hoàn tác (D210, D211).
6. Bộ phát outbox **sao mẫu** từ order-service (D215); topic `flashsale-events` 3 partition; Compose thêm Kafka.

Không có migration (`V1` đã đủ bảng, ràng buộc và chỉ mục; D216 là điều kiện duy nhất có thể đổi điều này và cần sinh viên duyệt trước). Không sửa 013 (script nạp, khóa Redis, đường công khai).

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4 (không đổi).

**Primary Dependencies**: thêm `spring-boot-starter-kafka` (BOM 4.1.2 ⇒ spring-kafka 4.1.2, kafka-clients 4.2.2) và, test, `testcontainers-kafka` 2.0.5 (D220). Đã có: `spring-boot-starter-data-redis` (Lettuce 7.5.2), `resilience4j-bulkhead` 2.3.0, `spring-boot-starter-jdbc` (qua JPA/Flyway), Testcontainers PostgreSQL và Redis. Gateway: không thêm gì.

**Storage**: PostgreSQL 16 `flashsale_db` (V1 đủ, không V2), Redis 8 (khóa của 013 + `fs:buyers` do 014 tạo), Kafka (topic `flashsale-events`).

**Testing**: JUnit 5, AssertJ, MockMvc; Testcontainers PostgreSQL 16, Redis 8, Kafka `apache/kafka:4.3.1`; `MutableClock`; hai bản `ReserveService` trong một JVM cho "hai instance"; chèn lỗi bằng trigger cơ sở dữ liệu và `pause`/`unpause` container (D221).

**Target Platform**: Linux container (Docker Compose); chạy từ IDE Windows với `-Duser.timezone=UTC`.

**Project Type**: web-service (microservices); sửa module `flashsale-service` và cấu hình `api-gateway`.

**Performance Goals**: không có chỉ tiêu thời gian đáp ứng (SC-007 đã bỏ). Mục tiêu đúng đắn: 100+ luồng tranh một món, không bán vượt, kho không âm, tối đa một lượt mỗi khách (SC-001, SC-002).

**Constraints**: một lần gọi Redis cho mỗi lần thử mua; mọi từ chối không đổi Redis; không gọi service khác trên đường mua (FR-112); không dữ liệu cá nhân trong nhật ký (FR-117, chỉ mã số); Kafka ngừng thì mua vẫn chạy (FR-305).

**Scale/Scope**: một Flash Sale demo: 1.000 người, 100 suất (load test ở spec sau; 014 kiểm bằng 100–200 luồng).

## Constitution Check

*Cổng: qua trước Phase 0; kiểm lại sau Phase 1.* Nguồn: `.specify/memory/constitution.md` (6 nguyên tắc).

| # | Nguyên tắc | Kết quả | Căn cứ |
|---|---|---|---|
| I | Ranh giới service và dữ liệu riêng | Đạt | Chỉ đọc/ghi `flashsale_db` và Redis của chính service; không đọc database khác; không khóa ngoại liên database; không gọi restaurant-service, identity-service trên đường mua (FR-112, D213) |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | Thay đổi trạng thái liên service (có lượt giữ) đi qua Transactional Outbox + Kafka (D213, D215); không HTTP client nào được thêm; phía nhận (Idempotent Consumer) thuộc 015, hợp đồng đã ghi điều kiện bên nhận (D214) |
| III | Xác thực tập trung tại Gateway | Đạt | Service đọc `X-User-Id`, `X-User-Roles`; không giải mã JWT; không publish cổng; không thêm đường công khai; Kafka bootstrap và các tham số đều từ biến môi trường |
| IV | Schema do Flyway | Đạt | Không migration; `ddl-auto=validate` giữ nguyên; tiền `BIGINT`, giờ `TIMESTAMPTZ`; nếu D216 buộc thêm chỉ mục thì là `V2__...`, chỉ sau khi sinh viên duyệt |
| V | Spec-Driven, có duyệt | Đạt | Plan dừng để duyệt; không viết mã ở bước này; mọi thay đổi test cũ được liệt kê dưới đây để duyệt trước (FR-405) |
| VI | Hỏi, không đoán | Đạt, có ghi chú | Không điểm nào trong `quyet-dinh-con-treo.md` bị tự chọn (3B đã chốt). Ba điểm plan đề xuất đã được sinh viên duyệt (xem "Ba điểm sinh viên đã duyệt"). Phiên bản dependency lấy từ BOM đã dùng và tài liệu 010; chạy `dependency:tree` ở implement |

**Kiểm lại sau Phase 1**: không phát sinh vi phạm; không có mục nào cần Complexity Tracking. Chỉ ghi nhận hai "bản sao" có chủ ý (bộ phát outbox lần ba; hợp đồng bên nhận), đều theo tiền lệ 011.

## Ba điểm sinh viên đã duyệt (2026-12-23)

Plan đề xuất, không thuộc `quyet-dinh-con-treo.md`; sinh viên duyệt cả ba:

1. **Phí giao không nằm trong sự kiện**; order-service ở 015 tra qua Feign (D213). Nếu muốn chụp phí lúc giữ chỗ thì 014 phải thêm cột (`V2`) hoặc đổi script nạp của 013.
2. **Lỗi không mở được giao dịch** (pool cạn) được coi là "chắc chắn không ghi" nên hoàn tác ngay, không đọc lại (D210). FR-109 đã thêm ngoại lệ này.
3. **Hikari pool** 30 kết nối cho flashsale-service, `connection-timeout` 3 giây (D218), để Bulkhead 20 có nghĩa.

Hai điều nữa là hệ quả cần biết, không phải lựa chọn: Gateway giới hạn tốc độ có sai số theo giây nguyên (D217), và `FOR SHARE` đọc lại dựa vào ngữ nghĩa khóa dòng của PostgreSQL 16 (D211, có test hai kết nối).

## Project Structure

### Documentation (this feature)

```text
specs/014-fs-giu-suat/
├── plan.md                              # tệp này
├── research.md                          # D205–D222 (+ hai rủi ro D211, D212)
├── data-model.md                        # bảng, khóa Redis, chuyển trạng thái
├── quickstart.md                        # cách kiểm chứng (chưa chạy gì)
├── contracts/
│   ├── purchase-api.md                  # POST /reservations, mã lỗi
│   ├── flashsale-reserved-event.md      # sự kiện, điều kiện bên nhận
│   ├── redis-scripts.md                 # RESERVE, ROLLBACK
│   ├── gateway-delta.md                 # route, vai trò, giới hạn tốc độ
│   └── config-delta.md                  # cấu hình, Compose, pom
├── checklists/requirements.md
└── tasks.md                             # do /speckit-tasks tạo, KHÔNG tạo ở bước này
```

### Source Code (repository root)

```text
flashsale-service/
├── pom.xml                                         # + spring-boot-starter-kafka, testcontainers-kafka (test)
├── src/main/java/vn/giaodoan/flashsale/
│   ├── reservation/                                # MỚI
│   │   ├── ReservationController.java              # POST /reservations
│   │   ├── PurchaseRequest.java, PurchaseValidator.java   # sao mẫu PlaceOrderValidator (008)
│   │   ├── ReserveService.java                     # điều phối: Bulkhead → Lua → giao dịch → đọc lại/hoàn tác; record kết quả lồng bên trong
│   │   ├── ReservationWriter.java                  # giao dịch JDBC (D209)
│   │   ├── ReservationReader.java                  # đọc lại có hàng rào (D211); P2
│   │   ├── ReservationLookup.java                  # tra lượt giữ của khách (FR-115); P1
│   │   └── ReservationReservedEvent.java           # dựng payload FlashSaleReserved
│   ├── redis/FlashSaleScripts.java                 # + RESERVE, ROLLBACK (DefaultRedisScript)
│   ├── config/FlashSaleProperties.java             # + Purchase
│   ├── config/PurchaseBulkheadConfig.java          # MỚI
│   ├── config/KafkaTopicConfig.java, OutboxProperties.java   # MỚI (sao mẫu order-service)
│   ├── config/KafkaProducerConfig.java             # MỚI: ProducerListener không in nội dung (D215)
│   ├── outbox/ OutboxRelay, OutboxRelayRepository, OutboxPublisher, SendFailureClassifier  # MỚI, sao mẫu, trừ nhật ký (D215)
│   ├── outbox/OutboxEvent.java, FlashSaleEventWriter.java # + aggregate FlashSaleReservation
│   ├── security/RoleInterceptor.java               # + luật /reservations
│   └── web/ErrorCode.java                          # + 8 mã
├── src/main/resources/{application.yml}            # + purchase, outbox.publisher, spring.kafka, hikari
├── src/test/...                                    # xem "Kế hoạch test" và các Phase
└── src/test/resources/application-test.yml         # + kafka.admin.auto-create=false, outbox.publisher.enabled=false
api-gateway/
├── src/main/resources/application.yml              # + route flashsale-service-purchase, luật vai trò
└── src/test/java/.../security/FlashSaleRoutesTest.java, ratelimit/ (test mới)
docker-compose.yml                                  # flashsale-service: + kafka, biến; api-gateway: + 2 biến
scripts/smoke-014.ps1                               # MỚI (viết ở implement; chưa chạy khi chưa hỏi)
docs/phien-ban-cong-nghe.md                         # + mục 14 (ở bước implement)
```

**Structure Decision**: thêm gói `reservation` cho nghiệp vụ mua và gói `outbox` cho bộ phát (đã có `outbox` của 013 chứa `OutboxEvent`; bộ phát cùng gói như order-service). Không module Maven mới, không Dockerfile mới (`BuildWiringTest.DOCKERFILE_MODULES` không đổi).

## Test cũ phải đổi (FR-405, điều kiện 6): **sinh viên đã duyệt (2026-12-23); sửa ở bước implement**

Nguyên tắc: chỉ đổi khẳng định mà 014 cố ý làm sai; đổi theo hướng **mạnh hơn hoặc ngang** (khẳng định điều ngược lại, không xóa). Số dòng là của cây làm việc hiện tại.

### BuildWiringTest — `flashsale-service/src/test/java/vn/giaodoan/flashsale/build/BuildWiringTest.java`

| # | Test, dòng | Khẳng định cũ | Khẳng định mới | Lý do |
|---|---|---|---|---|
| 1 | `composeServiceFollowsD188`, dòng 81 | `assertThat(block).as("013 không phụ thuộc Kafka").doesNotContainIgnoringCase("kafka");` | `assertThat(block).as("014 phụ thuộc Kafka").contains("kafka:").contains("KAFKA_BOOTSTRAP_SERVERS: kafka:19092");` (block đã bỏ chú thích) | Compose thêm `depends_on: kafka` và biến (D219). Các khẳng định khác của test này (profile, không `ports:`, dockerfile, postgres/redis/discovery, healthcheck, 5 biến) **giữ nguyên** |
| 2 | `modulePomHasNoKafka`, dòng 89–92 | `assertThat(read("flashsale-service/pom.xml")).doesNotContainIgnoringCase("kafka");` | đổi tên `modulePomDeclaresKafkaStarterAndTestcontainers`; `assertThat(pom).contains("spring-boot-starter-kafka").contains("testcontainers-kafka");` và `assertThat(pom).doesNotContain("<artifactId>kafka-clients</artifactId>")` (không ghim phiên bản ngoài BOM, D220) | pom có Kafka |
| 3 | `kafkaClassesAreNotOnTheClasspath`, dòng 94–98 | `assertThatThrownBy(() -> Class.forName("org.springframework.kafka.core.KafkaTemplate")).isInstanceOf(ClassNotFoundException.class);` | đổi tên `kafkaTemplateIsOnTheClasspath`; `assertThatCode(() -> Class.forName("org.springframework.kafka.core.KafkaTemplate")).doesNotThrowAnyException();` (đổi import `assertThatThrownBy` → `assertThatCode`, nếu không còn chỗ dùng khác: dòng 4 là import duy nhất) | lớp Kafka có trên classpath |
| 4 | Javadoc dòng 22–23 | "(không publish cổng, không phụ thuộc Kafka)", "(c) pom … không nhắc tới Kafka; (d) lớp Kafka không có trên classpath (013 chỉ ghi outbox, FR-401)" | cập nhật chữ cho khớp (chỉ chú thích, không phải khẳng định) | tránh chú thích sai |

Thứ tự route của Gateway (D217) được chứng minh bằng hành vi ở `PurchaseRateLimitTest`, không thêm test đọc tệp vào `BuildWiringTest`.

### ErrorEnvelopeTest — `flashsale-service/src/test/java/vn/giaodoan/flashsale/web/ErrorEnvelopeTest.java`

| # | Test, dòng | Khẳng định cũ | Khẳng định mới | Lý do |
|---|---|---|---|---|
| 5 | `errorCodesAreExactlyThoseOfTheContract`, dòng 322–331 (tập ở dòng 323–326) | tập hợp 15 mã: `VALIDATION_ERROR, UNAUTHENTICATED, FORBIDDEN, SESSION_NOT_FOUND, ITEM_NOT_FOUND, DISH_NOT_FOUND, NOT_FOUND, METHOD_NOT_ALLOWED, SESSION_OVERLAP, SESSION_NOT_SCHEDULED, VERSION_CONFLICT, ITEM_ALREADY_REGISTERED, ITEM_ALREADY_REVIEWED, RESTAURANT_SERVICE_UNAVAILABLE, INTERNAL_ERROR` | tập hợp 23 mã: 15 mã cũ **cộng** `SESSION_NOT_STARTED, SESSION_ENDED, ITEM_WITHDRAWN, LIMIT_EXCEEDED, ALREADY_RESERVED, SOLD_OUT, PURCHASE_BUSY, RESERVATION_UNAVAILABLE`; vẫn `isEqualTo` (khớp **đúng** hợp đồng, không chỉ chứa) | 8 mã mới của [contracts/purchase-api.md](contracts/purchase-api.md) mục 4 |
| 6 | Javadoc dòng 46–48 và chú thích dòng 320 ("contracts/common.md mục 3") | trỏ hợp đồng 013 | trỏ thêm `specs/014-fs-giu-suat/contracts/purchase-api.md` mục 4 | chú thích |

### Không đổi khẳng định, chỉ **thêm** hoặc đổi cấu hình (liệt kê để duyệt)

| Tệp | Thay đổi | Vì sao không phải đổi khẳng định |
|---|---|---|
| `src/test/resources/application-test.yml` | thêm `spring.kafka.admin.auto-create: false` và `app.outbox.publisher.enabled: false` (như order-service) | tệp cấu hình, không phải khẳng định; **nếu thiếu**, `FullFlowTest` dòng 102 (`status = PENDING`) và mọi test đếm dòng `PENDING` sẽ chạy cùng bộ phát và đỏ, và mọi ngữ cảnh Spring cố nối Kafka. Test của bộ phát tự bật lại bằng `@TestPropertySource` |
| `FlashSalePropertiesTest` | thêm test cho nhóm `purchase` (mặc định H = 5 phút, 20, 0, đọc lại; giá trị sai không khởi động; đổi bằng biến môi trường) | các khẳng định hiện có ở `FlashSalePropertiesTest` chỉ đọc `lifecycle`, `publicView`, `paging`: thêm trường không làm chúng sai |
| `RoleInterceptorTest` | thêm ca `/reservations` (CUSTOMER qua; thiếu vai trò 403; thiếu `X-User-Id` 401) và đường mẫu `@RequestMapping` mới trong controller thăm dò | các ca `/admin`, `/merchant`, `/sessions` không đổi |
| `FullFlowTest`, `OutboxSameTransactionTest`, `OpenVersusAdminEditTest`, `CloseThresholdTest` | **không đổi** | chúng đếm dòng outbox của *vòng đời phiên* (aggregate `FlashSaleSession`); 014 chỉ thêm dòng khi **mua**, và bộ phát tắt ở profile test |
| `LuaScriptsTest` (013) | không đổi | script 013 giữ nguyên; script 014 có lớp test riêng |
| Gateway `FlashSaleRoutesTest` | **thêm** ca cho `/api/flashsale-service/reservations` (vai trò, 401/403, route, không thuộc public-paths); các ca cũ không đổi | |
| Gateway `application-test.yml` | kiểm lại: nó **thay cả** danh sách `public-paths` (đã biết ở 013). Thêm route và luật vai trò vào `application.yml` chính là đủ cho test dùng cấu hình chính; nếu test dùng bản riêng thì thêm luật tương ứng. Việc này đọc lại ở implement, ghi vào tasks | |

Không đổi test của các service khác.

## Các Phase (mỗi Phase commit riêng, kiểm được riêng)

[tasks.md](tasks.md) có **93 task** (013 có 94 task). Sinh viên quyết **không tách spec**; vượt 95 task thì dừng và hỏi. Theo mục 6 điều 3, implement dừng sau **mỗi** Phase: T043 (P1), T067 (P2, chờ sinh viên commit P2 rồi mới làm P3) và T093 (cuối). Claude chạy các task đột biến theo quy trình sáu bước, trừ **L6, R1, S2, S5** ([SV]) sinh viên tự chạy.

### P1: Đường mua chạy được, chưa cần Kafka (US1 trừ kịch bản 11 và 12; FR-101..108, 110..116, 130, 131, 201)

Nội dung: gói `reservation` (controller, request, validator, `ReserveService` nhánh vui và nhánh từ chối), script `RESERVE` và `ROLLBACK` (dùng lại `FlashSaleKeys.buyers` của 013), giao dịch `ReservationWriter` (D209), ghi dòng outbox `FlashSaleReserved`, 8 mã lỗi, `RoleInterceptor`, nhóm `purchase` trong `FlashSaleProperties`, route và luật vai trò của Gateway (chưa chặn tốc độ thật sự cần Redis Gateway: có sẵn), hoàn tác khi giao dịch từ chối ở bước 1 (D209) hoặc không mở được giao dịch, tra lượt giữ của khách cho FR-115. Mọi lỗi cơ sở dữ liệu khác tạm trả `503` và **không** hoàn tác (an toàn trước bán vượt); P2 thay bằng đọc lại.

Test: `ReserveScriptTest`, `RollbackScriptTest` (Redis 8 thật, từng nhánh và ca biên); `PurchaseValidatorTest` (bảng); `ReservationWriterTest`, `FlashSaleReservedPayloadTest`; `ReserveServiceTest` và `ReserveServiceRollbackTest` (PostgreSQL + Redis, đồng hồ giả: thành công, từng mã từ chối, không đổi Redis và cơ sở dữ liệu sau từ chối, về đúng như trước sau hoàn tác); `ReservationControllerTest` (MockMvc: 201, 400, 401, 403, 404, 409 ×6, 405, 415); `ReservationPathVariantsTest` (socket thô tới cổng thật); `PurchaseLogLeakTest`; `RoleInterceptorTest` thêm; `ErrorEnvelopeTest` đổi (khẳng định 5); `FlashSalePropertiesTest` thêm; Gateway: `FlashSaleRoutesTest` thêm, `PurchaseRateLimitTest` mới (2/giây, dồn 5, theo khách, bucket tách khỏi route chung, 429 và yêu cầu không tới service), `PurchasePathVariantsTest` mới (có biến dạng nào tới đường mua ngoài mức chặt thì DỪNG và hỏi).

Đột biến (lõi): L1–L7 (Lua), R1, R2, S4, S6, S7, S8, S9, S10.

**43 task** (15 task đột biến), test chạy **~60–90 giây** (đa phần dùng lại ngữ cảnh Spring và container chung của 013).

Xong khi: US1 kịch bản 1–10 và 13–18 xanh (**P1 không đòi kịch bản 11 và 12**: hai kịch bản này cần `ReservationReader` nên thuộc P2); mua thành công mà **không có Kafka** (SC-007); dòng outbox ghi đúng một dòng mỗi lượt giữ; SC-006 (giới hạn tốc độ của đường mua) xanh; chỉ chạy `.\mvnw.cmd -pl flashsale-service test` và `-pl api-gateway test`. Commit: `feat(014): giữ suất Flash Sale nguyên tử (UC16), route mua của Gateway (P1)`.

### P2: Đúng khi lỗi và khi đông (US2, kịch bản US1-11 và US1-12; FR-109, 117, 202, 203, 204; rủi ro D211, D212)

Nội dung: `ReservationReader` (đọc lại có hàng rào, `lock_timeout`), nhánh PRESENT / ABSENT / UNKNOWN của D210, ngoại lệ Redis và cảnh báo FR-117, Bulkhead (`PurchaseBulkheadConfig`) và `503 PURCHASE_BUSY`, `hikari` pool, cảnh báo "ALREADY không có lượt giữ".

Test: `ReadBackFenceTest` (hai kết nối thật: giữ giao dịch chưa commit → UNKNOWN; commit → PRESENT; rollback → ABSENT); `ReserveFaultInjectionTest` (trigger làm hỏng bước 3: hoàn tác đúng, kho về như cũ; commit thành công mà phản hồi mất → PRESENT, không hoàn tác; không đọc được → không hoàn tác, `503`, có cảnh báo); `PurchaseRedisDownTest` (Redis `pause` → `503`, cơ sở dữ liệu không đổi; Redis trở lại → mua được); `PurchaseBulkheadTest` (C6); `LettuceReplayCharacterizationTest` (D212, relay TCP JDK); **kiểm đồng thời C1–C5, C7** (D221): 100–200 luồng, 20 lần mỗi kịch bản, 6 bất biến của FR-204; hai bản service (C4).

Đột biến (lõi): L8, S1, S2, S3, S5, B1, B2.

**24 task** (5 task đột biến). **Thời gian test đồng thời**: C1 5 s, C2 10 s, C3 5 s, C4 12 s, C5 15 s, C6 3 s, C7 5 s ⇒ **~55 giây** trên máy phát triển cho cả bộ, cộng khởi động container dùng chung (~20–30 s, một lần). Đặt nhãn JUnit `@Tag("concurrency")` để chạy riêng; **chưa đo, cần đo ở implement** và ghi vào `tinh-nang-014-ket-qua.md`. Bulkhead của các test này đặt ≥ 500 (đủ lớn), trừ `PurchaseBulkheadTest`. C1–C7 đặt `readback.lock-timeout` 30 giây để không chập chờn; chỉ `ReadBackFenceTest` dùng giá trị ngắn.

Xong khi: US1-11, US1-12 và US2 xanh; SC-001 đến SC-005 đạt; 7 đột biến đỏ đúng test mong đợi (L8 phải làm đỏ cả C1, C2 và C4, không thì dừng và báo sinh viên); hạn chế của D211 và D212 đã ghi. Commit: `feat(014): đọc lại có hàng rào, hoàn tác nguyên tử, Bulkhead và kiểm đồng thời (P2)`. **Dừng ở T067, chờ sinh viên commit P2.**

### P3: Phát sự kiện lên Kafka, hoàn thiện (US3, FR-301..308, 401..405, SC-007 đến SC-010)

Nội dung: `pom.xml` (Kafka, Testcontainers Kafka), sao mẫu 6 lớp bộ phát (gồm `KafkaTopicConfig`, `OutboxProperties`), `KafkaProducerConfig` để nhật ký không in nội dung (D215), cấu hình `spring.kafka`/`app.outbox.publisher`, `application-test.yml`, Compose, `BuildWiringTest` (khẳng định 1–4), `OutboxKafkaIntegrationTest` (nền, sao mẫu `KafkaTestSupport`), đo truy vấn chọn lô (D216), `scripts/smoke-014.ps1`, `docs/phien-ban-cong-nghe.md` mục 14, `giai-thich-kiem-thu.md`, `tinh-nang-014-ket-qua.md`, `docs/tien-do-thiet-ke-csdl.md`.

Test: `OutboxPublisherTest`, `OutboxPublisherMessageErrorTest`, `OutboxPublisherKafkaDownTest`, `OutboxPublisherConcurrencyTest`, `OutboxPublisherStartupTest` (sao mẫu từ 010: thứ tự theo khóa, `SENT` chỉ sau ack, lỗi mất kết nối tạm thời không tăng `retry_count`, lỗi thông điệp đến `FAILED` ở 10, hai instance không phát trùng bằng `SKIP LOCKED`; thêm ca quét nhật ký không có payload); `PurchaseToKafkaTest` trên nền `OutboxKafkaIntegrationTest` (Kafka thật: mỗi lượt giữ đúng một thông điệp, khóa = mã giữ chỗ, nội dung khớp hợp đồng và **không** chứa trường ngoài hợp đồng; dòng `FlashSaleSessionStarted` cũ được phát; Kafka `pause` → mua vẫn thành công, dòng `PENDING` tích, `unpause` → phát hết đúng một lần); `BuildWiringTest` đã đổi.

Đột biến: P1, P2 (và M-tương-đương của 010 nếu bản sao khác bản gốc).

**26 task** (2 task đột biến); test bộ phát chạy **~40–60 giây** (Kafka container ~10 s, các ca `pause`/`unpause` ~10 s mỗi ca).

Xong khi: SC-007 đến SC-010 xanh; `tinh-nang-014-ket-qua.md` có số liệu đo; smoke **đã viết**, chạy **một lần ở Docker** chỉ khi sinh viên đồng ý. Commit: `feat(014): bộ phát outbox Kafka cho flashsale-service, Compose, tài liệu (P3)`.

### Tổng

| Phase | Task | Thời gian test (ước) | Có thể dừng ở đây? |
|---|---|---|---|
| P1 | 43 | ~60–90 s | Có: mua chạy được, sự kiện nằm trong outbox, chưa phát |
| P2 | 24 | ~55 s (đồng thời) + ~30 s khác | Có nhưng **không nên**: chưa có đường dọn lỗi đúng; vẫn an toàn trước bán vượt nhờ ràng buộc cơ sở dữ liệu |
| P3 | 26 | ~40–60 s | — |
| **Cộng** | **93** | cả module ~4–6 phút (013 có 432 test; thêm ~150 test) | |

## Rủi ro và hạn chế đã biết (chi tiết ở research.md)

| Mã | Rủi ro | Xử lý | Hạn chế còn lại |
|---|---|---|---|
| D211 | commit còn chạy khi đọc lại không thấy lượt giữ | hàng rào `FOR SHARE` + `lock_timeout`; UNKNOWN thì không hoàn tác | quá `lock_timeout` thì rò suất tạm (A10) |
| D212 | Lettuce gửi lại Lua sau nối lại | script bất biến theo `fs:buyers`; test đặc trưng với relay TCP | một suất có thể kẹt (A10); `ROLLBACK` gửi lại sau khi khách mua lại xóa nhầm lượt mới trên Redis (rất hiếm, ràng buộc cơ sở dữ liệu vẫn chặn bán vượt); 015 đối soát |
| D216 | truy vấn chọn lô chậm khi bảng lớn | đo trước; dừng và hỏi nếu > 150 ms | có thể cần `V2` (chưa chắc) |
| D217 | biến dạng đường tới đường mua mà không qua mức giới hạn chặt | test từng biến dạng ở Gateway và service; **có ca lọt thì DỪNG và hỏi sinh viên** | giới hạn tốc độ có sai số theo giây nguyên |

## Complexity Tracking

Không có vi phạm hiến chương cần biện minh.
