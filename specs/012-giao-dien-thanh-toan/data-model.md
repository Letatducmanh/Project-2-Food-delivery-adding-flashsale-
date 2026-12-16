# Mô hình dữ liệu – 012 giao diện thanh toán VNPay

**Backend**: không bảng mới, không cột mới, không migration (D183). Chỉ **một trường dẫn xuất** trong phản hồi JSON (`paymentRemainingSeconds`, tính lúc đọc, không lưu) và một truy vấn đọc mới trên bảng có sẵn `payment_transactions`.

**Frontend**: các kiểu và trạng thái mới dưới đây. Tất cả nằm trong `frontend/src/features/payments/` trừ khi ghi khác. Tiền luôn là số nguyên đồng lấy từ server, không tính ở giao diện.

## 1. Kiểu phản hồi của payment-service (`features/payments/api/types.ts`)

| Kiểu | Trường | Ghi chú |
|---|---|---|
| `PaymentMethod` | `"COD" \| "VNPAY"` | dùng lại kiểu của orders |
| `PaymentStatus` | `"PENDING" \| "PAID" \| "FAILED" \| "CANCELLED" \| "REFUNDED"` | khớp CHECK của `payments.status` (011) |
| `PaymentStatusView` (`GET /payments/orders/{id}` khi có bản ghi) | `orderId`, `orderCode`, `method`, `amount` (số nguyên), `paymentStatus`, `paymentDeadline` (ISO hoặc null), **`paymentRemainingSeconds` (số nguyên ≥ 0 hoặc null)**, `paidAt`, `refundedAt`, `latestTransaction`, `refund` | trường in đậm là mới (D166) |
| `PaymentPreparingView` (cùng đường, chưa có bản ghi) | `paymentStatus: "PREPARING"`, `orderId`, `retryAfterSeconds` | không có `paymentRemainingSeconds` |
| `PaymentResponse` | hợp `PaymentStatusView \| PaymentPreparingView`, phân biệt theo `paymentStatus` | `isPreparing(r)` là hàm kiểm kiểu |
| `PaymentLinkIssued` (`POST .../payment-link`, 201) | `orderId`, `paymentUrl`, `expiresAt`, … | **chỉ** `useStartPayment` đọc; không vào bộ nhớ đệm (D170) |
| `PaymentLinkPreparing` (200) | `paymentStatus: "PREPARING"`, `retryAfterSeconds` | |
| `LatestTransaction` | `status`, `createdAt`, `expiresAt`, `completedAt` (theo `PaymentStatusResponse.LatestTransaction` của 011) | không có `responseCode`, `txnRef` |
| `RefundSummary` | `status: "PENDING" \| "SUCCESS" \| "FAILED"`, `reason: "CUSTOMER_CANCELLED" \| "RESTAURANT_REJECTED" \| "CONFIRMATION_TIMEOUT" \| "LATE_PAYMENT"` (theo `RefundService.Reason` của 011); số tiền hoàn lấy từ `payment.amount` (record không có `amount`, `createdAt`) | `reason` lạ → hiển thị trung tính |
| `MockOutcome` | `"SUCCESS" \| "FAILED"` | |
| `MockResultResponse` (`POST .../mock-result`, 200) | `orderId`, `outcome`, `ipnRspCode: "00" \| "02"` | |

Tên trường chính xác theo [contracts/payment-api-delta.md](contracts/payment-api-delta.md) và hợp đồng 011; khi lệch, hợp đồng thắng.

## 2. Mã đơn chờ kết quả (`pendingOrder.ts`)

| Mục | Giá trị |
|---|---|
| Nơi lưu | `sessionStorage`, khóa `giaodoan.payment.pendingOrder.v1` |
| Nội dung | chuỗi số thập phân, khớp `/^[1-9]\d{0,15}$/`; **không** có gì khác |
| Ghi | `rememberPendingOrder(orderId)`, đồng bộ, ngay trước khi chuyển cổng; đè giá trị cũ |
| Đọc | `readPendingOrder(): number \| null`; kiểm lại bằng cùng biểu thức; lỗi truy cập → `null` |
| Vòng đời | không xóa khi vào trang kết quả; mất khi đóng tab |

## 3. Trạng thái bắt đầu thanh toán (`useStartPayment`)

```text
idle ──start(orderId)──▶ creating ──201──▶ redirecting (giữ khóa, đã gọi go)
                           │  └─200 PREPARING─▶ preparing ──(retryAfter kẹp 1–5 s)──▶ creating …
                           │                         └─ tổng > 15 s ─▶ timedOut
                           └─lỗi──▶ failed{ error, retryable }
redirecting ──pageshow(persisted)──▶ idle
failed/timedOut ──start(cùng orderId)──▶ creating     # "Thử lại": không POST /orders
```

| Trường trạng thái | Kiểu | Ghi chú |
|---|---|---|
| `phase` | `"idle" \| "creating" \| "preparing" \| "redirecting" \| "failed" \| "timedOut"` | |
| `error` | `ApiError \| null` | chỉ khi `failed` |
| `retryable` | `boolean` | theo D172 |
| (ngoài state) lời hứa đang chạy | `useRef<Promise<void> \| null>` | chống gửi hai lần |

**Không** có trường nào giữ `paymentUrl`.

## 4. Kết quả trang kết quả (`resultView.ts`)

`ResultKind` = `unknownOrder | loading | notFound | error | expiring | confirming | stalled | paidButCancelled | paid | failed | expired | cancelledByYou | cancelled` (13 giá trị, bảng ở D168).

`deriveResultView({ pendingOrderId, payment, paymentError, order, windowExpired }) → ResultKind`: hàm thuần, thứ tự ưu tiên cố định; **không** nhận địa chỉ hay `location.search`.

| Đầu vào | Kiểu |
|---|---|
| `pendingOrderId` | `number \| null` |
| `payment` | `PaymentResponse \| undefined` |
| `paymentError` | `ApiError \| null` |
| `order` | `OrderDetail \| undefined` (chỉ lấy `status`, `cancelReason`, tên quán để hiển thị) |
| `windowExpired` | `boolean` (cửa sổ 60 giây đã hết) |

## 5. Hoàn tiền (`refundView.ts`)

`RefundViewKind` = `none | pending | success | failed`.

`refundView(order, payment) → { kind, amount, reason? }`; bảng điều kiện ở D176. `amount` = `payment.amount`. Biến thể `LATE_PAYMENT` có thêm cờ `lateExplanation: boolean`.

## 6. Khóa truy vấn

| Khóa | Nội dung | Làm mới | Ghi |
|---|---|---|---|
| `["payment", userId, orderId]` | kết quả `GET /payments/orders/{id}` | 2 s (kết quả, còn cửa sổ), 5 s (danh sách, chi tiết chờ thanh toán/hoàn tiền chưa cuối), còn lại không | **không** chứa `paymentUrl` |
| `["order", userId, id]` | của 009, không đổi | 5 s khi đơn chưa cuối | |
| `["orders", userId, params]` | của 009 | **mới**: 5 s khi trang có đơn `PENDING_PAYMENT` | D173 |

Mọi khóa kèm `userId` để đăng xuất rồi đăng nhập không lẫn dữ liệu (quy ước 009).

## 7. Nhãn mới (`lib/status.ts`, domain `refund`)

| Giá trị | Nhãn | Tông |
|---|---|---|
| `PENDING` | Đang hoàn tiền | `info-light` |
| `SUCCESS` | Đã hoàn tiền | `info-light` |
| `FAILED` | Chưa hoàn được | `danger` |

## 8. Bước tiến trình VNPAY (`orderSteps.ts`)

Đơn `VNPAY`: `[Chờ thanh toán, Đã thanh toán, Chờ quán xác nhận, Quán đã xác nhận, Đang chuẩn bị, Đang giao, Hoàn tất]`. Mốc: `createdAt`; `payment.paidAt` (dự phòng: lần chuyển sang `PENDING_CONFIRMATION` trong `timeline`); các bước còn lại từ `timeline`. Đơn `COD`: năm bước như 009, không đổi. `orderSteps(order, payment?)`.

## 9. Thực thể backend chỉ đọc

| Truy vấn | Bảng | Ghi |
|---|---|---|
| `findLatestPending(paymentId)` | `payment_transactions` | `WHERE payment_id = ? AND status = 'PENDING' ORDER BY created_at DESC, id DESC LIMIT 1`, dùng `idx_payment_transactions_payment`; `EXPLAIN` ở bước tasks |

Đường Mock ghi thông qua `VnpayIpnService`/`PaymentResultService` có sẵn (bảng `payments`, `payment_transactions`, `refunds`, `outbox_events`, `vnpay_ipn_logs`): **không** có đường ghi mới.
