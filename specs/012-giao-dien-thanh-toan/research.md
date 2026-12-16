# Nghiên cứu và quyết định – Giao diện thanh toán VNPay cho khách hàng (012)

Ngày 2026-12-16, nhánh `012-giao-dien-thanh-toan`. Số quyết định nối tiếp 011 (D148–D160), bắt đầu từ **D161**. Spec: [spec.md](spec.md) (đã clarify: Q1 = A, Q3 = C, Q8 = A; Q2, Q4–Q7 theo đề xuất mặc định). Phiên bản công cụ giữ như 009 (D126): React 19.3.1, TypeScript 7.0.2, Vite 8.3.8, Tailwind 4.3.5, TanStack Query 5.108.0, React Router 8.5.1, Axios 1.21.1, zod 4.6.7, react-hook-form 7.92.0, lucide-react 1.74.0, Vitest 5.1.0; backend Java 21, Spring Boot 4.1.2 (theo `docs/phien-ban-cong-nghe.md`). **Không thêm gói npm, không thêm dependency Maven.**

Đã đọc để lập kế hoạch (không suy từ trí nhớ): `spec.md` đầy đủ; `docs/tham-chieu/ghi-chu.md` mục "012 – thanh toán" và chín ảnh `docs/tham-chieu/012-thanh-toan/`; `docs/frontend-quy-luat-giao-dien.md`; 009 (`plan.md`, `research.md` D98–D128, `contracts/ui-routes-delta.md`, `contracts/error-messages.md`, `contracts/api-client-delta.md`); 011 (`contracts/payment-api.md`, `contracts/contract-deltas.md`); mã `frontend/src` (`features/orders`, `features/cart`, `lib/status.ts`, `lib/commerceErrors.ts`, `lib/http.ts`, `components/CountdownTimer.tsx`, `components/useCountdown.ts`, `features/orders/confirmCountdown.ts`, `components/ConfirmCountdown.tsx`, `app/router.tsx`, `features/auth/roles.ts`); mã `payment-service` (`PaymentController`, `PaymentLinkService`, `PaymentQueryService`, `PaymentStatusResponse`, `PaymentResultService`, `gateway/MockPaymentGateway`, `gateway/PaymentUrlBuilder`, `gateway/VnpaySigner`, `ipn/VnpayIpnService`, `ipn/VnpayIpnController`, `security/RoleInterceptor`, `config/PaymentProperties`, `application.yml`); `api-gateway/src/main/resources/application.yml` (route và luật vai trò).

---

## A. Hai thay đổi backend đã chốt (Q1, Q3; FR-572)

### D161. Hình dạng đường Mock: `POST /payments/orders/{orderId}/mock-result`

- **Quyết định**: một đường duy nhất `POST /payments/orders/{orderId}/mock-result` (ngoài: `POST /api/payment-service/payments/orders/{orderId}/mock-result`), thân JSON bắt buộc `{"outcome": "SUCCESS" | "FAILED"}`. Trả `200 {"orderId": <số>, "outcome": "SUCCESS" | "FAILED", "ipnRspCode": "00" | "02"}`. Không có đường thứ hai, không có đường "đọc trạng thái Mock".
- **Chọn giao dịch**: giao dịch **mới nhất còn `PENDING`** của thanh toán (`ORDER BY created_at DESC, id DESC LIMIT 1`, dùng chỉ mục `idx_payment_transactions_payment (payment_id, created_at DESC)` của V1). Đường **không** nhận mã giao dịch từ trình duyệt: trang Mock không phân tích `vnp_*` (FR-516 áp dụng cả cho trang Mock), nên chỉ biết mã đơn từ `sessionStorage`.
- **Mô phỏng đúng cổng thật**: cổng VNPay cho trả trên một liên kết **cho đến hết `vnp_ExpireDate`**, bất kể đơn đã bị khách hủy hay chưa (đó chính là kịch bản "tiền về muộn" F3 của 011). Vì vậy Mock **không** đòi `payments.status = PENDING`; chỉ đòi có giao dịch `PENDING` chưa hết hạn. Hệ quả có lợi: khách hủy đơn ở tab này rồi bấm "Thành công" ở tab Mock cho ra đơn thanh toán đến muộn thật, ảnh P3 chụp được bằng trình duyệt, không cần script ký.
- **Lỗi** (tái dùng mã của 011, **không thêm `ErrorCode` mới**):

| Điều kiện | HTTP, mã | Ghi chú |
|---|---|---|
| `orderId` không phải số nguyên dương; thân thiếu, không phải JSON, `outcome` ngoài hai giá trị | `400 VALIDATION_ERROR` (sai `Content-Type`: mã HTTP `415`, mã lỗi vẫn `VALIDATION_ERROR` như `payment-link` của 011) | như các đường khách khác |
| thiếu hoặc sai `X-User-Id` | `401 UNAUTHENTICATED` | `RoleInterceptor` |
| không có `CUSTOMER` | `403 FORBIDDEN` | `RoleInterceptor`, Gateway chặn trước |
| chưa có bản ghi `payments`, hoặc bản ghi của khách khác | `404 PAYMENT_NOT_FOUND` | đường Mock không trả `PREPARING` (không có gì để hoàn tất) |
| phương thức `COD` | `409 PAYMENT_NOT_ONLINE` | |
| không có giao dịch `PENDING` (chưa lấy liên kết, hoặc đã hoàn tất hết) | `409 PAYMENT_NOT_PENDING`, `details.currentStatus` = trạng thái `payments` | |
| giao dịch `PENDING` mới nhất đã quá `expires_at` | `409 PAYMENT_EXPIRED`, `details.paymentDeadline` | như cổng thật: hết hạn thì không trả được |
| chưa đặt `VNPAY_HASH_SECRET` | `503 PAYMENT_NOT_CONFIGURED` | kiểm trước khi ký |
| IPN trả `97`, `99`, `01`, `04` | `500 INTERNAL_ERROR`, câu chung | không thể xảy ra khi khóa có và giao dịch có; ghi `ERROR` không kèm tham số |

- **Lý do**: giữ bề mặt nhỏ nhất (một đường, hai giá trị), mọi nhánh lỗi tái dùng mã đã có và đã có nhãn tiếng Việt; không cần migration.
- **Phương án loại**: (a) hai đường `.../mock-success`, `.../mock-fail` (nhiều bề mặt hơn cần thiết); (b) nhận `txnRef` từ trình duyệt (trang Mock phải đọc `vnp_TxnRef` từ địa chỉ, trái FR-516 và mở đường chọn giao dịch của người khác, dù đã kiểm chủ); (c) để trang Mock tự dựng IPN và gọi `/vnpay/ipn` (phải giữ khóa ký ở trình duyệt, trái Hiến chương III).

### D162. Đường Mock chỉ tồn tại khi `PAYMENT_PROVIDER=mock`

- **Quyết định**: một chú thích gộp `@ConditionalOnMockPayment` (gói `vn.giaodoan.payment.mock`), là `@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = "mock", matchIfMissing = true)` (đúng điều kiện của `MockPaymentGateway`). Đặt lên **cả** `MockPaymentController` (đăng ký đường) **và** `MockPaymentService` (logic). Khi `provider=vnpay`: hai bean không được tạo, đường không có tay xử lý nên Spring trả `404 NOT_FOUND` qua `GlobalExceptionHandler` (như mọi đường không có).
- **Lý do**: điều kiện nằm ở **một chỗ duy nhất** (chú thích gộp), nên đột biến M1 (D180) đảo đúng một chỗ mà làm đỏ cả hai chiều (mock mất đường, vnpay có đường). Không dùng `@Profile` vì profile của repo là `test`/mặc định, không phải chế độ cổng.
- **Kiểm thử** (D179): `MockEndpointAbsentWhenVnpayTest` (`app.payment.provider=vnpay`): `POST` đường Mock bằng khách hợp lệ trả `404` mã `NOT_FOUND`; ngữ cảnh không có bean `MockPaymentController` lẫn `MockPaymentService`; `PaymentController` (011) vẫn có.
- **Phương án loại**: điều kiện chỉ trên controller (service vẫn có ở chế độ vnpay: ít chặt hơn, và đột biến sẽ làm ngữ cảnh vnpay hỏng khi khởi động thay vì đỏ vì `404`); kiểm `provider` trong thân hàm (đường vẫn tồn tại, trả `404` do mã tự viết: khó chứng minh "không tồn tại").

### D163. Kết quả kiểm Gateway và lớp vai trò (yêu cầu bắt buộc 1)

Đã đọc `api-gateway/src/main/resources/application.yml` và `payment-service/.../security/RoleInterceptor.java`:

- Route `payment-service` (`Path=/api/payment-service/**`, `StripPrefix=2`, `RequestSize 1MB`, `RequestRateLimiter` 10 yêu cầu/giây, dồn tối đa 20) đã phủ `/api/payment-service/payments/orders/{id}/mock-result` → payment-service nhận `/payments/orders/{id}/mock-result`.
- Luật vai trò `pattern: /api/payment-service/payments/**` → `roles: [CUSTOMER]` phủ đường mới. Gateway so khớp bằng `pathMatchers` kiểu PathPattern, `/**` khớp nhiều đoạn.
- `RoleInterceptor` của payment-service có `rule("/payments/**", CUSTOMER)` (so bằng cùng bộ `PathPattern` của Spring MVC) phủ đường mới.
- **Kết luận**: **không sửa Gateway, không sửa `RoleInterceptor`**. Test của 011 cho luật vai trò vẫn đúng; `MockPaymentControllerTest` thêm ca `ADMIN`/`MERCHANT` → `403`, thiếu `X-User-Id` → `401`.
- Cũng không cần `CorsConfig`: trình duyệt gọi `POST` JSON với `Authorization`, các header đã được phép (D127 chỉ thêm `Idempotency-Key`, đường này không dùng).

### D164. Dựng tham số IPN, ký và xử lý trong tiến trình

- **Quyết định**: `MockPaymentService.complete(customerId, orderId, outcome)`:
  1. đọc `payments` bằng `PaymentRepository.findByOrderId`; kiểm chủ, phương thức (bảng D161);
  2. kiểm `properties.hasHashSecret()` (503 nếu thiếu);
  3. tìm giao dịch `PENDING` mới nhất (một truy vấn JDBC thêm vào `PaymentTransactionStore` dưới dạng phương thức mới `findLatestPending(paymentId)` trả `Row` kèm `expires_at`; **không đổi** các phương thức có sẵn); kiểm hết hạn bằng `Clock`;
  4. dựng tham số đúng như VNPay gửi IPN: `vnp_TmnCode` = `MockPaymentGateway.MOCK_TMN_CODE`, `vnp_TxnRef`, `vnp_Amount` = `amount × 100` (số nguyên, `Math.multiplyExact`), `vnp_BankCode` `NCB`, `vnp_CardType` `ATM`, `vnp_OrderInfo`, `vnp_PayDate` = `PaymentUrlBuilder.vnpDate(clock.instant())`, `vnp_TransactionNo` (số, lấy từ id giao dịch), và theo kết quả: thành công `vnp_ResponseCode=00`, `vnp_TransactionStatus=00`; thất bại `vnp_ResponseCode=24` (khách hủy), `vnp_TransactionStatus=02`;
  5. ký bằng `VnpaySigner.sign(params, properties.vnpay().hashSecret())`, thêm `vnp_SecureHash`;
  6. gọi **`VnpayIpnService.process(params)` trong cùng tiến trình** (bean sẵn có, không HTTP vòng ngoài, không `RestTemplate`/`WebClient`/Feign): đi qua đúng kiểm chữ ký, đối chiếu số tiền, `PaymentResultService.apply`, outbox và một dòng `vnpay_ipn_logs`.
- **Không có đường cập nhật riêng**: `MockPaymentService` **không** có câu `UPDATE`/`INSERT` nào vào `payments`, `payment_transactions`, `outbox_events` (FR-138 của 011 giữ nguyên: chỉ `PaymentResultService.apply` ghi). Test cấu trúc `MockPaymentServiceStructureTest` chốt điều này (không `JdbcTemplate.update` trong lớp; chỉ phụ thuộc `PaymentRepository`, `PaymentTransactionStore`, `VnpayIpnService`, `PaymentProperties`, `Clock`).
- **Khóa ký**: chỉ đọc từ `PaymentProperties` (nguồn là `VNPAY_HASH_SECRET`); không ghi log, không đưa vào thông báo lỗi; `NoSecretLeakTest` (011) mở rộng một ca chạy đường Mock rồi quét log.
- **Giao dịch**: `complete` **không** `@Transactional` (IPN tự mở giao dịch bằng `TransactionTemplate`); các truy vấn đọc trước đó là tự commit.
- **Phương án loại**: gọi `PaymentResultService.apply` trực tiếp (bỏ qua kiểm chữ ký và nhật ký IPN: mất giá trị "đi qua đúng luồng IPN có chữ ký" mà Q1 đã chốt, và để lại một đường ghi thứ hai).

### D165. Biến môi trường đổi địa chỉ gốc Mock: `PAYMENT_MOCK_PAY_URL`

- **Quyết định**: `application.yml` `app.payment.mock.pay-url: ${PAYMENT_MOCK_PAY_URL:https://mock.vnpay.invalid/paymentv2/vpcpay.html}` (**mặc định ở `application.yml` không đổi**). Thêm vào `docker-compose.yml` (khối `payment-service`, cạnh `PAYMENT_MOCK_REFUND_MODE`) dòng `PAYMENT_MOCK_PAY_URL: ${PAYMENT_MOCK_PAY_URL:-http://localhost:5173/thanh-toan/cong-gia-lap}`: **mặc định ở compose là trang Mock của giao diện** (sinh viên chốt, xem D185). `.env.example` ghi chú rõ hai mặc định khác nhau. Địa chỉ trang Mock: `http://localhost:5173/thanh-toan/cong-gia-lap` (cổng 5173 khớp CORS và `VNPAY_RETURN_URL` mặc định).
- **Giá trị mặc định ở `application.yml` KHÔNG đổi**: giữ `https://mock.vnpay.invalid/...`. Lý do: `PaymentConfigDefaultsTest` (dòng 46–47) và `MockPaymentGatewayTest` chốt giá trị này, và "hợp đồng cũ không đổi" (yêu cầu bắt buộc 1). Chạy payment-service từ IDE muốn demo bằng trình duyệt thì đặt biến `PAYMENT_MOCK_PAY_URL`; chạy bằng container thì không cần đặt (compose đã mặc định trang Mock).
- **Phương án loại**: đổi mặc định ở `application.yml` sang địa chỉ trang Mock (phải sửa hai test 011 và đổi hành vi mặc định của một tính năng đã đóng). Đã chốt ở D185.
- **Kiểm thử**: `PaymentConfigDefaultsTest` thêm một ca: đặt thuộc tính hệ thống `PAYMENT_MOCK_PAY_URL` thì `mock().payUrl()` đổi theo; không đặt thì vẫn là địa chỉ `.invalid` (test cũ giữ nguyên).

### D166. `paymentRemainingSeconds` (Q3 = C)

- **Quyết định**: thêm trường `Long paymentRemainingSeconds` vào `PaymentStatusResponse`, **ngay sau `paymentDeadline`** (chỉ thêm; thứ tự các trường cũ không đổi). `PaymentQueryService.get` tính: khi `method = VNPAY` và `status = PENDING` và `paymentDeadline != null` thì `max(0, Duration.between(clock.instant(), paymentDeadline).getSeconds())`; mọi trường hợp khác `null` (COD, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`). Thân `PREPARING` không có trường này.
- **Theo mẫu**: `OrderDetailMapper.remainingSeconds` của 008 (`Duration.between(...).getSeconds()` cắt phần thập phân, tối thiểu 0, `null` khi không chờ). Cùng quy ước nên `anchorFromRemaining` ở giao diện dùng chung.
- **Đồng hồ**: tiêm bean `Clock` (có sẵn ở `ClockConfig`) vào `PaymentQueryService`; constructor đổi nhưng chỉ được `@Autowired` (không có `new PaymentQueryService` trong mã hay test, đã grep).
- **Không đổi**: các trường cũ, mã lỗi, `PaymentLinkResponse`, `PaymentPreparingResponse`. `PaymentQueryServiceTest.noSecretFieldIsExposed` chỉ liệt kê thành phần của `LatestTransaction` và `RefundSummary` nên không bị ảnh hưởng.
- **Vì sao ở `GET /payments`, không ở `OrderDetail`**: Q3 = C. `OrderDetail` giữ nguyên (không đổi order-service). Hệ quả: danh sách đơn phải gọi payment-service cho từng đơn VNPAY đang "Chờ thanh toán" trong trang (D173).
- **Giới hạn đã biết**: số giây chỉ chính xác đến lần hỏi gần nhất (giao diện neo vào đồng hồ đơn điệu rồi hỏi lại mỗi 5 giây, nên lệch tối đa vài giây khi tab vừa hiện lại); server vẫn là bên quyết định hủy (hạn + ân hạn G).

---

## B. Trang Mock và trang kết quả

### D167. Trang Mock `/thanh-toan/cong-gia-lap`

- **Đường dẫn**: `/thanh-toan/cong-gia-lap` ("cổng giả lập"): nằm dưới `/thanh-toan` nên `roles.ts` (`CUSTOMER_SECTIONS`) đã chặn theo `CUSTOMER` và `RequireAuth` đã quay lại sau đăng nhập; **không sửa `roles.ts`**, chỉ thêm hai đường vào `accessMatrix.test.ts`. Ghi vào `contracts/ui-routes-delta.md` và thêm một dòng vào bảng mục 2.1 của `docs/frontend-quy-luat-giao-dien.md` (mục 10 của quy luật: "Muốn thêm trang thì hỏi trước": sinh viên đã chốt ở Q1 = A, plan chỉ chọn tên đường).
- **Dữ liệu**: mã đơn từ `sessionStorage` (D171), số tiền và mã đơn hiển thị từ `GET /payments/orders/{orderId}` (D169). **Không** đọc, không phân tích, không hiển thị bất kỳ tham số nào trên địa chỉ (kể cả `vnp_Amount`, `vnp_TxnRef`); liên kết Mock do backend dựng vẫn kèm `vnp_*` đã ký vì dùng chung `PaymentUrlBuilder`, và trang bỏ qua hết.
- **Không có tên quán và thời gian còn lại** (liên kết không chứa tên quán; không lấy giờ máy khách): chỉ hiện mã đơn, số tiền, và đồng hồ đếm ngược **khi** `GET /payments` có `paymentRemainingSeconds` (cùng thành phần `PaymentCountdown` của P2); không đoán.
- **Hành vi**: hai nút. "Thanh toán thành công" (chính) và "Thanh toán thất bại" (phụ) gọi `POST .../mock-result` với `outcome` tương ứng; khóa cả hai khi đang gửi (FR-505); thành công (`200`, `ipnRspCode` `00` hoặc `02`) → `navigate("/thanh-toan/ket-qua", { replace: true })` **không kèm tham số** (trang kết quả chỉ cần `sessionStorage`); lỗi → câu theo mã (ngữ cảnh `mockPayment`, `contracts/error-messages-delta.md`), nút giữ được để thử lại.
- **Khi chạy chế độ `vnpay`**: đường Mock không tồn tại → bấm nút nhận `404 NOT_FOUND` → trang hiện khối thông tin cố định "Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật." kèm nút "Xem đơn của tôi" (đề xuất của yêu cầu bắt buộc 2). Thực tế khách không tới trang này vì liên kết trỏ `vnpayment.vn`; trang vẫn được đăng ký ở mọi bản build (một trang nhỏ, không lazy) vì "tồn tại" là điều kiện của backend, không phải của gói giao diện. Không dùng `import.meta.env.DEV` để loại (làm `npm run build` + preview mất đường Mock).
- **Không có mã đơn trong `sessionStorage`**: "Không xác định được đơn" (như trang kết quả) + "Xem đơn của tôi".
- **Phương án loại**: thăm dò (`GET`) xem Mock có bật để ẩn nút từ đầu (thêm một đường backend thứ hai, trái "đúng hai thay đổi"); loại trang khỏi bản phát hành (xem trên).

### D168. Trang kết quả `/thanh-toan/ket-qua`: ghép hai lời gọi và suy trạng thái (Q8 = A)

- **Hai nguồn**: (1) `usePayment(orderId)` (`GET /payments/orders/{orderId}`) là **nguồn duy nhất quyết kết quả thanh toán**; (2) `useOrderDetail(orderId)` (hook đã có của 009, `GET /orders/{orderId}`, làm mới 5 giây khi đơn chưa cuối) **chỉ để hiển thị** tên quán, trạng thái đơn (huy hiệu), lý do hủy; không bao giờ đổi trạng thái trang giữa "thành công/thất bại" của (1).
- **Lỗi lời gọi đơn** (mạng, 5xx, 404): trang vẫn hiện kết quả từ (1), **bỏ** hai dòng "Quán", "Trạng thái" và không dùng lý do hủy (US1-15, US1-17); không hiện lỗi cho phần này. Test: `PaymentResultPage` với `GET /orders` lỗi vẫn hiện "Thanh toán thành công" kèm số tiền.
- **Bảng suy trạng thái** (hàm thuần `deriveResultView(pendingId, payment, order, window)` ở `features/payments/resultView.ts`; thứ tự ưu tiên từ trên xuống):

| # | Điều kiện | Trạng thái trang | Thành phần chính |
|---|---|---|---|
| 1 | không có mã đơn ghi nhớ | `unknownOrder` | "Không xác định được đơn cần xem kết quả", nút "Xem đơn của tôi" |
| 2 | GET payments đang tải lần đầu | `loading` | khung xương |
| 3 | `404 PAYMENT_NOT_FOUND` | `notFound` | "Không tìm thấy thanh toán của đơn này", nút "Xem đơn của tôi" |
| 4 | lỗi khác của GET payments (chưa có dữ liệu) | `error` | `ErrorState` + "Thử lại" |
| 5 | `paymentStatus ∈ {PREPARING, PENDING}` và `paymentRemainingSeconds = 0` | `expiring` | "Đã quá hạn thanh toán. Đơn sắp tự hủy." (tiếp tục hỏi trong cửa sổ) |
| 6 | `PREPARING`/`PENDING`, trong cửa sổ 60 giây | `confirming` | vòng quay "Đang xác nhận thanh toán" |
| 7 | `PREPARING`/`PENDING`, hết cửa sổ | `stalled` | thông báo + "Kiểm tra lại" + liên kết tới đơn |
| 8 | `REFUNDED`, hoặc (`PAID` và (`refund ≠ null` hoặc đơn `CANCELLED`)) | `paidButCancelled` | "Đã nhận thanh toán nhưng đơn đã bị hủy; tiền sẽ được hoàn" + liên kết tới chi tiết đơn (P3) |
| 9 | `PAID` | `paid` | "Thanh toán thành công" |
| 10 | `FAILED` | `failed` | "Thanh toán không thành công", đơn đã hủy, chưa bị trừ tiền |
| 11 | `CANCELLED` và lý do hủy của đơn = `PAYMENT_TIMEOUT` | `expired` | "Đơn đã quá hạn thanh toán và bị hủy" |
| 12 | `CANCELLED` và lý do hủy = `CUSTOMER_CANCELLED` | `cancelledByYou` | "Bạn đã hủy đơn này" |
| 13 | `CANCELLED`, lý do khác hoặc chưa đọc được đơn | `cancelled` | "Đơn đã bị hủy" chung, không đoán lý do |

  Thứ tự 5 trước 6: hạn đã về 0 nghĩa là không còn hy vọng hợp lý, nhưng vẫn hỏi lại cho tới khi server hủy (có thể IPN đến muộn trong ân hạn G; thực tế liên kết đã hết hạn nên rất hiếm). Hàm **không nhận** địa chỉ hay tham số `vnp_`; test chứng minh bằng chữ ký hàm và bằng một ca kết xuất trang với `?vnp_ResponseCode=00&vnp_Amount=...` trong khi payments trả `FAILED`.
- **Hành động mỗi trạng thái** (FR-519): `paid` chính "Xem đơn hàng", liên kết "Về trang chủ"; `failed`, `expired`, `cancelledByYou`, `cancelled` chính "Về trang chủ", phụ "Xem đơn hàng"; `confirming`, `stalled`, `expiring` phụ "Xem đơn của tôi"/"Xem đơn hàng" (có mã đơn). **Không** có nút thanh toán ở bất kỳ trạng thái nào của trang này (thanh toán tiếp thuộc P2 ở chi tiết đơn/danh sách; FR-520). Câu chính xác: `contracts/ui-payment-states.md`.
- **Phương án loại**: gọi `GET /orders` trước rồi mới `GET /payments` (kết quả thanh toán phụ thuộc đơn: trái Q8); dùng `order.status` để quyết "thành công" (đơn có thể chưa chuyển do Kafka trễ, FR spec edge case).

### D169. Nhịp hỏi, cửa sổ chờ và ngân sách yêu cầu (yêu cầu bắt buộc 4)

- **Trang kết quả**: `refetchInterval` của `usePayment`: **2 giây** khi `paymentStatus ∈ {PREPARING, PENDING}` **và** cửa sổ chưa hết; cửa sổ **60 giây** tính từ lúc trang gắn (hoặc từ lần bấm "Kiểm tra lại") bằng `performance.now()` (đồng hồ đơn điệu, không dùng giờ máy khách; đây là hạn chờ phía giao diện, không phải hạn thanh toán); một `setTimeout` đặt cờ `windowExpired` để giao diện chuyển `stalled` đúng lúc, không đợi lần hỏi kế. `refetchIntervalInBackground: false` và `refetchOnWindowFocus` bật khi còn hỏi: tab ẩn thì không gửi, tab hiện lại thì hỏi ngay (FR-518). "Kiểm tra lại" = một `refetch` rồi mở cửa sổ 60 giây mới.
- **Bắt đầu thanh toán, `PREPARING`** (D172): thử lại theo `retryAfterSeconds` kẹp trong `[1, 5]` giây, **tổng tối đa 15 giây**.
- **Chi tiết đơn** (D174): đơn "Chờ thanh toán": `usePayment` 5 giây (để đếm ngược neo lại và biết khi nào trả); khi có khối hoàn tiền đang xử lý: 5 giây; còn lại hỏi một lần.
- **Danh sách đơn** (D173): mỗi hàng "Chờ thanh toán" có `usePayment` 5 giây; chính danh sách làm mới 5 giây khi trong trang có đơn "Chờ thanh toán".
- **Ngân sách yêu cầu mỗi giây** (Gateway: nạp lại 10/giây, dồn tối đa 20, cùng một khóa người dùng; trường hợp xấu nhất):

| Màn hình | Yêu cầu định kỳ | Tối đa mỗi giây |
|---|---|---|
| Trang kết quả (đang chờ) | payments 2 giây + đơn 5 giây | 0,5 + 0,2 = **0,7** |
| Đang lấy liên kết (`PREPARING`) | một `POST` mỗi ≥ 2 giây, trong 15 giây | **0,5** |
| Chi tiết đơn VNPAY chờ thanh toán | đơn 5 giây + payments 5 giây | **0,4** |
| Danh sách, trang có 10 đơn chờ thanh toán (hiếm: đơn sống ≤ ~10,5 phút) | danh sách 5 giây + 10 hàng × 5 giây | 0,2 + 2,0 = **2,2** |
| Trang Mock | một `GET` khi mở, một `POST` khi bấm | ≈ 0 |

  Cộng hai tab xấu nhất (danh sách 10 đơn chờ + kết quả): **2,9 yêu cầu/giây**, dưới 10 rất xa. **Đợt đầu** khi mở danh sách có 10 hàng chờ: 1 + 10 + `GET /cart` + `GET /orders` ≈ 12 yêu cầu trong một lúc, dưới sức dồn 20; nếu vẫn có `429`, mỗi hàng hiện "Chưa tải được hạn thanh toán" và tự thử ở nhịp 5 giây sau (D173), không nhân thêm yêu cầu. Truy vấn payments đặt `retry: false` cho hàng danh sách (tránh nhân lên khi lỗi).
- **Phương án loại**: WebSocket/SSE (ngoài phạm vi, không có); hỏi payments 1 giây ở trang kết quả (không cần: IPN thật ~2 giây ở smoke, đo ở 011); một đường danh sách "thanh toán của các đơn tôi" (đổi backend, trái "đúng hai thay đổi").

### D170. Chuyển cả trang sang liên kết thanh toán mà không để lọt liên kết (SC-009, yêu cầu bắt buộc 5)

- **Quyết định**:
  - `createPaymentLink(orderId)` (Axios, `POST .../payment-link`) trả về cho **người gọi duy nhất** là `useStartPayment`; liên kết là biến cục bộ của hàm async, đi thẳng tới `gatewayNavigator.go(url)` rồi **không** được gán vào state React, `useRef`, bộ nhớ đệm truy vấn, `useMutation` (bộ nhớ đệm mutation giữ `data` đến 5 phút), trạng thái định tuyến, địa chỉ trang, `console`, hay bất kỳ bộ nhớ trình duyệt nào.
  - `gatewayNavigator` ở `features/payments/gatewayNavigator.ts`: `go(url)` kiểm `new URL(url)` (chỉ `https:` hoặc `http:`, nếu khác thì ném lỗi, **không** chuyển), rồi `window.location.assign(url)`; không `window.open`, không `navigate()` của React Router (tránh để liên kết vào `history.state` hay vị trí). Có đối tượng thay thế được trong test.
  - Trước khi chuyển: `rememberPendingOrder(orderId)` (D171) **đồng bộ**, rồi mới `go`.
  - Axios: `createPaymentLink` không đặt `transformResponse` tùy biến, không log; lỗi đi qua `normalizeAxiosError` (không chứa thân phản hồi thành công).
  - Truy vấn: `["payment", userId, orderId]` chỉ lưu kết quả của **GET** (không chứa liên kết).
  - Sau `go`: trạng thái "đang chuyển" khóa nút đến khi trình duyệt rời trang; nếu trình duyệt phục hồi trang từ bộ nhớ lui/tiến (bfcache) khi khách bấm Back, sự kiện `pageshow` với `persisted = true` đưa trạng thái về rảnh để khách thử lại (D172).
- **Cách chứng minh tự động** (SC-009; chi tiết D179):
  1. `useStartPayment.test.tsx`: liên kết giả `https://gateway.test.invalid/pay?token=<UUID ngẫu nhiên mỗi lần chạy>` (không phải liên kết thật, không lưu trong tệp test dưới dạng cố định); sau khi chạy: `go` nhận đúng một lần với đúng giá trị; chuỗi hóa **toàn bộ** `localStorage`, `sessionStorage`, `queryClient.getQueryCache().getAll()`, `getMutationCache().getAll()`, mọi lệnh gọi `console.log/info/warn/error/debug` (bằng `vi.spyOn`), vị trí và `history.state` của `MemoryRouter`: **không** chứa token.
  2. `paymentUrlHygiene.test.ts` (kiểm tĩnh, đọc mã nguồn bằng `node:fs`): trong `features/payments/**` và `features/orders/**` (không tính tệp `*.test.*`): `sessionStorage.`/`localStorage.` chỉ xuất hiện trong `pendingOrder.ts` (và `session` của 003 ở nơi khác, ngoài hai thư mục này); không có `console.`; `paymentUrl` chỉ xuất hiện ở `api/types.ts`, `api/paymentsApi.ts`, `hooks/useStartPayment.ts`; `createPaymentLink` không nằm trong `useMutation(` (kiểm bằng biểu thức chính quy trên cả tệp).
  3. Quét `frontend/src` tệp test: không có chuỗi `vpcpay.html?` hay `vnp_SecureHash=` (liên kết thật có dạng đó).
  4. Kiểm tay (quickstart mục 6): DevTools → Application → Storage, và tab Network chỉ có `payment-link` trả liên kết một lần.
- **Phương án loại**: lưu liên kết để "mở lại" (trái FR-513); mở cổng ở tab mới (trái FR-533, mất `sessionStorage` chia sẻ theo tab với cách `window.open` kiểu mới và khó kiểm soát); `useMutation` rồi đọc `data` (xem trên); `<form method="get" action=url>` (thêm một đường lọt liên kết vào DOM).

### D171. Mã đơn chờ kết quả ở `sessionStorage` (Q2 = A)

- **Quyết định**: tệp `features/payments/pendingOrder.ts`: khóa `giaodoan.payment.pendingOrder.v1`; giá trị **chỉ** là chuỗi số thập phân của mã đơn (`/^[1-9]\d{0,15}$/`, như `parseOrderId` của chi tiết đơn); `rememberPendingOrder(id)` ghi (đè giá trị cũ), `readPendingOrder()` đọc rồi kiểm lại bằng cùng biểu thức (giá trị hỏng, lạ, âm, chuỗi chứa chữ → `null`), `sessionStorage` không dùng được (chế độ riêng tư chặn, ném lỗi) → bắt lỗi, trả `null`/bỏ qua ghi và **vẫn chuyển cổng** (khách rơi về "Đơn của tôi" khi quay lại).
- **Không xóa** khi vào trang kết quả (tải lại trang vẫn thấy cùng kết quả, US1-19). Ghi đè ở mỗi lần chuyển cổng; không xóa khi đăng xuất (mã đơn của khách khác chỉ gây `404 PAYMENT_NOT_FOUND`, không lộ dữ liệu). Phạm vi `sessionStorage` là một tab: mở trang kết quả ở tab khác thì mất (kịch bản "không xác định được đơn").
- **Không lưu** liên kết, tên quán, số tiền (D170). Khóa mới `v1` để đổi dạng sau không đọc nhầm.

### D172. Bắt đầu thanh toán: máy trạng thái, `PREPARING`, khóa nút, bfcache

- **Quyết định**: hook `useStartPayment()` ở `features/payments/hooks/useStartPayment.ts`, giữ trạng thái `idle | creating | preparing | redirecting | failed | timedOut` trong `useState`, và **một lời hứa đang chạy** trong `useRef` (lời gọi thứ hai khi đang chạy trả lại đúng lời hứa đó, không gửi thêm yêu cầu, theo mẫu `usePlaceOrder`). Hàm `start(orderId)`:
  1. `POST .../payment-link` (cố gắng một lần);
  2. thân `201` (có `paymentUrl`) → `rememberPendingOrder` → `gatewayNavigator.go` → trạng thái `redirecting` (giữ khóa);
  3. thân `200` `PREPARING` → chờ `clamp(retryAfterSeconds, 1, 5)` giây (`setTimeout`), lặp; tổng thời gian đo bằng `performance.now()` từ lần gọi đầu; quá **15 giây** → `timedOut`;
  4. lỗi → `failed` (kèm `ApiError`, và cờ `retryable`: mạng, hết giờ, `429`, `5xx`, `503 PAYMENT_NOT_CONFIGURED` thử lại được; `PAYMENT_NOT_ONLINE`, `PAYMENT_NOT_PENDING`, `PAYMENT_EXPIRED`, `PAYMENT_NOT_FOUND` thì không).
- **"Thử lại" không bao giờ đặt đơn lần hai**: `useStartPayment` không biết đến `placeOrder`; trang đặt hàng giữ `startedOrderId` (mã đơn vừa tạo) và chỉ gọi lại `start(startedOrderId)`.
- **Trang đặt hàng**: `usePlaceOrder` xóa giỏ (`EMPTY_CART`) ngay khi đơn tạo, nên `CheckoutPage` phải **thay toàn bộ nội dung** bằng bảng `PaymentStartPanel` ngay khi có `startedOrderId`, trước nhánh "giỏ hàng trống", nếu không khách thấy "Giỏ hàng trống" giữa chừng (phát hiện khi đọc `CheckoutPage` và `usePlaceOrder`). Bảng luôn nói "Đơn {mã đơn} đã được tạo" kèm đường "Xem đơn" và (khi lỗi) "Thử lại".
- **StrictMode và bấm đúp**: tự khởi động ở `PaymentStartPanel` bằng `useEffect` có chốt `useRef` + lời hứa đang chạy, nên hai lần chạy hiệu ứng ở chế độ phát triển chỉ gửi một `POST` (test). Nút "Thanh toán" (P2) khóa ngay khi bấm.
- **bfcache**: `window.addEventListener("pageshow", e => e.persisted && reset())` đưa `redirecting` về `idle`; chỉ gắn trong hook, gỡ khi hủy gắn. Không có bfcache thì sự kiện không bắn, trang nạp mới.
- **Hủy gắn giữa chừng** (khách bấm Back lúc đang chờ `PREPARING`): hủy bộ hẹn giờ, không gọi `go` khi đã hủy gắn.
- **Phương án loại**: `useMutation` (D170); `setInterval` thay `setTimeout` lặp (chồng lượt khi mạng chậm).

---

## C. Đơn chờ thanh toán và hoàn tiền

### D173. "Đơn của tôi": chip, hàng chờ thanh toán, làm mới có điều kiện (Q5 = A, Q6 = A)

- **Chip**: `ordersParams.ts`: `OrderFilterStatus` mở rộng thành toàn bộ `OrderStatus` (bỏ `Exclude<..., "PENDING_PAYMENT">`); thêm slug `"cho-thanh-toan": "PENDING_PAYMENT"` **đầu** bảng (thứ tự chip: "Tất cả", "Chờ thanh toán", "Chờ quán xác nhận", ... = tám chip gồm "Tất cả"; spec.md đã sửa chữ thành "tám chip" cho khớp, thiết kế không đổi). Slug lạ vẫn về "Tất cả".
- **Hàng đơn chờ thanh toán** (`OrderRow` tách nhánh): viền `action` và nền `action-tint` (từ `theme.css`, không màu mới); dòng "Còn mm:ss để thanh toán" (`PaymentCountdown`, D174); nút phụ "Hủy đơn" (mở hộp thoại, D175) và nút chính "Thanh toán" (`PayButton`, D172); liên kết "Xem chi tiết" giữ. Các hàng khác **không đổi** (kiểm bằng test ảnh chụp logic: cùng cấu trúc).
- **Dữ liệu**: chỉ hàng có `status = PENDING_PAYMENT` **và** `paymentMethod = VNPAY` gọi `usePayment(order.id, { poll: 5000, retry: false })`. Hàng `COD` hay trạng thái khác không bao giờ gọi payment-service (FR-514). Khi payments chưa tải: "Đang tải hạn thanh toán…" (khung xương ngắn); lỗi: "Chưa tải được hạn thanh toán" (không chặn nút "Hủy đơn", nút "Thanh toán" vẫn dùng được vì server là bên quyết định).
- **Hết hạn trong danh sách**: `paymentRemainingSeconds = 0` hoặc đồng hồ về 0 → dòng "Đã quá hạn thanh toán, đơn sắp tự hủy", ẩn "Thanh toán", giữ "Hủy đơn" (FR-536).
- **Làm mới danh sách** (sửa một điều của 009: FR-034 "danh sách không làm mới định kỳ"): `useOrders` thêm `refetchInterval: (q) => hasPendingPayment(q.state.data) ? 5000 : false` và `refetchIntervalInBackground: false`. Khi trang không có đơn "Chờ thanh toán", hành vi 009 giữ nguyên (không làm mới). Nhờ vậy hàng tự chuyển "Chờ quán xác nhận"/"Đã hủy" khi IPN đến hay đơn hết hạn mà không cần khách tải lại.
- **Phương án loại**: ẩn đơn chờ khỏi "Tất cả" hoặc chip nhóm "Đang xử lý" (đổi backend hoặc làm sai phân trang, đã chốt Q5 = A); làm mới danh sách vô điều kiện (thêm tải không cần).

### D174. Chi tiết đơn VNPAY: tiến trình, đếm ngược, giờ "Đã thanh toán"

- **Đếm ngược**: `PaymentCountdown({ remainingSeconds })` ở `features/payments/components/`, bọc `anchorFromRemaining` + `useCountdown` **hiện có** (import từ `features/orders/confirmCountdown.ts` và `components/useCountdown.ts`; không sao chép, không sửa). Neo lại mỗi lần `paymentRemainingSeconds` đổi (khóa `useCountdown` theo `expiresAt` dẫn xuất). Hai biến thể: `block` (chi tiết đơn, số lớn `mm:ss` kèm câu "Hết thời gian này đơn sẽ tự động hủy") và `inline` (danh sách, "Còn mm:ss để thanh toán"). Hết hạn: biến thể `block` hiện "Đã quá hạn thanh toán. Đơn sắp tự hủy." (không phải chữ "Đã hết hạn" của `CountdownTimer`).
- **Tiến trình đơn VNPAY** (`orderSteps(order, payment?)`, tham số thứ hai tùy chọn; **không** truyền thì kết quả giống hệt 009, giữ test cũ): đơn `paymentMethod = VNPAY` có bảy bước: "Chờ thanh toán" (mốc `createdAt`), "Đã thanh toán" (mốc `payment.paidAt`; thiếu payments thì dự phòng bằng mốc chuyển sang `PENDING_CONFIRMATION` trong `timeline`), rồi năm bước của 009 trong đó "Chờ quán xác nhận" lấy mốc **lần chuyển sang `PENDING_CONFIRMATION` trong `timeline`** (với đơn COD vẫn `createdAt`). Trạng thái từng bước: theo `order.status` như 009; "Đã thanh toán" là `done` khi đơn đã qua `PENDING_PAYMENT` mà không phải do thanh toán thất bại/quá hạn (có `paidAt` hoặc đã có bước sau), `todo` ngược lại. Đơn hủy: giữ các bước đã qua có mốc, rồi "Đã hủy".
- **Vì sao `paidAt` lấy từ payment-service** (yêu cầu bắt buộc 7): `OrderDetail` không có `paidAt` (chỉ `confirmedAt`...); `paidAt` của `GET /payments` là mốc IPN thành công đã ghi (`vnp_PayDate`). Hai mốc lệch nhau vài giây là bình thường.
- **`OrderProgress`**: bảng bước hiện `grid-cols-5` cố định; đổi thành `style={{ gridTemplateColumns: "repeat(N, minmax(0, 1fr))" }}` với `N = 7` cho đơn VNPAY, `N = 5` cho đơn COD (đúng như cũ); phần "extra" của bước hiện tại nhận `PaymentCountdown` khi đơn `PENDING_PAYMENT` (thay vì `ConfirmCountdown`). Mọi lớp màu giữ nguyên.
- **Nút và chữ**: đơn "Chờ thanh toán": nút phụ "Hủy đơn" và nút chính "Thanh toán {tổng từ server}" ở đáy thẻ trạng thái (ảnh 07). Câu "Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được." chỉ cho "Chờ quán xác nhận"; "Chờ thanh toán" nói "Bạn có thể hủy đơn trước khi thanh toán xong."
- **Trình tự dữ liệu**: `OrderDetailPage` gọi `usePayment(order.id, ...)` chỉ khi `order.paymentMethod = VNPAY` (FR-514). Làm mới 5 giây khi đơn "Chờ thanh toán" hoặc khi hoàn tiền chưa ở trạng thái cuối (D176); ngoài ra hỏi một lần.

### D175. Hủy đơn chờ thanh toán

- **Quyết định**: hook `useCancelOrder` (đã có) giữ nguyên; `OrderDetailPage` cho nút "Hủy đơn" khi `status ∈ {PENDING_PAYMENT, PENDING_CONFIRMATION}` (trước chỉ `PENDING_CONFIRMATION`); `OrdersPage` có nút tương ứng ở hàng chờ thanh toán (mở cùng `CancelOrderDialog`, dùng `useCancelOrder(order.id)` trong hàng; hộp thoại một thể hiện cho mỗi hàng được mở).
- **`CancelOrderDialog`**: thêm prop `awaitingPayment?: boolean`. `true`: mô tả "Đơn này chưa thanh toán nên bạn hủy được. Nếu bạn đã trả tiền ở cổng thanh toán, tiền sẽ được hoàn lại. Đơn đã hủy không khôi phục lại được."; không truyền thì mô tả 009 giữ nguyên ("Quán chưa xác nhận nên bạn vẫn hủy được...").
- **Lỗi** `409 INVALID_STATUS_TRANSITION` (đơn vừa được trả/hủy): hộp thoại đóng, hiện câu của server, làm mới đơn (hành vi hook sẵn có).
- **Sau khi hủy**: huy hiệu "Đã hủy" lý do "Bạn đã hủy đơn"; payments đổi `CANCELLED` (qua `OrderCancelled`, Kafka, vài giây). Nếu khách đã trả ở cổng trước đó, khối hoàn tiền xuất hiện ở lần hỏi kế (D176).

### D176. Khối hoàn tiền và nhãn (FR-551–FR-555)

- **Nhãn**: `lib/status.ts` thêm domain `refund` (3 giá trị: `PENDING` "Đang hoàn tiền" tông `info-light`; `SUCCESS` "Đã hoàn tiền" tông `info-light` như `payment.REFUNDED`; `FAILED` "Chưa hoàn được" tông `danger`) và tên nhóm trong `STATUS_DOMAIN_TITLES`; cập nhật chú thích đầu tệp ("29 nhãn" → "32 nhãn") và bảng mục 6 của quy luật giao diện (một dòng "Hoàn tiền (`refunds.status`, thêm ở tính năng 012)"). Lý do đặt `danger` cho `FAILED`: tiền khách đang kẹt, cần người xử lý (ảnh 09 đỏ); giữ "Đã hủy" xám của đơn.
- **Quy tắc hiển thị** (hàm thuần `refundView(order, payment)` ở `features/payments/refundView.ts`):

| Điều kiện | Kết quả |
|---|---|
| đơn không phải VNPAY, hoặc chưa có dữ liệu payments | không có khối |
| `refund.status = FAILED` | `failed` |
| `refund.status = SUCCESS`, hoặc `paymentStatus = REFUNDED` | `success` |
| `refund.status = PENDING`, hoặc (`order.status = CANCELLED` và `paymentStatus = PAID` và `refund = null`) | `pending` |
| còn lại (kể cả `paymentStatus ∈ {FAILED, CANCELLED}` không có lệnh hoàn) | không có khối; thẻ hủy nói "Bạn chưa bị trừ tiền cho đơn này." **chỉ khi** `paymentStatus ∈ {FAILED, CANCELLED}` và `latestTransaction.status ≠ SUCCESS` |

  Số tiền = `payment.amount` (từ server). `refund.reason = LATE_PAYMENT` thêm câu "Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại."
- **Lời nhắn `failed`** (Q7): "Bạn đã thanh toán {số tiền} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn {mã đơn}." Không liên kết, không số điện thoại, không kênh hỗ trợ, không hứa thời gian (test chữ: kết xuất khối ở ba trạng thái, kiểm không có thẻ `a`, không có chuỗi "phút", "giờ", "ngày", "liên hệ", "hỗ trợ").
- **Làm mới**: `usePayment` 5 giây khi `refundView` là `pending` hoặc khi `order.status = CANCELLED` và `paymentStatus = PAID`; dừng ở `success`/`failed`/không khối. Lỗi hỏi lại: dòng nhỏ "Chưa tải được thông tin hoàn tiền, sẽ thử lại", **không** hiện "chưa hoàn được" (US3-11).
- **Giới hạn**: không hỏi tiếp sau khi đơn hủy với payments `CANCELLED`/`FAILED` (một khoản tiền về muộn trong vài giây sau đó chỉ hiện khi khách tải lại); ghi ở D184.

### D177. Câu lỗi tiếng Việt (FR-508)

- **Quyết định**: `lib/commerceErrors.ts` thêm ba ngữ cảnh vào `CommerceContext`: `payment` (lấy liên kết, nút "Thanh toán"), `paymentStatus` (GET payments), `mockPayment` (đường Mock); thêm năm mã `PAYMENT_*` vào `KNOWN_CODES` (để mã lạ vẫn rơi về `messageFor` của 003). Bảng câu ở [contracts/error-messages-delta.md](contracts/error-messages-delta.md). `lib/errors.ts` không đổi.
- **Nơi hiển thị**: `PaymentStartPanel` (lỗi lấy liên kết), `PayButton` (lỗi dưới nút, tại hàng/chi tiết đơn), `PaymentResultPage` (`ErrorState`), `MockGatewayPage`.
- **Mã `PAYMENT_METHOD_NOT_SUPPORTED`** (008): vẫn không thể xảy ra sau 012; hằng "không thể xảy ra vì giao diện chỉ gửi COD" ở chú thích `placeOrderMessage` sửa thành "không còn phát" cho đúng (sửa chữ trong chú thích, không đổi hành vi).

---

## D. Mã 009 phải sửa nhỏ

### D178. Danh sách sửa nhỏ (Điều kiện cho plan 3; mỗi mục ghi tệp và lý do)

| # | Tệp | Sửa gì | Lý do |
|---|---|---|---|
| 1 | `features/orders/api/types.ts` | `PlaceOrderBody.paymentMethod: "COD" \| "VNPAY"` (dùng lại kiểu `PaymentMethod`) | FR-511 |
| 2 | `features/orders/checkoutSchema.ts` | `toPlaceOrderBody(values, expectedTotal, paymentMethod = "COD")` ghi `paymentMethod` theo tham số | FR-511; mặc định giữ test cũ |
| 3 | `features/orders/components/CheckoutForm.tsx` | thay ô COD cố định bằng hai lựa chọn COD/VNPay có mô tả; prop `paymentMethod` và `onPaymentMethodChange` (trạng thái do trang giữ vì nút ở cột phải); đổi qua lại không xóa giá trị đã nhập | FR-511, US1-1..3 |
| 4 | `features/orders/pages/CheckoutPage.tsx` | giữ `paymentMethod`; nút chính "Thanh toán qua VNPay · {tổng}" khi chọn VNPay; câu dưới nút theo phương thức; `startedOrderId` thay toàn bộ nội dung bằng `PaymentStartPanel`; `placed` + VNPAY không `navigate` | US1-3..7, D172 |
| 5 | `features/orders/hooks/usePlaceOrder.ts` | **không đổi mã**; chỉ sửa chú thích "Đặt hàng COD" → "Đặt hàng (COD hoặc VNPAY)" và thêm ca test VNPAY | thân đã nhận mọi `PlaceOrderBody` |
| 6 | `features/orders/orderAttempt.ts` | **không đổi mã**; thêm test: đổi phương thức làm đổi dấu vân tay → khóa mới (FR-511) | `fingerprint` đã gồm mọi trường |
| 7 | `features/orders/ordersParams.ts` | `OrderFilterStatus = OrderStatus`; thêm slug `cho-thanh-toan` đầu bảng; sửa chú thích "Không có `PENDING_PAYMENT`" | FR-531, D173 |
| 8 | `features/orders/hooks/useOrders.ts` | `refetchInterval` có điều kiện 5 giây khi trang có đơn "Chờ thanh toán" | D173 (sửa FR-034 của 009 có chủ đích) |
| 9 | `features/orders/pages/OrdersPage.tsx` | hàng chờ thanh toán (D173); chip nhận thêm "Chờ thanh toán" tự động từ `ORDER_FILTER_STATUSES` | FR-531..533 |
| 10 | `features/orders/pages/OrderDetailPage.tsx` | `usePayment` cho đơn VNPAY; nút "Hủy đơn" cho `PENDING_PAYMENT`; nút "Thanh toán"; `PaymentCountdown`; `RefundCard`; truyền `payment` cho tiến trình; câu hủy theo trạng thái | US2, US3 |
| 11 | `features/orders/orderSteps.ts` | tham số thứ hai `payment?`; bước VNPAY (D174) | FR-535 |
| 12 | `features/orders/components/OrderProgress.tsx` | số cột theo bước; `currentExtra` nhận đếm ngược thanh toán | FR-535 |
| 13 | `features/orders/components/CancelOrderDialog.tsx` | prop `awaitingPayment` đổi mô tả | FR-534 |
| 14 | `features/orders/paymentLine.ts` | **không đổi** (đã ra "VNPay · Chưa thanh toán/Đã thanh toán/Đã hoàn tiền"); thêm test ca `PENDING_PAYMENT` | FR-551 |
| 15 | `lib/commerceErrors.ts` | D177 | FR-508 |
| 16 | `lib/status.ts` | domain `refund` (D176) | FR-503, FR-553 |
| 17 | `app/router.tsx` | hai đường: `thanh-toan/ket-qua` (`PaymentResultPage`), `thanh-toan/cong-gia-lap` (`MockGatewayPage`) trong nhóm `RequireAuth → RequireRole CUSTOMER → CustomerLayout` | FR-509, D167 |
| 18 | `app/guards/accessMatrix.test.ts` | thêm hai đường vào ma trận (kiểm `isGuardedPath`, `canAccess` đã phủ `/thanh-toan/...`); **không sửa `roles.ts`** | D167 |
| 19 | `layouts/CustomerFooter.tsx` | chữ chân trang "Thanh toán khi nhận hàng (COD)" → "Thanh toán COD hoặc VNPay" | FR-507 (không hứa/ngầm nói sai) |
| 20 | `features/restaurants/pages/HomePage.tsx` (dòng 61) | "Thanh toán khi nhận hàng." → "Thanh toán khi nhận hàng hoặc qua VNPay." | FR-507 |
| 21 | `dev/DevComponentsPage.tsx` | thêm trạng thái của `RefundCard`, `PaymentCountdown`, huy hiệu hoàn tiền (một khối) | quy luật 11: xem được trước khi gắn vào trang |
| 22 | `docs/frontend-quy-luat-giao-dien.md` | bảng mục 2.1 thêm `/thanh-toan/cong-gia-lap`; mục 6 thêm nhãn hoàn tiền; dòng "Giao diện khách của 009 chỉ cho chọn COD" ở mục phương thức thanh toán sửa lại | Điều kiện cho plan 2 |

Mọi sửa nằm trong các tệp trên; `tasks.md` liệt kê từng tệp thành task.

---

## E. Kiểm thử, dữ liệu, Phase

### D179. Chiến lược kiểm thử (FR-573, SC-012; yêu cầu bắt buộc 8)

**Mốc giữ xanh** (ngày 2026-12-16): frontend `npm test` 542 test; `npm run lint` 0 lỗi; `npm run build` đạt (cảnh báo gói > 500 kB có từ trước). payment-service: 560 test (`./mvnw -pl payment-service test`, cần Docker chạy cho Testcontainers). Kết quả đo lại ở T đầu của Phase nền, ghi vào `ket-qua.md`.

**Frontend (Vitest 5.1.0, jsdom, adapter Axios giả `src/test/mockAdapter.ts`; theo D122 ưu tiên test logic, thêm test thành phần ở nơi spec đòi):**

| Tệp test (mới trừ khi ghi "thêm") | Chứng minh |
|---|---|
| `lib/commerceErrors.test.ts` (thêm) | ba ngữ cảnh, năm mã `PAYMENT_*` đều ra câu tiếng Việt riêng, mạng/429/5xx rơi về câu chung, mã lạ không trả chuỗi rỗng (FR-508, SC-006) |
| `lib/status.test.ts` | ba nhãn hoàn tiền và tông; giá trị lạ rơi về trung tính |
| `features/payments/pendingOrder.test.ts` | ghi/đọc đúng; giá trị hỏng/lạ/âm/chữ → `null`; `sessionStorage` ném lỗi vẫn không làm hỏng; chỉ lưu số nguyên (FR-516) |
| `features/payments/resultView.test.ts` | bảng 13 hàng của D168 (mỗi hàng một ca), thứ tự ưu tiên, `expiring`, `stalled`, chữ ký hàm không nhận địa chỉ |
| `features/payments/pages/PaymentResultPage.test.tsx` | tham số `vnp_*` trên địa chỉ bị bỏ qua (cố tình ngược với payments); `GET /orders` lỗi vẫn hiện kết quả; không có mã đơn; hỏi 2 giây trong 60 giây (đồng hồ giả), tab ẩn không hỏi, "Kiểm tra lại"; không có nút thanh toán; không có chữ "giỏ hàng" ở màn thất bại (SC-006) |
| `features/payments/hooks/usePayment.test.tsx` | khóa theo `userId`; nhịp hỏi và dừng ở trạng thái cuối; lỗi 404 |
| `features/payments/hooks/useStartPayment.test.tsx` | `PREPARING` thử lại theo gợi ý kẹp `[1,5]` giây, dừng sau 15 giây (đồng hồ giả); một `POST` khi bấm nhiều lần và khi StrictMode; lỗi theo mã, `retryable`; "Thử lại" chỉ gọi lại `payment-link`, không `POST /orders` (SC-005); `pageshow persisted` đưa về rảnh; hủy gắn không gọi `go`; **SC-009** (D170, mục 1) |
| `features/payments/paymentUrlHygiene.test.ts` | kiểm tĩnh (D170, mục 2 và 3) |
| `features/payments/gatewayNavigator.test.ts` | chỉ `http(s)`; liên kết sai → ném, không chuyển |
| `features/payments/refundView.test.ts` | bảng D176 (mỗi hàng một ca); không có thẻ `a` và không có chữ bị cấm trong khối `failed` |
| `features/payments/components/RefundCard.test.tsx` | ba trạng thái, `LATE_PAYMENT`, lỗi tải phần hoàn tiền |
| `features/payments/components/PaymentCountdown.test.tsx` | neo lại khi giây đổi; hết hạn nói "Đã quá hạn thanh toán…" |
| `features/payments/pages/MockGatewayPage.test.tsx` | hai nút gọi `mock-result` đúng `outcome`; khóa khi gửi; `404 NOT_FOUND` hiện khối "không bật"; lỗi khác hiện câu theo mã; không đọc `vnp_*` |
| `features/orders/checkoutSchema.test.ts` (thêm) | `toPlaceOrderBody` mang `paymentMethod`; mặc định COD |
| `features/orders/orderAttempt.test.ts` (thêm) | đổi phương thức → khóa mới |
| `features/orders/hooks/usePlaceOrder.test.tsx` (thêm) | thân VNPAY gửi `paymentMethod: "VNPAY"`; thành công vẫn xóa giỏ |
| `features/orders/ordersParams.test.ts` (thêm) | slug `cho-thanh-toan`; về trang 1 khi đổi chip |
| `features/orders/orderSteps.test.ts` (thêm) | bước VNPAY: chờ thanh toán, đã thanh toán (mốc từ `paidAt`, dự phòng `timeline`), hủy do thất bại/quá hạn/quán từ chối; đơn COD không đổi |
| `features/orders/paymentLine.test.ts` (thêm) | ca `VNPAY` + `UNPAID`/`PAID`/`REFUNDED` |
| `features/orders/components/CancelOrderDialog.test.tsx` | mô tả theo `awaitingPayment` (và giữ chữ cũ nếu không truyền) |
| `features/orders/hooks/useOrders.test.tsx` | làm mới 5 giây chỉ khi trang có đơn chờ thanh toán; không làm mới khi không có (FR-034 giữ cho phần còn lại) |
| `features/orders/pages/OrdersPage.test.tsx` | hàng chờ thanh toán có đồng hồ, "Thanh toán", "Hủy đơn"; hàng COD và đơn khác không gọi payments (đếm lời gọi, FR-514); `429` ở một hàng không phá danh sách |
| `features/orders/pages/OrderDetailPage.test.tsx` | đơn COD không gọi payments; đơn VNPAY chờ thanh toán có đếm ngược, hai nút; hết hạn ẩn "Thanh toán"; khối hoàn tiền theo trạng thái; tự làm mới |
| `app/guards/accessMatrix.test.ts` (thêm) | hai đường mới |

Ước lượng: **khoảng 90–120 test mới** (lượt có tham số hóa tính riêng); số chính xác ghi ở `ket-qua.md`.

**payment-service (JUnit 6, Testcontainers PostgreSQL 16 và Kafka, `VnpayIntegrationTest` có `MutableClock`):**

| Lớp test | Chứng minh |
|---|---|
| `payment/PaymentRemainingSecondsTest` | VNPAY `PENDING`: `600` khi còn 10 phút, `599` khi còn 599,9 giây (cắt), `1`, `0` đúng hạn, `0` quá hạn; `null` khi `PAID`/`FAILED`/`CANCELLED`/`REFUNDED` và khi COD; thân `PREPARING` không có trường; các trường cũ không đổi (so JSON với bản mẫu 011) |
| `mock/MockPaymentControllerTest` | thành công → đúng luồng IPN: `payments PAID`, giao dịch `SUCCESS`, đúng một dòng `PaymentCompleted` ở outbox, đúng một dòng `vnpay_ipn_logs` `PROCESSED` mã `00`; thất bại → `FAILED` + `PaymentFailed`; bấm lần hai → `409 PAYMENT_NOT_PENDING`; đơn khách khác và chưa có bản ghi → `404 PAYMENT_NOT_FOUND`; COD → `409 PAYMENT_NOT_ONLINE`; hết hạn → `409 PAYMENT_EXPIRED`; thiếu khóa → `503`; `outcome` sai/thiếu thân → `400`; sai `Content-Type` → `415`; vai trò `MERCHANT`/`ADMIN` → `403`; thiếu `X-User-Id` → `401`; **thanh toán đến muộn**: đơn hủy (payments `CANCELLED`) rồi `SUCCESS` → payments `PAID` + lệnh hoàn `LATE_PAYMENT` + không `PaymentCompleted` |
| `mock/MockPaymentServiceStructureTest` | không `UPDATE`/`INSERT` riêng; phụ thuộc đúng tập lớp đã nêu (D164) |
| `mock/MockEndpointAbsentWhenVnpayTest` | `provider=vnpay`: `404 NOT_FOUND`; không có hai bean Mock; `PaymentController` có |
| `config/PaymentConfigDefaultsTest` (thêm) | biến `PAYMENT_MOCK_PAY_URL` (D165) |
| `mock/MockPaymentControllerTest` (ca "không lộ bí mật", T014 mục f) | chạy đường Mock rồi quét log, phản hồi, `vnpay_ipn_logs`: không khóa, không `vnp_SecureHash`, không `paymentUrl`. Đặt ở lớp này vì `NoSecretLeakTest` chạy ở chế độ `provider=vnpay`, nơi đường Mock không tồn tại; `NoSecretLeakTest` chỉ được chạy lại toàn bộ (T022), không thêm ca |
| `payment/PaymentTransactionStoreTest` (thêm) | `findLatestPending`: giao dịch `PENDING` mới nhất; không có → rỗng; bỏ qua `SUCCESS`/`FAILED` |

Ước lượng: **khoảng 35–45 test mới**; 560 test cũ giữ nguyên (chỉ `PaymentQueryServiceTest` có thể cần một dòng nếu so JSON đầy đủ; đã đọc: không so).

**Không** làm `giai-thich-kiem-thu.md` (giao diện; `docs/cat-giam-pham-vi.md` mục 6). **Không** đột biến cho phần giao diện.

### D180. Một đột biến thủ công duy nhất (M1) cho điều kiện "chỉ khi mock" (SC-011)

- **Mẫu**: như 011 (`tasks.md`, "Kiểm đột biến" sáu bước, mã băm tệp sau khi bỏ CR bằng `tr -d '\r' < <tệp> | git hash-object --stdin` trước, lúc đột biến, sau), quickstart mục 5.
- **M1**: trong `payment-service/src/main/java/vn/giaodoan/payment/mock/ConditionalOnMockPayment.java` đổi `havingValue = "mock"` thành `havingValue = "vnpay"` (đúng **một chỗ**). **Kỳ vọng đỏ**: `MockPaymentControllerTest` (ngữ cảnh mặc định `mock`: đường mất, mọi ca `404`) và `MockEndpointAbsentWhenVnpayTest` (ngữ cảnh `vnpay`: đường có mặt, ca `404` và ca "không có bean" trượt). Hoàn nguyên rồi chạy lại hai lớp: xanh.
- Ghi kết quả vào `tasks.md` dưới task ĐỘT BIẾN theo mẫu dòng "Kết quả" của 011, và vào `ket-qua.md`.
- **Không có đột biến nào khác** (yêu cầu của sinh viên: một đột biến duy nhất; không đột biến thủ công cho phần giao diện).

### D181. Dữ liệu cho ảnh chụp, script, smoke (SC-010; yêu cầu bắt buộc 8)

- **Môi trường chụp**: `PAYMENT_PROVIDER=mock`, `VNPAY_HASH_SECRET` đặt bằng biến môi trường (giá trị ngẫu nhiên, không in), `PAYMENT_MOCK_PAY_URL=http://localhost:5173/thanh-toan/cong-gia-lap`, Gateway cổng 8080, frontend `npm run dev` cổng 5173; Playwright MCP chụp 1280×800 (như 009); ảnh lưu `specs/012-giao-dien-thanh-toan/anh/`, mỗi ảnh mở xem trước khi báo cáo.
- **Script dữ liệu** `scripts/seed-payment-states.ps1` (**cần sinh viên duyệt ở bước tasks**, như D121 của 009): chỉ gọi API qua Gateway (không `INSERT`), đăng nhập `mau.khach01@example.com` (mật khẩu từ `SEED_PASSWORD`, không in), tạo đơn VNPAY ở các trạng thái: (a) chờ thanh toán còn ~10 phút (hai đơn, một đã lấy liên kết); (b) đã trả → "Chờ quán xác nhận" (bằng đường Mock `SUCCESS`); (c) thanh toán thất bại (`FAILED`); (d) khách hủy khi chưa trả; (e) đã trả rồi quán từ chối → hoàn tiền (ở chế độ `accept` ra "Đã hoàn tiền"); (f) thanh toán đến muộn (khách hủy, rồi Mock `SUCCESS`) → hoàn `LATE_PAYMENT`. Nghỉ ~150 ms giữa các lời gọi; cuối script in lệnh SQL xóa đơn mẫu, không tự chạy. **Không cần khóa ký** (đường Mock thay script ký IPN).
- **Các trạng thái khó có sẵn** (cách tạo):
  - đơn quá hạn thanh toán và tự hủy "Quá hạn thanh toán": chạy order-service với `ORDER_PAYMENT_TIMEOUT=1m`, `ORDER_PAYMENT_GRACE=10s` (như `smoke-011.ps1 -Expiry`), tạo đơn rồi chờ;
  - "Đang hoàn tiền" và "Chưa hoàn được": chạy payment-service với `PAYMENT_MOCK_REFUND_MODE=fail` rồi để quán từ chối đơn đã trả: lệnh hoàn ở `PENDING` khoảng 2 phút (5 lần × 30 giây, theo `application.yml`) rồi `FAILED`; chụp "Đang hoàn tiền" trong cửa sổ đó, "Chưa hoàn được" sau đó. Đổi `PAYMENT_MOCK_REFUND_MODE=accept` cho "Đã hoàn tiền";
  - "chờ quá giới hạn" (60 giây) và hết cửa sổ `PREPARING`: dùng `page.clock` (Playwright) để tua đồng hồ giả, hoặc phản hồi giả bằng `page.route` qua `browser_run_code_unsafe`;
  - `PREPARING`, `503 PAYMENT_NOT_CONFIGURED`, `409 PAYMENT_EXPIRED`, mất mạng, `404` của đường Mock (chế độ vnpay), lỗi tải payments/đơn: **phản hồi giả của Playwright** (`page.route`), ghi rõ trong tên ảnh "(phản hồi giả)".
- **Smoke mới** `scripts/smoke-012.ps1` (nhỏ; **cần duyệt ở bước tasks**; mẫu `smoke-011.ps1`, thoát mã 0/1/2, không in khóa, không in `paymentUrl`): V0 điều kiện; V1 đơn VNPAY mới → `GET /payments` có `paymentRemainingSeconds` trong `(0, hạn]` và giảm theo thời gian; V2 `POST payment-link` → `201`; V3 `mock-result SUCCESS` → trong 10 giây đơn `PENDING_CONFIRMATION`, `PAID`; V4 `mock-result` lần hai → `409`; V5 đơn thứ hai `FAILED` → `CANCELLED`, `PAYMENT_FAILED`; V6 đơn COD: `GET /payments` có `paymentRemainingSeconds = null`; khách khác `404`; V7 (công tắc `-ExpectNoMock` khi payment-service chạy `vnpay`) `mock-result` → `404`. Chạy ở hai chế độ.
- **`smoke-011.ps1` vẫn chạy**: không sửa; trường mới chỉ thêm. Bước V0–V9 chạy lại ở chế độ `mock` trong Phase kiểm và đối chiếu kết quả với `specs/011-.../ket-qua.md`; ghi vào `ket-qua.md` của 012.
- **SC-002**: đối chiếu mọi số tiền trên ảnh với JSON phản hồi (tab Network) ở trang đặt hàng, kết quả, danh sách, chi tiết, khối hoàn tiền; ghi vào `ket-qua.md`.

### D182. Phase, thứ tự và ngưỡng tách (yêu cầu bắt buộc 9)

Chín Phase như plan.md mục "Phase triển khai". **Điểm cần quyết ở bước tasks**: ước lượng khoảng **80–95 task**; vượt ngưỡng khoảng 80 của `docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 4 thì tách tại ranh P1/P2 (spec đã dự liệu). Mỗi Phase `npm test`, `npm run lint`, `npm run build` xanh (và `./mvnw -pl payment-service test` xanh ở Phase có đổi backend) rồi **commit riêng** (sinh viên tự commit; không `git add -A`). Không tự chạy implement.

### D183. Không đổi và không thêm

- **Flyway**: không có migration mới (không đổi bảng; đường Mock chỉ đọc `payment_transactions` bằng truy vấn mới, ghi đi qua `PaymentResultService.apply`). Nếu về sau cần thì payment-service kế tiếp là `V5`.
- **Gateway, order-service, database, hợp đồng cũ**: không đổi (D163). `application.yml` của payment-service chỉ đổi một dòng thành `${PAYMENT_MOCK_PAY_URL:...}`.
- **npm/Maven**: không thêm gói. `Clock`, `JdbcTemplate`, Spring Web sẵn có.
- **Hằng số hạn**: giao diện không viết cứng "10 phút", "30 giây", "7 phút" (FR-507); chỉ `2 giây`, `60 giây`, `15 giây`, `5 giây`, `[1,5]` giây là hằng số **của giao diện** (nhịp và cửa sổ chờ), đặt tên ở `features/payments/constants.ts`.
- **Responsive/390px/PWA/WebSocket/Flash Sale/giao diện chủ quán và Admin**: ngoài phạm vi.

### D184. Hạn chế đã biết (ghi vào `ket-qua.md`)

1. **Trả hai lần ở hai liên kết** (mỗi lần "Thanh toán" là một giao dịch mới, FR-121): VNPay có thể trừ tiền hai lần, hệ thống chỉ ghi nhận một và ghi cảnh báo, không tự hoàn (011). Giao diện chỉ giảm nhầm lẫn (khóa nút, không tự lấy liên kết, không mở tab mới). Đường Mock cho phép mô phỏng (hai liên kết cùng `PENDING`, bấm `SUCCESS` hai lần → lần hai `ipnRspCode 02`), nên có thể minh họa ở demo.
2. **Mã đơn chỉ ở `sessionStorage` của một tab**: mở trang kết quả ở tab/trình duyệt khác thì "Không xác định được đơn" (dẫn tới "Đơn của tôi").
3. **Đồng hồ đếm ngược chỉ chính xác đến lần hỏi gần nhất** (≤ 5 giây khi tab vừa hiện lại; neo vào đồng hồ đơn điệu); server vẫn quyết định hủy.
4. **Sau khi đơn hủy mà payments `CANCELLED`/`FAILED`, giao diện ngừng hỏi**: nếu một khoản tiền về muộn sau đó, khối hoàn tiền chỉ hiện khi khách tải lại (D176).
5. **Mock chọn giao dịch `PENDING` mới nhất**: nếu khách có hai liên kết, bấm ở trang Mock áp cho liên kết mới nhất, không phải liên kết đã mở (chỉ ở Mock; VNPay thật gắn theo `vnp_TxnRef`).
6. **Bản phát hành chạy `vnpay` vẫn chứa trang Mock** (inert: backend trả 404, trang nói "không bật").
7. **Tám chip** (một "Tất cả" và bảy trạng thái) có thể xuống hàng ở cửa sổ hẹp hơn 1280px (ngoài phạm vi).
8. Hạn thanh toán của mô hình đã chốt (X, G, Y) là cấu hình backend; giao diện không biết giá trị.

### D185. Mặc định `PAYMENT_MOCK_PAY_URL` ở compose khác ở `application.yml` (sinh viên chốt khi duyệt plan)

- **Quyết định**: `docker-compose.yml` đặt mặc định `PAYMENT_MOCK_PAY_URL` là `http://localhost:5173/thanh-toan/cong-gia-lap`; `application.yml` giữ `https://mock.vnpay.invalid/paymentv2/vpcpay.html` (hai test của 011 khẳng định giá trị này).
- **Hệ quả**: chạy bằng container thì liên kết Mock trỏ thẳng tới trang Mock của giao diện, không cần đặt biến; chạy từ IDE hoặc test thì giữ địa chỉ `.invalid` (không phân giải, đúng hành vi 011). `.env.example` ghi chú rõ hai mặc định và nói biến chỉ có tác dụng khi `PAYMENT_PROVIDER=mock`.
- **Kiểm**: `smoke-011.ps1` chỉ đọc `vnp_Amount`, `vnp_TxnRef` và sự có mặt của `vnp_SecureHash` trong liên kết, không gọi tới host, nên vẫn chạy ở chế độ container; task T067 kiểm điều này (cần hỏi trước khi dựng lại image).
- **Tác động tài liệu**: D165, `plan.md`, `contracts/payment-api-delta.md` mục 3, `quickstart.md` mục 1 và 3, `contracts/ui-routes-delta.md` mục 3 đã sửa cho khớp.

---

## Bảng đối chiếu yêu cầu bắt buộc (của sinh viên) → quyết định

| Yêu cầu | Quyết định |
|---|---|
| 1 hình dạng đường Mock, xác thực chủ đơn, dựng và ký IPN, gọi dịch vụ IPN, điều kiện, biến môi trường, test "vnpay → 404", đột biến, Gateway | D161, D162, D163, D164, D165, D180 |
| 2 trang Mock | D167 |
| 3 hợp đồng bổ sung | `contracts/payment-api-delta.md`, `contracts/error-messages-delta.md`, `contracts/ui-routes-delta.md` (D166, D177, D167) |
| 4 ghép hai lời gọi, nhịp, ngân sách yêu cầu | D168, D169 |
| 5 chuyển cổng không lọt liên kết, kiểm thử SC-009 | D170, D171, D172, D179 |
| 6 sửa nhỏ mã 009 | D178 |
| 7 giờ "Đã thanh toán" | D174 |
| 8 kiểm thử, ảnh, dữ liệu, smoke | D179, D181 |
| 9 chia Phase | D182, plan.md |
