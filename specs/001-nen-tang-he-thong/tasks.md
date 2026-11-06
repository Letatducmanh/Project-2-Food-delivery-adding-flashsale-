---

description: "Danh sách task cho tính năng 001-nen-tang-he-thong"
---

# Tasks: Nền tảng hệ thống

**Input**: Tài liệu thiết kế trong `specs/001-nen-tang-he-thong/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/gateway-http.md, contracts/auth-token.md, quickstart.md

**Tests**: Có. Spec yêu cầu kiểm chứng được từng hành vi (SC-002 đến SC-004, SC-009 đến SC-011) và quickstart.md liệt kê kịch bản kiểm thử, nên test được viết trước phần cài đặt của mỗi story và phải thất bại trước khi cài đặt.

**Organization**: Nhóm theo user story. US5 (khung dự án) có phần nền đặt ở Phase 1 vì mọi story đều cần dự án cha.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: chạy song song được (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1 đến US5, theo spec.md
- Đường dẫn tính từ gốc kho mã `Source code/`

## Quy ước dùng trong task

- **groupId** `vn.giaodoan`; gói Java `vn.giaodoan.gateway` (api-gateway) và `vn.giaodoan.discovery` (discovery-server). *Sinh viên đã duyệt ngày 2026-10-29.*
- Đường dẫn Java: `api-gateway/src/main/java/vn/giaodoan/gateway/...` và `api-gateway/src/test/java/vn/giaodoan/gateway/...`.
- Mọi tên thuộc tính/filter được đánh dấu "(kiểm chứng)" phải tra tài liệu chính thức tại thời điểm làm, không dựa vào trí nhớ (research.md mục 3).
- **Không chạy Flyway, không tạo bảng** ở tính năng này. **Service giả chỉ ở `api-gateway/src/test`**, không thành module chính thức.
- Việc xóa header `Authorization` làm **một chỗ** trong `IdentityHeaderGlobalFilter` (T058), không khai báo tay trên từng route.

---

## Phase 1: Setup (hạ tầng dự án, phần nền của US5)

**Purpose**: Dự án Maven nhiều module build được.

- [X] T001 Tải Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/`) từ gói do start.spring.io sinh cho Spring Boot 4.1.2 vào gốc kho mã (máy chưa cài `mvn`; research.md mục 3 việc 9)
- [X] T002 Tạo `pom.xml` cha ở gốc: packaging `pom`, parent `spring-boot-starter-parent` `4.1.2`, `<java.version>21</java.version>`, `<spring-cloud.version>2025.1.4</spring-cloud.version>`, import BOM `spring-cloud-dependencies`, groupId `vn.giaodoan`, `<modules>` gồm `discovery-server` và `api-gateway`. Không đặt phiên bản nào khác trong module con
- [X] T003 [P] Tạo `.gitignore` ở gốc: `.env`, `secrets/`, `target/`, tệp IDE
- [X] T004 [P] Tạo `.dockerignore` ở gốc: `secrets/`, `.env`, `**/target/`, `.git`
- [X] T005 [P] Tạo `discovery-server/pom.xml` với `spring-cloud-starter-netflix-eureka-server`, `spring-boot-starter-actuator`, `spring-boot-starter-actuator-test` (test)
- [X] T006 [P] Tạo `api-gateway/pom.xml` với `spring-cloud-starter-gateway-server-webflux`, `spring-cloud-starter-netflix-eureka-client`, `spring-boot-starter-data-redis-reactive`, `spring-boot-starter-security-oauth2-resource-server`, `spring-boot-starter-actuator`; test: `spring-boot-starter-actuator-test`, `spring-boot-starter-data-redis-reactive-test`, `spring-boot-starter-security-oauth2-resource-server-test`, `reactor-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`
- [X] T007 Tạo `discovery-server/src/main/java/vn/giaodoan/discovery/DiscoveryServerApplication.java` (`@EnableEurekaServer`) và `discovery-server/src/main/resources/application.yml`: `spring.application.name: discovery-server`, `server.port: 8761`, không tự đăng ký (`register-with-eureka: false`, `fetch-registry: false`), `management.server.port: 8081`
- [X] T008 Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/ApiGatewayApplication.java` và `api-gateway/src/main/resources/application.yml` tối thiểu: `spring.application.name: api-gateway`, `server.port: 8080`, `management.server.port: 8081`, `eureka.client.service-url.defaultZone: ${EUREKA_URL:http://localhost:8761/eureka}`, `spring.data.redis.host: ${REDIS_HOST:localhost}`, `spring.data.redis.port: ${REDIS_PORT:6380}`, **`spring.data.redis.timeout: 500ms`**, **`spring.data.redis.connect-timeout: 500ms`** (tra tài liệu Spring Boot 4.1.x để xác nhận tên hai thuộc tính; kiểm chứng, research.md mục 3 việc 14), `spring.security.oauth2.resourceserver.jwt.public-key-location: ${JWT_PUBLIC_KEY_LOCATION}`
- [X] T009 Chạy `.\mvnw -q -DskipTests package` ở gốc; cả hai module build thành công

**Checkpoint**: dự án cha và hai module biên dịch được.

---

## Phase 2: Foundational (chặn mọi story phía gateway)

**Purpose**: Lớp lỗi chuẩn, mã truy vết, cấu hình và bộ hỗ trợ test dùng chung.

**⚠️ CRITICAL**: Chưa xong phase này thì chưa làm US2, US3, US4.

- [X] T010 [P] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/config/GatewayProperties.java` (`@ConfigurationProperties("app.gateway")`) với: `publicPaths`, `roleRules` (mỗi mục `pattern`, `methods`, `roles`), `deniedPaths` mặc định `/api/*/actuator`, `/api/*/actuator/**`, `wsTokenPaths` mặc định `/api/*/ws/**`, `cors.allowedOrigins` mặc định `http://localhost:5173`, `cors.exposedHeaders` mặc định `X-Correlation-Id`, `X-RateLimit-Remaining`, `X-RateLimit-Replenish-Rate`, `X-RateLimit-Burst-Capacity`, `X-RateLimit-Requested-Tokens`
- [X] T011 [P] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/error/ErrorCode.java` (enum: `UNAUTHENTICATED` 401, `FORBIDDEN` 403, `NOT_FOUND` 404, `PAYLOAD_TOO_LARGE` 413, `TOO_MANY_REQUESTS` 429, `BAD_GATEWAY` 502, `SERVICE_UNAVAILABLE` 503, `GATEWAY_TIMEOUT` 504, kèm thông điệp tiếng Việt không lộ chi tiết nội bộ) và `ErrorResponse.java` (record với đúng bốn trường `code`, `message`, `timestamp` ISO-8601 UTC, `traceId`)
- [X] T012 [P] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/filter/CorrelationIdWebFilter.java` (`WebFilter`) với `@Order(Ordered.HIGHEST_PRECEDENCE)`: chạy **trước `CorsWebFilter` (T059) và trước mọi `SecurityWebFilterChain`**, để phản hồi preflight, lỗi CORS và lỗi 401/403 do bảo mật sinh ra đều có mã truy vết. Đọc `X-Correlation-Id`; thiếu hoặc không phải UUID thì sinh UUID mới; đặt vào thuộc tính exchange, vào yêu cầu chuyển xuống service và vào phản hồi
- [X] T013 Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/error/ErrorResponseWriter.java`: ghi `ErrorResponse` dạng JSON `application/json` với `traceId` lấy từ thuộc tính của T012 (phụ thuộc T011, T012)
- [X] T014 Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/error/GatewayErrorWebExceptionHandler.java` (`ErrorWebExceptionHandler`): ánh xạ không có route → 404, kết nối thất bại/không có instance → 503, phản hồi không hợp lệ → 502, hết thời gian chờ → 504, theo bảng ở contracts/gateway-http.md mục 4 (phụ thuộc T013)
- [X] T015 [P] Tạo bộ hỗ trợ test `api-gateway/src/test/java/vn/giaodoan/gateway/support/TestKeyPair.java` (sinh cặp RSA 2048 trong bộ nhớ bằng `KeyPairGenerator`, ghi khóa công khai ra tệp PEM tạm) và `TestTokenFactory.java` (ký JWT RS256 bằng `nimbus-jose-jwt` với `sub`, `roles`, `jti`, `iat`, `exp`; có tùy chọn hết hạn, sai khóa, thiếu claim, thuật toán khác). Không có tệp khóa nào trong Git
- [X] T016 [P] Tạo service giả `api-gateway/src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java`: `/ping` trả 200; `/echo` trả lại toàn bộ header và tham số truy vấn nhận được; `/slow` ngủ theo tham số; `/status/{code}` trả mã tùy ý; `/upload` nhận thân. Tạo thêm **handler WebSocket giả** `MockWebSocketHandler.java` đăng ký ở `/ws`: chấp nhận bắt tay, ghi lại header và tham số truy vấn của yêu cầu bắt tay (để test đọc `X-User-Id`, `X-User-Roles`, kiểm tra không có `Authorization`/`access_token`), nhận một khung STOMP `CONNECT` và trả `CONNECTED`. Kèm `MockDownstreamApplication` cấu hình khởi động trên cổng ngẫu nhiên. Chỉ nằm trong `src/test`
- [X] T017 [P] Tạo `api-gateway/src/test/java/vn/giaodoan/gateway/support/RedisTestSupport.java`: container Redis qua Testcontainers (`redis:8`), cung cấp host/port cho `DynamicPropertySource`, có thao tác `set`, `del`, `stop`, `start`
- [X] T018 Tạo lớp cơ sở `api-gateway/src/test/java/vn/giaodoan/gateway/support/GatewayIntegrationTest.java` và `api-gateway/src/test/resources/application-test.yml`: khởi động gateway thật với `WebTestClient`, khóa công khai tạm từ T015, Redis từ T017, trỏ route test tới service giả T016 (phụ thuộc T015, T016, T017). **`WebTestClient` dùng chung tự gắn sẵn header `Authorization` với token hợp lệ (vai trò mặc định `CUSTOMER`) cho mọi yêu cầu**; test cần "không token" thì tự bỏ header (ví dụ phương thức `anonymous()`), test cần token khác thì ghi đè. Nhờ vậy test US2 không vỡ khi US3 bật xác thực. Có hàm kiểm chung `assertStandardError(response, status, code)` khẳng định bốn trường lỗi và `traceId` bằng `X-Correlation-Id`

**Checkpoint**: lỗi chuẩn và bộ test dùng được; các story bắt đầu được.

---

## Phase 3: User Story 1 - Dựng toàn bộ hạ tầng bằng một lệnh (Priority: P1) 🎯 MVP

**Goal**: `docker compose up -d --build` dựng PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`, `api-gateway`.

**Independent Test**: Trên máy sạch chạy lệnh, mọi dịch vụ healthy; 6 database và 6 tài khoản đúng; chỉ các cổng đã liệt kê mở ra `127.0.0.1`; dữ liệu giữ sau khi tắt/bật.

### Cài đặt

- [X] T019 [P] [US1] Tạo `.env.example`: `POSTGRES_PASSWORD=postgres_dev_pwd`, `REDIS_HOST`, `REDIS_PORT` (cổng mà **service** dùng để nối Redis: `6380` khi chạy từ IDE, compose đặt `6379` cho container), `EUREKA_URL`, `JWT_PUBLIC_KEY_LOCATION`, `CORS_ALLOWED_ORIGINS`, và các cổng **publish trên máy host** (`GATEWAY_PORT=8080`, `EUREKA_PORT=8761`, `POSTGRES_PORT=5434`, `REDIS_HOST_PORT=6380`, `KAFKA_PORT=9094`, `KAFKA_UI_PORT=8089`); mật khẩu chỉ theo mẫu `<tên>_dev_pwd` (FR-008)
- [X] T020 [P] [US1] Tạo `scripts/gen-dev-keys.ps1`: sinh cặp RSA 2048 vào `secrets/jwt-private.pem` và `secrets/jwt-public.pem` (dùng `openssl` của Git for Windows nếu có; nếu không, dùng cách khác và ghi lại; research.md mục 3 việc 7). Không ghi đè khóa đã có
- [X] T021 [US1] Tạo `docker-compose.yml` với dịch vụ `postgres`: `postgres:16`, mount `./database/postgres-init` vào `/docker-entrypoint-initdb.d`, volume `pgdata` cho `/var/lib/postgresql/data`, healthcheck `pg_isready`, publish `127.0.0.1:5434:5432`
- [X] T022 [US1] Thêm dịch vụ `redis` vào `docker-compose.yml`: `redis:8`, `--appendonly yes`, volume `redisdata`, healthcheck `redis-cli ping`, publish `127.0.0.1:${REDIS_HOST_PORT:-6380}:6379`
- [X] T023 [US1] Thêm dịch vụ `kafka` vào `docker-compose.yml`: `apache/kafka:4.3.1` chế độ KRaft, hai listener `INTERNAL` (`kafka:19092`) và `HOST` (`localhost:9094`), volume `kafkadata`, healthcheck, publish `127.0.0.1:9094:9094`
- [X] T024 [US1] Thêm dịch vụ `kafka-ui` vào `docker-compose.yml`: `ghcr.io/kafbat/kafka-ui` với **tag cụ thể** (tra trang phát hành chính thức; không dùng `latest`; research.md mục 3 việc 8), nối tới `kafka:19092`, `depends_on` Kafka healthy, **có `healthcheck`** (FR-006; kiểm xem image có `curl` hoặc `wget` rồi gọi đường health của ứng dụng; nếu image không có công cụ nào thì dùng cách khác và ghi lại), publish `127.0.0.1:8089:8080`
- [X] T025 [P] [US1] Tạo `discovery-server/Dockerfile`: build nhiều giai đoạn từ `maven:3-eclipse-temurin-21` bằng `mvn -pl discovery-server -am package -DskipTests`, chạy trên `eclipse-temurin:21-jre`; ngữ cảnh build là gốc kho mã
- [X] T026 [P] [US1] Tạo `api-gateway/Dockerfile` tương tự T025 cho `api-gateway`
- [X] T027 [US1] Thêm `discovery-server` và `api-gateway` vào `docker-compose.yml`; **`api-gateway` nằm trong profile `gateway`** (mặc định không dựng; `docker compose --profile gateway up -d --build` cho demo và kiểm thử tích hợp), `discovery-server` luôn dựng: build từ Dockerfile, healthcheck `curl -fsS http://localhost:8081/actuator/health`, `depends_on` với `condition: service_healthy` (gateway chờ Redis và discovery-server), gateway nhận `REDIS_HOST=redis`, `REDIS_PORT=6379`, `EUREKA_URL=http://discovery-server:8761/eureka`, mount `./secrets/jwt-public.pem` chỉ đọc vào `/run/secrets/jwt-public.pem`, `JWT_PUBLIC_KEY_LOCATION=file:/run/secrets/jwt-public.pem`; chỉ publish `127.0.0.1:8761:8761` (và `127.0.0.1:8080:8080` ở chế độ `gateway`), **không** publish cổng 8081
- [X] T028 [US1] Tạo `scripts/verify-infra.ps1`: kiểm 6 database (`identity_db`, `restaurant_db`, `order_db`, `payment_db`, `flashsale_db`, `notification_db`) tồn tại; mỗi `<service>_svc` kết nối được database của mình và bị từ chối ở database khác; `docker compose ps` chỉ liệt kê đúng các cổng publish ở `127.0.0.1` (chế độ mặc định 5 cổng: 8761, 5434, 6380, 9094, 8089; tham số `-WithGateway` thêm 8080, tổng 6 cổng); mỗi cổng host nối được bằng `Test-NetConnection`; kết nối kiểm tài khoản đi qua mạng (`-h postgres`) để kiểm cả mật khẩu; ở `-WithGateway` kiểm `/run/secrets` của `api-gateway` chỉ có `jwt-public.pem`; dữ liệu còn nguyên sau `docker compose down` rồi `up -d` ở **cả PostgreSQL** (ghi một dòng thử vào `identity_db` rồi đọc lại), **Redis** (một khóa thử) **và Kafka** (tạo một topic thử rồi liệt kê lại; FR-005)
- [X] T029 [US1] Chạy quickstart.md mục 3 và `scripts/verify-infra.ps1`; ghi kết quả. **Bấm giờ** từ lúc chạy `docker compose up -d --build` đến khi mọi dịch vụ healthy (không kể lần kéo image đầu tiên) và ghi lại; mục tiêu SC-001 là không quá 5 phút. Nếu thử với `pg-csdl` đang chạy thì xác nhận không đụng cổng 15432. **Kết quả 2026-10-29:** khởi động nguội (volume mới) 5 dịch vụ healthy sau 28 giây kể từ `up -d`, Kafka UI chậm nhất; `docker compose build` hai image mất khoảng 190 giây (tải dependency lần đầu, không tính vào SC-001); `scripts/verify-infra.ps1` đạt hết kiểm tra về database, cách ly tài khoản, 6 cổng chỉ bind 127.0.0.1, dữ liệu PostgreSQL/Redis/Kafka còn nguyên sau tắt/bật; `pg-csdl` (15432) và các container `exp-*` không bị đụng. **Quyết định sau checkpoint (sinh viên chọn hướng 1):** Compose mặc định không dựng `api-gateway` (chạy từ máy host); chế độ mặc định kỳ vọng 5 cổng, `scripts/verify-infra.ps1 -WithGateway` kỳ vọng 6 cổng và gateway healthy (kiểm ở T061). **Ghi nhận ở lần chạy gateway trong container:** `api-gateway` unhealthy vì `/actuator/health` ở cổng quản trị 8081 trả HTTP 401 (starter `oauth2-resource-server` bật bảo mật mặc định, chưa có chuỗi bảo mật riêng); xử lý ở T051–T054 và kiểm lại ở T061, không sửa ở Phase 3

**Checkpoint**: US1 chạy độc lập, là MVP của nền tảng.

---

## Phase 4: User Story 2 - Cổng duy nhất và tìm service qua đăng ký dịch vụ (Priority: P1)

**Goal**: Mọi yêu cầu vào `/api/<tên-service>/**`, cổng tìm service qua Eureka, cắt tiền tố, gắn mã truy vết, trả lỗi chuẩn.

**Independent Test**: Service giả nhận yêu cầu qua cổng, có `X-Correlation-Id`; route không tồn tại trả 404; service chưa đăng ký trả 503; service chậm trả 504; tất cả theo lỗi chuẩn.

### Tests (viết trước, phải thất bại trước khi cài đặt)

- [X] T030 [P] [US2] `api-gateway/src/test/java/vn/giaodoan/gateway/routing/RoutingIntegrationTest.java`: gọi `/api/<tên>/ping` (mặc định có token theo T018) tới service giả → 200 nguyên vẹn và đường dẫn service nhận được là `/ping` (đã cắt 2 đoạn); `/khong-co-route` **có token** → 404 (contracts/gateway-http.md mục 4); thân lỗi 404 có đúng bốn trường `code`, `message`, `timestamp`, `traceId`, `traceId` bằng `X-Correlation-Id` của phản hồi. Vế "không token → 401 với thân chuẩn" kiểm ở T040 vì cần `GatewayAuthenticationEntryPoint` (T050)
- [X] T031 [P] [US2] `api-gateway/src/test/java/vn/giaodoan/gateway/filter/CorrelationIdWebFilterTest.java`: không có header → sinh UUID; header không phải UUID → thay bằng UUID mới; UUID hợp lệ → giữ nguyên; service giả nhận cùng giá trị; thứ tự filter: `CorrelationIdWebFilter` chạy trước `CorsWebFilter` và trước `WebFilterChainProxy` của Spring Security
- [X] T032 [P] [US2] `api-gateway/src/test/java/vn/giaodoan/gateway/routing/LoadBalancedRoutingTest.java`: route `lb://<tên-service>` tìm được instance khai báo tĩnh trong profile test; service chưa có instance → 503 `SERVICE_UNAVAILABLE` (yêu cầu có token theo T018); **thêm một route mới chỉ bằng thuộc tính cấu hình test** (một `lb://<tên-mới>` kèm instance tĩnh, không sửa mã) rồi gọi được qua cổng (SC-006)
- [X] T033 [P] [US2] `api-gateway/src/test/java/vn/giaodoan/gateway/routing/DownstreamFailureTest.java`: (mặc định có token theo T018) `/slow` vượt thời gian chờ → 504 `GATEWAY_TIMEOUT`; service đóng kết nối **trước khi gửi phản hồi** (mock `/abort`) → 502 `BAD_GATEWAY` (ca đóng sau khi đã gửi đầu phản hồi là hạn chế đã biết ở contracts/gateway-http.md mục 4, không có test mong 502); không có chi tiết nội bộ trong thông điệp
- [X] T034 [P] [US2] `discovery-server/src/test/java/vn/giaodoan/discovery/DiscoveryServerApplicationTest.java`: ngữ cảnh khởi động được, đăng ký rồi gỡ một instance thử và danh sách phản ánh đúng

### Cài đặt

- [X] T035 [US2] Tra tài liệu Gateway WebFlux 2025.1.x và ghi vào research.md mục 3: tên thuộc tính timeout kết nối/phản hồi của HTTP client; thuộc tính discovery tĩnh (`SimpleDiscoveryClient`) cho profile test (kiểm chứng, việc 1 và 4)
- [X] T036 [US2] Khai báo 6 route trong `api-gateway/src/main/resources/application.yml` cho `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`: `lb://<tên>`, predicate `Path=/api/<tên>/**`, `StripPrefix=2`; cấu hình timeout theo T035
- [X] T037 [US2] Cấu hình profile test trong `api-gateway/src/test/resources/application-test.yml`: tắt Eureka, khai báo instance tĩnh cho từng tên service trỏ tới service giả T016, giữ nguyên route thật của T036
- [X] T038 [P] [US2] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/filter/AccessLogWebFilter.java`: ghi phương thức, **đường dẫn không kèm chuỗi truy vấn**, mã trạng thái, thời gian và `correlationId` tường minh trong thông điệp; không bật wiretap
- [X] T039 [US2] Chạy T030 đến T034; tất cả đạt. **Kết quả 2026-10-29:** `mvnw -pl discovery-server,api-gateway test` đạt: discovery-server 1 test; api-gateway 19 test, 1 bỏ qua có chủ đích (`CorrelationIdWebFilterTest.runsBeforeCorsFilter`, chưa có `CorsWebFilter`; sẽ chạy thật khi thêm CORS). Test được chạy trước khi cài đặt và thất bại (chưa có route), rồi mới cài T036, T038

**Checkpoint**: US1 và US2 chạy độc lập.

---

## Phase 5: User Story 3 - Cổng xác thực và chuyển danh tính (Priority: P1)

**Goal**: Chỉ cổng giải mã JWT RS256, kiểm tra thu hồi, gắn `X-User-Id`/`X-User-Roles`, phân quyền theo vai trò, chặn đường quản trị, CORS và WebSocket.

**Independent Test**: Token hợp lệ/sai/hết hạn/đã đăng xuất/bị khóa cho kết quả đúng; không có danh tính giả nào tới service; thứ tự chuỗi bảo mật đúng; WebSocket bắt tay đúng; không rò token trong log.

### Tests (viết trước, phải thất bại trước khi cài đặt)

- [X] T040 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/JwtAuthenticationTest.java`: token hợp lệ → qua; hết hạn, sai chữ ký, sai định dạng, thiếu `sub`, thiếu `jti`, thiếu `iat`, thuật toán không phải RS256 → 401 `UNAUTHENTICATED`; không có token → 401; **yêu cầu không token tới đường không tồn tại → 401** (không phải 404). Với mọi phản hồi 401: dùng `assertStandardError` của T018 để khẳng định thân có đúng bốn trường chuẩn và `traceId` **bằng** header `X-Correlation-Id` của chính phản hồi đó, cả khi người gọi tự gửi `X-Correlation-Id` hợp lệ lẫn khi không gửi **(Viết trước và thất bại đúng kỳ vọng ở nửa A; đã đạt ở T062 ngày 2026-10-31.)**
- [X] T041 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/RevocationTest.java` (dùng Redis thật T017): `auth:blacklist:{jti}` tồn tại → 401; `auth:user-revoked:{userId}` = `T` (epoch giây) và `iat` ≤ `T` → 401, `iat` > `T` → qua; Redis không trả lời (container tạm dừng bằng `RedisTestSupport.stop()`) → route cần đăng nhập trả 503 `SERVICE_UNAVAILABLE` **trong chưa tới 2 giây** (nhờ timeout 500ms của T008) và ghi log cảnh báo; **thêm ca Redis từ chối kết nối**: lớp test riêng cho `spring.data.redis.port` trỏ tới một cổng không có tiến trình nghe (không đụng container dùng chung) → cũng 503 trong chưa tới 2 giây và có log cảnh báo; ở cả hai ca route công khai vẫn 200 và không bị chậm **(Viết trước và thất bại đúng kỳ vọng ở nửa A; đã đạt ở T062 ngày 2026-10-31.)**
- [X] T042 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/IdentityHeaderTest.java`: service giả nhận `X-User-Id` bằng `sub` và `X-User-Roles` đúng định dạng "mã vai trò viết hoa, cách nhau bằng dấu phẩy, không khoảng trắng, không tiền tố" (ví dụ `CUSTOMER,MERCHANT`); `roles` rỗng; `X-User-Id: 999` và `X-User-Roles: ADMIN` do người gọi gửi bị xóa ở cả route công khai lẫn route đăng nhập **(Viết trước và thất bại đúng kỳ vọng ở nửa A; đã đạt ở T062 ngày 2026-10-31.)**
- [X] T043 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/RoleRuleTest.java`: route cấu hình yêu cầu `ADMIN`, token chỉ có `CUSTOMER` → 403 `FORBIDDEN` (kiểm bằng `assertStandardError` của T018, gồm `traceId`); token có `ADMIN` → qua **(Viết trước và thất bại đúng kỳ vọng ở nửa A; đã đạt ở T062 ngày 2026-10-31.)**
- [X] T044 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/SecurityChainOrderTest.java` (research.md mục 3 việc 13): token hết hạn tới route công khai → không 401; `/api/identity-service/actuator/health` không có token → 403 (không phải 401), có token → 403 (cả hai kiểm bằng `assertStandardError` của T018, gồm `traceId`); preflight `OPTIONS` có `Origin` hợp lệ tới route cần đăng nhập → không 401/403, có `Access-Control-Allow-Origin` và có `X-Correlation-Id`; `Access-Control-Expose-Headers` chứa `X-Correlation-Id` và bốn header `X-RateLimit-*`
- [X] T045 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/WebSocketHandshakeTest.java` (dùng `MockWebSocketHandler` của T016): bắt tay tới `/api/notification-service/ws` với `?access_token=` hợp lệ → thành công, handler giả ghi nhận `X-User-Id`, `X-User-Roles` đúng và nhận được khung `CONNECTED` sau `CONNECT`; thiếu token, token sai, token đã thu hồi → từ chối; `?access_token=` trên route không phải WebSocket → 401
- [X] T046 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/CredentialForwardingTest.java`: service giả `/echo` và `MockWebSocketHandler` không nhận header `Authorization` và không nhận tham số `access_token` (route thường lẫn WebSocket)
- [X] T047 [P] [US3] `api-gateway/src/test/java/vn/giaodoan/gateway/security/TokenLogLeakTest.java` (research.md mục 3 việc 10): trong test **nâng mức log lên DEBUG** cho `org.springframework.cloud.gateway`, `reactor.netty`, `org.springframework.security` và `vn.giaodoan.gateway`; gửi token trong `Authorization` và trong `?access_token=` (cả yêu cầu thành công lẫn bị từ chối); thu toàn bộ log bằng `OutputCaptureExtension` (hoặc appender) cùng thân phản hồi lỗi; khẳng định không dòng nào chứa chuỗi token

### Cài đặt

- [X] T048 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/JwtDecoderConfig.java`: bean `ReactiveJwtDecoder` từ khóa công khai (`public-key-location`), chỉ chấp nhận `RS256`, bắt buộc các claim `sub`, `jti`, `iat`, `exp` (contracts/auth-token.md mục 2)
- [X] T049 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/JwtRolesConverter.java`: chuyển claim `roles` (mảng) thành quyền `ROLE_<mã>` cho Spring Security
- [X] T050 [P] [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/GatewayAuthenticationEntryPoint.java` (401) và `GatewayAccessDeniedHandler.java` (403), ghi lỗi chuẩn qua `ErrorResponseWriter`
- [X] T051 [P] [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/DeniedPathsSecurityConfig.java`: `SecurityWebFilterChain` đứng đầu, `securityMatcher` = `app.gateway.denied-paths`, không có bộ xác thực, mọi yêu cầu → 403
- [X] T052 [P] [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/PublicPathsSecurityConfig.java`: chuỗi thứ hai, `securityMatcher` = `app.gateway.public-paths`, **không có** bộ xác thực bearer nên `Authorization` bị bỏ qua hoàn toàn, `permitAll`
- [X] T053 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/WebSocketSecurityConfig.java`: chuỗi thứ ba cho `app.gateway.ws-token-paths`, bộ chuyển đổi token đọc `access_token` trên URL hoặc header `Authorization`. Tra Javadoc Spring Security 7.1.x cho `ServerBearerTokenAuthenticationConverter` rồi ghi vào research.md (kiểm chứng, việc 5)
- [X] T054 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/DefaultSecurityConfig.java`: chuỗi cuối, bộ xác thực bearer chỉ nhận header; áp `app.gateway.role-rules` bằng quyền vai trò; mọi đường còn lại `authenticated` **Ghi chú 2026-10-31:** cùng tệp có thêm chuỗi `managementHealthChain` (order 0) cho `/actuator/health` chỉ ở cổng quản trị, nhận biết bằng `WebServerApplicationContext.hasServerNamespace(ctx, "management")`; không có nó thì mọi đường ở 8081 bị chuỗi mặc định chặn 401 và healthcheck Compose lỗi. Phần dùng chung của các chuỗi nằm ở `SecurityChains.java`.
- [X] T055 [P] [US5] `api-gateway/src/test/java/vn/giaodoan/gateway/ManagementHealthTest.java` và `discovery-server/src/test/java/vn/giaodoan/discovery/ManagementHealthTest.java`: cổng quản trị `8081` trả `UP`; cổng `8080` của gateway không phục vụ `/actuator/health`: **401 khi không token, 404 khi có token hợp lệ** (không bao giờ 200). *Thuộc US5 (scenario 3) nhưng đặt ở đây để kiểm cổng 8081 trước khi T027 và T062 dùng nó làm healthcheck của Compose.* **(Viết trước và thất bại đúng kỳ vọng ở nửa A; đã đạt ở T062 ngày 2026-10-31.)**
- [X] T056 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/RevocationChecker.java`: một lệnh `MGET auth:blacklist:{jti} auth:user-revoked:{sub}` qua `ReactiveStringRedisTemplate`; trả kết quả "bị thu hồi" theo quy tắc `iat` ≤ `T`; thêm giới hạn thời gian ngắn trên lời gọi (`Mono.timeout`, cùng cỡ 500ms của T008) để Redis treo cũng ra 503 nhanh; lỗi hoặc quá hạn → ngoại lệ ánh xạ sang 503 và ghi log cảnh báo
- [X] T057 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/security/RevocationWebFilter.java`: gắn sau bước xác thực trong chuỗi ba và bốn (không gắn vào chuỗi công khai và chuỗi bị chặn), dùng T056, trả 401 theo `GatewayAuthenticationEntryPoint`
- [X] T058 [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/filter/IdentityHeaderGlobalFilter.java` (`GlobalFilter`): luôn xóa `X-User-Id`, `X-User-Roles` do người gọi gửi (kể cả route công khai); **luôn xóa header `Authorization`** trước khi chuyển xuống service (kể cả route công khai); nếu có xác thực thì đặt `X-User-Id` = `sub` và `X-User-Roles` = các mã vai trò nối bằng dấu phẩy **Ghi chú 2026-10-31:** thêm `filter/AccessTokenQueryStripWebFilter.java` (order -90, sau `WebFilterChainProxy`) gỡ `access_token` khỏi URL của MỌI route (bản đầu chỉ đường `ws-token-paths`; sinh viên yêu cầu mở rộng, có test ở `CredentialForwardingTest`) TRƯỚC khi định tuyến, vì `TokenLogLeakTest` phát hiện log DEBUG của `RoutePredicateHandlerMapping` ghi nguyên URL kèm token (research.md việc 5, mục f). Chưa có task riêng cho tệp này; đã xử lý như phần của T047/T058.
- [X] T059 [P] [US3] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/config/CorsConfig.java`: `CorsWebFilter` với `@Order(Ordered.HIGHEST_PRECEDENCE + 1)` (ngay sau `CorrelationIdWebFilter` T012 và trước mọi chuỗi bảo mật), nguồn gốc lấy từ `app.gateway.cors.allowed-origins`, `exposedHeaders` lấy từ cấu hình T010
- [X] T060 [US3] Cập nhật route trong `api-gateway/src/main/resources/application.yml`: thêm route WebSocket `lb:ws://notification-service` cho `Path=/api/notification-service/ws/**` kèm `Header=Upgrade, websocket`, `StripPrefix=2`, `RemoveRequestParameter=access_token`. **Không** thêm filter xóa `Authorization` vào từng route (đã làm ở T058). Tra tài liệu Gateway WebFlux để xác nhận tên và cú pháp filter và predicate (kiểm chứng, việc 6 và 12) **Ghi chú 2026-10-31:** theo đúng task này, không thêm `RemoveRequestHeader=Authorization` vào route (T058 xóa `Authorization` ở mọi route); route WebSocket có `RemoveRequestParameter=access_token`.
- [X] T061 [US3] Thêm giá trị mặc định vào `api-gateway/src/main/resources/application.yml`: `app.gateway.public-paths` (hai đường VNPay tạm `/api/payment-service/vnpay/ipn` và `/api/payment-service/vnpay/return`), `denied-paths`, `ws-token-paths`, `role-rules` rỗng, `cors`. Sau khi thêm, chạy `docker compose up -d --build` và xác nhận bằng `docker compose ps` rằng `api-gateway` và `discovery-server` ở trạng thái **healthy** (healthcheck cổng 8081); nếu gateway không healthy vì cấu hình bảo mật chặn đường health ở cổng quản trị, sửa trước khi sang T062 (rủi ro này không lộ ở T029 vì lúc đó chưa có chuỗi bảo mật riêng) **Kết quả 2026-10-31:** `docker compose --profile gateway up -d --build --wait` thành công (164 giây gồm build image), cả 6 container healthy, `api-gateway` healthy qua cổng 8081; `scripts/verify-infra.ps1 -WithGateway -SkipRestart` đạt (6 cổng, `/run/secrets` chỉ có `jwt-public.pem`).
- [X] T062 [US3] Chạy T040 đến T047 và T055; tất cả đạt, và `GatewayErrorWebExceptionHandler` không ghi đè phản hồi 401/403 đã chuẩn. Với ngăn xếp đã chạy từ T061, thử gọi `http://localhost:8080/api/identity-service/ping` **không kèm token** và nhận 401 với thân lỗi chuẩn (route cần đăng nhập; trường hợp 503 khi service chưa đăng ký đã được T032 kiểm bằng token tạm vì tay không có token ký bằng khóa dev) **Kết quả 2026-10-31:** `mvnw -pl api-gateway test` 77 test, 0 lỗi, 0 bỏ qua (`runsBeforeCorsFilter` đã chạy thật). Trên ngăn xếp Compose: `GET http://localhost:8080/api/identity-service/ping` không token → 401 lỗi chuẩn; `GET :8080/actuator/health` → 401; `/api/identity-service/actuator/health` → 403.

**Checkpoint**: US1 đến US3 chạy độc lập; bảo mật cốt lõi hoàn tất.

---

## Phase 6: User Story 4 - Giới hạn tần suất và kích thước (Priority: P2)

**Goal**: Rate limit dùng chung qua Redis, khóa theo người dùng đã xác thực hoặc địa chỉ; giới hạn kích thước theo route (FR-031).

**Independent Test**: Một người dùng vượt 10 yêu cầu/giây (dồn tối đa 20) bị 429, người khác không bị ảnh hưởng, hết giây thì gọi lại được; route VNPay không bao giờ 429; thân vượt giới hạn route bị 413.

### Tests (viết trước, phải thất bại trước khi cài đặt)

- [X] T063 [P] [US4] `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/RateLimitTest.java`: người dùng A vượt `burstCapacity` `20` → có 429 `TOO_MANY_REQUESTS` với thân lỗi chuẩn; người dùng B vẫn 200; sau khi bộ đếm hồi thì A gọi lại được; có header `X-RateLimit-*`; sau các lần gọi, **khóa `request_rate_limiter.{user:<sub>}.tokens` và `.timestamp` tồn tại trong Redis** (bộ đếm nằm ở Redis, dùng chung giữa các bản sao cổng; FR-030); **bắt tay WebSocket** của một người dùng vượt ngưỡng → 429 trước khi nâng cấp giao thức, còn các khung STOMP sau bắt tay không bị đếm
- [X] T064 [P] [US4] `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/KeyResolverTest.java` (research.md mục 3 việc 15): gửi `X-User-Id` giả khác nhau từ cùng một người dùng đã xác thực → dùng chung một bộ đếm `user:<sub>`, không né được giới hạn; người chưa đăng nhập → khóa `ip:<địa chỉ>`
- [X] T065 [P] [US4] `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/PublicVnpayRouteTest.java`: gọi dồn dập 100 lần từ một địa chỉ tới hai route VNPay không kèm token → không có 429 và không có 401
- [X] T066 [P] [US4] `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/RequestSizeTest.java`: thân 2 MB tới route thường → 413 `PAYLOAD_TOO_LARGE` với thân lỗi chuẩn; thân 10 MB tới route upload mẫu → 200; thử cả `Content-Length` lẫn chunked (research.md mục 3 việc 2) **Kết quả 2026-10-31:** `Content-Length` vượt giới hạn → 413 chuẩn; **chunked không bị giới hạn** (hạn chế đã biết, research.md việc 2, contracts mục 5); test khẳng định đúng hành vi đó.
- [X] T067 [P] [US4] `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/RedisFailureRateLimitTest.java`, làm hai bước: (1) quan sát hành vi thực tế của `RequestRateLimiter` khi Redis dừng (chặn hay cho qua, mã trạng thái, thời gian phản hồi) và ghi vào research.md mục 3 (việc 3); (2) sau khi biết, cố định test **khẳng định đúng hành vi đã quan sát** (mã trạng thái, có hoặc không có thân lỗi chuẩn, giới hạn thời gian), để test thất bại nếu bản Gateway sau này đổi hành vi. Không để test chỉ "ghi lại" mà không khẳng định **Kết quả 2026-10-31:** Redis dừng → `RequestRateLimiter` cho qua (200, `X-RateLimit-Remaining: -1`, chậm ~500–600 ms); route cần đăng nhập → 503. Test khẳng định đúng hai hành vi này; ghi ở research.md việc 3.

### Cài đặt

- [X] T068 [US4] Tạo `api-gateway/src/main/java/vn/giaodoan/gateway/ratelimit/PrincipalOrIpKeyResolver.java` (`KeyResolver`): lấy người dùng từ principal của ngữ cảnh bảo mật, trả `user:<sub>`; chưa xác thực thì `ip:<địa chỉ nguồn>`; **không bao giờ đọc header `X-User-Id`**
- [X] T069 [US4] Cập nhật route trong `api-gateway/src/main/resources/application.yml`: mỗi route nghiệp vụ **và route WebSocket** khai báo `RequestRateLimiter` riêng (không dùng `default-filters`) với `redis-rate-limiter.replenishRate: 10`, `redis-rate-limiter.burstCapacity: 20`, `redis-rate-limiter.requestedTokens: 1`, `key-resolver: "#{@principalOrIpKeyResolver}"`, và trạng thái 429 theo tài liệu. **Route WebSocket có `RequestRateLimiter` cho bước bắt tay** (một lần bắt tay đếm như một yêu cầu; khung STOMP sau bắt tay không bị đếm). Hai route VNPay **không** có `RequestRateLimiter` **Ghi chú 2026-10-31:** route VNPay tách thành route riêng `payment-service-vnpay` (đứng trước `payment-service`, khớp `public-paths`) vì `RequestRateLimiter` gắn theo route; neo YAML `&size`/`&limit` để khỏi chép lại. Gateway 5.0.4 ghép mã route vào khóa Redis nên bộ đếm tính riêng cho mỗi route (research.md mục 4).
- [X] T070 [US4] Thêm `RequestSize` với `maxSize: 1MB` vào từng route trong `api-gateway/src/main/resources/application.yml`; thêm route upload mẫu trong `api-gateway/src/test/resources/application-test.yml` với `maxSize: 10MB` **Ghi chú 2026-10-31:** route upload mẫu 10MB khai báo bằng `RouteDefinitionLocator` trong `src/test/.../support/TestRoutesConfig.java` (cùng route công khai có giới hạn `/api/public-limited/**`), không đặt trong `application-test.yml`, vì danh sách `routes` ở tệp profile thay thế cả danh sách thật.
- [X] T071 [US4] Bảo đảm 413 và 429 có thân lỗi chuẩn: tạo `api-gateway/src/main/java/vn/giaodoan/gateway/filter/StandardErrorBodyFilter.java` (hoặc dùng cơ chế tương đương đã kiểm chứng) ghi thân JSON khi phản hồi 413/429 do filter của Gateway sinh ra thân rỗng **Ghi chú 2026-10-31:** `RequestSize` và `RequestRateLimiter` chỉ đặt mã rồi `setComplete()`; filter bọc phản hồi và ghi lỗi chuẩn ở `setComplete()`, đồng thời bỏ header `errorMessage` (chi tiết kích thước) của `RequestSize`. Header `X-RateLimit-*` được giữ.
- [X] T072 [US4] Ghi kết quả T066 (chunked) và T067 (Redis lỗi) vào research.md mục 3 và contracts/gateway-http.md nếu có hạn chế đã biết
- [X] T073 [US4] Chạy T063 đến T067; tất cả đạt, hạn chế đã biết (nếu có) được ghi lại **Kết quả 2026-10-31:** `mvnw -pl api-gateway test` 106 test, 0 lỗi, 0 bỏ qua. Hạn chế đã biết: chunked không bị `RequestSize` giới hạn; bộ đếm theo từng route; Redis dừng thì giới hạn cho qua.

**Checkpoint**: US1 đến US4 chạy độc lập.

---

## Phase 7: User Story 5 - Khung dùng chung cho service về sau (Priority: P2)

**Goal**: Build một lệnh, test từng module, health, ghi phiên bản, không có bí mật trong kho mã. Phần dự án cha và module đã làm ở Phase 1; test health đã làm ở T055.

**Independent Test**: `.\mvnw verify` thành công; `.\mvnw -pl api-gateway test` chỉ chạy module đó; quét bí mật sạch.

- [X] T074 [US5] Tạo `docs/phien-ban-cong-nghe.md` (FR-013): chạy `.\mvnw dependency:tree` cho hai module và ghi phiên bản đã dùng của Java, Spring Boot, Spring Cloud, Gateway, Eureka, Spring Security, Netty, Lettuce, Nimbus JOSE, Testcontainers; ghi tag image PostgreSQL, Redis, Kafka, Kafka UI, `eclipse-temurin`, `maven`; **với thẻ nổi (`postgres:16`, `redis:8`, `maven:3-eclipse-temurin-21`, `eclipse-temurin:21-jre`) ghi thêm phiên bản thực tế đã kéo về** (ví dụ `postgres --version`, `redis-server --version`, `mvn -v`, `java -version` trong container, và digest nếu lấy được); kèm nguồn và ngày tra cứu **Kết quả 2026-11-06:** tạo `docs/phien-ban-cong-nghe.md`: phiên bản lấy từ `dependency:tree` của hai module (Boot 4.1.2, Cloud 2025.1.4, Gateway 5.0.4, Eureka 5.0.3, Security 7.1.2, Netty 4.2.19.Final, Lettuce 7.5.2, Nimbus 10.9.1, Testcontainers 2.0.5). Thẻ nổi đã ghi bản thực tế và digest: `postgres:16` = 16.15, `redis:8` = 8.10.3, `maven:3-eclipse-temurin-21` = Maven 3.10.0 + Java 21.0.13, `eclipse-temurin:21-jre` = 21.0.12.1. Kafka: `kafka-topics.sh --version` trong container trả `4.3.1`.
- [X] T075 [P] [US5] Kiểm tra khung: `.\mvnw verify` build cả hai module; `.\mvnw -pl api-gateway test` chỉ chạy test module đó; trong `discovery-server/pom.xml` và `api-gateway/pom.xml` không có `<version>` khai báo tay cho thư viện đã được BOM quản lý (scenario 5: module mới chỉ cần khai báo) **Kết quả 2026-11-06:** `mvnw verify` xanh hai lần liên tiếp (discovery-server 2 test, api-gateway 106 test, 0 lỗi, 0 bỏ qua); `mvnw -pl api-gateway test` chỉ build và chạy module đó (106 test). Hai `pom.xml` chỉ có `<version>` của chính dự án (`0.0.1-SNAPSHOT` trong khối `<parent>`), không có phiên bản khai báo tay cho thư viện. Lần `verify` đầu có một lỗi chập chờn ở `RateLimitTest` (xem research.md mục 4, bộ đếm hồi token theo giây nguyên); đã sửa chặn trên trong test.
- [X] T076 [P] [US5] Kiểm tra bí mật (SC-008, FR-008): `git check-ignore .env secrets/` xác nhận bị loại. Quét `docker-compose.yml`, `.env.example`, `scripts/`, `README.md`, mã nguồn và cấu hình hai module, và `database/postgres-init/`: tìm `BEGIN PRIVATE KEY`, tệp `jwt-private.pem`, và mọi giá trị gán cho `password`/`PASSWORD`/`pwd`. **Chỉ cho phép mẫu mật khẩu dev `<tên>_dev_pwd`** (sáu mật khẩu trong `database/postgres-init/00-create-databases.sql` và `postgres_dev_pwd` trong `.env.example`); **mọi giá trị khác là lỗi** và làm task thất bại. Thư mục `docs/` (tài liệu thiết kế, có mật khẩu Admin seed dev) và hash BCrypt trong `database/identity-service/V2__seed_roles_admin.sql` nằm ngoài phạm vi quét, ghi rõ trong kết quả **Kết quả 2026-11-06:** `git check-ignore` xác nhận `.env`, `secrets/` và `secrets/jwt-private.pem` bị loại; `git ls-files` không có `.env`, `secrets/`, `*.pem`, `*.key`; `git grep "PRIVATE KEY"` ngoài `docs/`, `specs/`, `.specify/`, `.claude/` không có kết quả. Quét `password`/`pwd` trong `docker-compose.yml`, `.env.example`, `scripts/`, `README.md`, mã nguồn và POM hai module, `database/postgres-init/`: chỉ còn sáu mật khẩu `<tên>_dev_pwd` trong `00-create-databases.sql`, `postgres_dev_pwd` trong `.env.example` và `docker-compose.yml`, và mật khẩu dev ghép `${service}_dev_pwd` trong `verify-infra.ps1`; không có giá trị nào khác. Ngoài phạm vi quét (theo task): `docs/` và hash BCrypt trong `database/identity-service/V2__seed_roles_admin.sql`.
- [X] T077 [US5] Cập nhật `README.md`: cách chạy nhanh (`.env`, `gen-dev-keys.ps1`, `docker compose up -d --build`), cổng ngoài, `-Duser.timezone=UTC` khi chạy từ IDE, trỏ tới quickstart.md. Thêm mục **xử lý xung đột cổng** (đổi cổng host trong `.env`, hoặc tắt chương trình đang chiếm; nhắc `pg-csdl` dùng 15432 và bộ `exp-*` dùng 5433, 6379, 9092, 8088) và mục **xóa sạch dữ liệu**: `docker compose down -v`, bắt buộc sau khi sửa script khởi tạo database vì script chỉ chạy lần đầu **Kết quả 2026-11-06:** viết lại `README.md` (bản cũ còn là mô tả "gói tài liệu" và có đường dẫn script bị hỏng ký tự): bản đồ tài liệu, chạy nhanh hai chế độ, `-Duser.timezone=UTC`, bảng cổng ngoài, mục xung đột cổng, mục xóa sạch dữ liệu (`down -v`, bắt buộc sau khi sửa script khởi tạo database), trỏ tới quickstart.md.

---

## Phase 8: Polish & Cross-Cutting

- [X] T078 Chạy trọn quickstart.md (mục 2 đến 6) trên môi trường sạch (`docker compose down -v`, rồi `up -d --build`); ghi lại kết quả từng dòng của bảng kịch bản **Kết quả 2026-11-07:** `docker compose --profile gateway down -v` chỉ trên project `food-delivery` (3 volume `food-delivery_*` bị xóa; `pg-csdl`, các container `exp-*` và volume `exp-flashsale_pgdata18` còn nguyên). Chế độ mặc định: `up -d --build`, 5 dịch vụ healthy sau 94 giây (SC-001); `verify-infra.ps1` đạt (6 database, 6 tài khoản cách ly, đúng 5 cổng `127.0.0.1`, 8081 không publish, dữ liệu còn sau tắt/bật). Chế độ `gateway`: 6 dịch vụ healthy sau 59 giây; `verify-infra.ps1 -WithGateway` đạt (6 cổng, `/run/secrets` chỉ có `jwt-public.pem`). Kịch bản mục 5 chạy trên gateway thật trong container (JWT ký bằng khóa dev, chưa có service nghiệp vụ): 503 service chưa đăng ký; 404 có token, 401 không token cho đường lạ; 401 token hết hạn, sai chữ ký, `auth:blacklist`, `auth:user-revoked`; token cấp sau thời điểm khóa vẫn qua; actuator 403 cả có và không token; token hết hạn tới route VNPay không 401; preflight có `Access-Control-Allow-*` và `Expose-Headers`; WebSocket 401 / qua xác thực / 401 khi gửi cả hai; 40 yêu cầu song song của một người dùng có 10 lượt 429 còn người dùng khác không bị; 100 yêu cầu VNPay không 429; khóa Redis `request_rate_limiter.{identity-service.user:301}.tokens/.timestamp`; 2 MB → 413; dừng Redis: route đăng nhập 503 sau 0,51 giây; log gateway không chứa token. Không chạy được bằng gateway thật: kịch bản dùng service giả (header danh tính giả bị xóa, `Authorization` không được chuyển, route upload 10 MB); các kịch bản này đã có test tự động. Quickstart.md: sửa đường dẫn script bị hỏng ký tự (`scripts/verify-infra.ps1`).
- [X] T079 Đo thô SC-005: gọi 200 yêu cầu qua cổng tới service giả và xác nhận ít nhất 95% thêm không quá 50 ms so với gọi thẳng; ghi số liệu (không phải load test) **Kết quả 2026-11-07:** đo bằng test tạm (không commit) trong JVM test: 100 yêu cầu khởi động nóng, rồi 200 yêu cầu, mỗi yêu cầu một người dùng khác nhau (qua đủ xác thực, MGET thu hồi, giới hạn tần suất Redis), xen kẽ gọi thẳng service giả và qua cổng, tính hiệu từng cặp. Ba lần chạy: 100%, 100%, 99,5% yêu cầu thêm không quá 50 ms (ngưỡng 95%); thời gian thêm p50 9,3 / 10,0 / 16,7 ms, p95 12,6 / 12,7 / 24,6 ms, lớn nhất 22 / 18 / 104 ms. Gọi thẳng p50 2,3–4,4 ms. Máy dev Windows, Redis trong Testcontainers, không phải load test.
- [X] T080 Cập nhật `docs/tien-do-thiet-ke-csdl.md` theo CLAUDE.md: tính năng 001 đã xong gì, các quyết định mới (WebFlux, cổng ngoài 8080/8761/5434/6380/9094/8089, tiền tố `/api/<tên-service>`, claim token, `X-User-Roles`, token WebSocket qua `access_token`, xóa `Authorization` trước khi chuyển, rate limit áp cho bước bắt tay WebSocket) **Kết quả 2026-11-07:** thêm mục 10 "Tính năng 001 đã xong" vào `docs/tien-do-thiet-ke-csdl.md` (đã làm, bảng quyết định mới gồm hai chế độ chạy, bảo mật, rate limit, WebSocket, hạn chế đã biết, việc cho tính năng sau); cập nhật dòng đầu, mục 1.2, 5.7, 7 (thêm 4 lỗi), 8.
- [X] T081 Rà soát cuối: chạy `.\mvnw verify` và `scripts/verify-infra.ps1`; đối chiếu FR-001 đến FR-034 với kết quả test; ghi các hạn chế đã biết (Docker Desktop NAT cho `ip:`, kết nối WebSocket đang mở không bị ngắt khi token hết hạn, **lệch đồng hồ khi kiểm `exp`**: cổng chấp nhận độ lệch mặc định của Spring Security, tra giá trị thật khi làm và ghi vào research.md mục 4) **Kết quả 2026-11-07:** `mvnw verify` chạy 3 lần liên tiếp, cả 3 xanh (discovery-server 2 test, api-gateway 106 test, 0 lỗi, 0 bỏ qua). Một đợt chạy ba lần trước đó lộ thêm một test chập chờn (`RateLimitTest.firstRejected` chỉ thử 10 lần trong khi bộ đếm hồi 10 token mỗi lần qua ranh giới giây); đã nâng lên 30 lần rồi chạy lại cả ba lần. `verify-infra.ps1 -WithGateway` đạt. Bảng đối chiếu FR-001..FR-034 và SC-001..SC-011 ở `specs/001-nen-tang-he-thong/doi-chieu.md`: toàn bộ đạt, kèm các hạn chế đã biết. Độ lệch đồng hồ khi kiểm `exp` đã tra: 60 giây (hết hạn 55 giây trước vẫn qua, 65 giây trước 401), ghi ở research.md mục 4.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: không phụ thuộc, bắt đầu ngay.
- **Phase 2 (Foundational)**: sau Phase 1; chặn US2, US3, US4.
- **US1 (Phase 3)**: sau Phase 1 cho phần hạ tầng (T019 đến T024); T025 đến T029 cần gateway và discovery-server chạy được nên sau T008. Không cần Phase 2. Healthcheck của T027 dùng cổng 8081, được kiểm tự động ở T055.
- **US2 (Phase 4)**: sau Phase 2.
- **US3 (Phase 5)**: sau Phase 2 và nên sau US2 vì dùng route T036 và `ErrorResponseWriter`. T055 (health, nhãn US5) đứng ngay sau T054 theo yêu cầu của sinh viên; T061 là lần chạy đầu tiên của `docker compose up -d --build` khi gateway đã có đủ cấu hình bảo mật.
- **US4 (Phase 6)**: sau US3 (khóa đếm cần principal) và US2 (route).
- **US5 (Phase 7)**: T074 và T075 sau khi code ổn định; T076 độc lập.
- **Polish (Phase 8)**: sau tất cả story.

### Trong mỗi story

- Test viết trước và phải thất bại.
- `application.yml` là một tệp: các task sửa nó (T036, T060, T061, T069, T070) **không song song** với nhau.
- `docker-compose.yml` là một tệp: T021 đến T024 và T027 chạy tuần tự.
- `CorrelationIdWebFilter` (T012) và `CorsConfig` (T059) xếp thứ tự bằng `@Order`: mã truy vết → CORS → chuỗi bảo mật.
- `GatewayIntegrationTest` (T018) gắn token hợp lệ mặc định; test "không token" tự bỏ header.

### Parallel Opportunities

- Phase 1: T003, T004, T005, T006.
- Phase 2: T010, T011, T012, T015, T016, T017.
- US1: T019, T020, T025, T026.
- US2 tests: T030 đến T034. US3 tests: T040 đến T047. US4 tests: T063 đến T067.
- US3 cài đặt: T050, T051, T052, T059; T055 song song với các task cài đặt khác của US3.
- US5: T075, T076.

---

## Parallel Example: User Story 3

```text
# Viết tất cả test của US3 cùng lúc:
Task: "JwtAuthenticationTest in api-gateway/src/test/java/vn/giaodoan/gateway/security/JwtAuthenticationTest.java"
Task: "RevocationTest in api-gateway/src/test/java/vn/giaodoan/gateway/security/RevocationTest.java"
Task: "IdentityHeaderTest in api-gateway/src/test/java/vn/giaodoan/gateway/security/IdentityHeaderTest.java"
Task: "SecurityChainOrderTest in api-gateway/src/test/java/vn/giaodoan/gateway/security/SecurityChainOrderTest.java"

# Các cấu hình chuỗi bảo mật độc lập tệp:
Task: "DeniedPathsSecurityConfig"
Task: "PublicPathsSecurityConfig"
Task: "CorsConfig"
```

---

## Implementation Strategy

### MVP First (US1)

1. Phase 1: Setup.
2. US1: hạ tầng chạy bằng một lệnh (phần cổng chỉ cần khởi động được).
3. **Dừng và kiểm chứng** quickstart mục 3 trước khi sang phía gateway.

### Incremental Delivery

1. Setup + Foundational → nền sẵn sàng.
2. US1 → hạ tầng dev dùng được (MVP).
3. US2 → định tuyến và lỗi chuẩn.
4. US3 → xác thực và danh tính (quan trọng nhất về bảo mật).
5. US4 → giới hạn tần suất và kích thước.
6. US5 → hoàn thiện khung, tài liệu phiên bản, quét bí mật.

### Ghi chú

- Dừng sau mỗi checkpoint để sinh viên duyệt (constitution V). Không tự chạy `/speckit-implement`.
- Không có task nào chạy Flyway hay tạo bảng. Không có module Maven cho service giả.
- Mỗi mục "(kiểm chứng)" phải có kết quả ghi vào research.md trước khi coi task xong.
