# Ghi chú giai đoạn A (nền móng giao diện)

Ngày làm: 2026-11-18. Nhánh `003-giao-dien-xac-thuc`. Các nhận xét dưới đây dựa trên việc **đã mở xem từng ảnh** trong thư mục này (chụp bằng Playwright từ `npm run dev`). Tôi không kết luận giao diện "đẹp" hay "đúng thiết kế": đó là việc của sinh viên sau khi xem ảnh; phần "Điểm còn nghi ngờ" liệt kê những gì tôi chưa chắc.

Cách tự mở xem: `cd frontend; npm install; npm run dev`, rồi mở `http://localhost:5173/dev/thanh-phan` (dùng `localhost`, không dùng `127.0.0.1`). Bấm các nút ở mục "Hộp thoại xác nhận" để mở từng hộp thoại; nút "Chạy lại đếm ngược" để đếm lại từ đầu.

## 0. Chỉnh sửa sau khi sinh viên xem ảnh (cùng ngày 2026-11-18)

Sinh viên đã xem ảnh giai đoạn A và yêu cầu bốn chỉnh sửa; T032 **vẫn chưa đóng**, chưa làm gì từ T033.

1. **Thông báo thành công** dùng tông `success` xanh lá nhạt đã có (`tone-success`), không dùng `action-tint`. Lỗi giữ đỏ nhạt, thông tin giữ xanh dương nhạt. Chữ/nền mới `#166534` / `#dcfce7` đạt **6,49:1** (chữ trên `surface` 7,13:1). Ảnh: `thong-bao-390.png`, `thong-bao-1280.png`: ba khối thông tin (xanh dương), thành công (xanh lá), lỗi (đỏ) nay khác màu rõ.
2. **Thẻ món hết món và thẻ quán đang nghỉ**: bỏ làm mờ cả thẻ (độ mờ 1, đã đo bằng `getComputedStyle`). Chữ giữ màu thường: tên **15,80:1**, chữ phụ **6,13:1** (trước đây khi mờ 60%: tên 4,24:1, chữ phụ 2,59:1). Ảnh chuyển xám bằng `grayscale` (đã đo: `filter: grayscale(1)` chỉ có ở thẻ hết món và thẻ quán nghỉ). Nhãn "Hết món" thay giá, nhãn "Quán đang nghỉ" cạnh phí giao, cùng tông `neutral` **6,87:1**; thẻ vẫn khóa tương tác (`pointer-events: none`, `aria-disabled`). **Lưu ý**: dữ liệu mẫu chưa có ảnh thật nên khung ảnh thay thế vốn đã xám; trong ảnh chụp hiệu ứng "ảnh chuyển xám" **không thấy được**, thẻ chỉ khác nhau ở nhãn. Hiệu ứng sẽ thấy khi có ảnh màu thật.
3. **Ngoại lệ đã được sinh viên chấp nhận**: thẻ món có **tên và mô tả đều dài** cao 126–146px, vượt khung 96–120px của mục 11.4. Đây là ngoại lệ cho trường hợp xấu nhất; thẻ thường (114–116px) vẫn đạt khung.
4. **Nút nguy hiểm** (`destructive`): nền đỏ sẫm `#b91c1c`, chữ trắng **6,47:1**, kèm biểu tượng thùng rác (`lucide-react` `Trash2`) và nhãn cụ thể. Khai báo thành hai token ở `theme.css`, theo quy ước của `action`/`action-hover`: `destructive-action` (`#b91c1c`) và `destructive-action-hover` (`#991b1b`, trắng trên đó **8,31:1**). **Giá trị di chuột `#991b1b` là tôi chọn** (đậm hơn một bậc), sinh viên chỉnh nếu muốn. Nút chính cam `#d1361a` giữ nguyên. Token `destructive` cũ (`#b42318`) giữ cho chữ và viền lỗi. `ConfirmDialog` khi `destructive` tự thêm biểu tượng thùng rác (có thể thay bằng `confirmIcon`); các nhãn ở trang dev đổi thành "Gỡ món khỏi thực đơn", "Từ chối nhà hàng này", "Khóa tài khoản", "Hủy phiên Flash Sale". Trang dev mục Nút có thêm khối "Nguy hiểm" đủ trạng thái (bình thường, di chuột, focus, đang xử lý, khóa; ba cỡ). Ảnh: `nut-nguy-hiem-390.png`, `nut-nguy-hiem-1280.png`, `hop-thoai-390.png`, `hop-thoai-1280.png`, `hop-thoai-loi-390.png`, `hop-thoai-dang-gui-390.png`.
   **Điểm cần sinh viên biết**: độ sáng của `#b91c1c` và `#d1361a` chỉ chênh **1,31:1** (đỏ cũ `#b42318` so với cam là 1,33:1), nên về độ sáng hai màu gần như không tách. Sự khác biệt chủ yếu đến từ sắc đỏ sẫm hơn, **biểu tượng thùng rác và nhãn cụ thể**, và trạng thái di chuột `#991b1b` (1,68:1 so với cam). Trong ảnh `hop-thoai-390.png`, nút "Từ chối nhà hàng này" đỏ sẫm với biểu tượng, nút chính ở các ảnh khác là cam; mắt thường phân biệt được nhưng không mạnh.

Kiểm lại sau chỉnh sửa: `npm run lint` đạt (không cảnh báo), `npx tsc -b` đạt, `npm run build` đạt (JS 314,17 kB), quét T027 (22 tệp, 0 vi phạm, đối chứng `theme.css` 34 kết quả hex, 12 tệp ngoài `components`/`dev`/`styles` 0 vi phạm), quét T028 (27 tệp trong `dist/`, đối chứng `Giao Nhanh` 2 kết quả, `thanh-phan`/`DevComponentsPage` 0, 14 tên mẫu 0, thêm 10 cụm đặc trưng gồm "Xóa món này", "Từ chối nhà hàng này" 0). Console trình duyệt 0 lỗi.

## 1. Kết quả kiểm chất lượng (T026)

| Lệnh (chạy ở `frontend/`) | Kết quả |
|---|---|
| `npm run lint` (oxlint) | Đạt: không cảnh báo, không lỗi (exit 0) |
| `npx tsc -b` | Đạt (exit 0) |
| `npm run build` | Đạt (`tsc -b && vite build`): `dist/` 27 tệp, JS 314,17 kB (gzip 99,14 kB), CSS 34,8 kB |
| `npm run dev`, mở `/dev/thanh-phan` | Console của trình duyệt: **0 lỗi, 0 cảnh báo** (sau khi sửa lỗi favicon và cảnh báo `HydrateFallback`, xem mục 5) |
| `npx vitest run` | `No test files found` (exit 1): giai đoạn A không có test (test logic bắt đầu từ giai đoạn B, T035 trở đi). Không sửa gì |

## 2. Kiểm mã màu tùy ý (T027)

Lệnh: `Get-ChildItem $dirs -Recurse -File | Select-String …` với `$dirs` là các thư mục **đang tồn tại** trong `frontend\src\components`, `dev`, `layouts`, `features` (hiện chỉ có `components` và `dev`; `layouts`, `features` chưa tạo nên không quét và không báo lỗi đường dẫn). Quét **22 tệp**.

| Mẫu quét | Kết quả |
|---|---|
| Giá trị màu `#` + 3/4/6/8 ký tự thập lục phân (loại trừ `href="#…"`) | 0 |
| `rgb(`, `hsl(`, `oklch(`, `oklab(`, `lab(`, `lch(`, `color-mix(` | 0 |
| `[#…]` (màu tùy ý trong lớp Tailwind) | 0 |
| `.dark`, `dark:` | 0 |
| `gradient` | 0 |
| **Đối chứng**: cùng mẫu hex quét `src\styles\theme.css` | **34 kết quả** (quét đúng, nơi duy nhất chứa màu; lần đầu 32, nay thêm 2 token nút nguy hiểm) |

Quét thêm 12 tệp còn lại ngoài `styles/` (`lib/`, `mocks/`, `app/`, `test/`, `main.tsx`): 0 hex, 0 `rgb(/hsl(/oklch(`. Kiểm thêm: không có lớp màu ngoài token (`bg-white`, `text-gray-500`…; theme đã xóa bảng màu mặc định bằng `--color-*: initial` nên lớp ngoài token sẽ không sinh ra gì). Bóng chỉ có `shadow-dialog`.

## 3. Kiểm build không lộ trang dev (T028)

Chạy `npm run build` rồi quét **mọi tệp** trong `frontend\dist` (27 tệp) bằng `Get-ChildItem frontend\dist -Recurse -File | Select-String …` (không dùng `Select-String -Recurse`):

| Phép quét | Kết quả mong đợi | Kết quả |
|---|---|---|
| (1) Đối chứng `Giao Nhanh` | Phải có | **2 kết quả** (`index.html`, bản JS chính): lệnh quét đúng |
| (2) `thanh-phan`, `DevComponentsPage` | Không có | **0** |
| (3) 14 tên quán và món mẫu (đọc từ `mocks/restaurants.ts`, `mocks/dishes.ts`) | Không có | **0** (tổng 0 kết quả) |
| Thêm: `Nước dùng hầm xương`, `Trà đen ủ lạnh`, `Pate gan`, `Đậu xanh, đậu đỏ`, `Phí giao`, `Hết món`, `Quán đang nghỉ`, `Sắp diễn ra` | Không có | **0** mỗi cụm |

`npm run preview` (cổng 4173), mở `/dev/thanh-phan`: hiện trang mặc định của React Router "Unexpected Application Error! 404 Not Found", không có trang dev (ảnh `ban-build-dev-404-390.png`); console 0 lỗi.

## 4. Tương phản (T029)

Công thức độ sáng tương đối WCAG 2.x, đọc giá trị trực tiếp từ `src/styles/theme.css`. 33 cặp đang dùng trong thành phần: **33/33 đạt ở lần đầu; xem cập nhật cuối mục sau chỉnh sửa**.

| Cặp (chữ / nền) | Giá trị | Tỷ lệ | Ngưỡng |
|---|---|---|---|
| Nút chính: trắng / `action` | `#ffffff` / `#d1361a` | 4,94:1 | ≥4,5 |
| Nút chính khi di chuột: trắng / `action-hover` | `#ffffff` / `#b82e15` | 6,11:1 | ≥4,5 |
| Nút nguy hiểm: trắng / `destructive` | `#ffffff` / `#b42318` | 6,57:1 | ≥4,5 |
| Chữ chính / `surface` | `#1f2328` / `#ffffff` | 15,80:1 | ≥4,5 |
| Chữ chính / `background` | `#1f2328` / `#f9fafb` | 15,12:1 | ≥4,5 |
| Chữ phụ / `surface` | `#5b6270` / `#ffffff` | 6,13:1 | ≥4,5 |
| Chữ phụ / `background` | `#5b6270` / `#f9fafb` | 5,87:1 | ≥4,5 |
| Chữ phụ / `muted` (ô khóa, khung ảnh) | `#5b6270` / `#f3f4f6` | 5,57:1 | ≥4,5 |
| Gợi ý trong ô / `surface` | `#6b7280` / `#ffffff` | 4,83:1 | ≥4,5 |
| Chữ liên kết `action` / `background` | `#d1361a` / `#f9fafb` | 4,72:1 | ≥4,5 |
| `action-hover` / `action-tint` | `#b82e15` / `#fef1ed` | 5,53:1 | ≥4,5 |
| Giá sale `flash` / `surface` | `#b1180f` / `#ffffff` | 6,98:1 | ≥4,5 |
| Phần trăm giảm `flash` / `tone-danger` | `#b1180f` / `#fee4e2` | 5,79:1 | ≥4,5 |
| Chữ lỗi / `surface` | `#b42318` / `#ffffff` | 6,57:1 | ≥4,5 |
| Chữ lỗi / `background` | `#b42318` / `#f9fafb` | 6,29:1 | ≥4,5 |
| Thông báo lỗi: `destructive` / `tone-danger` | `#b42318` / `#fee4e2` | 5,45:1 | ≥4,5 |
| Thông báo thành công (đã đổi sang tông `success`): chữ / nền | `#166534` / `#dcfce7` | 6,49:1 | ≥4,5 |
| Thông báo thành công: chữ / `surface` | `#166534` / `#ffffff` | 7,13:1 | ≥4,5 |
| Nút nguy hiểm mới: trắng / `destructive-action` | `#ffffff` / `#b91c1c` | 6,47:1 | ≥4,5 |
| Nút nguy hiểm khi di chuột: trắng / `destructive-action-hover` | `#ffffff` / `#991b1b` | 8,31:1 | ≥4,5 |
| Thẻ hết món / quán nghỉ (không còn mờ): tên / `surface` | `#1f2328` / `#ffffff` | 15,80:1 | ≥4,5 |
| Thẻ hết món / quán nghỉ (không còn mờ): chữ phụ / `surface` | `#5b6270` / `#ffffff` | 6,13:1 | ≥4,5 |
| Nhãn "Hết món", "Quán đang nghỉ" (tông `neutral`) | `#4b5563` / `#f3f4f6` | 6,87:1 | ≥4,5 |
| Thông báo thông tin: `#1e40af` / `#dbeafe` | | 7,15:1 | ≥4,5 |
| Đếm ngược: trắng / `flash-surface` | `#ffffff` / `#1f1a17` | 17,24:1 | ≥4,5 |
| Đếm ngược: chữ phụ / `flash-surface` | `#ffd9cf` / `#1f1a17` | 13,20:1 | ≥4,5 |
| Đếm ngược sắp hết: `flash-warn` / `flash-surface` | `#f59e0b` / `#1f1a17` | 8,03:1 | ≥4,5 |
| Huy hiệu `warning` | `#8a4b08` / `#fef3c7` | 6,10:1 | ≥4,5 |
| Huy hiệu `info-light` | `#1e40af` / `#dbeafe` | 7,15:1 | ≥4,5 |
| Huy hiệu `info` | `#ffffff` / `#1d4ed8` | 6,70:1 | ≥4,5 |
| Huy hiệu `success` | `#166534` / `#dcfce7` | 6,49:1 | ≥4,5 |
| Huy hiệu `neutral` | `#4b5563` / `#f3f4f6` | 6,87:1 | ≥4,5 |
| Huy hiệu `danger` | `#b42318` / `#fee4e2` | 5,45:1 | ≥4,5 |
| Viền ô nhập / `surface` | `#868c98` / `#ffffff` | 3,38:1 | ≥3 |
| Viền ô nhập / `background` | `#868c98` / `#f9fafb` | 3,23:1 | ≥3 |
| Vòng focus `ring` / `surface` | `#ee4d2d` / `#ffffff` | 3,66:1 | ≥3 |
| Vòng focus `ring` / `background` | `#ee4d2d` / `#f9fafb` | 3,50:1 | ≥3 |
| Biểu tượng khung ảnh / `muted` | `#5b6270` / `#f3f4f6` | 5,57:1 | ≥3 |
| Sao đánh giá `brand` / `surface` (trang trí) | `#ee4d2d` / `#ffffff` | 3,66:1 | ≥3 |

Sau chỉnh sửa đã chạy lại bằng công thức WCAG đọc từ `theme.css` cho 12 cặp bị đổi hoặc mới (thông báo thành công, nút nguy hiểm và hover, thẻ không mờ, nhãn neutral, thông báo lỗi và thông tin giữ nguyên, biểu tượng khung ảnh, vòng focus): **12/12 đạt**; các cặp còn lại của bảng không đổi. Việc làm mờ 60% thẻ hết món / quán nghỉ (tên 4,24:1, chữ phụ 2,59:1) đã bỏ.

## 5. Danh sách ảnh (T030)

Tất cả chụp từ `npm run dev` bằng Playwright: 390×844 và 1280×800. Lưu ý đo đạc: ở cửa sổ "390px" thanh cuộn của Chromium máy tính chiếm 15px nên bố cục thực chạy ở **375px**; ở "1280px" là 1265px. Điện thoại thật dùng thanh cuộn phủ nên rộng đủ 390px.

| Khu vực | 390px | 1280px |
|---|---|---|
| Toàn trang | `trang-dev-390.png` (cao 10.857px) | `trang-dev-1280.png` (cao 6.466px) |
| Đầu trang | `dau-trang-390.png` | (nằm trong toàn trang) |
| Nút | `nut-390.png` | `nut-1280.png` |
| Nút nguy hiểm (đủ trạng thái, 3 cỡ) | `nut-nguy-hiem-390.png` | `nut-nguy-hiem-1280.png` |
| Ô nhập, ô mật khẩu | `o-nhap-390.png` | `o-nhap-1280.png` |
| Giá | `gia-390.png` | `gia-1280.png` |
| 24 nhãn trạng thái | `nhan-trang-thai-390.png` | `nhan-trang-thai-1280.png` |
| Thẻ món | `the-mon-390.png` | `the-mon-1280.png` |
| Thẻ quán | `the-quan-390.png` | `the-quan-1280.png` |
| Hộp thoại (có lý do bắt buộc) | `hop-thoai-390.png` | `hop-thoai-1280.png` |
| Hộp thoại (có lỗi từ máy chủ) | `hop-thoai-loi-390.png` | |
| Hộp thoại (đang gửi) | `hop-thoai-dang-gui-390.png` | |
| Đếm ngược | `dem-nguoc-390.png` | `dem-nguoc-1280.png` |
| Thông báo, khung xương, lỗi trạng thái | `thong-bao-390.png` | `thong-bao-1280.png` |
| Nút dính đáy | `nut-dinh-day-390.png` | `nut-dinh-day-1280.png` |
| Bản build: `/dev/thanh-phan` không có trang | `ban-build-dev-404-390.png` | |

Hộp thoại "không lý do" **chưa chụp** (hộp thoại là lớp phủ nên mỗi lần chỉ chụp được một); sinh viên bấm nút tương ứng trên trang dev để xem. Ảnh không có ảnh món thật: dùng khung ảnh trung tính theo kế hoạch.

## 6. Nhận xét sau khi xem ảnh: điểm chưa ưng đã tự tìm và đã sửa

1. **Nút ở 1280px bị kéo giãn** bằng cả ô lưới (mỗi nút rộng hơn 500px) trong ảnh `nut-1280.png` lần 1. Nguyên nhân: mẫu trang dev đặt nút trong khung cột kéo giãn. Sửa: căn `items-start` cho từng mẫu, 5 trạng thái xếp một hàng ở ≥640px.
2. **Thẻ quán ngắt dòng lộn xộn ở 390px**: điểm sao, phí giao và chữ "Chưa có đánh giá" rơi sang dòng khác nhau nên chiều cao thẻ lệch (116 đến 135px). Sửa: điểm sao (hoặc "Chưa có đánh giá") một dòng, phí giao (kèm nhãn "Quán đang nghỉ") một dòng; thẻ tên một dòng cao **116px**.
3. **Thẻ món cao hơn khung 96–120px**: lần đầu 118–128px (tên một dòng), tên hai dòng 142–146px. Sau khi giảm cao dòng giá và khoảng cách: thẻ thường **114px**, thẻ mô tả hai dòng **122–126px**, thẻ tên và mô tả đều dài **146px** (xem nghi ngờ c).
4. **Danh sách 24 nhãn ở 1280px**: mã giá trị trôi sang mép phải, cách huy hiệu hơn 900px, mắt khó nối nhãn với mã. Sửa: chia 2 cột (≥768px) và 3 cột (≥1280px).
5. **Đếm ngược "Đã hết hạn"** hiện "Kết thúc sau Đã hết hạn" (vô nghĩa). Sửa: ẩn nhãn "Kết thúc sau"/"Hạn thanh toán còn" khi đã hết hạn.
6. **Viên đếm ngược tối kéo giãn hết chiều ngang khung** ở 390px. Sửa: `w-fit`.
7. **Thông báo thành công (nền `action-tint`) và thông báo lỗi** (nền đỏ nhạt) trông gần như cùng một màu. Đã thêm biểu tượng khác nhau (dấu tích / dấu chấm than); sau khi sinh viên xem ảnh, thông báo thành công đã chuyển sang tông `success` xanh lá nhạt (xem mục 0).
8. **Console có lỗi 404 `favicon.ico`** và cảnh báo React Router `No HydrateFallback`. Sửa: biểu tượng rỗng `data:,` trong `index.html` và `HydrateFallback` cho đường dev.
9. **Font**: các tệp lẻ `latin-400.css`, `vietnamese-400.css` của gói `@fontsource/be-vietnam-pro` **không có `unicode-range`**, nạp chung thì hai tập chồng lấn lên nhau (cả hai khai báo `U+0-10FFFF`). Sửa: dùng `400.css`, `500.css`, `600.css`, `700.css` (có `unicode-range` theo từng tập). Hệ quả: có thêm tập `latin-ext` trong `dist/` (12 tệp `woff2`), trình duyệt chỉ tải tập khi trang dùng ký tự thuộc tập đó. Đã xác nhận 12 mặt chữ đăng ký đúng khoảng ký tự.
10. **Bản build trắng trang** khi mảng route rỗng (React Router: "You must provide a non-empty routes array to createRouter"). Phát hiện ở bước T028 (mở `npm run preview`). Sửa: thêm route tạm `/` (`StageAPlaceholder`); xem mục 7.

## 7. Khác với kế hoạch và quyết định cần sinh viên biết

- **Route tạm `/`** (`frontend/src/app/StageAPlaceholder.tsx`): T025 ghi "chưa có đường nào khác ở giai đoạn A", nhưng mảng route rỗng làm bản build trắng trang. Route tạm chỉ hiện tên "Giao Nhanh" và một dòng "Đang dựng giao diện"; giai đoạn B thay bằng router thật (T048, T058). Đường `/dev/thanh-phan` ở bản build vẫn ra 404 mặc định.
- **Font**: nạp `400.css` … `700.css` (3 tập, có `latin-ext`) thay vì 8 tệp `latin-*` và `vietnamese-*` lẻ như `design-tokens.md` mục 1 (lý do ở mục 6, điểm 9). `design-tokens.md` chưa đồng bộ vì chờ T033.
- **Token thêm so với `design-tokens.md`** (đều trong `theme.css`): `on-action` (chữ trắng trên nút), `on-flash-surface`, `flash-surface-muted` (`#ffd9cf`), `flash-warn` (`#f59e0b`), `muted` (`#f3f4f6`, khung ảnh và khung xương), `overlay` (lớp phủ sau hộp thoại), và sau chỉnh sửa của sinh viên `destructive-action` (`#b91c1c`) và `destructive-action-hover` (`#991b1b`). Các token trước đó lấy từ bảng đã duyệt; `#b91c1c` do sinh viên chỉ định, `#991b1b` do tôi chọn. `design-tokens.md` chưa đồng bộ (chờ T033).
- **Theme xóa bảng màu, cỡ chữ, bóng mặc định của Tailwind** (`--color-*: initial`, `--text-*: initial`, `--shadow-*: initial`) để buộc chỉ dùng token. Hệ quả: lớp như `bg-white`, `shadow-md` sẽ không có tác dụng.
- **`Button`**: có 5 biến thể (`default`, `outline`, `ghost`, `destructive`, `link`) và 4 cỡ (`default` 44, `lg` 48, `sm` 36, `icon` 44×44); thêm `ghost` (cho nút hiện/ẩn mật khẩu). **`Badge`** đổi tham số `variant` thành `tone` (sáu tông trạng thái). **`Alert`** có 3 biến thể (thông tin xanh dương, thành công xanh lá, lỗi đỏ). **`ConfirmDialog`** có thêm tham số `confirmIcon`; khi `destructive` bật thì mặc định hiện biểu tượng thùng rác. Đã bỏ mọi lớp `dark:` của shadcn.
- **`npm audit`** sau khi chuyển `shadcn` sang `devDependencies`: 14 lỗ hổng (12 cao, 2 vừa), ở bản chạy (`--omit=dev`) còn 4 mức cao (công cụ build của Vite). Nhiều hơn con số 6 của lần cài thử vì có thêm `vitest`. Chi tiết đã ghi ở `docs/phien-ban-cong-nghe.md` mục 6. Không chạy `npm audit fix --force`.
- Gói `tailwind-merge` không có (gói `cn` 0.5.2 thay `clsx` + `tailwind-merge`); đã ghi ở `docs/phien-ban-cong-nghe.md`.
- **Chưa sửa** `docs/frontend-quy-luat-giao-dien.md` (chờ T105) và **chưa đồng bộ** `contracts/design-tokens.md` (chờ T033, sau khi sinh viên duyệt).

## 8. Điểm còn nghi ngờ (cần sinh viên xem hoặc quyết định)

a. ~~Thông báo thành công gần giống lỗi~~: **đã giải quyết** theo quyết định của sinh viên (tông `success`, xem mục 0).
b. ~~Thẻ mờ 60% khó đọc~~: **đã giải quyết** (bỏ làm mờ, chữ thường 6,13:1 trở lên). Còn lại: hiệu ứng ảnh xám chưa thấy được vì chưa có ảnh thật (xem mục 0).
c. **Tên và mô tả đều dài làm thẻ cao 126–146px**, vượt khung 96–120px của mục 11.4: **sinh viên đã chấp nhận như ngoại lệ trường hợp xấu nhất**; thẻ thường 114–116px vẫn đạt.
d. **Chiều rộng thực ở "390px" là 375px** vì thanh cuộn máy tính. Cần xem thêm trên điện thoại thật nếu muốn chắc.
e. **Vùng an toàn (safe-area) không mô phỏng được** trên Chromium máy tính: lớp `sticky-bottom-bar` đặt `padding-bottom: max(12px, env(safe-area-inset-bottom))`; đo ở máy tính chỉ thấy 12px. Cần thử trên iPhone thật nếu muốn kiểm.
f. **`ErrorState`** căn khối ở giữa nhưng chữ canh trái nên ở khung rộng trông lệch (xem `thong-bao-1280.png`); trong trang thật sẽ nằm trong khung trang nên có thể không thành vấn đề.
g. **Trang dev rất dài** (10.857px ở 390px) vì 5 biến thể nút × 8 trạng thái. Chấp nhận được cho trang dev; sinh viên cho biết nếu muốn gọn hơn.
h. Ký hiệu `₫` của Be Vietnam Pro có nét gạch ngang dài, nhìn hơi nặng cạnh số; chưa biết sinh viên có thích không (xem `gia-390.png`).
i. Chưa có ảnh món/quán thật; khung ảnh trung tính (biểu tượng chén đĩa) lặp lại ở mọi thẻ nên danh sách trông đơn điệu.
j. Màu và cỡ chữ là **bản dựng đầu** (P2); sinh viên chỉnh sau khi xem ảnh, chỉ ở `frontend/src/styles/theme.css`.
k. **Nút nguy hiểm đỏ sẫm (`#b91c1c`) và nút chính cam (`#d1361a`) chênh độ sáng chỉ 1,31:1** (xem mục 0, điểm 4); sự tách biệt dựa vào biểu tượng, nhãn cụ thể và trạng thái di chuột. Sinh viên xem ảnh `hop-thoai-390.png` rồi cho biết có đủ rõ không.

## 9. Bộ dữ liệu mẫu để sinh viên duyệt (T031)

Đối chiếu với `design-tokens.md` mục 10: nút (5 biến thể × bình thường/di chuột/focus/đang xử lý/khóa × 3 cỡ): đủ. Ô nhập và ô mật khẩu (trống, gợi ý, đã nhập, focus, lỗi, khóa, hiện/ẩn): đủ. Giá (thường, giảm giá, hai cỡ): đủ. **24 nhãn + 5 lý do hủy**: đủ (7 + 4 + 4 + 4 + 5). Thẻ món 8 mẫu (thường, tên dài, giảm giá, hết món, mô tả dài). Thẻ quán 6 mẫu (thường, tên rất dài, 1 và 2 loại hình, phí 0₫ và 25.000₫, quán tạm ngưng, chưa có đánh giá). Hộp thoại 4 kiểu (có ở trang dev; chụp 2 trong số đó). Đếm ngược **5 trạng thái × 2 kiểu** (thêm một mẫu hh:mm:ss). Khung xương, lỗi trạng thái, thông báo, nút dính đáy: đủ.

Dữ liệu mẫu: `frontend/src/mocks/restaurants.ts` (6 quán) và `dishes.ts` (8 món); tên tự đặt, không thương hiệu thật; giá bội số của 1.000₫ trong 22.000₫–129.000₫ (giá gốc mẫu cao nhất 169.000₫).
