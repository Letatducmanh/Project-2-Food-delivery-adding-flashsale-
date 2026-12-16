# Hợp đồng bổ sung – payment-service (012)

Chỉ **thêm**. Mọi đường, trường, mã lỗi của 011 (`specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md`) giữ nguyên. Đường ngoài đi qua Gateway: `/api/payment-service/...` (Gateway bỏ hai đoạn đầu). Tiền là số nguyên đồng. Giờ là ISO-8601 UTC.

## 1. `GET /payments/orders/{orderId}` – thêm `paymentRemainingSeconds`

Quyền: `CUSTOMER`, chủ đơn (như 011). Không đổi: mã trạng thái, thứ tự và tên các trường cũ, thân `PREPARING`.

**Trường mới** (đặt ngay sau `paymentDeadline`):

| Trường | Kiểu | Quy tắc |
|---|---|---|
| `paymentRemainingSeconds` | số nguyên ≥ 0, hoặc `null` | Khi `method = VNPAY` **và** `paymentStatus = PENDING` **và** `paymentDeadline ≠ null`: `max(0, Duration.between(now, paymentDeadline).getSeconds())`, `now` là giờ máy chủ (bean `Clock`), phần thập phân giây bị cắt (floor), giống `confirmRemainingSeconds` của 008. Mọi trường hợp khác: `null` |

Bảng giá trị:

| Điều kiện | Giá trị |
|---|---|
| VNPAY, `PENDING`, còn 600 giây | `600` |
| VNPAY, `PENDING`, còn 599,9 giây | `599` |
| VNPAY, `PENDING`, đúng hạn hoặc quá hạn | `0` |
| VNPAY, `PAID` / `FAILED` / `CANCELLED` / `REFUNDED` | `null` |
| COD (mọi trạng thái) | `null` |
| thân `PREPARING` | không có trường |

Ví dụ (rút gọn):

```json
{
  "orderId": 1042,
  "orderCode": "DD-20261216-0042",
  "method": "VNPAY",
  "amount": 128000,
  "paymentStatus": "PENDING",
  "paymentDeadline": "2026-12-16T09:40:00Z",
  "paymentRemainingSeconds": 540,
  "paidAt": null,
  "refundedAt": null,
  "latestTransaction": { "status": "PENDING" },
  "refund": null
}
```

Tương thích: client cũ bỏ qua trường lạ; không cần phiên bản mới. Giá trị chính xác đến lúc phản hồi; giao diện neo vào đồng hồ đơn điệu và hỏi lại (D166).

## 2. `POST /payments/orders/{orderId}/mock-result` – chỉ khi `PAYMENT_PROVIDER=mock`

Quyền: `CUSTOMER`, chủ đơn. Gateway: luật `/api/payment-service/payments/**` → CUSTOMER sẵn có phủ đường này (không đổi Gateway). Không cần `Idempotency-Key`: gọi lần hai gặp `409 PAYMENT_NOT_PENDING`.

**Yêu cầu**: `Content-Type: application/json`

```json
{ "outcome": "SUCCESS" }
```

| Trường | Kiểu | Quy tắc |
|---|---|---|
| `outcome` | chuỗi | bắt buộc; `"SUCCESS"` hoặc `"FAILED"`; giá trị khác hoặc thiếu → `400 VALIDATION_ERROR` |

**Phản hồi** `200`:

```json
{ "orderId": 1042, "outcome": "SUCCESS", "ipnRspCode": "00" }
```

| Trường | Ghi |
|---|---|
| `orderId` | số nguyên |
| `outcome` | lặp lại giá trị đã nhận |
| `ipnRspCode` | `"00"` (xử lý xong lần này) hoặc `"02"` (giao dịch đã được xử lý trước đó); mã khác → lỗi 500 |

**Hành vi** (D161, D164): chọn giao dịch `PENDING` mới nhất của đơn; dựng tham số IPN (`vnp_TmnCode=MOCK0001`, `vnp_TxnRef`, `vnp_Amount = amount × 100`, `vnp_ResponseCode`/`vnp_TransactionStatus` = `00`/`00` cho `SUCCESS`, `24`/`02` cho `FAILED`, …); ký bằng `VNPAY_HASH_SECRET`; gọi `VnpayIpnService.process` **trong cùng tiến trình**. Hệ quả giống IPN thật: một dòng `vnpay_ipn_logs`; `payments` chuyển `PAID`/`FAILED`; outbox `PaymentCompleted`/`PaymentFailed`; nếu đơn đã hủy mà `SUCCESS` tới muộn thì `PAID` + lệnh hoàn `LATE_PAYMENT`, không `PaymentCompleted` (011).

**Lỗi** (tái dùng mã 011, không thêm `ErrorCode`):

| HTTP | Mã | Khi nào | `details` |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | `orderId` không phải số nguyên dương; thân thiếu/không phải JSON; `outcome` sai | |
| 401 | `UNAUTHENTICATED` | thiếu hoặc sai `X-User-Id` | |
| 403 | `FORBIDDEN` | không có vai trò `CUSTOMER` | |
| 404 | `PAYMENT_NOT_FOUND` | chưa có bản ghi thanh toán; hoặc của khách khác | |
| 404 | `NOT_FOUND` | **`PAYMENT_PROVIDER=vnpay`**: đường không tồn tại | |
| 409 | `PAYMENT_NOT_ONLINE` | phương thức COD | |
| 409 | `PAYMENT_NOT_PENDING` | không có giao dịch `PENDING` (chưa lấy liên kết, hoặc đã hoàn tất) | `currentStatus` |
| 409 | `PAYMENT_EXPIRED` | giao dịch `PENDING` mới nhất đã quá `expires_at` | `paymentDeadline` |
| 415 | `VALIDATION_ERROR` | sai `Content-Type` (mã lỗi giữ `VALIDATION_ERROR`, mã HTTP 415, như `payment-link` của 011) | |
| 500 | `INTERNAL_ERROR` | IPN trả mã khác `00`/`02` (không xảy ra khi cấu hình đúng) | |
| 503 | `PAYMENT_NOT_CONFIGURED` | chưa đặt `VNPAY_HASH_SECRET` | |

**Bảo mật**: khóa ký không bao giờ có trong phản hồi, nhật ký hay thông báo lỗi; phản hồi không chứa `paymentUrl` hay `vnp_*`. Đường không nhận mã giao dịch hay tham số `vnp_*` từ client.

**Chỉ tồn tại ở chế độ `mock`**: `@ConditionalOnMockPayment` (D162). Ở chế độ `vnpay`, `MockPaymentController` và `MockPaymentService` không được tạo; `POST` trả `404 NOT_FOUND`.

## 3. Cấu hình

| Biến | Tác dụng | Mặc định |
|---|---|---|
| `PAYMENT_MOCK_PAY_URL` | địa chỉ gốc của liên kết thanh toán Mock (`app.payment.mock.pay-url`) | ở `application.yml`: `https://mock.vnpay.invalid/paymentv2/vpcpay.html` (**không đổi**, hai test của 011 khẳng định); ở `docker-compose.yml`: `http://localhost:5173/thanh-toan/cong-gia-lap` (D185) |

Chạy bằng container thì demo trình duyệt không cần đặt biến. Chạy payment-service từ IDE thì phải đặt `PAYMENT_MOCK_PAY_URL=http://localhost:5173/thanh-toan/cong-gia-lap`, nếu không liên kết trỏ về `.invalid` và trình duyệt không mở được.

## 4. Không đổi

`POST /payments/orders/{orderId}/payment-link`, `PaymentLinkResponse`, `PaymentPreparingResponse`, IPN `/vnpay/ipn`, `/admin/**`, Gateway (route, rate limit, luật vai trò, CORS), order-service, mọi migration Flyway.
