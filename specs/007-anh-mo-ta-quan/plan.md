# Implementation Plan: Ảnh quán và mô tả quán

**Branch**: `007-anh-mo-ta-quan` | **Date**: 2026-12-06 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/007-anh-mo-ta-quan/spec.md` (đã làm rõ C1–C4 ở `/speckit-clarify` ngày 2026-12-06, checklist 16/16).

## Summary

Mở rộng `restaurant-service` (004, 005, 006 đã xong) để chủ quán đặt, thay, xóa **logo** và **ảnh bìa** (hai đường riêng) và đặt, sửa, xóa **mô tả** quán; khách (kể cả chưa đăng nhập) thấy cờ có logo ở danh sách, cờ logo, cờ ảnh bìa và mô tả ở chi tiết quán, và xin được ảnh qua hai đường `GET` công khai. `api-gateway` thêm hai đường công khai, một route không giới hạn tần suất và một route tải ảnh 6 MiB. **Không migration mới, không thư viện mới, không sự kiện outbox, không giao diện.**

Điểm kỹ thuật chính (lý do và phương án đã loại ở [research.md](research.md); hình dạng dữ liệu ở [data-model.md](data-model.md)):

1. **Ánh xạ**: thêm ba trường vào entity `Restaurant` cho ba cột đã có ở `V1` (`description`, `logo_url`, `cover_image_url`). Hai cột ảnh giữ **khóa tệp** `<UUID>.<jpg|png>` (như `dishes.image_url`), không phải URL. Không `V4` (D62).
2. **Bảy đường của chủ quán** dưới `/restaurants/me`: `PUT`, `DELETE`, `GET` cho `logo` và `cover`; `PUT` cho `description` (mô tả trống nghĩa là xóa). Quán suy ra từ danh tính; thứ tự kiểm theo 004: dữ liệu (400, 413) → khóa dòng quán (404) → `version` (409) → hồ sơ chờ duyệt (409) → "không đổi gì" → ghi (D63–D66).
3. **Kho ảnh quán** là kho con `restaurants/` trong thư mục kho ảnh của 005 (cùng volume, cùng cấu hình, cùng giới hạn 5 MiB), dùng lại `FileStore` (`.part` rồi đổi tên nguyên tử), `FileTypeDetector` và thông điệp lỗi của 005 (D67, D68).
4. **Đường ảnh công khai** `GET /restaurants/{id}/logo` và `/restaurants/{id}/cover`: chỉ quán `APPROVED` có ảnh đó, mọi trường hợp khác cùng một `404`; tiêu đề an toàn, `ETag`, `Cache-Control` như ảnh món (D69, D70).
5. **Phản hồi công khai chỉ thêm trường**, tính cờ ngay trong các câu SQL hiện có nên không thêm câu nào (D71). Đệm chi tiết quán tăng `v` lên 2 **chỉ cho chi tiết quán**; thực đơn và danh sách loại hình giữ `v` 1 (D72).
6. **Sáu thao tác ghi mới làm mất hiệu lực đệm** (W18–W23), mỗi thao tác một lời gọi `invalidateAfterCommit` riêng, sau `saveAndFlush`, không gọi ở nhánh "không đổi gì" (D73).

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4 (giữ nguyên như 006).

**Primary Dependencies**: **không thêm dependency**. Dùng lại Spring Web (multipart), Spring Data JPA, `NamedParameterJdbcTemplate`, `StringRedisTemplate` đã có. Không đổi `pom.xml`, không đổi `docs/phien-ban-cong-nghe.md`.

**Storage**: PostgreSQL 16 `restaurant_db` (`V1`–`V3`, **không** `V4`); tệp ảnh trên đĩa (volume `restaurant_images`, thư mục con `restaurants/`); Redis 8 (đệm đã có).

**Testing**: JUnit Jupiter 6, Mockito, AssertJ, Testcontainers PostgreSQL và Redis, Tomcat thật + `java.net.http.HttpClient` (như 004–006). Đầu-cuối: `scripts/smoke-007.ps1` qua Gateway thật.

**Target Platform**: IDE hoặc `mvnw` trên Windows (`-Duser.timezone=UTC`), hoặc Docker Compose profile `gateway`.

**Project Type**: Web service (microservice), thêm vào module Maven có sẵn; không frontend.

**Performance Goals**: đặt ảnh 5 MiB hoàn tất dưới 5 giây trên máy phát triển (SC-001); đường đọc công khai giữ mức của 006 (không thêm câu SQL).

**Constraints**: không sửa `V1`–`V3`; không đọc database service khác; không giải mã JWT; không `RestTemplate`, `WebClient`; không ghi outbox; không đổi tên, kiểu, ý nghĩa trường cũ của phản hồi công khai; không log nội dung ảnh, tên tệp gốc hay khóa tệp.

**Scale/Scope**: 7 đường của chủ quán, 2 đường công khai, 6 điểm xóa đệm, 12 quán mẫu (11 công khai có ảnh); ảnh tối đa 5 MiB.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Chỉ `restaurant-service`, `restaurant_db`; khóa Redis `restaurant:*` do chính service sở hữu; không khóa ngoại, không đọc database khác |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | Không sự kiện Kafka, không outbox (FR-008); không HTTP client. Ghi ảnh là thao tác nội bộ của service |
| III | Xác thực tập trung tại Gateway | Đạt | Đường công khai là hai mẫu chính xác, `{id}` chỉ chữ số; service không đọc danh tính ở đường công khai; đường chủ quán vẫn dưới `/restaurants/me/**` (luật `MERCHANT` có sẵn ở Gateway và `RoleInterceptor`); không bí mật mới, không mở cổng |
| IV | Schema do Flyway quản lý | Đạt | **Không migration mới**: ba cột có sẵn ở `V1`; `ddl-auto=validate` giữ nguyên (chứng minh ở D62 và data-model.md mục 1) |
| V | Spec-Driven, từng bước có duyệt | Đạt | Dừng sau plan; không viết mã, không `/speckit-implement`. Không làm Should, Could, Won't (giờ mở cửa, giấy tờ vẫn hoãn) |
| VI | Hỏi, không đoán | Đạt, kèm điều kiện | Mọi lựa chọn ngoài spec nằm ở bảng "Quyết định", điểm khác 004, 005, 006 đánh dấu **CẦN DUYỆT**. Không có điểm treo của `quyet-dinh-con-treo.md` được tự chốt (QĐ9 phần ảnh và mô tả đã được sinh viên chốt ở spec; giờ mở cửa vẫn để sau). Hành vi chưa đo ghi rõ ở research.md mục 0 |

Kết quả sau Phase 1: không vi phạm.

## Quyết định

Mã tiếp từ D62 (D61 là quyết định cuối của 006). Cột "Duyệt": **CẦN DUYỆT** = khác cách 004, 005, 006 hoặc đụng mã cũ, sinh viên phải chọn trước `/speckit-tasks` (giống D21, D22, D25 trước đây); "Theo mẫu" = làm đúng như 004, 005 hoặc 006, nêu ra để biết. Lý do đầy đủ và phương án đã loại ở [research.md](research.md) mục 1.

| Mã | Điểm | Đề xuất | Phương án khác | Duyệt |
|----|------|---------|----------------|-------|
| D62 | Ánh xạ ba cột | Thêm `description`, `logoKey`, `coverKey` vào `Restaurant` (cột `description`, `logo_url`, `cover_image_url`); khóa tệp nằm ở cột `*_url` như `dishes.image_url`. **Không `V4`** | Ghi bằng SQL thẳng (bỏ qua `@Version`); `V4` đổi tên cột; thực thể phụ | Theo mẫu (`dishes.image_url`) |
| D63 | Đường của chủ quán | Bảy đường: `PUT`, `DELETE`, `GET` cho `/restaurants/me/logo` và `/restaurants/me/cover`; `PUT /restaurants/me/description`; `GET /restaurants/me` thêm trường. `200` + `RestaurantView` cho mọi ghi | Một đường `/images/{kind}`; `POST` để đặt; mở rộng `PUT /restaurants/me` | **CẦN DUYỆT** (hình dạng mới) |
| D64 | `version` ở `DELETE` | Tham số truy vấn `?version=N` (bắt buộc; thiếu hoặc sai → `400` tại `version`) | Thân `DELETE`; tiêu đề `If-Match`; không đòi `version` (như xóa món của 005) | **CẦN DUYỆT** (khác 005: xóa món không đòi `version`) |
| D65 | Đường mô tả | Một đường `PUT`; thân JSON `{version, description}`; chuỗi trống sau chuẩn hóa = xóa; `description` **vắng hoặc `null` → `400`** | Thêm `DELETE`; vắng = xóa (như mô tả món 005) | **CẦN DUYỆT** (khác 005: vắng không nghĩa là xóa) |
| D66 | Thứ tự kiểm và "không đổi gì" | Dữ liệu (400, 413) → quán có tồn tại (404, đọc không khóa) → ghi tệp → giao dịch: khóa dòng (404) → `version` (409) → `PENDING` (409) → không đổi (200, không ghi, không xóa đệm) → ghi. Ghi tệp trước giao dịch, như `DishWriter.edit` | Kiểm hết dưới khóa rồi mới ghi tệp (tệp trong giao dịch) | Theo mẫu 004, 005 (hai chỗ khác 004 ghi ở mục "Lệch" cuối bảng) |
| D67 | Kho ảnh quán | Lớp `RestaurantImageStorage extends FileStore`, thư mục `<app.dish-images.dir>/restaurants`, cùng giới hạn 5 MiB, **không thêm cấu hình, không đổi Compose** | Dùng thẳng `DishImageStorage` cùng thư mục; thư mục, volume riêng với cấu hình mới | **CẦN DUYỆT** (chọn "kho con riêng trong cùng volume") |
| D68 | Kiểm loại ảnh | Dùng lại `FileTypeDetector`, `DishImageStorage.isAllowedImage`, thông điệp của 005. Đổi **phạm vi truy cập** (package-private → `public`) của `DishForm.checkSize`, `DishForm.detectType`, `DishImageService.contentTypeOf`, `DishImageService.matches`; không đổi hành vi | Sao chép các hàm đó; rút ra lớp chung | **CẦN DUYỆT** (sửa mã 005, chỉ phạm vi truy cập) |
| D69 | Ảnh phục vụ và lỗi "không có ảnh" | `RestaurantImageService.serve` giống `DishImageService.serve`; **không mã lỗi mới**: "không tìm thấy" là `404 RESTAURANT_NOT_FOUND` với thông điệp "Không tìm thấy ảnh quán" (công khai, và đường xem ảnh của chủ quán khi chưa có ảnh); tệp mất là `500 IMAGE_FILE_MISSING` | Thêm mã `IMAGE_NOT_FOUND`; dùng lại `DISH_NOT_FOUND` | **CẦN DUYỆT** (dùng chung mã `RESTAURANT_NOT_FOUND` cho "quán chưa có ảnh") |
| D70 | Gateway | Hai mẫu công khai `/restaurants/{id:[0-9]+}/logo` và `/cover`; route `restaurant-service-restaurant-image` (`GET`, không `RequestRateLimiter`, `RequestSize` 1MB); route `restaurant-service-restaurant-image-upload` (`PUT` tới `/restaurants/me/logo`, `/restaurants/me/cover`, `RequestSize` 6MB, giữ giới hạn tần suất) | Một route chung cho tải ảnh món và ảnh quán; không giới hạn kích thước | Theo mẫu 005 (D22) |
| D71 | Phản hồi công khai | P1: thêm `hasLogo`; P3: thêm `hasLogo`, `hasCover`, `description` (`null` khi không có); P2, P4 không đổi. Cờ tính bằng `(r.logo_url IS NOT NULL)` trong câu SQL có sẵn: **không thêm câu SQL** | Cờ ở câu riêng; trả cả đường ảnh | Theo mẫu 006 (FR-006a) |
| D72 | Phiên bản phong bì đệm | `v` **theo loại khóa**: chi tiết quán `v` = 2; thực đơn và loại hình giữ 1. `CacheEnvelope` nhận phiên bản qua hàm tạo (hàm tạo cũ vẫn là 1) | Tăng `VERSION` chung lên 2 (làm hỏng cả thực đơn, loại hình và test của chúng); đổi tên khóa | **CẦN DUYỆT** (khác 006: một hằng chung) |
| D73 | Xóa đệm | Sáu hàm ghi, mỗi hàm một lời gọi `invalidateAfterCommit`: W18–W23 (bảng ở data-model.md mục 4); đặt ngay sau `saveAndFlush`, không gọi ở nhánh trả sớm | Một hàm chung cho logo và ảnh bìa (một vị trí gọi, đột biến không phân biệt được) | Theo mẫu 006 (D43, D44) |
| D74 | Chuẩn hóa mô tả | Thêm vào `InputNormalizer`: đổi `\r\n` thành `\n` → **từ chối ký tự điều khiển (Cc) khác `\n` trên cả chuỗi, trước khi cắt khoảng trắng** → cắt khoảng trắng hai đầu → trống thì `null` → đếm 500 code point. Chỉ loại Cc; `Cf` (U+200E, U+202E…), U+2028, U+2029 được nhận | Cắt khoảng trắng trước khi kiểm (tab ở hai đầu được nhận); loại cả `Cf` | **CẦN DUYỆT** (thứ tự và phạm vi "ký tự điều khiển" spec không nói rõ) |
| D75 | Hồ sơ của chủ quán | `RestaurantView` thêm `description`, `hasLogo`, `hasCover` (cuối bản ghi). Record này cũng dùng cho Admin và `submit`, nên các phản hồi đó cũng có thêm ba trường | Bản ghi riêng cho `GET /me`; bỏ ba trường ở phản hồi Admin | **CẦN DUYỆT** (đổi phản hồi dùng chung với Admin; sửa hằng `RESTAURANT_VIEW_FIELDS` ở test cũ) |
| D76 | Dữ liệu mẫu và script | `seed-sample-data.ps1` đặt logo, ảnh bìa (ảnh giữ chỗ sinh bằng `System.Drawing`) và mô tả cho 11 quán công khai qua API, idempotent, bỏ quán `PENDING`; `clean-test-data.ps1` biết kho con `restaurants/`; `smoke-007.ps1` mới; sửa `smoke-006.ps1` cho phép `description` ở gốc chi tiết quán | Ghi thẳng database hoặc kho (trái quy tắc "không INSERT thẳng") | Theo mẫu 004–006 |
| D77 | Kiểm thử và test cũ phải sửa | Lớp test mới ở data-model.md; **sửa 6 chỗ test cũ** (E1–E6 ở mục "Chiến lược kiểm thử") chỉ để chấp nhận trường mới đã được FR-006a cho phép; mọi test cũ khác giữ nguyên và phải xanh | Không sửa test cũ (không thể: chúng ghim danh sách trường) | **CẦN DUYỆT** (ngoại lệ sửa test cũ) |
| D78 | Kiểm đột biến | Bắt buộc: 6 lần bỏ từng lời gọi W18–W23, kiểm `v` của đệm chi tiết, điều kiện `APPROVED` của đường ảnh công khai, mẫu `{id:[0-9]+}`. Đề xuất thêm: 4 đột biến ở bảng "Kế hoạch kiểm đột biến" (sinh viên chọn có làm không) | Chỉ làm 6 đột biến W | **CẦN DUYỆT** (phạm vi đột biến) |
| D79 | Việc tài liệu cuối tính năng | Một task riêng: mục 17 của `docs/tien-do-thiet-ke-csdl.md`; đóng phần ảnh và mô tả của QĐ9; **không đổi số** (sinh viên điều chỉnh): chỗ nào gọi giao diện bằng số thì đổi thành cách gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); thêm đoạn "Bổ sung ở 007" vào `gateway-http.md` và `public-api.md` của 006 | Cập nhật rải rác theo từng task | Theo mẫu 004–006 ("Điểm cần xem lại" số 6 đã giải quyết: không đổi số) |

**Lệch so với 004, 005, 006** (tổng hợp, mỗi dòng đều đã nằm ở bảng trên):

| So với | Điểm lệch | Mã |
|--------|-----------|----|
| 004 | `PUT /restaurants/me` luôn tăng `version` kể cả khi dữ liệu y hệt; các đường mới **không tăng** khi không đổi gì (xóa ảnh chưa có, gửi đúng mô tả đang có), theo FR-007 và C2 | D66 |
| 004 | Thứ tự kiểm giữ nguyên (`version` trước trạng thái); thêm bước "không đổi gì" đứng sau cả hai | D66 |
| 004, 005 | Đường `DELETE` đầu tiên đòi `version` (xóa món 005 không đòi; 004 không có `DELETE`) | D64 |
| 005 | Vắng `description` là `400`, không phải "xóa mô tả" | D65 |
| 005 | Kho ảnh quán là thư mục con riêng, không dùng chung `DishImageStorage` | D67 |
| 005 | Sửa phạm vi truy cập bốn hàm của 005 | D68 |
| 005 | "Không có ảnh" dùng `RESTAURANT_NOT_FOUND`, không có mã riêng như `DISH_NOT_FOUND` | D69 |
| 006 | `v` của phong bì theo từng loại khóa, không còn một hằng chung | D72 |
| 006 | Hợp đồng 006 mục 6 cấm `description` của quán; 007 mở trường này ở P3 | D71, D75 |
| 006 | Lần đầu một phản hồi dùng chung với Admin (`RestaurantView`) bị thêm trường | D75 |

## Project Structure

### Documentation (this feature)

```text
specs/007-anh-mo-ta-quan/
├── plan.md
├── research.md            # đối chiếu mã thật, phần chưa đo, D62–D79 đầy đủ
├── data-model.md          # ánh xạ ba cột, kho ảnh, phong bì đệm, bảng W18–W23, SQL
├── quickstart.md
├── contracts/
│   ├── merchant-media-api.md   # bảy đường của chủ quán
│   ├── public-image-api.md     # hai đường ảnh công khai
│   ├── public-api-delta.md     # phần thêm vào P1, P3 của 006 (và mục 6)
│   └── gateway-delta.md
├── checklists/requirements.md
└── tasks.md               # /speckit-tasks, KHÔNG tạo ở bước này
```

### Source Code (repository root)

```text
restaurant-service/src/main/java/vn/giaodoan/restaurant/
├── restaurant/
│   ├── Restaurant.java                  # + description, logoKey, coverKey (getter, setter)
│   ├── RestaurantView.java              # + description, hasLogo, hasCover
│   ├── RestaurantViewMapper.java        # điền ba trường mới
│   ├── InputNormalizer.java             # + chuẩn hóa mô tả quán (D74)
│   ├── MerchantRestaurantMediaController.java   # MỚI: 7 đường (D63)
│   ├── MerchantRestaurantMediaService.java      # MỚI: kiểm dữ liệu, ghi tệp, gọi writer
│   ├── RestaurantMediaWriter.java               # MỚI: 6 hàm ghi, mỗi hàm một giao dịch, W18–W23
│   ├── RestaurantImageForm.java                 # MỚI: biểu mẫu multipart (version, image)
│   ├── RestaurantDescriptionRequest.java        # MỚI: thân JSON của đường mô tả
│   └── RestaurantImageService.java              # MỚI: phục vụ byte ảnh (riêng tư, công khai)
├── storage/RestaurantImageStorage.java  # MỚI: kho con restaurants/
├── publicview/
│   ├── PublicRestaurantImageController.java     # MỚI: 2 đường GET công khai
│   ├── PublicRestaurantItem.java        # + hasLogo
│   ├── PublicRestaurantDetail.java      # + hasLogo, hasCover, description
│   └── PublicRestaurantQuery.java       # thêm cột vào hai câu SQL có sẵn; + imageKey(id, slot)
├── cache/
│   ├── CacheEnvelope.java               # phiên bản theo hàm tạo (hàm tạo cũ = 1)
│   ├── PublicCache.java                 # chọn phong bì theo loại khóa
│   └── PublicCacheKeys.java             # + phiên bản phong bì theo loại khóa
├── menu/DishForm.java, DishImageService.java   # CHỈ đổi phạm vi truy cập (D68)
└── (ErrorCode, RoleInterceptor, WebConfig, migration: KHÔNG đổi)

api-gateway/
├── src/main/resources/application.yml           # + 2 mẫu public-paths, 2 route
└── src/test/resources/application-test.yml      # + 2 mẫu public-paths (route dùng chung từ application.yml)

scripts/
├── seed-sample-data.ps1      # + logo, ảnh bìa, mô tả cho 11 quán
├── clean-test-data.ps1       # + kho con restaurants/ (host và volume)
├── smoke-006.ps1             # sửa 1 chỗ: description ở gốc chi tiết quán không còn là trường cấm
└── smoke-007.ps1             # MỚI

specs/001-nen-tang-he-thong/contracts/gateway-http.md   # đoạn 007, cập nhật cảnh báo
docs/tien-do-thiet-ke-csdl.md (mục 17), docs/quyet-dinh-con-treo.md (QĐ9), và các tài liệu gọi giao diện bằng số (đổi thành cách gọi không số)
```

**Structure Decision**: không module mới, không gói mới (các lớp media nằm trong `restaurant`, đường công khai nằm trong `publicview`). Mã 004, 005, 006 chỉ bị đổi ở các chỗ liệt kê ở trên; không đổi quy tắc, mã lỗi hay giao dịch của chúng.

### Thứ tự Phase đề xuất cho `tasks`

1. **Nền (xanh trước khi thêm hành vi)**: ánh xạ `Restaurant`, `RestaurantImageStorage`, chuẩn hóa mô tả, `RestaurantFixtures` thêm hàm dựng ảnh và mô tả; chạy lại toàn bộ test (phải xanh, chưa có trường mới nào ra phản hồi).
2. **Trường mới ở phản hồi**: `RestaurantView`, P1, P3, phong bì `v` 2; sửa các test cũ E1–E6; Gateway: hai mẫu công khai, hai route.
3. **US1 ảnh của chủ quán** (đặt, thay, xóa logo và ảnh bìa; xem ảnh của mình; đường ảnh công khai) cùng **W18–W21** ngay trong Phase này (không để đệm tồn tại mà không bị xóa).
4. **US2 mô tả** cùng **W22–W23**.
5. **US3 và US4**: kiểm phản hồi công khai, ma trận hiển thị, Redis dừng, bản đệm cũ.
6. **Script**: dữ liệu mẫu, `clean-test-data.ps1`, `smoke-007.ps1`, sửa `smoke-006.ps1`.
7. **Tài liệu cuối** (D79) và hội tụ.

### Chiến lược kiểm thử

- **Đơn vị**: `RestaurantDescriptionRulesTest` (CRLF, từng ký tự điều khiển Cc, 500 và 501 code point với emoji, trống, `<` và `&`); `RestaurantImageStorageTest` (thư mục con, tên `<UUID>.<đuôi>`, `.part`, quá giới hạn); `CacheEnvelopeVersionTest` (phong bì `v` 2 và `v` 1 không lẫn nhau).
- **Tích hợp (PostgreSQL và Redis thật; lớp có context riêng dùng `@DirtiesContext(classMode = AFTER_CLASS)`)**:
  - `RestaurantImageWriteTest` (US1: đặt, thay, xóa, hai ảnh độc lập, `version` tăng đúng 1, tệp cũ bị dọn sau commit);
  - `RestaurantImageErrorsTest` (C3: sai loại, đổi đuôi, khai báo mâu thuẫn, rỗng, 5 MiB và 5 MiB + 1, thiếu phần tệp, sai tên, hai phần tệp, `version` thiếu hoặc sai; thứ tự `400`, `413`, `404`, `409`);
  - `RestaurantMediaStateMatrixTest` (ma trận **PENDING khóa, REJECTED và APPROVED được** × sáu thao tác = 18 ca; `STALE_VERSION` đứng trước `RESTAURANT_LOCKED`; xóa chưa có và mô tả y hệt không tăng `version`, không xóa đệm);
  - `RestaurantDescriptionWriteTest` (US2);
  - `RestaurantMediaOwnershipTest` (không có mã quán trong đường dẫn; `X-User-Id` khác; vai trò; chưa có quán → `404`);
  - `RestaurantMediaAtomicityTest` (lỗi ghi tệp, lỗi DB, rollback: ảnh cũ còn dùng được, không tệp mồ côi, không `.part`; dọn tệp cũ lỗi chỉ ghi log);
  - `ConcurrentRestaurantMediaTest` (**hai tab**: cùng `version` song song, đúng một thành công; logo song song với sửa mô tả; không bao giờ hai logo; số tệp trong `restaurants/` khớp số cột ảnh);
  - `OwnerRestaurantImageServingTest` (xem ảnh của mình ở mọi trạng thái hồ sơ, `private, no-cache`, `ETag`, `304`);
  - `RestaurantViewMediaFieldsTest` (`GET /me` và các phản hồi ghi có ba trường mới);
  - `PublicRestaurantImageTest` (đường công khai: ma trận trạng thái quán × có ảnh, cùng một `404`, không `304` cho quán ẩn, tiêu đề, `HEAD`, phương thức khác `405`, `IMAGE_FILE_MISSING`);
  - `PublicRestaurantMediaFieldsTest` (cờ ở P1 gồm cả tìm và lọc, P3 đủ ba trường, P2 và P4 không đổi, không lộ đường dẫn, khóa tệp, số điện thoại);
  - `RestaurantMediaInvalidationTest` (**W18–W23**, mỗi thao tác một test; không xóa khi `STALE_VERSION`, `RESTAURANT_LOCKED`, `400`, rollback, không đổi gì; Redis thật);
  - `PublicDetailCacheVersionTest` (bản đệm `v` 1 của chi tiết quán bị thay; thiếu `hasLogo` hoặc `hasCover` bị thay; thực đơn không bị ảnh hưởng);
  - Redis dừng: một ca ghi ảnh thành công khi Redis dừng, theo mẫu D60 của 006 (chốt vị trí ở `tasks`).
- **Gateway**: `RestaurantImageRoutesTest` (công khai không cần token, token sai vẫn qua, mã không phải số → `401`, `PUT` tới mẫu công khai không bị coi là đường ghi công khai thật vì service trả `405`), `RestaurantImageRouteRateLimitTest` (`GET` ảnh không bị `429`, phương thức khác vẫn bị giới hạn), `RestaurantImageUploadRouteTest` (`PUT` 6 MiB qua, 6 MiB + 1 byte → `413`; `PUT /description` 2 MiB → `413`; không hồi quy 004, 005). Chi tiết ở [contracts/gateway-delta.md](contracts/gateway-delta.md).
- **Đầu-cuối**: `smoke-007.ps1` qua Gateway thật ([quickstart.md](quickstart.md)).
- **Không hồi quy**: mốc sau 006 (2026-12-04): `restaurant-service` 1982, `api-gateway` 358, `identity-service` 174, `discovery-server` 2 (tổng 2516, 0 lỗi). Mọi test cũ giữ xanh, **trừ sáu chỗ phải sửa vì chúng ghim danh sách trường của phản hồi mà FR-006a cho phép thêm** (D77); mỗi chỗ chỉ thêm trường mới vào danh sách, không đổi ý nghĩa kiểm tra:

| Mã | Tệp test cũ | Chỗ sửa | Lý do |
|----|-------------|---------|-------|
| E1 | `publicview/PublicCacheTest` | hàm `envelopeData`: nhận phiên bản kỳ vọng; chi tiết quán là 2, thực đơn là 1 | `v` của chi tiết quán lên 2 (D72) |
| E2 | `support/PublicResponseAssertions` | cho phép `description` ở gốc phản hồi chi tiết quán (`$.description`); vẫn cấm ở danh sách, thực đơn (trừ món) | P3 có `description` của quán |
| E3 | `restaurant/SubmitRestaurantTest`, `restaurant/ViewMyRestaurantTest` | hằng `RESTAURANT_VIEW_FIELDS` thêm `description`, `hasLogo`, `hasCover` (các test `admin/*` và `restaurant/*` khác dùng lại hằng này) | `RestaurantView` thêm trường (D75) |
| E4 | `restaurant/ViewMyRestaurantTest` | test `noDescriptionImageOrOpeningHoursFieldAppears`: bỏ `description` khỏi danh sách "không được có"; giữ `logoUrl`, `coverImageUrl`, `openTime`, `closeTime` | mô tả giờ có mặt; đường ảnh vẫn không bao giờ lộ |
| E5 | `publicview/PublicRestaurantListTest` | dòng ghim tập trường của một quán: thêm `hasLogo` | P1 thêm cờ |
| E6 | `publicview/PublicRestaurantDetailMenuTest` | dòng ghim tập trường chi tiết: thêm `hasLogo`, `hasCover`, `description` | P3 thêm trường |

  Ngoài ra `scripts/smoke-006.ps1` (hàm `Find-Forbidden`) phải cho phép `description` ở gốc chi tiết quán (D76). Hai mục `PublicRestaurantListTest` dòng 142–145 kiểm chính hàm của E2 và **không đổi** (vẫn đòi `description` bị cấm ở danh sách).

### Kế hoạch kiểm đột biến (sau mỗi Phase)

Mỗi dòng: sửa tạm mã, chạy test nêu, test **phải đỏ**, hoàn nguyên, ghi kết quả vào `tasks.md`. Đột biến không làm test đỏ thì bổ sung test, không bỏ qua. Nhóm "Bắt buộc" là phạm vi đã yêu cầu; nhóm "Đề xuất thêm" chỉ làm khi sinh viên duyệt (D78).

| Nhóm | Phase | Đột biến | Test phải đỏ |
|------|-------|----------|--------------|
| Bắt buộc | 3 | Bỏ lời gọi `invalidateAfterCommit` ở `RestaurantMediaWriter.setLogo` (W18) | `RestaurantMediaInvalidationTest` (W18) |
| Bắt buộc | 3 | Bỏ lời gọi ở `clearLogo` (W19) | W19 |
| Bắt buộc | 3 | Bỏ lời gọi ở `setCover` (W20) | W20 |
| Bắt buộc | 3 | Bỏ lời gọi ở `clearCover` (W21) | W21 |
| Bắt buộc | 4 | Bỏ lời gọi ở `setDescription` (W22) | W22 |
| Bắt buộc | 4 | Bỏ lời gọi ở `clearDescription` (W23) | W23 |
| Bắt buộc | 2 | Đưa `v` của phong bì chi tiết quán về 1 | `PublicDetailCacheVersionTest` |
| Bắt buộc | 3 | Bỏ `approval_status = 'APPROVED'` ở câu truy vấn ảnh công khai | `PublicRestaurantImageTest` (ma trận trạng thái) |
| Bắt buộc | 2 | `{id:[0-9]+}` thành `{id}` ở hai mẫu công khai | `RestaurantImageRoutesTest` |
| Đề xuất thêm | 3 | Đổi thứ tự kiểm: `RESTAURANT_LOCKED` trước `STALE_VERSION` | `RestaurantMediaStateMatrixTest` |
| Đề xuất thêm | 3 | Bỏ `deleteUnlessCommitted` (không dọn tệp mới khi rollback) | `RestaurantMediaAtomicityTest` |
| Đề xuất thêm | 3 | Bỏ `deleteAfterCommit` của tệp cũ | `RestaurantImageWriteTest` (tệp cũ còn) |
| Đề xuất thêm | 4 | Bỏ bước từ chối ký tự điều khiển | `RestaurantDescriptionRulesTest` |

## Việc tài liệu (đưa vào `tasks`, làm ở cuối tính năng)

Bước plan này chưa sửa tệp nào ngoài `specs/007-anh-mo-ta-quan/` (và `.specify/` do script tạo plan).

1. `docs/tien-do-thiet-ke-csdl.md`: thêm **mục 17** "Tính năng 007-anh-mo-ta-quan" theo mẫu mục 13–16 (17.1 Đã làm, 17.2 Quyết định mới D62–D79, 17.3 Hạn chế đã biết, 17.4 Việc kế tiếp); sửa 16.4 (dòng nhắc "tính năng ảnh quán chưa đặt số" và dòng "007: giao diện khách").
2. `docs/quyet-dinh-con-treo.md`: đóng phần **ảnh quán và mô tả quán** của QĐ9 (mục 5; **giờ mở cửa vẫn để sau**); sửa dòng "giao diện khách 007".
3. **Một task riêng đổi cách gọi** (sinh viên điều chỉnh D79: **không đổi số**): chỗ nào gọi giao diện khách hoặc giao diện chủ quán, Admin bằng số thì đổi thành cách gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); số hiệu do Spec Kit đặt khi tạo từng tính năng. Tìm bằng `grep` ở `docs/` và `README.md`; đã thấy ở `docs/quyet-dinh-con-treo.md` dòng 249 và `docs/tien-do-thiet-ke-csdl.md` dòng 733–734. ("Điểm cần xem lại" số 6 đã giải quyết theo cách này.)
4. `specs/001-nen-tang-he-thong/contracts/gateway-http.md`: đoạn "Bổ sung ở tính năng 007" theo [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 3 và **cập nhật cảnh báo** (từ "bốn đường" thành số đường công khai thật; thêm ghi chú hai đường ảnh quán).
5. `specs/006-khach-xem-quan/contracts/public-api.md`: thêm đoạn "Bổ sung ở 007" trỏ tới [contracts/public-api-delta.md](contracts/public-api-delta.md); sửa mục 6 để `description` của quán không còn nằm trong danh sách "không bao giờ xuất hiện" ở P3.
6. `docs/phien-ban-cong-nghe.md`: **không đổi** (không thêm thư viện).

## Điểm cần xem lại

Phát hiện khi đối chiếu spec với mã thật. **Không sửa `spec.md`** theo ràng buộc; sinh viên quyết định có sửa không.

1. **Tìm món (P2) không có cờ logo.** FR-010 chỉ thêm cờ ở danh sách quán và chi tiết quán. Kết quả tìm món (`GET /dishes`) lồng `restaurant {id, name, operatingStatus, deliveryFee}` và sẽ không có cờ logo; giao diện khách muốn hiện logo quán ở kết quả tìm món phải gọi thêm chi tiết quán, hoặc sinh viên bổ sung cờ vào P2 (cần sửa spec; plan hiện **không** làm).
2. **"Ký tự điều khiển" (C4/FR-003) chưa nói thứ tự với bước cắt khoảng trắng và chưa nói phạm vi.** Plan (D74) chọn: kiểm trước khi cắt, và chỉ loại nhóm Unicode `Cc`. Hệ quả: tab đứng ở đầu hoặc cuối cũng bị từ chối; nhưng ký tự định dạng như U+202E (đảo chiều chữ), U+200B (rộng bằng không) và U+2028, U+2029 **được nhận** và trả nguyên văn. Nếu sinh viên muốn loại cả nhóm `Cf` thì spec cần ghi.
3. **Spec tự mâu thuẫn về số quán mẫu.** Clarifications ("Giao diện và kiểm thử", dòng 24) nói ảnh giữ chỗ cho **12** quán mẫu; FR-017 và SC-008 nói **11** quán công khai (quán mẫu thứ 12 (mã đổi theo mỗi lần seed) "Hải Sản Biển Xanh" `PENDING` bị khóa). Plan theo FR-017: 11. `docs/cat-giam-pham-vi.md` cũng ghi 12 (dòng 61 và 111).
4. **Dòng trạng thái nhánh của spec đã cũ.** Đầu `spec.md` ghi "chưa tạo nhánh; đang ở nhánh `006-khach-xem-quan`" và `checklists/requirements.md` ghi "Chưa tạo nhánh git", nhưng nhánh `007-anh-mo-ta-quan` đã có và đang được dùng.
5. **Hợp đồng 006 mục 6 cấm `description` của quán** ở P1–P4 và `PublicResponseAssertions`, `smoke-006.ps1` cũng cấm. FR-010 mở trường này ở P3, nên hợp đồng 006 và hai chỗ kiểm đó phải sửa (E2, D76, việc tài liệu số 5). Đây không phải mâu thuẫn trong spec 007 nhưng là chỗ spec chưa nhắc tới.
6. **Chưa khớp cách đánh số với `docs/cat-giam-pham-vi.md` (đề xuất, chưa được sinh viên xác nhận).** File đó viết "tính năng kế tiếp là **008**" và đặt `008-don-hang`; còn yêu cầu lúc lập plan là đánh số trước cho giao diện khách và giao diện chủ quán, Admin. **Đã giải quyết (sinh viên, khi duyệt plan):** không đổi số; các giao diện gọi không số ("giao diện khách", "giao diện chủ quán và Admin"), số hiệu do Spec Kit đặt khi tạo từng tính năng.
7. **Mô tả "xóa" bằng cách gửi chuỗi trống** (spec FR-003) nhưng spec không nói trường `description` **vắng hoặc `null`** nghĩa là gì. Plan (D65) chọn `400`; nếu muốn theo 005 (vắng = xóa) thì đổi D65.
8. **Mỗi lần ghi xóa cả đệm thực đơn** (script của 006 luôn xóa chi tiết và thực đơn, D42), dù ảnh và mô tả không đổi thực đơn. Chấp nhận (chỉ tốn một lần đọc lại); không đổi script.
9. **Chưa đo** (research.md mục 0 ghi cách kiểm): (a) cách Spring gắn hai phần tệp cùng tên `image` vào `MultipartFile`; (b) `@MockitoSpyBean` trên `RestaurantRepository` để ép rollback sau khi đã đăng ký xóa đệm; (c) chuỗi JSON chứa ký tự thay thế đơn lẻ (lone surrogate) có thành `500` không; (d) thư mục `restaurants/` tạo được trong volume Docker của service. Mỗi mục đã có test hoặc bước smoke để đo khi triển khai.

## Complexity Tracking

Không có vi phạm Constitution cần biện minh. Phần phức tạp có chủ ý: sáu hàm ghi tách riêng thay vì một hàm chung (để mỗi điểm xóa đệm kiểm đột biến riêng được, D73) và `v` của phong bì theo loại khóa (D72, để không làm mất đệm thực đơn và loại hình vô cớ).
