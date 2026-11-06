# Implementation Plan: Nền tảng hệ thống

**Branch**: `001-nen-tang-he-thong` | **Date**: 2026-10-29 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/001-nen-tang-he-thong/spec.md`

## Summary

Dựng nền cho mọi tính năng sau: một dự án Maven nhiều module (dự án cha, `discovery-server`, `api-gateway`), một tệp Docker Compose chạy PostgreSQL 16, Redis, Kafka (KRaft), Kafka UI, `discovery-server` và `api-gateway`.

`api-gateway` dùng Spring Cloud Gateway bản **WebFlux (reactive)**. Cổng là nơi duy nhất giải mã JWT RS256 bằng khóa công khai, kiểm tra Redis (`auth:blacklist:{jti}`, `auth:user-revoked:{userId}`) bằng một lệnh `MGET`, gắn `X-User-Id` và `X-User-Roles`, giới hạn tần suất bằng `RequestRateLimiter` (Redis), giới hạn kích thước theo route, chuyển tiếp WebSocket và trả mọi lỗi theo một định dạng chung.

Service giả để kiểm thử chỉ nằm trong thư mục test của `api-gateway`. Tính năng này không chạy Flyway và không có mã nghiệp vụ.

## Technical Context

**Language/Version**: Java 21 (LTS); đã kiểm tra `java -version` = 21.0.12 trên máy dev.

**Primary Dependencies** (đều lấy từ POM do start.spring.io sinh ra ngày 2026-10-29; chi tiết ở [research.md](research.md)):
- Spring Boot `4.1.2` (parent `spring-boot-starter-parent`), Spring Cloud `2025.1.4` (BOM `spring-cloud-dependencies`).
- `api-gateway`: `spring-cloud-starter-gateway-server-webflux`, `spring-cloud-starter-netflix-eureka-client`, `spring-boot-starter-data-redis-reactive`, `spring-boot-starter-security-oauth2-resource-server`, `spring-boot-starter-actuator`.
- `discovery-server`: `spring-cloud-starter-netflix-eureka-server`, `spring-boot-starter-actuator`.
- Test (`api-gateway`): `spring-boot-starter-*-test` tương ứng, `reactor-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`; thư viện ký token mẫu là `nimbus-jose-jwt` đi kèm `oauth2-resource-server`.

**Storage**: PostgreSQL 16 (chỉ tạo 6 database bằng `database/postgres-init/00-create-databases.sql`, không bảng, không Flyway); Redis 8 (khóa thu hồi token, bộ đếm rate limit); Kafka `apache/kafka:4.3.1` (chỉ dựng hạ tầng, chưa có topic).

**Testing**: JUnit 5 + Spring Boot Test (WebTestClient) + Testcontainers (Redis thật). Cặp khóa RSA sinh tạm lúc chạy test. Service giả là controller trong `src/test` của `api-gateway`.

**Target Platform**: Windows 11 + Docker Desktop (dev); container Linux.

**Project Type**: Dự án Maven nhiều module, hạ tầng và web service (reactive gateway).

**Performance Goals**: SC-005: ít nhất 95% yêu cầu cổng thêm không quá 50 ms trên máy dev (đo bằng test thô trong quickstart, chưa phải load test).

**Constraints**: FR-007 (cổng mở ra ngoài), FR-013 (ghi phiên bản), Java 21 + Boot 4.x + Cloud 2025.1.x theo constitution; chạy từ IDE cần `-Duser.timezone=UTC`.

**Scale/Scope**: 1 nhà phát triển, 2 module Java, 6 dịch vụ trong Compose (PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`, `api-gateway`).

## Constitution Check

*GATE: kiểm tra trước Phase 0, kiểm tra lại sau Phase 1.*

| Nguyên tắc | Kết quả | Ghi chú |
|------------|---------|---------|
| I. Ranh giới service và dữ liệu riêng | Đạt | Chỉ tạo 2 module, đúng tên cố định. 6 database và 6 tài khoản riêng từ script có sẵn; `REVOKE CONNECT` giữ nguyên. Không khóa ngoại. |
| II. Sự kiện cho ghi, REST cho đọc | Đạt | Kafka chỉ dựng hạ tầng. Lệnh cấm `RestTemplate`/`WebClient` **chỉ áp dụng cho mã gọi giữa các service** (sinh viên xác nhận 2026-10-29). Do đó `WebTestClient` trong test và HTTP client nội bộ của Gateway (reactor-netty) là chấp nhận được; mã của dự án không có lời gọi HTTP nào giữa các service. Redis qua `ReactiveStringRedisTemplate`. |
| III. Xác thực tập trung tại Gateway | Đạt | Chỉ cổng có khóa công khai, không có khóa bí mật. Cổng xóa `X-User-*` do người gọi gửi. Service nghiệp vụ không mở cổng. Bí mật qua biến môi trường. |
| IV. Schema do Flyway quản lý | Không áp dụng | Tính năng này không có bảng, không chạy Flyway (yêu cầu của sinh viên). Không sửa `V1`, `V2`. |
| V. Spec-Driven | Đạt | Theo quy trình; tasks sẽ do `/speckit-tasks` sinh, không viết mã trước đó. |
| VI. Hỏi, không đoán | Đạt | 6 điểm đã hỏi và được trả lời (ghi ở research.md). Các mặc định ở mục "Quyết định đã được duyệt" dưới đây được sinh viên duyệt ngày 2026-10-29. |

Kiểm tra lại sau Phase 1: không phát sinh vi phạm. Bảng Complexity Tracking để trống.

### Quyết định đã được duyệt (sinh viên duyệt 2026-10-29, cùng groupId `vn.giaodoan`)

1. **Cấu trúc kho mã** (bên dưới).
2. **FR-007 mở rộng:** spec liệt kê cổng dev gồm cơ sở dữ liệu, công cụ xem hàng đợi, máy chủ đăng ký dịch vụ. Plan thêm Redis (`6380`) và Kafka (`9094`) vì service chạy từ IDE cần chúng. Tất cả bind `127.0.0.1`.
3. **Đường dẫn VNPay tạm:** `/api/payment-service/vnpay/ipn` và `/api/payment-service/vnpay/return`. Tên thật do tính năng thanh toán chốt; đổi bằng cấu hình.
4. **Route VNPay miễn hẳn rate limit** (không áp ngưỡng). Lý do: callback được payment-service kiểm chữ ký, và từ chối nhầm IPN làm mất đơn đã trả tiền.
5. **Đường quản trị bị chặn trả 403** `FORBIDDEN` theo định dạng lỗi chung (không giả vờ 404).
6. **Mã truy vết:** header `X-Correlation-Id`; cổng tự sinh UUID khi thiếu hoặc không đúng định dạng, rồi trả lại ở phản hồi và trong trường `traceId` của lỗi.
7. **CORS mặc định** cho `http://localhost:5173` (cổng mặc định của Vite), đổi bằng biến môi trường.
8. **Xóa `Authorization` (và `access_token` trên URL WebSocket) trước khi chuyển xuống service**, ở mọi route, vì service không giải mã JWT.
9. **Bắt tay WebSocket có chịu rate limit** (10/20 như route thường); khung STOMP sau bắt tay không bị đếm.
10. **Nhiều chuỗi bảo mật** (đường bị chặn → công khai → WebSocket → còn lại); thứ tự filter: mã truy vết → CORS → chuỗi bảo mật; chi tiết ở research.md D17.
11. **Yêu cầu chưa xác thực tới đường không tồn tại trả 401**; 404 chỉ cho yêu cầu đã xác thực (xem contracts/gateway-http.md mục 4).
12. **Hai chế độ chạy gateway** (sinh viên chọn hướng 1): khi phát triển, `api-gateway` chạy từ máy host (`mvnw` hoặc IDE); Compose mặc định chỉ dựng `postgres`, `redis`, `kafka`, `kafka-ui`, `discovery-server` (5 cổng publish). Service `api-gateway` nằm trong profile Compose `gateway`: `docker compose --profile gateway up -d --build` dùng cho demo và kiểm thử tích hợp (6 cổng). Gateway chạy ngoài container phải nối Redis qua `localhost:6380` và Eureka qua `localhost:8761`; `JWT_PUBLIC_KEY_LOCATION` là đường dẫn tuyệt đối vì thư mục làm việc của `mvnw -pl` là thư mục module.
13. **Giới hạn kích thước và bộ đếm** (sinh viên chấp nhận 2026-11-06): (a) `RequestSize` chỉ đo `Content-Length`; thân chunked do **Nginx giới hạn ở lớp ngoài ở tuần 11** (`client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ), và mỗi service về sau đặt giới hạn riêng của framework; (b) bộ đếm rate limit tính theo "mỗi người dùng trên mỗi nhóm route" (Gateway ghép mã route vào khóa Redis); (c) hai nơi chứa đường dẫn VNPay (route và `public-paths`) phải sửa cùng lúc.

## Project Structure

### Documentation (this feature)

```text
specs/001-nen-tang-he-thong/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── gateway-http.md
│   └── auth-token.md
├── checklists/requirements.md
└── tasks.md              # do /speckit-tasks sinh, chưa tạo
```

### Source Code (repository root)

Thư mục git gốc là `Source code`. Thư mục `csdl-do-an-2`, `demo` và tệp `docker-compose.yml` ở thư mục cha `Project2` là thí nghiệm cũ, **nằm ngoài kho mã**, không bị đụng tới.

```text
Source code/                          # gốc kho mã (git)
├── pom.xml                           # dự án cha: parent Spring Boot 4.1.2, BOM Spring Cloud 2025.1.4, <modules>
├── mvnw, mvnw.cmd, .mvn/             # Maven Wrapper (máy chưa cài mvn)
├── docker-compose.yml                # hạ tầng + discovery-server + api-gateway
├── .env.example                      # mẫu biến môi trường (giá trị dev); .env thật bị .gitignore
├── .gitignore                        # thêm: .env, secrets/, target/
├── .dockerignore                     # loại secrets/, .env, **/target/, .git khỏi ngữ cảnh build
├── scripts/
│   └── gen-dev-keys.ps1              # sinh cặp khóa RSA dev vào secrets/ (không vào Git)
├── secrets/                          # (không vào Git) jwt-private.pem, jwt-public.pem
├── discovery-server/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/{main,test}/...
├── api-gateway/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/.../{config,security,filter,error,ratelimit}
│       ├── main/resources/application.yml
│       └── test/java/.../{support,mockservice,...}   # service giả CHỈ ở đây
├── database/                         # đã có; postgres-init/ được mount vào PostgreSQL
├── docs/                             # đã có; thêm docs/phien-ban-cong-nghe.md (FR-013)
├── specs/
└── frontend/                         # CHỪA CHỖ cho tính năng 003; chưa tạo thư mục ở 001
```

**Structure Decision**: dự án Maven phẳng, mỗi service một thư mục ngang hàng ở gốc (theo tên service cố định). Tính năng sau thêm `<module>` vào `pom.xml` cha. Không có thư mục `backend/` bọc ngoài để đường dẫn khớp tên service. `frontend/` ngang hàng, không thuộc Maven.

## Complexity Tracking

Không có vi phạm cần biện minh.
