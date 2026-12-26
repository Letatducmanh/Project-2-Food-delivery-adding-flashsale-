# Sự kiện outbox của order-service (008 ghi, 010 phát)

Bảng `outbox_events` (V1). Mỗi dòng: `id` UUID ngẫu nhiên (mã sự kiện, dùng cho `processed_events` của bên nhận ở 010), `aggregate_type = 'Order'`, `aggregate_id` = mã đơn nội bộ dạng chuỗi (khóa message Kafka sau này), `topic = 'order-events'`, `status = 'PENDING'`. Ghi **cùng giao dịch** với thay đổi đơn. 008 **không phát**.

## Nội dung chung (`payload`, JSON)

```json
{
  "eventId": "6f1c…",
  "eventType": "OrderCreated",
  "occurredAt": "2026-12-07T08:00:00Z",
  "orderId": 41,
  "orderCode": "DH2612070001",
  "orderType": "NORMAL",
  "customerId": 12,
  "restaurantId": 144,
  "merchantId": 77,
  "paymentMethod": "COD",
  "totalAmount": 105000,
  "status": "PENDING_CONFIRMATION"
}
```

`eventId` trùng `outbox_events.id`; `occurredAt` = thời điểm đổi trạng thái.

**Đơn Flash Sale (bổ sung ở tính năng 015, research.md D224).** Từ 015, `orderType` có thể là `FLASH_SALE`, và **mọi** sự kiện của đơn đó có thêm `reservationId` (chuỗi UUID, bằng `orders.flash_sale_reservation_id`). Sự kiện của đơn `NORMAL` không có khóa này, kể cả với giá trị `null`. Các trường khác không đổi tên, kiểu hay nghĩa.

## Theo loại

| `event_type` | Khi | Trường thêm |
|---|---|---|
| `OrderCreated` | Tạo đơn | `confirmDeadline`, `paymentDeadline` (`null` với COD) |
| `OrderConfirmed` | Quán xác nhận | — |
| `OrderDelivering` | Bắt đầu giao | — |
| `OrderCompleted` | Đã giao | `paymentStatus: PAID` với đơn COD (từ 011, FR-102, FR-103: đơn COD hoàn tất là đã thu tiền; 008 ghi `UNPAID`); đơn VNPAY: `PAID` (đã trả từ trước) |
| `OrderCancelled` | Quán từ chối, khách hủy (từ `PENDING_PAYMENT` hoặc `PENDING_CONFIRMATION`), hủy hệ thống (`PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT`) | `cancelReason` (nay nhận cả năm giá trị), `paymentStatus` là giá trị của đơn lúc hủy (`UNPAID` khi chưa trả, `PAID` khi hủy sau khi trả; **không dùng để quyết định hoàn tiền**, F4) |

Không có sự kiện cho `start-preparing` (ĐM-03). Không có sự kiện nào cho bước `PENDING_PAYMENT → PENDING_CONFIRMATION` (011, FR-103); `OrderCreated` của đơn VNPAY mang `paymentDeadline` có giá trị. `cancelNote` không đi vào sự kiện (văn bản tự do của người dùng, không cần cho bên nhận).
