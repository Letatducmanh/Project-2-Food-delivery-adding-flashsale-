# Hợp đồng chung của flashsale-service (013)

Đường ngoài: `/api/flashsale-service/...` qua Gateway (Gateway bỏ `/api/flashsale-service`). Đường trong các tệp hợp đồng viết **phía service** (ví dụ `/admin/sessions`). JSON UTF-8. Tiền: số nguyên đồng. Thời gian: ISO-8601 UTC có `Z` khi trả; khi nhận chấp nhận mọi múi giờ có độ lệch (`2026-12-20T12:00:00+07:00`), **thiếu múi giờ là lỗi trường**. Nguồn: research D187, D201.

## 1. Danh tính và vai trò

Gateway gắn `X-User-Id` (số nguyên dương) và `X-User-Roles`. flashsale-service không đọc JWT. `RoleInterceptor` của service (kiểm lại sau Gateway):

| Đường (phía service) | Vai trò |
|---|---|
| `/admin`, `/admin/**` | `ADMIN` |
| `/merchant`, `/merchant/**` | `MERCHANT` |
| `/sessions` | không đòi (công khai; chỉ `GET`, `HEAD`) |

Thiếu hoặc sai `X-User-Id` ở đường có đòi vai trò → `401 UNAUTHENTICATED`; sai vai trò → `403 FORBIDDEN` (401 trước 403). Đường công khai không đọc `X-User-*`.

## 2. Phong bì lỗi (cùng hình dạng với order-service)

```json
{ "code": "SESSION_OVERLAP", "message": "Khung giờ trùng với phiên đã có", "timestamp": "2026-12-18T08:00:00Z",
  "traceId": "…", "errors": [ { "field": "startAt", "message": "Giờ bắt đầu phải ở tương lai" } ], "details": { } }
```

`errors` chỉ có ở lỗi theo trường; `details` chỉ có ở mã ghi trong bảng.

## 3. Mã lỗi

| HTTP | `code` | Khi nào | `details` |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | trường sai (`errors`), JSON hỏng, số vượt phạm vi, `page`/`size`/`status` sai | — |
| 401 | `UNAUTHENTICATED` | thiếu/sai `X-User-Id` ở đường đòi vai trò | — |
| 403 | `FORBIDDEN` | sai vai trò | — |
| 404 | `SESSION_NOT_FOUND` | không có phiên (kể cả `{id}` không phải số) | — |
| 404 | `ITEM_NOT_FOUND` | không có đăng ký | — |
| 404 | `DISH_NOT_FOUND` | đăng ký: món không có, món quán khác, chưa `APPROVED`, đã xóa, quán chưa `APPROVED` (một thông điệp chung, không phân biệt) | — |
| 404 | `NOT_FOUND` | đường không có | — |
| 405 | `METHOD_NOT_ALLOWED` | phương thức không hỗ trợ (kể cả khác `GET`/`HEAD` ở `/sessions`) | — |
| 409 | `SESSION_OVERLAP` | khung giờ chồng phiên chưa hủy | `overlapping: {id, name, startAt, endAt}` (bỏ khi phiên chồng vừa biến mất do đua) |
| 409 | `SESSION_NOT_SCHEDULED` | sửa/hủy/đăng ký/duyệt/từ chối khi phiên không còn `SCHEDULED` | `currentStatus` |
| 409 | `VERSION_CONFLICT` | `version` của yêu cầu cũ, hoặc phiên vừa bị đổi bởi Admin khác/bộ lập lịch | — |
| 409 | `ITEM_ALREADY_REGISTERED` | món đã có đăng ký trong phiên (mọi trạng thái, kể cả `REJECTED`) | — |
| 409 | `ITEM_ALREADY_REVIEWED` | duyệt/từ chối đăng ký không còn `PENDING` | `currentStatus` |
| 415 | `VALIDATION_ERROR` | sai `Content-Type` (giữ mã HTTP 415, không có mã lỗi riêng, như `specs/008-order-service/contracts/common.md`) | — |
| 503 | `RESTAURANT_SERVICE_UNAVAILABLE` | `order-lookup` lỗi, hết giờ, mạch mở, bulkhead đầy (chỉ đường đăng ký) | — |
| 500 | `INTERNAL_ERROR` | lỗi không dự kiến (kể cả `order-lookup` trả 4xx: lỗi hợp đồng); thông báo chung | — |

Thứ tự kiểm khi nhiều lỗi: danh tính/vai trò → dạng dữ liệu → tồn tại → trạng thái → trùng → phụ thuộc ngoài.

## 4. Phân trang

`page` (từ 0, mặc định 0), `size` (1–`app.flashsale.paging.max-size`, mặc định 20, tối đa mặc định 100); sai gom vào một `400 VALIDATION_ERROR`. Phản hồi:

```json
{ "content": [ ], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }
```

## 5. Trạng thái

`SessionStatus`: `SCHEDULED`, `ACTIVE`, `ENDED`, `CANCELLED`. `ItemStatus`: `PENDING`, `APPROVED`, `REJECTED`, `REMOVED` (không có luồng tạo `REMOVED` ở 013). Nhãn tiếng Việt do giao diện ánh xạ, không trả từ service.

## 6. Hình dạng dùng chung

**`SessionView`** (Admin và Merchant):

```json
{ "id": 7, "name": "Flash Sale trưa 12h", "startAt": "2026-12-20T05:00:00Z", "endAt": "2026-12-20T06:00:00Z",
  "status": "SCHEDULED", "cancelReason": null, "version": 0, "createdAt": "…", "updatedAt": "…" }
```

Quy tắc trường của `SessionView`: `createdBy` **không** có ở cả hai bản; `cancelReason` và `version` **chỉ** có ở bản Admin (Merchant không nhận).

**`ItemView`**:

```json
{ "id": 31, "sessionId": 7, "sessionStatus": "SCHEDULED",
  "restaurantId": 144, "restaurantName": "Bún Chả Hàng Mành", "dishId": 901, "dishName": "Bún chả",
  "imageUrl": "/api/restaurant-service/dishes/901/image",
  "originalPrice": 45000, "salePrice": 29000, "discountPercent": 35,
  "totalQuantity": 100, "maxPerCustomer": 2,
  "status": "PENDING", "reviewNote": null, "reviewedAt": null, "createdAt": "…" }
```

`discountPercent` = `floor((originalPrice - salePrice) × 100 / originalPrice)`. `merchantId`, `reviewedBy`, `soldQuantity`, `version` **không** có ở `ItemView` của Merchant; Admin nhận thêm `merchantId`, `reviewedBy`. `sessionStatus` luôn có (FR-208, FR-209, FR-214).
