# Implementation Plan: Khách xem quán

**Branch**: `006-khach-xem-quan` | **Date**: 2026-12-01 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/006-khach-xem-quan/spec.md` (đã làm rõ C1–C21, checklist 16/16; sau khi duyệt plan, 2026-12-01, sửa tay Story 6 kịch bản 9, SC-008, FR-022 và Clarifications).

## Summary

Thêm vào module `restaurant-service` đã có bốn đường đọc công khai (`GET /restaurants`, `/dishes`, `/restaurants/{id}`, `/restaurants/{id}/menu`), đệm Redis Cache-Aside cho chi tiết, thực đơn và danh sách loại hình, và việc làm mất hiệu lực đệm ở 17 thao tác ghi của 004, 005 (15 vị trí gọi). api-gateway thêm bốn đường công khai (chỉ cấu hình). `scripts/clean-test-data.ps1` xóa thêm khóa đệm; thêm `scripts/smoke-006.ps1`. **Không migration mới.**

Điểm kỹ thuật chính (chi tiết ở [research.md](research.md), [data-model.md](data-model.md)):

1. **Chặn nạp bản cũ**: số thế hệ `restaurant:gen::{id}`; một script Lua tăng số rồi xóa đệm, chạy ở `afterCommit` trước phản hồi; lượt đọc đọc số cùng lệnh `MGET` trước khi đọc database, nạp đệm bằng script chỉ ghi khi số không đổi.
2. **Redis tùy chọn**: lỗi hoặc quá 500 ms thì đọc database và không đụng Redis nữa trong lượt đó; ghi chỉ log.
3. **Tìm kiếm**: khóa so sánh do `fn_search_text` của database tính (giống hệt trigger), thoát ký tự `LIKE` sau chuẩn hóa, chặn khóa rỗng. Đã đo: `unaccent` đổi `％` thành `%`, và chuỗi chỉ có dấu tổ hợp thành rỗng.
4. **Đọc** bằng SQL (`NamedParameterJdbcTemplate`); thực đơn gồm một câu kiểm quán và một câu lấy thực đơn.

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4.

**Primary Dependencies**: thêm **một** dependency: `spring-boot-starter-data-redis` (BOM: Spring Data Redis 4.1.2, Lettuce 7.5.2.RELEASE). Test: `GenericContainer("redis:8")` của Testcontainers 2.0.5 đã có. Sau khi thêm chạy `.\mvnw -pl restaurant-service dependency:tree` và ghi `docs/phien-ban-cong-nghe.md` mục 9.

**Storage**: PostgreSQL 16 `restaurant_db` (`V1`–`V3`, chỉ đọc thêm); Redis 8 của Compose (cổng host 6380).

**Testing**: JUnit Jupiter 6, Mockito, AssertJ, Testcontainers PostgreSQL và Redis, Tomcat thật + `java.net.http.HttpClient`. Đầu-cuối: `scripts/smoke-006.ps1`.

**Target Platform**: IDE hoặc `mvnw` trên Windows (`-Duser.timezone=UTC`), hoặc Docker Compose profile `gateway`.

**Project Type**: Web service (microservice), thêm vào module Maven có sẵn; không frontend.

**Performance Goals**: mỗi lượt xem dưới 1 giây với dữ liệu mẫu khi Redis hoạt động (SC-002; cách đo D57).

**Constraints**: không sửa migration; không đọc database service khác; không giải mã JWT; không RestTemplate, WebClient; không mở cổng; không đổi quy tắc, phản hồi, mã lỗi của 004, 005; không log nội dung đệm hay thân yêu cầu.

**Scale/Scope**: vài chục quán demo, vài trăm món; 4 đường mới, 1 đường cũ thêm đệm; đã đo tìm kiếm ở 100 000 món.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Chỉ `restaurant-service`, `restaurant_db`; khóa Redis `restaurant:*`, `cuisine-types::all` do service này sở hữu. Script dọn (công cụ dev) xóa khóa, không phải service khác |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | Chỉ thêm đường đọc; không HTTP client; không đổi outbox |
| III | Xác thực tập trung tại Gateway | Đạt | Bốn đường công khai khớp chính xác, mã chỉ chữ số; service không đọc danh tính ở đường công khai; không publish cổng; không bí mật mới |
| IV | Schema do Flyway quản lý | Đạt | Không migration mới; `ddl-auto=validate` giữ nguyên |
| V | Spec-Driven, từng bước có duyệt | Đạt | Dừng sau plan; không viết mã. Không làm Should, Could, Won't |
| VI | Hỏi, không đoán | Đạt | Mọi lựa chọn ngoài spec ở bảng "Quyết định" và đã được sinh viên duyệt; phiên bản lấy từ BOM thật; hành vi đã đo ghi ở research mục 0, phần chưa đo ghi rõ |

Kết quả sau Phase 1: không vi phạm.

## Quyết định

Sinh viên duyệt ngày 2026-12-01: D37–D61 theo cột "Đề xuất", **trừ D46 chọn B**. Cột "Duyệt" ghi phương án áp dụng. Lý do đầy đủ ở [research.md](research.md) mục 1.

| Mã | Điểm | Đề xuất | Phương án khác | Duyệt |
|----|------|---------|----------------|-------|
| D37 | Thư viện | `spring-boot-starter-data-redis`; test `GenericContainer redis:8` | thêm `-data-redis-test`; `com.redis:testcontainers-redis` | Đã duyệt |
| D38 | Truy cập Redis | `StringRedisTemplate` + Lua + JSON | Spring Cache; serializer theo kiểu | Đã duyệt |
| D39 | Dạng giá trị đệm | phong bì `{"v":1,"data":…}`; sai dạng là hỏng | JSON trần | Đã duyệt |
| D40 | Cấu hình | `app.public-cache.restaurant-ttl` 10m, `…cuisine-types-ttl` 24h; `timeout`, `connect-timeout` 500ms cho cả đọc và ghi; tắt Redis repositories; Compose thêm `depends_on: redis` | TTL riêng chi tiết, thực đơn; thời hạn ghi khác; không `depends_on` | Đã duyệt |
| D41 | TTL khóa số thế hệ | không đặt | 24 giờ | Đã duyệt |
| D42 | Xóa gì mỗi lần ghi | cả chi tiết và thực đơn | chọn lọc | Đã duyệt |
| D43 | Ghi không đổi gì | không xóa đệm ở nhánh trả sớm; đổi tên, sắp xếp y hệt vẫn xóa vì không so sánh trước khi lưu (ghi ở FR-021) | luôn xóa (cho phép tự làm mới sau lỗi; lệch chữ FR-021) | Đã duyệt |
| D44 | Móc sau commit | bean `invalidateAfterCommit`, `TransactionSynchronization` | `@TransactionalEventListener`; gọi ở controller | Đã duyệt |
| D45 | Lettuce khi mất kết nối | `REJECT_COMMANDS` | `DEFAULT` (chờ 500 ms mỗi lệnh) | Đã duyệt |
| D46 | Chưa từng kết nối mà Redis treo: 8 lượt đọc đồng thời xếp hàng tới 4,8 giây với D45 (5,4 giây mặc định) | A: chỉ một lượt đọc được thử, lượt khác bỏ qua Redis cho tới lần thành công đầu | B chấp nhận, ghi hạn chế; C connection pool; D kết nối lúc khởi động | **Chọn B**: chấp nhận, ngoại lệ đã biết ở FR-022; không làm cổng lần đầu |
| D47 | Kiểm sức khỏe Redis | tắt cho `restaurant-service` | giữ (container `unhealthy` khi Redis dừng) | Đã duyệt |
| D48 | Log lỗi Redis | một `WARN` mỗi thao tác lỗi | giãn log | Đã duyệt |
| D49 | Đọc DB, gói | `NamedParameterJdbcTemplate`; gói `publicview`, `cache` | `@Query`; Criteria | Đã duyệt |
| D50 | Chuẩn hóa từ khóa | Java bỏ U+0000 trước tiên, gộp khoảng trắng, đếm code point sau NFC; DB tính khóa; khóa rỗng → trang rỗng (bỏ U+0000: duyệt sau `/speckit-analyze`) | viết lại bỏ dấu ở Java | Đã duyệt |
| D51 | Tên đã lưu có khoảng trắng thừa | chấp nhận (dữ liệu hiện có 0), không `V4` | `V4` đổi `fn_search_text`; gộp trong truy vấn; gộp khi lưu | Đã duyệt |
| D52 | Từ khóa 2 ký tự không dùng chỉ mục | chấp nhận (0,13 s ở 100 000 món) | tối thiểu 3 ký tự (đổi spec) | Đã duyệt |
| D53 | Tham số | `q`, `cuisine`, `minPrice`, `maxPrice`, `page`, `size`; rỗng = vắng; giá 0 trở lên, ≤ 18 chữ số; khoảng ngược báo tại `maxPrice` | tên khác; báo cả hai trường | Đã duyệt |
| D54 | Hình dạng phản hồi | theo `contracts/public-api.md` (`restaurant` lồng, `categories`) | trường phẳng | Đã duyệt |
| D55 | Lỗi không tìm thấy | `RESTAURANT_NOT_FOUND`, "Không tìm thấy quán" | mã mới | Đã duyệt |
| D56 | `Cache-Control` của JSON công khai | không đặt | `no-store` | Đã duyệt |
| D57 | Đo SC-002 | `curl.exe` qua Gateway, làm nóng 1, đo 20 lượt mỗi loại, **lớn nhất** < 1,0 s; trúng và trượt đệm | phân vị 95; JMeter, k6 | Đã duyệt |
| D58 | `smoke-006` | `-IncludeRedisDown` (mặc định tắt), `-ServiceUrl` cho ghi khi Redis dừng | luôn chạy ca Redis dừng; publish cổng (trái III) | Đã duyệt |
| D59 | Script dọn | `-RedisContainer`; chạy ở mọi lần `-Apply` thành công, ngay sau hai giao dịch xóa và trước khi xóa tệp; cảnh báo nếu lỗi | chỉ khi có xóa; `EVAL` | Đã duyệt |
| D60 | Test Redis | một container dùng chung, `FLUSHALL` trước mỗi test, `pause` để giả treo; thêm container thứ hai (cổng host cố định chọn lúc chạy) chỉ cho `RedisDownTest`, lớp này tự xóa dữ liệu, pause và dừng container của mình, cấu hình của nó thắng lớp cơ sở; Testcontainers 2.0.5 không hỗ trợ cổng cố định thì dừng và báo, không thêm thư viện | mỗi lớp một container | Đã duyệt; container thứ hai duyệt sau `/speckit-analyze` |
| D61 | Kiểm đột biến | bảng dưới, làm sau mỗi Phase | chỉ làm cuối | Đã duyệt |

## Project Structure

### Documentation (this feature)

```text
specs/006-khach-xem-quan/
├── plan.md
├── research.md            # đối chiếu mã thật, số đo, D37–D61
├── data-model.md          # Redis, script Lua, bảng điểm xóa đệm W01–W17, truy vấn
├── quickstart.md
├── contracts/
│   ├── public-api.md
│   └── gateway-delta.md
├── checklists/requirements.md
└── tasks.md               # /speckit-tasks, KHÔNG tạo ở bước này
```

### Source Code (repository root)

```text
restaurant-service/
├── pom.xml                       # + spring-boot-starter-data-redis; sửa chú thích dòng 49–50
└── src/main/
    ├── java/vn/giaodoan/restaurant/
    │   ├── cache/                # MỚI PublicCache (đọc qua đệm), PublicCacheInvalidator,
    │   │                         # PublicCacheKeys, CacheEnvelope, CacheScripts (hai script Lua)
    │   ├── publicview/           # MỚI PublicRestaurantController, PublicDishController, PublicRestaurantQuery,
    │   │                         # PublicDishQuery, PublicSearchParams, SearchKeyword, PublicSql, record phản hồi
    │   ├── config/               # MỚI PublicCacheProperties, RedisClientConfig (customizer D45)
    │   ├── cuisine/              # CuisineTypeController đọc qua đệm
    │   ├── menu/                 # DishWriter, MerchantMenuCategoryService: gọi invalidator
    │   ├── admin/                # AdminDishService.decide, AdminReviewService: gọi invalidator
    │   ├── restaurant/           # MerchantRestaurantService.update, setOperatingStatus: gọi invalidator
    │   ├── security/             # RoleInterceptor KHÔNG đổi; thêm test
    │   └── web/                  # ErrorCode, PageResponse KHÔNG đổi (PageResponse dựng bằng hàm tạo của record)
    └── resources/application.yml # spring.data.redis.*, app.public-cache.*, management.health.redis.enabled

api-gateway/                      # +4 đường công khai ở hai tệp yml; 2 test mới; MockDownstreamController không cần sửa, đã có /restaurants/** và /dishes/**
docker-compose.yml                # restaurant-service: REDIS_HOST, REDIS_PORT, depends_on redis
.env.example                      # chú thích: restaurant-service dùng chung REDIS_HOST, REDIS_PORT
scripts/clean-test-data.ps1       # FR-027
scripts/smoke-006.ps1             # MỚI
specs/001-nen-tang-he-thong/contracts/gateway-http.md   # đoạn 006
docs/tien-do-thiet-ke-csdl.md     # mục 16; docs/phien-ban-cong-nghe.md mục 9; docs/quyet-dinh-con-treo.md QĐ9
README.md                         # nếu nhắc phụ thuộc của restaurant-service
```

**Structure Decision**: không module mới. Mã 004, 005 chỉ bị thêm một lời gọi ở 15 vị trí và đệm ở `CuisineTypeController`; không đổi quy tắc, phản hồi, mã lỗi. Không đổi `identity-service`, entity JPA, migration, `Dockerfile`.

### Thứ tự Phase đề xuất cho `tasks`

1. Dependency, cấu hình, `RedisTestSupport`, chạy lại toàn bộ test cũ (xanh trước khi thêm hành vi).
2. Nền: `PublicCache`, script Lua, khung SQL công khai, Gateway bốn đường.
3. US1 danh sách quán. 4. US2 chi tiết, thực đơn (có đệm). 5. **US6 làm mất hiệu lực đệm** (ngay sau US2, không để đệm tồn tại mà không bị xóa). 6. US3 loại hình và đệm loại hình. 7. US4 tìm kiếm. 8. US5 khoảng giá.
9. Hoàn thiện: script dọn, smoke máy host và Docker, tài liệu.

### Chiến lược kiểm thử

- **Đơn vị**: `SearchKeywordTest` (gộp khoảng trắng Unicode, NFC, biên 1/2/150/151, thoát `\ % _`), `PublicSearchParamsTest` (giá, khoảng ngược, gom lỗi), `CacheEnvelopeTest` (hỏng: JSON lỗi, `v` khác, thiếu trường), `PublicCachePropertiesTest` (TTL mặc định; 0 và âm bị từ chối).
- **Tích hợp (PostgreSQL và Redis thật)**: `PublicRestaurantListTest` (US1, thứ tự, phân trang, trường cấm), `PublicRestaurantDetailMenuTest` (US2, thứ tự thực đơn, nhóm không tên, danh mục rỗng, 404), `PublicCuisineFilterTest` (US3), `PublicSearchTest` (US4, không dấu, NFD, `％`, dấu tổ hợp, bậc khớp), `PublicPriceFilterTest` (US5, tổ hợp), `PublicVisibilityMatrixTest` (SC-003: mọi trạng thái quán × món × xóa mềm trên P1–P4), `PublicCacheTest` (khóa, TTL, trúng giống trượt, không đệm 404, bản hỏng), `CuisineTypeCacheTest`, **`CacheInvalidationTest`** (W01–W17, không gọi khi lỗi, không đổi, ghi không công khai), **`CacheConcurrencyTest`** (FR-022a: chặn lượt đọc sau khi đọc DB bằng spy, ghi, thả; và kiểm lúc invalidator chạy thì kết nối khác đã thấy dữ liệu mới), `RedisDownTest` (container Redis thứ hai, cổng cố định, D60; dừng và treo sau khi service đã nối được: đọc đúng, tối đa một lần chờ, không nạp; ghi thành công, log; `/actuator/health` `UP`; ngoại lệ đã biết của FR-022 không có test), `PublicAnonymousIdentityTest` (header danh tính không đổi phản hồi; `/restaurants/me` vẫn đòi vai trò).
- **Gateway**: [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 4.
- **Đầu-cuối**: [quickstart.md](quickstart.md) mục 4, máy host và Docker.
- **Không hồi quy**: mốc sau 005: `restaurant-service` 1570, `api-gateway` 300, `identity-service` 174, `discovery-server` 2.

### Kế hoạch kiểm đột biến (sau mỗi Phase)

Mỗi dòng: sửa tạm mã, chạy test nêu, test **phải đỏ**, hoàn nguyên, ghi kết quả vào `tasks.md`. Đột biến không làm test đỏ thì bổ sung test, không bỏ qua.

| Phase | Đột biến | Test phải đỏ |
|-------|----------|--------------|
| US1 | Bỏ `approval_status = 'APPROVED'` ở danh sách | `PublicVisibilityMatrixTest` |
| US1 | Đảo thứ tự mở, tạm ngưng | `PublicRestaurantListTest` |
| US2 | Bỏ `deleted_at IS NULL` hoặc điều kiện món `APPROVED` ở thực đơn | `PublicVisibilityMatrixTest` |
| US2 | Nạp đệm bằng `SET` không kiểm số thế hệ | `CacheConcurrencyTest` |
| US2 | Đọc số thế hệ **sau** khi đọc database | `CacheConcurrencyTest` |
| US2 | Vẫn nạp đệm sau khi `MGET` lỗi | `RedisDownTest` |
| US2 | Đệm cả kết quả không tìm thấy | `PublicCacheTest` |
| US6 | Bỏ **từng** lời gọi (15 đột biến) | dòng W tương ứng (bỏ ở `decide` làm đỏ W13–W15) |
| US6 | Gọi script ngay trong giao dịch thay vì `afterCommit` | `CacheConcurrencyTest` |
| US6 | Script chỉ `DEL`, không `INCR` | `CacheInvalidationTest`, `CacheConcurrencyTest` |
| US6 | Bỏ `try/catch` trong `afterCommit` | `RedisDownTest` (ghi) |
| US4 | Thoát ký tự trước `fn_search_text` thay vì sau | `PublicSearchTest` (`％`) |
| US4 | Bỏ chặn khóa rỗng | `PublicSearchTest` (dấu tổ hợp) |
| US5 | `>=`, `<=` thành `>`, `<` | `PublicPriceFilterTest` |
| Gateway | `{id:[0-9]+}` thành `{id}` | `PublicRestaurantRoutesTest` |

## Việc tài liệu (đưa vào `tasks`)

Làm khi triển khai 006; bước này chưa sửa tệp nào ngoài `specs/006-khach-xem-quan/`.

1. `specs/001-nen-tang-he-thong/contracts/gateway-http.md`: thêm đoạn "Bổ sung ở tính năng 006" theo [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 3, gồm **cảnh báo**: `app.gateway.public-paths` khớp **mọi phương thức**, nên đường ghi (`POST`, `PUT`, `PATCH`, `DELETE`) có đường dẫn trùng một mẫu công khai sẽ thành công khai, không cần token. Ai thêm đường ghi hoặc mẫu công khai phải kiểm điều này.
2. **Việc tồn đọng riêng, không sửa ở 006** (lỗi có sẵn của 004, 005): tên chứa nhiều ký tự bị `unaccent` kéo dài (ví dụ 100 dấu `…`) làm trigger vượt `search_text VARCHAR(255)`, nên thao tác ghi tên quán, tên món lỗi ở database. Mới đo bằng SQL ([research.md](research.md) mục 0.2); mã HTTP qua API chưa thử, nhiều khả năng `500`. Ghi vào mục 16.3 "Hạn chế đã biết" của `docs/tien-do-thiet-ke-csdl.md`, theo mẫu 13.3 và 14.3 (mục 16 tạo ở bước triển khai); không đặt ở mục 1.2.
3. `docs/tien-do-thiet-ke-csdl.md` mục 16; `docs/phien-ban-cong-nghe.md` mục 9; QĐ9 trong `docs/quyet-dinh-con-treo.md` (giờ mở cửa để sau; ảnh và mô tả quán ở tính năng riêng); `README.md` nếu nhắc phụ thuộc của `restaurant-service`.

## Điểm cần lưu ý

1. **Redis dừng và Gateway** (hành vi 001): đường cần đăng nhập trả `503`, nên vế ghi của Story 6 kịch bản 9 và SC-008 kiểm ở mức service: test tự động và gọi thẳng cổng 8084 (chế độ máy host). Spec đã ghi rõ.
2. **D46 chọn B**: service khởi động lúc Redis treo thì lượt đọc đồng thời chờ nối tiếp (đo 8 lượt: tới 4,8 giây). Là ngoại lệ đã biết của FR-022.
3. **D47**: `identity-service` và `api-gateway` vẫn kiểm sức khỏe Redis; không đổi (ngoài phạm vi).
4. **Từ khóa 2 ký tự** quét cả chỉ mục (D52); chấp nhận ở quy mô đồ án.
5. **Khi một lần xóa đệm lỗi**, bản cũ còn tới 10 phút, kể cả món Admin vừa gỡ (spec đã chấp nhận); theo D43 chủ quán không ép làm mới được bằng thao tác không đổi gì.
6. **Đã đo ở T146** (2026-12-04): hành vi khi container `redis` dừng trong mạng Docker; kết quả ở [ket-qua-smoke-docker.md](ket-qua-smoke-docker.md).

## Complexity Tracking

Không có vi phạm Constitution cần biện minh. Phần phức tạp có chủ ý, do spec đòi (FR-022a): số thế hệ và hai script Lua.
