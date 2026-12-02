---

description: "Danh sách task cho tính năng 006-khach-xem-quan"
---

# Tasks: Khách xem quán

**Input**: Tài liệu thiết kế trong `specs/006-khach-xem-quan/`

**Prerequisites**: plan.md (đã duyệt: D37–D61, trong đó D46 chọn B), spec.md (đã làm rõ C1–C21), research.md, data-model.md, contracts/public-api.md, contracts/gateway-delta.md, quickstart.md

**Tests**: Có. Trong mỗi Phase, task test đứng **trước** task cài đặt (viết test, thấy đỏ, rồi cài đặt cho xanh). Kiểm đột biến làm sau mỗi Phase theo bảng ở plan.

**Organization**: Thứ tự Phase theo plan: (1) Setup: dependency, cấu hình, khung test Redis; (2) Nền: lớp đệm, hai script Lua, khung SQL công khai, bốn đường ở Gateway; (3) US1 danh sách quán; (4) US2 chi tiết và thực đơn có đệm; (5) **US6** làm mất hiệu lực đệm (ngay sau US2); (6) US3 loại hình và đệm loại hình; (7) US4 tìm kiếm; (8) US5 khoảng giá; (9) hoàn thiện. Phase 1 và 2 cùng là phần "nền". **Cuối mỗi Phase**: chạy toàn bộ test và kiểm đột biến. **Điểm dừng cho sinh viên duyệt**: 8 điểm, tại cuối Phase 2 (gộp Phase 1 và 2) và cuối mỗi Phase 3 đến 9.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: chạy song song được (khác tệp, không phụ thuộc task chưa xong trong cùng Phase)
- **[Story]**: US1 đến US6 theo spec.md. Phase 1, 2 và 9 không mang nhãn story.
- Đường dẫn tính từ gốc kho mã `Source code/`.

## Quy ước dùng trong task

- Gói mới: `vn.giaodoan.restaurant.cache` và `vn.giaodoan.restaurant.publicview`. Không thêm module.
- **Dependency**: chỉ thêm đúng một, `spring-boot-starter-data-redis` (phiên bản theo BOM). Không OpenFeign, RestTemplate, WebClient, Kafka, connection pool.
- **Không migration mới** (không `V4`); không sửa `database/restaurant-service/V1__init_schema.sql`, `V2__seed_cuisine_types.sql`, `V3__menu_categories_ci_and_dish_submission.sql`.
- **Không làm**: giao diện, ảnh quán, mô tả quán, giờ mở cửa, sửa lỗi `unaccent` làm vượt `search_text VARCHAR(255)` của 004 và 005, đánh giá, Flash Sale, job outbox, mọi thay đổi ở identity-service, đổi mã Java của api-gateway.
- Tên thuộc tính, lớp, API của Spring Boot 4.1.2, Spring Data Redis 4.1.2, Lettuce 7.5.2, Testcontainers 2.0.5 đánh dấu "(kiểm chứng)" phải tra tài liệu chính thức hoặc mã thư viện lúc làm, không dựa trí nhớ.
- Mã và tên bằng tiếng Anh; thông báo lỗi tiếng Việt; **không thêm mã lỗi mới** (`contracts/public-api.md` mục 7).
- Log không chứa giá trị đệm, thân yêu cầu, từ khóa tìm kiếm hay số điện thoại.
- Quy tắc, phản hồi, mã lỗi của 004 và 005 không đổi (FR-021). **Test hiện có không được sửa**, trừ: `support/RestaurantIntegrationTest.java` (chỉ thêm đăng ký Redis và `FLUSHALL`), đúng một test ở `cuisine/CuisineTypesTest.java` (T109, lý do ghi tại task) và ở `api-gateway/src/test/java/vn/giaodoan/gateway/security/RestaurantRoutesTest.java` đúng một giá trị `@ValueSource` và một dòng Javadoc: giá trị của `aPathWithoutARuleOnlyNeedsLogin` đổi `"/restaurants/42"` thành `"/restaurants/42/orders"`, câu Javadoc của lớp nhắc `/restaurants/42` sửa chữ theo (không đổi mã); lý do: `/restaurants/42` đã là đường công khai từ T024. Cần sửa test khác thì **dừng và hỏi**.
- Chạy `mvnw` cần Docker Desktop đang chạy (Testcontainers `postgres:16`, `redis:8`); `-Duser.timezone=UTC` đã có trong surefire.
- **"Đỏ" của test viết trước gồm cả lỗi biên dịch** (cả module test không biên dịch). Test và mã của một nhóm phải xong trong cùng một lượt làm việc rồi mới chạy lệnh `-Dtest`.
- **Mốc không hồi quy** (sau 005): `restaurant-service` 1570, `api-gateway` 300, `identity-service` 174, `discovery-server` 2. Không số nào được giảm, kể cả so với Phase trước.
- **Kiểm đột biến**: sửa tạm đúng một chỗ, chạy test nêu, test **phải đỏ**, hoàn nguyên bằng cách sửa ngược (không dùng `git checkout`, `git restore` vì sẽ mất mã chưa commit), chạy lại cho xanh, ghi kết quả vào dòng "Kết quả" ngay dưới task trong tệp này. **Trước** khi sửa, chạy `git hash-object <tệp>` cho từng tệp sẽ bị đột biến; sau khi hoàn nguyên chạy lại, hai mã phải bằng nhau (đúng cả với tệp mới chưa được Git theo dõi); ghi cả hai mã vào dòng "Kết quả". Đột biến không làm test đỏ thì **bổ sung test** rồi kiểm lại, không bỏ qua. Không chạy song song hai đột biến.
- **Lớp test có ngữ cảnh Spring riêng** (`@TestConfiguration` riêng, `@MockitoSpyBean`, `@DynamicPropertySource` đổi cấu hình) phải có `@DirtiesContext(classMode = AFTER_CLASS)`, vì mỗi ngữ cảnh giữ một pool kết nối và PostgreSQL của Testcontainers sẽ hết chỗ (bài học Phase 5: `FATAL: sorry, too many clients already`). Không sửa test cũ để tránh việc này.
- **Ngoại lệ của quy tắc "chạy lại xanh ngay sau hoàn nguyên"**: 15 đột biến "bỏ từng lời gọi" ở T098 được phép chạy xanh một lần sau cả loạt, vì đã kiểm mã băm bằng nhau sau mỗi lượt. Mọi đột biến khác chạy lại xanh ngay sau hoàn nguyên như chữ của task.
- **`%00` bị chặn trước ứng dụng** (T103, T113, T114, T116): nếu Tomcat hoặc Gateway chặn `%00` trước khi tới ứng dụng và trả mã khác dự kiến thì **không** nới lỏng hay xóa test; giữ test đơn vị làm bảo đảm chính: T113 cho `q`, T106 cho `cuisine`; ghi vào báo cáo Phase lớp nào chặn và mã trả về; **dừng và hỏi sinh viên**.
- **Git**: không commit khi sinh viên chưa yêu cầu. Khi cần `git add` chỉ thêm đúng tệp của 006 theo tên; không `git add -A`, `git add .`; không đụng `.claude/settings.json`, `docs/dac-ta-use-case-chi-tiet-p4.md`, `docs/dac-ta-use-case-chi-tiet-p5.md`.
- **Hỏi trước khi chạy** thao tác đụng môi trường dev: `scripts/clean-test-data.ps1 -Apply` (xóa dữ liệu), `docker compose stop redis` hoặc `-IncludeRedisDown` (làm đăng nhập của cả hệ thống dev ngừng).

---

## Phase 1: Setup (nền, phần 1)

**Purpose**: Dependency, cấu hình, khung test Redis. Chưa thêm hành vi; test cũ phải xanh.

- [X] T001 Xác nhận đang ở nhánh `006-khach-xem-quan` và đo nền trước khi đổi gì: chạy `.\mvnw test`, ghi số test từng module vào bảng "Số test theo Phase" của `specs/006-khach-xem-quan/tasks.md` và báo cáo (kỳ vọng 1570, 300, 174, 2; 0 lỗi). Số khác kỳ vọng hoặc có test đỏ sẵn thì **dừng và báo**. Không sửa tệp nào
- [X] T002 Sửa `restaurant-service/pom.xml`: thêm `org.springframework.boot:spring-boot-starter-data-redis` (không ghi phiên bản, D37); sửa chú thích dòng 49–50 đang ghi "Không có Redis" cho đúng (vẫn không Kafka, OpenFeign, security, Tika). Không thêm dependency test (`GenericContainer` có sẵn trong Testcontainers core)
- [X] T003 Chạy `.\mvnw -pl restaurant-service dependency:tree` cho `restaurant-service/pom.xml`; đối chiếu Lettuce 7.5.2.RELEASE, Spring Data Redis 4.1.2, Testcontainers 2.0.5; không cần giữ đầu ra: T149 bắt buộc chạy lại lệnh này để ghi `docs/phien-ban-cong-nghe.md`. Phiên bản khác thì dừng và báo
- [X] T004 [P] Cập nhật `restaurant-service/src/main/resources/application.yml` (D40, D47): `spring.data.redis.host: ${REDIS_HOST:localhost}`, `port: ${REDIS_PORT:6380}`, `timeout: 500ms`, `connect-timeout: 500ms`, `repositories.enabled: false`; `app.public-cache.restaurant-ttl: 10m`, `app.public-cache.cuisine-types-ttl: 24h`; `management.health.redis.enabled: false` (tên thuộc tính kiểm chứng)
- [X] T005 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/config/PublicCacheProperties.java` (`@ConfigurationProperties("app.public-cache")`, `restaurantTtl`, `cuisineTypesTtl` kiểu `Duration`, mặc định 10 phút và 24 giờ; **TTL phải dương, sai thì service không khởi động**, theo mẫu `restaurant-service/src/main/java/vn/giaodoan/restaurant/config/DocumentProperties.java`) và test đơn vị `restaurant-service/src/test/java/vn/giaodoan/restaurant/config/PublicCachePropertiesTest.java` (mặc định đúng; 0 và âm bị từ chối)
- [X] T006 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/config/RedisClientConfig.java`: bean `LettuceClientOptionsBuilderCustomizer` đặt `disconnectedBehavior = REJECT_COMMANDS` (D45; kiểm chứng tên lớp và cách giữ nguyên `connectTimeout`, `TimeoutOptions` do Boot đặt, research 0.4). Không thêm connection pool, không "cổng lần đầu" (D46 chọn B)
- [X] T007 [P] Sửa `docker-compose.yml`, service `restaurant-service`: thêm `REDIS_HOST: redis`, `REDIS_PORT: 6379`, `depends_on.redis.condition: service_healthy` (D40). Không publish cổng mới. Kiểm `docker compose --profile gateway config -q`
- [X] T008 [P] Sửa chú thích trong `.env.example`: `restaurant-service` chạy từ IDE dùng chung `REDIS_HOST`, `REDIS_PORT` (không thêm biến, không thêm bí mật)
- [X] T009 [P] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/support/RedisTestSupport.java` theo mẫu `api-gateway/src/test/java/vn/giaodoan/gateway/support/RedisTestSupport.java` (D60): một container `redis:8` dùng chung cả JVM; `register(DynamicPropertyRegistry)`; `flushAll`, `get`, `set`, `del`, `keys`, `ttlMillis`; `pause()` và `unpause()` để giả Redis treo (giữ nguyên cổng)
- [X] T010 Sửa `restaurant-service/src/test/java/vn/giaodoan/restaurant/support/RestaurantIntegrationTest.java` (**chỉ thêm**): đăng ký host, cổng Redis trong `infrastructure(...)`, và `FLUSHALL` (kèm gỡ `pause` nếu còn) trong `cleanData()`. `restaurant-service/src/test/java/vn/giaodoan/restaurant/ManagementEndpointTest.java` kế thừa lớp này nên nhận cùng cấu hình: kiểm không có `@SpringBootTest` nào khác nối Redis dev ở `localhost:6380`
- [X] T011 Chạy `.\mvnw -pl restaurant-service test` (cấu hình `restaurant-service/pom.xml`; test cũ nguyên văn phải xanh, `/actuator/health` vẫn `UP`) và `docker compose --profile gateway build restaurant-service`

### Kết thúc Phase 1

- [X] T012 Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 1; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T013 Kiểm đột biến Phase 1: bảng "Kế hoạch kiểm đột biến" của `specs/006-khach-xem-quan/plan.md` **không có dòng** cho Phase này; ghi "không có" vào `specs/006-khach-xem-quan/tasks.md`, không tự thêm
  - Kết quả: không có (bảng "Kế hoạch kiểm đột biến" của plan.md không có dòng cho Phase 1).
- [X] T014 **Chốt Phase 1 (không dừng)**: cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; ghi lại số test, tệp đã đổi, chỗ lệch plan để báo cáo chung ở T028; làm tiếp Phase 2
  - Kết quả: `restaurant-service` 1576 (+6 `PublicCachePropertiesTest`), `api-gateway` 300, `identity-service` 174, `discovery-server` 2; 0 lỗi, 0 bỏ qua. Tệp đã tạo, đổi và chỗ lệch plan: báo cáo ở T028.

---

## Phase 2: Foundational (nền, phần 2; chặn mọi user story)

**Purpose**: Lớp đệm, hai script Lua, khung SQL công khai, bốn đường công khai ở Gateway.

**Phụ thuộc**: Phase 1.

### 2A. Lớp đệm

- [X] T015 [P] Tạo test đơn vị `restaurant-service/src/test/java/vn/giaodoan/restaurant/cache/CacheEnvelopeTest.java` (D39, đỏ trước): ghi ra đúng `{"v":1,"data":...}`; đọc lại bằng nhau, giữ nguyên số chữ số thập phân của `BigDecimal`; coi là **hỏng** khi JSON lỗi, `v` thiếu hoặc khác 1, thiếu `data`, thiếu trường bắt buộc, sai kiểu (ví dụ `{}`, `{"v":1,"data":{}}`). Dùng record mẫu trong test
- [X] T016 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheKeys.java`: `restaurant:detail::{id}`, `restaurant:menu::{restaurantId}`, `restaurant:gen::{id}`, `cuisine-types::all`; mã quán là số đã phân tích (`007` thành `7`)
- [X] T017 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/CacheEnvelope.java`: bọc và mở phong bì bằng `JsonMapper` (Jackson 3), nhận hàm kiểm trường bắt buộc theo kiểu; mọi trường hợp hỏng ở test trên trả "hỏng", không ném ra ngoài
- [X] T018 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/CacheScripts.java`: đúng hai script Lua của `data-model.md` mục 3.1 dưới dạng `RedisScript`: (1) làm mất hiệu lực `KEYS = [gen, detail, menu]`: `INCR` **trước**, rồi `DEL` hai khóa, trong một script; (2) nạp có điều kiện `KEYS = [gen, data]`, `ARGV = [genĐãĐọc, giáTrị, ttlMili]`: chỉ `SET ... PX` khi `GET gen` (vắng = `0`) bằng giá trị đã đọc
- [X] T019 Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java` theo `data-model.md` mục 3.2 (D38, D48): (1) `MGET data gen` một lượt, **trước** khi đọc database; lỗi hoặc quá 500 ms thì ghi `WARN`, đọc database, trả, **không đụng Redis nữa**; (2) bản đọc được thì trả; (3) bản hỏng thì `DEL`, `DEL` lỗi thì đọc database và dừng; (4) loader trả rỗng thì không ghi đệm; (5) nạp bằng script có điều kiện, lỗi thì `WARN` và bỏ qua. Có biến thể không số thế hệ (loại hình), nạp bằng `SET ... PX`. Mỗi thao tác Redis lỗi đúng **một** dòng `WARN`: loại thao tác, loại khóa, mã quán, tên lớp ngoại lệ gốc; không in giá trị, không stack trace
- [X] T020 Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheInvalidator.java` (D42, D44): `invalidateAfterCommit(long restaurantId)` đăng ký `TransactionSynchronization.afterCommit` chạy script làm mất hiệu lực (xóa **cả** chi tiết và thực đơn); bắt mọi `RuntimeException`, ghi `WARN`; gọi ngoài giao dịch thì ném `IllegalStateException`; rollback thì không chạy. **Chưa gắn vào thao tác ghi nào** (làm ở Phase US6)

### 2B. Khung SQL công khai

- [X] T021 [P] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java` (D49): hằng điều kiện hiển thị viết **hằng** trong SQL (`r.approval_status = 'APPROVED'`; `d.approval_status = 'APPROVED' AND d.deleted_at IS NULL`), cách sắp quán mở trước (`CASE WHEN r.operating_status = 'OPEN' THEN 0 ELSE 1 END`), và hàm lấy loại hình của một danh sách mã quán bằng **một** câu lệnh `NamedParameterJdbcTemplate`, trả `CuisineView` theo `position`

### 2C. api-gateway (độc lập với restaurant-service)

- [X] T022 [P] Tạo `api-gateway/src/test/java/vn/giaodoan/gateway/security/PublicRestaurantRoutesTest.java` (đỏ trước; `contracts/gateway-delta.md` mục 1 và 4): bốn đường với không token, token rác, token hết hạn đều tới service giả (`200`), không có `X-User-Id`, `X-User-Roles` dù client gửi header giả; token hợp lệ cũng không gắn danh tính; mọi dòng "không" của bảng mục 1 (`abc`, `1a`, `-1`, `/145/x`, `/145/menu/x`, `/145/`, `/restaurants/`, `/dishes/31`) nhận `401` khi không token; `/restaurants/me` và `/restaurants/me/menu`: không token `401`, `CUSTOMER` và `ADMIN` `403`, `MERCHANT` tới service kèm danh tính từ JWT; `/admin/**` không đổi; `POST /restaurants` không token tới service giả; mã không phải số **kèm token hợp lệ** đi qua Gateway (`/restaurants/abc`, `/restaurants/abc/menu`) tới service giả kèm danh tính từ JWT (service thật trả `404`, kiểm ở T041)
- [X] T023 [P] Tạo `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/PublicRestaurantRateLimitTest.java` theo mẫu `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/DishImageRouteRateLimitTest.java` (FR-023a): bốn đường có header `X-RateLimit-Remaining`; vượt mức dồn 20 nhận `429`; có token vẫn đếm theo địa chỉ
- [X] T024 Thêm bốn đường vào `app.gateway.public-paths` ở **cả** `api-gateway/src/main/resources/application.yml` và `api-gateway/src/test/resources/application-test.yml`: `/api/restaurant-service/restaurants`, `/api/restaurant-service/dishes`, `/api/restaurant-service/restaurants/{id:[0-9]+}`, `/api/restaurant-service/restaurants/{id:[0-9]+}/menu`, kèm chú thích rằng mẫu công khai khớp **mọi phương thức**. Không đổi route, `role-rules`, `denied-paths`, CORS
- [X] T025 Chạy `.\mvnw -pl api-gateway test`. `api-gateway/src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java` hiện đã có mẫu `/restaurants/**` và `/dishes/**` ở hàm `echo` nên dự kiến **không phải sửa**; chỉ thêm đường nếu test mới nhận `404` từ service giả, và ghi vào báo cáo

### Kết thúc Phase 2

- [X] T026 Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 2; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T027 Đột biến (Gateway): trong `api-gateway/src/test/resources/application-test.yml` đổi `{id:[0-9]+}` thành `{id}` ở cả hai mẫu chi tiết và thực đơn; chạy `.\mvnw -pl api-gateway test -Dtest='PublicRestaurantRoutesTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-01): **đỏ** (46 test, 14 trượt: `everyOtherShapeIsNotPublic` 4, `aCustomerOrAnAdminOnTheOwnRestaurantPathsIs403` 4, `theOwnRestaurantPathsNeedAToken` 2, `aMerchantReachesTheOwnRestaurantPaths` 2, `aNonNumericIdWithATokenReachesTheServiceWithTheTokenIdentity` 2). Hoàn nguyên rồi chạy lại: 46 test, 0 lỗi. `git hash-object api-gateway/src/test/resources/application-test.yml`: trước `99fa816f1caefef26fe9009ef378871ee00b6e11`, đang đột biến `6f44540fa2d52761c01a5b7bd9ab87a974f78cdc`, sau hoàn nguyên `99fa816f1caefef26fe9009ef378871ee00b6e11`.
- [X] T028 **ĐIỂM DỪNG Phase 1 và 2**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo chung cho Phase 1 và Phase 2 cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**

---

## Phase 3: User Story 1 - Khách xem danh sách quán (Priority: P1) 🎯 MVP

**Goal**: `GET /restaurants` công khai, chỉ quán `APPROVED`, đúng thứ tự, có phân trang.

**Phụ thuộc**: Phase 2.

**Independent Test**: Không đăng nhập, gọi danh sách: thấy quán đã duyệt đủ thông tin, quán tạm ngưng đứng sau, quán chờ duyệt và bị từ chối không xuất hiện ở trang nào.

### Tests for User Story 1 (viết trước, thấy đỏ)

- [X] T029 [P] [US1] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/support/PublicResponseAssertions.java`: duyệt đệ quy toàn bộ JSON và khẳng định không có trường nào trong danh sách `contracts/public-api.md` mục 6 (`phone`, `ownerId`, `version`, `approvalStatus`, `reviewNote`, `reviewedBy`, `reviewedAt`, `documents`, `openTime`, `closeTime`, `description` của quán, đường ảnh, khóa tệp, `createdAt`, `updatedAt`, `submittedAt`); `description` của **món** trong thực đơn được phép
- [X] T030 [P] [US1] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicRestaurantListTest.java` (Story 1 kịch bản 1–6, phần danh sách của kịch bản 7): đúng tập trường của `contracts/public-api.md` mục 2, `cuisines` theo `position`; thứ tự `OPEN` trước `PAUSED`, rồi `ratingAvg` giảm, `ratingCount` giảm, `id` tăng (đặt điểm bằng `jdbc`); điểm 0 và 0 lượt; duyệt hết trang không trùng, không sót; `page` mặc định 0, `size` mặc định 20, tối đa 100; `page=-1`, `size=0`, `size=101` thì `400 VALIDATION_ERROR` tại `page`, `size`; `size=abc` thì `400`; trang vượt dữ liệu rỗng; quán đã duyệt chưa có món vẫn có; phản hồi giống nhau với khách, `CUSTOMER`, `MERCHANT`, `ADMIN`; `HEAD` như `GET`; `PUT`, `DELETE` thì `405 METHOD_NOT_ALLOWED`; không trường cấm
- [X] T031 [P] [US1] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicVisibilityMatrixTest.java` (SC-003) phần danh sách: quán `PENDING`, `REJECTED` không xuất hiện và không được đếm trong `totalElements`; `APPROVED` mở và tạm ngưng đều có. Viết sao cho các Phase sau chỉ thêm ca
- [X] T032 [P] [US1] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicAnonymousIdentityTest.java` (FR-005): `X-User-Id`, `X-User-Roles` bất kỳ, kể cả sai định dạng, không đổi phản hồi `GET /restaurants`; `GET /restaurants/me` vẫn đòi vai trò `MERCHANT` như cũ

### Implementation for User Story 1

- [X] T033 [P] [US1] Tạo record `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantItem.java` (`id`, `name`, `cuisines`, `ratingAvg` kiểu `BigDecimal` hai chữ số thập phân, `ratingCount`, `deliveryFee`, `operatingStatus`; D54)
- [X] T034 [P] [US1] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSearchParams.java` phần phân trang (D53): `page` từ 0 mặc định 0, `size` 1–100 mặc định 20; **chỉ dùng hằng** `PageResponse.DEFAULT_SIZE`, `PageResponse.MAX_SIZE` của `restaurant-service/src/main/java/vn/giaodoan/restaurant/web/PageResponse.java`, **không gọi** `PageResponse.validate` (hàm này ném `ApiException` ngay nên không gom lỗi được) và không sửa tệp đó; tự kiểm `page` ≥ 0 ("Số trang phải từ 0 trở lên") và `size` trong 1..100 ("Kích thước trang phải từ 1 đến 100"); gom lỗi của `page`, `size` cùng `cuisine`, `q`, `minPrice`, `maxPrice` (các Phase sau thêm vào cùng danh sách) vào **một** phản hồi `400 VALIDATION_ERROR`; tham số lạ bị bỏ qua
- [X] T035 [US1] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java` hàm danh sách theo `data-model.md` mục 5.1 (chưa có điều kiện lọc): câu đếm cùng điều kiện, `LIMIT`/`OFFSET`, thứ tự mặc định, loại hình lấy một câu cho cả trang (`PublicSql`); trang vượt dữ liệu không lỗi tràn số
- [X] T036 [US1] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantController.java`: `GET /restaurants`, dựng `PageResponse` bằng hàm tạo record; không đọc header danh tính. Chạy `.\mvnw -pl restaurant-service test -Dtest='PublicRestaurantListTest,PublicVisibilityMatrixTest,PublicAnonymousIdentityTest'` xanh

### Kết thúc Phase 3

- [X] T037 [US1] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 3; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T038 [US1] Đột biến (US1): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java` (hoặc hằng ở `PublicSql.java` mà danh sách dùng) bỏ điều kiện `approval_status = 'APPROVED'` của danh sách và câu đếm; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicVisibilityMatrixTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`PublicVisibilityMatrixTest` 2 test, 2 trượt: `theListShowsOnlyApprovedRestaurantsOpenOrPaused`, `hiddenRestaurantsAreNotCountedOnAnyPage`); đột biến: `FROM_VISIBLE` thành `" FROM restaurants r WHERE TRUE"` (dùng cho cả câu đếm và câu danh sách). Hoàn nguyên rồi chạy lại: 2 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `8e5ac05b529f445ff46d755f5b0e29f0f8e29202`, đang đột biến `a933733beb4f0385311be9082638e4f5d0ca8378`, sau hoàn nguyên `8e5ac05b529f445ff46d755f5b0e29f0f8e29202`.
- [X] T039 [US1] Đột biến (US1): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java` đảo thứ tự quán mở và tạm ngưng; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicRestaurantListTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`PublicRestaurantListTest` 28 test, 2 trượt: `openComesFirstThenRatingThenCountThenId`, `walkingThroughThePagesShowsEveryRestaurantExactlyOnceInOrder`); đột biến: `OPEN_FIRST` đổi thành `THEN 1 ELSE 0`. Hoàn nguyên rồi chạy lại ba lớp test Phase 3: 40 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java`: trước `90ea50704b6af2d6cc743c98a9de1a6f76d04b23`, đang đột biến `29d3578e5cfefe41834ecf1332692d86a082eef6`, sau hoàn nguyên `90ea50704b6af2d6cc743c98a9de1a6f76d04b23`.
- [X] T040 [US1] **ĐIỂM DỪNG Phase 3**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**

---

## Phase 4: User Story 2 - Khách xem chi tiết quán và thực đơn (Priority: P1)

**Goal**: `GET /restaurants/{id}` và `/menu`, đọc qua đệm Cache-Aside chặn nạp bản cũ.

**Phụ thuộc**: Phase 3 (dùng `PublicRestaurantController`, `PublicRestaurantQuery`).

**Independent Test**: Mở chi tiết và thực đơn một quán có đủ ca biên: đúng món, đúng nhóm; quán chờ duyệt và mã không tồn tại cùng `404`.

**Lưu ý**: sau Phase này đệm **chưa bị xóa khi ghi** cho tới Phase US6; không demo hay dùng bản này ngoài việc kiểm.

### Tests for User Story 2 (viết trước, thấy đỏ)

- [X] T041 [P] [US2] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicRestaurantDetailMenuTest.java` (Story 2 kịch bản 1–6, 8–11): đúng trường ở `contracts/public-api.md` mục 4, 5; không số điện thoại; danh mục và món theo `display_order` rồi mã; danh mục không món hiển thị vắng; nhóm `id: null`, `name: null` đứng cuối, chỉ khi có món không danh mục; quán không danh mục chỉ có nhóm này; món hết vẫn hiện, kể cả khi mọi món hết; quán không món: `categories: []`; không phân trang; quán `PENDING`, `REJECTED`, mã `999999`, số quá 64 bit, `abc`, `-1` cùng `404 RESTAURANT_NOT_FOUND` "Không tìm thấy quán"; `007` như `7`; quán tạm ngưng vẫn xem được; tên quán và tên món dài gần 150 ký tự trả đủ, không cắt; `HEAD` như `GET`, phương thức khác `405`; không trường cấm. Kịch bản 7: với mỗi món trong thực đơn, `GET /dishes/{dishId}/image` không đăng nhập trả `200` đúng ảnh và phản hồi thực đơn không chứa đường ảnh
- [X] T042 [P] [US2] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicVisibilityMatrixTest.java` ma trận trạng thái quán × món (`PENDING`, `APPROVED`, `REJECTED`, `REMOVED`) × xóa mềm cho chi tiết và thực đơn: chỉ món `APPROVED` chưa xóa của quán `APPROVED` xuất hiện (không tên, giá, mã của món khác)
- [X] T043 [P] [US2] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicAnonymousIdentityTest.java` chi tiết và thực đơn: header danh tính không đổi phản hồi; `GET /restaurants/me/menu` gọi thẳng service (Story 2 kịch bản 10): thiếu hoặc sai `X-User-Id` thì `401 UNAUTHENTICATED`; có `X-User-Id` nhưng `X-User-Roles` không có `MERCHANT` thì `403 FORBIDDEN` (quy tắc `/restaurants/me/**` đang có); đủ cả hai với `MERCHANT` thì `404 RESTAURANT_NOT_FOUND` vì `me` không phải mã số
- [X] T044 [P] [US2] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicCacheTest.java` (Story 6 kịch bản 7 và 11, FR-019): đọc lần đầu tạo đúng khóa với TTL trong khoảng (0, 10 phút]; phong bì `v = 1`; lần trúng trả thân **giống từng byte** lần trượt (gồm `ratingAvg`); chứng minh lần trúng không đọc database (đổi dữ liệu bằng `jdbc`, kết quả vẫn cũ); `404` không tạo khóa dữ liệu nào; bản hỏng (JSON lỗi, `v` khác, `{}`) bị xóa rồi thay bằng bản đúng; TTL lấy từ cấu hình; danh sách quán không tạo khóa; bản đệm không chứa trường cấm
- [X] T045 [P] [US2] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheConcurrencyTest.java` (FR-022a, Story 6 kịch bản 10): dùng `@MockitoSpyBean` trên `PublicRestaurantQuery` để chặn lượt đọc **sau** khi đã đọc database, trong lúc đó đổi dữ liệu và gọi `invalidateAfterCommit` trong một `TransactionTemplate`, rồi thả; khẳng định không có bản cũ trong đệm và lần đọc sau thấy dữ liệu mới (cả chi tiết và thực đơn). Ca thứ hai: tại thời điểm script làm mất hiệu lực được gửi đi, một kết nối database khác **đã thấy** dữ liệu mới (chứng minh chạy sau commit). Ca thứ ba: rollback thì số thế hệ không đổi
- [X] T046 [P] [US2] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/RedisDownTest.java` phần đọc (Story 6 kịch bản 8, FR-022, D47): lớp dùng **container Redis riêng**: thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/support/RedisTestSupport.java` một container thứ hai ánh xạ cổng host cố định (chọn cổng trống lúc chạy; **nếu Testcontainers 2.0.5 không hỗ trợ cổng cố định thì dừng và báo, không thêm thư viện**). `spring.data.redis.host`, `port` của lớp con **phải thắng** cấu hình của lớp cơ sở (kiểm chứng thứ tự `@DynamicPropertySource`). Lớp tự xóa dữ liệu, pause, gỡ pause, dừng và bật lại container **của mình** (khôi phục sau mỗi test), không dựa vào `FLUSHALL`, `pause` của lớp cơ sở (D60). Mỗi ca: **đọc thành công một lần trước** để service đã nối được; **khẳng định service đang nối đúng container riêng** (khóa đệm vừa nạp có ở container riêng, không có ở container dùng chung); **xóa khóa đệm** vừa nạp rồi mới giả lỗi. Redis treo (`pause`): chi tiết, thực đơn trả đúng dữ liệu, thời gian dưới 1000 ms (một lần chờ 500 ms), đúng một dòng `WARN` mỗi lượt, sau khi gỡ treo **không** có khóa dữ liệu được nạp; Redis dừng hẳn: trả đúng, không chờ (`REJECT_COMMANDS`); `/actuator/health` vẫn `UP`. Cổng cố định để cổng không đổi sau khi dừng rồi bật lại. Ngoại lệ đã biết của FR-022 (chưa từng nối được) **không có test**

### Implementation for User Story 2

- [X] T047 [P] [US2] Tạo record `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantDetail.java` (`id`, `name`, `street`, `ward`, `province`, `cuisines`, `ratingAvg`, `ratingCount`, `deliveryFee`, `operatingStatus`) kèm hàm kiểm trường bắt buộc cho `CacheEnvelope` (mọi trường đều bắt buộc)
- [X] T048 [P] [US2] Tạo record `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicMenu.java` (`restaurantId`, `categories` gồm `MenuGroup(id, name, dishes)`, `MenuDish(id, name, description, price, available)`) kèm hàm kiểm trường bắt buộc: chỉ `description`, và `id`, `name` của nhóm không tên, được `null`
- [X] T049 [US2] Thêm vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java` hàm chi tiết (`data-model.md` mục 5.3: **một** câu lệnh nối trái `restaurant_cuisines`, `cuisine_types`) và hàm thực đơn (mục 5.4: **hai** câu lệnh, một câu kiểm quán `APPROVED` và một câu lấy thực đơn đi từ `dishes` nối trái `menu_categories`, `ORDER BY (c.id IS NULL), c.display_order, c.id, d.display_order, d.id`); không đọc `phone`, `image_url`
- [X] T050 [US2] Thêm vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantController.java` `GET /restaurants/{id}` và `GET /restaurants/{id}/menu`: nhận chuỗi rồi tự phân tích (không phải số, âm, quá 64 bit thì `404 RESTAURANT_NOT_FOUND` "Không tìm thấy quán", D55), đọc qua `PublicCache` với khóa chi tiết hoặc thực đơn và số thế hệ của quán; không đặt `Cache-Control` (D56). Chạy `.\mvnw -pl restaurant-service test -Dtest='PublicRestaurantDetailMenuTest,PublicVisibilityMatrixTest,PublicAnonymousIdentityTest,PublicCacheTest,CacheConcurrencyTest,RedisDownTest'` xanh

### Kết thúc Phase 4

- [X] T051 [US2] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 4; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T052 [US2] Đột biến (US2): trong câu thực đơn ở `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`, lần lượt bỏ `deleted_at IS NULL`, rồi bỏ điều kiện món `APPROVED` (hai lần chạy); chạy `.\mvnw -pl restaurant-service test -Dtest='PublicVisibilityMatrixTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): cả hai lần **đỏ** (`PublicVisibilityMatrixTest` 5 test, 1 trượt: `theMenuShowsOnlyApprovedNotDeletedDishesOfApprovedRestaurants`), hoàn nguyên rồi chạy lại: 5 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: lần 1 (bỏ `deleted_at IS NULL`) trước `a635c5a7d6733f1a70469be3f2bf8e8ede15ff4a`, đang đột biến `11944b037ad2fb6823806b5d3b067836808fc889`, sau hoàn nguyên `a635c5a7d6733f1a70469be3f2bf8e8ede15ff4a`; lần 2 (bỏ điều kiện món `APPROVED`) trước `a635c5a7d6733f1a70469be3f2bf8e8ede15ff4a`, đang đột biến `9a90c34ea3e9ec23dd6abd77dc64b8a43310df05`, sau hoàn nguyên `a635c5a7d6733f1a70469be3f2bf8e8ede15ff4a`.
- [X] T053 [US2] Đột biến (US2): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java` hoặc `CacheScripts.java`, nạp đệm bằng `SET` không kiểm số thế hệ; chạy `.\mvnw -pl restaurant-service test -Dtest='CacheConcurrencyTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`CacheConcurrencyTest` 7 test, 2 trượt: `aSlowDetailReadDoesNotCacheTheOldValue`, `aSlowMenuReadDoesNotCacheTheOldValue`); đột biến: thay script `POPULATE` trong `readRestaurant` bằng `SET`. Hoàn nguyên rồi chạy lại: 7 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`: trước `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`, đang đột biến `5cc8016b4f76ea8ac76f351b6e0cc1ced701c981`, sau hoàn nguyên `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`. Ghi chú: lượt chạy đầu có lỗi của script đột biến (bước hoàn nguyên thay cả dòng giống hệt trong hàm `read`, mã sau hoàn nguyên `f43765ba6df95b0197d1ef7777a028e0554a0175`, không biên dịch được); đã sửa ngược bằng tay về đúng `49a5e34c1bffc1eb0d040cd0be3655530e105ab8` (bằng bản trong `HEAD`), sửa script rồi chạy lại cả lượt; số liệu ở đây là của lượt chạy lại.
- [X] T054 [US2] Đột biến (US2): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`, đọc số thế hệ **sau** khi đọc database; chạy `.\mvnw -pl restaurant-service test -Dtest='CacheConcurrencyTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`CacheConcurrencyTest` 7 test, 2 trượt: hai ca như T053); đột biến: đọc lại số thế hệ sau `loader.get()`. Hoàn nguyên rồi chạy lại: 7 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`: trước `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`, đang đột biến `a7d98d79e64758d144f8812cea9a49d40195a1b9`, sau hoàn nguyên `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`.
- [X] T055 [US2] Đột biến (US2): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`, vẫn nạp đệm sau khi `MGET` lỗi; `RedisDownTest` (T046) đã xóa khóa đệm sau lượt làm ấm và chạy trên container riêng, nên khóa xuất hiện lại chỉ do đột biến; chạy `.\mvnw -pl restaurant-service test -Dtest='RedisDownTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`RedisDownTest` 2 test, 2 trượt ở khẳng định đúng một dòng `WARN`: ca treo có 2 dòng và mất 1037 ms; ca dừng hẳn có 2 dòng). `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`: trước `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`, đang đột biến `e802f5db0ba3342c5a9599f517c5d1371b0dad10`, sau hoàn nguyên `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`. Biến thể bổ sung (nạp lại ngầm trên luồng khác, không log, không chờ): **đỏ** (1 trượt: `whileRedisHangsAReadWaitsOnceAndDoesNotRefill` ở khẳng định không nạp lại, hai khóa dữ liệu xuất hiện lại sau khi gỡ treo): trước `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`, đang đột biến `5bd3d5514fda468bbae9e033884aaedef5842834`, sau hoàn nguyên `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`. Cả hai hoàn nguyên rồi chạy lại: 2 test, 0 lỗi.
- [X] T056 [US2] Đột biến (US2): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`, đệm cả kết quả không tìm thấy; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicCacheTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`PublicCacheTest` 39 test, 1 trượt: `aNotFoundResultIsNotCached`); đột biến: ghi `{"v":1,"data":null}` khi không tìm thấy. Hoàn nguyên rồi chạy lại: 39 test, 0 lỗi. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCache.java`: trước `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`, đang đột biến `de3d1b602bb016a474d277cb972f1ed21964f7b6`, sau hoàn nguyên `49a5e34c1bffc1eb0d040cd0be3655530e105ab8`.
- [X] T057 [US2] **ĐIỂM DỪNG Phase 4**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**

---

## Phase 5: User Story 6 - Khách thấy đúng dữ liệu sau khi quán hoặc Admin thay đổi (Priority: P2)

**Goal**: 17 thao tác ghi của 004, 005 (W01–W17, 15 vị trí gọi) làm mất hiệu lực đệm sau commit, trước phản hồi.

**Phụ thuộc**: Phase 4.

**Independent Test**: Nạp đệm một quán thử, thực hiện từng thao tác ghi, đọc lại ngay thấy dữ liệu mới.

**Phạm vi**: Story 6 kịch bản 8 phần danh sách loại hình kiểm ở Phase US3; kịch bản 12 (script dọn) ở Phase 9.

**Cách làm**: mỗi dòng W một task test rồi tới task gắn lời gọi (W13–W15 chung một vị trí). Gắn lời gọi **sau** mọi nhánh trả sớm vì không đổi gì và không ở nhánh ném lỗi (D43, `data-model.md` mục 4). Không đổi quy tắc, phản hồi, mã lỗi nào.

- [X] T058 [US6] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java` (khung, kế thừa `MenuIntegrationTest`): hàm dùng chung "nạp đệm chi tiết và thực đơn → gọi đường HTTP ghi → khẳng định số thế hệ tăng **đúng 1**, hai khóa dữ liệu đã xóa, lần đọc công khai kế tiếp đúng"; với quán chưa duyệt (không đọc được để nạp) thì đặt sẵn hai khóa bằng `RedisTestSupport.set`. Thêm test: `invalidateAfterCommit` gọi ngoài giao dịch ném `IllegalStateException`

### W01–W06: món của chủ quán (`restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`)

- [X] T059 [US6] Test `w01CreateDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `POST /restaurants/me/dishes`; thực đơn không đổi (món chờ duyệt) nhưng đệm bị xóa
- [X] T060 [US6] Gắn `invalidateAfterCommit(restaurantId)` vào `DishWriter.create` (khoảng dòng 59) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, tiêm `PublicCacheInvalidator`
- [X] T061 [US6] Test `w02EditDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me/dishes/{id}` đổi tên món đã duyệt; món biến khỏi thực đơn
- [X] T062 [US6] Gắn lời gọi vào `DishWriter.edit` (khoảng dòng 86) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, sau nhánh `UNCHANGED`
- [X] T063 [US6] Test `w03ChangeDishCategory` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me/dishes/{id}/category`; món ở nhóm mới
- [X] T064 [US6] Gắn lời gọi vào `DishWriter.changeCategory` (khoảng dòng 124) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, sau nhánh `UNCHANGED`
- [X] T065 [US6] Test `w04ChangePrice` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT .../{id}/price`; giá mới (và ca món bị từ chối gửi lại)
- [X] T066 [US6] Gắn lời gọi vào `DishWriter.changePrice` (khoảng dòng 147) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, sau nhánh `UNCHANGED`
- [X] T067 [US6] Test `w05SetAvailability` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT .../{id}/availability`; trạng thái còn, hết mới
- [X] T068 [US6] Gắn lời gọi vào `DishWriter.setAvailability` (khoảng dòng 170) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, sau nhánh `UNCHANGED`
- [X] T069 [US6] Test `w06DeleteDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `DELETE .../{id}`; món biến mất
- [X] T070 [US6] Gắn lời gọi vào `DishWriter.softDelete` (khoảng dòng 188) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`

### W07–W10: danh mục (`restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`)

- [X] T071 [US6] Test `w07CreateCategory` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `POST /restaurants/me/menu-categories`; thực đơn không đổi (danh mục rỗng ẩn), đệm bị xóa
- [X] T072 [US6] Gắn lời gọi vào `MerchantMenuCategoryService.create` (khoảng dòng 48) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`
- [X] T073 [US6] Test `w08RenameCategory` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me/menu-categories/{categoryId}`; tên mới (đổi thành tên y hệt vẫn xóa đệm, D43)
- [X] T074 [US6] Gắn lời gọi vào `MerchantMenuCategoryService.rename` (khoảng dòng 62) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`
- [X] T075 [US6] Test `w09ReorderCategories` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me/menu-categories/order`; thứ tự mới (sắp đúng thứ tự cũ vẫn xóa đệm, D43)
- [X] T076 [US6] Gắn lời gọi vào `MerchantMenuCategoryService.reorder` (khoảng dòng 79) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`
- [X] T077 [US6] Test `w10DeleteCategory` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `DELETE /restaurants/me/menu-categories/{categoryId}`; món sang nhóm không tên
- [X] T078 [US6] Gắn lời gọi vào `MerchantMenuCategoryService.delete` (khoảng dòng 97) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`, sau khi đã chắc xóa được

### W11–W12: hồ sơ quán (`restaurant-service/src/main/java/vn/giaodoan/restaurant/restaurant/MerchantRestaurantService.java`)

- [X] T079 [US6] Test `w11UpdateRestaurant` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me` đổi tên, địa chỉ, phí giao, loại hình; chi tiết mới
- [X] T080 [US6] Gắn lời gọi vào `MerchantRestaurantService.update` (khoảng dòng 199) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/restaurant/MerchantRestaurantService.java`
- [X] T081 [US6] Test `w12SetOperatingStatus` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: `PUT /restaurants/me/operating-status`; tình trạng nhận đơn mới
- [X] T082 [US6] Gắn lời gọi vào `MerchantRestaurantService.setOperatingStatus` (khoảng dòng 311) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/restaurant/MerchantRestaurantService.java`, sau nhánh trả sớm "cùng trạng thái"

### W13–W15: Admin quyết định món (`restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminDishService.java`)

- [X] T083 [US6] Test `w13ApproveDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: Admin duyệt món (đường của `AdminDishController`); món xuất hiện
- [X] T084 [US6] Test `w14RejectDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: Admin từ chối món chờ duyệt; đệm bị xóa
- [X] T085 [US6] Test `w15RemoveDish` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: Admin gỡ món đã duyệt; món biến mất
- [X] T086 [US6] Gắn **một** lời gọi vào `AdminDishService.decide` (khoảng dòng 148, dùng bởi `approve`, `reject`, `remove`) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminDishService.java`, sau khi quyết định áp dụng được (W13, W14, W15)

### W16–W17: Admin duyệt hồ sơ quán (`restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminReviewService.java`)

- [X] T087 [US6] Test `w16ApproveRestaurant` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java` (Story 6 kịch bản 5): đang `404`, Admin duyệt, lần đọc kế tiếp thấy quán
- [X] T088 [US6] Gắn lời gọi vào `AdminReviewService.approveRestaurant` (khoảng dòng 195) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminReviewService.java`
- [X] T089 [US6] Test `w17RejectRestaurant` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: Admin từ chối; vẫn `404`, số thế hệ tăng 1
- [X] T090 [US6] Gắn lời gọi vào `AdminReviewService.rejectRestaurant` (khoảng dòng 221) trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminReviewService.java`

### Ca không được xóa đệm, đồng thời và Redis dừng

- [X] T091 [US6] Test `noInvalidationOnRejectedOrRolledBackWrite` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java` (Story 6 kịch bản 6): `409 STALE_VERSION`, món bị khóa, `400`, lỗi ghi sự kiện làm rollback; số thế hệ và khóa dữ liệu không đổi
- [X] T092 [US6] Test `noInvalidationOnUnchangedWrite` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: W02, W03, W04, W05, W12 gửi đúng giá trị đang có thì không tăng số thế hệ
- [X] T093 [US6] Test `noInvalidationForNonPublicWrites` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheInvalidationTest.java`: nộp hồ sơ lần đầu, gửi lại hồ sơ, nộp giấy tờ, Admin duyệt và từ chối giấy không tăng số thế hệ
- [X] T094 [US6] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/CacheConcurrencyTest.java` ca đua bằng thao tác ghi **thật** qua HTTP (ít nhất đổi giá món, sửa thông tin quán, Admin gỡ món): lượt đọc bị chặn sau khi đọc database, thao tác ghi hoàn tất, thả; không nạp bản cũ, lần đọc sau thấy dữ liệu mới
- [X] T095 [US6] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/RedisDownTest.java` phần ghi (Story 6 kịch bản 9, SC-008, **ở mức restaurant-service**): dùng container riêng của lớp theo T046 (khẳng định đúng container; xóa khóa đệm sau lượt làm ấm; tự treo, dừng, bật lại và xóa dữ liệu của container đó); sau khi đã nối được, Redis dừng hẳn và Redis treo; cả 17 thao tác W01–W17 thành công với phản hồi như khi Redis chạy, mỗi lần xóa đệm lỗi có `WARN` không chứa nội dung đệm hay dữ liệu cá nhân
- [X] T096 [US6] Chạy `.\mvnw -pl restaurant-service test -Dtest='CacheInvalidationTest,CacheConcurrencyTest,RedisDownTest'` xanh; đếm lại đủ 17 phương thức `w01`–`w17` và đúng **15 lời gọi** `invalidateAfterCommit`, không tính khai báo, trong `restaurant-service/src/main/java`

### Kết thúc Phase 5

- [X] T097 [US6] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 5; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T098 [US6] Đột biến (US6, dòng "bỏ từng lời gọi", **15 đột biến chạy lần lượt**): bỏ một lời gọi `invalidateAfterCommit`, chạy `.\mvnw -pl restaurant-service test -Dtest=CacheInvalidationTest`, test của dòng W tương ứng **phải đỏ**, hoàn nguyên, sang lời gọi kế. Tệp: `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/DishWriter.java`, `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/MerchantMenuCategoryService.java`, `restaurant-service/src/main/java/vn/giaodoan/restaurant/restaurant/MerchantRestaurantService.java`, `restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminDishService.java`, `restaurant-service/src/main/java/vn/giaodoan/restaurant/admin/AdminReviewService.java`. Xong chạy lại cho xanh và ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (đỏ/không đỏ, 2026-12-02; mỗi lượt chạy `CacheInvalidationTest` 23 test, chỉ ca của dòng W đỏ, 22 ca còn lại xanh; đã hoàn nguyên và kiểm mã băm bằng nhau trước khi sang lượt kế; sau lượt 15 chạy lại: 23 test, 0 lỗi): create/w01 **đỏ** (w01CreateDish; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `12be8502e4462ab434b1284a64bff18b1ab91a79`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · edit/w02 **đỏ** (w02EditDish; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `6f16579aef430b503a69f72e09325c4b1d6ed2c8`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · changeCategory/w03 **đỏ** (w03ChangeDishCategory; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `46c767a98a8dbdfa43b7af7d976e458fd47cd449`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · changePrice/w04 **đỏ** (w04ChangePrice; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `edae59bb9c371588e7b87fc691bf2b88f345a51b`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · setAvailability/w05 **đỏ** (w05SetAvailability; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `713033905b219853c3e00f492229675387757ea0`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · softDelete/w06 **đỏ** (w06DeleteDish; `DishWriter.java` trước `13dd1187a1801bd129025d74d73d71dcc833cca4`, đang đột biến `3dbe42d898863ef66842017328984cc314e85fb7`, sau hoàn nguyên `13dd1187a1801bd129025d74d73d71dcc833cca4`) · category create/w07 **đỏ** (w07CreateCategory; `MerchantMenuCategoryService.java` trước `5d21d81d520eba140a3a50fd9f60959caa93aed8`, đang đột biến `9e110bb4a3e336cc937e6e5c171025ef91edf093`, sau hoàn nguyên `5d21d81d520eba140a3a50fd9f60959caa93aed8`) · rename/w08 **đỏ** (w08RenameCategory; `MerchantMenuCategoryService.java` trước `5d21d81d520eba140a3a50fd9f60959caa93aed8`, đang đột biến `6292a7dfa7215f0199a33689e7b94f11b654b099`, sau hoàn nguyên `5d21d81d520eba140a3a50fd9f60959caa93aed8`) · reorder/w09 **đỏ** (w09ReorderCategories; `MerchantMenuCategoryService.java` trước `5d21d81d520eba140a3a50fd9f60959caa93aed8`, đang đột biến `ec701325bc8f9cfee587854e7730a6d11f15df4b`, sau hoàn nguyên `5d21d81d520eba140a3a50fd9f60959caa93aed8`) · category delete/w10 **đỏ** (w10DeleteCategory; `MerchantMenuCategoryService.java` trước `5d21d81d520eba140a3a50fd9f60959caa93aed8`, đang đột biến `c981d7f44b727d060d78ad076beaf9a8254bd4fd`, sau hoàn nguyên `5d21d81d520eba140a3a50fd9f60959caa93aed8`) · update/w11 **đỏ** (w11UpdateRestaurant; `MerchantRestaurantService.java` trước `ee73e743552a846f3d4017a2ddfb3d6193e5a787`, đang đột biến `91034caf288aab636ce5f5285807c6d23cee1762`, sau hoàn nguyên `ee73e743552a846f3d4017a2ddfb3d6193e5a787`) · setOperatingStatus/w12 **đỏ** (w12SetOperatingStatus; `MerchantRestaurantService.java` trước `ee73e743552a846f3d4017a2ddfb3d6193e5a787`, đang đột biến `2cb6892901969964ee6baaaccb9e7d8a76293a9f`, sau hoàn nguyên `ee73e743552a846f3d4017a2ddfb3d6193e5a787`) · decide/w13, w14, w15 **đỏ** (w13ApproveDish, w14RejectDish, w15RemoveDish (đúng ba ca này, 3/23); `AdminDishService.java` trước `e066fe00d8129b29e66d11b53d04a54ceecb0a55`, đang đột biến `c45f7052b324674f4d8b7fb14eb68fd97f08c910`, sau hoàn nguyên `e066fe00d8129b29e66d11b53d04a54ceecb0a55`) · approveRestaurant/w16 **đỏ** (w16ApproveRestaurant; `AdminReviewService.java` trước `5aebcc3efb3395d2c498116b5aa0f087a1de0b93`, đang đột biến `515a4c915134e542733a1d35f5644ae78cd086f8`, sau hoàn nguyên `5aebcc3efb3395d2c498116b5aa0f087a1de0b93`) · rejectRestaurant/w17 **đỏ** (w17RejectRestaurant; `AdminReviewService.java` trước `5aebcc3efb3395d2c498116b5aa0f087a1de0b93`, đang đột biến `6c079f784dba8e821143ae667a79faba65103ec1`, sau hoàn nguyên `5aebcc3efb3395d2c498116b5aa0f087a1de0b93`)
- [X] T099 [US6] Đột biến (US6): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheInvalidator.java`, gọi script ngay trong giao dịch thay vì `afterCommit`; chạy `.\mvnw -pl restaurant-service test -Dtest='CacheConcurrencyTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`CacheConcurrencyTest` 10 test, 2 trượt: `theInvalidationScriptIsSentAfterTheCommit`, `aRollbackLeavesTheCacheAndTheGenerationAlone`), hoàn nguyên rồi chạy lại cho xanh cùng T101. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheInvalidator.java`: trước `6da6ca35f50c7716addeed501f42360dda995540`, đang đột biến `7f35eb84d24c2598d14358c42434fc98fbddefe0`, sau hoàn nguyên `6da6ca35f50c7716addeed501f42360dda995540`.
- [X] T100 [US6] Đột biến (US6): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/CacheScripts.java`, script làm mất hiệu lực chỉ `DEL`, không `INCR`; chạy `.\mvnw -pl restaurant-service test -Dtest='CacheInvalidationTest,CacheConcurrencyTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`CacheInvalidationTest` và `CacheConcurrencyTest` 33 test, 24 trượt: cả 17 ca `w01`–`w17` và 7 ca của `CacheConcurrencyTest`), hoàn nguyên rồi chạy lại cho xanh cùng T101. `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/CacheScripts.java`: trước `1c9b5d882e9894f06d85201bfb63937707fea636`, đang đột biến `9ef5527b6295f055785a80a0525dbe9ea07fe546`, sau hoàn nguyên `1c9b5d882e9894f06d85201bfb63937707fea636`.
- [X] T101 [US6] Đột biến (US6): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheInvalidator.java`, bỏ `try/catch` trong `afterCommit`; test chạy trên container riêng của `RedisDownTest` (T046); chạy `.\mvnw -pl restaurant-service test -Dtest='RedisDownTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`RedisDownTest` 4 test, 2 trượt: `everyWriteSucceedsWhileRedisHangs`, `everyWriteSucceedsWhileRedisIsStopped`: thao tác ghi đầu tiên trả lỗi vì ngoại lệ thoát khỏi `afterCommit`). `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/cache/PublicCacheInvalidator.java`: trước `6da6ca35f50c7716addeed501f42360dda995540`, đang đột biến `79847a0d7275d5375ace3e2cda2e3beab9ac26f3`, sau hoàn nguyên `6da6ca35f50c7716addeed501f42360dda995540`. Sau cả ba lượt T099–T101 chạy lại `CacheInvalidationTest,CacheConcurrencyTest,RedisDownTest`: 37 test, 0 lỗi.
- [X] T102 [US6] **ĐIỂM DỪNG Phase 5**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**

---

## Phase 6: User Story 3 - Khách lọc quán theo loại hình (Priority: P2)

**Goal**: Lọc danh sách quán theo một `slug`; danh sách loại hình được đệm.

**Phụ thuộc**: Phase 3, Phase 2 (đệm); làm sau Phase 5 theo thứ tự của plan.

**Independent Test**: Chọn từng loại hình: kết quả đúng bằng tập quán đã duyệt có loại đó, kể cả loại phụ.

### Tests for User Story 3 (viết trước, thấy đỏ)

- [X] T103 [P] [US3] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicCuisineFilterTest.java` (Story 3 kịch bản 1–3, phần loại hình của Story 1 kịch bản 7): khớp loại chính hoặc phụ, mỗi quán đúng một lần, `totalElements` đúng; loại không có quán công khai thì rỗng; `cuisine=` rỗng như vắng; slug không tồn tại, sai định dạng, ngừng dùng (đặt `is_active = FALSE` rồi trả lại), gửi hai giá trị (`cuisine=a&cuisine=b`) thì `400` tại `cuisine`; giá trị có dấu phẩy là một giá trị không tồn tại; `cuisine` sai cùng `size=101` cho **một** phản hồi `400 VALIDATION_ERROR` có cả hai trường, thông điệp `size` là "Kích thước trang phải từ 1 đến 100"; `cuisine=%00` thì `400` tại `cuisine`; tên quán dài gần 150 ký tự trả đủ, không cắt; quán chưa duyệt không xuất hiện; thứ tự như danh sách
- [X] T104 [P] [US3] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/cuisine/CuisineTypeCacheTest.java` (Story 3 kịch bản 4, FR-019a): khóa `cuisine-types::all`, TTL trong khoảng (0, 24 giờ], phong bì `v = 1`; lần trúng giống từng byte lần trượt và đúng hình dạng của 004; bản hỏng bị xóa và đọc lại; không tạo khóa số thế hệ
- [X] T105 [US3] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/RedisDownTest.java` (Story 6 kịch bản 8): dùng container riêng của lớp theo T046; đọc làm ấm, **xóa khóa `cuisine-types::all`**, rồi Redis treo và dừng: `GET /cuisine-types` vẫn đúng, tối đa một lần chờ, không có khóa được nạp lại

### Implementation for User Story 3

- [X] T106 [US3] Thêm `cuisine` vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSearchParams.java` (D53) và tạo test đơn vị `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicSearchParamsTest.java` (rỗng = vắng; nhiều giá trị; gom lỗi; `cuisine` chứa U+0000 thì lỗi tại trường `cuisine` như slug không tồn tại và **không** gọi database, kiểm bằng mock hoặc đếm truy vấn theo cách test hiện có): đọc giá trị bằng `getParameterValues` để dấu phẩy không bị tách; giá trị chứa U+0000 coi là slug không tồn tại, kiểm **trước** khi gọi database; slug tra trong `cuisine_types` với `is_active`; lỗi tại trường `cuisine`
- [X] T107 [US3] Thêm điều kiện `EXISTS` loại hình (`data-model.md` mục 5.1) vào danh sách và câu đếm trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`; nối tham số ở `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantController.java`
- [X] T108 [US3] Sửa `restaurant-service/src/main/java/vn/giaodoan/restaurant/cuisine/CuisineTypeController.java`: đọc qua `PublicCache` khóa `cuisine-types::all`, TTL `cuisine-types-ttl`, kèm hàm kiểm trường bắt buộc cho `restaurant-service/src/main/java/vn/giaodoan/restaurant/cuisine/CuisineTypeResponse.java` (mọi trường `NOT NULL` theo `V1`); phản hồi không đổi so với 004
- [X] T109 [US3] Sửa **đúng một** test `anInactiveTypeDisappearsFromTheList` trong `restaurant-service/src/test/java/vn/giaodoan/restaurant/cuisine/CuisineTypesTest.java`: sau khi trả `is_active = TRUE`, xóa khóa `cuisine-types::all` trước lần đọc cuối. Lý do: test đổi bảng bằng SQL nên không đi qua đường làm mất hiệu lực nào, và bản đệm 24 giờ là hành vi đã chốt (C14a, spec Assumptions). Không đổi khẳng định nào; ghi vào báo cáo. Chạy `.\mvnw -pl restaurant-service test -Dtest='PublicCuisineFilterTest,CuisineTypeCacheTest,CuisineTypesTest,PublicSearchParamsTest,RedisDownTest'` xanh

### Kết thúc Phase 6

- [X] T110 [US3] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 6; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T111 [US3] Kiểm đột biến Phase 6: bảng "Kế hoạch kiểm đột biến" của `specs/006-khach-xem-quan/plan.md` **không có dòng** cho Phase này; ghi "không có" vào `specs/006-khach-xem-quan/tasks.md`, không tự thêm
  - Kết quả (2026-12-02): không có (bảng "Kế hoạch kiểm đột biến" của plan không có dòng cho Phase 6; không đột biến nào, không tự thêm).
- [X] T112 [US3] **ĐIỂM DỪNG Phase 6**: Phase này không có đột biến; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**
  - Kết quả bổ sung (2026-12-02, ngoài plan, theo yêu cầu của sinh viên; mỗi lượt sửa tay một chỗ, hoàn nguyên bằng sửa ngược, mã băm bằng nhau trước khi chạy lại): (1) `PublicRestaurantQuery.CUISINE_FILTER` thêm `AND rc.position = 1` (chỉ khớp loại chính): **đỏ** (`PublicCuisineFilterTest` 29 test, 3 trượt: `aPrimaryOrSecondaryTypeMatchesAndEachRestaurantAppearsOnce`, `theOrderIsTheSameAsTheUnfilteredList`, `theItemKeepsAllItsTypesNotOnlyTheFilteredOne`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, đang đột biến `9a1a6cb5b6267346616fc70b695b6b9d5cc03d5e`, sau hoàn nguyên `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, chạy lại xanh · (2) `PublicRestaurantQuery.ACTIVE_CUISINE` bỏ `AND is_active`: **đỏ** (`PublicCuisineFilterTest` 29 test, 1 trượt: `aTypeThatIsNoLongerInUseIsRejectedAndComesBackWhenReactivated`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, đang đột biến `e930121088078edf58022a7b461e0cbfa1a44dd4`, sau hoàn nguyên `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, chạy lại xanh · (3) `PublicRestaurantQuery.list` câu đếm không áp bộ lọc loại hình (câu lấy trang vẫn áp): **đỏ** (`PublicCuisineFilterTest` 29 test, 3 trượt: `aPrimaryOrSecondaryTypeMatchesAndEachRestaurantAppearsOnce`, `aTypeWithoutAnyPublicRestaurantGivesAnEmptyPageNotAnError`, `totalElementsAndPagesFollowTheFilter`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, đang đột biến `c88b56d70677c21757a76ac2dc3f6e4c72f156ab`, sau hoàn nguyên `ea71b5d176ebef05dcd71cbdcc7e8cceb5547ac9`, chạy lại xanh · (4) `PublicSearchParams.of` bỏ nhánh kiểm U+0000 (`indexOf('\0')`): **đỏ** (`PublicCuisineFilterTest` 1 trượt (`aNulCharacterIsAFieldErrorAtCuisine`) và `PublicSearchParamsTest` 1 trượt (`aNulCharacterIsAnErrorAtCuisineAndTheDatabaseIsNeverAsked`)); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSearchParams.java`: trước `a579a991fb6ac14feff2c4bca67356c37259f8c8`, đang đột biến `4dade8446524bdd609ea7e88f4eeab4c739018c8`, sau hoàn nguyên `a579a991fb6ac14feff2c4bca67356c37259f8c8`, chạy lại xanh

---

## Phase 7: User Story 4 - Khách tìm quán và món bằng từ khóa (Priority: P2)

**Goal**: `q` cho `GET /restaurants`, đường mới `GET /dishes`; không dấu, xếp theo độ khớp.

**Phụ thuộc**: Phase 6 (`GET /dishes` dùng lại lọc loại hình).

**Independent Test**: Món "Bún bò Huế": "bun bo", "BUN BO", "bún bò" đều ra; món chờ duyệt cùng tên không xuất hiện.

### Tests for User Story 4 (viết trước, thấy đỏ)

- [X] T113 [P] [US4] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/SearchKeywordTest.java` (đơn vị, D50): NFC; gộp mọi `\p{IsWhite_Space}+` (gồm NBSP, en space, tab) thành một dấu cách; cắt hai đầu; rỗng = vắng; đếm code point, biên 1, 2, 150, 151; bỏ U+0000 **trước** khi đếm (chỉ gồm U+0000 thành rỗng = vắng; 1 ký tự kèm U+0000 vẫn là 1; 2 và 150 ký tự kèm U+0000 hợp lệ; 151 ký tự kèm U+0000 vẫn lỗi); thoát `\`, `%`, `_`
- [X] T114 [P] [US4] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicSearchTest.java` (Story 4 kịch bản 1–5, 7, 8; SC-004): không dấu, có dấu, hoa, thường, NFD cho cùng tập; `đ` tìm bằng `d`; bậc khớp trùng khít, bắt đầu bằng, chứa; cùng bậc: quán theo thứ tự mặc định, món của quán mở trước rồi `id`; hai đường phân trang riêng; `GET /dishes` đúng trường `contracts/public-api.md` mục 3, món hết vẫn có; `bun hue` không khớp "Bún bò Huế"; `50%`, `a_b`, `x\y`, dấu nháy khớp đúng chữ; `％％` (toàn chiều rộng) **không** khớp tất cả; từ khóa hai dấu thanh tổ hợp (U+0301 U+0301) trả trang rỗng ở cả hai đường; `GET /dishes` thiếu `q` hoặc `q` rỗng thì `400` tại `q`; `GET /restaurants?q=` như không có từ khóa; `q=ph%00o` trả `200` cùng kết quả `q=pho`; `GET /restaurants?q=%00%00` như không có `q`; kết hợp `cuisine` ở cả hai đường; quán chưa món vẫn khớp theo tên quán; `405`, `HEAD`; không trường cấm; không tạo khóa Redis nào; **FR-001**: chụp ảnh dữ liệu trước và sau khi gọi bốn đường công khai P1–P4 (`GET /restaurants`, `GET /dishes`, `GET /restaurants/{id}`, `GET /restaurants/{id}/menu`) bằng `support/TableDump` (**không sửa** tệp này), hai ảnh phải bằng nhau; truy vấn riêng viết trong chính test này chụp thêm `dishes` và `menu_categories` (`SELECT * ... ORDER BY id`) trước và sau, cũng phải bằng nhau, không đưa truy vấn vào `TableDump` (`V1` không có bảng ảnh món riêng, ảnh là cột `dishes.image_url`)
- [X] T115 [P] [US4] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicVisibilityMatrixTest.java` ca tìm kiếm: quán, món không công khai có tên khớp từ khóa không xuất hiện ở danh sách quán, danh sách món, `totalElements`
- [X] T116 [P] [US4] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicSearchParamsTest.java`: `q` thiếu hoặc rỗng ở đường món, dài 1 và 151 (Story 4 kịch bản 6), `q=%00%00` ở đường món thì `400` tại `q`; lỗi `q` gom cùng lỗi `cuisine`, `page`, `size` vào **một** phản hồi `400 VALIDATION_ERROR` (thông điệp "Số trang phải từ 0 trở lên", "Kích thước trang phải từ 1 đến 100")
- [X] T117 [P] [US4] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicAnonymousIdentityTest.java` đường `GET /dishes`: header danh tính không đổi phản hồi

### Implementation for User Story 4

- [X] T118 [P] [US4] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java` theo D50: **bỏ mọi U+0000 trước tiên**, rồi NFC, gộp khoảng trắng, cắt hai đầu, rỗng = vắng, đếm code point; khóa so sánh **do database tính** bằng `SELECT fn_search_text(:q)` (không viết lại bỏ dấu ở Java); thoát `\`, `%`, `_` trên **khóa đã chuẩn hóa**; khóa rỗng hoặc toàn khoảng trắng thì trang rỗng, không chạy truy vấn
- [X] T119 [P] [US4] Tạo record `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishItem.java` (`id`, `name`, `price`, `available`, `restaurant` gồm `id`, `name`, `operatingStatus`, `deliveryFee`; D54)
- [X] T120 [US4] Thêm `q` vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSearchParams.java` (tùy chọn ở quán, bắt buộc ở món; 2–150 ký tự sau chuẩn hóa; lỗi tại `q`, gom chung)
- [X] T121 [US4] Thêm điều kiện `r.search_text LIKE :like` và thứ tự theo bậc khớp (`data-model.md` mục 5.1) vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`
- [X] T122 [US4] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishQuery.java` theo `data-model.md` mục 5.2 (điều kiện hiển thị viết hằng, lọc loại hình bằng `EXISTS`, câu đếm cùng điều kiện, không N+1)
- [X] T123 [US4] Tạo `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishController.java` (`GET /dishes`, không đụng `restaurant-service/src/main/java/vn/giaodoan/restaurant/menu/PublicDishImageController.java`) và nối `q` ở `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantController.java`. Chạy `.\mvnw -pl restaurant-service test -Dtest='SearchKeywordTest,PublicSearchTest,PublicSearchParamsTest,PublicVisibilityMatrixTest,PublicAnonymousIdentityTest'` xanh

### Kết thúc Phase 7

- [X] T124 [US4] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 7; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T125 [US4] Đột biến (US4): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java` (và nơi gọi), thoát ký tự `LIKE` **trước** `fn_search_text` thay vì sau; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicSearchTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`PublicSearchTest` 32 test, 1 trượt: `fullWidthPercentDoesNotMatchEverything`: `％％` khớp tất cả khi thoát trước `fn_search_text`). Hoàn nguyên rồi chạy lại xanh (32 test). `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java`: trước `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`, đang đột biến `4d641f4090749fd51ae6ff4fc4b5db768a3da289`, sau hoàn nguyên `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`.
- [X] T126 [US4] Đột biến (US4): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java` (và nơi gọi), bỏ chặn khóa rỗng sau chuẩn hóa; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicSearchTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): **đỏ** (`PublicSearchTest` 32 test, 2 trượt: `aKeywordThatIsEmptyAfterTheDatabaseNormalisedItGivesAnEmptyPage`, `theNumberOfSqlStatementsDoesNotGrowWithTheNumberOfResults`). Hoàn nguyên rồi chạy lại xanh (32 test). `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java`: trước `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`, đang đột biến `a7950ba5f90a9ab621c78f449bfb454c52b1ffc4`, sau hoàn nguyên `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`.
- [X] T127 [US4] **ĐIỂM DỪNG Phase 7**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**
  - Kết quả bổ sung (2026-12-02, ngoài plan, theo yêu cầu của sinh viên: xếp hạng khớp phải có test đỏ khi đảo thứ tự; mỗi lượt sửa tay một chỗ, hoàn nguyên bằng sửa ngược, mã băm bằng nhau trước khi chạy lại xanh): (R1) `PublicRestaurantQuery.RANK_ORDER` đảo bậc (trùng khít=2, chứa=0): **đỏ** (`PublicSearchTest` 32 test, 2 trượt: `anExactNameComesBeforeAPrefixWhichComesBeforeAContains`, `theRankComesBeforeOpenStatusAndRating`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `d9ff8b89da09b25ecfd7ed817276445c6efd35b0`, đang đột biến `5ae09a0529e893b2c0b0fd51cbe966ed4e2a1175`, sau hoàn nguyên `d9ff8b89da09b25ecfd7ed817276445c6efd35b0`, chạy lại xanh · (R2) `PublicDishQuery.ORDER_AND_PAGE` đảo bậc: **đỏ** (`PublicSearchTest` 32 test, 2 trượt: `anExactDishNameComesBeforeAPrefixWhichComesBeforeAContains`, `theRankComesBeforeOpenStatusAndRating`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishQuery.java`: trước `50ea09a0d65f89c49c823f73408997bb450606e4`, đang đột biến `f6b393794cdd7fb74b84b20e1bd9dfb6f9db8341`, sau hoàn nguyên `50ea09a0d65f89c49c823f73408997bb450606e4`; chạy lại xanh cùng toàn bộ test (T124).
  - Kết quả bổ sung 2 (2026-12-02, ngoài plan, theo yêu cầu của sinh viên vì T113–T117 chưa quan sát được bước đỏ riêng; mỗi lượt sửa tay một chỗ, hoàn nguyên bằng sửa ngược, mã băm bằng nhau trước khi chạy lại xanh): (1) `PublicSql.DISH_VISIBLE` bỏ `AND d.deleted_at IS NULL`: **đỏ** (`PublicVisibilityMatrixTest,PublicSearchTest` 41 test, 3 trượt: `searchShowsOnlyVisibleDishesAndCountsOnlyThem`, `searchingTheExactNameOfAHiddenDishFindsNothing`, `theMenuShowsOnlyApprovedNotDeletedDishesOfApprovedRestaurants`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java`: trước `74e231ae926009626db3180ecdbfb17cf05a6c4a`, đang đột biến `63330032211e07d5fe4029cf039673692b609fae`, sau hoàn nguyên `74e231ae926009626db3180ecdbfb17cf05a6c4a`, chạy lại xanh (41 test) · (2) `PublicRestaurantQuery.RANK_ORDER` bỏ nhánh `WHEN r.search_text LIKE :prefix THEN 1`: **đỏ** (`PublicSearchTest` 32 test, 1 trượt: `anExactNameComesBeforeAPrefixWhichComesBeforeAContains`); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java`: trước `d9ff8b89da09b25ecfd7ed817276445c6efd35b0`, đang đột biến `9552f424d4946fbad1eaee56cfdf7f0c24c0ad57`, sau hoàn nguyên `d9ff8b89da09b25ecfd7ed817276445c6efd35b0`, chạy lại xanh (32 test) · (3) `SearchKeyword.normalize` bỏ bước NFC: **đỏ** (`SearchKeywordTest,PublicSearchTest` 63 test, 1 trượt: `SearchKeywordTest.theKeywordIsComposedToNfc`; `PublicSearchTest` không đỏ vì `fn_search_text` cho NFD và NFC cùng kết quả, research 0.2); `git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/SearchKeyword.java`: trước `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`, đang đột biến `4661482334a4bba28d207c8fcc15bb720c720644`, sau hoàn nguyên `dbb3269a017f4d6ad2eb0fa871e5980c24a0922f`, chạy lại xanh (63 test).

---

## Phase 8: User Story 5 - Khách lọc theo khoảng giá và kết hợp bộ lọc (Priority: P2)

**Goal**: `minPrice`, `maxPrice` ở cả hai đường, kết hợp loại hình và từ khóa.

**Phụ thuộc**: Phase 7.

**Independent Test**: Chọn khoảng giá không từ khóa: mỗi quán có ít nhất một món hiển thị trong khoảng; thêm từ khóa và loại hình thì mọi điều kiện cùng đúng.

### Tests for User Story 5 (viết trước, thấy đỏ)

- [X] T128 [P] [US5] Tạo `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicPriceFilterTest.java` (Story 5 kịch bản 1–6, SC-005): giá bằng đúng đầu mút được tính ở cả hai đầu; một đầu; món hết được tính; chỉ món công khai được xét; quán chưa có món không khớp (Story 1 kịch bản 7); không từ khóa chỉ có đường quán, thứ tự mặc định; tổ hợp loại hình × khoảng giá × từ khóa đúng bằng tập tính độc lập trong test; không kết quả thì rỗng, tổng 0; `maxPrice=0`, `minPrice` 18 chữ số hợp lệ; phân trang và `totalElements` đúng khi một quán có nhiều món trong khoảng
- [X] T129 [P] [US5] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicSearchParamsTest.java`: chỉ chữ số, tối đa 18 chữ số, từ 0, rỗng = vắng; âm, thập phân, dấu cộng, chữ, 19 chữ số thì lỗi tại đúng trường; `maxPrice` nhỏ hơn `minPrice` thì lỗi tại `maxPrice`; gom mọi lỗi trong một phản hồi
- [X] T130 [P] [US5] Thêm vào `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/PublicVisibilityMatrixTest.java` ca lọc giá: món không công khai trong khoảng không làm quán khớp và không vào danh sách món

### Implementation for User Story 5

- [X] T131 [US5] Thêm `minPrice`, `maxPrice` vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSearchParams.java` (D53)
- [X] T132 [US5] Thêm điều kiện giá vào `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java` (`EXISTS` trên món công khai) và `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishQuery.java`: chỉ khi có lọc giá thì thêm mệnh đề và **luôn gắn cả hai đầu** `price >= :min AND price <= :max` (mặc định `0` và `Long.MAX_VALUE`), **không** dùng `:x IS NULL OR` (research 0.3)
- [X] T133 [US5] Nối hai tham số ở `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantController.java` và `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishController.java`. Chạy `.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest,PublicSearchParamsTest,PublicVisibilityMatrixTest,PublicSearchTest'` xanh

### Kết thúc Phase 8

- [X] T134 [US5] Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 8; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [X] T135 [US5] Đột biến (US5): trong `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicRestaurantQuery.java` và `PublicDishQuery.java`, đổi `>=`, `<=` thành `>`, `<`; chạy `.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest'`, test **phải đỏ**; hoàn nguyên, chạy lại cho xanh; ghi kết quả vào `specs/006-khach-xem-quan/tasks.md`
  - Kết quả (2026-12-02): điều kiện giá của cả hai đường nằm ở **một** hằng dùng chung `PublicSql.PRICE_RANGE` (quán dùng qua `RESTAURANT_PRICE_FILTER`, món nối thẳng), nên đột biến đặt ở `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java`, không ở hai tệp truy vấn. (M1) `>=`, `<=` thành `>`, `<`: **đỏ** (`PublicPriceFilterTest` 52 test, 12 trượt, gồm `aPriceEqualToEitherEndOfTheRangeIsInsideIt` ở đường quán và `aPriceEqualToEitherEndIsInsideTheRangeOnTheDishListToo` ở đường món); `git hash-object`: trước `a6fa770a07f208f729614f368f33302614fb2911`, đang đột biến `2bd3ea73de9f41122509f3b1021ffb5efb6d6a52`, sau hoàn nguyên `a6fa770a07f208f729614f368f33302614fb2911`, chạy lại xanh (52 test). (M2) chỉ `>=` thành `>`: **đỏ** (12 trượt, cùng hai ca đầu mút); trước `a6fa770a07f208f729614f368f33302614fb2911`, đang đột biến `c08b3d6c4c4aa8f57c22441e08356dc7bb04863c`, sau `a6fa770a07f208f729614f368f33302614fb2911`, chạy lại xanh. (M3) chỉ `<=` thành `<`: **đỏ** (11 trượt, cùng hai ca đầu mút); trước `a6fa770a07f208f729614f368f33302614fb2911`, đang đột biến `a96a779c6e3baa372b294a1a455e4d9ca1347b4b`, sau `a6fa770a07f208f729614f368f33302614fb2911`, chạy lại xanh. Đột biến bổ sung (ngoài task): (E1) bỏ `DISH_VISIBLE` khỏi `RESTAURANT_PRICE_FILTER`: **đỏ** (`PublicPriceFilterTest,PublicVisibilityMatrixTest` 63 test, 3 trượt: `everyCombinationOfCuisinePriceAndKeywordEqualsTheIndependentlyComputedSet`, `onlyPublicDishesAreConsidered`, `PublicVisibilityMatrixTest.aHiddenDishInsideThePriceRangeNeverMakesARestaurantMatchOrAppearsInTheDishList`); `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java`: trước `a6fa770a07f208f729614f368f33302614fb2911`, đang đột biến `9b1ace7382abba0e7692c7aa3c58e988a95239e5`, sau `a6fa770a07f208f729614f368f33302614fb2911`, chạy lại xanh (63 test). (E2) `PublicDishQuery` không gắn mệnh đề giá: **đỏ** (`PublicPriceFilterTest` 52 test, 8 trượt, gồm `aPriceEqualToEitherEndIsInsideTheRangeOnTheDishListToo`, `onlyPublicDishesAreConsidered`); `restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicDishQuery.java`: trước `f532b66d994ce62b4c61086ca3697254dfab05bd`, đang đột biến `00dd486ad3e5f4e2334f7ff125f1feeb6c1f67c9`, sau `f532b66d994ce62b4c61086ca3697254dfab05bd`, chạy lại xanh cùng toàn bộ test (T134).
- [X] T136 [US5] **ĐIỂM DỪNG Phase 8**: với **từng tệp bị đột biến** trong Phase, đối chiếu dòng "Kết quả": mã `git hash-object <tệp>` ghi **trước** khi đột biến bằng mã sau khi hoàn nguyên (đúng cả với tệp mới chưa được Git theo dõi), thiếu hoặc lệch mã thì chưa xong; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); **không sang Phase kế khi chưa được duyệt**

---

## Phase 9: Hoàn thiện: script dọn, smoke, tài liệu, hồi quy

**Phụ thuộc**: Phase 8.

### 9A. Script dọn dữ liệu thử (FR-027, D59)

- [ ] T137 Sửa `scripts/clean-test-data.ps1`: thêm tham số `-RedisContainer` (mặc định `food-delivery-redis-1`) và phần trợ giúp; chế độ xem thử in **số khóa** sẽ xóa; với `-Apply`, chạy bước xóa khóa **ngay sau hai giao dịch xóa thành công, trước khi xóa tệp**, **và cả khi không có gì để xóa** (sửa nhánh thoát sớm "Không có gì để xóa"); `redis-cli --scan --pattern` cho `restaurant:detail::*`, `restaurant:menu::*`, `cuisine-types::all`, lọc lại tên khóa bằng biểu thức chính quy, rồi `redis-cli DEL` truyền khóa **bằng đối số** (không qua stdin: BOM và `\r`); không `FLUSHDB`, không xóa `restaurant:gen::*`; không nối được Redis thì cảnh báo vàng, mã thoát không đổi; PowerShell 5.1: không bọc `@(...)` quanh `List[object]`
- [ ] T138 Kiểm `scripts/clean-test-data.ps1` ở chế độ xem thử (không ghi gì), rồi **hỏi sinh viên** trước khi chạy `-Apply`: đặt sẵn khóa `restaurant:*` thử, `auth:*` thử, một khóa `request_rate_limiter.*` thử và một khóa `restaurant:gen::*`; sau khi chạy chỉ khóa chi tiết, thực đơn, loại hình bị xóa, khẳng định script **không** xóa `auth:*`, `request_rate_limiter.*`, `restaurant:gen::*`; quán thử đã dọn trả `404` (Story 6 kịch bản 12). Ca Redis không nối được: chạy với `-RedisContainer` sai tên, thấy cảnh báo và mã thoát như cũ. Kết quả kiểm tay (ngày, lệnh đã dùng, kết quả) lưu ở `specs/006-khach-xem-quan/ket-qua-smoke.md` (SC-007); tệp do T145 tạo, nên giữ kết quả trong báo cáo và thêm vào tệp ở T145

### 9B. Smoke (`scripts/smoke-006.ps1`, D57, D58)

- [ ] T139 Tạo `scripts/smoke-006.ps1` phần khung theo mẫu `scripts/smoke-005.ps1`: tham số `-Gateway`, `-MarkdownOut`, `-AdminPassword` (như 005, mặc định từ `SMOKE_ADMIN_PASSWORD`), `-IncludeRedisDown` (mặc định tắt), `-ServiceUrl` (mặc định `http://localhost:8084`); kiểm điều kiện; mã thoát 0, 1, 2; `curl.exe`, giãn 130 ms; JSON gửi bằng tệp UTF-8 không BOM; từ khóa dùng `[uri]::EscapeDataString`; hàm trả `return ,$mảng` thì nơi gọi không bọc thêm; không đẩy dữ liệu qua stdin vào container
- [ ] T140 Thêm vào `scripts/smoke-006.ps1` khối Nền và Đọc: Story 1–5 trên dữ liệu mẫu theo `quickstart.md` mục 3 (so theo **tên quán mẫu**, không theo tổng), duyệt mọi trang, ảnh món công khai, quét trường cấm, quán chờ duyệt không lộ
- [ ] T141 Thêm vào `scripts/smoke-006.ps1` khối Ghi: tạo chủ quán và quán thử riêng (email khớp `smoke*@example.com` để `clean-test-data.ps1` dọn được), đủ **17 thao tác W01–W17** của `data-model.md` mục 4, mỗi thao tác: nạp đệm, ghi qua Gateway, đọc lại ngay, kiểm
- [ ] T142 Thêm vào `scripts/smoke-006.ps1` khối Đệm và Bảo mật (`quickstart.md` mục 4): khóa và TTL, ghi bản hỏng bằng `redis-cli SET` rồi đọc, "không tìm thấy" không tạo khóa; token sai, header giả, `/restaurants/me` không công khai, mã không phải số (`401`), `POST` thì `405`, header giới hạn tần suất
- [ ] T143 Thêm vào `scripts/smoke-006.ps1` khối Hiệu năng (SC-002, D57): năm loại lượt xem (danh sách, lọc, tìm món, chi tiết, thực đơn), mỗi loại một lượt làm nóng rồi 20 lượt đo `time_total` của `curl.exe` qua Gateway; chi tiết và thực đơn đo hai nhóm trúng đệm và trượt đệm (xóa khóa trước mỗi lượt); đạt khi **giá trị lớn nhất** dưới 1,0 giây; in trung vị và lớn nhất
- [ ] T144 Thêm vào `scripts/smoke-006.ps1` khối Redis dừng (chỉ khi `-IncludeRedisDown`): `docker compose stop redis`, đọc qua Gateway, ghi gọi thẳng `-ServiceUrl` kèm header danh tính (chế độ không gọi thẳng được thì ghi "không kiểm được"), kiểm đường cần đăng nhập qua Gateway trả `503`; `finally` bật lại Redis và chờ healthy
- [ ] T145 Chạy `scripts/smoke-006.ps1` ở **máy host** (`api-gateway`, `identity-service`, `restaurant-service` chạy từ máy host), `-MarkdownOut specs/006-khach-xem-quan/ket-qua-smoke.md`; **hỏi sinh viên** trước lượt có `-IncludeRedisDown`. Sau lượt chạy cuối, thêm tay vào tệp phần kết quả kiểm tay của T138 (ngày, lệnh, kết quả), theo tiền lệ `specs/005-thuc-don/ket-qua-smoke.md`; chạy lại `-MarkdownOut` ghi đè cả tệp nên phải thêm lại. Ca trượt do mã thì dừng, báo và đề xuất task sửa, không tự đổi hành vi
- [ ] T146 Chạy `scripts/smoke-006.ps1` ở **chế độ Docker** (`docker compose --profile gateway up -d --build`), `-MarkdownOut specs/006-khach-xem-quan/ket-qua-smoke-docker.md`; **hỏi sinh viên** trước ca dừng Redis; ghi thời gian và hành vi đọc khi container `redis` dừng (chưa đo ở bước plan) và kiểm container `restaurant-service` vẫn `healthy`
- [ ] T147 Chạy tay các bước của `specs/006-khach-xem-quan/quickstart.md` mục 3 và 5; chỗ nào lệch thực tế thì sửa `quickstart.md`. Kết quả các bước kiểm tay (ngày, lệnh đã dùng, kết quả) được thêm vào `specs/006-khach-xem-quan/ket-qua-smoke.md` sau lượt chạy cuối của T145, theo cùng cách T138 và T145. Sau đó **hỏi sinh viên** trước khi dọn dữ liệu thử của smoke bằng `scripts/clean-test-data.ps1 -Apply`

### 9C. Tài liệu

- [ ] T148 [P] Thêm đoạn "**Bổ sung ở tính năng 006**" vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md` theo `specs/006-khach-xem-quan/contracts/gateway-delta.md` mục 3: mục 2 thêm bốn đường công khai, mã không phải số và chưa đăng nhập nhận `401`, luật vai trò không đổi, **cảnh báo**: `app.gateway.public-paths` khớp **mọi phương thức**, đường ghi (`POST`, `PUT`, `PATCH`, `DELETE`) có đường dẫn trùng một mẫu công khai sẽ thành công khai, không cần token; mục 5: không route mới, bốn đường chịu giới hạn tần suất chung theo địa chỉ
- [ ] T149 [P] Thêm mục 9 "Tính năng 006 (restaurant-service)" vào `docs/phien-ban-cong-nghe.md` theo mẫu mục 8, **bắt buộc chạy lại** `.\mvnw -pl restaurant-service dependency:tree` ở task này và lấy phiên bản từ đầu ra đó (không dùng đầu ra hay tệp trong thư mục tạm của T003), ghi nguồn tài liệu chính thức ở `research.md` mục 0.1
- [ ] T150 [P] Cập nhật QĐ9 trong `docs/quyet-dinh-con-treo.md`: giờ mở cửa **để sau** (không làm ở 006, chốt 2026-12-01); ảnh quán (logo, ảnh bìa) và mô tả quán làm ở một **tính năng riêng** nhỏ sau 006 và trước giao diện khách 007, chưa đặt số, cần thêm trường báo quán có ảnh; ghi rõ đã chốt hướng, chưa chốt chi tiết; chỉnh các dòng tóm tắt "còn mở" cho khớp, không tự chốt thêm điểm nào
- [ ] T151 Thêm mục 16 "Tính năng 006-khach-xem-quan" vào `docs/tien-do-thiet-ke-csdl.md` theo mẫu mục 13 và 14: **16.1 Đã làm** (gồm số test từng module, kết quả smoke hai chế độ, số đo SC-002), **16.2 Quyết định mới** (D37–D61, D46 chọn B, các điểm spec chính), **16.3 "Hạn chế đã biết"**, **16.4 Việc kế tiếp**. Mục 16.3 phải có: (a) lỗi sẵn có của 004, 005: tên nhiều ký tự bị `unaccent` kéo dài làm vượt `search_text VARCHAR(255)`, thao tác ghi tên quán, tên món lỗi (đo bằng SQL, mã HTTP qua API chưa thử); 006 không sửa; (b) ngoại lệ D46 của FR-022: service khởi động lúc Redis treo thì lượt đọc đồng thời chờ nối tiếp (đo 8 lượt: tới 4,8 giây); (c) Redis dừng thì đường cần đăng nhập qua Gateway trả `503`, đường công khai không giới hạn tần suất; (d) xóa đệm lỗi thì bản cũ còn tới 10 phút, thao tác không đổi gì không làm mới (D43); (e) từ khóa 2 ký tự không lợi từ chỉ mục trigram (D52); tên có khoảng trắng thừa không khớp (D51); (f) mỗi ảnh món một truy vấn; phân trang theo vị trí có thể sót, lặp; loại hình đổi bằng migration cũ tới 24 giờ; (g) hạn chế mới phát hiện khi làm. Không đặt lỗi ở (a) vào mục 1.2
- [ ] T152 [P] Cập nhật `README.md`: thêm `006-khach-xem-quan` vào dòng tính năng đã làm; nhắc `restaurant-service` dùng Redis (`REDIS_HOST`, `REDIS_PORT` khi chạy từ máy host) và lệnh `.\scripts\smoke-006.ps1`; `clean-test-data.ps1` xóa thêm khóa đệm. Chỉ sửa chỗ liên quan


### Kết thúc Phase 9

- [ ] T153 Chạy toàn bộ test mọi module tại gốc kho mã bằng `.\mvnw test` (cấu hình `pom.xml`) cuối Phase 9; ghi số test từng module vào bảng "Số test theo Phase" trong `specs/006-khach-xem-quan/tasks.md`: `restaurant-service` ≥ 1570, `api-gateway` ≥ 300, `identity-service` ≥ 174, `discovery-server` ≥ 2, không số nào nhỏ hơn Phase trước, 0 lỗi, không thêm test bị bỏ qua
- [ ] T154 Kiểm đột biến Phase 9: bảng "Kế hoạch kiểm đột biến" của `specs/006-khach-xem-quan/plan.md` **không có dòng** cho Phase này; ghi "không có" vào `specs/006-khach-xem-quan/tasks.md`, không tự thêm
- [ ] T155 Rà soát cuối theo `git status` và `git diff --stat`: không đổi `database/restaurant-service/`, `identity-service/`, `frontend/`, mã Java trong `api-gateway/src/main/`; không có `V4`; mọi dòng "Kết quả" đột biến có mã băm trước và sau bằng nhau; không bí mật mới; test cũ chỉ đổi ở ba chỗ: `support/RestaurantIntegrationTest.java`, `cuisine/CuisineTypesTest.java` và `api-gateway/src/test/java/vn/giaodoan/gateway/security/RestaurantRoutesTest.java` (một giá trị `@ValueSource` và một dòng Javadoc: `@ValueSource` của `aPathWithoutARuleOnlyNeedsLogin`, `"/restaurants/42"` thành `"/restaurants/42/orders"`, và câu Javadoc của lớp nhắc đường đó); `.claude/settings.json`, `docs/dac-ta-use-case-chi-tiet-p4.md`, `p5.md` không được `git add`
- [ ] T156 **ĐIỂM DỪNG Phase 9**: Phase này không có đột biến; cập nhật ô đánh dấu trong `specs/006-khach-xem-quan/tasks.md`; báo cáo cho sinh viên (số test từng module, bảng đột biến, tệp đã đổi, chỗ lệch plan); báo cáo cuối, đề nghị chạy `/speckit-converge`

---

## Số test theo Phase

| Mốc | restaurant-service | api-gateway | identity-service | discovery-server |
|-----|--------------------|-------------|------------------|------------------|
| Sau 005 | 1570 | 300 | 174 | 2 |
| Đo nền T001 (2026-12-01, 0 lỗi, 0 bỏ qua) | 1570 | 300 | 174 | 2 |
| Phase 1 | 1576 | 300 | 174 | 2 |
| Phase 2 | 1611 | 358 | 174 | 2 |
| Phase 3 | 1653 | 358 | 174 | 2 |
| Phase 4 | 1746 | 358 | 174 | 2 |
| Phase 5 | 1774 | 358 | 174 | 2 |
| Phase 6 | 1837 | 358 | 174 | 2 |
| Phase 7 | 1919 | 358 | 174 | 2 |
| Phase 8 | 1982 | 358 | 174 | 2 |
| Phase 9 | | | | |

---

## Dependencies & Execution Order

### Thứ tự Phase

Phase 1 → 2 → 3 (US1) → 4 (US2) → 5 (US6) → 6 (US3) → 7 (US4) → 8 (US5) → 9. Có 8 điểm dừng chờ duyệt: cuối Phase 2 (gộp Phase 1 và 2; từ Phase 1 sang Phase 2 không dừng) và cuối mỗi Phase 3 đến 9.

- US1 chỉ cần nền.
- US2 cần US1 (chung controller và query).
- US6 cần US2; **phải xong ngay sau US2** để đệm không tồn tại mà không bị xóa.
- US3 cần US1 và lớp đệm; US4 cần US3 (lọc loại hình ở đường món); US5 cần US4.
- Phase 9 cần mọi story.

### Phụ thuộc giữa tệp (không [P] khi cùng tệp)

- `PublicRestaurantQuery.java`, `PublicRestaurantController.java`, `PublicSearchParams.java`: sửa ở US1 đến US5, làm tuần tự.
- `CacheInvalidationTest.java`: mọi task W nối tiếp nhau.
- `DishWriter.java` (W01–W06), `MerchantMenuCategoryService.java` (W07–W10), `MerchantRestaurantService.java` (W11–W12), `AdminReviewService.java` (W16–W17): nối tiếp trong từng tệp.
- `RedisDownTest.java`: US2, US6, US3. `CacheConcurrencyTest.java`: US2, US6. `PublicVisibilityMatrixTest.java`: US1, US2, US4, US5.
- `scripts/smoke-006.ps1`: các task 9B nối tiếp.

## Parallel Example

```text
Phase 2: nhóm Gateway (hai test ở api-gateway) song song với nhóm lớp đệm (PublicCacheKeys, CacheEnvelope, CacheScripts).
Phase 3: PublicResponseAssertions, PublicRestaurantListTest, PublicVisibilityMatrixTest, PublicAnonymousIdentityTest.
Phase 4: sáu tệp test; rồi hai record PublicRestaurantDetail và PublicMenu.
Phase 7: SearchKeywordTest, PublicSearchTest; rồi SearchKeyword và PublicDishItem.
Phase 9: gateway-http.md, phien-ban-cong-nghe.md, quyet-dinh-con-treo.md.
```

## Implementation Strategy

- **MVP**: Phase 1, 2, 3 (US1): danh sách quán công khai qua Gateway, chưa có đệm.
- **Lát cắt dùng được tiếp theo**: US2 **cùng** US6 (chi tiết, thực đơn có đệm và đệm được xóa đúng).
- Rồi US3, US4, US5, mỗi story một lần duyệt.
- Dừng khi: test đỏ không rõ nguyên nhân, số test giảm, đột biến không làm đỏ mà không bổ sung được test, hoặc cần đổi quy tắc của 004, 005 hay spec. Khi đó hỏi sinh viên.

## Notes

- Không viết mã ngoài danh sách task. Phát hiện việc thiếu thì dùng `/speckit-converge` hoặc hỏi, không tự thêm.
- Số dòng trong các task W là vị trí ngày 2026-12-01; lệch sau khi sửa thì tìm theo tên phương thức.
