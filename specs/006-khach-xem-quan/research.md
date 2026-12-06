# Research: Khách xem quán (006)

Ngày: 2026-12-01. Nhánh `006-khach-xem-quan`. Spec: [spec.md](spec.md) (đã làm rõ C1–C21).

Mục 0 là kết quả **kiểm thật** trong repo và đo trên container tạm (đã xóa sau khi đo; container và dữ liệu của môi trường dev chỉ được đọc). Mục 1 là các quyết định **sinh viên đã duyệt ngày 2026-12-01** (theo đề xuất, trừ D46); đánh số tiếp từ 005 (D19–D36).

## 0. Đối chiếu với mã thật và đo thử

### 0.1. Thư viện Redis và Testcontainers

| Điểm kiểm | Kết quả | Nguồn |
|-----------|---------|-------|
| `restaurant-service/pom.xml` | Không có Redis; chú thích dòng 49–50 ghi "Không có Redis" (phải sửa) | đọc tệp |
| Phiên bản do Spring Boot 4.1.2 quản lý | `lettuce.version` 7.5.2.RELEASE, `spring-data-bom` 2026.0.2 (Spring Data Redis 4.1.2), `testcontainers.version` 2.0.5 | `spring-boot-dependencies-4.1.2.pom` trong kho Maven của máy |
| Đã dùng trong repo | `identity-service` khai `spring-boot-starter-data-redis` (+ `-test`); `docs/phien-ban-cong-nghe.md` mục 5 ghi Lettuce 7.5.2, Spring Data Redis 4.1.2, Testcontainers 2.0.5 | `identity-service/pom.xml`, tài liệu |
| Starter và máy khách mặc định | "There is a `spring-boot-starter-data-redis` starter ... By default, it uses Lettuce" | https://docs.spring.io/spring-boot/reference/data/nosql.html |
| Dòng `lettuce-core 7.5.2.RELEASE` trong tài liệu nhánh 4.1 | Có (trang hiện mô tả 4.1.3) | https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html |
| Redis cho Testcontainers | `GenericContainer` image Redis, mở cổng 6379; không cần module riêng | https://java.testcontainers.org/features/creating_container/ ; repo đã làm vậy ở `api-gateway/.../support/RedisTestSupport.java` (image `redis:8`) |
| Hành vi mặc định của Lettuce khi mất kết nối | `disconnectedBehavior=DEFAULT`: nhận lệnh vào hàng đợi khi tự kết nối lại đang bật; có tùy chọn `REJECT_COMMANDS` | https://redis.github.io/lettuce/advanced-usage/client-options/ |
| Tên thuộc tính | `spring.data.redis.timeout`, `spring.data.redis.connect-timeout`, `spring.data.redis.repositories.enabled`, `management.health.redis.enabled` (mặc định `true`) | `spring-configuration-metadata.json` trong `spring-boot-data-redis-4.1.2.jar` |
| Cách Boot dựng client | Đặt `connectTimeout`, bật `TimeoutOptions`; mở rộng bằng bean `LettuceClientOptionsBuilderCustomizer` | `javap` lớp `LettuceConnectionConfiguration` (4.1.2) |

Tài liệu Spring "current" đang mô tả 4.2.0; phiên bản áp dụng cho dự án lấy từ BOM 4.1.2 trong kho Maven, không lấy từ trang đó.

### 0.2. Chuẩn hóa tìm kiếm (đo trên `postgres:16` = 16.15, `en_US.utf8`, chạy `V1`, `V2`, `V3` thật)

`fn_search_text(p) = lower(unaccent(coalesce(p, '')))`; trigger `trg_fill_search_text` điền `search_text := fn_search_text(NEW.name)` khi `INSERT` hoặc `UPDATE OF name`.

| Đầu vào | Kết quả | Ý nghĩa cho thiết kế |
|---------|---------|---------------------|
| `Bún Bò Huế`, `Đậu đỏ` | `bun bo hue`, `dau do` | Chữ `đ`, `Đ` thành `d` |
| 134 chữ cái tiếng Việt có dấu, dạng NFC và NFD | 134/134 ra đúng một chữ a–z; NFD cho **cùng kết quả** NFC | Không cần chuẩn hóa dấu ở Java |
| `％`, `＿`, `＼`, `＇` (ký tự toàn chiều rộng) | thành `%`, `_`, `\`, `'` | **Phải thoát ký tự `LIKE` SAU khi chuẩn hóa**; thoát trước thì `％` thành ký tự đại diện |
| `½ © ß æ № …` | `1/2 (c) ss ae no ...` | `unaccent` đổi độ dài chuỗi; không tự viết lại ở Java |
| Hai dấu thanh tổ hợp đứng một mình (U+0301 U+0301) | chuỗi **rỗng** | Mẫu `%%` khớp tất cả: **phải chặn khóa rỗng sau chuẩn hóa** |
| NBSP, en space | giữ hoặc thành khoảng trắng | Java phải coi là khoảng trắng khi gộp (`\p{IsWhite_Space}`) |
| Soft hyphen ×2 | `--` | Không rỗng, chỉ khớp tên có `--` |
| Tên có hai khoảng trắng, tab, xuống dòng | **giữ nguyên** trong `search_text` | Từ khóa đã gộp khoảng trắng không khớp tên như vậy (D51) |
| Từ khóa `50%`, `a_b`, `x\y` sau khi thoát | khớp đúng chuỗi chữ | Cách thoát `\`, `%`, `_` hoạt động |
| Tên 100 ký tự `…` | **Lỗi ghi**: `value too long for type character varying(255)` trong trigger | Lỗi **có sẵn từ 004/005**, ngoài phạm vi 006 (việc tồn đọng riêng, xem plan mục "Việc tài liệu") |

**Dữ liệu dev hiện có** (chỉ đọc): 12 quán (11 `APPROVED`), 116 món (100 công khai); 0 tên có khoảng trắng đôi hoặc ký tự điều khiển; 0 tên ở dạng không phải NFC.

### 0.3. Chỉ mục (2 000 quán, 100 000 món tổng hợp; `plan_cache_mode=force_generic_plan`)

| Truy vấn | Kế hoạch | Thời gian |
|----------|----------|-----------|
| Từ khóa **2 ký tự** (`gà`) | `idx_dishes_search_trgm` được chọn nhưng quét **cả 100 000** dòng chỉ mục rồi kiểm lại, loại 89 997 | 88–122 ms |
| Từ khóa 2 ký tự không có kết quả (`zz`) | như trên | 131 ms |
| Từ khóa 3 ký tự (`xôi`) | trigram lọc còn 9 996 | 18 ms |
| Từ khóa 6 ký tự (`bun bo`) | trigram | 14 ms |
| Từ khóa chọn lọc | trigram | 0,1 ms |
| Giá dạng `($1 IS NULL OR price >= $1)` | **Seq Scan** | 38 ms |
| Giá luôn gắn hai đầu `price >= $1 AND price <= $2` | `idx_dishes_price` | 3,8 ms (khoảng hẹp) |
| Danh sách quán lọc giá bằng `EXISTS` | `idx_dishes_price` | 5,3 ms |
| Tên quán 2 ký tự (2 000 quán) | Seq Scan | 3,9 ms |

Kết luận: **chỉ mục trigram không giúp từ khóa 2 ký tự** (mẫu `%xy%` không rút được trigram nào); từ 3 ký tự trở lên thì giúp. Ở 100 000 món, trường hợp xấu nhất khoảng 0,13 giây, dưới ngưỡng 1 giây. Chưa đo kế hoạch truy vấn trên dữ liệu mẫu (116 món); SC-002 đo ở smoke. `idx_dishes_price` chỉ được dùng khi điều kiện giá không có `OR ... IS NULL`. Chỉ mục có điều kiện chỉ được dùng khi `approval_status = 'APPROVED'` viết **hằng** trong SQL.

### 0.4. Script Lua và Lettuce (đo trên `redis:8`, Spring Data Redis 4.1.2 + Lettuce 7.5.2, thời hạn 500 ms, `TimeoutOptions` bật)

Script đã thử: `INCR gen` rồi `DEL` dữ liệu (một script); "chỉ `SET` khi `GET gen` (vắng = `0`) bằng giá trị đã đọc" (một script). Kết quả: nạp với số thế hệ cũ trả 0 và không ghi; nạp đúng số ghi kèm thời gian sống; sau khi Redis khởi động lại (mất bộ đệm script) script vẫn chạy.

| Tình huống | `DEFAULT` | `REJECT_COMMANDS` |
|------------|-----------|-------------------|
| Redis treo (`docker pause`), đã từng kết nối, 8 lượt đồng thời | mỗi lượt 512–531 ms | mỗi lượt 501–519 ms |
| Redis dừng sau khi đã kết nối | mỗi lệnh **505–511 ms** | **0 ms**, lỗi ngay |
| Lệnh phát lúc dừng, sau khi bật lại | không được chạy lại | không được chạy |
| Lệnh phát lúc **treo**, sau khi hết treo | **vẫn được áp dụng muộn** | vẫn được áp dụng muộn |
| Redis dừng, chưa từng kết nối | lỗi 1 146 ms rồi 12 ms (một lần đo, có phần khởi tạo JVM) | 49 ms rồi 5 ms |
| Redis treo, **chưa từng kết nối**, 8 lượt đồng thời | **xếp hàng**: 1,2 s, 1,8 s, ... **5,4 s** | **xếp hàng**: 0,6 s, 1,2 s, ... 4,8 s |

Hệ quả: (a) lệnh quá hạn có thể vẫn chạy sau, vì vậy việc nạp đệm phải là script kiểm số thế hệ (nạp muộn bị chặn đúng); (b) khi **chưa từng kết nối được**, kết nối dùng chung của Spring Data được tạo dưới khóa nên các lượt đồng thời chờ nối tiếp, vượt mức "một lượt đọc chỉ chịu một lần chờ" của FR-022; đã chấp nhận thành ngoại lệ đã biết (D46).

Chưa đo: Redis dừng trong mạng Docker Compose (phân giải tên `redis` khi container dừng); smoke Docker ghi lại.

### 0.5. Kiểm sức khỏe và Eureka

- `spring-boot-starter-data-redis` cùng actuator tự thêm kiểm sức khỏe Redis: Redis dừng thì `/actuator/health` (cổng 8085, healthcheck của Compose) thành `DOWN` (D47).
- Eureka: `EurekaHealthCheckHandlerConfiguration` có `@ConditionalOnProperty("eureka.client.healthcheck.enabled", matchIfMissing=false)` (đọc bytecode `spring-cloud-netflix-eureka-client` 5.0.3), tức **tắt mặc định**; repo không bật. Siêu dữ liệu cấu hình ghi mặc định `true` là không khớp bytecode. Trạng thái Redis không làm Eureka đánh dấu service `DOWN`.

### 0.6. api-gateway (đọc cấu hình thật)

| Điểm | Hiện trạng |
|------|-----------|
| `app.gateway.public-paths` | `application.yml`: 2 đường VNPay, 4 đường identity, `/api/restaurant-service/cuisine-types`, `/api/restaurant-service/dishes/{dishId:[0-9]+}/image`. `application-test.yml` **thay cả danh sách** (các đường trên cộng `/api/public-limited/**`) |
| Cách khớp | `PublicPathsSecurityConfig` dùng `ServerWebExchangeMatchers.pathMatchers` (`PathPattern`), mọi phương thức, `permitAll`, không đọc `Authorization`. Biểu thức `{x:[0-9]+}` đã được `DishRoutesTest` của 005 xác nhận |
| `role-rules` | `/restaurants/me`, `/restaurants/me/**` → `MERCHANT`; `/admin/**` → `ADMIN`. Chuỗi công khai có thứ tự cao hơn chuỗi mặc định, nên mẫu công khai **không được** khớp `me` |
| Giới hạn tần suất | Route chung `restaurant-service` có `RequestSize` 1MB và `RequestRateLimiter` 10/20, khóa `PrincipalOrIpKeyResolver`. Đường công khai không có danh tính nên khóa theo địa chỉ (`ip:`) kể cả khi người gọi đã đăng nhập |
| Route mới cần? | Không: bốn đường đọc rơi vào route chung |
| Test hiện có dùng bốn đường sắp công khai làm "đường cần đăng nhập" | Có một chỗ: `api-gateway/src/test/java/vn/giaodoan/gateway/security/RestaurantRoutesTest.java:226` (`aPathWithoutARuleOnlyNeedsLogin`) dùng `/restaurants/42`; phát hiện khi chạy test ở T025 (lần tìm trước ghi nhầm là không có), đổi thành `/restaurants/42/orders` (sinh viên duyệt, 2026-12-01). `scripts/`, `frontend/src`: không thấy |
| Redis dừng (hành vi 001) | Đường cần đăng nhập trả **503**; đường công khai vẫn chạy, chậm thêm khoảng 0,5 giây, không giới hạn tần suất (`docs/tien-do-thiet-ke-csdl.md` mục 10, `specs/001-nen-tang-he-thong/doi-chieu.md`) |

Hệ quả cho spec: **thao tác ghi của chủ quán và Admin không đi qua được Gateway khi Redis dừng** (503 ở Gateway). Story 6 kịch bản 9 và vế "ghi vẫn thành công" của SC-008 chỉ kiểm được ở mức service (test tự động và gọi thẳng cổng 8084 ở chế độ máy host). Spec đã ghi rõ (sửa tay 2026-12-01).

### 0.7. Hạ tầng và script

- Redis đã có trong `docker-compose.yml` (`redis:8`, `appendonly yes`, `127.0.0.1:6380`, healthcheck `redis-cli ping`, volume `redisdata`; `maxmemory-policy noeviction`). Service `restaurant-service` trong Compose **chưa có** `REDIS_HOST`, `REDIS_PORT`, `depends_on: redis`. `.env.example` đã có `REDIS_HOST=localhost`, `REDIS_PORT=6380`.
- Redis dùng chung với `auth:*` (identity, gateway) và `request_rate_limiter.*`; hiện không có khóa `restaurant:*`.
- `scripts/clean-test-data.ps1`: xóa trong một giao dịch mỗi database qua `docker exec ... psql`, xóa tệp, không đụng Redis; có `-PgContainer`, không có tham số cho container Redis.
- `scripts/smoke-005.ps1`: gọi `curl.exe`, giãn 130 ms giữa các lời gọi, đọc database bằng `docker compose exec -T postgres psql`, ghi "không kiểm được" khi chế độ không cho phép kiểm.

### 0.8. Điểm ghi trong mã

- Mọi thao tác ghi của FR-020 nằm trong giao dịch `@Transactional` (vị trí ở [data-model.md](data-model.md) mục 4). `open-in-view: false`.
- `DishWriter` đã dùng `TransactionSynchronization.afterCommit` để xóa ảnh cũ: cùng mẫu cho việc làm mất hiệu lực đệm.
- Test tích hợp dùng chung lớp `RestaurantIntegrationTest` (container PostgreSQL tĩnh, xóa dữ liệu trước mỗi test); còn `ManagementEndpointTest` có `@SpringBootTest` riêng. Cả hai phải nối Redis Testcontainers, nếu không test sẽ nối Redis dev ở `localhost:6380`.
- `InputNormalizer` chỉ `strip()` tên quán và tên món; không NFC, không gộp khoảng trắng trong.
- `RestaurantViewMapper` đã có `CuisineView(id, name, slug, icon, position)`: dùng lại.

## 1. Quyết định

Bảng tóm tắt và trạng thái duyệt ở [plan.md](plan.md) mục "Quyết định". Dưới đây là lý do.

### D37. Thư viện
**Chọn**: `spring-boot-starter-data-redis` (phiên bản theo BOM); test dùng `GenericContainer("redis:8")` của Testcontainers core đã có trong cây. **Loại**: `spring-boot-starter-data-redis-test` (không dùng lát test); `com.redis:testcontainers-redis` (bên thứ ba, ngoài BOM).

### D38. Truy cập Redis
**Chọn**: `StringRedisTemplate`, hai script Lua, JSON bằng `JsonMapper` (Jackson 3). **Loại**: `@Cacheable`/`CacheManager` (không làm được kiểm số thế hệ, khó điều khiển "bỏ qua nạp lại sau lỗi"); serializer theo kiểu của `RedisTemplate` (khó nhận ra bản hỏng).

### D39. Dạng giá trị đệm và khóa
**Chọn**: phong bì `{"v":1,"data":...}`. Coi là **hỏng** khi không đọc được JSON, `v` khác 1, hoặc thiếu trường bắt buộc. Mã quán trong khóa là số đã phân tích (`007` → `7`). **Lý do**: JSON hợp lệ nhưng sai hình (ví dụ `{}`) nếu đọc thẳng sẽ ra phản hồi rỗng trường. Tính năng sau thêm trường thì tăng `v`. **Loại**: JSON trần.

### D40. Tên cấu hình và giá trị
**Chọn**: `app.public-cache.restaurant-ttl: 10m` (chi tiết và thực đơn), `app.public-cache.cuisine-types-ttl: 24h`; `spring.data.redis.timeout: 500ms` và `connect-timeout: 500ms` (áp cho cả đọc và ghi); `spring.data.redis.repositories.enabled: false` (tránh quét kho Redis cạnh JPA); host, cổng như identity-service. TTL phải dương, sai thì không khởi động. Compose: thêm `REDIS_HOST`, `REDIS_PORT`, `depends_on: redis (service_healthy)`. **Loại**: TTL riêng cho chi tiết và thực đơn; thời hạn ghi khác thời hạn đọc; không `depends_on`.

### D41. Thời gian sống của khóa số thế hệ
**Chọn**: không đặt (một khóa nhỏ mỗi quán; script dọn không xóa theo C21). **Loại**: 24 giờ làm mới mỗi lần ghi (bớt khóa mồ côi sau khi dọn quán thử, thêm một tham số).

### D42. Phạm vi xóa mỗi lần ghi
**Chọn**: mọi thao tác ghi xóa **cả** `detail` và `menu` của quán. **Lý do**: một hàm, không thể quên khóa; ghi hiếm so với đọc. **Loại**: xóa chọn lọc theo thao tác.

### D43. Khi nào gọi làm mất hiệu lực
**Chọn**: gọi ở mọi lần ghi thành công đi tới bước lưu; các nhánh trả sớm vì không đổi gì (`UNCHANGED` của món, đặt đúng trạng thái nhận đơn đang có) không gọi. Đổi tên danh mục thành tên y hệt và sắp xếp lại đúng thứ tự cũ vẫn gọi vì không so sánh trước khi lưu. Hai ý này đã ghi ở FR-021. **Loại**: gọi cả khi không đổi gì (cho chủ quán tự làm mới sau khi một lần xóa đệm lỗi, nhưng lệch chữ của FR-021); thêm so sánh ở danh mục.

### D44. Móc sau commit
**Chọn**: bean `PublicCacheInvalidator.invalidateAfterCommit(restaurantId)`, đăng ký `TransactionSynchronization.afterCommit`, bắt mọi `RuntimeException`; gọi ngoài giao dịch thì ném `IllegalStateException` (lộ lỗi dùng sai trong test). `afterCommit` chạy trước khi phương thức `@Transactional` trả về, tức trước phản hồi. **Loại**: `@TransactionalEventListener` (đường đi gián tiếp hơn); gọi ở controller (dễ sót). **Hệ quả**: kết nối DB còn bị giữ trong lúc chờ Redis (tối đa khoảng 0,5 giây mỗi lần ghi khi Redis treo).

### D45. Hành vi Lettuce khi mất kết nối
**Chọn**: `REJECT_COMMANDS` qua `LettuceClientOptionsBuilderCustomizer` (đo: lỗi ngay thay vì chờ 500 ms; hai chế độ đều không chạy lại lệnh phát lúc dừng). **Loại**: giữ `DEFAULT`.

### D46. Chưa từng kết nối được mà Redis treo
**Chọn B** (sinh viên duyệt 2026-12-01): chấp nhận và ghi hạn chế; FR-022 ghi ngoại lệ đã biết. Chỉ xảy ra khi service khởi động lúc Redis treo và chưa thao tác Redis nào nối được; đo 8 lượt đồng thời: lượt cuối tới 4,8 giây (mục 0.4). Không thêm mã, không có test riêng. **Loại**: A "cổng lần đầu" (chưa thành công lần nào thì chỉ một lượt đọc được thử Redis); C bỏ kết nối dùng chung và thêm connection pool (dependency mới); D khởi tạo kết nối ngay khi khởi động (service không lên được khi Redis lỗi).

### D47. Kiểm sức khỏe Redis
**Chọn**: `management.health.redis.enabled: false` cho `restaurant-service` (Redis là phần tùy chọn của đường đọc). Có test: Redis dừng thì `/actuator/health` vẫn `UP`. **Loại**: giữ mặc định (container `unhealthy` khi Redis dừng dù service vẫn phục vụ).

### D48. Log khi Redis lỗi
**Chọn**: một dòng `WARN` cho mỗi thao tác Redis lỗi: loại thao tác, loại khóa, mã quán, tên lớp ngoại lệ gốc; không in giá trị, không stack trace. **Loại**: giãn log theo thời gian.

### D49. Đọc database và chia gói
**Chọn**: `NamedParameterJdbcTemplate` (đã có qua `data-jpa`), SQL ghép theo bộ lọc, hằng `'APPROVED'` viết trong SQL; chi tiết **một câu lệnh**; thực đơn **một câu kiểm quán** và **một câu lấy thực đơn** (danh mục và món lấy trong cùng một câu nên nhất quán; quán đã duyệt không quay lại trạng thái khác). Gói mới `vn.giaodoan.restaurant.publicview` (đọc công khai) và `vn.giaodoan.restaurant.cache`. **Loại**: JPQL hoặc native `@Query` với `:x IS NULL OR` (đo: mất chỉ mục giá); Criteria API.

### D50. Chuẩn hóa từ khóa
**Chọn**: Java: bỏ mọi U+0000 (PostgreSQL không nhận byte 0 trong chuỗi; duyệt sau `/speckit-analyze`) → NFC → gộp `\p{IsWhite_Space}+` thành một dấu cách → cắt hai đầu → rỗng thì coi như vắng → đếm code point 2–150. Database: `SELECT fn_search_text(:q)` ra khóa so sánh (giống hệt trigger). Khóa rỗng hoặc toàn khoảng trắng → trả trang rỗng, không chạy truy vấn. Thoát `\`, `%`, `_` trên **khóa đã chuẩn hóa**. **Loại**: viết lại bỏ dấu ở Java (không thể trùng bảng quy tắc `unaccent`).

### D51. Khoảng trắng thừa trong tên đã lưu
**Chọn A**: chấp nhận (tên `Bún␠␠bò` không khớp `bun bo`); dữ liệu hiện có 0 trường hợp; **không cần `V4`**. **Loại**: B `V4` đổi `fn_search_text` để gộp khoảng trắng và cập nhật lại dữ liệu (đổi hàm của `V1`, sửa `FlywayMigrationTest`); C gộp khoảng trắng trong câu truy vấn (mất chỉ mục trigram); D gộp khoảng trắng khi lưu tên (đổi quy tắc của 004, 005, trái FR-021).

### D52. Chỉ mục cho từ khóa 2 ký tự
**Chọn**: không thêm chỉ mục, không `V4` (đo: 0,13 giây ở 100 000 món). **Loại**: nâng độ dài tối thiểu lên 3 (đổi spec C5); chỉ mục khác cho 2 ký tự (cần extension mới).

### D53–D56. Hình dạng API
Chi tiết ở [contracts/public-api.md](contracts/public-api.md).

- **D53** tham số `q`, `cuisine`, `minPrice`, `maxPrice`, `page`, `size`; chuỗi rỗng coi như vắng; giá chỉ nhận chữ số, tối đa 18 chữ số, cho phép 0; khoảng ngược báo tại `maxPrice`; gom mọi lỗi trong một phản hồi. Loại: `keyword`, `cuisineSlug`.
- **D54** món kèm đối tượng lồng `restaurant`; thực đơn là `categories[]`; điểm là số JSON hai chữ số thập phân. Loại: trường phẳng `restaurantId`...
- **D55** dùng lại `404 RESTAURANT_NOT_FOUND` với thông báo "Không tìm thấy quán"; không mã lỗi mới. Loại: mã `PUBLIC_RESTAURANT_NOT_FOUND`.
- **D56** phản hồi JSON công khai không đặt `Cache-Control` (như `cuisine-types` hiện nay). Loại: `no-store`.

### D57. Cách đo SC-002
**Chọn**: `smoke-006` đo `time_total` của `curl.exe` qua Gateway trên dữ liệu mẫu: năm loại lượt xem (danh sách, lọc, tìm món, chi tiết, thực đơn), mỗi loại một lượt làm nóng rồi 20 lượt, giãn 130 ms; đạt khi **giá trị lớn nhất** dưới 1,0 giây. Chi tiết và thực đơn đo hai nhóm: trúng đệm, và trượt đệm (xóa khóa trước mỗi lượt). Ghi trung vị, lớn nhất. **Loại**: phân vị 95; công cụ tải (JMeter, k6).

### D58. `smoke-006`
**Chọn**: tham số `-Gateway`, `-MarkdownOut`, `-AdminPassword` (như 005), `-IncludeRedisDown` (mặc định tắt), `-ServiceUrl` (mặc định `http://localhost:8084`). Ca Redis dừng: `docker compose stop redis`, kiểm đọc qua Gateway, ghi gọi thẳng `-ServiceUrl` kèm header danh tính (chỉ chế độ máy host; Docker ghi "không kiểm được"), `finally` bật lại và chờ healthy. **Loại**: publish cổng 8084 trong Docker (trái Constitution III).

### D59. Script dọn dữ liệu (FR-027)
**Chọn**: tham số `-RedisContainer` (mặc định `food-delivery-redis-1`); bước xóa khóa chạy ngay sau khi hai giao dịch xóa của `-Apply` thành công, trước khi xóa tệp (**kể cả khi không có gì để xóa**); `redis-cli --scan --pattern` cho `restaurant:detail::*`, `restaurant:menu::*`, `cuisine-types::all` rồi `redis-cli DEL` truyền khóa bằng đối số (không qua stdin); lọc lại tên khóa bằng biểu thức chính quy trước khi xóa; Redis không nối được → cảnh báo vàng, mã thoát không đổi. Chế độ xem thử chỉ liệt kê số khóa. **Loại**: chỉ chạy khi có dữ liệu bị xóa; một script `EVAL`.

### D60. Kiểm thử với Redis
**Chọn**: lớp `RedisTestSupport` cho `restaurant-service` (container tĩnh dùng chung, `FLUSHALL` trước mỗi test, giả Redis treo bằng `pause`), gắn vào `RestaurantIntegrationTest` và `ManagementEndpointTest`; test chạy tuần tự như hiện nay. Thêm (duyệt sau `/speckit-analyze`) một container thứ hai ánh xạ cổng host cố định chọn lúc chạy, chỉ `RedisDownTest` dùng để dừng hẳn rồi bật lại mà không đổi cổng; lớp này tự xóa dữ liệu, pause và dừng container của mình, cấu hình kết nối của nó thắng lớp cơ sở và test khẳng định service nối đúng container đó. Testcontainers 2.0.5 không hỗ trợ cổng cố định thì dừng và báo, không thêm thư viện. **Loại**: mỗi lớp test một container.

### D61. Kiểm đột biến
Danh sách ở [plan.md](plan.md) mục "Kế hoạch kiểm đột biến".
