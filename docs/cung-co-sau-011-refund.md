# Củng cố sau 011, số 3: Admin chạy lại lệnh hoàn tiền FAILED (payment-service, api-gateway)

Nhánh `cung-co-sau-011-refund`, tách từ `main` (đã có `V4` của payment-service và `V3` của order-service). Việc làm trực tiếp, không qua Spec Kit. Chưa commit. Không có migration Flyway.

## Vấn đề

Lệnh hoàn gọi cổng thất bại đủ `max-attempts` lần thì thành `FAILED`: đã nhận tiền của khách, chưa hoàn được. 011 cố ý không có đường chạy lại (FR-216), nên Admin chỉ còn cách sửa tay trong database.

## Đã làm

- **`RefundStore.reopenFailed`**: một câu `UPDATE refunds SET status = 'PENDING', retry_count = max-attempts − 1 WHERE id = ? AND status = 'FAILED'`, trả số dòng đổi.
- **`RefundAdminService`** (`refund/`): `retry(adminId, refundId)` và `list(status, page, size)`. Lớp này cố ý KHÔNG có `@Transactional`.
- **`RefundAdminController`**: `GET /admin/refunds` và `POST /admin/refunds/{refundId}/retry`.
- **`RefundView`** (13 trường theo yêu cầu), **`web/PageResponse`** (cùng dạng `content, page, size, totalElements, totalPages` với restaurant-service; `size` mặc định 20, tối đa 100), **`web/FieldChecks`**, mã lỗi mới `REFUND_NOT_FOUND` (404) và `REFUND_NOT_FAILED` (409, `details.currentStatus`).
- **`RoleInterceptor`** của payment-service: `/admin` và `/admin/**` đòi `ADMIN`.
- **Gateway** `application.yml`: luật vai trò `/api/payment-service/admin` và `/api/payment-service/admin/**` chỉ `ADMIN`.
- **Tài liệu**: `specs/011-.../contracts/payment-api.md` mục 7 (hai đường, mã lỗi, ví dụ), `contract-deltas.md` mục 6 (luật Gateway), ghi chú "Đã thay một phần" dưới FR-216 trong `spec.md` (nội dung FR-216 cũ giữ nguyên). Câu nhắc "không có đường chạy lại" ở Javadoc của `RefundRetryScheduler` được sửa theo.
- Không sửa `RefundService` (`attempt`, `succeeded`, `failedAttempt` nguyên vẹn).

## Thiết kế "đúng một lần gọi cổng" và lý do

Lịch thử lại là lịch tuyệt đối: lệnh `PENDING` đến hạn khi `requested_at + retry_count × T <= now`. Vì vậy:

- Không đặt `retry_count = 0`: lịch của một lệnh cũ đã quá hạn từ lâu, bộ quét sẽ gọi cổng liên tiếp mỗi chu kỳ.
- Không ghi đè `requested_at`: sẽ làm sai thời điểm yêu cầu gốc dùng cho báo cáo.
- Đặt `retry_count = max-attempts − 1`: lần gọi kế tiếp là lần thứ `max-attempts`. Thành công thì lệnh `SUCCESS` với `retry_count = max-attempts`; từ chối thì `recordProgress` tự đưa lệnh về `FAILED` mà không cần mã mới. Không cần sửa `RefundService`.

Trình tự trong `retry`: (1) tìm lệnh, 404 nếu không có; (2) `reopenFailed` tự commit; trả 0 thì đọc lại trạng thái thật và báo 409 `REFUND_NOT_FAILED`; (3) `RefundService.execute` (giao dịch `REQUIRES_NEW`, nên bước (2) phải commit xong trước, vì thế lớp không có `@Transactional`); (4) đọc lại và trả `200` kèm lệnh, kể cả khi cổng lại từ chối (lúc đó `status = FAILED`, `lastError` mới).

**Bộ quét lấy lệnh trước bước (3):** đã kiểm bằng hai test. `lockPending` dùng `FOR UPDATE SKIP LOCKED` và chỉ nhận `status = 'PENDING'`: bên nào lấy được khóa thì gọi cổng, bên kia nhận rỗng và không làm gì. Nếu bộ quét xong trước, lệnh đã `SUCCESS` hoặc `FAILED` nên `execute` của đường chạy lại cũng rỗng. Cả hai trường hợp đều đúng một lần gọi cổng; đường chạy lại đọc lại trạng thái sau cùng và trả về.

**Hai lần chạy lại đồng thời:** chỉ một bên thắng câu `UPDATE ... AND status = 'FAILED'`; bên kia nhận 0 dòng và trả 409. Nếu bên thắng đã chạy xong thì bên kia thấy `SUCCESS` (hoặc `FAILED` nếu cổng từ chối) và vẫn là 409 vì đã quá muộn để mở lại trong cùng một lần xử lý.

`vnp_RequestId` được giữ nguyên (như các lần tự thử lại của 011); test kiểm cổng nhận đúng mã đó.

## Kiểm thử

Viết test trước, chạy pha đỏ với bản khung (thêm kiểu dữ liệu, service ném `UnsupportedOperationException`, không controller và không luật vai trò), rồi cài đặt.

- **Pha đỏ:** `RefundAdminRetryTest` 21/21 đỏ (19 lỗi khẳng định, 2 lỗi do khung ném ngoại lệ trong luồng đua); `RefundAdminListTest` 21/21 đỏ; `PaymentRoutesTest` (Gateway) 10/48 đỏ.
- **Sau cài đặt:** `.\mvnw.cmd -pl payment-service -am test`: `event-consumer-common` 18 test; `payment-service` 560 test, 0 lỗi, 3 bỏ qua (các ca thủ công có sẵn, không phải của việc này), BUILD SUCCESS. Trong đó mới: `RefundAdminRetryTest` 21, `RefundAdminListTest` 21. Gateway chỉ chạy lớp `PaymentRoutesTest` (48 test, trong đó 19 ca admin mới, 0 lỗi); không chạy cả `api-gateway`.
- Phủ: lệnh `FAILED` rồi chạy lại thành công (lệnh `SUCCESS`, thanh toán `REFUNDED`, đúng một `PaymentRefunded`, `retry_count = 5`, cổng bị gọi một lần với đúng `vnp_RequestId` cũ); cổng từ chối lại hoặc ném lỗi (lệnh vẫn `FAILED`, `lastError` mới, thanh toán `PAID`, không `PaymentRefunded`); chạy lại lệnh `PENDING` hoặc `SUCCESS` (409, không gọi cổng); lệnh không có (404); `refundId` sai (400); `CUSTOMER`, `MERCHANT`, không vai trò (403, không gọi cổng); thiếu `X-User-Id` (401); hai lần chạy lại đồng thời (25 vòng, một lần gọi cổng, một bên 409, thanh toán `REFUNDED` một lần); chạy lại đua với bộ quét (25 vòng, một lần gọi cổng); `execute` bị bỏ qua khi bên khác giữ khóa; `reopenFailed` đặt `retry_count = 4` và không đụng `requested_at`; danh sách (lọc trạng thái, phân trang, mặc định `FAILED`, cũ nhất trước, trang rỗng, `status` lạ và `page`/`size` sai → 400, `CUSTOMER` → 403, đúng 13 trường và không lộ `vnp_request_id`, khóa hay chữ ký).

### Test chưa từng thấy đỏ

- `PaymentRoutesTest`: ca ADMIN qua được (4), không token 401 (4), IPN và đường khách không bị ảnh hưởng (1): xanh ngay vì Gateway đã chuyển tiếp mọi đường có token; chúng chỉ chặn hồi quy. Các ca 403 của `CUSTOMER`/`MERCHANT` (10) đã thấy đỏ.
- Mọi test của payment-service đã đỏ ở pha đỏ, nhưng pha đỏ có phần do thiếu đường (404) chứ không do logic. Các test đua (hai lần chạy lại, chạy lại với bộ quét) có tính xác suất: xanh không chứng minh được mọi thứ tự xen kẽ, và đỏ ở pha đỏ chỉ vì khung ném ngoại lệ. Hành vi "đúng một lần gọi" ở hai test đó chưa từng được thấy đỏ vì một lỗi logic.

## Đột biến thủ công (một cái)

`RefundStore.reopenFailed`: bỏ `AND status = 'FAILED'` (còn `WHERE id = ?`).

| Mốc | `tr -d '\r' < tệp \| git hash-object --stdin` |
|---|---|
| trước | `3e5ca5120f03a71947adee560d830f94ea4c66b6` |
| đột biến | `154cc7fcfb8c4cb800172183941e7e6da93e2d98` |
| sau (sửa ngược) | `3e5ca5120f03a71947adee560d830f94ea4c66b6` |

Kết quả: `RefundAdminRetryTest` 5/21 đỏ: `onlyAFailedRefundCanBeRetried` (cả `PENDING` lẫn `SUCCESS` không còn 409), `retryingAgainAfterSuccessIs409AndCallsNothing`, `reopeningSetsRetryCountToMaxAttemptsMinusOneAndNeverTouchesRequestedAt`, `twoConcurrentRetriesOfTheSameRefundCallTheGatewayOnceAndRefundOnce`. Hash sau bằng hash trước. Không dùng `git checkout`, `restore`, `stash`, `reset`; không sửa mã khi Maven đang chạy.

## Hạn chế còn lại

- **U5 của T126 chưa xác nhận:** chưa biết VNPay sandbox hay thật coi một lần gọi lại cùng `vnp_RequestId` sau nhiều lần lỗi là lặp (có thể trả kết quả cũ hoặc từ chối) hay thử lại hợp lệ. Mọi test dùng cổng Mock. Chạy lại với cổng VNPay thật chưa kiểm.
- Không có giao diện: dùng Postman hoặc script, qua Gateway với token ADMIN.
- Không có audit bền: chỉ nhật ký `INFO` (mã Admin, mã lệnh, mã đơn, trạng thái sau cùng); không có bảng lịch sử ai đã chạy lại. Nhật ký mất khi xoay vòng log.
- Nếu `RefundService.execute` ném lỗi sau khi lệnh đã mở lại (ví dụ thanh toán không còn `PAID`, hoặc commit hỏng sau khi cổng đã chấp nhận), lệnh ở lại `PENDING` với `retry_count = max-attempts − 1` và `500` trả về; bộ quét sẽ thử lại theo lịch (cùng hành vi của mọi lệnh `PENDING` lỗi ở 011, cùng `vnp_RequestId`). Chưa có bước tự đóng lại thành `FAILED` trong trường hợp này.
- Hai lần chạy lại đồng thời mà bên thắng đã xong rất nhanh: bên thua thấy `SUCCESS` hoặc `FAILED` và nhận 409 với `currentStatus` đó; với `FAILED` thông báo có thể gây nhầm (lệnh vừa được chạy lại và vừa thất bại, không phải chưa ai chạy).
- `status` lọc phân biệt hoa thường (`failed` là 400); phong bì 400 của payment-service không có mảng `errors` theo trường như restaurant-service.
- Chưa chạy `docker compose`, smoke hay thử với cổng thật (chờ sinh viên cho phép).

## Kịch bản demo thủ công (KHÔNG chạy trong việc này)

1. Dừng payment-service nếu đang chạy. Khởi động lại với `PAYMENT_MOCK_REFUND_MODE=fail` (cổng Mock từ chối mọi lần hoàn), cùng `-Duser.timezone=UTC` và các biến môi trường thường dùng.
2. Tạo một đơn VNPAY đã thanh toán (luồng 011 với cổng Mock), rồi để quán từ chối đơn đó để sinh lệnh hoàn. Chờ khoảng `max-attempts × retry-interval` (mặc định 5 lần) cho đến khi lệnh thành `FAILED`; thanh toán vẫn `PAID`.
3. Với token ADMIN, gọi `GET /api/payment-service/admin/refunds` (mặc định `status=FAILED`) và ghi lại `refundId`, `retryCount = 5`, `lastError`.
4. Dừng payment-service rồi khởi động lại với `PAYMENT_MOCK_REFUND_MODE=accept`.
5. Gọi `POST /api/payment-service/admin/refunds/{refundId}/retry` bằng token ADMIN. Mong đợi `200`, `status = SUCCESS`, `retryCount = 5`; thanh toán thành `REFUNDED`; `outbox_events` có đúng một `PaymentRefunded` cho đơn đó.
6. Gọi lại đúng lệnh đó lần nữa: mong đợi `409 REFUND_NOT_FAILED` với `details.currentStatus = SUCCESS`. Gọi bằng token CUSTOMER: mong đợi `403`.
