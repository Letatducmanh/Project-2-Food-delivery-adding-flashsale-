# Tính năng 018: giao diện quản trị viên – kết quả

Ngày làm: 2026-12-28. Làm bằng prompt trực tiếp, không qua Spec Kit, chia ba lượt: khung quản trị và nhà hàng, món ăn, Flash Sale và hoàn tiền. Sau lượt 3 mới thử cả ba lượt trên hệ thống thật. Chỉ sửa `frontend/`; backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm, không thêm màu vào `theme.css`.

## 1. Đường dẫn

Tất cả cần đăng nhập bằng tài khoản quản trị viên.

| Đường | Nội dung |
|---|---|
| `/quan-tri`, `/quan-tri/tong-quan` | Chuyển sang `/quan-tri/nha-hang` |
| `/quan-tri/nha-hang` | Hồ sơ quán chờ duyệt và giấy mới của quán đã duyệt |
| `/quan-tri/nha-hang/:id` | Chi tiết quán, xem giấy tờ, duyệt hoặc từ chối từng giấy và cả hồ sơ |
| `/quan-tri/mon-an` | Món chờ duyệt; món theo từng quán, gỡ món |
| `/quan-tri/mon-an/:id` | Chi tiết món, duyệt, từ chối, gỡ |
| `/quan-tri/flash-sale` | Danh sách phiên, tạo, sửa, hủy phiên sắp diễn ra |
| `/quan-tri/flash-sale/:id` | Duyệt hoặc từ chối món đăng ký vào phiên |
| `/quan-tri/hoan-tien` | Lệnh hoàn tiền chưa hoàn được, đang hoàn, đã hoàn; chạy lại lệnh chưa hoàn được |

Thanh trên có số việc chờ ở mục "Nhà hàng", "Món ăn" và "Hoàn tiền".

Mã nguồn: `frontend/src/features/admin-restaurants/`, `admin-dishes/`, `admin-flash-sale/`, `admin-refunds/`, phần dùng chung `admin-shared/` và `frontend/src/layouts/AdminLayout.tsx`.

## 2. Quyết định

- **Hỏi lại mỗi 15 giây**, không dùng WebSocket. Tab ẩn thì ngừng.
- **Mọi quyết định không hoàn tác được đều hỏi lại** bằng hộp thoại; từ chối, gỡ món và hủy phiên bắt buộc có lý do. Duyệt món và duyệt giấy của hồ sơ mới thì bấm một lần, không hỏi.
- **Thao tác ghi không tự gửi lại.** Mất mạng thì báo, quản trị viên tự bấm lại.
- **Việc đã đổi ở nơi khác** (quản trị viên khác xử lý, phiên tự mở) thì hộp thoại tự đóng kèm câu báo.
- **Giờ phiên luôn là giờ Việt Nam**, gửi kèm `+07:00`, không theo múi giờ của máy (`frontend/src/features/admin-flash-sale/vietnamTime.ts`).
- **Chạy lại hoàn tiền trả `200` cả khi cổng từ chối**, nên kết quả đọc từ `status` trong thân phản hồi, không từ mã HTTP.
- **Chưa rõ kết quả hoàn tiền thì không báo đã hoàn.** Hộp đóng, trang nhắc kiểm tra lại danh sách trước khi bấm lần nữa.

## 3. Kiểm thử

| Mốc | Test | Tệp test |
|---|---|---|
| Trước 018 | 1953 | 115 |
| Lượt 1: khung quản trị, nhà hàng | 2142 | 126 |
| Lượt 2: món ăn | 2288 | 133 |
| Lượt 3: Flash Sale, hoàn tiền | 2538 | 144 |

Sau lượt 3: test xanh hết, lint sạch, build thành công (có cảnh báo gói JavaScript 1.063 kB). Từ đó tới hết lần thử thật, mã trong `frontend/src` không đổi nên không chạy lại bộ test. `AddToCartDialog.test.tsx` có lúc đỏ do quá giờ 5 giây khi máy còn khoảng 0,9 GB RAM trống; **chưa sửa**.

Phá thử mã (sửa sai từng chỗ rồi chạy test): 35 chỗ ở lượt 1, 45 ở lượt 2, 66 ở lượt 3. Chỗ nào ban đầu lọt thì đã sửa hoặc thêm test; sau đó mọi chỗ đều làm test đỏ. Phá thử theo hành vi, nên không khẳng định từng ca đều từng đỏ.

### Thử trên hệ thống thật (2026-12-28)

Dùng một chủ quán và một khách lập riêng, một quán (id 207), bốn món (id 759–762), ba phiên và một đơn; tên quán, món, phiên đều bắt đầu bằng "Thử 018". Cổng thanh toán là cổng giả lập.

| Phần | Kết quả | Bằng chứng |
|---|---|---|
| B1. Hồ sơ quán | Đạt | Hồ sơ `201` với PDF 9.296.611 byte và JPG 95.864 byte, tự hiện ở trang quản trị sau 6,0 giây; tệp tải về giống từng byte. Từ chối, gửi duyệt lại rồi duyệt đều `200`. Giấy mới hiện sau 8,3 giây, duyệt `200` |
| B2. Món ăn | Đạt | Bốn món `201`, số chờ 13 lên 17. Từ chối, gửi lại (nhãn "Gửi lại"), duyệt đều `200`. Gỡ món `200`: khách không còn thấy, chủ quán không sửa được |
| B3. Phiên Flash Sale | Đạt | Tạo `201`, 23:00 giờ Việt Nam lưu thành `16:00Z`. Giờ quá khứ `400`, chồng giờ `409 SESSION_OVERLAP`, hai tab cùng sửa `409 VERSION_CONFLICT`. Mất phản hồi khi tạo: trang tự nhận ra phiên đã có, không tạo trùng. Ngoại tuyến: 31 giây sau khi có mạng lại không có `POST` nào. Hủy `200` |
| B4. Duyệt đăng ký | Đạt | Chủ quán thấy món được duyệt sau 6,1 giây, bị từ chối sau 7,1 giây. Phiên tự mở lúc hộp thoại đang để yên: hộp đóng sau 17,4 giây, không gửi yêu cầu nào. Khách chỉ thấy món đã duyệt |
| B5. Hoàn tiền thất bại | Đạt | Xem bên dưới |
| B6. Quyền và token | Đạt | Xem bên dưới |

**Hoàn tiền.** payment-service được đặt tạm ở chế độ cổng từ chối hoàn (`PAYMENT_MOCK_REFUND_MODE=fail`), xong thì trả về `accept`.

- Đơn `DH2612280014` (87.000₫) trả bằng VNPay, quán từ chối. Lệnh hoàn thử 5 lần, cách nhau khoảng 30 giây; giây 123 thì sang "Chưa hoàn được", số ở mục "Hoàn tiền" từ 2 lên 3.
- "Chạy lại" khi cổng vẫn từ chối: `200` với `status` là `FAILED`. Trang báo đỏ, lệnh còn trong danh sách.
- "Chạy lại" khi ngoại tuyến: hộp đóng, báo chưa rõ kết quả. Có mạng lại, trong 35 giây không có `POST` nào.
- Cổng nhận hoàn trở lại, hai tab cùng mở hộp: tab đầu `200` với `SUCCESS`, báo đã hoàn, số về 2; tab sau `409 REFUND_NOT_FAILED`, báo đơn đã được hoàn tiền.
- Trang đơn của khách và của chủ quán đều hiện "Đã hoàn tiền".
- Hai lệnh chưa hoàn được có từ trước (`DH2612160038`, `DH2612160039`) không bị chạy lại.

**Quyền và token.**

- Phiên của khách và của chủ quán mở `/quan-tri/hoan-tien`: trang báo không có quyền, không có yêu cầu API nào.
- Để yên hộp tạo phiên đã điền trong 16,6 phút. Lúc token hết hạn, năm yêu cầu đọc nhận `401`, token được làm mới đúng một lần, cả năm gửi lại đều `200`. Nội dung trong hộp còn nguyên.
- Bấm "Tạo phiên" sau đó: `201`. Phiên này đã hủy, `200`. Token đã được lượt hỏi định kỳ làm mới trước khi bấm, nên chưa thử trường hợp chính yêu cầu tạo phiên nhận `401`.

Sau khi thử: ba phiên đã kết thúc hoặc đã hủy, quán đang tạm ngưng nhận đơn (API công khai trả `PAUSED`), payment-service ở `accept`. Dữ liệu thử chưa xóa; `scripts/clean-test-data.ps1` dọn tài khoản `chu.thu*` và `khach.thu*`.

Lần thử thật không tìm thấy lỗi nào phải sửa mã.

### Lỗi tìm thấy trong lúc làm và đã sửa

- **PDF mở không vừa bề ngang** trong hộp xem giấy tờ, và tên tệp dài không có chỗ ngắt tràn khỏi hộp thoại (lượt 1). Phần ngắt chữ sửa ở `ConfirmDialog` dùng chung, nên khu khách và chủ quán cũng nhận.
- **Câu trong hộp hủy phiên sai so với hệ thống:** bản đầu nói quán không thấy phiên nữa, trong khi chủ quán vẫn thấy món đã đăng ký (lượt 3). Đã viết lại câu.

## 4. Ảnh

Thư mục `anh/`. Tên có `phan-hoi-gia` là ảnh dùng phản hồi giả để dựng trạng thái khó tạo; tên có `that` chụp trên hệ thống thật.

| Ảnh | Nội dung | Nguồn |
|---|---|---|
| 01–38 | Nhà hàng: danh sách, chi tiết, hộp thoại, xem tệp, lỗi | phản hồi giả |
| 40–72 | Món ăn: chờ duyệt, theo quán, chi tiết, hộp thoại, lỗi; 69–70 là trang nhà hàng với thanh trên mới | phản hồi giả |
| 80–109 | Flash Sale: danh sách phiên, tạo, sửa, hủy, duyệt đăng ký | phản hồi giả |
| 110–120 | Hoàn tiền: ba bộ lọc, chạy lại, lỗi | phản hồi giả |
| 121–122 | Trang nhà hàng và món ăn với thanh trên đủ bốn mục | phản hồi giả |
| 130–141 | Hồ sơ quán: xem giấy, từ chối, duyệt, giấy mới | thật |
| 142–148 | Món ăn: từ chối, gửi lại, duyệt, gỡ | thật |
| 150–159 | Phiên: tạo, lỗi giờ, mất phản hồi, ngoại tuyến, hai tab, hủy | thật |
| 160–167 | Duyệt đăng ký, phiên tự mở, trang của khách | thật |
| 170–179 | Hoàn tiền thất bại, chạy lại, hai tab, đơn của khách và chủ quán | thật |
| 180–184 | Khách và chủ quán bị chặn; token hết hạn khi đang tạo phiên | thật |

Các số 39, 73–79, 123–129, 137, 149, 168 và 169 không dùng. Ảnh 167, 178 và 180 đã che tên tài khoản khách. Ở ảnh 132 và 136, PDF lệch mép phải do cách chụp ép tỉ lệ màn hình; mở bằng Chrome bình thường thì vừa.

## 5. Hạn chế

- Backend không có, nên giao diện không có: quản lý người dùng, giám sát đơn, thống kê, quản lý loại hình quán, ẩn đánh giá, gỡ món khỏi phiên, đọc một phiên theo mã, danh sách mọi quán.
- API duyệt món không nhận phiên bản, nên về lý thuyết quản trị viên có thể duyệt nội dung chủ quán vừa gửi lại mà chưa xem. Cần hai quản trị viên cùng xử lý một món mới xảy ra.
- Hai tab cùng sửa một phiên: sau `VERSION_CONFLICT`, lần lưu kế tiếp ghi đè thay đổi của tab kia. Đã thấy khi thử thật.
- Gỡ món không tự hủy đăng ký Flash Sale của món đó.
- Bộ lọc "Đã hoàn tiền" xếp lệnh cũ trước, nên lệnh vừa hoàn nằm ở trang cuối (ảnh 177).
- Ô nhập ngày giờ hiện theo ngôn ngữ của trình duyệt; trang có dòng đọc lại khung giờ kiểu ngày/tháng/năm.
- Hoàn tiền mới thử với cổng giả lập, chưa thử sandbox VNPay.
- Chưa thử với hai tài khoản quản trị viên khác nhau (mới thử hai tab của một tài khoản) và với trình duyệt ngoài Chromium.
- Chỉ làm cho màn hình khoảng 1280px.
