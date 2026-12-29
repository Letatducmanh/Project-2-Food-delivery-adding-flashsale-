# Ảnh món và ảnh quán cho dữ liệu mẫu

`scripts/seed-sample-data.ps1` tạo món qua API và cần một ảnh cho mỗi món (ảnh là bắt buộc khi thêm món).

## Cách script chọn ảnh

Với mỗi món, script tìm theo thứ tự:

1. `scripts/seed/anh/<tên-món-không-dấu-nối-bằng-gạch>.jpg`
2. `scripts/seed/anh/<tên-món-không-dấu-nối-bằng-gạch>.png`
3. Không có cả hai thì **sinh ảnh giữ chỗ** trung tính: nền nhạt, tên món ở giữa, chữ "Ảnh giữ chỗ", JPEG nhỏ.

Tệp ảnh thật chỉ được dùng khi đúng JPEG hoặc PNG (kiểm theo nội dung, không theo đuôi) và không quá 5 MiB (giới hạn của restaurant-service). Sai thì script in cảnh báo và dùng ảnh giữ chỗ.

## Logo và ảnh bìa của quán

Với quán 1 đến 11, script dùng hai tệp sau nếu có, thiếu tệp nào thì sinh ảnh giữ chỗ cho tệp đó:

- `scripts/seed/anh/quan/quan-NN-logo.jpg` (vuông, ví dụ `quan-01-logo.jpg`)
- `scripts/seed/anh/quan/quan-NN-bia.jpg` (ngang, tỉ lệ 3:1, ví dụ `quan-01-bia.jpg`)

`NN` là số thứ tự quán, hai chữ số. Chỉ nhận JPEG. Quán đã có logo hoặc ảnh bìa thì `seed-sample-data.ps1` giữ nguyên ảnh đó. Quán 12 đang chờ duyệt nên không đặt ảnh.

## Đặt tên tệp ảnh món

Lấy tên món, bỏ dấu tiếng Việt (đ thành d), chữ thường, mọi đoạn ký tự không phải chữ hoặc số đổi thành một dấu gạch ngang, cắt gạch ngang ở hai đầu.

| Tên món | Tên tệp |
| --- | --- |
| Bún bò Huế giò heo | `bun-bo-hue-gio-heo.jpg` |
| Trà sữa trân châu đường đen | `tra-sua-tran-chau-duong-den.jpg` |
| Pizza hải sản 12 inch | `pizza-hai-san-12-inch.png` |
| Quẩy giòn (3 cái) | `quay-gion-3-cai.jpg` |

Danh sách món và tên tệp tương ứng: chạy `.\scripts\seed-sample-data.ps1 -WhatIf` để xem kế hoạch (cột `AnhThat` cho biết số món đã có ảnh thật mỗi quán), hoặc đọc mảng `$Restaurants` đầu script.

## Quy tắc ảnh thật

- Chỉ dùng **ảnh tự chụp** hoặc ảnh **miễn phí bản quyền** (ví dụ Unsplash, Pexels). Không lấy ảnh từ ShopeeFood, GrabFood hay trang của quán thật (`docs/frontend-quy-luat-giao-dien.md` mục 11.1).
- Tải về lưu trong thư mục này; không nhúng liên kết ngoài.
- Mỗi ảnh bên thứ ba phải ghi nguồn vào `docs/tham-chieu/anh-nguon.md` (tệp, nguồn, giấy phép hoặc ghi chú) trước khi commit.
- Nên cắt về tỉ lệ 4:3, cạnh dài khoảng 800 đến 1200 px, dung lượng dưới 300 KB để nạp nhanh.

## Áp dụng ảnh mới cho quán đã có

`seed-sample-data.ps1` bỏ qua món và ảnh quán đã có, nên chạy lại nó **không** đổi ảnh cũ. Để thay ảnh tại chỗ, dùng `scripts/update-sample-images.ps1`:

```powershell
.\scripts\update-sample-images.ps1 -WhatIf   # xem kế hoạch, không cần mật khẩu, không gọi API
.\scripts\update-sample-images.ps1           # thay ảnh thật, cần SEED_PASSWORD và SMOKE_ADMIN_PASSWORD
```

Script này đi qua API của Gateway như chủ quán và Admin thật, nên cần api-gateway, identity-service và restaurant-service đang chạy. Nó:

- chỉ đụng tới quán 1 đến 11, và chỉ món có tên khớp `$Restaurants` và có ảnh thật trong thư mục này;
- giữ nguyên mã quán, mã món, đơn hàng cũ và phiên Flash Sale;
- đưa từng món về đúng trạng thái duyệt cũ. Đổi ảnh luôn đưa món về `PENDING`, nên món đã duyệt không hiện với khách trong vài giây chờ duyệt lại;
- bỏ qua ảnh đã giống từng byte, nên chạy lại là an toàn. Lần trước dừng giữa chừng thì chạy lại để làm nốt;
- so mọi món trước và sau khi chạy, có khác biệt hoặc lỗi thì in ra và thoát mã 1.

Không chạy khi có phiên Flash Sale đang mở hoặc sắp mở trong khoảng 10 phút tới. Phiên được nạp từ 5 phút trước giờ mở và bỏ qua món chưa duyệt, nên món đang chờ duyệt lại đúng lúc đó có thể không vào phiên.

### Tạo lại từ đầu

Cách này **xóa** quán, món và dữ liệu liên quan rồi tạo lại với mã mới. Chỉ dùng khi muốn làm lại toàn bộ dữ liệu mẫu.

Mặc định `scripts/clean-test-data.ps1` giữ tài khoản `mau.` và dữ liệu của chúng. Muốn dọn dữ liệu mẫu thì thêm `-IncludeSample`:

```powershell
.\scripts\clean-test-data.ps1 -IncludeSample          # xem thử, không xóa
.\scripts\clean-test-data.ps1 -IncludeSample -Apply   # sao lưu rồi xóa
.\scripts\seed-sample-data.ps1                        # tạo lại với ảnh mới
```

`-IncludeSample` vẫn dọn cả dữ liệu thử khớp mẫu như khi chạy không có nó.
