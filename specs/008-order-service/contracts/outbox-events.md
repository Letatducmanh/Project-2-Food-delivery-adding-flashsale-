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

## Theo loại

| `event_type` | Khi | Trường thêm |
|---|---|---|
| `OrderCreated` | Tạo đơn | `confirmDeadline`, `paymentDeadline` (`null` với COD) |
| `OrderConfirmed` | Quán xác nhận | — |
| `OrderDelivering` | Bắt đầu giao | — |
| `OrderCompleted` | Đã giao | `paymentStatus` (`UNPAID` ở 008) |
| `OrderCancelled` | Quán từ chối, khách hủy | `cancelReason`, `paymentStatus` |

Không có sự kiện cho `start-preparing` (ĐM-03). `cancelNote` không đi vào sự kiện (văn bản tự do của người dùng, không cần cho bên nhận).
