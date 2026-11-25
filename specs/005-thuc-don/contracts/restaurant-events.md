# Hợp đồng sự kiện của restaurant-service: sự kiện món (tính năng 005)

Bổ sung vào `specs/004-nha-hang/contracts/restaurant-events.md` (hai sự kiện nhà hàng `RestaurantApproved`, `RestaurantRejected`). Cùng chủ đề **`restaurant-events`**. Như 004, sự kiện **chỉ được ghi** vào bảng `outbox_events` của `restaurant_db` **cùng giao dịch** với thay đổi nghiệp vụ; **không có tiến trình phát lên Kafka** (không `@Scheduled`, không `spring-kafka`) và chưa có người nhận. Sự kiện nằm ở `status = 'PENDING'` cho tới khi tính năng sau xử lý. Cấu trúc bảng là của `V1`; comment của `V1` đã liệt kê `DishApproved` và `DishRejected` (không có CHECK trên `event_type`).

## 1. Hàng trong `outbox_events`

| Cột | `DishApproved` | `DishRejected` |
|-----|----------------|----------------|
| `id` (UUID sinh trong ứng dụng, cũng là `eventId` trong payload) | UUID mới | UUID mới |
| `aggregate_type` | `Dish` | `Dish` |
| `aggregate_id` (khóa message Kafka sau này) | mã món dạng chuỗi, ví dụ `"31"` | như bên trái |
| `event_type` | `DishApproved` | `DishRejected` |
| `topic` | `restaurant-events` | `restaurant-events` |
| `payload` (JSONB) | mục 2 | mục 3 |
| `status` | `PENDING` | `PENDING` |
| `retry_count` | `0` | `0` |
| `last_error`, `sent_at` | `NULL` | `NULL` |
| `created_at` | thời điểm ghi (UTC), bằng `occurredAt` | như bên trái |

Khóa message là mã món để mọi sự kiện của cùng một món vào cùng một phân vùng và giữ thứ tự. **Khóa của sự kiện món (mã món) và khóa của sự kiện nhà hàng (mã nhà hàng) là hai không gian khác nhau trên cùng một chủ đề**: thứ tự chỉ được bảo đảm trong cùng một khóa; người nhận không được giả định thứ tự giữa sự kiện nhà hàng và sự kiện món, và phải phân biệt bằng `aggregate_type` hoặc `event_type`.

## 2. `DishApproved` (payload)

```json
{
  "eventId": "0b7d9a2e-41c5-4f6a-8e0f-3a9c6d1b7f42",
  "dishId": 31,
  "restaurantId": 7,
  "ownerId": 42,
  "dishName": "Bún bò Huế",
  "occurredAt": "2026-11-25T03:15:42.941803Z"
}
```

## 3. `DishRejected` (payload)

```json
{
  "eventId": "5e1a3c70-8d21-47a0-9a3d-7f94c0b2d6a8",
  "dishId": 31,
  "restaurantId": 7,
  "ownerId": 42,
  "dishName": "Bún bò Huế",
  "reason": "Ảnh món không rõ, mô tả sai",
  "occurredAt": "2026-11-25T03:15:42.941803Z"
}
```

| Trường | Kiểu | Ghi chú |
|--------|------|---------|
| `eventId` | UUID | Bằng `outbox_events.id`; để người nhận (sau này) bỏ qua sự kiện trùng (Idempotent Consumer) |
| `dishId` | số nguyên | `dishes.id` |
| `restaurantId` | số nguyên | `dishes.restaurant_id` |
| `ownerId` | số nguyên | `restaurants.owner_id` của quán chứa món (chủ quán nhận thông báo sau này) |
| `dishName` | chuỗi | `dishes.name` tại thời điểm duyệt hoặc từ chối |
| `reason` | chuỗi | Chỉ có ở `DishRejected`; bằng `review_note` đã bỏ khoảng trắng hai đầu, 1 đến 500 ký tự |
| `occurredAt` | chuỗi ISO-8601 UTC | Bằng `reviewed_at` của món (cùng giá trị ghi trong giao dịch). Có thể có 0 đến 9 chữ số thập phân giây (mã ghi 6 chữ số, độ chính xác micro giây của `TIMESTAMPTZ`). Người nhận phải parse ISO-8601, không so sánh chuỗi |

Không có thông tin nhạy cảm: không giá, không mô tả, không đường dẫn hay khóa tệp ảnh, không số điện thoại. Người nhận cần giá hay mô tả thì đọc qua REST.

## 4. Khi nào ghi

| Thao tác | Sự kiện |
|----------|---------|
| Admin duyệt món thành công (đường 19) | đúng một `DishApproved` |
| Admin từ chối món thành công (đường 20) | đúng một `DishRejected` |
| Mọi thao tác khác: tạo, sửa, đổi giá, đổi danh mục, còn/hết món, xóa món, quản lý danh mục, **gỡ món (đường 21)**, và mọi thao tác bị từ chối (400, 404, 409, ...) kể cả `ALREADY_PROCESSED` | không sự kiện nào |

Ghi sự kiện và đổi trạng thái món nằm trong **một** `@Transactional`: hoặc cả hai cùng tồn tại hoặc không cái nào. Nếu việc ghi `outbox_events` lỗi thì món cũng không đổi trạng thái (`DishEventWriter` đặt `@Transactional(propagation = MANDATORY)`, như `RestaurantEventWriter`).

## 5. Chưa làm ở 005

Sự kiện món bị gỡ (`DishRemoved`): chưa có trong danh sách sự kiện, là Could (ĐM-03); hệ quả đã chấp nhận ở spec là chủ quán chỉ thấy món bị gỡ khi mở danh sách món, và flashsale-service chưa tự gỡ món khỏi phiên (Admin gỡ thủ công ở UC35.3). Job phát outbox lên Kafka, tạo chủ đề, consumer và Idempotent Consumer (`processed_events`) làm ở tính năng sau. Khi làm sẽ không đổi nội dung payload ở trên nếu không có lý do; cần thêm trường thì thêm, không đổi tên trường đã có.
