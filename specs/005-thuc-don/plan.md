# Implementation Plan: Thực đơn và kiểm duyệt món

**Branch**: `005-thuc-don` | **Date**: 2026-11-25 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/005-thuc-don/spec.md` (đã làm rõ ngày 2026-11-25: C1 đến C13 đều chốt; không sửa spec ở bước này).

## Summary

Thêm vào module `restaurant-service` đã có (không module mới) 22 thao tác HTTP: chủ quán đã duyệt quản lý **danh mục món** (liệt kê, tạo, đổi tên, sắp xếp, xóa) và **món ăn** (thêm kèm ảnh, xem danh sách và từng món, sửa tên, mô tả, ảnh, đổi giá, đổi danh mục, còn/hết món, xóa mềm, xem ảnh); Admin kiểm duyệt món (hàng chờ, chi tiết, ảnh, danh sách món theo quán, duyệt, từ chối, gỡ); và một đường **ảnh món công khai** chỉ phục vụ món đã duyệt. Dữ liệu dùng bảng `menu_categories`, `dishes` của `V1` (`dish_documents` giữ trống: giấy tờ món hoãn) cộng **migration `V3`** (một chỉ mục duy nhất tên danh mục không phân biệt hoa thường, hai cột `submitted_at`, `resubmitted` của `dishes`, một chỉ mục hàng chờ). Duyệt và từ chối món ghi `DishApproved`, `DishRejected` vào `outbox_events` cùng giao dịch (gỡ món không ghi sự kiện); chưa có job phát Kafka.

Điểm kỹ thuật chính (chi tiết ở [research.md](research.md), D19 đến D36):

1. **`V3`** (D19 đến D21): `uq_menu_categories_name_ci ON (restaurant_id, lower(name))`; đã **đo trên PostgreSQL 16.15 thật** của dự án: `lower()` đúng với chữ hoa có dấu tiếng Việt (`en_US.utf8`), nhưng không gộp dạng Unicode tổ hợp (NFD) với dựng sẵn (NFC), nên mã chuẩn hóa NFC; `submitted_at` (thời điểm gửi duyệt gần nhất, chỉ do mã tạo hoặc gửi lại ghi, bền với tính năng đánh giá về sau) và `resubmitted` (phân biệt "món mới" với "món sửa lại" sau khi FR-018 đã xóa thông tin xử lý cũ).
2. **Khóa dòng món** (D30): mọi thao tác ghi một món lấy `SELECT ... FOR UPDATE` trên `dishes`, cộng `@Version` và `version` do client gửi ở sửa, đổi giá, đổi danh mục. Ghi danh mục khóa dòng `restaurants` của chủ quán (như 004). Không khóa quán khi ghi món vì quán đã duyệt không có đường quay lại.
3. **Ảnh món** (D25): tự kiểm dấu hiệu đầu tệp JPEG, PNG (dùng lại `FileTypeDetector` của 004, từ chối PDF), tối đa 5 MiB, kho riêng `app.dish-images.dir`; tách lớp cơ sở `FileStore` khỏi `DocumentStorage` để dùng chung cách ghi `.part` rồi đổi tên nguyên tử và dọn bù trừ; **không thêm thư viện**.
4. **Phục vụ ảnh** (D22, D24): ba đường (công khai chỉ món `APPROVED`; chủ quán sở hữu; Admin); đường công khai `Cache-Control: public, max-age=60` kèm `ETag`, trình duyệt hỏi lại sau tối đa 60 giây; đường có đăng nhập `private, no-cache`.
5. **Gateway** (chỉ cấu hình, D22): luật vai trò **không đổi** (đã phủ); thêm route `restaurant-service-dish-upload` (6 MiB, `POST` và `PUT`), một đường công khai `/api/restaurant-service/dishes/{dishId:[0-9]+}/image` và route riêng không giới hạn tần suất cho đường đó (đã duyệt).
6. **Sự kiện** (D26): payload và khóa message ở [contracts/restaurant-events.md](contracts/restaurant-events.md).

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4 (như 004, `docs/phien-ban-cong-nghe.md`). Hibernate 7.4.13, PostgreSQL 16 (đo ở 16.15), Flyway 12.4.0.

**Primary Dependencies**: Không thêm dependency. Dùng nguyên bộ của 004: `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway` + `flyway-database-postgresql`, `postgresql`, `-actuator`, `spring-cloud-starter-netflix-eureka-client`. Kiểm loại ảnh bằng `FileTypeDetector` tự viết của 004 (D1 của 004, D25 ở đây); Apache Tika, `javax.imageio` không dùng. Sau khi xong chạy lại `.\mvnw -pl restaurant-service dependency:tree` và ghi `docs/phien-ban-cong-nghe.md` mục 8 (kỳ vọng không đổi).

**Storage**: PostgreSQL 16, `restaurant_db` (`restaurant_svc`): `V1`, `V2` giữ nguyên, **thêm `V3`**; Hibernate `ddl-auto=validate`. Kho ảnh món: thư mục `RESTAURANT_IMAGES_DIR` (Docker volume `restaurant_images`), tách khỏi kho giấy tờ.

**Testing**: JUnit Jupiter 6, Mockito, AssertJ, Testcontainers (`postgres:16`), Tomcat thật + `java.net.http.HttpClient` (như 004; không MockMvc cho test tích hợp, không RestTemplate, không WebClient). Test `api-gateway` giữ cách hiện có. Kịch bản đầu-cuối: `scripts/smoke-005.ps1` (kế hoạch ở `quickstart.md` mục 4).

**Target Platform**: Chạy từ IDE/`mvnw` trên Windows (VM option `-Duser.timezone=UTC`) hoặc Docker Compose (profile `gateway`, không publish cổng).

**Project Type**: Web service (microservice), thêm vào module Maven có sẵn; không frontend.

**Performance Goals**: Thêm món kèm ảnh 5 MiB dưới 5 giây (SC-001); Admin xử lý một món trong 3 lời gọi (SC-002); các thao tác còn lại dưới 1 giây ở điều kiện bình thường trên máy dev.

**Constraints**: Không sửa `V1`, `V2`; thay đổi cấu trúc chỉ ở `V3` (đã được spec FR-040 cho phép và bắt buộc cho chỉ mục tên danh mục). Không đọc database service khác; không gọi identity-service. Không giải mã JWT trong service. Không RestTemplate/WebClient. Không mở cổng ra ngoài Docker. Không ghi nội dung tệp, đường dẫn nội bộ hay thân yêu cầu vào log. Tên tệp lưu do hệ thống sinh, không chứa tên người dùng đặt. Không `ddl-auto` khác `validate`. Hai cột mới của `dishes` có `DEFAULT` để mã khác không bị vỡ khi chèn.

**Scale/Scope**: Đồ án một người; vài chục quán demo, vài trăm món. 22 endpoint; bốn bảng dùng (`menu_categories`, `dishes` đọc và ghi; `restaurants` đọc, khóa dòng khi ghi danh mục; `outbox_events` chỉ ghi). Không giới hạn số danh mục và số món mỗi quán (spec C8); danh mục có trần lý thuyết 32 767 do cột `display_order SMALLINT` (xem "Điểm cần bạn xem").

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Chỉ module `restaurant-service`; chỉ `restaurant_db`; `reviewed_by` là `Long` (tham chiếu logic tới `identity_db.users.id`), không khóa ngoại, không gọi identity-service; `ownerId` trong sự kiện lấy từ `restaurants.owner_id` cùng database. |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | `DishApproved`, `DishRejected` ghi `outbox_events` cùng giao dịch (Transactional Outbox, `MANDATORY`); chưa phát Kafka nên chưa có Idempotent Consumer (như 004). Không HTTP client nào (không OpenFeign, RestTemplate, WebClient). |
| III | Xác thực tập trung tại API Gateway | Đạt | Service không giải mã JWT, chỉ đọc `X-User-Id`, `X-User-Roles`; cổng 8084, 8085 không publish. Đường ảnh công khai là đường **chính xác** (một biến chữ số, không ký tự đại diện); service tự kiểm trạng thái món cho đường này, không tin Gateway. Không bí mật mới (chỉ thêm biến `RESTAURANT_IMAGES_DIR`, không phải bí mật). Thay đổi Gateway chỉ là cấu hình. |
| IV | Schema do Flyway quản lý | Đạt | Không sửa `V1`, `V2`; `V3` mới; `ddl-auto=validate`. Tiền `BIGINT` (`price` là `long`), thời gian `TIMESTAMPTZ` (`Instant`), trạng thái `VARCHAR + CHECK` map `@Enumerated(EnumType.STRING)`. Đối chiếu từng yêu cầu với SQL ở `data-model.md` mục 2: không mâu thuẫn; ba điều `V1` thiếu được `V3` bù. Test `FlywayMigrationTest` của 004 đang khẳng định "không `V3`" nên **phải sửa** ở 005. |
| V | Spec-Driven, từng bước có duyệt | Đạt | Plan dừng để bạn duyệt; không viết mã, không chạy `tasks` trước khi duyệt. Không làm Should/Could/Won't: loại trừ giấy tờ món (UC24.5), ảnh quán, mô tả, giờ mở cửa, cache, khách xem thực đơn, đánh giá, Flash Sale, job outbox, thông báo, giao diện, `DishRemoved`. |
| VI | Hỏi, không đoán | Đạt | Mọi lựa chọn ngoài những gì spec đã chốt được nêu phương án và phương án đã loại ở `research.md` và gom ở "Điểm cần bạn xem" bên dưới, **kể cả bốn điểm sinh viên đã duyệt riêng** (D22 điểm 4 giới hạn tần suất ảnh công khai; D21 thêm cột `submitted_at`; D25 kho ảnh riêng và tách `FileStore`; D32 thao tác không đổi gì). Phiên bản: chỉ dùng phiên bản đã có ở `docs/phien-ban-cong-nghe.md`; không thư viện mới. |

Kết quả sau Phase 1: không có vi phạm. Những điểm đã đo bằng PostgreSQL thật và đã đọc mã thật được ghi ở `research.md` mục 0.

## Quyết định (đã duyệt)

Chi tiết phương án và hệ quả ở [research.md](research.md) mục 1. Sinh viên đã duyệt: D21, D22 điểm 4, D25, D32 duyệt riêng; các mục còn lại theo plan này.

| Mã | Quyết định | Phương án đã loại | Duyệt riêng? |
|----|---------|-------------------|----------------|
| D19 | `V3` có chỉ mục `lower(name)`; mã chuẩn hóa NFC; test tiếng Việt trên PostgreSQL thật | Chỉ kiểm ở mã; cột sinh; `citext`; ICU không tất định; `unaccent` | Không (spec đã đòi) |
| D20 | Cột `resubmitted BOOLEAN` | Suy từ outbox; không xóa `reviewed_at`; so hai thời điểm; cột đếm | Không |
| D21 | Cột `submitted_at` + chỉ mục `(submitted_at, id)`, bỏ `idx_dishes_pending` | Dùng `updated_at` (đúng ở 005, mong manh trước tính năng đánh giá) | **Có**: lệch với câu "không cần cột mới" trong làm rõ C5 (sinh viên đã duyệt giữ `submitted_at`; câu C5 được đồng bộ với spec ở task T002 khi implement) |
| D22 | Không đổi luật vai trò; route tải ảnh `6MB` (`POST`, `PUT`); đường công khai `{dishId:[0-9]+}`; route ảnh công khai **bỏ giới hạn tần suất** | Giữ giới hạn tần suất; route giới hạn cao hơn | **Có** (điểm 4: giới hạn tần suất) |
| D23 | Không thêm đường nào cho Admin lấy mã quán | Thêm danh sách mọi quán (ngoài spec) | Chỉ ghi nhận khoảng trống |
| D24 | Ảnh công khai `public, max-age=60` + `ETag`; ảnh có đăng nhập `private, no-cache` | `no-store`, `max-age` dài, `immutable` | Không (spec giao cho plan chọn) |
| D25 | Kho ảnh riêng (`app.dish-images.dir`, volume `restaurant_images`), tách `FileStore`; xóa ảnh cũ sau commit | Chung thư mục với giấy tờ; sao chép lớp | **Có**: thêm volume Docker và sửa nhẹ lớp của 004 |
| D26 | `aggregate_type = 'Dish'`, `aggregate_id` = mã món; payload như hợp đồng | Dùng khóa mã nhà hàng | Không |
| D27 | Phân trang theo `id` tăng dần (hàng chờ theo `submitted_at, id`) | `created_at` giảm dần | Không |
| D28 | Tám mã lỗi mới, dùng lại mã của 004 ở chỗ cùng nghĩa | Gộp vào `RESTAURANT_STATE_INVALID` | Không |
| D29 | `PUT` multipart cho sửa món (đã kiểm Spring không chặn) | `POST .../update` | Không |
| D32 | Giá trị gửi lên y hệt hiện tại: `200`, không đổi gì | `400`; coi mọi `PUT` là gửi lại | **Có**: spec không nói |

## Project Structure

### Documentation (this feature)

```text
specs/005-thuc-don/
├── plan.md              # File này
├── research.md          # Phase 0: đối chiếu mã thật, đo PostgreSQL, quyết định D19 đến D36
├── data-model.md        # Phase 1: đối chiếu yêu cầu với SQL, V3, entity, vòng đời, khóa, truy vấn
├── quickstart.md        # Phase 1: chạy và kiểm từng user story, kế hoạch smoke-005
├── contracts/
│   ├── menu-api.md            # 14 thao tác của chủ quán (danh mục và món), bảng mã lỗi bổ sung
│   ├── admin-dish-api.md      # 7 thao tác của Admin (hàng chờ, chi tiết, ảnh, theo quán, duyệt, từ chối, gỡ)
│   ├── dish-image.md          # ba đường ảnh, quy tắc tệp, bộ nhớ đệm, ghi chú cho frontend
│   ├── restaurant-events.md   # DishApproved, DishRejected (outbox)
│   └── gateway-delta.md       # route tải ảnh, đường công khai, route ảnh không giới hạn tần suất, test
├── checklists/requirements.md
└── tasks.md             # Phase 2 (/speckit-tasks, KHÔNG tạo ở bước này)
```

### Source Code (repository root)

```text
database/restaurant-service/
└── V3__menu_categories_ci_and_dish_submission.sql   # MỚI (data-model.md mục 3)

restaurant-service/                          # module có sẵn
├── Dockerfile                               # thêm: mkdir + chown /data/restaurant-images
├── pom.xml                                  # không đổi (khối <resources> đã lấy V*.sql)
└── src/
    ├── main/
    │   ├── java/vn/giaodoan/restaurant/
    │   │   ├── menu/             # MỚI: MenuCategory, MenuCategoryRepository, Dish, DishStatus, DishRepository,
    │   │   │                     # DishRules (ma trận trạng thái, thuần túy), CategoryView, DishView, DishViewMapper,
    │   │   │                     # MerchantMenuCategoryController/Service, MerchantDishController/Service,
    │   │   │                     # DishWriter (giao dịch hẹp ghi món + dọn tệp), DishImageService, PublicDishImageController,
    │   │   │                     # các yêu cầu nhập (CategoryNameRequest, CategoryOrderRequest, DishForm, EditDishForm,
    │   │   │                     # PriceRequest, DishCategoryRequest, AvailabilityRequest)
    │   │   ├── admin/            # thêm: AdminDishController (/admin/dishes/**, /admin/restaurants/{id}/dishes),
    │   │   │                     # AdminDishService, PendingDishItem, AdminDishView, AdminRestaurantDishItem (ReviewRequest dùng lại)
    │   │   ├── storage/          # MỚI FileStore (tách từ DocumentStorage), DishImageStorage; DocumentStorage extends FileStore;
    │   │   │                     # FileTypeDetector dùng lại (lọc JPEG, PNG)
    │   │   ├── config/           # MỚI DishImageProperties (@ConfigurationProperties "app.dish-images": dir, maxFileBytes = 5 MiB)
    │   │   ├── outbox/           # MỚI DishEventWriter, DishApprovedPayload, DishRejectedPayload; OutboxEvent thêm hàm tạo theo aggregateType
    │   │   ├── restaurant/       # InputNormalizer thêm chuẩn hóa tên danh mục (NFC, bỏ khoảng trắng), mô tả, giá
    │   │   ├── security/         # RoleInterceptor KHÔNG đổi (luật đã phủ); thêm test
    │   │   └── web/              # ErrorCode thêm 8 mã (D28); PageResponse dùng lại
    │   └── resources/application.yml   # thêm app.dish-images.dir, max-file-bytes (5242880)
    └── test/java/vn/giaodoan/restaurant/ # xem "Chiến lược kiểm thử"

api-gateway/
├── src/main/resources/application.yml           # +2 route (dish-upload, dish-image), +1 đường công khai
├── src/test/resources/application-test.yml      # +1 đường công khai (danh sách bị thay thế)
└── src/test/java/vn/giaodoan/gateway/
    ├── security/DishRoutesTest.java             # MỚI
    ├── ratelimit/DishUploadRouteTest.java       # MỚI
    ├── ratelimit/DishImageRouteRateLimitTest.java # MỚI (D22 điểm 4 phương án A)
    └── mockservice/MockDownstreamController.java  # thêm các đường món

docker-compose.yml        # restaurant-service: biến RESTAURANT_IMAGES_DIR, volume restaurant_images
.env.example              # RESTAURANT_IMAGES_DIR
README.md                 # nhắc volume ảnh (nếu cần)
scripts/smoke-005.ps1     # kịch bản đầu-cuối (mẫu smoke-004.ps1); viết ở bước thực hiện
specs/001-nen-tang-he-thong/contracts/gateway-http.md   # chép mục 005 (gateway-delta.md mục 4)
docs/tien-do-thiet-ke-csdl.md   # mục 14 cho 005; sửa mục 13.4 (ảnh quán không còn "dự kiến ở 005")
docs/phien-ban-cong-nghe.md     # mục 8 sau dependency:tree
```

Không đổi `Dockerfile` của `api-gateway`, `discovery-server`, `identity-service` (không thêm module). Không đổi mã Java của Gateway hay identity-service.

**Structure Decision**: Không module mới; thêm gói `menu` và vài lớp vào các gói có sẵn của `restaurant-service`, theo cách chia theo nghiệp vụ của 004. Mã chính của 004 bị chạm: tách `FileStore` khỏi `DocumentStorage` (hành vi không đổi, test hiện có của `DocumentStorage` là lưới an toàn), thêm hàm tạo ở `OutboxEvent`, thêm hàm ở `InputNormalizer`, thêm mã ở `ErrorCode`, đổi `JsonValues` và hai hàm của nó thành `public`, thêm khóa `app.dish-images` ở `application.yml`; còn lại là tệp mới. Ngoài module chỉ có cấu hình Gateway, Docker, tài liệu và script.

### Chiến lược kiểm thử (khung, chi tiết ở `tasks.md`)

- **Đơn vị**: `DishRulesTest` (toàn bộ ma trận trạng thái của `data-model.md` mục 5, thuần túy), `CategoryNameNormalizerTest` (bỏ khoảng trắng, NFC, độ dài), `DishImageTypeTest` (JPEG, PNG nhận; PDF, chữ, rỗng, khai báo mâu thuẫn từ chối), `FileStoreTest`/`DishImageStorageTest` (`.part` rồi đổi tên nguyên tử, tên lưu `<UUID>.<jpg|png>` không chứa tên gốc, vượt 5 MiB dừng ngay, xóa bù trừ, khóa thoát thư mục gốc bị từ chối), `DocumentStorageTest` của 004 chạy lại không đổi, `RoleInterceptorTest` mở rộng (đường mới của chủ quán và Admin đòi vai trò; `/dishes/{id}/image` không đòi gì), `SecretMaskingToStringTest` (biểu mẫu mang ảnh không in nội dung), `DishEventPayloadTest`.
- **Tích hợp (PostgreSQL 16 thật, Flyway `V1`, `V2`, `V3` thật)**: `FlywayMigrationTest` (sửa: `V1`, `V2`, `V3` đều thành công, cột và chỉ mục của `V3` có, `idx_dishes_pending` không còn); **`CategoryNameCaseInsensitiveDbTest`** (đọc `datctype`; `lower()` các chữ hoa có dấu của bảng ở research D19; chỉ mục từ chối `Món chính`/`MÓN CHÍNH`/`món chính`, cho `Mon chinh` và quán khác; NFD khác NFC ở tầng SQL thuần, mã chuẩn hóa nên API từ chối); `MenuCategoryTest` (US5), `CreateDishTest` (US1, kể cả ảnh sai, biên 5 MiB), `DishListTest` (phân trang, thứ tự `id`, món xóa mềm vắng), `EditDishTest` (US3: về `PENDING`, `resubmitted`, lý do xóa, ảnh cũ bị xóa, không thay đổi thì `200`), `DishPriceAvailabilityDeleteTest` (US4, mọi ô của ma trận), `DishCategoryChangeTest` (C13), `AdminDishQueueTest` (US2: `requestType`, thứ tự, phân trang, món sửa lại xuống cuối), `ReviewDishTest` (duyệt, từ chối, gỡ, lý do, sự kiện), `AdminDishDetailTest` và `AdminRestaurantDishListTest` (FR-027, FR-027a), `DishImageServingTest` (ba đường, ma trận trạng thái, `ETag` 304 và 404, header an toàn, tệp mất, `POST` 405), `DishAtomicityTest` (SC-003), `DishEventTest` (FR-033, FR-034: đúng một sự kiện cùng giao dịch, rollback khi ghi sự kiện lỗi, gỡ không sự kiện, `ALREADY_PROCESSED` không sự kiện), `ConcurrentDishReviewTest` (hai Admin cùng món, SC-006), `ConcurrentDishEditTest` (hai tab sửa; Admin duyệt đúng lúc chủ quán sửa; xóa đúng lúc duyệt), `ConcurrentCategoryTest` (hai tạo trùng tên đồng thời), **`SubmittedAtStabilityTest`** (bất biến D21: xóa danh mục, cập nhật SQL `rating_*`, thao tác bị khóa không đổi `submitted_at`), `PausedRestaurantMenuTest` (C7), `UnapprovedRestaurantMenuTest` (FR-001), `PaginationValidationTest`, `MultipartPutTest` (xác nhận `PUT` multipart qua Tomcat thật, D29), `ManagementEndpointTest` của 004 chạy lại. SC-004 (món sửa, từ chối, gỡ, xóa không còn hiển thị với khách) được kiểm qua trạng thái món và đường ảnh công khai ở `DishImageServingTest`, `EditDishTest`, `DishSoftDeleteTest`, `RemoveDishTest`.
- **Gateway**: `DishRoutesTest`, `DishUploadRouteTest`, `DishImageRouteRateLimitTest` (mục 5 của `contracts/gateway-delta.md`); chạy lại `RestaurantRoutesTest`, `RestaurantUploadRouteTest`.
- **Đầu-cuối qua Gateway thật**: `scripts/smoke-005.ps1` chạy mọi bảng ở `quickstart.md` mục 3 (chạy thật: 356 kịch bản từ máy host, 353 ở chế độ Docker; xem `ket-qua-smoke.md`, `ket-qua-smoke-docker.md`); mục tiêu thoát mã 0.
- **Không hồi quy 004**: toàn bộ test của 004 (805 test của `restaurant-service`, 199 của `api-gateway`, 174 của `identity-service`) vẫn đạt; ngoại lệ có chủ ý duy nhất là `FlywayMigrationTest` được sửa vì có `V3`.

## Điểm cần bạn xem (ghi lúc lập kế hoạch: mâu thuẫn, khoảng trống, hệ quả; trạng thái ghi ở từng mục)

1. **Lệch với kết quả làm rõ C5**: bản đầu của spec ghi "không cần cột mới cho việc này (chỉ mục hàng chờ ở `V1` đã dựa trên thời điểm cập nhật)". Plan thêm `submitted_at` (D21) vì `updated_at` có thể bị tính năng đánh giá đẩy lên khi món đang chờ duyệt; FR-040 cho phép migration mới. **Đã đồng bộ ở T002**: sinh viên duyệt giữ `submitted_at`; câu C5 trong spec được sửa ở task T002 cho khớp D21.
2. **Giới hạn tần suất của ảnh công khai** (D22 điểm 4): sinh viên đã duyệt phương án A (bỏ giới hạn cho route ảnh); phương án B (giữ giới hạn, chấp nhận `429` khi tải hơn 20 ảnh dồn ở 006) không chọn.
3. **Khoảng trống: Admin không có cách lấy mã quán** cho FR-027a khi quán đã duyệt, không còn gì chờ, và chưa có món nào trong hàng chờ (D23). Không thêm đường (ngoài spec). Đường vào thực tế để gỡ món là chi tiết món theo mã và `restaurantId` trong hàng chờ món; một danh sách mọi quán cho Admin là việc của tính năng quản trị sau.
4. **`display_order SMALLINT`** của `menu_categories` có trần 32 767 trong khi spec chốt "không giới hạn số danh mục" (C8). Về mặt thực tế không ai tạo hàng chục nghìn danh mục; nếu vượt thì lỗi cơ sở dữ liệu (`500`). Có thể thêm kiểm tra tường minh trả `409`; chưa thêm vì nằm ngoài spec.
5. **NFC cho tên danh mục** (D19): spec nói "giống nhau sau khi bỏ khoảng trắng hai đầu và không phân biệt hoa thường"; plan thêm "chuẩn hóa NFC" để hai cách gõ cùng một chữ có dấu không lọt thành hai tên. Đó là chi tiết thực hiện, không đổi nghĩa spec.
6. **Thao tác không đổi gì** (D32) trả `200` không đổi trạng thái: spec không nói. Hệ quả: giao diện "Gửi lại" món bị từ chối phải đòi người dùng sửa ít nhất một trường.
7. **Đọc cũng đòi quán đã duyệt**: spec FR-001 nói "quản lý danh mục và món"; plan áp dụng cho cả đọc (danh sách, xem một món, xem ảnh qua đường chủ quán) để nhất quán với Story 1 kịch bản 4 ("thao tác với thực đơn" của quán chưa duyệt bị từ chối).
8. **Kho ảnh riêng và tách `FileStore`** (D25): thêm volume Docker `restaurant_images` và một refactor nhỏ lớp `DocumentStorage` của 004. Đã duyệt; phương án dùng chung kho giấy tờ (kèm tham số hóa giới hạn) không chọn.
9. **`FlywayMigrationTest` của 004 và các câu "không có `V3`" trong tài liệu 004** (`specs/004-nha-hang/plan.md`, `data-model.md`, `docs/tien-do-thiet-ke-csdl.md` mục 13.2 D9) trở thành cũ sau 005. Sửa test (bắt buộc); các câu trong tài liệu là lịch sử của 004, giữ nguyên và ghi mục 14 mới cho 005.
10. **Hệ quả đã chấp nhận ở spec, nhắc lại**: sự kiện món bị gỡ chưa có nên chủ quán chỉ thấy món `REMOVED` khi mở danh sách món; flashsale-service chưa tự gỡ món bị gỡ; xóa cache thực đơn và giấy tờ món chuyển sang tính năng sau (006 và sau đó); ghi vào kế hoạch 006 khi xong 005.
11. **Phân trang theo vị trí** (D27): dòng rời danh sách khi đang chuyển trang có thể làm sót một dòng; luôn mở lại trang 0 của hàng chờ sau mỗi quyết định.
12. **Không lưu tên tệp ảnh gốc** (bản đầu của FR-036 nói giữ tên gốc để hiển thị): 005 **không lưu** tên tệp gốc ở đâu cả, vì bảng `dishes` không có cột tên tệp (`image_url` chỉ giữ khóa `<UUID>.<jpg|png>`) và không màn hình nào cần hiển thị tên gốc (khác giấy tờ của 004 có cột `file_name`). Sinh viên đã xác nhận ở bước `/speckit-analyze`; FR-036 và mục Edge Cases của spec đã được sửa ngày 2026-12-01 thành "005 không lưu tên tệp gốc".

## Complexity Tracking

Không có vi phạm Constitution cần biện minh. Hai điểm lưu ý nhưng không phải vi phạm: (1) tách lớp cơ sở `FileStore` khỏi `DocumentStorage` của 004 (hành vi không đổi, có test); (2) thêm một route Gateway bỏ `RequestRateLimiter` cho đường ảnh công khai, đã duyệt (tiền lệ: route VNPay).
