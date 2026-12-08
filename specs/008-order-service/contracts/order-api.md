# Hợp đồng đơn hàng của khách (008: UC14 COD, UC19, UC17 phần chưa thanh toán)

Vai trò `CUSTOMER`. Chung: [common.md](common.md) (lỗi, phân trang, `OrderDetail`).

## 1. `POST /orders` — đặt hàng COD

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
| `paymentMethod` | bắt buộc; `COD`; `VNPAY` → `400 PAYMENT_METHOD_NOT_SUPPORTED`; giá trị khác → `400 VALIDATION_ERROR` |
| `expectedTotal` | bắt buộc, số nguyên ≥ 0 (đồng) = `total` của `GET /cart` khách vừa thấy |
| `recipientName` | bắt buộc, bỏ khoảng trắng hai đầu, 1–100 |
| `recipientPhone` | bắt buộc; bỏ khoảng trắng và `.`, rồi `0` + 9 chữ số |
| `deliveryStreet` | bắt buộc, 1–255 |
| `deliveryWard`, `deliveryProvince` | bắt buộc, 1–100 |
| `deliveryNote` | tùy chọn, ≤ 255, rỗng → `null` |

Thứ tự xử lý: research.md D88. Kết quả:

| Trường hợp | Phản hồi |
|---|---|
| Tạo đơn mới | `201 OrderDetail`, header `Location: /api/order-service/orders/{id}`; giỏ bị xóa |
| Khóa đã dùng cho một đơn của khách này | `200 OrderDetail` của đơn đó (không kiểm thân, không đọc giỏ) |
| Yêu cầu cùng khóa đang chạy, chờ quá 3 s | `409 ORDER_REQUEST_IN_PROGRESS` |
| Lỗi theo bảng D88 | `400`/`409`/`503` theo [common.md](common.md) mục 3; không tạo đơn |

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

## 4. `POST /orders/{orderId}/cancel` — khách hủy

```json
{ "reason": "Đặt nhầm món" }
```

Thân tùy chọn (có thể không gửi thân). `reason`: bỏ khoảng trắng hai đầu, ≤ 255, rỗng → `null`; dài hơn → `400`. Chỉ khi `PENDING_CONFIRMATION`; đơn sang `CANCELLED` với `cancelReason = CUSTOMER_CANCELLED`, `cancelNote = reason`, ghi `OrderCancelled` vào outbox.

| Trường hợp | Phản hồi |
|---|---|
| Thành công | `200 OrderDetail` |
| Không có / của khách khác / `orderId` không phải số nguyên dương | `404 ORDER_NOT_FOUND` |
| Trạng thái khác (đã xác nhận trở đi, đã hủy) hoặc thua khi tranh với quán | `409 INVALID_STATUS_TRANSITION`, `details.currentStatus`, message "Không thể hủy: quán đã xác nhận đơn" khi `currentStatus` từ `CONFIRMED` trở đi, "Đơn đã bị hủy" khi `CANCELLED` |
