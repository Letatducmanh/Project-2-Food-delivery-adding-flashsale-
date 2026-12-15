# Research: 008-order-service

**Ngày**: 2026-12-07 · **Spec**: [spec.md](spec.md) · **Plan**: [plan.md](plan.md)

Mỗi mục: **Quyết định**, **Lý do**, **Phương án đã loại**. Mã D80 trở đi để không trùng D1–D79 của 001–007.

---

## D80. Phiên bản và dependency (điều kiện P2)

**Nguồn đã tra (2026-12-07):**

- start.spring.io (`/pom.xml?bootVersion=4.1.2&dependencies=cloud-feign,cloud-resilience4j,web,data-jpa,data-redis,flyway,cloud-eureka`): artifact `spring-cloud-starter-openfeign`, `spring-cloud-starter-circuitbreaker-resilience4j`; start.spring.io hiện gợi ý Spring Cloud **2025.1.5** cho Boot 4.1.2. `/metadata/client`: `cloud-feign` và `cloud-resilience4j` hợp lệ cho Boot `[4.0.0, 4.3.0.M1)`.
- BOM `spring-cloud-dependencies-2025.1.4.pom` (Maven Central): `spring-cloud-openfeign` **5.0.4**, `spring-cloud-circuitbreaker` **5.0.3**, `spring-cloud-netflix` 5.0.3, `spring-cloud-commons` 5.0.4.
- `spring-cloud-openfeign-dependencies-5.0.4.pom`: Feign (`feign-bom`) **13.6.1**.
- `spring-cloud-circuitbreaker-dependencies-5.0.3.pom`: `resilience4j-bom` **2.3.0**.
- `spring-cloud-starter-circuitbreaker-resilience4j-5.0.3.pom`: kéo `resilience4j-circuitbreaker`, `resilience4j-timelimiter`; `spring-cloud-circuitbreaker-resilience4j-5.0.3.pom` có `resilience4j-bulkhead` ở dạng **optional** và `resilience4j-spring-boot3`.
- `spring-cloud-starter-netflix-eureka-client-5.0.3.pom`: đã kéo `spring-cloud-starter-loadbalancer` (Feign gọi `lb://restaurant-service` qua Eureka).
- Tài liệu chính thức: Spring Cloud OpenFeign, mục "Feign Spring Cloud CircuitBreaker Support" (`spring.cloud.openfeign.circuitbreaker.enabled=true`, tên mạch `<Client>#<method>(<params>)`, `alphanumeric-ids`, cấu hình `spring.cloud.openfeign.client.config.<name>.connectTimeout/readTimeout`); Spring Cloud CircuitBreaker, mục "Bulkhead pattern supporting" (có `resilience4j-bulkhead` trên classpath thì mọi lời gọi được bọc Bulkhead; mặc định `FixedThreadPoolBulkhead`, đặt `spring.cloud.circuitbreaker.resilience4j.enableSemaphoreDefaultBulkhead=true` để dùng `SemaphoreBulkhead`).

**Quyết định:**

| Dependency (order-service) | Phiên bản | Ghi chú |
|---|---|---|
| `org.springframework.cloud:spring-cloud-starter-openfeign` | 5.0.4 (BOM 2025.1.4) | Không ghi phiên bản trong `pom.xml` |
| `org.springframework.cloud:spring-cloud-starter-circuitbreaker-resilience4j` | 5.0.3 (BOM) | Resilience4j 2.3.0 |
| `io.github.resilience4j:resilience4j-bulkhead` | 2.3.0 (qua `resilience4j-bom` mà BOM Spring Cloud nhập) | **Phải khai báo riêng** vì là optional; không ghi phiên bản |
| `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway`, `flyway-database-postgresql`, `postgresql`, `-actuator`, `-data-redis`, `spring-cloud-starter-netflix-eureka-client` | theo Boot 4.1.2 / BOM | Như restaurant-service |

Giữ **Spring Cloud 2025.1.4** (đã ghim ở `pom.xml` gốc, CLAUDE.md); không nâng lên 2025.1.5 trong 008. Phiên bản **thực sự được nạp** ghi vào `docs/phien-ban-cong-nghe.md` mục mới "Tính năng 008" ở bước implement, lấy từ `.\mvnw -pl order-service dependency:tree` (như 004–006), kèm xác nhận cây **không có** RestTemplate/WebClient do mã dùng, `spring-kafka`, `spring-boot-starter-security`.

**Rủi ro ghi lại:** `spring-cloud-circuitbreaker-resilience4j` 5.0.3 kéo `resilience4j-spring-boot3` trên Boot 4. Có test khởi động thật và test "mạch mở sau N lỗi" (D82) để phát hiện ngay nếu cấu hình `resilience4j.*` không được đọc.

**Phương án đã loại:** nâng Spring Cloud lên 2025.1.5 (đổi nền chung giữa chừng, ngoài phạm vi); tự viết Circuit Breaker (trái mục tiêu trình bày pattern); `spring-cloud-starter-circuitbreaker-reactor-resilience4j` (service dùng servlet).

## D81. Ngưỡng Feign, TimeLimiter, Circuit Breaker, Bulkhead (P2)

**Quyết định** (`application.yml` của order-service, đặt cho client `restaurant-service`):

| Thông số | Giá trị | Lý do |
|---|---|---|
| Feign `connectTimeout` | 1000 ms | Cùng mạng Docker; nối lâu hơn 1 giây là có vấn đề |
| Feign `readTimeout` | 2000 ms | Đường nội bộ đọc thẳng DB tối đa 31 món, thường dưới 100 ms |
| TimeLimiter `timeoutDuration` | 3 s | **Mặc định của Resilience4j là 1 s**, sẽ cắt trước `readTimeout`; đặt lớn hơn read để lỗi hết giờ do Feign báo |
| CB `slidingWindowType` / `slidingWindowSize` | COUNT_BASED / 10 | |
| CB `minimumNumberOfCalls` | 5 | Mạch không mở vì 1–2 lỗi lẻ |
| CB `failureRateThreshold` | 50 % | |
| CB `slowCallDurationThreshold` / `slowCallRateThreshold` | 2 s / 100 % | Chỉ coi chậm khi mọi lời gọi đều chậm |
| CB `waitDurationInOpenState` | 10 s | Demo thấy mạch mở rồi tự thử lại |
| CB `permittedNumberOfCallsInHalfOpenState` | 2 | |
| Bulkhead | Semaphore (`enableSemaphoreDefaultBulkhead=true`), `maxConcurrentCalls` 20, `maxWaitDuration` 100 ms | Servlet đã có luồng riêng; thread pool bulkhead thêm một lớp luồng không cần |
| Retry | Không | Thử lại khi restaurant-service quá tải làm tải tệ hơn; khách tự thử lại |

**Bổ sung (sinh viên, khi lập task):** Circuit Breaker đặt `ignoreExceptions: feign.FeignException$FeignClientException`. Mã 4xx không tính vào mạch và trả `500 INTERNAL_ERROR`, vì đó là lỗi hợp đồng giữa hai service. Có test riêng.

Mọi lỗi khác của lời gọi (hết giờ, lỗi nối, 5xx, mạch mở `CallNotPermittedException`, bulkhead đầy `BulkheadFullException`) → `503 RESTAURANT_SERVICE_UNAVAILABLE` "Chưa kiểm tra được thông tin quán, vui lòng thử lại", không đổi dữ liệu (FR-003). Đường nội bộ luôn trả `200` khi chạy đúng (D83): mã 5xx và lỗi nối, hết giờ là lỗi thật, đếm vào mạch; mã 4xx là lỗi hợp đồng, không đếm vào mạch (`ignoreExceptions`) và trả `500 INTERNAL_ERROR`.

**Phương án đã loại:** fallback trả dữ liệu cũ (đặt hàng phải dùng giá mới; spec E1 yêu cầu không tạo đơn).

## D82. Cách kiểm thử lời gọi Feign

**Quyết định:** test tích hợp dựng một máy chủ HTTP giả bằng `com.sun.net.httpserver.HttpServer` của JDK (không thêm thư viện), trỏ `restaurant-service` tới nó bằng `spring.cloud.discovery.client.simple.instances.restaurant-service[0].uri` và tắt Eureka trong test. Test: trả dữ liệu đúng; trả 500; chậm hơn `readTimeout`; mạch mở sau 5 lỗi rồi lời gọi kế tiếp **không chạm** máy chủ giả; bulkhead đầy.

**Phương án đã loại:** WireMock / Spring Cloud Contract (thêm dependency); gọi restaurant-service thật trong test của order-service (phụ thuộc chéo module).

## D83. Đường đọc nội bộ ở restaurant-service (điều kiện P1)

**Quyết định:** `GET /internal/order-lookup?dishIds=1,2,3` ở restaurant-service (hợp đồng [contracts/restaurant-internal-api.md](contracts/restaurant-internal-api.md)).

- Nhận 1–31 mã món (30 dòng giỏ + 1 món đang thêm), trùng thì gộp; sai định dạng hoặc ngoài khoảng: `400 VALIDATION_ERROR`.
- **Đọc thẳng database** (`dishes` nối `restaurants`), không qua đệm Redis của 006, chỉ đọc (`@Transactional(readOnly = true)`).
- Trả `200` với hai danh sách: `dishes` (mã, mã quán, tên, giá, trạng thái duyệt, đã xóa mềm hay chưa, còn bán, có ảnh hay không) và `restaurants` (mã, tên, `ownerId`, trạng thái duyệt, trạng thái nhận đơn, phí giao) của mọi quán có món được tìm thấy. Món không tồn tại thì **vắng mặt** trong `dishes`, không phải lỗi. Trả **trạng thái thô**; order-service tự quyết món nào bán được (một nơi giữ quy tắc).
- Không trả khóa tệp ảnh (`image_url`), chỉ `hasImage`.
- Không đòi vai trò ở `RoleInterceptor` của restaurant-service (lời gọi từ service không mang `X-User-*`).

**Lý do:** đường công khai của 006 thiếu `ownerId`, ảnh món và đi qua đệm (chi tiết quán đệm 10 phút), trong khi đặt hàng cần giá và tình trạng mới nhất. Một lời gọi cho cả giỏ (không gọi từng món) giữ số lời gọi Feign bằng 1 mỗi thao tác. Dùng `GET` vì là đọc (nguyên tắc II).

**Phương án đã loại:** dùng đường công khai `/restaurants/{id}/menu` (đệm, thiếu `ownerId`); `POST` với thân JSON (đọc nên dùng `GET`; 31 số vừa trong URL); endpoint riêng cho quán và cho món (2 lời gọi).

## D84. Chặn đường nội bộ ở Gateway (P1)

**Quyết định:** thêm `/api/*/internal` và `/api/*/internal/**` vào `app.gateway.denied-paths` (cơ chế sẵn có của 001 cho actuator: **luôn 403, kiểm trước xác thực, mọi phương thức**, không chuyển tiếp xuống service). Áp cho mọi service, nên đường `/internal/**` của service sau (payment, flashsale) cũng được che sẵn.

Test định tuyến mới ở `api-gateway` (theo mẫu `SecurityChainOrderTest`): `GET`, `POST`, `HEAD` tới `/api/restaurant-service/internal/order-lookup` khi không token, có token `CUSTOMER`, `MERCHANT`, `ADMIN` đều `403 FORBIDDEN`, máy chủ giả phía sau không nhận yêu cầu nào; biến thể đường (`/api/restaurant-service/internal`, `/internal/x/y`, chữ hoa `/INTERNAL/...` không khớp nên rơi xuống route chung và bị restaurant-service trả 404) được kiểm; route bắt-tất-cả `/api/restaurant-service/**` vẫn chạy cho đường khác.

**Lớp thứ hai:** restaurant-service và order-service không publish cổng ra máy host (như 004). Không thêm khóa bí mật giữa service (ngoài phạm vi; ghi hạn chế).

**Phương án đã loại:** route riêng với `SetStatus=404` (chỉ chặn được restaurant-service, dễ quên khi thêm service); đặt đường nội bộ trên cổng quản trị (8085, phải cấu hình Feign gọi cổng khác Eureka đăng ký).

## D85. Ảnh món trong bản chụp đơn (P1)

**Quyết định:** `order_items.dish_image_url` lưu **đường ảnh công khai tương đối** `/api/restaurant-service/dishes/{dishId}/image` khi `hasImage = true`, `NULL` khi món không có ảnh.

**Lý do:** order-service không đọc được kho ảnh của restaurant-service (nguyên tắc I); lưu khóa tệp vô dụng và còn chết khi chủ quán thay ảnh (005 dọn tệp cũ). Đường công khai đã có, không cần sửa gì thêm.

**Hệ quả đã chấp nhận (ghi hạn chế):** không phải bản chụp thật của ảnh: hiển thị ảnh **hiện tại** của món; món bị gỡ hoặc ngừng duyệt thì đường trả 404 và giao diện hiện ảnh giữ chỗ. Tên, giá, ghi chú vẫn là bản chụp thật.

**Phương án đã loại:** chép tệp ảnh sang order-service (thêm kho tệp, thêm lời gọi tải ảnh); đường ảnh theo khóa tệp ở restaurant-service (thêm đường công khai mới, giữ tệp cũ mãi).

## D86. Mã đơn `DH` + `yyMMdd` + 4 số (P3)

**Quyết định:**

- **Bộ đếm:** Redis `INCR order:code-seq:{yyMMdd}`, đặt hạn 48 giờ cho khóa ở lần tăng đầu (`EXPIRE ... NX`). Lấy số **trước** khi mở giao dịch ghi đơn.
- **Ngày:** theo giờ Việt Nam, `ZoneId.of("Asia/Ho_Chi_Minh")` cấu hình ở `app.order.code-zone`, tính từ `Clock` của service (JVM chạy UTC). Mã là thứ khách đọc, nên đơn đặt 06:30 sáng giờ Việt Nam mang ngày hôm đó, không phải ngày UTC hôm trước.
- **Duy nhất khi đồng thời:** `INCR` nguyên tử; `uq_orders_code` của V1 là lưới cuối. Nếu chèn đơn bị vi phạm `uq_orders_code` (chỉ xảy ra khi Redis mất dữ liệu và đếm lại), lấy số mới và thử lại giao dịch, tối đa 3 lần, rồi `500 INTERNAL_ERROR`. Lý do chọn `500`: đây là lỗi hệ thống do bộ đếm Redis bị đặt lại, thử lại ngay vẫn có thể trùng nên không phải lỗi tạm thời (khác `503`).
- **Vượt 9999 đơn một ngày:** `INCR` trả > 9999 thì từ chối `503 ORDER_CODE_EXHAUSTED` "Hệ thống tạm ngưng nhận đơn trong ngày", không tạo đơn. Demo và load test (100 suất) cách xa ngưỡng này.
- Số bị bỏ qua (đơn thất bại sau khi đã lấy số) là chấp nhận được: spec không đòi mã liên tục.

**Lý do:** không thêm bảng, không khóa toàn cục trong database; giỏ hàng vốn đã cần Redis nên không thêm điểm hỏng mới cho luồng đặt hàng.

**Phương án đã loại:** bảng đếm theo ngày (thêm migration, mọi đơn trong ngày tranh một dòng); `pg_advisory_xact_lock` + `max(order_code)` (khóa toàn cục cả ngày, nhầm lẫn khi hết giờ chờ khóa với D87); mở rộng sang 5 chữ số (so chuỗi sai thứ tự, lệch spec).

## D87. Khóa chống trùng `Idempotency-Key` (P5)

**Quyết định:**

- **Nơi lưu:** cột mới `orders.idempotency_key VARCHAR(64)` (cho phép `NULL`: đơn Flash Sale ở 015 không có khóa) và chỉ mục duy nhất có điều kiện `uq_orders_customer_idempotency (customer_id, idempotency_key) WHERE idempotency_key IS NOT NULL`. Thêm bằng **migration mới** `V2__order_idempotency_and_merchant_index.sql` (data-model.md mục 3).
- **Định dạng khóa:** 8–64 ký tự `[A-Za-z0-9_-]` (giao diện dùng UUID). Thiếu, rỗng hoặc sai: `400 VALIDATION_ERROR` tại trường `Idempotency-Key`.
- **Thời gian giữ:** giữ cùng đơn, không hết hạn. Phạm vi theo khách: hai khách dùng cùng chuỗi không đụng nhau.
- **Luồng:**
  1. Kiểm định dạng khóa.
  2. Tìm đơn `(customer_id, idempotency_key)`: có thì trả **`200`** kèm chi tiết đơn đó (lần đầu là `201`), **không** kiểm lại thân yêu cầu, không đọc giỏ.
  3. Không có: chạy luồng đặt hàng (D88). Trong giao dịch đặt `SET LOCAL lock_timeout = '3s'`.
  4. Lệnh chèn vi phạm `uq_orders_customer_idempotency` (một yêu cầu cùng khóa vừa xác nhận trước): giao dịch hủy, tìm lại đơn theo khóa và trả `200` như bước 2.
- **Yêu cầu thứ hai đến khi yêu cầu đầu còn xử lý:** PostgreSQL bắt lệnh chèn thứ hai **chờ** trên chỉ mục duy nhất tới khi giao dịch đầu kết thúc; đầu xác nhận thì thứ hai nhận `200` cùng đơn, đầu hủy thì thứ hai tự tạo đơn. Chỉ khi phải chờ quá `lock_timeout` 3 s thì trả `409 ORDER_REQUEST_IN_PROGRESS` "Đơn hàng đang được xử lý, vui lòng thử lại sau giây lát". Lệnh chèn `orders` chỉ có thể chờ trên khóa trùng đang chờ xác nhận (mã đơn khác nhau nhờ D86), nên lỗi này đúng nghĩa "trùng đang xử lý".
- **Cùng khóa, thân khác:** trả đơn đã tạo bởi khóa đó (khóa đại diện cho một lần bấm; giao diện đổi khóa khi khách sửa giỏ hoặc thông tin, giả định A7). **Đã thay (củng cố sau 011, việc 1):** thân khác vân tay thì `409 IDEMPOTENCY_KEY_REUSED`; đơn cũ chưa có vân tay vẫn trả `200`.

**Lý do:** ràng buộc duy nhất trong cùng giao dịch tạo đơn bảo đảm "nhiều nhất một đơn mỗi khóa" ngay cả khi tiến trình chết giữa chừng (SC-003). Khóa chỉ ở Redis không giao dịch cùng PostgreSQL: đơn đã ghi mà ghi khóa lỗi thì lần thử lại tạo đơn thứ hai.

**Phương án đã loại:** Redis `SET NX` trạng thái `PROCESSING`/mã đơn (không nguyên tử với giao dịch DB); bảng khóa riêng (thêm bảng, cùng tác dụng với một cột); trả `409` ngay khi thấy trùng đang xử lý (khách phải tự gọi lại mới biết đơn).

**Ảnh hưởng schema:** V1 **không sửa**; V2 là file mới (CLAUDE.md, nguyên tắc IV).

## D88. Thứ tự kiểm khi đặt hàng (FR-024)

**Quyết định** (mỗi bước dừng ở lỗi đầu tiên, trước bước 9 không ghi gì vào database):

1. Danh tính và vai trò (`X-User-Id`, `CUSTOMER`) — interceptor.
2. Định dạng `Idempotency-Key` → `400`.
3. Đơn sẵn có theo khóa → `200` đơn đó (D87).
4. Thân yêu cầu: gom **mọi** lỗi trường (người nhận, điện thoại, địa chỉ, `expectedTotal`, `paymentMethod` thiếu hoặc lạ) → `400 VALIDATION_ERROR`.
5. `paymentMethod = VNPAY` → `400 PAYMENT_METHOD_NOT_SUPPORTED`.
6. Đọc giỏ (Redis lỗi → `503 CART_STORE_UNAVAILABLE`); giỏ trống hoặc hết hạn → `409 CART_EMPTY`.
7. Một lời gọi Feign `order-lookup` (lỗi → `503 RESTAURANT_SERVICE_UNAVAILABLE`).
8. Kiểm theo thứ tự **quán → món → tổng tiền**:
   - 8a. **Quán** của giỏ không có trong phản hồi, chưa `APPROVED`, hoặc không `OPEN` → `409 RESTAURANT_NOT_ACCEPTING_ORDERS`; giỏ giữ nguyên.
   - 8b. **Món**: mỗi dòng có món vắng mặt, khác quán của giỏ, không `APPROVED`, đã xóa mềm, hoặc hết món → gom tất cả, **loại các dòng đó khỏi giỏ** (một script Lua), trả `409 DISH_UNAVAILABLE` kèm danh sách dòng bị loại và giỏ còn lại.
   - 8c. **Tổng tiền**: tính theo FR-025; khác `expectedTotal` → `409 PRICE_CHANGED` kèm giỏ với giá, phí giao và tổng mới; giỏ giữ nguyên.
9. Lấy mã đơn (D86), mở giao dịch: chèn `orders`, `order_items`, `order_status_history`, `outbox_events`; xác nhận.
10. Xóa giỏ (lỗi chỉ ghi log, FR-028); trả `201`.

**Lý do:** quán hỏng thì mọi món đều vô nghĩa, báo quán trước; món hỏng thì tổng tiền chưa có nghĩa, báo món trước giá. Gọi Feign **ngoài** giao dịch để không giữ kết nối database khi chờ mạng.

## D89. Phân biệt các lỗi 409 (yêu cầu của sinh viên)

| Mã (`code`) | Khi nào | `details` |
|---|---|---|
| `PRICE_CHANGED` | Đặt hàng: tổng tính lại khác `expectedTotal` (D88 bước 8c) | `cart`: giỏ với giá mới (cùng dạng `GET /cart`) |
| `INVALID_STATUS_TRANSITION` | Đổi trạng thái (quán hoặc khách hủy) không hợp lệ từ trạng thái hiện tại, kể cả bên thua khi hai thao tác tranh nhau | `currentStatus` |
| `ORDER_REQUEST_IN_PROGRESS` | Cùng `Idempotency-Key`, yêu cầu trước chưa xong sau 3 s chờ (D87) | không có |

Các 409 khác: `CART_EMPTY`, `CART_RESTAURANT_CONFLICT`, `CART_FULL`, `CART_QUANTITY_EXCEEDED`, `DISH_UNAVAILABLE`, `RESTAURANT_NOT_ACCEPTING_ORDERS` (đầy đủ ở [contracts/common.md](contracts/common.md)).

## D90. Vai trò ở Gateway và order-service (P4)

**Đã kiểm:** `identity-service/.../user/RoleCode.java` có `CUSTOMER`, `MERCHANT`, `ADMIN`; đăng ký khách hàng gán `RoleCode.CUSTOMER` (`AuthController`). Gateway (`JwtRolesConverter`) đổi claim `roles` thành `ROLE_<mã>`, `SecurityChains.roleRulesThenAuthenticated` dùng `hasAnyRole(<mã>)`, `IdentityHeaderGlobalFilter` gửi xuống `X-User-Roles` là mã viết hoa nối dấu phẩy, không tiền tố. `application.yml` có route `order-service` (`/api/order-service/**`, 1MB, giới hạn tần suất) nhưng chưa có `role-rules` nào cho nó.

**Quyết định:** thêm vào `app.gateway.role-rules` (mọi phương thức):

| Mẫu | Vai trò |
|---|---|
| `/api/order-service/cart`, `/api/order-service/cart/**` | `CUSTOMER` |
| `/api/order-service/orders`, `/api/order-service/orders/**` | `CUSTOMER` |
| `/api/order-service/merchant/orders`, `/api/order-service/merchant/orders/**` | `MERCHANT` |

Không thêm đường công khai nào cho order-service. Đường khác của order-service: phải đăng nhập (luật mặc định), service trả 404. order-service có `RoleInterceptor` riêng kiểm lại đúng bảng trên (mẫu của restaurant-service, D13), thiếu hoặc sai `X-User-Id` → `401 UNAUTHENTICATED`, sai vai trò → `403 FORBIDDEN`.

## D91. Phong bì lỗi, mã lỗi, phân trang (P6)

**Quyết định:** chép mẫu của restaurant-service (`ApiError`, `ApiException`, `ErrorCode`, `FieldError`, `GlobalExceptionHandler`, `PageResponse`), không tạo module dùng chung (mỗi service độc lập). Phong bì: `code`, `message`, `timestamp`, `traceId`, `errors[]` (chỉ khi lỗi theo trường) và **thêm** `details` (đối tượng, chỉ khi có) cho các lỗi cần mang dữ liệu (D89, `CART_RESTAURANT_CONFLICT`, `DISH_UNAVAILABLE`). Phân trang như 006: `page` từ 0, `size` 1–100 mặc định 20, phản hồi `{content, page, size, totalElements, totalPages}`, lỗi `page`/`size` gom vào một `400 VALIDATION_ERROR`. Danh sách mã: [contracts/common.md](contracts/common.md).

## D92. Giỏ hàng trong Redis

**Quyết định:** HASH `cart:{customerId}`, trường `restaurant` = mã quán, mỗi dòng một trường `{dishId}|{ghi chú đã chuẩn hóa}` = số lượng (UC13 bước 3). Mọi thao tác ghi là **một script Lua** (thêm, đổi, xóa dòng, loại dòng khi đặt hàng) để kiểm luật một quán, gộp, ≤ 99, ≤ 30 dòng và đặt `EXPIRE 86400` một cách nguyên tử; xóa cả giỏ là `DEL`. Đọc (`HGETALL`) không gia hạn (giả định A1). Redis lỗi: `503 CART_STORE_UNAVAILABLE`; cấu hình như restaurant-service (thời hạn 500 ms, `disconnectedBehavior=REJECT_COMMANDS`).

**Mã dòng (`lineId`)**: Base64URL không đệm của chuỗi UTF-8 `{dishId}|{ghi chú}`; giao diện coi là chuỗi mờ. `lineId` sai định dạng hoặc không có trong giỏ: `404 CART_LINE_NOT_FOUND`.

**Ghi chú:** bỏ khoảng trắng hai đầu, chuẩn hóa NFC, rỗng = không có ghi chú, tối đa 200 code point, không chứa ký tự điều khiển (`400`).

**Phương án đã loại:** `WATCH/MULTI` (thử lại khi tranh chấp, phức tạp hơn Lua); JSON một chuỗi (phải đọc, sửa, ghi toàn bộ).

## D93. Đổi trạng thái có điều kiện

**Quyết định:** mọi bước đổi trạng thái là một câu `UPDATE orders SET status = :to, <thời điểm> = :now, updated_at = :now, version = version + 1 [, cancel_reason, cancel_note, cancelled_at] WHERE id = :id AND status = :from AND version = :version`, với `:from`, `:version` vừa đọc; cùng giao dịch chèn `order_status_history` và (nếu có) `outbox_events`. Số dòng = 0 → đọc lại, trả `409 INVALID_STATUS_TRANSITION` kèm trạng thái hiện tại. Máy trạng thái (bảng bước hợp lệ) là một lớp thuần có test cho **mọi cặp** (trạng thái × thao tác). Client **không** gửi `version` (khác 004): hai tab cùng đọc một trạng thái thì một bên thắng, đủ cho FR-043. Trường `version` của thực thể **không** dùng `@Version` của JPA (tránh hai cơ chế cùng lúc); thực thể chỉ ghi bằng câu lệnh trên.

## D94. Sự kiện outbox

**Quyết định:** theo mẫu outbox của restaurant-service: `aggregate_type = 'Order'` (cùng kiểu chữ với `Restaurant` của restaurant-service), `aggregate_id` = mã đơn nội bộ, `topic = 'order-events'`, `status = 'PENDING'`; `id` (UUID) dùng làm mã sự kiện cho `processed_events` ở 010. Loại và nội dung: [contracts/outbox-events.md](contracts/outbox-events.md). 008 không có job phát.

## D95. Chỉ mục danh sách đơn của quán

**Quyết định:** thêm trong cùng V2 chỉ mục `idx_orders_merchant_status (merchant_id, status, created_at)`. **Lý do:** FR-040 lọc theo `merchant_id = X-User-Id` (QĐ4: kiểm theo chủ, không giả định một quán), V1 chỉ có `idx_orders_restaurant_status` theo `restaurant_id`; màn hình đơn của quán (009) hỏi lại mỗi 5 giây. Chỉ mục chỉ thêm, không đổi bảng.

**Phương án đã loại:** lọc theo `restaurant_id` (order-service phải gọi Feign hỏi quán của chủ ở mỗi lần xem danh sách).

## D96. Cổng, Docker, Flyway

**Quyết định:** order-service cổng **8086**, quản trị **8087** (tiếp nối 8082–8085). Migration lấy từ `database/order-service` lúc build (khối `resources` như restaurant-service). `docker-compose.yml`: thêm service `order-service` ở profile `gateway`, không publish cổng, phụ thuộc postgres, redis, discovery-server; mọi `Dockerfile` thêm dòng `COPY order-service/pom.xml` vì POM cha thêm module. Database `order_db` và tài khoản `order_svc` **đã có** trong `database/postgres-init/00-create-databases.sql`.

## D97. Kiểm thử và kiểm đột biến (quy trình gọn mục 6)

- Test viết trước cho quy tắc: chuẩn hóa ghi chú, gộp dòng, luật một quán, 30 dòng, 99, hạn giỏ (Redis thật, Testcontainers), tính tiền, máy trạng thái mọi cặp, D88 từng bước.
- Test tích hợp: PostgreSQL 16 + Redis 8 thật, máy chủ giả restaurant (D82); đồng thời: 10 luồng cùng khóa (SC-003), hai thao tác đổi trạng thái cùng lúc (SC-005).
- Kiểm đột biến thủ công **chỉ** ở các điểm 6A liệt kê (spec SC-009); ghi `giai-thich-kiem-thu.md` 1 trang.
- Smoke một lần qua Gateway thật (không chạy hai chế độ Docker).
