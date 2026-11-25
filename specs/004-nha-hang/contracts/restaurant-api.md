# Hợp đồng HTTP của restaurant-service (tính năng 004)

Áp dụng cho frontend (tính năng sau) và mọi bên gọi qua Gateway. URL ngoài là `/api/restaurant-service/<đường-dẫn>`; Gateway cắt hai đoạn đầu nên service nhận `/<đường-dẫn>` (`specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 1). Yêu cầu và phản hồi là `application/json`, UTF-8, **trừ** hai đường nộp tệp (yêu cầu `multipart/form-data`) và hai đường tải tệp (phản hồi là byte của tệp). Thời gian trong phản hồi là chuỗi ISO-8601 UTC (ví dụ `2026-11-22T03:15:42Z`). Tiền là số nguyên đồng.

Danh tính do Gateway gắn: `X-User-Id` (mã người dùng), `X-User-Roles` (mã vai trò viết hoa, nối bằng dấu phẩy). Service **không** nhận mã chủ quán hay vai trò từ thân yêu cầu.

| # | Thao tác | Phương thức, URL ngoài | Vai trò | Ở Gateway |
|---|----------|------------------------|---------|-----------|
| 1 | Danh sách loại hình | `GET /api/restaurant-service/cuisine-types` | ai cũng được | công khai |
| 2 | Nộp hồ sơ lần đầu | `POST /api/restaurant-service/restaurants/me` | `MERCHANT` | route tải tệp (21 MiB) |
| 3 | Xem hồ sơ của tôi | `GET /api/restaurant-service/restaurants/me` | `MERCHANT` | cần đăng nhập |
| 4 | Sửa thông tin và loại hình | `PUT /api/restaurant-service/restaurants/me` | `MERCHANT` | cần đăng nhập |
| 5 | Gửi lại hồ sơ bị từ chối | `POST /api/restaurant-service/restaurants/me/resubmit` | `MERCHANT` | cần đăng nhập |
| 6 | Nộp giấy tờ (thay giấy hoặc giấy mới) | `POST /api/restaurant-service/restaurants/me/documents/{docType}` | `MERCHANT` | route tải tệp (21 MiB) |
| 7 | Tải tệp giấy tờ của tôi | `GET /api/restaurant-service/restaurants/me/documents/{documentId}/file` | `MERCHANT` | cần đăng nhập |
| 8 | Bật hoặc tạm ngưng nhận đơn | `PUT /api/restaurant-service/restaurants/me/operating-status` | `MERCHANT` | cần đăng nhập |
| 9 | Hàng chờ hồ sơ | `GET /api/restaurant-service/admin/restaurants/pending` | `ADMIN` | cần đăng nhập |
| 10 | Quán đã duyệt có giấy mới chờ xem | `GET /api/restaurant-service/admin/restaurants/pending-documents` | `ADMIN` | cần đăng nhập |
| 11 | Chi tiết hồ sơ | `GET /api/restaurant-service/admin/restaurants/{id}` | `ADMIN` | cần đăng nhập |
| 12 | Tải tệp giấy tờ (Admin) | `GET /api/restaurant-service/admin/restaurants/{id}/documents/{documentId}/file` | `ADMIN` | cần đăng nhập |
| 13 | Duyệt giấy tờ | `POST /api/restaurant-service/admin/restaurants/{id}/documents/{documentId}/approve` | `ADMIN` | cần đăng nhập |
| 14 | Từ chối giấy tờ | `POST /api/restaurant-service/admin/restaurants/{id}/documents/{documentId}/reject` | `ADMIN` | cần đăng nhập |
| 15 | Duyệt hồ sơ | `POST /api/restaurant-service/admin/restaurants/{id}/approve` | `ADMIN` | cần đăng nhập |
| 16 | Từ chối hồ sơ | `POST /api/restaurant-service/admin/restaurants/{id}/reject` | `ADMIN` | cần đăng nhập |

Đường khác phương thức đã nêu nhận `405`; đường không có nhận `404 NOT_FOUND` (do khung Spring MVC, cùng định dạng lỗi).

`docType` ở đường 6 là một trong `BUSINESS_LICENSE`, `FOOD_SAFETY_CERTIFICATE` (loại khác: `400 VALIDATION_ERROR` tại trường `docType`).

Số lần gọi từ hàng chờ tới quyết định cuối (SC-002) là 7: đường 9, 11, hai lần 12, hai lần 13, một lần 15.

## 0. Hình dạng dữ liệu dùng chung

### `RestaurantView` (đường 2, 3, 4, 5, 8, 15, 16)

```json
{
  "id": 7,
  "version": 3,
  "ownerId": 42,
  "name": "Quán Bún Bò Cô Ba",
  "phone": "0901234567",
  "street": "12 Nguyễn Trãi",
  "ward": "Phường Bến Thành",
  "province": "TP. Hồ Chí Minh",
  "deliveryFee": 15000,
  "approvalStatus": "REJECTED",
  "reviewNote": "Địa chỉ không khớp giấy phép",
  "reviewedBy": 1,
  "reviewedAt": "2026-11-22T03:15:42Z",
  "operatingStatus": "PAUSED",
  "submittedAt": "2026-11-21T09:00:00Z",
  "cuisines": [
    { "id": 2, "name": "Bún, phở, miến", "slug": "bun-pho-mien", "icon": "/icons/cuisine/bun-pho-mien.svg", "position": 1 },
    { "id": 1, "name": "Cơm", "slug": "com", "icon": "/icons/cuisine/com.svg", "position": 2 }
  ],
  "documents": [ /* DocumentView, mọi dòng trừ trạng thái SUPERSEDED */ ]
}
```

- `approvalStatus` ∈ `PENDING`, `APPROVED`, `REJECTED`; `operatingStatus` ∈ `OPEN`, `PAUSED`.
- `reviewNote`, `reviewedBy`, `reviewedAt` là `null` khi chưa từng bị từ chối/duyệt, hoặc sau khi **gửi lại** (xóa lý do cũ, FR-018). Khi duyệt: `reviewNote` là `null`, `reviewedBy`, `reviewedAt` có giá trị.
- `ownerId` và `reviewedBy` có trong phản hồi cho cả hai vai trò (là mã người dùng, không phải dữ liệu nhạy cảm).
- `version` là số phiên bản cho khóa lạc quan: gửi lại nguyên giá trị này ở đường 4 và 5.
- `submittedAt` là `created_at` của nhà hàng (thời điểm gửi hồ sơ lần đầu).
- Chưa có mô tả, giờ mở cửa, ảnh (ngoài phạm vi 004): các trường này không xuất hiện.

### `DocumentView`

```json
{
  "id": 11,
  "docType": "BUSINESS_LICENSE",
  "fileName": "gpkd.pdf",
  "contentType": "application/pdf",
  "fileSizeBytes": 183204,
  "status": "PENDING",
  "reviewNote": null,
  "reviewedBy": null,
  "reviewedAt": null,
  "uploadedAt": "2026-11-21T09:00:00Z"
}
```

`status` ∈ `PENDING`, `APPROVED`, `REJECTED`, `SUPERSEDED`. Đường dẫn lưu trên đĩa **không bao giờ** xuất hiện.

### Trang kết quả

```json
{ "content": [ /* phần tử */ ], "page": 0, "size": 20, "totalElements": 3, "totalPages": 1 }
```

Tham số `page` (từ 0, mặc định 0) và `size` (mặc định 20, tối đa 100) ở đường 9 và 10; `size` ngoài khoảng `1..100` hoặc `page < 0` là `400 VALIDATION_ERROR`.

## 1. Danh sách loại hình (công khai)

`GET /cuisine-types` → `200`:

```json
[ { "id": 1, "name": "Cơm", "slug": "com", "icon": "/icons/cuisine/com.svg", "displayOrder": 1 } ]
```

Chỉ loại `is_active`, sắp theo `displayOrder`; ngay sau `V2` là 12 phần tử. Không cần token; token có (kể cả sai) bị Gateway bỏ qua ở đường công khai.

## 2. Nộp hồ sơ lần đầu

`POST /restaurants/me`, `Content-Type: multipart/form-data`. Các phần:

| Phần | Kiểu | Quy tắc |
|------|------|---------|
| `name` | chữ | Bắt buộc; bỏ khoảng trắng hai đầu; ≤ 150 ký tự |
| `phone` | chữ | Bắt buộc; bỏ khoảng trắng và dấu `.`, rồi đúng `0` + 9 chữ số; lưu 10 chữ số liền |
| `street` | chữ | Bắt buộc, ≤ 255 (sau cắt khoảng trắng hai đầu) |
| `ward` | chữ | Bắt buộc, ≤ 100 |
| `province` | chữ | Bắt buộc, ≤ 100 |
| `deliveryFee` | chữ số | Tùy chọn; số nguyên đồng `0..1000000`; vắng = `0` |
| `cuisineIds` | chữ số, **lặp lại** | 1 hoặc 2 phần tử, không trùng, mỗi mã tồn tại và đang hoạt động; thứ tự xuất hiện: mã đầu là loại chính (`position 1`) |
| `businessLicense` | tệp | Bắt buộc; PDF, JPEG hoặc PNG theo nội dung; 1 byte tới 10 MiB |
| `foodSafetyCertificate` | tệp | Như trên |

Thành công `201 Created` + `RestaurantView` (`approvalStatus = PENDING`, `operatingStatus = PAUSED`, hai `DocumentView` `PENDING`, **không** có sự kiện nào).

Lỗi:

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Sai trường chữ hoặc `cuisineIds` (0 hoặc ≥ 3 mã, trùng, không tồn tại, không hoạt động), thiếu tệp, loại tệp không phải PDF/JPEG/PNG theo nội dung, tệp rỗng, loại khai báo mâu thuẫn với nội dung; `errors[]` theo từng trường (`name`, `phone`, `cuisineIds`, `businessLicense`, `foodSafetyCertificate`, …) |
| 413 | `PAYLOAD_TOO_LARGE` | Một tệp quá 10 MiB (kèm `errors[]` có trường tệp đó) hoặc cả yêu cầu quá 21 MiB (không có `errors[]`) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Không phải `multipart/form-data` |
| 409 | `RESTAURANT_ALREADY_EXISTS` | Chủ quán đã có nhà hàng (mọi trạng thái), kể cả hai yêu cầu đồng thời |
| 500 | `INTERNAL_ERROR` | Lỗi ghi tệp hoặc DB; không để lại nhà hàng, giấy tờ, sự kiện hay tệp (D2) |

Thứ tự kiểm tra: vai trò (401, 403) → trường chữ, `cuisineIds` và sự có mặt của hai tệp (400) → kích thước từng tệp (413) → loại từng tệp theo nội dung (400) → chủ quán đã có nhà hàng (409) → ghi tệp → giao dịch DB. Mọi kiểm tra xong trước khi ghi bất kỳ tệp nào. Ràng buộc duy nhất `uq_restaurants_owner` vẫn là lưới chốt khi hai yêu cầu của cùng chủ quán đến đồng thời (cả hai qua kiểm tra 409): bên thua nhận vi phạm ràng buộc trong giao dịch, trả cùng `409 RESTAURANT_ALREADY_EXISTS` và các tệp của bên thua bị xóa.

## 3. Xem hồ sơ của tôi

`GET /restaurants/me` → `200` + `RestaurantView`; chưa nộp hồ sơ → `404 RESTAURANT_NOT_FOUND`.

## 4. Sửa thông tin và loại hình

`PUT /restaurants/me`, JSON:

```json
{
  "version": 3,
  "name": "Quán Bún Bò Cô Ba",
  "phone": "0901 234 567",
  "street": "12 Nguyễn Trãi",
  "ward": "Phường Bến Thành",
  "province": "TP. Hồ Chí Minh",
  "deliveryFee": 15000,
  "cuisineIds": [2, 1]
}
```

Quy tắc trường như mục 2; `version` bắt buộc; `deliveryFee` tùy chọn (vắng = giữ nguyên). Thay **toàn bộ** thông tin và loại hình bằng giá trị gửi lên. Hợp lệ khi hồ sơ `REJECTED` (vẫn `REJECTED` tới khi gửi lại) hoặc `APPROVED` (hiệu lực ngay, không đổi trạng thái duyệt, không sự kiện, không vào hàng chờ). Thành công `200` + `RestaurantView` với `version` mới.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Sai trường (kể cả `deliveryFee` âm, không phải số nguyên hoặc lớn hơn 1000000, thiếu `version`) |
| 404 | `RESTAURANT_NOT_FOUND` | Chưa nộp hồ sơ |
| 409 | `RESTAURANT_LOCKED` | Hồ sơ đang `PENDING` (FR-025) |
| 409 | `STALE_VERSION` | `version` khác giá trị đang lưu; thông báo yêu cầu mở lại hồ sơ |

## 5. Gửi lại hồ sơ bị từ chối

`POST /restaurants/me/resubmit`, JSON `{ "version": 3 }`. Thành công `200` + `RestaurantView`: `approvalStatus = PENDING`, `reviewNote`/`reviewedBy`/`reviewedAt` = `null`, hồ sơ xuất hiện lại ở hàng chờ (vị trí theo `submittedAt` cũ). Không giới hạn số lần.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 404 | `RESTAURANT_NOT_FOUND` | Chưa nộp hồ sơ |
| 409 | `RESTAURANT_STATE_INVALID` | Hồ sơ không ở trạng thái `REJECTED` |
| 409 | `DOCUMENTS_REJECTED` | Giấy hiện hành của một loại đang `REJECTED`; `errors[]` liệt kê từng loại cần tải lại, ví dụ `{"field":"BUSINESS_LICENSE","message":"Giấy tờ chưa đạt, hãy tải lại"}` (trường là `BUSINESS_LICENSE` hoặc `FOOD_SAFETY_CERTIFICATE`) |
| 409 | `STALE_VERSION` | `version` cũ |

## 6. Nộp giấy tờ

`POST /restaurants/me/documents/{docType}`, `multipart/form-data` một phần tệp `file` (quy tắc tệp như mục 2). Một thao tác cho hai trường hợp, tùy trạng thái hồ sơ (`data-model.md` mục 4):

- `REJECTED`: thay giấy hiện hành đang `PENDING` hoặc `REJECTED`; dòng cũ → `SUPERSEDED`, dòng mới `PENDING` (FR-017). Giấy hiện hành `APPROVED`: bị khóa.
- `APPROVED`: nộp giấy mới; mọi dòng `PENDING`/`REJECTED` cũ cùng loại → `SUPERSEDED`; dòng mới `PENDING`; giấy `APPROVED` giữ nguyên và quán vẫn hoạt động (FR-026, FR-027).
- `PENDING`: bị khóa (FR-025).

Thành công `201 Created` + `DocumentView` (dòng mới, `PENDING`). Không sự kiện.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | `docType` không hợp lệ; thiếu `file`; loại tệp sai theo nội dung; tệp rỗng; `errors[].field` là `docType` hoặc `file` |
| 413 | `PAYLOAD_TOO_LARGE` | Tệp quá 10 MiB (`errors[]` có `file`) hoặc yêu cầu quá 21 MiB |
| 404 | `RESTAURANT_NOT_FOUND` | Chưa nộp hồ sơ |
| 409 | `RESTAURANT_LOCKED` | Hồ sơ đang `PENDING` |
| 409 | `DOCUMENT_LOCKED` | Hồ sơ `REJECTED` và giấy hiện hành của loại đó đã `APPROVED` |

## 7. Tải tệp giấy tờ

Đường 7 (chủ quán) và 12 (Admin) cùng hành vi: `200` với byte của tệp và các header:

| Header | Giá trị |
|--------|---------|
| `Content-Type` | Loại đã xác định khi lưu: `application/pdf`, `image/jpeg` hoặc `image/png` |
| `Content-Disposition` | `attachment; filename*=UTF-8''<tên gốc đã làm sạch, mã hóa phần trăm>` |
| `X-Content-Type-Options` | `nosniff` |
| `Content-Security-Policy` | `default-src 'none'; sandbox` |
| `Cache-Control` | `private, no-store` |

Lỗi: `404 DOCUMENT_NOT_FOUND` khi giấy không tồn tại **hoặc** không thuộc người gọi (chủ quán khác, và đường 12 với `documentId` không thuộc `{id}`): cùng thân lỗi (FR-012); `404 RESTAURANT_NOT_FOUND` ở đường 12 khi `{id}` không tồn tại; `500 DOCUMENT_FILE_MISSING` khi bản ghi còn mà tệp đã mất (D12). Không đăng nhập: `401` do Gateway.

Giấy ở trạng thái `SUPERSEDED` vẫn tải được theo `documentId` trong phạm vi quán của chính chủ quán (đường 7) và của Admin (đường 12), vì tệp được giữ làm lịch sử, nhưng không hiển thị trong danh sách giấy của `RestaurantView`.

## 8. Bật hoặc tạm ngưng nhận đơn

`PUT /restaurants/me/operating-status`, JSON `{ "status": "OPEN" }` hoặc `{ "status": "PAUSED" }`. Thành công `200` + `RestaurantView`. Thao tác lặp lại (đã `OPEN` mà gửi `OPEN`, đã `PAUSED` mà gửi `PAUSED`) vẫn `200`, giữ nguyên. Bật hoặc tạm ngưng nhận đơn làm tăng `version` khi trạng thái thật sự đổi (đặt đúng trạng thái đang có thì `version` không đổi).

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | `status` thiếu hoặc ngoài `OPEN`/`PAUSED` |
| 404 | `RESTAURANT_NOT_FOUND` | Chưa nộp hồ sơ |
| 409 | `RESTAURANT_STATE_INVALID` | Gửi `OPEN` khi hồ sơ chưa `APPROVED` ("chỉ quán đã duyệt mới được nhận đơn"); `PAUSED` luôn hợp lệ |

## 9. Hàng chờ hồ sơ (Admin)

`GET /admin/restaurants/pending?page=0&size=20` → `200` trang `PendingRestaurantItem`, chỉ nhà hàng `PENDING`, sắp theo `submittedAt` tăng dần rồi `id`:

```json
{ "id": 7, "name": "Quán Bún Bò Cô Ba", "ownerId": 42, "province": "TP. Hồ Chí Minh", "submittedAt": "2026-11-21T09:00:00Z",
  "documentCounts": { "pending": 1, "approved": 1, "rejected": 0 } }
```

`documentCounts` đếm theo giấy hiện hành của hai loại (các dòng không `SUPERSEDED`).

## 10. Quán đã duyệt có giấy mới chờ xem (Admin)

`GET /admin/restaurants/pending-documents?page=0&size=20` → `200` trang; mỗi phần tử một nhà hàng `APPROVED` có ít nhất một giấy `PENDING`:

```json
{ "id": 7, "name": "Quán Bún Bò Cô Ba", "ownerId": 42, "oldestPendingAt": "2026-11-25T08:00:00Z",
  "pendingDocuments": [ /* DocumentView, status PENDING */ ] }
```

Sắp theo `oldestPendingAt` tăng dần rồi `id`.

## 11. Chi tiết hồ sơ (Admin)

`GET /admin/restaurants/{id}` → `200` + `RestaurantView` (thông tin quán, loại hình, mọi giấy trừ `SUPERSEDED`, cho hồ sơ ở mọi trạng thái). `404 RESTAURANT_NOT_FOUND` nếu không có.

## 12 đến 14. Xử lý giấy tờ (Admin)

- Đường 13 (duyệt): không thân. `200` + `DocumentView` (`APPROVED`, `reviewedBy`, `reviewedAt`); nếu có giấy `APPROVED` khác cùng loại thì giấy đó → `SUPERSEDED` (FR-031).
- Đường 14 (từ chối): JSON `{ "reason": "Ảnh mờ, không đọc được" }`; `reason` bắt buộc, bỏ khoảng trắng hai đầu, không rỗng, ≤ 500 ký tự. `200` + `DocumentView` (`REJECTED`, `reviewNote`).
- Không ghi sự kiện ở cả hai đường.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Đường 14 thiếu hoặc sai `reason` (`errors[].field = "reason"`) |
| 404 | `RESTAURANT_NOT_FOUND` / `DOCUMENT_NOT_FOUND` | Quán hoặc giấy không tồn tại, hoặc giấy không thuộc quán `{id}` |
| 409 | `ALREADY_PROCESSED` | Giấy không còn `PENDING` (đã được Admin khác xử lý hoặc đã bị thay) |
| 409 | `RESTAURANT_STATE_INVALID` | Quán đang `REJECTED` (giấy xử lý sau khi chủ quán gửi lại) |

## 15 và 16. Duyệt và từ chối hồ sơ (Admin)

- Đường 15 (duyệt): không thân. Thành công `200` + `RestaurantView` (`APPROVED`, `reviewedBy`, `reviewedAt`, `reviewNote = null`, `operatingStatus = PAUSED`) và ghi đúng một sự kiện `RestaurantApproved` cùng giao dịch (`contracts/restaurant-events.md`).
- Đường 16 (từ chối): JSON `{ "reason": "..." }` (quy tắc như đường 14). Thành công `200` + `RestaurantView` (`REJECTED`, `reviewNote`) và ghi đúng một sự kiện `RestaurantRejected`. Không đòi điều kiện về giấy.

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Đường 16 thiếu hoặc sai `reason` |
| 404 | `RESTAURANT_NOT_FOUND` | Không có quán |
| 409 | `ALREADY_PROCESSED` | Quán không còn `PENDING` (đã duyệt, đã từ chối hoặc Admin khác vừa xử lý); không đổi dữ liệu, không sự kiện |
| 409 | `DOCUMENTS_NOT_APPROVED` | Chỉ đường 15: giấy hiện hành của một loại chưa `APPROVED`; `errors[]` liệt kê loại chưa đạt |

## 17. Định dạng lỗi chung

Cùng bốn trường với Gateway và identity-service (`specs/002-tai-khoan/contracts/identity-api.md` mục 5), thêm `errors` khi có lỗi theo trường:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Dữ liệu không hợp lệ",
  "timestamp": "2026-11-22T03:15:42Z",
  "traceId": "0b1c6e0e-7f6d-4f0f-9a42-5f1a3c2e9a11",
  "errors": [ { "field": "businessLicense", "message": "Tệp phải là PDF, JPEG hoặc PNG" } ]
}
```

`traceId` = `X-Correlation-Id` do Gateway gắn (sinh mới nếu thiếu). Thân yêu cầu, nội dung tệp và đường dẫn nội bộ không bao giờ xuất hiện trong thân lỗi hay log.

### Bảng mã lỗi của restaurant-service

| HTTP | `code` | Ghi chú |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Dữ liệu sai (theo trường, `errors[]`); JSON hoặc multipart hỏng |
| 401 | `UNAUTHENTICATED` | Chỉ khi gọi trực tiếp không qua Gateway (thiếu hoặc sai `X-User-Id`); qua Gateway thì 401 do Gateway |
| 403 | `FORBIDDEN` | Sai vai trò (service tự kiểm lại sau Gateway) |
| 404 | `RESTAURANT_NOT_FOUND`, `DOCUMENT_NOT_FOUND` | Không có, hoặc không thuộc người gọi (cùng thân lỗi) |
| 404 / 405 / 415 | `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE` | Lỗi của khung xử lý |
| 409 | `RESTAURANT_ALREADY_EXISTS` | Mục 2 |
| 409 | `STALE_VERSION` | Dữ liệu đã đổi, mở lại hồ sơ |
| 409 | `ALREADY_PROCESSED` | Hồ sơ hoặc giấy đã được xử lý |
| 409 | `RESTAURANT_LOCKED` | Hồ sơ đang chờ duyệt, không sửa được |
| 409 | `DOCUMENT_LOCKED` | Giấy đã hợp lệ bị khóa khi hồ sơ bị từ chối |
| 409 | `RESTAURANT_STATE_INVALID` | Thao tác không hợp lệ ở trạng thái hiện tại |
| 409 | `DOCUMENTS_REJECTED` | Gửi lại khi còn giấy bị từ chối |
| 409 | `DOCUMENTS_NOT_APPROVED` | Duyệt hồ sơ khi giấy bắt buộc chưa được duyệt |
| 413 | `PAYLOAD_TOO_LARGE` | Cùng mã với Gateway; ở đây còn có `errors[]` chỉ tệp quá cỡ |
| 500 | `DOCUMENT_FILE_MISSING` | Tệp thật mất khỏi kho |
| 500 | `INTERNAL_ERROR` | Lỗi không dự kiến, thông báo chung |

`429 TOO_MANY_REQUESTS` (giới hạn tần suất) và `413` do `RequestSize` của Gateway có định dạng lỗi riêng của Gateway (cùng bốn trường).

## 18. Header Gateway gắn cho service

| Header | Dùng để |
|--------|---------|
| `X-User-Id` | Mã người dùng (chủ quán, hoặc Admin ghi vào `reviewed_by`); chủ quán `owner_id` |
| `X-User-Roles` | Vai trò để service kiểm lại (`MERCHANT`, `ADMIN`, …) |
| `X-Correlation-Id` | `traceId` của lỗi |

`X-Token-Id`, `X-Token-Expires-At` không dùng ở restaurant-service.
