# Implementation Plan: flashsale-service — phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên

**Branch**: `013-fs-phien` | **Date**: 2026-12-18 | **Spec**: [spec.md](spec.md)

**Input**: Đặc tả tại `specs/013-fs-phien/spec.md` (đã qua `/speckit-clarify`, không còn câu hỏi mở).

## Summary

Dựng module `flashsale-service` (Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4) trên `flashsale_db` có sẵn `V1`. Ba lát cắt:

- **P1 — nền và phiên (UC34)**: khung service, danh tính từ header, phong bì lỗi, API Admin tạo/sửa/hủy/liệt kê phiên; chống chồng giờ bằng ràng buộc EXCLUDE của `V1`; khóa lạc quan `@Version`.
- **P2 — đăng ký và duyệt món (UC27, UC35.1, UC35.2)**: Merchant đăng ký món vào phiên `SCHEDULED` sau khi kiểm quyền sở hữu qua `order-lookup` (OpenFeign + Circuit Breaker); Admin duyệt hoặc từ chối bằng cập nhật có điều kiện.
- **P3 — nạp, mở, đóng, xem công khai (UC39, UC39.1, UC05)**: bộ lập lịch `runOnce(now)` đóng phiên hết giờ, đóng bù, mở phiên đến giờ (nạp trước, cập nhật có điều kiện, ghi outbox `FlashSaleSessionStarted` cùng giao dịch), nạp trước trong cửa sổ, dọn khóa mồ côi; nạp Redis bằng script Lua không ghi đè, bỏ qua món đã nạp, chia lô ≤ 31 mã; đường công khai `GET /sessions` đọc DB cho phiên/món và Redis cho `remaining`, degrade `itemsAvailable:false` khi Redis lỗi.

Không đổi frontend, không đổi `V1`, không cần `V2`, không có Kafka ở 013 (chỉ ghi outbox). Chi tiết quyết định D186–D204: [research.md](research.md).

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4 (đúng bản các service khác)

**Primary Dependencies**: như order-service **trừ** `spring-boot-starter-kafka`, `event-consumer-common`, `testcontainers-kafka` (D189): Web MVC, Data JPA, Validation, Actuator, Flyway + driver PostgreSQL, Data Redis (Lettuce), OpenFeign, Eureka client, Resilience4j (CircuitBreaker, Bulkhead, TimeLimiter). Phiên bản tra bằng `dependency:tree` rồi ghi `docs/phien-ban-cong-nghe.md` mục 13; không đoán.

**Storage**: PostgreSQL `flashsale_db` (Flyway `V1`, Hibernate `ddl-auto=validate`); Redis (`fs:*`, D195)

**Testing**: JUnit 5 + Testcontainers (`postgres:16`, `redis:8`), máy chủ giả JDK `com.sun.net.httpserver` thay restaurant-service, `MutableClock`; Gateway: `FlashSaleRoutesTest` (D202)

**Target Platform**: container Docker (profile `gateway`), chạy từ IDE Windows với `-Duser.timezone=UTC`

**Project Type**: web-service (microservice backend); không có frontend ở 013

**Performance Goals**: lượt quét `runOnce` xong trong một nhịp với phiên ≤ 100 món; `GET /sessions` đọc Redis bằng một `MGET` cho mọi món `ACTIVE`; mở đúng giờ trong ≤ một nhịp quét (đã chốt 5 giây)

**Constraints**: không giữ khóa DB qua lời gọi Feign hoặc Redis; Redis chậm không kéo đường công khai quá 500 ms; hai bản service chạy song song vẫn chỉ ghi một sự kiện mỗi lần mở; nạp lặp không ghi đè `fs:stock`

**Scale/Scope**: một sinh viên, đồ án; vài phiên mỗi ngày, ≤ vài chục món mỗi phiên

## Constitution Check

*Cổng: qua trước Phase 0; kiểm lại sau Phase 1.* Nguồn: `.specify/memory/constitution.md` (6 nguyên tắc).

| # | Nguyên tắc | Đánh giá | Chứng cứ |
|---|---|---|---|
| I | Ranh giới service và dữ liệu riêng | **Đạt** | chỉ đọc `flashsale_db`; thông tin món/quán qua `order-lookup` (Feign); `restaurant_id`, `merchant_id`, `dish_id` là tham chiếu logic, không khóa ngoại sang database khác ([data-model.md](data-model.md) mục 7) |
| II | Giao tiếp: sự kiện cho ghi, REST cho đọc; chỉ OpenFeign | **Đạt, có ghi chú** | `FlashSaleSessionStarted` ghi outbox cùng giao dịch mở phiên; **bộ phát để 014** (A12); không consumer ở 013; REST (Feign) chỉ đọc `order-lookup`; không `RestTemplate`/`WebClient` (test dùng MockMvc và `com.sun.net.httpserver`) |
| III | Xác thực tập trung tại Gateway; bí mật không vào Git | **Đạt** | `RoleInterceptor` đọc `X-User-Id`, `X-User-Roles`, không giải mã JWT; luật vai trò và đường công khai ở [gateway-delta.md](contracts/gateway-delta.md); cổng 8092/8093 không publish ra ngoài Docker (D186); mật khẩu chỉ qua biến môi trường (`FLASHSALE_DB_PASSWORD`, mặc định dev như các service khác), không thêm bí mật mới |
| IV | Schema do Flyway quản lý | **Đạt** | không `V2` (D203), không sửa `V1`; `ddl-auto=validate`; `BIGINT` tiền, `TIMESTAMPTZ`, `VARCHAR + CHECK` có sẵn trong `V1` |
| V | Spec-Driven, từng bước có duyệt | **Đạt** | đi qua specify, clarify, plan, tasks; dừng sau mỗi bước để sinh viên duyệt; không viết mã ngoài `tasks.md`; không chạy implement khi chưa được yêu cầu; không làm tính năng Should, Could, Won't (UC35.3 và đăng ký lại ngoài phạm vi) |
| VI | Hỏi, không đoán | **Đạt, có ghi chú** | các giá trị do sinh viên chọn (D186, D187, D191, D204) đã được duyệt ngày 2026-12-20, ghi "ĐÃ CHỐT (sinh viên duyệt)"; phiên bản dependency lấy từ BOM đã chốt ở `docs/phien-ban-cong-nghe.md` mục 10–12 và ghi lại ở mục 13 (task T003), không đoán; Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4 theo ràng buộc kỹ thuật; chạy IDE thêm `-Duser.timezone=UTC` |

**Kiểm lại sau Phase 1**: không phát sinh vi phạm; không có mục nào cần Complexity Tracking.

## Project Structure

### Documentation (this feature)

```text
specs/013-fs-phien/
├── spec.md
├── plan.md                                  # tệp này
├── research.md                              # D186–D204, đối chiếu 12 điều kiện
├── data-model.md
├── quickstart.md
├── checklists/requirements.md
└── contracts/
    ├── common.md                            # danh tính, lỗi, phân trang, hình dạng dùng chung
    ├── admin-api.md
    ├── merchant-api.md
    ├── public-api.md
    ├── flashsale-events.md
    ├── redis-keys.md
    ├── gateway-delta.md
    └── restaurant-internal-api-delta.md     # FR-402
```

`tasks.md` do `/speckit-tasks` tạo sau khi sinh viên duyệt plan.

### Source Code (repository root)

```text
pom.xml                                      # thêm <module>flashsale-service</module>
flashsale-service/
├── Dockerfile
├── pom.xml
└── src/
    ├── main/
    │   ├── java/vn/giaodoan/flashsale/
    │   │   ├── FlashSaleServiceApplication.java
    │   │   ├── config/        # ClockConfig, RedisClientConfig, FlashSaleProperties, WebConfig
    │   │   ├── security/      # CurrentUser, RoleInterceptor
    │   │   ├── web/           # ErrorCode, ApiError, ApiException, FieldError, GlobalExceptionHandler, PageResponse, PageParams
    │   │   ├── session/       # FlashSaleSession, SessionStatus, repository, SessionService, AdminSessionController
    │   │   ├── item/          # FlashSaleItem, ItemStatus, repository, ItemRegistrationService, ItemReviewService,
    │   │   │                  # AdminItemController, MerchantController
    │   │   ├── restaurant/    # RestaurantLookup (Feign), RestaurantLookupClient, OrderLookupResult, RestaurantUnavailableException
    │   │   ├── redis/         # FlashSaleScripts (LOAD_SESSION, LOAD_ITEM), FlashSaleRedisLoader, FlashSaleRedisReader, FlashSaleKeys, SessionKeyInvalidator
    │   │   ├── lifecycle/     # LifecycleService (runOnce), LifecycleScheduler, SessionLoader, LoadResult, LoadFailedException, StaleLoadException, LifecycleSummary, LifecycleHook, NoOpLifecycleHook (cấu hình dùng FlashSaleProperties, không có LifecycleProperties)
    │   │   ├── outbox/        # OutboxEvent, OutboxEventRepository, FlashSaleEventWriter
    │   │   └── publicview/    # PublicSessionService, PublicSessionController
    │   └── resources/
    │       ├── application.yml
    │       └── (db/migration do Flyway đọc từ database/flashsale-service/ như các service khác)
    └── test/
        ├── java/vn/giaodoan/flashsale/ ...  # theo nhóm ở quickstart mục 2; FakeRestaurantServer, MutableClock
        └── resources/application-test.yml
api-gateway/src/main/resources/application.yml      # role-rules, public-paths
api-gateway/src/test/resources/application-test.yml # public-paths (thay nguyên khối)
api-gateway/src/test/java/.../FlashSaleRoutesTest.java
api-gateway|discovery-server|identity-service|restaurant-service|order-service|payment-service/Dockerfile
                                             # mỗi tệp thêm: COPY flashsale-service/pom.xml flashsale-service/ (D188)
docker-compose.yml                           # dịch vụ flashsale-service (profile gateway)
docs/phien-ban-cong-nghe.md                  # mục 13
docs/tien-do-thiet-ke-csdl.md                # D186–D204 đã chốt
specs/008-order-service/contracts/restaurant-internal-api.md  # cập nhật theo FR-402 (chỉ lúc implement)
scripts/smoke-013.ps1                        # viết lúc implement, không chạy khi chưa được yêu cầu
```

**Structure Decision**: một module Maven mới ngang hàng các service khác, tổ chức theo miền (`session`, `item`, `lifecycle`, `redis`, `publicview`) giống cách order-service chia (`cart`, `order`, `expiry`, `outbox`). Cách này giữ `LifecycleService.runOnce(Instant)` gọi được trực tiếp từ test với `MutableClock` mà không cần chờ bộ lập lịch thật.

## Lệch so với spec và điểm cần sinh viên xem

| # | Nội dung | Vì sao |
|---|---|---|
| 1 | Phải sửa **6 Dockerfile** của service khác và pom gốc | build đa module copy `pom.xml` của mọi module; thiếu thì build các service cũ vỡ (D188) |
| 2 | `app.flashsale.public.scheduled-limit` (mặc định 10) là cấu hình mới | spec không nói trần số phiên `SCHEDULED` trả công khai |
| 3 | `fs:session` **không có** trường `status` | trạng thái đổi bằng database; lưu thêm vào Redis sinh nguy cơ lệch (D195, quy ước cho 014 ở [redis-keys.md](contracts/redis-keys.md)) |
| 4 | Khi Redis lỗi, phiên `ACTIVE` trả `itemsAvailable:false`, `items:[]` thay vì lỗi | khớp FR-308 và giữ trang chủ sống (D200) |
| 5 | Mẫu công khai `/sessions` khớp mọi phương thức ở Gateway | service tự trả `405` cho phương thức ngoài `GET`/`HEAD`; đường mua của 014 không được nằm dưới `/sessions` |

## Các pha

| Pha | Nội dung | Ngưỡng tách |
|---|---|---|
| **P1** | module, Dockerfile ×7, Compose, pom gốc, Gateway delta, khung lỗi, danh tính, entity phiên, API Admin phiên, test phiên, đột biến M7, M8 (tasks.md Phase 1 và 2) | xong khi SC-001 có test xanh; có thể ngừng ở đây và vẫn có service chạy được |
| **P2** | `RestaurantLookup` + Circuit Breaker, đăng ký món, duyệt/từ chối, danh sách Admin/Merchant, cập nhật `restaurant-internal-api.md` | xong khi SC-002 và SC-003 xanh (tasks.md Phase 3) |
| **P3** | script Lua và loader, `runOnce` (5 bước), outbox, đường công khai, đột biến M1–M6, `smoke-013.ps1` (tasks.md Phase 4 và 5) | xong khi SC-004–SC-013 xanh |

## Đối chiếu 12 điều kiện cho plan

Bảng đầy đủ ở cuối [research.md](research.md). Tóm tắt: (1) duyệt sau khi đã nạp → D196; (2) sửa/hủy phiên đã nạp → D197; (3) cửa sổ nạp, nhịp, lô → D191; (4) nạp không ghi đè, nạp dở dang → D195, D194; (5) đường công khai khi Redis lỗi → D200; (6) cổng, route, vai trò, Compose → D186–D188, D204; (7) kiểm thử → D202; (8) dependency → D189; (9) Circuit Breaker, hạn chờ Feign → D193; (10) chống chạy hai bản → D190, D192; (11) hợp đồng `FlashSaleSessionStarted` → D199; (12) lô gọi `order-lookup` khi nạp → D194.

## Complexity Tracking

Không có vi phạm cần biện minh.
