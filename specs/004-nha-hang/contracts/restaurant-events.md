# Hợp đồng sự kiện của restaurant-service (tính năng 004)

Ở 004 sự kiện **chỉ được ghi** vào bảng `outbox_events` của `restaurant_db` cùng giao dịch với thay đổi nghiệp vụ. **Không có tiến trình phát lên Kafka** (không `@Scheduled`, không `spring-kafka`) và chưa có người nhận (notification-service chưa tồn tại): sự kiện nằm ở `status = 'PENDING'` cho tới khi tính năng sau xử lý. Cấu trúc bảng là của `V1` (`database/restaurant-service/V1__init_schema.sql`), cùng cấu trúc với `identity_db.outbox_events`.

## 1. Hàng trong `outbox_events`

| Cột | `RestaurantApproved` | `RestaurantRejected` |
|-----|----------------------|----------------------|
| `id` (UUID, sinh trong ứng dụng, cũng là `eventId` trong payload) | UUID mới | UUID mới |
| `aggregate_type` | `Restaurant` | `Restaurant` |
| `aggregate_id` (khóa message Kafka sau này) | mã nhà hàng dạng chuỗi, ví dụ `"7"` | như bên trái |
| `event_type` | `RestaurantApproved` | `RestaurantRejected` |
| `topic` | `restaurant-events` | `restaurant-events` |
| `payload` (JSONB) | mục 2 | mục 3 |
| `status` | `PENDING` | `PENDING` |
| `retry_count` | `0` | `0` |
| `last_error`, `sent_at` | `NULL` | `NULL` |
| `created_at` | thời điểm ghi (UTC) | thời điểm ghi (UTC) |

Khóa message là mã nhà hàng để mọi sự kiện của cùng một nhà hàng vào cùng một phân vùng và giữ thứ tự khi có job phát.

## 2. `RestaurantApproved` (payload)

```json
{
  "eventId": "6c1f2a54-3b7e-4c2e-9f55-0d2b6f4a1e10",
  "restaurantId": 7,
  "ownerId": 42,
  "restaurantName": "Quán Bún Bò Cô Ba",
  "occurredAt": "2026-11-22T03:15:42.941803Z"
}
```

## 3. `RestaurantRejected` (payload)

```json
{
  "eventId": "0e8a9c70-5d21-47a0-8a3d-7f94c0b2d6a8",
  "restaurantId": 7,
  "ownerId": 42,
  "restaurantName": "Quán Bún Bò Cô Ba",
  "reason": "Địa chỉ không khớp giấy phép",
  "occurredAt": "2026-11-22T03:15:42.941803Z"
}
```

| Trường | Kiểu | Ghi chú |
|--------|------|---------|
| `eventId` | UUID | Bằng `outbox_events.id`; để người nhận (sau này) bỏ qua sự kiện trùng (Idempotent Consumer) |
| `restaurantId` | số nguyên | `restaurants.id` |
| `ownerId` | số nguyên | `restaurants.owner_id` (chủ quán nhận thông báo sau này) |
| `restaurantName` | chuỗi | `restaurants.name` tại thời điểm duyệt hoặc từ chối |
| `reason` | chuỗi | Chỉ có ở `RestaurantRejected`; bằng `review_note` đã bỏ khoảng trắng hai đầu, 1 đến 500 ký tự |
| `occurredAt` | chuỗi ISO-8601 UTC | Bằng `reviewed_at` của nhà hàng (cùng giá trị ghi trong giao dịch). Có thể có 0 đến 9 chữ số thập phân giây (mã hiện ghi 6 chữ số, độ chính xác micro giây của `TIMESTAMPTZ`). Người nhận phải parse ISO-8601, không so sánh chuỗi |

Không có thông tin nhạy cảm (không số điện thoại, không đường dẫn tệp, không nội dung giấy tờ).

## 4. Khi nào ghi

| Thao tác | Sự kiện |
|----------|---------|
| Admin duyệt hồ sơ thành công (đường 15) | đúng một `RestaurantApproved` |
| Admin từ chối hồ sơ thành công (đường 16) | đúng một `RestaurantRejected` |
| Mọi thao tác khác: nộp, sửa, gửi lại, nộp giấy, duyệt hoặc từ chối giấy, bật hoặc tạm ngưng nhận đơn, và mọi thao tác bị từ chối (400, 409, ...) | không sự kiện nào |

Ghi sự kiện và đổi trạng thái nhà hàng nằm trong **một** `@Transactional`: hoặc cả hai cùng tồn tại hoặc không cái nào (SC-004). Nếu việc ghi `outbox_events` lỗi thì hồ sơ cũng không đổi trạng thái.

## 5. Chưa làm ở 004

Job phát outbox lên Kafka, tạo topic `restaurant-events`, consumer và Idempotent Consumer (bảng `processed_events`), schema của Kafka. Khi làm sẽ không đổi nội dung payload ở trên nếu không có lý do; nếu cần thêm trường thì thêm, không đổi tên trường đã có.
