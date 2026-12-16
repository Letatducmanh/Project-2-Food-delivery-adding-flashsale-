# Kết quả triển khai – Giao diện thanh toán VNPay cho khách hàng (012)

Ngày bắt đầu: 2026-12-16. Nhánh: `012-giao-dien-thanh-toan`. Tệp này ghi số đo và kết quả theo từng task của `tasks.md`; mục nào chưa kiểm thì ghi "chưa kiểm".

## 1. Mốc xanh trước khi làm

### 1.1 Frontend (T004, 2026-12-16)

Chạy ở `frontend/`, trước khi sửa mã nào của 012 (chỉ đã sửa tài liệu):

| Lệnh | Kết quả |
|---|---|
| `npm test` | **542 test đạt**, 34 tệp test, 0 trượt (Vitest 5.1.0, 39,6 giây) |
| `npm run lint` | thoát `0` (oxlint, 0 lỗi) |
| `npm run build` | đạt; cảnh báo gói lớn hơn 500 kB có từ trước (`index-*.js` 779,64 kB, gzip 240,39 kB) |

Khớp mốc 542 / lint 0 / build đạt của tasks.md. `git diff --stat frontend/package.json frontend/package-lock.json` rỗng.

### 1.2 Backend (T005)

Lệnh: `.\mvnw.cmd -pl payment-service -am test` chạy từ gốc kho mã ngày 2026-12-16, Docker Desktop đã bật (Testcontainers chạy được), chưa sửa mã backend nào.

Kết quả đọc từ `payment-service/target/surefire-reports/TEST-*.xml` (49 tệp báo cáo): **560 test, 0 lỗi (failures), 0 lỗi biên dịch/chạy (errors), 3 test bị bỏ qua (skipped)**. Khớp mốc 560 của kế hoạch. Đây là mốc "trước" của payment-service; số "sau" ghi ở T023.

## 2. Phase 0 – 2: kết quả theo task (2026-12-16)

### 2.1 Frontend (T033, T034)

**T033 – test vệ sinh liên kết** (`frontend/src/features/payments/paymentUrlHygiene.test.ts`, 9 test). Xanh với mã T026–T032. Đã chèn tạm một tệp vi phạm vào `features/payments/` (một dòng `console.log`, một dòng ghi `localStorage`, một chỗ nhắc `paymentUrl` ngoài ba tệp được phép): **3 test đỏ**; xóa tệp tạm thì xanh lại. Làm lại lần hai ở `features/orders/` sau khi đổi cách quét tệp: kết quả như nhau. Tệp tạm đã xóa, không còn trong cây làm việc.

**T034 – chạy toàn bộ** ở `frontend/`:

| Lệnh | Mốc trước (T004) | Sau |
|---|---|---|
| `npm test` | 542 test, 34 tệp | **697 test đạt, 43 tệp** (+155 test, +9 tệp) |
| `npm run lint` | 0 lỗi | 0 lỗi, 0 cảnh báo |
| `npm run build` | đạt | đạt (`tsc` + Vite, `built in 1.64s`) |

`git diff --stat frontend/package.json frontend/package-lock.json` rỗng (không thêm gói npm).

### 2.2 Backend (T009 – T025)

Thứ tự test trước mã, ghi lại màu từng bước:

| Task | Test đỏ (trước mã) | Sau khi cài đặt |
|---|---|---|
| T009 → T010 | `PaymentRemainingSecondsTest` 13 test, **11 đỏ** (thiếu trường `paymentRemainingSeconds`; 2 ca bảo vệ trường cũ và thân `PREPARING` vốn xanh) | 13 xanh; `PaymentQueryServiceTest` (11) và `PaymentControllerTest` (31) vẫn xanh |
| T011 → T012 | `PaymentTransactionStoreTest` thêm 4 ca `findLatestPending`: **4 đỏ** (phương thức chưa có, `Pending` chưa có) | 7 xanh |
| T013 – T017 → T018, T019 | **không biên dịch** (thiếu `MockPaymentService`, `MockPaymentController`); gồm `MockPaymentControllerTest` 37 ca, `MockPaymentNotConfiguredTest` 1, `MockPaymentServiceStructureTest` 4, `MockEndpointAbsentWhenVnpayTest` 3 | 45 test, xanh (sau hai chỉnh test, xem mục 3) |
| T020 | `PaymentConfigDefaultsTest.theMockPayUrlCanBeChangedByAnEnvironmentVariable` **đỏ** (nhận `https://mock.vnpay.invalid/...` thay vì giá trị từ biến) | 6 xanh; `MockPaymentGatewayTest` 15 xanh |
| T021, T022 | – | `NoSecretLeakTest` 5/5 xanh (đủ bốn phương thức nêu ở T022 và ca "vòng đầy đủ"); ca (f) của `MockPaymentControllerTest` có thật, không `@Disabled`, khẳng định khóa ký, `vnp_SecureHash`, `paymentUrl` không có trong phản hồi, log, cột văn bản của database |

**T023 – chạy toàn bộ** `.\mvnw.cmd -pl payment-service -am test`: **623 test, 0 lỗi, 0 lỗi chạy, 3 bỏ qua** (cả 3 đã bỏ qua từ mốc 560). Mốc trước 560 → sau **623** (+63 = 13 + 4 + 37 + 1 + 4 + 3 + 1). `BUILD SUCCESS`.

**T024 – EXPLAIN `findLatestPending`** (test tạm bằng Testcontainers PostgreSQL 16, không bật PostgreSQL ngoài; 30.000 dòng `payment_transactions` của 2.000 thanh toán, mỗi thanh toán 15 giao dịch, một phần ba `PENDING`, đã `ANALYZE`): kế hoạch là `Index Scan using idx_payment_transactions_payment` với `Index Cond: (payment_id = …)` và bộ lọc `status = 'PENDING'`, rồi `Incremental Sort` theo `created_at DESC, id DESC` và `Limit 1`; thực thi 0,047 ms, 11 buffer. Không quét tuần tự. **Không cần chỉ mục mới, không cần migration `V5`.** Test tạm đã xóa.

**T025 – đột biến M1** (`ConditionalOnMockPayment.java`, dòng 20, `havingValue = "mock"` → `"vnpay"`):

| Bước | Kết quả |
|---|---|
| Mã băm trước | `7071628c11358aff8c3bebfe97b863f5ae6c99cf` |
| Mã băm lúc đột biến | `0c1930eee298c992ab3b5b62294db01dfabf999d` |
| Chạy `MockPaymentControllerTest` + `MockEndpointAbsentWhenVnpayTest` | **đỏ**: 40 test, **28 trượt** (26 ở `MockPaymentControllerTest`: đường mất nên mọi ca luồng và lỗi trượt; 2 ở `MockEndpointAbsentWhenVnpayTest`: `theMockEndpointAnswers404NotFoundForAValidCustomer`, `theContextHasNeitherTheMockControllerNorTheMockService`). Không có ca sống sót. |
| Hoàn nguyên (sửa ngược đúng chỗ, không `git checkout/restore/stash`); mã băm sau | `7071628c11358aff8c3bebfe97b863f5ae6c99cf` (= trước) |
| Chạy lại | 40 test, 0 lỗi, `BUILD SUCCESS` |

**Điểm kiểm Phase 1**: `git status` ở backend chỉ có tệp trong `payment-service/`, `docker-compose.yml`, `.env.example`, `specs/012-giao-dien-thanh-toan/`; không có tệp của Gateway, order-service, `database/`.

## 3. Chỗ làm khác `tasks.md` (kèm lý do)

1. **T008**: ngữ cảnh `payment` của `commerceErrors` có câu riêng cho mạng, hết giờ, 5xx và mã lạ theo `contracts/error-messages-delta.md` mục 1, không "rơi về `messageFor`" như tasks ghi; 429 vẫn rơi về `messageFor`. Hai ngữ cảnh `paymentStatus`, `mockPayment` rơi về `messageFor` đúng bảng.
2. **T029**: tùy chọn hook là `windowExpired` thay cho `windowed` để khớp tên đầu vào của `deriveResultView` (T030) và trang kết quả (T040).
3. **T033**: dùng `import.meta.glob(..., { query: "?raw" })` thay cho `node:fs`, vì `tsconfig.app.json` không có `@types/node` và `npm run build` (`tsc` chạy cả tệp test) báo `TS2591`; `resultView.test.ts` cũng vậy (`?raw`).
4. **T032**: kiểm `elapsed + wait > 15000` trước khi chờ lượt kế (không chờ thêm lượt vượt tổng 15 giây).
5. **T008/T026**: năm mã `PAYMENT_*` được thêm vào `KNOWN_CODES`, nên `placeOrder` gặp mã này rơi về `messageFor` thay vì câu "ngoài dự kiến" (không đổi hành vi cũ khác).
6. **T015**: ca `503 PAYMENT_NOT_CONFIGURED` nằm ở tệp riêng `MockPaymentNotConfiguredTest` (kế thừa `PaymentIntegrationTest`, `@TestPropertySource` đặt `app.payment.vnpay.hash-secret` rỗng), không phải trong `MockPaymentControllerTest`, vì khóa của `VnpayIntegrationTest` đến từ `@DynamicPropertySource` nên không ghi đè được. Máy chạy test có biến môi trường `VNPAY_HASH_SECRET` thật; `@TestPropertySource` thắng biến môi trường nên kết quả không phụ thuộc máy.
7. **T016**: ca "không `@Transactional`" kiểm bằng phản xạ (chú thích lớp và phương thức) thay cho tìm chuỗi trong mã nguồn, vì chính lời giải thích trong javadoc nhắc từ khóa đó.
8. **T019**: `MockPaymentController` tự đọc và kiểm thân JSON (như `PaymentController` làm với `payment-link`) thay cho `@RequestBody`, để thân hỏng, thiếu hoặc `outcome` sai đi qua phong bì lỗi chung (`400 VALIDATION_ERROR`) mà không phải sửa `GlobalExceptionHandler` (ngoài danh sách tệp của task).
9. **T014 (a)–(f)**: viết đủ sáu ca rồi chạy đỏ một lần (không biên dịch, vì mã `MockPaymentService`/`MockPaymentController` chưa tồn tại tới T018–T019) thay vì chạy từng ca; kết quả đỏ của sáu ca như nhau.
10. **T014 (d)**: payment `CANCELLED` + `SUCCESS` kết thúc ở `REFUNDED` (không dừng ở `PAID`) vì test cho lệnh hoàn chạy đồng bộ (`SyncTaskExecutor`, mẫu `LatePaymentTest`) và Mock chấp nhận hoàn; khẳng định giữ: có `paid_at`, đúng một lệnh hoàn `LATE_PAYMENT`, không có `PaymentCompleted`.

## 4. Phase 3 – US1 trả tiền VNPay đến trang kết quả (T036 – T044, 2026-12-16)

Mốc trước Phase 3: frontend **697 test (43 tệp)**, lint 0, build đạt. Sau Phase 3: **775 test (49 tệp)**, lint 0 cảnh báo, `tsc` sạch, `npm run build` đạt (cảnh báo kích thước gói 797 kB có từ trước). Tăng 78 test và 6 tệp test mới.

| Task | Nội dung | Đỏ trước mã | Test sau mã |
|---|---|---|---|
| T036 | `PlaceOrderBody.paymentMethod: "COD" \| "VNPAY"`; `toPlaceOrderBody(values, expectedTotal, paymentMethod = "COD")` | `checkoutSchema.test.ts`: `expected 'COD' to be 'VNPAY'`; hai ca ở `orderAttempt.test.ts` và `usePlaceOrder.test.tsx` đỏ ở mức kiểu (`tsc` TS2322) | `src/features/orders` xanh |
| T037 | `CheckoutForm` có hai lựa chọn COD và VNPay; giải thích VNPay chỉ hiện khi đang chọn | `CheckoutForm.test.tsx` 6/6 đỏ | 6/6 xanh |
| T038 | `PaymentStartPanel` (tự bắt đầu một lần, StrictMode chỉ một `POST`) | tệp chưa tồn tại, không nạp được | 12 test xanh |
| T039 | `CheckoutPage`: giữ phương thức, nút và câu dưới nút theo phương thức, hiện `PaymentStartPanel` trước nhánh "giỏ trống" | `CheckoutPage.test.tsx` 5/6 đỏ (ca COD xanh vì giữ nguyên hành vi) | 6/6 xanh |
| T040 | `PaymentResultPage`, làm ba cụm: A (không mã đơn, tải, lỗi, bỏ qua `vnp_*`), B (cửa sổ 60 giây, tab ẩn, Kiểm tra lại), C (kết quả cuối, hành động, chữ cấm) | cụm B đỏ 3 ca, cụm C đỏ 2 ca | 25 test xanh |
| T041 | `MockGatewayPage`, hai cụm: hiển thị và tải, rồi gửi và lỗi | cụm gửi đỏ 10/14 | 14 test xanh |
| T042 | Hai tuyến `thanh-toan/ket-qua`, `thanh-toan/cong-gia-lap` trong nhóm khách hàng; thêm hai đường vào `accessMatrix.test.ts` | xem mục 5, điểm 4 | 79 test của `app/guards` xanh |
| T043 | Chân trang "Thanh toán COD hoặc VNPay"; trang chủ "Thanh toán khi nhận hàng hoặc qua VNPay." | `CustomerFooter.test.tsx` (mới) đỏ | xanh |
| T044 | `npm test`, `npm run lint`, `npm run build` | không áp dụng | 775 test, lint 0, build đạt |

Lần chạy `npm test` đầu tiên của T044 có 2 ca hết thời gian chờ ở một tệp test hook có từ trước (`isError` của một hook đơn, lỗi 500) khi máy đang bận; hai lần chạy sau đều 49/49 tệp, 775/775 test. Đã ghi lại, chưa tìm thấy ca nào của Phase 3 là nguyên nhân.

## 5. Chỗ làm khác `tasks.md` ở Phase 3 (kèm lý do)

1. **T036**: trong ba ca test cũ, chỉ ca `checkoutSchema` đỏ lúc chạy; hai ca ở `orderAttempt.test.ts` và `usePlaceOrder.test.tsx` xanh lúc chạy vì mã chạy đã nhận mọi thân, chỉ đỏ ở mức kiểu (`tsc`).
2. **T037**: câu giải thích VNPay chỉ hiện khi đang chọn VNPay (không hiện thường trực), để lựa chọn COD không kèm câu về cổng thanh toán. Test khóa biểu mẫu dùng `user-event` và `matches(":disabled")` vì `fireEvent.click` của jsdom vẫn đổi ô radio nằm trong `fieldset disabled`.
3. **T039**: phương thức của lần gửi gần nhất giữ trong `useRef`, để nút "Thử lại" (gửi lại thân cũ) không bị lệch khi khách đổi lựa chọn sau lỗi.
4. **T042**: hai đường mới đã được `accessMatrix.test.ts` bao sẵn vì quy tắc khu `/thanh-toan` khớp theo tiền tố; nên ca mới **xanh ngay**, không có bước đỏ. Không sửa `features/auth/roles.ts`.
5. **T043**: không có test nào so chuỗi cũ; thêm `layouts/CustomerFooter.test.tsx` (mới) để có bước đỏ. Trang chủ không có test chuỗi này, không thêm.
6. **T040**: tiêu đề trạng thái `notFound` dùng đúng câu "Không tìm thấy thanh toán của đơn này." (không thêm tiêu đề riêng). Kiểm tab ẩn dùng `visibilitychange` có `bubbles: true` như trình duyệt; lúc đầu test gửi sự kiện không nổi nên đỏ do lỗi ở test, đã sửa ở test.
7. **T041**: cả hai kết quả giả lập (thành công và thất bại) đều chuyển sang `/thanh-toan/ket-qua` (`replace`), vì trang kết quả mới là nơi hiện "Thanh toán không thành công". Đồng hồ `PaymentCountdown` ẩn như task dặn (gắn ở T048).
8. **Lint**: hai cảnh báo của mã mới (`no-unsafe-optional-chaining` ở `usePlaceOrder.test.tsx`, gán biến ngoài lúc kết xuất ở `MockGatewayPage.test.tsx`) đã sửa.

## 6. T045 – Kiểm tay P1 (sinh viên)

Sinh viên đã kiểm tay P1 và các bước bắt buộc đều đạt: đặt VNPay, cổng giả lập, kết quả thành công và thất bại, bỏ qua `vnp_*` trên địa chỉ, tải lại trang (F5), chờ quá 60 giây, đơn COD, chân trang. Luồng đi hết dưới 1 phút theo đo tay của sinh viên (SC-001: dưới 2 phút, đạt).

Bước tùy chọn **chế độ `PAYMENT_PROVIDER=vnpay` chưa được kiểm tay**. Chế độ này chỉ có test tự động `MockEndpointAbsentWhenVnpayTest` (đường Mock trả `404 NOT_FOUND` khi không phải mock) và các ca của `MockGatewayPage.test.tsx` về khối "Cổng thanh toán thử nghiệm không bật".

Phase 3 đã được sinh viên commit (`fd8a3f4`). Ô T045 trong `tasks.md` do sinh viên tick; Claude không tick.

## 7. Phase 4 – US2 đơn chờ thanh toán (T046 – T056, 2026-12-16)

Mốc trước Phase 4: frontend **775 test (49 tệp)**. Sau Phase 4: **861 test (56 tệp)**, lint 0 cảnh báo, `tsc` sạch, `npm run build` đạt (cảnh báo kích thước gói có từ trước). Tăng 86 test và 7 tệp test mới (`useOrders.test.tsx`, `PaymentCountdown.test.tsx`, `PayButton.test.tsx`, `CancelOrderDialog.test.tsx`, `OrderProgress.test.tsx`, `OrdersPage.test.tsx`, `OrderDetailPage.test.tsx`).

| Task | Nội dung | Đỏ trước mã | Sau mã |
|---|---|---|---|
| T046 | Chip "Chờ thanh toán": slug `cho-thanh-toan` đứng đầu bảng; `OrderFilterStatus = OrderStatus` | sửa `ordersParams.test.ts` trước: 2 ca đỏ (slug chưa có, khứ hồi) | 6 test xanh |
| T047 | `useOrders` làm mới 5 giây chỉ khi trang có đơn `PENDING_PAYMENT` | 1/4 đỏ (3 ca còn lại bảo vệ hành vi 009, xanh sẵn) | 4 xanh |
| T048 | `PaymentCountdown` (`block`, `inline`); gắn vào `MockGatewayPage` | tệp chưa có; ca đồng hồ của trang Mock đỏ | 7 + 16 xanh |
| T049 | `PayButton` | tệp chưa có | 9 xanh |
| T050 | `CancelOrderDialog` có `awaitingPayment` | 1/4 đỏ | 4 xanh |
| T051 | `orderSteps(order, payment?)` bảy bước khi `paymentMethod === "VNPAY"` | 8 ca VNPAY đỏ; 11 ca cũ giữ xanh | 19 xanh |
| T052 | `OrderProgress`: `gridTemplateColumns` theo loại đơn; nhận `payment` | 5/6 đỏ | 6 xanh |
| T053 | `OrdersPage`: hàng chờ thanh toán; làm theo ba cụm A (giữ 009), B (hàng chờ), C (lỗi, hết hạn, ngân sách) | cụm B đỏ 6 ca, cụm C đỏ 5 ca (cụm A xanh sẵn vì chip tự có) | 22 xanh |
| T054 | `OrderDetailPage`: ba cụm A (COD, tải, lỗi), B (đơn chờ thanh toán), C (hết hạn, tự chuyển trạng thái, đơn hủy, lỗi payments) | cụm B đỏ 4 ca, cụm C đỏ 3 ca | 18 xanh |
| T055 | Thêm ba ca VNPAY vào `paymentLine.test.ts` | xanh ngay (đã đúng); `paymentLine.ts` không đổi | 7 xanh |
| T056 | `npm test`, `npm run lint`, `npm run build` | không áp dụng | 861 test, lint 0, build đạt |

**Số đo ngân sách yêu cầu (T056, D169)**: ở test `OrdersPage` với 10 hàng đơn chờ thanh toán, đồng hồ giả, một chu kỳ 5 giây sau lần tải đầu có **đúng 10 lời gọi payments và 1 lời gọi danh sách**, tức **2,2 yêu cầu mỗi giây**, thấp hơn nhiều giới hạn khoảng 10 yêu cầu mỗi giây của Gateway. Test khẳng định `payments === 10` và `lists === 1` (ngưỡng của task là payments ≤ 10). Lần tải đầu tiên có 10 lời gọi payments một lượt, nằm trong dồn tối đa 20 của Gateway. Hàng COD và đơn khác không gọi payment-service lần nào.

## 8. Chỗ làm khác `tasks.md` ở Phase 4 (kèm lý do)

1. **T046**: ca cũ "giá trị sai → mặc định" cũng phải sửa (nó coi `trang-thai=cho-thanh-toan` là sai); đổi sang `trang-thai=PENDING_PAYMENT` làm giá trị sai.
2. **T048**: thêm prop `onExpire` cho `PaymentCountdown` (không có trong task) để hàng danh sách và chi tiết biết khi đồng hồ về 0 mà ẩn nút "Thanh toán", mà không dùng giờ máy khách. Có test riêng.
3. **T049**: `PayButton` nhận thêm prop `amount` (tổng từ server) để ghi nhãn "Thanh toán {tổng}"; câu "chưa lấy được liên kết" chuyển sang `constants.ts` (`PAYMENT_LINK_TIMED_OUT_MESSAGE`) để `PaymentStartPanel` và `PayButton` dùng chung, không đổi chữ. `onStale` ở chi tiết đơn làm mới cả đơn lẫn payments.
4. **T051**: không có ca cũ nào đỏ: toàn bộ ca cũ dùng fixture không có `paymentMethod` (đường COD năm bước) nên giữ xanh; chỉ thêm chú thích vào ca `PENDING_PAYMENT` cũ. Bước "Đã thanh toán" bị bỏ khi `paidAt` muộn hơn `cancelledAt` (trả muộn sau khi đơn đã hủy), điều task không nêu.
5. **T053**: (a) câu hết hạn dùng đúng câu của `PaymentCountdown` "Đã quá hạn thanh toán. Đơn sắp tự hủy." (cùng với T048 và mục 4 của `error-messages-delta.md`) thay cho "…, đơn sắp tự hủy" trong mô tả task; (b) khung xương của danh sách giữ `OrdersSkeleton` của 009 (task gọi là `PageSkeleton` nhưng mã 009 không dùng `PageSkeleton` ở trang này); (c) khi payments đang tải hoặc lỗi, nút "Thanh toán" ẩn (chưa biết hạn), "Hủy đơn" vẫn có; payments có trạng thái khác `PENDING` (ví dụ `PAID`, danh sách chưa kịp đổi) cũng không có nút "Thanh toán".
6. **T054**: cùng quy tắc ẩn "Thanh toán" khi payments lỗi hoặc đang tải. Câu "chưa bị trừ tiền" dùng đúng câu của trang kết quả "Đơn đã bị hủy và bạn chưa bị trừ tiền.", chỉ hiện khi đơn hủy vì `PAYMENT_FAILED` hoặc `PAYMENT_TIMEOUT` và payments trả `FAILED` hoặc `CANCELLED` không có `paidAt` và không có lệnh hoàn.
7. **T055**: ba ca đã đúng sẵn nên xanh ngay, không có bước đỏ; thêm thành ba ca riêng theo task, `paymentLine.ts` không đổi.
8. **T041/T048**: đã cập nhật test của `MockGatewayPage` (thêm hai ca: có đồng hồ khi có `paymentRemainingSeconds`, không có đồng hồ khi `null`), đúng như đã ghi ở T041.
9. **Ghi chú T045**: ô T045 trong `tasks.md` vẫn là `[ ]` trong tệp trên máy này dù sinh viên báo đã tick; Claude không tick ô này.

## 9. Sửa nhỏ sau Phase 4: payments tự khỏi sau lỗi đầu (trước khi duyệt T057, 2026-12-16)

Lỗi gặp: `usePayment` chỉ hỏi lại định kỳ khi đã có dữ liệu ở trạng thái còn chờ (`isOngoing(undefined)` là false). Nếu lần gọi đầu lỗi và chưa có dữ liệu, hàng đơn chờ thanh toán ở `OrdersPage` và chi tiết đơn ở `OrderDetailPage` đứng mãi ở "Chưa tải được hạn thanh toán", khách không có nút "Thanh toán" cho đến khi tải lại trang. Chỉ sửa frontend, không đổi tài liệu spec, không đổi hợp đồng.

Làm theo thứ tự test trước mã; ba mục đều đã thấy đỏ trước khi cài đặt.

| Mục | Việc | Tệp (trong `frontend/src/`) | Đỏ trước | Xanh sau |
|-----|------|------|----------|----------|
| 1 | Thêm tùy chọn `pollUntilLoaded` (mặc định `false`) vào `usePayment`: khi `true` và có `pollMs`, chưa có dữ liệu (kể cả khi lỗi) thì vẫn hỏi lại theo `pollMs`. Hành vi mặc định không đổi, trang kết quả và trang Mock không bật tùy chọn này | `features/payments/hooks/usePayment.ts`, `usePayment.test.tsx` (thêm 8 ca) | 4 đỏ, 4 ca bảo vệ hành vi cũ xanh sẵn | 24 xanh |
| 2 | Bật `pollUntilLoaded` ở `PendingPaymentRow` (`OrdersPage`) và ở `OrderDetailPage` (chỉ khi đơn VNPAY và đang chờ thanh toán). Thêm ca: lần gọi đầu 500, lần hai PENDING thì có đồng hồ và nút "Thanh toán" mà không tải lại trang; số lời gọi vẫn trong ngân sách | `features/orders/pages/OrdersPage.tsx`, `OrdersPage.test.tsx` (thêm 4 ca), `OrderDetailPage.tsx`, `OrderDetailPage.test.tsx` (thêm 5 ca) | 3 đỏ ở danh sách, 3 đỏ ở chi tiết | 26 và 23 xanh |
| 3 | Trạng thái PREPARING (chưa có bản ghi thanh toán) ở hàng danh sách và chi tiết đơn hiện cùng dòng "Đang tải hạn thanh toán…" như lúc đang tải, không để trống | cùng hai trang | nằm trong các ca đỏ của mục 2 | xanh |

**Số test:** 861 → **878** (56 tệp, tất cả xanh; thêm 17 ca: hook 8, danh sách 4, chi tiết 5). `npm run lint`: 0 cảnh báo. `npx tsc -p tsconfig.app.json --noEmit`: sạch. `npm run build`: đạt (cảnh báo kích thước gói có từ trước).

**Ngân sách T056 sau sửa:** ca mới ở `OrdersPage.test.tsx` cho 10 hàng chờ, cả 10 lỗi lần đầu rồi khỏi: mỗi chu kỳ 5 giây có không quá 10 lời gọi payments và không quá 1 lời gọi danh sách (tối đa 2,2 yêu cầu/giây, không đổi so với mục 7). Ca cũ "10 payments + 1 danh sách" vẫn xanh. Ở chi tiết đơn, payments lỗi liên tục chỉ bị hỏi lại tối đa một lần mỗi 5 giây.

### Chỗ làm khác lời yêu cầu (kèm lý do)

1. **Lỗi 4xx không hỏi lại** (trừ 408 và 429): với `pollUntilLoaded`, lỗi như 404 `PAYMENT_NOT_FOUND` hay 403 không tự khỏi, hỏi lại mỗi 5 giây chỉ tốn yêu cầu (nhân với số hàng chờ). Lỗi 5xx, lỗi mạng, quá thời gian, 408 và 429 vẫn được hỏi lại. Có ca test riêng cho 404 ở hook, danh sách và chi tiết. Nếu muốn hỏi lại cả 4xx, bỏ hàm `isPermanentError` ở `usePayment.ts`.
2. **`windowExpired` vẫn thắng**: `pollUntilLoaded` không hỏi lại khi `windowExpired` bật; tab ẩn thì không hỏi (`refetchIntervalInBackground: false`), tab hiện lại thì hỏi ngay nếu còn cần.
3. **Chi tiết đơn có thêm dòng "Đang tải hạn thanh toán…" cả lúc lần đầu đang tải**, không chỉ lúc PREPARING (trước đó lúc đang tải thì để trống). Làm vậy để hai trạng thái chờ giống nhau và giống hàng ở danh sách, đúng ý "cùng dòng như lúc đang tải".
4. **`refetchOnWindowFocus` dùng chung điều kiện hỏi lại** với `refetchInterval` (hàm `shouldPoll`), nên khi bật `pollUntilLoaded` mà chưa có dữ liệu thì tab hiện lại cũng hỏi ngay.
5. Ca cũ "lỗi 5xx có pollMs: không hỏi định kỳ khi chưa có dữ liệu" của hook vẫn đúng và xanh (mặc định `false` không đổi hành vi).
6. Ở lần chạy đầu của tệp hook, ca cũ "retry: true: lỗi 500 được thử lại" hết giờ hai lần khi máy bận (chờ thử lại thật 1 giây + 2 giây, trần 5 giây của Vitest); chạy riêng và chạy cả bộ đều xanh. Không do thay đổi này.

Chưa commit, chưa `git add`. T057 vẫn `[ ]`.

## 10. Phase 5 – US3 trạng thái thanh toán và hoàn tiền (T058 – T061, 2026-12-16)

Làm theo thứ tự test trước mã; mỗi bước đã thấy đỏ trước khi cài đặt.

| Task | Việc | Tệp (trong `frontend/src/`) | Đỏ trước | Xanh sau |
|------|------|------|----------|----------|
| (nền cho T059) | Thêm tùy chọn `alsoPollWhile` vào `usePayment` để hỏi lại khi thanh toán đã `PAID` mà lệnh hoàn còn `PENDING` | `features/payments/hooks/usePayment.ts`, `usePayment.test.tsx` (thêm 5 ca) | 2 đỏ, 3 ca bảo vệ hành vi cũ xanh sẵn | 29 xanh |
| T058 | Khối `RefundCard` (huy hiệu domain `refund` của `status.ts`, số tiền `view.amount`, câu theo `error-messages-delta.md` mục 5, dòng lỗi tải) | `features/payments/components/RefundCard.tsx`, `RefundCard.test.tsx` (mới, 17 ca) | cả tệp đỏ (chưa có thành phần) | 17 xanh |
| T059 | Gắn vào chi tiết đơn: khối ngay dưới tiến trình, làm mới payments 5 giây khi `shouldPollRefund` kể cả đơn đã cuối, dừng khi lệnh hoàn cuối hoặc tab ẩn, câu "chưa bị trừ tiền", COD không gọi payment-service | `features/orders/pages/OrderDetailPage.tsx`, `OrderDetailPage.test.tsx` (thêm cụm E, 16 ca) | 10 đỏ, 6 ca bảo vệ xanh sẵn | 39 xanh |
| T060 | Khối xem trước "Thanh toán VNPay và hoàn tiền (012)" ở trang dev: `PaymentCountdown` (inline, block, hết hạn), ba huy hiệu hoàn tiền, `RefundCard` ba trạng thái, thanh toán đến muộn (đang hoàn, đã hoàn) và lỗi tải | `dev/DevComponentsPage.tsx` | không có test mới (theo task) | `npm run build` đạt; `dist` không chứa trang dev |
| T061 | `npm test`, `npm run lint`, `npm run build` | | | xem dưới |

**Kết quả T061:** frontend test **878 → 916** (56 → 57 tệp, tất cả xanh; thêm 38 ca: hook 5, `RefundCard` 17, chi tiết đơn 16). `npm run lint`: 0 cảnh báo. `npx tsc -p tsconfig.app.json --noEmit`: sạch. `npm run build`: đạt (cảnh báo kích thước gói có từ trước). Chưa chụp ảnh, chưa nhìn giao diện: mọi nhận xét về bố cục, màu thuộc Phase 6.

### Trạng thái hoàn tiền `RefundCard` đã phủ (để đối chiếu với ảnh ở Phase 6)

| Trường hợp | `refundView.kind` | Huy hiệu (`status.ts`) | Câu | Nơi kiểm tự động |
|---|---|---|---|---|
| Lệnh hoàn `PENDING`, hoặc đơn đã hủy + `PAID` + chưa có lệnh hoàn | `pending` | "Đang hoàn tiền" (`info-light`) | "Hệ thống đang hoàn {số tiền} về phương thức bạn đã thanh toán." | `RefundCard.test`, chi tiết đơn |
| Lệnh hoàn `SUCCESS` hoặc thanh toán `REFUNDED` | `success` | "Đã hoàn tiền" (`info-light`) | "Đã hoàn {số tiền} về phương thức bạn đã thanh toán." | như trên |
| Lệnh hoàn `FAILED` | `failed` | "Chưa hoàn được" (`danger`); khung viền và nền tông lỗi | "Bạn đã thanh toán {số tiền} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn {mã đơn}." (chỉ chữ, không thẻ `a`, không nút) | như trên |
| `LATE_PAYMENT` (đang hoàn hoặc đã hoàn) | `pending` / `success` + `lateExplanation` | như hai dòng đầu | thêm "Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại." | như trên |
| Chưa tải được payments (đơn hủy, lần đầu lỗi) | `none` + `loadError` | không có huy hiệu | một dòng nhỏ "Chưa tải được thông tin hoàn tiền, sẽ thử lại" (không nói "Chưa hoàn được") | như trên |
| Chưa nhận thanh toán (payments `FAILED`/`CANCELLED`, không lệnh hoàn) | `none` | không có khối | câu "Bạn chưa bị trừ tiền cho đơn này." (xem chỗ làm khác 3) | chi tiết đơn |

Ở trang dev (`/dev/thanh-phan`, mục "Thanh toán VNPay và hoàn tiền (012)") có đủ sáu mẫu ở bảng trên để chụp ảnh ở Phase 6.

### Chỗ làm khác `tasks.md` ở Phase 5 (kèm lý do)

1. **Thêm `alsoPollWhile` vào `usePayment.ts`** (tệp không có trong danh sách commit gợi ý của Phase 5). Lý do: `usePayment` chỉ hỏi lại khi thanh toán còn `PREPARING`/`PENDING`; sau khi `PAID` mà lệnh hoàn còn `PENDING` thì không có cách nào làm mới 5 giây theo `shouldPollRefund` (T059, FR-554). Tùy chọn mặc định không có, hành vi cũ giữ nguyên. Cần thêm `usePayment.ts` và `usePayment.test.tsx` vào lần commit Phase 5.
2. **`RefundCard` nhận prop `loadError`** và tự hiện dòng nhỏ khi chưa có khối, thay vì để trang chi tiết tự vẽ dòng lỗi (task ghi "lỗi tải → dòng nhỏ" trong T058). Lỗi 4xx (trừ 408, 429), ví dụ 404 `PAYMENT_NOT_FOUND` của đơn hủy chưa từng có thanh toán, **không** hiện dòng này và không hỏi lại, vì câu "sẽ thử lại" sẽ sai.
3. **Hai câu "chưa bị trừ tiền" cùng tồn tại ở chi tiết đơn.** T054 (đã duyệt ở điểm dừng 2) dùng "Đơn đã bị hủy và bạn chưa bị trừ tiền." cho đơn hủy do `PAYMENT_FAILED`/`PAYMENT_TIMEOUT`; T059 và `research.md` D176 dùng "Bạn chưa bị trừ tiền cho đơn này." Giữ nguyên câu của T054 cho hai lý do đó (test cũ giữ xanh), dùng câu của T059 cho đơn hủy vì lý do khác (khách hủy, quán từ chối...) khi `payments` là `FAILED`/`CANCELLED` và không có giao dịch thành công (hàm `notCharged` của `refundView.ts`). Không bao giờ hiện cả hai. Nếu muốn gom về một câu, báo để sửa cả hai nơi.
4. **Câu giải thích `LATE_PAYMENT` không hiện ở trạng thái `failed`**: câu đó nói "khoản này được hoàn lại", sẽ sai khi lệnh hoàn thất bại. Có ca test riêng.
5. **`pollMs` và `pollUntilLoaded` của chi tiết đơn bật cho đơn VNPAY đã hủy** (ngoài đơn chờ thanh toán), để lần đầu lỗi vẫn tự khỏi (cùng cơ chế sửa ở mục 9). Đơn đã cuối thì không hỏi lại đơn, chỉ hỏi payments.
6. **Ca cũ "retry: true: lỗi 500 được thử lại" của `usePayment.test.tsx`** hết giờ 5 giây của Vitest ở cả hai lần chạy cả bộ (chờ thử lại thật 1 giây + 2 giây): thêm trần 30 giây cho đúng ca đó, không đổi nội dung kiểm.
7. `RefundCard` và khối xem trước chỉ dùng token sẵn có (`border-destructive`, `bg-tone-danger`, `bg-muted`); không thêm màu mới ở nơi nào ngoài `theme.css`.

Không tick T045/T057 (sinh viên đã tick). Chưa commit, chưa `git add`.

## 11. Phase 6 (phần viết script) – T062 và T064 (2026-12-16)

Chỉ viết hai script và kiểm cú pháp. **Chưa chạy** script nào, chưa chạy `docker compose`, chưa chạy `smoke-011.ps1`. T063 và T065 là ô của sinh viên (duyệt nội dung), Claude không tick.

| Tệp | Dòng | Việc |
|-----|------|------|
| `scripts/smoke-012.ps1` | 482 | Smoke cho `paymentRemainingSeconds` và đường Mock; thoát mã 0/1/2; công tắc `-ExpectNoMock`; tham số `-Gateway`, `-Eureka`, `-SeedPassword`, `-MarkdownOut` |
| `scripts/seed-payment-states.ps1` | 486 | Tạo 7 đơn VNPAY mẫu ở các trạng thái thanh toán qua Gateway; tham số `-Gateway`, `-SeedPassword` |

### `smoke-012.ps1`: các bước

| Bước | Kiểm |
|------|------|
| V0 | `SEED_PASSWORD` có đặt (thiếu thì mã 2); Eureka thấy payment-service và order-service UP; Gateway trả lời; đăng ký và đăng nhập hai khách thử (`smoke012a…`, `smoke012b…@example.com`); đăng nhập `mau.quan01` lấy một món còn bán |
| V1 | Đơn VNPAY A: `GET /payments` có `paymentRemainingSeconds` trong `(0, hạn]` (hạn = `paymentDeadline − createdAt`), sau 3 giây giảm 2 đến 6 giây; đơn COD: trường có mặt và bằng `null` |
| V2 | `POST payment-link` của A → 201, `vnp_Amount` = tổng × 100, có `vnp_SecureHash` (không in, không lưu liên kết) |
| V3 | `mock-result SUCCESS` → 200, `ipnRspCode` 00; trong 10 giây đơn A `PENDING_CONFIRMATION`/`PAID`; payments `PAID`, có `paidAt`, `paymentRemainingSeconds` null |
| V4 | `mock-result` lần hai → 409 `PAYMENT_NOT_PENDING` |
| V5 | Đơn B: lấy liên kết, `mock-result FAILED` → trong 10 giây `CANCELLED`, `PAYMENT_FAILED`, payments `FAILED` |
| V6 | Khách B đọc payments của đơn A → 404 `PAYMENT_NOT_FOUND`; khách B gọi `mock-result` của đơn A → 404 `PAYMENT_NOT_FOUND` |
| V7 (`-ExpectNoMock`) | Chỉ chạy V0 rồi V7: đặt đơn VNPAY, chờ bản ghi thanh toán, `mock-result` của chủ đơn → 404 mã `NOT_FOUND` (không phải `PAYMENT_NOT_FOUND`); payments vẫn `PENDING` |

### `seed-payment-states.ps1`: các tình huống (khách `mau.khach01@example.com`)

| Thứ tự tạo | Tình huống | Đơn tạo ra |
|---|---|---|
| 1 | (c) thanh toán thất bại | quán 1; lấy liên kết, Mock `FAILED` → đơn `CANCELLED`, `PAYMENT_FAILED`, payments `FAILED` |
| 2 | (d) khách hủy khi chưa trả | quán 2; chưa lấy liên kết, khách hủy → `CANCELLED`, `CUSTOMER_CANCELLED`, payments `CANCELLED` |
| 3 | (f) thanh toán đến muộn | quán 1; lấy liên kết, khách hủy, chờ payments `CANCELLED`, rồi Mock `SUCCESS` → lệnh hoàn `LATE_PAYMENT`; đơn vẫn `CANCELLED` |
| 4 | (e) quán từ chối sau khi trả | quán 1; lấy liên kết, Mock `SUCCESS` → `PENDING_CONFIRMATION`/`PAID`, quán từ chối → `CANCELLED`, rồi hoàn tiền theo `PAYMENT_MOCK_REFUND_MODE` |
| 5 | (b) đã trả, chờ quán xác nhận | quán 2; lấy liên kết, Mock `SUCCESS` → `PENDING_CONFIRMATION`, `PAID` |
| 6 | (a2) chờ thanh toán, đã lấy liên kết | quán 2; `PENDING_PAYMENT`, payments `PENDING`, một giao dịch `PENDING` |
| 7 | (a1) chờ thanh toán, chưa lấy liên kết | quán 1; `PENDING_PAYMENT`, payments `PENDING` |

Cuối script đọc lại từng đơn và payments, so với số đơn mong đợi (`PENDING_PAYMENT` 2, `PENDING_CONFIRMATION` 1, `CANCELLED` 4), rồi **in** (không chạy) hai lệnh xóa: một cho `order_db`, một cho `payment_db`.

### Kiểm tra

- **Cú pháp**: `[System.Management.Automation.Language.Parser]::ParseFile` (Windows PowerShell 5.1, chỉ phân tích, không chạy) trả 0 lỗi cho cả hai tệp (đối chứng: `smoke-011.ps1` cũng 0 lỗi).
- **`NoSecretLeakTest.noRepositoryFileHoldsAValueThatLooksLikeAVnpaySecret`** (`./mvnw -pl payment-service test -Dtest=NoSecretLeakTest#…`): 1 ca, 0 lỗi. Ca này quét cả tệp Git theo dõi lẫn tệp mới chưa `git add`, nên đã quét hai script.
- **Không có `INSERT`** trong cả hai script (grep không thấy); lệnh xóa chỉ nằm trong chuỗi `Write-Host`.
- Bí mật: không có khóa ký ở đâu (đường Mock tự ký); `SEED_PASSWORD` chỉ qua biến môi trường hoặc tham số, không giá trị mặc định, gửi bằng `Invoke-WebRequest` từ bộ nhớ (không ghi tệp tạm), không in.

### Chỗ làm khác `tasks.md` (kèm lý do)

1. **Không cần khóa ký, không đọc `VNPAY_HASH_SECRET`**: cả hai script chỉ dùng đường Mock (D181 ghi "không cần khóa ký"), nên không có tham số hay biến khóa nào. T062 ghi "nếu cần" nên không mâu thuẫn.
2. **Tệp tạm của `curl.exe` xóa ngay sau mỗi lời gọi** (khác `smoke-011.ps1` và `seed-sample-orders.ps1`, vốn xóa cuối script): thân phản hồi của `payment-link` có `paymentUrl`, T062 yêu cầu không lưu. `paymentUrl` chỉ nằm trong biến cục bộ của hàm lấy liên kết, không bao giờ được in.
3. **Mật khẩu khách thử của smoke-012 cũng gửi bằng `Invoke-SecretPost`** (không ghi tệp), khác smoke-011.
4. **`-ExpectNoMock` chỉ chạy V0 và V7**: V1–V6 cần đường Mock nên không chạy được ở chế độ `vnpay`.
5. **V6 thêm một lời gọi**: khách khác gọi `mock-result` của đơn A cũng phải trả 404 `PAYMENT_NOT_FOUND` (hợp đồng mục 2). V1 gộp luôn kiểm đơn COD (T062 để COD ở V1, còn `research.md` D181 để ở V6; theo T062).
6. **Seed có 7 đơn** (a1, a2, b, c, d, e, f) theo T064; đơn (f) và (e) kiểm "có lệnh hoàn" chứ không ép kết quả cuối, vì `REFUNDED` hay lệnh hoàn `PENDING`/`FAILED` tùy `PAYMENT_MOCK_REFUND_MODE`.
7. **Độ dài**: `smoke-012.ps1` 482 dòng (nhiều dòng là chú thích tiếng Việt và hàm dùng chung chép từ `smoke-011.ps1`, đã cắt bỏ phần ký IPN và `-CheckDb`). Nếu muốn "nhỏ" hơn nữa thì báo để bỏ `-MarkdownOut` và bảng tổng kết.
8. **Chưa kiểm hành vi thật**: hai script chưa chạy, nên các giả định sau chưa được chứng minh bằng máy chủ thật: GET payments trả `PENDING` ngay khi chưa lấy liên kết (V1, (a1)); `mock-result` nhận được đơn đã hủy còn giao dịch `PENDING` ((f)). Sai thì script báo TRƯỢT ở đúng bước đó khi chạy ở T068, T069.

Chưa commit, chưa `git add`.

## 12. Phase 6 (phần chạy smoke) – T066, T067, T068 (2026-12-16)

Sinh viên đã đồng ý từng lần chạy. Không sửa mã backend hay frontend, không sửa script. Mọi lần chạy đều đạt, nên không có bước nào trượt. Không in khóa, mật khẩu hay `paymentUrl` ở đâu (kể cả tệp này). Chưa chạy `seed-payment-states.ps1`, chưa làm T069 trở đi.

### Cấu hình lúc chạy

- Hạ tầng đang chạy sẵn bằng `docker compose --profile gateway` (10 container Up và healthy). Không build thêm image, không `up` các dịch vụ khác.
- order-service chạy hạn ngắn: `ORDER_PAYMENT_TIMEOUT=3m`, `ORDER_PAYMENT_GRACE=10s`, `ORDER_CONFIRM_TIMEOUT=7m` (mặc định compose là 10m, 30s, 7m). Vì vậy lần `-Expiry` truyền `-PaymentTimeoutSeconds 180 -ConfirmTimeoutSeconds 420`, còn `-GraceSeconds` và `-SweepSeconds` dùng mặc định 10 giây đã khớp.
- payment-service: `PAYMENT_PROVIDER=mock`, `PAYMENT_MOCK_REFUND_MODE=accept`, `PAYMENT_MOCK_PAY_URL=http://localhost:5173/thanh-toan/cong-gia-lap` (mặc định mới của `docker-compose.yml`).

### Việc làm khác tasks.md: khóa ký lệch

Trước khi chạy, so băm sha256 cho thấy `VNPAY_HASH_SECRET` trong cửa sổ chạy smoke khác khóa trong container payment-service đang chạy (container 64 ký tự, cửa sổ 32 ký tự). `smoke-011.ps1` tự ký IPN bằng khóa của cửa sổ, nên nếu giữ nguyên thì IPN sẽ bị từ chối (RspCode 97). Sinh viên chọn dựng lại payment-service bằng khóa của cửa sổ này (`docker compose --profile gateway up -d payment-service`, biến của shell thắng `.env`), rồi xác minh băm khớp trước khi chạy.

**Không khôi phục được khóa ban đầu.** Kế hoạch là sau T068 dựng lại payment-service "bằng khóa trong `.env`" để trả về như cũ. Kiểm tra cho thấy `.env` **không có** dòng `VNPAY_HASH_SECRET`; khóa 64 ký tự ban đầu đến từ biến môi trường của shell sinh viên lúc dựng container. Dựng lại không có biến thì container nhận khóa rỗng (độ dài 0), nên đã dựng lại lần nữa bằng khóa của cửa sổ này (độ dài 32, `PAYMENT_PROVIDER=mock`, healthy). Trạng thái cuối giống bước đã duyệt ở câu hỏi 1. Muốn trở về khóa riêng của sinh viên thì chạy `docker compose --profile gateway up -d payment-service` từ shell có `VNPAY_HASH_SECRET` của sinh viên.

### T066 – `smoke-011.ps1` ở chế độ mock

| Lần | Lệnh (không kèm bí mật) | Kết quả | Thời gian |
|-----|-------------------------|---------|-----------|
| 1 | `scripts/smoke-011.ps1` (V0 đến V8; V9 bỏ qua vì không có `-Expiry`) | 44 bước, 44 đạt, 0 trượt | 32 giây |
| 2 | `scripts/smoke-011.ps1 -Expiry -PaymentTimeoutSeconds 180 -ConfirmTimeoutSeconds 420` (V0 đến V9) | 70 bước, 70 đạt, 0 trượt | 471 giây |

Số đo lần 1: liên kết thanh toán lần đầu sau 2,7 giây (1,6 giây ở lần `-Expiry`); IPN thành công đến lúc đơn sang `PENDING_CONFIRMATION` 1,0 giây (SC-001, cận 10 giây); IPN thất bại đến `CANCELLED` 1,1 giây; hoàn tiền sau khi quán từ chối 1,9 giây và sau tiền về muộn 1,1 giây (SC-004, cận 20 giây).

Số đo lần 2 (`-Expiry`, cấu hình 3 phút, 10 giây, 7 phút; kiểm `paymentDeadline − createdAt` đúng 180,0 giây và `confirmRemainingSeconds` còn 419 giây):

| Chỉ số | Thực đo | Cận |
|--------|---------|-----|
| **V9a: hạn thanh toán → CANCELLED** (`PAYMENT_TIMEOUT`, đơn vẫn `UNPAID`) | **16,8 giây** theo `cancelledAt` (thăm dò thấy sau 17,1 giây) | 35 giây (ân hạn 10 + nhịp quét 10 + 10 + dung sai 5) |
| V9b: đã trả, quán không xác nhận → CANCELLED (`CONFIRMATION_TIMEOUT`), rồi `REFUNDED` | 3,0 giây; hoàn tiền 1,0 giây | 25 giây; 20 giây |
| V9c: đơn COD quá hạn xác nhận → CANCELLED (`CONFIRMATION_TIMEOUT`) | 2,2 giây | 25 giây |
| V9d: đối chứng, quán xác nhận kịp | kiểm sau hạn 15,7 giây, vẫn `CONFIRMED`, `PAID`, không có lý do hủy | không bị hủy |

Đối chiếu với `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`: cùng bộ bước V0 đến V9, cùng kết quả đạt toàn bộ; không có chỗ nào lệch. Sau thay đổi 012 (trường `paymentRemainingSeconds` và đường Mock), hợp đồng cũ của 011 vẫn đúng.

### T067 – `smoke-011.ps1` ở chế độ container

Theo lựa chọn của sinh viên, T067 **dựa trên lần chạy T066**, không dựng lại image và không `up` thêm. Lý do: hạ tầng đã chạy ở chế độ container, và payment-service đang dùng mặc định mới `PAYMENT_MOCK_PAY_URL=http://localhost:5173/thanh-toan/cong-gia-lap` (đã đọc từ biến môi trường của container). Hai lần chạy ở T066 (44/44 và 70/70) vì vậy chính là bằng chứng rằng `smoke-011.ps1` vẫn đạt với mặc định mới: script chỉ đọc `vnp_Amount`, `vnp_TxnRef` và `vnp_SecureHash` trong liên kết, không phụ thuộc địa chỉ gốc.

Lưu ý: việc dựng lại payment-service ở mục "khóa lệch" chỉ đổi khóa, không build lại image.

### T068 – `smoke-012.ps1`

| Lần | Chế độ payment-service | Lệnh | Kết quả | Thời gian |
|-----|------------------------|------|---------|-----------|
| 1 | `PAYMENT_PROVIDER=mock` | `scripts/smoke-012.ps1` (V0 đến V6; V7 bỏ qua) | 26 bước, 26 đạt, 0 trượt | 21 giây |
| 2 | `PAYMENT_PROVIDER=vnpay` (khóa và mã đơn vị **giả sinh ngẫu nhiên** trong biến của một lệnh, không in, không ghi tệp, không gọi VNPay thật) | `scripts/smoke-012.ps1 -ExpectNoMock` (V0 và V7) | 12 bước, 12 đạt, 0 trượt | 10 giây |

Số đo lần 1: `paymentRemainingSeconds` của đơn VNPAY mới là 178 giây (hạn 180 giây), sau 3 giây còn 174 giây (giảm 4 giây, trong khoảng 2 đến 6); đơn COD có trường và bằng `null`; `mock-result SUCCESS` đến lúc đơn `PENDING_CONFIRMATION` 0,3 giây (SC-001, cận 10 giây); `mock-result FAILED` đến `CANCELLED` 1,0 giây; `mock-result` lần hai trả 409 `PAYMENT_NOT_PENDING`; khách khác đọc payments hoặc gọi `mock-result` của đơn người khác đều 404 `PAYMENT_NOT_FOUND`.

Số đo lần 2: ở chế độ `vnpay`, `mock-result` của chủ đơn trả 404 mã `NOT_FOUND` (đường không tồn tại), payments của đơn vẫn `PENDING`. Điều này chứng minh đường Mock chỉ tồn tại khi `PAYMENT_PROVIDER=mock`.

Sau lần 2 đã dựng lại payment-service về `PAYMENT_PROVIDER=mock` (xem mục "khóa lệch" về khóa), healthy.

Hai giả định chưa được chứng minh ở mục 11 (mục 8 của chỗ làm khác) nay đã chứng minh bằng máy chủ thật: GET payments trả `PENDING` ngay khi chưa lấy liên kết (đơn A ở V1), và `mock-result` hoạt động trên đơn vừa lấy liên kết. Tình huống "đơn đã hủy còn giao dịch `PENDING`" (seed (f)) chưa chạy, để T069.

### Dữ liệu thử còn lại trong database

| Nguồn | Tài khoản khách thử | Mã đơn (id) |
|-------|---------------------|-------------|
| `smoke-011.ps1` lần 1 | `smoke011203490@example.com` (id 341) | 106 đến 110 |
| `smoke-011.ps1 -Expiry` | `smoke011558191@example.com` (id 342) | 111 đến 119 |
| `smoke-012.ps1` mock | `smoke012a840561@example.com` (id 343), khách B kèm theo | 120, 121, 122 |
| `smoke-012.ps1 -ExpectNoMock` | `smoke012a263762@example.com` (id 345), khách B kèm theo | 123 |

Bản ghi payments, nhật ký IPN và sự kiện `payment-events` của các đơn này giữ nguyên. Không có dữ liệu nào bị xóa. Lệnh dọn do script in ra (không tự chạy), ví dụ cho lần `-Expiry`:

```text
docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('111','112','113','114','115','116','117','118','119'); DELETE FROM orders WHERE customer_id = 342 AND id IN (111,112,113,114,115,116,117,118,119);"
```

Tài khoản `smoke*@example.com` và bản ghi payments của họ dọn bằng `scripts/clean-test-data.ps1`.

Chưa commit, chưa `git add`.
