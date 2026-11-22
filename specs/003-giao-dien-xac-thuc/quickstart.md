# Quickstart: chạy và kiểm chứng Giao diện xác thực

Hướng dẫn chạy và kiểm tra từng user story. Chi tiết thiết kế ở [plan.md](plan.md), [data-model.md](data-model.md), [contracts/](contracts/). **Các lệnh bên dưới là kế hoạch**: `frontend/` chưa tồn tại ở bước plan; lệnh được kiểm lại khi làm xong mỗi giai đoạn.

## 1. Điều kiện

- Node.js ≥ 22.22 (máy dev: 24.19.0) và npm (11.17.0).
- Backend của tính năng 002 đang chạy theo `specs/002-tai-khoan/quickstart.md` mục 1 và 2: `docker compose up -d --build` (PostgreSQL, Redis, Eureka), rồi chạy `identity-service` (cổng 8082) và `api-gateway` (cổng 8080) từ IDE hoặc `mvnw` (VM option `-Duser.timezone=UTC`). Kiểm: `http://localhost:8761` thấy `IDENTITY-SERVICE` và `API-GATEWAY`.
- Gateway cho phép nguồn `http://localhost:5173` (mặc định `CORS_ALLOWED_ORIGINS`). **Mở frontend bằng `http://localhost:5173`**, không dùng `127.0.0.1` (khác nguồn → bị CORS chặn).
- Tài khoản quản trị có sẵn: `admin@giaodoan.local` / `Admin@123` (V2 của identity-service; mật khẩu mặc định, chỉ dùng ở dev).

## 2. Chạy frontend (sau khi dựng)

```powershell
cd frontend
npm install
Copy-Item .env.example .env.local      # VITE_API_BASE_URL=http://localhost:8080
npm run dev                            # http://localhost:5173 (strictPort: cổng bận thì báo lỗi, không tự đổi cổng)
npm test                               # kiểm thử logic (Vitest, P1 phương án A)
npm run build                          # bản phát hành; trang dev phải biến mất (mục 7)
```

## 3. Giai đoạn A: kiểm trang dev và dừng chờ duyệt

1. Mở `http://localhost:5173/dev/thanh-phan`.
2. Đối chiếu từng thành phần ở từng trạng thái với `contracts/design-tokens.md` mục 10: nút, ô nhập, giá, **24 nhãn trạng thái + 5 lý do hủy**, thẻ món, thẻ quán, hộp thoại xác nhận, đếm ngược (5 trạng thái × 2 kiểu).
3. Chụp ảnh (xem mục 6). **DỪNG, đưa sinh viên duyệt trước khi dựng trang xác thực.**

## 4. Kịch bản theo user story (giai đoạn B)

Mọi kịch bản kiểm ở **390px và 1280px**.

### US1: nền móng

| Bước | Mong đợi |
|------|----------|
| Mở `/dev/thanh-phan` ở bản dev | Thấy đủ thành phần, dữ liệu mẫu có nghĩa, không "Món 1" / "Lorem ipsum" |
| `npm run build` rồi `npm run preview`, mở `/dev/thanh-phan` | Trang "không tìm thấy"; tìm trong `dist/` không có chuỗi `thanh-phan` hay tên quán mẫu |
| Tìm mã màu thập lục phân trong `src/components` và `src/features` | Không có (chỉ ở `src/styles/theme.css`) |

### US3: đăng ký khách hàng

| Bước | Mong đợi |
|------|----------|
| `/dang-ky`, nhập hợp lệ, "Đăng ký" | Chuyển sang `/dang-nhap`, thông báo "Tạo tài khoản thành công, mời bạn đăng nhập", email điền sẵn, con trỏ ở ô mật khẩu; **không** đăng nhập thay; URL không chứa email |
| Tải lại `/dang-nhap` ngay sau đó | Thông báo và email điền sẵn mất |
| Email đã dùng; số điện thoại đã dùng; cả hai | Lỗi dưới ô `email` và/hoặc `phone`; mọi ô giữ nguyên, **chỉ mật khẩu bị xóa** |
| Họ tên trống/ >100 ký tự; email sai; điện thoại 9 chữ số; mật khẩu yếu hoặc có dấu cách/chữ có dấu | Lỗi dưới đúng ô, không gửi yêu cầu; mật khẩu nêu đủ quy tắc |
| Số điện thoại `0901 234 567` và `0901.234.567` | Chấp nhận như `0901234567` |
| Bấm "Đăng ký" hai lần liên tiếp | Nút khóa, chỉ một tài khoản (kiểm trong tab Network: một yêu cầu `register/customer`) |
| Chỉ dùng bàn phím: Tab qua họ tên → email → số điện thoại → mật khẩu → nút hiện/ẩn → "Đăng ký"; Enter gửi; Space bật/tắt hiện mật khẩu | Thứ tự Tab hợp lý; vòng focus luôn thấy; lỗi theo ô được đọc/đưa focus tới ô lỗi đầu tiên sau khi gửi |
| Kiểm StrictMode (dev): đăng ký rồi xem `/dang-nhap` | Thông báo thành công và email điền sẵn hiện **đúng một lần**; tải lại thì mất |

### US4: đăng ký đối tác

| Bước | Mong đợi |
|------|----------|
| `/dang-ky-doi-tac`, nhập hợp lệ | Chuyển `/dang-nhap` như trên; trang nói rõ chỉ là bước tài khoản; không có ô hồ sơ quán |
| Đăng nhập tài khoản đó | Vào `/nha-hang/ho-so` |

### US2: đăng nhập

| Bước | Mong đợi |
|------|----------|
| Khách hàng đăng nhập | `/`, thấy tên |
| Đối tác đăng nhập | `/nha-hang/ho-so` |
| `admin@giaodoan.local` / `Admin@123` | `/quan-tri/tong-quan` |
| Sai mật khẩu; email không tồn tại | **Cùng một** thông báo "Email hoặc mật khẩu không đúng"; ô mật khẩu xóa, con trỏ ở đó; ô email giữ nguyên |
| Tài khoản khóa: `update users set status='LOCKED', locked_at=now() where email='…'` (xem 002 quickstart mục US2) rồi đăng nhập đúng | "Tài khoản đã bị khóa"; trả lại `ACTIVE` sau khi thử |
| Email trống/sai định dạng, mật khẩu trống | Lỗi dưới ô, không gửi yêu cầu |
| Đã đăng nhập, mở `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` | Chuyển khu mặc định |
| Chỉ dùng bàn phím: Tab qua email → mật khẩu → nút hiện/ẩn → "Đăng nhập" → liên kết; Enter gửi form; Space bật/tắt hiện mật khẩu | Thứ tự Tab hợp lý; vòng focus 2px luôn thấy ở mọi phần tử; mọi thao tác làm được không cần chuột |
| Mở `/nha-hang/ho-so` và `/quan-tri/tong-quan` khi chưa đăng nhập | Chuyển `/dang-nhap`; không có lỗi `TypeError` ở console, không trắng trang |
| Mở `/nha-hang/ho-so` khi chưa đăng nhập, đăng nhập | Quay lại đúng `/nha-hang/ho-so` |
| Gửi liên tục >30 yêu cầu trong vài giây (Gateway giới hạn tần suất) | Thông báo "Bạn thao tác quá nhanh…", nút mở lại |

### US5: giữ phiên và tự gia hạn

| Bước | Mong đợi |
|------|----------|
| Đăng nhập, tải lại trang | Vẫn đăng nhập, ở đúng trang, **không nháy form đăng nhập** (có khung xương) |
| Mở tab mới vào `http://localhost:5173` | Đăng nhập sẵn |
| Tab Application → `localStorage` | Khóa `giaodoan.session.v1` có refresh token và bản chụp người dùng; **không có mật khẩu**, không có access token |
| Làm access token hết hạn (xem dưới) rồi thao tác | Tự gia hạn đúng **một** lệnh `/auth/refresh` (tab Network), thao tác thành công, không thấy lỗi |
| Xóa tay refresh token trong DB: `update refresh_tokens set revoked_at=now() where …` rồi thao tác | Về `/dang-nhap` kèm "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại" |
| Sửa `localStorage` thành JSON hỏng rồi tải lại | Coi như chưa đăng nhập, không trắng trang |
| Tắt backend rồi tải lại trang đã đăng nhập | Hiện lỗi mạng kèm "Thử lại", **không** bị đăng xuất; bật backend, "Thử lại" thành công |
| Đồng hồ máy sai lệch | Hành vi không đổi (không dùng giờ máy khách) |

**Cách làm access token hết hạn khi thử tay** (không cần đợi 15 phút): chạy `identity-service` với biến môi trường `APP_SECURITY_ACCESS_TOKEN_TTL=1m` (cấu hình có sẵn `app.security.access-token-ttl`, kiểu `Duration`, mặc định `15m`; không đổi mã), rồi đăng nhập.
- **Cửa sổ 60–120 giây:** Gateway chấp nhận `exp` lệch tới 60 giây (`specs/002-tai-khoan/contracts/gateway-delta.md`), nên token TTL 1 phút chỉ bị Gateway từ chối thật sau **khoảng 2 phút** (60 giây sống + 60 giây lệch). Thao tác trong khoảng 60–120 giây vẫn thành công **mà không có `401`** nên **không** thử được việc tự gia hạn. **Đợi ít nhất 130 giây** rồi mới thao tác; trong tab Network phải thấy `401 UNAUTHENTICATED` rồi đúng một `/auth/refresh`, rồi yêu cầu gốc được gửi lại.
- Thuộc tính `app.security.blacklist-clock-skew` (60 giây) là tham số của identity-service cho TTL blacklist khi đăng xuất, **không** phải độ lệch của Gateway: không dùng nó để suy ra thời điểm hết hạn.
- **Sau khi thử, trả TTL về `15m`** (bỏ biến môi trường, khởi động lại identity-service).
- **Chưa chạy thử ở bước plan**; nếu service từ chối giá trị này thì ghi lại và hỏi sinh viên, **không** sửa backend. Kiểm thử tự động bao phủ việc này bằng giả lập `401`.

### US6: chặn trang

| Người dùng | `/nha-hang/ho-so` | `/quan-tri/tong-quan` | Đường lạ |
|------------|-------------------|------------------------|----------|
| Chưa đăng nhập | `/dang-nhap` (rồi quay lại) | `/dang-nhap` (rồi quay lại) | "Không tìm thấy" |
| Khách hàng | "Không có quyền" tại chỗ | "Không có quyền" | "Không tìm thấy" |
| Chủ nhà hàng | Trang giữ chỗ | "Không có quyền" | "Không tìm thấy" |
| Quản trị viên | "Không có quyền" | Trang giữ chỗ | "Không tìm thấy" |

Người dùng không có vai trò nào biết (tạo bằng cách sửa `roles` trong `localStorage` thành `[]`): `/` hiện như người đã đăng nhập (tên và "Đăng xuất"); `/nha-hang/ho-so` và `/quan-tri/tong-quan` hiện "không có quyền".

Sửa `localStorage` để tự nhận vai trò khác: giao diện cho vào, nhưng yêu cầu thật tới máy chủ vẫn bị từ chối (bảo mật thật do Gateway/service).

### US7: đăng xuất

| Bước | Mong đợi |
|------|----------|
| Đăng nhập ở hai trình duyệt A và B; đăng xuất ở A (đang ở `/`) | A ở `/` chế độ khách; B vẫn đăng nhập; `refresh_tokens.revoked_at` của phiên A được đặt |
| Ở A: tab mới, tải lại, nút quay lại | Không còn đăng nhập, không xem lại được trang cần đăng nhập |
| Đăng xuất khi đang ở `/` | Ở lại `/` ở chế độ khách (thanh trên có "Đăng nhập", "Đăng ký") |
| Đăng xuất khi đang ở `/nha-hang/ho-so` (hoặc `/quan-tri/tong-quan`, hoặc trang "không có quyền" ở đó) | Chuyển `/dang-nhap` **không** kèm địa chỉ quay lại: đăng nhập tài khoản khác ngay sau đó thì vào khu mặc định của tài khoản đó, không bị đưa về trang vừa rời |
| A có hai tab; đăng xuất ở tab 1 | Tab 2 cũng về trạng thái chưa đăng nhập; nếu tab 2 đang ở khu cần đăng nhập thì sang `/dang-nhap` **không** kèm địa chỉ quay lại (cả khi tab 1 bị hết phiên: không quay lại trang đang dở) |
| Tắt backend rồi đăng xuất | Phiên ở máy vẫn xóa ngay; thông báo "chưa xác nhận với máy chủ" |

### Đo tiêu chí SC-001, SC-002, SC-009

| Tiêu chí | Cách đo | Đạt khi |
|----------|---------|---------|
| SC-001: khách mới đăng ký và đăng nhập lần đầu | Người thử (sinh viên hoặc một người khác, không hướng dẫn) bấm giờ từ lúc mở `/dang-ky` tới lúc thấy trang khu vực sau đăng nhập, trên điện thoại 390px hoặc cửa sổ 390px | Dưới 2 phút, không cần hỏi cách làm |
| SC-002: đăng nhập tới trang đúng vai trò | Tab Network: thời gian từ lúc bấm "Đăng nhập" tới khi trang đích hiện (không tính thời gian nhập); đo ba lần với mỗi vai trò, ghi lại số lớn nhất | Dưới 3 giây ở điều kiện mạng bình thường |
| SC-009: dùng được ở 390px và 1280px | Playwright `browser_evaluate` ở mỗi cỡ, cho từng trang xác thực và giữ chỗ: `document.documentElement.scrollWidth <= clientWidth`; mọi phần tử tương tác (`button`, `a` đứng riêng, `input`, `[role=button]`) cao và rộng ≥44px (liên kết nằm giữa dòng chữ được miễn); không phần tử chữ nào dưới 12px, chữ nội dung (`p`, `label`, `input`, `button`, `li`) không dưới 14px | Không vi phạm; mọi ngoại lệ ghi rõ lý do |

## 5. Kiểm thử tự động

`npm test` (Vitest, phương án A đã duyệt) chạy kiểm thử logic theo FR-031 (phạm vi ở research.md D7): kho phiên, làm mới một lần, phân biệt các loại `401`, không lặp vô hạn, chặn trang (kể cả không đặt `from` khi đăng xuất), schema form, `isSafeInternalPath`, khóa gửi trùng, ánh xạ lỗi sang ô, trạng thái điều hướng `registered` dưới StrictMode. Không test giao diện, không đặt mục tiêu độ phủ.

## 6. Chụp ảnh để duyệt

Ảnh lưu trong thư mục kho mã `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/` (giai đoạn B: `giai-doan-b/`). Công cụ trình duyệt Playwright của phiên làm việc chỉ lưu được ảnh trong thư mục kho mã.

1. `npm run dev`.
2. Đổi cỡ cửa sổ 390×844, mở trang, chụp toàn trang → `…-390.png`.
3. Đổi cỡ cửa sổ 1280×800, chụp toàn trang → `…-1280.png`.
4. Xem từng ảnh, đối chiếu checklist mục 11.4 của file quy luật, tự liệt kê ít nhất 3 điểm chưa tốt và sửa, chụp lại, rồi báo sinh viên.
5. Giai đoạn B: chụp cả bốn trạng thái nếu làm được (đang tải, lỗi, rỗng/ban đầu, thành công) cho từng trang.

Nếu công cụ chụp không chạy: nói rõ và nhờ sinh viên gửi ảnh; không tuyên bố giao diện đã đẹp khi chưa nhìn thấy ảnh. Chromium trên máy tính không mô phỏng được vùng an toàn của điện thoại (`env(safe-area-inset-*)`): kiểm bằng đọc mã hoặc máy thật.

## 7. Kiểm trang dev không vào bản phát hành

`Select-String` **không có** tham số `-Recurse`, và `-Path <thư mục>` không có ký tự đại diện thì không quét nội dung mà cũng không báo lỗi (kết quả rỗng giả). Dùng `Get-ChildItem -Recurse -File` rồi đưa qua `Select-String`:

```powershell
cd frontend
npm run build

# 1) Đối chứng: lệnh quét phải tìm thấy chuỗi chắc chắn có (tiêu đề trang trong index.html). Không thấy = lệnh quét sai.
Get-ChildItem dist -Recurse -File | Select-String -Pattern 'Giao Nhanh' -SimpleMatch | Select-Object -First 1

# 2) Chuỗi của trang dev: phải KHÔNG có kết quả
Get-ChildItem dist -Recurse -File | Select-String -Pattern 'thanh-phan','DevComponentsPage' -SimpleMatch

# 3) Tên từng quán và món mẫu (lấy từ src\mocks\restaurants.ts và dishes.ts), mỗi tên một lần quét: phải KHÔNG có kết quả
Get-ChildItem dist -Recurse -File | Select-String -Pattern '<tên quán hoặc món>' -SimpleMatch
```

## 8. Hạn chế đã biết

- Đóng tab ngay khi lệnh đăng xuất ở nền chưa chạy xong: phiên ở máy đã xóa nhưng thu hồi ở máy chủ có thể không xảy ra (refresh token tự hết hạn sau 7 ngày).
- Vai trò trong bản chụp `localStorage` có thể cũ tới lần đăng nhập sau; chỉ ảnh hưởng chặn trang ở giao diện, Gateway vẫn kiểm vai trò thật.
- Refresh token ở `localStorage` có thể bị đánh cắp nếu trang có lỗ hổng chèn mã; đã chấp nhận cho đồ án (spec, Assumptions).
- Đăng nhập ở tab khác không tự đăng nhập tab đang mở ở trang đăng nhập.
- Thử trên điện thoại thật qua mạng LAN cần thêm nguồn gốc của máy dev vào `CORS_ALLOWED_ORIGINS` của Gateway (cấu hình, không đổi mã).

## 9. Dọn dẹp

Tắt `npm run dev` (Ctrl+C). Dữ liệu trình duyệt: xóa khóa `giaodoan.session.v1` ở `localStorage` nếu cần đăng nhập lại từ đầu. Dữ liệu tài khoản thử trong `identity_db` dọn theo `specs/002-tai-khoan/quickstart.md` mục 5.
