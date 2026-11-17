---

description: "Danh sách task cho tính năng 002-tai-khoan"
---

# Tasks: Tài khoản và đăng nhập

**Input**: Tài liệu thiết kế trong `specs/002-tai-khoan/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/identity-api.md, contracts/gateway-delta.md, quickstart.md

**Tests**: Có. Sinh viên yêu cầu mỗi story có task test, và bốn test bắt buộc: đăng xuất khi access token vừa hết hạn dưới 60 giây (T058), đăng xuất bằng refresh token của người khác trả `400 INVALID_REFRESH_TOKEN` (T057), đăng ký trùng email (T034), mật khẩu ngoài ASCII 0x21–0x7E (T030, T031). Trong mỗi phase, test viết trước phần cài đặt và phải thất bại trước khi cài đặt.

**Organization**: Thứ tự do sinh viên chọn: (1) api-gateway trước; (2) khung identity-service; (3) các user story theo ưu tiên trong spec (US1, US2 là P1; US3, US4, US5 là P2). Phase 1 và Phase 2 không mang nhãn story theo quy tắc của Spec Kit.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: chạy song song được (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1 đến US5, theo spec.md
- Đường dẫn tính từ gốc kho mã `Source code/`

## Quy ước dùng trong task

- Module mới `identity-service`, groupId `vn.giaodoan`, gói Java `vn.giaodoan.identity`. Đường dẫn Java: `identity-service/src/main/java/vn/giaodoan/identity/...` và `identity-service/src/test/java/vn/giaodoan/identity/...`. Gói con theo plan.md: `config`, `user`, `session`, `outbox`, `auth`, `revocation`, `web`.
- **Không sửa `database/identity-service/V1__init_schema.sql`, `V2__seed_roles_admin.sql`; không tạo `V3`.** Khi tài liệu và SQL lệch thì theo SQL.
- Mọi tên thuộc tính, lớp, API của Spring Boot 4.1.2 / Spring Security 7.1.2 đánh dấu "(kiểm chứng)" phải tra tài liệu chính thức hoặc mã nguồn thư viện tại thời điểm làm, không dựa trí nhớ; ghi kết quả vào commit hoặc `docs/phien-ban-cong-nghe.md`.
- Mã và tên bằng tiếng Anh; thông báo lỗi cho người dùng bằng tiếng Việt đúng chữ trong `contracts/identity-api.md`.
- Mật khẩu, refresh token gốc, bản băm không bao giờ vào log, thông báo lỗi hay sự kiện.
- Chạy từ IDE/`mvnw` cần VM option `-Duser.timezone=UTC`. Test Testcontainers cần Docker Desktop đang chạy.
- Không làm: xác thực email (C01), quên mật khẩu, hồ sơ cá nhân/đổi mật khẩu, địa chỉ giao hàng, khóa/mở khóa tài khoản (UC30), đăng nhập Google, hồ sơ nhà hàng, giao diện, job phát outbox lên Kafka, `role-rules`.

---

## Phase 1: api-gateway (đứng trước identity-service)

**Purpose**: Bốn đường công khai, hai header danh tính mới, cập nhật cấu hình test của cổng. Đặc tả chi tiết: [contracts/gateway-delta.md](contracts/gateway-delta.md).

**Checkpoint**: `.\mvnw -pl api-gateway test` xanh, gồm test mới.

- [x] T001 [P] Tạo `api-gateway/src/test/java/vn/giaodoan/gateway/security/PublicIdentityPathsTest.java` (mở rộng `GatewayIntegrationTest`): với mỗi đường trong bốn đường `POST /api/identity-service/auth/register/customer`, `/auth/register/merchant`, `/auth/login`, `/auth/refresh` (tham số hóa): không token → 200 từ service giả; token hết hạn (`TestTokenFactory.token().expired()`) và token rác (`malformed()`) → vẫn 200, không 401; thân phản hồi của service giả không có `x-user-id`, `x-user-roles`, `x-token-id`, `x-token-expires-at`; gửi `X-User-Id: 999` và `X-Token-Id: x` giả → bị xóa; có `X-RateLimit-Remaining` (vẫn giới hạn tần suất, khóa `ip:`). Thêm: `POST /api/identity-service/auth/logout` không token → 401 `UNAUTHENTICATED` (dùng `assertStandardError`); token hợp lệ → 200 và có `x-user-id`; token đã thu hồi (khóa `auth:blacklist:{jti}` ghi vào Redis như `RevocationTest`) → 401; đường lạ `/api/identity-service/auth/other` không token → 401 (không công khai)
- [x] T002 [P] Sửa `api-gateway/src/test/java/vn/giaodoan/gateway/security/IdentityHeaderTest.java`: thêm test `X-Token-Id` bằng đúng `jti` và `X-Token-Expires-At` bằng đúng `exp` (epoch giây, dạng chuỗi) ở route cần đăng nhập, mỗi header đúng một giá trị; `X-Token-Id` và `X-Token-Expires-At` giả do người gọi gửi bị thay bằng giá trị từ token; route công khai (`/api/payment-service/vnpay/ipn`) không nhận cả hai kể cả khi người gọi gửi giả hoặc gửi token hợp lệ
- [x] T003 [P] Tạo `api-gateway/src/test/java/vn/giaodoan/gateway/security/LogoutRouteClockSkewTest.java`: kiểm tiền đề của TTL `max(exp − now, 0) + 60` ở research.md D6. (a) token hết hạn 30 giây trước (`TestTokenFactory.token().expiresAt(Instant.now().minusSeconds(30)).issuedAt(Instant.now().minusSeconds(930))`) gọi `POST /api/identity-service/auth/logout` → Gateway vẫn cho qua (200 từ service giả), `X-Token-Expires-At` nhỏ hơn thời điểm hiện tại; (b) cùng token nhưng khóa `auth:blacklist:{jti}` đã ghi vào Redis với TTL 60 giây → 401 `UNAUTHENTICATED`; (c) token hết hạn 90 giây trước → 401 dù không có khóa blacklist. **Nếu (a) thất bại (Gateway không chấp nhận độ lệch 60 giây) thì dừng và báo sinh viên**: công thức TTL ở research.md D6 dựa vào tiền đề này
- [x] T004 [P] Sửa `api-gateway/src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java`: thêm `/auth/**` vào danh sách đường của phương thức `echo` (trả lại phương thức, đường dẫn, header như `/echo`) để các đường `/auth/...` của identity-service tới được service giả
- [x] T005 Sửa `api-gateway/src/main/resources/application.yml`: thêm bốn đường chính xác vào `app.gateway.public-paths` (giữ hai đường VNPay): `/api/identity-service/auth/register/customer`, `/api/identity-service/auth/register/merchant`, `/api/identity-service/auth/login`, `/api/identity-service/auth/refresh`. Không dùng `/auth/**`; `/auth/logout` không có trong danh sách. Cập nhật chú thích đã nói "hai đường VNPay là TẠM"
- [x] T006 Sửa `api-gateway/src/test/resources/application-test.yml`: `public-paths` thay thế cả danh sách, nên chép đủ: hai đường VNPay, `/api/public-limited/**` và bốn đường identity-service của T005
- [x] T007 Sửa `api-gateway/src/main/java/vn/giaodoan/gateway/filter/IdentityHeaderGlobalFilter.java`: thêm hằng `TOKEN_ID = "X-Token-Id"` và `TOKEN_EXPIRES_AT = "X-Token-Expires-At"`; trong `forward` luôn `headers.remove` cả hai; khi `authentication` là JWT đã xác thực thì đặt `X-Token-Id` = `jti` và `X-Token-Expires-At` = `exp.getEpochSecond()` dạng chuỗi (lấy từ `Jwt` của `JwtAuthenticationToken`, kiểm chứng lớp). Route công khai không có xác thực nên không nhận. Cập nhật Javadoc của lớp. Không đổi claim, không đổi kiểm tra thu hồi
- [x] T008 Chạy `.\mvnw -pl api-gateway test`; T001 đến T003 phải đạt; sửa mọi test hiện có giả định danh sách `public-paths` chỉ gồm hai đường VNPay (nếu có). Ghi số test và kết quả vào cuối phase này bằng một dòng chú thích trong tệp này

> Kết quả T008 (2026-11-17): `.\mvnw -pl api-gateway test`: 132 test, 0 lỗi, 0 thất bại, BUILD SUCCESS. Test mới: `PublicIdentityPathsTest` 20 ca, `LogoutRouteClockSkewTest` 3 ca, `IdentityHeaderTest` thêm 3 ca (tổng 8). T003(a) đạt: Gateway chấp nhận token hết hạn 30 giây. Không có test cũ nào giả định danh sách `public-paths` chỉ có hai đường VNPay.

---

## Phase 2: Khung identity-service (blocking cho mọi story)

**Purpose**: Module Maven, cấu hình, Flyway V1/V2, ký JWT RS256, hạ tầng lỗi và tiện ích dùng chung.

**⚠️ CRITICAL**: Chưa story nào bắt đầu trước khi Phase 2 xong.

### Dự án và cấu hình

- [x] T009 Sửa `pom.xml` gốc: thêm `<module>identity-service</module>` sau `api-gateway`. **T009 và T011 làm cùng lúc, chung một commit**: thiếu `identity-service/pom.xml` thì Maven báo module con không tồn tại
- [x] T010 [P] Sửa `discovery-server/Dockerfile` và `api-gateway/Dockerfile`: thêm dòng `COPY identity-service/pom.xml identity-service/` cạnh các dòng `COPY .../pom.xml` hiện có (POM cha khai báo module mới; thiếu thì build Docker báo thiếu module, đã cảnh báo trong chú thích của hai tệp)
- [x] T011 Tạo `identity-service/pom.xml` (**làm cùng lúc với T009, chung một commit**): parent `food-delivery-parent` `0.0.1-SNAPSHOT` (`relativePath ../pom.xml`), artifactId `identity-service`. Dependencies (tên từ POM do start.spring.io sinh, research.md mục 1): `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `org.postgresql:postgresql` (runtime), `spring-boot-starter-data-redis`, `spring-boot-starter-actuator`, `spring-cloud-starter-netflix-eureka-client`, `org.springframework.security:spring-security-crypto`, `org.springframework.security:spring-security-oauth2-jose`; **không** `spring-boot-starter-security` hay `...-oauth2-resource-server`. Test: `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-flyway-test`, `spring-boot-starter-validation-test`, `spring-boot-starter-actuator-test`, `spring-boot-starter-data-redis-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-junit-jupiter`, `org.testcontainers:testcontainers-postgresql`. Không khai báo phiên bản (BOM quản lý; nếu `spring-security-crypto`/`-oauth2-jose` không được BOM quản lý thì dùng `spring-security-bom` và ghi lý do). `<build>`: `<resources>` gồm `src/main/resources` và thư mục `${project.basedir}/../database/identity-service` (chỉ `V*.sql`) với `<targetPath>db/migration</targetPath>`; `spring-boot-maven-plugin`
- [x] T012 Tạo `identity-service/src/main/java/vn/giaodoan/identity/IdentityServiceApplication.java` (`@SpringBootApplication` + `@ConfigurationPropertiesScan`)
- [x] T013 Tạo `identity-service/src/main/resources/application.yml`: `spring.application.name: identity-service`; `server.port: 8082`; `management.server.port: 8083`; `spring.datasource.url: ${IDENTITY_DB_URL:jdbc:postgresql://localhost:5434/identity_db}`, `username: identity_svc`, `password: ${IDENTITY_DB_PASSWORD:identity_dev_pwd}` (mật khẩu dev theo mẫu của 001, phải đổi trước khi demo); `spring.jpa.hibernate.ddl-auto: validate`, `open-in-view: false`, `properties.hibernate.jdbc.time_zone: UTC`; `spring.flyway.enabled: true`; `spring.data.redis.host: ${REDIS_HOST:localhost}`, `port: ${REDIS_PORT:6380}`, `timeout: 500ms`, `connect-timeout: 500ms`; `eureka.client.service-url.defaultZone: ${EUREKA_URL:http://localhost:8761/eureka}`; **`eureka.instance.prefer-ip-address: true`**; `app.security.access-token-ttl: 15m`, `refresh-token-ttl: 7d`, `blacklist-clock-skew: 60s`, `jwt-private-key-location: ${JWT_PRIVATE_KEY_LOCATION}` (không giá trị mặc định: thiếu biến thì service không khởi động). Chú thích ở đầu tệp: chạy từ IDE phải thêm `-Duser.timezone=UTC`
- [x] T014 Tạo `identity-service/src/main/java/vn/giaodoan/identity/config/SecurityProperties.java` (`@ConfigurationProperties("app.security")`, record): `Duration accessTokenTtl`, `Duration refreshTokenTtl`, `Duration blacklistClockSkew`, `Resource jwtPrivateKeyLocation`; mặc định mã khớp T013 (15 phút, 7 ngày, 60 giây)

### Hạ tầng test

- [x] T015 Tạo `identity-service/src/test/resources/application-test.yml` (`eureka.client.enabled: false`; không đặt datasource/redis/khóa, các giá trị này do `@DynamicPropertySource` đặt) và `identity-service/src/test/java/vn/giaodoan/identity/support/IdentityIntegrationTest.java`: lớp cơ sở `@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")`, khởi động một container `postgres:16` và một container `redis:8` dùng chung cho JVM test (Testcontainers 2.x, kiểm chứng API), sinh cặp RSA 2048 trong bộ nhớ, ghi khóa bí mật PKCS#8 PEM ra tệp tạm và đặt `app.security.jwt-private-key-location` tới tệp đó; giữ khóa công khai để test giải mã token. Cung cấp `JdbcTemplate`, `StringRedisTemplate`, `MockMvc`, hàm dọn dữ liệu giữa các test (xóa mọi `users` có email khác `admin@giaodoan.local`, `outbox_events`; cascade xóa `user_roles`, `refresh_tokens`; xóa khóa `auth:*` ở Redis)

### Flyway, ký JWT, bean dùng chung (test trước, cài đặt sau)

- [x] T016 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/FlywayMigrationTest.java`: ngữ cảnh khởi động được với `ddl-auto=validate`; `flyway_schema_history` có đúng hai dòng version `1` và `2`, cả hai thành công; bảng `roles` có ba dòng (1 `CUSTOMER`, 2 `MERCHANT`, 3 `ADMIN`); có đúng một tài khoản `admin@giaodoan.local` trạng thái `ACTIVE`, vai trò `ADMIN`, `phone` NULL. Test này cũng xác nhận Maven đã đặt `V1`, `V2` vào `target/classes/db/migration`
- [x] T017 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/ManagementEndpointTest.java`: `/actuator/health` trả `UP` ở cổng quản trị (đặt `management.server.port` ngẫu nhiên trong test, hoặc kiểm giá trị thuộc tính `8083`), và một kiểm thuộc tính `eureka.instance.prefer-ip-address` bằng `true` (đọc từ `Environment`)
- [x] T018 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/AccessTokenServiceTest.java` (đơn vị, không Spring): dựng `AccessTokenService` với cặp RSA sinh tạm và `Clock` cố định; giải mã bằng khóa công khai (`NimbusJwtDecoder`): header `alg = RS256`; tập claim **đúng năm khóa** `sub`, `roles`, `jti`, `iat`, `exp` (không `iss`, `aud`, `email`); `sub` là chuỗi mã người dùng; `roles` là mảng chuỗi; `exp − iat = 900`; `iat` là số nguyên giây (đồng hồ có phần nano giây vẫn cho `iat` nguyên giây); hai lần cấp có `jti` khác nhau (UUID); token ký bằng khóa khác bị bộ giải mã khóa công khai từ chối
- [x] T019 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/config/PasswordEncoderTest.java`: bean `PasswordEncoder` là BCrypt cost 10; `matches("Admin@123", <bản băm của admin ở V2 đọc từ DB>)` đúng; `matches` sai mật khẩu trả `false`; hai lần `encode` cùng mật khẩu cho hai chuỗi khác nhau
- [x] T020 **Phụ thuộc T022** (`AccessTokenService` cần bean `Clock`; làm T022 trước). Tạo `identity-service/src/main/java/vn/giaodoan/identity/config/JwtKeyConfig.java` (gói `config`) và `identity-service/src/main/java/vn/giaodoan/identity/auth/AccessTokenService.java` (gói `auth`): đọc khóa bí mật PKCS#8 từ `SecurityProperties.jwtPrivateKeyLocation` (kiểm chứng API đọc PEM của Spring Security 7.1.2, ví dụ `RsaKeyConverters.pkcs8()`), dựng `RSAKey` (khóa công khai suy ra từ khóa bí mật dạng CRT) và bean `JwtEncoder` (`NimbusJwtEncoder`); `AccessTokenService.issue(Long userId, List<String> roles)` trả `IssuedAccessToken(String token, long expiresInSeconds)`: `JwtClaimsSet` có đúng năm claim của T018, `iat = clock.instant().truncatedTo(SECONDS)`, `exp = iat + accessTokenTtl`, `jti = UUID.randomUUID()`, header `JwsAlgorithm.RS256`. Không claim nào khác
- [x] T021 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/config/DevKeyFileTest.java`: nếu tồn tại `secrets/jwt-private.pem` (dùng `Assumptions.assumeTrue`) thì `JwtKeyConfig` đọc được tệp đó (khóa dev do `scripts/gen-dev-keys.ps1` sinh) và token ký ra giải mã được bằng `secrets/jwt-public.pem`
- [x] T022 **Làm trước T020** (T020 phụ thuộc T022). Tạo `identity-service/src/main/java/vn/giaodoan/identity/config/CoreBeans.java`: bean `Clock` (`Clock.systemUTC()`) và `PasswordEncoder` = `new BCryptPasswordEncoder(10)` (từ `spring-security-crypto`)

### Lỗi, tiện ích dùng chung

- [x] T023 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/web/GlobalExceptionHandlerTest.java` (MockMvc standalone cùng controller giả đặt trong `src/test`): lỗi nghiệp vụ `ApiException` ra đúng mã HTTP và bốn trường `code`, `message`, `timestamp`, `traceId`; `errors[]` có `field`, `message` khi là lỗi theo trường; `traceId` bằng header `X-Correlation-Id` nếu có, sinh UUID nếu thiếu; thân JSON hỏng hoặc sai kiểu → 400 `VALIDATION_ERROR`; phương thức sai → 405; lỗi không dự kiến → 500 `INTERNAL_ERROR` với thông báo chung, không lộ tên lớp hay chuỗi ngoại lệ; `Content-Type: application/json`
- [x] T024 Tạo trong `identity-service/src/main/java/vn/giaodoan/identity/web/`: `ErrorCode` (enum: `VALIDATION_ERROR`, `CONFLICT`, `INVALID_CREDENTIALS`, `INVALID_REFRESH_TOKEN`, `ACCOUNT_LOCKED`, `SERVICE_UNAVAILABLE`, `INTERNAL_ERROR`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`: mười mã), `ApiError` (record bốn trường + `errors` chỉ xuất hiện khi không rỗng), `FieldError(field, message)`, `ApiException(HttpStatus, ErrorCode, message, List<FieldError>)`, `GlobalExceptionHandler` (`@RestControllerAdvice`; map `ApiException`, `HttpMessageNotReadableException`, `MethodArgumentNotValidException`/lỗi ràng buộc → `VALIDATION_ERROR` theo từng trường, mọi lỗi 4xx của khung Spring MVC (`ErrorResponse`) giữ mã HTTP: 404 `NOT_FOUND`, `HttpRequestMethodNotSupportedException` → 405 `METHOD_NOT_ALLOWED`, 415 `UNSUPPORTED_MEDIA_TYPE` (thông báo chung "Yêu cầu không hợp lệ"), `Exception` → 500 và log lỗi **không kèm thân yêu cầu**). Định dạng theo `contracts/identity-api.md` mục 5
- [x] T025 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/web/ClientInfoTest.java`: `userAgent` cắt còn 255 ký tự, thiếu header → `null`; `ipAddress` lấy **phần tử cuối** của `X-Forwarded-For` (`"1.2.3.4, 10.0.0.9"` → `10.0.0.9`, cắt khoảng trắng), thiếu header thì `getRemoteAddr()`, cắt còn 45 ký tự
- [x] T026 Tạo `identity-service/src/main/java/vn/giaodoan/identity/web/ClientInfo.java`: tạo từ `HttpServletRequest`, hai trường `userAgent` (≤255) và `ipAddress` (≤45) theo T025
- [x] T027 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/InputNormalizerTest.java`: email `"  Khach@Example.COM "` → `"khach@example.com"` (`trim` + `toLowerCase(Locale.ROOT)`); `null` → `null`; số điện thoại `"0901 234 567"`, `"0901.234.567"`, `" 0901234567 "`, `"0901 234.567"` → `"0901234567"`; `"+84901234567"` và `"0901-234-567"` giữ nguyên dấu lạ (không bị làm "sạch" thành hợp lệ); họ tên cắt khoảng trắng hai đầu
- [x] T028 Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/InputNormalizer.java`: `email(String)`, `phone(String)` (bỏ khoảng trắng và dấu `.` rồi trả chuỗi, không sửa ký tự khác), `fullName(String)`. Dùng chung cho đăng ký và đăng nhập

**Checkpoint**: `.\mvnw -pl identity-service test` xanh với các test của Phase 2. Service khởi động được từ `mvnw` với biến môi trường như quickstart.md mục 2 và Flyway chạy `V1`, `V2`.

---

## Phase 3: User Story 1 - Khách vãng lai đăng ký tài khoản khách hàng (Priority: P1) 🎯 MVP

**Goal**: `POST /auth/register/customer` tạo tài khoản `CUSTOMER` `ACTIVE`, không token, ghi `UserRegistered` vào outbox cùng giao dịch.

**Independent Test**: Gửi đăng ký hợp lệ; tài khoản có vai trò khách hàng, `ACTIVE`, mật khẩu băm BCrypt, phản hồi không có token, đúng một dòng `outbox_events` `PENDING`.

### Tests for User Story 1 ⚠️ viết trước, phải thất bại trước khi cài đặt

- [x] T029 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/PasswordRulesTest.java` (đơn vị, tham số hóa) cho quy tắc `^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$`. **Hợp lệ**: đúng 8 ký tự (`"abcdefg1"`), đúng 64 ký tự, chỉ gồm ký tự biên `!` (0x21) và `~` (0x7E) kèm một chữ cái và một chữ số (`"!!!!!!a1"`, `"~~~~~~a1"`), có ký hiệu (`"Admin@123"`, `"p4ss#w0rd!"`). **Không hợp lệ**: 7 ký tự, 65 ký tự, rỗng, `null`, chỉ chữ cái, chỉ chữ số, chữ cái chỉ có dấu (`"áàảã1234"`)
- [x] T030 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/PasswordOutsideAsciiTest.java` (đơn vị, tham số hóa; **test bắt buộc: mật khẩu ngoài ASCII 0x21–0x7E**): mỗi mật khẩu sau đều bị từ chối dù đủ độ dài và có chữ cái lẫn chữ số: có dấu cách thường (`"mat khau123"`), dấu cách đầu/cuối (`" matkhau123"`, `"matkhau123 "`), tab (0x09), xuống dòng, DEL (0x7F), ký tự điều khiển (0x01), chữ có dấu (`"mậtkhẩu123"`, `"Matkhau1é"`), emoji (`"matkhau123😀"`), khoảng trắng không ngắt (U+00A0), chữ số toàn chiều rộng (`"abcdefg１"`), ký tự CJK. Kiểm thêm: thông báo lỗi chứa đủ quy tắc "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số"
- [x] T031 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RegistrationValidationTest.java` (tích hợp, MockMvc): `POST /auth/register/customer` với từng lỗi → `400 VALIDATION_ERROR`, `errors[].field` đúng, **không tạo user, `user_roles` hay `outbox_events`**: `fullName` thiếu/rỗng/toàn khoảng trắng/101 ký tự; `email` thiếu, `"khong-co-a"`, `"a@b"`, 256 ký tự; `phone` thiếu, `"090123456"` (9 số), `"09012345678"` (11 số), `"1901234567"` (không bắt đầu bằng 0), `"+84901234567"`, `"0901-234-567"`, `"09O1234567"` (chữ O); `password` thiếu và một mẫu mật khẩu ngoài ASCII (`"mậtkhẩu123"`) với thông báo nêu rõ quy tắc (dùng đúng chuỗi của T030). Nhiều lỗi cùng lúc → `errors[]` có đủ từng trường. Thứ tự: dữ liệu sai cộng email trùng → `400`, không phải `409`. Phản hồi không chứa mật khẩu đã gửi
- [x] T032 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RegisterCustomerTest.java` (tích hợp): đăng ký thành công `201`, thân đúng `{id, email, fullName, roles:["CUSTOMER"]}` và **không có** `accessToken`, `refreshToken`; `email` lưu chữ thường dù gửi `"  A@Example.COM "`; `phone` lưu `0901234567` dù gửi `"0901 234.567"`; `users.status = 'ACTIVE'` (không `UNVERIFIED`), `email_verified_at` NULL, `password_hash` bắt đầu bằng `$2a$` hoặc `$2b$`, khác mật khẩu gửi và `matches` đúng; đúng một dòng `user_roles` trỏ `roles.code = 'CUSTOMER'`; gửi kèm `"role":"ADMIN"` và `"roles":["ADMIN"]` vẫn `201` và chỉ có vai trò `CUSTOMER` (kiểm chứng Jackson 3 bỏ qua trường lạ); không có dòng `roles` mới
- [x] T033 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RegistrationOutboxTest.java` (tích hợp): sau đăng ký thành công có **đúng một** dòng `outbox_events` với `aggregate_type='User'`, `aggregate_id` = mã người dùng dạng chuỗi, `event_type='UserRegistered'`, `topic='user-events'`, `status='PENDING'`, `retry_count=0`, `sent_at` NULL; `payload` JSON có đúng năm khóa `eventId` (bằng `outbox_events.id`), `userId`, `email`, `fullName`, `role` (`CUSTOMER`) và **không có** `phone`, `password`, `passwordHash`; không có dòng nào đổi sang `SENT` sau vài giây (không có job phát)
- [x] T034 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/DuplicateRegistrationTest.java` (tích hợp; **test bắt buộc: đăng ký trùng email**): đăng ký lần 1 `201`; lần 2 cùng email viết khác chữ hoa và có khoảng trắng (`" KHACH@example.com "`) → `409 CONFLICT`, `errors` có `{field:"email", message:"Email đã được dùng"}`; không tạo thêm `users`, `user_roles`, `outbox_events` (số dòng không đổi); trùng số điện thoại khác dạng nhập (`"0901.234.567"` so với đã lưu `0901234567`) → `409`, `errors` có `{field:"phone", message:"Số điện thoại đã được dùng"}`; trùng cả hai → `errors` có cả hai trường; email trùng với tài khoản Admin seed `admin@giaodoan.local` → `409`; **hai yêu cầu song song cùng email** (ít nhất 8 luồng, `CountDownLatch`, số điện thoại khác nhau) → đúng một `201`, các yêu cầu còn lại `409` (không `500`), sau đó có đúng một user và một dòng outbox cho email đó
- [x] T035 [P] [US1] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RegistrationAtomicityTest.java` (tích hợp): dùng `@MockitoSpyBean` (kiểm chứng tên chú thích của Spring Boot 4.1.2) trên `OutboxEventRepository` để ném ngoại lệ khi `save`; đăng ký trả `500 INTERNAL_ERROR` (thông báo chung) và **không còn** dòng `users`, `user_roles`, `outbox_events` nào của email đó (giao dịch hủy cả ba, SC-007); sau đó bỏ giả lập và đăng ký lại cùng email thành công `201`

### Implementation for User Story 1

- [x] T036 [P] [US1] Tạo trong `identity-service/src/main/java/vn/giaodoan/identity/user/`: `RoleCode` (enum `CUSTOMER`, `MERCHANT`, `ADMIN`), `UserStatus` (enum `UNVERIFIED`, `ACTIVE`, `LOCKED`), `Role` (bảng `roles`: `id` `Short` khóa chính không tự sinh; `code` `@Enumerated(EnumType.STRING)` `RoleCode`; `name` `String`; chỉ đọc), `RoleRepository` (`findByCode`)
- [x] T037 [US1] Tạo `identity-service/src/main/java/vn/giaodoan/identity/user/User.java` và `UserRepository.java` theo data-model.md: bảng `users`; `id` `Long` `GenerationType.IDENTITY`; `email` `String` "Đã chuẩn hóa chữ thường, duy nhất (`uq_users_email`, `ck_users_email_lc`); tối đa 255"; `passwordHash` `String` (`password_hash`, BCrypt cost 10); `fullName` `String` "Bắt buộc, tối đa 100"; `phone` `String` "10 chữ số liền (đã chuẩn hóa); duy nhất khi khác NULL (`uq_users_phone`)", Admin seed có NULL; `status` `@Enumerated(EnumType.STRING)` `UserStatus` "Mã đặt `ACTIVE` tường minh khi tạo (mặc định cột là `UNVERIFIED`)"; `lockedAt` `Instant` (chỉ đọc, `locked_at`); `lastLoginAt` `Instant`; `createdAt`, `updatedAt` `Instant` (`TIMESTAMPTZ`, đặt bằng `Clock`); `version` `Integer` `@Version`; `@ManyToMany(fetch = LAZY)` `Set<Role> roles` qua `@JoinTable(name="user_roles", joinColumns user_id, inverseJoinColumns role_id)` (không ánh xạ `assigned_at`, DB có mặc định). Không ánh xạ `google_id`, `avatar_url`, `email_verified_at`, `locked_reason`, `locked_by`. `UserRepository`: `existsByEmail`, `existsByPhone`, `findByEmail`. Phương thức tĩnh/factory tạo tài khoản **luôn gán `UserStatus.ACTIVE`**
- [x] T038 [P] [US1] Tạo trong `identity-service/src/main/java/vn/giaodoan/identity/outbox/`: `OutboxStatus` (enum `PENDING`, `SENT`, `FAILED`), `OutboxEvent` (bảng `outbox_events`: `id` `UUID` sinh trong ứng dụng; `aggregateType`, `aggregateId`, `eventType`, `topic` `String`; `payload` `String` với `@JdbcTypeCode(SqlTypes.JSON)` (kiểm chứng để `ddl-auto=validate` qua với cột `JSONB`); `status` `@Enumerated(EnumType.STRING)`; `retryCount` `Short`; `lastError`; `createdAt`, `sentAt` `Instant`), `OutboxEventRepository`, `UserRegisteredPayload` (record `eventId`, `userId`, `email`, `fullName`, `role`) và phương thức tạo `OutboxEvent` `UserRegistered` ở trạng thái `PENDING`, `topic` `user-events`, `aggregate_type` `User`. Tạo chuỗi JSON của `payload` bằng bean `JsonMapper` của Spring Boot (tiêm vào, kiểm chứng tên lớp Jackson 3), **không ghép chuỗi bằng tay**. Không `@Scheduled`, không thêm `spring-kafka`
- [x] T039 [US1] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/PasswordRules.java` (regex T029, thông báo lỗi đúng chuỗi của T030) và `RegistrationValidator.java` (nhận dữ liệu đã chuẩn hóa, trả `List<FieldError>`: `fullName` bắt buộc ≤100; `email` đúng định dạng ≤255 (regex gồm một `@` và tên miền có dấu chấm, không có khoảng trắng); `phone` khớp `^0\d{9}$` thông báo "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0"; `password` theo `PasswordRules`). Không dùng chú thích Bean Validation cho các trường này vì phải kiểm sau khi chuẩn hóa
- [x] T040 [US1] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/RegisterRequest.java` (record `fullName`, `email`, `phone`, `password`; **không có trường vai trò**), `RegistrationResponse.java` (record `id`, `email`, `fullName`, `roles`) và `RegistrationService.java` (`@Transactional`): chuẩn hóa bằng `InputNormalizer` → `RegistrationValidator` (lỗi → `ApiException` 400 `VALIDATION_ERROR`) → kiểm `existsByEmail`/`existsByPhone` (gộp cả hai trường vào một `409 CONFLICT`) → băm mật khẩu → lưu `User` (`ACTIVE`) + gán vai trò theo tham số `RoleCode` → lưu `OutboxEvent` `UserRegistered` (payload không có `phone`/mật khẩu; tạo JSON bằng bean `JsonMapper` của Spring Boot, không ghép chuỗi) trong **cùng giao dịch**. Bắt `DataIntegrityViolationException` do `uq_users_email`/`uq_users_phone` (nhận biết theo tên ràng buộc, kiểm chứng cách lấy tên ràng buộc từ ngoại lệ Hibernate 7) và đổi thành `409 CONFLICT` theo đúng trường. Không log thân yêu cầu
- [x] T041 [US1] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/AuthController.java` (`@RestController`, `@RequestMapping("/auth")`) với `POST /auth/register/customer` → `201` + `RegistrationResponse`, gọi `RegistrationService` với `RoleCode.CUSTOMER`. Nếu Jackson 3 báo lỗi trường lạ ở T032 (gửi kèm `role`/`roles`) thì đặt thuộc tính bỏ qua trường lạ trong `identity-service/src/main/resources/application.yml`, **không đổi DTO**; tên thuộc tính của Spring Boot 4.1.2 phải kiểm chứng (tài liệu chính thức hoặc mã nguồn), không đoán. Chạy T029 đến T035 và sửa cho đến khi xanh

**Checkpoint**: US1 chạy và kiểm chứng độc lập (quickstart mục "US1").

---

## Phase 4: User Story 2 - Người dùng đăng nhập và nhận phiên đăng nhập (Priority: P1)

**Goal**: `POST /auth/login` cấp access token (15 phút) và refresh token (7 ngày), tạo phiên cho thiết bị; không lộ email có tồn tại; từ chối tài khoản khóa.

**Independent Test**: Đăng nhập bằng tài khoản mới và Admin seed; token giải mã được bằng khóa công khai; lỗi sai email và sai mật khẩu giống hệt nhau.

### Tests for User Story 2 ⚠️

- [x] T042 [P] [US2] Tạo `identity-service/src/test/java/vn/giaodoan/identity/session/RefreshTokenGeneratorTest.java` (đơn vị): token gốc dài 43 ký tự Base64URL không đệm (`[A-Za-z0-9_-]{43}`), từ 32 byte; 1000 lần sinh không trùng; `hash(token)` là 64 ký tự hex thường, ổn định (cùng đầu vào cùng kết quả), khác với token gốc, bằng SHA-256 chuẩn (so với giá trị mẫu tính sẵn)
- [x] T043 [P] [US2] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LoginTest.java` (tích hợp): đăng ký rồi đăng nhập → `200` với `tokenType="Bearer"`, `expiresIn=900`, `refreshExpiresIn=604800`, `user.roles=["CUSTOMER"]`; `accessToken` giải mã được bằng khóa công khai (khóa test), đúng năm claim, `sub` = mã người dùng, `roles` khớp, `exp − iat = 900`; Admin seed `admin@giaodoan.local` / `Admin@123` đăng nhập được với `roles=["ADMIN"]` (đăng nhập **không** áp quy tắc mật khẩu của đăng ký); email đăng nhập viết hoa và có khoảng trắng vẫn khớp; trong `refresh_tokens` có đúng một dòng mới với `user_id` đúng, `token_hash` 64 ký tự hex và **khác** `refreshToken` trả về, `expires_at` ≈ now + 7 ngày (sai số ≤ 1 phút), `revoked_at` NULL, `user_agent` bằng header gửi, `ip_address` bằng phần tử cuối của `X-Forwarded-For`; `users.last_login_at` được đặt; đăng nhập hai lần → hai dòng `refresh_tokens` với hai token khác nhau (mỗi thiết bị một phiên, FR-015, spec US2 kịch bản 7); không có chuỗi `refreshToken` gốc nào trong bất kỳ cột nào của `refresh_tokens`
- [x] T044 [P] [US2] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LoginFailureTest.java` (tích hợp): email không tồn tại và email tồn tại nhưng sai mật khẩu → cùng `401`, cùng `code=INVALID_CREDENTIALS`, cùng `message="Email hoặc mật khẩu không đúng"`, cùng cấu trúc thân (chỉ `timestamp`/`traceId` khác; SC-002); tài khoản `LOCKED` (đặt tay bằng `JdbcTemplate`: `status='LOCKED', locked_at=now()`) đăng nhập đúng → `403 ACCOUNT_LOCKED` "Tài khoản đã bị khóa" và **không tạo** dòng `refresh_tokens`; tài khoản `LOCKED` sai mật khẩu → `401 INVALID_CREDENTIALS` (không lộ trạng thái khóa); mật khẩu dài hơn 64 ký tự → `401 INVALID_CREDENTIALS` (không `500`); thiếu `email` hoặc `password`, hoặc email dài hơn 255 → `400 VALIDATION_ERROR`; phản hồi không chứa mật khẩu đã gửi
- [x] T045 [P] [US2] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LoginTimingEqualizationTest.java` (đơn vị, Mockito): khi email không tồn tại, `LoginService` vẫn gọi `PasswordEncoder.matches` đúng một lần với bản băm giả (dựng lúc khởi động, cùng cost 10) rồi trả `INVALID_CREDENTIALS`; khi mật khẩu dài hơn 64 ký tự cũng gọi `matches` một lần với bản băm giả; khi email tồn tại thì gọi `matches` một lần với bản băm thật (FR-012)

### Implementation for User Story 2

- [x] T046 [P] [US2] Tạo `identity-service/src/main/java/vn/giaodoan/identity/session/RefreshTokenGenerator.java`: `generate()` = 32 byte từ `SecureRandom` mã hóa Base64URL không đệm; `hash(String)` = SHA-256 dạng hex thường 64 ký tự (`CHAR(64)`)
- [x] T047 [US2] Tạo `identity-service/src/main/java/vn/giaodoan/identity/session/RefreshToken.java` và `RefreshTokenRepository.java` theo data-model.md: bảng `refresh_tokens`; `id` `Long` identity; `userId` `Long` (cột `user_id`, FK `ON DELETE CASCADE`, không dùng `@ManyToOne`); `tokenHash` `String` `CHAR(64)` duy nhất (`uq_refresh_tokens_hash`) với `@JdbcTypeCode(SqlTypes.CHAR)` và `@Column(length = 64)` (kiểm chứng để `validate` qua); `userAgent` `String` ≤255 có thể NULL; `ipAddress` `String` ≤45 có thể NULL; `expiresAt` `Instant`; `revokedAt` `Instant` (NULL = còn hiệu lực); `createdAt` `Instant`. Repository: `findByTokenHash`
- [x] T048 [US2] Thêm vào `UserRepository` phương thức cập nhật `last_login_at` bằng `@Modifying @Query` (`UPDATE User SET lastLoginAt = :at WHERE id = :id`, không đi qua `@Version`, tránh xung đột khóa lạc quan khi đăng nhập đồng thời)
- [x] T049 [US2] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/LoginRequest.java` (`@NotBlank`, email `@Size(max = 255)`), `LoginResponse.java` (record theo contracts/identity-api.md mục 2: `accessToken`, `tokenType`, `expiresIn`, `refreshToken`, `refreshExpiresIn`, `user{id,email,fullName,roles}`) và `LoginService.java` (`@Transactional`): chuẩn hóa email → tìm user → so mật khẩu (mật khẩu quá 64 ký tự hoặc không tìm thấy user thì so với **bản băm giả** dựng lúc khởi động cùng cost) → sai thì `401 INVALID_CREDENTIALS` "Email hoặc mật khẩu không đúng" → đúng mật khẩu mà `LOCKED` thì `403 ACCOUNT_LOCKED` "Tài khoản đã bị khóa" → cấp access token (`AccessTokenService`), sinh refresh token, lưu `RefreshToken` (hash, `ClientInfo`, `expiresAt = now + refreshTokenTtl`), cập nhật `last_login_at`. Không log mật khẩu, token
- [x] T050 [US2] Thêm `POST /auth/login` vào `AuthController` → `200` + `LoginResponse`; truyền `ClientInfo` từ yêu cầu. Chạy T042 đến T045 và sửa cho đến khi xanh

**Checkpoint**: US1 và US2 cùng chạy; đăng ký rồi đăng nhập qua Gateway thật theo quickstart.

---

## Phase 5: User Story 3 - Giữ phiên bằng cách làm mới token truy cập (Priority: P2)

**Goal**: `POST /auth/refresh` cấp access token mới từ refresh token còn hạn, không xoay vòng, không đòi `Authorization`.

**Independent Test**: Đăng nhập, làm mới nhiều lần bằng cùng refresh token đều thành công và refresh token trong DB không đổi.

### Tests for User Story 3 ⚠️

- [x] T051 [P] [US3] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RefreshTest.java` (tích hợp): làm mới thành công → `200` với `accessToken` mới (`jti` khác token lúc đăng nhập, `iat`/`exp` mới, `exp − iat = 900`), `tokenType="Bearer"`, `expiresIn=900`, **không có** trường `refreshToken`; gọi 5 lần liên tiếp cùng refresh token đều `200`; dòng `refresh_tokens` không đổi sau các lần gọi (`revoked_at` NULL, `expires_at` và `token_hash` giữ nguyên, không có dòng mới: SC-005, FR-019); không gửi `Authorization` vẫn thành công; vai trò trong token là vai trò **hiện tại** (đổi `user_roles` bằng `JdbcTemplate` rồi làm mới → token mới có vai trò mới)
- [x] T052 [P] [US3] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RefreshFailureTest.java` (tích hợp): refresh token ngẫu nhiên không tồn tại, chuỗi cắt ngắn, chuỗi có khoảng trắng → `401 INVALID_REFRESH_TOKEN`; hết hạn (đặt `expires_at` trong quá khứ) → `401 INVALID_REFRESH_TOKEN`; đã thu hồi (đặt `revoked_at`) → `401 INVALID_REFRESH_TOKEN`; ba trường hợp trên cùng một `message` (không nói lý do); tài khoản `LOCKED` với refresh token còn hạn → `403 ACCOUNT_LOCKED` và không cấp token; thiếu hoặc rỗng `refreshToken` → `400 VALIDATION_ERROR`

### Implementation for User Story 3

- [x] T053 [US3] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/RefreshRequest.java` (`@NotBlank refreshToken`), `RefreshResponse.java` (`accessToken`, `tokenType`, `expiresIn`) và `RefreshService.java`: băm token nhận được → `findByTokenHash` → không có, `revoked_at` khác NULL hoặc `expires_at <= now` thì `401 INVALID_REFRESH_TOKEN` (một thông điệp chung) → tải user, `LOCKED` thì `403 ACCOUNT_LOCKED` → cấp access token mới bằng vai trò hiện tại của user. Không ghi gì vào DB (không xoay vòng, không gia hạn)
- [x] T054 [US3] Thêm `POST /auth/refresh` vào `AuthController` → `200` + `RefreshResponse`. Chạy T051, T052 và sửa cho đến khi xanh

**Checkpoint**: US3 độc lập: đăng nhập rồi làm mới nhiều lần.

---

## Phase 6: User Story 4 - Người dùng đăng xuất khỏi thiết bị hiện tại (Priority: P2)

**Goal**: `POST /auth/logout` (cần đăng nhập): kiểm tra refresh token thuộc đúng `X-User-Id` → thu hồi refresh token trong DB → ghi `auth:blacklist:{jti}` với TTL `max(exp − now, 0) + 60` giây.

**Independent Test**: Hai thiết bị cùng người dùng, đăng xuất A; token của A không dùng lại được, của B vẫn dùng được.

### Tests for User Story 4 ⚠️

- [x] T055 [P] [US4] Tạo `identity-service/src/test/java/vn/giaodoan/identity/revocation/AccessTokenBlacklistTtlTest.java` (đơn vị, `Clock` cố định, `blacklistClockSkew = 60s`): `ttlSeconds(exp)` = `max(exp − now, 0) + 60` với `exp − now` làm tròn lên giây: `exp = now + 900` → 960; `exp = now + 1` → 61; `exp = now` → 60; `exp = now − 1` → 60; `exp = now − 30` → 60; `exp = now − 59` → 60; `exp = now − 3600` → 60. Ca có phần lẻ giây: `Clock` cố định tại thời điểm có phần lẻ (ví dụ `T + 0,4 giây`) còn `exp` là số nguyên giây (đúng như header `X-Token-Expires-At`); kỳ vọng `ceil(exp − now) + độ lệch`. Ví dụ `now = T + 0,4 s`, `exp = T + 1` (nguyên giây) → `exp − now = 0,6 s` → làm tròn lên 1 → TTL 61. Độ lệch lấy từ cấu hình, không viết cứng 60 trong mã: đổi `blacklistClockSkew = 90s` thì mọi kết quả cộng 90
- [x] T056 [P] [US4] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LogoutTest.java` (tích hợp): đăng nhập hai lần (thiết bị A, B) cùng một người dùng; đăng xuất A (header `X-User-Id`, `X-Token-Id` = `jti` của A, `X-Token-Expires-At` = `exp` của A, thân `{"refreshToken": <của A>}`) → `204` không thân; `refresh_tokens` của A có `revoked_at`, của B vẫn NULL; Redis có khóa `auth:blacklist:<jti A>` giá trị `"1"` với TTL trong khoảng `(exp − now) .. (exp − now) + 60` (≈ 900 + 60 giây, sai số vài giây); `POST /auth/refresh` bằng refresh token của A → `401 INVALID_REFRESH_TOKEN`; bằng refresh token của B → `200`; đăng xuất B độc lập vẫn `204`; **lặp lại** đăng xuất A với cùng refresh token (đúng chủ, đã thu hồi) → `204` và khóa blacklist vẫn có; refresh token của đúng chủ **đã hết hạn** (đặt `expires_at` quá khứ) → `204` (vẫn thu hồi nếu `revoked_at` NULL và ghi blacklist); không có khóa `auth:user-revoked:*` nào bị ghi
- [x] T057 [P] [US4] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LogoutOwnershipTest.java` (tích hợp; **test bắt buộc: refresh token của người khác**): hai người dùng U1, U2 mỗi người một phiên; U1 gọi đăng xuất (`X-User-Id = U1`) với thân chứa refresh token của U2 → `400` với `code=INVALID_REFRESH_TOKEN`; **không** có dòng `refresh_tokens` nào đổi `revoked_at` (kể cả của U2 và của U1), **không** có khóa `auth:blacklist:<jti của U1>` trong Redis (không ghi gì); refresh token của U2 vẫn làm mới được. Refresh token không tồn tại → cùng `400 INVALID_REFRESH_TOKEN`, cùng `message` và cùng cấu trúc với trường hợp của người khác (không phân biệt hai trường hợp); thiếu `refreshToken` → `400 VALIDATION_ERROR`; thiếu `X-User-Id`, `X-Token-Id` hoặc `X-Token-Expires-At`, hoặc `X-User-Id`/`X-Token-Expires-At` không phải số → `400 VALIDATION_ERROR`
- [x] T058 [P] [US4] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LogoutRecentlyExpiredTokenTest.java` (tích hợp; **test bắt buộc: đăng xuất khi access token vừa hết hạn dưới 60 giây**): với `X-Token-Expires-At` = `now − 30 giây` → `204`; `refresh_tokens` đã thu hồi; khóa `auth:blacklist:{jti}` **được ghi** (không bị bỏ qua dù `exp ≤ now`) với TTL trong khoảng 58 đến 60 giây; biên `exp = now` → `204`, TTL ≈ 60; `exp = now − 59 giây` → `204`, TTL ≈ 60; so sánh: `exp = now + 900` → TTL ≈ 960. Cho `Clock` cố định hoặc dung sai vài giây để test không dao động
- [x] T059 [P] [US4] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/LogoutRedisFailureTest.java` (tích hợp, `@MockitoSpyBean` (kiểm chứng tên chú thích của Spring Boot 4.1.2) trên `StringRedisTemplate`: `doThrow(RedisConnectionFailureException)` ở lần gọi đầu, các lần sau gọi phương thức thật): đăng xuất → `503 SERVICE_UNAVAILABLE`; **refresh token của phiên đã bị thu hồi trong DB** (thứ tự DB trước Redis, research.md D6) và chưa có khóa blacklist; gọi lại cùng yêu cầu khi Redis hoạt động trở lại → `204` và khóa blacklist có mặt (thử lại an toàn: refresh token đúng chủ nhưng đã thu hồi vẫn được chấp nhận); giả lập Redis treo bằng cách để spy ném `QueryTimeoutException` (lớp con của `DataAccessException`) → cũng `503`, không treo yêu cầu

### Implementation for User Story 4

- [x] T060 [US4] Tạo `identity-service/src/main/java/vn/giaodoan/identity/revocation/AccessTokenBlacklist.java`: `ttlSeconds(long exp)` = `max(exp − now, 0) + blacklistClockSkew` (làm tròn lên giây; `Clock` và `SecurityProperties` được tiêm); `blacklist(String jti, long exp)` ghi `auth:blacklist:{jti}` = `"1"` bằng `StringRedisTemplate` với TTL đó, **luôn ghi kể cả khi `exp ≤ now`**; bắt `DataAccessException` (không chỉ lỗi kết nối: gồm cả `QueryTimeoutException` khi quá thời hạn) → `ApiException` 503 `SERVICE_UNAVAILABLE` (log cảnh báo không kèm `jti`)
- [x] T061 [US4] Tạo `identity-service/src/main/java/vn/giaodoan/identity/auth/LogoutRequest.java` (`@NotBlank refreshToken`) và `LogoutService.java`: (1) tìm `RefreshToken` theo hash; không có hoặc `userId != X-User-Id` → `400 INVALID_REFRESH_TOKEN` (cùng thông điệp, **chưa ghi gì**); (2) giao dịch DB riêng: `revokedAt = now` chỉ khi đang NULL, commit; (3) sau commit mới gọi `AccessTokenBlacklist.blacklist(jti, exp)`. Không để bước Redis nằm trong giao dịch DB
- [x] T062 [US4] Thêm `POST /auth/logout` vào `AuthController`: đọc `X-User-Id`, `X-Token-Id`, `X-Token-Expires-At` bằng `@RequestHeader`; thiếu hoặc sai định dạng số → `400 VALIDATION_ERROR`; thành công `204 No Content`. Chạy T055 đến T059 và sửa cho đến khi xanh

**Checkpoint**: US4 độc lập; với US2 và US3 đã có, kịch bản hai thiết bị của quickstart chạy được.

---

## Phase 7: User Story 5 - Khách vãng lai tạo tài khoản đối tác nhà hàng (Priority: P2)

**Goal**: `POST /auth/register/merchant` tạo tài khoản `MERCHANT` `ACTIVE` (chỉ bước tài khoản; không hồ sơ quán).

**Independent Test**: Đăng ký đối tác rồi đăng nhập; token mang vai trò `MERCHANT`.

### Tests for User Story 5 ⚠️

- [x] T063 [P] [US5] Tạo `identity-service/src/test/java/vn/giaodoan/identity/auth/RegisterMerchantTest.java` (tích hợp): `POST /auth/register/merchant` hợp lệ → `201`, `roles=["MERCHANT"]`, không có token, `status='ACTIVE'`, đúng một dòng `user_roles` với `MERCHANT`, đúng một `outbox_events` `UserRegistered` `PENDING` có `payload.role = "MERCHANT"`; gửi `"role":"ADMIN"` vẫn chỉ `MERCHANT`; đăng nhập tài khoản đó → `200`, `user.roles=["MERCHANT"]`, token có `roles` là `["MERCHANT"]`; email đã đăng ký ở `/auth/register/customer` gửi lại ở `/auth/register/merchant` → `409 CONFLICT` "Email đã được dùng" (và ngược lại); các quy tắc kiểm tra dữ liệu giống đăng ký khách hàng (mẫu một mật khẩu ngoài ASCII → `400` cùng thông báo); tài khoản đối tác chưa có hồ sơ quán vẫn đăng nhập được

### Implementation for User Story 5

- [x] T064 [US5] Thêm `POST /auth/register/merchant` vào `AuthController` → `201` + `RegistrationResponse`, gọi `RegistrationService` với `RoleCode.MERCHANT`. Không tạo bảng, không gọi service khác, không hồ sơ quán. Chạy T063 và sửa cho đến khi xanh

**Checkpoint**: Cả năm story chạy; `.\mvnw -pl identity-service test` xanh.

---

## Phase 8: Polish và cross-cutting

**Purpose**: Kiểm chứng đầu-cuối, hạ tầng Docker, tài liệu, rà soát ràng buộc.

- [x] T065a Che trường bí mật trong `toString()` của mọi record chứa mật khẩu hoặc token (phát hiện khi chạy T065: Spring ghi log DEBUG `Read ... to [LoginRequest[..., password=...]]` và `Writing [...]` nên mật khẩu và refresh token gốc lộ ra log). Override `toString()` trong `RegisterRequest` và `LoginRequest` (che `password`), `RefreshRequest` và `LogoutRequest` (che `refreshToken`), `LoginResponse` (che `accessToken` và `refreshToken`), `RefreshResponse` (che `accessToken`), `IssuedAccessToken` (che `token`); giá trị bị che hiển thị `***`, các trường khác vẫn in bình thường; không đổi tên trường, không đổi JSON. Test đơn vị `identity-service/src/test/java/vn/giaodoan/identity/SecretMaskingToStringTest.java` (viết trước, đỏ trước): với mỗi record, `toString()` không chứa giá trị bí mật mẫu nhưng vẫn chứa các trường không bí mật. Thứ tự: T065 và `SecretMaskingToStringTest` đỏ trước, rồi bản sửa này, rồi T065 xanh (giữ nguyên mức DEBUG của `org.springframework.web` trong T065, không hạ xuống INFO)
- [x] T065 [P] Tạo `identity-service/src/test/java/vn/giaodoan/identity/NoSecretLeakTest.java` (SC-009; dùng `OutputCaptureExtension` hoặc tương đương): đăng ký với mật khẩu chuỗi duy nhất `Zq9!xT7mK2` rồi đăng nhập, làm mới, đăng xuất, và thử vài lỗi (sai mật khẩu, kiểm tra dữ liệu sai); chuỗi mật khẩu và refresh token gốc **không** xuất hiện trong log, thân phản hồi lỗi, mọi cột của `users`, `refresh_tokens`, `outbox_events` (dò toàn bộ bằng `SELECT` ép chuỗi)
- [x] T066 [P] Tạo `identity-service/Dockerfile` theo mẫu `api-gateway/Dockerfile`: tầng build `maven:3-eclipse-temurin-21` với ngữ cảnh là gốc kho mã, `COPY pom.xml`, `COPY discovery-server/pom.xml`, `COPY api-gateway/pom.xml`, `COPY identity-service/pom.xml`, **`COPY database/identity-service database/identity-service`** (Maven đọc migration từ đây), `COPY identity-service/src`, `mvn -B -q -pl identity-service -am package -DskipTests`; tầng chạy `eclipse-temurin:21-jre`, người dùng không đặc quyền, `EXPOSE 8082`
- [x] T067 Sửa `docker-compose.yml`: thêm service `identity-service` trong profile `gateway` (cùng nhóm service ứng dụng với `api-gateway`), **không publish cổng**, `depends_on` `postgres`, `redis`, `discovery-server` (`service_healthy`); biến môi trường `IDENTITY_DB_URL=jdbc:postgresql://postgres:5432/identity_db`, `IDENTITY_DB_PASSWORD`, `REDIS_HOST=redis`, `REDIS_PORT=6379`, `EUREKA_URL=http://discovery-server:8761/eureka`, `JWT_PRIVATE_KEY_LOCATION=file:/run/secrets/jwt-private.pem`; secret `jwt_private_key` từ `./secrets/jwt-private.pem`; healthcheck `curl http://localhost:8083/actuator/health`. Cập nhật chú thích đầu tệp về profile
- [x] T068 [P] Sửa `.env.example`: thêm `IDENTITY_DB_URL=jdbc:postgresql://localhost:5434/identity_db`, `IDENTITY_DB_PASSWORD=identity_dev_pwd`, `JWT_PRIVATE_KEY_LOCATION=file:/duong/dan/tuyet/doi/secrets/jwt-private.pem` (đường dẫn tuyệt đối vì thư mục làm việc của `mvnw -pl` là thư mục module), kèm chú thích VM option `-Duser.timezone=UTC` khi chạy identity-service từ IDE
- [x] T069 Chạy `.\mvnw -pl identity-service dependency:tree` và `.\mvnw -pl api-gateway dependency:tree`; ghi phiên bản thật (Hibernate, Flyway, PostgreSQL driver, Lettuce/Spring Data Redis, Nimbus, Spring Security crypto/jose, Testcontainers, Jackson) vào mục mới "Tính năng 002 (identity-service)" của `docs/phien-ban-cong-nghe.md`, kèm ngày tra cứu; xác nhận cây không chứa `spring-boot-starter-security` ngoài ý muốn (research.md D1)
- [x] T070 Chạy đầu-cuối theo `specs/002-tai-khoan/quickstart.md` mục 2 và 3 trên ngăn xếp thật (hạ tầng Compose, discovery-server, api-gateway và identity-service chạy từ `mvnw` với `-Duser.timezone=UTC`): US1 đến US5 và mục "Cổng: đường công khai". Ghi kết quả từng kịch bản (đạt/không đạt, mã HTTP thực tế) vào cuối tệp này. Đo thời gian đăng ký, đăng nhập, làm mới (mỗi loại 10 lần, SC-008 dưới 1 giây) và ghi lại. Đo bằng tay thời gian từ lúc bắt đầu đăng ký đến lúc đăng nhập xong (SC-001) và ghi lại. Sau đăng nhập qua Gateway thật, truy vấn `select ip_address from refresh_tokens order by id desc limit 1`: phải khác NULL và là địa chỉ client; ghi lại giá trị thực tế
- [x] T071 [P] Sửa `docs/so-do-tuan-tu-tai-khoan-va-gateway.md`: sơ đồ 4 đổi thứ tự (kiểm tra chủ refresh token → thu hồi DB → ghi Redis với TTL `max(exp − now, 0) + 60`), thêm bước Gateway đặt `X-Token-Id`/`X-Token-Expires-At`, ghi refresh token truyền trong thân JSON; sơ đồ 1 và 3 ghi đã chốt bốn đường công khai; cập nhật mục "Cần đối chiếu"
- [x] T072 [P] Sửa `specs/001-nen-tang-he-thong/contracts/gateway-http.md`: mục 2 thay "Gồm tạm" bằng danh sách công khai thật (hai đường VNPay tạm và bốn đường identity-service); mục 3 thêm hai dòng `X-Token-Id`, `X-Token-Expires-At` vào bảng header; đồng thời thêm vào `specs/001-nen-tang-he-thong/contracts/auth-token.md` mục 4 ghi chú TTL `auth:blacklist:{jti}` = `max(exp − now, 0) + 60` giây (độ lệch đồng hồ 60 giây của Gateway)
- [x] T073 Chạy toàn bộ `.\mvnw test` (cả dự án) và `git diff --stat -- database/` để xác nhận **không có thay đổi nào** ở `database/identity-service/V1__init_schema.sql`, `V2__seed_roles_admin.sql` và không có tệp `V3__*`; xác nhận không có `RestTemplate`, `WebClient`, `spring-kafka`, `@Scheduled` trong `identity-service` (`Grep`); không có `JwtDecoder` hay `NimbusJwtDecoder` trong `identity-service/src/main` (service chỉ ký, không giải mã JWT; `NimbusJwtDecoder` chỉ được dùng trong `src/test`). Ghi tổng số test và kết quả
- [ ] T074 Cập nhật `docs/tien-do-thiet-ke-csdl.md` (Constitution, mục tiến độ): 002 đã xong gì, các quyết định mới (thân JSON cho refresh token, hai header Gateway, thứ tự đăng xuất DB trước Redis, TTL blacklist cộng 60 giây, bốn đường công khai, port 8082/8083, không `V3`), số test, hạn chế đã biết (gateway trong container không tới được identity-service chạy ở host; job phát outbox chưa làm; mật khẩu Admin mặc định `Admin@123` phải đổi trước khi demo). Cập nhật `README.md` mục chạy identity-service nếu có mục liên quan

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (api-gateway)**: không phụ thuộc phần nào của identity-service; làm trước. T001 đến T004 song song (khác tệp); T005, T006, T007 sau khi test đã viết; T008 cuối phase.
- **Phase 2 (khung)**: không phụ thuộc Phase 1 về mã, nhưng theo thứ tự sinh viên chọn làm sau. Thứ tự trong phase: T009 → T010, T011 → T012 → T013, T014 → T015 → các test T016 đến T019, T021, T023, T025, T027 (song song) → cài đặt T022, rồi T020 (T020 phụ thuộc T022 vì cần bean `Clock`), T024, T026, T028. T009 và T011 làm cùng lúc, chung một commit. **Chặn mọi story.**
- **Phase 3 (US1)**: sau Phase 2. **Phase 4 (US2)**: sau US1 (cần tài khoản để đăng nhập; dùng `User`, `UserRepository`, `RegistrationService` của US1). **Phase 5 (US3)** và **Phase 6 (US4)**: sau US2 (cần phiên đăng nhập, `RefreshToken`); US3 và US4 độc lập nhau, có thể làm song song. **Phase 7 (US5)**: sau US2 (T063 có bước đăng nhập tài khoản đối tác nên cần `LoginService` và `POST /auth/login`; đường đăng ký đối tác dùng `RegistrationService` của US1); có thể làm song song với US3 và US4.
- **Phase 8 (Polish)**: sau các story cần thiết; T070 cần cả Phase 1 và mọi story.

### Within Each Story

- Test viết trước, phải thất bại, rồi mới cài đặt. Thực thể trước dịch vụ, dịch vụ trước controller.
- Mỗi phase kết thúc ở một checkpoint chạy được.

### Parallel Opportunities

- Phase 1: T001, T002, T003, T004 cùng lúc.
- Phase 2: T016, T017, T018, T019, T021, T023, T025, T027 cùng lúc (test); T010 song song với T011.
- US1: T029 đến T035 (bảy tệp test) cùng lúc; T036, T038 cùng lúc; T037 sau T036.
- US2: T042, T043, T044, T045 cùng lúc; T046 song song với T047.
- US4: T055 đến T059 cùng lúc.
- Polish: T065, T066, T068, T071, T072 cùng lúc.

### Ví dụ chạy song song (US1)

```text
Task: PasswordRulesTest            (T029)
Task: PasswordOutsideAsciiTest     (T030)
Task: RegistrationValidationTest   (T031)
Task: RegisterCustomerTest         (T032)
Task: RegistrationOutboxTest       (T033)
Task: DuplicateRegistrationTest    (T034)
Task: RegistrationAtomicityTest    (T035)
```

---

## Implementation Strategy

### MVP đầu tiên

1. Phase 1 (Gateway) và Phase 2 (khung).
2. Phase 3 (US1) và Phase 4 (US2): đăng ký rồi đăng nhập qua Gateway thật. **Dừng và kiểm chứng**: đây là lát cắt tối thiểu có giá trị (hai story P1).

### Giao tăng dần

3. US3 (làm mới) → kiểm chứng riêng.
4. US4 (đăng xuất) → kiểm chứng riêng, gồm cả đường công khai/không công khai ở Gateway thật.
5. US5 (đối tác) → kiểm chứng riêng.
6. Phase 8: Docker, tài liệu, rà soát, chạy toàn bộ.

### Điểm cần sinh viên xác nhận trong lúc làm

- T003(a): nếu Gateway **không** chấp nhận token hết hạn dưới 60 giây thì dừng; TTL cộng 60 giây dựa vào tiền đề này.
- T011: nếu BOM Boot 4.1.2 không quản lý `spring-security-crypto`/`-oauth2-jose`, phương án dự phòng ở research.md D1.
- T037/T038/T047: nếu `ddl-auto=validate` không qua với `JSONB` hoặc `CHAR(64)`, chỉ sửa ánh xạ (annotation), **không sửa SQL**.

---

## Notes

- Dấu `[P]` = khác tệp, không phụ thuộc task chưa xong. Nhãn `[USn]` truy ngược về spec.md.
- Mỗi task nên có một commit riêng (tiền tố tiếng Anh, theo quy ước dự án); không thêm dòng `Co-Authored-By`.
- Không làm Should/Could/Won't: job outbox, C01, UC09, UC10, UC12, UC30, đăng nhập Google, hồ sơ nhà hàng, giao diện.


## Kết quả T070: chạy đầu-cuối qua Gateway thật (2026-11-18)

**Môi trường:** hạ tầng Compose (postgres, redis, kafka, discovery-server) đang chạy; `api-gateway` (cổng 8080) và `identity-service` (cổng 8082) chạy ở nền bằng `.\mvnw -pl <module> spring-boot:run` với `-Duser.timezone=UTC` và các biến môi trường theo quickstart mục 2; cả hai đăng ký Eureka bằng IP (`172.31.112.1`). Kịch bản chạy bằng `scripts/smoke-002.ps1` (curl.exe, JSON ghi ra tệp UTF-8 không BOM rồi `--data-binary "@tệp"`, dữ liệu thử có hậu tố ngẫu nhiên). Mọi kịch bản bên dưới đều đạt; lần chạy đầu cũng đạt 70/70 kịch bản nhưng làm lộ hai lỗi của chính script (cách đếm mã 429 và định dạng bảng Markdown), đã sửa rồi chạy lại; số liệu dưới đây là của lần chạy sau. Không có kịch bản nào không đạt nên không phải sửa mã của service.

| Kịch bản | Mã HTTP mong đợi | Thực tế | Kết quả |
|----------|------------------|---------|---------|
| Đăng ký khách hàng (email hoa, SĐT có dấu cách, gửi thừa role=ADMIN) | 201 | 201 | đạt |
| Đăng ký lặp lại email khác hoa/thường | 409 CONFLICT, errors[0].field=email | 409 | đạt |
| Email mới, cùng SĐT (định dạng dấu chấm) | 409, errors[0].field=phone | 409 | đạt |
| Đăng ký, mật khẩu thiếu chữ số (matkhau) | 400 VALIDATION_ERROR tại password | 400 | đạt |
| Đăng ký, mật khẩu có dấu cách cuối | 400 VALIDATION_ERROR tại password | 400 | đạt |
| Đăng ký, mật khẩu có chữ có dấu (mậtkhẩu123) | 400 VALIDATION_ERROR tại password | 400 | đạt |
| Đăng ký, mật khẩu 65 ký tự | 400 VALIDATION_ERROR tại password | 400 | đạt |
| Đăng ký, SĐT +84901234567 | 400, lỗi tại phone | 400 | đạt |
| Đăng ký, SĐT 090123456 (9 số) | 400, lỗi tại phone | 400 | đạt |
| Đăng ký, thiếu SĐT | 400, lỗi tại phone | 400 | đạt |
| DB: tài khoản mới ACTIVE, phone đã chuẩn hóa | ACTIVE\|0973311401 | ACTIVE\|0973311401 | đạt |
| DB: đúng một UserRegistered PENDING, payload không có SĐT/mật khẩu | 1\|UserRegistered\|PENDING\|false | 1\|UserRegistered\|PENDING\|false | đạt |
| Đăng ký đối tác | 201, roles=[MERCHANT] | 201 | đạt |
| DB: thêm một dòng outbox_events PENDING cho đối tác | 1\|PENDING | 1\|PENDING | đạt |
| Đăng nhập khách hàng | 200, expiresIn=900, refreshExpiresIn=604800, roles=[CUSTOMER] | 200 | đạt |
| DB: đăng nhập hai lần, refresh_tokens của user tăng 2 | 2 | 2 | đạt |
| DB: token_hash là 64 ký tự hex, không chứa refresh token gốc | 64 hex | 64 | đạt |
| DB: token_hash = SHA-256 của refresh token gốc | khớp | khớp | đạt |
| Token truy cập: đúng 5 claim sub, roles, jti, iat, exp; exp − iat = 900 | exp,iat,jti,roles,sub; 900 | exp,iat,jti,roles,sub; 900 | đạt |
| Gateway chấp nhận access token (đường chưa có service) | 503, không phải 401 | 503 | đạt |
| Đăng nhập Admin seed | 200, roles=[ADMIN] | 200 | đạt |
| Sai mật khẩu và email không tồn tại: cùng mã, cùng message, cùng cấu trúc | 401 INVALID_CREDENTIALS (x2, giống nhau) | 401/401; 'Email hoặc mật khẩu không đúng' vs 'Email hoặc mật khẩu không đúng' | đạt |
| Tài khoản LOCKED, đăng nhập đúng mật khẩu | 403 ACCOUNT_LOCKED | 403 | đạt |
| Tài khoản LOCKED, sai mật khẩu (không lộ trạng thái khóa) | 401 INVALID_CREDENTIALS | 401 | đạt |
| Tài khoản LOCKED, làm mới | 403 ACCOUNT_LOCKED | 403 | đạt |
| Trả lại ACTIVE, đăng nhập lại được | 200 | 200 | đạt |
| ip_address sau đăng nhập kèm X-Forwarded-For giả mạo: khác NULL và khác giá trị giả | khác NULL, khác 203.0.113.77 | 172.31.112.1 | đạt |
| Làm mới | 200, accessToken mới (jti khác), không có refreshToken | 200 | đạt |
| Làm mới lặp lại cùng refresh token (lần 2) | 200 | 200 | đạt |
| Làm mới lặp lại cùng refresh token (lần 3) | 200 | 200 | đạt |
| Làm mới lặp lại cùng refresh token (lần 4) | 200 | 200 | đạt |
| Làm mới kèm Authorization rác (đường công khai) | 200 | 200 | đạt |
| Làm mới bằng refresh token sai | 401 INVALID_REFRESH_TOKEN | 401 | đạt |
| Làm mới bằng refresh token đã hết hạn (đặt expires_at quá khứ) | 401 INVALID_REFRESH_TOKEN | 401 | đạt |
| Đăng xuất thiết bị A | 204 | 204 | đạt |
| DB: phiên A có revoked_at | true | true | đạt |
| Redis: TTL khóa auth:blacklist:{jti của A} trong khoảng hợp lệ (900..960) | 900 <= ttl <= 960 | 958 | đạt |
| Dùng lại access token của A tới đường cần đăng nhập | 401 UNAUTHENTICATED | 401 | đạt |
| Làm mới bằng refresh token của A | 401 INVALID_REFRESH_TOKEN | 401 | đạt |
| Access token của B vẫn dùng được | 503 (Gateway chấp nhận) | 503 | đạt |
| Refresh token của B vẫn làm mới được | 200 | 200 | đạt |
| Đăng xuất bằng access token của C nhưng refresh token của tài khoản A | 400 INVALID_REFRESH_TOKEN | 400 | đạt |
| Cross-user: không có revoked_at mới | 1 | 1 | đạt |
| Cross-user: không có khóa blacklist mới cho access token của C | 0 | 0 | đạt |
| Cross-user: refresh token của tài khoản A vẫn làm mới được | 200 | 200 | đạt |
| Cross-user: access token của C vẫn dùng được | 503 (Gateway chấp nhận) | 503 | đạt |
| Refresh token của người khác và refresh token không tồn tại: cùng mã, cùng message | 400, giống nhau | 400/400 | đạt |
| Đăng xuất bằng refresh token của thiết bị khác cùng tài khoản | 204 (hợp lệ) | 204 | đạt |
| Cùng tài khoản: phiên của refresh token được gửi bị thu hồi | true | true | đạt |
| Cùng tài khoản: khóa blacklist ghi cho access token đang dùng | 1 | 1 | đạt |
| Cùng tài khoản: phiên của thiết bị A3 (không bị gửi refresh token) vẫn làm mới được | 200 | 200 | đạt |
| Đăng xuất không có Authorization | 401 UNAUTHENTICATED | 401 | đạt |
| Dừng Redis rồi đăng xuất | 503 (Gateway chặn) | 503 | đạt |
| Bật lại Redis, thử lại đăng xuất | 204 | 204 | đạt |
| /auth/register/customer không token | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/register/customer với Authorization: Bearer rac | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/register/merchant không token | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/register/merchant với Authorization: Bearer rac | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/login không token | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/login với Authorization: Bearer rac | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/refresh không token | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/refresh với Authorization: Bearer rac | ≠ 401 (400 do thân rỗng) | 400 | đạt |
| /auth/logout không token | 401 | 401 | đạt |
| /auth/logout với Authorization: Bearer rac | 401 | 401 | đạt |
| Phản hồi đường công khai có X-RateLimit-Remaining | có header | 19 | đạt |
| SC-008 Đăng ký (10 lần): lớn nhất dưới 1 giây | < 1000 ms | 294 ms (tb 230 ms) | đạt |
| SC-008 Đăng nhập (10 lần): lớn nhất dưới 1 giây | < 1000 ms | 346 ms (tb 284 ms) | đạt |
| SC-008 Làm mới (10 lần): lớn nhất dưới 1 giây | < 1000 ms | 89 ms (tb 62 ms) | đạt |
| SC-001 đăng ký rồi đăng nhập xong (đo bằng script; đo tay gồm cả thao tác nhập liệu của người dùng) | hai bước 201 và 200 | 201/200, 0.49 giây | đạt |
| 60 yêu cầu đồng thời tới đường công khai | có 429 (giới hạn 10/giây, dồn 20) | 30 lần 429 / 60 | đạt |

**TỔNG KẾT: 70 kịch bản, 70 đạt, 0 không đạt**

Số đo:
- ip_address ghi được (đăng nhập qua Gateway thật, X-Forwarded-For giả = 203.0.113.77): `172.31.112.1`
- TTL khóa blacklist ngay sau đăng xuất: 958 giây (access token còn khoảng 15 phút + 60 giây độ lệch)
- Đăng ký: 10 lần, trung bình 230 ms, lớn nhất 294 ms
- Đăng nhập: 10 lần, trung bình 284 ms, lớn nhất 346 ms
- Làm mới: 10 lần, trung bình 62 ms, lớn nhất 89 ms
- SC-001 đăng ký rồi đăng nhập xong (một người dùng mới, đo bằng script, hai lệnh curl.exe liền nhau): 0.49 giây (đăng ký 148 ms + đăng nhập 144 ms trong curl)
- Giới hạn tần suất: 60 yêu cầu đồng thời tới /auth/refresh -> 30 yêu cầu nhận 429, 30 nhận mã khác

**Ghi chú:**
- `ip_address` = `172.31.112.1`: khác NULL và khác giá trị giả `203.0.113.77` gửi trong `X-Forwarded-For`, nên identity-service lấy địa chỉ do Gateway thêm vào cuối header (research.md D8) chứ không tin giá trị client tự gửi. Đây là địa chỉ máy host nhìn từ Gateway (client chạy ngay trên máy host).
- SC-008 (dưới 1 giây): số đo là `time_total` của curl.exe qua Gateway thật, mỗi loại 10 lần, lớn nhất 294 ms (đăng ký), 346 ms (đăng nhập), 89 ms (làm mới).
- SC-001: số đo ở trên là thời gian máy (đăng ký rồi đăng nhập, hai lệnh liền nhau, 0,49 giây). Thời gian tay của người dùng (gõ biểu mẫu) chưa đo và thuộc về giao diện (tính năng 003).
- TTL khóa blacklist 958 giây ngay sau đăng xuất: access token còn khoảng 898 giây cộng 60 giây độ lệch, nằm trong khoảng 900 đến 960.
- Script dừng Redis trong khối `try`, bật lại trong `finally`; sau khi chạy Redis ở trạng thái `healthy`.
- Tài khoản thử (`smoke<hậu tố>...`) còn lại trong `identity_db`; xóa theo quickstart mục 5 nếu muốn.

## Kết quả T073: rà soát ràng buộc (2026-11-18)

- `.\mvnw test` (cả dự án): **308 test, 0 lỗi, 0 thất bại, 0 bỏ qua, BUILD SUCCESS**. Theo module: `discovery-server` 2, `api-gateway` 132, `identity-service` 174.
- `git diff --stat -- database/`: rỗng (không đổi gì). Chỉ một commit từng chạm `database/identity-service` là commit tạo hạ tầng ban đầu (`61db610`), nên `V1__init_schema.sql` và `V2__seed_roles_admin.sql` chưa bị sửa trong 002. Thư mục chỉ có `V1` và `V2`, không có `V3__*`.
- Dò `identity-service/src/main` (Grep): `RestTemplate` 0, `WebClient` 0, `spring-kafka` 0, `@Scheduled` 0, `JwtDecoder` 0, `NimbusJwtDecoder` 0. `identity-service/pom.xml` không có `kafka`. `NimbusJwtDecoder` chỉ xuất hiện ở `identity-service/src/test` (giải mã token trong test); service chỉ ký token (`NimbusJwtEncoder`).

