# Hợp đồng: topic `order-events` (010 phát và nhận)

Nội dung sự kiện **không đổi** so với `specs/008-order-service/contracts/outbox-events.md` (nguồn chuẩn, FR-002). Tệp này chỉ ghi phần 010 thêm: cách đóng gói thành thông điệp Kafka, ai đọc, và topic thông điệp hỏng. 010 **không** có đường HTTP nào.

## 1. Thông điệp trên `order-events`

| Phần | Giá trị |
|---|---|
| Khóa | `outbox_events.aggregate_id` = mã đơn nội bộ dạng chuỗi, ví dụ `"41"` (cùng đơn cùng partition, giữ thứ tự) |
| Giá trị | văn bản JSON UTF-8, nội dung JSON tương đương `outbox_events.payload` (thứ tự khóa và khoảng trắng có thể khác vì JSONB chuẩn hóa; FR-002, research D135) |
| Header | không có header nghiệp vụ |
| Bộ mã hóa | chuỗi (`StringSerializer` ở bên phát, `StringDeserializer` ở bên nhận) |
| Giao | ít nhất một lần; bên nhận phải chống trùng theo `eventId` |
| Thứ tự | trong một đơn: đúng thứ tự tạo (job không phát sự kiện sau khi sự kiện trước chưa `SENT`); giữa các đơn: không bảo đảm |

Trường chung và trường thêm theo loại: xem hợp đồng 008. Trường bên nhận ở 010 bắt buộc phải có:

| Trường | Bắt buộc với | Kiểm |
|---|---|---|
| `eventId` | mọi sự kiện | UUID hợp lệ |
| `eventType` | mọi sự kiện | chuỗi không rỗng |
| `orderId` | mọi sự kiện | số nguyên dương |
| `paymentMethod` | `OrderCreated`, `OrderCompleted`, `OrderCancelled` | `COD` hoặc `VNPAY` |
| `orderCode`, `customerId`, `totalAmount` | khi cần **tạo** bản ghi thanh toán (FR-033, FR-038) | `orderCode` không rỗng và **không quá 20 ký tự** (khớp `payments.order_code VARCHAR(20)`); `customerId` là số nguyên dương; `totalAmount` > 0 |
| `occurredAt` | `OrderCompleted` khi chuyển hoặc tạo `PAID` | thời điểm ISO-8601 |
| `paymentDeadline` | `OrderCreated` của đơn VNPAY (011) | thời điểm ISO-8601 |
| `cancelReason` | `OrderCancelled` của đơn VNPAY (011) | một trong năm giá trị: `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT` |

Hai hàng `paymentDeadline` và `cancelReason` là **kiểm bên nhận** (011), không đổi trường của sự kiện.

Thiếu hoặc sai → thông điệp hỏng (mục 3).

## 2. Bên nhận ở 010

| Nhóm bên nhận | Service | Loại xử lý | Loại bỏ qua (vẫn ghi `processed_events`) |
|---|---|---|---|
| `payment-service` | payment-service | `OrderCreated`, `OrderCompleted`, `OrderCancelled` của đơn COD (research D139) và của đơn VNPAY (011, research D152) | `OrderConfirmed`, `OrderDelivering`, loại lạ; `OrderCompleted` của đơn VNPAY không đổi dữ liệu |

| `flashsale-service` (từ 015) | flashsale-service | `OrderCreated`, `OrderCompleted`, `OrderCancelled` của đơn `FLASH_SALE` | mọi sự kiện của đơn `NORMAL`; `OrderConfirmed`, `OrderDelivering`, loại lạ |

Trường bắt buộc với bên nhận của flashsale-service: `eventId`, `eventType`, `orderType` (`NORMAL` hoặc `FLASH_SALE`) với mọi sự kiện; với ba loại được xử lý của đơn `FLASH_SALE` thêm `orderId` nguyên dương và `reservationId` dạng UUID; `OrderCancelled` thêm `cancelReason` là một trong năm giá trị ở mục 1. Thiếu hoặc sai là thông điệp hỏng. Lượt giữ đã gắn với mã đơn khác `orderId` của sự kiện thì không đổi gì, không đụng Redis, có cảnh báo; không phải lỗi. payment-service không đổi: nó bỏ qua trường nó không biết.

Nhóm mới đọc từ đầu topic (`auto-offset-reset: earliest`). Xác nhận đã đọc theo từng thông điệp sau khi giao dịch database đã commit.

## 3. Topic thông điệp hỏng `order-events.payment-service.DLT`

| Phần | Giá trị |
|---|---|
| Khi nào | thông điệp không hợp lệ (mục 1) ngay lần đầu; hoặc lỗi tạm thời sau 3 lần thử, cách nhau 1 giây |
| Partition | cùng số partition với thông điệp gốc |
| Khóa, giá trị | giữ nguyên thông điệp gốc |
| Header | header lỗi do Spring Kafka thêm (`kafka_dlt-exception-fqcn`, `kafka_dlt-exception-message`, `kafka_dlt-original-topic`, `kafka_dlt-original-partition`, `kafka_dlt-original-offset`…) |
| Xử lý | người vận hành xem trên Kafka UI; 010 không có công cụ phát lại |

### `order-events.flashsale-service.DLT` (từ 015, 3 partition)

| Lỗi của bên nhận flashsale-service | Xử lý |
|---|---|
| thông điệp hỏng | vào topic ngay lần đầu |
| Redis không dùng được khi hoàn kho | thử lại mỗi 3 giây, không giới hạn, **không** vào topic |
| không lấy được kết nối cơ sở dữ liệu, hoặc SQLState nhóm `08`, `57P` | như dòng trên, với mọi loại sự kiện |
| lỗi khác | tối đa 3 lần, cách 1 giây, rồi vào topic |

payment-service phát `payment-events` từ 011 (xem `specs/011-vnpay-hoan-tien-qua-han/contracts/payment-events.md`).
