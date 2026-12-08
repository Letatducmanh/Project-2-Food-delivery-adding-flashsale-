# Kết quả tính năng 009 – Giao diện khách: xem quán, giỏ hàng, đặt hàng COD, đơn của tôi

Ngày kiểm: 2026-12-08. Môi trường: Docker Compose dev, Gateway `http://localhost:8080`, frontend `npm run dev` (cổng 5173), cửa sổ 1280×800, dữ liệu mẫu sạch (11 quán công khai, đã chạy `scripts/clean-test-data.ps1`), khách `mau.khach01@example.com`. Tư liệu cho Chương 4.

## 1. Ảnh chụp cuối

68 ảnh trong `anh/`, tiền tố `cuoi-`, đều 1280×800 (riêng hai ảnh thanh trên cắt 1280×400). Đã mở xem từng ảnh. Hậu tố `-GIA` là ảnh dùng phản hồi giả (mục 6, hạn chế f).

| Trang | Ảnh (bỏ tiền tố `cuoi-`) |
|---|---|
| Thanh trên | `thanh-tren-chua-dang-nhap`, `thanh-tren-chu-quan`; khách có giỏ (huy hiệu 2) thấy ở các ảnh `quan-*`, `gio-hang-co-mon` |
| Trang chủ `/` | `trang-chu`, `trang-chu-loc-loai`, `trang-chu-loai-rong-GIA`, `trang-chu-rong-GIA`, `trang-chu-dang-tai`, `trang-chu-loi` |
| Tìm kiếm `/tim-kiem` | `tim-kiem-tab-quan`, `tim-kiem-tab-mon`, `tim-kiem-tab-mon-het-mon`, `tim-kiem-rong`, `tim-kiem-chua-nhap`, `tim-kiem-loi-bo-loc`, `tim-kiem-dang-tai`, `tim-kiem-loi` |
| Trang quán `/quan/:id` | `quan-co-bia-gio-trong`, `quan-khong-bia-GIA`, `quan-mon-ten-dai`, `quan-mon-het`, `quan-tam-nghi`, `quan-khung-gio-co-mon`, `quan-khung-gio-quan-khac`, `hop-thoai-them-mon`, `hop-thoai-doi-quan`, `quan-chua-dang-nhap`, `quan-chu-quan-xem`, `quan-chu-quan-bam-them`, `quan-khong-tim-thay`, `quan-dang-tai`, `quan-loi` |
| Giỏ `/gio-hang` | `gio-hang-co-mon`, `gio-hang-sua-ghi-chu`, `gio-hang-het-mon-GIA`, `gio-hang-quan-tam-nghi-GIA`, `gio-hang-rong-GIA`, `gio-hang-chu-quan-khong-quyen`, `gio-hang-dang-tai`, `gio-hang-loi` |
| Đặt hàng `/thanh-toan` | `thanh-toan-da-dien`, `thanh-toan-loi-bieu-mau`, `thanh-toan-gia-doi-GIA`, `thanh-toan-mon-bi-loai-GIA`, `thanh-toan-503-GIA`, `thanh-toan-gio-trong-GIA`, `thanh-toan-dang-tai`, `thanh-toan-loi` |
| Đơn của tôi `/don-hang` | `don-hang-danh-sach`, `don-hang-loc-da-huy`, `don-hang-trang-2`, `don-hang-phan-trang`, `don-hang-trang-khong-co`, `don-hang-rong-GIA`, `don-hang-dang-tai`, `don-hang-loi` |
| Chi tiết đơn `/don-hang/:id` | `chi-tiet-cho-xac-nhan` (đếm ngược 06:09), `chi-tiet-cho-xac-nhan-ghi-chu-dai` (đếm ngược 06:50), `chi-tiet-hop-thoai-huy`, `chi-tiet-da-xac-nhan`, `chi-tiet-dang-chuan-bi`, `chi-tiet-dang-giao`, `chi-tiet-hoan-tat`, `chi-tiet-khach-huy`, `chi-tiet-quan-huy`, `chi-tiet-khong-tim-thay`, `chi-tiet-dang-tai`, `chi-tiet-loi`, `chi-tiet-qua-han` (đơn 45 quá 7 phút, chụp sau T068) |

Đơn chờ xác nhận chụp ngay sau `scripts/seed-sample-orders.ps1` (đơn 34–45, 26 bước, 0 trượt). `p3-chi-tiet-cho-xac-nhan-ghi-chu-dai.png` cũng chụp lại bằng đơn 45 đang chờ (không còn dòng "Chưa thanh toán").

Kiểm SC-006 bằng script trên 14 địa chỉ (trang chủ, lọc, tìm kiếm hai tab, ba quán, giỏ, đặt hàng, đơn hai trang, ba chi tiết đơn): không trang nào cuộn ngang; chữ nhỏ nhất 12 px (mốc giờ tiến trình, số bước, ghi chú phụ của bộ lọc), chữ nội dung 14 px trở lên.

## 2. Kết quả quickstart US1–US3

Cột "Bằng chứng" ghi nơi đã kiểm. "Phase cuối" là lượt chạy lại ngày 2026-12-08 với dữ liệu sạch; các dòng ghi T035, T050, T060 là đã đạt ở điểm kiểm của phase đó (task chỉ tick khi đạt) và **không chạy lại** ở Phase cuối.

| # | Kết quả | Bằng chứng |
|---|---|---|
| Q1 | Đạt: 12 chip, "11 quán", thanh trên không có ô tìm kiếm | Phase cuối, `trang-chu` |
| Q2 | Đạt: `?loai=com` còn 1 quán | Phase cuối, `trang-chu-loc-loai` |
| Q3 | Đạt: hai tab có số; "Hết món" ở món hết | Phase cuối, `tim-kiem-tab-mon`, `tim-kiem-tab-mon-het-mon` |
| Q4 | Đạt: lỗi tại ô, không gửi yêu cầu | Phase cuối, `tim-kiem-loi-bo-loc` (T035 kiểm 0 yêu cầu) |
| Q5 | Đạt | Phase cuối, `tim-kiem-rong` |
| Q6 | Đạt: ảnh xám, "Hết món", không nút | Phase cuối, `quan-mon-het` |
| Q7 | Đạt: thông báo tạm nghỉ, "Thêm" bị khóa | Phase cuối, `quan-tam-nghi` |
| Q8 | Đạt | Phase cuối, `quan-khong-tim-thay` |
| Q9 | Đạt: về lại `/quan/185` sau đăng nhập | T035 |
| Q10 | Đạt: "Quán chưa có món nào" | T035 |
| G1 | Đạt: dòng trong khung giỏ, huy hiệu | Phase cuối, `hop-thoai-them-mon`, `quan-khung-gio-co-mon` |
| G2 | Đạt: hộp thoại nêu "Cơm Niêu Hương Sen"; "Giữ giỏ cũ" không đổi giỏ | Phase cuối, `hop-thoai-doi-quan`; nhánh "Xóa giỏ và thêm" ở T050 |
| G3 | Đạt: sửa ghi chú tại dòng; số liệu đúng phản hồi server (mục 3) | Phase cuối (sửa ghi chú); tăng số lượng, xóa dòng, xóa giỏ ở T050 |
| G4 | Đạt: lỗi tại từng ô, không gửi | Phase cuối, `thanh-toan-loi-bieu-mau`; số điện thoại sai ở T050 và test `checkoutSchema` |
| G5 | Đạt: sang `/don-hang/46`, huy hiệu giỏ mất | Phase cuối (lượt đo SC-001, mục 4) |
| G6 | Đạt: hộp thoại nêu tổng cũ và mới | test `usePlaceOrder.test.tsx`; ảnh `thanh-toan-gia-doi-GIA` |
| G7 | Đạt: hai yêu cầu cùng `Idempotency-Key`, 1 đơn | T050 (giả mất mạng bằng `route.abort` của Playwright, không dùng chế độ Offline của DevTools) và test `orderAttempt`, `usePlaceOrder` |
| G8 | Đạt: nút khóa, 1 yêu cầu | T050 và test `usePlaceOrder` |
| G9 | Đạt | T050 |
| G10 | Đạt: "Bạn không có quyền vào trang này"; thanh trên không có giỏ | Phase cuối, `gio-hang-chu-quan-khong-quyen`, `thanh-tren-chu-quan` (bấm "Thêm" không gọi `/cart`: 0 yêu cầu) |
| D1 | Đạt: 10 đơn mỗi trang, mới trước. Dữ liệu hiện có **ba** trang (không phải hai) vì đơn của các lượt kiểm trước còn trong database | Phase cuối, `don-hang-danh-sach`, `don-hang-phan-trang` |
| D2 | Đạt: `?trang-thai=da-huy` chỉ đơn hủy | Phase cuối, `don-hang-loc-da-huy` |
| D3 | Đạt: bước 1, "Quán còn 06:09 để xác nhận", nút "Hủy đơn" | Phase cuối, `chi-tiet-cho-xac-nhan` |
| D4 | Đạt: tự đổi sang "Quán đã xác nhận" trong ≤10 s | T060 (chủ quán xác nhận qua API) |
| D5 | Đạt: không gọi khi tab ẩn, gọi ngay khi quay lại | T060 và test `useOrderDetail` |
| D6 | Đạt: "Đã hủy đơn", "Bạn đã hủy đơn", lý do, giờ hủy | Phase cuối (hủy đơn 46), `chi-tiet-hop-thoai-huy`, `chi-tiet-khach-huy` |
| D7 | Đạt: không có "Tự cập nhật mỗi 5 giây" ở đơn hoàn tất | Phase cuối, `chi-tiet-hoan-tat`; test `pollInterval` |
| D8 | Đạt | Phase cuối (`/don-hang/999999`), `chi-tiet-khong-tim-thay` |

## 3. Đối chiếu số tiền với phản hồi server (SC-002)

Cách làm: Playwright đọc thân JSON của phản hồi (cùng dữ liệu tab Network hiện) và chữ trên màn hình trong cùng một lượt tải trang. Giao diện không tự cộng trừ; mọi số dưới đây khớp từng đồng.

| Trang | Trường JSON | Giá trị JSON (đồng) | Trên màn hình |
|---|---|---|---|
| Quán 185 (`GET /restaurants/185`) | `deliveryFee` | 15000 | "Phí giao 15.000₫" |
| Quán 185 (`GET /restaurants/185/menu`) | `price` của "Cơm niêu cá kho tộ", "Canh chua cá lóc", "Trà tắc mật ong", món tên dài | 65000, 45000, 25000, 149000 | "65.000₫", "45.000₫", "25.000₫", "149.000₫" |
| Giỏ (`GET /cart`) | `items[].unitPrice` | 45000, 25000 | "45.000₫ / phần", "25.000₫ / phần" |
| Giỏ | `items[].lineTotal` | 45000, 25000 | "45.000₫", "25.000₫" |
| Giỏ | `subtotal`, `shippingFee`, `total` | 70000, 15000, 85000 | "Tạm tính 70.000₫", "Phí giao 15.000₫", "Tổng cộng 85.000₫" |
| Đặt hàng (`GET /cart`) | `items[].lineTotal` | 45000, 25000 | "1 × Canh chua cá lóc 45.000₫", "1 × Trà tắc mật ong 25.000₫" |
| Đặt hàng | `subtotal`, `shippingFee`, `total` | 70000, 15000, 85000 | "70.000₫", "15.000₫", "85.000₫", nút "Đặt hàng · 85.000₫" |
| Chi tiết đơn 45 (`GET /orders/45`) | `items[].lineTotal` (1 × 65000, 2 × 25000) | 65000, 50000 | "65.000₫", "50.000₫" |
| Chi tiết đơn 45 | `subtotal`, `shippingFee`, `totalAmount` | 115000, 15000, 130000 | "115.000₫", "15.000₫", "130.000₫" |
| Chi tiết đơn 34 (`GET /orders/34`) | `items[].lineTotal`; `subtotal`, `shippingFee`, `totalAmount` | 130000, 50000; 180000, 15000, 195000 | "130.000₫", "50.000₫"; "180.000₫", "15.000₫", "195.000₫" |

## 4. Thời gian hoàn tất một lần đặt món (SC-001)

**Đo bằng script Playwright, không phải người dùng thật.** Một lượt, khách `mau.khach01` đã đăng nhập, giỏ trống, ngày 2026-12-08:

| Mốc | Thời gian từ lúc mở `/` |
|---|---|
| Mở `/`, bấm thẻ "Cơm Niêu Hương Sen", thấy tên quán | 0,78 s |
| Thêm "Cơm niêu cá kho tộ" và "Canh chua cá lóc" (hộp thoại "Thêm vào giỏ") | 1,43 s |
| Ở `/gio-hang` thêm ghi chú "Ít cay" cho một món, bấm "Lưu" | 2,16 s |
| Bấm "Tiến hành đặt hàng", nhập họ tên, số điện thoại, địa chỉ, phường, tỉnh | 2,39 s |
| Bấm "Đặt hàng · 125.000₫", thấy `/don-hang/46` | **2,68 s** |

Script mở `/gio-hang` bằng địa chỉ thay cho bấm "Xem giỏ hàng"; script điền ô ngay lập tức nên con số này chỉ cho thấy hệ thống không làm chậm luồng, không đo thao tác của người. Đơn 46 đã được hủy ngay sau khi đo (lý do "Đơn đo SC-001 bằng script").

**Các bước để sinh viên bấm giờ tay** (đạt khi dưới 3 phút):

1. Đăng nhập `mau.khach01@example.com`; giỏ trống. Mở `http://localhost:5173/` rồi bắt đầu bấm giờ.
2. Bấm thẻ quán mẫu số 1 "Cơm Niêu Hương Sen".
3. Bấm "Thêm" ở "Cơm niêu cá kho tộ", bấm "Thêm vào giỏ". Làm tương tự với "Canh chua cá lóc".
4. Bấm "Xem giỏ hàng". Ở `/gio-hang` bấm "Thêm ghi chú" của một món, gõ "Ít cay", bấm "Lưu".
5. Bấm "Tiến hành đặt hàng". Nhập họ tên, số điện thoại, địa chỉ, phường/xã, tỉnh/thành phố.
6. Bấm "Đặt hàng". Dừng đồng hồ khi thấy trang `/don-hang/:id` "Chờ quán xác nhận".

Thời gian sinh viên đo: ___

## 5. Kiểm tự động

`npm test` 34 tệp, **539 test, 0 trượt** (gồm test cũ của 003); `npm run lint` 0 lỗi; `npm run build` đạt. `package.json`, `package-lock.json` không đổi. Gateway: 530 test, 0 trượt, 1 bỏ qua (có `CorsConfigTest` mới). Kết quả lần chạy cuối ghi ở T065 của `tasks.md`.

## 6. Hạn chế

- **(a)** Đơn quá hạn xác nhận chưa tự hủy: đơn vẫn `PENDING_CONFIRMATION` sau `confirm_deadline` (ví dụ đơn 14–17, 31, 32); giao diện hiện "Đã quá thời gian chờ quán xác nhận" (đúng câu FR-032 sau T068; ảnh `cuoi-chi-tiet-qua-han.png`, đơn 45). Thuộc UC40, làm ở spec sau (bộ lập lịch của 011).
- **(b)** Gói JS khoảng 779 kB (gzip 240 kB) vượt ngưỡng cảnh báo 500 kB của Vite; cảnh báo có từ trước 009 (599 kB), chưa tách mã.
- **(c)** Đơn COD, kể cả đã hoàn tất, không hiện "Chưa thanh toán" ở chi tiết đơn; chỉ hiện "Thanh toán khi nhận hàng (COD)". Lý do: hợp đồng 008 giữ `paymentStatus = UNPAID` cho COD tới khi có payment-service (data-model.md, `orderPayment`).
- **(d)** Ngoại lệ D127: sửa một dòng Gateway (`CorsConfig` cho phép header `Idempotency-Key`) kèm test, sinh viên duyệt. Ngoài hai tệp này không đổi backend.
- **(e)** Chỉ thiết kế cho cửa sổ khoảng 1280px; chưa responsive cho điện thoại (lưới cố định cột).
- **(f)** Ảnh dùng phản hồi giả (Playwright `route`), không phải dữ liệu thật:
  - Dữ liệu giả (hậu tố `-GIA`): `trang-chu-loai-rong-GIA` (loại "Hải sản" thật có quán nên giả danh sách rỗng), `trang-chu-rong-GIA`, `quan-khong-bia-GIA` (mọi quán đã duyệt đều có bìa nên giả `hasCover=false`, `hasLogo=false`), `gio-hang-het-mon-GIA`, `gio-hang-quan-tam-nghi-GIA`, `gio-hang-rong-GIA`, `thanh-toan-gia-doi-GIA` (`409 PRICE_CHANGED`), `thanh-toan-mon-bi-loai-GIA` (`409 DISH_UNAVAILABLE`), `thanh-toan-503-GIA` (`503 RESTAURANT_SERVICE_UNAVAILABLE`), `thanh-toan-gio-trong-GIA`, `don-hang-rong-GIA`. Mọi `POST /orders` trong các ca giả đều bị chặn, không tạo đơn (mã đơn lớn nhất vẫn 33 trước khi chạy seed).
  - Mạng giả: ảnh `*-dang-tai` (giữ yêu cầu 3–4 giây) và `*-loi` (hủy yêu cầu) của trang chủ, tìm kiếm, quán, giỏ, đặt hàng, đơn của tôi, chi tiết đơn.
- **(g)** Đơn 16 và 17 ở P2 được đặt qua cách tạm của Playwright (`route.fetch` và `page.route`) trước khi sửa CORS, nên không đi qua preflight thật. Sau khi sửa CORS, đơn 33 (và đơn 46 ở mục 4) đặt bằng trình duyệt thật, không chặn.
- Món không có ảnh vẫn gọi đường ảnh và nhận `404` rồi hiện khung thay thế (D110): thực đơn và tìm món không có cờ ảnh trong hợp đồng.
- Đánh đổi của khóa chống trùng (D105): khách sửa biểu mẫu sau khi mất mạng thì lần gửi sau dùng khóa mới; nếu lần trước thực ra đã tạo đơn thì có thể thành hai đơn. Nếu Redis lỗi đúng lúc xóa giỏ sau khi tạo đơn, đơn vẫn tạo nhưng giỏ còn món (008 xóa giỏ sau commit).

## 7. Điểm còn nghi ngờ

- Nhãn "Đã quá thời gian chờ quán xác nhận" (T068) rộng 247 px, lớn hơn cột bước đầu của tiến trình khoảng 17 px; ở 1280px vẫn nằm trong thẻ, một dòng, không cuộn ngang. Ở 360px nhãn tràn ra trái màn hình và trang cuộn ngang; ngoài phạm vi (chỉ làm ~1280px, D124), ghi để làm khi làm responsive.
- Viền focus của ô nhập đổi sang xanh `ring-field` (`#1D4ED8`) trong tệp chung của 003 (`theme.css`, `ui/input.tsx`, `ui/textarea.tsx`) để khác viền lỗi đỏ. Test 003 vẫn xanh, nhưng ảnh của 003 (đăng nhập, đăng ký) chưa chụp lại với viền mới.
- Ảnh bìa mẫu bị cắt dòng chữ "Ảnh giữ chỗ" ở đáy khung bìa (ảnh mẫu khác tỉ lệ khung, `object-cover`). Đây là ảnh mẫu, không phải lỗi bố cục.
- Chủ quán bấm "Thêm" thấy câu "Chỉ tài khoản khách hàng mới đặt món được" ngay cạnh giá, xuống hai dòng; đúng spec nhưng hơi chật.
- Số trang ở D1 phụ thuộc số đơn tích lũy; muốn đúng "hai trang" như quickstart thì chạy lệnh SQL xóa mà `seed-sample-orders.ps1` in ra rồi seed lại.
