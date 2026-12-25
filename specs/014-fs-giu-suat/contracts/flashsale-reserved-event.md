# Sự kiện `FlashSaleReserved` (014 phát, 015 nhận)

Topic `flashsale-events` (3 partition, hệ số sao chép 1; D215). Cùng topic chở `FlashSaleSessionStarted` của 013 ([013 contracts/flashsale-events.md](../../013-fs-phien/contracts/flashsale-events.md)). Căn cứ: [research.md](../research.md) D213, D214, D215.

## 1. Dòng outbox (bảng `outbox_events`, V1)

| Cột | Giá trị |
|---|---|
| `id` | UUID ngẫu nhiên (cũng là `eventId`) |
| `aggregate_type` | `FlashSaleReservation` |
| `aggregate_id` | mã giữ chỗ (UUID dạng chuỗi, 36 ký tự ≤ 50) |
| `event_type` | `FlashSaleReserved` |
| `topic` | `flashsale-events` |
| `payload` | JSON dưới đây |
| `status` | `PENDING` khi ghi |

Một lượt giữ ⇒ **đúng một** dòng, ghi **trong cùng giao dịch** với dòng lượt giữ và `sold_quantity` (không có lượt giữ mồ côi, không có dòng outbox mồ côi). Khóa thông điệp Kafka = `aggregate_id` (mã giữ chỗ).

## 2. Nội dung (`payload`)

```json
{
  "eventId": "6f1c2d3e-…",
  "eventType": "FlashSaleReserved",
  "occurredAt": "2026-12-25T10:00:00Z",
  "reservationId": "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33",
  "customerId": 12,
  "itemId": 31,
  "sessionId": 7,
  "dishId": 901,
  "dishName": "Cơm tấm sườn bì chả",
  "dishImageUrl": "https://example.com/com-tam.jpg",
  "restaurantId": 144,
  "restaurantName": "Quán Cơm Tấm Ba Ghiền",
  "merchantId": 77,
  "originalPrice": 50000,
  "salePrice": 30000,
  "quantity": 1,
  "expiresAt": "2026-12-25T10:05:00Z",
  "recipientName": "Nguyễn Văn A",
  "recipientPhone": "0901234567",
  "deliveryStreet": "12 Lê Lợi",
  "deliveryWard": "Bến Nghé",
  "deliveryProvince": "TP. Hồ Chí Minh",
  "deliveryNote": null
}
```

| Trường | Nguồn | Ghi chú |
|---|---|---|
| `eventId` | `outbox_events.id` | khóa chống trùng ở bên nhận (`processed_events.event_id`) |
| `occurredAt` | `now` của yêu cầu (một giá trị dùng chung với `created_at`, đã cắt về mili giây) | UTC |
| `reservationId` | `flash_sale_reservations.id` | khóa chống trùng thứ hai (`uq_orders_reservation`) |
| `customerId` | `X-User-Id` | |
| `itemId`, `sessionId`, `dishId`, `dishName`, `dishImageUrl`, `restaurantId`, `restaurantName`, `merchantId`, `originalPrice`, `salePrice` | dòng trả về của `UPDATE … RETURNING` trong giao dịch (từ `flash_sale_items`, `flash_sale_sessions`) | không đọc Redis, không gọi service khác (FR-112); giá bất biến sau đăng ký (013 D204); `dishImageUrl` lấy từ `flash_sale_items.dish_image_url` (≤ 500 ký tự), là `null` khi món không có ảnh (khóa JSON vẫn có mặt) |
| `quantity`, `expiresAt` | lượt giữ vừa ghi | `expiresAt = createdAt + H` |
| `recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote` | yêu cầu mua đã kiểm và chuẩn hóa | tên **trùng** `PlaceOrderRequest` của 008; `recipientPhone` đã chuẩn hóa (`0xxxxxxxxx`); `deliveryNote` là `null` khi không có |

Tiền là số nguyên đồng (`BIGINT`); giờ là ISO-8601 UTC. **Không** có phí giao (D213), **không** có phương thức thanh toán, **không** có trạng thái (sự kiện này chỉ có một nghĩa: "đã giữ").

Dữ liệu cá nhân (tên, SĐT, địa chỉ) **có** trong payload vì đơn cần nó (A3); vì thế: nhật ký của bộ phát và của đường mua **không** ghi payload (chỉ `eventId`, loại sự kiện, `aggregate_id`, số lần thử, lỗi), theo FR-113, FR-308. Điều này gồm cả dòng do Spring Kafka tự in khi gửi lỗi: phải tắt bằng `ProducerListener` không in nội dung (D215).

## 3. Thứ tự, giao ít nhất một lần

- Thứ tự chỉ được bảo đảm giữa các sự kiện **cùng mã giữ chỗ** (cùng khóa, cùng partition). Mỗi lượt giữ chỉ có một sự kiện nên thực tế không có ràng buộc thứ tự.
- Bộ phát giao **ít nhất một lần** (có thể trùng khi `mark SENT` thất bại sau khi Kafka đã xác nhận; mẫu 010). Bên nhận phải chống trùng.
- Bộ phát cũng phát các dòng `FlashSaleSessionStarted` `PENDING` tích từ 013 (cùng topic, khác `aggregate_type`; quyết định (f)).

## 4. Điều kiện bắt buộc cho bên nhận (order-service, spec 015)

Sự kiện được phát **trước khi** có bên nhận, nên bên nhận phải:

1. **Bỏ qua lượt giữ đã quá hạn:** nếu `expiresAt <= now` lúc nhận thì **không** tạo đơn; xác nhận đã đọc (commit offset). Job dự phòng của 015 sẽ hoàn kho (`release_reason = ORDER_NOT_CREATED`).
2. **Chống trùng hai lớp:** `processed_events.event_id = eventId` **và** `orders.flash_sale_reservation_id = reservationId` (`uq_orders_reservation`).
3. **Bỏ qua `eventType` không biết** (chứa `FlashSaleSessionStarted`; sau này có thể thêm loại khác).
4. **Không giả định thứ tự** giữa các lượt giữ khác nhau.
5. Nhóm bên nhận mới dùng `auto-offset-reset: earliest` sẽ đọc cả sự kiện đã tích; điều kiện 1 và 2 quyết định chúng có thành đơn hay không.
6. Phí giao **không** có trong sự kiện: tra qua Feign tới restaurant-service lúc tạo đơn, như đơn thường (3B).

Nếu 015 cần thêm trường: dừng và hỏi sinh viên, sửa hợp đồng này trước (cách 010 đã làm với hợp đồng 008).

## 5. Bất biến kiểm được ở 014

- Số dòng `FlashSaleReserved` = số lượt giữ; mỗi dòng có `eventId` duy nhất; payload khớp dòng lượt giữ (kiểm từng trường);
- Không có trường nào ngoài bảng ở mục 2 (test so khớp tập khóa JSON);
- Payload không chứa dữ liệu của khách khác;
- Lượt giữ bị hoàn tác (lỗi cơ sở dữ liệu) không để lại dòng outbox nào.
