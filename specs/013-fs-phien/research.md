# Research: flashsale-service, phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên (013)

Đánh số tiếp từ D185 của spec 012. Mỗi điều kiện cho plan ở mục Assumptions của [spec.md](spec.md) có một quyết định; bảng đối chiếu ở cuối. Các mục D186, D187, D191, D204 từng có nhãn ĐỀ XUẤT; sinh viên đã duyệt toàn bộ phương án khuyến nghị (2026-12-20) nên nay mang nhãn **ĐÃ CHỐT (sinh viên duyệt)**. Mặc định trong cấu hình là đúng các giá trị đã chốt; đổi bằng biến môi trường không cần sửa mã.

Nguồn đã đọc: `spec.md` (Clarifications, A1–A12, 12 điều kiện), `docs/thiet-ke-csdl.md` mục 5, `database/flashsale-service/V1__init_schema.sql`, `database/postgres-init/00-create-databases.sql`, `order-service` (pom, `application.yml`, `RestaurantLookup`, `OrderExpiryService`, `OrderEventWriter`, `RoleInterceptor`, `CartScripts`, `ClockConfig`, test `MutableClock`), `specs/008-order-service/contracts/` (`common.md`, `restaurant-internal-api.md`, `gateway-delta.md`), `specs/010` và `specs/011` (outbox, `SKIP LOCKED`, bộ hủy quá hạn), `api-gateway` (`application.yml`, `application-test.yml`, `OrderRoutesTest`), `docker-compose.yml`, 6 Dockerfile, `scripts/verify-infra.ps1`, `docs/phien-ban-cong-nghe.md` mục 10–12.

---

## D186. Cổng ứng dụng và cổng quản trị (điều kiện 6) — ĐÃ CHỐT (sinh viên duyệt)

**Quyết định (đã chốt):** ứng dụng **8092**, quản trị (actuator, healthcheck) **8093**; không publish ra máy host; Gateway nối qua Eureka `lb://flashsale-service` (route đã có từ 001).

**Lý do:** các cổng đã dùng trong repo: 8080 Gateway, 8081 quản trị Gateway/Eureka, 8761 Eureka, 8082–8083 identity, 8084–8085 restaurant, 8086–8087 order, 8090–8091 payment; 8088 (bộ `exp-*` ngoài dự án) và 8089 (Kafka UI) bị tránh theo yêu cầu. 8092–8093 là cặp liền kề tự do đầu tiên, giữ quy ước "cổng chẵn ứng dụng, cổng lẻ quản trị" của order (8086/8087) và restaurant (8084/8085). Đã `grep` toàn bộ `application*.yml`, `docker-compose.yml` và `docs/`: không nơi nào dùng 8092 hay 8093.

**Phương án đã loại:** 8088–8091 (cấm hoặc đã dùng); 8094+ (không có lý do bỏ 8092); cổng trùng giữa ứng dụng và quản trị (không dùng một cổng cho cả hai vì healthcheck của Compose không được bị rate limit hay chặn bởi luật nghiệp vụ, như các service khác).

## D187. Đường dẫn ba nhóm API, luật vai trò ở Gateway (điều kiện 6, FR-003, FR-004) — ĐÃ CHỐT (sinh viên duyệt)

**Quyết định (đã chốt):** đường **phía service** (Gateway bỏ `/api/flashsale-service`):

| Nhóm | Đường | Vai trò |
|---|---|---|
| Admin | `/admin/sessions` (GET danh sách, POST tạo), `/admin/sessions/{id}` (PUT sửa), `/admin/sessions/{id}/cancel` (POST), `/admin/sessions/{id}/items` (GET đăng ký của phiên), `/admin/items/{itemId}/approve`, `/admin/items/{itemId}/reject` (POST) | `ADMIN` |
| Merchant | `/merchant/sessions` (GET phiên mở đăng ký), `/merchant/items` (GET của mình, POST đăng ký) | `MERCHANT` |
| Công khai | `/sessions` (GET, chính xác một đường) | không cần token |

Gateway: `role-rules` thêm `/api/flashsale-service/admin`, `/admin/**` → `[ADMIN]` và `/api/flashsale-service/merchant`, `/merchant/**` → `[MERCHANT]` (liệt kê cả đường gốc lẫn `/**` như 008 và 011); `public-paths` thêm **đúng một** mẫu `/api/flashsale-service/sessions` (không ký tự đại diện). `denied-paths` `/api/*/internal/**` đã chặn mọi đường nội bộ, không đổi. Phải thêm cùng mẫu vào `api-gateway/src/test/resources/application-test.yml` vì danh sách `public-paths` của tệp test **thay thế nguyên khối** danh sách của `application.yml`. `GatewayIntegrationTest` đã có `flashsale-service` trong danh sách instance tĩnh.

**Lý do:** tiền tố `/admin/**` và `/merchant/**` cho phép một luật vai trò mỗi nhóm và `RoleInterceptor` của service dùng cùng mẫu (như `/merchant/orders/**` của 008). Mẫu công khai khớp **mọi phương thức** nên đường công khai không thể là tiền tố của đường ghi: `/sessions` không là tiền tố của `/admin/sessions` hay `/merchant/items`, và ở 014 các đường mua phải nằm dưới `/items/...` hay `/reservations` (ghi vào hợp đồng, mục "Quy ước cho 014"); service trả `405` cho mọi phương thức khác `GET`/`HEAD` ở `/sessions` (FR-004). `/sessions/**` công khai bị **cấm** (một `POST /sessions/{id}/...` về sau sẽ thành công khai không cần token).

**Phương án đã loại:** một tiền tố `/flash-sale/**` cho cả ba nhóm (không tách được vai trò bằng một luật); đường công khai có biến `/sessions/{id}` (mẫu cho phép đường con ghi trùng); `/public/sessions` (thêm tiền tố vô ích, khác quy ước `/restaurants` của 006); dùng `PATCH` cho sửa phiên (cần hợp nhất trường thiếu với trường cũ rồi kiểm lại; PUT toàn bộ đơn giản và `version` trong thân buộc người sửa đã thấy bản mới nhất).

## D188. Module Maven, Dockerfile, Compose (điều kiện 6, FR-001, FR-002)

**Quyết định:**
- Module `flashsale-service` (package gốc `vn.giaodoan.flashsale`) thêm vào `<modules>` của `pom.xml` gốc; `flashsale-service/pom.xml` lấy migration từ `database/flashsale-service/V*.sql` vào `db/migration` lúc build (khối `resources` như `order-service/pom.xml`), surefire `-Duser.timezone=UTC`.
- `flashsale-service/Dockerfile` theo mẫu `order-service/Dockerfile`; **mọi Dockerfile của module khác** (`api-gateway`, `discovery-server`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`) phải thêm `COPY flashsale-service/pom.xml flashsale-service/` (chú thích trong Dockerfile hiện có đã yêu cầu; thiếu thì Maven báo thiếu module khi build trong Docker). Đây là thay đổi ngoài module, liệt kê ở "Lệch so với spec" trong plan.md.
- `docker-compose.yml`: dịch vụ `flashsale-service` ở profile `gateway`, không `ports`, `depends_on`: `postgres`, `redis`, `discovery-server` (**không** `kafka`: 013 không có Kafka); biến `FLASHSALE_DB_URL`, `FLASHSALE_DB_PASSWORD` (mặc định `flashsale_dev_pwd` như các service khác), `REDIS_HOST`, `REDIS_PORT`, `EUREKA_URL`; healthcheck `curl -fsS http://localhost:8093/actuator/health`. Cập nhật chú thích đầu tệp (danh sách service, cổng không publish). Không đổi `verify-infra.ps1` (kiểm cổng publish: flashsale không publish gì).
- Dùng lại role `flashsale_svc` và `flashsale_db` của `00-create-databases.sql`; không đổi tệp đó (do đó không phải `down -v`).

**Phương án đã loại:** `depends_on: kafka` (gây lệ thuộc không cần); cổng publish để debug (vi phạm Nguyên tắc III); sao chép Dockerfile bằng đa-module Maven build chung (đổi cách build của cả repo).

## D189. Dependency (điều kiện 8, FR-404)

**Quyết định:** lấy nguyên khai báo của `order-service/pom.xml` (phiên bản theo BOM Spring Boot 4.1.2 và Spring Cloud 2025.1.4, đã ghi ở `docs/phien-ban-cong-nghe.md` mục 10 và 12), **bỏ** `spring-boot-starter-kafka`, `event-consumer-common`, `testcontainers-kafka` (013 không phát, không nhận Kafka). Còn lại: `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway` + `flyway-database-postgresql`, `postgresql` (runtime), `-actuator`, `-data-redis`, `spring-cloud-starter-netflix-eureka-client`, `spring-cloud-starter-openfeign` (5.0.4, Feign 13.6.1), `spring-cloud-starter-circuitbreaker-resilience4j` (5.0.3, Resilience4j 2.3.0), `resilience4j-bulkhead` (khai báo riêng vì optional), test: `-webmvc-test`, `-data-jpa-test`, `-flyway-test`, `-validation-test`, `-actuator-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql` (2.0.5). Redis test dùng `GenericContainer("redis:8")` (như order-service). **Không** thêm Redisson, ShedLock, WireMock, Redlock hay thư viện khóa. Task đầu của implement chạy `.\mvnw.cmd -pl flashsale-service dependency:tree`, so với kỳ vọng trên, ghi mục 13 vào `docs/phien-ban-cong-nghe.md` (đếm dòng, xác nhận không có `spring-kafka`, `spring-boot-starter-security`, `webflux`).

**Lý do:** không đoán phiên bản; mọi dependency đã được kiểm ở 008–011 trong cùng BOM. Máy chủ giả restaurant-service trong test dùng `com.sun.net.httpserver` của JDK như `FakeRestaurantServer` của order-service.

**Phương án đã loại:** `spring-boot-starter-kafka` ngay bây giờ (không dùng tới tới 014; thêm vào làm service khởi động đòi Kafka); Redisson/Lua qua thư viện khác (ngoài danh sách, Constitution cấm Redlock); WireMock (thêm thư viện cho việc JDK làm được).

## D190. Cách ghi dữ liệu: `@Version`, cập nhật có điều kiện, khóa dòng phiên (điều kiện 10, FR-104, 105, 211, 305)

**Quyết định:** ba kiểu ghi, mỗi kiểu dùng đúng chỗ:
1. **Admin sửa và hủy phiên:** thực thể JPA `FlashSaleSession` có `@Version` (cột `version` của `V1`). Yêu cầu mang `version`; service đọc phiên, kiểm `status = SCHEDULED` rồi **so `version` của thực thể với `version` của yêu cầu** (lệch → `409 VERSION_CONFLICT`), sửa và `flush`; Hibernate thêm `WHERE version = ?` nên bên nào đổi phiên trước (Admin khác hoặc bộ lập lịch) làm bên sau nhận `OptimisticLockingFailureException` → `409 VERSION_CONFLICT`. Mọi nơi khác đổi phiên đều **tăng `version`**, nên kiểm trạng thái ở trên không thể cũ mà `version` vẫn khớp.
2. **Bộ lập lịch mở, đóng, đóng bù:** `UPDATE flash_sale_sessions SET status = ..., version = version + 1, updated_at = :now WHERE id = :id AND status = :from AND version = :v AND <điều kiện giờ>` (JDBC), kết quả số dòng: `1` thắng, `0` bỏ qua im lặng (D192).
3. **Duyệt, từ chối đăng ký:** `UPDATE flash_sale_items SET status = ..., review_note, reviewed_by, reviewed_at, updated_at, version = version + 1 WHERE id = :id AND status = 'PENDING'` (không cần `version` từ máy khách: chỉ có một đường rời `PENDING`, nên "ai thắng trước" đã đủ; `0` dòng → `409 ITEM_ALREADY_REVIEWED` với `currentStatus`). **Mọi ghi vào đăng ký (tạo, duyệt, từ chối) mở giao dịch ngắn và đọc hàng phiên bằng `SELECT status FROM flash_sale_sessions WHERE id = ? FOR SHARE`**, rồi kiểm `SCHEDULED` (khác → `409 SESSION_NOT_SCHEDULED`). Lý do ở D196.

**Lý do:** Hibernate `@Version` là cách dự án đã chốt cho các bảng có `version` (`docs/tien-do-thiet-ke-csdl.md` mục "Khóa lạc quan"); bộ lập lịch cần một câu lệnh duy nhất vừa kiểm trạng thái vừa kiểm giờ nên dùng JDBC (như `OrderExpiryService`). `FOR SHARE` không chặn người đọc khác và chỉ xung đột với `UPDATE` hàng phiên, đúng thứ cần: việc mở phiên chờ các ghi đăng ký đang dở, không phải ngược lại.

**Phương án đã loại:** khóa bi quan `SELECT ... FOR UPDATE` quanh việc nạp (giữ khóa suốt lời gọi Feign và Redis, chặn Admin sửa phiên); gửi `version` cho cả duyệt/từ chối (không thêm an toàn, chỉ thêm lỗi vô ích cho Admin thứ hai); bỏ `FOR SHARE` (cho phép đăng ký lọt vào phiên vừa mở, D196).

## D191. Bộ lập lịch: một lượt, thứ tự bước, cửa sổ nạp, nhịp, lô (điều kiện 3, FR-301, 306, 307) — ĐÃ CHỐT (sinh viên duyệt)

**Quyết định:** `LifecycleScheduler` (`@Scheduled(fixedDelayString = "${app.flashsale.lifecycle.interval}")`, `@ConditionalOnProperty("app.flashsale.lifecycle.enabled")` mặc định bật, test tắt) gọi `LifecycleService.runOnce(Instant now)` với `now` từ bean `Clock` (không `now()` của PostgreSQL). Một lượt chạy **năm bước theo thứ tự**, mỗi bước chọn tối đa `batch-size` phiên (`ORDER BY start_at`), mỗi phiên xử lý trong try riêng, lỗi một phiên không dừng lượt (FR-306):
1. **Đóng:** `ACTIVE` có `end_at <= now` → `ENDED` (D198).
2. **Đóng bù:** `SCHEDULED` có `end_at <= now` → `ENDED`, không nạp, không sự kiện (D198).
3. **Mở:** `SCHEDULED` có `start_at <= now < end_at` → nạp rồi mở (D194–D196).
4. **Nạp trước:** `SCHEDULED` có `now < start_at <= now + preload-window` → chỉ nạp (và làm mới nếu lệch, D195, D197).
5. **Dọn khóa mồ côi:** `CANCELLED` có `end_at > now` → xóa khóa Redis của phiên (D197).
Mỗi lượt ghi một dòng INFO tóm tắt (số phiên đã nạp, mở, đóng, đóng bù, lỗi kèm mã phiên) chỉ khi có việc, DEBUG khi không (FR-306).

**Giá trị đã chốt (cấu hình `app.flashsale.lifecycle.*`):**

| Khóa | Giá trị chốt | Lý do |
|---|---|---|
| `interval` | `5s` (fixedDelay) | SC-005 cho phép trễ tới nhịp + 10 giây; 5 giây cho demo mở "đúng giờ" mà mỗi lượt chỉ vài truy vấn nhỏ (số phiên rất ít vì không chồng giờ). 011 dùng 10s cho đơn quá hạn (chịu được trễ hơn) |
| `preload-window` | `5m` | đủ ≥ 60 lượt thử lại khi Redis hoặc restaurant-service lỗi tạm thời trước giờ mở, ngắn để khóa Redis không nằm lâu trước giờ bán; Admin vẫn sửa/hủy được (D197) |
| `batch-size` | `20` | số phiên tối đa mỗi bước mỗi lượt; thực tế ≤ vài phiên |
| `key-ttl-after-end` | `1d` | đúng spec ("giờ kết thúc cộng một ngày") nhưng đưa vào cấu hình theo FR-301 |

Bảng trên đã được sinh viên duyệt (2026-12-20). Đổi sau này (ví dụ `interval: 10s`, `preload-window: 10m`) chỉ đổi mặc định hoặc biến môi trường.

**Lý do thứ tự:** đóng trước mở: phiên cũ đã hết hạn không còn giữ khung giờ cho phiên sau; "mở" trước "nạp trước" để phiên đã đến giờ không phải chờ lượt sau.

**Phương án đã loại:** hai bộ lập lịch riêng (nạp và vòng đời; hai lượt cùng một phiên đua nhau, thêm luồng); `@Scheduled(cron)` theo giờ phiên (phiên là dữ liệu động); quét mọi phiên mỗi lượt không chặn (lô chặn việc bị mắc kẹt); cửa sổ nạp lớn (30 phút+: khóa nằm lâu, nhiều lượt Feign vô ích).

## D192. Chạy an toàn khi có hai bản service (điều kiện 10, FR-305, SC-005)

**Quyết định:** **cập nhật có điều kiện, không khóa dòng**. Hai bản cùng chọn một phiên, cùng nạp (idempotent, D195), cùng chạy `UPDATE ... WHERE status = :from AND version = :v AND <giờ>`; đúng một bản nhận `1` dòng và **chỉ bản đó** ghi dòng outbox (cùng giao dịch, D199); bản kia nhận `0` và coi là "đã xong", không lỗi. Phiên bị bản kia mở giữa chừng không bị bản này làm hỏng: việc nạp của bản này là no-op (khóa đã có).

**Lý do:** bước mở **không nằm trong một giao dịch database** (nó gọi Redis và Feign, có thể chậm); `SELECT ... FOR UPDATE SKIP LOCKED` (như 010 và 011) chỉ có nghĩa nếu giữ khóa suốt giao dịch, mà giữ khóa suốt lời gọi ngoài sẽ làm `UPDATE` của Admin chờ (D190). Ở 011 mỗi bước là một giao dịch database ngắn nên `SKIP LOCKED` hợp lý; ở 013 phần kiểm có điều kiện là cái đúng. Chi phí hai bản cùng nạp là vài lệnh `EXISTS` thừa và có thể một lời gọi `order-lookup` thừa mỗi phiên, chấp nhận được.

**Phương án đã loại:** `SKIP LOCKED` quanh toàn bộ lượt (khóa giữ quá lâu); khóa tư vấn PostgreSQL `pg_try_advisory_lock` (thêm cơ chế, khóa mồ côi khi bản chết); ShedLock/Redlock (cấm, Constitution); chọn một bản "leader" bằng Eureka (phức tạp, không cần).

## D193. Lời gọi `order-lookup`: Feign, Circuit Breaker, ánh xạ lỗi, kiểm khi đăng ký (điều kiện 9, FR-202, 203, 213)

**Quyết định:** sao chép nguyên cấu hình của order-service (D80, D81 của 008): `@FeignClient(name = "restaurant-service")` với `lookup(@RequestParam("dishIds") Collection<Long>)`, `connectTimeout 1000`, `readTimeout 2000`; Circuit Breaker `slidingWindow COUNT_BASED 10`, `minimumNumberOfCalls 5`, `failureRateThreshold 50`, `slowCallDurationThreshold 2s`, `waitDurationInOpenState 10s`, `permittedNumberOfCallsInHalfOpenState 2`, bỏ qua `FeignClientException` (4xx là lỗi hợp đồng), TimeLimiter `3s`, Bulkhead semaphore `maxConcurrentCalls 20`, `maxWaitDuration 100ms`. **Một mạch cho cả hai nơi gọi** (đăng ký và nạp): khi restaurant-service chết, mạch mở cho cả hai, đúng thực tế. Mã Java của `RestaurantLookup` giữ chuỗi dịch lỗi của order-service nhưng ném `RestaurantUnavailableException` (không phải `ApiException`) để bộ lập lịch bắt riêng; `GlobalExceptionHandler` đổi ngoại lệ đó thành `503 RESTAURANT_SERVICE_UNAVAILABLE` cho đường đăng ký. 4xx của `order-lookup` (lỗi hợp đồng) → `500 INTERNAL_ERROR` ở đường đăng ký, và **lỗi của lượt nạp** (không mở, nhật ký ERROR) ở bộ lập lịch. Nhật ký chỉ ghi tên lớp ngoại lệ và mã HTTP, không thân phản hồi (như order-service).

**Kiểm khi đăng ký** (một lời gọi với đúng một `dishId`), sau khi qua bước kiểm dữ liệu và kiểm phiên: `dish` có trong `dishes`; `dish.approvalStatus = APPROVED` và `!dish.deleted`; `restaurant = restaurants[dish.restaurantId]` có `approvalStatus = APPROVED` và `ownerId == X-User-Id`. **Không xét** `available` và `operatingStatus` (FR-213). Bất kỳ điều kiện nào trượt (món không có, món quán khác, món chưa duyệt, đã xóa, quán chưa duyệt) → **cùng một phản hồi** `404 DISH_NOT_FOUND` "Không đăng ký được món này" (FR-203: không lộ món của quán khác). Rồi kiểm `salePrice < dish.price` (giá gốc lấy từ phản hồi, FR-204). Snapshot: `restaurant.name`, `dish.name`, `imageUrl` = `/api/restaurant-service/dishes/{id}/image` khi `hasImage` (cùng cách D85 của 008), `original_price = dish.price`, `restaurant_id`, `merchant_id = X-User-Id`.

**Lý do:** đã chạy thật ở 008 (mạch, hạn chờ, ngưỡng), không có lý do chỉnh; dùng một mạch tránh hai bộ đếm cho một phụ thuộc. Tên cột `dish_name`, `restaurant_name` ≤ 150 khớp độ dài `dishes.name`, `restaurants.name` (150), nên không cắt.

**Phương án đã loại:** hai mạch riêng (hai lượt nạp lỗi vẫn để mạch của đăng ký đóng, không có lợi); đọc `available`/`operatingStatus` (trái FR-213); tin `restaurantId`/`price` do Merchant gửi (không có kiểm chủ quán); thử lại tự động trong Feign (nhân số lời gọi khi dịch vụ đang chết).

## D194. Nạp: bỏ qua món đã có khóa, chia lô 31 mã, lookup xong mới ghi (điều kiện 12, FR-312, FR-304)

**Quyết định:** `SessionLoader.load(session, now)` trả `LoadResult` (`LOADED` nếu mọi bước xong, ngoại lệ `LoadFailedException` nếu Redis hoặc restaurant-service lỗi). Các bước:
1. **Làm mới nếu lệch (D197):** `HMGET fs:session:{id} name startAt endAt`; có khóa mà lệch DB → xóa khóa của phiên (D197) trước khi tiếp.
2. Đọc từ database các đăng ký `APPROVED` của phiên (`SELECT ... WHERE session_id = ? AND status = 'APPROVED' ORDER BY id`), phiên có thể không có món nào (FR-314).
3. **Xác định món đã nạp:** một lần `pipeline` `EXISTS fs:item:{id}` và `EXISTS fs:stock:{id}` cho **mọi** món `APPROVED`. Món có cả hai khóa là *đã nạp*: **không gọi `order-lookup`, không ghi** (đây là lý do một phiên đã nạp đủ tốn 0 lời gọi Feign mỗi lượt, chỉ vài lệnh Redis). Món thiếu một hoặc cả hai khóa là *cần nạp*.
4. **Chia lô và hỏi `order-lookup`** chỉ cho món cần nạp: tách `dishId` thành lô `lookup-batch-size` (cấu hình, **mặc định 31, tối đa 31**, kiểm khi khởi động: quá 31 thì service không khởi động, vì `order-lookup` trả `400` cho 32 mã trở lên); gọi tuần tự từng lô; gom kết quả **vào bộ nhớ**. Lô nào lỗi (mạch mở, hết giờ, 5xx) → `LoadFailedException`, **chưa ghi gì vào Redis** (spec: "chưa nạp").
5. **Lọc đủ điều kiện:** món có trong `dishes`, `listed()` (`APPROVED` và chưa xóa mềm), `dish.restaurantId == item.restaurant_id`, quán trong `restaurants` có `approvalStatus = APPROVED`. Không xét `available`, `operatingStatus` (FR-212, FR-213). Món trượt: **bỏ qua**, không đổi database, ghi INFO `itemId` và lý do (`DISH_NOT_LISTED`, `RESTAURANT_NOT_APPROVED`, `DISH_MISSING`), không dữ liệu cá nhân.
6. **Ghi** `fs:session` (D195) rồi từng món đủ điều kiện bằng một script (D195); Redis lỗi giữa chừng → `LoadFailedException`; phần đã ghi giữ nguyên (lượt sau bỏ qua chúng nhờ bước 3), không cần dọn.
7. Trả `LoadResult` kèm `loadedItemIds` (mọi món có đủ hai khóa sau lượt này, kể cả món đã nạp từ trước) và `skippedItemIds` (món bị bỏ qua ở bước 5); D196 dùng hai tập này để kiểm lúc mở.

**Món bị bỏ qua** (bước 5) được hỏi lại ở lượt sau (A11: có thể được nạp nếu điều kiện hồi phục). Mỗi lượt trong cửa sổ nạp 5 phút ở nhịp 5 giây là tối đa 60 lời gọi/phiên cho nhóm món đang bị bỏ qua; số món bị bỏ qua thực tế gần 0 nên chấp nhận. **Không** nhớ "món đã bị bỏ qua" ở bộ nhớ hay Redis.

**Lý do:** đáp đúng điểm 2 của yêu cầu: không gọi Feign lại cho món đã nạp, không phát sinh lỗi "lookup chết làm phiên đã nạp đủ không mở được" (mỗi lượt vẫn nạp được vì không cần lookup). "Lookup xong mới ghi" bảo đảm FR-304 ("restaurant-service không phản hồi: chưa nạp").

**Phương án đã loại:** lookup mọi món mỗi lượt (như bản đầu: tốn Feign, mạch dễ mở vì lỗi vô nghĩa, mở được phiên lệ thuộc restaurant-service dù đã nạp đủ); lưu "đã kiểm" trong bộ nhớ hay Redis (mất khi khởi động lại, hai bản không đồng bộ, và A11 muốn kiểm lại); ghi từng lô ngay khi lookup xong lô đó (có phần đã nạp khi lô sau lỗi; hợp lệ nhưng khó giải thích, bỏ); một lời gọi 31+ mã (hợp đồng cấm).

## D195. Khóa Redis, script nạp không ghi đè, phát hiện nạp dở dang (điều kiện 4, FR-302, 303, TTL)

**Quyết định:**
- **Khóa** (theo `docs/thiet-ke-csdl.md` mục 5): `fs:session:{sessionId}` HASH {`name`, `startAt`, `endAt`} (epoch mili giây, `endAt` để 014 kiểm giờ; **không có `status`**: DB là nguồn trạng thái, tránh ghi Redis hai lần khi mở, D196); `fs:item:{itemId}` HASH {`sessionId`, `dishId`, `dishName`, `restaurantId`, `salePrice`, `originalPrice`, `totalQuantity`, `maxPerCustomer`, `status` = `APPROVED`}; `fs:stock:{itemId}` STRING số nguyên. `fs:buyers:{itemId}` không tạo.
- **Hạn sống:** `PEXPIREAT` tuyệt đối bằng `end_at + key-ttl-after-end` (mili giây epoch), tính ở service và truyền vào script; nạp lặp luôn cho cùng một hạn tuyệt đối. `end_at + 1d` đã qua thì không nạp.
- **Số suất ban đầu** = `total_quantity - sold_quantity` đọc từ database lúc nạp (A2). `sold_quantity` luôn 0 ở 013.
- **Hai script Lua** (`StringRedisTemplate.execute(RedisScript)`, một lần gọi nguyên tử mỗi script):
  - `LOAD_SESSION` (`KEYS[1]` = `fs:session:{id}`): `if EXISTS == 1 then return 0 end; HSET ...; PEXPIREAT; return 1`.
  - `LOAD_ITEM` (`KEYS[1]` = `fs:item:{id}`, `KEYS[2]` = `fs:stock:{id}`): **kiểm từng khóa riêng**, tạo khóa **chưa có** và không đụng khóa đã có: `local made = 0; if EXISTS(KEYS[1]) == 0 then HSET + PEXPIREAT; made = made + 1 end; if EXISTS(KEYS[2]) == 0 then SET stock + PEXPIREAT; made = made + 2 end; return made`. `0` = đã đủ (không ghi), `3` = nạp mới, `1` hoặc `2` = **nạp dở dang đã vá** (thiếu hash hoặc thiếu stock).
- **"Nạp dở dang"** nghĩa là có một trong hai khóa của món mà thiếu khóa kia (khóa bị xóa tay, bị đẩy khỏi bộ nhớ, hoặc service chết giữa hai script của hai món khác nhau thì món chưa tới không có khóa nào: đó là *chưa nạp*, không phải dở dang). Phát hiện: bước 3 của D194 xếp món thiếu bất kỳ khóa nào vào "cần nạp", script vá phần thiếu; mã trả `1` hoặc `2` ghi WARN `itemId` (dấu hiệu bất thường). Hai khóa của một món được tạo trong **một** script nên lỗi của chính bộ nạp không sinh trạng thái dở dang; trạng thái đó chỉ đến từ bên ngoài.
- **Vì sao tồn kho không bao giờ bị ghi đè:** `LOAD_ITEM` không có lệnh nào ghi vào `fs:stock` khi nó đã tồn tại; `0` cũng được trả khi stock là `"0"` (hết suất không bị coi là thiếu: `DECRBY` ở 014 giữ khóa tại 0).
- **Redis phân giải:** script chạy trên một nút, không Cluster; `appendonly yes` đã có trong Compose.

**Lý do:** `SET NX`/`HSETNX` từng khóa là phép phổ biến nhưng cần nhiều lệnh và không nguyên tử giữa hash và stock; script một lần gọi đúng yêu cầu "không có khoảng hở giữa kiểm và ghi" và cho mã trả để phân biệt nạp mới và vá. Hạn tuyệt đối (không `EXPIRE` tương đối) giữ TTL không trôi qua các lần nạp lặp.

**Phương án đã loại:** `SET NX` rời từng khóa (hai khóa lệch pha khi lỗi giữa chừng); `MULTI/EXEC` với `WATCH` (không phải một lần gọi, nặng); ghi đè bằng `SET` rồi khôi phục (vi phạm FR-303); khóa "đã nạp xong" (`fs:loaded:{id}`) làm cờ (một khóa thừa phải cùng TTL, và sai khi bị xóa tay; A10 đã chọn không cờ); lưu `status` phiên trong `fs:session` rồi sửa khi mở (hai ghi không nguyên tử với giao dịch mở).

## D196. "Phiên đã nạp", chuyển `ACTIVE`, duyệt muộn (A10, điều kiện 1, FR-304, 305, 210)

**Quyết định (giữ nguyên A10, A11, A12):**
- **Mở một phiên** (`openSession`): (1) `SessionLoader.load` chạy ngay trong lượt quét mở (A10); lỗi → dừng, phiên giữ `SCHEDULED`. (2) Mở trong **một** giao dịch database: `UPDATE flash_sale_sessions SET status='ACTIVE', version=version+1, updated_at=:now WHERE id=:id AND status='SCHEDULED' AND version=:v AND start_at <= :now AND end_at > :now`; `0` dòng → thoát im lặng (D192). (3) Cùng giao dịch, **sau khi đã giữ khóa dòng phiên bằng chính câu `UPDATE`**, `INSERT` dòng outbox `FlashSaleSessionStarted` (D199) bằng `FlashSaleEventWriter`. (4) Cùng giao dịch, **sau khi đã ghi outbox**, `SELECT id FROM flash_sale_items WHERE session_id = ? AND status = 'APPROVED'` và so với `loadedItemIds ∪ skippedItemIds` của lượt nạp: có đăng ký `APPROVED` mới ngoài hai tập đó thì ném `StaleLoadException` và **rollback cả `UPDATE` lẫn dòng outbox** (ghi INFO), để lượt sau nạp tiếp. Thứ tự này (outbox trước bước kiểm lại) làm cho rollback do `StaleLoadException` thu hồi cả dòng outbox, nên test và đột biến M6 (`MANDATORY` thành `REQUIRES_NEW`) lộ được dòng outbox mồ côi. Ghi Redis nào sau commit: **không có** (không có `status` ở Redis).
- **Duyệt muộn (điều kiện 1): nạp bổ sung, không chặn.** Đăng ký `PENDING → APPROVED` khi phiên còn `SCHEDULED` bất kể phiên đã nạp hay chưa; ở lượt quét kế tiếp trong cửa sổ nạp, bước 3 của D194 thấy món mới thiếu khóa và nạp nó (bước "nạp trước" chạy lặp), và bước mở luôn nạp lại trước khi mở. Không có trạng thái "chặn duyệt".
- **Chốt chặn đua duyệt với mở:** mọi ghi đăng ký giữ `FOR SHARE` hàng phiên (D190) nên *hoặc* việc duyệt commit trước khi `UPDATE` mở lấy được khóa dòng (bước 3 thấy nó, rollback, nạp lượt sau), *hoặc* `UPDATE` mở lấy khóa trước và việc duyệt chờ rồi thấy phiên `ACTIVE` và bị từ chối `409 SESSION_NOT_SCHEDULED`. Không có đường nào để một đăng ký `APPROVED` nằm trong phiên `ACTIVE` mà không có khóa Redis (trừ món bị bỏ qua vì không đủ điều kiện, D194 bước 5).

**Lý do:** đạt A10 ("không cần cờ") mà vẫn đúng khi đua; duyệt muộn tự chữa nhờ nạp lặp nên không cần luồng riêng.

**Phương án đã loại:** chặn duyệt khi phiên đã nạp (Admin không duyệt được trong 5 phút cuối trước giờ mở, trái FR-210 "chỉ khi phiên còn `SCHEDULED`"); nạp bổ sung bằng sự kiện sau khi duyệt (hai đường ghi Redis, thêm lỗi); không kiểm lúc mở (cửa sổ đua nhỏ nhưng có thật, đúng điều spec cấm "đã mở nhưng thiếu dữ liệu").

## D197. Sửa hoặc hủy phiên đã nạp: thứ tự database và Redis (điều kiện 2, FR-104, 105)

**Quyết định:** **database trước, Redis sau, vòng quét sửa lệch.** Sau khi giao dịch sửa hoặc hủy **đã commit**, gọi `SessionKeyInvalidator.invalidate(sessionId)` (lớp `redis/SessionKeyInvalidator`) ngoài giao dịch: xóa `fs:session:{id}` và, với mọi đăng ký của phiên (mọi trạng thái, đọc từ database), `fs:item:{i}`, `fs:stock:{i}`, `fs:buyers:{i}` (xóa nhiều khóa một lần). Lỗi Redis ở đây **không làm yêu cầu của Admin lỗi** (đã commit rồi): ghi WARN và để lượt quét sửa:
- **Sửa phiên (tên, giờ):** khóa còn lại bị xóa lần sau hoặc bị phát hiện **lệch** ở bước 1 của D194 (`name`/`startAt`/`endAt` trong `fs:session` khác database) và xóa rồi nạp lại; việc đó chạy cho cả phiên ngoài cửa sổ nạp khi tới cửa sổ, và **luôn** chạy ngay trước khi mở.
- **Hủy phiên:** **bước 5 của lượt quét "dọn khóa mồ côi"**: `SELECT id FROM flash_sale_sessions WHERE status = 'CANCELLED' AND end_at > :now ORDER BY end_at LIMIT :batch`, với mỗi phiên `invalidate` (xóa khóa là idempotent). Phiên đã qua `end_at` thôi quét (khóa tự hết hạn bởi TTL).
- Hủy hoặc sửa phiên **chưa có khóa nào** là no-op ở Redis.

**Vì sao đúng:** phiên `SCHEDULED` chưa bán được suất nào (014 chỉ bán phiên `ACTIVE`), nên xóa khóa **không mất thông tin**: nạp lại từ database cho kết quả đồng nhất (D195, `sold_quantity = 0`). Phiên `CANCELLED` không bao giờ trở thành `ACTIVE` (bước mở lọc `status = 'SCHEDULED'` và `UPDATE` mở kiểm lại) nên khóa mồ côi không bán được; dù vậy hợp đồng cho 014 ghi rõ phải đọc `fs:session`/trạng thái phiên chứ không chỉ `fs:item` (mục "Quy ước cho 014" ở `contracts/redis-keys.md`). Đua "bộ nạp đang ghi khóa đúng lúc Admin hủy" có thể để lại khóa mồ côi một lượt; lượt sau dọn.

**Lý do:** database là nguồn gốc, Redis là bản sao (thiết kế csdl mục 5): ghi nguồn gốc trước, sửa bản sao sau, lệch tự lành. Thứ tự "Redis trước" của UC35.3 (gỡ món) có lý do riêng (chặn mua tức thì trong phiên `ACTIVE`) không áp dụng cho phiên `SCHEDULED`.

**Phương án đã loại:** Redis trước rồi database (database lỗi/xung đột sau khi đã xóa: khóa mất nhưng phiên còn; tự lành được nhưng Admin nhận lỗi trong khi dữ liệu Redis đã đổi, khó kiểm thử); làm mới tại chỗ bằng `HSET` và `PEXPIREAT` (nhiều đường mã, dễ sót trường); không dọn (khóa mồ côi tới TTL, nguy cơ cho 014); giữ cả hai trong một giao dịch phân tán (không có).

## D198. Lỡ giờ, đóng phiên, đóng bù (điều kiện FR-313; Clarifications c)

**Quyết định:** ba câu lệnh duy nhất, mỗi cái `UPDATE` có điều kiện (D190, D192):
- **Đóng:** `UPDATE ... SET status='ENDED', version=version+1, updated_at=:now WHERE id=:id AND status='ACTIVE' AND end_at <= :now` (không cần `version`: Admin không sửa `ACTIVE`; vẫn tăng `version`).
- **Đóng bù:** `... WHERE id=:id AND status='SCHEDULED' AND version=:v AND end_at <= :now`: có `version` vì Admin có thể đang kéo dài `end_at`; `0` dòng thì bỏ qua. Không nạp, không outbox, không đụng Redis (khóa nếu có tự hết hạn, hoặc đã bị xóa ở D197).
- **Mở muộn:** không là nhánh riêng: bước "Mở" (D191) chọn `start_at <= now < end_at` nên phiên lỡ giờ bắt đầu được mở ở lượt đầu chạy được; `occurredAt` của sự kiện là giờ mở thực (`now`), `startAt` là giờ đã lưu.
Đóng một phiên **không** xóa khóa Redis và **không** đối soát (FR-311).

**Lý do:** đúng Clarifications (c); "lượt quét đầu tiên" được bảo đảm vì mỗi bước chọn theo điều kiện giờ chứ không theo "vừa tới giờ". Đóng trước mở bảo đảm phiên cũ không giữ khung giờ.

**Phương án đã loại:** đóng bù bằng cách mở rồi đóng (ghi sự kiện mở cho phiên chưa từng bán); xóa khóa lúc đóng (thuộc 015); bỏ `version` ở đóng bù (Admin kéo dài `end_at` đúng lúc bị đóng nhầm).

## D199. Sự kiện `FlashSaleSessionStarted` và outbox (điều kiện 11, FR-315, 403)

**Quyết định:** `FlashSaleEventWriter.writeSessionStarted(session, now)` (`@Transactional(propagation = MANDATORY)`, như `OrderEventWriter`) `INSERT` một dòng `outbox_events`: `aggregate_type = 'FlashSaleSession'`, `aggregate_id = sessionId` (chuỗi), `event_type = 'FlashSaleSessionStarted'`, `topic = 'flashsale-events'`, `status = 'PENDING'`, `retry_count = 0`, `payload` JSONB:

```json
{ "eventId": "uuid", "eventType": "FlashSaleSessionStarted", "occurredAt": "2026-12-20T05:00:03Z",
  "sessionId": 7, "name": "Flash Sale trưa 12h", "startAt": "2026-12-20T05:00:00Z", "endAt": "2026-12-20T06:00:00Z",
  "itemCount": 2 }
```

**Thứ tự trong giao dịch mở (D196):** (1) `UPDATE` chuyển `ACTIVE`, (2) ghi dòng outbox này, (3) kiểm lại tập đăng ký `APPROVED` (có mã mới thì `StaleLoadException` và rollback cả `UPDATE` lẫn dòng outbox). Writer dùng `Propagation.MANDATORY` nên gọi ngoài giao dịch mở thì ném lỗi, và mọi đường đều nằm trong giao dịch của bước mở.

`itemCount` là kích thước `loadedItemIds` của lượt nạp dẫn tới việc mở (số món có đủ khóa), `0` với phiên rỗng. `eventId` là `outbox_events.id` (như 008). `V1` đủ cột (id UUID mặc định, `payload` JSONB, các `CHECK` chấp nhận `PENDING`); **không cần `V2`** (D203). 013 **không có** bộ phát và không có `spring-kafka`: các dòng giữ `PENDING` cho tới spec 014 (A12). Khóa thông điệp Kafka sẽ là `aggregate_id`, partition và nhóm bên nhận do 014 chốt; hợp đồng ghi rõ.

**Lý do:** `eventId` + `occurredAt` + tên và giờ đủ cho một thông báo khách ("phiên đã mở") mà không phải gọi lại service; `itemCount` giúp bên nhận phân biệt phiên rỗng. Theo mẫu `order-events.md` (010) ở cách đóng gói.

**Phương án đã loại:** nhét danh sách món vào sự kiện (to, lộ giá khi chưa cần); ghi sự kiện sau commit (mất khi chết giữa chừng: đúng điều Outbox sinh ra để tránh); thêm bộ phát tối thiểu ở 013 (đẩy việc của 014 vào 013, kéo `spring-kafka`).

## D200. Đường công khai: truy vấn, và khi Redis lỗi (điều kiện 5, FR-308, 309, 310)

**Quyết định:** `GET /sessions` đọc **database** cho phiên và món, **Redis chỉ cho số suất của phiên `ACTIVE` và để biết món nào đã nạp**:
1. DB: phiên `ACTIVE` (mọi phiên, `ORDER BY start_at`) và phiên `SCHEDULED` (`ORDER BY start_at LIMIT scheduled-limit`, mặc định **10**: đường không cần đăng nhập không được trả vô hạn phiên tương lai) và các đăng ký `APPROVED` của chúng (một truy vấn `session_id IN (...)`).
2. **Phiên `SCHEDULED`:** liệt kê **mọi** đăng ký `APPROVED` từ database, **không có `remaining`**; không đọc Redis.
3. **Phiên `ACTIVE`:** một lệnh `MGET fs:stock:{itemId}...` cho mọi món `APPROVED` của phiên. Giá trị số → món **đã nạp**, `remaining = max(0, giá trị)`; `null` → món chưa nạp hoặc đã bị bỏ qua lúc nạp: **ẩn** (FR-308). Giá trị không phải số: ẩn và WARN.
4. **Redis lỗi hoặc quá hạn chờ (500 ms) khi đọc phiên `ACTIVE`:** phản hồi vẫn `200`: phiên `SCHEDULED` đầy đủ từ database; mỗi phiên `ACTIVE` trả thông tin phiên (`sessionId`, tên, giờ, `status`) với **`itemsAvailable: false` và `items: []`**, kèm WARN trong nhật ký. **Không** liệt kê món của phiên `ACTIVE` khi không xác nhận được món nào đã nạp (sẽ lộ món bị bỏ qua, trái FR-308). Mọi phiên có `itemsAvailable: true` trong trường hợp bình thường. Không dùng `503`: khách vẫn thấy lịch Flash Sale sắp tới và tên phiên đang diễn ra.
5. Thêm `serverTime` ở gốc phản hồi (ISO-8601 UTC) để giao diện căn đồng hồ đếm ngược (spec 016); `Cache-Control: no-store` (số suất thay đổi liên tục); `discountPercent = floor((originalPrice - salePrice) × 100 / originalPrice)`.
6. Trường: xem `contracts/public-api.md`. Không trả `merchantId`, `createdBy`, `reviewedBy`, `reviewNote`, `cancelReason`, `version`, `soldQuantity`, trạng thái đăng ký (FR-309). Có `sessionId`, `itemId`, `restaurantId`, `dishId` (Clarifications).
7. Phiên `ACTIVE` mà mọi món `APPROVED` đều `null` trong Redis (ví dụ Redis vừa bị xóa sạch): `items: []`, `itemsAvailable: true`, WARN "phiên ACTIVE không có khóa Redis" để người vận hành thấy.

**Lý do:** khớp FR-308 (phiên `ACTIVE` chỉ liệt kê món đã nạp) và vẫn không làm đổ cả trang vì Redis; phiên `SCHEDULED` không phụ thuộc Redis nên luôn đọc được.

**Phương án đã loại:** `503` toàn phản hồi khi Redis lỗi (khách mất cả lịch sắp tới); liệt kê món `ACTIVE` từ database không số suất (lộ món bị bỏ qua); đệm kết quả trong bộ nhớ (hai bản service khác nhau, số suất cũ; Hợp đồng "chỉ tham khảo" nhưng không cần thêm tầng đệm cho tính năng này); trả `null` cho từng `remaining` rồi vẫn liệt kê món (cùng lỗi lộ món bị bỏ qua).

## D201. Danh tính, vai trò, lỗi, kiểm dữ liệu (FR-005, FR-006)

**Quyết định:** sao chép khung của order-service (không dùng thư viện chung, Nguyên tắc I): `CurrentUser` (đọc `X-User-Id` số nguyên dương → `401 UNAUTHENTICATED`, `X-User-Roles`), `RoleInterceptor` với luật `/admin`, `/admin/**` → `ADMIN` và `/merchant`, `/merchant/**` → `MERCHANT` (so bằng `PathPattern` của Spring như `RoleInterceptor` của order), `GlobalExceptionHandler`, `ApiError`, `ErrorCode`. Mã lỗi mới của service (phần còn lại lấy từ `common.md` của 008: `VALIDATION_ERROR`, `UNAUTHENTICATED`, `FORBIDDEN`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `RESTAURANT_SERVICE_UNAVAILABLE`, `INTERNAL_ERROR`): `SESSION_NOT_FOUND` (404), `ITEM_NOT_FOUND` (404; kể cả đăng ký không thuộc người gọi), `DISH_NOT_FOUND` (404), `SESSION_OVERLAP` (409, `details.overlapping`), `SESSION_NOT_SCHEDULED` (409, `details.currentStatus`), `VERSION_CONFLICT` (409), `ITEM_ALREADY_REGISTERED` (409), `ITEM_ALREADY_REVIEWED` (409, `details.currentStatus`). Chi tiết ở `contracts/common.md`.
- **Chồng khung giờ:** kiểm trước bằng truy vấn `start_at < :end AND end_at > :start AND status <> 'CANCELLED' AND id <> :self LIMIT 1` để nêu phiên (FR-103); ràng buộc `ex_flash_sale_sessions_overlap` ở database là chốt cuối: bắt vi phạm có SQLSTATE `23P01` (hoặc tên ràng buộc) và đổi thành `409 SESSION_OVERLAP`, truy vấn lại phiên chồng (nếu đã biến mất do hủy đồng thời thì trả thông báo chung, `details` bỏ trống). **Bổ sung lúc implement (T024, T030):** hai INSERT hoặc UPDATE đồng thời vào ràng buộc EXCLUDE có thể làm PostgreSQL chọn một bên làm nạn nhân deadlock (SQLSTATE `40P01`) thay vì `23P01`; `SessionService` thử lại giao dịch tối đa 3 lần khi gặp `40P01` (lần thử lại thấy phiên của bên thắng ở bước kiểm trước, hoặc gặp `23P01`, đều thành `409 SESSION_OVERLAP`). Không đổi hợp đồng API. Nửa khoảng nên phiên chạm đầu mút không bị coi là chồng: truy vấn dùng `<` và `>`, không `<=`.
- **Giờ:** DTO nhận giờ dạng chuỗi ISO-8601 có múi giờ; chuỗi không phân tích được hoặc thiếu múi giờ → lỗi trường (`startAt`, `endAt`) chứ không phải lỗi JSON chung; `startAt > now` và `endAt > startAt` kiểm ở service.
- Số vượt kiểu `int`/`long` (JSON): lỗi giải mã → `400 VALIDATION_ERROR` chung, không `500`.
- `ApiError` không đưa thân yêu cầu hay thông điệp của PostgreSQL ra ngoài (như D91 của 008).

**Phương án đã loại:** gói `common-web` dùng chung (đổi Nguyên tắc I về ranh giới service: 008, 011 đã chọn sao chép); `@Valid` cho giờ dạng `Instant` (JSON hỏng giờ trả lỗi chung, không nêu được trường).

## D202. Cách kiểm thử, đột biến, script (điều kiện 7, SC-008)

**Quyết định:**
- **Tầng:** (a) thuần: kiểm dữ liệu, tính `discountPercent`, so khớp luật vai trò, phân loại món đủ điều kiện; (b) tích hợp **PostgreSQL 16 và Redis 8 thật** (Testcontainers, như `OrderIntegrationTest`), máy chủ giả restaurant-service bằng `com.sun.net.httpserver` (`FakeRestaurantServer` sao chép từ order-service, bổ sung đếm số lời gọi và cấu hình trả lỗi/chậm); (c) Gateway: `FlashSaleRoutesTest` theo mẫu `OrderRoutesTest`.
- **Thời gian:** bean `Clock` ở `ClockConfig` (UTC), `MutableClock` sao chép vào test như order-service; `LifecycleService.runOnce(Instant)` gọi trực tiếp, scheduler tắt (`app.flashsale.lifecycle.enabled=false` ở profile test); một test riêng bật scheduler thật để kiểm nhịp.
- **Hai bản service:** hai đối tượng `LifecycleService` riêng (cùng datasource và Redis) gọi `runOnce` song song trên hai luồng (`CountDownLatch`), như `OrderExpiryParallelTest`; kiểm `status`, số dòng outbox và số lần gọi script.
- **Redis lỗi:** pause/unpause container Redis trong test (giữ cổng ánh xạ; không stop/start vì cổng đổi và Lettuce không nối lại) (như `CartStoreRedisDownTest`) hoặc trỏ một `StringRedisTemplate` tới cổng đóng.
- **Nhóm test bắt buộc (khớp SC):** session CRUD + chồng giờ + đồng thời (SC-001, lặp 50 lần); đăng ký hợp lệ/không hợp lệ + không để lại bản ghi (SC-002); duyệt/từ chối hai Admin (SC-003, 50 lần); nạp không ghi đè (SC-004: nạp 20 lần, "khởi động lại" bằng đối tượng `SessionLoader` mới, tồn kho sau cùng bằng trước); ngưỡng giờ mở/đóng đúng ngưỡng ±1 ms và hai bản (SC-005, 20 phiên); Redis hoặc lookup chết (SC-006); đường công khai không lộ trường, `405`, Redis lỗi, món bị bỏ qua (SC-007, SC-010); lỡ giờ (SC-011); outbox đúng một dòng, 0 thông điệp Kafka (SC-012); `PENDING` giữ nguyên (SC-013); số lời gọi `order-lookup` bằng 0 khi mọi món đã nạp (điểm 2).
- **Đột biến thủ công (bốn điểm lõi, SC-008):**

| # | Điểm | Đột biến | Test phải đỏ |
|---|---|---|---|
| M1 | nạp lặp | `LOAD_ITEM` ghi `SET fs:stock` vô điều kiện | `LuaScriptsTest` và `LoadPartialTest` (tồn kho bị đặt lại); `LoadIsIdempotentTest` **không đỏ** vì `SessionLoader` bước 3 (D194) không gọi script cho món đã nạp |
| M2 | nạp lặp | bỏ bước 3 của D194 (luôn gọi `order-lookup`) | `LoadSkipsLoadedItemsTest` (đếm lời gọi khác 0) |
| M3 | mở đúng giờ | `start_at <= :now` đổi thành `start_at < :now` hoặc `+ 1 ms` | `OpenThresholdTest` (đúng ngưỡng) |
| M4 | đóng đúng giờ | `end_at <= :now` đổi thành `end_at < :now` | `CloseThresholdTest` |
| M5 | hai bản | bắt buộc: bỏ **cả hai** `AND status = 'SCHEDULED'` và `AND version = :v` ở câu mở; tùy chọn, phòng thủ: chỉ bỏ `AND version = :v` | (a) `OpenTwoInstancesTest` (hai dòng outbox); (b) phương thức (1) của `OpenVersusAdminEditTest` (tăng `version` bằng JDBC trong seam `LifecycleHook`; `version` thừa với đường hợp lệ) |
| M6 | hai bản | đổi `Propagation.MANDATORY` thành `REQUIRES_NEW` ở `FlashSaleEventWriter` (outbox ghi trước bước kiểm lại nên rollback để lại dòng mồ côi) | `OutboxSameTransactionTest` (outbox còn dù mở rollback) |
| M7 | không chồng | pre-check dùng `<=`/`>=` (chạm đầu mút bị coi là chồng) | `SessionOverlapTest` (chạm đầu mút phải được phép) |
| M8 | không chồng | bỏ bắt `23P01` (đổi thành 500) | `SessionOverlapConcurrentTest` (lỗi hệ thống thay vì `409`) |

Không đột biến cho CRUD thuần, cấu hình, Gateway (mục 6 `cat-giam-pham-vi`).
- **Smoke** `scripts/smoke-013.ps1` (viết ở bước implement; **không chạy** khi chưa được hỏi): theo SC-009 với `docker compose --profile gateway`, cấu hình `interval` và `preload-window` ngắn; quickstart ghi các bước.

**Phương án đã loại:** Redis nhúng/giả (không chạy script Lua thật); đồng hồ giả qua thư viện (có `Clock` sẵn); kiểm thử "mở đúng giờ" bằng `Thread.sleep` (chậm, không xác định); đột biến ở CRUD và giao diện.

## D203. Migration: không cần `V2`; chỉ mục (nguyên tắc IV)

**Quyết định:** **không có `V2`**; `flashsale-service` chạy `V1` nguyên bản. Kiểm từng nhu cầu: (a) trạng thái, ràng buộc và độ dài cột đủ cho mọi luồng (`ck_flash_sale_sessions_cancel` bắt buộc lý do hủy, `ck_flash_sale_items_reason` bắt buộc lý do từ chối, `uq_flash_sale_items_session_dish` chặn đăng ký lại); (b) `outbox_events` đủ cho `FlashSaleSessionStarted` (D199); (c) chỉ mục: `idx_flash_sale_sessions_status_start (status, start_at)` phục vụ mọi truy vấn của bộ lập lịch (D191) và đường công khai; `idx_flash_sale_items_session_status (session_id, status)` phục vụ nạp và danh sách theo phiên; danh sách "của tôi" của Merchant lọc theo `merchant_id`, **không có chỉ mục** nhưng số dòng là (số phiên × số món của một quán), vài chục; không đáng thêm migration. Task kiểm `EXPLAIN` ba truy vấn nóng (các truy vấn của năm bước bộ lập lịch, truy vấn của đường công khai) trên dữ liệu thử để xác nhận dùng chỉ mục `status, start_at`.

**Lý do:** đúng yêu cầu "nếu cần V2 thì nêu lý do": không cần. Nếu sau này bảng "của tôi" thành chậm, `V2` thêm chỉ mục `(merchant_id, created_at DESC)`.

**Phương án đã loại:** thêm cột `loaded_at`/`status` của Redis (A10 đã loại cờ); thêm chỉ mục `merchant_id` ngay (chưa có dữ liệu cho thấy cần).

## D204. Cấu hình, biến môi trường, và những việc cố ý không làm (FR-301, FR-401; yêu cầu 6) — ĐÃ CHỐT (sinh viên duyệt)

**Cấu hình** (`application.yml`, `app.flashsale.*`; sai giá trị thì service không khởi động, `@ConfigurationProperties` + `@Validated`, như `ExpiryProperties`):

| Khóa | Biến | Mặc định (đã chốt) | Ghi chú |
|---|---|---|---|
| `lifecycle.enabled` | | `true` | test tắt |
| `lifecycle.interval` | `FLASHSALE_LIFECYCLE_INTERVAL` | `5s` | D191, phải dương |
| `lifecycle.preload-window` | `FLASHSALE_PRELOAD_WINDOW` | `5m` | D191, phải dương |
| `lifecycle.batch-size` | | `20` | D191, ≥ 1 |
| `lifecycle.lookup-batch-size` | | `31` | D194, 1–31 |
| `lifecycle.key-ttl-after-end` | | `1d` | D195, phải dương |
| `public.scheduled-limit` | | `10` | D200, 1–50 |
| `paging.default-size`, `paging.max-size` | | `20`, `100` | FR-101 |

Cổng: `server.port 8092`, `management.server.port 8093`; `spring.datasource` `FLASHSALE_DB_URL` (mặc định `jdbc:postgresql://localhost:5434/flashsale_db`), `FLASHSALE_DB_PASSWORD` (`flashsale_dev_pwd`), `REDIS_HOST`/`REDIS_PORT` (`localhost`/`6380`), `EUREKA_URL`; Redis `timeout`, `connect-timeout` 500 ms, `disconnectedBehavior REJECT_COMMANDS` (cùng `RedisClientConfig` của order); `management.health.redis.enabled=false` (Redis dừng không làm container unhealthy); `spring.task.scheduling.pool.size: 2` (chừa chỗ cho bộ phát outbox của 014); `spring.jpa.hibernate.ddl-auto: validate`.

**Cố ý không làm ở 013:** gỡ món khỏi phiên (UC35.3); đăng ký lại sau khi bị từ chối; sửa giá/số suất sau khi đăng ký; phát Kafka và `spring-kafka`; xóa khóa lúc đóng, đối soát (015); giữ suất, Lua giữ suất, rate limit mua (014); giao diện; `notification-service`; đệm cho đường công khai; cờ "đã nạp"; thư viện khóa phân tán.

**Hạn chế đã biết (ghi vào `tinh-nang-013-ket-qua.md` khi xong):** (1) ảnh món là đường công khai hiện tại, không phải bản chụp thật (A4); (2) khóa Redis bị mất khi phiên `ACTIVE` đang chạy không được nạp lại (A11), 014 phải coi đó là lỗi vận hành; (3) khóa mồ côi của phiên đã hủy tồn tại tối đa một nhịp quét; (4) dòng outbox `FlashSaleSessionStarted` tích lại tới 014 (A12); (5) mạch `order-lookup` dùng chung nên đăng ký của Merchant có thể bị từ chối `503` khi bộ nạp làm mạch mở; (6) `fs:session` không có `status` (D195): 014 quyết trạng thái phiên bằng thời gian và/hoặc database.

---

## Đối chiếu 12 điều kiện với quyết định

| Điều kiện (mục Assumptions của spec) | Quyết định |
|---|---|
| 1. Duyệt sau khi đã nạp Redis | D196 (nạp bổ sung, `FOR SHARE`, kiểm lại lúc mở) |
| 2. Sửa hoặc hủy phiên đã nạp | D197 |
| 3. Cửa sổ nạp, nhịp quét, lô | D191 (ĐÃ CHỐT) |
| 4. Nạp không ghi đè nguyên tử, nạp dở dang | D195, D194 |
| 5. Đường công khai khi Redis lỗi | D200 |
| 6. Cổng, route, luật vai trò, biến môi trường, Compose | D186, D187, D188, D204 |
| 7. Cách kiểm thử | D202 |
| 8. Dependency mới | D189 |
| 9. Circuit Breaker và hạn chờ Feign | D193 |
| 10. Chống chạy hai bản | D190, D192 |
| 11. Hợp đồng `FlashSaleSessionStarted` | D199 |
| 12. Lô gọi `order-lookup` khi nạp | D194 |
