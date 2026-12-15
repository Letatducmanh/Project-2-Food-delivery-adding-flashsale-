# Hợp đồng API của payment-service (011)

Đường ngoài: `/api/payment-service/...` qua Gateway (Gateway bỏ `/api/payment-service`). Đường trong các bảng dưới viết **phía service** (ví dụ `/payments/orders/61`). JSON UTF-8. Tiền: số nguyên đồng. Thời gian: ISO-8601 UTC có `Z`. Quyết định và lý do: [../research.md](../research.md) D149, D150, D158.

payment-service ở 011 có **ba** đường HTTP nghiệp vụ: hai đường của khách (mục 2, 3) và đường IPN công khai (mục 5). Không có đường quản trị, không có `/internal`.

## 1. Danh tính và lỗi

Gateway gắn `X-User-Id` (số nguyên dương) và `X-User-Roles`; payment-service không đọc JWT. `RoleInterceptor` của service:

| Đường (phía service) | Vai trò |
|---|---|
| `/payments`, `/payments/**` | `CUSTOMER` |
| `/vnpay/ipn` | không đòi (công khai, bảo vệ bằng chữ ký VNPay) |

Thiếu hoặc sai `X-User-Id` → `401 UNAUTHENTICATED`; sai vai trò → `403 FORBIDDEN` (thứ tự: 401 trước 403). Luật vai trò ở Gateway: `/api/payment-service/payments` và `/api/payment-service/payments/**` chỉ `CUSTOMER` (D158).

**Phong bì lỗi** giống `specs/008-order-service/contracts/common.md` mục 2: `code`, `message`, `timestamp`, `traceId`, và `details` ở các mã có ghi (đường IPN **không** dùng phong bì này, mục 5).

| HTTP | `code` | Khi nào | `details` |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | `orderId` không phải số nguyên dương | — |
| 401 | `UNAUTHENTICATED` | thiếu hoặc sai `X-User-Id` (chỉ khi gọi thẳng, không qua Gateway) | — |
| 403 | `FORBIDDEN` | sai vai trò | — |
| 404 | `PAYMENT_NOT_FOUND` | thanh toán của đơn thuộc **khách khác** (chưa có bản ghi thì **không** lỗi, xem `PREPARING`) | — |
| 404 | `NOT_FOUND` | đường không có | — |
| 405 | `METHOD_NOT_ALLOWED` | | — |
| 409 | `PAYMENT_NOT_ONLINE` | lấy liên kết cho đơn COD | — |
| 409 | `PAYMENT_NOT_PENDING` | `payments` không còn `PENDING` (đã `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`) | `currentStatus` |
| 409 | `PAYMENT_EXPIRED` | `now ≥ payment_deadline` (hoặc bản ghi `PENDING` không có hạn) | `paymentDeadline` |
| 503 | `PAYMENT_NOT_CONFIGURED` | chưa đặt `VNPAY_HASH_SECRET` (hoặc `VNPAY_TMN_CODE` khi dùng VNPay thật) | — |
| 415 | `VALIDATION_ERROR` | sai `Content-Type` (giữ mã HTTP 415) | — |
| 500 | `INTERNAL_ERROR` | lỗi không dự kiến, thông báo chung | — |

## 2. Lấy liên kết thanh toán

`POST /payments/orders/{orderId}/payment-link` (ngoài: `POST /api/payment-service/payments/orders/{orderId}/payment-link`). Không có thân yêu cầu. Mỗi lần thành công **tạo một giao dịch mới** (FR-121).

Quy tắc (theo thứ tự):

1. `orderId` sai → `400 VALIDATION_ERROR`.
2. Chưa có `payments` của `orderId` → **`200`**, `paymentStatus = PREPARING` (phản hồi giống hệt cho mọi mã đơn chưa có bản ghi; không ghi gì, không gọi service khác; FR-123):

```json
{ "orderId": 61, "paymentStatus": "PREPARING", "retryAfterSeconds": 2 }
```

   `retryAfterSeconds` từ cấu hình `app.payment.link.retry-after` (mặc định 2). Giới hạn tổng thời gian thử lại do giao diện (spec 012) quyết.

3. Có bản ghi mà `customer_id ≠ X-User-Id` → `404 PAYMENT_NOT_FOUND`.
4. `method = COD` → `409 PAYMENT_NOT_ONLINE`.
5. `status ≠ PENDING` → `409 PAYMENT_NOT_PENDING`, `details.currentStatus`.
6. `now ≥ payment_deadline` → `409 PAYMENT_EXPIRED`. Liên kết hết hạn đúng `payment_deadline` (không có ân hạn; ân hạn `G` chỉ áp cho việc hủy đơn ở order-service, FR-303).
7. Thiếu khóa cấu hình → `503 PAYMENT_NOT_CONFIGURED`.
8. Thành công → **`201`**:

```json
{
  "orderId": 61,
  "paymentStatus": "PENDING",
  "amount": 105000,
  "paymentUrl": "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_Amount=10500000&…&vnp_SecureHash=…",
  "expiresAt": "2026-12-09T08:10:00Z"
}
```

`paymentUrl` là liên kết đã ký HMAC-SHA512 (D148): `vnp_Amount` = `amount × 100`; `vnp_ExpireDate` = `payment_deadline`; ở chế độ Mock địa chỉ gốc là `app.payment.mock.pay-url`. Phản hồi **không** có `txnRef` (mã tham chiếu nằm trong `paymentUrl` vì VNPay cần, nhưng không có trường riêng). Không lưu hay ghi nhật ký `paymentUrl`.

## 3. Hỏi trạng thái thanh toán

`GET /payments/orders/{orderId}` (ngoài: `GET /api/payment-service/payments/orders/{orderId}`). Chỉ đọc (FR-125). Dùng cho trang kết quả sau khi quay về từ VNPay; **không** dùng bất kỳ tham số nào của trình duyệt (FR-136).

- Chưa có `payments` → `200`, cùng thân `PREPARING` như mục 2.
- Bản ghi của khách khác → `404 PAYMENT_NOT_FOUND`.
- Có bản ghi → `200`:

```json
{
  "orderId": 61,
  "orderCode": "DH2612090001",
  "method": "VNPAY",
  "amount": 105000,
  "paymentStatus": "PAID",
  "paymentDeadline": "2026-12-09T08:10:00Z",
  "paidAt": "2026-12-09T08:03:11Z",
  "refundedAt": null,
  "latestTransaction": {
    "status": "SUCCESS",
    "createdAt": "2026-12-09T08:02:40Z",
    "expiresAt": "2026-12-09T08:10:00Z",
    "completedAt": "2026-12-09T08:03:12Z"
  },
  "refund": null
}
```

| Trường | Ý nghĩa |
|---|---|
| `paymentStatus` | `PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED` (trạng thái `payments`); `PREPARING` chỉ trong thân "đang chuẩn bị" (không phải trạng thái lưu) |
| `method` | `COD` hoặc `VNPAY`; đơn COD có `latestTransaction = null`, `refund = null`, `paymentDeadline = null` |
| `latestTransaction` | giao dịch tạo gần nhất (`created_at` mới nhất) hoặc `null`; `status` ∈ `PENDING`, `SUCCESS`, `FAILED`; **không** có `txnRef`, chữ ký, ngân hàng hay mã VNPay |
| `refund` | lệnh hoàn gần nhất hoặc `null`: `{ "status": "PENDING" \| "SUCCESS" \| "FAILED", "reason": "…" }`; `FAILED` nghĩa là "tiền đã nhận, chưa hoàn" (người vận hành xử lý tay) |

## 4. Ghi chú chung của hai đường khách

- Không có `Idempotency-Key`: lấy liên kết hai lần tạo hai giao dịch (FR-121), đọc trạng thái an toàn lặp lại.
- Kích thước thân và giới hạn tốc độ do Gateway (route chung `payment-service`, `RequestSize 1MB`, `RequestRateLimiter` 10 yêu cầu/giây).
- Đơn của khách khác và "chưa có bản ghi" khác nhau ở chỗ có/không có `404`: khách chỉ biết sự tồn tại của thanh toán khi bản ghi đã tạo; chấp nhận theo FR-123 ("kiểm chủ đơn chỉ khi đã có bản ghi").

## 5. IPN của VNPay (công khai)

`GET /vnpay/ipn?vnp_...` (ngoài: `GET /api/payment-service/vnpay/ipn?...`). Không JWT, không vai trò. Chỉ chữ ký HMAC-SHA512 trong `vnp_SecureHash` bảo vệ (D148). Mọi lần gọi, kể cả thiếu tham số hay giả mạo, ghi đúng một dòng `vnpay_ipn_logs` (FR-131).

**Tham số nhận** (theo tài liệu VNPay, `research.md` D145): `vnp_TmnCode`, `vnp_Amount` (đã nhân 100), `vnp_BankCode`, `vnp_BankTranNo`, `vnp_CardType`, `vnp_PayDate`, `vnp_OrderInfo`, `vnp_TransactionNo`, `vnp_ResponseCode`, `vnp_TransactionStatus`, `vnp_TxnRef`, `vnp_SecureHash`. Bắt buộc để xử lý: `vnp_SecureHash`, `vnp_TxnRef`, `vnp_Amount`, `vnp_ResponseCode`, `vnp_TransactionStatus`; thiếu một trong số đó được coi như chữ ký sai (`97`).

**Phản hồi** luôn `200`, thân JSON (không dùng phong bì lỗi của mục 1, vì VNPay chỉ đọc `RspCode`):

```json
{ "RspCode": "00", "Message": "Confirm Success" }
```

| `RspCode` | `Message` | Khi nào | `vnpay_ipn_logs.result` | Đổi dữ liệu |
|---|---|---|---|---|
| `00` | `Confirm Success` | đã ghi nhận kết quả (thành công, thất bại, thành công đến muộn có hoàn tiền) | `PROCESSED` | có |
| `01` | `Order not found` | `vnp_TxnRef` không có | `NOT_FOUND` | không |
| `02` | `Order already confirmed` | giao dịch đã xử lý trước đó; hoặc giao dịch thành công thứ hai của thanh toán đã có giao dịch thành công (FR-219) | `DUPLICATE` | không |
| `04` | `invalid amount` | `vnp_Amount ÷ 100` khác số tiền giao dịch, hoặc không phải số | `INVALID_AMOUNT` | không |
| `97` | `Invalid signature` | thiếu hoặc sai chữ ký, thiếu tham số bắt buộc, chưa cấu hình khóa | `INVALID_SIGNATURE` | không |
| `99` | `Unknown error` | lỗi nội bộ; mọi thay đổi bị hủy (kể cả outbox) | `ERROR` | không |

**Điều kiện thành công:** `vnp_ResponseCode = 00` **và** `vnp_TransactionStatus = 00`; mọi tổ hợp khác là thất bại (D150, U6). **Cơ chế gọi lại của VNPay** (theo tài liệu): `00` và `02` dừng; `01`, `04`, `97`, `99` hoặc quá thời gian chờ thì VNPay gọi lại tối đa 10 lần cách nhau 5 phút.

**Giới hạn đã biết:** không có giới hạn tốc độ ở Gateway cho đường này (D158), nên người ngoài có thể làm đầy `vnpay_ipn_logs`; mỗi dòng bị chặn kích thước (D150).

## 6. Đường mà payment-service KHÔNG có ở 011

`/vnpay/return` (Return URL chỉ để hiển thị, trình duyệt về thẳng trang `/thanh-toan/ket-qua` của frontend, FR-136), API chạy lại hoàn tiền `FAILED`, API đối soát, mọi đường quản trị hay `/internal` (làm sau 011 theo `docs/cat-giam-pham-vi.md` mục 7.3).

## 7. Cập nhật sau 011 (củng cố việc 3): hai đường quản trị chạy lại hoàn tiền

> **Đã thay một phần mục 6 và câu mở đầu ("không có đường quản trị"):** từ củng cố sau 011 (việc 3), payment-service có thêm hai đường **chỉ ADMIN** dưới `/admin/refunds`. Nội dung cũ của mục 6 giữ nguyên để đối chiếu. Đường IPN công khai (mục 5) và hai đường của khách (mục 2, 3) không đổi.

Vai trò: `RoleInterceptor` đòi `ADMIN` cho `/admin` và `/admin/**` (phía service); Gateway: `/api/payment-service/admin` và `/api/payment-service/admin/**` chỉ `ADMIN` (xem [contract-deltas.md](contract-deltas.md) mục 6). Thứ tự lỗi như mục 1: `401` trước `403`.

### 7.1 `GET /admin/refunds` — danh sách lệnh hoàn

Ngoài: `GET /api/payment-service/admin/refunds?status=FAILED&page=0&size=20`.

| Tham số | Mặc định | Ghi chú |
|---|---|---|
| `status` | `FAILED` | `PENDING`, `SUCCESS` hoặc `FAILED` (đúng chữ hoa); giá trị khác (kể cả chữ thường, rỗng) → `400 VALIDATION_ERROR` |
| `page` | `0` | từ 0; âm → `400 VALIDATION_ERROR` |
| `size` | `20` | từ 1 đến 100; ngoài khoảng → `400 VALIDATION_ERROR` |

Thứ tự: cũ nhất trước (`requested_at` tăng, rồi `refundId`). Phản hồi có cùng dạng trang với restaurant-service (`PageResponse`): `{ "content": [...], "page", "size", "totalElements", "totalPages" }`. Khác restaurant-service: `400` ở đây dùng phong bì lỗi của payment-service (không có mảng `errors` theo trường).

Mỗi phần tử của `content`:

```json
{
  "refundId": 14,
  "paymentId": 31,
  "orderId": 88,
  "orderCode": "DH2612090001",
  "customerId": 5,
  "amount": 105000,
  "reason": "RESTAURANT_REJECTED",
  "status": "FAILED",
  "retryCount": 5,
  "lastError": "vnp_ResponseCode 99",
  "vnpResponseCode": "99",
  "requestedAt": "2026-12-09T08:05:00Z",
  "completedAt": null
}
```

Đúng 13 trường này. **Không** trả `vnp_request_id`, khóa, chữ ký hay liên kết thanh toán.

### 7.2 `POST /admin/refunds/{refundId}/retry` — chạy lại lệnh `FAILED`

Ngoài: `POST /api/payment-service/admin/refunds/{refundId}/retry`. Không có thân yêu cầu. "Chạy lại" nghĩa là đúng **một** lần gọi cổng thanh toán.

| HTTP | `code` | Khi nào | `details` |
|---|---|---|---|
| 200 | — | đã gọi cổng một lần; thân là lệnh sau lần gọi (cùng dạng phần tử ở 7.1). Cổng chấp nhận → `status = SUCCESS`, thanh toán `REFUNDED`, phát `PaymentRefunded`. Cổng từ chối hoặc lỗi → vẫn `200`, `status = FAILED`, `lastError` mới, thanh toán vẫn `PAID`, không có sự kiện | — |
| 400 | `VALIDATION_ERROR` | `refundId` không phải số nguyên dương | — |
| 401 | `UNAUTHENTICATED` | thiếu hoặc sai `X-User-Id` (khi gọi thẳng) | — |
| 403 | `FORBIDDEN` | không phải `ADMIN` | — |
| 404 | `REFUND_NOT_FOUND` | không có lệnh hoàn mã đó | — |
| 409 | `REFUND_NOT_FAILED` | lệnh không ở `FAILED` (`PENDING` hoặc `SUCCESS`, kể cả bên khác vừa mở hoặc vừa hoàn xong); không gọi cổng | `currentStatus` |

Cách chạy (D153 giữ nguyên, không thêm migration):

1. Một câu `UPDATE refunds SET status = 'PENDING', retry_count = max-attempts − 1 WHERE id = ? AND status = 'FAILED'` (tự commit). Không đặt `retry_count = 0` (lịch tuyệt đối `requested_at + retry_count × T` đã quá hạn, bộ quét sẽ gọi cổng liên tiếp) và không ghi đè `requested_at`.
2. Gọi `RefundService.execute(refundId)` (giao dịch riêng). Lần gọi này là lần thứ `max-attempts`: thành công → `SUCCESS` với `retry_count = max-attempts`; từ chối → lệnh tự quay về `FAILED`.
3. Bộ quét có thể lấy lệnh vừa mở trước bước 2: `FOR UPDATE SKIP LOCKED` bảo đảm chỉ một bên gọi cổng; bên còn lại không làm gì. Hai lần chạy lại đồng thời: chỉ một bên thắng câu `UPDATE` (bên kia nhận `409`).
4. Giữ **nguyên** `vnp_RequestId` của lệnh (như các lần tự thử lại). Việc VNPay thật có coi lần gọi lại với cùng `vnp_RequestId` là lặp hay thử lại hợp lệ là điểm U5 của T126, **chưa xác nhận**.

Nhật ký: mức `INFO`, ghi `X-User-Id` của Admin, mã lệnh, mã đơn và trạng thái sau cùng; không ghi bí mật.

Mã lỗi mới (cùng kiểu `ErrorCode` của payment-service): `REFUND_NOT_FOUND` (404), `REFUND_NOT_FAILED` (409).
