# Token thiết kế (giai đoạn A)

**Đã đồng bộ với `frontend/src/styles/theme.css` ngày 2026-11-18 (T033), sau khi sinh viên duyệt ảnh giai đoạn A. Nguồn chuẩn của giá trị là `frontend/src/styles/theme.css`; khi hai nơi lệch nhau thì theo `theme.css` và sửa tệp này.** Các thay đổi sau khi xem ảnh: thêm hai token nút nguy hiểm `destructive-action` và `destructive-action-hover` (mục 3); thông báo thành công dùng tông `success` thay vì `action-tint` (mục 6); thẻ món hết và thẻ quán nghỉ chỉ làm xám ảnh, không làm mờ cả thẻ (mục 10); nạp font bằng `400.css`…`700.css` (mục 1). Tương phản của mọi cặp đã tính lại bằng công thức WCAG từ chính giá trị trong `theme.css`.

**Trạng thái: sinh viên đã duyệt làm bản dựng đầu (P2, 2026-11-18).** Sinh viên có thể chỉnh sau; vì mọi giá trị chỉ nằm ở một nơi nên việc chỉnh chỉ đụng `frontend/src/styles/theme.css`. Các giá trị được khai báo **một lần** trong `frontend/src/styles/theme.css` (biến theme của Tailwind v4/shadcn), cả giao diện chỉ dùng biến, **cấm mã màu tùy ý** trong thành phần (mục 5.1 file quy luật). Căn cứ: `docs/frontend-quy-luat-giao-dien.md` mục 5 và 11.4. Phong cách lấy *cảm giác* cam đỏ của ShopeeFood, không dùng logo, tên, ảnh, chữ của họ.

Mọi tỷ lệ tương phản dưới đây **đã tính bằng công thức độ sáng tương đối của WCAG 2.x** (không ước lượng): chữ thường cần ≥4,5:1; chữ lớn (≥24px, hoặc ≥18,66px đậm) và thành phần giao diện không phải chữ (viền ô nhập, vòng focus) cần ≥3:1.

## 1. Font (P2, bản dựng đầu)

| Mục | Đề xuất |
|-----|---------|
| Họ font | **Be Vietnam Pro** (thiết kế cho tiếng Việt) |
| Cách cài | Gói npm `@fontsource/be-vietnam-pro` 5.3.0 (tệp font nằm trong gói, build đưa vào `dist/`); **không** nhúng link Google Fonts hay CDN |
| Tập ký tự nạp | Nhập `@fontsource/be-vietnam-pro/400.css`, `500.css`, `600.css`, `700.css`: các tệp này có `unicode-range` theo từng tập (`vietnamese`, `latin`, `latin-ext`) nên trình duyệt chỉ tải tập có ký tự đang dùng. **Không** nhập các tệp lẻ `latin-400.css`, `vietnamese-400.css` (không có `unicode-range`, hai tập chồng lấn nhau). Hệ quả: bản build chứa cả tập `latin-ext` (4 trọng lượng × 3 tập = 12 tệp `woff2` trong `dist/`) |
| Trọng lượng | 400 (chữ thường), 500 (nhãn), 600 (tên, nút, tiêu đề), 700 (giá, chữ số đếm ngược) |
| Dự phòng | `system-ui, "Segoe UI", Roboto, sans-serif`; `font-display: swap` |
| Chữ số | `font-variant-numeric: tabular-nums` cho giá và đếm ngược (số không nhảy độ rộng) |
| Phương án thay | Inter bản biến thiên `@fontsource-variable/inter` 5.3.0 (có tập tiếng Việt); ít tệp hơn nhưng không thiết kế riêng cho tiếng Việt |
| Gỡ | Font Geist do `shadcn init` kiểu `nova` cài sẵn |

## 2. Thang cỡ chữ

| Token | Cỡ / cao dòng | Dùng cho |
|-------|---------------|----------|
| `text-xs` | 12 / 16 | Chữ phụ nhỏ nhất (sàn 12px theo mục 11.4): số lượt đánh giá, giá gốc gạch ngang, chú thích |
| `text-sm` | 14 / 20 | Mô tả (tối đa 2 dòng), nhãn ô, huy hiệu, thông báo lỗi ô |
| `text-base` | 16 / 24 | Nội dung, **chữ trong ô nhập** (≥16px để iOS không phóng to trang khi chạm), nút |
| `text-lg` | 18 / 28 | Tên món, tên quán, giá |
| `text-xl` | 20 / 28 | Tiêu đề trang trên điện thoại, giá sale |
| `text-2xl` | 24 / 32 | Tiêu đề trang trên máy tính, chữ số đếm ngược lớn |
| `text-3xl` | 30 / 36 | Chỉ trên máy tính (trang trạng thái lớn); không dùng ở form |

Thứ bậc: tên > giá phụ > mô tả (mục 11.4). Giá sale lớn và đậm hơn một cấp so với giá gốc (giá sale `text-xl` 700; giá gốc `text-xs` 400 xám, gạch ngang). Chữ nội dung ≥14px, chữ phụ ≥12px.

## 3. Màu (P2, bản dựng đầu)

| Token | Giá trị | Dùng cho | Tương phản đã tính |
|-------|---------|----------|--------------------|
| `brand` | `#EE4D2D` | Thương hiệu: biểu tượng, thanh nhấn tab, thanh tiến độ, vòng focus, **chữ lớn ≥24px** | Trắng trên `brand` **3,66:1**: chỉ cho chữ lớn và thành phần không phải chữ |
| `logo` | `#DF5900` | **Chỉ chữ "Dy" của wordmark** (`Logo.tsx`, thêm 2026-11-22), chỉ ở cỡ chữ **≥24px** | Trắng trên `logo` khoảng **3,8:1**: chỉ cho chữ lớn (≥3:1); chữ nhỏ hơn 24px của logo dùng màu chữ chính |
| `action` | `#D1361A` | **Nền nút chính, chữ liên kết**, nhấn mạnh | Trắng trên `action` **4,94:1** (đạt AA); `action` trên `#F9FAFB` 4,72:1 |
| `action-hover` | `#B82E15` | Nút chính khi di chuột/nhấn, chữ trên nền nhạt | Trắng trên `action-hover` 6,11:1; `action-hover` trên `action-tint` 5,53:1 |
| `action-tint` | `#FEF1ED` | Nền nhạt của vùng nhấn (chip chọn, vùng nhấn nhạt); **không** dùng cho thông báo thành công (xem mục 6, tông `success`) | (nền) |
| `on-action` | `#FFFFFF` | Chữ trên nền `action`, `action-hover`, `destructive-action` | (xem từng cặp) |
| `flash` | `#B1180F` | Giá sale, huy hiệu "Flash Sale": **đỏ đậm hơn màu chính** | Trên trắng 6,98:1; trên `#FEE4E2` 5,79:1 |
| `flash-surface` | `#1F1A17` | Nền tối của đếm ngược Flash Sale | Chữ số trắng trên nền 17,24:1; chữ phụ `#FFD9CF` 13,20:1; trạng thái sắp hết `#F59E0B` 8,03:1 |
| `background` | `#F9FAFB` | Nền trang | |
| `surface` | `#FFFFFF` | Thẻ, form, hộp thoại | |
| `foreground` | `#1F2328` | Chữ chính | Trên trắng 15,80:1 |
| `foreground-muted` | `#5B6270` | Chữ phụ, mô tả | Trên trắng 6,13:1; trên `background` 5,87:1; trên `action-tint` 5,55:1 |
| `placeholder` | `#6B7280` | Chữ gợi ý trong ô | Trên trắng 4,83:1 |
| `border` | `#E5E7EB` | Viền thẻ (trang trí, không mang thông tin) | |
| `border-input` | `#868C98` | Viền ô nhập, ô chọn | Trên trắng 3,38:1; trên `background` 3,23:1 (≥3:1 cho thành phần giao diện) |
| `ring` | `#EE4D2D` | Vòng focus bàn phím: 2px, cách 2px | 3,66:1 trên trắng (≥3:1) |
| `ring-field` | `#1D4ED8` | Vòng focus của ô nhập, ô nhiều dòng, ô tìm kiếm (thêm ở tính năng 009): xanh để không lẫn với viền lỗi đỏ `destructive`; nút, tab, liên kết vẫn dùng `ring` | 6,70:1 trên trắng (≥3:1) |
| `destructive` (lỗi) | `#B42318` | Chữ lỗi, viền ô lỗi (**không** còn dùng làm nền nút) | Trên trắng 6,57:1 |
| `destructive-action` | `#B91C1C` | **Nền nút nguy hiểm** (xóa, từ chối, khóa, gỡ): đỏ sẫm, luôn kèm biểu tượng và nhãn cụ thể | Trắng trên `destructive-action` **6,47:1** |
| `destructive-action-hover` | `#991B1B` | Nút nguy hiểm khi di chuột/nhấn (giá trị do Claude chọn, đậm hơn một bậc; sinh viên chỉnh nếu muốn) | Trắng trên `destructive-action-hover` **8,31:1** |
| `muted` | `#F3F4F6` | Khung ảnh thay thế, khung xương | `foreground-muted` trên `muted` 5,57:1 |

Quy tắc dùng: màu chính chiếm dưới ~10% diện tích; nền chủ yếu trắng và xám nhạt; **không** gradient nhiều màu, **không** tím hay xanh dương làm màu chủ đạo (xanh dương chỉ ở huy hiệu trạng thái, mục 6).

### Nút nguy hiểm so với nút chính

`destructive-action` `#B91C1C` và `action` `#D1361A` chênh độ sáng chỉ **1,31:1** (hover `#991B1B` so với `action`: 1,68:1), tức hai nút nhìn gần nhau nếu chỉ xét độ sáng. Phân biệt dựa vào **biểu tượng** (thùng rác mặc định, `confirmIcon` đổi được), **nhãn cụ thể** ("Từ chối nhà hàng này", không dùng "OK/Có") và sắc đỏ sẫm hơn. Hộp thoại nguy hiểm luôn có nút "Hủy" cạnh bên.

### Cách xử lý chữ trắng trên `#EE4D2D` (nút)

Chữ trắng trên `#EE4D2D` chỉ **3,66:1**, không đạt 4,5:1 cho chữ nhỏ. Đề xuất: **nền nút chính là `action` `#D1361A` (4,94:1)**, giữ `#EE4D2D` cho phần không phải chữ. Phương án đã loại: chữ tối `#1F2328` trên `#EE4D2D` (4,31:1, không đạt); chữ đen thuần `#000000` trên `#EE4D2D` (5,73:1, đạt về số nhưng nút cam sáng chữ đen nhìn nặng và lệch phong cách, sinh viên có thể chọn lại nếu muốn giữ đúng `#EE4D2D` cho nền nút); tăng cỡ chữ nút lên 24px (quá to cho nút điện thoại); giữ nguyên `#EE4D2D` và chấp nhận 3,66:1 (trái yêu cầu đọc rõ ở mục 5.5).

## 4. Kích thước điều khiển, khoảng cách, bo góc

| Mục | Giá trị |
|-----|---------|
| Nút | Cao **44px** (mặc định), **48px** (`lg`, nút chính dính đáy), **36px** (`sm`, chỉ ở khu chủ nhà hàng/quản trị trên máy tính, **không** dùng ở khu khách trên điện thoại). Đệm ngang 16px. Chữ nút 16px/24 trọng lượng 600. Vùng bấm tối thiểu 44×44px |
| Nút biểu tượng | 44×44px |
| Ô nhập | Cao **44px**, chữ 16px, viền 1px `border-input`, đệm ngang 12px, nhãn 14px trọng lượng 500 đặt trên ô, cách ô 8px |
| Khoảng cách | Thang 4px của Tailwind. Lề trang 16px (điện thoại) / 24px (máy tính). Đệm trong thẻ **12px**. Khoảng giữa các thẻ cùng loại **8px**. Giữa hai ô form 16px. Giữa các khối 24px. **Mọi thẻ cùng loại dùng cùng một cặp số** (mục 11.4) |
| Bo góc | Thẻ và hộp thoại **12px**; nút và ô nhập **8px**; huy hiệu **6px**; viên đếm ngược và chip **bo tròn hết cỡ** |
| Bóng | Thẻ: **không bóng**, chỉ viền mảnh. Hộp thoại: một bóng nhẹ `0 4px 16px rgb(0 0 0 / 0.08)`. Không bóng đậm, không phát sáng |
| Mật độ | Hàng quán/món trên điện thoại cao 96–120px (**ngoại lệ đã được sinh viên chấp nhận**: thẻ món có tên dài VÀ mô tả dài cao 126–146px, là trường hợp xấu nhất; thẻ thường vẫn 114–116px); ảnh vuông 80–96px; màn đầu danh sách thấy ≥2 thẻ quán đầy đủ ở 390px; tên tối đa 2 dòng rồi "…"; mô tả tối đa 2 dòng |
| Chiều rộng form xác thực | Một cột, tối đa **420px**, căn giữa |

## 5. Vùng an toàn, 100dvh và nút dính đáy

| Mục | Đề xuất |
|-----|---------|
| Khung nhìn | `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content">` |
| Chiều cao trang | Khung ngoài dùng `min-height: 100dvh` (Tailwind `min-h-dvh`), **không** dùng `100vh` (thanh địa chỉ trình duyệt điện thoại làm `100vh` lớn hơn vùng nhìn thấy) |
| Nút dính đáy | Lớp tiện ích dùng chung: `position: sticky; bottom: 0; padding-bottom: max(12px, env(safe-area-inset-bottom));` nền `surface`, viền trên `border`; nút `lg` 48px bên trong |
| Form xác thực | **Không** dính đáy: nút gửi nằm ngay dưới ô cuối để bàn phím ảo không che nút ở 390px |
| Kiểm tra | Playwright trên máy tính **không mô phỏng được** `env(safe-area-inset-*)`: kiểm bằng đọc mã; sinh viên thử trên điện thoại thật nếu muốn (xem plan.md) |

## 6. Bảng nhãn trạng thái (đủ mục 6 của file quy luật; trang dev hiện đủ 24 dòng)

Sáu **tông** dùng thống nhất; cùng một loại trạng thái luôn cùng một tông ở mọi trang. Cấu hình ở một chỗ (`src/lib/status.ts`).

| Tông | Nền / chữ (tương phản đã tính) |
|------|-------------------------------|
| `warning` (vàng cam) | `#FEF3C7` / `#8A4B08` (6,10:1) |
| `info-light` (xanh dương nhạt) | `#DBEAFE` / `#1E40AF` (7,15:1) |
| `info` (xanh dương) | `#1D4ED8` / `#FFFFFF` (6,70:1) |
| `success` (xanh lá) | `#DCFCE7` / `#166534` (6,49:1; chữ `#166534` trên trắng 7,13:1). Dùng cả cho `Alert` thành công |
| `neutral` (xám) | `#F3F4F6` / `#4B5563` (6,87:1) |
| `danger` (đỏ) | `#FEE4E2` / `#B42318` (5,45:1) |

| Nhóm | Giá trị CSDL | Nhãn | Tông |
|------|--------------|------|------|
| Đơn (`orders.status`) | `PENDING_PAYMENT` | Chờ thanh toán | warning |
| | `PENDING_CONFIRMATION` | Chờ quán xác nhận | warning |
| | `CONFIRMED` | Quán đã xác nhận | info-light |
| | `PREPARING` | Đang chuẩn bị | info-light |
| | `DELIVERING` | Đang giao | info |
| | `COMPLETED` | Hoàn tất | success |
| | `CANCELLED` | Đã hủy | neutral (**P6, đã duyệt**: tài liệu ghi "xám/đỏ"; chọn xám, đỏ dành cho lỗi) |
| Duyệt nhà hàng, món | `PENDING` | Chờ duyệt | warning |
| | `APPROVED` | Đã duyệt | success |
| | `REJECTED` | Bị từ chối | danger |
| | `REMOVED` | Đã bị gỡ | neutral |
| Đăng ký Flash Sale (`flash_sale_items.status`) | `PENDING` | Chờ duyệt | warning |
| | `APPROVED` | Được bán | success |
| | `REJECTED` | Bị từ chối | danger |
| | `REMOVED` | Đã gỡ khỏi phiên | neutral |
| Phiên Flash Sale (`flash_sale_sessions.status`) | `SCHEDULED` | Sắp diễn ra | info-light |
| | `ACTIVE` | Đang diễn ra | success |
| | `ENDED` | Đã kết thúc | neutral |
| | `CANCELLED` | Đã hủy | neutral |
| Thanh toán (`payments.status`) | `PENDING` | Chờ thanh toán | warning |
| | `PAID` | Đã thanh toán | success |
| | `FAILED` | Thất bại | danger |
| | `CANCELLED` | Đã hủy | neutral |
| | `REFUNDED` | Đã hoàn tiền | info-light |

Lý do hủy đơn (`orders.cancel_reason`) là chữ thường, không phải huy hiệu: `CUSTOMER_CANCELLED` "Bạn đã hủy đơn"; `RESTAURANT_REJECTED` "Quán đã từ chối đơn"; `PAYMENT_FAILED` "Thanh toán thất bại"; `PAYMENT_TIMEOUT` "Quá hạn thanh toán"; `CONFIRMATION_TIMEOUT` "Quán không xác nhận kịp". Trang dev hiện cả năm dòng này.

## 7. Đếm ngược (đủ trạng thái; mục D9 của research.md)

Hai kiểu: **viên tối** Flash Sale (`flash-surface`, chữ số trắng 24px/700 tabular) và **dòng chữ thường** (hạn thanh toán, hạn quán xác nhận; chữ `foreground`, số 700).

| Trạng thái | Điều kiện | Hiển thị |
|------------|-----------|----------|
| Chờ đồng bộ giờ máy chủ | Chưa có mốc giờ máy chủ | Khung xương, `--:--` mờ |
| Đang chạy | Còn >60 giây | `mm:ss` (hoặc `hh:mm:ss` khi ≥1 giờ) |
| Sắp hết | ≤60 giây | Chữ số đổi sang `#F59E0B` trên nền tối (hoặc `flash` trên nền sáng), kèm chữ "Sắp hết" (**không** dựa vào màu một mình) |
| Đã hết hạn | ≤0 | "Đã hết hạn" tĩnh, không chạy tiếp |
| Lỗi đồng bộ | Không lấy được giờ máy chủ | `--:--` kèm "Không tải được giờ", không rơi về giờ máy khách |

## 8. Chuyển động

| Mục | Quy định |
|-----|----------|
| Thời lượng | 150ms, `ease-out`, chỉ cho `color`, `background-color`, `opacity`, `transform` nhẹ (hộp thoại mờ dần và phóng 0,98→1) |
| Khung xương | Nhấp nháy độ mờ (pulse) 1,5 giây; **không** shimmer chạy ngang |
| Đếm ngược | Không hoạt ảnh |
| Cấm | Nảy, quay, parallax, hiệu ứng cuộn, gradient chuyển động |
| Giảm chuyển động | `@media (prefers-reduced-motion: reduce)` tắt mọi hoạt ảnh và chuyển tiếp (thời lượng ≈0), khung xương đứng yên |

## 9. Khác

| Mục | Đề xuất |
|-----|---------|
| Chế độ tối | **Không làm** (theo yêu cầu): bỏ khối `.dark`, đặt `color-scheme: light` |
| Biểu tượng | `lucide-react`; không emoji thay icon; khung ảnh thay thế: nền `#F3F4F6` + biểu tượng chén đĩa |
| Tên thương hiệu tạm (**P4, đã duyệt**) | `Giao Nhanh`, logo chữ (một hằng số `BRAND_NAME`); sinh viên cung cấp tên và logo thật thì đổi một chỗ |
| Trợ năng | Mọi nút, ô nhập thao tác bằng bàn phím và có nhãn; vòng focus luôn thấy (2px `ring`); thông báo lỗi dùng `role="alert"`, ô lỗi có `aria-invalid` và `aria-describedby` |

## 10. Tám thành phần cốt lõi và trạng thái trang dev phải hiện

| Thành phần | Trạng thái hiển thị |
|------------|---------------------|
| Nút (`Button`) | Chính, phụ (viền), liên kết/chữ, nguy hiểm (nền `destructive-action`, kèm biểu tượng thùng rác và nhãn cụ thể); bình thường, di chuột, focus, đang xử lý (xoay + chữ "Đang xử lý…"), khóa; ba cỡ |
| Ô nhập (`Input` + `Label` + `FormField`, `PasswordField`) | Trống, có chữ gợi ý, đã nhập, focus, lỗi (chữ lỗi dưới ô), khóa; mật khẩu hiện/ẩn |
| Giá (`PriceTag`) | Giá thường, giá giảm (sale + gốc gạch ngang + phần trăm giảm), cỡ nhỏ và lớn, giá bội số 1.000₫ định dạng `45.000₫` |
| Huy hiệu trạng thái (`StatusBadge`) | Đủ **24** nhãn ở mục 6 và 5 lý do hủy |
| Thẻ món (`DishCard`) | Thường; tên rất dài (cắt 2 dòng); đang giảm giá; hết món (**không làm mờ cả thẻ**: chữ giữ màu thường, chữ phụ 6,13:1; chỉ ảnh chuyển xám `grayscale`; nhãn "Hết món" rõ; thẻ khóa tương tác); mô tả dài |
| Thẻ quán (`RestaurantCard`) | Thường; tạm ngưng (không làm mờ cả thẻ: chỉ ảnh chuyển xám, nhãn "Quán đang nghỉ" rõ, chữ giữ màu thường); chưa có đánh giá; 1 và 2 loại hình; phí giao 0₫; tên rất dài |
| Hộp thoại xác nhận (`ConfirmDialog`) | Hành động nguy hiểm dùng nút `destructive` có biểu tượng; không lý do; có ô lý do bắt buộc (nút khóa tới khi nhập); đang gửi; lỗi từ máy chủ |
| Đếm ngược (`CountdownTimer`) | Mục 7: 5 trạng thái × 2 kiểu |

Thành phần hỗ trợ (cần cho 4 trạng thái của trang): `Alert` (báo lỗi/thông báo), `Skeleton`/`PageSkeleton`, `ErrorState` (lỗi + "Thử lại"), `ImageWithFallback`. `EmptyState`, `DataTable`, `QuantityStepper` **chưa** làm (tính năng này không dùng).
