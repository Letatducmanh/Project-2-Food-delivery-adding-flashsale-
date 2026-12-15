# Thay đổi hợp đồng cũ do 011 (hướng dẫn sửa; FR-103, FR-104, FR-401)

Tệp này là **danh sách sửa có hướng dẫn** cho các hợp đồng đã có. Bước plan **chưa sửa** các hợp đồng đó; việc sửa nằm trong `tasks.md` (Phase 2) để sinh viên duyệt cùng mã. Nguyên tắc: nội dung sự kiện `order-events` **không đổi cấu trúc**; điểm đổi duy nhất của hợp đồng sự kiện là **giá trị** `paymentStatus` của `OrderCompleted` đơn COD (FR-103). Mọi sửa khác dưới đây là mô tả API, mô tả bên nhận hoặc cấu hình Gateway.

## 1. `specs/008-order-service/contracts/order-api.md`

| Vị trí | Hiện tại | Sửa thành |
|---|---|---|
| Mục 1 (đặt hàng), bảng trường, dòng `paymentMethod` | `bắt buộc; COD; VNPAY → 400 PAYMENT_METHOD_NOT_SUPPORTED; giá trị khác → 400 VALIDATION_ERROR` | `bắt buộc; COD hoặc VNPAY; giá trị khác → 400 VALIDATION_ERROR`. Thêm đoạn: đơn `VNPAY` tạo ở `PENDING_PAYMENT`, `paymentStatus = UNPAID`, có `payment_deadline` = lúc tạo + X (`app.order.payment-timeout`, mặc định 10 phút), chưa có `confirm_deadline`; khách lấy liên kết thanh toán ở payment-service (`contracts/payment-api.md` của 011); đơn COD không đổi |
| Mục 1, ví dụ đáp ứng (dòng `"status": "PENDING_CONFIRMATION"`) | chỉ ví dụ COD | thêm một câu: đơn VNPAY trả `"status": "PENDING_PAYMENT"` |
| Mục 4 (`POST /orders/{orderId}/cancel`), đoạn "Chỉ khi `PENDING_CONFIRMATION`" | `Chỉ khi PENDING_CONFIRMATION; … cancelReason = CUSTOMER_CANCELLED` | `Chỉ khi PENDING_PAYMENT hoặc PENDING_CONFIRMATION; … cancelReason = CUSTOMER_CANCELLED` (từ `PENDING_PAYMENT` đơn VNPAY sang `CANCELLED` ngay, không có tiền để hoàn) |
| Mục 4, bảng phản hồi, dòng "Trạng thái khác" | `(đã xác nhận trở đi, đã hủy)` | không đổi nội dung; chỉ thêm rằng `PENDING_PAYMENT` không còn nằm trong "trạng thái khác" |
| Mục chi tiết đơn | — | ghi chú: đơn VNPAY ở `PENDING_PAYMENT` không có `confirmDeadline` (`null`) và `confirmRemainingSeconds = null`; **`paymentDeadline` chưa có trong `OrderDetail`** (thêm ở 012 cùng giao diện nếu sinh viên chọn; câu hỏi mở ở plan.md) |
| Mục các thao tác của quán | — | ghi chú: `confirm` và `reject` chỉ với `PENDING_CONFIRMATION`; đơn `PENDING_PAYMENT` không hiện trong `GET /merchant/orders/pending` (FR-165) |

## 2. `specs/008-order-service/contracts/common.md`

| Vị trí | Sửa |
|---|---|
| Mục 3, dòng `400 PAYMENT_METHOD_NOT_SUPPORTED` | ghi "**không còn phát từ 011** (VNPAY đã được hỗ trợ); mã giữ trong danh sách cho tương thích, `ErrorCode` không đổi" |
| Mục 5 (trạng thái và nhãn) | thêm: `paymentStatus` `REFUNDED` do `PaymentRefunded` đặt, không đổi `status`; `cancelReason` ba giá trị `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT` nay được ghi thật (bỏ ghi chú "thuộc 010, 011" nếu còn) |
| Mục 1 (`RoleInterceptor`) | không đổi |

## 3. `specs/008-order-service/contracts/outbox-events.md`

| Vị trí | Hiện tại | Sửa thành |
|---|---|---|
| Bảng "Theo loại", dòng `OrderCompleted` | `paymentStatus (UNPAID ở 008)` | `paymentStatus: PAID` với đơn COD (từ 011, FR-102, FR-103; đơn COD hoàn tất là đã thu tiền); đơn VNPAY: `PAID` (đã trả từ trước) |
| Bảng "Theo loại", dòng `OrderCancelled` | `Quán từ chối, khách hủy` | `Quán từ chối, khách hủy (từ PENDING_PAYMENT hoặc PENDING_CONFIRMATION), hủy hệ thống (PAYMENT_FAILED, PAYMENT_TIMEOUT, CONFIRMATION_TIMEOUT)`; `cancelReason` nay nhận cả năm giá trị; `paymentStatus` là giá trị của đơn lúc hủy (`UNPAID` khi chưa trả, `PAID` khi hủy sau khi trả; **không dùng để quyết định hoàn tiền**, F4) |
| Dưới bảng | — | thêm: không có sự kiện nào cho bước `PENDING_PAYMENT → PENDING_CONFIRMATION` (FR-103); `OrderCreated` của đơn VNPAY mang `paymentDeadline` có giá trị |

## 4. `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`

| Vị trí | Hiện tại | Sửa thành |
|---|---|---|
| Mục 2, dòng nhóm `payment-service`, cột "Loại xử lý" | `OrderCreated, OrderCompleted, OrderCancelled của đơn COD (research D139)` | `… của đơn COD (research D139) và của đơn VNPAY (011, research D152)` |
| Mục 2, cột "Loại bỏ qua" | `…, mọi sự kiện của đơn VNPay (log WARN cho VNPay)` | `OrderConfirmed, OrderDelivering, loại lạ; OrderCompleted của đơn VNPAY không đổi dữ liệu` (bỏ cụm "mọi sự kiện của đơn VNPay (log WARN)") |
| Mục 1, bảng trường bên nhận | — | thêm hàng: `paymentDeadline` bắt buộc với `OrderCreated` của đơn VNPAY (thời điểm ISO-8601); `cancelReason` bắt buộc với `OrderCancelled` của đơn VNPAY (một trong năm giá trị). Đây là **kiểm bên nhận**, không đổi trường của sự kiện |
| Mục 3 (topic thông điệp hỏng), dòng cuối | `payment-service ghi vào topic này nhưng không phát payment-events (FR-031)` | `payment-service phát payment-events từ 011 (contracts/payment-events.md của 011)` |

Giá trị `paymentStatus` của `OrderCompleted` (COD) nằm ở hợp đồng 008 (mục 3), không lặp ở tệp 010 (tệp 010 ghi rõ nội dung sự kiện không đổi so với 008).

## 5. Gateway (`api-gateway/src/main/resources/application.yml` và test cấu hình)

| Việc | Chi tiết |
|---|---|
| Route `payment-service-vnpay` | `Path=/api/payment-service/vnpay/ipn` (bỏ `/vnpay/return`); đổi chú thích "TẠM" thành "chính thức (011)"; vẫn **không** `RequestRateLimiter` (D158), vẫn `RequestSize` |
| `app.gateway.public-paths` | bỏ `/api/payment-service/vnpay/return`; giữ `/api/payment-service/vnpay/ipn`; cập nhật chú thích "Hai đường VNPay là TẠM" |
| `app.gateway.role-rules` | thêm `pattern: /api/payment-service/payments` và `pattern: /api/payment-service/payments/**`, `roles: [CUSTOMER]` (chú thích "Tính năng 011") |
| `denied-paths` | không đổi (`/api/*/actuator`, `/api/*/internal` đã chặn) |
| Test cấu hình | tệp test role-rules mới cho payment-service (như test của 008): khách `200`, chủ quán `403`, không token `401`, IPN công khai; mọi đường payment-service khác không token `401`; **đổi** `PublicVnpayRouteTest`, `MockDownstreamController`, `application-test.yml` (chỉ sau khi sinh viên đồng ý bỏ `/vnpay/return`, `plan.md` mục "Lệch so với spec") |

## 6. Cập nhật sau 011 (củng cố việc 3): luật vai trò admin ở Gateway

Thêm vào `app.gateway.role-rules` (cạnh luật `payments` của mục 5), có chú thích "Củng cố sau 011, việc 3":

| `pattern` | `roles` |
|---|---|
| `/api/payment-service/admin` | `[ADMIN]` |
| `/api/payment-service/admin/**` | `[ADMIN]` |

Liệt kê cả đường gốc lẫn `/**`. `denied-paths`, `public-paths` và route `payment-service-vnpay` (IPN công khai) không đổi. Test cấu hình: `PaymentRoutesTest` thêm ca ADMIN qua được, CUSTOMER và MERCHANT `403`, không token `401`, đường gốc `/admin` cũng bị chặn, IPN và đường khách không bị ảnh hưởng. payment-service tự kiểm lại vai trò ở `RoleInterceptor`. Chi tiết hai đường ở [payment-api.md](payment-api.md) mục 7.
