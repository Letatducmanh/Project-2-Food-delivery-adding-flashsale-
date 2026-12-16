# Kết quả triển khai – Giao diện thanh toán VNPay cho khách hàng (012)

Ngày bắt đầu: 2026-12-16. Nhánh: `012-giao-dien-thanh-toan`. Tệp này ghi số đo và kết quả theo từng task của `tasks.md`; mục nào chưa kiểm thì ghi "chưa kiểm".

## Tóm tắt (hoàn thiện ở T077, 2026-12-17)

Tính năng 012 thêm giao diện thanh toán VNPay cho khách hàng: chọn VNPay khi đặt hàng, cổng giả lập (Mock), trang kết quả, đơn chờ thanh toán trong "Đơn của tôi" và chi tiết đơn, khối hoàn tiền. Backend chỉ đổi đúng hai chỗ đã chốt (đường nhỏ của Mock ở payment-service và trường `paymentRemainingSeconds`); Gateway, order-service, database và các hợp đồng cũ không đổi, không thêm gói npm, không có migration mới.

- **Số test**: frontend 542 → **921** (+379, 34 → 57 tệp), payment-service 560 → **623** (+63). Lint 0 cảnh báo, `tsc` sạch, build đạt (mục 16.1).
- **Kiểm ở backend thật**: `smoke-011.ps1` 44/44 và 70/70, `smoke-012.ps1` 26/26 (Mock) và 12/12 (`-ExpectNoMock`); đột biến duy nhất M1 làm 28 trên 40 test đỏ và hoàn nguyên đúng mã băm (mục 16.2, 16.3).
- **Tiêu chí thành công SC-001 đến SC-012**: **12 đạt, 0 chưa đạt, 0 chưa kiểm** (ở T077 SC-006 còn "chưa kiểm"; T081 đã chạy kiểm tĩnh chữ cấm, 0 vi phạm, xem mục 18). Bằng chứng từng tiêu chí ở mục 16.4.
- **Ảnh chụp**: 33 ảnh 1280×800 ở `anh/`, đã mở xem từng ảnh, sinh viên đã duyệt (T074). Điểm lệch so với ảnh tham chiếu ở mục 16.6.
- **Hạn chế đã biết**: tám điểm của D184 ở mục 16.5.
- **Kiểm cuối** (T079 đến T081, mục 18): payment-service 623 test, frontend 921 test, lint 0, build đạt, `git diff` của `package.json` rỗng; `docs/tien-do-thiet-ke-csdl.md` đã có mục 22.
- Mục 16.7 ghi các chỗ hai mục của tệp này không khớp nhau hoặc đã lỗi thời. Kết quả đối chiếu `speckit-converge` (T078) ở mục 17.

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

## 13. Phase 6 – ảnh chụp (T069 – T073, 2026-12-16)

Chụp bằng Playwright, cửa sổ 1280×800 (32 ảnh, đều 1280×800) lưu ở `specs/012-giao-dien-thanh-toan/anh/`. Mọi ảnh đều đã mở xem bằng công cụ đọc ảnh. Ảnh dùng phản hồi giả có chữ `(phan-hoi-gia)` trong tên (viết không dấu để tên tệp an toàn trên mọi hệ điều hành; `tasks.md` ghi "(phản hồi giả)"). Khách đăng nhập tay: sinh viên tự đăng nhập `mau.khach01@example.com` trong cửa sổ Playwright, tôi không gõ mật khẩu. Không in khóa, mật khẩu hay `paymentUrl` vào tệp này, tên ảnh hay báo cáo. Tôi chưa chạy `clean-test-data.ps1`, chưa làm T074 trở đi.

### Môi trường chụp (T069)

Sinh viên đồng ý từng bước. `docker compose --profile gateway`, khóa của cửa sổ này (độ dài 32), `npm run dev` đã chạy sẵn ở cổng 5173 (không bật thêm).

| Bước | Cấu hình | Việc |
|------|----------|------|
| A | order-service `30m/30s/30m`; payment-service `mock`, `PAYMENT_MOCK_REFUND_MODE=fail` | Seed lần 1: 32 bước, 0 trượt; `PENDING_PAYMENT` 2, `PENDING_CONFIRMATION` 1, `CANCELLED` 4. Chụp ngay "Đang hoàn tiền", sau khoảng 5 phút lệnh hoàn sang `FAILED` thì chụp "Chưa hoàn được" |
| B | payment-service `accept` | Seed lần 2: 32 bước, 0 trượt, cùng các số đếm; chụp "Đã hoàn tiền" |
| C | order-service `1m/10s/30m` | Đặt một đơn qua giao diện (lấy liên kết bị `page.route` trả 503 để không mở cổng), chờ đồng hồ về 0 rồi chờ đơn tự hủy |
| D | không đổi | Chụp `/dev/thanh-phan` |
| Cuối | order-service trả về `3m/10s/7m`; payment-service `mock` + `accept`, khóa của cửa sổ này (độ dài 32) | Theo lựa chọn của sinh viên, tất cả container healthy |

Chỗ làm khác `tasks.md`: bước C dùng đúng một đơn đặt qua giao diện (sinh viên chọn) thay vì seed, vì seed tạo cả bảy đơn cùng hết hạn sau một phút. Khóa ban đầu 64 ký tự của sinh viên vẫn chưa khôi phục (xem mục 12), payment-service chạy bằng khóa của cửa sổ.

### Danh sách ảnh và nhận xét (T070 – T073)

Cột "lệch" nêu khác biệt so với ảnh tham chiếu và bảng "Khác với ảnh tham chiếu" của spec. Những chỗ trùng với bảng đó (ví dụ không có "Liên hệ hỗ trợ", không có phí theo khoảng cách) không nhắc lại.

**T070 – đặt hàng và cổng**

| Ảnh | Nhận xét |
|-----|----------|
| `01-dat-hang-chon-vnpay` | Hai ô COD và VNPay, ô VNPay có viền cam, mô tả không nêu số phút; nút "Thanh toán qua VNPay · 80.000₫" đúng tổng; chỉ có Tạm tính, Phí giao, Tổng cộng. Biểu mẫu giao hàng là ô nhập (đúng bảng lệch). Ảnh cuộn xuống tới mục phương thức thanh toán nên không thấy phần đầu biểu mẫu |
| `02-dang-chuan-bi-lien-ket-(phan-hoi-gia)` | "Đơn DH… đã được tạo", vòng quay và "Đang chuẩn bị liên kết thanh toán". Phản hồi giả: 200 `PREPARING` |
| `03-chuan-bi-lien-ket-qua-15-giay-(phan-hoi-gia)` | Sau 15 giây hiện câu chung "chưa lấy được liên kết", nút "Thử lại" và liên kết "Xem đơn của tôi" |
| `04-…503-chua-cau-hinh`, `05-…409-het-han`, `06-…mat-mang` | Ba câu lỗi đúng `error-messages-delta.md`: "Cổng thanh toán đang bảo trì…" (có "Thử lại"), "Đã quá hạn thanh toán của đơn này. Đơn sẽ tự hủy." (không có "Thử lại", chỉ liên kết tới đơn), "Không kết nối được tới hệ thống…" (có "Thử lại"). Ở ảnh 04 nút "Thử lại" có màu đậm hơn vì con trỏ còn nằm trên nút |
| `07-trang-mock-cong-gia-lap` | Biểu ngữ "Chế độ thử nghiệm, không trừ tiền thật", mã đơn, số tiền 80.000₫ (lấy từ payments), chip "Còn 29:41 để thanh toán" (số giây từ server), nút chính "Thanh toán thành công", nút phụ "Thanh toán thất bại". Lệch ảnh tham chiếu 02: không có dòng "Quán" và chú thích (đúng bảng lệch); thứ tự hai nút ngược ảnh tham chiếu (ảnh để "thất bại" trước), chấp nhận vì nút chính nên là hành động chính |
| `08-trang-mock-khong-bat-(phan-hoi-gia)` | Bấm "Thanh toán thành công" khi `mock-result` giả trả 404 `NOT_FOUND`: hiện "Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật." kèm liên kết đơn; hai nút biến mất |

**T071 – trang kết quả**

| Ảnh | Nhận xét |
|-----|----------|
| `10-ket-qua-dang-xac-nhan-(phan-hoi-gia)` | Vòng quay, "Đang xác nhận thanh toán", bảng mã đơn, số tiền, quán, huy hiệu "Chờ thanh toán", liên kết "Xem đơn hàng". Phản hồi giả: payments luôn `PENDING`. Còn câu "Vui lòng đợi trong giây lát, không đóng trang này." mà ghi chú ảnh 03 nói không cần (xem mục "Cần quyết định" bên dưới) |
| `11-ket-qua-cho-qua-60-giay-(phan-hoi-gia)` | Sau 60 giây thật: "Chưa xác nhận được thanh toán", biểu tượng đồng hồ, nút "Kiểm tra lại" và "Xem đơn hàng" |
| `12-ket-qua-thanh-cong` | Dấu tích xanh, "Thanh toán thành công", mã đơn, số tiền 80.000₫, "Thanh toán lúc", quán, huy hiệu "Chờ quán xác nhận"; nút chính "Xem đơn hàng", liên kết "Về trang chủ". Khớp ảnh tham chiếu 04 |
| `12b-ket-qua-thanh-cong-don-chua-kip-cap-nhat` | Cùng trang chụp 3,5 giây sau khi bấm thanh toán: huy hiệu đơn còn "Chờ thanh toán" (đơn chưa kịp chuyển). Đúng thiết kế (spec, mục ngoại lệ "thanh toán đã ghi nhận nhưng đơn chưa kịp chuyển"; đơn làm mới 5 giây): ảnh 12 chụp lúc đơn đã cập nhật. Giữ ảnh này để sinh viên thấy khoảng chậm tối đa 5 giây |
| `13-ket-qua-that-bai` | Dấu X đỏ, "Thanh toán không thành công", "Đơn đã bị hủy và bạn chưa bị trừ tiền.", huy hiệu "Đã hủy"; nút chính "Về trang chủ", nút phụ "Xem đơn hàng"; không có câu "đặt lại từ giỏ hàng" và không có nút thanh toán lại. Khớp ảnh tham chiếu 05 |
| `14-ket-qua-vnp-responsecode-00-noi-dung-khong-doi` | Địa chỉ có `?vnp_ResponseCode=00&vnp_TransactionStatus=00` nhưng đơn thật thất bại: nội dung giống hệt ảnh 13 (SC-003) |
| `15-ket-qua-khong-xac-dinh-duoc-don` | Xóa bộ nhớ phiên: "Không xác định được đơn", câu hướng dẫn và liên kết "Xem đơn của tôi" |
| `16-ket-qua-loi-tai-(phan-hoi-gia)` | Phản hồi giả 500: "Không tải được nội dung", "Hệ thống đang bận, vui lòng thử lại sau", nút "Thử lại". Khối lỗi không nằm trong thẻ viền như các trạng thái khác của trang (dùng thành phần lỗi chung, căn lề trái hơn 16px so với thẻ); chấp nhận, không sửa |
| `17-ket-qua-het-han-thanh-toan` | Đơn quá hạn thật (id 140, theo T069): "Đơn đã quá hạn thanh toán", "Đơn đã bị hủy do quá hạn thanh toán.", huy hiệu "Đã hủy" |

**T072 – đơn chờ thanh toán**

| Ảnh | Nhận xét |
|-----|----------|
| `20-don-cua-toi-co-don-cho-thanh-toan` | Hai hàng chờ thanh toán nổi bật (nền hồng nhạt, viền đỏ cam), chip "Chờ thanh toán", tổng tiền, "Còn 29:30 để thanh toán", nút "Xem chi tiết", "Hủy đơn", "Thanh toán 105.000₫". Các đơn khác là hàng thường. Lệch ảnh tham chiếu 06: viền hàng nổi bật màu đỏ chứ không phải cam, theo màu chủ đạo của `theme.css` (không sửa); bộ chip theo trạng thái đơn của 009 |
| `21-chi-tiet-don-cho-thanh-toan` | Tiến trình ngang bảy bước, bước "Chờ thanh toán" đang ở, ô đếm ngược lớn "29:24" kèm "Hết thời gian này đơn sẽ tự động hủy", nút "Hủy đơn" và nút chính "Thanh toán 120.000₫", câu "Bạn có thể hủy đơn trước khi thanh toán xong." Số tiền ở nút trùng "Tổng cộng" của đơn |
| `22-hop-thoai-huy-don-cho-thanh-toan` | Hộp thoại "Hủy đơn DH…?", câu "Đơn này chưa thanh toán nên bạn hủy được. Nếu bạn đã trả tiền ở cổng thanh toán, tiền sẽ được hoàn lại…", ô lý do không bắt buộc, "Không hủy" và "Hủy đơn". Không bấm hủy |
| `23-don-qua-han-dong-ho-0-an-nut-thanh-toan` | Đồng hồ về 0 chuyển thành "Đã quá hạn thanh toán. Đơn sắp tự hủy."; nút "Thanh toán" biến mất, còn "Hủy đơn" (đơn chưa bị hủy) |
| `24-cu-don-tu-huy-qua-han-truoc-khi-sua` (ảnh 24 cũ; ảnh 24 mới ở mục 14) | Khoảng 10 giây sau (ân hạn) đơn tự hủy ngay trên trang: "Đã hủy", lý do "Quá hạn thanh toán", tiến trình rút còn hai bước, không có khối hoàn tiền. Không có câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." (xem "Cần quyết định", mục 1) |
| `24b-don-qua-han-sau-khi-tai-lai-co-cau-chua-bi-tru-tien` | Cùng đơn sau khi tải lại trang: câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." đã hiện |
| `25-don-thanh-toan-that-bai` | "Đã hủy", lý do "Thanh toán thất bại", câu "Đơn đã bị hủy và bạn chưa bị trừ tiền.", không khối hoàn tiền |
| `26-chi-tiet-don-vnpay-da-tra` | Tiến trình bảy bước, đã qua "Chờ thanh toán" và "Đã thanh toán" (kèm giờ từ `paidAt` của payment-service), đang ở "Chờ quán xác nhận" kèm "Quán còn 28:56 để xác nhận"; còn nút "Hủy đơn", không còn nút "Thanh toán" |

**T073 – hoàn tiền**

| Ảnh | Nhận xét |
|-----|----------|
| `30-dang-hoan-tien-quan-tu-choi` | Đơn "Đã hủy" do quán từ chối (lý do và giờ); khối "Hoàn tiền" huy hiệu xanh "Đang hoàn tiền", "Hệ thống đang hoàn 145.000₫ về phương thức bạn đã thanh toán." Không hứa thời gian. Số tiền 145.000₫ bằng `amount`. Lệch ảnh tham chiếu 08: số tiền nằm trong câu chứ không đứng riêng một dòng |
| `31-dang-hoan-tien-thanh-toan-den-muon` | Đơn khách hủy khi chưa trả rồi tiền về muộn: thêm câu giải thích "Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại." |
| `32-chua-hoan-duoc-quan-tu-choi` | Huy hiệu đỏ "Chưa hoàn được", câu "Bạn đã thanh toán 145.000₫ nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn DH…". **Không có liên kết hay nút** (đã kiểm bằng mã trang: khối không chứa phần tử liên kết, nút, `mailto:` hay `tel:`). Lệch ảnh tham chiếu 09: chữ huy hiệu không có nền riêng vì trùng màu nền đỏ nhạt của thẻ (xem "Cần quyết định", mục 3) |
| `33-chua-hoan-duoc-thanh-toan-den-muon` | Đơn (f) cũng ở "Chưa hoàn được" (65.000₫). Câu giải thích riêng của thanh toán đến muộn không hiện ở trạng thái này (đúng thiết kế đã ghi ở mục 10) |
| `34-da-hoan-tien-quan-tu-choi`, `35-da-hoan-tien-thanh-toan-den-muon` | Huy hiệu xanh "Đã hoàn tiền", "Đã hoàn 145.000₫…" và "Đã hoàn 65.000₫…" (kèm câu giải thích thanh toán đến muộn ở ảnh 35) |
| `40-trang-dev-thanh-toan-va-hoan-tien` | `/dev/thanh-phan`, mục "Thanh toán VNPay và hoàn tiền (012)": đếm ngược dạng dòng và dạng khối, "Đã hết hạn" hai dạng, ba huy hiệu hoàn tiền, sáu trạng thái của `RefundCard` (đang hoàn, đã hoàn, chưa hoàn được, thanh toán đến muộn đang hoàn, đã hoàn, lỗi tải) |

### Chỗ sửa mã (1)

- `frontend/src/dev/DevComponentsPage.tsx` (6 dòng, dòng 580 – 595): mã đơn mẫu `DH-2612160061` đổi thành `DH2612160061`. Mã thật là `DH` + ngày + bốn chữ số (không có dấu gạch), và dấu gạch làm câu "Vui lòng giữ lại mã đơn …" bị ngắt dòng giữa mã ở khối "Chưa hoàn được". Sau sửa chụp lại ảnh 40. Kiểm tra: `npm test` 916/916 (57 tệp), `npm run lint` 0 cảnh báo, `tsc` sạch, `npm run build` đạt.

### Cần quyết định (sinh viên đã quyết, xem mục 14)

1. **Trang chi tiết đơn không làm mới `payments` khi đơn tự chuyển sang "Đã hủy" lúc khách đang xem.** Đơn quá hạn tự hủy ngay trên trang (ảnh 24) thì câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." không hiện, chỉ hiện sau khi tải lại trang (ảnh 24b), vì khi đó `payments` mới chuyển sang `CANCELLED` và trang không hỏi lại. Đây là hành vi, không phải bố cục, nên chưa sửa. Đề xuất: làm mới `payments` một lần khi `status` đơn đổi sang trạng thái cuối, hoặc cho `usePayment` hỏi lại thêm khi đơn đã `CANCELLED` mà `payments` còn `PENDING` (cùng mẫu `alsoPollWhile` ở Phase 5). Cần sinh viên quyết có sửa không (sửa thì thêm test).
2. **Câu "Vui lòng đợi trong giây lát, không đóng trang này." ở trang "Đang xác nhận"** (ảnh 10): ghi chú ảnh tham chiếu 03 nói câu này không cần vì đóng trang không làm mất đơn. Câu nằm trong `contracts/error-messages-delta.md`/mã hiện tại nên tôi giữ; nếu muốn bỏ thì đó là đổi chữ theo spec.
3. **Huy hiệu "Chưa hoàn được" trong thẻ đỏ nhạt** (ảnh 32, 33) hòa vào nền thẻ nên chỉ còn thấy chữ đỏ, khác ảnh tham chiếu 09 (huy hiệu có nền riêng). Ở trang dev (ảnh 40, huy hiệu đứng riêng) thì thấy rõ. Đề xuất: nếu muốn giống ảnh tham chiếu thì đổi nền thẻ "Chưa hoàn được" sang trắng và giữ viền đỏ; chưa sửa vì chạm vào `lib/status.ts`/`theme.css` hay `RefundCard` là quyết định thiết kế.

### Dữ liệu thử còn lại (khách `mau.khach01@example.com`, id 324)

| Nguồn | Mã đơn (id) |
|-------|-------------|
| Seed lần 1 | 124 đến 130 (DH2612160036 đến DH2612160042) |
| Seed lần 2 | 133 đến 139 (DH2612160045 đến DH2612160051) |
| Đặt qua giao diện | 131 (DH2612160043, chờ thanh toán, hạn 30 phút), 132 (DH2612160044, đã trả, chờ quán xác nhận), 140 (DH2612160052, đã tự hủy do quá hạn) |

Các đơn chờ thanh toán và chờ quán xác nhận ở trên sẽ tự hủy khi hết hạn 30 phút của chúng (đơn đã trả sẽ được hoàn tiền). Lệnh dọn do script in ra (không tự chạy), cho seed lần 1 và 2:

```text
docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('124','125','126','127','128','129','130','133','134','135','136','137','138','139'); DELETE FROM orders WHERE customer_id = 324 AND id IN (124,125,126,127,128,129,130,133,134,135,136,137,138,139);"
docker compose exec -T postgres psql -U payment_svc -d payment_db -c "DELETE FROM vnpay_ipn_logs WHERE txn_ref IN (SELECT txn_ref FROM payment_transactions WHERE payment_id IN (SELECT id FROM payments WHERE order_id IN (124,125,126,127,128,129,130,133,134,135,136,137,138,139))); DELETE FROM refunds WHERE payment_id IN (SELECT id FROM payments WHERE order_id IN (124,125,126,127,128,129,130,133,134,135,136,137,138,139)); DELETE FROM outbox_events WHERE aggregate_type = 'Payment' AND aggregate_id IN ('124','125','126','127','128','129','130','133','134','135','136','137','138','139'); DELETE FROM payments WHERE order_id IN (124,125,126,127,128,129,130,133,134,135,136,137,138,139) AND customer_id = 324;"
```

Ba đơn tạo qua giao diện (131, 132, 140) không có lệnh dọn do script in; dọn bằng cách thêm 131, 132, 140 vào hai lệnh trên.

Lưu ý bảo mật: kết quả công cụ Playwright có hiện địa chỉ trang Mock (có tham số `vnp_*` của cổng giả lập, khóa giả `MOCK0001`) ở một vài lần gọi. Không chép địa chỉ đó vào tệp nào, không có khóa hay mật khẩu nào bị in.

Chưa commit, chưa `git add`. T074 (duyệt ảnh) chờ sinh viên.

## 14. Sửa sau khi chụp ảnh (2026-12-17)

Đây là sửa **hành vi** để khớp yêu cầu đã có (FR-537 "chưa bị trừ tiền" dựa trên dữ liệu thanh toán; FR-552 và FR-554 khối "Hoàn tiền" theo dõi đến khi lệnh hoàn ở trạng thái cuối). **Không đổi spec, không đổi hợp đồng, không sửa backend.**

### Quyết định của sinh viên sau báo cáo mục 13

1. Sửa lỗi "chưa bị trừ tiền" không hiện khi đơn tự hủy ngay trên trang chi tiết (mục dưới).
2. Giữ câu "Vui lòng đợi trong giây lát, không đóng trang này." ở trang "Đang xác nhận" (không đổi chữ, `error-messages-delta.md` giữ nguyên).
3. **Không** đổi nền thẻ "Chưa hoàn được". Ghi nhận là **lệch đã biết** so với ảnh tham chiếu 09: trong thẻ hoàn tiền thất bại, nền thẻ đỏ nhạt trùng màu nền huy hiệu đỏ nên huy hiệu chỉ còn thấy chữ đỏ (ảnh 32, 33); ở trang dev, nơi huy hiệu đứng riêng, vẫn thấy rõ (ảnh 40). Không sửa mã, không đổi `lib/status.ts` hay `theme.css`.

### Lỗi và nguyên nhân

- **Hiện tượng.** Khách đang xem chi tiết đơn VNPAY đang chờ thanh toán; đơn tự hủy (`CANCELLED`, `PAYMENT_TIMEOUT`) ngay trên trang; câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." chưa hiện (ảnh 24 cũ, đổi tên `24-cu-don-tu-huy-qua-han-truoc-khi-sua.png`), chỉ hiện sau khi tải lại trang (ảnh 24b).
- **Nguyên nhân.** Câu này cần `payments` xác nhận `CANCELLED` hoặc `FAILED` không có khoản nào đã nhận. Lúc đơn sang `CANCELLED`, `payments` trong bộ nhớ vẫn là `PENDING` (payment-service chưa kịp xử lý sự kiện hủy), và trang chỉ hỏi lại payments theo nhịp 5 giây, nên câu hiện chậm tới 5 giây (cộng độ trễ sự kiện) thay vì ngay khi đơn đổi trạng thái. Ảnh 24 cũ chụp sát lúc đơn đổi nên chưa tới nhịp hỏi lại.

### Cách sửa

`frontend/src/features/orders/pages/OrderDetailPage.tsx`: thêm một `useEffect` (cùng `useRef` ghi nhớ đơn đã cuối hay chưa). Khi đơn VNPAY chuyển từ chưa cuối sang cuối (`COMPLETED` hoặc `CANCELLED`) trong lúc trang đang mở, gọi `payment.refetch()` **đúng một lần**. Không thêm vòng thăm dò: nhịp 5 giây vẫn do `pollMs` và `alsoPollWhile` (`shouldPollRefund`) quyết như Phase 5. Mở trang khi đơn đã ở trạng thái cuối thì không hỏi thêm (chỉ lần tải đầu); đơn COD không gọi payment-service.

### Kiểm tra `CONFIRMATION_TIMEOUT` (đã trả, quán không xác nhận, khách đang xem)

Khối "Hoàn tiền" **đã hiện ngay**, không cần tải lại, ngay cả trước khi sửa: `refundView` suy ra trạng thái "Đang hoàn tiền" từ đơn `CANCELLED` + `payments` đã `PAID` + chưa có lệnh hoàn, và `shouldPollRefund` bật nhịp 5 giây. Bằng chứng là test mới "CONFIRMATION_TIMEOUT sau khi đã trả: khối 'Hoàn tiền' hiện ngay khi đơn sang CANCELLED, không cần tải lại" (xanh cả khi chưa sửa) và test cụm E cũ "đơn hủy + PAID + chưa có lệnh hoàn (refund null)". Phần còn thiếu là cập nhật kết quả hoàn (`Đã hoàn tiền`) chậm tới 5 giây; lần hỏi lại một lần ở trên làm phần này nhanh hơn (test thứ hai của cặp CONFIRMATION_TIMEOUT).

### Test (viết trước, thấy đỏ rồi mới sửa)

Cụm F mới trong `OrderDetailPage.test.tsx` (5 ca):

| Ca | Trước khi sửa | Sau khi sửa |
|----|---------------|-------------|
| `PAYMENT_TIMEOUT`: nhịp 5 giây đơn sang `CANCELLED`, payments còn `PENDING`: hỏi lại một lần ngay, câu "chưa bị trừ tiền" hiện, tổng 3 lần gọi và không hỏi thêm sau 30 giây | **đỏ** (không tìm thấy câu) | xanh |
| `CONFIRMATION_TIMEOUT`: khối "Đang hoàn tiền" hiện khi đơn sang `CANCELLED` | xanh (đã có sẵn) | xanh |
| `CONFIRMATION_TIMEOUT`: hỏi lại một lần ngay, "Đã hoàn tiền" hiện không chờ nhịp sau, dừng hỏi khi lệnh hoàn cuối | **đỏ** (không tìm thấy "Đã hoàn tiền") | xanh |
| Đơn COD tự sang `CANCELLED`: không gọi payment-service | xanh | xanh |
| Mở trang khi đơn đã ở trạng thái cuối: chỉ một lần gọi payments | xanh | xanh |

Chứng minh bằng cách tạm vô hiệu mã sửa (đặt điều kiện `false &&`): đúng hai ca trên đỏ, 42 ca còn lại xanh; hoàn lại mã sửa thì 44/44 xanh. Toàn bộ: `npm test` **916 → 921** (57 tệp), `npm run lint` 0 cảnh báo, `tsc` sạch, `npm run build` đạt.

### Ảnh mới

`24-don-tu-huy-qua-han-thanh-toan.png` chụp lại bằng đúng tình huống đơn tự hủy trên trang (order-service tạm `1m/10s/30m`, đơn DH2612170001 đặt qua giao diện, lấy liên kết bị `page.route` chặn, không mở cổng). Đo thật: theo dõi mỗi 150 ms, câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." hiện **cùng lần quan sát** với "Đã hủy" / "Quá hạn thanh toán" (chênh dưới 150 ms), không tải lại trang. Ảnh: tiến trình hai bước (Chờ thanh toán 00:06, Đã hủy 00:07), thẻ lý do "Quá hạn thanh toán", dòng chữ nhỏ "Đơn đã bị hủy và bạn chưa bị trừ tiền.", không khối hoàn tiền; số tiền 80.000₫ khớp. Ảnh 24 cũ giữ (đổi tên `24-cu-...`, theo lựa chọn của sinh viên); ảnh 24b giữ nguyên.

Sau chụp, order-service đã trả về `3m/10s/7m` như đã duyệt.

## 15. T075 – đối chiếu số tiền với JSON của server (SC-002, 2026-12-17)

Cách làm: Playwright bắt thân JSON của các lời gọi GET (`/cart`, `POST /orders`, `/orders`, `/orders/{id}`, `/payments/orders/{id}`; không bắt `payment-link` nên không đọc `paymentUrl`), đọc chữ trên màn hình rồi so từng con số bằng chương trình, không dựa vào ảnh. Không phân tích định dạng tiền; số trên màn hình đổi từ `65.000₫` ra 65000.

| Màn hình | Số hiển thị | Số server | Nguồn server | Kết quả |
|----------|-------------|-----------|--------------|---------|
| Giỏ hàng: Tạm tính, Phí giao, Tổng cộng | 65.000₫, 15.000₫, 80.000₫ | 65000, 15000, 80000 | `GET /cart`: `subtotal`, `shippingFee`, `total` | khớp |
| Đặt hàng: Tạm tính, Phí giao, Tổng cộng, nút "Thanh toán qua VNPay · …" | 65.000₫, 15.000₫, 80.000₫, 80.000₫ | 65000, 15000, 80000 | `GET /cart` và `POST /orders` (`totalAmount` 80000) | khớp |
| Trang Mock: Số tiền | 80.000₫ | 80000 | `GET /payments/orders/142`: `amount` | khớp |
| Kết quả "Đang xác nhận" (đơn 142): Số tiền | 80.000₫ | 80000 | `GET /payments/orders/142`: `amount` | khớp |
| Kết quả thất bại (đơn 124): Số tiền | 125.000₫ | 125000 | `amount` (payments `FAILED`) | khớp |
| Kết quả đơn đã trả rồi bị hủy (đơn 132, payments `REFUNDED`): Số tiền và câu nhắc tiền | 80.000₫ và 80.000₫ | 80000 | `amount` | khớp |
| Kết quả đơn đã trả rồi bị hủy (đơn 136, payments `REFUNDED`): Số tiền và câu nhắc tiền | 145.000₫ và 145.000₫ | 145000 | `amount` | khớp |
| Đơn của tôi: tổng tiền của cả 10 hàng (gồm hàng chờ thanh toán DH2612170002 và nút "Thanh toán 80.000₫") | mỗi hàng bằng `totalAmount` của đơn; nút 80.000₫ | 10 hàng, 0 chỗ lệch; nút 80000 | `GET /orders`: `content[].totalAmount` | khớp |
| Chi tiết đơn chờ thanh toán (đơn 142): Tạm tính, Phí giao, Tổng cộng, dòng món, nút "Thanh toán 80.000₫" | 65.000₫, 15.000₫, 80.000₫, 65.000₫, 80.000₫ | 65000, 15000, 80000, 65000 (1 × 65000); payments `amount` 80000 | `GET /orders/142` (`subtotal`, `shippingFee`, `totalAmount`, `items[].lineTotal`) và `GET /payments/orders/142` | khớp |
| Hoàn tiền "Đã hoàn tiền" (đơn 136, DH2612160048) | 145.000₫ | 145000; đơn `totalAmount` 145000 | `GET /payments/orders/136`: `amount`, `refund.status` `SUCCESS` | khớp |
| Hoàn tiền "Đã hoàn tiền" (đơn 135, DH2612160047, thanh toán đến muộn) | 65.000₫ | 65000; đơn 65000 | như trên | khớp |
| Hoàn tiền "Chưa hoàn được" (đơn 127, DH2612160039) | 145.000₫ | 145000; đơn 145000 | `refund.status` `FAILED` | khớp |
| Hoàn tiền "Chưa hoàn được" (đơn 126, DH2612160038) | 65.000₫ | 65000; đơn 65000 | như trên | khớp |

**Kết luận: không có chỗ nào lệch.** Mọi số tiền ở đặt hàng, kết quả, danh sách, chi tiết và hoàn tiền bằng đúng `amount` hoặc `totalAmount` do server trả. Giá trị hoàn tiền bằng `amount` của thanh toán (cũng bằng tổng đơn trong các đơn thử). Đơn "Đang hoàn tiền" không chụp lại số ở lượt này (lệnh hoàn đã sang trạng thái cuối); số ở ảnh 30, 31 (145.000₫ và 65.000₫) khớp `amount` ở bảng trên.

Chỗ làm khác `tasks.md`: đặt thêm một đơn VNPAY qua giao diện (sinh viên đồng ý) vì các đơn chờ thanh toán cũ đã tự hủy; đơn 142 (DH2612170002) tự hủy sau 3 phút. Không bấm thanh toán, không mở cổng. Lưu ý bảo mật: kết quả công cụ Playwright một lần hiện lại địa chỉ trang Mock có tham số `vnp_*` của cổng giả lập; không chép vào tệp nào, đường dẫn trang Mock chỉ ghi là `/thanh-toan/cong-gia-lap`.

### Dữ liệu thử thêm (khách `mau.khach01@example.com`)

Đơn 141 (DH2612170001, đã tự hủy do quá hạn) và 142 (DH2612170002, đã tự hủy do quá hạn). Lệnh dọn (không tự chạy):

```text
docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('141','142'); DELETE FROM orders WHERE customer_id = 324 AND id IN (141,142);"
docker compose exec -T postgres psql -U payment_svc -d payment_db -c "DELETE FROM vnpay_ipn_logs WHERE txn_ref IN (SELECT txn_ref FROM payment_transactions WHERE payment_id IN (SELECT id FROM payments WHERE order_id IN (141,142))); DELETE FROM refunds WHERE payment_id IN (SELECT id FROM payments WHERE order_id IN (141,142)); DELETE FROM outbox_events WHERE aggregate_type = 'Payment' AND aggregate_id IN ('141','142'); DELETE FROM payments WHERE order_id IN (141,142) AND customer_id = 324;"
```

Cấu hình dịch vụ lúc kết thúc: order-service `3m/10s/7m`; payment-service `mock` + `accept` (khóa của cửa sổ này, độ dài 32). Chưa commit, chưa `git add`. T074, T076 để sinh viên; T077 chưa làm.

## 16. Tổng hợp cho Chương 4 (T077, 2026-12-17)

Mục này gom số đo đã ghi ở các mục trên. Mọi con số lấy nguyên từ mục nguồn, không làm tròn lại; chỗ nào chưa kiểm hoặc chỉ có bằng chứng một phần thì nói rõ. Ở lượt T077 không chạy lại test, smoke, docker hay seed.

### 16.1 Mốc xanh trước và sau, số test qua từng phase

**Frontend** (lệnh ở `frontend/`: `npm test`, `npm run lint`, `npm run build`, `npx tsc -p tsconfig.app.json --noEmit`):

| Mốc | Số test | Số tệp test | Lint | Build | Nguồn |
|-----|---------|-------------|------|-------|-------|
| Trước khi làm (T004) | **542** | 34 | 0 lỗi | đạt | mục 1.1 |
| Sau Phase 2 (T034) | **697** (+155) | 43 | 0 lỗi, 0 cảnh báo | đạt | mục 2.1 |
| Sau Phase 3 (T044) | **775** (+78) | 49 | 0 cảnh báo | đạt | mục 4 |
| Sau Phase 4 (T056) | **861** (+86) | 56 | 0 cảnh báo | đạt | mục 7 |
| Sau sửa nhỏ "payments tự khỏi sau lỗi đầu" | **878** (+17) | 56 | 0 cảnh báo | đạt | mục 9 |
| Sau Phase 5 (T061) | **916** (+38) | 57 | 0 cảnh báo | đạt | mục 10 |
| Sau sửa "chưa bị trừ tiền" (2026-12-17) | **921** (+5) | 57 | 0 cảnh báo | đạt | mục 14 |

Tổng tăng 542 → 921 là 379 test. Ở mọi mốc `git diff --stat frontend/package.json frontend/package-lock.json` rỗng (không thêm gói npm; ghi ở T004 và T034). Ghi chú về độ ổn định: ba lần (mục 4, mục 9 điểm 6, mục 10 điểm 6) có ca hết thời gian chờ 5 giây của Vitest khi máy đang bận (ca của hook có chờ thử lại thật 1 giây cộng 2 giây); chạy riêng và chạy lại cả bộ đều xanh, ca duy nhất bị đặt trần 30 giây ở mục 10. Chưa tìm thấy ca nào của 012 là nguyên nhân.

**Backend payment-service** (`.\mvnw.cmd -pl payment-service -am test`, Docker Desktop bật cho Testcontainers):

| Mốc | Số test | Lỗi | Lỗi chạy | Bỏ qua | Nguồn |
|-----|---------|-----|----------|--------|-------|
| Trước (T005) | **560** (49 tệp báo cáo) | 0 | 0 | 3 | mục 1.2 |
| Sau (T023) | **623** (+63) | 0 | 0 | 3 (cùng ba ca đã bỏ qua từ trước) | mục 2.2 |

Tăng 63 = 13 (`PaymentRemainingSecondsTest`) + 4 (`findLatestPending`) + 37 (`MockPaymentControllerTest`) + 1 (`MockPaymentNotConfiguredTest`) + 4 (`MockPaymentServiceStructureTest`) + 3 (`MockEndpointAbsentWhenVnpayTest`) + 1 (`PaymentConfigDefaultsTest`). Con số 623 là của lần chạy ở T023; chưa chạy lại sau Phase 1 (việc của T081).

### 16.2 Kết quả T024 (EXPLAIN) và T025 (đột biến M1)

**T024 – `findLatestPending`** (Testcontainers PostgreSQL 16; 30.000 dòng `payment_transactions` của 2.000 thanh toán, mỗi thanh toán 15 giao dịch, một phần ba `PENDING`, đã `ANALYZE`): kế hoạch dùng `Index Scan using idx_payment_transactions_payment` với điều kiện `payment_id`, lọc `status = 'PENDING'`, rồi `Incremental Sort` theo `created_at DESC, id DESC` và `Limit 1`; thực thi **0,047 ms, 11 buffer**; không quét tuần tự. Kết luận: không cần chỉ mục mới, **không cần migration `V5`**. Test tạm đã xóa.

**T025 – đột biến M1** (`ConditionalOnMockPayment.java`, dòng 20, `havingValue = "mock"` đổi thành `"vnpay"`; một đột biến duy nhất cho điều kiện "đường Mock chỉ tồn tại khi `PAYMENT_PROVIDER=mock`"):

| Bước | Kết quả |
|------|---------|
| Mã băm trước | `7071628c11358aff8c3bebfe97b863f5ae6c99cf` |
| Mã băm lúc đột biến | `0c1930eee298c992ab3b5b62294db01dfabf999d` |
| Chạy `MockPaymentControllerTest` và `MockEndpointAbsentWhenVnpayTest` | 40 test, **28 đỏ** (26 ở `MockPaymentControllerTest`, 2 ở `MockEndpointAbsentWhenVnpayTest`); không ca nào sống sót |
| Mã băm sau hoàn nguyên | `7071628c11358aff8c3bebfe97b863f5ae6c99cf` (bằng mã băm trước) |
| Chạy lại | 40 test, 0 lỗi, `BUILD SUCCESS` |

### 16.3 Smoke ở backend thật

Cấu hình: các dịch vụ chạy bằng `docker compose --profile gateway`; order-service `ORDER_PAYMENT_TIMEOUT=3m`, `ORDER_PAYMENT_GRACE=10s`, `ORDER_CONFIRM_TIMEOUT=7m`; payment-service `PAYMENT_PROVIDER=mock`, `PAYMENT_MOCK_REFUND_MODE=accept` (chi tiết ở mục 12). Mọi lần chạy đều đạt, không bước nào trượt.

| Script và chế độ | Lệnh (không kèm bí mật) | Kết quả | Thời gian | Số đo chính |
|------------------|--------------------------|---------|-----------|-------------|
| `smoke-011.ps1`, chế độ mock, lần 1 | `scripts/smoke-011.ps1` (V0 đến V8) | **44/44** | 32 giây | liên kết thanh toán lần đầu 2,7 giây; IPN thành công đến `PENDING_CONFIRMATION` 1,0 giây; IPN thất bại đến `CANCELLED` 1,1 giây; hoàn tiền sau khi quán từ chối 1,9 giây, sau tiền về muộn 1,1 giây |
| `smoke-011.ps1`, chế độ mock, `-Expiry` | `scripts/smoke-011.ps1 -Expiry -PaymentTimeoutSeconds 180 -ConfirmTimeoutSeconds 420` (V0 đến V9) | **70/70** | 471 giây | V9a: hạn thanh toán đến `CANCELLED` **16,8 giây** (cận 35 giây); V9b: đã trả, quán không xác nhận đến `CANCELLED` 3,0 giây rồi hoàn tiền 1,0 giây (cận 25 và 20 giây); V9c: đơn COD quá hạn xác nhận 2,2 giây (cận 25 giây); V9d: quán xác nhận kịp, sau hạn 15,7 giây vẫn `CONFIRMED`, `PAID` |
| `smoke-011.ps1`, chế độ container (T067) | không chạy riêng, dựa trên hai lần chạy ở trên | đạt theo T066 | không áp dụng | xem mục 16.7 điểm 2 |
| `smoke-012.ps1`, `PAYMENT_PROVIDER=mock` | `scripts/smoke-012.ps1` (V0 đến V6) | **26/26** | 21 giây | `paymentRemainingSeconds` 178 giây (hạn 180 giây), sau 3 giây còn 174 giây; đơn COD có trường và bằng `null`; `mock-result SUCCESS` đến `PENDING_CONFIRMATION` 0,3 giây; `FAILED` đến `CANCELLED` 1,0 giây; lần hai trả 409 `PAYMENT_NOT_PENDING`; khách khác nhận 404 `PAYMENT_NOT_FOUND` |
| `smoke-012.ps1`, `PAYMENT_PROVIDER=vnpay` (khóa và mã đơn vị giả, không gọi VNPay thật) | `scripts/smoke-012.ps1 -ExpectNoMock` (V0 và V7) | **12/12** | 10 giây | `mock-result` của chủ đơn trả 404 mã `NOT_FOUND`; payments vẫn `PENDING` |

Kết quả `smoke-011.ps1` khớp `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md` (cùng bộ bước V0 đến V9, không chỗ nào lệch), tức hợp đồng cũ của 011 vẫn đúng sau thay đổi của 012. Ngoài hai smoke, `seed-payment-states.ps1` chạy hai lần (lần 1 với `PAYMENT_MOCK_REFUND_MODE=fail`, lần 2 với `accept`): mỗi lần 32 bước, 0 trượt, `PENDING_PAYMENT` 2, `PENDING_CONFIRMATION` 1, `CANCELLED` 4 (mục 13).

### 16.4 Bảng tiêu chí thành công SC-001 đến SC-012

Tiêu chí lấy đúng từ `spec.md` (mục "Measurable Outcomes"), rút gọn lời. Cột kết quả chỉ có ba giá trị: đạt, chưa đạt, chưa kiểm. "Mục" là mục của tệp này; "T..." là task của `tasks.md`.

| SC | Tiêu chí | Kết quả | Bằng chứng |
|----|----------|---------|------------|
| SC-001 | Với dữ liệu mẫu và chế độ Mock, người dùng đã đăng nhập đi từ trang đặt hàng đến "Thanh toán thành công" kèm đúng mã đơn và số tiền trong **dưới 2 phút**, không cần hỏi ai | **đạt** | T045 (mục 6): sinh viên kiểm tay P1, đi hết luồng đặt VNPay, trang Mock, kết quả thành công, **dưới 1 phút** theo đo tay (chưa có số giây chính xác, cận là 2 phút). Phần backend: `smoke-012` V3, `mock-result SUCCESS` đến `PENDING_CONFIRMATION` 0,3 giây (mục 16.3). Mã đơn và số tiền đúng: ảnh `12-ket-qua-thanh-cong`, bảng T075 (mục 15) |
| SC-002 | 100% số tiền ở trang đặt hàng, kết quả, Đơn của tôi, chi tiết đơn khớp con số server trả; giao diện không tự cộng, trừ, nhân tiền | **đạt** | T075 (mục 15): bắt thân JSON của server và so từng con số bằng chương trình, không dựa vào ảnh; **13 hàng, 0 chỗ lệch** (giỏ hàng, đặt hàng gồm nút "Thanh toán qua VNPay", trang Mock, kết quả đang xác nhận, thất bại và hai đơn đã hoàn, danh sách 10 hàng cùng nút "Thanh toán", chi tiết đơn chờ thanh toán, hoàn tiền "Đã hoàn tiền" và "Chưa hoàn được"). Giới hạn: trạng thái "Đang hoàn tiền" (ảnh 30, 31) không được đối chiếu bằng chương trình ở T075 vì lệnh hoàn đã sang trạng thái cuối; chỉ đối chiếu gián tiếp (cùng số tiền với đơn tương ứng) |
| SC-003 | Trang kết quả hiển thị đúng cho bốn kết cục (thành công, thất bại, hết hạn, chờ quá giới hạn) và "không xác định được đơn"; đổi hay giả mạo tham số `vnp_` **không đổi** nội dung trong 100% lần thử | **đạt** | Test: `PaymentResultPage.test.tsx` (25 test; gồm "bỏ qua vnp_*: địa chỉ báo thành công nhưng payments trả FAILED vẫn 'Thanh toán không thành công'", các ca PAID, FAILED, hết hạn, hết 60 giây, không có mã đơn) và `resultView.test.ts`. Ảnh: 10 (đang xác nhận), 11 (chờ quá 60 giây), 12 (thành công), 13 (thất bại), 17 (hết hạn), 15 (không xác định được đơn), 14 (địa chỉ có `vnp_ResponseCode=00` mà nội dung giống hệt ảnh 13). T045: sinh viên sửa tay `vnp_*` trên địa chỉ, nội dung không đổi. Giới hạn: số lần thử giả mạo là ít (một test, một ảnh, kiểm tay của sinh viên), không có thử hàng loạt |
| SC-004 | Sau khi backend ghi nhận thanh toán, trang kết quả đang mở hiện "Thanh toán thành công" trong **10 giây**; IPN trễ quá giới hạn thì có thông báo hết giới hạn, không quay vô hạn; tab ẩn không gửi yêu cầu nào | **đạt** | Backend ghi nhận nhanh: IPN thành công đến `PENDING_CONFIRMATION` 1,0 giây (`smoke-011`), 0,3 giây (`smoke-012`). Trang hỏi payments mỗi 2 giây (test "PENDING: hỏi payments mỗi 2 giây"). Ảnh `12b` chụp 3,5 giây sau khi bấm thanh toán đã hiện "Thanh toán thành công" (huy hiệu đơn còn "Chờ thanh toán" vì đơn làm mới 5 giây, đúng thiết kế). Hết giới hạn: test "hết 60 giây: 'Chưa xác nhận được thanh toán' + 'Kiểm tra lại', dừng hỏi định kỳ" và ảnh 11. Tab ẩn: test "tab ẩn: không gửi payments; tab hiện lại: hỏi ngay". Ngân sách: tối đa 0,7 yêu cầu mỗi giây ở trang kết quả (test). Giới hạn: không đo đầu cuối "10 giây" bằng đồng hồ trong trình duyệt; kết luận dựa trên các số thành phần ở trên |
| SC-005 | Bấm "Thanh toán" hay nút đặt VNPay nhiều lần chỉ tạo **một** đơn và **một** yêu cầu lấy liên kết mỗi lần chờ; "Thử lại" không tạo đơn thứ hai | **đạt** | Test đếm số lời gọi: `CheckoutPage.test.tsx` "bấm nhiều lần chỉ tạo một đơn và một payment-link"; `PayButton.test.tsx` "bấm nhiều lần khi đang chờ vẫn một POST"; `PaymentStartPanel.test.tsx` "dưới StrictMode chỉ gửi đúng một POST payment-link" và "failed thử lại được (503): 'Thử lại' chỉ gọi lại payment-link, không đặt đơn mới"; `useStartPayment.test.tsx` "gọi start nhiều lần liên tiếp: chỉ một POST". Kiểm tay T076: `payment-link` trả liên kết đúng một lần (sinh viên báo đạt). Giới hạn: chưa đếm số đơn trong database sau khi bấm nhiều lần trên trình duyệt thật |
| SC-006 | Rà soát toàn bộ chữ trên các trạng thái mới: 0 chỗ hứa "đặt lại từ giỏ hàng", 0 liên kết hay kênh hỗ trợ, 0 chỗ hứa thời gian hoàn tiền, 0 chỗ nêu cứng số phút của hạn; mỗi mã lỗi mới trong năm mã `PAYMENT_*` có câu tiếng Việt riêng | **đạt** (đổi từ "chưa kiểm" ở T077; xem mục 18.4) | Kiểm tĩnh T081 (a) chạy ở mục 18.3: `grep` chữ cấm ở `features/payments`, `features/orders`, `layouts` (không tính test) khớp 12 dòng, phân loại **4 chú thích mã, 8 chữ 009 của `CheckoutPage.tsx` (giỏ hàng, không thuộc luồng thanh toán), 0 vi phạm**. Test chữ cấm theo trạng thái: `PaymentResultPage.test.tsx` ("FAILED: … không chữ cấm (SC-006)" và "không trạng thái nào có nút thanh toán hay chữ cấm"), `OrderDetailPage.test.tsx` ("không có chữ cấm (SC-006) và không nêu cứng số phút"), `OrdersPage.test.tsx` ("không có chữ cấm ở hàng chờ (SC-006) …"). Năm mã `PAYMENT_*`: `lib/commerceErrors.test.ts`, test "năm mã PAYMENT_*: mỗi mã một câu riêng, khác nhau và khác câu chung". Ảnh 32 và 33: khối "Chưa hoàn được" không có liên kết, nút, `mailto:` hay `tel:` (mục 13). Giới hạn: `grep` chỉ phủ ba thư mục và các từ khóa đã liệt kê; câu sai nghĩa mà không chứa từ khóa thì chỉ các test theo trạng thái bắt được |
| SC-007 | Đơn chờ thanh toán quá hạn không còn nút "Thanh toán" ngay khi đồng hồ về 0 và tự chuyển "Đã hủy" / "Quá hạn thanh toán" trong khoảng ân hạn cộng nhịp quét, khách không cần thao tác (đo bằng chế độ hạn ngắn của `smoke-011`) | **đạt** | Backend: `smoke-011 -Expiry` V9a, hạn thanh toán đến `CANCELLED` (`PAYMENT_TIMEOUT`) **16,8 giây**, cận 35 giây (ân hạn 10 giây cộng nhịp quét 10 giây cộng 10 giây cộng dung sai 5 giây), cấu hình 3 phút, 10 giây, 7 phút (mục 12, 16.3). Giao diện: test "đồng hồ về 0 khi đang xem: 'Thanh toán' biến mất" ở `OrdersPage.test.tsx` và `OrderDetailPage.test.tsx`, `PaymentCountdown.test.tsx`; ảnh 23 (đồng hồ về 0, nút "Thanh toán" ẩn, còn "Hủy đơn"); ảnh 24 sau sửa (mục 14): đơn tự hủy ngay trên trang, câu "chưa bị trừ tiền" hiện cùng lần quan sát với "Đã hủy" (chênh dưới 150 ms) |
| SC-008 | Đơn VNPAY bị hủy sau khi đã trả (quán từ chối, khách hủy, quán không xác nhận kịp, thanh toán đến muộn): khối "Hoàn tiền" đúng ba trạng thái (đang hoàn, đã hoàn, chưa hoàn được) khớp lệnh hoàn thật ở backend trong 100% kịch bản kiểm; đơn COD và đơn chưa nhận thanh toán không có khối này | **đạt** (có giới hạn về kịch bản) | Dữ liệu thật qua Mock (`seed-payment-states.ps1`, `PAYMENT_MOCK_REFUND_MODE=fail` rồi `accept`): "Đang hoàn tiền" (ảnh 30 quán từ chối, 31 thanh toán đến muộn), "Chưa hoàn được" (ảnh 32, 33), "Đã hoàn tiền" (ảnh 34, 35); số tiền khớp `amount` ở mục 15. Test: `RefundCard.test.tsx` 17 ca (mục 10), `OrderDetailPage.test.tsx` cụm E 16 ca và cụm F 5 ca (mục 14, gồm `CONFIRMATION_TIMEOUT`); đơn COD không gọi payment-service (test); đơn chưa nhận thanh toán không có khối, chỉ có câu "chưa bị trừ tiền" (mục 10, bảng trạng thái). Giới hạn: kịch bản "quán không xác nhận kịp" (`CONFIRMATION_TIMEOUT`) kiểm bằng test của giao diện (mục 14) và `smoke-011` V9b ở backend, chưa có ảnh trình duyệt với dữ liệu thật; kịch bản "khách hủy sau khi đã trả" không có trong bộ seed (seed (d) là khách hủy khi chưa trả) nên chưa kiểm riêng |
| SC-009 | Tìm trong mã giao diện, nhật ký chạy kiểm thử và tệp kiểm thử không thấy liên kết thanh toán thật; trình duyệt không lưu liên kết ở `localStorage` hay `sessionStorage` | **đạt theo kiểm tay của sinh viên (T076)**, cộng bằng chứng tự động | Kiểm tay T076 (sinh viên báo đạt): `sessionStorage` chỉ có khóa `giaodoan.payment.pendingOrder.v1`, `payment-link` trả liên kết đúng một lần, Console không in liên kết. Tự động: `frontend/src/features/payments/paymentUrlHygiene.test.ts` 9 test (T033; chèn tạm tệp vi phạm thì 3 test đỏ, xóa thì xanh), `NoSecretLeakTest` 5/5 (T021, T022; quét cả tệp Git theo dõi lẫn tệp mới, đủ bốn phương thức và ca "vòng đầy đủ"), ca (f) của `MockPaymentControllerTest` khẳng định khóa ký, `vnp_SecureHash` và `paymentUrl` không có trong phản hồi, nhật ký, cột văn bản của database. Ghi chú: công cụ Playwright dùng để chụp ảnh một vài lần hiện địa chỉ trang Mock (có tham số `vnp_*` của cổng giả lập, khóa giả) trong kết quả của công cụ; địa chỉ đó không được chép vào tệp nào (mục 13, 15) |
| SC-010 | Mỗi trang và trạng thái mới có ảnh chụp thật ở khoảng 1280px, đã mở xem từng tấm, sinh viên duyệt | **đạt** | 33 tệp PNG 1280×800 ở `specs/012-giao-dien-thanh-toan/anh/` (mục 13, 14), phủ đủ danh sách của SC-010: đặt hàng chọn VNPay (01), đang chuẩn bị (02, 03), lỗi lấy liên kết (04, 05, 06), Mock (07, 08), kết quả đủ trạng thái (10 đến 17), Đơn của tôi (20), chi tiết đơn chờ thanh toán (21), hộp thoại hủy (22), đơn quá hạn (23, 24, 24b), thất bại (25), đã trả (26), hoàn tiền ba trạng thái (30 đến 35), trang dev (40). Mọi ảnh đã mở xem bằng công cụ đọc ảnh và ghi nhận xét (mục 13; ảnh 24 mới ở mục 14). Sinh viên duyệt: ô T074 đã tick `[X]`. Ảnh dùng phản hồi giả có `(phan-hoi-gia)` trong tên |
| SC-011 | Khi `PAYMENT_PROVIDER=vnpay` đường Mock không tồn tại (kiểm bằng test và một đột biến thủ công); khi `mock`, hai kịch bản thành công và thất bại đều đi qua luồng IPN có chữ ký | **đạt** | Test: `MockEndpointAbsentWhenVnpayTest` 3 test (404 `NOT_FOUND`, ngữ cảnh không có controller và service Mock). Đột biến M1: 28 trên 40 test đỏ, hoàn nguyên đúng mã băm, chạy lại xanh (mục 16.2). Thật: `smoke-012 -ExpectNoMock` 12/12, `mock-result` trả 404 `NOT_FOUND`, payments vẫn `PENDING`. Chế độ mock: `MockPaymentControllerTest` 37 ca (các ca luồng và lỗi, kể cả ca (f) về bí mật; mục 2.2, 3), `smoke-012` V3 (SUCCESS đến `PENDING_CONFIRMATION` 0,3 giây) và V5 (FAILED đến `CANCELLED` 1,0 giây) trong 26/26; cùng kết quả với script giả lập IPN của `smoke-011` (44/44) |
| SC-012 | Bộ kiểm thử, lint và build của giao diện vẫn xanh; logic mới (FR-573) có kiểm thử tự động | **đạt** | Mốc 542 test xanh trước khi làm; sau cùng **921 test, 57 tệp** xanh, `npm run lint` 0 cảnh báo, `tsc` sạch, `npm run build` đạt (lần chạy ở mục 14, 2026-12-17; mục 16.1). Logic mới có test: ánh xạ mã lỗi (`commerceErrors.test.ts`), quyết định trang kết quả (`resultView.test.ts`), giới hạn thử lại và chờ (`useStartPayment.test.tsx`, `usePayment.test.tsx`, `PaymentResultPage.test.tsx`), đếm ngược (`PaymentCountdown.test.tsx`), khối hoàn tiền (`refundView.test.ts`, `RefundCard.test.tsx`), nút "Thanh toán" và "Hủy đơn" (`PayButton.test.tsx`, `OrdersPage.test.tsx`, `OrderDetailPage.test.tsx`), không lưu liên kết (`paymentUrlHygiene.test.ts`). Giới hạn: lần chạy kiểm cuối của T081 chưa làm; 921 là số của lần chạy gần nhất đã ghi |

**Đếm (cập nhật ở T081, mục 18.4): 12 đạt, 0 chưa đạt, 0 chưa kiểm.** Ở T077 là 11 đạt, 0 chưa đạt, 1 chưa kiểm (SC-006, chờ kiểm tĩnh của T081). SC-009 tính là đạt theo kiểm tay của sinh viên cùng bằng chứng tự động. Các giới hạn nêu ở cột bằng chứng (SC-002, SC-003, SC-004, SC-005, SC-008, SC-012) không làm đổi kết quả nhưng nên đọc khi trích số liệu.

### 16.5 Hạn chế đã biết (D184 của `research.md`)

1. **Trả hai lần ở hai liên kết**: mỗi lần bấm "Thanh toán" là một giao dịch mới (FR-121); VNPay có thể trừ tiền hai lần, hệ thống chỉ ghi nhận một và ghi cảnh báo, không tự hoàn (011). Giao diện chỉ giảm nhầm lẫn (khóa nút, không tự lấy liên kết, không mở tab mới). Đường Mock mô phỏng được (hai liên kết cùng `PENDING`, bấm `SUCCESS` hai lần thì lần hai trả `ipnRspCode` 02), nên minh họa được ở buổi demo.
2. **Mã đơn chỉ ở `sessionStorage` của một tab**: mở trang kết quả ở tab hay trình duyệt khác thì thấy "Không xác định được đơn" (ảnh 15), kèm liên kết tới "Đơn của tôi".
3. **Đồng hồ đếm ngược chỉ chính xác đến lần hỏi gần nhất** (tối đa 5 giây khi tab vừa hiện lại; neo vào đồng hồ đơn điệu); server vẫn là bên quyết định hủy.
4. **Sau khi đơn hủy mà payments `CANCELLED` hoặc `FAILED`, giao diện ngừng hỏi**: nếu một khoản tiền về muộn sau đó, khối hoàn tiền chỉ hiện khi khách tải lại trang (D176).
5. **Mock chọn giao dịch `PENDING` mới nhất**: nếu khách có hai liên kết, bấm ở trang Mock áp cho liên kết mới nhất, không phải liên kết đã mở (chỉ ở Mock; VNPay thật gắn theo `vnp_TxnRef`).
6. **Bản phát hành chạy `vnpay` vẫn chứa trang Mock**: trang không hoạt động (backend trả 404, trang nói "Cổng thanh toán thử nghiệm không bật", ảnh 08).
7. **Tám chip lọc đơn** (một "Tất cả" và bảy trạng thái) có thể xuống hàng ở cửa sổ hẹp hơn 1280px (ngoài phạm vi).
8. **Hạn thanh toán, ân hạn và hạn quán xác nhận là cấu hình backend**; giao diện không biết giá trị và không nêu số phút cứng.

Các hạn chế bổ sung phát sinh khi làm (ngoài D184): khóa ký ban đầu 64 ký tự của sinh viên chưa khôi phục, payment-service đang chạy bằng khóa 32 ký tự của cửa sổ làm việc (mục 12); hai câu "chưa bị trừ tiền" cùng tồn tại ở chi tiết đơn, không bao giờ hiện cả hai (mục 10, điểm 3); mặc định `PAYMENT_MOCK_PAY_URL` khác nhau giữa `docker-compose.yml` và `application.yml` (D185); chế độ `PAYMENT_PROVIDER=vnpay` chưa được sinh viên kiểm tay (mục 6), chỉ có test tự động và `smoke-012 -ExpectNoMock`.

### 16.6 Điểm lệch so với ảnh tham chiếu

**A. Lệch có chủ đích, đã ghi ở bảng "Khác với ảnh tham chiếu" của `spec.md`** (không nhắc lại lý do dài): ảnh 01 (biểu mẫu giao hàng là ô nhập, không có phí theo khoảng cách và khuyến mãi, hai ô phương thức với COD chọn sẵn và không nêu số phút, đường dẫn bước theo 009); ảnh 02 (đường dẫn trang Mock, không có "Quán" và đồng hồ chỉ khi lấy được từ server); ảnh 03 (đường `/thanh-toan/ket-qua` cố định, vòng quay theo `theme.css`); ảnh 04 (một đường cho mọi kết cục, định dạng `dd/MM/yyyy HH:mm`, thêm "Quán" và "Trạng thái" lấy từ `GET /orders`); ảnh 05 (bỏ câu "đặt lại từ giỏ hàng"); ảnh 06 (tám chip, "{n} món" thay cho dòng tóm tắt món); ảnh 07 (giữ cấu trúc chi tiết đơn của 009, nhãn theo `status.ts`, bỏ "Khuyến mãi" và địa chỉ quán); ảnh 08 và 09 (không hứa thời gian hoàn tiền, không "Liên hệ hỗ trợ", mọi mốc giờ lấy từ server).

**B. Lệch phát hiện khi chụp ảnh và duyệt (mục 13, 14):**

| Ảnh | Lệch | Xử lý |
|-----|------|-------|
| 07 (trang Mock) so với ảnh tham chiếu 02 | Thứ tự hai nút ngược ảnh tham chiếu (ảnh tham chiếu để "thất bại" trước; ở đây nút chính "Thanh toán thành công" đứng trước) | Chấp nhận: nút chính nên là hành động chính |
| 10 (đang xác nhận) so với ảnh tham chiếu 03 | Còn câu "Vui lòng đợi trong giây lát, không đóng trang này." trong khi ghi chú ảnh 03 nói không cần vì đóng trang không làm mất đơn | Sinh viên quyết **giữ** câu này (mục 14, quyết định 2); `error-messages-delta.md` không đổi |
| 12b | Huy hiệu đơn "Chờ thanh toán" cạnh "Thanh toán thành công" khi chụp 3,5 giây sau khi bấm | Đúng thiết kế (đơn làm mới 5 giây); giữ làm ảnh 12b, ảnh 12 chụp lại sau khi đơn cập nhật |
| 16 (lỗi tải) | Khối lỗi không nằm trong thẻ viền như các trạng thái khác của trang, căn lề trái hơn 16px (dùng thành phần lỗi chung) | Chấp nhận, không sửa |
| 20 (Đơn của tôi) so với ảnh tham chiếu 06 | Viền hàng nổi bật màu đỏ, ảnh tham chiếu màu cam; bộ chip theo trạng thái đơn của 009 | Giữ theo màu chủ đạo của `theme.css` |
| 30 (đang hoàn tiền) so với ảnh tham chiếu 08 | Số tiền nằm trong câu, không đứng riêng một dòng | Chấp nhận |
| 32, 33 ("Chưa hoàn được") so với ảnh tham chiếu 09 | Huy hiệu đỏ không có nền riêng vì trùng màu nền đỏ nhạt của thẻ, chỉ còn thấy chữ đỏ; ở trang dev, nơi huy hiệu đứng riêng (ảnh 40), vẫn thấy rõ | **Lệch đã biết**: sinh viên quyết **không đổi** nền thẻ (mục 14, quyết định 3); không sửa `lib/status.ts`, `theme.css` hay `RefundCard` |
| 24 (đơn tự hủy ngay trên trang) | Ảnh cũ thiếu câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." (lỗi hành vi, không phải bố cục) | Đã sửa ở mục 14; ảnh cũ giữ với tên `24-cu-don-tu-huy-qua-han-truoc-khi-sua`, ảnh mới `24-don-tu-huy-qua-han-thanh-toan` |

### 16.7 Chỗ hai mục của tệp này không khớp nhau, hoặc đã lỗi thời

Không tự chọn bên nào; ghi để người đọc biết khi trích dẫn. Không sửa các mục cũ (giữ nguyên làm nhật ký theo thời gian).

1. **Đánh số SC của 011 và 012 trùng nhau.** Mục 12 và mục 16.3 ghi "(SC-001, cận 10 giây)" và "(SC-004, cận 20 giây)" ở số đo của `smoke-011.ps1`; đó là SC của spec **011** (thanh toán ghi nhận đến đơn đổi trạng thái, hoàn tiền), không phải SC-001 (dưới 2 phút) hay SC-004 (hiện kết quả trong 10 giây) của spec 012 ở bảng mục 16.4. Số 10 giây ở SC-004 của 012 là cận của trang kết quả; 1,0 giây ở mục 12 là cận 10 giây của SC-001 của 011.
2. **"Hai chế độ" của `smoke-011.ps1` (T066 và T067) cùng chạy trên một hạ tầng.** T066 gọi là "chế độ mock", T067 là "chế độ container", nhưng cả hai dùng đúng một bộ container đang chạy (payment-service `mock`, mặc định mới của `PAYMENT_MOCK_PAY_URL`). T067 **không có lần chạy riêng**; sinh viên chọn dựa vào hai lần của T066 (mục 12). Vì vậy bằng chứng cho T067 là 44/44 và 70/70 của T066, không phải một kết quả độc lập.
3. **Mục 8, điểm 9** viết ô T045 "vẫn là `[ ]`" trong tệp trên máy; hiện `tasks.md` có T045 `[X]` (sinh viên đã tick). Câu đó đúng lúc viết và nay lỗi thời.
4. **Dòng cuối mục 15** viết "T074, T076 để sinh viên; T077 chưa làm"; hiện T074, T075, T076 đều `[X]` và T077 đang được làm ở mục này.
5. **Mục 13, dòng ảnh 24** nói đơn tự hủy không có câu "chưa bị trừ tiền" (lỗi), còn mục 14 nói đã sửa và có câu. Không mâu thuẫn: mục 13 mô tả **ảnh cũ** (đã đổi tên `24-cu-...`), mục 14 mô tả ảnh mới.
6. **Số ảnh**: mục 13 ghi 32 ảnh (lúc chụp xong T073); mục 14 thêm ảnh 24 mới và đổi tên ảnh 24 cũ, nên hiện có **33** tệp (đếm bằng `ls anh`, 33 dòng).
7. **Hai câu "chưa bị trừ tiền"** (mục 10, điểm 3) cùng tồn tại: "Đơn đã bị hủy và bạn chưa bị trừ tiền." (T054, cho `PAYMENT_FAILED` và `PAYMENT_TIMEOUT`) và "Bạn chưa bị trừ tiền cho đơn này." (T059 và D176, cho lý do hủy khác). Không hiện cả hai cùng lúc; `research.md` D176 chỉ nhắc câu thứ hai.
8. **Số đo kích thước gói** khác nhau giữa các mục (mục 1.1 ghi `index-*.js` 779,64 kB, mục 4 ghi 797 kB): hai thời điểm khác nhau, cùng là cảnh báo có từ trước, không phải mâu thuẫn.
9. **Số test hết giờ khi máy bận** xuất hiện ở ba mục (mục 4, mục 9 điểm 6, mục 10 điểm 6) với cùng một nguyên nhân; số test cuối vẫn là 921 xanh.

### 16.8 Việc còn lại sau T077

T078 (gọi `speckit-converge`) ghi ở mục 17. T079, T080, T081 chưa làm. Chưa commit, chưa `git add`.

## 17. T078 – đối chiếu mã với spec, plan, tasks bằng `speckit-converge` (2026-12-17)

**Đã gọi skill `speckit-converge` bằng công cụ `Skill`** trong lượt này. Skill chạy theo hợp đồng của nó: chỉ được thêm một mục "Convergence" vào cuối `tasks.md`, không sửa `spec.md`, `plan.md`, mã hay task đã có; nếu không còn việc thì để `tasks.md` nguyên vẹn.

**Kết quả: không có phát hiện cần thêm task mới (outcome `converged` cho phần mã). Skill không thêm task nào vào `tasks.md`.** Mã không lệch spec ở chỗ nào đo được trong phạm vi các tệp mà `plan.md` và `tasks.md` nêu tên.

Phạm vi đã đối chiếu và cách làm (chỉ đọc mã, không chạy test, smoke, docker hay seed):

| Hạng mục | Cách kiểm | Kết quả |
|----------|-----------|---------|
| Mọi đường dẫn tệp mà `plan.md` và `tasks.md` nêu tên | Duyệt từng đường dẫn `frontend/src`, `payment-service/src`, `scripts`, `docs`, `api-gateway/src` và kiểm tồn tại | Không thiếu tệp nào |
| FR-513, SC-009 (liên kết thanh toán không bị lưu hay in) | `grep paymentUrl` ở mã không phải test của frontend; `grep localStorage sessionStorage` ở `features/payments` và `features/orders` | `paymentUrl` chỉ có ở `api/types.ts` (kiểu và chú thích) và `hooks/useStartPayment.ts` (một chỗ chuyển cổng `gatewayNavigator.go`); `sessionStorage` chỉ ở `pendingOrder.ts`; không có `localStorage` |
| FR-504 (không dùng giờ máy khách) | `grep Date.now`, `new Date(`, `performance.now` ở hai thư mục | Chỉ `performance.now()` (đồng hồ đơn điệu) cho cửa sổ chờ 60 giây, tổng 15 giây thử lại và neo đếm ngược; `new Date(...)` ở `confirmCountdown.ts` chỉ dựng cặp mốc giả từ số giây của server; không có `Date.now()` |
| FR-571 (không thêm gói npm) | `git diff --stat HEAD -- frontend/package.json frontend/package-lock.json` | Rỗng |
| FR-571 (một lớp gọi API) | `grep fetch(`, `XMLHttpRequest`, `RestTemplate` ở mã không phải test | Không có |
| FR-503 (một nguồn nhãn) | `grep` ba nhãn hoàn tiền ở mã không phải test | Nhãn thật ở `lib/status.ts` (các dòng 80 đến 82); ở `RefundCard.tsx` chỉ có chú thích; `DevComponentsPage.tsx` chỉ dùng làm tên mẫu của trang dev (không vào bản build) |
| FR-507, SC-006 (chữ cấm) | `grep` các từ cấm ở `features/payments`, `features/orders`, `layouts`, không tính test | Các dòng khớp đều là chú thích hoặc chữ của luồng giỏ hàng 009 ở `CheckoutPage.tsx` ("Không tải được giỏ hàng", "Về giỏ hàng", "Quay lại giỏ hàng", "Sửa giỏ hàng"; không thuộc trạng thái thanh toán mới). Không có chữ của trạng thái thanh toán mới nào hứa "đặt lại từ giỏ hàng", nêu liên kết hỗ trợ hay nêu cứng số phút. Đây chỉ là đối chiếu của converge; bản kiểm tĩnh có phân loại chính thức vẫn là T081 (a), chưa làm |
| FR-509, bảng trang của quy luật giao diện | Đối chiếu `router.tsx` và `docs/frontend-quy-luat-giao-dien.md` | Hai đường `thanh-toan/ket-qua` và `thanh-toan/cong-gia-lap` có ở nhóm khách hàng (`router.tsx` dòng 59 và 60) và ở bảng trang (dòng 79 và 80) |
| FR-572 (đúng hai thay đổi backend) | Đối chiếu mã payment-service | `mock/ConditionalOnMockPayment.java`, `MockPaymentController.java`, `MockPaymentService.java` và trường `paymentRemainingSeconds` ở `PaymentStatusResponse.java`; không thấy tệp Gateway, order-service hay migration mới (đã kiểm ở T025 và trạng thái git) |
| D185 (hai mặc định của `PAYMENT_MOCK_PAY_URL`) | Đối chiếu `docker-compose.yml`, `application.yml`, `.env.example` | `docker-compose.yml` mặc định `http://localhost:5173/thanh-toan/cong-gia-lap`; `application.yml` giữ `https://mock.vnpay.invalid/...`; `.env.example` ghi chú; đúng D185 |

**Phần mã làm thêm ngoài danh sách task (gap type `unrequested`), đã có lý do ghi sẵn nên không thêm task xóa hay xem lại:** tùy chọn `pollUntilLoaded` và `alsoPollWhile` của `usePayment` (mục 9, mục 10), prop `onExpire` của `PaymentCountdown` (mục 8 điểm 2), prop `amount` của `PayButton` và hằng `PAYMENT_LINK_TIMED_OUT_MESSAGE` (mục 8 điểm 3), prop `loadError` của `RefundCard` (mục 10 điểm 2), và `useEffect` làm mới payments một lần khi đơn sang trạng thái cuối (mục 14). Tất cả phục vụ trực tiếp FR-532, FR-536, FR-537, FR-554 hoặc FR-506, có test và đã được sinh viên thấy trong báo cáo; mức độ LOW, không có việc cần làm.

**Việc còn lại đã nằm sẵn trong `tasks.md`, nên converge không thêm bản sao:** T079 (cập nhật `docs/tien-do-thiet-ke-csdl.md`; các dòng 978, 1041 và 1049 của tệp đó vẫn ghi giao diện thanh toán chưa làm và "Trang giả lập Mock thuộc 012"), T080 (dòng 158 của `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md` vẫn là "Trang giả lập Mock thuộc 012."), T081 (kiểm cuối và hai kiểm tĩnh, gồm bản rà chữ cấm chính thức của SC-006).

**Chỗ chưa có bằng chứng nhưng không phải thiếu mã** (không thêm task vì cần dữ liệu thật hoặc kiểm tay, đã ghi ở mục 16.4): số giây chính xác của SC-001, đếm số đơn trong database sau khi bấm nhiều lần (SC-005), ảnh trình duyệt của kịch bản "quán không xác nhận kịp" và "khách hủy sau khi đã trả" (SC-008).

**Hook của tiện ích companion** (`before_converge`, `after_converge`, đều `optional: false`): **chưa chạy được**. Hai hook gọi `python3 .specify/extensions/companion/scripts/write-context.py`, mà máy này chỉ có bản giữ chỗ của Windows (`python3` không chạy). Việc ghi trạng thái cho Companion GUI vì vậy không được thực hiện; không ảnh hưởng tới kết quả đối chiếu.

## 18. Kiểm cuối (T079 đến T081, 2026-12-17)

Chạy ở lượt cuối của tính năng. Không chạy docker compose, seed, smoke hay `clean-test-data.ps1`; lệnh test backend không phải dừng hay bật container. Không in khóa, mật khẩu hay `paymentUrl`. Chưa commit, chưa `git add`.

### 18.1 T079 – `docs/tien-do-thiet-ke-csdl.md`

Thêm mục **22. Tính năng 012-giao-dien-thanh-toan** ở cuối tệp theo khuôn mục 20 và 21: 22.1 Đã làm (hai thay đổi backend, giao diện P1 đến P3, câu lỗi và hợp đồng, sửa nhỏ sau khi chụp ảnh, hai script, kiểm thử, đột biến M1, `EXPLAIN`, smoke, ảnh), 22.2 Quyết định mới (D161 đến D185, riêng D185 ghi đầy đủ: `application.yml` dùng `https://mock.vnpay.invalid/paymentv2/vpcpay.html`, `docker-compose.yml` dùng `http://localhost:5173/thanh-toan/cong-gia-lap`; chạy từ IDE phải tự đặt biến `PAYMENT_MOCK_PAY_URL` cùng `-Duser.timezone=UTC`), 22.3 Hạn chế đã biết, 22.4 Việc để lại. Số liệu lấy từ mục 16 của tệp này. Hai dòng cũ ở mục 21 chỉ được **nối thêm** một câu "Cập nhật 2026-12-17 ... xem mục 22", không xóa chữ cũ: dòng 1041 (mục 21.3, "Trang giả lập Mock thuộc 012; ...") và dòng 1049 (mục 21.4, "Giao diện thanh toán (012) và `notification-service`: chưa làm."). Dòng 978 ở mục 20 (nhật ký của 010) không sửa. Tệp giữ CRLF; diff theo `git diff --ignore-cr-at-eol` gồm 2 dòng đổi (hai dòng nối thêm) và phần mục 22 thêm mới.

Ghi chú: mục 21.4 của tệp đó viết "payment-service ở `V3`" và coi ba việc củng cố là chưa làm; mã hiện tại có `payment-service/src/main/resources/db/migration/V4__payment_transactions_reconcile.sql`, gói `reconcile` và `order-service` có `V3__order_request_fingerprint.sql` (trong thư mục `target/classes`). Đây không thuộc 012, nên không sửa; mục 22 chỉ dẫn `research.md` D183 (kế tiếp là `V5`).

### 18.2 T080 – `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`

Dòng 158 `- Trang giả lập Mock thuộc 012.` (đọc lại trước khi sửa, dòng 159 về `paymentDeadline` đúng như mô tả) đã đổi thành `- Trang giả lập Mock: đã xong ở 012, xem specs/012-giao-dien-thanh-toan/ket-qua.md.` Kiểm bằng `git diff --ignore-cr-at-eol --stat`: **1 insertion, 1 deletion**, đúng một dòng đổi; dòng 159 và mọi dòng khác không đổi; dấu xuống dòng CRLF của dòng được giữ.

### 18.3 T081 – kiểm cuối

**(1) Backend** – `.\mvnw.cmd -pl payment-service -am test` (chạy bằng Git Bash là `./mvnw.cmd`; Docker Desktop đang bật cho Testcontainers):

| Mô-đun | Số test | Lỗi | Lỗi chạy | Bỏ qua |
|--------|---------|-----|----------|--------|
| `event-consumer-common` | 18 | 0 | 0 | 0 |
| `payment-service` | **623** | 0 | 0 | 3 |

`BUILD SUCCESS`, tổng 4 phút 58 giây (`payment-service` 4 phút 25 giây). So với mốc 623 của T023: **bằng nhau** (không tăng, không giảm; ba ca bỏ qua vẫn là ba ca đã bỏ qua từ mốc 560).

**(2) Frontend** (chạy ở `frontend/`):

| Lệnh | Kết quả |
|------|---------|
| `npm test` | **921 test đạt, 57 tệp, 0 trượt** (Vitest 5.1.0, 35,54 giây); bằng mốc 921 của mục 14 |
| `npm run lint` | thoát `0`, không in cảnh báo nào (oxlint) |
| `npx tsc -p tsconfig.app.json --noEmit` | sạch, không in gì |
| `npm run build` | đạt (`built in 1.27s`); cảnh báo gói lớn hơn 500 kB có từ trước (`index-*.js` 807,43 kB, gzip 247,25 kB); `grep -rl thanh-phan dist` không có kết quả, tức trang dev `/dev/thanh-phan` không nằm trong bản build |

**(3) `git status`** (từ gốc kho mã, đối chiếu các mục "Commit gợi ý" của Phase 0 đến 7):

- **Tệp của 012 đang sửa, chưa commit:** `docs/tien-do-thiet-ke-csdl.md`, `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`, `specs/012-giao-dien-thanh-toan/ket-qua.md`, `specs/012-giao-dien-thanh-toan/tasks.md`. Khớp danh sách "Commit gợi ý" của Phase 7 (`docs/tien-do-thiet-ke-csdl.md`, `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`, `specs/012-giao-dien-thanh-toan/{tasks.md,ket-qua.md}`).
- **Không có thay đổi** ở `frontend/`, `payment-service/`, `scripts/` (ngoài `scripts/seed/anh/`), `api-gateway/`, `order-service/`, `database/`.
- **Tệp ngoài 012 đã sửa sẵn từ trước, không đụng, chỉ liệt kê:** `.claude/settings.json`, `.specify/extensions.yml`, `.specify/extensions/.registry`, `.specify/integrations/claude.manifest.json`, `docs/tham-chieu/anh-nguon.md`; 22 mục dưới `scripts/seed/anh/` (ảnh `.jpg` đã sửa và 4 ảnh mới chưa theo dõi); 22 mục `.claude/skills/speckit-companion-*` chưa theo dõi; chưa theo dõi: `.specify/events.py`, `.specify/extensions/companion/`, `dishes-tmp.json`, `prompt-antigravity-anh-mau.md`, `specs/011-vnpay-hoan-tien-qua-han/.gitignore`, `specs/012-giao-dien-thanh-toan/.gitignore`.

**(4a) Kiểm tĩnh chữ cấm** (SC-006, FR-507, D172). Lệnh đã dùng (Git Bash, từ gốc kho mã, đúng như T081 (a) viết):

```text
grep -rniE "giỏ hàng|đặt lại|hỗ trợ|[0-9]+ phút|mười phút" --include="*.ts" --include="*.tsx" --exclude="*.test.ts" --exclude="*.test.tsx" frontend/src/features/payments frontend/src/features/orders frontend/src/layouts
```

Kết quả: **12 dòng khớp**. Đã xem từng dòng; `git blame` cho thấy cả tám dòng của `CheckoutPage.tsx` có từ commit `feat(009)` và chưa bị 012 đụng tới.

| # | Vị trí | Chữ khớp | Phân loại | Lý do |
|---|--------|----------|-----------|-------|
| 1 | `features/payments/constants.ts:2` | `"10 phút"` | Chú thích mã, không hiển thị | Chú thích nói chính hằng số không nêu "10 phút"; hạn lấy từ server |
| 2 | `features/payments/hooks/useStartPayment.ts:35` | `5 phút` | Chú thích mã, không hiển thị | Nói về thời gian giữ của bộ nhớ đệm mutation, lý do không dùng `useMutation` |
| 3 | `features/payments/pages/PaymentResultPage.tsx:21` | `giỏ hàng`, `đặt lại`, `hỗ trợ` | Chú thích mã, không hiển thị | Chú thích khẳng định quy tắc SC-006 cho các câu của trang |
| 4 | `features/orders/components/ConfirmCountdown.tsx:8` | `đặt lại` | Chú thích mã, không hiển thị | "đặt lại mốc" nghĩa là đặt lại giá trị của đồng hồ; mã của 009 |
| 5 | `features/orders/pages/CheckoutPage.tsx:51` | `Không tải được giỏ hàng` | Chữ 009, không thuộc luồng thanh toán | Lỗi tải giỏ ở trang đặt hàng, trước khi có đơn |
| 6 | `CheckoutPage.tsx:55` | `Không tải được giỏ hàng, vui lòng thử lại` | Chữ 009 | Như dòng 5 |
| 7 | `CheckoutPage.tsx:150` | `Giỏ hàng trống hoặc đã hết hạn` / `Giỏ hàng trống` | Chữ 009 | Trạng thái giỏ trống; nằm **sau** nhánh `PaymentStartPanel` (dòng "Phải đứng TRƯỚC nhánh giỏ trống"), nên không hiện trong lúc chuẩn bị thanh toán |
| 8 | `CheckoutPage.tsx:156` | `Về giỏ hàng` | Chữ 009 | Nút điều hướng ở trạng thái giỏ trống |
| 9 | `CheckoutPage.tsx:187` | `Quay lại giỏ hàng` | Chữ 009 | Liên kết điều hướng khi giỏ chưa sẵn sàng |
| 10 | `CheckoutPage.tsx:210` | `Sửa giỏ hàng` | Chữ 009 | Liên kết sửa giỏ ở thẻ "Đơn hàng" trước khi đặt |
| 11 | `CheckoutPage.tsx:245` | `Về giỏ hàng` | Chữ 009 | Nút trong thông báo lỗi `CART_EMPTY` |
| 12 | `CheckoutPage.tsx:286` | `Quay lại giỏ hàng` | Chữ 009 | Liên kết dưới nút đặt hàng |

Phân loại: **4 chú thích mã, 8 chữ 009, 0 vi phạm.** Không có dòng nào là chữ của giao diện thanh toán hay của đơn chờ thanh toán; không có chỗ nào hứa "đặt lại từ giỏ hàng", nêu liên kết hay kênh hỗ trợ, hay nêu cứng số phút của hạn thanh toán. Lý do giữ tám dòng của `CheckoutPage.tsx`: đó là điều hướng về giỏ hàng trước khi đặt đơn (chức năng của 009), không phải lời hứa sau thất bại thanh toán.

**(4b) Không thêm gói npm:** `git diff --stat frontend/package.json frontend/package-lock.json` **rỗng**.

### 18.4 SC-006 sau T081

Hàng SC-006 ở bảng mục 16.4 đã đổi từ "chưa kiểm" sang **đạt**. Lý do: bản kiểm tĩnh còn thiếu ở T077 nay đã chạy (12 dòng, 0 vi phạm, bảng 18.3 (4a)); cộng với bằng chứng test có sẵn: ba test chữ cấm theo trạng thái (`PaymentResultPage.test.tsx`, `OrderDetailPage.test.tsx`, `OrdersPage.test.tsx`) và test `năm mã PAYMENT_*: mỗi mã một câu riêng, khác nhau và khác câu chung` ở `lib/commerceErrors.test.ts`. Đếm cuối của bảng mục 16.4: **12 đạt, 0 chưa đạt, 0 chưa kiểm.** Giới hạn của bản kiểm: `grep` chỉ phủ ba thư mục của T081 (a) và chỉ bắt các từ khóa đã liệt kê; câu sai theo nghĩa nhưng không chứa từ khóa thì chỉ được các test theo trạng thái bắt.
