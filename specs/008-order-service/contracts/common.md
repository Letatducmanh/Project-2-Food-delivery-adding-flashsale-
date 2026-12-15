# Hợp đồng chung của order-service (008)

Đường ngoài: `/api/order-service/...` qua Gateway (Gateway bỏ `/api/order-service`). Đường trong các tệp hợp đồng viết **phía service** (ví dụ `/cart`). JSON UTF-8. Tiền: số nguyên đồng. Thời gian: ISO-8601 UTC có `Z`.

## 1. Danh tính

Gateway gắn `X-User-Id` (số nguyên dương) và `X-User-Roles` (mã viết hoa nối dấu phẩy). order-service không đọc JWT. `RoleInterceptor` của service (research.md D90):

| Đường (phía service) | Vai trò |
|---|---|
| `/cart`, `/cart/**`, `/orders`, `/orders/**` | `CUSTOMER` |
| `/merchant/orders`, `/merchant/orders/**` | `MERCHANT` |

Thiếu hoặc sai `X-User-Id` → `401 UNAUTHENTICATED`; sai vai trò → `403 FORBIDDEN` (thứ tự: 401 trước 403).

## 2. Phong bì lỗi

```json
{
  "code": "PRICE_CHANGED",
  "message": "Giá món hoặc phí giao đã thay đổi, vui lòng xem lại giỏ hàng",
  "timestamp": "2026-12-07T08:00:00Z",
  "traceId": "…",
  "errors": [ { "field": "recipientPhone", "message": "Số điện thoại không hợp lệ" } ],
  "details": { }
}
```

`errors` chỉ có khi lỗi theo trường; `details` chỉ có ở các mã ghi trong bảng dưới. Bốn trường đầu giống Gateway và restaurant-service.

## 3. Mã lỗi

| HTTP | `code` | Khi nào | `details` |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | Trường sai, JSON hỏng, `Idempotency-Key` sai/thiếu (trường `Idempotency-Key`), `page`/`size`/`status` sai | — |
| 400 | `PAYMENT_METHOD_NOT_SUPPORTED` | **không còn phát từ 011** (VNPAY đã được hỗ trợ); mã giữ trong danh sách cho tương thích, `ErrorCode` không đổi (trước 011: `paymentMethod = VNPAY`, "Chưa hỗ trợ thanh toán VNPay") | — |
| 401 | `UNAUTHENTICATED` | Thiếu/sai `X-User-Id` (chỉ khi gọi thẳng, không qua Gateway) | — |
| 403 | `FORBIDDEN` | Sai vai trò; chủ quán đọc hoặc đổi đơn của quán khác | — |
| 404 | `ORDER_NOT_FOUND` | Không có đơn; **khách** xem/hủy đơn của khách khác | — |
| 404 | `DISH_NOT_FOUND` | Thêm vào giỏ món không có, chưa duyệt, bị gỡ, đã xóa, hoặc quán chưa duyệt | — |
| 404 | `CART_LINE_NOT_FOUND` | `lineId` sai hoặc không có trong giỏ | — |
| 404 | `NOT_FOUND` | Đường không có | — |
| 405 | `METHOD_NOT_ALLOWED` | | — |
| 415 | `VALIDATION_ERROR` | Sai `Content-Type` (giữ mã HTTP 415, không có mã riêng) | — |
| 409 | `CART_RESTAURANT_CONFLICT` | Thêm món của quán khác khi chưa xác nhận thay giỏ | `currentRestaurant: {id, name}` |
| 409 | `CART_FULL` | Thao tác tạo dòng thứ 31 | — |
| 409 | `CART_QUANTITY_EXCEEDED` | Gộp dòng làm số lượng > 99 | — |
| 409 | `DISH_UNAVAILABLE` | Thêm món hết món; đặt hàng khi có món không còn bán (các dòng đó bị loại khỏi giỏ) | đặt hàng: `removedLines: [{lineId, dishId, name|null, note}]`, `cart` (giỏ còn lại) |
| 409 | `RESTAURANT_NOT_ACCEPTING_ORDERS` | Quán chưa duyệt hoặc tạm ngưng (thêm món của quán đã duyệt đang `PAUSED`; đặt hàng) | — |
| 409 | `CART_EMPTY` | Đặt hàng khi giỏ trống hoặc hết hạn | — |
| 409 | `PRICE_CHANGED` | Đặt hàng: tổng tính lại khác `expectedTotal` | `cart` (giá, phí giao, tổng mới) |
| 409 | `ORDER_REQUEST_IN_PROGRESS` | Cùng `Idempotency-Key`, yêu cầu trước chưa xong sau 3 giây chờ | — |
| 409 | `IDEMPOTENCY_KEY_REUSED` | Đặt hàng: cùng `Idempotency-Key` đã tạo đơn nhưng thân yêu cầu khác (khác vân tay SHA-256 của tám trường đã chuẩn hóa) | — |
| 409 | `INVALID_STATUS_TRANSITION` | Đổi trạng thái không hợp lệ (kể cả bên thua khi tranh nhau; khách hủy đơn đã xác nhận) | `currentStatus` |
| 503 | `RESTAURANT_SERVICE_UNAVAILABLE` | Lời gọi `order-lookup` lỗi, hết giờ, mạch mở, bulkhead đầy | — |
| 503 | `CART_STORE_UNAVAILABLE` | Redis lỗi khi thao tác giỏ hoặc đặt hàng | — |
| 503 | `ORDER_CODE_EXHAUSTED` | Quá 9999 đơn trong ngày | — |
| 500 | `INTERNAL_ERROR` | Lỗi không dự kiến, thông báo chung; cả khi `order-lookup` trả 4xx (lỗi hợp đồng, không tính vào Circuit Breaker) | — |

`DISH_NOT_FOUND` khi thêm món cố ý gộp "không tồn tại" và "quán chưa duyệt", như đường công khai của 006 ẩn quán chưa duyệt.

## 4. Phân trang (như 006)

Tham số `page` (từ 0, mặc định 0), `size` (1–100, mặc định 20); sai gom vào một `400 VALIDATION_ERROR`. Phản hồi:

```json
{ "content": [ ], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }
```

## 5. Trạng thái và nhãn

`status`: `PENDING_PAYMENT`, `PENDING_CONFIRMATION`, `CONFIRMED`, `PREPARING`, `DELIVERING`, `COMPLETED`, `CANCELLED`. `paymentStatus`: `UNPAID`, `PAID`, `REFUNDED`. `cancelReason`: `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT`. Từ 011: `paymentStatus = REFUNDED` do sự kiện `PaymentRefunded` đặt và **không đổi `status`**; ba `cancelReason` `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT` nay được ghi thật. Nhãn tiếng Việt do giao diện ánh xạ (`frontend/src/lib/status.ts`), không trả từ service.

## 6. Chi tiết đơn (`OrderDetail`, dùng chung cho khách và quán)

```json
{
  "id": 41,
  "orderCode": "DH2612070001",
  "status": "PENDING_CONFIRMATION",
  "paymentMethod": "COD",
  "paymentStatus": "UNPAID",
  "restaurant": { "id": 144, "name": "Bún Chả Hàng Mành" },
  "recipient": { "name": "Nguyễn Văn A", "phone": "0901234567" },
  "delivery": { "street": "12 Lý Thường Kiệt", "ward": "Phường Hàng Bài", "province": "Hà Nội", "note": null },
  "items": [
    { "dishId": 901, "name": "Bún chả", "imageUrl": "/api/restaurant-service/dishes/901/image",
      "unitPrice": 45000, "quantity": 2, "note": "ít hành", "lineTotal": 90000 }
  ],
  "subtotal": 90000, "shippingFee": 15000, "discountAmount": 0, "totalAmount": 105000,
  "confirmDeadline": "2026-12-07T08:07:00Z",
  "confirmRemainingSeconds": 412,
  "cancelReason": null, "cancelNote": null,
  "createdAt": "2026-12-07T08:00:00Z",
  "confirmedAt": null, "preparingAt": null, "deliveringAt": null, "completedAt": null, "cancelledAt": null,
  "timeline": [
    { "fromStatus": null, "toStatus": "PENDING_CONFIRMATION", "actorType": "CUSTOMER", "note": null,
      "at": "2026-12-07T08:00:00Z" }
  ]
}
```

`confirmRemainingSeconds` = `max(0, confirmDeadline − bây giờ)` khi `status = PENDING_CONFIRMATION`, ngược lại `null`. `timeline` không có `actorId` (không lộ mã người dùng). `imageUrl` là đường tương đối qua Gateway hoặc `null` (research.md D85).
