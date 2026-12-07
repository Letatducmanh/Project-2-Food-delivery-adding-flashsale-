# Tasks: order-service – giỏ hàng, đặt hàng COD và vòng đời đơn

**Input**: tài liệu thiết kế trong `specs/008-order-service/`: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md) (D80–D97), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: Có. Test quy tắc nghiệp vụ viết **trước** mã: viết test, chạy thấy đỏ, rồi cài đặt cho xanh. Kiểm đột biến thủ công **chỉ** ở các task đánh dấu **ĐỘT BIẾN**, tức 11 điểm lõi của `docs/cat-giam-pham-vi.md` mục 6A.

**Quy trình gọn** (`docs/cat-giam-pham-vi.md` mục 6):
- Implement chạy liền nhiều Phase, **chỉ dừng hai chỗ**: sau Phase 2 (trước khi vào US1) và cuối cùng.
- Converge một vòng.
- Smoke một lần, ở chế độ chạy từ máy host.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: làm song song được (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1, US2, US3 theo spec.md

## Quy ước dùng trong task

- **Đường dẫn viết tắt**:

  | Viết tắt | Đường dẫn |
  |---|---|
  | `<main>` | `order-service/src/main/java/vn/giaodoan/order` |
  | `<test>` | `order-service/src/test/java/vn/giaodoan/order` |
  | `<rmain>` | `restaurant-service/src/main/java/vn/giaodoan/restaurant` |
  | `<rtest>` | `restaurant-service/src/test/java/vn/giaodoan/restaurant` |
  | `<gtest>` | `api-gateway/src/test/java/vn/giaodoan/gateway` |

- **Chạy test**: `.\mvnw.cmd -pl <module> test [-Dtest=...]`. Chạy từ IDE thêm `-Duser.timezone=UTC`.
- **Kiểm đột biến** (chỉ các task **ĐỘT BIẾN**):
  1. **Trước** khi sửa, lấy mã băm của từng tệp sẽ đột biến, **sau khi bỏ CR**: `tr -d '\r' < <tệp> | git hash-object --stdin` (Git Bash).
  2. Sửa tạm đúng một chỗ, lấy mã băm lúc đột biến bằng cùng lệnh.
  3. Chạy test nêu trong task: **phải đỏ**.
  4. Hoàn nguyên **bằng sửa ngược**. Không dùng `git checkout`, `git restore`, `git stash`: mã 008 chưa commit sẽ mất.
  5. Lấy mã băm sau hoàn nguyên: **phải bằng mã trước**. Chạy lại test: phải xanh.
  6. Ghi dòng "Kết quả" ngay dưới task.
  - Đột biến mà test vẫn xanh: **bổ sung test** rồi kiểm lại, không bỏ qua.
  - Không chạy song song hai đột biến.
  - Mẫu dòng Kết quả: `Kết quả (ngày): **đỏ** (<lớp test> <n> test, <m> trượt: <tên test>); đột biến: <mô tả>. Hoàn nguyên rồi chạy lại: <n> test, 0 lỗi. Mã băm (bỏ CR) <tệp>: trước <mã>, đang đột biến <mã>, sau hoàn nguyên <mã>.`
- **Git**:
  - Không commit, không `git add` khi sinh viên chưa yêu cầu.
  - Không dòng `Co-Authored-By`, không dòng "Generated with".
  - Khi được yêu cầu `git add`: chỉ thêm tệp của 008 theo tên. Không `git add -A`, không `git add .`.
  - Không đụng `.claude/settings.json`, `docs/dac-ta-use-case-chi-tiet-p4.md`, `docs/dac-ta-use-case-chi-tiet-p5.md`.
  - Mỗi Phase có một **điểm commit gợi ý**; chỉ commit khi sinh viên yêu cầu.
- **Không tự chạy** (hỏi sinh viên trước): `docker compose up`/`down -v`, dựng image, `seed-sample-data.ps1 -Apply`, `clean-test-data.ps1 -Apply`.

---

## Phase 1: Setup (module, migration, hạ tầng test)

**Mục tiêu**: module `order-service` build được; Flyway chạy V1 + V2 trên PostgreSQL thật; có đồ nghề test.

- [X] T001 Thêm `<module>order-service</module>` vào `pom.xml` gốc. Tạo `order-service/pom.xml` theo mẫu `restaurant-service/pom.xml`:
  - **dependency chính**: `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway`, `flyway-database-postgresql`, `postgresql` (runtime), `-actuator`, `-data-redis`, `spring-cloud-starter-netflix-eureka-client`, `spring-cloud-starter-openfeign`, `spring-cloud-starter-circuitbreaker-resilience4j`, `io.github.resilience4j:resilience4j-bulkhead`. **Không ghi phiên bản** (BOM, research.md D80).
  - **dependency test**: giống restaurant-service (`-webmvc-test`, `-data-jpa-test`, `-flyway-test`, `-validation-test`, `-actuator-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`).
  - **build**: khối `resources` lấy `${project.basedir}/../database/order-service/V*.sql` vào `db/migration`; surefire `-Duser.timezone=UTC`.
  - **Không** thêm `spring-boot-starter-security`, `spring-kafka`, WebClient (`spring-boot-starter-webflux`).
- [X] T002 Tạo `<main>/OrderServiceApplication.java` (`@SpringBootApplication`, `@EnableFeignClients`, `@ConfigurationPropertiesScan`) và `order-service/src/main/resources/application.yml`:
  - **Tên ứng dụng**: `spring.application.name: order-service` (Gateway định tuyến `lb://order-service`, Eureka đăng ký theo tên này).
  - **Cổng**: `server.port: 8086`, `management.server.port: 8087`, `management.health.redis.enabled: false`.
  - **Database**: datasource `${ORDER_DB_URL:jdbc:postgresql://localhost:5434/order_db}`, user `order_svc`, mật khẩu `${ORDER_DB_PASSWORD:order_dev_pwd}`. `ddl-auto: validate`, `open-in-view: false`, `hibernate.jdbc.time_zone: UTC`, Flyway bật.
  - **Redis**: `${REDIS_HOST:localhost}:${REDIS_PORT:6380}`, timeout và connect-timeout `500ms`, `repositories.enabled: false`.
  - **Eureka**: `prefer-ip-address: true`.
  - **Feign** (`spring.cloud.openfeign`): `circuitbreaker.enabled: true`, `alphanumeric-ids.enabled: true`; `client.config.restaurant-service`: `connectTimeout: 1000`, `readTimeout: 2000`.
  - **Bulkhead**: `spring.cloud.circuitbreaker.resilience4j.enableSemaphoreDefaultBulkhead: true`.
  - **Resilience4j** (`resilience4j.*.configs.default`, D81):
    - `circuitbreaker`: COUNT_BASED 10, `minimumNumberOfCalls` 5, `failureRateThreshold` 50, `slowCallDurationThreshold` 2s, `slowCallRateThreshold` 100, `waitDurationInOpenState` 10s, `permittedNumberOfCallsInHalfOpenState` 2, **`ignoreExceptions: [feign.FeignException$FeignClientException]`**.
    - `timelimiter`: `timeoutDuration` 3s.
    - `bulkhead`: `maxConcurrentCalls` 20, `maxWaitDuration` 100ms.
  - **Nghiệp vụ**: `app.order.confirm-timeout: 7m`, `app.order.code-zone: Asia/Ho_Chi_Minh`.
  - **Log**: khóa log như restaurant-service, gồm `org.hibernate.orm.jdbc.error: "OFF"` (lỗi PostgreSQL có số điện thoại, địa chỉ).
- [X] T003 [P] Tạo `order-service/Dockerfile` theo mẫu `restaurant-service/Dockerfile`:
  - COPY đủ pom của 5 module;
  - COPY `database/order-service`;
  - `mvn -pl order-service -am package -DskipTests`;
  - user `app`, `EXPOSE 8086`.
- [X] T004 [P] Sửa bốn Dockerfile cũ `discovery-server/Dockerfile`, `api-gateway/Dockerfile`, `identity-service/Dockerfile`, `restaurant-service/Dockerfile`: thêm dòng `COPY order-service/pom.xml order-service/` cạnh các dòng COPY pom khác (POM cha có module mới, research.md D96). Kiểm bằng `docker compose --profile gateway build` **chỉ khi sinh viên đồng ý**; nếu không, ghi "chưa dựng" ở dòng Kết quả.
  - **Kết quả**: đã thêm dòng COPY vào bốn Dockerfile; **chưa dựng** (chưa hỏi sinh viên, `docker compose build` để dành tới T066). Rủi ro: lỗi COPY hay build ảnh chỉ lộ ra khi dựng.
- [X] T005 [P] Sửa `docker-compose.yml`: thêm service `order-service` ở profile `gateway`.
  - **Không** publish cổng.
  - `depends_on`: postgres, redis, discovery-server (`service_healthy`).
  - Biến môi trường: `ORDER_DB_URL=jdbc:postgresql://postgres:5432/order_db`, `ORDER_DB_PASSWORD=${ORDER_DB_PASSWORD:-order_dev_pwd}`, `REDIS_HOST=redis`, `REDIS_PORT=6379`, `EUREKA_URL`.
  - Healthcheck cổng 8087.
  - Sửa chú thích đầu tệp (danh sách service, cổng quản trị không publish).
- [X] T006 [P] Tạo `database/order-service/V2__order_idempotency_and_merchant_index.sql` đúng nguyên văn data-model.md mục 3:
  - `ALTER TABLE orders ADD COLUMN idempotency_key VARCHAR(64)`;
  - `CREATE UNIQUE INDEX uq_orders_customer_idempotency ON orders (customer_id, idempotency_key) WHERE idempotency_key IS NOT NULL`;
  - `COMMENT ON COLUMN`;
  - `CREATE INDEX idx_orders_merchant_status ON orders (merchant_id, status, created_at)`.
  - **Không sửa V1.**
- [X] T007 Tạo hạ tầng test:
  - `<test>/support/OrderIntegrationTest.java`: lớp cha `@SpringBootTest` + `@AutoConfigureMockMvc`; PostgreSQL 16 và Redis 8 bằng Testcontainers, dùng chung mỗi JVM; `eureka.client.enabled=false`; `spring.cloud.discovery.client.simple.instances.restaurant-service[0].uri` trỏ tới máy chủ giả; tiện ích `asCustomer(id)` và `asMerchant(id)` gắn `X-User-Id` và `X-User-Roles`.
  - `<test>/support/FakeRestaurantServer.java`: máy chủ giả dùng `com.sun.net.httpserver.HttpServer` của JDK (D82). Nạp được dữ liệu món và quán, ép trả 4xx, 5xx, chậm N ms, đếm số yêu cầu nhận được.
  - `<test>/support/MutableClock.java`: `Clock` đổi được trong test.
  - `order-service/src/test/resources/application-test.yml`.
- [X] T008 Viết `<test>/SchemaMigrationTest.java`:
  - context khởi động, Flyway áp **V1 và V2**, Hibernate `validate` đạt;
  - có cột `orders.idempotency_key` và hai chỉ mục mới;
  - chèn hai đơn cùng `(customer_id, idempotency_key)` bằng JDBC thì vi phạm `uq_orders_customer_idempotency`; khóa `NULL` hai lần thì không vi phạm.
  - **Kết quả**: 6 test, 0 lỗi (PostgreSQL 16 qua Testcontainers). Ghi chú T007: `OrderIntegrationTest` gọi service thật qua `HttpClient` của JDK (`RANDOM_PORT`) thay cho `@AutoConfigureMockMvc`, theo mẫu restaurant-service, để đường lạ như `//cart` đi qua Tomcat thật.

**Điểm commit gợi ý (Phase 1):** `feat(008): module order-service, migration V2, Docker và hạ tầng test (Phase 1)`

---

## Phase 2: Foundational (danh tính, lỗi, đường nội bộ, Gateway, Feign)

**Mục tiêu**: mọi khối dùng chung cho US1–US3 chạy và có test. **Chặn** mọi user story.

- [X] T009 [P] Viết `<test>/security/RoleInterceptorTest.java` (đỏ trước, research.md D90, [contracts/common.md](contracts/common.md) mục 1):
  - `/cart`, `/cart/items/x`, `/orders`, `/orders/1/cancel` cần `CUSTOMER`;
  - `/merchant/orders`, `/merchant/orders/1/confirm` cần `MERCHANT`;
  - thiếu, rỗng, `0`, âm, chữ, vượt `long` ở `X-User-Id` → `401 UNAUTHENTICATED`, và 401 đứng **trước** 403;
  - sai vai trò → `403 FORBIDDEN`;
  - `X-User-Roles` có khoảng trắng và nhiều vai trò vẫn đọc đúng;
  - so khớp đường bằng `PathPattern`, nên `/cart/` hay `//cart` không lọt được.
- [X] T010 Tạo `<main>/security/CurrentUser.java`, `CurrentUserResolver.java`, `RoleInterceptor.java` theo mẫu `<rmain>/security/` với bảng luật của D90, và `<main>/config/WebConfig.java` đăng ký chúng.
- [X] T011 [P] Viết `<test>/web/ErrorEnvelopeTest.java` (đỏ trước, D91):
  - phong bì có `code`, `message`, `timestamp`, `traceId`; `errors` chỉ khi có lỗi trường; `details` chỉ khi có;
  - JSON hỏng → `400 VALIDATION_ERROR`; đường không có → `404 NOT_FOUND`; sai phương thức → `405`;
  - lỗi không dự kiến → `500 INTERNAL_ERROR`, thông báo chung, log không chứa thông báo gốc;
  - `PageResponse.validate`: `page < 0` và `size` ngoài `1..100` gom vào một `400` với đúng thông điệp của 006.
- [X] T012 Tạo `<main>/web/ApiError.java` (thêm `details`, `@JsonInclude(NON_NULL)`), `ApiException.java` (mang `details`), `ErrorCode.java` (đủ mã của [contracts/common.md](contracts/common.md) mục 3), `FieldError.java`, `GlobalExceptionHandler.java`, `PageResponse.java`, theo mẫu `<rmain>/web/`.
  - `GlobalExceptionHandler`: lỗi sai kiểu tham số đường dẫn `{orderId}` (không phải số, `MethodArgumentTypeMismatchException`) → `404 ORDER_NOT_FOUND`, không phải `400` ([contracts/merchant-order-api.md](contracts/merchant-order-api.md) mục 3, [contracts/order-api.md](contracts/order-api.md) mục 3–4).
- [X] T013 [P] Tạo `<main>/config/OrderProperties.java` (`confirm-timeout` dương, `code-zone` là `ZoneId` hợp lệ; sai thì không khởi động), `<main>/config/ClockConfig.java` (bean `Clock.systemUTC()`), `<main>/config/RedisClientConfig.java` (`disconnectedBehavior=REJECT_COMMANDS`, như D45 của 006).
- [X] T014 [P] Viết `<rtest>/internal/InternalOrderLookupTest.java` (đỏ trước, [contracts/restaurant-internal-api.md](contracts/restaurant-internal-api.md) mục "Test"):
  - đủ trạng thái thô của món (`APPROVED`/`PENDING`/`REJECTED`/`REMOVED`, xóa mềm, hết món, có và không có ảnh);
  - đủ trạng thái của quán (`PENDING`/`APPROVED`/`REJECTED` × `OPEN`/`PAUSED`), `ownerId`, `deliveryFee`;
  - hai quán trong một lần gọi; mã không tồn tại thì vắng mặt; trùng mã được gộp;
  - 31 mã được nhận; 32 mã, rỗng, `0`, `-1`, `abc` → `400 VALIDATION_ERROR` tại `dishIds`;
  - `POST` → `405`;
  - phản hồi **không** có khóa tệp ảnh, số điện thoại, địa chỉ;
  - không cần `X-User-*`;
  - Redis dừng vẫn trả đúng, và đổi giá rồi gọi lại thấy giá mới ngay (không đệm).
- [X] T015 Tạo `<rmain>/internal/InternalOrderLookupController.java`, `OrderLookupQuery.java` (một truy vấn `dishes` nối `restaurants`, `@Transactional(readOnly = true)`, **không** dùng `PublicCache`), `OrderLookupResponse.java` (record theo hợp đồng). Kiểm `RoleInterceptor` của restaurant-service **không** có luật cho `/internal/**`.
  - **Kết quả**: T014 26/26 xanh (đỏ trước: 25 thất bại, 1 lỗi). `RoleInterceptor` của restaurant-service chỉ có luật `/restaurants/me`, `/restaurants/me/**`, `/admin/**`, không có `/internal/**`. Truy vấn dùng `NamedParameterJdbcTemplate` (như `PublicDishQuery` của 006); controller tự kiểm `dishIds` để mọi lỗi (thiếu, rỗng, sai, quá 31) đều trả `errors[].field = dishIds`.
- [X] T016 [P] Viết `<gtest>/security/InternalPathsDeniedTest.java` (đỏ trước, G1–G4 của [contracts/gateway-delta.md](contracts/gateway-delta.md)):
  - `GET`, `POST`, `HEAD` tới `/api/restaurant-service/internal/order-lookup?dishIds=1`, không token và có token `CUSTOMER`/`MERCHANT`/`ADMIN` → `403 FORBIDDEN`;
  - máy chủ giả **không** nhận yêu cầu nào;
  - `/api/restaurant-service/internal`, `/api/order-service/internal/x/y` → `403`;
  - đường công khai và đường MERCHANT của restaurant-service không hồi quy.
- [X] T017 [P] Viết `<gtest>/security/InternalPathVariantsTest.java` (**G9**, bổ sung của sinh viên):
  - các biến dạng: `/api/restaurant-service//internal/order-lookup`, `/api/restaurant-service/./internal/order-lookup`, `/api/restaurant-service/restaurants/../internal/order-lookup`, `/api/restaurant-service/restaurants/%2e%2e/internal/order-lookup`, `/api/restaurant-service/%69nternal/order-lookup`, `/api/restaurant-service/INTERNAL/order-lookup`, `/api/restaurant-service/Internal/order-lookup`;
  - mỗi biến dạng thử khi không token và có token `CUSTOMER`;
  - kỳ vọng: `403` hoặc `400`, máy chủ giả **không** nhận yêu cầu.
  - **Ca nào trượt thì ghi rõ trong dòng Kết quả và báo cáo cuối**: tên ca, mã nhận được, máy chủ giả có nhận không. **Không sửa Gateway** ngoài T019. Ca trượt đánh dấu `@Disabled("G9: <lý do>, xem tasks.md T017")` để Phase sau vẫn chạy, kèm ghi chú.
  - **Ca chữ hoa** (`/INTERNAL`, `/Internal`) nếu trượt: chỉ ghi kết quả, kèm ghi chú rằng restaurant-service so khớp đường dẫn phân biệt hoa thường, nên kỳ vọng service thật trả `404`. **Không thêm luật chặn mới ở Gateway.** Kiểm lại ở T066 qua Gateway thật.
  - **Kết quả G9** (đo 2026-12-07, sau T019): `//internal`, `/./internal`, `/restaurants/../internal`, `/restaurants/%2e%2e/internal` → `400` (tường lửa của Spring Security), không chuyển tiếp; `/%69nternal` → `403 FORBIDDEN` (`denied-paths` khớp sau khi giải mã), không chuyển tiếp; cả hai trường hợp không token và token `CUSTOMER`. **Trượt 4 ca chữ hoa**: `/INTERNAL/order-lookup` và `/Internal/order-lookup` không token → `401` (không chuyển tiếp); có token `CUSTOMER` → máy chủ giả **nhận** yêu cầu (trả `404` vì không có đường chữ hoa). Lý do: `denied-paths` so khớp phân biệt hoa thường. Đã đánh dấu `@Disabled` (`upperCaseVariantsAreBlocked`); không thêm luật Gateway; restaurant-service thật so khớp phân biệt hoa thường nên kỳ vọng `404`, kiểm lại ở T066.
- [X] T018 [P] Viết `<gtest>/security/OrderRoutesTest.java` (đỏ trước, G5–G8):
  - `CUSTOMER` qua được `/cart`, `/cart/items/x`, `/orders`, `/orders/1/cancel` (máy chủ giả nhận `X-User-Roles: CUSTOMER`); `MERCHANT`, `ADMIN` ở các đường đó → `403`;
  - `MERCHANT` qua được `/merchant/orders/pending`, `/merchant/orders/1/confirm`; `CUSTOMER` ở các đường đó → `403`;
  - không token → `401`.
- [X] T019 Sửa `api-gateway/src/main/resources/application.yml` theo [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 2, 3, 5:
  - `denied-paths` thêm `/api/*/internal` và `/api/*/internal/**`;
  - thêm sáu luật vai trò của order-service;
  - thêm chú thích cảnh báo.
  - Kiểm `api-gateway/src/test/resources/application-test.yml`: khóa nào tệp test ghi đè (`denied-paths`, `role-rules`) thì sửa cả ở đó.
  - Chạy T016, T018 cho xanh và T017, ghi Kết quả G9.
  - **Kết quả**: `application-test.yml` chỉ ghi đè `public-paths` (không ghi đè `denied-paths`, `role-rules`) nên không sửa. T016 20/20, T018 60/60 xanh; T017 10 ca xanh, 4 ca chữ hoa `@Disabled` (xem dòng Kết quả G9 ở T017). Trước T019: T016 đỏ 17/20, T018 đỏ 30/60 (ca 403), G9 đỏ 6/14. Thêm `RequestRecorder` (WebFilter ghi đường dẫn thô) vào máy chủ giả `mockservice/` và mở đường echo `/cart/**`, `/orders/**`, `/merchant/**`, `/internal/**` để khẳng định "máy chủ giả không nhận".
- [X] T020 [P] Viết `<test>/restaurant/RestaurantLookupClientTest.java` (đỏ trước, D81, D82, dùng `FakeRestaurantServer`):
  - dữ liệu đúng được ánh xạ đủ trường;
  - 500 → `503 RESTAURANT_SERVICE_UNAVAILABLE`;
  - chậm 2,5 s → `503` trong khoảng 2–3,5 s;
  - 5 lần 500 liên tiếp → mạch mở; lời gọi thứ 6 trả `503` mà máy chủ giả **không** nhận thêm yêu cầu; sau `waitDurationInOpenState` (đặt ngắn trong test) mạch thử lại;
  - **10 lần 400 liên tiếp → mạch vẫn đóng** (bổ sung của sinh viên): mỗi lần `500 INTERNAL_ERROR`, lời gọi đúng sau đó vẫn tới máy chủ giả;
  - bulkhead đầy (21 lời gọi chậm đồng thời) → có lời gọi nhận `503` ngay;
  - không thử lại: một lỗi tương ứng đúng một yêu cầu tới máy chủ giả;
  - **restaurant-service tắt hẳn** (tắt máy chủ giả, kết nối bị từ chối) → `503 RESTAURANT_SERVICE_UNAVAILABLE` trong vài giây (dưới 3,5 s), không treo (SC-007).
- [X] T021 Tạo:
  - `<main>/restaurant/RestaurantLookupClient.java` (`@FeignClient(name = "restaurant-service")`, `GET /internal/order-lookup`);
  - `OrderLookupResult.java` (record món, quán);
  - `RestaurantLookup.java`: bắt `CallNotPermittedException`, `BulkheadFullException`, `FeignServerException`, `RetryableException`, `TimeoutException` → `503`; `FeignClientException` → `500 INTERNAL_ERROR`; log không chứa thân phản hồi;
  - hàm `findLookup(Collection<Long> dishIds)`.
  - Chạy T020 cho xanh. Nếu thuộc tính `resilience4j.*` không được đọc (rủi ro D80), ghi lại và cấu hình bằng `Customizer<Resilience4JCircuitBreakerFactory>`; không đổi ngưỡng.
  - **Kết quả**: T020 10/10 xanh (đỏ trước: chưa biên dịch được). Thuộc tính `resilience4j.*` **được đọc** (`resilience4j-spring-boot3` 2.3.0 đi theo `spring-cloud-starter-circuitbreaker-resilience4j` 5.0.3): ca `theLiveConfigurationIsThatOfD81` đọc cấu hình đang chạy (COUNT_BASED 10, tối thiểu 5, 50 %, chậm 2 s/100 %, nửa mở 2, bỏ qua 4xx, TimeLimiter 3 s, bulkhead 20/100 ms), nên **không** cần `Customizer`. 10 lần 400 → mạch đóng, 0 lỗi được đếm; máy chủ tắt hẳn → 503 trong khoảng 0,1 s. Ngoài danh sách của T021: ngoại lệ khác không dự kiến của lời gọi cũng trả 503 (D81 "mọi lỗi khác của lời gọi").
- [X] T022 Điểm kiểm Phase 2:
  - chạy `.\mvnw.cmd -pl order-service test`, `-pl restaurant-service test`, `-pl api-gateway test`; ghi số test và số lỗi;
  - tìm `RestTemplate`, `WebClient` trong `order-service/src/main` phải **không** có;
  - ghi Kết quả G9.
  - **Kết quả** (2026-12-07): order-service 101 test, 0 lỗi; restaurant-service 2424 test, 0 lỗi; api-gateway 528 test, 0 lỗi, 1 bỏ qua (phương thức `@Disabled` gồm 4 ca chữ hoa của G9). Không có `RestTemplate`, `WebClient` trong `order-service/src/main`. G9: xem dòng Kết quả của T017.

**Điểm commit gợi ý (Phase 2):** `feat(008): danh tính, phong bì lỗi, đường nội bộ restaurant-service, Gateway chặn /internal và luật vai trò, Feign có Circuit Breaker (Phase 2)`

**⏸ DỪNG CHO SINH VIÊN DUYỆT** trước khi vào US1 (quy trình gọn mục 6 điều 3).

---

## Phase 3: User Story 1 - Khách chọn món vào giỏ, đặt hàng COD và xem đơn của mình (Priority: P1) 🎯 MVP

**Mục tiêu**: UC13, UC14 phần COD, UC19.

**Kiểm độc lập**: thêm hai món (một món hai lần cùng ghi chú) thì gộp dòng; đặt COD kèm địa chỉ → `201 PENDING_CONFIRMATION`, tổng đúng, giỏ trống; đơn đứng đầu "Đơn của tôi"; chi tiết có món, ghi chú, bản chụp địa chỉ, một mốc lịch sử.

### Giỏ hàng (UC13)

- [ ] T023 [P] [US1] Viết `<test>/cart/NoteNormalizerTest.java` và `<test>/cart/LineIdTest.java` (đỏ trước, D92):
  - ghi chú: bỏ khoảng trắng hai đầu, NFC, rỗng → `null`;
  - "ít đá" và "  ít đá  " là một (cả hai dạng Unicode tổ hợp và dựng sẵn);
  - 200 code point được nhận, 201 bị từ chối; ký tự điều khiển (kể cả tab, `\n`) bị từ chối;
  - `lineId`: Base64URL không đệm của `{dishId}|{ghi chú}`, khứ hồi đúng; ghi chú có `|` vẫn tách đúng tại dấu `|` đầu; chuỗi không giải mã được hoặc thiếu `|` thì rỗng.
- [ ] T024 [US1] Tạo `<main>/cart/NoteNormalizer.java` và `<main>/cart/LineId.java`.
- [ ] T025 [P] [US1] Viết `<test>/cart/CartStoreTest.java` với Redis thật (đỏ trước, FR-010–FR-018, D92):
  - **gộp**: cùng món cùng ghi chú cộng số lượng; khác ghi chú thành dòng riêng; tổng > 99 → `CART_QUANTITY_EXCEEDED`, giỏ không đổi;
  - **một quán**: khác quán mà không `replaceCart` → `CART_RESTAURANT_CONFLICT`, giỏ không đổi; có `replaceCart` → chỉ còn món mới;
  - **30 dòng**: dòng thứ 31 → `CART_FULL`; gộp vào dòng sẵn có khi đủ 30 vẫn được;
  - **đổi dòng**: số lượng; ghi chú trùng dòng khác cùng món thì gộp; ghi chú trùng dòng của **món khác** thì không gộp;
  - **xóa**: xóa dòng cuối thì xóa cả trường `restaurant`; `removeLines` loại đúng các dòng chỉ định;
  - **hạn**: mỗi lần ghi đặt `EXPIRE` 86400 (PTTL trong `(86 390 000, 86 400 000]` ms); đặt PTTL tay về 100 000 rồi **đọc** thì PTTL không tăng; khóa hết hạn thì đọc ra giỏ trống;
  - **đồng thời**: 40 luồng cùng thêm 40 món khác nhau → đúng 30 dòng, 10 lần `CART_FULL`;
  - **Redis dừng** → `CartStoreUnavailableException`. Ca này nằm trong lớp test riêng, dùng **một container Redis riêng** của lớp đó, **không** dùng container chung của T007: `@DirtiesContext` chỉ làm mới context, không dựng lại container, nên dừng container chung làm hỏng các lớp test chạy sau.
- [ ] T026 [US1] Tạo `<main>/cart/CartScripts.java` (các script Lua: `add`, `update`, `removeLine`, `removeLines`; mỗi script kiểm luật rồi `EXPIRE` 86400), `<main>/cart/CartStore.java` (`read` bằng `HGETALL` không gia hạn, `add`, `update`, `removeLine`, `removeLines`, `clear` bằng `DEL`), `<main>/cart/CartLine.java` và `<main>/cart/CartStoreUnavailableException.java` (kế thừa `ApiException`, `503 CART_STORE_UNAVAILABLE`).
- [ ] T027 [P] [US1] Viết `<test>/cart/CartApiTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, [contracts/cart-api.md](contracts/cart-api.md), US1 kịch bản 1–10):
  - **thứ tự kiểm của `POST /cart/items`**: lỗi trường → `404 DISH_NOT_FOUND` (món không có / chưa duyệt / bị gỡ / xóa mềm / quán chưa duyệt) → `409 RESTAURANT_NOT_ACCEPTING_ORDERS` (quán `PAUSED`) → `409 DISH_UNAVAILABLE` (hết món, không có `details`) → `409 CART_RESTAURANT_CONFLICT` với `details.currentRestaurant {id, name}` → `CART_QUANTITY_EXCEEDED` → `CART_FULL`;
  - **`GET /cart`**: trả giá và tên **mới** sau khi máy chủ giả đổi giá; dòng không còn bán có `available = false`, giá `null` và không tính vào `subtotal`; `total = subtotal + shippingFee`; giỏ trống trả dạng rỗng mà máy chủ giả **không** nhận yêu cầu; `expiresAt` có giá trị;
  - **`PATCH`, `DELETE` dòng**: `lineId` sai → `404 CART_LINE_NOT_FOUND`; `DELETE /cart` → `204`, kể cả khi giỏ đã trống;
  - **lỗi ngoài**: máy chủ giả lỗi → `503 RESTAURANT_SERVICE_UNAVAILABLE`, giỏ không đổi; Redis lỗi → `503 CART_STORE_UNAVAILABLE`.
- [ ] T028 [US1] Tạo `<main>/cart/CartView.java` (dạng mục 1 của cart-api), `<main>/cart/CartService.java` (ghép giỏ với `RestaurantLookup`, tính `subtotal` và `total` bằng `OrderPricing` của T033; T032 và T033 phải xong trước task này), `<main>/cart/CartController.java` (5 đường).
- [ ] T029 **ĐỘT BIẾN gộp dòng giỏ** (6A): trong script `add` của `<main>/cart/CartScripts.java`, đổi phép cộng số lượng của dòng sẵn có thành ghi đè bằng số mới. Chạy `CartStoreTest,CartApiTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả (ba mã băm bỏ CR).
- [ ] T030 **ĐỘT BIẾN luật một quán** (6A): trong script `add` của `<main>/cart/CartScripts.java`, bỏ nhánh trả `CART_RESTAURANT_CONFLICT` khi quán khác mà không `replaceCart`. Chạy `CartStoreTest,CartApiTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T031 **ĐỘT BIẾN hạn giỏ** (6A): bỏ lệnh `EXPIRE` trong script `add` của `<main>/cart/CartScripts.java`. Chạy `CartStoreTest`: **phải đỏ**. Hoàn nguyên; làm lại với script `update`; ghi Kết quả cho cả hai lần.

### Đặt hàng COD (UC14)

- [ ] T032 [P] [US1] Viết `<test>/order/OrderPricingTest.java` (đỏ trước, FR-025):
  - `lineTotal = unitPrice × quantity`; `subtotal = Σ lineTotal`; `shippingFee` = phí quán; `discount` = 0; `total = subtotal + shippingFee`;
  - phí 0;
  - số lớn: 99 × 10 000 000 × 30 dòng không tràn `long`;
  - danh sách rỗng không tạo được (subtotal phải > 0).
- [ ] T033 [US1] Tạo `<main>/order/OrderPricing.java` (lớp thuần). Làm trước T028, vì `CartService` dùng lớp này.
- [ ] T034 [P] [US1] Viết `<test>/order/OrderCodeGeneratorTest.java` với Redis thật và `MutableClock` (đỏ trước, D86):
  - dạng `DH` + `yyMMdd` + 4 số, đệm 0 (`DH2612070001`);
  - ngày theo giờ Việt Nam: `2026-12-06T23:30:00Z` ra `261207`;
  - khóa `order:code-seq:261207` có hạn khoảng 48 giờ;
  - 100 luồng đồng thời → 100 mã khác nhau;
  - đặt tay bộ đếm về 9999 → lần kế `OrderCodeExhaustedException` (`503 ORDER_CODE_EXHAUSTED`).
- [ ] T035 [US1] Tạo `<main>/order/OrderCodeGenerator.java` (`INCR`, `EXPIRE ... NX` 172 800 s, `ZoneId` từ `OrderProperties`) và `<main>/order/OrderCodeExhaustedException.java` (kế thừa `ApiException`, `503 ORDER_CODE_EXHAUSTED`).
- [ ] T036 [US1] Tạo thực thể và kho theo [data-model.md](data-model.md) mục 1, khớp V1 + V2:
  - `<main>/order/Order.java`: `version` là cột thường, **không** `@Version` (D93); `idempotencyKey` `VARCHAR(64)`.
  - `<main>/order/OrderItem.java`, `<main>/order/OrderStatusHistory.java`.
  - `OrderStatus` (7 giá trị của `ck_orders_status`), `PaymentMethod` (`COD`, `VNPAY`), `PaymentStatus` (`UNPAID`, `PAID`, `REFUNDED`), `OrderType`, `CancelReason` (5 giá trị), `ActorType` (`CUSTOMER`, `MERCHANT`, `ADMIN`, `SYSTEM`).
  - `OrderRepository`, `OrderItemRepository`, `OrderStatusHistoryRepository`.
  - `<main>/outbox/OutboxEvent.java` (`@JdbcTypeCode(SqlTypes.JSON)` như restaurant-service), `OutboxEventRepository.java`, `<main>/outbox/OrderEventWriter.java` (payload theo [contracts/outbox-events.md](contracts/outbox-events.md), `aggregate_type = 'Order'`, `topic = 'order-events'`, `eventId = id`).
  - Chạy lại `SchemaMigrationTest` (validate).
- [ ] T037 [P] [US1] Viết `<test>/order/PlaceOrderRequestValidationTest.java` (đỏ trước, FR-020, [contracts/order-api.md](contracts/order-api.md) mục 1):
  - `Idempotency-Key` thiếu, rỗng, 7 ký tự, 65 ký tự, có dấu cách, có `/` → `400` tại `Idempotency-Key`; UUID được nhận;
  - mọi lỗi trường gom một lần: `recipientName` 1–100, `recipientPhone` (bỏ khoảng trắng và `.`, rồi `0` + 9 chữ số; `+84…`, `090-123` bị từ chối), `deliveryStreet` 1–255, `deliveryWard` và `deliveryProvince` 1–100, `deliveryNote` ≤ 255 (rỗng → `null`), `expectedTotal` bắt buộc và ≥ 0, `paymentMethod` thiếu hoặc lạ;
  - `VNPAY` với thân hợp lệ → `400 PAYMENT_METHOD_NOT_SUPPORTED`.
- [ ] T038 [P] [US1] Viết `<test>/order/PlaceOrderFlowTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, D88, US1 kịch bản 11–21).
  - **Thành công**: `201`, header `Location`. Đơn có:
    - `COD`, `PENDING_CONFIRMATION`, `UNPAID`, `NORMAL`;
    - `confirm_deadline` = tạo + 7 phút theo `MutableClock`, `payment_deadline` `NULL`, `address_id` `NULL`;
    - `merchant_id` = `ownerId`, `restaurant_name` chụp lại, `shipping_fee`, `total_amount` đúng;
    - dòng món có tên, `dish_image_url` (`/api/restaurant-service/dishes/{id}/image` hoặc `NULL`), `unit_price`, ghi chú, `line_total`;
    - đúng một `order_status_history` (`NULL` → `PENDING_CONFIRMATION`, `CUSTOMER`);
    - đúng một `outbox_events` `OrderCreated` `PENDING` với payload đủ trường;
    - giỏ đã xóa.
  - **Thứ tự kiểm**:
    - VNPAY không đọc giỏ;
    - giỏ trống → `409 CART_EMPTY`, máy chủ giả không nhận yêu cầu;
    - quán `PAUSED` và cả món hết (cùng lúc) → `409 RESTAURANT_NOT_ACCEPTING_ORDERS`, giỏ nguyên;
    - món hết và giá đổi (cùng lúc) → `409 DISH_UNAVAILABLE`; `details.removedLines` đúng; dòng đó bị loại, dòng khác giữ;
    - món có `restaurantId` khác quán của giỏ coi như không còn bán;
    - giá đổi → `409 PRICE_CHANGED`, `details.cart.total` mới, giỏ nguyên; đặt lại với tổng mới thì thành công;
    - `expectedTotal` lệch 1 đồng → `409`.
  - **Bảng không đổi khi lỗi**: mọi ca lỗi giữ nguyên số dòng `orders`, `order_items`, `order_status_history`, `outbox_events`.
  - **Lỗi ngoài**:
    - máy chủ giả 500 → `503`, giỏ nguyên;
    - ép lỗi ở lần chèn `outbox_events` (spy `OutboxEventRepository`) → rollback, **không** có đơn nửa chừng, giỏ nguyên;
    - ép lỗi khi xóa giỏ sau commit → vẫn `201`, đơn hợp lệ;
    - ép trùng `uq_orders_code` một lần (đặt bộ đếm lùi) → thử lại thành công với mã mới.
- [ ] T039 [P] [US1] Viết `<test>/order/IdempotencyTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, D87, SC-003):
  - lần đầu `201`; gửi lại cùng khóa → `200`, cùng `id`, kể cả khi giỏ đã trống và khi thân khác;
  - 10 lần tuần tự → 1 đơn;
  - **10 luồng đồng thời cùng khóa** (`CountDownLatch`) → đúng 1 đơn, mọi phản hồi cùng `id` (`201` hoặc `200`), đúng 1 `OrderCreated`;
  - hai khách cùng chuỗi khóa → 2 đơn;
  - khóa sai định dạng → `400`;
  - giữ giao dịch đầu bằng spy chặn trước commit hơn 3 s → yêu cầu thứ hai `409 ORDER_REQUEST_IN_PROGRESS`; thả ra thì yêu cầu thứ ba nhận `200` cùng đơn.
- [ ] T040 [US1] Tạo `<main>/order/PlaceOrderRequest.java` và `<main>/order/PlaceOrderValidator.java` (chuẩn hóa và gom lỗi theo T037; quy tắc điện thoại chép `InputNormalizer.phone` của 004), cùng `IdempotencyKey` (mẫu `[A-Za-z0-9_-]{8,64}`).
- [ ] T041 [US1] Tạo:
  - `<main>/order/OrderWriter.java`: một `@Transactional`; `SET LOCAL lock_timeout = '3s'`; chèn `orders` (gồm `idempotency_key`), `order_items`, `order_status_history`, `OrderCreated`; lỗi `uq_orders_customer_idempotency` → ngoại lệ riêng; hết giờ chờ khóa (`SQLState 55P03`) → `409 ORDER_REQUEST_IN_PROGRESS`.
  - `<main>/order/PlaceOrderService.java`: đúng 10 bước của D88; tìm đơn theo khóa trước; gọi Feign **ngoài** giao dịch; thử lại tối đa 3 lần khi vi phạm `uq_orders_code`; vi phạm khóa trùng thì đọc lại và trả `200`; xóa giỏ sau commit, lỗi chỉ `log.warn`.
  - `<main>/order/CustomerOrderController.java`: `POST /orders`, `201` + `Location` hoặc `200`.
  - Chạy T037–T039 cho xanh.

### Khách xem đơn (UC19)

- [ ] T042 [P] [US1] Viết `<test>/order/CustomerOrderQueryTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, FR-030, FR-031, [contracts/order-api.md](contracts/order-api.md) mục 2–3, [contracts/common.md](contracts/common.md) mục 6):
  - **danh sách**: chỉ đơn của khách; `created_at` giảm dần rồi `id` giảm dần; phân trang và lỗi `page`/`size` như 006; lọc `status` đúng; `status=ABC` → `400` tại `status`; `itemCount` = tổng số lượng; chưa có đơn thì trang rỗng;
  - **chi tiết**: đủ trường `OrderDetail`; `timeline` theo `created_at, id` tăng dần, **không** có `actorId`; `confirmRemainingSeconds` = hạn − giờ (`MutableClock`), về 0 khi quá hạn, `null` khi không ở `PENDING_CONFIRMATION`;
  - **quyền**: đơn của khách khác và mã không tồn tại → cùng `404 ORDER_NOT_FOUND`, thân lỗi giống hệt; `orderId=abc` → `404`.
- [ ] T043 [US1] Tạo `<main>/order/OrderDetail.java`, `<main>/order/OrderSummary.java`, `<main>/order/OrderDetailMapper.java`, `<main>/order/OrderQueryService.java`, và thêm `GET /orders`, `GET /orders/{orderId}` vào `CustomerOrderController`. Truy vấn danh sách dùng `idx_orders_customer_created`.
- [ ] T044 **ĐỘT BIẾN tính tiền** (6A): trong `<main>/order/OrderPricing.java`, bỏ `shippingFee` khỏi `total`. Chạy `OrderPricingTest,PlaceOrderFlowTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T045 **ĐỘT BIẾN chống đặt trùng** (6A): trong `<main>/order/PlaceOrderService.java`, bỏ bước tìm đơn theo khóa **và** nhánh xử lý vi phạm `uq_orders_customer_idempotency` (cho ngoại lệ thành `500`). Chạy `IdempotencyTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T046 **ĐỘT BIẾN giá đổi thì không tạo đơn** (6A): trong `<main>/order/PlaceOrderService.java`, bỏ so sánh tổng tính lại với `expectedTotal` (bước 8c). Chạy `PlaceOrderFlowTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T047 **ĐỘT BIẾN khách chỉ xem đơn của mình** (6A): trong `<main>/order/OrderQueryService.java`, bỏ điều kiện `customer_id = X-User-Id` ở chi tiết. Chạy `CustomerOrderQueryTest`: **phải đỏ**. Hoàn nguyên; làm lại với điều kiện của danh sách; ghi Kết quả cả hai lần.
- [ ] T048 [US1] Điểm kiểm US1: chạy `.\mvnw.cmd -pl order-service test`, ghi số test và số lỗi.

**Điểm commit gợi ý (Phase 3):** `feat(008): giỏ hàng Redis, đặt hàng COD chống trùng, khách xem đơn (Phase 3, US1)`

---

## Phase 4: User Story 2 - Quán xem và xử lý đơn của quán mình (Priority: P2)

**Mục tiêu**: UC25, UC26.

**Kiểm độc lập**: đơn COD của US1 đi hết `confirm → start-preparing → start-delivering → complete`, mỗi bước có thời điểm, mốc lịch sử và đúng sự kiện outbox; quán khác → `403`.

- [ ] T049 [P] [US2] Viết `<test>/order/OrderStateMachineTest.java` (đỏ trước, FR-042, data-model.md mục 2, SC-004):
  - `@ParameterizedTest` cho **mọi** cặp 7 trạng thái × 6 thao tác (`confirm`, `reject`, `start-preparing`, `start-delivering`, `complete`, `cancel`);
  - đúng 6 cặp hợp lệ trả trạng thái đích, lý do hủy và thao tác có sự kiện hay không;
  - 36 cặp còn lại bị từ chối;
  - không lối ra nào từ `DELIVERING` ngoài `complete` (ĐM-01);
  - `reject` và `cancel` chỉ từ `PENDING_CONFIRMATION`.
- [ ] T050 [US2] Tạo `<main>/order/OrderAction.java` (enum 6 thao tác) và `<main>/order/OrderStateMachine.java` (lớp thuần, bảng của data-model.md mục 2).
- [ ] T051 [P] [US2] Viết `<test>/order/MerchantOrderListTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, FR-040, [contracts/merchant-order-api.md](contracts/merchant-order-api.md) mục 1–3, US2 kịch bản 1, 2, 11):
  - `pending` chỉ gồm đơn `PENDING_CONFIRMATION` của `merchant_id = X-User-Id`, sắp `confirm_deadline` tăng dần, `confirmRemainingSeconds` ≥ 0;
  - `in-progress` gồm `CONFIRMED`, `PREPARING`, `DELIVERING`, sắp `created_at` tăng dần;
  - đơn của quán khác không xuất hiện; phân trang;
  - chi tiết xem được ở `COMPLETED` và `CANCELLED`;
  - đơn quán khác → `403 FORBIDDEN`; không tồn tại → `404 ORDER_NOT_FOUND`; `orderId=abc` → `404 ORDER_NOT_FOUND`;
  - chủ quán chưa có đơn thì trang rỗng.
- [ ] T052 [P] [US2] Viết `<test>/order/MerchantOrderTransitionTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, FR-041–FR-047, US2 kịch bản 3–9):
  - **mỗi thao tác hợp lệ**: `200 OrderDetail`; ghi đúng cột thời điểm; `version` +1; `updated_at`; đúng một mốc lịch sử (`MERCHANT`, `actor_id`); outbox đúng bảng (`start-preparing` **không** có dòng);
  - **reject**: `reason` thiếu, rỗng sau khi bỏ khoảng trắng, 256 ký tự → `400` tại `reason`, kiểm **trước** trạng thái; thành công thì `cancel_reason = RESTAURANT_REJECTED`, `cancel_note`, `cancelled_at`;
  - `confirm` sau hạn vẫn `200`; `complete` giữ `UNPAID` và `paid_at` `NULL`;
  - **không hợp lệ**: bước không hợp lệ → `409 INVALID_STATUS_TRANSITION`, `details.currentStatus`, không thêm mốc, không thêm outbox;
  - **quán khác** ở cả 5 đường → `403`, đơn không đổi.
- [ ] T053 [P] [US2] Viết `<test>/order/ConcurrentTransitionTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, FR-043, SC-005, US2 kịch bản 10):
  - hai `confirm` cùng lúc (`CountDownLatch`, lặp 20 vòng);
  - `confirm` và `reject` cùng lúc;
  - mỗi vòng: đúng một `200`, một `409 INVALID_STATUS_TRANSITION`; đúng một mốc lịch sử và một dòng outbox cho bước đó; `version` chỉ tăng 1.
- [ ] T054 [US2] Thêm vào `<main>/order/OrderRepository.java` câu cập nhật có điều kiện (`@Modifying`, `WHERE id = :id AND status = :from AND version = :version`, D93).
  Tạo `<main>/order/OrderTransitionService.java`:
  - đọc đơn, kiểm quyền (`merchant_id` hoặc `customer_id` theo người làm), kiểm `OrderStateMachine`;
  - cập nhật có điều kiện; 0 dòng → đọc lại và `409` kèm trạng thái hiện tại;
  - chèn mốc lịch sử;
  - gọi `OrderEventWriter` cho `OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, `OrderCancelled`;
  - tất cả trong một giao dịch.
- [ ] T055 [US2] Tạo `<main>/order/MerchantOrderController.java` (`GET pending`, `GET in-progress`, `GET {orderId}`, 5 `POST`), `RejectRequest.java` (`reason` 1–255 sau khi bỏ khoảng trắng); thêm truy vấn hai danh sách theo `idx_orders_merchant_status` vào `OrderQueryService`. Chạy T049–T053 cho xanh.
- [ ] T056 **ĐỘT BIẾN mọi cặp chuyển trạng thái** (6A): trong `<main>/order/OrderStateMachine.java`, lần lượt (mỗi lần một đột biến, đủ ba mã băm):
  - (a) cho `CONFIRMED` nhận `complete`;
  - (b) cho `DELIVERING` nhận `reject`;
  - (c) đổi đích của `start-delivering` thành `COMPLETED`.

  Chạy `OrderStateMachineTest,MerchantOrderTransitionTest`: **mỗi lần phải đỏ**. Hoàn nguyên sau từng lần, ghi Kết quả ba lần.
- [ ] T057 **ĐỘT BIẾN hai thao tác đồng thời** (6A): trong câu cập nhật có điều kiện của `<main>/order/OrderRepository.java`, bỏ `AND status = :from AND version = :version`. Chạy `ConcurrentTransitionTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T058 **ĐỘT BIẾN quán khác xử lý đơn trả 403** (6A): trong `<main>/order/OrderTransitionService.java`, bỏ kiểm `merchant_id = X-User-Id`. Chạy `MerchantOrderTransitionTest`: **phải đỏ**. Hoàn nguyên; làm lại với kiểm quyền ở chi tiết của quán (`OrderQueryService`), chạy `MerchantOrderListTest`; ghi Kết quả cả hai lần.
- [ ] T059 [US2] Điểm kiểm US2: chạy `.\mvnw.cmd -pl order-service test`, ghi số test và số lỗi.

**Điểm commit gợi ý (Phase 4):** `feat(008): máy trạng thái đơn, quán xác nhận, từ chối, chuẩn bị, giao, hoàn tất (Phase 4, US2)`

---

## Phase 5: User Story 3 - Khách hủy đơn khi quán chưa xác nhận (Priority: P3)

**Mục tiêu**: UC17 phần chưa thanh toán.

**Kiểm độc lập**: đơn `PENDING_CONFIRMATION` bị khách hủy → `CANCELLED` (`CUSTOMER_CANCELLED`), có mốc lịch sử và `OrderCancelled`; hủy đơn đã xác nhận → `409`.

- [ ] T060 [P] [US3] Viết `<test>/order/CustomerCancelTest.java` kế thừa `OrderIntegrationTest` (đỏ trước, FR-050, FR-051, [contracts/order-api.md](contracts/order-api.md) mục 4, US3 kịch bản 1–4):
  - **thành công**: không thân, thân `{}`, `reason` có khoảng trắng, `reason` rỗng → `null`; `cancel_reason = CUSTOMER_CANCELLED`, `cancel_note`, `cancelled_at`; mốc lịch sử `CUSTOMER`; một `OrderCancelled` có `cancelReason`, **không** có `cancelNote`;
  - `reason` 256 ký tự → `400`;
  - **không hợp lệ**: từ `CONFIRMED`, `PREPARING`, `DELIVERING`, `COMPLETED` → `409 INVALID_STATUS_TRANSITION`, message "Không thể hủy: quán đã xác nhận đơn"; từ `CANCELLED` → message "Đơn đã bị hủy";
  - đơn của khách khác → `404 ORDER_NOT_FOUND`, đơn không đổi;
  - **đồng thời** khách `cancel` và quán `confirm`, 20 vòng: đúng một bên thắng.
- [ ] T061 [US3] Thêm `POST /orders/{orderId}/cancel` vào `<main>/order/CustomerOrderController.java` và `<main>/order/CancelRequest.java`, dùng `OrderTransitionService` với người làm `CUSTOMER` (kiểm `customer_id`, khác thì `404`). Chạy T060 cho xanh.
- [ ] T062 **ĐỘT BIẾN hủy sau khi quán xác nhận** (6A): trong `<main>/order/OrderStateMachine.java`, cho `cancel` được nhận từ `CONFIRMED`. Chạy `CustomerCancelTest,OrderStateMachineTest`: **phải đỏ**. Hoàn nguyên, ghi Kết quả.
- [ ] T063 [US3] Điểm kiểm US3: chạy `.\mvnw.cmd -pl order-service test`, ghi số test và số lỗi.

**Điểm commit gợi ý (Phase 5):** `feat(008): khách hủy đơn khi quán chưa xác nhận (Phase 5, US3)`

---

## Phase 6: Polish & Cross-Cutting Concerns

- [ ] T064 [P] Cập nhật `docs/phien-ban-cong-nghe.md`: thêm mục "10. Tính năng 008 (order-service)".
  - Bảng phiên bản lấy từ `.\mvnw.cmd -pl order-service dependency:tree`: OpenFeign, Feign, Spring Cloud CircuitBreaker, Resilience4j (circuitbreaker, timelimiter, bulkhead), LoadBalancer, các thư viện như mục 7–9. Ghi số dòng của cây.
  - Ghi nguồn tra (research.md D80) và ghi chú giữ 2025.1.4 dù start.spring.io gợi ý 2025.1.5.
  - Xác nhận cây **không có** `spring-kafka`, `spring-boot-starter-security`, `spring-webflux` (WebClient). Ghi dòng `spring-security-crypto` nếu có, như mục 7.
  - Chạy lại `dependency:tree` của `restaurant-service` để xác nhận không đổi.
- [ ] T065 [P] Tạo `scripts/smoke-008.ps1` theo mẫu `scripts/smoke-007.ps1`: một script cho luồng chính E1–E15 của [quickstart.md](quickstart.md) mục 4, qua Gateway `http://localhost:8080`.
  - Tự đăng ký khách thử mới, đăng nhập chủ quán mẫu.
  - Mỗi bước in ĐẠT/TRƯỢT; thoát mã khác 0 nếu có bước trượt.
  - Dọn dẹp chỉ đơn của khách thử (in ra lệnh, không tự xóa dữ liệu mẫu).
- [ ] T066 Chạy `scripts/smoke-008.ps1` ở chế độ chạy từ máy host. **Hỏi sinh viên trước** khi dựng hạ tầng hoặc nạp dữ liệu mẫu. Ghi `specs/008-order-service/ket-qua-smoke.md` (ngày, lệnh, kết quả từng bước). Không chạy chế độ Docker (để lúc dựng demo).
  - **Build image**: hỏi sinh viên. Nếu đồng ý, chạy `docker compose --profile gateway build` cho cả năm module (`discovery-server`, `api-gateway`, `identity-service`, `restaurant-service`, `order-service`), vì T004 sửa bốn Dockerfile cũ. Ghi kết quả build từng image vào `ket-qua-smoke.md`. Không đồng ý thì ghi "chưa dựng" cùng rủi ro: bốn Dockerfile cũ chưa được kiểm sau khi POM cha có module mới, có thể hỏng lúc dựng demo.
  - **Kiểm lại ca chữ hoa của G9** (T017) qua Gateway thật: `/api/restaurant-service/INTERNAL/order-lookup?dishIds=1` và `/Internal/...`. Ghi mã nhận được (kỳ vọng `404` từ restaurant-service nếu Gateway cho qua).
  - **E16 chạy tay một lần** (chế độ host, [quickstart.md](quickstart.md) mục 4): **hỏi sinh viên trước khi tắt** tiến trình restaurant-service; có giỏ rồi đặt hàng → kỳ vọng `503 RESTAURANT_SERVICE_UNAVAILABLE` trong vài giây, giỏ còn nguyên, không có đơn mới. Ghi kết quả vào `ket-qua-smoke.md`, rồi bật lại restaurant-service.
- [ ] T067 [P] Viết `specs/008-order-service/giai-thich-kiem-thu.md`, **một trang**: bảng truy vết từ FR, SC và 11 điểm đột biến 6A tới lớp test và task đột biến (T029–T031, T044–T047, T056–T058, T062), cùng kết quả đỏ/xanh; ghi Kết quả G9 (T017).
- [ ] T068 [P] Cập nhật `docs/tien-do-thiet-ke-csdl.md` (CLAUDE.md bắt buộc khi xong tính năng): thêm mục ngắn "18. Tính năng 008 order-service" gồm:
  - đã xong gì, số test;
  - quyết định mới: V2, `Idempotency-Key`, mã đơn, `/internal` bị chặn, ngưỡng CB, 4xx bỏ qua;
  - hạn chế: ảnh món không phải bản chụp thật (D85), ĐM-01 không làm, không có khóa bí mật giữa service, kết quả G9;
  - việc để lại cho 010 và 011.
- [ ] T069 Chạy toàn bộ `.\mvnw.cmd test` (mọi module). Ghi số test từng module, 0 lỗi (trừ ca G9 đã `@Disabled` có lý do, nếu có). Đối chiếu SC-001 đến SC-009 với test và smoke, ghi bảng ngắn ở dòng Kết quả.
- [ ] T070 Gọi skill `speckit-converge` bằng công cụ Skill (quy trình gọn: **một vòng**), rồi báo cáo nêu rõ **đã gọi hay chưa**. Nếu converge thêm task thì liệt kê, **không** tự implement khi sinh viên chưa yêu cầu.

**Điểm commit gợi ý (Phase 6):** `docs(008): phiên bản, smoke, giải thích kiểm thử, tiến độ (Phase 6)`

**⏸ DỪNG CUỐI** cho sinh viên duyệt.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 Setup**: không phụ thuộc. T001 trước T002, T007, T008; T003–T006 song song được sau T001.
- **Phase 2 Foundational**: sau Phase 1; **chặn mọi user story**. Gồm ba nhánh song song được:
  - danh tính và lỗi: T009–T013;
  - restaurant-service: T014–T015;
  - Gateway: T016–T019;

  và T020–T021 (Feign) sau T012.
- **Phase 3 US1**: sau điểm dừng duyệt Phase 2. Trong US1, **T032 và T033 (`OrderPricing`) phải xong trước T028 (`CartService`)**, và do đó trước T029–T031 (đột biến chạy `CartApiTest`).
- **Phase 4 US2**: cần thực thể, `OrderEventWriter` (T036) và đơn tạo được (T041), vì test dựng đơn qua `OrderWriter`. Không cần giỏ.
- **Phase 5 US3**: cần `OrderTransitionService` và `OrderStateMachine` của US2 (T050, T054).
- **Phase 6 Polish**: sau mọi story.

### User Story Dependencies

- **US1 (P1)**: chỉ cần Foundational. MVP.
- **US2 (P2)**: cần đơn của US1 (T036, T041). Test độc lập với giỏ (dựng đơn trực tiếp).
- **US3 (P3)**: cần máy trạng thái và dịch vụ chuyển trạng thái của US2.

### Within Each User Story

- Test (đỏ) → mô hình → dịch vụ → controller → test xanh → đột biến → điểm kiểm.
- Ngoại lệ thứ tự theo mã số ở US1: làm T032, T033 (`OrderPricing`) trước T028 (`CartService`), dù mã số lớn hơn.
- Task đột biến chạy **tuần tự**, sau khi test liên quan đã xanh.

### Parallel Opportunities

- Phase 1: T003, T004, T005, T006.
- Phase 2: T009, T011, T013, T014, T016, T017, T018, T020 (các tệp test và cấu hình khác nhau).
- US1: T023, T025, T027, T032, T034, T037, T038, T039, T042 (viết test).
- US2: T049, T051, T052, T053.

## Parallel Example: User Story 1

```text
# Viết test đỏ song song:
T023 NoteNormalizerTest + LineIdTest
T025 CartStoreTest
T032 OrderPricingTest
T034 OrderCodeGeneratorTest
T037 PlaceOrderRequestValidationTest
# Sau T036 (thực thể):
T038 PlaceOrderFlowTest, T039 IdempotencyTest, T042 CustomerOrderQueryTest
```

## Implementation Strategy

### MVP First (User Story 1 Only)

Phase 1 → Phase 2 → **dừng duyệt** → Phase 3 (US1). Sau US1: đặt và xem đơn COD chạy được qua API. Đây là phần giữ lại nếu hết token (6A nguyên tắc 2).

### Incremental Delivery

US1 → US2 (vòng đời đơn hoàn chỉnh, SC-001) → US3. Mỗi Phase có điểm commit gợi ý. Hết token giữa chừng: cắt lọc `status` của danh sách đơn trước (6A), **không** cắt kiểm thử hay đột biến.

## Tổng số task

| Phase | Task | Số |
|---|---|---|
| 1 Setup | T001–T008 | 8 |
| 2 Foundational | T009–T022 | 14 |
| 3 US1 | T023–T048 | 26 (trong đó 7 task đột biến: T029–T031, T044–T047) |
| 4 US2 | T049–T059 | 11 (3 task đột biến: T056–T058) |
| 5 US3 | T060–T063 | 4 (1 task đột biến: T062) |
| 6 Polish | T064–T070 | 7 |
| **Tổng** | | **70** |

**70 task, không vượt ngưỡng khoảng 80** → giữ một `tasks.md`, không đề xuất tách. Nếu converge thêm nhiều task làm tổng vượt 80, ranh tách vẫn là P1/P2 (sau T048).

## Notes

- Có 11 task đột biến, ứng đủ 11 điểm 6A:

  | Điểm 6A | Task |
  |---|---|
  | gộp dòng | T029 |
  | luật một quán | T030 |
  | hạn giỏ | T031 |
  | tính tiền | T044 |
  | chống đặt trùng | T045 |
  | giá đổi thì không tạo đơn | T046 |
  | khách chỉ xem đơn của mình | T047 |
  | mọi cặp chuyển trạng thái | T056 |
  | hai thao tác đồng thời | T057 |
  | quán khác 403 | T058 |
  | hủy sau xác nhận | T062 |

- Hai bổ sung của sinh viên khi lập task đã ghi vào plan.md (P1, P2), research.md D81 và contracts (`gateway-delta.md` G9, `common.md` 500 cho 4xx):
  - G9: T017, chạy ở T019, T022;
  - Circuit Breaker bỏ qua 4xx: T002, T020, T021.
- Mỗi tệp mã chỉ do một task tạo; task sau sửa thêm thì ghi rõ tệp.
