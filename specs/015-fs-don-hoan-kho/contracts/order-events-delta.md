# Delta: `order-events` (sửa hợp đồng 008 và 010, thêm bên nhận)

Căn cứ: [research.md](../research.md) D224, D232, D233. Hai tệp gốc chỉ được sửa ở bước implement.

## 1. Thêm vào `specs/008-order-service/contracts/outbox-events.md`

| Trường | Kiểu | Có ở | Giá trị |
|---|---|---|---|
| `reservationId` | chuỗi UUID | **mọi** sự kiện của đơn có `orderType = FLASH_SALE` | `orders.flash_sale_reservation_id` |

Sự kiện của đơn `NORMAL` không có khóa `reservationId`, kể cả với giá trị `null`. Các trường khác không đổi tên, kiểu hay nghĩa. Từ 015, `orderType` có thể là `FLASH_SALE`.

Ví dụ `OrderCancelled` của đơn Flash Sale:

```json
{
  "eventId": "6f1c2d3e-0a1b-4c2d-8e3f-5a6b7c8d9e0f",
  "eventType": "OrderCancelled",
  "occurredAt": "2026-12-25T10:05:35Z",
  "orderId": 412,
  "orderCode": "DH2612250007",
  "orderType": "FLASH_SALE",
  "customerId": 12,
  "restaurantId": 144,
  "merchantId": 77,
  "paymentMethod": "VNPAY",
  "totalAmount": 75000,
  "status": "CANCELLED",
  "reservationId": "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33",
  "cancelReason": "PAYMENT_TIMEOUT",
  "paymentStatus": "UNPAID"
}
```

## 2. Thêm vào `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`

**Bên nhận mới** (mục 2):

| Nhóm | Service | Loại xử lý | Bỏ qua, vẫn ghi `processed_events` |
|---|---|---|---|
| `flashsale-service` | flashsale-service | `OrderCreated`, `OrderCompleted`, `OrderCancelled` của đơn `FLASH_SALE` | mọi sự kiện của đơn `NORMAL`; `OrderConfirmed`, `OrderDelivering`; loại lạ |

**Trường bắt buộc với bên nhận này:** `eventId`, `eventType`, `orderType` (`NORMAL` hoặc `FLASH_SALE`) với mọi sự kiện. Với ba loại được xử lý của đơn `FLASH_SALE`: thêm `orderId` nguyên dương và `reservationId` dạng UUID; `OrderCancelled` thêm `cancelReason` là một trong năm giá trị đã có. Thiếu hoặc sai là thông điệp hỏng.

**Mã đơn không khớp:** lượt giữ đã gắn với mã đơn khác `orderId` của sự kiện thì không đổi gì, không đụng Redis, có cảnh báo; không phải lỗi.

**Topic thông điệp hỏng mới** (mục 3): `order-events.flashsale-service.DLT`, 3 partition.

| Lỗi | Xử lý |
|---|---|
| thông điệp hỏng | vào topic ngay lần đầu |
| Redis không dùng được khi hoàn kho | thử lại mỗi 3 giây, không giới hạn, **không** vào topic |
| không lấy được kết nối cơ sở dữ liệu, hoặc SQLState nhóm `08`, `57P` | như dòng trên, với mọi loại sự kiện |
| lỗi khác | tối đa 3 lần, cách 1 giây, rồi vào topic |

payment-service không đổi: nó bỏ qua trường nó không biết.
