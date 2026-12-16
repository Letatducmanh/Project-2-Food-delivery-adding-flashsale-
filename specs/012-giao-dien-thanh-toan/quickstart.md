# Hướng dẫn chạy và kiểm tra – 012 giao diện thanh toán VNPay

Dành cho người kiểm tính năng sau khi implement. Mốc, hợp đồng và lý do: [plan.md](plan.md), [research.md](research.md), [contracts/](contracts/). PowerShell 5.1: dùng `;` thay `&&`. Khóa và mật khẩu **chỉ qua biến môi trường**, không ghi vào tệp, không in; không in hay lưu `paymentUrl`.

## 1. Điều kiện

- Docker chạy (PostgreSQL 16, Kafka, Redis cho Testcontainers và `docker compose`).
- Node cho `frontend/`; JDK 21 cho backend.
- Biến môi trường (đặt trong phiên PowerShell, không ghi tệp):

| Biến | Dùng cho | Ghi |
|---|---|---|
| `VNPAY_HASH_SECRET` | khóa ký IPN (Mock và smoke-011) | giá trị ngẫu nhiên tự sinh; không in |
| `VNPAY_TMN_CODE` | mã đơn vị | theo `.env.example` |
| `PAYMENT_PROVIDER` | `mock` (mặc định) hoặc `vnpay` | chế độ cổng |
| `PAYMENT_MOCK_PAY_URL` | **mới** (D165, D185): `http://localhost:5173/thanh-toan/cong-gia-lap` | mặc định của `docker-compose.yml`, container không cần đặt; chạy từ IDE phải tự đặt (mặc định `application.yml` là `.invalid`) |
| `PAYMENT_MOCK_REFUND_MODE` | `accept` hoặc `fail` | có sẵn từ 011 |
| `SEED_PASSWORD` | mật khẩu tài khoản mẫu | cho script seed |

Chạy service từ IDE trên Windows: thêm `-Duser.timezone=UTC`.

## 2. Giữ xanh (mốc 2026-12-16; ghi kết quả đo ở `ket-qua.md`)

```text
cd frontend; npm test            # 542 test cũ + test mới của 012, tất cả xanh
cd frontend; npm run lint        # 0 lỗi
cd frontend; npm run build       # đạt (cảnh báo gói > 500 kB có từ trước)
./mvnw -pl payment-service test  # 560 test cũ + test mới (~35–45), tất cả xanh
```

Test mới theo D179: backend `PaymentRemainingSecondsTest`, `MockPaymentControllerTest`, `MockPaymentServiceStructureTest`, `MockEndpointAbsentWhenVnpayTest`, thêm ca ở `PaymentConfigDefaultsTest`, `NoSecretLeakTest`, `PaymentTransactionStoreTest`; frontend ~90–120 test (bảng D179).

## 3. Chạy chế độ Mock bằng trình duyệt

```text
docker compose up -d
# đặt biến ở mục 1 (PAYMENT_PROVIDER=mock, VNPAY_HASH_SECRET); PAYMENT_MOCK_PAY_URL=...cong-gia-lap chỉ cần đặt khi chạy payment-service từ IDE (compose đã mặc định, D185)
# chạy payment-service, order-service, ... và Gateway (cổng 8080)
cd frontend; npm run dev          # cổng 5173
```

Đăng nhập `mau.khach01@example.com` (mật khẩu `SEED_PASSWORD`), thêm món, vào `/thanh-toan`:

| Bước | Kết quả mong đợi |
|---|---|
| chọn "VNPay", bấm "Thanh toán qua VNPay · {tổng}" | chuyển cả trang sang `/thanh-toan/cong-gia-lap`; mã đơn đã ở `sessionStorage` |
| trang Mock | hiện mã đơn, số tiền, biểu ngữ "Chế độ thử nghiệm, không trừ tiền thật"; không có thông tin nào đọc từ địa chỉ |
| "Thanh toán thành công" | sang `/thanh-toan/ket-qua`, "Đang xác nhận", rồi "Thanh toán thành công" trong ≤ 10 giây; đơn ở "Chờ quán xác nhận" |
| làm lại, bấm "Thanh toán thất bại" | "Thanh toán không thành công", đơn đã hủy, không nhắc giỏ hàng |
| chế độ `PAYMENT_PROVIDER=vnpay` (không có khóa thật): bấm nút ở trang Mock | "Cổng thanh toán thử nghiệm không bật…" |

## 4. Smoke

**smoke-011 vẫn chạy** (không sửa): `scripts/smoke-011.ps1` (chế độ `mock`, cần `VNPAY_HASH_SECRET`). Trường mới chỉ thêm; đường Mock không ảnh hưởng. Chạy lại V0–V9 và đối chiếu với `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`.

**smoke-012** (mới, cần duyệt ở bước tasks, D181): `scripts/smoke-012.ps1`; thoát 0/1/2; không in khóa, không in `paymentUrl`.

| Bước | Kiểm |
|---|---|
| V0 | điều kiện: Gateway, payment-service, tài khoản mẫu |
| V1 | đơn VNPAY mới: `paymentRemainingSeconds` ∈ (0, hạn] và giảm theo thời gian; đơn COD: `null` |
| V2 | `POST payment-link` → 201 |
| V3 | `mock-result SUCCESS` → trong 10 giây đơn `PENDING_CONFIRMATION`, payments `PAID` |
| V4 | `mock-result` lần hai → 409 `PAYMENT_NOT_PENDING` |
| V5 | đơn thứ hai `FAILED` → `CANCELLED`, lý do `PAYMENT_FAILED` |
| V6 | khách khác → 404 `PAYMENT_NOT_FOUND` |
| V7 | cờ `-ExpectNoMock` (payment-service chạy `vnpay`): `mock-result` → 404 `NOT_FOUND` |

Chạy hai chế độ: `mock` (V0–V6) và `vnpay` với `-ExpectNoMock` (V7).

## 5. Đột biến thủ công M1 (SC-011, D180)

Một đột biến duy nhất, theo mẫu `specs/011-vnpay-hoan-tien-qua-han/tasks.md`:

1. Ghi mã băm tệp trước: `tr -d '\r' < payment-service/src/main/java/vn/giaodoan/payment/mock/ConditionalOnMockPayment.java | git hash-object --stdin`.
2. Chạy `MockPaymentControllerTest` và `MockEndpointAbsentWhenVnpayTest`: xanh.
3. Đột biến: đổi `havingValue = "mock"` thành `havingValue = "vnpay"` (đúng một chỗ); ghi mã băm lúc đột biến.
4. Chạy hai lớp: **đỏ** (mất đường ở chế độ mock; có đường ở chế độ vnpay).
5. Hoàn nguyên; mã băm **bằng** mã băm bước 1.
6. Chạy lại hai lớp: xanh. Ghi kết quả vào `tasks.md` (dòng "Kết quả") và `ket-qua.md`.

## 6. Kiểm SC-009 (không lọt liên kết) và SC-002 (số tiền)

**SC-009 tự động**: `useStartPayment.test.tsx` (token ngẫu nhiên không có trong `localStorage`, `sessionStorage`, `QueryCache`, `MutationCache`, `console`, `history.state`), `paymentUrlHygiene.test.ts` (kiểm tĩnh), `gatewayNavigator.test.ts`.

**SC-009 tay**: sau khi bấm "Thanh toán": DevTools → Application → Storage: `sessionStorage` chỉ có khóa `giaodoan.payment.pendingOrder.v1` với một số; `localStorage` không có gì mới; tab Network: `payment-link` trả liên kết đúng một lần; Console không in liên kết.

**SC-002**: ở mỗi màn có số tiền (đặt hàng, kết quả, danh sách, chi tiết, hoàn tiền), đối chiếu với `amount`/`total` trong JSON ở tab Network; ghi vào `ket-qua.md`.

## 7. Dữ liệu cho từng trạng thái ảnh (SC-010)

Chụp 1280×800 bằng Playwright MCP; ảnh vào `specs/012-giao-dien-thanh-toan/anh/`; **mở xem từng ảnh** trước khi báo cáo (quy luật mục 11). Tên ảnh `NN-mô-tả.png` theo ảnh tham chiếu 01–09.

| Màn hình/trạng thái | Cách tạo dữ liệu |
|---|---|
| Đặt hàng, chọn VNPay | giỏ có món; chọn radio VNPay |
| Đang chuyển sang cổng / `PREPARING` | phản hồi giả `page.route` trả 200 `PREPARING` (ghi "phản hồi giả" trong tên ảnh) |
| Lỗi lấy liên kết (503, 409 `PAYMENT_EXPIRED`, mất mạng) | phản hồi giả `page.route` |
| Trang Mock; chế độ vnpay ("không bật") | trang thật; chế độ vnpay: phản hồi giả `404 NOT_FOUND` |
| Kết quả: đang xác nhận, thành công, thất bại | trang Mock thật: `SUCCESS`, `FAILED`; "đang xác nhận" chụp ngay sau khi chuyển |
| Kết quả: chờ quá 60 giây, đã quá hạn | `page.clock` tua giờ hoặc phản hồi giả `PENDING` |
| Kết quả: hết hạn thanh toán (đơn tự hủy) | order-service `ORDER_PAYMENT_TIMEOUT=1m`, `ORDER_PAYMENT_GRACE=10s`; tạo đơn, chờ |
| Kết quả: đã nhận tiền nhưng đơn bị hủy | khách hủy đơn khi chưa trả, rồi Mock `SUCCESS` trong hạn liên kết (thanh toán đến muộn) |
| Danh sách có đơn chờ thanh toán, chip "Chờ thanh toán" | `seed-payment-states.ps1` (mục 8) |
| Chi tiết đơn chờ thanh toán, đếm ngược, hộp thoại hủy | như trên |
| Chi tiết đơn VNPAY đã thanh toán (tiến trình 7 bước) | Mock `SUCCESS`, quán xác nhận |
| Hoàn tiền: đang hoàn | `PAYMENT_MOCK_REFUND_MODE=fail`, quán từ chối đơn đã trả; chụp trong ~2 phút đầu |
| Hoàn tiền: chưa hoàn được | cùng cách, chụp sau khi lệnh hoàn sang `FAILED` |
| Hoàn tiền: đã hoàn | `PAYMENT_MOCK_REFUND_MODE=accept`, quán từ chối đơn đã trả |
| Hoàn tiền: thanh toán đến muộn (`LATE_PAYMENT`) | như hàng "đã nhận tiền nhưng đơn bị hủy" |
| Lỗi tải payments/đơn | phản hồi giả `page.route` |

## 8. Script dữ liệu mẫu (cần duyệt ở bước tasks)

`scripts/seed-payment-states.ps1` (D181): chỉ gọi API qua Gateway, không `INSERT`; tạo đơn VNPAY ở các trạng thái (chờ thanh toán ×2, đã trả, thất bại, khách hủy, quán từ chối + hoàn tiền, thanh toán đến muộn); nghỉ ~150 ms giữa các lời gọi; cuối script in lệnh SQL xóa đơn mẫu, **không tự chạy**. Không cần khóa ký (đường Mock thay script ký IPN).

Trường hợp **cần IPN ký sẵn từ biến môi trường** (ví dụ thanh toán đến muộn **sau** `expires_at` của liên kết, mà Mock từ chối giống VNPay thật): dùng hàm `Send-Ipn`, `New-IpnParams` của `smoke-011.ps1`; khóa chỉ đọc từ `VNPAY_HASH_SECRET`.

## 9. Sau khi xong

- Ghi `ket-qua.md` (mốc xanh, số test, smoke, đột biến, ảnh, đối chiếu SC-001…SC-012, hạn chế D184).
- Cập nhật `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết định mới D161–D185).
- `/speckit-converge`. Mỗi Phase commit riêng (sinh viên tự commit, không `git add -A`).
