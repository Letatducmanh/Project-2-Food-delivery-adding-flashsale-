# Hợp đồng đơn hàng của khách (008: UC14 COD, UC19, UC17 phần chưa thanh toán)

Vai trò `CUSTOMER`. Chung: [common.md](common.md) (lỗi, phân trang, `OrderDetail`).

## 1. `POST /orders` — đặt hàng (COD hoặc VNPAY từ 011)

Header bắt buộc: `Idempotency-Key: <8–64 ký tự [A-Za-z0-9_-]>` (giao diện dùng UUID, giữ nguyên khi bấm lại).

```json
{
  "paymentMethod": "COD",
  "expectedTotal": 105000,
  "recipientName": "Nguyễn Văn A",
  "recipientPhone": "090 123 4567",
  "deliveryStreet": "12 Lý Thường Kiệt",
  "deliveryWard": "Phường Hàng Bài",
  "deliveryProvince": "Hà Nội",
  "deliveryNote": "Gọi trước khi tới"
}
```

| Trường | Quy tắc |
|---|---|
| `paymentMethod` | bắt buộc; `COD` hoặc `VNPAY`; giá trị khác → `400 VALIDATION_ERROR` (011: `VNPAY` không còn `400 PAYMENT_METHOD_NOT_SUPPORTED`) |
| `expectedTotal` | bắt buộc, số nguyên ≥ 0 (đồng) = `total` của `GET /cart` khách vừa thấy |
| `recipientName` | bắt buộc, bỏ khoảng trắng hai đầu, 1–100 |
| `recipientPhone` | bắt buộc; bỏ khoảng trắng và `.`, rồi `0` + 9 chữ số |
| `deliveryStreet` | bắt buộc, 1–255 |
| `deliveryWard`, `deliveryProvince` | bắt buộc, 1–100 |
| `deliveryNote` | tùy chọn, ≤ 255, rỗng → `null` |

**Đơn `VNPAY` (từ 011):** tạo ở `PENDING_PAYMENT`, `paymentStatus = UNPAID`, có `payment_deadline` = lúc tạo + X (`app.order.payment-timeout`, mặc định 10 phút), chưa có `confirm_deadline`. Khách lấy liên kết thanh toán ở payment-service (`specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md`). Đơn `COD` không đổi (tạo ở `PENDING_CONFIRMATION`).

Thứ tự xử lý: research.md D88. Kết quả:

| Trường hợp | Phản hồi |
|---|---|
| Tạo đơn mới | `201 OrderDetail`, header `Location: /api/order-service/orders/{id}`; giỏ bị xóa. Đơn VNPAY trả `"status": "PENDING_PAYMENT"` (đơn COD: `"status": "PENDING_CONFIRMATION"`) |
| Khóa đã dùng cho một đơn của khách này, thân yêu cầu cùng vân tay (hoặc đơn cũ chưa có vân tay) | `200 OrderDetail` của đơn đó (không đọc giỏ, không tạo đơn) |
| Khóa đã dùng cho một đơn của khách này, thân yêu cầu KHÁC vân tay | `409 IDEMPOTENCY_KEY_REUSED`; không tạo đơn, không đổi đơn cũ (củng cố sau 011, việc 1) |
| Yêu cầu cùng khóa đang chạy, chờ quá 3 s | `409 ORDER_REQUEST_IN_PROGRESS` |
| Lỗi theo bảng D88 | `400`/`409`/`503` theo [common.md](common.md) mục 3; không tạo đơn |

**Vân tay thân yêu cầu (củng cố sau 011, việc 1; cột `orders.request_fingerprint`, Flyway V3).** SHA-256 (hex thường, 64 ký tự, không khóa bí mật) của tám trường đã chuẩn hóa theo đúng cách lưu: `paymentMethod`, `expectedTotal`, `recipientName`, `recipientPhone` (đã bỏ khoảng trắng và dấu chấm), `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote` (rỗng thành `null`). Khoảng trắng thừa hai đầu nên không đổi vân tay. Khi gửi lại cùng khóa:

- Đơn có vân tay: thân phải hợp lệ (sai thì `400 VALIDATION_ERROR` như mọi thân sai), rồi so vân tay: khớp thì `200`, khác thì `409 IDEMPOTENCY_KEY_REUSED`.
- Đơn tạo trước V3 (vân tay `NULL`) coi như khớp: `200` với bất kỳ thân nào, như hành vi cũ.
- Hai yêu cầu đồng thời cùng khóa: một yêu cầu tạo đơn (`201`); yêu cầu thua đọc lại đơn thắng rồi so vân tay (cùng thân `200`, khác thân `409 IDEMPOTENCY_KEY_REUSED`).
- Khóa của khách này không ảnh hưởng khách khác (chỉ mục duy nhất theo `(customer_id, idempotency_key)`).

## 2. `GET /orders` — đơn của tôi

Tham số: `status` (tùy chọn, một giá trị trong [common.md](common.md) mục 5; sai → `400 VALIDATION_ERROR` tại `status`), `page`, `size`. Chỉ đơn có `customer_id = X-User-Id`, sắp `created_at` giảm dần, rồi `id` giảm dần.

```json
{
  "content": [
    { "id": 41, "orderCode": "DH2612070001", "restaurantName": "Bún Chả Hàng Mành",
      "status": "PENDING_CONFIRMATION", "paymentMethod": "COD", "totalAmount": 105000,
      "itemCount": 2, "createdAt": "2026-12-07T08:00:00Z" }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`itemCount` = tổng số lượng các dòng.

## 3. `GET /orders/{orderId}` — chi tiết

`200 OrderDetail`. Đơn không có hoặc của khách khác → `404 ORDER_NOT_FOUND` (cùng thân lỗi). `orderId` không phải số nguyên dương → `404 ORDER_NOT_FOUND`.

Ghi chú (011): đơn VNPAY ở `PENDING_PAYMENT` có `confirmDeadline = null` và `confirmRemainingSeconds = null`. **`paymentDeadline` chưa có trong `OrderDetail`** (không thêm ở 011, quyết định 5 của `specs/011-vnpay-hoan-tien-qua-han/tasks.md`); giao diện 012 lấy hạn thanh toán từ `GET /payments/orders/{orderId}` của payment-service.

## 4. `POST /orders/{orderId}/cancel` — khách hủy

```json
{ "reason": "Đặt nhầm món" }
```

Thân tùy chọn (có thể không gửi thân). `reason`: bỏ khoảng trắng hai đầu, ≤ 255, rỗng → `null`; dài hơn → `400`. Chỉ khi `PENDING_PAYMENT` hoặc `PENDING_CONFIRMATION` (từ `PENDING_PAYMENT` đơn VNPAY sang `CANCELLED` ngay, không có tiền để hoàn); đơn sang `CANCELLED` với `cancelReason = CUSTOMER_CANCELLED`, `cancelNote = reason`, ghi `OrderCancelled` vào outbox.

| Trường hợp | Phản hồi |
|---|---|
| Thành công | `200 OrderDetail` |
| Không có / của khách khác / `orderId` không phải số nguyên dương | `404 ORDER_NOT_FOUND` |
| Trạng thái khác (đã xác nhận trở đi, đã hủy; `PENDING_PAYMENT` không còn nằm trong nhóm này) hoặc thua khi tranh với quán | `409 INVALID_STATUS_TRANSITION`, `details.currentStatus`, message "Không thể hủy: quán đã xác nhận đơn" khi `currentStatus` từ `CONFIRMED` trở đi, "Đơn đã bị hủy" khi `CANCELLED` |

## 5. Ghi chú thao tác của quán (011)

`confirm` và `reject` chỉ với `PENDING_CONFIRMATION`; đơn `PENDING_PAYMENT` (VNPAY chưa trả) không hiện trong `GET /merchant/orders/pending` và quán chưa thao tác được (FR-165). Chi tiết: [merchant-order-api.md](merchant-order-api.md).
