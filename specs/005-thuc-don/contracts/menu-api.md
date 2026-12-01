# Hợp đồng HTTP: thực đơn của chủ quán (tính năng 005)

Bổ sung vào hợp đồng của 004 (`specs/004-nha-hang/contracts/restaurant-api.md`); mục 17 và 18 của hợp đồng 004 (định dạng lỗi, header Gateway) **giữ nguyên** và áp dụng ở đây. URL ngoài là `/api/restaurant-service/<đường-dẫn>`; Gateway cắt hai đoạn đầu nên service nhận `/<đường-dẫn>`. Yêu cầu và phản hồi là `application/json`, UTF-8, **trừ** hai đường nhận tệp (`multipart/form-data`) và đường ảnh (phản hồi là byte của ảnh, xem `dish-image.md`). Thời gian là chuỗi ISO-8601 UTC. Tiền là số nguyên đồng.

Danh tính do Gateway gắn (`X-User-Id`, `X-User-Roles`); service xác định quán của chủ quán từ `X-User-Id`, **không** nhận mã quán hay mã chủ từ thân yêu cầu (FR-002). Mọi đường trong tài liệu này đòi vai trò `MERCHANT` (luật `/restaurants/me/**` của 004 đã phủ; service tự kiểm lại).

## Điều kiện chung của mọi thao tác dưới `/restaurants/me/menu-categories` và `/restaurants/me/dishes`

1. Chủ quán **chưa nộp hồ sơ** → `404 RESTAURANT_NOT_FOUND`.
2. Quán **chưa duyệt** (`PENDING` hoặc `REJECTED`) → `409 RESTAURANT_STATE_INVALID`, thông báo "Chỉ quán đã duyệt mới quản lý thực đơn" (FR-001).
3. Quán đang **tạm ngưng nhận đơn** (`PAUSED`): **vẫn làm được mọi thao tác** (FR-001, spec C7); cờ nhận đơn không được kiểm.

| # | Thao tác | Phương thức, URL ngoài | Ở Gateway |
|---|----------|------------------------|-----------|
| 1 | Danh sách danh mục | `GET /api/restaurant-service/restaurants/me/menu-categories` | cần đăng nhập |
| 2 | Tạo danh mục | `POST .../restaurants/me/menu-categories` | cần đăng nhập |
| 3 | Đổi tên danh mục | `PUT .../restaurants/me/menu-categories/{categoryId}` | cần đăng nhập |
| 4 | Sắp xếp danh mục | `PUT .../restaurants/me/menu-categories/order` | cần đăng nhập |
| 5 | Xóa danh mục | `DELETE .../restaurants/me/menu-categories/{categoryId}` | cần đăng nhập |
| 6 | Danh sách món | `GET .../restaurants/me/dishes?page&size` | cần đăng nhập |
| 7 | Thêm món | `POST .../restaurants/me/dishes` | route tải ảnh (6 MiB) |
| 8 | Xem một món | `GET .../restaurants/me/dishes/{dishId}` | cần đăng nhập |
| 9 | Sửa tên, mô tả, ảnh | `PUT .../restaurants/me/dishes/{dishId}` | route tải ảnh (6 MiB) |
| 10 | Đổi giá | `PUT .../restaurants/me/dishes/{dishId}/price` | cần đăng nhập |
| 11 | Đổi danh mục của món | `PUT .../restaurants/me/dishes/{dishId}/category` | cần đăng nhập |
| 12 | Còn món, hết món | `PUT .../restaurants/me/dishes/{dishId}/availability` | cần đăng nhập |
| 13 | Xóa món (xóa mềm) | `DELETE .../restaurants/me/dishes/{dishId}` | cần đăng nhập |
| 14 | Ảnh món (có đăng nhập) | `GET .../restaurants/me/dishes/{dishId}/image` | cần đăng nhập; xem `dish-image.md` |

Đường khác phương thức đã nêu nhận `405`; đường không có nhận `404 NOT_FOUND` (do khung Spring MVC, cùng định dạng lỗi). `{categoryId}`, `{dishId}` **trên đường dẫn** không phải số nguyên 64 bit hợp lệ → `404 CATEGORY_NOT_FOUND` (đường 3, 5) hoặc `404 DISH_NOT_FOUND` (không lộ khác biệt, FR-003). `categoryId` nằm **trong thân hoặc phần biểu mẫu** (đường 7, 11) sai, không thuộc quán hoặc không tồn tại → `400 VALIDATION_ERROR` tại `categoryId` (FR-011), không phải `404`.

## 0. Hình dạng dữ liệu dùng chung

### `CategoryView`

```json
{ "id": 3, "name": "Món chính", "displayOrder": 0 }
```

### `DishView` (đường 6, 7, 8, 9, 10, 11, 12)

```json
{
  "id": 31,
  "version": 2,
  "restaurantId": 7,
  "name": "Bún bò Huế",
  "description": "Nước dùng đậm, chả cua, giò heo",
  "price": 55000,
  "categoryId": 3,
  "categoryName": "Món chính",
  "approvalStatus": "REJECTED",
  "reviewNote": "Ảnh món không rõ",
  "reviewedBy": 1,
  "reviewedAt": "2026-11-25T03:15:42Z",
  "available": true,
  "submittedAt": "2026-11-24T09:00:00Z",
  "createdAt": "2026-11-24T09:00:00Z",
  "updatedAt": "2026-11-25T03:15:42Z"
}
```

- `approvalStatus` ∈ `PENDING` (chờ duyệt), `APPROVED` (đã duyệt), `REJECTED` (bị từ chối), `REMOVED` (đã bị gỡ).
- `reviewNote` có giá trị khi `REJECTED` hoặc `REMOVED` (lý do, FR-016); `null` ở trạng thái khác. `reviewedBy`, `reviewedAt` là người và thời điểm xử lý gần nhất; `null` khi chưa từng có quyết định hoặc sau khi **gửi lại** (xóa thông tin cũ, FR-018).
- `categoryId`, `categoryName` là `null` khi món không có danh mục (chưa chọn hoặc danh mục đã bị xóa).
- `version` là số phiên bản cho khóa lạc quan: gửi lại nguyên giá trị này ở đường 9, 10, 11. Đường 12 không cần.
- `submittedAt` là thời điểm gửi duyệt gần nhất (tạo món, hoặc sửa rồi gửi lại).
- **Không có URL ảnh trong phản hồi**: ảnh luôn lấy ở đường 14 hoặc đường công khai theo mã món (`dish-image.md`).
- Món đã xóa mềm không bao giờ xuất hiện.

### Trang kết quả

`{ "content": [...], "page": 0, "size": 20, "totalElements": 3, "totalPages": 1 }`, `page` từ 0 (mặc định 0), `size` mặc định 20 tối đa 100; ngoài khoảng là `400 VALIDATION_ERROR` tại `page` hoặc `size` (như 004). Trang vượt dữ liệu trả `content` rỗng. Thứ tự: **mã món tăng dần** (`research.md` D27).

## 1. Danh mục món (UC24.1)

### Đường 1: danh sách

`200` + mảng `CategoryView` theo `displayOrder` tăng dần rồi `id` tăng dần. **Không phân trang** (cần đủ danh mục để sắp xếp). Quán chưa có danh mục → `[]`.

### Đường 2: tạo

JSON `{ "name": "Món chính" }`. `name`: bắt buộc, bỏ khoảng trắng hai đầu và chuẩn hóa NFC (D19), 1 đến 100 ký tự. Danh mục mới có `displayOrder` = (lớn nhất hiện có) + 1, hoặc 0 nếu chưa có. `201` + `CategoryView`.

### Đường 3: đổi tên

JSON `{ "name": "Đồ uống" }`, quy tắc `name` như đường 2. `200` + `CategoryView`. Đổi sang đúng tên hiện tại (kể cả chỉ đổi hoa thường của chính nó) thành công.

### Đường 4: sắp xếp

JSON `{ "categoryIds": [5, 3, 4] }`: **toàn bộ** mã danh mục của quán theo thứ tự mới (mã đầu hiển thị trước). `displayOrder` được gán lại 0, 1, 2, ... theo thứ tự đó. `200` + mảng `CategoryView` mới. Danh sách thiếu mã, thừa mã không thuộc quán, hoặc trùng mã (do danh mục vừa được tạo hoặc xóa ở tab khác) → `409 CATEGORY_LIST_CHANGED` ("Danh mục đã thay đổi, hãy mở lại danh sách"). Danh sách rỗng khi quán chưa có danh mục: `200 []`. `categoryIds` thiếu hoặc không phải mảng số → `400 VALIDATION_ERROR` tại `categoryIds`.

### Đường 5: xóa

`204 No Content`. Các món thuộc danh mục **không bị xóa** và không đổi trạng thái duyệt, giá hay còn/hết món; chúng chỉ mất danh mục (`categoryId = null`) (FR-010). Danh mục thuộc quán khác hoặc không tồn tại → `404 CATEGORY_NOT_FOUND`.

| HTTP | `code` | Khi nào (đường 2, 3) |
|------|--------|----------------------|
| 400 | `VALIDATION_ERROR` | `name` thiếu, rỗng sau khi bỏ khoảng trắng, hoặc quá 100 ký tự (`errors[].field = name`) |
| 404 | `CATEGORY_NOT_FOUND` | Đường 3, 5: `{categoryId}` trên đường dẫn không có, của quán khác hoặc không phải số. Đường 4 **không** dùng mã này (mã lạ trong `categoryIds` → `409 CATEGORY_LIST_CHANGED`) |
| 409 | `CATEGORY_NAME_TAKEN` | Trùng tên với danh mục khác của cùng quán, không phân biệt chữ hoa chữ thường (`errors[].field = name`), kể cả khi hai yêu cầu đến cùng lúc (FR-006). Chữ có dấu và không dấu là hai tên khác nhau |
| 409 | `CATEGORY_LIST_CHANGED` | Đường 4 |

## 2. Thêm món (đường 7, UC24.2)

`POST /restaurants/me/dishes`, `Content-Type: multipart/form-data`. Các phần:

| Phần | Kiểu | Quy tắc |
|------|------|---------|
| `name` | chữ | Bắt buộc; bỏ khoảng trắng hai đầu; ≤ 150 ký tự |
| `description` | chữ | Tùy chọn; ≤ 1000 ký tự; rỗng hoặc vắng → không có mô tả |
| `price` | chữ số | Bắt buộc; số nguyên đồng `1..10000000` (FR-012) |
| `categoryId` | chữ số | Tùy chọn; phải là danh mục của chính quán (FR-011) |
| `image` | tệp | **Bắt buộc** khi tạo; JPEG hoặc PNG theo nội dung thật; 1 byte đến 5 MiB (5 242 880 byte) (FR-035) |

Thành công `201 Created` + `DishView`: `approvalStatus = PENDING`, `available = true`, `version = 0`, `submittedAt = createdAt`, vào hàng chờ của Admin với loại "món mới" (FR-013). **Không** sự kiện nào.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Sai trường (`name`, `description`, `price` không phải số nguyên hoặc ngoài khoảng hoặc vượt 64 bit, `categoryId` không phải số hoặc không thuộc quán hoặc không tồn tại); thiếu `image`; ảnh rỗng; ảnh không phải JPEG hoặc PNG theo nội dung (kể cả PDF hoặc tệp đổi đuôi, khai báo mâu thuẫn nội dung); `errors[]` theo từng trường (`name`, `price`, `categoryId`, `image`) |
| 413 | `PAYLOAD_TOO_LARGE` | Ảnh quá 5 MiB (`errors[].field = image`), hoặc cả yêu cầu vượt vòng ngoài của multipart (không có `errors`) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Không phải `multipart/form-data` |
| 404, 409 | `RESTAURANT_NOT_FOUND`, `RESTAURANT_STATE_INVALID` | Điều kiện chung ở đầu tài liệu |
| 500 | `INTERNAL_ERROR` | Lỗi ghi tệp hoặc ghi dữ liệu; không để lại món hay tệp (FR-014, SC-003) |

Thứ tự kiểm tra: vai trò (401, 403) → trường chữ và sự có mặt của `image` (400) → kích thước ảnh (413) → loại ảnh theo nội dung (400) → quán và danh mục (404, 409, 400 tại `categoryId`) → ghi tệp → giao dịch DB. Mọi kiểm tra xong trước khi ghi bất kỳ tệp nào; lỗi sau khi ghi tệp xóa tệp mới (D2 của 004).

## 3. Xem danh sách và một món (đường 6, 8; FR-016, FR-017)

- Đường 6: `200` trang `DishView` của mọi món chưa xóa mềm của quán, ở mọi trạng thái, theo mã món tăng dần.
- Đường 8: `200` + `DishView`. Món không tồn tại, của quán khác, hoặc đã xóa mềm → `404 DISH_NOT_FOUND` (cùng thân lỗi, FR-003).

## 4. Sửa tên, mô tả, ảnh (đường 9, UC24.3, FR-018)

`PUT /restaurants/me/dishes/{dishId}`, `Content-Type: multipart/form-data`:

| Phần | Kiểu | Quy tắc |
|------|------|---------|
| `version` | chữ số | Bắt buộc; `version` của `DishView` mà người gọi đã thấy (FR-021) |
| `name` | chữ | Bắt buộc; như đường 7 |
| `description` | chữ | Tùy chọn; **vắng hoặc rỗng = xóa mô tả** (thay toàn bộ, như 004) |
| `image` | tệp | **Tùy chọn**: vắng = giữ ảnh cũ; có = thay ảnh (quy tắc tệp như đường 7) |

Không có thao tác đổi giá hay danh mục ở đường này (đã có đường 10, 11).

| Trạng thái hiện tại | Kết quả |
|---------------------|---------|
| `APPROVED` hoặc `REJECTED` và có thay đổi (tên hoặc mô tả khác giá trị đang lưu, hoặc có ảnh mới) | `200` + `DishView`: `approvalStatus = PENDING`, tạm ẩn với khách, `reviewNote/reviewedBy/reviewedAt = null`, `submittedAt` = bây giờ, vào hàng chờ với loại "món sửa lại", `version` tăng; ảnh cũ bị xóa khỏi kho sau khi lưu thành công |
| `APPROVED` hoặc `REJECTED` và **không có thay đổi** (tên, mô tả y hệt, không có ảnh mới) | `200` + `DishView` hiện tại, **không** đổi gì (D32) |
| `PENDING` | `409 DISH_LOCKED` ("Món đang chờ duyệt, chưa sửa được") |
| `REMOVED` | `409 DISH_REMOVED` ("Món đã bị gỡ, không sửa được; hãy tạo món mới") |

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Thiếu hoặc sai `version`, `name`, `description`, `image` như đường 7 |
| 413 | `PAYLOAD_TOO_LARGE` | Ảnh quá 5 MiB |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Không phải `multipart/form-data` |
| 404 | `DISH_NOT_FOUND` | Món không thuộc quán hoặc đã xóa mềm |
| 409 | `STALE_VERSION` | `version` khác giá trị đang lưu ("Dữ liệu đã thay đổi, hãy mở lại món"); kiểm trước kiểm trạng thái |
| 409 | `DISH_LOCKED`, `DISH_REMOVED` | Bảng trên |

## 5. Đổi giá (đường 10, FR-023)

`PUT .../dishes/{dishId}/price`, JSON `{ "version": 2, "price": 60000 }`. `price`: số nguyên đồng `1..10000000`, gửi dạng số nguyên JSON hoặc chuỗi chỉ gồm chữ số (`"60000"`); `version` phải là số nguyên JSON.

| Trạng thái hiện tại | Kết quả |
|---------------------|---------|
| `APPROVED` | `200` + `DishView`: giá mới **có hiệu lực ngay**, vẫn `APPROVED`, không vào hàng chờ, không cần duyệt lại; `version` tăng |
| `REJECTED` | `200` + `DishView`: **về `PENDING`** như sửa nội dung (đổi giá là cách gửi lại khi lý do từ chối là về giá), loại "món sửa lại" |
| `PENDING` | `409 DISH_LOCKED` |
| `REMOVED` | `409 DISH_REMOVED` |

Giá bằng giá hiện tại: `200` giữ nguyên (D32). Lỗi: `400 VALIDATION_ERROR` tại `price` hoặc `version`; `404 DISH_NOT_FOUND`; `409 STALE_VERSION`.

Thứ tự kiểm: dữ liệu (400) → quán (404, 409) → món (404) → `version` (409 `STALE_VERSION`) → trạng thái (409 `DISH_LOCKED`, `DISH_REMOVED`) → giá không đổi (200). Vì `version` kiểm trước trạng thái, yêu cầu gửi sau khi Admin vừa xử lý món nhận `409 STALE_VERSION`.

## 6. Đổi danh mục của món (đường 11, FR-020)

`PUT .../dishes/{dishId}/category`, JSON `{ "version": 2, "categoryId": 4 }`; `categoryId` là `null` **hoặc vắng khỏi thân** đều nghĩa là bỏ danh mục (thân `{ "version": 2 }` cũng bỏ danh mục). Danh mục phải thuộc chính quán.

> **Ghi chú cho frontend:** luôn gửi `categoryId` tường minh (mã danh mục, hoặc `null` khi muốn bỏ). Thân thiếu trường này vẫn được chấp nhận và làm món mất danh mục, nên quên gửi sẽ không báo lỗi.

| Trạng thái hiện tại | Kết quả |
|---------------------|---------|
| `APPROVED` hoặc `REJECTED` | `200` + `DishView`: đổi danh mục **ngay**, **giữ nguyên trạng thái duyệt** (món bị từ chối vẫn bị từ chối, không phải gửi lại), không vào hàng chờ; `version` tăng |
| `PENDING` | `409 DISH_LOCKED` |
| `REMOVED` | `409 DISH_REMOVED` |

Lỗi: `400 VALIDATION_ERROR` tại `version`, hoặc tại `categoryId` khi không phải số, không thuộc quán hoặc không tồn tại (`errors[].field = categoryId`, FR-011; thống nhất với đường 7); `404 DISH_NOT_FOUND`; `409 STALE_VERSION`. Cùng danh mục hiện tại: `200` giữ nguyên.

Thứ tự kiểm: `version` và kiểu của `categoryId` (400) → quán (404, 409) → món (404) → `version` (409 `STALE_VERSION`, kể cả sau khi Admin vừa xử lý món) → trạng thái (409) → cùng danh mục hiện tại (200) → danh mục thuộc quán (400 tại `categoryId`). Vì vậy món `PENDING` gửi một danh mục lạ nhận `409 DISH_LOCKED`.

## 7. Còn món, hết món (đường 12, FR-024, UC23.2)

`PUT .../dishes/{dishId}/availability`, JSON `{ "available": false }`. **Không cần `version`** (thao tác lặp lại được).

| Trạng thái hiện tại | Kết quả |
|---------------------|---------|
| `APPROVED` hoặc `REJECTED` | `200` + `DishView`: cờ đổi ngay, trạng thái duyệt không đổi, không cần duyệt lại. Đặt đúng giá trị đang có vẫn `200`, giữ nguyên, `version` không đổi; đặt giá trị khác làm `version` tăng |
| `PENDING` | `409 DISH_LOCKED` |
| `REMOVED` | `409 DISH_REMOVED` |

Lỗi: `400 VALIDATION_ERROR` khi `available` thiếu hoặc không phải `true`/`false`; `404 DISH_NOT_FOUND`.

## 8. Xóa món (đường 13, FR-025)

`DELETE .../dishes/{dishId}` → `204`. Xóa **mềm** (ghi `deletedAt`, giữ bản ghi và tệp ảnh), áp dụng cho **mọi trạng thái** (kể cả `PENDING`: món rời hàng chờ của Admin, và `REMOVED`). Không đòi `version`. Món đã xóa không khôi phục được và mọi thao tác sau đó trên nó, của bất kỳ ai, trả `404 DISH_NOT_FOUND`. Xóa món đã xóa hoặc không thuộc quán → `404 DISH_NOT_FOUND`.

## 9. Bảng mã lỗi bổ sung của restaurant-service (nối bảng mục 17 của 004)

| HTTP | `code` | Ghi chú |
|------|--------|---------|
| 404 | `DISH_NOT_FOUND` | Món không có, của quán khác hoặc đã xóa mềm (cùng thân lỗi); cũng cho Admin |
| 404 | `CATEGORY_NOT_FOUND` | `{categoryId}` **trên đường dẫn** của đường 3, 5 không có, của quán khác hoặc không phải số. **Không** dùng cho `categoryId` trong thân hoặc biểu mẫu (đường 7, 11: `400 VALIDATION_ERROR` tại `categoryId`) và không dùng cho đường 4 (`409 CATEGORY_LIST_CHANGED`) |
| 409 | `DISH_LOCKED` | Món đang chờ duyệt, thao tác của chủ quán (trừ xóa) bị khóa |
| 409 | `DISH_REMOVED` | Món đã bị gỡ, thao tác của chủ quán (trừ xóa) bị từ chối |
| 409 | `DISH_STATE_INVALID` | Admin gỡ món không ở trạng thái đã duyệt (chờ duyệt, bị từ chối) |
| 409 | `CATEGORY_NAME_TAKEN` | Tên danh mục trùng (không phân biệt hoa thường), kèm `errors[].field = name` |
| 409 | `CATEGORY_LIST_CHANGED` | Danh sách sắp xếp không khớp tập danh mục hiện có |
| 500 | `IMAGE_FILE_MISSING` | Bản ghi món còn nhưng tệp ảnh đã mất khỏi kho; thông báo chung, không lộ đường dẫn |

Dùng lại nguyên của 004: `VALIDATION_ERROR`, `UNAUTHENTICATED`, `FORBIDDEN`, `RESTAURANT_NOT_FOUND` (chưa nộp hồ sơ), `RESTAURANT_STATE_INVALID` (quán chưa duyệt), `STALE_VERSION`, `ALREADY_PROCESSED`, `PAYLOAD_TOO_LARGE`, `INTERNAL_ERROR`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`.

## 10. Ma trận trạng thái (tóm tắt, bản đầy đủ ở `data-model.md` mục 5)

| Thao tác của chủ quán | `PENDING` | `APPROVED` | `REJECTED` | `REMOVED` |
|-----------------------|-----------|------------|------------|-----------|
| Sửa tên, mô tả, ảnh | `DISH_LOCKED` | → `PENDING` | → `PENDING` | `DISH_REMOVED` |
| Đổi giá | `DISH_LOCKED` | giữ `APPROVED` | → `PENDING` | `DISH_REMOVED` |
| Đổi danh mục | `DISH_LOCKED` | giữ `APPROVED` | giữ `REJECTED` | `DISH_REMOVED` |
| Còn/hết món | `DISH_LOCKED` | giữ `APPROVED` | giữ `REJECTED` | `DISH_REMOVED` |
| Xóa món | được | được | được | được |
