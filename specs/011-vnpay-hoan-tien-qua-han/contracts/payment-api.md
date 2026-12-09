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
