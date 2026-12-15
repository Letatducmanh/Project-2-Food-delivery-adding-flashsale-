# Củng cố sau 011, payment-service: job đối soát giao dịch VNPay treo

Việc 2 của mục 7.3 trong `docs/cat-giam-pham-vi.md`. Làm bằng prompt trực tiếp, không qua Spec Kit, trên nhánh `cung-co-sau-011-payment` (tách từ `main` sau khi 011 gộp ở `24ee81b`). Ngày 2026-12-15. Chưa commit.

## 1. Đã làm gì

Khi IPN của VNPay thất lạc, giao dịch `payment_transactions` ở `PENDING` được job hỏi lại cổng (`PaymentGateway.queryTransaction`) rồi đưa về đúng trạng thái bằng **cùng đường xử lý của IPN**, `PaymentResultService.apply`. Vì dùng chung `apply` (khóa dòng `payments`, kiểm lại trạng thái giao dịch dưới khóa), IPN đến sau job nhận `02` và job chạy hai lần không ghi trùng.

- `reconcile/PaymentReconcileService.runOnce()`: một lượt đối soát. Không có `@Transactional`, nên không có khóa dòng hay giao dịch database nào đang mở lúc gọi cổng.
- `reconcile/ReconcileStore.claim(...)`: một câu `UPDATE ... RETURNING` tự commit, vừa chọn ứng viên (`FOR UPDATE SKIP LOCKED`) vừa tăng `reconcile_attempts` và đặt `last_reconciled_at`. Hai tiến trình chạy cùng lúc không lấy trùng một dòng. Số lần hỏi được tính ngay lúc chọn, kể cả khi cổng báo lỗi, nên cổng hỏng cũng không làm hỏi vô tận.
- `reconcile/PaymentReconcileScheduler`: `@Scheduled` fixedDelay, chỉ gọi `runOnce()` và nuốt lỗi của một lượt. Tắt bằng `app.payment.reconcile.enabled=false`.
- `config/ReconcileProperties` (`app.payment.reconcile.*`): `enabled` (bật), `interval` 60 giây, `batch-size` 20, `grace` 5 phút, `max-attempts` 10, `min-gap` 5 phút. Giá trị sai (interval ≤ 0, batch-size < 1, grace hoặc min-gap âm, max-attempts < 1) làm service không khởi động.
- Migration `database/payment-service/V4__payment_transactions_reconcile.sql`: cột `reconcile_attempts INT NOT NULL DEFAULT 0` (kèm `CHECK >= 0`), `last_reconciled_at TIMESTAMPTZ`, chỉ mục một phần `idx_payment_transactions_reconcile (expires_at) WHERE status = 'PENDING'`. Số `V4` là số kế tiếp thật (payment-service đã có V1 đến V3).
- Adapter: `TransactionStatusResult.Status` thêm `UNKNOWN`; `TransactionLookup` thêm trường `amount` (chỉ để Mock chế độ `success` trả đúng số tiền; có hàm tạo bốn tham số cũ). `VnpayPaymentGateway` không đổi.
- Mock: `PAYMENT_MOCK_QUERY_MODE` (thuộc tính `app.payment.mock.query-mode`) nhận `success`, `failed`, `notfound`, `unknown`; mặc định `unknown`; giá trị khác làm service không khởi động. Đọc cấu hình theo mẫu của `PAYMENT_MOCK_REFUND_MODE`. Móc test `markPaid` vẫn thắng chế độ. Biến được thêm vào `docker-compose.yml` (mặc định `unknown`).
- Pool `@Scheduled` của payment-service tăng từ 2 lên 3 luồng (`spring.task.scheduling.pool.size`): bộ quét hoàn tiền và job đối soát đều có thể chờ cổng chậm, bộ phát outbox vẫn có luồng riêng.
- Không đổi hợp đồng HTTP nào của 008 đến 011, không đổi sự kiện `payment-events`.

## 2. Các lựa chọn đã quyết

**Mốc quá hạn (bước 1).** Dùng `payment_transactions.expires_at` cộng ân hạn 5 phút, không dùng `payments.payment_deadline`. Hai giá trị bằng nhau với mọi giao dịch được tạo qua `PaymentLinkService` (liên kết được cấp với `expires_at` bằng đúng hạn thanh toán của đơn). Chọn `expires_at` vì job làm việc theo từng giao dịch, cột này `NOT NULL`, còn `payment_deadline` có thể `NULL` (đơn COD, bản ghi tạo từ `OrderCancelled` đến trước `OrderCreated`).

**Đơn đã bị hủy do quá hạn (bước 1).** `PaymentResultService.apply` đã xử lý đúng từ 011: thành công đến khi `payments` ở `CANCELLED` hoặc `FAILED` thì ghi `SUCCESS`, đặt `PAID`, **không** phát `PaymentCompleted`, và tạo lệnh hoàn `LATE_PAYMENT` (FR-212, FR-217). Job không có nhánh riêng; test `moneyConfirmedAfterTheOrderWasCancelledIsRefundedAsLatePayment` xác nhận lệnh hoàn `LATE_PAYMENT` chạy tới `SUCCESS` và có đúng một `PaymentRefunded`.

**Phân loại kết quả (bước 3).** Chỉ hai loại kết quả được áp dụng:
- *Thành công rõ:* `status = PAID`, `vnp_ResponseCode = 00`, `vnp_TransactionStatus = 00` và số tiền bằng số tiền của giao dịch. Áp dụng như IPN thành công.
- *Thất bại rõ:* `vnp_ResponseCode = 00` (truy vấn thành công) và `vnp_TransactionStatus = 02` (giao dịch lỗi). Áp dụng như IPN thất bại. Vì `vnp_ResponseCode` của một truy vấn thành công luôn là `00`, mã lý do đưa vào `PaymentFailed` và vào cột `vnp_response_code` là `02` (lấy từ `vnp_TransactionStatus`).
- *Mọi kết quả khác* là chưa rõ: lỗi mạng hay phản hồi sai chữ ký (`PaymentGatewayException`), mã `99`, `UNKNOWN`, `PENDING` (cổng báo chưa hoàn tất), `NOT_FOUND`, số tiền lệch hoặc thiếu, `FAILED` với `vnp_TransactionStatus` khác `02` (ví dụ `07`), trạng thái lạ. Giao dịch **giữ nguyên `PENDING`**, không đổi `payments`, không phát sự kiện, ghi `WARN`.

`VnpayPaymentGateway.queryTransaction` vốn gán mọi `vnp_TransactionStatus` khác `00` và `01` là `FAILED`. Tôi không sửa lớp đó (đang có test của 011) mà đặt chốt chặn chặt hơn ở job: chỉ `02` mới được coi là thất bại rõ. Lý do: `querydr` của VNPay thật chưa được kiểm trên sandbox (T126), nên chuyển `FAILED` nhầm có thể hủy đơn của khách đã trả tiền.

**Cổng nói giao dịch không tồn tại (mã `91`, `NOT_FOUND`).** Không thêm trạng thái mới. Giao dịch giữ `PENDING`, ghi `WARN`, và vẫn bị hỏi lại theo giới hạn 10 lần. Hệ quả: một liên kết khách chưa từng mở sẽ ở `PENDING` đến hết 10 lần hỏi, nhưng đơn vẫn bị order-service hủy `PAYMENT_TIMEOUT` ở hạn cộng 30 giây như trước, nên khách không bị kẹt.

**Chặn hỏi vô tận (bước 4).** Tối đa 10 lần, hai lần cách nhau tối thiểu 5 phút. Lần thứ 10 vẫn chưa rõ thì ghi `WARN` "ngừng đối soát" kèm `txn_ref` và không chọn giao dịch đó nữa; trạng thái không đổi.

## 3. Kiểm thử

**Số test.** `.\mvnw.cmd -pl payment-service -am test`: BUILD SUCCESS. `payment-service` **518** test, 0 lỗi, 0 trượt, 3 bỏ qua (`VnpaySandboxManualTest`); `event-consumer-common` 18. Trước việc này `payment-service` là 468, nên thêm **50** test:
- `PaymentReconcileServiceTest` 26 (thành công rõ; thất bại rõ; 8 ca kết quả chưa rõ; lỗi cổng; mặc định `unknown`; IPN đến sau job nhận `02`; IPN xong trước thì job không hỏi; chạy hai lần liên tiếp; hai job cùng lúc; một giao dịch lỗi không chặn giao dịch khác, ở cả bước gọi cổng lẫn bước `apply`; đủ 10 lần thì ngừng kèm `WARN`; đã đủ 10 lần không bị hỏi lại; hai lần hỏi cách nhau 5 phút; mốc hạn cộng ân hạn đúng 5 phút; chỉ giao dịch `PENDING` của thanh toán `VNPAY`; lô tối đa 3 và cũ trước; tiền về sau khi đơn đã hủy thì hoàn `LATE_PAYMENT`; không giữ khóa dòng lúc gọi cổng).
- `MockQueryModeTest` 10, `ReconcilePropertiesTest` 10, `PaymentReconcileSchedulerTest` 3, `SchemaMigrationTest` thêm 1 ca cho cột của V4.

**Test cũ phải đổi (có chủ ý).**
- `QueryTransactionHasNoCallerTest`: chốt chặn FR-113 của 011 ("không job nào gọi `queryTransaction`"). Đổi: bên gọi duy nhất được phép là `reconcile/PaymentReconcileService.java`; vẫn cấm tệp có lời gọi mang `@Scheduled`, listener hay endpoint (bộ lập lịch là lớp riêng, không chứa lời gọi cổng).
- `MockPaymentGatewayTest` (3 ca) và `SchemaMigrationTest` (`V1ToV3` thành `V1ToV4`): theo chế độ mặc định `unknown` và thêm V4.
- `SchedulingPoolTest`: 2 thành 3 luồng.
- Bốn tệp test khởi tạo `PaymentProperties.Mock` thêm tham số thứ ba (`NoSecretLeakTest`, `PaymentLinkServiceTest`, `VnpaySandboxManualTest`, `MockPaymentGatewayTest`).
- `pom.xml` của payment-service: thêm thuộc tính hệ thống surefire `app.payment.reconcile.enabled=false`, giống bộ phát outbox, để bộ lập lịch không chạy nền trong các ngữ cảnh Spring được lưu đệm.

**Test chưa từng thấy đỏ.** Tôi viết test trước, rồi chỉ dựng khung (kiểu, cấu hình, `V4`, `runOnce()` không làm gì) và chạy: 23 trong 26 ca của `PaymentReconcileServiceTest` đỏ vì khẳng định, cùng 4 ca của `MockQueryModeTest`, 3 ca của `MockPaymentGatewayTest` và 1 ca của `ReconcilePropertiesTest` (ca này sau đó sửa vì đỏ do chính tôi: surefire đặt `enabled=false` nên không kiểm được mặc định `enabled`; mặc định bật được kiểm ở `PaymentReconcileSchedulerTest` qua `matchIfMissing`). **Chưa từng thấy đỏ** (xanh ngay với khung rỗng, hoặc không thể đỏ vì khung đã có sẵn thứ nó kiểm):
- `aTransactionAlreadyAskedTenTimesIsNotAskedAgain`, `aTransactionTheIpnAlreadyCompletedIsNeverAsked`, `onlyPendingTransactionsOfVnpayPaymentsAreSelected`: khẳng định "không bị hỏi", nên khung rỗng cũng thỏa. **Đã chứng minh bắt được lỗi** bằng ba đột biến bổ sung ở `ReconcileStore.claim` (bên dưới).
- `PaymentReconcileSchedulerTest` (3 ca): lớp bộ lập lịch đã đầy đủ trong khung.
- `SchemaMigrationTest` (ca V4 và ca đếm 4 phiên bản), `SchedulingPoolTest` (3 luồng): `V4` và cấu hình được viết trước khi chạy lần đầu.
- `QueryTransactionHasNoCallerTest`: xanh cả trước lẫn sau vì danh sách cho phép chỉ rộng ra.
- Sáu ca còn lại của `MockQueryModeTest` ngoài bốn ca đỏ (chế độ `notfound` và năm giá trị sai bị từ chối) xanh ngay vì khung đã kiểm chế độ lúc khởi tạo, còn `notfound` trùng kết quả cũ của Mock cho giao dịch lạ.

**Đột biến (một lần, thủ công).** Tệp đích `payment-service/src/main/java/vn/giaodoan/payment/reconcile/PaymentReconcileService.java`. Sửa nhánh "không xác định thì giữ `PENDING`" của `classify` (`case UNKNOWN`) thành trả một `PaymentResult` thất bại (chuyển `FAILED`). Kết quả: **4 test đỏ**, `PaymentReconcileServiceTest`: `anUnclearResultKeepsTheTransactionPendingAndWritesNoEvent[1]` (ca UNKNOWN), `theDefaultMockModeIsUnknownSoNothingChanges`, `aTransactionIsAskedAtMostTenTimesThenLeftPendingWithAWarning`, `twoAsksAreAtLeastFiveMinutesApart`. Hoàn nguyên bằng sửa ngược (không dùng `git checkout`, `restore`, `stash`, `reset`; không sửa mã khi Maven đang chạy). Mã băm `tr -d '\r' < tệp | git hash-object --stdin`:

| Trước | Đột biến | Sau |
|---|---|---|
| `b7ad440c9c7d4976d01117b18ec91c62924c800c` | `a9cb45715c6a0e5c64bc7a4e5c87bb3fe160def6` | `b7ad440c9c7d4976d01117b18ec91c62924c800c` |

"Sau" bằng "trước": đã trả đúng từng byte. Lượt `-pl payment-service -am test` cuối cùng (518 test) chạy sau khi hoàn nguyên.

**Ba đột biến bổ sung ở câu SQL của `ReconcileStore.claim`** (2026-12-15). Tệp đích `payment-service/src/main/java/vn/giaodoan/payment/reconcile/ReconcileStore.java`. Mỗi lần sửa đúng một chỗ trong câu `UPDATE ... RETURNING`, chỉ chạy `PaymentReconcileServiceTest` (26 ca), rồi hoàn nguyên bằng sửa ngược, không sửa mã khi Maven đang chạy. Cả ba đều làm test đỏ nên không cần viết thêm test. Chúng đóng ba ca từng ghi là "chưa từng thấy đỏ" ở trên.

| # | Sửa | Test đỏ | Trước | Đột biến | Sau |
|---|---|---|---|---|---|
| 1 | Bỏ giới hạn số lần hỏi: `AND x.reconcile_attempts < ?` thành `AND CAST(? AS int) IS NOT NULL` (luôn đúng, giữ tham số để số dấu `?` không đổi) | `aTransactionIsAskedAtMostTenTimesThenLeftPendingWithAWarning`, `aTransactionAlreadyAskedTenTimesIsNotAskedAgain` (2 đỏ trên 26) | `097cff2a` | `6692ecaf` | `097cff2a` |
| 2 | Bỏ `x.status = 'PENDING' AND` | `aTransactionTheIpnAlreadyCompletedIsNeverAsked`, `onlyPendingTransactionsOfVnpayPaymentsAreSelected`, `runningTheJobTwiceInARowDoesNotApplyTheResultTwice` (3 đỏ) | `097cff2a` | `816d131d` | `097cff2a` |
| 3 | Bỏ ` AND px.method = 'VNPAY'` | `onlyPendingTransactionsOfVnpayPaymentsAreSelected` (1 đỏ) | `097cff2a` | `9bbb72d2` | `097cff2a` |

Mã băm đầy đủ: trước và sau (cả ba lần) `097cff2a9f39e2cfbc869b467c871ea36ab77bcc`; đột biến 1 `6692ecaf6c1a466c10a89a40c5b4546012fb4cad`; đột biến 2 `816d131d5c744cc2a90a7bc457205d7a06d48e40`; đột biến 3 `9bbb72d235813756d0fe7b12b0dfe5c08c9ca402` (`tr -d '\r' < tệp | git hash-object --stdin`). "Sau" bằng "trước" ở cả ba lần: đã trả đúng từng byte.

**Chưa kiểm.** Không chạy `docker compose`, smoke hay Kafka ngừng. Job chưa chạy với VNPay sandbox thật (phụ thuộc T126); trên VNPay thật, chỉ khi `querydr` trả đúng dạng `00/00` hoặc `00/02` mới có thay đổi trạng thái, còn lại giữ `PENDING`.

## 4. Hạn chế còn lại

- `vnp_ResponseCode`, `vnp_TransactionStatus` và dạng phản hồi của `querydr` thật chưa được xác nhận (T126). Nếu VNPay dùng mã khác `00/00` cho thành công hoặc `00/02` cho thất bại, job chỉ giữ `PENDING` rồi ngừng sau 10 lần; không đoán, không hủy nhầm.
- Mock mặc định `unknown` nên khi chạy demo mọi giao dịch quá hạn đã mở liên kết đều bị ghi `WARN` tối đa 10 lần (cách nhau 5 phút) mà không đổi gì. Muốn xem job hoạt động bằng Mock, đặt `PAYMENT_MOCK_QUERY_MODE=success` hoặc `failed` rồi khởi động lại payment-service.
- Một thanh toán đã `PAID` mà khách còn một liên kết thứ hai chưa trả: giao dịch `PENDING` thứ hai vẫn bị hỏi tối đa 10 lần. Nếu cổng báo thành công cho liên kết thứ hai (khách trả hai lần), `apply` trả `SECOND_SUCCESS`, ghi `WARN`, không đổi dữ liệu và không tự hoàn tiền (FR-219: người vận hành hoàn tay).
- Giao dịch `PENDING` mà cổng báo không biết (`91`) hay chưa hoàn tất không bao giờ được đóng thành `FAILED` bởi job; chúng ở `PENDING` vĩnh viễn trong database dù đơn đã hủy. Không ảnh hưởng tiền; dọn tay hoặc để việc sau.
- Hai bản payment-service chạy cùng lúc không hỏi trùng một giao dịch trong cùng nhịp (nhờ `claim`), nhưng một tiến trình chết giữa bước chọn và bước gọi cổng làm mất một lần hỏi (đã tính vào 10).
- Tài liệu `docs/` ngoài tệp này chưa cập nhật cho việc 2 (ví dụ mục 7.3 của `docs/cat-giam-pham-vi.md`, `docs/tien-do-thiet-ke-csdl.md`, `docs/thiet-ke-csdl.md` về hai cột mới); cần làm riêng nếu muốn đồng bộ.
