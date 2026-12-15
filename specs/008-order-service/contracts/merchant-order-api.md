# Hợp đồng xử lý đơn của quán (008: UC25, UC26)

Vai trò `MERCHANT`. Chung: [common.md](common.md). Phạm vi: đơn có `merchant_id = X-User-Id` (QĐ4: kiểm theo chủ, không giả định một quán).

## 1. `GET /merchant/orders/pending` — đơn chờ xác nhận

Tham số `page`, `size`. Đơn `PENDING_CONFIRMATION`, sắp `confirm_deadline` tăng dần (đơn sắp hết hạn trước), rồi `id`.

```json
{
  "content": [
    { "id": 41, "orderCode": "DH2612070001", "status": "PENDING_CONFIRMATION", "totalAmount": 105000,
      "paymentMethod": "COD", "itemCount": 2, "recipientName": "Nguyễn Văn A",
      "createdAt": "2026-12-07T08:00:00Z", "confirmDeadline": "2026-12-07T08:07:00Z", "confirmRemainingSeconds": 412 }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`confirmRemainingSeconds` tối thiểu 0 (008 không tự hủy, FR-046).

## 2. `GET /merchant/orders/in-progress` — đơn đang xử lý

Cùng tham số và dạng phần tử (hai trường hạn là `null`). Đơn `CONFIRMED`, `PREPARING`, `DELIVERING`, sắp `created_at` tăng dần, rồi `id`.

## 3. `GET /merchant/orders/{orderId}` — chi tiết

`200 OrderDetail` ở **mọi trạng thái** (kể cả `COMPLETED`, `CANCELLED`; clarify A4). Không có → `404 ORDER_NOT_FOUND`; có nhưng `merchant_id ≠ X-User-Id` → `403 FORBIDDEN`. `orderId` không phải số (ví dụ `abc`) → `404 ORDER_NOT_FOUND` (không phải `400`); quy tắc này áp dụng cho mọi đường có `{orderId}`, kể cả các đường đổi trạng thái ở mục 4.

## 4. Đổi trạng thái

Không có thân, trừ `reject`. Mỗi đường: kiểm có đơn (`404`), quyền (`403`), bước hợp lệ (`409 INVALID_STATUS_TRANSITION` + `details.currentStatus`), cập nhật có điều kiện (research.md D93). Thành công: `200 OrderDetail`.

| Đường | Từ → sang | Outbox |
|---|---|---|
| `POST /merchant/orders/{orderId}/confirm` | PENDING_CONFIRMATION → CONFIRMED | `OrderConfirmed` |
| `POST /merchant/orders/{orderId}/reject` | PENDING_CONFIRMATION → CANCELLED (`RESTAURANT_REJECTED`) | `OrderCancelled` |
| `POST /merchant/orders/{orderId}/start-preparing` | CONFIRMED → PREPARING | — |
| `POST /merchant/orders/{orderId}/start-delivering` | PREPARING → DELIVERING | `OrderDelivering` |
| `POST /merchant/orders/{orderId}/complete` | DELIVERING → COMPLETED | `OrderCompleted` |

`reject`:

```json
{ "reason": "Hết nguyên liệu" }
```

`reason` bắt buộc, bỏ khoảng trắng hai đầu, 1–255; thiếu, rỗng, dài hơn → `400 VALIDATION_ERROR` tại `reason`. Lỗi thân kiểm **trước** trạng thái.

`confirm` sau `confirmDeadline` vẫn thành công (FR-046). `complete` với đơn COD đặt `paymentStatus = PAID` và `paid_at` trong cùng một `UPDATE` (từ tính năng 011, FR-102, ĐM-12; 008 trước đó giữ `UNPAID`, FR-047); đơn VNPAY không đổi vì đã `PAID` từ `PaymentCompleted`.
