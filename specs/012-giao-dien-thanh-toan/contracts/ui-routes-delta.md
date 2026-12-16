# Hợp đồng bổ sung – tuyến giao diện (012)

Chỉ **thêm**; mọi tuyến của 003, 005, 007, 009 giữ nguyên. Chỉ web máy tính ~1280px.

## 1. Hai tuyến mới

| Đường dẫn | Trang (thành phần) | Quyền | Ghi chú |
|---|---|---|---|
| `/thanh-toan/ket-qua` | `PaymentResultPage` (`features/payments/pages`) | `CUSTOMER` | trang VNPay đưa khách quay về; đồng thời là đích sau trang Mock |
| `/thanh-toan/cong-gia-lap` | `MockGatewayPage` (`features/payments/pages`) | `CUSTOMER` | cổng giả lập; đích của liên kết Mock khi đặt `PAYMENT_MOCK_PAY_URL` |

Cả hai nằm trong nhóm `RequireAuth → RequireRole(CUSTOMER) → CustomerLayout` như `/thanh-toan` (đặt hàng).

**Quyền**: `features/auth/roles.ts` có `CUSTOMER_SECTIONS = ["/gio-hang", "/thanh-toan", "/don-hang"]`, nên hai tuyến đã được chặn theo `CUSTOMER` (chưa đăng nhập → `/dang-nhap?redirect=...`; sai vai trò → trang 403/điều hướng theo vai trò). **Không sửa `roles.ts`**. Thêm hai dòng vào `accessMatrix.test.ts`.

## 2. Bảng mục 2.1 của `docs/frontend-quy-luat-giao-dien.md` (thêm hai dòng)

| Đường dẫn | Trang | Vai trò | Tính năng |
|---|---|---|---|
| `/thanh-toan/ket-qua` | Kết quả thanh toán | CUSTOMER | 012 |
| `/thanh-toan/cong-gia-lap` | Cổng thanh toán giả lập (chỉ dùng khi chạy chế độ Mock) | CUSTOMER | 012 |

Quy luật mục 10 ("muốn thêm trang thì hỏi trước"): hai trang đã được sinh viên chốt ở spec (Q1 = A; trang kết quả theo FR-515…); plan chỉ chọn tên đường.

## 3. Địa chỉ cổng và quay về

| Cấu hình | Giá trị | Ghi |
|---|---|---|
| `VNPAY_RETURN_URL` (11, backend) | mặc định `http://localhost:5173/thanh-toan/ket-qua` | giữ nguyên; VNPay thật quay về tuyến này kèm `vnp_*` **mà trang bỏ qua** |
| `PAYMENT_MOCK_PAY_URL` | `http://localhost:5173/thanh-toan/cong-gia-lap`: mặc định ở `docker-compose.yml`; chạy từ IDE phải tự đặt (`application.yml` giữ `.invalid`) | D165, D185 |

## 4. Tham số địa chỉ

| Tuyến | Tham số | Quy tắc |
|---|---|---|
| `/thanh-toan/ket-qua` | **không dùng tham số nào**; mọi `vnp_*` bị bỏ qua, không phân tích, không hiển thị (FR-516) | mã đơn lấy từ `sessionStorage` (D171) |
| `/thanh-toan/cong-gia-lap` | **không dùng tham số nào** (kể cả `vnp_*` trong liên kết Mock) | mã đơn từ `sessionStorage`, số tiền từ `GET /payments` |

Địa chỉ **không** được ghi vào trạng thái định tuyến, `localStorage`, nhật ký; liên kết thanh toán không bao giờ thành địa chỉ trang của ứng dụng.

## 5. Điều hướng

| Từ | Đến | Cách |
|---|---|---|
| trang đặt hàng (chọn VNPay, "Thanh toán qua VNPay") | cổng (liên kết ngoài hoặc Mock) | `window.location.assign` sau khi ghi mã đơn (D170); không `navigate()` |
| trang Mock, bấm nút thành công/thất bại | `/thanh-toan/ket-qua` | `navigate(..., { replace: true })`, không kèm tham số |
| trang kết quả | `/don-hang/{id}`, `/don-hang`, `/` | liên kết/nút theo trạng thái (D168) |
| danh sách và chi tiết đơn, nút "Thanh toán" | cổng | cùng `useStartPayment` |

## 6. Tiêu đề trang và điều hướng chung

| Tuyến | Tiêu đề (`document.title` theo mẫu 009) |
|---|---|
| `/thanh-toan/ket-qua` | "Kết quả thanh toán" |
| `/thanh-toan/cong-gia-lap` | "Cổng thanh toán giả lập" |

Không thêm mục vào thanh điều hướng, chân trang hay menu (chỉ vào bằng chuyển trang).
