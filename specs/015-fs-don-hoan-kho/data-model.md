# Mô hình dữ liệu 015

Nguồn chuẩn cấu trúc bảng là `database/<service>/V*.sql`. order-service **không có migration mới**. flashsale-service có `V2` thêm một cột (đã duyệt, tạo ở P3), SQL ở [research.md](research.md) D238.

## 1. `orders`, `order_items`, `order_status_history` (order-service, `V1`)

Đơn Flash Sale dùng các cột đã có:

| Cột | Giá trị | Ghi chú |
|---|---|---|
| `orders.order_type` | `FLASH_SALE` | |
| `orders.flash_sale_reservation_id` | `reservationId` | trước 015 chưa ánh xạ; `uq_orders_reservation` chặn hai đơn cho một lượt giữ |
| `orders.payment_method`, `status`, `payment_status` | `VNPAY`, `PENDING_PAYMENT`, `UNPAID` | `ck_orders_fs_vnpay` bắt buộc VNPAY |
| `orders.payment_deadline` | `expiresAt` | không cộng thêm gì |
| `orders.confirm_deadline`, `idempotency_key`, `request_fingerprint` | `NULL` | |
| khách, quán, chủ quán, tên quán, người nhận, địa chỉ | từ sự kiện | A1, A2 |
| `orders.shipping_fee` | phí tra lúc tạo đơn | |
| `orders.subtotal`, `total_amount` | `salePrice × quantity`, cộng phí giao | giảm giá 0 |
| `order_items` | đúng một dòng | `unit_price = salePrice`, `original_price = originalPrice` (trước 015 chưa ánh xạ) |
| `order_status_history` | một dòng, trạng thái trước `NULL` | `actor_type = SYSTEM`, `actor_id = NULL` |

`processed_events` nhận thêm dòng có `topic = flashsale-events`.

## 2. `flash_sale_reservations` (flashsale-service, `V1`)

```text
                  OrderCreated / job: có đơn
   RESERVED ───────────────────────────────► ORDERED ───────────► COMPLETED
      │  │                                      │   OrderCompleted     ▲
      │  └──────────────────────────────────────┼──────────────────────┘
      │        OrderCompleted / job: đơn đã hoàn tất
      │ OrderCancelled / job                    │ OrderCancelled
      └────────────────► RELEASED ◄─────────────┘
```

`RELEASED` và `COMPLETED` là trạng thái cuối. Mọi bước chuyển đòi `order_id` còn trống hoặc trùng mã đơn đang xử lý, kiểm ngay trong câu `UPDATE`.

| Bước | `order_id` | Cột giờ | `release_reason` |
|---|---|---|---|
| → `ORDERED` | mã đơn | `ordered_at` | `NULL` |
| → `COMPLETED` | mã đơn | `completed_at`; `ordered_at` nếu còn trống | `NULL` |
| → `RELEASED` do đơn hủy | mã đơn | `released_at` | `PAYMENT_TIMEOUT` khi đơn hủy vì `PAYMENT_TIMEOUT`, còn lại `ORDER_CANCELLED` |
| → `RELEASED` do không có đơn | `NULL` | `released_at` | `ORDER_NOT_CREATED` |

Mỗi bước tăng `version`. Khi `RESERVED` chuyển thẳng sang `RELEASED`, `ordered_at` để trống.

Ràng buộc liên quan: `ck_flash_sale_reservations_order`, `ck_flash_sale_reservations_release`, `ck_flash_sale_reservations_reason`, `uq_flash_sale_reservations_order`. Chỉ mục duy nhất `(item_id, customer_id) WHERE status <> 'RELEASED'` cho phép khách mua lại sau khi suất được hoàn.

## 3. `flash_sale_items`

015 chỉ giảm `sold_quantity` khi hoàn kho và cập nhật `updated_at`; không tăng `version`, giống 014. `ck_flash_sale_items_no_oversell` vẫn là lớp chặn cuối ở cả hai chiều.

Dòng này là **điểm khóa chung** của ba đường: mua (`UPDATE`), hoàn kho và đối soát (`FOR NO KEY UPDATE`). Thứ tự khóa của mọi giao dịch: phiên (chỉ đối soát), rồi dòng món theo `id`, rồi lượt giữ.

## 4. `flash_sale_sessions` (`V2`)

| Cột mới | Kiểu | Nghĩa |
|---|---|---|
| `reconciled_at` | `TIMESTAMPTZ NULL` | thời điểm xử lý xong đối soát; `NULL` là chưa xong |

Entity `FlashSaleSession` không cần ánh xạ cột này; job dùng JDBC. `ddl-auto=validate` không báo lỗi với cột có trong bảng mà entity không ánh xạ.

## 5. `flash_sale_reconciliations` (`V1`)

Mỗi món được bán trong phiên và đọc được số trên Redis có đúng một dòng. `difference` do cơ sở dữ liệu tính. Dòng đã ghi không bao giờ bị sửa. Món không ghi dòng: xem bảng trường hợp đặc biệt ở D239.

## 6. Khóa Redis

Không thêm khóa. Thay đổi về bên ghi và bên xóa: [contracts/redis-delta.md](contracts/redis-delta.md).

## 7. Bất biến kiểm trong test

Khi mọi sự kiện và job đã xử lý xong, và không rơi vào A10:

```text
fs:stock + Σ quantity(lượt chưa RELEASED) = total_quantity
sold_quantity = Σ quantity(lượt chưa RELEASED) ≤ total_quantity
fs:buyers = tập khách có lượt chưa RELEASED
số đơn của một reservationId ≤ 1
```
