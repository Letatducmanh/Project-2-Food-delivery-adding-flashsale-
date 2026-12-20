# Hợp đồng: sự kiện của flashsale-service (013 ghi, 014 phát)

Nguồn: spec FR-315, research D199. Ở 013 sự kiện chỉ được **ghi** vào bảng `outbox_events` của `flashsale_db`; **không có bộ phát và không có Kafka** (không `spring-kafka`). Các dòng ở trạng thái `PENDING` tới khi spec 014 làm bộ phát (A12).

## 1. Dòng outbox

| Cột | Giá trị |
|---|---|
| `id` | UUID sinh ở ứng dụng; cũng là `payload.eventId` |
| `aggregate_type` | `FlashSaleSession` |
| `aggregate_id` | mã phiên dạng chuỗi (ví dụ `"7"`); sẽ là khóa thông điệp Kafka ở 014 |
| `event_type` | `FlashSaleSessionStarted` |
| `topic` | `flashsale-events` |
| `payload` | JSONB, mục 2 |
| `status` | `PENDING`; `retry_count = 0`; `sent_at`, `last_error` rỗng |
| `created_at` | giờ mở thực (`Clock` của service) |

Ghi **trong cùng giao dịch** chuyển phiên sang `ACTIVE` (cả hai cùng thành công hoặc cùng không xảy ra). Mỗi lần phiên mở có **đúng một** dòng, kể cả mở muộn và phiên không có món. **Không** có dòng cho phiên chuyển thẳng `SCHEDULED → ENDED`, phiên bị hủy, hay phiên chưa mở.

## 2. Nội dung (`payload`)

```json
{
  "eventId": "6f1d3a7c-0a5e-4c52-9c60-5a9b2f0c1d11",
  "eventType": "FlashSaleSessionStarted",
  "occurredAt": "2026-12-20T05:00:03Z",
  "sessionId": 7,
  "name": "Flash Sale trưa 12h",
  "startAt": "2026-12-20T05:00:00Z",
  "endAt": "2026-12-20T06:00:00Z",
  "itemCount": 2
}
```

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `eventId` | UUID | để bên nhận chống trùng |
| `eventType` | chuỗi | `FlashSaleSessionStarted` |
| `occurredAt` | ISO-8601 UTC | giờ mở thực; ≥ `startAt` (muộn hơn khi mở muộn) |
| `sessionId`, `name`, `startAt`, `endAt` | | theo database lúc mở |
| `itemCount` | số nguyên ≥ 0 | số món đã nạp (có đủ khóa Redis) của phiên lúc mở; `0` với phiên rỗng hoặc mọi món bị bỏ qua |

Không có dữ liệu cá nhân, mã Merchant hay danh sách món.

## 3. Việc để 014 (ghi nhận, 013 không làm)

Bộ phát outbox (sao mẫu `OutboxRelay` của order-service hoặc dùng chung), tạo topic `flashsale-events` và số partition, nhóm bên nhận, cách xử lý các dòng `PENDING` tích lại từ 013 (phát hoặc đánh dấu bỏ), và `FlashSaleReserved`. Bên nhận `FlashSaleSessionStarted` (nếu có) chống trùng theo `eventId`.
