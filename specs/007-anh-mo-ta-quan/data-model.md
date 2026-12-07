# Data Model: Ảnh quán và mô tả quán (tính năng 007)

Không bảng mới, không cột mới, không `V4`. Tài liệu này ghi ba thứ: ánh xạ ba cột có sẵn (mục 1), kho tệp ảnh (mục 2), phong bì đệm và câu SQL đọc công khai (mục 3, 5), cùng bảng điểm xóa đệm W18–W23 (mục 4) và ma trận trạng thái (mục 6). Lý do từng quyết định ở [research.md](research.md).

## 1. Ánh xạ cột (D62)

Nguồn chuẩn của cấu trúc là `database/restaurant-service/V1__init_schema.sql` (dòng 50–82). **Không sửa.**

| Cột `restaurants` | Kiểu và ràng buộc ở V1 | Trường mới ở `Restaurant` | Ý nghĩa ở 007 |
|-------------------|------------------------|---------------------------|---------------|
| `description` | `VARCHAR(1000)`, NULL được | `String description` | Mô tả quán đã chuẩn hóa; `NULL` = chưa có. Giới hạn nghiệp vụ 500 code point (nhỏ hơn cột) |
| `logo_url` | `VARCHAR(500)`, NULL được | `String logoKey` | **Khóa tệp** `<UUID>.<jpg\|png>` trong kho `restaurants/`; `NULL` = chưa có logo |
| `cover_image_url` | `VARCHAR(500)`, NULL được | `String coverKey` | Như trên cho ảnh bìa |

- Tên cột có đuôi `_url` nhưng giá trị là **khóa tệp**, không phải URL (như `dishes.image_url` ↔ `Dish.imageKey`). Không trả khóa ra ngoài: phản hồi chỉ có cờ `hasLogo`, `hasCover`.
- Không `CHECK`, không chỉ mục, không trigger mới. Trigger `trg_restaurants_search_text` chạy khi `UPDATE OF name` nên đổi ba cột này **không** chạy nó và không đổi `search_text`.
- Ràng buộc nằm ở service: mô tả đã chuẩn hóa ≤ 500 code point, không có ký tự điều khiển trừ `\n`, không có chuỗi rỗng (lưu `NULL`); khóa tệp do `FileStore` sinh nên luôn hợp lệ.
- `@Version` (`version`) và `updated_at` dùng chung với hồ sơ: mọi thao tác ghi **có đổi** tăng `version` đúng 1; thao tác "không đổi gì" thì không tăng (FR-007).

**Bất biến (kiểm bằng test):**

| # | Bất biến |
|---|----------|
| I1 | `logo_url` và `cover_image_url` hoặc `NULL`, hoặc trỏ tới đúng một tệp thường trong `restaurants/` |
| I2 | Mọi tệp thường trong `restaurants/` được đúng một cột của đúng một quán trỏ tới (không mồ côi) sau khi mọi giao dịch kết thúc (SC-006) |
| I3 | Không bao giờ có tệp `*.part` sau khi yêu cầu kết thúc |
| I4 | `description` hoặc `NULL` hoặc chuỗi khác rỗng, đã cắt, không chứa `\r`, không chứa ký tự `Cc` khác `\n` |
| I5 | Quán `PENDING` không bao giờ bị đổi ba cột này (khóa theo FR-006) |

## 2. Kho tệp ảnh quán (D67)

```text
<app.dish-images.dir>/              # RESTAURANT_IMAGES_DIR; Docker: /data/restaurant-images (volume restaurant_images)
├── <UUID>.jpg | <UUID>.png         # ảnh món (005), không đổi
└── restaurants/                    # MỚI: ảnh quán (007)
    └── <UUID>.jpg | <UUID>.png
```

- Lớp `RestaurantImageStorage extends FileStore`, gốc `<dir>/restaurants`. `FileStore.store` ghi `<UUID>.part`, rồi `ATOMIC_MOVE` sang `<UUID>.<đuôi theo nội dung>`; `createDirectories` tự tạo thư mục con.
- Đuôi do **nội dung thật** quyết định (`FileTypeDetector`), không theo tên tệp hay `Content-Type` khai báo. Tên tệp gốc không lưu và không ghi log.
- Một tệp thuộc đúng một quán và đúng một vị trí (logo hoặc bìa). Thay ảnh luôn tạo tệp **mới** (khóa mới), nên `ETag` đổi và không bao giờ ghi đè tệp đang được phục vụ.
- Vòng đời tệp khi đặt hoặc thay ảnh:

| Bước | Việc | Nếu lỗi |
|------|------|---------|
| 1 | Kiểm dữ liệu, ghi tệp mới (ngoài giao dịch) | Không có gì để dọn (`FileStore` tự xóa `.part`) |
| 2 | Vào giao dịch: đăng ký "xóa tệp mới nếu giao dịch không commit" **trước mọi thao tác DB** | — |
| 3 | Khóa dòng, kiểm `version` và `PENDING`, đặt khóa mới, `saveAndFlush`, `invalidateAfterCommit` | Ném lỗi → rollback → tệp mới bị xóa; ảnh cũ nguyên vẹn |
| 4 | Sau commit: xóa tệp cũ (nếu có) | Lỗi chỉ ghi log mức cảnh báo, không ghi khóa; tệp cũ thành mồ côi (hạn chế đã biết, như 005) |

- Xóa ảnh: bước 1 và 2 bỏ; bước 3 đặt `NULL`; bước 4 xóa tệp cũ.
- Nhánh "không đổi gì" (xóa ảnh chưa có; mô tả y hệt): không ghi tệp, không `saveAndFlush`, không xóa đệm, không tăng `version`.
- `StoreState.filesIn` (test) duyệt đệ quy nên thấy tệp ảnh quán với tiền tố `restaurants/`; `RestaurantIntegrationTest.cleanData` dọn đệ quy nên mỗi test bắt đầu với kho trống.

## 3. Phong bì đệm (D72)

Khóa Redis không đổi: `restaurant:detail::{id}`, `restaurant:menu::{id}`, `restaurant:gen::{id}`, TTL như 006. Chỉ đổi **số phiên bản `v` của giá trị**.

| Loại khóa | Kiểu giá trị | `v` trước 007 | `v` sau 007 | Lý do |
|-----------|--------------|---------------|-------------|-------|
| `restaurant:detail` | `PublicRestaurantDetail` | 1 | **2** | thêm `hasLogo`, `hasCover`, `description` |
| `restaurant:menu` | thực đơn | 1 | 1 | không đổi |
| loại hình (`cuisine-types`) | danh sách | 1 | 1 | không đổi |

- Bản `v = 1` của chi tiết quán còn trong Redis: `unwrap` trả rỗng → coi là hỏng → `deleteBroken` → đọc database → nạp lại bản `v = 2`. Không cần xóa tay.
- `CacheEnvelope` thêm hàm tạo `(JsonMapper, int version)`; hàm tạo `(JsonMapper)` giữ `version = 1`. `PublicCacheKeys` thêm hàm tĩnh chọn phiên bản theo loại khóa; `PublicCache` giữ hai phong bì.
- `PublicRestaurantDetail.isComplete` **không** đòi `description` khác `null`; hai cờ là `boolean` nên thiếu trường phải bị bộ đọc chặt từ chối (đo ở research.md mục 2, ô 6; nếu không, đổi sang `Boolean` và kiểm `nonNull`).

## 4. Điểm xóa đệm W18–W23 (D73)

Nối tiếp bảng W01–W17 của 006 (`CacheInvalidationTest`). Mỗi dòng là **một lời gọi riêng** `cacheInvalidator.invalidateAfterCommit(restaurantId)` trong hàm công khai của `RestaurantMediaWriter`, đặt **ngay sau `saveAndFlush`** và **sau** nhánh trả sớm "không đổi gì".

| W | Thao tác | Hàm | Đường | Test | Không xóa đệm khi |
|---|----------|-----|-------|------|-------------------|
| W18 | đặt hoặc thay logo | `RestaurantMediaWriter.setLogo` | `PUT /restaurants/me/logo` | `RestaurantMediaInvalidationTest.setLogo…` | `400`, `413`, `404`, `409 STALE_VERSION`, `409 RESTAURANT_LOCKED`, rollback |
| W19 | xóa logo | `clearLogo` | `DELETE /restaurants/me/logo` | `…clearLogo…` | như W18, và **khi chưa có logo** (`200` không đổi gì) |
| W20 | đặt hoặc thay ảnh bìa | `setCover` | `PUT /restaurants/me/cover` | `…setCover…` | như W18 |
| W21 | xóa ảnh bìa | `clearCover` | `DELETE /restaurants/me/cover` | `…clearCover…` | như W19 |
| W22 | đặt hoặc sửa mô tả | `setDescription` | `PUT /restaurants/me/description` (mô tả khác rỗng) | `…setDescription…` | như W18, và **khi mô tả chuẩn hóa y hệt giá trị đang có** |
| W23 | xóa mô tả | `clearDescription` | `PUT /restaurants/me/description` (trống sau chuẩn hóa) | `…clearDescription…` | như W19 cho mô tả (đang `NULL`) |

Mỗi test kiểm bốn việc: (1) đặt tay khóa `restaurant:detail::{id}` và `restaurant:menu::{id}`, (2) thao tác thành công → cả hai khóa biến mất và `restaurant:gen::{id}` tăng, (3) ca lỗi và ca không đổi gì → cả hai khóa còn nguyên, `gen` không đổi, (4) sau thao tác, `GET /restaurants/{id}` công khai thấy dữ liệu mới ngay (SC-005). Đột biến "bỏ lời gọi" phải làm (2) đỏ.

Các điểm cũ **không đổi** (W01–W17): không thêm lời gọi vào `update`, `setOperatingStatus` hay luồng Admin. Hồ sơ `PENDING` không đổi ba cột này nên không có điểm nào mới ở `submit` và `resubmit`.

## 5. Câu SQL đọc công khai (D71)

Số câu của 006 giữ nguyên: danh sách 3 (4 khi có `q`), tìm món 3, chi tiết 1, thực đơn 2.

| Phản hồi | Câu thay đổi | Cột thêm |
|----------|--------------|----------|
| P1 danh sách quán | `PAGE_COLUMNS` (câu trang) | `(r.logo_url IS NOT NULL) AS has_logo` |
| P3 chi tiết quán | `DETAIL` | `(r.logo_url IS NOT NULL) AS has_logo`, `(r.cover_image_url IS NOT NULL) AS has_cover`, `r.description` |
| P2 tìm món, P4 thực đơn | — | không đổi |
| ảnh công khai (mới) | `SELECT r.logo_url FROM restaurants r WHERE r.id = :id AND r.approval_status = 'APPROVED'` (và `r.cover_image_url`) | 1 câu theo khóa chính; kết quả `NULL` hoặc không dòng đều là "không tìm thấy" |

`approval_status = 'APPROVED'` viết hằng trong SQL (như `PublicSql.RESTAURANT_VISIBLE`), không nhận từ tham số. Cờ tính trên các hàng đã chọn nên không đổi kế hoạch thực thi, không cần chỉ mục.

## 6. Ma trận trạng thái hồ sơ × thao tác ghi

| Trạng thái hồ sơ | Đặt, thay, xóa ảnh; đặt, sửa, xóa mô tả | Đọc ảnh của mình (M3, M6) | Ảnh công khai |
|------------------|------------------------------------------|---------------------------|---------------|
| chưa có quán | `404 RESTAURANT_NOT_FOUND` | `404` | `404` |
| `PENDING` | **`409 RESTAURANT_LOCKED`** (kể cả khi sẽ không đổi gì) | `200` nếu có ảnh (Story 1: chủ quán xem ở mọi trạng thái) | `404` |
| `REJECTED` | được | `200` nếu có ảnh | `404` |
| `APPROVED` | được | `200` nếu có ảnh | `200` nếu có ảnh; `404` nếu chưa |

Thứ tự khi nhiều lỗi cùng lúc: `401` → `403` → `400` (kể cả `version`) → `413` → `404` → `409 STALE_VERSION` → `409 RESTAURANT_LOCKED` → "không đổi gì" (`200`) → ghi (`200`).

Ghi chú: ở đường ảnh (M1, M4) bước `400`/`413` chạy **trước** khi biết quán có tồn tại hay không, theo mẫu 005; `404` đọc không khóa xảy ra trước khi ghi tệp.

## 7. Bản ghi phản hồi

| Bản ghi | Trường mới (ở cuối) | Chứa khóa tệp? |
|---------|---------------------|----------------|
| `RestaurantView` (chủ quán, Admin, `submit`) | `String description`, `boolean hasLogo`, `boolean hasCover` | Không |
| `PublicRestaurantItem` (P1) | `boolean hasLogo` | Không |
| `PublicRestaurantDetail` (P3) | `boolean hasLogo`, `boolean hasCover`, `String description` | Không |

`toString` của `RestaurantView` không đổi (không lộ mô tả vào log). Mô tả là văn bản thuần; mọi nơi hiển thị phải thoát (giao diện khách, giao diện chủ quán và Admin); service trả nguyên văn, không biến đổi `<`, `&`.
