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
