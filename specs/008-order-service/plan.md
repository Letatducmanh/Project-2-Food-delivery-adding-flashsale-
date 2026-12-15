# Implementation Plan: order-service – giỏ hàng, đặt hàng COD và vòng đời đơn

**Branch**: `008-order-service` | **Date**: 2026-12-07 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/008-order-service/spec.md` (đã làm rõ A6, A8, A4 ngày 2026-12-07)

Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6: plan và tasks ngắn, implement dừng hai chỗ (sau Phase nền tảng và cuối cùng), converge một vòng, đột biến thủ công chỉ ở phần lõi, smoke một lần.

## Summary

Dựng module mới `order-service` (Spring Boot 4.1.2, cổng 8086) với `order_db` từ `V1__init_schema.sql` cộng một migration mới `V2` (khóa chống trùng và một chỉ mục). Giỏ hàng là HASH Redis ghi bằng script Lua, không lưu giá. Đặt hàng COD đọc giỏ, gọi **một** đường đọc nội bộ mới `GET /internal/order-lookup` của restaurant-service qua **OpenFeign + Circuit Breaker + Bulkhead** (Resilience4j), kiểm quán → món → tổng tiền khách đã thấy, rồi tạo đơn, dòng món, mốc lịch sử và outbox trong một giao dịch; chống trùng bằng ràng buộc duy nhất `(customer_id, idempotency_key)`. Quán xem và xử lý đơn qua máy trạng thái với cập nhật có điều kiện theo trạng thái và `version`; khách hủy khi quán chưa xác nhận. Gateway chặn mọi `/api/*/internal/**` bằng `denied-paths` và thêm luật vai trò cho order-service. Không phát Kafka, không VNPay, không giao diện.

## Technical Context

**Language/Version**: Java 21

**Primary Dependencies**: Spring Boot 4.1.2 (webmvc, data-jpa, validation, flyway, actuator, data-redis), Spring Cloud 2025.1.4 (Eureka client 5.0.3, OpenFeign 5.0.4 / Feign 13.6.1, CircuitBreaker Resilience4j 5.0.3 / Resilience4j 2.3.0, `resilience4j-bulkhead`) — research.md D80

**Storage**: PostgreSQL 16 `order_db` (Flyway V1 + V2); Redis 8 (giỏ `cart:{customerId}`, bộ đếm mã đơn)

**Testing**: JUnit 6, Mockito, AssertJ, Spring Boot Test, Testcontainers 2.0.5 (PostgreSQL, Redis `GenericContainer`), máy chủ HTTP giả bằng `com.sun.net.httpserver` (D82)

**Target Platform**: Linux container (Docker Compose, profile `gateway`); chạy từ IDE trên Windows với `-Duser.timezone=UTC`

**Project Type**: microservice backend trong dự án Maven nhiều module

**Performance Goals**: mức demo; lời gọi restaurant-service ≤ 2 s đọc, lỗi trả `503` trong vài giây (SC-007); danh sách đơn của quán có chỉ mục (D95) vì giao diện hỏi lại mỗi 5 giây

**Constraints**: không đọc DB service khác; OpenFeign là HTTP client duy nhất; danh tính chỉ từ `X-User-Id`, `X-User-Roles`; V1 không sửa; tiền `BIGINT`, thời gian `TIMESTAMPTZ` UTC

**Scale/Scope**: 3 user story, khoảng 17 đường order-service, 1 đường nội bộ restaurant-service, 2 khối cấu hình Gateway; ước lượng ~78 task (mục P7)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Nguyên tắc | Đối chiếu | Kết quả |
|---|---|---|
| **I. Ranh giới service và dữ liệu riêng** | order-service chỉ dùng `order_db` và Redis của chính nó (khóa `cart:*`, `order:code-seq:*`). Thông tin quán và món lấy **qua API** `GET /internal/order-lookup`; restaurant-service tự đọc `restaurant_db` của nó. `orders.restaurant_id`, `merchant_id`, `order_items.dish_id` chỉ là tham chiếu logic như V1 đã thiết kế; **không khóa ngoại liên database**. Ảnh món: lưu đường công khai, không đọc kho tệp của restaurant-service (D85). | Đạt |
| **II. Sự kiện cho ghi, REST cho đọc** | Lời gọi liên service duy nhất là **đọc** (`GET`) qua **OpenFeign** (`@FeignClient`); mã không dùng `RestTemplate`/`WebClient` (kiểm bằng tìm chuỗi trong mã và `dependency:tree` ở bước implement). Mọi thay đổi trạng thái đơn ghi `outbox_events` cùng giao dịch (Transactional Outbox); phát lên Kafka ở 010. order-service không ghi gì sang service khác. | Đạt |
| **III. Xác thực tập trung tại Gateway** | order-service đọc `X-User-Id`, `X-User-Roles` (mẫu `CurrentUser` của restaurant-service), không có Spring Security, không giải mã JWT. Gateway thêm luật vai trò (D90) và chặn `/api/*/internal/**` (D84). order-service không publish cổng ra máy host. Không có bí mật mới (mật khẩu DB qua biến môi trường như các service khác). | Đạt |
| **IV. Schema do Flyway quản lý** | Flyway tạo bảng từ `database/order-service/V1__init_schema.sql` (không sửa) và **V2 mới** (`idempotency_key`, chỉ mục); `ddl-auto=validate`; tiền `long`/`BIGINT`, thời gian `Instant`/`TIMESTAMPTZ`, trạng thái `@Enumerated(STRING)` khớp `CHECK`. | Đạt |
| **V. Spec-Driven, từng bước có duyệt** | Plan dừng chờ duyệt; không viết code; tasks theo P1/P2/P3. Không làm Should/Could (mã giảm giá, báo cáo, Admin xem đơn). | Đạt |
| **VI. Hỏi, không đoán** | Phiên bản tra từ start.spring.io và BOM trên Maven Central (D80), không đoán; tên vai trò kiểm trong mã (D90). Không động tới điểm treo nào (QĐ9 giờ mở cửa không liên quan). Điểm plan tự chốt được liệt kê ở mục "Lệch so với spec" để sinh viên duyệt. | Đạt |

**Kiểm lại sau Phase 1:** data-model, contracts không thêm phụ thuộc liên database, không thêm client HTTP khác, không đọc JWT ở service. V2 chỉ thêm cột và chỉ mục, có lý do. **Đạt**, không có vi phạm cần biện minh.

## Quyết định cho các điều kiện P1–P7 của spec

### P1. Đường đọc nội bộ ở restaurant-service và chặn ở Gateway

- **Đường:** `GET /internal/order-lookup?dishIds=…` (1–31 mã) ở restaurant-service; trả trạng thái thô của món (`restaurantId`, `name`, `price`, `approvalStatus`, `deleted`, `available`, `hasImage`) và của quán (`name`, `ownerId`, `approvalStatus`, `operatingStatus`, `deliveryFee`). Hợp đồng: [contracts/restaurant-internal-api.md](contracts/restaurant-internal-api.md); quyết định: research.md D83.
- **Đọc thẳng database**, giao dịch chỉ đọc, không qua đệm Redis của 006.
  *Lý do:* đường công khai thiếu `ownerId`, ảnh món và bị đệm; đặt hàng cần giá mới nhất. Một lời gọi cho cả giỏ.
- **Chặn từ ngoài:** thêm `/api/*/internal` và `/api/*/internal/**` vào `app.gateway.denied-paths` (luôn 403, kiểm trước xác thực, mọi phương thức), nên route bắt-tất-cả `/api/restaurant-service/**` không chuyển tiếp được. Test G1–G8 ở [contracts/gateway-delta.md](contracts/gateway-delta.md) (research.md D84).
  *Lý do:* dùng lại cơ chế đã có cho actuator; che sẵn cho `/internal` của mọi service sau. `public-paths` khớp mọi phương thức nhưng không có mẫu nào trùng `/internal`, và `denied-paths` được kiểm trước.
- **Bổ sung khi lập task (sinh viên, 2026-12-07): test G9** cho các biến dạng đường dẫn tới `/internal`:
  - các dạng thử: `//internal`, `/./internal`, `/restaurants/../internal`, `%2e%2e`, `%69nternal`, chữ hoa;
  - kỳ vọng: bị chặn (`403` hoặc `400`) và máy chủ giả không nhận yêu cầu nào;
  - G9 thất bại thì **ghi rõ trong báo cáo**, không tự sửa Gateway ngoài phạm vi task.
- **Ảnh món trong bản chụp:** lưu **đường ảnh công khai** `/api/restaurant-service/dishes/{dishId}/image` (hoặc `NULL`), không lưu khóa tệp (research.md D85).
  *Lý do:* order-service không phục vụ được khóa tệp, và khóa chết khi quán thay ảnh. Hạn chế: đường này hiện ảnh hiện tại, 404 khi món bị gỡ.

### P2. OpenFeign, Circuit Breaker, Bulkhead

- **Dependency:** `spring-cloud-starter-openfeign` (5.0.4), `spring-cloud-starter-circuitbreaker-resilience4j` (5.0.3, Resilience4j 2.3.0), `io.github.resilience4j:resilience4j-bulkhead` (khai báo riêng vì optional). Tất cả không ghi phiên bản, theo BOM Spring Cloud 2025.1.4 (research.md D80; nguồn: start.spring.io, các BOM trên Maven Central, tài liệu chính thức).
- **Giữ Spring Cloud 2025.1.4** dù start.spring.io gợi ý 2025.1.5, vì phiên bản đã ghim cho cả dự án.
- **Ghi `docs/phien-ban-cong-nghe.md`:** thêm mục "Tính năng 008" ở bước implement, từ `.\mvnw -pl order-service dependency:tree`. Bước plan chỉ tạo tài liệu của plan, theo yêu cầu của lệnh này.
- **Ngưỡng** (research.md D81):

  | Thông số | Giá trị |
  |---|---|
  | Feign | connect 1 s, read 2 s |
  | TimeLimiter | 3 s (mặc định 1 s sẽ cắt trước Feign) |
  | Circuit Breaker | COUNT_BASED 10, tối thiểu 5 lời gọi, lỗi 50 %, gọi chậm 2 s, mở 10 s, half-open 2 |
  | Bulkhead | Semaphore, 20 đồng thời, chờ 100 ms |
  | Retry | không |

  Mọi lỗi của lời gọi → `503 RESTAURANT_SERVICE_UNAVAILABLE`, không đổi dữ liệu.
- **Bổ sung khi lập task (sinh viên, 2026-12-07): Circuit Breaker bỏ qua lỗi 4xx**, có test:
  - `ignoreExceptions: feign.FeignException$FeignClientException`, nên mã 4xx không được tính là lỗi làm mở mạch;
  - 4xx từ đường nội bộ là lỗi hợp đồng giữa hai service, không phải lỗi sẵn sàng, nên order-service trả `500 INTERNAL_ERROR` (không phải `503`);
  - 5xx, hết giờ và lỗi nối vẫn được tính vào mạch và trả `503`.
  *Lý do:* đường nội bộ trong cùng mạng và luôn trả 200 khi khỏe, nên lỗi nào cũng là lỗi thật; mạch mở nhanh để demo thấy được pattern.

### P3. Mã đơn

Redis `INCR order:code-seq:{yyMMdd}` (hạn 48 giờ). Ngày tính theo **giờ Việt Nam** (`Asia/Ho_Chi_Minh`, cấu hình được). Số lấy trước giao dịch. Nếu vi phạm `uq_orders_code`, lấy số mới và thử lại tối đa 3 lần. Vượt 9999 → `503 ORDER_CODE_EXHAUSTED` (research.md D86).

*Lý do:* `INCR` nguyên tử nên duy nhất khi đồng thời mà không cần khóa toàn cục trong database. Không cần bảng mới. Giỏ đã phụ thuộc Redis nên không thêm điểm hỏng mới. Ngày phải khớp lịch khách đọc.

### P4. Vai trò

Đã kiểm trong mã: `RoleCode` của identity-service có `CUSTOMER`, `MERCHANT`, `ADMIN`; Gateway dùng `hasAnyRole` với claim `roles` và gửi xuống `X-User-Roles` không có tiền tố. Luật mới ở Gateway:

- `/api/order-service/cart[/**]` và `/api/order-service/orders[/**]`: `CUSTOMER`.
- `/api/order-service/merchant/orders[/**]`: `MERCHANT`.

`RoleInterceptor` của order-service kiểm lại đúng bảng này (research.md D90, [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 3).

*Lý do:* hai lớp kiểm theo mẫu 004. Tiền tố `/merchant/` tách hẳn đường của quán khỏi đường của khách, nên một mẫu ứng với đúng một vai trò.

### P5. Khóa chống trùng `Idempotency-Key`

- **Nơi lưu:** cột `orders.idempotency_key VARCHAR(64)`, kèm chỉ mục duy nhất có điều kiện `(customer_id, idempotency_key)`, thêm ở **migration mới V2**. Khóa giữ vĩnh viễn cùng đơn.
- **Định dạng khóa:** 8–64 ký tự `[A-Za-z0-9_-]`.
- **Gửi lại khi đơn đã có:** trả `200` cùng đơn (lần đầu `201`).
- **Yêu cầu thứ hai đến khi yêu cầu đầu còn xử lý:** lệnh chèn chờ trên chỉ mục duy nhất. Yêu cầu đầu xác nhận thì yêu cầu thứ hai nhận `200` cùng đơn. Chờ quá `lock_timeout` 3 s thì trả `409 ORDER_REQUEST_IN_PROGRESS` (research.md D87).

*Lý do:* ràng buộc nằm **trong cùng giao dịch** với đơn, nên bảo đảm nhiều nhất một đơn kể cả khi tiến trình chết giữa chừng. Khóa chỉ lưu ở Redis không làm được điều này.

### P6. Phong bì lỗi, mã lỗi, phân trang

Chép mẫu của restaurant-service gồm `ApiError` (`code`, `message`, `timestamp`, `traceId`, `errors[]`) và thêm trường tùy chọn `details` cho lỗi cần mang dữ liệu. Phân trang như 006: `page` từ 0, `size` 1–100 mặc định 20. Danh sách mã lỗi mới: [contracts/common.md](contracts/common.md) mục 3 (research.md D91).

*Lý do:* thống nhất với 004–007 để giao diện xử lý lỗi một cách. `details` cần cho các lỗi `PRICE_CHANGED`, `DISH_UNAVAILABLE`, `CART_RESTAURANT_CONFLICT`, `INVALID_STATUS_TRANSITION`.

### P7. Ước lượng số task

| Phase | Nội dung | Ước lượng |
|---|---|---|
| Setup + Foundational | Module, pom, Dockerfile (+ dòng COPY ở 4 Dockerfile cũ), compose, cấu hình, V2; danh tính, lỗi, phân trang; đường nội bộ restaurant-service + test; Gateway deny + luật vai trò + test G1–G9; Feign client + CB/Bulkhead + test D82 | ~24 |
| US1 (P1) | Giỏ: Lua, chuẩn hóa, 5 đường, test; đặt hàng: kiểm theo D88, mã đơn, ghi giao dịch, chống trùng, test đồng thời; xem đơn: danh sách, chi tiết | ~30 |
| US2 (P2) | Máy trạng thái + test mọi cặp; cập nhật có điều kiện; 7 đường của quán; outbox; test đồng thời, quyền | ~14 |
| US3 (P3) | Hủy của khách + test | ~4 |
| Polish | Smoke `smoke-008.ps1`, đột biến lõi, `giai-thich-kiem-thu.md`, `phien-ban-cong-nghe.md`, tiến độ, hạn chế | ~6 |
| **Tổng** | | **~78** |

Tổng ~78, sát ngưỡng khoảng 80 nhưng chưa vượt, nên **đề xuất giữ một `tasks.md`**. Nếu bước tasks đếm ra quá 80, tách tại ranh P1/P2:

- **008a** gồm Setup, Foundational, US1, Polish phần P1.
- **008b** gồm US2, US3 và dùng suất dự phòng.

Lý do chọn ranh này: sau US1, đơn đã tạo và xem được, chạy độc lập được. Quyết định tách để ở bước tasks, trước implement (6A nguyên tắc 4).

## Thứ tự kiểm khi đặt hàng (FR-024) và phân biệt lỗi 409

Theo research.md D88; mỗi bước dừng ở lỗi đầu tiên và không ghi gì trước bước 9:

1. Danh tính và vai trò.
2. Định dạng `Idempotency-Key`.
3. Đơn đã có theo khóa → `200`.
4. Lỗi trường (gom hết).
5. VNPAY → `400`.
6. Giỏ trống → `409 CART_EMPTY`.
7. Một lời gọi Feign.
8. Kiểm lần lượt:
   - 8a. **Quán** → `409 RESTAURANT_NOT_ACCEPTING_ORDERS`.
   - 8b. **Món** → `409 DISH_UNAVAILABLE`; loại các dòng đó khỏi giỏ.
   - 8c. **Tổng tiền** → `409 PRICE_CHANGED`.
9. Mã đơn, rồi một giao dịch ghi đơn.
10. Xóa giỏ → `201`.

Ba lỗi 409 sinh viên yêu cầu phân biệt (research.md D89):

| `code` | Nghĩa | `details` |
|---|---|---|
| `PRICE_CHANGED` | Tổng tiền tính lại khác `expectedTotal` | `cart` với giá mới |
| `INVALID_STATUS_TRANSITION` | Bước chuyển trạng thái không hợp lệ, hoặc thua khi tranh nhau | `currentStatus` |
| `ORDER_REQUEST_IN_PROGRESS` | Cùng khóa, yêu cầu trước chưa xong sau 3 s | không có |

## Project Structure

### Documentation (this feature)

```text
specs/008-order-service/
├── spec.md
├── plan.md                         # tệp này
├── research.md                     # D80–D97
├── data-model.md                   # khớp V1, V2 mới, máy trạng thái, Redis
├── quickstart.md
├── contracts/
│   ├── common.md                   # danh tính, phong bì lỗi, mã lỗi, phân trang, OrderDetail
│   ├── cart-api.md                 # UC13
│   ├── order-api.md                # UC14 COD, UC19, UC17
│   ├── merchant-order-api.md       # UC25, UC26
│   ├── restaurant-internal-api.md  # P1
│   ├── gateway-delta.md            # P1, P4
│   └── outbox-events.md
├── checklists/requirements.md
└── tasks.md                        # bước /speckit-tasks (chưa tạo)
```

### Source Code (repository root)

```text
pom.xml                                   # thêm <module>order-service</module>
docker-compose.yml                        # thêm service order-service (profile gateway, không publish cổng)
discovery-server/Dockerfile, api-gateway/Dockerfile, identity-service/Dockerfile, restaurant-service/Dockerfile
                                          # thêm COPY order-service/pom.xml (POM cha có module mới)
database/order-service/
└── V2__order_idempotency_and_merchant_index.sql   # MỚI (V1 không sửa)

order-service/                            # MỚI
├── pom.xml                               # resources lấy database/order-service/V*.sql → db/migration
├── Dockerfile
└── src/
    ├── main/java/vn/giaodoan/order/
    │   ├── OrderServiceApplication.java  # @EnableFeignClients
    │   ├── config/                       # OrderProperties (confirm-timeout, code-zone), Redis, WebConfig, Clock
    │   ├── security/                     # CurrentUser, CurrentUserResolver, RoleInterceptor
    │   ├── web/                          # ApiError (+details), ApiException, ErrorCode, FieldError, GlobalExceptionHandler, PageResponse
    │   ├── restaurant/                   # RestaurantLookupClient (@FeignClient), DTO, RestaurantLookupGateway (bắt lỗi → 503)
    │   ├── cart/                         # CartStore (Lua), CartScripts, CartLine, NoteNormalizer, LineId, CartService, CartController, CartView
    │   ├── order/                        # Order, OrderItem, OrderStatusHistory, enums, repositories, OrderCodeGenerator,
    │   │                                 # PlaceOrderService, OrderWriter (giao dịch), OrderQueryService, CustomerOrderController,
    │   │                                 # OrderStateMachine, OrderTransitionService, MerchantOrderController, OrderDetailMapper
    │   └── outbox/                       # OutboxEvent, OutboxEventRepository, OrderEventWriter, payload records
    ├── main/resources/application.yml    # cổng 8086/8087, datasource order_db, redis, feign, resilience4j, app.order.*
    └── test/java/vn/giaodoan/order/      # đơn vị (chuẩn hóa, máy trạng thái, tính tiền) + tích hợp (Testcontainers, máy chủ giả)

restaurant-service/src/main/java/vn/giaodoan/restaurant/
└── internal/                             # MỚI: InternalOrderLookupController, OrderLookupQuery, OrderLookupResponse
restaurant-service/src/test/java/.../internal/   # InternalOrderLookup*Test

api-gateway/src/main/resources/application.yml    # denied-paths /internal, role-rules order-service
api-gateway/src/test/java/vn/giaodoan/gateway/security/   # InternalPathsDeniedTest, OrderRoutesTest
scripts/smoke-008.ps1                             # MỚI
```

**Structure Decision**: thêm một module Maven `order-service` theo đúng bố cục của `restaurant-service`, gồm gói theo miền, migration lấy từ `database/` lúc build, Dockerfile nhiều tầng. Không tạo module thư viện dùng chung: phong bì lỗi và `CurrentUser` được chép, vì mỗi service phải triển khai độc lập. restaurant-service chỉ thêm gói `internal`, api-gateway chỉ đổi cấu hình và thêm test.

## Chiến lược kiểm thử (tóm tắt, chi tiết ở quickstart.md mục 2–3)

- Viết test trước cho quy tắc nghiệp vụ: chuẩn hóa ghi chú, `lineId`, tính tiền, máy trạng thái (mọi cặp), thứ tự kiểm D88.
- Test tích hợp order-service dùng PostgreSQL và Redis thật, cùng máy chủ restaurant giả. Gồm:
  - test đồng thời cho chống trùng (10 luồng) và tranh chấp trạng thái;
  - test mạch mở, bulkhead đầy;
  - test giao dịch: lỗi giữa chừng không để lại đơn nửa chừng.
- restaurant-service: test đường nội bộ gồm đủ trạng thái và không chạm Redis. api-gateway: G1–G8.
- Đột biến thủ công chỉ ở các điểm lõi 6A; `giai-thich-kiem-thu.md` dài 1 trang.

## Complexity Tracking

Không có vi phạm constitution. Hai điểm có làm thêm, ghi để duyệt:

| Điểm | Vì sao cần | Phương án đơn giản hơn bị loại vì |
|---|---|---|
| Migration V2 (cột `idempotency_key` + 2 chỉ mục) | Chống trùng phải nằm trong cùng giao dịch tạo đơn (SC-003); danh sách đơn của quán lọc theo `merchant_id` | Khóa chỉ ở Redis không nguyên tử với giao dịch PostgreSQL; lọc theo `restaurant_id` phải gọi Feign mỗi lần xem danh sách |
| Trường `details` trong phong bì lỗi | `PRICE_CHANGED` phải trả giá mới; `INVALID_STATUS_TRANSITION` phải trả trạng thái hiện tại (spec US2-8, US3-2) | Nhét vào `message` thì giao diện không đọc được |

## Lệch so với spec.md (cần sinh viên duyệt)

1. **Gửi lại cùng khóa trả `200`, lần đầu `201`.** Spec chỉ ghi "nhận lại đúng đơn"; plan chốt thêm mã HTTP. Lần gửi lại không kiểm thân yêu cầu và không đọc giỏ, nên **cùng khóa mà thân khác vẫn nhận đơn cũ** (D87). **Đã thay (củng cố sau 011, việc 1):** cùng khóa mà thân khác nay trả `409 IDEMPOTENCY_KEY_REUSED`, xem contracts/order-api.md mục 1.
2. **Yêu cầu trùng đang xử lý thường không nhận `409`:** nó chờ rồi nhận `200` cùng đơn. Chỉ trả `409 ORDER_REQUEST_IN_PROGRESS` khi chờ quá 3 s.
3. **Ảnh món trong đơn không phải bản chụp thật** (D85): đơn hiện ảnh hiện tại của món, và ảnh mất khi món bị gỡ. Tên, giá, ghi chú vẫn là bản chụp thật. Ghi vào hạn chế.
4. **Thêm migration V2** (cột `idempotency_key`, `uq_orders_customer_idempotency`, `idx_orders_merchant_status`). Spec cho phép khi có lý do (P5).
5. **Mã đơn theo ngày giờ Việt Nam.** Vượt 9999 đơn một ngày thì từ chối `503 ORDER_CODE_EXHAUSTED`. Mã có thể nhảy số khi một lần đặt thất bại sau khi đã lấy số. Spec không nói ba điểm này.
6. **Giỏ trống khi đặt hàng trả `409 CART_EMPTY`.** Spec chỉ ghi "bị từ chối".
7. **Thêm món** (spec FR-015, US1-10 chỉ ghi "từ chối với lý do tương ứng"):
   - món không có, chưa duyệt, đã xóa, hoặc quán chưa duyệt → `404 DISH_NOT_FOUND`, gộp chung như 006 ẩn quán chưa duyệt;
   - quán tạm ngưng → `409 RESTAURANT_NOT_ACCEPTING_ORDERS`;
   - hết món → `409 DISH_UNAVAILABLE`.
8. **Đổi số lượng hoặc ghi chú một dòng giỏ không kiểm lại món.** Thêm món thì có kiểm; khi đổi, món có thể đã hết nhưng sẽ hiện `available = false` khi xem giỏ và bị chặn khi đặt hàng.
9. **Client không gửi `version` khi đổi trạng thái** (D93). Service tự đọc rồi cập nhật có điều kiện; FR-043 vẫn đạt.
10. **`{orderId}` trên đường dẫn là mã nội bộ (số)**, không phải `orderCode`. Spec US2-11 và clarify A4 ghi "tra theo mã đơn"; plan hiểu là mã đơn nội bộ. `orderCode` vẫn có trong mọi phản hồi.
11. **Thứ tự sắp xếp của hai danh sách của quán:**
    - đơn chờ xác nhận theo hạn xác nhận tăng dần;
    - đơn đang xử lý theo thời điểm tạo tăng dần.
    Spec không nói.
12. **Dòng thời gian không trả `actorId`**, chỉ `actorType`, để không lộ mã người dùng. Spec chỉ ghi "dòng thời gian".
13. **`docs/phien-ban-cong-nghe.md` cập nhật ở bước implement**, từ `dependency:tree`, không ở bước plan. Spec P2 ghi "plan MUST … ghi vào", nhưng lệnh plan lần này chỉ cho tạo tài liệu của plan. Phiên bản đã tra nằm ở research.md D80.
14. **Không nâng Spring Cloud lên 2025.1.5**, dù start.spring.io gợi ý bản này cho Boot 4.1.2. Giữ 2025.1.4 theo `pom.xml` gốc.
15. **Gateway chặn `/api/*/internal/**` cho mọi service**, không chỉ restaurant-service. Rộng hơn spec P1 nhưng cùng mục đích.
