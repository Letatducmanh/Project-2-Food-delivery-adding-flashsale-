# Mô hình dữ liệu 014

014 **không có migration**: `database/flashsale-service/V1__init_schema.sql` đã có bảng, ràng buộc và chỉ mục cần dùng. Tài liệu này ghi cách 014 **dùng** chúng và khóa Redis mới. Nếu phép đo ở D216 buộc phải thêm chỉ mục thì là `V2__...` và chỉ sau khi sinh viên duyệt.

## 1. `flash_sale_reservations` (V1; 014 là bên ghi đầu tiên)

| Cột | Kiểu | 014 ghi | Ghi chú |
|---|---|---|---|
| `id` | UUID PK | UUID sinh ở ứng dụng **trước** khi chạy giao dịch | cũng là `reservationId` của sự kiện và khóa đọc lại (D211) |
| `item_id` | BIGINT, FK → `flash_sale_items` | mã suất bán | FK cùng database, hợp lệ |
| `customer_id` | BIGINT | `X-User-Id` | tham chiếu logic sang `identity_db`, không FK |
| `unit_price` | BIGINT | `sale_price` của dòng `RETURNING` | giá **một** suất |
| `quantity` | INTEGER, CHECK 1–99 | số lượng yêu cầu | `≤ max_per_customer` do Lua kiểm |
| `status` | VARCHAR(10), CHECK | `RESERVED` | 014 chỉ tạo `RESERVED`; `ORDERED`, `COMPLETED`, `RELEASED` thuộc 015 |
| `order_id`, `release_reason`, `ordered_at`, `completed_at`, `released_at` | | `NULL` | |
| `expires_at` | TIMESTAMPTZ | `created_at + H` (chính xác tới mili giây, D209) | `CHECK (expires_at > created_at)` ⇒ H > 0 |
| `created_at` | TIMESTAMPTZ | `now` của yêu cầu (một lần, từ `Clock`, cắt về mili giây) | |
| `version` | INTEGER | 0 | |

Ràng buộc và chỉ mục 014 dựa vào:

| Tên | Vai trò ở 014 |
|---|---|
| `uq_flash_sale_reservations_one_per_customer` (UNIQUE `(item_id, customer_id) WHERE status <> 'RELEASED'`) | lớp chặn thứ hai cho "một lượt mỗi khách"; vi phạm (SQLState 23505) → `ALREADY_RESERVED` và hoàn tác Redis |
| `ck_flash_sale_reservations_quantity`, `…_expiry`, `…_status` | kiểm cuối; yêu cầu hợp lệ không bao giờ chạm chúng |
| `idx_flash_sale_reservations_expiring` | dùng bởi job quá hạn của 015, không phải 014 |

Đọc: (a) đọc lại theo `id` (D211); (b) tra lượt giữ của khách theo `(item_id, customer_id) WHERE status <> 'RELEASED'` cho FR-115 (đi qua chỉ mục duy nhất ở trên).

## 2. `flash_sale_items` (V1; 013 tạo, 014 chỉ tăng `sold_quantity`)

| Cột | 014 làm gì |
|---|---|
| `sold_quantity` | `sold_quantity + q` trong `UPDATE … RETURNING` (bước 1 của giao dịch). **Không** tăng `version` (D209) |
| `status`, `sale_price`, `original_price`, `restaurant_id`, `restaurant_name`, `merchant_id`, `dish_id`, `dish_name`, `dish_image_url`, `session_id`, `max_per_customer`, `total_quantity` | chỉ đọc (qua `RETURNING`) |
| `updated_at` | đặt `now` |

Chốt chặn: `ck_flash_sale_items_no_oversell` (`sold_quantity BETWEEN 0 AND total_quantity`). Vi phạm (SQLState 23514) → `SOLD_OUT` và hoàn tác Redis. Đây là **lớp cuối** chống bán vượt khi Redis sai lệch (ví dụ sau D211).

Dòng này còn là **hàng rào**: `UPDATE` khóa dòng (kiểu `FOR NO KEY UPDATE`) đến hết giao dịch; phép đọc lại `FOR SHARE` chờ khóa đó (D211).

## 3. `flash_sale_sessions` (V1; chỉ đọc)

`UPDATE … FROM flash_sale_sessions s WHERE s.status = 'ACTIVE'` đọc `status` không khóa (D209). Ánh xạ khi không có dòng nào được cập nhật (A11): `SCHEDULED` → `SESSION_NOT_STARTED`; `ENDED`, `CANCELLED` → `SESSION_ENDED`.

## 4. `outbox_events` (V1)

014 ghi một dòng `FlashSaleReserved` mỗi lượt giữ (hợp đồng ở [flashsale-reserved-event.md](contracts/flashsale-reserved-event.md)); `OutboxEvent` thêm hằng `public` `RESERVATION_AGGREGATE = "FlashSaleReservation"` cạnh `SESSION_AGGREGATE` (013), và hằng topic có sẵn đổi thành `public` để gói `reservation` dùng được. Bộ phát (P3) cập nhật `status` (`PENDING` → `SENT`/`FAILED`), `retry_count`, `last_error` (≤ 500), `sent_at` theo mẫu 010.

Chỉ mục `idx_outbox_events_pending (created_at) WHERE status = 'PENDING'` phục vụ truy vấn chọn lô. Mỗi lượt giữ thêm một dòng nên bảng lớn lên theo số lượt giữ; D216 đo lại.

`processed_events`: **không dùng** ở 014 (cho bên nhận `order-events` ở 015).

## 5. Khóa Redis

Khóa của 013 giữ nguyên ([redis-keys.md](../013-fs-phien/contracts/redis-keys.md)). 014 **thêm**:

| Khóa | Kiểu | Giá trị | Tạo/ghi | Hạn |
|---|---|---|---|---|
| `fs:buyers:{itemId}` | SET | mã khách (chuỗi số) đã giữ suất | `RESERVE` (`SADD`), `ROLLBACK` (`SREM`) | `PEXPIREAT` tuyệt đối = hạn của `fs:stock:{itemId}` (cùng `endAt` + `key-ttl-after-end`), đặt lại mỗi lần `SADD` (D208) |

014 chỉ **đọc** và **sửa** `fs:item`, `fs:session`, `fs:stock` (trừ/cộng `fs:stock`), **không tạo** chúng. Chi tiết [redis-scripts.md](contracts/redis-scripts.md).

## 6. Chuyển trạng thái

Lượt giữ ở 014 chỉ có một chuyển: *(không có)* → `RESERVED`. Các chuyển còn lại thuộc 015:

```text
(mua thành công) ──► RESERVED ──► ORDERED ──► COMPLETED        (015)
                        │             │
                        └──► RELEASED ◄┘  (hết hạn / đơn hủy; 015, kèm ROLLBACK ở Redis)
```

Dòng `RESERVED` quá `expires_at` mà chưa có đơn: 014 **không** làm gì (không job quét); 015 xử lý (quyết định (b)).

## 7. Trạng thái nhất quán và cách phát hiện sai lệch

Bất biến sau mỗi lượt giữ thành công, kiểm trong test đồng thời (FR-204):

```text
fs:stock + Σ quantity(lượt giữ chưa RELEASED) = total_quantity          (nếu không có suất kẹt/hoàn tác nhầm)
flash_sale_items.sold_quantity = Σ quantity(lượt giữ chưa RELEASED)
|fs:buyers| = số lượt giữ chưa RELEASED của món
số dòng outbox FlashSaleReserved = số lượt giữ
```

Chênh lệch có thể xuất hiện khi: (1) rò suất do đọc lại không đọc được (D210, A10); (2) lệnh Lua bị gửi lại sau nối lại (D212). Hầu hết chỉ làm Redis **thiếu** suất (khách thấy "hết" sớm). Redis chỉ **thừa** suất trong hai trường hợp hiếm: hoàn tác nhầm khi commit còn chạy (D211, đã chặn bằng hàng rào) và `ROLLBACK` bị gửi lại sau khi khách đã mua lại (D212, hạn chế chấp nhận). Khi đó `ck_flash_sale_items_no_oversell` vẫn chặn bán vượt. Đối soát khi đóng phiên là việc của 015 (`flash_sale_reconciliations.difference`).
