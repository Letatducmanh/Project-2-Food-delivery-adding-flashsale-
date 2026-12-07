# Hợp đồng API công khai (tính năng 006)

Tiền tố qua Gateway: `/api/restaurant-service`. Không cần đăng nhập; token (kể cả sai, hết hạn) bị bỏ qua ở đường công khai; service không đọc `X-User-Id`, `X-User-Roles`. Phản hồi giống nhau với mọi người gọi. Tên tham số và hình dạng ở đây là quyết định D53–D56 (đã duyệt 2026-12-01).

## 0. Danh sách đường

| # | Đường | Việc | Đệm | Use case |
|---|-------|------|-----|----------|
| P1 | `GET /restaurants` | Danh sách quán, lọc, tìm theo tên quán | không | UC01, UC02 |
| P2 | `GET /dishes` | Tìm món (bắt buộc từ khóa) | không | UC02 |
| P3 | `GET /restaurants/{id}` | Chi tiết quán | `restaurant:detail::{id}` | UC03 |
| P4 | `GET /restaurants/{id}/menu` | Thực đơn | `restaurant:menu::{id}` | UC03 |
| (004) | `GET /cuisine-types` | 12 loại hình; **phản hồi không đổi**, thêm đệm | `cuisine-types::all` | UC01 |
| (005) | `GET /dishes/{dishId}/image` | Ảnh món; **không đổi** | không | UC03 |

`HEAD` được như `GET`. Phương thức khác → `405 METHOD_NOT_ALLOWED`. Đường không có → `404 NOT_FOUND`.

`{id}`: mã không phải số **qua Gateway** khi chưa đăng nhập → `401` (đường đó không công khai); có token hợp lệ hoặc gọi thẳng service → `404 RESTAURANT_NOT_FOUND`. Số quá 64 bit → `404`. `/restaurants/me` và `/restaurants/me/**` vẫn là đường của chủ quán.

Mã, phí giao, tên danh mục và món trong các ví dụ dưới đây chỉ để minh họa hình dạng, không phải dữ liệu mẫu thật.

**Bổ sung ở 007** (tính năng `007-anh-mo-ta-quan`; chi tiết ở `specs/007-anh-mo-ta-quan/contracts/public-api-delta.md`, đường ảnh ở `specs/007-anh-mo-ta-quan/contracts/public-image-api.md`). Chỉ thêm trường, nối ở cuối bản ghi; không đổi tên, kiểu hay nghĩa trường cũ; số câu SQL của P1 đến P4 không đổi.

- P1: mỗi quán thêm `hasLogo` (boolean).
- P3: thêm `hasLogo`, `hasCover` (boolean) và `description` (mô tả quán, chuỗi hoặc `null`). Phong bì đệm `restaurant:detail::{id}` tăng lên `v` 2; bản `v` 1 còn trong Redis bị coi là hỏng và nạp lại.
- P2 và P4 **không đổi** (P4 giữ `v` 1).
- Hai đường ảnh công khai mới: `GET /restaurants/{id}/logo` và `GET /restaurants/{id}/cover` (chỉ quán `APPROVED` có ảnh đó; mọi trường hợp khác `404 RESTAURANT_NOT_FOUND`).

## 1. Tham số

| Tham số | P1 | P2 | Quy tắc |
|---------|----|----|---------|
| `q` | tùy chọn | **bắt buộc** | bỏ mọi U+0000 trước tiên, rồi NFC, gộp khoảng trắng, cắt hai đầu; rỗng = vắng (P2: lỗi); 2–150 ký tự, đếm sau khi đã bỏ U+0000 |
| `cuisine` | tùy chọn | tùy chọn | một `slug` đang dùng; rỗng = vắng; chứa U+0000 coi là slug không tồn tại (`400`), kiểm trước khi gọi database |
| `minPrice`, `maxPrice` | tùy chọn | tùy chọn | chỉ chữ số, tối đa 18 chữ số, từ 0; gồm cả đầu mút; được gửi một đầu |
| `page` | tùy chọn | tùy chọn | từ 0, mặc định 0 |
| `size` | tùy chọn | tùy chọn | 1–100, mặc định 20 |

Tham số lạ bị bỏ qua. Gửi lặp `q`, `minPrice`, `maxPrice`: hành vi theo mặc định Spring, không bảo đảm, không test.

Mọi lỗi dữ liệu của `q`, `cuisine`, `minPrice`, `maxPrice`, `page`, `size` gom vào **một** phản hồi `400 VALIDATION_ERROR`:

| `field` | Khi nào |
|---------|---------|
| `q` | P2 thiếu hoặc rỗng sau chuẩn hóa (kể cả chỉ gồm khoảng trắng hoặc U+0000): thông điệp "Từ khóa là bắt buộc" |
| `q` | ngắn hơn 2 hoặc dài hơn 150 ký tự sau chuẩn hóa (ở cả P1 và P2): thông điệp "Từ khóa phải từ 2 đến 150 ký tự" |
| `cuisine` | slug không tồn tại, sai định dạng, đã ngừng dùng hoặc chứa U+0000: thông điệp "Loại hình không tồn tại hoặc đã ngừng dùng" |
| `cuisine` | gửi nhiều giá trị (kể cả khi tất cả hợp lệ): thông điệp "Chỉ được chọn một loại hình" |
| `minPrice` | không phải chữ số (âm, thập phân, dấu cộng, chữ, khoảng trắng), quá 18 chữ số: thông điệp "Giá thấp nhất phải là số nguyên từ 0, tối đa 18 chữ số" |
| `maxPrice` | như trên: thông điệp "Giá cao nhất phải là số nguyên từ 0, tối đa 18 chữ số" |
| `maxPrice` | nhỏ hơn `minPrice` (chỉ so khi cả hai đầu hợp lệ): thông điệp "Giá cao nhất không được nhỏ hơn giá thấp nhất" |
| `page`, `size` | ngoài khoảng ("Số trang phải từ 0 trở lên", "Kích thước trang phải từ 1 đến 100"); không phải số nguyên cũng là lỗi nhưng được báo riêng, như 004 |

## 2. P1 – danh sách quán

```json
{
  "content": [
    {
      "id": 145,
      "name": "Phở Bát Đá Ông Tư",
      "cuisines": [ { "id": 2, "name": "Bún, phở, miến", "slug": "bun-pho-mien", "icon": "/icons/cuisine/bun-pho-mien.svg", "position": 1 } ],
      "ratingAvg": 0.00,
      "ratingCount": 0,
      "deliveryFee": 15000,
      "operatingStatus": "OPEN"
    }
  ],
  "page": 0, "size": 20, "totalElements": 11, "totalPages": 1
}
```

Thứ tự: không có `q`: `OPEN` trước `PAUSED`, rồi `ratingAvg` giảm, `ratingCount` giảm, `id` tăng. Có `q`: bậc khớp (trùng khít, bắt đầu bằng, chứa) rồi thứ tự trên. Có `minPrice` hoặc `maxPrice`: chỉ quán có ít nhất một món công khai trong khoảng (món hết vẫn tính). Không kết quả: `content: []`, `totalElements: 0`.

## 3. P2 – tìm món

```json
{
  "content": [
    {
      "id": 812, "name": "Bún bò Huế giò heo", "price": 59000, "available": true,
      "restaurant": { "id": 145, "name": "Phở Bát Đá Ông Tư", "operatingStatus": "OPEN", "deliveryFee": 15000 }
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

Mã và giá trị ở ví dụ chỉ minh họa. Thứ tự: bậc khớp, rồi món của quán đang mở trước, rồi `id` tăng. Ảnh: `GET /dishes/{id}/image` (phản hồi không chứa đường ảnh).

Với từ khóa chỉ gồm ký tự bị bỏ hết khi chuẩn hóa (ví dụ chỉ dấu thanh), P1 và P2 trả trang rỗng.

## 4. P3 – chi tiết quán

```json
{
  "id": 145, "name": "Phở Bát Đá Ông Tư",
  "street": "…", "ward": "…", "province": "…",
  "cuisines": [ { "id": 2, "name": "Bún, phở, miến", "slug": "bun-pho-mien", "icon": "…", "position": 1 } ],
  "ratingAvg": 0.00, "ratingCount": 0, "deliveryFee": 15000, "operatingStatus": "OPEN"
}
```

## 5. P4 – thực đơn

```json
{
  "restaurantId": 145,
  "categories": [
    { "id": 31, "name": "Phở", "dishes": [ { "id": 812, "name": "Phở tái", "description": "…", "price": 55000, "available": true } ] },
    { "id": null, "name": null, "dishes": [ { "id": 820, "name": "Trà đá", "description": null, "price": 15000, "available": false } ] }
  ]
}
```

- Danh mục theo `display_order` rồi mã; món theo `display_order` rồi mã.
- Danh mục không có món công khai không xuất hiện.
- Nhóm `id: null, name: null` chỉ có khi có món công khai không danh mục, luôn đứng cuối.
- Quán không có món công khai: `categories: []`.
- Không phân trang.

## 6. Trường không bao giờ xuất hiện

`phone`, `ownerId`, `version`, `approvalStatus`, `reviewNote`, `reviewedBy`, `reviewedAt`, `documents`, `openTime`, `closeTime`, `description` của quán (ở P1, P2, P4; từ 007 có ở P3, xem dưới), đường ảnh, khóa tệp (kể cả `logoKey`, `coverKey`, `logo_url`, `cover_image_url`, `logoUrl`, `coverImageUrl`), `createdAt`, `updatedAt`, `submittedAt`. Test duyệt toàn bộ JSON của P1–P4 theo danh sách này.

**Sửa ở 007:** `description` **của quán** không còn nằm trong danh sách trên đối với **P3** (chi tiết quán có `description` ở gốc, chuỗi hoặc `null`); vẫn **không** có ở P1, P2, P4. `description` của **món** trong P4 có từ 006, không đổi. Logo và ảnh bìa chỉ lộ qua cờ `hasLogo`, `hasCover`; không bao giờ trả đường ảnh hay khóa tệp.

**Tương thích về sau**: tính năng sau chỉ thêm trường; không đổi tên, kiểu hay nghĩa trường đã có. Tính năng ảnh quán thêm cả trường báo quán có ảnh hay không (đã làm ở 007: `hasLogo`, `hasCover`). Khi thêm trường vào P3 hoặc P4 phải tăng `v` của giá trị đệm.

## 7. Lỗi

Định dạng chung của restaurant-service (`specs/004-nha-hang/contracts/restaurant-api.md` mục 17). **Không thêm mã mới.**

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Mục 1 |
| 401 | `UNAUTHENTICATED` | Chỉ từ Gateway: đường không khớp mẫu công khai, không token |
| 404 | `RESTAURANT_NOT_FOUND` ("Không tìm thấy quán") | P3, P4: quán chờ duyệt, bị từ chối, không tồn tại, mã không hợp lệ |
| 405 | `METHOD_NOT_ALLOWED` | Phương thức khác |
| 429 | `TOO_MANY_REQUESTS` | Gateway: quá 10 yêu cầu/giây, dồn 20, theo địa chỉ |
| 500 | `INTERNAL_ERROR` | Lỗi không dự kiến. Redis lỗi **không** sinh lỗi cho người gọi |
