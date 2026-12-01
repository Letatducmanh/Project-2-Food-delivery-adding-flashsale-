# Ảnh món cho dữ liệu mẫu

`scripts/seed-sample-data.ps1` tạo món qua API và cần một ảnh cho mỗi món (ảnh là bắt buộc khi thêm món).

## Cách script chọn ảnh

Với mỗi món, script tìm theo thứ tự:

1. `scripts/seed/anh/<tên-món-không-dấu-nối-bằng-gạch>.jpg`
2. `scripts/seed/anh/<tên-món-không-dấu-nối-bằng-gạch>.png`
3. Không có cả hai thì **sinh ảnh giữ chỗ** trung tính: nền nhạt, tên món ở giữa, chữ "Ảnh giữ chỗ", JPEG nhỏ.

Tệp ảnh thật chỉ được dùng khi đúng JPEG hoặc PNG (kiểm theo nội dung, không theo đuôi) và không quá 5 MiB (giới hạn của restaurant-service). Sai thì script in cảnh báo và dùng ảnh giữ chỗ.

## Đặt tên tệp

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

Script bỏ qua món đã có, nên đặt ảnh mới rồi chạy lại **không** đổi ảnh của món cũ. Muốn nạp lại ảnh: dọn dữ liệu mẫu cũ rồi chạy lại, hoặc đổi ảnh từng món bằng chức năng sửa món (món sẽ về `PENDING` chờ duyệt lại).

Mặc định `scripts/clean-test-data.ps1` giữ tài khoản `mau.` và dữ liệu của chúng. Muốn dọn dữ liệu mẫu thì thêm `-IncludeSample`:

```powershell
.\scripts\clean-test-data.ps1 -IncludeSample          # xem thử, không xóa
.\scripts\clean-test-data.ps1 -IncludeSample -Apply   # sao lưu rồi xóa
.\scripts\seed-sample-data.ps1                        # tạo lại với ảnh mới
```

`-IncludeSample` vẫn dọn cả dữ liệu thử khớp mẫu như khi chạy không có nó.
