# Implementation Plan: Tài khoản và đăng nhập

**Branch**: `002-tai-khoan` | **Date**: 2026-11-17 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-tai-khoan/spec.md`

## Summary

Tạo module `identity-service` (service thứ ba trong dự án cha) cung cấp năm thao tác: đăng ký khách hàng, đăng ký đối tác, đăng nhập, làm mới token truy cập, đăng xuất thiết bị hiện tại. Dữ liệu dùng đúng bảng của `database/identity-service/V1` và `V2` (không migration mới). Token truy cập là JWT RS256 theo `contracts/auth-token.md` của 001; token làm mới là chuỗi ngẫu nhiên không xoay vòng, chỉ lưu SHA-256. Đăng ký ghi `users`, `user_roles`, `outbox_events` (`UserRegistered`, `PENDING`) trong một giao dịch; chưa có job phát Kafka.

Hai thay đổi ở `api-gateway` (xem [contracts/gateway-delta.md](contracts/gateway-delta.md)):

1. Thêm bốn đường công khai vào `app.gateway.public-paths` (đăng xuất không công khai) và cập nhật test.
2. **Đã duyệt 2026-11-17:** Gateway thêm hai header `X-Token-Id` (`jti`) và `X-Token-Expires-At` (`exp`) khi chuyển yêu cầu đã xác thực. Lý do: Gateway xóa `Authorization` trước khi chuyển (001) và identity-service không được giải mã JWT (nguyên tắc III), nên nếu thiếu hai header này identity-service không biết `jti` và thời gian còn lại để ghi `auth:blacklist:{jti}` khi đăng xuất. Không đổi claim JWT.

Refresh token truyền trong **thân JSON** (`{"refreshToken": "..."}`) ở cả làm mới và đăng xuất; đăng xuất kiểm tra refresh token thuộc đúng `X-User-Id` trước khi thu hồi bất cứ thứ gì. Chi tiết và phương án đã loại ở [research.md](research.md).

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4 (đã có ở POM cha, ghi ở `docs/phien-ban-cong-nghe.md`). Phiên bản thư viện còn lại do BOM quản lý, ghi lại sau khi chạy `dependency:tree` (task bắt buộc).

**Primary Dependencies** (tên artifact lấy từ POM do start.spring.io sinh ngày 2026-11-17, Boot 4.1.2, xem research.md mục 1): `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-flyway` + `flyway-database-postgresql`, `postgresql` (runtime), `spring-boot-starter-data-redis`, `spring-boot-starter-actuator`, `spring-cloud-starter-netflix-eureka-client`, và hai thư viện Spring Security lẻ `spring-security-crypto` (BCrypt) và `spring-security-oauth2-jose` (ký JWT) thay cho `spring-boot-starter-security` để không bật chuỗi bảo mật tự động (xem research.md mục 2).

**Storage**: PostgreSQL 16, database `identity_db`, tài khoản `identity_svc` (đã có ở `database/postgres-init`); Redis 8 (chỉ ghi `auth:blacklist:{jti}`). Flyway chạy `V1`, `V2` từ `database/identity-service/` (Maven sao chép vào `db/migration` lúc build, không nhân đôi tệp trong Git). Hibernate `ddl-auto=validate`.

**Testing**: JUnit Jupiter 6, Mockito, `spring-boot-starter-*-test`, Testcontainers (`postgres:16`, `redis:8`), MockMvc. Test của `api-gateway` giữ nguyên cách làm (Testcontainers Redis, service giả).

**Target Platform**: Chạy từ IDE/`mvnw` trên Windows (VM option `-Duser.timezone=UTC`), hoặc trong Docker Compose (profile `gateway`, không publish cổng).

**Project Type**: Web service (microservice), module Maven con của dự án cha; không có frontend ở tính năng này.

**Performance Goals**: Đăng ký, đăng nhập, làm mới trả lời dưới 1 giây trên máy dev (SC-008); BCrypt cost 10 (cùng cost với mật khẩu Admin ở V2).

**Constraints**: Không sửa `V1`, `V2`; không thêm `V3`. Không đọc database service khác. Service không giải mã JWT (chỉ ký). Không RestTemplate/WebClient (không dùng HTTP client nào ở tính năng này). Không mở cổng ra ngoài mạng Docker. Mật khẩu, token làm mới gốc không vào log, sự kiện hay DB.

**Scale/Scope**: Đồ án một người; vài chục người dùng demo. Năm endpoint, bốn bảng được ghi (`users`, `user_roles`, `refresh_tokens`, `outbox_events`) và hai bảng chỉ đọc (`roles`, dữ liệu Admin).

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Module `identity-service` đúng tên; chỉ kết nối `identity_db` bằng `identity_svc`; không khóa ngoại liên database. |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | Ghi `outbox_events` cùng giao dịch (Transactional Outbox). Chưa phát Kafka, chưa có consumer nên Idempotent Consumer chưa áp dụng. Không HTTP client. |
| III | Xác thực tập trung tại Gateway | Đạt, thay đổi đã được duyệt 2026-11-17 | identity-service chỉ **ký** token, không giải mã; quyền theo `X-User-Id`. Hai header mới `X-Token-Id`, `X-Token-Expires-At` do Gateway sinh từ JWT đã xác thực (xem gateway-delta.md); đây là thay đổi hợp đồng HTTP của 001 nên sinh viên đã duyệt 2026-11-17. Khóa bí mật chỉ vào qua biến môi trường/secret, không vào Git. |
| IV | Schema do Flyway quản lý | Đạt | Dùng nguyên `V1`, `V2`; không `V3`. `ddl-auto=validate`. Thời gian `TIMESTAMPTZ` (`Instant`), trạng thái `@Enumerated(EnumType.STRING)`. |
| V | Spec-Driven, từng bước có duyệt | Đạt | Plan dừng để duyệt; không viết code trước `tasks.md`. Không làm Should/Could (job outbox, C01, UC09/10/30 nằm ngoài). |
| VI | Hỏi, không đoán | Đạt, hai điểm đã được duyệt 2026-11-17 | Phiên bản dependency tra start.spring.io. Hai điểm đã được sinh viên duyệt: (1) hai header mới ở Gateway; (2) đổi thứ tự bước đăng xuất so với sơ đồ 4 (research.md D6). Không đụng QĐ/ĐM còn mở. |

Kết quả sau Phase 1: không có vi phạm; hai điểm cần duyệt đã được sinh viên duyệt ngày 2026-11-17.

## Project Structure

### Documentation (this feature)

```text
specs/002-tai-khoan/
├── plan.md              # File này
├── research.md          # Phase 0: quyết định kỹ thuật, phiên bản, phương án đã loại
├── data-model.md        # Phase 1: ánh xạ bảng V1/V2 sang thực thể, quy tắc, chuyển trạng thái
├── quickstart.md        # Phase 1: chạy và kiểm chứng từng user story
├── contracts/
│   ├── identity-api.md  # Hợp đồng HTTP của năm endpoint và định dạng lỗi
│   └── gateway-delta.md # Thay đổi ở api-gateway (bốn đường công khai, hai header mới)
├── checklists/requirements.md
└── tasks.md             # Do /speckit-tasks tạo, KHÔNG tạo ở bước plan
```

### Source Code (repository root)

```text
pom.xml                                  # thêm <module>identity-service</module>
.env.example                             # thêm biến identity-service
docker-compose.yml                       # thêm service identity-service (profile gateway), secret khóa bí mật
discovery-server/Dockerfile              # thêm COPY identity-service/pom.xml (POM cha khai báo module mới)
api-gateway/Dockerfile                   # như trên

identity-service/
├── pom.xml
├── Dockerfile                           # build từ gốc kho; COPY database/identity-service
└── src/
    ├── main/
    │   ├── java/vn/giaodoan/identity/
    │   │   ├── IdentityServiceApplication.java
    │   │   ├── config/        # PasswordEncoder, JwtEncoder + khóa, Clock, JsonMapper, thuộc tính cấu hình
    │   │   ├── user/          # User, Role, UserStatus, RoleCode, repository
    │   │   ├── session/       # RefreshToken, repository, RefreshTokenGenerator
    │   │   ├── outbox/        # OutboxEvent, OutboxStatus, repository, UserRegisteredPayload
    │   │   ├── auth/          # AuthController, RegistrationService, LoginService, RefreshService,
    │   │   │                  # LogoutService, AccessTokenService, DTO yêu cầu/phản hồi
    │   │   ├── revocation/    # AccessTokenBlacklist (ghi Redis)
    │   │   └── web/           # ApiError, GlobalExceptionHandler, ClientInfo (User-Agent, IP)
    │   └── resources/application.yml
    └── test/
        ├── java/vn/giaodoan/identity/ # test đơn vị + tích hợp (Testcontainers)
        └── resources/application-test.yml

api-gateway/
├── src/main/resources/application.yml                       # +4 đường công khai
├── src/main/java/.../filter/IdentityHeaderGlobalFilter.java # +X-Token-Id, +X-Token-Expires-At
└── src/test/...                                             # test đường công khai, header mới, application-test.yml

database/identity-service/V1__init_schema.sql, V2__seed_roles_admin.sql   # KHÔNG sửa; Maven đọc làm nguồn migration
```

**Structure Decision**: Một module Maven con mới `identity-service` cạnh `api-gateway` và `discovery-server`, đóng gói theo tính năng (`user`, `session`, `outbox`, `auth`) thay vì theo tầng kỹ thuật, vì mỗi gói nhỏ và dễ đọc khi bảo vệ đồ án. Không tạo module chia sẻ (không có mã dùng chung với service khác). Migration lấy từ `database/identity-service/` qua cấu hình tài nguyên Maven để có một nguồn duy nhất.

## Complexity Tracking

Không có vi phạm Constitution cần biện minh.
