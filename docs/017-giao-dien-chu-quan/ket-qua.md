# Tính năng 017: giao diện chủ quán – kết quả

Ngày làm: 2026-12-27 và 2026-12-28. Làm bằng prompt trực tiếp, không qua Spec Kit, chia bốn lượt: đơn hàng, Flash Sale, món ăn và danh mục, hồ sơ quán. Chỉ sửa `frontend/`; backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm, không thêm màu vào `theme.css`.

## 1. Đường dẫn

Tất cả cần đăng nhập bằng tài khoản chủ quán.

| Đường | Nội dung |
|---|---|
| `/nha-hang` | Chuyển sang `/nha-hang/don-hang` |
| `/nha-hang/don-hang` | Đơn chờ xác nhận và đơn đang xử lý; đơn đang xử lý chuyển bước được ngay ở danh sách |
| `/nha-hang/don-hang/:id` | Chi tiết đơn, xác nhận, từ chối, chuyển bước, hoàn tất |
| `/nha-hang/mon-an` | Danh sách món, đổi giá, đổi danh mục, bật tắt còn món, xóa, quản lý danh mục |
| `/nha-hang/mon-an/them`, `/nha-hang/mon-an/:id/sua` | Thêm món, sửa món kèm ảnh |
| `/nha-hang/flash-sale` | Phiên đang nhận đăng ký và các đăng ký của quán |
| `/nha-hang/flash-sale/dang-ky/:sessionId` | Đăng ký món vào phiên |
| `/nha-hang/ho-so` | Khai hồ sơ, xem, sửa, giấy tờ, logo, ảnh bìa, mô tả, gửi duyệt lại |

Thanh trên của khu chủ quán có công tắc nhận đơn, chỉ hiện khi hồ sơ đã duyệt.

Mã nguồn: `frontend/src/features/merchant-orders/`, `merchant-flash-sale/`, `merchant-dishes/`, `merchant-restaurant/` và `frontend/src/layouts/MerchantLayout.tsx`.

## 2. Quyết định

- **Hỏi lại định kỳ**, không dùng WebSocket: đơn hàng 5 giây; món ăn và Flash Sale 15 giây; hồ sơ quán 15 giây và chỉ khi đang chờ quản trị viên. Tab ẩn thì ngừng.
- **Không tự gửi lại thao tác ghi.** Kết quả không rõ (mất mạng, hết giờ chờ, 5xx) thì báo để chủ quán kiểm tra rồi bấm lại.
- **Xung đột `version`.** Nhận `STALE_VERSION` thì tải lại dữ liệu, giữ nội dung đang nhập và báo; lần bấm sau dùng bản vừa tải.
- **Một `version` cho cả hồ sơ quán.** Thông tin, mô tả, logo, ảnh bìa, gửi duyệt lại và công tắc nhận đơn cùng tăng một `version`, nên các lần ghi này xếp hàng chạy lần lượt. Lúc gửi, biểu mẫu dùng `version` mới nhất nếu phần nó sửa chưa bị nơi khác đổi; đã đổi thì gửi `version` lúc mở để máy chủ báo lệch.
- **Không gỡ biểu mẫu khi chủ quán đang nhập.** Lượt hỏi định kỳ không ghi đè nội dung. Riêng hồ sơ chuyển sang chờ duyệt ở nơi khác thì biểu mẫu đóng kèm câu báo, vì khi đó máy chủ không cho sửa.
- **Ảnh và giấy tờ cần đăng nhập** được tải kèm token rồi hiển thị hoặc lưu từ bộ nhớ; địa chỉ tạm được thu hồi sau khi dùng.
- **Tiền** chỉ in số do máy chủ trả.

## 3. Kiểm thử

Mốc trước 017: 1110 test, 73 tệp.

| Lượt | Test sau lượt | Thử trên hệ thống thật (2026-12-28) |
|---|---|---|
| 1. Đơn hàng | 1305, 85 tệp | Đơn COD tới hoàn tất; đơn VNPay (cổng giả lập) bị từ chối và hoàn tiền, màn hình đổi sau 5,1 giây; chuyển bước từ danh sách; tắt và bật nhận đơn |
| 2. Flash Sale | 1483, 94 tệp | Ba đăng ký `201`; trùng món ở tab thứ hai `409`; ngoại tuyến không tự gửi lại; duyệt hiện sau 9 giây, từ chối sau 4 giây; phiên hủy khi đang nhập thì giữ nội dung |
| 3. Món ăn, danh mục | 1734, 107 tệp | Ảnh tải lên nguyên vẹn từng byte, có ảnh 4,9 MB; `STALE_VERSION` hai tab; token hết hạn khi gửi ảnh: `401`, làm mới, `201`; 180 yêu cầu ảnh có đăng nhập, không có `429` |
| 4. Hồ sơ quán | 1953, 115 tệp | Khai hồ sơ với hai PDF hơn 9 MB, bị từ chối, sửa, gửi duyệt lại, được duyệt; `STALE_VERSION` hai tab; giấy mới bị từ chối; token hết hạn khi tải giấy: `401`, làm mới, `200` |

Kết quả cuối, sau khi tắt hệ thống: lint sạch, build thành công (có cảnh báo gói JavaScript 983 kB). Chạy đủ bộ test hai lần, không sửa gì ở giữa: lần đầu 1952 trên 1953 đạt, lần hai đạt cả 1953. Ca đỏ ở lần đầu là "đơn PENDING_CONFIRMATION: gọi lại sau 5 giây" trong `useOrderDetail.test.tsx`, có từ tính năng 009 và **đỏ chập chờn, chưa sửa**. Tệp này còn dùng `shouldAdvanceTime`, nhiều khả năng cùng nguyên nhân với hai tệp test chập chờn nêu bên dưới.

Lượt 4 thử trên hệ thống thật bằng một tài khoản và một quán lập riêng (id 206), đủ các bước sau:

- **Khai hồ sơ.** Tệp giả đuôi `.pdf` bị máy chủ trả `400`, câu lỗi hiện đúng ô, nội dung đã nhập còn nguyên. Hai PDF 9,5 MB gửi trong một `POST`, `201` sau 4,3 giây; tải về giống bản gốc từng byte.
- **Chờ duyệt và bị từ chối.** Để yên trang, việc từ chối hồ sơ và từng giấy tự hiện kèm lý do.
- **Sửa và gửi duyệt lại.** Bốn lần `PUT` liên tiếp đều `200`, không `409`; gửi duyệt lại xong thì trang khóa sửa.
- **Được duyệt.** Nhãn "Đã duyệt" và công tắc nhận đơn tự hiện; công tắc đang tắt.
- **Hai tab cùng sửa thông tin.** Tab sau nhận `409 STALE_VERSION`, giữ nội dung đang nhập; bấm lưu lần nữa thì `200`.
- **Logo và ảnh bìa.** Logo gần 5 MB lưu nguyên vẹn từng byte; xóa ảnh bìa và để trống mô tả đều được; API công khai của quán khớp với trang.
- **Nộp giấy mới khi đã duyệt.** Giấy cũ vẫn hiệu lực, giấy mới bị từ chối thì quán vẫn "Đã duyệt" và công tắc nhận đơn vẫn bật (chưa đặt đơn thử).
- **Token hết hạn.** Để yên 16,4 phút rồi bấm tải giấy: `401`, một lần làm mới token, `200`; tệp giống từng byte.

Quán thử đã gạt về "Tạm ngưng nhận đơn" (API công khai trả `PAUSED`, ảnh 202) và chưa xóa, vì API không có đường xóa quán; `scripts/clean-test-data.ps1` dọn tài khoản `chu.thu*`.

Lượt 4 có phá thử mã: sửa sai từng chỗ rồi chạy test, 71 phép đều bị test bắt. Năm phép ban đầu lọt, đã thêm năm ca. Mỗi phép dừng ở ca đỏ đầu tiên, nên không khẳng định từng ca đều từng đỏ.

### Lỗi tìm thấy trong lúc làm và đã sửa

- **Thao tác ghi bị treo khi ngoại tuyến.** React Query mặc định giữ thao tác ghi khi trình duyệt ngoại tuyến rồi tự gửi khi có mạng lại. Lỗi ảnh hưởng mọi thao tác ghi của ứng dụng. Sửa bằng `networkMode: "always"` trong `frontend/src/lib/queryClient.ts`.
- **Hai hộp thoại chồng nhau** ở trang món ăn do trùng `key` (ảnh 143). Chỉ thấy khi thử thật.
- **Mất tệp khi gửi biểu mẫu.** `http.post` với `FormData` bị đổi thành JSON. Dùng `postForm`, `putForm`.
- **Không làm mới token khi tải ảnh.** Yêu cầu dạng blob gặp `401` nhận cả thân lỗi dưới dạng blob nên không đọc được mã lỗi. Sửa trong `frontend/src/lib/http.ts`.
- **Hai tệp test chập chờn** (`OrderDetailPage.test.tsx`, `useOrders.test.tsx`) do đồng hồ giả trôi theo giờ thật. Đã bỏ tùy chọn `shouldAdvanceTime`.
- **Câu báo thành công cũ nằm cạnh kết quả trái ngược** ở trang hồ sơ quán. Quản trị viên từ chối giấy mà dải xanh "Đã nộp giấy mới. Chờ quản trị viên duyệt." vẫn còn (ảnh 198); hồ sơ được duyệt mà câu báo gửi duyệt lại vẫn còn (ảnh 189). Chỉ thấy khi thử thật. Nay câu báo thành công được gỡ khi quản trị viên vừa trả lời, câu báo lỗi thì giữ. Đã thử lại trên hệ thống thật với việc từ chối giấy: dải xanh mất cùng lúc giấy thành "Bị từ chối" (ảnh 200 trước, 201 sau). Việc duyệt hồ sơ chỉ kiểm lại bằng test tự động.

## 4. Ảnh

Thư mục `anh/`. Tên có `phan-hoi-gia` là ảnh dùng phản hồi giả để dựng trạng thái khó tạo; tên có `that` chụp trên hệ thống thật.

| Ảnh | Nội dung | Nguồn |
|---|---|---|
| 01–33 | Đơn hàng: danh sách, chi tiết theo trạng thái, hộp thoại, lỗi | phản hồi giả |
| 34–49 | Đơn COD, đơn VNPay bị từ chối và hoàn tiền, công tắc nhận đơn | thật |
| 50–75 | Flash Sale: danh sách, biểu mẫu đăng ký, lỗi, phiên đóng khi đang nhập | phản hồi giả |
| 76–88 | Đăng ký, trùng món, mất mạng, duyệt và từ chối, phiên bị hủy | thật |
| 90–120 | Món ăn và danh mục: danh sách, hộp thoại, thêm, sửa, lỗi | phản hồi giả |
| 121–148 | Thêm, sửa, đổi giá, xóa món thật; ảnh 143 là lỗi hai hộp thoại chồng nhau, 144–145 sau khi sửa | thật |
| 150–178 | Hồ sơ quán: khai, ba trạng thái, giấy tờ, hộp thoại, lỗi | phản hồi giả |
| 180–202 | Hồ sơ quán: khai, từ chối, gửi duyệt lại, được duyệt, hai tab, logo, giấy mới, token hết hạn; ảnh 189 và 198 là lỗi dải xanh, 200–201 sau khi sửa | thật |

Các số 89, 149 và 179 không dùng.

## 5. Hạn chế

- Backend không có danh sách đơn đã hoàn tất hoặc đã hủy, doanh thu, số suất Flash Sale đã bán, tìm kiếm món của quán, nên giao diện không có các phần này.
- Hoàn tiền thất bại thì trang đơn của quán vẫn hiện "Đang hoàn tiền", vì chủ quán không đọc được payment-service.
- Phiên Flash Sale đã kết thúc hoặc đã hủy chỉ hiện được dạng "Phiên #11", vì API đăng ký không trả tên phiên.
- Chưa thử trên hệ thống thật: đơn tự hủy do quá hạn xác nhận lúc đang mở trang, hai tab cùng xác nhận một đơn, hạn chờ khi mạng chậm, trình duyệt ngoài Chromium.
- Chỉ làm cho màn hình khoảng 1280px.
- Sau `STALE_VERSION`, trang hồ sơ quán không chỉ ra ô nào đã đổi ở nơi khác, và lần lưu kế tiếp thay toàn bộ thông tin quán nên ghi đè thay đổi của tab kia. Đã thấy khi thử thật: số điện thoại của tab sau thay số tab trước vừa lưu (ảnh 191–192).
- Hồ sơ quán, chưa thử trên hệ thống thật: đặt đơn trong lúc giấy mới chờ duyệt, giấy mới được duyệt thay giấy đang hiệu lực, giấy tờ dạng JPEG hoặc PNG, mất mạng khi đang gửi.
