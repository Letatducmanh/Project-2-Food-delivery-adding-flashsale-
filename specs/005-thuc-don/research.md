# Research: Thực đơn và kiểm duyệt món

Ngày tra cứu: **2026-11-25**. Phiên bản Spring lấy từ `docs/phien-ban-cong-nghe.md` (Boot 4.1.2, Spring Framework 7.0.10, Cloud 2025.1.4, Hibernate 7.4.13, PostgreSQL 16.15, Testcontainers 2.0.5). **Không thêm thư viện nào** (xem D25). Mã quyết định tiếp nối D1 đến D18 của `specs/004-nha-hang/research.md` (D19 trở đi); mọi chỗ "như 004" nghĩa là dùng lại đúng cách làm đã chạy ở 004.

Trạng thái: các quyết định ở mục 1 **đã được sinh viên duyệt** (D21, D22 điểm 4, D25, D32 duyệt riêng; còn lại theo plan; ghi ở `tasks.md` phần quy ước và `docs/tien-do-thiet-ke-csdl.md` mục 14.2). Chỗ nào chọn khác với những gì spec hoặc tài liệu đã ghi thì nêu rõ ở cột "Lệch" của mục 0 hoặc ở từng quyết định.

## 0. Đối chiếu với mã thật (trước khi thiết kế)

| Điểm kiểm | Kết quả trong repo | Hệ quả cho plan |
|-----------|--------------------|-----------------|
| Mã SQL `V1`, `V2` | Đọc nguyên văn `database/restaurant-service/V1__init_schema.sql`, `V2__seed_cuisine_types.sql`. `menu_categories` (khóa `(restaurant_id, name)` phân biệt hoa thường `uq_menu_categories_name`, khóa phụ `(id, restaurant_id)` cho khóa ngoại ghép), `dishes` (có `version`, `deleted_at`, `review_note` bắt buộc khi `REJECTED`/`REMOVED`, khóa ngoại ghép `(category_id, restaurant_id)` với `ON DELETE SET NULL (category_id)`), `dish_documents` (không dùng ở 005). Thư mục migration của module không có bản sao: `restaurant-service/pom.xml` chép `database/restaurant-service/V*.sql` vào `db/migration` lúc build. Chưa có `V3`. | Không tạo lại bảng. Thêm `V3` ở `database/restaurant-service/` (D19); khối `<resources>` của POM tự lấy `V3` vì mẫu `V*.sql`. |
| Cột `dishes` | `id`, `restaurant_id`, `category_id`, `name` (150), `description` (1000), `image_url` (500), `price` (CHECK `> 0`), `approval_status` (CHECK 4 giá trị), `review_note` (500), `reviewed_by`, `reviewed_at`, `is_available`, `display_order` SMALLINT, `rating_avg`, `rating_count`, `search_text` (trigger điền khi `INSERT` hoặc đổi `name`), `deleted_at`, `created_at`, `updated_at`, `version`. **Không có trigger `updated_at`** (trigger duy nhất là `trg_dishes_search_text`). `ck_dishes_reason`: `REJECTED` hoặc `REMOVED` thì `review_note` phải khác `NULL`. | Mã tự đặt `updated_at` (`@PreUpdate`) như `Restaurant`. Hibernate bỏ qua cột không ánh xạ (`display_order`, `rating_*`, `search_text`) nên `INSERT` vẫn hợp lệ nhờ giá trị mặc định. |
| Chỉ mục hàng chờ của `V1` | `idx_dishes_pending ON dishes (updated_at) WHERE approval_status = 'PENDING' AND deleted_at IS NULL`. | Không dùng làm thứ tự hàng chờ (D21); thay bằng chỉ mục theo cột `submitted_at` ở `V3`. |
| Cấu hình PostgreSQL thật | `docker-compose.yml`: `postgres:16`; `restaurant_db` tạo bằng `CREATE DATABASE ... ENCODING 'UTF8' TEMPLATE template0` không chỉ định locale nên dùng locale của cụm. Đã chạy trên container đang chạy (2026-11-25): PostgreSQL **16.15 (Debian)**, `datcollate = datctype = en_US.utf8`, `datlocprovider = c` (libc). | Hành vi `lower()` với tiếng Việt đo ở D19. Test Testcontainers dùng cùng ảnh `postgres:16` nên cùng cấu hình; test kiểm lại lúc chạy. |
| `api-gateway/src/main/resources/application.yml` | Đã đọc nguyên văn. Có route `restaurant-service-upload` (`POST` `/restaurants/me` và `/restaurants/me/documents/*`, `RequestSize` `21MB`), route chung `restaurant-service` (`RequestSize` `1MB`), `public-paths` có `/api/restaurant-service/cuisine-types`, `role-rules` có ba luật: `/restaurants/me`, `/restaurants/me/**` → `MERCHANT`, `/admin/**` → `ADMIN`. `public-paths` được khớp bằng `ServerWebExchangeMatchers.pathMatchers(...)` (PathPattern của Spring, hỗ trợ biến và biểu thức chính quy trong một đoạn đường dẫn; khớp mọi phương thức). | D22: luật vai trò **đã phủ** mọi đường mới của chủ quán và Admin; cần thêm một route tải ảnh, một route ảnh công khai và một đường công khai. Không đổi mã Java của Gateway. |
| Mã `restaurant-service` | Gói `vn.giaodoan.restaurant.{admin,config,cuisine,document,outbox,restaurant,security,storage,web}`; `DocumentStorage` (ghi `.part` rồi `ATOMIC_MOVE`, tên `<UUID>.<đuôi>`), `FileTypeDetector` (PDF, JPEG, PNG), `DocumentUploadService` + `DocumentUploadWriter` (kiểm và ghi tệp **ngoài** giao dịch, ghi DB trong giao dịch hẹp có `afterCompletion` dọn tệp), `RestaurantRepository.findByOwnerIdForUpdate`, `RestaurantEventWriter` (`@Transactional(MANDATORY)`), `RoleInterceptor` (so `PathPattern`), `PageResponse` (20 mặc định, 100 tối đa, trang từ 0), `GlobalExceptionHandler`. `OutboxEvent.pending(...)` **cố định** `aggregate_type = Restaurant`. | Dùng lại nguyên mẫu. Cần: lớp cơ sở `FileStore` tách khỏi `DocumentStorage` (D25), thêm hàm tạo `OutboxEvent` nhận `aggregateType` (D26). |
| `RoleInterceptor` | Luật: `/restaurants/me`, `/restaurants/me/**` → `MERCHANT`; `/admin/**` → `ADMIN`; đường khác không đòi gì. | Các đường mới của chủ quán (`/restaurants/me/menu-categories/**`, `/restaurants/me/dishes/**`) và Admin (`/admin/dishes/**`, `/admin/restaurants/{id}/dishes`) **đã nằm trong** các luật này. Đường ảnh công khai `/dishes/{id}/image` không đòi vai trò, không cần `X-User-Id`. Không đổi `RoleInterceptor`, chỉ thêm test cho các đường mới. |
| Spring MVC và multipart bằng `PUT` | Đã giải mã `StandardServletMultipartResolver.isMultipart` trong `spring-web-7.0.10.jar` (`javap`): chỉ so `Content-Type` bắt đầu bằng `multipart/` (hoặc `multipart/form-data` khi `strictServletCompliance`), **không kiểm phương thức**. | Cho phép sửa món bằng `PUT` multipart (D29). Vẫn có test tích hợp bằng Tomcat thật (không dùng MockMvc, như 004). |
| `FlywayMigrationTest` của 004 | Khẳng định **không có `V3`**: `new ClassPathResource("db/migration/V3__anything.sql").exists()` là `false` và `flywayAppliedExactlyV1AndV2SuccessfullyAndNoV3`. | **Phải sửa test này ở 005** (kiểm `V1`, `V2`, `V3`) và ghi vào danh sách việc (không phải mâu thuẫn spec; là hệ quả của `V3`). |
| Đường Admin lấy mã quán ở 004 | Xem D23. | Ghi nhận khoảng trống; không thêm đường. |

**Điểm lệch so với spec đã làm rõ** (không sửa spec, chỉ báo): xem mục "Điểm cần bạn xem" cuối `plan.md`.

## 1. Quyết định (đã duyệt)

### D19. Migration `V3` và chỉ mục duy nhất tên danh mục — ĐÃ DUYỆT

Yêu cầu: FR-006, FR-040 (tên danh mục trùng khi giống nhau sau khi bỏ khoảng trắng hai đầu, không phân biệt chữ hoa chữ thường; chữ có dấu và không dấu là hai tên khác nhau; phải bảo đảm ở cơ sở dữ liệu, kể cả khi hai yêu cầu đồng thời).

**Một tệp `V3__menu_categories_ci_and_dish_submission.sql`** chứa ba phần độc lập (D19 chỉ mục, D20 và D21 hai cột của `dishes`; gộp một tệp vì cùng một tính năng và cùng chưa có dữ liệu thật):

```sql
-- Phần 1: tên danh mục không trùng trong một quán, không phân biệt hoa thường (FR-006)
CREATE UNIQUE INDEX uq_menu_categories_name_ci ON menu_categories (restaurant_id, lower(name));
```

(Phần 2 và 3 ở D20, D21; nội dung đầy đủ ở `data-model.md` mục 3.) Ràng buộc `uq_menu_categories_name` của `V1` giữ nguyên (nó chặt hơn về chữ hoa chữ thường nhưng là tập con của ràng buộc mới, nên không mâu thuẫn).

**Đo trên PostgreSQL thật của dự án** (container `food-delivery-postgres-1`, PostgreSQL 16.15, cơ sở `restaurant_db`, locale `en_US.utf8`; bảng tạm, không đụng dữ liệu):

| Phép thử | Kết quả |
|----------|---------|
| `lower('ĐÀ NẴNG – MÓN CHÍNH – Ế Ộ Ữ Ở Ặ Ỳ Ỹ')` | `đà nẵng – món chính – ế ộ ữ ở ặ ỳ ỹ` (đúng cho cả chữ hoa có dấu và chữ `Đ`) |
| `lower('Món chính') = lower('MÓN CHÍNH')` | `true` |
| `lower('Mon chinh') = lower('Món chính')` | `false` (không dấu khác có dấu, đúng spec) |
| Chỉ mục duy nhất `(restaurant_id, lower(name))` trên bảng tạm: chèn `Món chính`, `MÓN CHÍNH`, `món chính`, `ĐỒ UỐNG`/`đồ uống`, `ẾỆỔỞ`/`ếệổở` | Bản đầu vào; mọi bản chỉ khác chữ hoa chữ thường **bị từ chối** (`duplicate key value violates unique constraint`); `Mon chinh` được chèn; cùng tên ở quán khác (`restaurant_id = 2`) được chèn |
| `lower('Mo' + U+0301 + 'n') = lower('Món')` (chữ có dấu viết kiểu tổ hợp NFD so với dựng sẵn NFC) | `false` |

Hai kết luận:

1. `lower()` của PostgreSQL ở cấu hình dự án **hoạt động đúng với tiếng Việt kể cả chữ hoa có dấu**, vì cụm dùng `en_US.utf8`. Nhưng hành vi này **phụ thuộc `LC_CTYPE` của cụm**: với locale `C` thì `lower()` chỉ hạ chữ ASCII và chữ `Ế` sẽ không khớp `ế`. Vì vậy có test chạy trên PostgreSQL thật (`CategoryNameCaseInsensitiveDbTest`): đọc `datctype` của cơ sở đang kết nối, kiểm `lower()` các mẫu ở bảng trên và kiểm chỉ mục từ chối đúng. Test sẽ đỏ nếu cụm bị đổi sang locale `C` (cảnh báo sớm, không phải lỗi ngầm).
2. Cùng một chữ có thể viết bằng hai dạng Unicode (dựng sẵn và tổ hợp). `lower()` không gộp hai dạng nên `Món` (NFC) và `Món` (NFD) sẽ là hai tên "khác nhau" dù nhìn giống hệt. **Mã chuẩn hóa tên danh mục về NFC** (`java.text.Normalizer`, `Form.NFC`) trước khi so và lưu, cùng với bỏ khoảng trắng hai đầu (D31 nêu nơi đặt). Đây là chi tiết thực hiện của FR-006, không đổi nghĩa.

Phương án đã loại:

| Phương án | Vì sao loại |
|-----------|-------------|
| Chỉ kiểm ở mã (`existsByRestaurantIdAndLower...` rồi chèn) | Không an toàn khi hai yêu cầu đồng thời; FR-006 và FR-040 đòi bảo đảm ở cơ sở dữ liệu. (Mã vẫn kiểm trước để báo lỗi sớm và dễ đọc; chỉ mục là lưới chốt.) |
| Cột sinh `name_lower GENERATED ALWAYS AS (lower(name)) STORED` + `UNIQUE` | Thêm một cột chỉ để giữ chỉ mục, kết quả giống chỉ mục biểu thức. |
| Cột `citext` (`CREATE EXTENSION citext`) | Cần phần mở rộng, và `citext` cũng dựa vào `LC_CTYPE` của cụm nên không hơn gì `lower()`; đổi kiểu cột đụng `V1`. |
| Collation ICU không tất định (`und-u-ks-level2`) | Gộp được cả hoa thường lẫn NFC/NFD và không phụ thuộc `LC_CTYPE`, nhưng cần tạo collation riêng, chậm hơn, không dùng được với `LIKE`, và khó giải thích. Quá nặng cho một ràng buộc tên danh mục. Ghi lại làm lối thoát nếu sau này cụm dùng locale `C`. |
| `unaccent` | Gộp chữ có dấu và không dấu, **trái** FR-006 (chúng là hai tên khác nhau). |
| Chỉ mục trên `lower(name)` mà không chuẩn hóa NFC | Để hở trường hợp hai tên giống hệt khi nhìn nhưng khác dạng Unicode. |

### D20. Đánh dấu bền vững "món mới" hay "món sửa lại" — ĐÃ DUYỆT: cột `resubmitted`

Vấn đề: FR-026 phân biệt **món mới** (chưa từng có quyết định của Admin) với **món sửa lại** (đã từng được duyệt hoặc bị từ chối rồi được sửa và gửi lại). FR-018 và FR-023 bắt xóa `review_note`, `reviewed_by`, `reviewed_at` khi món về chờ duyệt, nên **không thể suy ra từ các cột đó** (sau khi xóa, món sửa lại giống hệt món mới).

| Phương án | Hệ quả |
|-----------|--------|
| **A. Cột `resubmitted BOOLEAN NOT NULL DEFAULT false` ở `V3` (đã chọn)** | `false` khi tạo món; đặt `true` mỗi lần món vào lại trạng thái chờ duyệt sau khi đã có quyết định (sửa nội dung từ đã duyệt hoặc bị từ chối; đổi giá món bị từ chối); không bao giờ về `false`. Hàng chờ đọc thẳng cột: `requestType = resubmitted ? RESUBMISSION : NEW`. Một cột, rõ nghĩa, không phụ thuộc bảng khác. |
| B. Suy từ `outbox_events` (có `DishApproved` hoặc `DishRejected` cho món đó) | Gắn nghĩa nghiệp vụ vào bảng sự kiện; khi có job phát và dọn `outbox_events` thì mất thông tin; truy vấn nối thêm bảng. Loại. |
| C. Không xóa `reviewed_at` khi gửi lại | Trái FR-018 (phải xóa thông tin người xử lý cũ) và hiển thị sai (món chờ duyệt có `reviewed_at`). Loại. |
| D. So `submitted_at` với `created_at` (khác nhau là món sửa lại) | Đúng trong thực tế nhưng là mẹo ngầm, phụ thuộc hai thời điểm do hai lệnh gán khác nhau. Loại. |
| E. Cột đếm `submission_count` | Đủ cho yêu cầu nhưng thừa; chưa ai cần số lần. Loại (có thể nâng cấp sau). |

### D21. "Thời điểm gửi" của hàng chờ — ĐÃ DUYỆT: cột `submitted_at`, **không** dùng `updated_at`

> **Đã duyệt** (sinh viên): giữ `submitted_at`. Câu "không cần cột mới" ở làm rõ C5 của `spec.md` được đồng bộ với quyết định này ở task T002 (làm lúc implement; spec chưa sửa ở bước này).

Spec (FR-026, kết quả làm rõ) định nghĩa thời điểm gửi là thời điểm gần nhất món vào trạng thái chờ duyệt, không đổi trong lúc món chờ duyệt. `V1` có sẵn chỉ mục `idx_dishes_pending (updated_at)`, và ghi chú làm rõ ngày 2026-11-25 ("không cần cột mới") đã dựa vào `updated_at`.

**Chứng minh `updated_at` đủ ở thời điểm 005.** Với món đang `PENDING`, các thao tác có thể chạm hàng `dishes`:

| Thao tác khi món `PENDING` | Có đổi `updated_at`? | Ghi chú |
|----------------------------|----------------------|---------|
| Sửa tên, mô tả, ảnh; đổi giá; đổi danh mục; đổi còn/hết món (chủ quán) | Không xảy ra | Bị chặn `409 DISH_LOCKED` trước khi ghi (spec C4, C9, C13) |
| Xóa món (chủ quán) | Có, nhưng món rời hàng chờ (`deleted_at` khác `NULL`) | Không ảnh hưởng thứ tự của món còn lại |
| Admin duyệt hoặc từ chối | Có, nhưng món rời hàng chờ | Như trên |
| Admin gỡ | Không xảy ra | Chỉ gỡ được món `APPROVED` |
| Xóa danh mục của món | **Không**: khóa ngoại ghép chỉ đặt `category_id = NULL` ở tầng cơ sở dữ liệu, không qua Hibernate nên `@PreUpdate` không chạy, không trigger | Đã có kịch bản kiểm |
| Trigger `trg_dishes_search_text` | Không ghi `updated_at` | |

**Vì sao vẫn chọn cột riêng.** Chứng minh trên chỉ đúng với mã của 005. `dishes` còn có `rating_avg` và `rating_count` do tính năng đánh giá (UC20 viết đánh giá, UC36 ẩn đánh giá) cập nhật cho **mọi** món có trong đơn đã hoàn tất, kể cả món vừa được sửa và đang `PENDING`. Nếu tính năng đó cập nhật qua Hibernate thì `@PreUpdate` đẩy `updated_at` của món chờ duyệt lên "bây giờ" và món bị đẩy xuống cuối hàng chờ mà không ai nhận ra. Cột `submitted_at` chỉ do ba nơi ghi (tạo món, sửa hoặc đổi giá đưa món về chờ duyệt), nên bất biến "không đổi khi chờ duyệt" **tự đúng với mọi tính năng sau** và có test cố định.

| Phương án | Hệ quả |
|-----------|--------|
| **A. Cột `submitted_at TIMESTAMPTZ NOT NULL DEFAULT now()` ở `V3`, chỉ mục `(submitted_at, id)` một phần, bỏ `idx_dishes_pending` (đã chọn)** | Thứ tự hàng chờ: `submitted_at, id`. Thời điểm gửi hiển thị cho Admin là chính cột này. Chi phí: một cột và đổi một chỉ mục trong `V3` (bỏ chỉ mục của `V1` bằng migration mới, không sửa tệp `V1`). |
| B. Dùng `updated_at` và chỉ mục của `V1` | Không cần cột mới (đúng như ghi chú làm rõ), đúng ở 005 theo bảng chứng minh, nhưng mong manh trước tính năng đánh giá như nêu trên. Không chọn. |
| C. `updated_at` + cấm `rating_*` đẩy `updated_at` | Phụ thuộc kỷ luật của tính năng khác, không kiểm được từ 005. Loại. |

Ghi chú về chuỗi lệnh `V3` (đầy đủ ở `data-model.md`): thêm cột có `DEFAULT now()`, gán lại `submitted_at = created_at` cho hàng đã có (nếu có), bỏ `idx_dishes_pending`, tạo `idx_dishes_pending_queue`.

### D22. Gateway: luật vai trò, route tải ảnh, đường ảnh công khai — ĐÃ DUYỆT

Đã đọc `api-gateway/src/main/resources/application.yml` (mục 0).

**1. Luật vai trò.** Ba luật hiện có đã phủ mọi đường mới: chủ quán dùng `/api/restaurant-service/restaurants/me/menu-categories/**` và `/restaurants/me/dishes/**` (khớp `/restaurants/me/**` → `MERCHANT`); Admin dùng `/api/restaurant-service/admin/dishes/**` và `/admin/restaurants/{id}/dishes` (khớp `/admin/**` → `ADMIN`). **Không thêm luật vai trò.**

**2. Giới hạn kích thước cho đường tải ảnh.** Ảnh tối đa 5 MiB (5 242 880 byte, spec C8). Hai đường tải ảnh: `POST /restaurants/me/dishes` (thêm món) và `PUT /restaurants/me/dishes/{id}` (sửa món, ảnh tùy chọn). Hiện cả hai rơi vào route chung `1MB`: ảnh 5 MiB bị `413` ở Gateway. Thêm **route riêng** `restaurant-service-dish-upload`, đứng **trước** route chung (và không cần đứng trước hay sau `restaurant-service-upload` vì đường khác nhau):

```yaml
- id: restaurant-service-dish-upload
  uri: lb://restaurant-service
  predicates:
    - Path=/api/restaurant-service/restaurants/me/dishes,/api/restaurant-service/restaurants/me/dishes/*
    - Method=POST,PUT
  filters:
    - StripPrefix=2
    - name: RequestSize
      args:
        maxSize: 6MB
    - *limit
```

- `6MB` là kiểu `DataSize` (MiB): 5 MiB ảnh cộng tối đa khoảng 1 MiB cho phần biểu mẫu (tên ≤ 150, mô tả ≤ 1000 ký tự, vài trường số); thực tế phần biểu mẫu dưới 10 KB nên 1 MiB dư rất nhiều. Service tự kiểm 5 MiB cho từng ảnh (D25, D8 của 004).
- `Path` có `/restaurants/me/dishes/*` chỉ khớp **một đoạn** sau `dishes` (mã món), nên `PUT /restaurants/me/dishes/{id}/price`, `/category`, `/availability` và `.../image` **không** khớp và giữ `1MB` ở route chung. `Method=POST,PUT`: `GET`, `DELETE` tới cùng đường rơi vào route chung.
- Vẫn có `RequestRateLimiter` (`*limit`).
- Hạn chế đã biết giữ từ 001: `RequestSize` chỉ đo `Content-Length`, không đo thân chunked; service tự chặn (`DishImageStorage` đếm byte khi chép).

**3. Đường ảnh công khai (FR-037a).** Thêm vào `app.gateway.public-paths` ở **cả** `application.yml` và `src/test/resources/application-test.yml` (danh sách bị thay thế trong test):

```yaml
- /api/restaurant-service/dishes/{dishId:[0-9]+}/image
```

- "Chính xác theo mẫu một món": đây là `PathPattern` có **một biến một đoạn kèm biểu thức chính quy** `[0-9]+`, **không** có `*` hay `**`. Nó chỉ khớp `/api/restaurant-service/dishes/<chuỗi chữ số>/image` và không khớp `/dishes/5/image/x`, `/dishes/abc/image`, `/dishes/5`. Danh sách `public-paths` được dựng bằng `ServerWebExchangeMatchers.pathMatchers(...)`, nên biến và biểu thức chính quy của `PathPattern` dùng được; đây là việc cần **xác nhận bằng test của Gateway** (`DishRoutesTest`) trước khi coi là xong. Nếu biểu thức chính quy không chạy như mong đợi thì lui về `{dishId}` (biến một đoạn không ràng buộc chữ số); service vẫn trả `404` cho mã không phải số.
- Chuỗi công khai khớp **mọi phương thức**; `POST`, `PUT`, `DELETE` tới đường này vẫn qua Gateway không cần token nhưng restaurant-service chỉ có `GET` nên trả `405` (như `/cuisine-types` ở 004).
- Không token, token sai hoặc hết hạn đều vẫn đi (chuỗi công khai bỏ qua `Authorization`); `IdentityHeaderGlobalFilter` luôn xóa `X-User-Id`, `X-User-Roles` do người gọi gửi, nên service nhận đường này không kèm danh tính.
- Cho đường này một route riêng để quyết định giới hạn tần suất: xem điểm 4.

**4. Giới hạn tần suất của đường ảnh công khai — ĐÃ DUYỆT: phương án A.** `RequestRateLimiter` mặc định là 10 yêu cầu mỗi giây, dồn tối đa 20, khóa theo địa chỉ cho người chưa đăng nhập. Một trang thực đơn có từ 21 ảnh trở lên (mỗi ảnh một yêu cầu) sẽ nhận `429` cho các ảnh vượt mức ngay lần tải đầu, ở trang khách của tính năng 006.

| Phương án | Hệ quả |
|-----------|--------|
| **A. Route riêng `restaurant-service-dish-image` cho `GET` đường ảnh công khai, bỏ `RequestRateLimiter`, giữ `RequestSize` (đã chọn)** | Trang thực đơn nhiều ảnh tải được. Có tiền lệ trong repo: route VNPay cũng bỏ giới hạn tần suất. Ảnh có `Cache-Control: public, max-age=60` (D24) nên trình duyệt không tải lại mỗi lần. Rủi ro: ai cũng tải lặp một ảnh ≤ 5 MiB không bị giới hạn ở Gateway; chấp nhận ở quy mô đồ án, và Nginx ở tuần 11 theo kế hoạch của 001 sẽ giới hạn. |
| B. Giữ nguyên `RequestRateLimiter` (route chung) | Không đổi cấu hình giới hạn, nhưng 006 sẽ vướng `429` khi hiển thị nhiều ảnh và phải sửa Gateway lúc đó. |
| C. Route riêng với giới hạn cao hơn (ví dụ 50 mỗi giây, dồn tối đa 100) | Cần kiểm tra cách `RedisRateLimiter` dùng chung khóa Redis giữa các route (khóa chỉ chứa giá trị của bộ tính khóa, không chứa mã route), nên hai route khác cấu hình có thể dẫm lên cùng một xô. Chưa đo, rủi ro khó thấy. Loại. |

Kết hợp: route A đứng **sau** `restaurant-service-dish-upload` và **trước** route chung (thứ tự trong `application.yml`):

```yaml
- id: restaurant-service-dish-image
  uri: lb://restaurant-service
  predicates:
    - Path=/api/restaurant-service/dishes/{dishId:[0-9]+}/image
    - Method=GET
  filters:
    - StripPrefix=2
    - *size
```

(Không có `*limit`.)

**5. Hợp đồng 001.** Cấu hình Gateway đổi (một đường công khai, hai route mới) nên cập nhật `specs/001-nen-tang-he-thong/contracts/gateway-http.md` (đoạn "Bổ sung ở tính năng 004" thêm mục 005) khi xong, như 004 đã làm. Chi tiết ở `contracts/gateway-delta.md`.

### D23. Admin lấy mã quán ở 004 (cho FR-027a) — KẾT QUẢ KIỂM

Đã đọc `specs/004-nha-hang/contracts/restaurant-api.md` và `AdminRestaurantController`. Các đường Admin của 004 trả mã quán như sau:

| Đường 004 | Trả mã quán? | Phủ những quán nào |
|-----------|--------------|--------------------|
| `GET /admin/restaurants/pending` | Có (`id`) | Chỉ quán hồ sơ **đang chờ duyệt** (`PENDING`) |
| `GET /admin/restaurants/pending-documents` | Có (`id`) | Chỉ quán **đã duyệt có giấy mới chờ xem** |
| `GET /admin/restaurants/{id}` | Cần mã sẵn | Mọi trạng thái |

**Không có đường nào liệt kê mọi quán đã duyệt hoặc tìm quán theo tên.** Các nguồn mã quán của một Admin ở 005: hàng chờ món (`restaurantId` trong mỗi dòng, FR-026), chi tiết món (`restaurantId`), hai hàng chờ trên của 004, hoặc mã quán do người khác báo (khiếu nại). Một quán đã duyệt, không còn gì chờ, mà chưa từng có món trong hàng chờ nào hiện tại thì Admin không tìm được mã của nó. Với việc gỡ món vi phạm, đường vào thực tế là chi tiết món theo mã (`GET /admin/dishes/{id}`, FR-027) và danh sách món theo quán khi đã biết mã quán.

**Không thêm đường nào** (đúng chỉ dẫn và đúng phạm vi spec). Ghi vào "Điểm cần bạn xem" của `plan.md` như một khoảng trống mà tính năng quản trị sau (hoặc giao diện Admin) cần lấp bằng danh sách mọi quán.

### D24. Thời hạn bộ nhớ đệm của trình duyệt cho ảnh công khai (FR-037) — ĐÃ DUYỆT: 60 giây, kèm kiểm tra lại bằng `ETag`

Yêu cầu: ảnh của món vừa bị gỡ hoặc bị sửa không được còn hiện lâu hơn một thời hạn ngắn; giá trị chốt ở plan.

**Quyết định: `Cache-Control: public, max-age=60` và `ETag` bằng khóa tệp.**

- Sau tối đa **60 giây** trình duyệt (và bộ nhớ đệm dùng chung nếu có) phải hỏi lại; hỏi lại thì service kiểm món còn `APPROVED` và chưa xóa: còn thì `304 Not Modified` nếu `If-None-Match` khớp `ETag` (khóa tệp `<UUID>.<đuôi>` đổi mỗi khi ảnh đổi nên làm `ETag` mạnh), không còn thì `404`.
- Lý do chọn 60 giây: món bị gỡ vì vi phạm là trường hợp cần ảnh biến mất nhanh; một phút đủ ngắn để chấp nhận được (không có cách thu hồi bộ nhớ đệm đã phát ra), và đủ dài để trang thực đơn nhiều ảnh không phải tải lại ảnh mỗi lần điều hướng trong cùng một phiên xem (đặc biệt khi route ảnh bỏ giới hạn tần suất, D22 điểm 4).
- `public` vì ảnh món đã duyệt là nội dung công khai.
- Phản hồi cũng có `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox` và `Content-Disposition: inline` (ảnh phải hiển thị trong thẻ `img`; loại chỉ JPEG hoặc PNG).

| Phương án | Vì sao loại |
|-----------|-------------|
| `no-store` hoặc `no-cache` cho đường công khai | Mọi lần hiển thị đều gọi lại, trang nhiều ảnh nặng; với giới hạn tần suất đã bỏ (D22) thì thêm tải. |
| `max-age` dài (ví dụ 1 giờ, 1 ngày) | Món bị gỡ vẫn hiện ảnh lâu, trái FR-037. |
| `immutable` với URL chứa khóa tệp | Cần URL ảnh đổi theo khóa; đường ảnh theo mã món (đã chốt ở spec) không đổi URL. |
| Không có `ETag` | Mỗi lần hết hạn lại tải đủ ảnh. |

**Ghi chú cho contracts** (đã đưa vào `contracts/dish-image.md`): đường ảnh có đăng nhập (chủ quán, Admin) **không dùng trực tiếp được với thẻ `img`** vì token nằm ở header `Authorization`, không phải cookie; frontend phải tải ảnh bằng yêu cầu có token (ví dụ `fetch` rồi đối tượng Blob). Đường công khai dùng được với `img` trực tiếp. Đường có đăng nhập trả `Cache-Control: private, no-cache` kèm `ETag`.

### D25. Kho ảnh món riêng, tái dùng mã của 004 qua lớp cơ sở — ĐÃ DUYỆT

Yêu cầu: kiểm loại ảnh bằng nội dung thật như 004, **không thêm thư viện** nếu làm được. **Làm được**: `FileTypeDetector` của 004 đã nhận ra PDF, JPEG, PNG bằng dấu hiệu đầu tệp; ảnh món chỉ nhận JPEG và PNG nên lọc kết quả (PDF thì từ chối với "Ảnh phải là JPEG hoặc PNG"). Không dùng Apache Tika (đã loại ở D1 của 004), không `javax.imageio`. Hạn chế giữ từ D1: chỉ kiểm đầu tệp nên tệp đầu hợp lệ mà thân hỏng vẫn qua; chấp nhận được vì tệp chỉ được lưu và trả về dạng ảnh với `nosniff`, `Content-Security-Policy: sandbox`, không bao giờ được thực thi.

**Nơi lưu.** Ảnh món công khai, giấy tờ quán thì riêng tư; trộn chung một thư mục dễ nhầm khi sau này đẩy ảnh sang kho tĩnh.

| Phương án | Hệ quả |
|-----------|--------|
| **A. Thư mục và volume riêng `app.dish-images.dir` (đã chọn), tối đa 5 MiB** | Cùng cơ chế ghi `.part` rồi đổi tên nguyên tử, tên `<UUID>.<jpg\|png>`, dọn bù trừ như 004. Tách rõ riêng tư và công khai. Cần thêm volume Docker `restaurant_images`, biến `RESTAURANT_IMAGES_DIR`, một dòng ở `Dockerfile` và `docker-compose.yml`. |
| B. Cùng thư mục `app.documents.dir` | Không đổi Docker; nhưng giới hạn 10 MiB của `DocumentStorage` khác 5 MiB của ảnh (cần tham số hóa), và trộn tệp riêng tư với công khai. |

**Tái dùng mã.** `DocumentStorage` nay gắn chặt với `DocumentProperties`. Tách lớp cơ sở trừu tượng `FileStore` (hàm tạo nhận thư mục gốc và giới hạn byte; chứa `store`, `delete`, `open`, `sanitizeFileName`, hai ngoại lệ) và có hai lớp con `@Component`: `DocumentStorage` (giữ nguyên chữ ký công khai, hàm tạo nhận `DocumentProperties`) và `DishImageStorage` (hàm tạo nhận `DishImageProperties`). Hành vi của 004 không đổi; test hiện có của `DocumentStorage` là lưới an toàn. Ngoại lệ lồng `FileMissingException`, `FileTooLargeException` vẫn truy cập được qua tên `DocumentStorage` (thành viên kế thừa). Loại: sao chép cả lớp (nhân đôi 150 dòng); thêm `@Primary` cho hai bean cùng kiểu (dễ gây nhầm).

**Ảnh cũ khi sửa.** Khi sửa món có ảnh mới, **xóa tệp ảnh cũ sau khi giao dịch commit** (đăng ký `afterCommit`; xóa lỗi thì ghi log lỗi, không làm hỏng thao tác). Khác giấy tờ của 004 (giữ làm lịch sử vì còn dòng `SUPERSEDED`): ở `dishes` không có bảng lịch sử ảnh nên tệp cũ không còn bản ghi nào trỏ tới, chỉ tốn đĩa. Rollback thì xóa tệp **mới**, không đụng tệp cũ. Món xóa mềm giữ ảnh (bản ghi còn, đơn cũ có thể tham chiếu).

Tên tệp gốc không lưu (cột `image_url` chỉ giữ khóa), nên không cần `file_name`.

### D26. Sự kiện `DishApproved`, `DishRejected` — ĐÃ DUYỆT (chi tiết ở `contracts/restaurant-events.md`)

- `outbox_events`: `aggregate_type = 'Dish'`, `aggregate_id` = mã món dạng chuỗi (khóa message Kafka sau này, giữ thứ tự theo món), `event_type` ∈ {`DishApproved`, `DishRejected`}, `topic = 'restaurant-events'` (cùng chủ đề với 004), `status = 'PENDING'`, ghi **cùng giao dịch** với đổi trạng thái; chưa phát.
- Payload (spec FR-033): `eventId`, `dishId`, `restaurantId`, `ownerId`, `dishName`, `occurredAt` (= `reviewed_at`); `DishRejected` thêm `reason`. Không giá, mô tả, đường dẫn tệp.
- `OutboxEvent.pending(...)` hiện cố định `aggregate_type = Restaurant`: thêm hàm tạo tĩnh nhận `aggregateType` (hàm cũ giữ, gọi hàm mới) và lớp `DishEventWriter` (`@Transactional(MANDATORY)`) song song với `RestaurantEventWriter`.
- Khóa message khác không gian giữa hai loại sự kiện trên cùng chủ đề (mã nhà hàng và mã món): thứ tự chỉ bảo đảm trong cùng một khóa; người nhận không được giả định thứ tự giữa sự kiện nhà hàng và sự kiện món (ghi trong hợp đồng).
- Gỡ món không ghi sự kiện (spec C6).

### D27. Thứ tự ổn định cho phân trang — ĐÃ DUYỆT: `id` tăng dần

| Danh sách | Thứ tự | Lý do |
|-----------|--------|-------|
| Món của chủ quán (FR-016) | `id` tăng dần | `id` duy nhất, bất biến; món mới luôn thêm **cuối**, nên khi chủ quán đang xem trang 0 và có món mới thì các trang đã xem không bị lệch (không trùng, không sót). Món đổi trạng thái không đổi `id` nên không nhảy chỗ. Món bị xóa mềm rời danh sách và các món sau đó dịch lên một dòng (xem hạn chế bên dưới). |
| Món của một quán cho Admin (FR-027a) | `id` tăng dần | Như trên; lọc trạng thái là điều kiện, không đổi thứ tự. |
| Hàng chờ món của Admin (FR-026) | `submitted_at` tăng dần, rồi `id` tăng dần | Theo spec. Món mới vào luôn có `submitted_at` lớn nhất; món sửa lại cũng vào cuối. |
| Danh sách danh mục | `display_order` tăng dần, rồi `id` tăng dần | Không phân trang (theo spec). |

Phương án đã loại: `created_at` giảm dần rồi `id` (món mới nhất lên đầu): món mới chèn lên đầu làm lệch trang đã xem (trùng dòng ở trang kế). Chủ quán muốn "mới nhất trước" thì giao diện đảo thứ tự các trang.

**Hạn chế đã biết của phân trang theo vị trí (offset)**: khi một dòng **rời** danh sách (xóa mềm; ở hàng chờ: duyệt, từ chối, xóa) lúc người dùng đang chuyển trang thì dòng đầu của trang kế dịch lên và có thể bị bỏ sót ở lần chuyển trang đó. Ở hàng chờ của Admin, dòng bị xử lý rời đi liên tục, nên cách dùng đúng là luôn mở lại trang 0 sau mỗi quyết định. Chấp nhận ở quy mô đồ án; đổi sang con trỏ (keyset) là việc của tính năng sau nếu cần.

### D28. Mã lỗi (bám bảng mã lỗi của 004)

Dùng lại nguyên mã và nghĩa của 004 ở chỗ cùng ngữ nghĩa; thêm mã mới ở chỗ ngữ nghĩa khác. Toàn bộ ở `contracts/menu-api.md` mục "Bảng mã lỗi".

| Tình huống (spec) | HTTP | `code` | Nguồn |
|-------------------|------|--------|-------|
| Chủ quán chưa nộp hồ sơ | 404 | `RESTAURANT_NOT_FOUND` | dùng lại của 004 |
| Quán chưa duyệt (chờ duyệt hoặc bị từ chối) | 409 | `RESTAURANT_STATE_INVALID` ("chỉ quán đã duyệt mới quản lý thực đơn") | dùng lại: cùng nghĩa "thao tác không hợp lệ ở trạng thái của hồ sơ" như bật `OPEN` khi chưa duyệt |
| Món không tồn tại, của quán khác, đã xóa mềm | 404 | `DISH_NOT_FOUND` | **mới** |
| `{categoryId}` **trên đường dẫn** (đường 3, 5) không tồn tại, của quán khác hoặc không phải số | 404 | `CATEGORY_NOT_FOUND` | **mới** |
| `categoryId` **trong thân hoặc biểu mẫu** (đường 7 thêm món, đường 11 đổi danh mục của món) không tồn tại, của quán khác hoặc không phải số | 400 | `VALIDATION_ERROR`, `errors[].field = categoryId` (đúng FR-011: lỗi tại trường danh mục) | dùng lại |
| Mã lạ hoặc của quán khác trong `categoryIds` khi sắp xếp (đường 4) | 409 | `CATEGORY_LIST_CHANGED` (đã liệt kê ở dòng dưới) | **mới** |
| Món đang chờ duyệt, thao tác bị khóa | 409 | `DISH_LOCKED` | **mới**, đối xứng `RESTAURANT_LOCKED` |
| Món đã bị gỡ, thao tác của chủ quán bị từ chối | 409 | `DISH_REMOVED` | **mới** |
| Admin duyệt hoặc từ chối món không còn `PENDING`; gỡ món đã `REMOVED`; hai Admin cùng xử lý | 409 | `ALREADY_PROCESSED` | dùng lại |
| Admin gỡ món đang `PENDING` hoặc `REJECTED` (chỉ gỡ được món đã duyệt) | 409 | `DISH_STATE_INVALID` | **mới** |
| `version` cũ | 409 | `STALE_VERSION` | dùng lại |
| Tên danh mục trùng (không phân biệt hoa thường) | 409 | `CATEGORY_NAME_TAKEN`, `errors[].field = name` | **mới** (đúng FR-006: lỗi tại trường tên) |
| Danh sách `categoryIds` khi sắp xếp không khớp tập danh mục hiện có (đồng thời với tạo hoặc xóa) | 409 | `CATEGORY_LIST_CHANGED` | **mới** |
| Dữ liệu sai theo trường (tên, giá, mô tả, ảnh thiếu hoặc sai loại, lý do, `page`, `size`, danh mục) | 400 | `VALIDATION_ERROR` | dùng lại |
| Ảnh quá 5 MiB | 413 | `PAYLOAD_TOO_LARGE`, `errors[].field = image` | dùng lại |
| Tệp ảnh mất khỏi kho | 500 | `IMAGE_FILE_MISSING` | **mới**, đối xứng `DOCUMENT_FILE_MISSING` |

Spec FR-031 cho phép "đã được xử lý" hoặc "trạng thái không hợp lệ" cho việc gỡ món không ở trạng thái đã duyệt; plan chọn phân biệt: món đã `REMOVED` hoặc đã bị Admin khác xử lý thì `ALREADY_PROCESSED` (khớp SC-006: hai Admin cùng gỡ thì người sau nhận "đã được xử lý"); món `PENDING` hoặc `REJECTED` thì `DISH_STATE_INVALID` vì chưa từng được duyệt nên chưa có gì để gỡ.

## 2. Quyết định kỹ thuật còn lại

### D29. Hình dạng API (chi tiết ở `contracts/`)

- Hai đường nhận tệp (thêm món, sửa món) dùng `multipart/form-data` với trường phẳng như D10 của 004; sửa món bằng `PUT` multipart (đã kiểm Spring không chặn, mục 0). Thêm món: `name`, `description` (tùy chọn), `price`, `categoryId` (tùy chọn), `image`. Sửa món: `version`, `name`, `description` (vắng = xóa mô tả, thay toàn bộ như 004), `image` (tùy chọn: vắng = giữ ảnh cũ, FR-012).
- Đổi giá, đổi danh mục, còn/hết món là ba `PUT` JSON riêng (`/price`, `/category`, `/availability`) vì khác nhau ở quy tắc trạng thái và khóa phiên bản (FR-021, FR-023, FR-024, FR-020).
- Xóa món và xóa danh mục: `DELETE`, `204 No Content`.
- Sắp xếp danh mục: `PUT /restaurants/me/menu-categories/order` với `{ "categoryIds": [ ... ] }` là **toàn bộ** mã danh mục theo thứ tự mới; không khớp tập hiện có thì `409 CATEGORY_LIST_CHANGED`. Đường `order` là đoạn chữ nên Spring MVC ưu tiên so với `/{id}`.
- `DishView` có `submittedAt` cho cả chủ quán lẫn Admin; hàng chờ Admin có `requestType` (`NEW` hoặc `RESUBMISSION`). Không có URL ảnh trong phản hồi (dịch vụ không biết tiền tố Gateway): quy ước đường ảnh ở `contracts/dish-image.md`.

### D30. Khóa và đồng thời

- **Chủ quán và Admin cùng một món**: mọi thao tác ghi liên quan một món lấy khóa dòng `dishes` (`SELECT ... FOR UPDATE` qua `@Lock(PESSIMISTIC_WRITE)` theo mã món) trước khi đọc trạng thái, rồi `@Version` cho các thao tác mang `version` (sửa, đổi giá, đổi danh mục). Admin duyệt, từ chối, gỡ kiểm trạng thái dưới khóa nên hai Admin cùng một món cho đúng một kết quả và người sau nhận `ALREADY_PROCESSED` (SC-006). Quyết định của Admin không bị yêu cầu sửa đồng thời ghi đè: nếu chủ quán sửa trước thì món đã `PENDING` hoặc `PENDING` mới, Admin vẫn quyết định trên trạng thái thật; nếu Admin duyệt hoặc từ chối trước thì quyết định làm `version` tăng, nên lần sửa mang `version` cũ nhận `409 STALE_VERSION` (FR-021, FR-038); chủ quán mở lại món rồi sửa bằng `version` mới thì món về `PENDING` (đúng spec).
- **Khóa quán không cần**: quán `APPROVED` không có đường quay lại trạng thái khác ở 004 và 005, nên kiểm "quán đã duyệt" chỉ cần đọc, không khóa dòng `restaurants` cho thao tác món.
- **Danh mục**: ghi danh mục (tạo, đổi tên, sắp xếp, xóa) khóa dòng `restaurants` của chủ quán (`findByOwnerIdForUpdate`, như 004) để việc "tập danh mục hiện có" của `order` và việc gán `display_order = max + 1` là nguyên tử. Ràng buộc duy nhất `uq_menu_categories_name_ci` là lưới chốt cho tên trùng đồng thời (bắt vi phạm theo tên ràng buộc → `CATEGORY_NAME_TAKEN`).
- **Xóa danh mục đúng lúc tạo hoặc sửa món gắn danh mục đó**: khóa ngoại ghép bảo đảm món không trỏ danh mục không còn hoặc của quán khác. Tạo món với danh mục vừa bị xóa: vi phạm khóa ngoại → `400 VALIDATION_ERROR` tại `categoryId`.
- Tạo món: không có dòng để khóa; ghi tệp ảnh trước, giao dịch DB sau, dọn bù trừ như D2 của 004.

### D31. Chuẩn hóa dữ liệu nhập

Đặt trong `InputNormalizer` (đã có cho điện thoại và tên): tên danh mục = bỏ khoảng trắng hai đầu rồi chuẩn hóa NFC (D19); tên món = bỏ khoảng trắng hai đầu; mô tả = bỏ khoảng trắng hai đầu, rỗng sau khi bỏ thì lưu `NULL`; lý do = bỏ khoảng trắng hai đầu. Giá: số nguyên đồng `1..10 000 000` (spec C8; CHECK `> 0` của `V1` chặn giá `0` và âm, trần chỉ ở mã); giá có phần thập phân, không phải số, hoặc vượt 64 bit báo `VALIDATION_ERROR` tại `price` (như `deliveryFee` ở 004, lỗi gắn dữ liệu báo riêng).

### D32. Thao tác không thay đổi gì — ĐÃ DUYỆT: thành công và giữ nguyên

Spec không nói gì về việc sửa món với giá trị y hệt hiện tại. Plan chọn cùng tinh thần "thao tác lặp lại thành công" của FR-024 và 004: sau khi kiểm `version` (nếu có) và quyền, nếu giá trị gửi lên **bằng** giá trị đang lưu (sửa nội dung không kèm ảnh mới và tên, mô tả không đổi; đổi giá thành đúng giá hiện tại; đổi danh mục thành đúng danh mục hiện tại) thì trả `200` với món hiện tại, **không** đổi trạng thái duyệt, không tăng `version`, không đưa món về chờ duyệt. Hệ quả: "gửi lại" món bị từ chối cần đổi ít nhất một trường (đúng Assumptions đã ghi: "muốn gửi lại thì sửa ít nhất một trường"); giao diện nên báo "chưa có thay đổi". Gửi kèm ảnh mới luôn tính là thay đổi (không so nội dung ảnh). Loại: trả `400` khi không thay đổi (giao diện chỉ bấm "Gửi lại" không kèm gì sẽ lỗi nhưng khó đọc), và xem mọi `PUT` là gửi lại (làm món đã duyệt biến mất vô cớ).

### D33. Phân trang

`page` từ 0 mặc định 0, `size` mặc định 20, tối đa 100; sai thì `400 VALIDATION_ERROR` tại `page` hoặc `size` (dùng `PageResponse.validate`). Áp dụng cho `GET /restaurants/me/dishes`, `GET /admin/dishes/pending`, `GET /admin/restaurants/{id}/dishes`. Trang vượt dữ liệu trả `content` rỗng (không lỗi).

### D34. Kiểm thử (khung; chi tiết ở `plan.md`)

PostgreSQL 16 thật qua Testcontainers, Tomcat thật, `java.net.http.HttpClient` (không MockMvc, không RestTemplate, không WebClient), kho tệp là thư mục tạm, như 004. Hai kịch bản đồng thời mới (hai Admin cùng món; sửa chồng nhau) dùng `ExecutorService`. Test mới cho `lower()` tiếng Việt, ổn định `submitted_at`, và Gateway (`DishRoutesTest`, route 6 MiB, đường ảnh công khai).

### D35. Kịch bản đầu-cuối `scripts/smoke-005.ps1`

Theo mẫu `scripts/smoke-004.ps1` (curl.exe, tệp thử trong thư mục tạm, JSON bằng tệp UTF-8 không BOM, thoát mã 0, 1, 2); bảng kịch bản ở `quickstart.md` mục 4. **Chỉ lập kế hoạch ở bước này, chưa viết script.**

### D36. Tài liệu khi xong 005

Cập nhật `docs/tien-do-thiet-ke-csdl.md` (thêm mục 14, **sửa mục 13.4** đang ghi "ảnh quán dự kiến làm cùng ảnh món ở 005"; ghi `V3`), `docs/phien-ban-cong-nghe.md` mục 8 (chạy lại `dependency:tree`, kỳ vọng không đổi), `README.md` nếu có đổi, hợp đồng Gateway 001 (D22 điểm 5), và (nếu cần) ghi vào kế hoạch 006 hai việc chuyển sang: xóa cache thực đơn khi thay đổi (spec C10) và giấy tờ món (UC24.5, spec C3).
