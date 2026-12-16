# Kế hoạch triển khai: Giao diện thanh toán VNPay cho khách hàng (012)

**Nhánh**: `012-giao-dien-thanh-toan` | **Ngày**: 2026-12-16 | **Spec**: [spec.md](spec.md) (đã clarify, Q1–Q8 đã chốt)

**Đầu vào**: `specs/012-giao-dien-thanh-toan/spec.md`; quyết định ở [research.md](research.md) (D161–D185).

## Tóm tắt

Làm phần giao diện khách hàng cho luồng thanh toán VNPay mà 011 đã dựng ở backend: chọn VNPay ở trang đặt hàng, chuyển cả trang sang cổng, trang kết quả quyết bằng `GET /payments/orders/{orderId}`, nút "Thanh toán" cho đơn chờ thanh toán (danh sách và chi tiết), đếm ngược hạn thanh toán, khối hoàn tiền. Có **đúng hai thay đổi backend** ở payment-service (FR-572):

1. Đường Mock `POST /payments/orders/{orderId}/mock-result`, chỉ tồn tại khi `PAYMENT_PROVIDER=mock`; tự dựng tham số IPN, ký, gọi `VnpayIpnService.process` trong cùng tiến trình (D161–D165).
2. Trường `paymentRemainingSeconds` ở `GET /payments/orders/{orderId}` theo mẫu `confirmRemainingSeconds` của 008 (D166).

Gateway, order-service, database, hợp đồng cũ **không đổi**. Không migration, không gói npm mới, không dependency Maven mới. Giao diện thêm module `features/payments/` và hai trang (`/thanh-toan/ket-qua`, `/thanh-toan/cong-gia-lap`), sửa nhỏ 22 chỗ ở mã 009 (D178).

## Technical Context

**Ngôn ngữ/phiên bản**: Frontend TypeScript 7.0.2, React 19.3.1, Vite 8.3.8. Backend Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4 (theo `docs/phien-ban-cong-nghe.md`, không đổi).

**Phụ thuộc chính**: Tailwind 4.3.5, shadcn/ui (radix-ui 1.8.1), TanStack Query 5.108.0, React Router 8.5.1, Axios 1.21.1 (một instance `http`), react-hook-form 7.92.0, zod 4.6.7, lucide-react. Backend: `VnpayIpnService`, `VnpaySigner`, `PaymentUrlBuilder`, `PaymentRepository`, `PaymentTransactionStore`, `Clock` (đều có sẵn). **Không thêm** phụ thuộc nào.

**Lưu trữ**: không đổi. Không bảng mới, không cột mới, không migration. Frontend: `sessionStorage` một khóa `giaodoan.payment.pendingOrder.v1` (chỉ mã đơn, D171).

**Kiểm thử**: Vitest 5.1.0 + jsdom + Testing Library (adapter Axios giả `src/test/mockAdapter.ts`); JUnit 6.0.3 + Testcontainers (PostgreSQL 16, Kafka 4.3.1). Mốc giữ xanh: frontend 542 test, payment-service 560 test, `npm run lint`, `npm run build` (D179).

**Nền tảng đích**: web máy tính ~1280px (không responsive, không 390px).

**Loại dự án**: web (frontend `frontend/`, một service backend `payment-service`).

**Mục tiêu hiệu năng**: tổng yêu cầu mỗi giây của một khách ≤ ~3 (xấu nhất), giới hạn Gateway 10/giây dồn 20 (D169). Trang kết quả hiện đúng trong ≤ 10 giây sau IPN ở smoke (đo ở 011, IPN ~2 giây).

**Ràng buộc**: không in/lưu `paymentUrl` (D170); khóa chỉ qua biến môi trường; không tính tiền ở frontend; không hằng số hạn cứng ("10 phút", "7 phút") trong chữ giao diện; không thêm trang ngoài quy luật (hai trang do Q1 đã chốt).

**Quy mô**: 2 trang mới, 1 module, ~25 tệp mới ở frontend, ~6 tệp mới và 4 tệp sửa ở payment-service, 22 chỗ sửa mã 009.

## Kiểm tra Hiến chương

Đã đọc `.specify/memory/constitution.md`; kiểm lại sau Phase 1 (thiết kế) — **không có vi phạm**.

| Nguyên tắc | Kết quả | Căn cứ |
|---|---|---|
| I. Ranh giới service (mỗi service một database, không FK liên database, không đọc database service khác) | **Đạt** | Mọi thay đổi backend nằm trong payment-service, chỉ đọc `payments`, `payment_transactions` của chính nó. Truy vấn mới `findLatestPending` cùng database. Giao diện gọi qua Gateway. order-service không đổi; trang kết quả đọc đơn qua `GET /orders` có sẵn (REST đọc). |
| II. Sự kiện cho ghi, REST cho đọc; chỉ OpenFeign cho backend; một Axios cho frontend | **Đạt** | Đường Mock **không ghi trực tiếp**: gọi `VnpayIpnService.process` trong tiến trình, rồi `PaymentResultService.apply` ghi và phát outbox như IPN thật (D164, có test cấu trúc cấm `UPDATE`/`INSERT` riêng). Không thêm client HTTP backend. Frontend dùng đúng instance Axios `http` của `lib/http.ts`. |
| III. Xác thực tập trung tại Gateway | **Đạt** | Gateway **không đổi**; đã kiểm mã: luật `/api/payment-service/payments/**` → CUSTOMER phủ `/payments/orders/{id}/mock-result` (D163). `RoleInterceptor` của payment-service cũng phủ. Danh tính lấy từ `X-User-Id`. Khóa ký chỉ từ `VNPAY_HASH_SECRET`, không vào giao diện; `paymentUrl` không lưu, không in. |
| IV. Flyway, `ddl-auto=validate` | **Đạt** | Không migration. Nếu về sau cần: payment-service kế tiếp là `V5`. Không sửa `V1`–`V4`. |
| V. Spec-Driven | **Đạt** | Qua specify → clarify → plan; dừng để duyệt trước tasks. Không viết mã trước khi có `tasks.md`; không tự chạy implement. |
| VI. Hỏi không đoán | **Đạt, có hai điểm cần duyệt** | Hai ngoại lệ backend do sinh viên chốt (Q1, Q3). Hai điểm plan **chọn thay** và nêu rõ để sinh viên duyệt: (a) mặc định `app.payment.mock.pay-url` **giữ nguyên** (D165); (b) hai script mới `smoke-012.ps1`, `seed-payment-states.ps1` (D181). |

## Điều kiện cho plan (spec mục "Điều kiện cho plan") → lời giải

| # | Điều kiện | Lời giải | Nơi ghi |
|---|---|---|---|
| 1 | Hai thay đổi backend, không thêm gì khác | Đường Mock và `paymentRemainingSeconds`; Gateway/order-service/DB/hợp đồng cũ không đổi | D161–D166, `contracts/payment-api-delta.md` |
| 2 | Trang Mock, đường dẫn, bảng quy luật | `/thanh-toan/cong-gia-lap`; thêm dòng bảng 2.1; không sửa `roles.ts` | D167, `contracts/ui-routes-delta.md` |
| 3 | Danh sách sửa nhỏ ở mã 009 | 22 mục có tệp và lý do | D178 |
| 4 | Ghép hai lời gọi ở trang kết quả | payments quyết, orders chỉ hiển thị; bảng 13 hàng | D168 |
| 5 | Nhịp và ngân sách yêu cầu | 2 s/60 s, 15 s PREPARING, tab ẩn; ≤ ~2,9 yêu cầu/giây xấu nhất | D169 |
| 6 | Không để lọt liên kết thanh toán | một chủ duy nhất, không `useMutation`; bốn lớp kiểm thử | D170 |
| 7 | Mã đơn chờ kết quả | `sessionStorage`, chỉ số nguyên | D171 |
| 7b | Giờ bước "Đã thanh toán" | từ `paidAt` của payments | D174 |
| 8 | Kiểm thử, ảnh, dữ liệu, smoke | danh sách test, script, cách tạo từng trạng thái | D179–D181 |
| 9 | Một đột biến thủ công duy nhất | M1 trên `@ConditionalOnMockPayment` | D180 |
| 10 | Chia Phase | chín Phase dưới đây | D182 |

## Hai điểm backend theo từng tệp (đủ để tasks.md liệt kê)

**payment-service** (`payment-service/src/main/java/vn/giaodoan/payment/`):

| Tệp | Việc | Loại |
|---|---|---|
| `mock/ConditionalOnMockPayment.java` | chú thích gộp `@ConditionalOnProperty(prefix="app.payment", name="provider", havingValue="mock", matchIfMissing=true)` | mới |
| `mock/MockPaymentController.java` | `POST /payments/orders/{orderId}/mock-result`; `@ConditionalOnMockPayment` | mới |
| `mock/MockPaymentService.java` | kiểm chủ, dựng, ký, gọi `VnpayIpnService.process`; `@ConditionalOnMockPayment` | mới |
| `mock/MockResultRequest.java`, `mock/MockResultResponse.java` | record yêu cầu `{outcome}` và phản hồi `{orderId, outcome, ipnRspCode}` | mới |
| `payment/PaymentTransactionStore.java` | thêm `findLatestPending(paymentId)` (đọc, dùng chỉ mục V1) | sửa |
| `payment/PaymentStatusResponse.java` | thêm `Long paymentRemainingSeconds` sau `paymentDeadline` | sửa |
| `payment/PaymentQueryService.java` | tiêm `Clock`; tính theo D166 | sửa |
| `src/main/resources/application.yml` | `pay-url: ${PAYMENT_MOCK_PAY_URL:https://mock.vnpay.invalid/paymentv2/vpcpay.html}`; mặc định `.invalid` GIỮ NGUYÊN vì hai test của 011 khẳng định giá trị này (D185) | sửa |
| `docker-compose.yml`, `.env.example` | thêm biến `PAYMENT_MOCK_PAY_URL` với mặc định của compose là `http://localhost:5173/thanh-toan/cong-gia-lap` (D165, D185); `.env.example` ghi chú; chạy từ IDE thì phải tự đặt biến | sửa |

Không đổi: `PaymentController`, `PaymentLinkService`, `PaymentResultService`, `VnpayIpnService`, `RoleInterceptor`, `ErrorCode`, Flyway, Gateway.

## Phase triển khai

Mỗi Phase: `npm test`, `npm run lint`, `npm run build` xanh (và `./mvnw -pl payment-service test` xanh ở Phase có đổi backend) rồi **commit riêng** (sinh viên tự commit, không `git add -A`). Ước lượng chung **80–95 task**; vượt ~80 thì tách tại ranh P1/P2 (D182). Mỗi Phase có điểm dừng để sinh viên duyệt khi tasks.md quy định.

| Phase | Nội dung | Ra |
|---|---|---|
| **0. Nền: hợp đồng và đo mốc** | đo lại mốc xanh (542/560, lint, build); cập nhật `docs/frontend-quy-luat-giao-dien.md` (bảng 2.1, mục 6, mục phương thức); `status.ts` domain `refund` + test; `commerceErrors.ts` ba ngữ cảnh + năm mã + test | tài liệu, nhãn, câu lỗi |
| **1. Nền: backend** (TDD) | `paymentRemainingSeconds` (test đỏ trước); `findLatestPending`; `MockPaymentService/Controller` (test đỏ trước); `MockEndpointAbsentWhenVnpayTest`; `PAYMENT_MOCK_PAY_URL`; ca "không lộ bí mật" đặt ở `MockPaymentControllerTest` (T014 mục f), `NoSecretLeakTest` chỉ chạy lại toàn bộ (T022); **đột biến M1** | backend xanh (560 + ~40) |
| **2. Nền: gọi API và tiện ích** | `features/payments/api/{types,paymentsApi}.ts`, `constants.ts`, `pendingOrder.ts`, `gatewayNavigator.ts`, `usePayment`, `useStartPayment`, `resultView.ts`, `refundView.ts` + test (gồm SC-009 và kiểm tĩnh) | logic xanh; **điểm dừng 1** duyệt nền |
| **3. P1: trả tiền đến trang kết quả** | `CheckoutForm`/`CheckoutPage`/`checkoutSchema`/`types` sửa; `PaymentStartPanel`; `PaymentResultPage`; `MockGatewayPage`; `router.tsx`, `accessMatrix.test.ts`; chân trang và trang chủ | luồng VNPay chạy end-to-end bằng Mock |
| **4. P2: đơn chờ thanh toán** | `ordersParams`, `useOrders`, `OrdersPage` (chip, hàng chờ); `PaymentCountdown`, `PayButton`; `OrderDetailPage`, `orderSteps`, `OrderProgress`, `CancelOrderDialog`; test | danh sách và chi tiết xong; **điểm dừng 2** |
| **5. P3: hoàn tiền** | `RefundCard`, nhãn, `refundView` gắn vào chi tiết đơn; `DevComponentsPage`; test | khối hoàn tiền |
| **6. Kiểm và ảnh** | `smoke-012.ps1`; `seed-payment-states.ps1`; chạy `smoke-011.ps1` lại; chụp 1280px theo SC-010; kiểm SC-002, SC-009 tay; `ket-qua.md` | ảnh trong `anh/`, `ket-qua.md` |
| **7. Convergence** | `/speckit-converge`; cập nhật `docs/tien-do-thiet-ke-csdl.md`; đối chiếu spec | đóng tính năng |

Quy tắc chung: không làm `giai-thich-kiem-thu.md`; không đột biến nào ngoài M1; không tuyên bố giao diện xong khi chưa mở xem ảnh chụp (quy luật mục 11).

## Cấu trúc dự án

### Tài liệu (tính năng này)

```text
specs/012-giao-dien-thanh-toan/
├── spec.md
├── plan.md                      # tệp này
├── research.md                  # D161–D185
├── data-model.md                # kiểu giao diện mới, không bảng mới
├── quickstart.md                # chạy, kiểm, dữ liệu ảnh, đột biến
├── checklists/requirements.md
├── contracts/
│   ├── payment-api-delta.md     # paymentRemainingSeconds + mock-result
│   ├── error-messages-delta.md  # năm mã PAYMENT_*, ngữ cảnh mới
│   └── ui-routes-delta.md       # hai route, quyền, điều hướng
└── anh/                         # ảnh chụp (Phase 6)
```

### Mã nguồn

```text
payment-service/src/main/java/vn/giaodoan/payment/
├── mock/                        # mới: ConditionalOnMockPayment, MockPaymentController, MockPaymentService, MockResultRequest/Response
├── payment/                     # sửa: PaymentQueryService, PaymentStatusResponse, PaymentTransactionStore
payment-service/src/test/java/vn/giaodoan/payment/
├── mock/                        # mới: MockPaymentControllerTest, MockPaymentServiceStructureTest, MockEndpointAbsentWhenVnpayTest
├── payment/                     # mới/sửa: PaymentRemainingSecondsTest, PaymentTransactionStoreTest
└── config/                      # sửa: PaymentConfigDefaultsTest (thêm một ca); NoSecretLeakTest chỉ chạy lại, không sửa

frontend/src/
├── features/payments/           # MỚI
│   ├── api/{types,paymentsApi}.ts
│   ├── constants.ts
│   ├── pendingOrder.ts, gatewayNavigator.ts, resultView.ts, refundView.ts
│   ├── hooks/{usePayment,useStartPayment}.ts
│   ├── components/{PaymentStartPanel,PayButton,PaymentCountdown,RefundCard}.tsx
│   └── pages/{PaymentResultPage,MockGatewayPage}.tsx
├── features/orders/             # sửa theo D178
├── lib/{status,commerceErrors}.ts
├── app/router.tsx, app/guards/accessMatrix.test.ts
├── layouts/CustomerFooter.tsx, features/restaurants/pages/HomePage.tsx
└── dev/DevComponentsPage.tsx
scripts/{smoke-012.ps1, seed-payment-states.ps1}   # mới, cần duyệt (D181)
```

**Quyết định cấu trúc**: một module `features/payments/` mới giữ mọi thứ về thanh toán; `features/orders/` chỉ sửa tối thiểu (D178). Module `payments` import `anchorFromRemaining` và `useCountdown` có sẵn; **không** sao chép.

## Đã chốt (theo spec và clarify)

- Q1 = A, Q3 = C, Q8 = A; Q2, Q4, Q5, Q6, Q7 theo đề xuất mặc định (nhận hết).
- Chỉ web máy tính; không thêm gói; không tính tiền ở frontend; không in/lưu `paymentUrl`.

## Điểm cần sinh viên xem lại

1. **Đã chốt (D185): `PAYMENT_MOCK_PAY_URL` có hai mặc định.** `application.yml` giữ `https://mock.vnpay.invalid/paymentv2/vpcpay.html` (hai test của 011 khẳng định giá trị này, không phải sửa); `docker-compose.yml` đặt mặc định `http://localhost:5173/thanh-toan/cong-gia-lap` nên chạy bằng container thì demo trình duyệt không cần đặt biến; chạy từ IDE thì phải tự đặt. `.env.example` ghi chú; T067 kiểm `smoke-011.ps1` vẫn đạt trên container (D165, D185).
2. **Hai script mới** (`smoke-012.ps1`, `seed-payment-states.ps1`) cần duyệt trước khi viết (D181), như D121 của 009.
3. **Đường Mock không đòi `payments.status = PENDING`**, chỉ đòi giao dịch `PENDING` chưa hết hạn, để mô phỏng đúng "tiền về muộn" của cổng thật và chụp được ảnh P3 bằng trình duyệt (D161). Hệ quả: khách hủy đơn rồi bấm "Thành công" ở trang Mock cho ra thanh toán đến muộn.
4. **Danh sách đơn làm mới 5 giây khi có đơn chờ thanh toán**: điều chỉnh có chủ đích FR-034 của 009 (D173).
5. **Đã chốt: tám chip** gồm "Tất cả" và bảy trạng thái; chip "Chờ thanh toán" đứng thứ hai, sau "Tất cả" (D173, T046). Chữ "bảy chip" và "chip thứ bảy" ở spec.md được sửa cho khớp quyết định này, thiết kế không đổi.
6. **Trang Mock có trong mọi bản build** (không giới hạn `DEV`); ở chế độ vnpay trang báo "cổng thử nghiệm không bật" (D167).
7. **Ngưỡng tách tasks**: ~80–95 task; đề xuất tách ở ranh P1/P2 nếu vượt 80 (D182).
8. Hạn chế đã biết (D184): trả hai lần ở hai liên kết; mã đơn chỉ ở một tab; đồng hồ lệch ≤ 5 giây khi tab vừa hiện lại.

## Theo dõi độ phức tạp

Không có vi phạm Hiến chương cần biện minh. Hai chỗ đáng chú ý, đều do sinh viên chốt:

| Chỗ | Vì sao cần | Phương án đơn giản hơn bị loại |
|---|---|---|
| Đường Mock ở payment-service | demo trình duyệt không có khóa VNPay thật; giữ luồng đi qua IPN có chữ ký (Q1 = A) | script ký IPN ngoài trình duyệt (không demo được trên giao diện); trang Mock tự ký (đưa khóa vào trình duyệt, trái Hiến chương III) |
| `paymentRemainingSeconds` | đếm ngược không dùng giờ máy khách (Q3 = C) | mốc tuyệt đối `paymentDeadline` (lệch giờ máy khách, FR đã loại) |
