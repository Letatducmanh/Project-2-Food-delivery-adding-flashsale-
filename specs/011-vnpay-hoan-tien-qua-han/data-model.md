# Data Model: 011-vnpay-hoan-tien-qua-han

Nguồn chuẩn của cấu trúc bảng là `database/<service>/V*.sql` (Hiến chương IV). Tệp này chỉ ghi **phần 011 thêm hoặc dùng lần đầu**. Quyết định và lý do: [research.md](research.md) D145–D160.

## 1. Tóm tắt thay đổi schema

| Database | Migration | Nội dung |
|---|---|---|
| `payment_db` | **`V2__vnpay_late_refund_reason_and_payment_deadline.sql`** (mới; kiểm ngày 2026-12-09: `database/payment-service/` chỉ có `V1`) | giá trị lý do hoàn `LATE_PAYMENT`; cột `payments.payment_deadline` |
| `payment_db` | **`V3__refunds_payment_id_index.sql`** (mới, thêm ngày 2026-12-15 sau `EXPLAIN` của T124; mục 6) | chỉ mục `idx_refunds_payment (payment_id)` |
| `order_db` | **không có** (hiện `V1`, `V2`; số kế tiếp sẽ là `V3` nhưng không cần) | mọi cột và chỉ mục dùng cho 011 đã có từ `V1` (mục 7) |

Không sửa `V1` nào, không sửa `V2` của `order-service`. Hibernate `ddl-auto=validate` giữ nguyên; entity `Payment` thêm trường `paymentDeadline`; các bảng `payment_transactions`, `refunds`, `vnpay_ipn_logs`, `outbox_events` truy cập bằng JDBC (`JdbcTemplate`) như bộ phát outbox, không thêm entity (tránh thêm ràng buộc `validate` cho bảng chỉ có câu SQL điều kiện).

## 2. `V2__vnpay_late_refund_reason_and_payment_deadline.sql` (payment-service)

```sql
-- =====================================================================
-- payment_db  ·  payment-service  ·  V2__vnpay_late_refund_reason_and_payment_deadline.sql
-- Tính năng 011 (VNPay, hoàn tiền, đơn quá hạn). Không sửa V1.
-- =====================================================================

-- 1) Lý do hoàn mới: tiền về muộn so với việc đơn đã hủy hoặc thất bại (FR-217)
ALTER TABLE refunds DROP CONSTRAINT ck_refunds_reason;
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_reason
    CHECK (reason IN ('CUSTOMER_CANCELLED', 'RESTAURANT_REJECTED', 'CONFIRMATION_TIMEOUT', 'LATE_PAYMENT'));

COMMENT ON COLUMN refunds.reason IS
    'CUSTOMER_CANCELLED, RESTAURANT_REJECTED, CONFIRMATION_TIMEOUT (theo lý do của OrderCancelled khi payments đã PAID); '
    'LATE_PAYMENT: IPN thành công đến khi payments đã CANCELLED/FAILED, hoặc OrderCancelled lý do PAYMENT_TIMEOUT/PAYMENT_FAILED khi payments đã PAID';

-- 2) Hạn thanh toán của đơn, chép từ OrderCreated.paymentDeadline (FR-121, FR-122). NULL với đơn COD và với bản ghi CANCELLED
--    tạo từ OrderCancelled đến trước OrderCreated (FR-153)
ALTER TABLE payments ADD COLUMN payment_deadline TIMESTAMPTZ;

COMMENT ON COLUMN payments.payment_deadline IS
    'Hạn thanh toán VNPay của đơn (bản sao orders.payment_deadline từ OrderCreated); liên kết hết hạn đúng thời điểm này; NULL với COD';
```

Kiểm tính an toàn khi áp lên dữ liệu 010: cột mới cho phép `NULL`; ràng buộc `ck_refunds_reason` chỉ nới rộng (bảng `refunds` chưa có dòng nào từ 010, vì 010 không ghi `refunds`).

**Đổi test 010 (yêu cầu bắt buộc 5):** `SchemaMigrationTest` — `flywayAppliedExactlyV1Successfully` thành "đúng `V1`, `V2`, đều thành công, theo thứ tự"; `migrationFileIsOnTheClasspath` kiểm cả `V2`; thêm test `V2`.

## 3. `payments`

Cột dùng ở 011 (ngoài các cột 010 đã dùng): `method = 'VNPAY'`, `payment_deadline`, `paid_at`, `refunded_at`.

**Máy trạng thái của `payments` VNPAY** (mọi bước là `UPDATE ... WHERE id = ? AND status = :cũ AND version = :version`, FR-152; mọi bước dưới khóa dòng `payments` khi đi qua `PaymentResultService.apply` hoặc `RefundService`, D151):

| Từ | Sự kiện | Đến | Ghi cột | Điều kiện đủ để vi phạm CHECK |
|---|---|---|---|---|
| (chưa có) | `OrderCreated` | `PENDING` | `amount`, `payment_deadline`, `customer_id`, `order_code` | — |
| (chưa có) | `OrderCancelled` đến trước `OrderCreated` | `CANCELLED` | như trên, không hạn | — |
| `PENDING` | IPN thành công | `PAID` | `paid_at` = `vnp_PayDate` hoặc giờ nhận | `ck_payments_paid` cần `paid_at` |
| `PENDING` | IPN thất bại | `FAILED` | — | — |
| `PENDING` | `OrderCancelled` | `CANCELLED` | — | — |
| `CANCELLED` hoặc `FAILED` | IPN thành công đầu tiên (tiền về muộn) | `PAID` | `paid_at` = `vnp_PayDate` hoặc giờ nhận | `ck_payments_paid` |
| `PAID` | lệnh hoàn thành công | `REFUNDED` | `refunded_at = now` | `ck_payments_refunded`: `REFUNDED` ⇔ `refunded_at` có giá trị; `ck_payments_paid`: `paid_at` đã có |
| `PAID` | lệnh hoàn `FAILED` | `PAID` (giữ) | — | "tiền đã nhận, chưa hoàn" |

`ck_payments_cod_refund` (`method = 'VNPAY' OR status <> 'REFUNDED'`) đã bảo vệ: COD không bao giờ `REFUNDED` (FR-218). Không có đường `CANCELLED`/`FAILED` → `REFUNDED` trực tiếp (FR-214).

**Entity `Payment`:** thêm `@Column(name = "payment_deadline") private Instant paymentDeadline;` (chỉ đọc). Hai câu SQL của `PaymentRepository` mở rộng: `insertIfAbsent` thêm tham số `paymentDeadline` (COD truyền `null`; chữ ký cũ giữ qua lớp bao để test 010 không đổi), `changeStatus` thêm biến thể đặt `refunded_at`.

## 4. `payment_transactions`

Mỗi lần khách lấy liên kết một dòng. Vòng đời:

| Trạng thái | Đặt khi | Cột được ghi |
|---|---|---|
| `PENDING` | `PaymentLinkService.createLink` | `txn_ref` (D149), `amount` (= `payments.amount`, đồng), `client_ip`, `expires_at` (= `payments.payment_deadline`), `created_at` (cắt về giây) |
| `SUCCESS` | `PaymentResultService.apply`, IPN thành công | `vnp_transaction_no` (`vnp_TransactionNo`), `bank_code` (`vnp_BankCode`), `vnp_response_code`, `vnp_transaction_status`, `vnp_pay_date` (`vnp_PayDate` GMT+7 → UTC, hoặc giờ nhận), `completed_at` (giờ nhận IPN) |
| `FAILED` | `PaymentResultService.apply`, IPN thất bại | như trên (mã phản hồi, ngân hàng, mã giao dịch nếu có), `completed_at` |

- `uq_payment_transactions_success` (chỉ một `SUCCESS` mỗi thanh toán) là chốt cuối; kiểm trước bằng `EXISTS` dưới khóa dòng `payments` để không bao giờ để PostgreSQL phát lỗi trùng khóa (làm hỏng giao dịch, D151).
- Giao dịch thứ hai thành công của cùng thanh toán **giữ `PENDING`** tới hết hạn (FR-219): không có trạng thái mới.
- `vnp_transaction_no VARCHAR(20)` chứa được `vnp_TransactionNo` (Numeric tối đa 15). `vnp_pay_date` là `TIMESTAMPTZ`: đổi từ `yyyyMMddHHmmss` GMT+7 bằng `ZoneId.of("Asia/Ho_Chi_Minh")`.
- Không thêm cột: `vnp_TransactionDate` của hoàn tiền và truy vấn dựng lại từ `created_at` (đã cắt về giây, D149); `vnp_TransactionNo` của hoàn tiền lấy từ `vnp_transaction_no`.
- `client_ip` tối đa 45 ký tự, không `NULL` (D149 có giá trị thay thế).

## 5. `vnpay_ipn_logs`

Mỗi lần gọi IPN đúng một dòng (FR-131). Ánh xạ:

| Cột | Giá trị |
|---|---|
| `txn_ref` | `vnp_TxnRef` nhận được, cắt 50 ký tự; `NULL` nếu thiếu |
| `query_params` (JSONB) | chỉ tham số `vnp_*`, tối đa 30 tham số, mỗi giá trị cắt 200 ký tự, **`vnp_TmnCode` thay bằng `"***"`** (FR-111) |
| `signature_valid` | kết quả kiểm chữ ký |
| `result` | một trong sáu giá trị của `ck_vnpay_ipn_logs_result` (D150); giao dịch thứ hai thành công (FR-219) ghi `DUPLICATE` |
| `rsp_code` | `00`, `01`, `02`, `04`, `97`, `99` (đủ chỗ trong `VARCHAR(2)`) |
| `received_at` | giờ nhận |

Dòng `PROCESSED`/`DUPLICATE`/`INVALID_AMOUNT`/`NOT_FOUND` ghi **cùng giao dịch** với thay đổi (nếu có); `INVALID_SIGNATURE` ghi riêng; `ERROR` ghi bằng giao dịch riêng sau khi giao dịch chính rollback.

## 6. `refunds`

| Trạng thái | Đặt khi | Cột |
|---|---|---|
| `PENDING` | `RefundService.requestRefund` | `payment_id`, `amount` (= `payments.amount`, hoàn toàn bộ), `reason` (4 giá trị), `vnp_request_id` (32 hex, dùng lại mọi lần thử), `retry_count = 0`, `requested_at` |
| `PENDING` (sau lần gọi lỗi) | `RefundService` lõi | `retry_count + 1`, `last_error` (≤ 500), `vnp_response_code` nếu có |
| `SUCCESS` | `RefundService` lõi | `vnp_response_code = 00`, `vnp_transaction_no`, `completed_at`; **cùng giao dịch**: `payments` → `REFUNDED`, outbox `PaymentRefunded` |
| `FAILED` | `retry_count` đạt `N` | giữ `last_error`; `completed_at` để trống; `payments` giữ `PAID` |

- `retry_count` là **số lần đã gọi Adapter, tính cả lần đầu**; `FAILED` ngay khi đạt `N` (D153). `SMALLINT` chứa được mọi `N` hợp lệ.
- `uq_refunds_active` (một lệnh `PENDING` hoặc `SUCCESS` mỗi thanh toán) và `uq_refunds_request_id` giữ nguyên. Quy tắc phụ ở mã (không ở schema): **không tạo lệnh mới nếu thanh toán từng có lệnh nào**, kể cả `FAILED` (D153).
- `fk_refunds_payment` không `ON DELETE CASCADE`: mã dọn dữ liệu và test phải xóa `refunds` trước `payments`.
- Chọn lệnh tới hạn của bộ quét: `status = 'PENDING' AND requested_at + retry_count × T <= :now ORDER BY requested_at LIMIT :batch` dùng chỉ mục một phần `idx_refunds_retry (requested_at) WHERE status = 'PENDING'`.

**Chỉ mục của `refunds`:**

| Chỉ mục | Cột | Từ | Dùng cho |
|---|---|---|---|
| `uq_refunds_request_id` | `vnp_request_id` (duy nhất) | `V1` | mã yêu cầu hoàn |
| `uq_refunds_active` | `payment_id` (duy nhất, `WHERE status IN ('PENDING','SUCCESS')`) | `V1` | chặn lệnh hoàn thứ hai |
| `idx_refunds_retry` | `requested_at` (`WHERE status = 'PENDING'`) | `V1` | bộ quét lệnh tới hạn |
| `idx_refunds_payment` | `payment_id` (mọi trạng thái) | `V3` | lệnh hoàn mới nhất của thanh toán; "đã từng có lệnh hoàn chưa" |

`V3` chỉ có `CREATE INDEX idx_refunds_payment ON refunds (payment_id)` và chú thích: hai truy vấn cuối bảng không lọc `status` nên không dùng được chỉ mục một phần.

## 7. `outbox_events` của payment-service (topic `payment-events`)

Cấu trúc `V1` giữ nguyên. Mỗi sự kiện một dòng: `id` = `eventId`, `aggregate_type = 'Payment'`, `aggregate_id` = `orderId` dạng chuỗi (khóa Kafka), `event_type` ∈ {`PaymentCompleted`, `PaymentFailed`, `PaymentRefunded`}, `topic = 'payment-events'`, `payload` JSON theo [contracts/payment-events.md](contracts/payment-events.md), `status = 'PENDING'`. Ghi trong cùng giao dịch với thay đổi trạng thái (FR-142). Bộ phát xử lý như 010 (`PENDING` → `SENT`/`FAILED`, `retry_count`, `last_error`).

| Thay đổi trạng thái | Sự kiện |
|---|---|
| `payments` `PENDING` → `PAID` | `PaymentCompleted` |
| `payments` `PENDING` → `FAILED` | `PaymentFailed` |
| `payments` `PAID` → `REFUNDED` | `PaymentRefunded` |
| `CANCELLED`/`FAILED` → `PAID` (tiền về muộn) | **không** (FR-212); sau đó `PaymentRefunded` khi hoàn xong |
| mọi thay đổi khác | không |

`processed_events` của `payment_db` (nhận `order-events`) không đổi.

## 8. `order_db` (không có migration)

| Bảng, cột | Dùng ở 011 |
|---|---|
| `orders.status` | thêm vòng đời `PENDING_PAYMENT` (đã có trong `ck_orders_status`); máy trạng thái ở [research.md](research.md) D156 |
| `orders.payment_status` | `UNPAID` (đơn VNPAY mới và khi hủy trước khi trả), `PAID` (VNPAY: `PaymentCompleted`; **COD: khi `COMPLETED`**, FR-102), `REFUNDED` (`PaymentRefunded`, không đổi `status`) |
| `orders.paid_at` | `PaymentCompleted`: `paidAt` của sự kiện; COD `COMPLETED`: giờ hoàn tất |
| `orders.payment_deadline` | đơn VNPAY: `created_at + X` (`app.order.payment-timeout`); đơn COD: `NULL` (`ck_orders_cod_no_prepay`) |
| `orders.confirm_deadline` | đơn COD: như 008 (lúc tạo + Y); đơn VNPAY: `NULL` khi `PENDING_PAYMENT`, đặt `now + Y` lúc `PaymentCompleted` |
| `orders.cancel_reason` | thêm giá trị dùng thật: `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT` (đã có trong `ck_orders_cancel_reason`) |
| `orders.version` | tăng ở mọi `UPDATE` trạng thái (kể cả `PaymentRefunded`) |
| `order_status_history` | mốc `SYSTEM` (`actor_type = 'SYSTEM'`, `actor_id = NULL`): `PENDING_PAYMENT → PENDING_CONFIRMATION` (ghi chú "Đã thanh toán VNPay"), các lần hủy hệ thống; mốc đầu của đơn VNPAY là `null → PENDING_PAYMENT`; khách hủy từ `PENDING_PAYMENT` mốc `CUSTOMER` |
| `outbox_events` (order-events) | `OrderCreated` có `paymentDeadline` (đơn VNPAY); `OrderCancelled` do hủy hệ thống; `OrderCompleted` COD có `paymentStatus = PAID` |
| `processed_events` | **dùng lần đầu** (đã có từ `V1`, ghi chú bảng nói "payment-events và flashsale-events") |
| Chỉ mục | `idx_orders_payment_deadline (payment_deadline) WHERE status = 'PENDING_PAYMENT'` và `idx_orders_confirm_deadline (confirm_deadline) WHERE status = 'PENDING_CONFIRMATION'` phục vụ bộ lập lịch (D157); `idx_orders_merchant_status` phục vụ danh sách của quán (đã lọc `PENDING_CONFIRMATION`) |

## 9. Kiểm tra truy vấn mới (làm ở bước verify, như D144 của 010)

| Truy vấn | Chỉ mục | Kiểm |
|---|---|---|
| tìm giao dịch theo `txn_ref` (IPN) | `uq_payment_transactions_txn_ref` | khớp chỉ mục duy nhất |
| `payments` theo `order_id` | `uq_payments_order` | khớp chỉ mục duy nhất |
| giao dịch gần nhất của thanh toán | `idx_payment_transactions_payment (payment_id, created_at DESC)` | `LIMIT 1` |
| `EXISTS` giao dịch `SUCCESS` của thanh toán | `uq_payment_transactions_success` (một phần) hoặc `idx_payment_transactions_payment` | `EXPLAIN` |
| lệnh hoàn tới hạn | `idx_refunds_retry` | `EXPLAIN` |
| lệnh hoàn mới nhất của thanh toán (`PaymentQueryService`) | `idx_refunds_payment` | `EXPLAIN` |
| thanh toán đã từng có lệnh hoàn (`RefundStore.insertIfNoneEver`) | `idx_refunds_payment` | `EXPLAIN` |
| đơn quá hạn thanh toán/xác nhận | hai chỉ mục một phần ở mục 8 | `EXPLAIN` trên dữ liệu thử đủ lớn; nếu quét tuần tự thì ghi nhận (không thêm `V3` mà chưa có số đo) |

## 10. Bất biến cần giữ (cơ sở của các test và đột biến)

1. Mỗi thanh toán có tối đa một giao dịch `SUCCESS`, tối đa một lệnh hoàn `PENDING`/`SUCCESS`, và (theo mã) tối đa một lệnh hoàn từng được tạo.
2. `payments.status = 'PAID'` ⇒ có đúng một giao dịch `SUCCESS` của thanh toán đó.
3. `payments.status = 'REFUNDED'` ⇔ có lệnh hoàn `SUCCESS` và `refunded_at` có giá trị.
4. `refunds.amount = payments.amount`.
5. Đơn COD: không có `payment_transactions`, không có `refunds`, không có sự kiện `payment-events`.
6. Mỗi lần gọi IPN đúng một dòng `vnpay_ipn_logs`.
7. Mỗi `PaymentCompleted` ứng với đúng một lần `payments` đi `PENDING → PAID`; mỗi `PaymentRefunded` ứng với đúng một lệnh `SUCCESS`.
8. Mỗi đơn `CANCELLED` có đúng một dòng `OrderCancelled` trong `outbox_events` của order-service.
