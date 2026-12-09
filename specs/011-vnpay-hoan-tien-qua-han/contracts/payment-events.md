# Hợp đồng: topic `payment-events` (payment-service phát, order-service nhận)

Phong cách giống `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`. Quyết định và lý do: [../research.md](../research.md) D154, D155.

## 1. Thông điệp trên `payment-events`

| Phần | Giá trị |
|---|---|
| Topic | `payment-events`, 3 partition, hệ số sao chép 1; **cả payment-service lẫn order-service** khai báo (cùng cấu hình) để cách tạo không phụ thuộc thứ tự khởi động |
| Khóa | `outbox_events.aggregate_id` = mã đơn nội bộ dạng chuỗi (ví dụ `"61"`): các sự kiện của một đơn vào cùng partition, giữ thứ tự |
| Giá trị | văn bản JSON UTF-8, nội dung tương đương `outbox_events.payload` |
| Header | không có header nghiệp vụ |
| Bộ mã hóa | chuỗi (`StringSerializer` bên phát, `StringDeserializer` bên nhận) |
| Giao | ít nhất một lần; bên nhận chống trùng theo `eventId` |
| Thứ tự | trong một đơn: đúng thứ tự tạo (bộ phát không gửi sự kiện sau khi sự kiện trước của cùng đơn chưa `SENT`, như bộ phát của 010); giữa các đơn: không bảo đảm |
| Bên phát | `outbox_events` của payment-service (`aggregate_type = 'Payment'`), ghi **cùng giao dịch** với thay đổi trạng thái thanh toán; bộ phát riêng sao mẫu của order-service (D154) |

## 2. Trường

**Phong bì và trường chung (mọi loại):**

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `eventId` | UUID | = `outbox_events.id`; khóa chống trùng của bên nhận |
| `eventType` | chuỗi | `PaymentCompleted`, `PaymentFailed`, `PaymentRefunded` |
| `occurredAt` | thời điểm ISO-8601 UTC | lúc payment-service ghi thay đổi (giờ máy chủ) |
| `orderId` | số nguyên dương | mã đơn nội bộ (= khóa thông điệp) |
| `orderCode` | chuỗi ≤ 20 | mã đơn hiển thị |
| `customerId` | số nguyên dương | |
| `amount` | số nguyên dương | đồng (= `payments.amount`) |
| `paymentMethod` | chuỗi | luôn `VNPAY` ở 011 |

**Trường thêm theo loại:**

| Loại | Phát khi | Trường thêm |
|---|---|---|
| `PaymentCompleted` | `payments` `PENDING` → `PAID` (IPN thành công đầu tiên khi còn `PENDING`) | `paidAt` (ISO-8601 UTC): thời điểm khách trả do VNPay báo (`vnp_PayDate`), hoặc giờ nhận IPN nếu VNPay không gửi; order-service đặt `orders.paid_at` bằng giá trị này (FR-161) |
| `PaymentFailed` | `payments` `PENDING` → `FAILED` (IPN thất bại hợp lệ đầu tiên khi còn `PENDING`) | `vnpResponseCode` (chuỗi 2 ký tự: `vnp_ResponseCode` của IPN) |
| `PaymentRefunded` | lệnh hoàn `SUCCESS` và `payments` → `REFUNDED` | `refundId` (số nguyên), `refundReason` (`CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`, `LATE_PAYMENT`), `refundedAt` (ISO-8601 UTC) |

**Không phát** (FR-212, FR-219): `PaymentCompleted` khi tiền về lúc `payments` đã `CANCELLED`/`FAILED` (đi thẳng tới hoàn tiền); mọi sự kiện cho giao dịch thành công thứ hai của một thanh toán; mọi sự kiện cho IPN thất bại khi `payments` đã `PAID` hoặc không còn `PENDING`; mọi sự kiện cho lệnh hoàn `FAILED` ("tiền đã nhận, chưa hoàn").

Ví dụ:

```json
{
  "eventId": "6f1c2a52-0d6b-4e3a-9b7c-1a2b3c4d5e6f",
  "eventType": "PaymentCompleted",
  "occurredAt": "2026-12-09T08:03:12.481Z",
  "orderId": 61,
  "orderCode": "DH2612090001",
  "customerId": 324,
  "amount": 105000,
  "paymentMethod": "VNPAY",
  "paidAt": "2026-12-09T08:03:11Z"
}
```

## 3. Bên nhận ở 011

| Nhóm bên nhận | Service | Loại xử lý | Hành vi |
|---|---|---|---|
| `order-service` | order-service | `PaymentCompleted` | đơn `PENDING_PAYMENT` → `PENDING_CONFIRMATION`, `payment_status = PAID`, `paid_at = paidAt`, `confirm_deadline = lúc xử lý + Y`, mốc lịch sử `SYSTEM` (FR-161); đơn không còn `PENDING_PAYMENT` thì bỏ qua (FR-163) |
| | | `PaymentFailed` | đơn `PENDING_PAYMENT` → `CANCELLED` lý do `PAYMENT_FAILED`, outbox `OrderCancelled` (FR-162); đơn không còn `PENDING_PAYMENT` thì bỏ qua |
| | | `PaymentRefunded` | `payment_status = REFUNDED` nếu chưa, **không** đổi `status` (FR-166) |
| | | loại lạ | bỏ qua (vẫn ghi `processed_events`) |

Trường bên nhận bắt buộc phải có:

| Trường | Bắt buộc với | Kiểm |
|---|---|---|
| `eventId` | mọi sự kiện | UUID hợp lệ |
| `eventType` | mọi sự kiện | chuỗi không rỗng |
| `orderId` | mọi sự kiện | số nguyên dương |
| `paidAt` | `PaymentCompleted` | thời điểm ISO-8601 hợp lệ |

Thiếu hoặc sai → thông điệp hỏng (mục 4). Đơn không có trong `order_db` thì bỏ qua với `WARN`, không lỗi (đơn luôn có trước sự kiện của nó, nên chỉ xảy ra với dữ liệu đã dọn).

Nhóm mới đọc từ đầu topic (`auto-offset-reset: earliest`). Xác nhận đã đọc theo từng thông điệp sau khi giao dịch database đã commit (`ack-mode: record`), qua `event-consumer-common` (Idempotent Consumer, bảng `order_db.processed_events`).

## 4. Topic thông điệp hỏng `payment-events.order-service.DLT`

| Phần | Giá trị |
|---|---|
| Khi nào | thông điệp không hợp lệ (mục 3) ngay lần đầu; hoặc lỗi tạm thời sau 3 lần thử, cách nhau 1 giây (`app.consumer.retry.*`) |
| Partition | cùng số partition với thông điệp gốc (3) |
| Khóa, giá trị | giữ nguyên thông điệp gốc |
| Header | header lỗi do Spring Kafka thêm |
| Xử lý | người vận hành xem trên Kafka UI; 011 không có công cụ phát lại |

## 5. Không thay đổi `order-events`

Hợp đồng `order-events` (008, 010) **không đổi cấu trúc**; điểm duy nhất đổi là **giá trị** `paymentStatus` của `OrderCompleted` đơn COD (`PAID`, FR-103). Chi tiết ở [contract-deltas.md](contract-deltas.md).
