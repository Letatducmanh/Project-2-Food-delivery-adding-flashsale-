# Research: Ảnh quán và mô tả quán (tính năng 007)

Mục 0 ghi những gì **đã đối chiếu trên mã thật của `main` (đã gồm 006)**, với tệp và vị trí. Mục 1 là lý do và phương án đã loại của từng quyết định D62–D79 (bảng tóm tắt ở [plan.md](plan.md)). Mục 2 là những điều **chưa đo** và cách đo khi triển khai.

## 0. Đối chiếu mã thật

### 0.1 Entity và cột

- `Restaurant.java` (dòng 16–22 và thân lớp) **không ánh xạ** `description`, `logo_url`, `cover_image_url`, `open_time`, `close_time`, `rating_avg`, `rating_count`, `search_text`; chú thích lớp nói rõ các cột đó cho phép NULL hoặc có mặc định nên `INSERT` không ánh xạ vẫn hợp lệ.
- `database/restaurant-service/V1__init_schema.sql` dòng 50–82: `description VARCHAR(1000)`, `logo_url VARCHAR(500)`, `cover_image_url VARCHAR(500)`, cả ba **cho phép NULL**, không `CHECK` nào chạm tới. Trigger `trg_restaurants_search_text` chỉ chạy `BEFORE INSERT OR UPDATE OF name` (dòng 87–89), nên đổi mô tả hay ảnh **không** chạy trigger và không đụng `search_text`. Chú thích cột (dòng 95, 100, 101): "Giới thiệu quán", "Ảnh đại diện quán", "Ảnh bìa".
- `dishes` đã có tiền lệ đặt khóa tệp vào cột tên `*_url`: bảng `dishes` có cột `image_url` (`V1` dòng 253) và `clean-test-data.ps1` dòng 325 đọc `select image_url from dishes`, trong khi entity `Dish` gọi nó là `imageKey`.
- `Restaurant.markUpdated` và `@PreUpdate touchUpdatedAt` (dòng 114–121) đã có; `@Version` tăng khi thực thể "đã đổi". `MerchantRestaurantService.laterThan` (dòng 394–397) bảo đảm `updated_at` luôn đổi nên `version` luôn tăng đúng 1.

### 0.2 Thao tác ghi của chủ quán ở 004

`MerchantRestaurantService` (đọc toàn bộ):

- `update` (dòng 201–234): kiểm dữ liệu (400, không đụng DB) → `lockMine` (`findByOwnerIdForUpdate`, chưa có quán → `404 RESTAURANT_NOT_FOUND`) → `requireCurrentVersion` (`409 STALE_VERSION`, **trước** trạng thái) → `PENDING` → `409 RESTAURANT_LOCKED` → ghi → `saveAndFlush` → `cacheInvalidator.invalidateAfterCommit` (dòng 230) → `findById` đọc lại. **Không có nhánh "không đổi gì"**: luôn tăng `version`.
- `setOperatingStatus` (dòng 314–333): có nhánh trả sớm "cùng trạng thái" (dòng 325–327) **trước** `saveAndFlush`, nên không ghi và không xóa đệm; lời gọi xóa đệm ở dòng 331.
- `resubmit` (dòng 346–374): không gọi xóa đệm (đã được 006 xác nhận là thao tác không công khai).

### 0.3 Ảnh món ở 005

- `DishForm`: `IMAGE_FIELD = "image"`; thông điệp `"Thiếu ảnh món"`, `"Ảnh không được rỗng"`, `DishImageStorage.IMAGE_TYPE_MESSAGE = "Ảnh phải là JPEG hoặc PNG"`, `"Ảnh vượt quá " + describeLimit` (5 MiB); `checkSize` → `413 PAYLOAD_TOO_LARGE` với `errors[].field = image`; `detectType` → `400 VALIDATION_ERROR` tại `image`. Hai hàm này là `static` **package-private** (dòng 134 và 141).
- `DishImageService`: `serve` mở luồng trước khi trả phản hồi; tệp mất → `500 IMAGE_FILE_MISSING` ("Không đọc được ảnh món"); tiêu đề `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `ETag` là `"<khóa tệp>"`; `Mode.PRIVATE` = `private, no-cache`, `Mode.PUBLIC` = `public, max-age=60`; `contentTypeOf` và `matches` là `static` package-private.
- `PublicDishImageController`: điều kiện (món `APPROVED`, chưa xóa) kiểm **trước** so `ETag`; mọi trường hợp khác `404`.
- `DishWriter`: `deleteUnlessCommitted(newKey)` đăng ký **trước mọi thao tác DB** (`afterCompletion` ≠ commit thì xóa tệp mới); `deleteAfterCommit(oldKey)` ở `afterCommit` (lỗi chỉ `log.warn`); `edit` có nhánh `UNCHANGED` trả sớm trước `saveAndFlush`; lời gọi xóa đệm đứng sau `saveAndFlush`.
- `MerchantDishService.edit` ghi tệp **ngoài** giao dịch, sau khi `guard.requireApproved` (đọc không khóa) đã qua; mọi `RuntimeException` sau khi ghi tệp đều xóa tệp mới.
- `FileStore`: `store` ghi `<UUID>.part` rồi `ATOMIC_MOVE` sang `<UUID>.<đuôi theo nội dung>`; `resolve(key)` chỉ chấp nhận khóa là con trực tiếp của gốc (`root.equals(resolved.getParent())`), nên **gốc có thể là bất kỳ thư mục nào**, kể cả thư mục con. `Files.createDirectories(root)` được gọi ở mỗi `store`, nên thư mục con tự được tạo.
- `DishImageProperties`: `app.dish-images.dir` (bắt buộc), `max-file-bytes` mặc định `5242880`. `application.yml` dòng 117–123 trỏ `dir` tới `${RESTAURANT_IMAGES_DIR:./data/restaurant-images}`; trong Compose là `/data/restaurant-images`, volume `restaurant_images` (`docker-compose.yml` dòng 199, 205, 226).
- `spring.servlet.multipart.max-file-size` và `max-request-size` đều `21MB` (`application.yml` dòng 32–36); `GlobalExceptionHandler` đổi `MaxUploadSizeExceededException` thành `413` không có `errors[]`.

### 0.4 Đọc công khai và đệm ở 006

- `PublicRestaurantQuery` (SQL, `NamedParameterJdbcTemplate`): `PAGE_COLUMNS` (dòng 51–52) là danh sách cột của danh sách quán; `DETAIL` (dòng 57–66) lấy chi tiết quán và loại hình **bằng một câu**; danh sách chạy `count` + trang + loại hình của trang (3 câu), cộng 1 câu chuẩn hóa từ khóa khi có `q`. Các điều kiện hiển thị viết hằng trong SQL (`PublicSql.RESTAURANT_VISIBLE = "r.approval_status = 'APPROVED'"`). Thêm cột vào `PAGE_COLUMNS` và `DETAIL` **không đổi số câu lệnh**.
- `PublicRestaurantItem`, `PublicRestaurantDetail` là `record`; `PublicRestaurantDetail.isComplete` kiểm các trường tham chiếu khác `null`. Chú thích nói: "thêm hoặc đổi trường thì phải tăng phiên bản phong bì đệm".
- `CacheEnvelope`: `static final int VERSION = 1` (package-private), `wrap` ghi `{"v":1,"data":…}`, `unwrap` trả rỗng khi `v` khác `VERSION`. `PublicCache` giữ **một** `CacheEnvelope` dùng cho cả chi tiết quán, thực đơn và (hàm `read`) danh sách loại hình. Bản có `v` khác bị coi là hỏng: `deleteBroken` xóa rồi đọc database và nạp lại.
- `PublicCacheInvalidator.invalidateAfterCommit(long)` ném `IllegalStateException` khi gọi ngoài giao dịch; script Lua tăng `restaurant:gen::{id}` rồi xóa **cả** `restaurant:detail::{id}` và `restaurant:menu::{id}`. Lỗi Redis chỉ `WARN`.
- `PublicCacheKeys.kind(dataKey)` (package-private) tách loại khóa trước `::`.

### 0.5 Phân quyền và lỗi

- `RoleInterceptor`: `RULES` gồm `/restaurants/me`, `/restaurants/me/**` (MERCHANT) và `/admin/**`: các đường mới dưới `/restaurants/me/...` được bảo vệ mà **không phải sửa gì**; thiếu `X-User-Id` → `401`, sai vai trò → `403`.
- `ErrorCode` đã có đủ: `VALIDATION_ERROR`, `PAYLOAD_TOO_LARGE`, `RESTAURANT_NOT_FOUND`, `RESTAURANT_LOCKED`, `STALE_VERSION`, `IMAGE_FILE_MISSING`, `INTERNAL_ERROR`. 007 **không thêm mã** (D69).
- `InputNormalizer.descriptionTooLong` đếm bằng `codePointCount` nhưng hằng giới hạn là `DESCRIPTION_MAX_LENGTH = 1000` của **món**; mô tả quán cần hằng 500 riêng (D74).

### 0.6 Gateway

`api-gateway/src/main/resources/application.yml`:

- Thứ tự route: `identity-service` → `restaurant-service-upload` (21MB; `POST` tới `/restaurants/me`, `/restaurants/me/documents/*`) → `restaurant-service-dish-upload` (6MB; `POST,PUT` tới `/restaurants/me/dishes` và `/restaurants/me/dishes/*`) → `restaurant-service-dish-image` (`GET` tới `/dishes/{dishId:[0-9]+}/image`, `*size`, **không** `*limit`) → `restaurant-service` (chung, `*size` 1MB và `*limit`) → các service khác.
- `app.gateway.public-paths` (dòng 161–181) có sáu mẫu của 002 và 001, `/cuisine-types`, ảnh món và bốn đường của 006; mẫu công khai khớp **mọi phương thức** (cảnh báo dòng 176–177).
- `app.gateway.role-rules` đã có `/restaurants/me` và `/restaurants/me/**` cho `MERCHANT`.
- `api-gateway/src/test/resources/application-test.yml` **không khai route** (dùng route thật của `application.yml`) nhưng **chép lại đủ** danh sách `public-paths` (dòng 12–25): hai mẫu mới phải thêm ở **cả hai** tệp.
- Test tương tự để bắt chước: `security/DishRoutesTest`, `security/PublicRestaurantRoutesTest`, `ratelimit/DishImageRouteRateLimitTest`, `ratelimit/DishUploadRouteTest`, `ratelimit/RestaurantUploadRouteTest`. `RequestSize` chỉ đọc `Content-Length` (chú thích `DishUploadRouteTest`).
- `specs/001-nen-tang-he-thong/contracts/gateway-http.md` dòng 85: đoạn cảnh báo nói "bốn đường trên chỉ có `GET`".

### 0.7 Test và script hiện có chạm tới thay đổi này

- `RestaurantIntegrationTest.cleanData` (`@BeforeEach`) gọi `emptyDir` **đệ quy** cho cả kho giấy tờ và kho ảnh món: tệp trong `restaurants/` được dọn mỗi test. `StoreState.filesIn` cũng duyệt đệ quy và chỉ lấy tệp thường, trả đường dẫn tương đối: test 005 vẫn đúng khi thư mục con tồn tại; test mới thấy tệp ảnh quán với tiền tố `restaurants/`.
- `TableDump.take` dùng `SELECT *`: ba cột đã nằm trong ảnh chụp từ trước khi ánh xạ, **không phải sửa**.
- Ghim danh sách trường (phải sửa, D77): `PublicCacheTest.envelopeData` (dòng 66–72, `assertThat(envelope.get("v").asInt()).isEqualTo(1)` và cắt chuỗi `{"v":1,"data":`); `PublicResponseAssertions` (cấm `description` ở mọi nơi trừ món trong thực đơn); `RESTAURANT_VIEW_FIELDS` ở `SubmitRestaurantTest` (dòng 47) và `ViewMyRestaurantTest` (dòng 37), được `AdminDetailTest` (dòng 68), `ReviewRestaurantTest` (dòng 104, 178), `ApprovedRestaurantEditTest` (dòng 98), `OperatingStatusTest` (dòng 104), `RejectedEditAndUploadTest` (dòng 110), `ResubmitTest` (dòng 81) dùng lại; `ViewMyRestaurantTest` dòng 294–297 (`doesNotContain("description", "logoUrl", …)`); `PublicRestaurantListTest` dòng 76; `PublicRestaurantDetailMenuTest` dòng 89.
- Các test **không** phải sửa dù đụng phong bì: `CacheEnvelopeTest` (dùng hàm tạo cũ, `v` 1), `CuisineTypeCacheTest` (`v` 1), `PublicCacheTest` dòng 182–183 (danh sách bản hỏng: `{"v":1,"data":{}}` và `{"v":2,"data":{"id":1}}` vẫn là bản hỏng với chi tiết quán `v` 2 vì thiếu trường; với thực đơn `v` 1 chúng vẫn hỏng như cũ), `CacheInvalidationTest` (`primeByHand` chỉ cần khóa tồn tại rồi bị xóa).
- Script: `clean-test-data.ps1` dòng 325–326 chỉ lấy `dishes.image_url`; `Get-HostFiles` và `Get-VolumeFiles` (`ls -1A /d`) **không đệ quy** nên sẽ coi thư mục con `restaurants` là một "tệp" tên lạ ở danh sách volume (cần sửa); `smoke-005.ps1` `Get-DirFileNames` dùng `-File` (bỏ thư mục con) nên **không bị ảnh hưởng**; `smoke-006.ps1` dòng 330–340 (`Find-Forbidden`) cấm `description` ngoài món (cần sửa).
- `scripts/seed-sample-data.ps1`: 12 quán `mau.quan01…12@example.com`; quán 12 "Hải Sản Biển Xanh" chỉ nộp hồ sơ, để `PENDING` (dòng 240); đã có `New-PlaceholderImage` sinh JPEG bằng `System.Drawing` (dòng 567), `Invoke-Multipart` (dòng 502), `Get-MyRestaurant` (dòng 648), `Approve-RestaurantAsAdmin`, `Set-Operating`.

## 1. Quyết định, lý do, phương án đã loại

### D62. Ánh xạ ba cột, không `V4`

**Quyết định.** Thêm vào `Restaurant`: `description` (`@Column(name = "description", length = 1000)`), `logoKey` (`@Column(name = "logo_url", length = 500)`), `coverKey` (`@Column(name = "cover_image_url", length = 500)`), cùng getter, setter. Hibernate quản lý chung `@Version` và `updated_at` với phần còn lại.

**Chứng minh không cần `V4`.**

1. Ba cột **đã có** ở `V1` với kiểu `VARCHAR` và cho phép NULL (mục 0.1). `ddl-auto=validate` chỉ kiểm tên và kiểu tương thích; ánh xạ `String` ↔ `VARCHAR` hợp lệ; `length` ở `@Column` không được `validate` đối chiếu chặt, và nó bằng đúng độ dài cột (1000, 500, 500).
2. Giới hạn nghiệp vụ nhỏ hơn giới hạn cột: mô tả tối đa **500** ký tự (đếm code point) trong khi cột `VARCHAR(1000)` đếm theo ký tự của PostgreSQL (code point, không phải đơn vị UTF-16), nên mọi mô tả hợp lệ vừa cột, kể cả emoji.
3. Khóa tệp là `<UUID>.<jpg|png>` = 36 + 1 + 3 = **40** ký tự, nhỏ hơn `VARCHAR(500)` rất nhiều.
4. Không cần `CHECK` mới: giới hạn 500 và ký tự điều khiển là quy tắc của service (FR-019); `U+0000` bị mã từ chối trước khi tới database (PostgreSQL không lưu được `U+0000`, và 006 đã có bài học `q=%00`).
5. Không cần chỉ mục: đọc ảnh và mô tả luôn theo khóa chính hoặc theo hàng đã lọc sẵn; cờ `IS NOT NULL` được tính trên các hàng đã chọn.
6. Dữ liệu cũ: ba cột đang NULL ở mọi quán, nghĩa đúng là "chưa có", không cần di chuyển.

**Ảnh hưởng tới mã và test hiện có.**

- Hibernate nay đưa ba cột (giá trị NULL) vào `INSERT` và `UPDATE` của `restaurants`: không đổi hành vi. `Restaurant.newPending` không đặt chúng.
- `RestaurantFixtures` (test) thêm ba hàm dựng (`description`, `logoKey`, `coverKey`) để test dựng quán có ảnh và mô tả; chỉ **thêm**, hàm cũ không đổi.
- `TableDump` (`SELECT *`) không đổi, và vì cột đã nằm trong ảnh chụp từ trước nên mọi so sánh "không đổi gì" của 004–006 vẫn đúng.
- `RestaurantView` thêm trường (D75), kéo theo sửa test E3, E4.

**Phương án đã loại.**

- *Ghi bằng SQL thẳng* (`@Modifying @Query` hay `JdbcTemplate`) để không đụng entity: bỏ qua `@Version`, nên không tăng `version` và không khóa lạc quan; phải tự làm lại cơ chế mà JPA đã có.
- *`V4` đổi tên `logo_url` → `logo_key`*: chỉ để đẹp tên; vẫn phải đổi cả `COMMENT` của `V1`, đụng database đang chạy, không có lợi ích chức năng. `dishes.image_url` đã đặt tiền lệ.
- *Thực thể phụ `@SecondaryTable` hoặc `@Embeddable`*: thêm lớp không cần thiết cho ba cột cùng bảng.

### D63. Bảy đường của chủ quán

**Quyết định.** Tiền tố `/restaurants/me`; mọi đường đòi `MERCHANT`; quán luôn suy ra từ `X-User-Id`.

| # | Đường | Việc | Thành công |
|---|-------|------|------------|
| M1 | `PUT /restaurants/me/logo` | đặt hoặc thay logo (`multipart/form-data`: `version`, `image`) | `200` `RestaurantView` |
| M2 | `DELETE /restaurants/me/logo?version=N` | xóa logo | `200` `RestaurantView` |
| M3 | `GET /restaurants/me/logo` | xem logo của mình | `200` byte ảnh, `304` |
| M4 | `PUT /restaurants/me/cover` | như M1 cho ảnh bìa | `200` |
| M5 | `DELETE /restaurants/me/cover?version=N` | như M2 | `200` |
| M6 | `GET /restaurants/me/cover` | như M3 | `200`, `304` |
| M7 | `PUT /restaurants/me/description` | đặt, sửa, xóa mô tả (JSON `{version, description}`) | `200` `RestaurantView` |
| (004) | `GET /restaurants/me` | **thêm** `description`, `hasLogo`, `hasCover` | `200` |

**Lý do.** Logo và ảnh bìa độc lập nên mỗi cái một đường (khớp C3: tên phần tệp luôn là `image`, đường nào lỗi thì biết ảnh nào lỗi). `PUT` là thay thế idempotent của tài nguyên con, giống `PUT /restaurants/me/operating-status`; `DELETE` xóa chính tài nguyên đó; `GET` xem lại. Mô tả là một giá trị nên đặt, sửa, xóa gộp vào một `PUT` (xem D65). Tất cả trả hồ sơ quán mới nên giao diện thấy `version` mới và cờ ngay.

**Phương án đã loại.**

- *Một đường `/restaurants/me/images/{logo|cover}`*: thêm một biến đường dẫn phải kiểm giá trị, và đường Gateway cần mẫu `{kind:logo|cover}`; hai đường rõ ràng đơn giản hơn.
- *`POST` để đặt ảnh*: không idempotent; thay ảnh là `PUT` tự nhiên.
- *Mở rộng `PUT /restaurants/me` (004) để nhận mô tả*: đường đó **bắt buộc đủ** tên, điện thoại, địa chỉ, loại hình và luôn tăng `version`; thêm mô tả vào đây đổi hợp đồng 004 và buộc mọi giao diện gửi lại toàn bộ hồ sơ chỉ để sửa một câu giới thiệu. Spec cũng yêu cầu ba thứ độc lập.

### D64. `version` ở `DELETE` là tham số truy vấn

**Vấn đề.** FR-007 đòi mọi thao tác ghi kiểm `version` như 004, kể cả xóa; nhưng `DELETE` không có thân tiện lợi, và xóa món ở 005 **không** đòi `version`.

**Quyết định (CẦN DUYỆT).** `DELETE /restaurants/me/logo?version=N`. Thiếu, không phải số nguyên không âm vừa 64 bit, hoặc gửi lặp → `400 VALIDATION_ERROR` tại `version` ("Thiếu số phiên bản hoặc không hợp lệ", cùng thông điệp của 004 và 005). `version` lệch → `409 STALE_VERSION` (đứng **trước** trạng thái hồ sơ).

**Lý do.** Hai tab cùng mở hồ sơ: tab A xóa logo, tab B (chưa tải lại) cũng xóa logo hoặc thay logo bằng ảnh khác; không có `version` thì tab B vô tình thành công đè lên thay đổi tab A không nhìn thấy. Spec Story 1 kịch bản 8 yêu cầu đúng một trong hai thành công.

**Phương án đã loại.**

- *Thân JSON cho `DELETE`*: RFC 9110 không cấm nhưng nhiều proxy và client bỏ thân của `DELETE`; Gateway Spring Cloud và `curl` đều xử lý được nhưng `HttpClient.BodyPublishers` của test và `Invoke-WebRequest` của PowerShell cần cách riêng; tránh rủi ro.
- *Tiêu đề `If-Match`*: sẽ là quy ước mới duy nhất của dự án (004 và 005 đưa `version` trong thân hoặc biểu mẫu).
- *Không đòi `version` (như xóa món 005)*: trái FR-007 và Story 1 kịch bản 8. Khác 005 vì món có khóa dòng riêng và xóa mềm là thao tác thô; ảnh quán nằm chung dòng `restaurants` có `version` dùng chung (spec, Assumptions).

### D65. Một đường `PUT` cho mô tả; `description` vắng hoặc `null` là `400`

**Quyết định (CẦN DUYỆT).** `PUT /restaurants/me/description` với thân JSON `{"version": <số>, "description": "<chuỗi>"}`. Sau chuẩn hóa (D74), chuỗi trống nghĩa là **xóa mô tả** (FR-003), lưu `NULL`. Trường `description` **vắng** hoặc `null` → `400 VALIDATION_ERROR` tại `description` ("Thiếu mô tả; gửi chuỗi rỗng để xóa"). Thân thiếu hẳn hoặc không phải JSON → `400` như `operating-status` (không phải `415`), bằng cách không khai báo `consumes` và `@RequestBody(required = false)`.

**Lý do.** FR-003 viết "mô tả trống sau chuẩn hóa MUST được coi là xóa", nên một đường đủ; thêm `DELETE` chỉ làm gấp đôi bề mặt, test và điểm xóa đệm. Vắng trường là lỗi của client (thường do gõ sai tên trường) và hậu quả "xóa mất mô tả" quá nặng so với lỗi gõ; ở 005, `EditDishForm` nhận vắng = xóa vì đó là biểu mẫu thay toàn bộ tên và mô tả.

**Phương án đã loại.**

- *Thêm `DELETE /restaurants/me/description?version=N`*: tiện cho giao diện nhưng thừa; có thể thêm sau không đổi gì cũ.
- *Vắng hoặc `null` = xóa (như mô tả món 005)*: đã nêu ở trên. **Nếu sinh viên muốn theo 005, chỉ cần đổi thông điệp và nhánh này; không đổi cấu trúc.**
- *Đọc `description` bằng `String` thay `JsonNode`*: Jackson có thể ép số hoặc mảng thành chuỗi ở một số cấu hình; dùng `JsonNode` và kiểm `isString()` (như `JsonValues` của 004) để `123` hay `["x"]` là `400` tại `description`.

### D66. Thứ tự kiểm và giao dịch

**Quyết định (theo mẫu `MerchantRestaurantService.update` của 004 và `MerchantDishService.edit`, `DishWriter.edit` của 005).**

Đường ảnh (M1, M4):

1. `RoleInterceptor`: `401`, `403`.
2. `version` (biểu mẫu: chữ số, 1–18 ký tự) và sự có mặt của `image`: gom lỗi thành **một** `400` tại `version`, `image` (như `EditDishForm.validateFields`).
3. Kích thước ảnh > 5 MiB: `413 PAYLOAD_TOO_LARGE` tại `image`.
4. Ảnh rỗng hoặc loại theo nội dung thật không phải JPEG, PNG, hoặc `Content-Type` khai báo mâu thuẫn: `400` tại `image`.
5. Quán có tồn tại (đọc **không khóa** theo chủ quán): không → `404 RESTAURANT_NOT_FOUND`. (Để không ghi tệp cho yêu cầu chắc chắn lỗi; giống `guard.requireApproved` ở 005.)
6. Ghi tệp vào kho (ngoài giao dịch).
7. Giao dịch của `RestaurantMediaWriter`: đăng ký xóa tệp mới nếu không commit **trước mọi thao tác DB** → khóa dòng (`findByOwnerIdForUpdate`; `404` nếu quán biến mất) → `version` lệch → `409 STALE_VERSION` → `PENDING` → `409 RESTAURANT_LOCKED` → đặt khóa tệp, `markUpdated(laterThan(...))`, `saveAndFlush` → `invalidateAfterCommit` → đăng ký xóa tệp cũ sau commit → đọc lại bằng `findById` → trả.

Đường xóa ảnh (M2, M5): bước 1, 2 (chỉ `version`, từ tham số truy vấn); không có bước 3, 4, 6; bước 5 gộp vào khóa dòng; giao dịch: khóa dòng (`404`) → `version` → `PENDING` → **nếu ảnh đó chưa có: trả hồ sơ hiện tại, không ghi, không xóa đệm (C2)** → đặt `NULL`, `saveAndFlush`, xóa đệm, xóa tệp cũ sau commit.

Đường mô tả (M7): bước 1, rồi kiểm và chuẩn hóa mô tả (400 tại `description`, D74), rồi giao dịch như trên với nhánh "không đổi gì" khi mô tả đã chuẩn hóa **bằng** giá trị đang lưu (kể cả cả hai đều `NULL`).

**Lý do.** `STALE_VERSION` đứng trước `RESTAURANT_LOCKED` là cách 004 (`update` dòng 206–210) và 005 (`DishWriter.edit`). Nhánh "không đổi gì" đứng sau cả hai vì chỉ ý nghĩa khi người gọi **được phép** ghi; quán `PENDING` xóa ảnh chưa có vẫn nhận `RESTAURANT_LOCKED`, không phải `200`. Ghi tệp trước, DB sau: nếu DB hỏng thì ảnh cũ vẫn dùng được và tệp mới bị dọn (Story 1 kịch bản 9).

**Ca đồng thời (hai tab, cùng `version` 5).** Cả hai qua bước 1–5 và ghi tệp riêng. Giao dịch thứ nhất khóa dòng, thành công, `version` thành 6, commit, xóa tệp cũ. Giao dịch thứ hai chờ khóa, đọc `version` 6, `STALE_VERSION`, rollback, `afterCompletion` xóa tệp mới của nó. Còn đúng một ảnh. Logo và sửa mô tả song song cũng vậy vì chung `version`.

**Khác 004.** `PUT /restaurants/me` luôn tăng `version`; các đường mới không tăng khi không đổi gì (FR-007, C2). Giống `setOperatingStatus` (004) và `DishRules.UNCHANGED` (005).

**Phương án đã loại.**

- *Ghi tệp trong giao dịch sau khi khóa dòng*: giữ khóa dòng suốt thời gian ghi 5 MiB, chặn mọi thao tác ghi khác của quán và (qua `findByIdForUpdate` của Admin) cả duyệt; ghi ngoài giao dịch là cách 005 đã chọn (D2 của 004).
- *Bỏ bước 5 (đọc không khóa)*: vẫn đúng nhưng yêu cầu "không có quán" sẽ ghi và xóa 5 MiB vô ích.
- *Kiểm `PENDING` và `version` ở bước 5*: kết quả giống; thêm đường mã và tổ hợp test nhưng chỉ tiết kiệm một lần ghi tệp. Để dưới khóa (chuẩn xác) là đủ.

### D67. Kho ảnh quán là thư mục con `restaurants/`

**Quyết định (CẦN DUYỆT).** `RestaurantImageStorage extends FileStore` với gốc `app.dish-images.dir` + `restaurants`, giới hạn `app.dish-images.max-file-bytes`; nhãn log "ảnh quán". Không thêm thuộc tính cấu hình, không đổi `docker-compose.yml` (thư mục con nằm trong volume `restaurant_images` đã mount). Tên tệp `<UUID>.<jpg|png>` do `FileStore.store` sinh; **tên tệp gốc không lưu ở đâu**; không bao giờ ghi khóa hay đường dẫn vào log hay thân lỗi (kế thừa từ `FileStore`).

**Lý do.**

- Spec FR-005 đòi "kho ảnh riêng như ảnh món (cùng cơ chế, cùng cách cấu hình thư mục, quản lý bằng volume riêng của service)": thư mục con trong **cùng cấu hình và cùng volume** thỏa cả hai.
- Tách kiểu giúp không bao giờ nhầm: `DishImageStorage.delete(key)` không thể xóa ảnh quán và ngược lại; SC-006 ("số tệp trong kho khớp số quán có ảnh") kiểm đơn giản: đếm tệp trong `restaurants/` so với số cột ảnh khác NULL.
- Script `smoke-005.ps1` liệt kê **không đệ quy** nên không thấy thư mục con: không bị ảnh hưởng (mục 0.7). `clean-test-data.ps1` phải sửa (D76) nhưng đây là chỗ duy nhất.

**Phương án đã loại.**

- *Dùng thẳng `DishImageStorage` và cùng thư mục*: không đổi gì ở script và volume, nhưng trộn hai loại tệp một thư mục phẳng; phát hiện tệp mồ côi phải ghép hai bảng; không có hàng rào kiểu.
- *Thuộc tính và volume mới (`app.restaurant-images.dir`, `restaurant_restaurant_images`)*: đúng nghĩa "kho riêng" nhất nhưng đổi Compose, `.env.example`, `Dockerfile` và cấu hình test chỉ để lấy lợi ích mà thư mục con đã cho.
- *Thư mục con theo mã quán (`restaurants/{id}/…`)*: `FileStore.resolve` chỉ nhận khóa là con trực tiếp của gốc; phải sửa lớp cơ sở của 004, 005.

### D68. Dùng lại kiểm ảnh của 005 (đổi phạm vi truy cập)

**Quyết định (CẦN DUYỆT).** `RestaurantImageForm` (mới) gọi `DishForm.checkSize` và `DishForm.detectType`; `RestaurantImageService` gọi `DishImageService.contentTypeOf` và `matches`. Bốn hàm đó đổi từ package-private sang `public static`; **không đổi thân hàm**. Thông điệp "Thiếu ảnh" (chỉ thiếu phần tệp) là chuỗi mới `"Thiếu ảnh"` vì `"Thiếu ảnh món"` sai ngữ cảnh; các thông điệp còn lại ("Ảnh không được rỗng", "Ảnh phải là JPEG hoặc PNG", "Ảnh vượt quá 5 MiB") dùng nguyên văn theo C3.

**Lý do.** Một nơi giữ quy tắc "JPEG, PNG theo nội dung thật, khai báo mâu thuẫn bị từ chối, octet-stream coi như không khai báo" nên khỏi trôi lệch giữa ảnh món và ảnh quán. Đổi phạm vi truy cập không thể làm hỏng test 005.

**Phương án đã loại.**

- *Sao chép ~25 dòng*: zero chạm vào 005 nhưng hai bản chép sẽ lệch khi sửa một bên.
- *Rút ra `ImageUploadChecks` dùng chung và để `DishForm` gọi lại*: sạch hơn nhưng di chuyển mã 005 (rủi ro hồi quy lớn hơn nhiều so với lợi ích ở tính năng nhỏ).

### D69. Phục vụ ảnh và lỗi "không có ảnh"

**Quyết định (CẦN DUYỆT về mã lỗi).** `RestaurantImageService.serve(String key, long restaurantId, Mode mode, String ifNoneMatch)` dùng lại `DishImageService.Mode` (`PRIVATE`, `PUBLIC`), tiêu đề y hệt `DishImageService.serve`, `ETag` là `"<khóa tệp>"`. Tệp mất khỏi kho → `500 IMAGE_FILE_MISSING` với thông điệp "Không đọc được ảnh quán" (log ghi mã quán, không ghi khóa). Quán không có ảnh đó, hoặc không được xem: `404 RESTAURANT_NOT_FOUND`.

- Đường công khai: thông điệp "Không tìm thấy ảnh quán"; **cùng một thân lỗi** cho quán không tồn tại, `PENDING`, `REJECTED`, chưa có ảnh đó, mã không phải số.
- Đường của chủ quán (M3, M6): quán chưa nộp hồ sơ → "Bạn chưa nộp hồ sơ nhà hàng" (như 004); đã có quán nhưng chưa có ảnh → "Quán chưa có logo" hoặc "Quán chưa có ảnh bìa", cùng code `RESTAURANT_NOT_FOUND`.

**Lý do.** Spec C3 và `public-api.md` mục 7 của 006 đều chủ trương không thêm mã lỗi; D55 của 006 đã dùng lại `RESTAURANT_NOT_FOUND`. Giao diện chủ quán biết quán có ảnh hay không từ `hasLogo`, `hasCover` nên không cần phân biệt bằng mã.

**Phương án đã loại.**

- *Mã mới `IMAGE_NOT_FOUND`*: rõ ràng hơn ở đường của chủ quán, nhưng phải sửa `ErrorCode`, hợp đồng lỗi 004 mục 17, và phân tách "không có ảnh" với "không tìm thấy quán" ở đường công khai sẽ lộ quán có tồn tại và đã duyệt (trái FR-012).
- *Dùng `DISH_NOT_FOUND`*: sai ngữ nghĩa.
- *Mở rộng `DishImageService.serve` nhận nguồn khóa trừu tượng*: đụng mã 005 nhiều hơn D68; hơn nữa phục vụ ảnh chỉ ~20 dòng nên chép lớp riêng ít rủi ro hơn.

**Đường công khai.** `PublicRestaurantImageController` (gói `publicview`): `GET /restaurants/{id}/logo` và `GET /restaurants/{id}/cover`; `id` là chữ số vừa 64 bit (như `PublicRestaurantController.restaurantId`; `007` là `7`). Truy vấn bằng SQL một câu theo khóa chính: `SELECT logo_url FROM restaurants r WHERE r.id = :id AND r.approval_status = 'APPROVED'` (và `cover_image_url` cho ảnh bìa), điều kiện hiển thị viết **hằng** như `PublicSql.RESTAURANT_VISIBLE`; kết quả `NULL` hoặc không có dòng đều là "không tìm thấy". Điều kiện kiểm **trước** so `ETag`, nên quán ẩn không bao giờ nhận `304`. `Cache-Control: public, max-age=60`. `HEAD` đi cùng `GET`; phương thức khác `405`. Không đệm Redis (như ảnh món): ảnh quán thay hoặc xóa thấy ngay (trong 60 giây ở trình duyệt, Story 3 kịch bản 8).

### D70. Gateway

Chi tiết ở [contracts/gateway-delta.md](contracts/gateway-delta.md). Tóm tắt:

- `app.gateway.public-paths` (**cả** `application.yml` **và** `application-test.yml`): `/api/restaurant-service/restaurants/{id:[0-9]+}/logo` và `/api/restaurant-service/restaurants/{id:[0-9]+}/cover`.
- Route `restaurant-service-restaurant-image` (`Path` hai mẫu trên, `Method=GET`, `StripPrefix=2`, `*size`; **không** `*limit`), đặt cạnh route ảnh món và **trước** route chung.
- Route `restaurant-service-restaurant-image-upload` (`Path` `/restaurants/me/logo`, `/restaurants/me/cover`; `Method=PUT`; `RequestSize` `6MB`; `*limit`), đặt cạnh `restaurant-service-dish-upload` và trước route chung. 6 MiB = 5 MiB ảnh + khoảng 1 MiB phần biểu mẫu, đúng cách tính của D22 (005). `PUT /restaurants/me/description` (thân nhỏ) và mọi `DELETE`, `GET` giữ route chung 1MB.
- **Không đổi `role-rules`**: `/restaurants/me/**` đã đòi `MERCHANT`.

**Phương án đã loại.** *Thêm hai đường vào `restaurant-service-dish-upload`*: tên route nói "dish", và `Method=POST,PUT` sẽ nhận `POST` 6 MiB tới `/me/logo` rồi service mới trả `405`; route riêng chỉ `PUT` chính xác hơn. *Mẫu `{kind:logo|cover}`*: một mẫu nhưng thêm biểu thức chính quy cần test; hai mẫu liệt kê đủ đơn giản.

### D71. Phản hồi công khai, không thêm câu SQL

**Quyết định.** Chi tiết ở [contracts/public-api-delta.md](contracts/public-api-delta.md).

- `PublicRestaurantItem` (P1) thêm `boolean hasLogo` **ở cuối**; câu `PAGE_COLUMNS` thêm `(r.logo_url IS NOT NULL) AS has_logo`. Câu `RANK_ORDER` và `ORDER_AND_PAGE` không đổi.
- `PublicRestaurantDetail` (P3) thêm `boolean hasLogo`, `boolean hasCover`, `String description` **ở cuối**; câu `DETAIL` thêm `(r.logo_url IS NOT NULL) AS has_logo`, `(r.cover_image_url IS NOT NULL) AS has_cover`, `r.description`. `description` là `null` (trường có mặt, giá trị `null`) khi quán chưa có mô tả, giống `description` của món trong thực đơn.
- P2 (tìm món) và P4 (thực đơn) **không đổi**.
- Số câu SQL cố định của 006 giữ nguyên: P1 3 (4 khi có `q`), P2 3, P3 1, P4 2.
- Mọi trường cũ giữ tên, kiểu, thứ tự tương đối; trường mới nối ở cuối bản ghi nên JSON chỉ **dài thêm**.

**Phương án đã loại.** *Cờ qua câu truy vấn riêng*: tăng số câu. *Trả cả đường ảnh*: lộ cấu trúc nội bộ; giao diện ghép từ `id` theo hai đường công khai (như ảnh món). *Trả `description` ở danh sách*: spec C-Story 3 kịch bản 3 nói danh sách không có mô tả.

### D72. Phong bì `v` theo loại khóa

**Quyết định (CẦN DUYỆT).** `CacheEnvelope` nhận phiên bản qua hàm tạo mới `CacheEnvelope(JsonMapper, int version)`; hàm tạo cũ `CacheEnvelope(JsonMapper)` giữ `version = 1` (để `CacheEnvelopeTest` không phải sửa). `PublicCache` giữ hai phong bì: loại `restaurant:detail` dùng `v = 2`, mọi loại khác dùng `v = 1`; chọn bằng `PublicCacheKeys` (hàm tĩnh theo loại khóa). Bản chi tiết quán `v = 1` còn trong Redis sau khi triển khai bị coi là hỏng: `deleteBroken` xóa rồi đọc database và nạp lại bản `v = 2` (FR-015).

**Lý do.** FR-015 chỉ đòi tăng `v` của chi tiết quán. Chung một hằng thì tăng lên 2 làm **hỏng luôn** thực đơn (không đổi) và loại hình (không đổi): 24 giờ cache loại hình bị bỏ vô cớ, và buộc sửa `CacheEnvelopeTest`, `CuisineTypeCacheTest`, `PublicCacheTest` cho nhiều chỗ hơn.

**Triển khai trên nhiều bản chạy cùng lúc.** Chỉ có một bản `restaurant-service` trong đồ án. Nếu có hai bản (cũ và mới) dùng chung Redis, bản cũ sẽ coi bản `v = 2` là hỏng và xóa; bản mới coi bản `v = 1` là hỏng và xóa: đúng về dữ liệu nhưng đệm mất tác dụng cho tới khi chỉ còn một bản. Chấp nhận, ghi ở "hạn chế".

**Phương án đã loại.** *Tăng `VERSION` chung*; *đổi tên khóa (`restaurant:detail2::`)*: bản cũ nằm nguyên tới hết TTL 10 phút và `PublicCacheInvalidator` (script cố định ba khóa) phải đổi; trái FR-015 ("bản cũ MUST bị bỏ").

**Hai điểm kiểm tra khi triển khai.** (a) `PublicRestaurantDetail.isComplete` không thể đòi `description` khác `null` (hợp lệ khi quán chưa có mô tả); (b) bộ đọc chặt của `CacheEnvelope` có từ chối bản `v = 2` **thiếu** `hasLogo` hay `hasCover` (kiểu nguyên thủy) hay không: các test `aDetailValueMissingAFieldIsReplaced` của 006 cho `id`, `ratingCount`, `deliveryFee` cho thấy bộ đọc từ chối trường nguyên thủy thiếu; test mới `PublicDetailCacheVersionTest` kiểm cho `hasLogo`, `hasCover`. Nếu không từ chối, dùng `Boolean` và kiểm `nonNull` trong `isComplete`.

### D73. Điểm xóa đệm

Bảng đầy đủ ở [data-model.md](data-model.md) mục 4.

**Quyết định.** `RestaurantMediaWriter` có sáu hàm công khai (`setLogo`, `clearLogo`, `setCover`, `clearCover`, `setDescription`, `clearDescription`); mỗi hàm tự gọi `cacheInvalidator.invalidateAfterCommit(restaurantId)` **một lần**, ngay sau `saveAndFlush` và **sau** nhánh trả sớm "không đổi gì" (nên nhánh đó không gọi). Phần dùng chung (khóa dòng, kiểm `version`, kiểm `PENDING`, đăng ký xóa tệp) nằm ở hàm riêng tư; **lời gọi xóa đệm không đặt ở hàm dùng chung**, để mỗi điểm bỏ riêng được khi kiểm đột biến.

**Ghi chú.** Script xóa đệm của 006 luôn xóa **cả** chi tiết và thực đơn (D42) nên mỗi lần ghi mới cũng làm mất đệm thực đơn dù thực đơn không đổi: tốn một lần đọc lại, chấp nhận (Điểm cần xem lại số 8).

**Phương án đã loại.** *Một hàm chung `applyImage(slot, key)` gọi xóa đệm một lần*: ít mã hơn nhưng bỏ lời gọi sẽ làm đỏ cả W18–W21 chung một test, không chứng minh được từng thao tác. *Xóa đệm ở controller hoặc service ngoài giao dịch*: trái D44 (phải sau commit và trong cùng giao dịch đăng ký).

### D74. Chuẩn hóa mô tả quán

**Quyết định (CẦN DUYỆT thứ tự và phạm vi).** Thêm vào `InputNormalizer` (lớp thuần, không phụ thuộc Spring):

1. `null` đầu vào không xảy ra (D65 đã chặn).
2. Đổi mọi `\r\n` thành `\n`.
3. Nếu còn ký tự có `Character.getType == CONTROL` (nhóm Unicode `Cc`: U+0000–U+001F, U+007F–U+009F) khác `\n` (U+000A): lỗi "Mô tả không được chứa ký tự điều khiển (kể cả tab)" tại `description`. Kiểm trên **cả chuỗi, trước khi cắt khoảng trắng**. Hệ quả: `\r` đứng riêng, tab ở đầu hay cuối, NUL, `U+0085` bị từ chối; `" abc\n"` vẫn qua và được cắt.
4. `String.strip()` hai đầu (khoảng trắng Unicode theo `Character.isWhitespace`).
5. Trống → `NULL` ("xóa").
6. Đếm `codePointCount` > **500** → lỗi "Mô tả tối đa 500 ký tự" tại `description` (xuống dòng tính một ký tự).

Một hàm trả kết quả gồm `value` (có thể `null`) và danh sách lỗi (`List<FieldError>`); `MerchantRestaurantMediaService` ném `400 VALIDATION_ERROR`. Hằng mới `RESTAURANT_DESCRIPTION_MAX_LENGTH = 500` để không đụng `DESCRIPTION_MAX_LENGTH = 1000` của món.

**Tái dùng `InputNormalizer`?** Chỉ **chung lớp tiện ích**, không chung hàm: `dishDescription` và `descriptionTooLong` mã cứng 1000 và không nhận `\n`/ký tự điều khiển như C4. Dùng `InputNormalizer.text` (cắt) nếu hợp.

**Lý do thứ tự.** FR-003 viết "kiểm sau bước đổi `\r\n` thành `\n`, trước khi ghi" và nói tab bị từ chối; nếu cắt trước thì `"abc\t"` thành `"abc"` và tab không bị từ chối như spec. Kiểm trên cả chuỗi là cách đọc chặt nhất của spec.

**Phương án đã loại.** *Cắt trước rồi mới kiểm*: nới hơn spec ở hai đầu chuỗi. *Loại cả `Cf` và U+2028, U+2029*: chặn chữ đảo chiều U+202E và ký tự rộng bằng không (rủi ro giả mạo hiển thị), nhưng spec chỉ nêu "ký tự điều khiển"; để sinh viên quyết (Điểm cần xem lại số 2). *Chuẩn hóa NFC*: spec không nói; `categoryName` của 005 có NFC nhưng mô tả món không.

### D75. `RestaurantView` thêm ba trường

**Quyết định (CẦN DUYỆT).** `RestaurantView` thêm `String description`, `boolean hasLogo`, `boolean hasCover` **ở cuối** (sau `documents`). `RestaurantViewMapper` điền: `description` từ entity, cờ từ `logoKey != null`, `coverKey != null`. Không có trường nào chứa khóa tệp. `toString` không đổi (chỉ mã, phiên bản, chủ quán, hai trạng thái), nên không lộ mô tả vào log DEBUG.

**Hệ quả.** Bản ghi này cũng là phản hồi của Admin (`/admin/restaurants/{id}`, duyệt, từ chối) và của `POST /restaurants/me` (nộp hồ sơ), nên các phản hồi đó cũng có ba trường mới. Admin thấy mô tả là hợp lý (kiểm duyệt nội dung), không lộ gì mới nhạy cảm.

**Phương án đã loại.** *Bản ghi riêng cho `GET /me`*: thêm một kiểu và một bộ ánh xạ để tránh sửa ~9 test ghim `RESTAURANT_VIEW_FIELDS` (thực chất chỉ sửa **hai** khai báo hằng và một test, mục 0.7). *Giữ `RestaurantView` cũ cho Admin*: cùng lý do.

### D76. Dữ liệu mẫu và script

**`seed-sample-data.ps1`.** Thêm bước `Sync-RestaurantMedia` chạy **sau** khi quán đã `APPROVED` và đã đặt tình trạng nhận đơn (vì mỗi thao tác ghi tăng `version`, hàm luôn đọc lại `GET /restaurants/me` để lấy `version` hiện tại). Mỗi quán công khai (quán 1–11) có `Description` (1–3 câu, vài quán có xuống dòng), và hai ảnh giữ chỗ sinh bằng `System.Drawing` (logo vuông 256×256, ảnh bìa 1200×400, nền trung tính, tên quán, chữ "Ảnh giữ chỗ", JPEG nhỏ; cùng kiểu `New-PlaceholderImage`). **Idempotent**: so `hasLogo`, `hasCover`, `description` của `GET /me` với mong muốn; đủ rồi thì bỏ qua; chỉ đặt cái còn thiếu hoặc mô tả khác. **Quán 12 (`PENDING`) không đặt** (bị khóa theo FR-006); script ghi rõ đây là cố ý. `-WhatIf` in kế hoạch mới (cột `Anh`, `MoTa` mỗi quán). Chỉ đi qua API Gateway, không ghi thẳng database hay kho.

**`clean-test-data.ps1`.** (1) Lấy thêm `select logo_url, cover_image_url from restaurants where id in (...)` cho các quán sẽ xóa và cho toàn bảng (để nhận diện tệp mồ côi); (2) thêm "loại" `ảnh quán` với thư mục host `<ImagesDir>/restaurants` và liệt kê volume `restaurant_images` ở thư mục con `restaurants`; (3) danh sách ảnh món của volume **bỏ** mục `restaurants` (một thư mục); (4) xóa tệp ảnh quán của các quán đã xóa theo cùng quy ước tên `<UUID>.<đuôi>`; (5) vẫn **không xóa tệp mồ côi, chỉ liệt kê**. Không tự chạy `-Apply`.

**`smoke-007.ps1`** (mới, theo mẫu `smoke-006.ps1`): qua Gateway thật, tạo dữ liệu thử `smoke7*`, kiểm các kịch bản ở [quickstart.md](quickstart.md) mục 4, đối chiếu kho ảnh (số tệp trong `restaurants/` khớp số cột ảnh khác NULL, không `.part`), **không** dừng Redis hay dựng lại image trừ khi sinh viên đồng ý (cờ riêng, mặc định tắt).

**`smoke-006.ps1`.** Sửa `Find-Forbidden`: `description` ở gốc chi tiết quán không còn là trường cấm.

**Phương án đã loại.** *Nạp ảnh bằng cách chép tệp vào volume và UPDATE database*: trái quy tắc dữ liệu mẫu (chỉ qua API) và FR-017.

### D77. Kiểm thử và ngoại lệ sửa test cũ

Danh sách lớp test ở [plan.md](plan.md) mục "Chiến lược kiểm thử". Sáu ngoại lệ E1–E6 chỉ thêm trường mới vào danh sách đã ghim (hoặc đổi phiên bản kỳ vọng của phong bì chi tiết). Tiêu chí: sau khi sửa, mỗi test vẫn kiểm đúng điều nó kiểm trước đó (ví dụ "không lộ `logoUrl`, `coverImageUrl`").

**Phương án đã loại.** *Không sửa test cũ*: không khả thi, các test này `isEqualTo` hoặc `containsExactlyInAnyOrder` trên đúng danh sách trường mà FR-006a cho phép tăng.

### D78. Kiểm đột biến

Phạm vi đã yêu cầu: bỏ từng lời gọi xóa đệm (6). Plan thêm ba đột biến rẻ nhưng bắt lỗi nghiêm trọng của chính tính năng này (đệm chi tiết sai `v`, lộ ảnh quán chưa duyệt, mẫu Gateway quá rộng); xem bảng ở plan.md. Bốn đột biến "đề xuất thêm" chỉ làm khi sinh viên duyệt, vì `docs/cat-giam-pham-vi.md` (đề xuất, chưa xác nhận) gợi ý ở 007 chỉ đột biến điểm xóa đệm.

### D79. Việc tài liệu cuối

Liệt kê ở [plan.md](plan.md) mục "Việc tài liệu". **Sinh viên điều chỉnh khi duyệt plan: không đổi số.** Chỗ nào gọi giao diện khách hoặc giao diện chủ quán, Admin bằng số thì đổi thành cách gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); số hiệu do Spec Kit đặt khi tạo từng tính năng (giải quyết Điểm cần xem lại số 6 của plan).

## 2. Chưa đo, cách đo

| # | Điều chưa đo | Rủi ro | Cách đo (khi triển khai) |
|---|--------------|--------|--------------------------|
| 1 | Hai phần tệp cùng tên `image` trong một yêu cầu: Spring gắn `MultipartFile` đơn thế nào (lấy phần đầu, hay lỗi gắn dữ liệu)? | Spec C3 đòi lỗi tại `image` | `RestaurantImageErrorsTest` ca hai phần tệp; nếu Spring lấy phần đầu và bỏ phần sau thì thêm kiểm `MultipartHttpServletRequest` trong controller (chỉ đếm phần `image`), như cách 005 xử lý nếu đã có |
| 2 | `@MockitoSpyBean` trên `RestaurantRepository` (bean do Spring Data sinh) để ép rollback sau `invalidateAfterCommit` | Test "không xóa đệm khi rollback" | Thử ở `RestaurantMediaInvalidationTest`; nếu không được, đặt `@MockitoSpyBean` lên `RestaurantViewMapper` và gọi nó **trong** giao dịch của `RestaurantMediaWriter` (đọc lại), hoặc dùng `TransactionSynchronization` thử nghiệm |
| 3 | JSON chứa ký tự thay thế đơn lẻ (lone surrogate, ví dụ `"\ud800"`) trong `description`: Jackson nhận, pgjdbc đổi thành `?` hay lỗi `500`? | `500` ở đường công khai là lỗi | `RestaurantDescriptionWriteTest` ca này; nếu `500`, thêm kiểm `Character.isSurrogate` ghép cặp vào D74 (sửa plan, không phải spec) |
| 4 | Service chạy trong Docker tạo được thư mục `/data/restaurant-images/restaurants` | Ghi tệp lỗi `500` ở Docker | `smoke-007.ps1` chế độ Docker (chỉ chạy khi sinh viên đồng ý); xem `Dockerfile` của `restaurant-service` về quyền thư mục `/data` |
| 5 | Thời gian đặt ảnh 5 MiB (SC-001, dưới 5 giây) | — | `smoke-007.ps1` đo một lần, ghi vào `ket-qua-smoke.md` |
| 6 | Bản đệm chi tiết quán `v = 1` còn trong Redis được thay trơn tru khi triển khai | FR-015 | `PublicDetailCacheVersionTest` đặt tay khóa `v = 1`, đọc, kiểm thay |
