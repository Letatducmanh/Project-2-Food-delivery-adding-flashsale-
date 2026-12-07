# Data Model: 008-order-service

**Nguồn chuẩn:** `database/order-service/V1__init_schema.sql` (không sửa). Thay đổi duy nhất là migration mới `V2` (mục 3), lý do ở research.md D87, D95. Ánh xạ Java: tiền `long`, thời gian `Instant` (UTC), trạng thái `@Enumerated(EnumType.STRING)`, `ddl-auto=validate`.

## 1. Bảng dùng ở 008 (khớp V1)

### 1.1 `orders`

| Cột (V1) | Kiểu | 008 ghi gì |
|---|---|---|
| `id` | BIGINT identity | tự sinh |
| `order_code` | VARCHAR(20), `uq_orders_code` | `DH` + `yyMMdd` (giờ Việt Nam) + 4 số (D86) |
| `customer_id` | BIGINT | `X-User-Id` của khách |
| `restaurant_id`, `restaurant_name` | BIGINT, VARCHAR(150) | từ `order-lookup` lúc đặt (bản chụp tên) |
| `merchant_id` | BIGINT | `ownerId` của quán từ `order-lookup` |
| `order_type` | VARCHAR(12) | `NORMAL` |
| `flash_sale_reservation_id` | UUID | `NULL` (`ck_orders_fs_reservation`) |
| `payment_method` | VARCHAR(10) | `COD` (VNPAY bị chặn trước, FR-021) |
| `status` | VARCHAR(25) | xem mục 2 |
| `payment_status` | VARCHAR(10) | `UNPAID` suốt 008 (FR-047) |
| `address_id` | BIGINT | `NULL` (không có sổ địa chỉ) |
| `recipient_name` | VARCHAR(100) NOT NULL | bắt buộc, 1–100 |
| `recipient_phone` | VARCHAR(15) NOT NULL | `0` + 9 chữ số sau khi bỏ khoảng trắng và `.` (như `InputNormalizer.phone` của 004) |
| `delivery_street` | VARCHAR(255) NOT NULL | 1–255 |
| `delivery_ward`, `delivery_province` | VARCHAR(100) NOT NULL | 1–100 |
| `delivery_note` | VARCHAR(255) | tùy chọn, rỗng → `NULL` |
| `subtotal` | BIGINT, > 0 | Σ `line_total` |
| `shipping_fee` | BIGINT, ≥ 0 | `deliveryFee` của quán lúc đặt |
| `discount_amount` | BIGINT | `0` |
| `total_amount` | BIGINT | `subtotal + shipping_fee` (`ck_orders_amounts`) |
| `voucher_id`, `voucher_code` | | `NULL` |
| `payment_deadline` | TIMESTAMPTZ | `NULL` (`ck_orders_cod_no_prepay`) |
| `confirm_deadline` | TIMESTAMPTZ | lúc tạo + `app.order.confirm-timeout` (mặc định `7m`, QĐ7) |
| `paid_at` | TIMESTAMPTZ | `NULL` suốt 008 |
| `confirmed_at`, `preparing_at`, `delivering_at`, `completed_at`, `cancelled_at` | TIMESTAMPTZ | ghi ở bước tương ứng |
| `cancel_reason` | VARCHAR(25) | `RESTAURANT_REJECTED` hoặc `CUSTOMER_CANCELLED` (hai giá trị khác của V1 thuộc 011) |
| `cancel_note` | VARCHAR(255) | lý do từ chối (bắt buộc) / lý do khách hủy (tùy chọn) |
| `created_at`, `updated_at` | TIMESTAMPTZ | từ `Clock` của service (không dựa `DEFAULT now()`), để `confirm_deadline` tính cùng một mốc |
| `version` | INTEGER | tăng 1 ở mỗi lần đổi trạng thái (D93) |
| **`idempotency_key`** | **VARCHAR(64), mới ở V2** | `Idempotency-Key` của yêu cầu đặt hàng |

Ràng buộc V1 mà mã phải tôn trọng (test tích hợp chèn thật nên vi phạm là lỗi 500 lộ ngay): `ck_orders_amounts`, `ck_orders_cod_no_prepay`, `ck_orders_cancel` (hủy thì có `cancel_reason` và `cancelled_at`), `ck_orders_cancel_reason`, `ck_orders_status`, `ck_orders_pay_status`.

### 1.2 `order_items`

| Cột | 008 ghi gì |
|---|---|
| `order_id` | đơn vừa tạo |
| `dish_id`, `dish_name` | từ `order-lookup` (bản chụp tên) |
| `dish_image_url` | `/api/restaurant-service/dishes/{dishId}/image` nếu `hasImage`, ngược lại `NULL` (D85) |
| `unit_price` | giá lúc đặt (> 0) |
| `original_price` | `NULL` (chỉ đơn Flash Sale) |
| `quantity` | 1–99 (`ck_order_items_quantity`) |
| `note` | ghi chú đã chuẩn hóa, không có → `NULL` |
| `line_total` | `unit_price × quantity` (`ck_order_items_total`) |

Mỗi dòng giỏ thành một dòng; giỏ đã gộp theo (món, ghi chú) nên `uq_order_items_dish_note` không bao giờ vi phạm.

### 1.3 `order_status_history`

| Sự kiện | `from_status` | `to_status` | `actor_type` | `actor_id` | `note` |
|---|---|---|---|---|---|
| Tạo đơn | `NULL` | `PENDING_CONFIRMATION` | `CUSTOMER` | khách | `NULL` |
| Quán xác nhận | `PENDING_CONFIRMATION` | `CONFIRMED` | `MERCHANT` | chủ quán | `NULL` |
| Quán từ chối | `PENDING_CONFIRMATION` | `CANCELLED` | `MERCHANT` | chủ quán | lý do |
| Bắt đầu chuẩn bị | `CONFIRMED` | `PREPARING` | `MERCHANT` | chủ quán | `NULL` |
| Bắt đầu giao | `PREPARING` | `DELIVERING` | `MERCHANT` | chủ quán | `NULL` |
| Đã giao | `DELIVERING` | `COMPLETED` | `MERCHANT` | chủ quán | `NULL` |
| Khách hủy | `PENDING_CONFIRMATION` | `CANCELLED` | `CUSTOMER` | khách | lý do hoặc `NULL` |

`created_at` lấy từ `Clock`. Dòng thời gian trả theo `created_at, id` tăng dần.

### 1.4 `outbox_events`

Một dòng mỗi lần tạo đơn và mỗi bước có sự kiện (mục 2), `status = PENDING`, `retry_count = 0`, `sent_at = NULL`. Nội dung: [contracts/outbox-events.md](contracts/outbox-events.md).

### 1.5 Không dùng ở 008

`vouchers` (UC21, Could), `processed_events` (từ 010). Flyway vẫn tạo theo V1.

## 2. Máy trạng thái (FR-042)

```text
(tạo đơn COD) ──► PENDING_CONFIRMATION ──confirm──► CONFIRMED ──start-preparing──► PREPARING ──start-delivering──► DELIVERING ──complete──► COMPLETED
                         │
                         ├──reject (quán, lý do bắt buộc)──► CANCELLED [RESTAURANT_REJECTED]
                         └──cancel (khách)───────────────► CANCELLED [CUSTOMER_CANCELLED]
```

| Thao tác | Ai | Từ | Sang | Thời điểm ghi | Outbox |
|---|---|---|---|---|---|
| `confirm` | MERCHANT | PENDING_CONFIRMATION | CONFIRMED | `confirmed_at` | `OrderConfirmed` |
| `reject` | MERCHANT | PENDING_CONFIRMATION | CANCELLED | `cancelled_at` | `OrderCancelled` |
| `start-preparing` | MERCHANT | CONFIRMED | PREPARING | `preparing_at` | không (ĐM-03) |
| `start-delivering` | MERCHANT | PREPARING | DELIVERING | `delivering_at` | `OrderDelivering` |
| `complete` | MERCHANT | DELIVERING | COMPLETED | `completed_at` | `OrderCompleted` |
| `cancel` | CUSTOMER | PENDING_CONFIRMATION | CANCELLED | `cancelled_at` | `OrderCancelled` |

Mọi cặp (7 trạng thái × 6 thao tác) khác bảng trên → `409 INVALID_STATUS_TRANSITION`. `PENDING_PAYMENT` không xuất hiện ở 008 (COD). Không có lối ra từ `DELIVERING` ngoài `complete` (ĐM-01 không làm). Hạn xác nhận không chặn `confirm` (FR-046).

## 3. Migration mới: `database/order-service/V2__order_idempotency_and_merchant_index.sql`

```sql
-- 008 (research.md D87): khóa chống đặt trùng theo khách. NULL cho đơn không có khóa (Flash Sale ở 015).
ALTER TABLE orders ADD COLUMN idempotency_key VARCHAR(64);
CREATE UNIQUE INDEX uq_orders_customer_idempotency ON orders (customer_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
COMMENT ON COLUMN orders.idempotency_key IS 'Header Idempotency-Key của yêu cầu đặt hàng; mỗi khách một đơn mỗi khóa';

-- 008 (research.md D95): danh sách đơn của quán lọc theo merchant_id (FR-040)
CREATE INDEX idx_orders_merchant_status ON orders (merchant_id, status, created_at);
```

Lý do có V2: V1 không có chỗ lưu khóa chống trùng; ràng buộc duy nhất phải nằm cùng giao dịch tạo đơn mới bảo đảm SC-003 (D87). Chỉ mục thêm cho danh sách của quán (D95). **Không** sửa V1.

## 4. Giỏ hàng (Redis, không phải bảng)

| Khóa | Kiểu | Nội dung |
|---|---|---|
| `cart:{customerId}` | HASH, `EXPIRE 86400` sau mỗi lần ghi | `restaurant` → mã quán; `{dishId}|{ghi chú}` → số lượng (1–99) |
| `order:code-seq:{yyMMdd}` | STRING (số) | bộ đếm mã đơn trong ngày, hạn 48 giờ (D86) |

Quy tắc (FR-010–FR-018, D92): tối đa 30 trường dòng; trường `restaurant` có khi và chỉ khi có ít nhất một dòng; mọi lần ghi là một script Lua.

**Dòng giỏ (giá trị đọc ra):** `lineId` (Base64URL của `{dishId}|{ghi chú}`), `dishId`, `note` (có thể `null`), `quantity`.

## 5. Dữ liệu đọc từ restaurant-service (không lưu ngoài bản chụp)

Phản hồi `GET /internal/order-lookup` ([contracts/restaurant-internal-api.md](contracts/restaurant-internal-api.md)):

- **Món**: `id`, `restaurantId`, `name`, `price`, `approvalStatus` (`PENDING`/`APPROVED`/`REJECTED`/`REMOVED`), `deleted`, `available`, `hasImage`.
- **Quán**: `id`, `name`, `ownerId`, `approvalStatus` (`PENDING`/`APPROVED`/`REJECTED`), `operatingStatus` (`OPEN`/`PAUSED`), `deliveryFee`.

**Món bán được** = có trong phản hồi, `restaurantId` = quán của giỏ, `APPROVED`, `deleted = false`, `available = true`. **Quán nhận đơn** = có trong phản hồi, `APPROVED`, `OPEN`.
