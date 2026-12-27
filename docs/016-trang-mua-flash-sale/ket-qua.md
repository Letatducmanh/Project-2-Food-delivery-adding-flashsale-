# Tính năng 016: trang mua Flash Sale (giao diện khách) – kết quả

Ngày làm: 2026-12-27. Làm bằng prompt trực tiếp, không qua Spec Kit. Chỉ sửa `frontend/` và thêm một script; backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm.

## 1. Đường dẫn

| Đường | Quyền | Nội dung |
|---|---|---|
| `/` | công khai | Dải Flash Sale: phiên đang mở, không có thì phiên sắp mở, tối đa bốn món |
| `/flash-sale` | công khai | Các phiên đang mở và sắp mở |
| `/flash-sale/mua/:itemId` | khách hàng | Chọn số lượng, nhập thông tin nhận hàng, giữ suất |
| `/flash-sale/giu-suat/:reservationId` | khách hàng | Theo dõi lượt giữ, xem đơn, bấm thanh toán |

Mã nguồn: `frontend/src/features/flash-sale/`. Khối "Thông tin nhận hàng" (`RecipientFields`, `useRecipientForm`, `toRecipientBody`) được tách khỏi trang đặt hàng để dùng chung; HTML của biểu mẫu đặt hàng trước và sau khi tách giống hệt nhau.

## 2. Quyết định

- **Giờ máy chủ.** Mỗi lần tải `/sessions` ghi thêm mốc `performance.now()`; giờ hiện tại là `serverTime` cộng thời gian đã trôi. Dữ liệu nằm trong bộ nhớ đệm vài phút vẫn cho đồng hồ đúng. Không đọc giờ máy khách.
- **Tiền.** Chỉ in số do máy chủ trả. Trước khi có đơn không hiện tổng tiền, vì phí giao chỉ có khi tạo đơn.
- **Không gỡ biểu mẫu khi khách đang nhập.** Hết suất, phiên kết thúc hoặc Redis lỗi thì giữ nội dung, báo lý do và khóa nút; có suất lại thì mở nút.
- **Không tự gửi lại yêu cầu giữ suất.** Nếu lần gửi trước không rõ kết quả (mất mạng, hết giờ chờ, 5xx) và lần sau nhận `ALREADY_RESERVED` có mã, trang coi như lần trước đã thành công và sang trang giữ suất.
- **Khách rời trang mua khi yêu cầu đang chạy** thì không bị kéo sang trang giữ suất. Quay lại mua món đó sẽ thấy "Xem suất đang giữ".
- **Không tự chuyển sang cổng thanh toán.** Khách bấm nút sau khi thấy phí giao và tổng tiền. Hạn thanh toán lấy từ payment-service.
- **Trạng thái trang giữ suất** do một hàm thuần quyết định (`reservationView.ts`), test theo bảng.
- **Thông tin người nhận** không nằm trong đường dẫn, `state` chuyển trang hay bộ nhớ trình duyệt.
- **Hỏi lại định kỳ**, không dùng WebSocket: danh sách phiên 5 giây (trang chủ 15 giây); lượt giữ 1,5 giây, giãn 5 giây sau 20 giây hoặc khi đã có đơn; dừng ở trạng thái cuối. Tab ẩn thì ngừng, hiện lại thì hỏi ngay.

## 3. Kiểm thử

Toàn bộ frontend: **1110 test đạt, 73 tệp** (trước 016: 921 test, 57 tệp; sau lượt 1: 996 test, 66 tệp). `npm run lint` sạch, `npm run build` thành công.

- Phần lớn test của lượt 2 được chạy với khung rỗng trước và đều đỏ. Test của hai trang khi đó đỏ vì trang rỗng, nên tám hành vi quan trọng được kiểm lại bằng đột biến; cả tám đều bị test bắt.
- Hai ca viết sau mã, chưa từng thấy đỏ: "đã trả tiền, đang mở trang thì đơn tự hủy…" (`ReservationPage.test.tsx`) và "không truyền: nhãn và độ rộng như cũ" (`PayButton.label.test.tsx`).
- Trên Chrome thật: tab hiện thì trang hỏi lại định kỳ, tab ẩn 16 giây không có yêu cầu nào, hiện lại thì hỏi sau 41 ms.
- Đợt 1 kết thúc lúc 14:48:42: nút mua khóa ngay, phiên biến mất khỏi danh sách sau khoảng 3 giây.

### Mua thật trên hệ thống (đợt 2, 2026-12-27, giờ Việt Nam)

Một khách tạm `smoke16…`, thanh toán qua cổng giả lập. Tên món, số lượng, phí giao, tổng tiền trên màn hình khớp phản hồi của order-service ở cả hai đơn. Không có lỗi HTTP hay lỗi trang.

| Việc | Lần A: 2 × Cơm niêu gà nướng sả | Lần B: 1 × Phở gà ta |
|---|---|---|
| Giữ suất | 15:48:53 | 15:49:17 |
| Tổng tiền | 100.000 + 15.000 = 115.000 đồng | 36.000 + 10.000 = 46.000 đồng |
| Thanh toán | 15:49:06, trang giữ suất hiện "Đơn đã được thanh toán" | không trả tiền |
| Hết giờ | – | 15:54:17 hiện "Đang trả lại suất…" |
| Đơn hủy | 15:56:16, quán không xác nhận | 15:54:56, quá hạn thanh toán |
| "Suất đã được trả lại" | 15:56:21, không ghi "chưa bị trừ tiền" | 15:55:01, ghi "Bạn chưa bị trừ tiền" |
| Số suất | 50, còn 48, về 50 | 50, còn 49, về 50 |

- Chi tiết đơn A hiện "Đã hoàn 115.000 đồng".
- Đợt 2 đến giờ mở lúc 15:48:42: trang hiện "Đang mở phiên…", khoảng 7 giây sau thì có nút mua. Trang mua đang mở sẵn tự hiện biểu mẫu, không cần tải lại.
- Tải lại trang giữ suất lúc đang chờ đơn: trang vẫn theo dõi được. Đơn được tạo trong khoảng 1 giây nên lần hỏi đầu sau khi tải lại đã có đơn.

## 4. Ảnh

Thư mục `anh/`. Tên có `phan-hoi-gia` là ảnh dùng phản hồi giả để dựng trạng thái khó tạo; các ảnh còn lại chụp trên hệ thống thật.

| Ảnh | Nội dung | Nguồn |
|---|---|---|
| 01–05 | Trang chủ và `/flash-sale` khi không có phiên và khi có hai phiên | thật |
| 06–08 | Chưa tải được món, hết giờ chờ máy chủ, lỗi tải | phản hồi giả |
| 09–14 | Trang mua: trống, cả trang, lỗi ô, 2/2 suất, còn 1 suất, hết suất khi đang nhập | phản hồi giả |
| 15–16 | Hết suất, đã giữ rồi | phản hồi giả |
| 17–24 | Trang giữ suất: đang tạo đơn, đơn sẵn sàng, hết giờ, ba kiểu trả lại, mở lại không có `state`, đã thanh toán | phản hồi giả |
| 25 | Trang đặt hàng sau khi tách khối người nhận | phản hồi giả |
| 26–27 | Đợt 1 lúc đang kết thúc và sau khi đóng | thật |
| 28–30 | Đã đăng nhập: trang chủ, `/flash-sale`, trang mua khi phiên chưa mở | thật |
| 31–32 | Đợt 2: "Đang mở phiên…" và sau khi mở | thật |
| 33–39 | Lần A: trang mua, đang tạo đơn, sau khi tải lại, đơn sẵn sàng, cổng giả lập, kết quả, đã thanh toán | thật |
| 40–43 | Lần B: đơn sẵn sàng, hết giờ, đơn đã hủy, đã trả lại | thật |
| 44–46 | Lần A: đơn tự hủy, đã trả lại, chi tiết đơn có hoàn tiền | thật |
| 47 | `/flash-sale` sau hai lần mua, các món về 50 suất | thật |

## 5. Hạn chế

- Ảnh món trong hệ thống là ảnh giữ chỗ.
- `scripts/clean-test-data.ps1` xóa tài khoản và thanh toán của khách tạm, nhưng không xóa đơn, lượt giữ và phiên mẫu.
- Test cũ `OrderDetailPage.test.tsx`, ca `PAYMENT_TIMEOUT`, đỏ chập chờn từ trước 016 (6 trong 180 lần chạy trên mã trước 016). Nguyên nhân: ở lần tải đầu, danh sách thanh toán trả về chậm hơn đơn vài mili giây nên lệch thứ tự hỏi lại. Được tách thành việc riêng.
- Trang giữ suất vẫn làm mới đơn 5 giây một lần sau khi đã trả tiền, theo `useOrderDetail` sẵn có; lượt giữ thì đã ngừng hỏi.
- Sau khi hết giờ thanh toán, suất được trả lại chậm khoảng 40 giây do nhịp job của backend. Trong lúc đó trang ghi "Đang trả lại suất…".
- Chưa kiểm trên hệ thống thật: hết suất, Redis lỗi, mất mạng khi giữ suất, không tạo được đơn, thanh toán thất bại ở cổng giả lập. Các trường hợp này chỉ có test tự động.
- Dữ liệu thử còn lại: khách tạm `smoke16…`, hai đơn đã hủy (DH2612270008, DH2612270009) và phiên mẫu.

## 6. Chạy script tạo phiên mẫu

Cần Docker Compose chạy với hồ sơ `gateway` và dữ liệu của `scripts/seed-sample-data.ps1`. Đặt `SEED_PASSWORD` (chủ quán) và `SMOKE_ADMIN_PASSWORD` (Admin) trong biến môi trường, rồi:

```powershell
.\scripts\seed-flash-sale.ps1 -SoldOut
```

Đợt 1 mở sau 2 phút và dài 60 phút; đợt 2 mở 60 phút sau khi đợt 1 kết thúc. `-SoldOut` làm món bánh mì hết suất, cần `PAYMENT_PROVIDER=mock`. **Chạy lại script sẽ hủy phiên mẫu còn đang chờ mở của lần trước.**
