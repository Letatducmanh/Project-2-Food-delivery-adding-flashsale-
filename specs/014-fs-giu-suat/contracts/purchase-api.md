# API mua (giữ suất) của flashsale-service (014)

Đường ngoài qua Gateway: `POST /api/flashsale-service/reservations`. Đường phía service: `POST /reservations` (Gateway bỏ `/api/flashsale-service`). JSON UTF-8. Phong bì lỗi, danh tính, vai trò dùng chung với [013 contracts/common.md](../../013-fs-phien/contracts/common.md) mục 1–2; hợp đồng này **thêm** một đường và tám mã lỗi (mục 4). Căn cứ: [research.md](../research.md) D205, D206, D210.

## 1. Danh tính và vai trò

Chỉ `CUSTOMER`. Gateway: thiếu hoặc sai JWT → `401`; sai vai trò → `403`; hai luật vai trò mới ở [gateway-delta.md](gateway-delta.md). `RoleInterceptor` của service kiểm lại: thiếu hoặc sai `X-User-Id` (không phải số nguyên dương) → `401 UNAUTHENTICATED`; có nhưng không có `CUSTOMER` trong `X-User-Roles` → `403 FORBIDDEN` (401 trước 403). Mã khách luôn là `X-User-Id`; thân yêu cầu **không có** trường khách (FR-101).

Đường **không** nằm dưới `/sessions`, `/admin`, `/merchant` và không trùng mẫu công khai nào.

## 2. Yêu cầu

`POST /reservations`, `Content-Type: application/json`. Sai hoặc thiếu `Content-Type` → `415` với mã `VALIDATION_ERROR` (controller khai `consumes = application/json`; không khai thì `@RequestBody String` nhận cả `text/plain`). Phương thức khác `POST` → `405 METHOD_NOT_ALLOWED`.

```json
{
  "itemId": 31,
  "quantity": 1,
  "recipientName": "Nguyễn Văn A",
  "recipientPhone": "0901 234 567",
  "deliveryStreet": "12 Lê Lợi",
  "deliveryWard": "Bến Nghé",
  "deliveryProvince": "TP. Hồ Chí Minh",
  "deliveryNote": "Gọi trước khi giao"
}
```

| Trường | Quy tắc (sao từ `PlaceOrderValidator` của 008) |
|---|---|
| `itemId` | bắt buộc; số nguyên dương (`itemId` là mã **suất bán**, `flash_sale_items.id`) |
| `quantity` | bắt buộc; số nguyên 1–99 (A4; không có giá trị mặc định ở service) |
| `recipientName` | bắt buộc; sau `trim` dài 1–100 ký tự (đếm code point) |
| `recipientPhone` | bắt buộc; bỏ khoảng trắng và dấu chấm rồi khớp `0[0-9]{9}`; **giá trị đã chuẩn hóa** là giá trị lưu vào sự kiện |
| `deliveryStreet` | bắt buộc; 1–255 |
| `deliveryWard`, `deliveryProvince` | bắt buộc; 1–100 |
| `deliveryNote` | tùy chọn; ≤ 255; rỗng hoặc toàn khoảng trắng thành `null` |

Mọi lỗi trường gom vào **một** `400 VALIDATION_ERROR` với `errors[]` (`field`, `message`), **không** lặp lại giá trị người gọi gửi (không có SĐT hay địa chỉ trong thông báo, nhật ký hay `details`). JSON hỏng, trường sai kiểu, số vượt phạm vi → cùng `400`. Trường lạ trong thân: bỏ qua (như 008).

Thứ tự xử lý: xác thực và vai trò → Bulkhead (`503 PURCHASE_BUSY` nếu đầy, **trước** mọi việc nặng) → kiểm dữ liệu (`400`) → script `RESERVE` → giao dịch cơ sở dữ liệu. Kiểm dữ liệu chạy **trước** Redis: yêu cầu sai không bao giờ chạm kho.

## 3. Phản hồi thành công

`201 Created` (không có `Location`):

```json
{
  "reservationId": "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33",
  "itemId": 31,
  "quantity": 1,
  "unitPrice": 30000,
  "status": "RESERVED",
  "expiresAt": "2026-12-25T10:05:00Z",
  "createdAt": "2026-12-25T10:00:00Z"
}
```

`unitPrice` là giá sale **một suất** (đồng, `BIGINT`) lấy từ cơ sở dữ liệu lúc giữ; `expiresAt = createdAt + H` (H = `app.flashsale.purchase.hold`, mặc định 5 phút). Cả hai giờ là UTC, ISO-8601, **chính xác tới mili giây** (`now` được cắt về mili giây ngay khi lấy, D209), đúng hai trường lưu trong dòng `flash_sale_reservations`; `expiresAt` ở đây, trong sự kiện `FlashSaleReserved` và trong `details` của `409 ALREADY_RESERVED` là **cùng một giá trị**. Khi thành công nhờ đọc lại (FR-109 nhánh "có") phản hồi dựng từ chính dòng đã lưu.

## 4. Mã lỗi của đường mua

Bổ sung bảng mã lỗi mục 3 của `contracts/common.md` (013). **Tám mã mới**; `ITEM_NOT_FOUND` được dùng lại. Danh sách mã của `ErrorCode` sau 014 là **23 mã** (15 của 013 + 8), khớp `ErrorEnvelopeTest.errorCodesAreExactlyThoseOfTheContract`.

| HTTP | `code` | Khi nào | `details` | Thông điệp (tiếng Việt, không chứa dữ liệu người gọi) |
|---|---|---|---|---|
| 400 | `VALIDATION_ERROR` | thân sai | — | giữ như 013 |
| 401 | `UNAUTHENTICATED` | thiếu/sai `X-User-Id` | — | giữ như 013 |
| 403 | `FORBIDDEN` | không phải `CUSTOMER` | — | giữ như 013 |
| 413 | `PAYLOAD_TOO_LARGE` | **do Gateway**, thân trên 16KB; yêu cầu **không tới** service, không thuộc 23 mã của service | — | phong bì của Gateway |
| 415 | `VALIDATION_ERROR` | `Content-Type` khác `application/json` | — | giữ như 013 |
| 404 | `ITEM_NOT_FOUND` | không có `fs:item`/`fs:stock`/`fs:session` của món (phiên chưa nạp, món không duyệt, khóa mất) hoặc cơ sở dữ liệu không có dòng | — | "Không có suất bán này" |
| 409 | `SESSION_NOT_STARTED` | `now < startAt`, hoặc phiên trong cơ sở dữ liệu còn `SCHEDULED` (A11) | — | "Phiên chưa mở" |
| 409 | `SESSION_ENDED` | `now >= endAt`, hoặc phiên `ENDED`/`CANCELLED` (A11) | — | "Phiên đã kết thúc" |
| 409 | `ITEM_WITHDRAWN` | `fs:item.status` khác `APPROVED` (hoặc dòng cơ sở dữ liệu không còn `APPROVED`) | — | "Suất bán này đã ngừng bán" |
| 409 | `LIMIT_EXCEEDED` | `quantity` > `maxPerCustomer` | — | "Vượt số suất tối đa mỗi khách" |
| 409 | `ALREADY_RESERVED` | khách đã có lượt giữ của món này | `reservationId`, `expiresAt` **chỉ khi** tra được lượt giữ của **chính khách** (FR-115, A12); không tra được, kể cả vì cơ sở dữ liệu lỗi, thì vẫn `409` và không có `details` | "Bạn đã giữ suất này" |
| 409 | `SOLD_OUT` | không đủ suất | — | "Đã hết suất" |
| 503 | `PURCHASE_BUSY` | Bulkhead đầy (D218) | — | "Hệ thống đang đông, vui lòng thử lại sau ít giây" |
| 503 | `RESERVATION_UNAVAILABLE` | Redis lỗi, cơ sở dữ liệu lỗi tạm thời, lượt giữ không đọc lại được (D210), phiên vừa đổi trạng thái mà `UPDATE` chạy lại vẫn 0 dòng (D209) | — | "Chưa giữ được suất, vui lòng thử lại" |
| 429 | `TOO_MANY_REQUESTS` | **do Gateway**, vượt 2/giây (dồn 5) theo khách; yêu cầu **không tới** service | — | phong bì của Gateway |

Ghi chú:

- Thứ tự quyết mã từ chối khi nhiều lý do cùng đúng (FR-110): `ITEM_NOT_FOUND` → `SESSION_NOT_STARTED` → `SESSION_ENDED` → `ITEM_WITHDRAWN` → `LIMIT_EXCEEDED` → `ALREADY_RESERVED` → `SOLD_OUT` (đúng thứ tự nhánh trong script `RESERVE`, [redis-scripts.md](redis-scripts.md)).
- `ALREADY_RESERVED` đến từ **hai** nguồn có cùng kết quả với khách: Redis (`fs:buyers`) và cơ sở dữ liệu (ràng buộc `uq_flash_sale_reservations_one_per_customer`, mã SQL 23505). `details` chỉ mang lượt giữ của **chính** `X-User-Id`, không bao giờ của khách khác (S9).
- Lỗi `503` không chứa chi tiết nội bộ (không tên máy, không SQL, không tên khóa Redis).
- Thân lỗi không bao giờ chứa số liệu tồn kho còn lại (không lộ số suất).
- Mọi từ chối nghiệp vụ **không** đổi `fs:stock`, `fs:buyers` hay dòng cơ sở dữ liệu nào (FR-106); sau hoàn tác, Redis và cơ sở dữ liệu về **đúng** như trước (FR-108).

## 5. Không thuộc hợp đồng này

`GET /reservations/{id}`, hủy lượt giữ, danh sách lượt giữ của khách, thanh toán, tạo đơn (015, 016). Không `Idempotency-Key` (quyết định (d)): gửi lại cùng yêu cầu sau khi đã thành công trả `409 ALREADY_RESERVED` kèm đúng lượt giữ.
