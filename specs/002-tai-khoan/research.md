# Research: Tài khoản và đăng nhập

Ngày tra cứu: 2026-11-17. Mọi tên artifact lấy từ POM do `https://start.spring.io/pom.xml` sinh (Boot 4.1.2, Java 21, dependencies `web,data-jpa,validation,flyway,postgresql,data-redis,cloud-eureka,actuator,security,oauth2-resource-server,testcontainers`) và từ `https://start.spring.io/metadata/client` (Boot mặc định 4.1.2; Spring Cloud 2025.1.4 đã ghim ở POM cha từ 001). Mục "Phải kiểm chứng khi làm" liệt kê điều chưa chứng minh được bằng tra cứu; không được đoán, phải chạy và ghi lại.

## 1. Dependency của `identity-service`

| Mục đích | Artifact | Nguồn |
|----------|----------|-------|
| REST (Spring MVC) | `org.springframework.boot:spring-boot-starter-webmvc` | POM start.spring.io (`web`) |
| JPA | `spring-boot-starter-data-jpa` | `data-jpa` |
| Kiểm tra dữ liệu | `spring-boot-starter-validation` | `validation` |
| Flyway | `spring-boot-starter-flyway` và `org.flywaydb:flyway-database-postgresql` | `flyway` (cả hai do start.spring.io sinh) |
| Driver | `org.postgresql:postgresql` (runtime) | `postgresql` |
| Redis (đồng bộ) | `spring-boot-starter-data-redis` | `data-redis` |
| Actuator | `spring-boot-starter-actuator` | `actuator` |
| Eureka client | `org.springframework.cloud:spring-cloud-starter-netflix-eureka-client` | `cloud-eureka` |
| Băm mật khẩu | `org.springframework.security:spring-security-crypto` | thành phần của Spring Security 7.1.2 (phiên bản đã dùng ở gateway, `docs/phien-ban-cong-nghe.md`) |
| Ký JWT | `org.springframework.security:spring-security-oauth2-jose` (kéo theo `nimbus-jose-jwt`) | như trên; gateway đã nạp cùng thư viện này qua `oauth2-resource-server` |
| Test | `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-flyway-test`, `spring-boot-starter-validation-test`, `spring-boot-starter-actuator-test`, `spring-boot-starter-data-redis-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-junit-jupiter`, `org.testcontainers:testcontainers-postgresql` | POM start.spring.io (`testcontainers`) |

Phiên bản của mọi artifact trên do `spring-boot-starter-parent` 4.1.2 và BOM Spring Cloud 2025.1.4 quản lý, không khai báo tay. **Phải kiểm chứng khi làm:** sau khi có `pom.xml`, chạy `.\mvnw -pl identity-service dependency:tree`, chép phiên bản thật (Hibernate, Flyway, PostgreSQL driver, Lettuce, Nimbus, Spring Security, Testcontainers) vào `docs/phien-ban-cong-nghe.md` thành mục mới cho tính năng 002.

## 2. Quyết định

### D1. Không dùng `spring-boot-starter-security`

- **Quyết định:** dùng riêng `spring-security-crypto` (BCrypt) và `spring-security-oauth2-jose` (`NimbusJwtEncoder`), không kéo `spring-boot-starter-security` hay `...-oauth2-resource-server`.
- **Lý do:** các starter bảo mật bật chuỗi bảo mật tự động (đòi đăng nhập, CSRF, form login mặc định) và `...-resource-server` còn gợi ý giải mã JWT trong service, trái nguyên tắc III. identity-service không cần chuỗi bảo mật: danh tính đến từ `X-User-Id` do Gateway gắn; mạng Docker nội bộ chặn truy cập trực tiếp.
- **Phương án khác:** dùng starter và khai báo `SecurityFilterChain` `permitAll` để vô hiệu hóa: thêm cấu hình chỉ để tắt thứ không dùng; loại.
- **Phải kiểm chứng khi làm:** `spring-security-crypto` và `spring-security-oauth2-jose` được BOM Boot 4.1.2 quản lý phiên bản (nếu không, dùng `spring-security-bom`); `dependency:tree` không chứa `spring-security-web` ngoài ý muốn. Phương án dự phòng nếu thiếu: `spring-boot-starter-security-oauth2-resource-server` kèm loại trừ tự cấu hình, ghi lý do vào file này.

### D2. Ký JWT RS256 theo hợp đồng của 001

- `NimbusJwtEncoder` với `RSAKey` dựng từ khóa bí mật PKCS#8 đọc từ `JWT_PRIVATE_KEY_LOCATION` (ví dụ `file:/absolute/path/secrets/jwt-private.pem`; đường dẫn tuyệt đối vì thư mục làm việc của `mvnw -pl` là thư mục module, như đã ghi ở 001). Khóa công khai suy ra từ khóa bí mật dạng CRT; header `alg=RS256`.
- Claim đúng năm mục của `contracts/auth-token.md`: `sub` (chuỗi số mã người dùng), `roles` (mảng mã vai trò), `jti` (UUID chuỗi), `iat`, `exp = iat + 900` giây. **Không thêm claim khác** (không `iss`, `aud`, `email`) để không phình token và không đổi hợp đồng.
- `iat` cắt về **giây nguyên** trước khi ký (`Instant.truncatedTo(SECONDS)`), vì Gateway so `iat` với `auth:user-revoked` ở độ chính xác giây.
- Hạn token truy cập (15 phút) và refresh (7 ngày) là thuộc tính cấu hình (`app.security.access-token-ttl`, `app.security.refresh-token-ttl`) với mặc định đúng hai giá trị đã chốt.
- **Phải kiểm chứng khi làm:** cách đọc PEM PKCS#8 bằng API của Spring Security 7.1.2 (`RsaKeyConverters.pkcs8()` hay tương đương) và dựng `RSAKey`; có test dùng chính khóa công khai `secrets/jwt-public.pem` giải mã token do service ký và kiểm tra bộ claim, `alg`, thời hạn.
- **Phương án khác:** HS256 bị loại (spec 001 đã chốt bất đối xứng); thư viện JJWT bị loại (thêm dependency khi Spring Security đã có Nimbus).

### D3. Refresh token: ngẫu nhiên, mờ đục, chỉ lưu SHA-256

- 32 byte từ `SecureRandom`, mã hóa Base64URL không đệm (43 ký tự). Lưu `refresh_tokens.token_hash` = SHA-256 dạng hex thường 64 ký tự (khớp `CHAR(64)`). Token gốc chỉ nằm trong phản hồi đăng nhập một lần; không ghi log, không ghi DB (FR-016, SC-009).
- Không phải JWT: không cần giải mã, tra cứu theo hash. Hạn `expires_at = now + 7 ngày`. Làm mới không đổi, không gia hạn, không xoay vòng.
- `user_agent` cắt còn 255 ký tự; `ip_address` tối đa 45 ký tự (xem D8).

### D4. Truyền refresh token: thân JSON `{"refreshToken": "<chuỗi>"}` (làm mới và đăng xuất)

| Phương án | Ưu | Nhược | Kết quả |
|-----------|----|-------|---------|
| **Thân JSON (chọn)** | Không dính nơi lưu token ở trình duyệt (ĐM-08 phần 2 để 003 quyết); không cần CORS credentials; không vào URL hay log truy cập; cả hai thao tác dùng chung một DTO | Phải gửi POST có thân (đã vậy) | Chọn |
| Header riêng (`X-Refresh-Token`) | Không cần thân | Phải mở thêm header trong CORS; header thường bị log hơn thân | Loại |
| Cookie `HttpOnly` | Chống XSS đọc token | Quyết định nơi lưu token thay 003; cần CORS credentials, CSRF, `SameSite`; Gateway phải chuyển cookie | Loại (làm sau nếu 003 chọn cookie, đổi ở một chỗ) |
| Tham số URL | Đơn giản | Lộ qua log, lịch sử, Referer | Loại |

Gateway không ghi thân yêu cầu vào log (chỉ log truy cập có đường dẫn, không chuỗi truy vấn: 001). identity-service cũng không log thân.

### D5. Đăng xuất cần `jti` và `exp` của access token: Gateway thêm hai header (ĐÃ DUYỆT 2026-11-17)

**Phát hiện:** `IdentityHeaderGlobalFilter` (001) xóa `Authorization` rồi chỉ đặt `X-User-Id` và `X-User-Roles`; identity-service không được giải mã JWT (nguyên tắc III). Vì vậy tại thời điểm đăng xuất, identity-service không có `jti` (khóa `auth:blacklist:{jti}`) và `exp` (TTL còn lại), dù sơ đồ 4 giả định có. Đặc tả `UC08` bước 10 cũng yêu cầu ghi `jti` với TTL còn lại.

| Phương án | Ưu | Nhược | Kết quả |
|-----------|----|-------|---------|
| **A. Gateway đặt thêm `X-Token-Id` và `X-Token-Expires-At` (chọn, đã duyệt 2026-11-17)** | Giữ nguyên tắc "chỉ Gateway giải mã JWT"; sửa nhỏ một filter; cùng cơ chế chống giả mạo như `X-User-Id` (xóa mọi giá trị do người gọi gửi) | Mở rộng hợp đồng HTTP của 001 (thêm hai header) | Chọn |
| B. identity-service tự giải mã `Authorization` | Không sửa Gateway | Vi phạm nguyên tắc III; Gateway đang xóa `Authorization` nên còn phải sửa Gateway giữ lại header cho route này | Loại |
| C. Gateway tự ghi blacklist cho route đăng xuất | identity-service không đụng Redis | Logic nghiệp vụ trong Gateway, hai nơi ghi một khóa, khó đảm bảo thứ tự với việc thu hồi refresh token | Loại |
| D. Thân yêu cầu mang `jti` | Không sửa Gateway | Client tự khai `jti`: kẻ gian có thể đưa `jti` của người khác để chặn token của họ | Loại (không an toàn) |

Header mới (chi tiết ở [contracts/gateway-delta.md](contracts/gateway-delta.md)): `X-Token-Id` = claim `jti`; `X-Token-Expires-At` = claim `exp` (epoch giây). Cổng xóa mọi giá trị do người gọi gửi; route công khai không có hai header này. Đặt ở mọi route cần đăng nhập (không riêng đăng xuất) cho đơn giản; service khác bỏ qua.

### D6. Thứ tự đăng xuất: kiểm tra → thu hồi refresh (DB) → ghi blacklist (Redis)

Sơ đồ 4 hiện vẽ ghi Redis trước, DB sau. Đổi thành:

1. Kiểm tra: `refresh_tokens` có dòng khớp hash **và** `user_id = X-User-Id`; ngược lại 400 `INVALID_REFRESH_TOKEN`, **chưa thu hồi gì** (FR-024).
2. Giao dịch DB: `UPDATE refresh_tokens SET revoked_at = now WHERE id = ? AND revoked_at IS NULL`, commit.
3. Redis: `SET auth:blacklist:{jti} "1" EX <TTL>` với `TTL = max(exp − now, 0) + 60` giây (`exp − now` làm tròn lên giây). **Luôn ghi, kể cả khi `exp ≤ now`** (không bỏ qua). Redis lỗi hoặc quá 500 ms → 503 `SERVICE_UNAVAILABLE`, báo thử lại (FR-025).

**Vì sao cộng 60 giây (sinh viên chốt 2026-11-17):** Gateway của 001 chấp nhận token đã hết hạn tối đa 60 giây (độ lệch đồng hồ cho `exp`, `contracts/auth-token.md` và sơ đồ 5). Một token vừa hết hạn dưới 60 giây vẫn qua được bước xác thực của Gateway, nên khóa blacklist phải sống thêm đúng khoảng đó; nếu không, khóa hết hạn trước khi Gateway ngừng chấp nhận token và token "đã đăng xuất" dùng lại được. Hằng số 60 là thuộc tính cấu hình `app.security.blacklist-clock-skew` (mặc định 60 giây), phải khớp độ lệch của Gateway; đổi một bên thì đổi bên kia. Hệ quả: đăng xuất khi access token đã hết hạn dưới 60 giây vẫn hợp lệ ở Gateway (token còn được chấp nhận nên yêu cầu tới được identity-service) và vẫn ghi khóa với TTL 60 giây.

**Lý do:** nếu Redis ghi trước rồi DB lỗi, access token đã vào blacklist nên lần thử lại bị Gateway trả 401, và refresh token còn sống tới 7 ngày: lỗ hổng. Với thứ tự trên, lỗi Redis sau khi DB đã commit chỉ để lại access token còn sống tới 15 phút, và thử lại an toàn vì bước 1 chấp nhận refresh token đã bị thu hồi của đúng chủ (đăng xuất lặp lại cho cùng phiên là hợp lệ), rồi ghi blacklist. Gateway đã chặn đăng xuất bằng 503 khi Redis chết (001), nên cửa sổ lỗi này rất hẹp.

Đăng xuất khi refresh token của phiên đã **hết hạn** vẫn thành công (thu hồi nếu còn `revoked_at IS NULL`, ghi blacklist). Refresh token không tồn tại hoặc của người khác trả cùng một lỗi (không lộ thông tin).

### D7. Đăng nhập: chống dò email

- Thứ tự: chuẩn hóa email → tìm user → so mật khẩu → mới kiểm tra `LOCKED`. Sai mật khẩu của tài khoản khóa trả lỗi chung, **không** lộ trạng thái khóa; chỉ đúng mật khẩu mới thấy "tài khoản đã bị khóa" (FR-013).
- Email không tồn tại vẫn chạy một lần `matches` với bản băm giả cùng cost (băm một lần lúc khởi động) để thời gian xử lý gần nhau (FR-012).
- Đăng nhập **không áp quy tắc mật khẩu của đăng ký** (Admin seed `Admin@123` hợp lệ, nhưng quy tắc có thể đổi sau). Chỉ chặn đầu vào quá dài: mật khẩu dài hơn 64 ký tự (đăng ký không thể tạo ra) trả `INVALID_CREDENTIALS` ngay, vẫn qua bước giả để cân thời gian. Tránh phụ thuộc cách BCrypt xử lý chuỗi quá 72 byte.
- Mã lỗi: sai thông tin → 401 `INVALID_CREDENTIALS`; khóa → 403 `ACCOUNT_LOCKED`. Frontend (003) phân biệt 401 này với 401 hết hạn bằng trường `code`.

### D8. Dấu vết thiết bị

`user_agent`: header `User-Agent` cắt 255. `ip_address`: Gateway (Spring Cloud Gateway) nối địa chỉ nguồn thật vào cuối `X-Forwarded-For`; lấy **phần tử cuối** của header (do Gateway thêm, không phải phần client có thể giả ở đầu), thiếu header thì `request.getRemoteAddr()`; cắt 45 ký tự. Chỉ để kiểm tra, không dùng cho quyết định bảo mật. Khi sau này có Nginx, cập nhật cách lấy (đã ghi ở contracts 001 mục 5).

### D9. Outbox cùng giao dịch, không có job phát

- Một `@Transactional`: lưu `users`, gán `user_roles`, lưu `outbox_events`. Lỗi bất kỳ bước nào hủy cả ba (SC-007).
- `outbox_events`: `id` UUID sinh trong ứng dụng (cũng đưa vào `payload.eventId`), `aggregate_type='User'`, `aggregate_id=<userId dạng chuỗi>`, `event_type='UserRegistered'`, `topic='user-events'`, `status='PENDING'`, `payload` JSONB gồm `eventId`, `userId`, `email`, `fullName`, `role`. Không đưa số điện thoại hay mật khẩu vào sự kiện (spec FR-010).
- Không viết `@Scheduled` nào, không thêm `spring-kafka`. Không thêm khóa trong `application.yml` cho Kafka.
- **Phải kiểm chứng khi làm:** ánh xạ cột `JSONB` với `ddl-auto=validate` bằng Hibernate đi kèm Boot 4.1.2 (`@JdbcTypeCode(SqlTypes.JSON)` trên `String`) và cột `CHAR(64)` (`@JdbcTypeCode(SqlTypes.CHAR)`); test khởi động với Testcontainers PostgreSQL bắt lỗi validate nếu sai.

### D10. Trạng thái và vai trò khi tạo tài khoản

- Đặt `status = ACTIVE` **tường minh** trong mã (mặc định cột DB là `UNVERIFIED`, 3A); `email_verified_at` để NULL (giai đoạn 1 chưa xác thực). Bất kỳ lần lưu nào không được dựa vào mặc định DB (đã có test).
- Vai trò do điểm vào quyết định: `/auth/register/customer` → `CUSTOMER`; `/auth/register/merchant` → `MERCHANT`. DTO đăng ký không có trường vai trò; Jackson bỏ qua trường lạ (**phải kiểm chứng:** cấu hình mặc định Boot 4 với Jackson 3 không báo lỗi trường lạ; có test gửi `"role":"ADMIN"` mong 201 và vai trò vẫn đúng).
- `last_login_at` cập nhật bằng câu `UPDATE` riêng (không đi qua `@Version`) để hai lần đăng nhập đồng thời không gây lỗi khóa lạc quan.

### D11. Kiểm tra dữ liệu và lỗi

- Chuẩn hóa trước kiểm tra: email `trim().toLowerCase(Locale.ROOT)`; số điện thoại bỏ khoảng trắng và dấu chấm. Quy tắc: [spec.md](spec.md) FR-007. Mật khẩu: `^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$` (ASCII in được trừ dấu cách là `0x21`–`0x7E`).
- Lỗi theo định dạng bốn trường của Gateway (`code`, `message`, `timestamp`, `traceId`, thêm `errors[]` có `field`, `message`); `traceId` lấy từ `X-Correlation-Id` do Gateway gắn. Mã: 400 `VALIDATION_ERROR`, 409 `CONFLICT` (email hoặc số điện thoại trùng), 401 `INVALID_CREDENTIALS` / `INVALID_REFRESH_TOKEN`, 403 `ACCOUNT_LOCKED`, 400 `INVALID_REFRESH_TOKEN` (đăng xuất), 503 `SERVICE_UNAVAILABLE`, 500 `INTERNAL_ERROR`. Chi tiết ở [contracts/identity-api.md](contracts/identity-api.md).
- Trùng: kiểm tra trước để báo được cả hai trường, và bắt `DataIntegrityViolationException` (ràng buộc `uq_users_email`, `uq_users_phone`) làm lưới an toàn cho yêu cầu song song (Edge Case của spec).

### D12. Gateway: bốn đường công khai chính xác, không dùng ký tự đại diện

`/api/identity-service/auth/register/customer`, `/auth/register/merchant`, `/auth/login`, `/auth/refresh` (đủ tiền tố `/api/identity-service`). Không dùng `/auth/**` vì sẽ mở luôn `/auth/logout`. Tệp `application-test.yml` của gateway **thay thế cả danh sách** nên phải chép đủ bốn đường vào đó (ghi chú đã có ở chính tệp). Chưa thêm `role-rules`: tính năng này không có endpoint theo vai trò.

### D13. Eureka và cổng

- `eureka.instance.prefer-ip-address: true` (yêu cầu của sinh viên): chạy từ IDE trên Windows thì tên máy không phân giải được từ container/gateway; đăng ký bằng IP thì gateway tra được địa chỉ.
- `server.port: 8082`, `management.server.port: 8083` (8080 và 8081 đã dùng bởi gateway; 8761 bởi Eureka). Cổng quản trị không publish. Không đặt `eureka.instance.non-secure-port` thủ công.
- **Hạn chế đã biết (ghi lại, không xử lý):** nếu gateway chạy trong container (profile `gateway`) còn identity-service chạy từ IDE trên máy host, IP mà identity-service đăng ký có thể không tới được từ container. Cách chạy hỗ trợ: (1) gateway và identity cùng chạy từ IDE/`mvnw`; hoặc (2) cả hai trong Compose. Quickstart ghi rõ.

### D14. Chạy từ IDE

Cấu hình chạy phải có VM option `-Duser.timezone=UTC` (tránh `Asia/Saigon` bị PostgreSQL 16 từ chối); thêm `spring.jpa.properties.hibernate.jdbc.time_zone: UTC`. Trong Docker (Linux, UTC) không cần. Ghi vào quickstart và `README`.

### D15. Nguồn migration Flyway

Maven `resources` thêm thư mục `${project.basedir}/../database/identity-service` (chỉ `V*.sql`) với `targetPath=db/migration`. Một nguồn duy nhất, tệp trong Git không nhân đôi, jar tự chứa migration. `Dockerfile` của module phải `COPY database/identity-service` vào ngữ cảnh build. **Phải kiểm chứng khi làm:** `mvnw -pl identity-service package` đặt đủ hai tệp vào `target/classes/db/migration` và Flyway nhận ra (`flyway_schema_history` có hai dòng).

### D16. Hạ tầng Docker

Thêm `identity-service` vào `docker-compose.yml` trong profile `gateway` (cùng nhóm service ứng dụng với api-gateway, không publish cổng), biến `SPRING_DATASOURCE_*` hoặc biến riêng `IDENTITY_DB_*`, secret `jwt_private_key` từ `secrets/jwt-private.pem`. Thêm `COPY identity-service/pom.xml` vào Dockerfile của `discovery-server` và `api-gateway` (POM cha khai báo module mới, nếu thiếu build Docker lỗi: đã cảnh báo ở hai Dockerfile).

## 3. Test (chiến lược)

- **Đơn vị:** chuẩn hóa và kiểm tra email/số điện thoại/mật khẩu; sinh và băm refresh token; dựng claim (đúng năm claim, `exp-iat = 900`, `iat` nguyên giây).
- **Tích hợp (Testcontainers `postgres:16` + `redis:8`, MockMvc):** khởi động với `validate` thành công trên `V1`, `V2`; đăng ký hai đường (vai trò, `ACTIVE`, outbox `PENDING`, không có token, trường `role` bị bỏ qua); trùng email khác chữ hoa, trùng số điện thoại, hai yêu cầu song song cùng email; đăng ký lỗi giữa chừng không để lại gì (ép lỗi ở bước ghi outbox); đăng nhập thành công (Admin seed, tài khoản mới), sai email và sai mật khẩu cùng thân và mã, khóa (đặt tay bằng `JdbcTemplate`); làm mới thành công, hết hạn, đã thu hồi, khóa, không xoay vòng (gọi hai lần cùng token); đăng xuất hai thiết bị, token người khác, token không tồn tại, lặp lại, Redis lỗi (dừng container Redis) → 503 rồi thử lại thành công; **đăng xuất khi access token vừa hết hạn dưới 60 giây** (đồng hồ test cố định, `X-Token-Expires-At` = `now − 30`): vẫn `204`, khóa `auth:blacklist:{jti}` được ghi với TTL 60 giây (`exp ≤ now` không bị bỏ qua), và biên `exp = now`, `exp − now = 900` (TTL 960); giải mã token bằng `secrets/jwt-public.pem`.
- **api-gateway:** `PublicIdentityPathsTest` (bốn đường công khai: không token, token hết hạn, không 401; đăng xuất không có token → 401; vẫn không có `X-User-Id` ở route công khai); `IdentityHeaderTest` mở rộng cho `X-Token-Id`/`X-Token-Expires-At` (giá trị đúng, chống giả mạo, không có ở route công khai); cập nhật `application-test.yml`.
- **Đầu-cuối thủ công theo [quickstart.md](quickstart.md)** qua Gateway thật.

## 4. Mâu thuẫn tài liệu cần sửa (plan đã duyệt 2026-11-17)

- `docs/so-do-tuan-tu-tai-khoan-va-gateway.md` sơ đồ 4: đổi thứ tự (DB trước, Redis sau), thêm bước Gateway đặt `X-Token-Id`/`X-Token-Expires-At`, ghi cách truyền refresh token (thân JSON). Tài liệu đã dặn "sửa lại sơ đồ 4 sau khi plan xong nếu plan chọn khác".
- `specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 3 (bảng header): thêm hai header mới; mục 2 (route công khai): thay "gồm tạm" bằng danh sách có bốn đường của identity-service.
- `docs/tien-do-thiet-ke-csdl.md`: cập nhật khi tính năng xong (Constitution).
