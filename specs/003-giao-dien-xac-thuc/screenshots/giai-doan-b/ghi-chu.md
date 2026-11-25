# Ghi chú giai đoạn B: US2 (đăng nhập), T059 và T060

Ngày: 2026-11-18. Backend 002 chạy thật (Gateway 8080, identity-service 8082, Eureka, Redis, PostgreSQL). Frontend chạy `npm run dev` (5173), mở bằng `http://localhost:5173`. Trình duyệt: Chromium của Playwright. Không giả lập backend; một lần dùng `page.route` chỉ để **trễ 2,5–3 giây** yêu cầu thật rồi `route.continue()` (backend vẫn trả lời thật) nhằm chụp trạng thái "đang gửi" và thử bấm hai lần.

## Tài khoản thử (để lại cho sinh viên quyết)

Mật khẩu của bốn tài khoản thử: `Matkhau123`. Tạo bằng `POST /api/identity-service/auth/register/{customer|merchant}` qua Gateway (JSON ghi tệp UTF-8 không BOM, `curl.exe --data-binary "@tệp"`).

| id | Email | Vai trò | Ghi chú |
|----|-------|---------|---------|
| 48 | `khach.thu@example.com` | CUSTOMER | |
| 49 | `chu.thu@example.com` | MERCHANT | |
| 50 | `khoa.thu@example.com` | CUSTOMER | **Đã đặt `LOCKED` bằng SQL** (xem dưới), chưa trả lại |
| 51 | `ten.dai.thu@example.com` | CUSTOMER | Họ tên ~90 ký tự, để thử cắt gọn |

SQL đã chạy: `update users set status='LOCKED', locked_at=now() where email='khoa.thu@example.com'` (`docker exec food-delivery-postgres-1 psql -U identity_svc -d identity_db`). Trả lại: `update users set status='ACTIVE', locked_at=null, locked_reason=null where email='khoa.thu@example.com'`. Xóa cả bốn (nếu muốn) theo `specs/002-tai-khoan/quickstart.md` mục 5. Mỗi lần đăng nhập thật còn để lại một dòng ở `refresh_tokens` và `outbox_events` (đăng ký).

## T059: kết quả kiểm tay theo `quickstart.md` mục 4, US2

| # | Mục | Kết quả | Bằng chứng |
|---|-----|---------|------------|
| 1 | Khách hàng đăng nhập | **Đạt** | Từ `/dang-nhap` → `/`; thanh trên "Giao Nhanh · Nguyễn Thị Khách Thử" |
| 2 | Chủ nhà hàng đăng nhập | **Đạt** | → `/nha-hang/ho-so`; thanh trên có tên và "Chủ nhà hàng" |
| 3 | `admin@giaodoan.local` / `Admin@123` | **Đạt** | → `/quan-tri/tong-quan`; "Quản trị viên hệ thống · Quản trị viên" |
| 4 | Sai mật khẩu | **Đạt** | Hộp báo "Email hoặc mật khẩu không đúng"; ô mật khẩu rỗng; `document.activeElement.id = "login-password"`; email giữ nguyên |
| 5 | Email không tồn tại | **Đạt** | **Cùng** chuỗi "Email hoặc mật khẩu không đúng", cùng hành vi ô mật khẩu như dòng 4 |
| 6 | Tài khoản khóa | **Đạt** | "Tài khoản đã bị khóa"; ô email giữ; **ô mật khẩu giữ nguyên chữ** (xem điểm chưa chắc 4) |
| 7 | Email/mật khẩu trống không gửi yêu cầu | **Đạt** | Bấm "Đăng nhập" khi trống: 0 yêu cầu `/api/` trong Network; lỗi "Nhập email" dưới ô (ảnh `dang-nhap-focus-390.png`) |
| 8 | Email sai định dạng | **Chỉ đạt ở test**, chưa kiểm tay | `schemas.login.test.ts` phủ 10 dạng sai |
| 9 | Bấm hai lần chỉ một `POST /auth/login` | **Đạt** | `dblclick` khi yêu cầu bị trễ: đếm `request` POST `/auth/login` = **1**; trong lúc chờ nút `disabled=true`, `aria-busy=true`, chữ "Đang xử lý…". (Khóa ở mức hook có test riêng; ở trình duyệt nút khóa cũng đã chặn lần hai) |
| 10 | Đã đăng nhập mở `/dang-nhap` thì chuyển khu | **Đạt cho chủ nhà hàng và quản trị**, chưa thử riêng cho khách hàng | Chủ nhà hàng: `/dang-nhap` → `/nha-hang/ho-so`; quản trị: → `/quan-tri/tong-quan`. Mở bằng `pushState` (không tải lại, vì chưa giữ phiên khi tải lại: US5). `/dang-ky` và `/dang-ky-doi-tac` chưa có route (US3, US4) nên chưa thử |
| 11 | Mở `/nha-hang/ho-so` và `/quan-tri/tong-quan` khi chưa đăng nhập | **Đạt** | Cả hai → `/dang-nhap`, `history.state.usr.from.pathname` = đường vừa mở; `pageerror` = 0 (không `TypeError`), trang không trắng |
| 12 | Quay lại trang đang dở qua `from` | **Đạt** | Chủ nhà hàng từ `/nha-hang/ho-so` → quay lại `/nha-hang/ho-so`; quản trị từ `/quan-tri/tong-quan` → quay lại đó. Khách hàng có `from=/nha-hang/ho-so` (không đủ vai trò) → `/` |
| 13 | Sai vai trò hiển thị tại chỗ | **Đạt** | Khách hàng mở `/nha-hang/ho-so`: URL giữ nguyên, hiện "Bạn không có quyền vào trang này"; chủ nhà hàng mở `/quan-tri/tong-quan`: như vậy. Đường lạ `/nha-hang/khong-co` (chủ nhà hàng): "Không tìm thấy trang" trong khung chủ nhà hàng |
| 14 | Tên rất dài | **Đạt sau khi sửa** | Họ tên ~90 ký tự: `scrollWidth` = 390 (không cuộn ngang), thanh trên 61px, logo một dòng |
| 15 | Kiểm bàn phím trên `/dang-nhap` | **Đạt** | Thứ tự Tab: logo → email → mật khẩu → "Hiện mật khẩu" → "Đăng nhập" → "Đăng ký" → "Đăng ký đối tác" → rời trang (7 điểm dừng, hợp lý). Space ở nút hiện/ẩn: `type` password→text→password, `aria-pressed` true. Enter ở nút "Đăng nhập" gửi form; Enter trong ô email cũng gửi đúng 1 yêu cầu. Sau lỗi sai mật khẩu, con trỏ vào ô mật khẩu. Vòng focus: `outline-style: solid`, màu `rgb(238, 77, 45)` (= token `ring`) sau 150ms; **độ dày đo được 1,6px chứ không phải 2px**: đo thử một phần tử thường `outline: 2px solid` cũng ra 1,6px nên là Chrome làm tròn theo màn hình của máy này (khả năng cao là tỷ lệ hiển thị Windows 125%), không phải lỗi của mã CSS (đã khai 2px ở `theme.css`) |
| 16 | Gửi >30 yêu cầu/vài giây (giới hạn tần suất) | **Chưa kiểm** | Không nằm trong danh sách T059 giao cho tôi lần này; chỉ có test logic bảng lỗi cho 429 |

Console: `Failed to load resource … 401` của trình duyệt khi đăng nhập sai (do mã trạng thái, không phải lỗi mã); không có `pageerror` ở mọi lượt kiểm.

## T060: ảnh đã chụp và đã mở xem (bản cuối cùng)

Tất cả trong `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-b/`, cặp `-390.png` và `-1280.png` trừ khi ghi khác:
`dang-nhap-ban-dau`, `dang-nhap-dang-gui`, `dang-nhap-loi-sai-mat-khau`, `dang-nhap-loi-tai-khoan-khoa`, `trang-chu-khach`, `trang-chu-da-dang-nhap`, `nha-hang-ho-so`, `quan-tri-tong-quan`, `khong-co-quyen`; cộng `dang-nhap-focus-390.png` (chỉ 390, vòng focus và lỗi theo ô) và `trang-chu-ten-dai-390.png` (chỉ 390, tên dài). Ảnh `dang-nhap-loi-mang-1280.png` của lượt trước đã xóa (Gateway nay chạy).

### Nhận xét thật theo từng trang

**Đăng nhập (ban đầu, đang gửi, lỗi sai mật khẩu, lỗi khóa)**
Đã sửa 3 điểm của lượt trước: (1) khối form dồn lên trên và nửa dưới trống ở 390px; (2) ô Mật khẩu không có chữ gợi ý còn ô Email có; (3) hai liên kết xếp lệch, "Đăng ký đối tác" lẻ loi.
- Cách sửa (1) lần đầu (căn giữa dọc) **gây lỗi mới thấy trong ảnh**: khi hộp báo lỗi hiện ra, cả khối nhảy lên ~35px (logo từ y=175 xuống y=140). Đã đổi sang đệm trên cố định `14dvh`; đo lại: logo ở y=118,15 (390px) và y=112 (1280px) cả trước lẫn sau khi có lỗi, không nhảy.
- (2) Ô Mật khẩu có "Nhập mật khẩu"; (3) hai liên kết cùng kiểu câu, canh giữa ("Chưa có tài khoản? Đăng ký" / "Chủ nhà hàng? Đăng ký đối tác").
- Lỗi mới tìm thấy trong ảnh: hộp báo sai mật khẩu hiện thêm dòng "Mã tham chiếu: …" cho một lỗi nghiệp vụ bình thường. **Đã sửa** (thêm test `formErrors.test.ts` trước, chạy đỏ rồi xanh): chỉ lỗi 5xx và lỗi mã lạ mới hiện mã tham chiếu.
- Còn nghi ngờ (chưa sửa): ở ảnh "đang gửi" nút đổi sang "Đang xử lý…" có biểu tượng xoay, đọc rõ, nhưng chỉ nút báo đang gửi (các ô vẫn sửa được; cố ý, vì ô bị `disabled` thì không đưa con trỏ lại được). Thông báo khóa chỉ có một câu, không có hướng dẫn tiếp theo (câu theo hợp đồng). Vòng focus lúc vừa chuyển có thể thoáng màu chữ vì ô có `transition-colors` (outline đi từ `currentColor` sang màu `ring` trong 150ms); chưa thấy trong ảnh nhưng đo được giá trị trung gian là `rgb(31, 35, 40)`.

**Trang chủ khách (`/`, chưa đăng nhập)**
- Sửa: thanh trên cao 60px nhưng khi đã đăng nhập lại 56px (trang nhảy khi đổi trạng thái); đã đặt cùng `min-h-15`, đo lại cả ba khung = 61px (60 + viền) ở 390 và 1280.
- Nhận xét: nút "Đăng nhập" (viền) và "Đăng ký" (cam) vừa một hàng ở 390px cạnh logo, đúng một nút nổi bật. Nội dung chỉ một tiêu đề, một câu, một liên kết, còn lại trống: đúng với trang giữ chỗ nhưng nhìn rất trống ở 1280px. "Đăng ký đối tác" là liên kết trần dưới câu, khó thấy là lối vào quan trọng (FR-017a). Chưa sửa (trang chủ thật ở tính năng sau).

**Trang chủ đã đăng nhập**
- Sửa: lỗi tìm ra bằng tài khoản tên dài: logo bị ép thành hai dòng "Giao / Nhanh" và thanh trên cao 73px; đã thêm `shrink-0 whitespace-nowrap` cho logo, đo lại: logo 28px một dòng, thanh trên 61px, không cuộn ngang, tên cắt bằng "…".
- Chưa sửa: tên hiện hai lần (thanh trên và nội dung); T057 yêu cầu nội dung hiện tên và vai trò nên tôi giữ, sinh viên quyết nếu muốn bỏ. Trang chỉ có "Xin chào" + tên + "Khách hàng" + câu giữ chỗ nên khá thưa.

**Khu chủ nhà hàng (`/nha-hang/ho-so`) và quản trị (`/quan-tri/tong-quan`)**
- Chưa sửa: tên và vai trò lặp ở thanh trên và nội dung (cùng lý do T057). Ở quản trị, "Quản trị viên hệ thống" và "Quản trị viên" lặp bốn lần trên một màn hình, nghe thừa. Cả hai trang trống ở 1280px; nút "Đăng xuất" chưa có (T091), nên người dùng chưa thoát được khỏi trang này ngoài việc tải lại. Thanh trên hai dòng (tên + vai trò) cao hơn chữ logo một dòng nhưng đã đồng chiều cao 61px.
- Đã sửa: chiều cao thanh trên đồng nhất như trên.

**"Không có quyền"**
- Đã sửa: ở 390px tiêu đề xuống dòng để mồ côi chữ "này" ("Bạn không có quyền vào trang / này"); thêm `text-balance`, ảnh mới ngắt "Bạn không có quyền / vào trang này".
- Chưa sửa: khoảng cách trên của trang này (`py-8`) khác trang đăng nhập (`14dvh`), logo ở y≈48 so với y≈118; chưa có "Đăng xuất" (T091); ở 1280px nút "Về trang của bạn" chỉ rộng theo chữ trong khi ở 390px rộng hết khung (cố ý, nhưng hơi lệch).

## Điểm chưa chắc

1. Vòng focus đo được 1,6px thay vì 2px: đã giải thích ở mục 15; nên xem trên màn hình khác nếu muốn chắc.
2. Chưa thử `/dang-ky`, `/dang-ky-doi-tac` khi đã đăng nhập (route chưa có, thuộc US3 và US4).
3. Chưa thử giới hạn tần suất 429, chưa thử email sai định dạng bằng tay.
4. Tài khoản khóa giữ nguyên chữ ở ô mật khẩu (chỉ sai thông tin đăng nhập mới xóa); theo `data-model`/T050 là đúng, nhưng sinh viên có thể muốn xóa cả hai trường hợp.
5. Tải lại trang làm mất phiên (chưa có khôi phục, US5), nên các kiểm "đã đăng nhập mở `/dang-nhap`" dùng `pushState`, không tải lại.

---

# US3 (đăng ký khách hàng) và US4 (đăng ký đối tác): T069–T071, T075–T076

Ngày: 2026-11-18. Backend 002 chạy thật; frontend `npm run dev` (StrictMode bật như `main.tsx`). Không giả lập backend; chỉ trễ yêu cầu thật bằng `page.route` + `route.continue()` để chụp "đang gửi" và thử bấm hai lần. Riêng ảnh `dang-ky-doi-tac-dang-gui-*` dùng `route.abort()` sau khi trễ để **không tạo thêm tài khoản** (yêu cầu bị hủy, nên sau ảnh trang báo lỗi mạng).

## Tài khoản thử mới (chưa dọn)

Mật khẩu của tất cả: `Matkhau123`. Tạo qua giao diện (không gọi API tay).

| id | Email | SĐT | Vai trò | Tạo bởi |
|----|-------|-----|---------|---------|
| 52 | `dk.moi1@example.com` | 0900000201 | CUSTOMER | form `/dang-ky` 390px |
| 53 | `dk.moi2@example.com` | 0900000202 | CUSTOMER | form `/dang-ky` 1280px |
| 54 | `dk.moi3@example.com` | 0900000203 | CUSTOMER | nhập `0900 000 203` (khoảng trắng) |
| 55 | `dk.moi4@example.com` | 0900000204 | CUSTOMER | nhập `0900.000.204` (dấu chấm) |
| 56 | `dk.banphim@example.com` | 0900000205 | CUSTOMER | thử bàn phím |
| 57 | `dk.doitac1@example.com` | 0900000301 | MERCHANT | form `/dang-ky-doi-tac` 390px |
| 58 | `dk.doitac2@example.com` | 0900000302 | MERCHANT | form `/dang-ky-doi-tac` 1280px |

Kiểm DB (`users` join `user_roles` join `roles`, `id >= 52`) ra đúng bảng trên; số điện thoại lưu 10 chữ số liền; mọi tài khoản `ACTIVE`. Mỗi tài khoản còn một dòng `outbox_events` (`UserRegistered`). Tài khoản cũ (48–51) không dùng lại.

## T069: kiểm StrictMode (yêu cầu của sinh viên)

Đăng ký thật trên `/dang-ky`, quan sát `/dang-nhap` ở dev (React StrictMode, effect chạy hai lần):

| Mục | Kết quả | Bằng chứng (đo bằng Playwright; 390px và 1280px giống hệt) |
|-----|---------|-------------------------------------------------------------|
| (a) thông báo thành công vẫn hiện | **Đạt** | `[role=status]` = "Tạo tài khoản thành công, mời bạn đăng nhập" |
| (b) email điền sẵn đúng | **Đạt** | `#login-email.value` = `dk.moi1@example.com` |
| (c) con trỏ ở ô mật khẩu | **Đạt** | `document.activeElement.id` = `login-password` |
| (d) tải lại thì mất | **Đạt** | sau `reload`: không có `[role=status]`, `#login-email.value` rỗng |
| (e) URL không chứa email | **Đạt** | `location.pathname + search + hash` = `/dang-nhap`; `history.state.usr` = `null` sau khi đọc |
| Không đăng nhập thay | **Đạt** | `localStorage` trống sau đăng ký (đã xóa trước); đầu trang vẫn là "Đăng nhập, Đăng ký" |

Có thêm test tự động `useRegisteredNotice.test.tsx` (bọc `<StrictMode>`, 7 test) và `useRegister.test.tsx`.

## T070: kiểm tay theo `quickstart.md` mục 4, US3

| Mục | Kết quả | Bằng chứng |
|-----|---------|------------|
| Đăng ký hợp lệ → `/dang-nhap` | **Đạt** | xem T069 |
| Email đã dùng | **Đạt** | "Email đã được dùng" dưới ô email; họ tên, email, SĐT giữ nguyên; mật khẩu rỗng; con trỏ ở `register-email`; 1 yêu cầu `register/customer` |
| Số điện thoại đã dùng | **Đạt** | "Số điện thoại đã được dùng" dưới ô SĐT; con trỏ ở `register-phone`; mật khẩu rỗng |
| Cả hai | **Đạt** | hai lỗi cùng lúc dưới đúng hai ô; con trỏ ở ô lỗi đầu tiên (email) |
| Lỗi định dạng theo ô, không gửi yêu cầu | **Đạt** | gửi trống: 4 lỗi ("Nhập họ và tên", "Nhập email", SĐT, "Nhập mật khẩu"), 0 yêu cầu POST, con trỏ ở họ tên. Họ tên 101 ký tự, email `khach@`, SĐT 9 chữ số, mật khẩu có dấu cách: 4 lỗi đúng chữ, 0 yêu cầu; thông báo mật khẩu nêu đủ quy tắc |
| SĐT `0901 234 567` và `0901.234.567` | **Đạt** | đã gửi `0900 000 203` và `0900.000.204`, lưu DB `0900000203` và `0900000204` |
| Bấm hai lần chỉ một yêu cầu | **Đạt** | `dblclick` khi yêu cầu bị trễ: đúng 1 `POST /auth/register/customer`; nút `disabled`, chữ "Đang xử lý…" |
| Kiểm bàn phím | **Đạt** | Tab: logo → họ tên → email → SĐT → mật khẩu → "Hiện mật khẩu" → "Đăng ký" → "Đăng nhập" → "Đăng ký đối tác"; gõ cả form bằng bàn phím; Space bật/tắt hiện mật khẩu (`password`→`text`→`password`); Enter gửi form; Enter khi có lỗi: 0 yêu cầu và con trỏ về ô lỗi đầu tiên (`register-email`) |
| Đăng nhập được bằng chính tài khoản vừa tạo (Independent Test) | **Đạt** | `dk.moi3@example.com` / `Matkhau123` → `/`, thanh trên "Phạm Thử Ba", nội dung "Khách hàng"; đối tác: xem T075 |

## T075: kiểm tay US4

| Mục | Kết quả | Bằng chứng |
|-----|---------|------------|
| Đăng ký bằng `/dang-ky-doi-tac` | **Đạt** | 1 yêu cầu `POST …/auth/register/merchant` (không phải `customer`); chuyển `/dang-nhap`, thông báo, email điền sẵn, con trỏ ở mật khẩu, `localStorage` trống |
| Đăng nhập, vào `/nha-hang/ho-so` | **Đạt** | `dk.doitac1` và `dk.doitac2`: URL `/nha-hang/ho-so`; thanh trên "Lê Chủ Quán Một / Hai · Chủ nhà hàng" |
| Lỗi trùng email/SĐT theo ô | **Đạt** | dùng email và SĐT của `dk.moi1`: hai lỗi dưới đúng hai ô, mật khẩu xóa, con trỏ ở email |
| Không có ô hay bước hồ sơ quán | **Đạt** | `form input` chỉ có `register-fullName`, `register-email`, `register-phone`, `register-password`; trang nói "Bước này chỉ tạo tài khoản. Hồ sơ quán bạn khai sau khi đăng nhập." |

## Ảnh đã chụp và đã mở xem (`giai-doan-b/`, cặp 390 và 1280 trừ khi ghi khác)

`dang-ky-{ban-dau,dang-gui,loi-theo-o,loi-trung-email,thanh-cong}`; chỉ 390: `dang-ky-loi-trung-ca-hai-390.png`, `dang-ky-focus-390.png`; `dang-ky-doi-tac-{ban-dau,dang-gui,loi}`. (`dang-ky-thanh-cong-*` là màn `/dang-nhap` ngay sau đăng ký.)

## Nhận xét thật và điều đã sửa

**`/dang-ky`**
- Đã sửa: (1) ở ảnh lỗi theo ô, ô mật khẩu hiện **cả gợi ý lẫn thông báo lỗi** gần cùng chữ, thành hai khối liền nhau; đổi `FieldFrame` để có lỗi thì chỉ hiện lỗi (đo: `aria-describedby` chỉ còn `register-password-error`). Áp dụng cho mọi `FormField` và `PasswordField`.
- Chưa sửa: (2) ở 1280x800 form cao hơn khung nhìn (ảnh cao 881–1000px) nên có thanh cuộn dọc và hai liên kết cuối nằm dưới nếp gấp; trang đăng nhập không có thanh cuộn nên nội dung lệch ngang vài pixel giữa hai trang. (3) Sau lỗi máy chủ theo ô, ô mật khẩu tự rỗng mà không có lời giải thích (theo quyết định của sinh viên, nhưng có thể làm người dùng hoang mang). (4) Thông báo họ tên quá dài không nói đã nhập bao nhiêu ký tự. (5) Ở 390px thông báo thành công ngắt hai dòng "…mời bạn / đăng nhập" (chấp nhận được).
- Nút tối màu trong ảnh lỗi theo ô lần đầu là trạng thái di chuột còn sót (con trỏ chuột đang ở trên nút), không phải lỗi; ảnh chụp lại đã di chuột ra ngoài.

**`/dang-ky-doi-tac`**
- Đã sửa: (1) đoạn giới thiệu dài ba dòng ở 1280px và mồ côi chữ "nhập."; rút gọn thành "Bước này chỉ tạo tài khoản. Hồ sơ quán bạn khai sau khi đăng nhập." (đo: 2 dòng ở cả hai cỡ) kèm `text-pretty`; (2) tiêu đề và đoạn giới thiệu sát nhau; khoảng cách 8px → 12px.
- Chưa sửa: (3) nhãn "Họ và tên" giống hệt form khách hàng, không nói đây là họ tên chủ quán (theo cùng lược đồ); (4) trang không khác khách hàng ngoài tiêu đề và đoạn giới thiệu, người chọn nhầm khó nhận ra ngay; (5) cùng điểm (2) về chiều cao và thanh cuộn như `/dang-ky`.

## Điểm chưa chắc

1. Sau lỗi mạng khi đăng ký (đo bằng `route.abort`), mật khẩu **được giữ** (spec.md dòng 165: 5xx và mất mạng giữ dữ liệu đã nhập), trong khi lỗi theo ô 400/409 thì xóa mật khẩu. Nếu muốn "đăng ký lỗi nào cũng xóa mật khẩu" thì cần đổi `formErrors.ts`.
2. T072 không thể đỏ trước vì `useRegister(variant)` đã có ở T065 theo mô tả của T065; đã kiểm bằng cách đảo tạm `partner` thành `partnerX` (4/4 test đỏ) rồi khôi phục.
3. Chưa thử giới hạn tần suất 429 và chưa thử đăng ký khi đã đăng nhập (GuestOnly chuyển khu mặc định; đã kiểm ở lượt US2 cho `/dang-nhap`, chưa lặp lại cho `/dang-ky` và `/dang-ky-doi-tac`).

---

# Ba chỉnh sửa trước US5 và US5 (T077–T083, T085; T084 chờ bước TTL)

Ngày: 2026-11-18. Backend 002 chạy thật (Gateway 8080). Không tạo tài khoản mới: dùng lại `dk.moi2@example.com` (khách hàng), `dk.doitac1@example.com`, `dk.doitac2@example.com` (chủ nhà hàng) và `admin@giaodoan.local` (quản trị có sẵn). Mọi lỗi mạng trong kiểm tay là `route.abort()` của Playwright, KHÔNG tắt dịch vụ của sinh viên.

## Ba chỉnh sửa trước US5

| Mục | Làm gì | Bằng chứng |
|-----|--------|------------|
| (a) Dòng nhắc mật khẩu | `applyServerError` trả thêm `passwordCleared` (đỏ trước: 5 test). Dưới ô mật khẩu hiện "Vì an toàn, bạn nhập lại mật khẩu." khi mật khẩu bị xóa sau lỗi theo ô (400/409); mất khi người dùng gõ lại. Lỗi mạng và 5xx giữ mật khẩu, không có dòng nhắc. Đăng nhập sai (401 INVALID_CREDENTIALS) KHÔNG có dòng nhắc vì lỗi chung đã nói rõ. | 409 trùng email: `#register-password.value` rỗng, `#register-password-note` = câu trên, `aria-describedby` = `register-password-note`, con trỏ ở email; gõ "a" → dòng nhắc mất. Ảnh `dang-ky-nhac-mat-khau-{390,1280}.png` |
| (b) `scrollbar-gutter: stable` | Thêm vào `html` ở `theme.css` | Ở 1280px, mép trái form: không có gutter `/dang-nhap` 454,8 và `/dang-ky` 447,2 (lệch 7,6px); có gutter cả hai 447,2 |
| (c) Nhãn đối tác | `RegisterForm` đổi nhãn thành "Họ và tên chủ quán" khi `variant="partner"`; trường gửi vẫn `fullName`; thông báo lỗi không đổi | `label[for=register-fullName]` = "Họ và tên chủ quán". Ảnh `dang-ky-doi-tac-nhan-{390,1280}.png`. Không test, tài liệu nào nhắc nhãn cũ; chỉ mục "Chưa sửa (3)" ở phần US3/US4 phía trên là lịch sử, nay đã xử lý |

Nhận xét thật sau khi xem ảnh: dòng nhắc thay chỗ của gợi ý "8–64 ký tự…" (có lỗi hoặc có dòng nhắc thì gợi ý ẩn), nên sau khi bị xóa mật khẩu người dùng không còn thấy quy tắc mật khẩu cho tới khi gõ lại. Với `scrollbar-gutter: stable`, ở máy dùng thanh cuộn kinh điển (Windows), trang không có thanh cuộn chừa 15px bên phải: thanh trên trắng của khung dừng cách mép phải 15px (thấy ở ảnh `khoi-phuc-phien-dang-tai-1280.png`).

## US5: kiểm tự động

- Đỏ trước: T077–T079 gồm 46 test, 38 đỏ (8 xanh sẵn là các ca "không làm mới" đúng sẵn); xanh sau khi viết `sessionStore.ts` và `http.ts`: 46/46.
- Kiểm đột biến: tắt dòng `if (inflight) return inflight` thì 3 test của T078 đỏ (N=5, hai đợt nối tiếp, refresh bị từ chối), khôi phục lại thì xanh.
- Toàn bộ: 14 tệp, 212 test xanh. `npx tsc -b` đạt. `npm run lint` 0 cảnh báo (một cảnh báo `incompatible-library` do `watch()` đã đổi sang `useWatch`).

## US5: kiểm tay trên backend thật (trừ phần TTL)

| Mục | Kết quả | Bằng chứng |
|-----|---------|------------|
| Đăng nhập rồi tải lại ở trang cần đăng nhập, không nháy form | Đạt | merchant ở `/nha-hang/ho-so`, `reload`: URL giữ nguyên, thanh trên "Lê Chủ Quán Một · Chủ nhà hàng"; quan sát bằng MutationObserver: `#login-email` không bao giờ xuất hiện, khung xương có xuất hiện |
| Tab mới vào `/` | Đạt | tab mới: thanh trên có tên, không form |
| `localStorage` | Đạt | một khóa `giaodoan.session.v1`; trường `v`, `refreshToken` (43 ký tự), `user{id,email,fullName,roles}`; không có chuỗi giống JWT, không có mật khẩu |
| Thu hồi refresh token trong DB rồi tải lại | Đạt | `update refresh_tokens set revoked_at=now() where user_id=57`; mở `/nha-hang/ho-so`: `POST /auth/refresh` → 401, về `/dang-nhap`, thông báo "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại", `history.state.usr.from` = `/nha-hang/ho-so`, bản ghi bị xóa |
| Tài khoản bị khóa rồi tải lại | Đạt | tài khoản 58 `LOCKED`: refresh → 403, về `/dang-nhap`, "Tài khoản đã bị khóa", bản ghi bị xóa; **đã trả 58 về `ACTIVE`** |
| JSON hỏng | Đạt | `{khong phai json}` rồi tải `/`: trang chủ khách ("Đăng nhập, Đăng ký"), khóa bị xóa, không trắng trang; mở `/nha-hang/ho-so` → `/dang-nhap` |
| Lỗi mạng khi khôi phục | Đạt | `route.abort` cho `/auth/refresh`: lỗi + "Thử lại", bản ghi giữ, không hiện form đăng nhập; đúng 1 lệnh refresh mỗi lần tải; "Thử lại" khi còn lỗi → thêm 1 lệnh, vẫn lỗi; bỏ chặn rồi "Thử lại" → `/nha-hang/ho-so` với tên và vai trò. Cả `/nha-hang/ho-so` và `/dang-nhap` |
| Đồng bộ tab | Đạt | tab A xóa `localStorage` → tab B đang ở `/nha-hang/ho-so` tự về `/dang-nhap` (không thông báo) |
| Không dùng đồng hồ máy khách | Đạt (đọc mã) | không có `Date.now`, `atob`, `.exp`, `expiresIn` trong mã phiên; hết hạn chỉ nhận qua 401 |
| Mở `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` khi đã đăng nhập (tải đầy đủ, rồi chuyển trong ứng dụng) | Đạt | khách hàng → `/`; chủ nhà hàng → `/nha-hang/ho-so`; quản trị → `/quan-tri/tong-quan` (cả ba trang, cả hai cách) |
| Đích `from` đúng | Đạt | merchant từ `/nha-hang/ho-so` → quay lại đó; admin từ `/quan-tri/tong-quan` → quay lại đó; khách hàng mở `/quan-tri/tong-quan` rồi đăng nhập → `/` (không đủ quyền nên không theo `from`); admin mở `/nha-hang/ho-so` → `/quan-tri/tong-quan`; đã đăng nhập mà `history.state` có `from` hợp lệ ở `/dang-nhap` → theo `from` nếu đủ quyền |

## T084: phần cần sinh viên (chưa chạy)

Chưa làm: làm access token hết hạn bằng `APP_SECURITY_ACCESS_TOKEN_TTL=1m` (đợi ≥130 giây), xác nhận 401 UNAUTHENTICATED rồi đúng một `/auth/refresh` khi nhiều yêu cầu đồng thời. Ghi kết quả vào mục này sau khi sinh viên bật lại identity-service với biến môi trường.

Cách gây nhiều yêu cầu đồng thời có token cho bước này: trang giữ chỗ chưa gọi API có token, nên dùng mô-đun của ứng dụng đang chạy (xem mục bằng chứng thay thế bên dưới), gọi `GET /api/identity-service/probe` (đường không tồn tại; Gateway vẫn đòi token) năm lần cùng lúc sau khi chờ ≥130 giây.

## T085: ảnh US5 (đã mở xem từng ảnh; cặp 390 và 1280)

`khoi-phuc-phien-dang-tai-{390,1280}.png` (khung xương khu cần đăng nhập), `khoi-phuc-phien-dang-tai-dang-nhap-{390,1280}.png` (khung xương ở `/dang-nhap`), `khoi-phuc-phien-loi-mang-{390,1280}.png` (lỗi + "Thử lại" ở khu cần đăng nhập), `khoi-phuc-phien-loi-mang-dang-nhap-{390,1280}.png` (cùng lỗi ở `/dang-nhap`), `dang-nhap-het-han-{390,1280}.png`, `dang-nhap-tai-khoan-bi-khoa-{390,1280}.png`.

Điểm chưa tốt tìm thấy và đã sửa:
1. Khung xương và lỗi hiện trần, không có thanh trên và logo, nên khi tải xong cả khung nhảy. Sửa: thêm `RestoreFrame` (kích thước đúng khung thật: thanh trên 61px, nội dung cột `max-w-6xl` hoặc thẻ 420px). Đo: khung xương trái 16/rộng 343 ở 390, trái 80/rộng 1104 ở 1280, bằng vị trí nội dung trang thật.
2. Ở 1280 khung xương giãn hết chiều ngang (1233px) khác trang thật; sửa cùng chỗ trên.
3. Lỗi khôi phục ở 1280 dính sát mép trên, giữa trang trống, lệch trục với logo; ở 390 tiêu đề "Chưa khôi phục được phiên đăng nhập" ngắt mồ côi chữ "nhập". Sửa: lỗi căn trái cùng lề logo (đo: logo và tiêu đề cùng `left` 16 và 80), cách thanh trên 24/48px, tiêu đề rút còn "Chưa khôi phục được phiên" (1 dòng).
4. Ảnh `dang-nhap-het-han-390` lần đầu thiếu thông báo: lỗi kịch bản chụp (lần khôi phục cũ của tài khoản bị khóa kết thúc muộn và xóa bản ghi mới), không phải lỗi ứng dụng; chụp lại sau khi chờ trang ổn định.

Chưa sửa (nhờ sinh viên quyết):
- Thông báo "hết hạn" tô đỏ như lỗi của người dùng; cân nhắc tông thông tin cho trường hợp hết hạn (khóa vẫn đỏ).
- Ô email ở `/dang-nhap` sau khi hết hạn để trống dù biết email của phiên vừa hết; điền sẵn sẽ tiện hơn nhưng là quyết định lưu email vào thông báo.
- Thông báo ngắt hai dòng ở cả 390 và 1280 ("…vui lòng đăng / nhập lại"); `text-pretty` không đổi vì không phải chữ mồ côi.
- Thông báo đẩy tiêu đề "Đăng nhập" xuống khoảng 86px so với lúc không có thông báo.

## T084: bằng chứng thay thế đã có (token rác, KHÔNG phải hết hạn thật)

Gateway thật (8080), dùng chính mô-đun của ứng dụng đang chạy (nạp bằng đúng URL `…/sessionStore.ts?t=…` và `…/lib/http.ts?t=…`; kiểm: `getState().status = authenticated`, có `baseURL` và một bộ chặn). Trang giữ chỗ chưa gọi API có token nên gọi `GET /api/identity-service/probe` (đường không tồn tại, Gateway vẫn đòi token):

| Phép thử | Mạng thật quan sát |
|----------|--------------------|
| Token hợp lệ, 5 yêu cầu đồng thời | 5 × `GET /probe` → 404 (tới được service), **0** lệnh `/auth/refresh` |
| Đặt access token bộ nhớ = `token.rac.khong.hop.le` (bằng `setSession`, refresh token giữ nguyên), 5 yêu cầu đồng thời | 5 × `GET /probe` → **401**, rồi **một** `POST /auth/refresh` → 200 (không `Authorization`), rồi 5 × `GET /probe` với JWT mới → 404; cả 5 hoàn tất sau 335 ms; bản ghi `localStorage` còn nguyên |

Điều này chứng minh nhánh 401 UNAUTHENTICATED → một lệnh refresh → gửi lại trên Gateway thật, nhưng chưa chứng minh token hết hạn theo thời gian (cửa sổ lệch 60 giây của Gateway): phần đó chờ bước TTL của sinh viên.

---

# Chỉnh sửa (a)–(d) sau US5 và T084 bị chặn

Ngày: 2026-11-18.

## T084: chưa chạy được, TTL của identity-service vẫn là 15 phút

Sau khi sinh viên báo bật lại identity-service với `APP_SECURITY_ACCESS_TOKEN_TTL=1m` và bật lại Gateway (8080), đăng nhập `dk.doitac1@example.com` rồi giải mã access token vừa cấp (chỉ để kiểm, không có trong mã ứng dụng): `iat` 1794992095, `exp` 1794992995, **`exp - iat` = 900 giây (15 phút)**, không phải 60 giây. Biến môi trường chưa có hiệu lực trên tiến trình đang trả lời ở cổng 8082 (khả năng: còn một bản identity-service cũ đang chạy, hoặc biến chưa vào tiến trình). Không đợi 130 giây vì token 15 phút không thể cho 401. T084 vẫn `[ ]`; làm lại khi sinh viên xác nhận TTL = 1 phút (kiểm bằng cách giải mã `exp - iat` = 60).

## Bốn chỉnh sửa

| Mục | Làm gì | Bằng chứng |
|-----|--------|------------|
| (a) Thông báo hết hạn tông thông tin | `expire("expired")` đặt `kind: "info"`; `expire("locked")` giữ `kind: "error"`. Hai test đổi kỳ vọng, đỏ (2) rồi xanh | `[data-slot=alert]` có `role=status`, nền `rgb(219, 234, 254)`; "Tài khoản đã bị khóa" vẫn đỏ (không đổi, `role=alert`). Ảnh `dang-nhap-het-han-{390,1280}.png` |
| (b) Email trống sau hết hạn | Đã đúng sẵn từ trước: không có đường nào điền email từ phiên cũ; không đổi mã | `#login-email.value` = "" ở cả hai cỡ |
| (c) `scrollbar-gutter` chỉ cho trang form xác thực | Bỏ khỏi `html`; thêm `html:has([data-scrollbar-gutter="stable"])` ở `theme.css`; thuộc tính đặt ở `AuthLayout` và `RestoreFrame` (biến thể `auth`) | 1280px: `/` có `scrollbar-gutter: auto`, thanh trên `right` = 1280 (chạm mép); `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` có `stable` và cùng mép trái form 447,2. Khung khôi phục khu cần đăng nhập: thanh trên `right` = 1280. Ảnh `trang-chu-khach-1280.png`, `khoi-phuc-phien-dang-tai-1280.png` |
| (d) Gộp nhắc mật khẩu và quy tắc | Khi mật khẩu vừa bị xóa và ô không có lỗi riêng: một đoạn "Vì an toàn, bạn nhập lại mật khẩu (8–64 ký tự, không dấu cách, có ít nhất một chữ cái và một chữ số)." thay gợi ý. Nếu ô có lỗi riêng thì chỉ nhắc ngắn. Thêm dấu cách không ngắt giữa "ký" và "tự" | một `<p>` dưới ô mật khẩu, không còn `#register-password-hint`. Ảnh `dang-ky-nhac-mat-khau-{390,1280}.png` |

Nhận xét thật sau khi xem ảnh: ở 390px đoạn gộp dài ba dòng; lần đầu ngắt "8–64 ký / tự", đã sửa bằng dấu cách không ngắt. Ở 1280 dài hai dòng. Thông báo hết hạn vẫn ngắt hai dòng ở cả hai cỡ (chữ "đăng / nhập lại"), chấp nhận được.

---

# T084: kết quả với access token hết hạn thật (TTL 1 phút)

Ngày: 2026-11-18. Sinh viên khởi động lại sạch identity-service với `APP_SECURITY_ACCESS_TOKEN_TTL=1m` (tiến trình cũ ở 8082 đã dừng). Đăng nhập `dk.doitac1@example.com` rồi giải mã access token (chỉ để kiểm): `iat` 1794992774, `exp` 1794992834, **`exp - iat` = 60 giây**. Mốc thời gian dưới đây là số giây kể từ `iat` (đo bằng đồng hồ máy chạy kiểm, chỉ để ghi chép; mã ứng dụng không dùng đồng hồ).

| Thời điểm | Thao tác | Quan sát (mạng thật, Gateway 8080) |
|-----------|----------|------------------------------------|
| 0 giây | Đăng nhập | `exp` = 60 |
| **75 giây** (đã quá `exp` 15 giây, trong cửa sổ 60–120 giây của Gateway) | 1 yêu cầu `GET /api/identity-service/probe` | **404** (tới được service), **không có 401**, không có `/auth/refresh`: đúng cửa sổ lệch 60 giây của Gateway |
| **135 giây** (thời gian đợi thực tế từ lúc đăng nhập; ≥130 giây) | 5 yêu cầu đồng thời cùng `GET /probe` | 5 × **401** (token cũ `…cd8JFA`), rồi **đúng một** `POST /auth/refresh` → 200 (không `Authorization`), rồi 5 × `GET /probe` gửi lại với token mới `…ccHPjA` → 404. Tổng cộng 11 yêu cầu, **1 lệnh refresh** |
| Sau đó | Kiểm trạng thái | `authenticated`, bản ghi `localStorage` còn, vẫn ở `/nha-hang/ho-so`, không về `/dang-nhap`, không hiện thông báo |

Lưu ý: yêu cầu thử là `GET /probe` (đường không tồn tại, Gateway vẫn đòi token) gửi bằng mô-đun `http` của ứng dụng đang chạy, vì trang giữ chỗ chưa gọi API có token. Trong lúc đợi không sửa tệp nguồn nào (tránh Vite tải lại trang và làm mới token ngoài ý muốn).

**Nhắc sinh viên: trả TTL về `15m`** (bỏ biến `APP_SECURITY_ACCESS_TOKEN_TTL`, khởi động lại identity-service).

---

# US6 (T086–T088) và US7 (T089–T093)

Ngày: 2026-11-18. Backend 002 thật (Gateway 8080, identity-service TTL 15 phút). Dùng lại tài khoản cũ: `dk.moi2@example.com` (khách hàng, id 53), `dk.doitac1@example.com` (chủ nhà hàng, id 57), `admin@giaodoan.local` (quản trị, id 1). Hai "trình duyệt" A và B là hai ngữ cảnh Playwright riêng (localStorage riêng). Mọi "mạng lỗi" là `route.abort()` hoặc `route.fulfill(503)` của Playwright, không tắt dịch vụ.

## Kiểm tự động

- T086 `accessMatrix.test.ts`: 31 test, **xanh ngay** (hồi quy, không phải sửa logic).
- T089 `logout.test.ts`: 19 test, đỏ trước (18 đỏ vì chưa có `logout`), xanh sau khi viết `logout()`. Kiểm đột biến: bỏ bước xóa phiên ở máy trước khi gọi máy chủ thì 9 test đỏ.
- Toàn bộ: 16 tệp, 262 test xanh.

## T087: ma trận 4×3 (đo bằng Playwright, 1280px, đăng nhập bằng form thật)

| Người xem | `/` | `/nha-hang/ho-so` | `/quan-tri/tong-quan` |
|-----------|-----|-------------------|------------------------|
| Chưa đăng nhập | Trang chủ khách ("Đăng nhập, Đăng ký") | `/dang-nhap`, `from` = `/nha-hang/ho-so` | `/dang-nhap`, `from` = `/quan-tri/tong-quan` |
| CUSTOMER | Trang chủ, thanh trên "tên · Đăng xuất" | "Bạn không có quyền vào trang này" tại chỗ | như bên trái |
| MERCHANT | Trang chủ, "tên · Chủ nhà hàng · Đăng xuất" | "Hồ sơ quán" | "không có quyền" tại chỗ |
| ADMIN | Trang chủ, "tên · Quản trị viên · Đăng xuất" | "không có quyền" tại chỗ | "Tổng quan quản trị" |

Thêm: `roles` sửa thành `[]` trong `localStorage` (tài khoản khách hàng): `/` hiện như người đã đăng nhập (tên, "Đăng xuất"); `/nha-hang/ho-so` và `/quan-tri/tong-quan` đều "không có quyền". Tự sửa `roles` thành `["ADMIN"]`: giao diện cho vào `/quan-tri/tong-quan` (thanh trên ghi "Quản trị viên") nhưng claim `roles` trong access token vẫn là `["CUSTOMER"]`. **Chưa chứng minh được "yêu cầu thật bị từ chối"**: identity-service và Gateway chưa có endpoint nào đòi vai trò `ADMIN` (không có `role-rules` theo `gateway-delta.md`), nên không có yêu cầu nào để bị từ chối; Gateway chỉ lấy vai trò từ claim của token, không từ `localStorage`. Mở thẳng `/nha-hang/ho-so` khi chưa đăng nhập rồi đăng nhập: merchant quay lại đúng trang; khách hàng mở `/quan-tri/tong-quan` rồi đăng nhập vào `/`; admin mở `/nha-hang/ho-so` rồi đăng nhập vào `/quan-tri/tong-quan` (đã kiểm ở US5).

## T088: ảnh US6 (đã mở xem; cặp 390 và 1280)

`khong-co-quyen-*` (khách hàng mở `/quan-tri/tong-quan`), `khong-tim-thay-*` (đường lạ), `loi-bat-ngo-*` (`RouteErrorPage`, tạo bằng cách chặn tải mô-đun của trang dev nên route lazy ném lỗi; không sửa mã để ném lỗi thử nên không cần gỡ).

Điểm chưa tốt và xử lý:
- "Không có quyền": (1) không cho biết đang đăng nhập bằng tài khoản nào, "Về trang của bạn" khó hiểu; (2) đoạn mô tả lặp ý với tiêu đề. **Đã sửa**: thêm dòng "Đang đăng nhập: <tên> (<vai trò>)" và rút mô tả còn "Hãy quay về trang dành cho tài khoản của bạn."; chụp lại. (3) Trang không có thanh trên như các khung khác, logo nằm trong thẻ: chưa sửa.
- "Không tìm thấy": (1) thanh trên có nút "Đăng ký" tô cam và nút "Về trang chủ" tô cam, hai nút chính cùng màn hình (vi phạm "một hành động chính"); do thanh trên của khung khách (đã duyệt từ giai đoạn A), **chưa sửa**, chờ sinh viên quyết. (2) Không có gợi ý nào ngoài "Về trang chủ". (3) Ở 1280 nội dung chỉ chiếm góc trái trên, phần còn lại trống.
- "Lỗi bất ngờ": (1) không có logo hay thanh trên; (2) không có mã tham chiếu (lỗi dựng giao diện không có `traceId`); (3) ở 1280 nội dung căn giữa trong khi trang 404 căn trái. Chưa sửa, chấp nhận được.

## T092: kiểm tay US7

| Mục | Kết quả | Bằng chứng |
|-----|---------|------------|
| Đăng xuất ở `/` (A), B vẫn đăng nhập | Đạt | A: bấm "Đăng xuất" → ngay lập tức `localStorage` rỗng, thanh trên "Đăng nhập, Đăng ký", vẫn ở `/`, không `from`. B (cùng tài khoản) tải lại vẫn "Phạm Thử Hai · Đăng xuất", `localStorage` còn |
| `refresh_tokens.revoked_at` | Đạt | tài khoản 53: refresh token của A (id 145, hash SHA-256 của token A) `revoked_at` = 2026-11-18 09:31:45; của B (id 146) `revoked_at` rỗng |
| Token cũ của A bị Gateway từ chối ngay | Đạt (3/4 lần chạy); xem điểm chưa chắc | chụp access token trước khi bấm: `GET /api/identity-service/probe` với token đó: trước 404, sau đăng xuất **401** (cả ở 0,3 / 0,7 / 1,5 / 3 giây sau, và bằng API thuần). `POST /auth/refresh` với refresh token của A → 401 `INVALID_REFRESH_TOKEN`. Log mạng: một `POST /auth/logout` kèm `Bearer` đã chụp → 204 |
| A tải lại, mở tab mới, quay lại | Đạt | cả ba: thanh trên "Đăng nhập, Đăng ký" |
| Đăng xuất ở khu cần đăng nhập | Đạt | merchant ở `/nha-hang/ho-so` → `/dang-nhap`, `history.state.usr.from` = `null`; admin ở khu quản trị: cũng `/dang-nhap`, không `from` (390 và 1280); khách hàng ở trang "không có quyền" tại `/quan-tri/tong-quan` → `/dang-nhap`, không `from` |
| Đăng nhập tài khoản khác ngay sau đó | Đạt | sau khi merchant đăng xuất, đăng nhập `dk.moi2` → `/` (không về `/nha-hang/ho-so`); sau khi khách hàng đăng xuất ở `/quan-tri/tong-quan`, đăng nhập `dk.doitac1` → `/nha-hang/ho-so` |
| Hai tab cùng trình duyệt | Đạt, có lưu ý | tab 1 ở `/nha-hang/ho-so` đăng xuất → `/dang-nhap` không `from`; tab 2 cũng về `/dang-nhap` nhưng **có** `from` = `/nha-hang/ho-so` (xem điểm chưa chắc) |
| Mạng lỗi khi đăng xuất | Đạt | `route.abort` ở `/`: phiên ở máy xóa ngay, ở lại `/`, thông báo "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng" (tông thông tin), 1 yêu cầu logout, nút X đóng được. 503 ở khu cần đăng nhập: `/dang-nhap`, không `from`, thông báo hiện ở trang đăng nhập |
| Bàn phím | Đạt | Tab: logo → "Đăng xuất"; Enter hai lần liên tiếp chỉ 1 yêu cầu `POST /auth/logout`; về `/dang-nhap`, `localStorage` rỗng |

Thông báo "chưa xác nhận" dùng tông thông tin (cùng quyết định của sinh viên cho thông báo hết hạn), không phải đỏ.

## T093: ảnh US7 (đã mở xem; cặp 390 và 1280)

`thanh-tren-co-dang-xuat-{khach-hang,nha-hang,quan-tri}-{390,1280}.png`, `dang-xuat-chua-xac-nhan-{390,1280}.png` (ở `/`), `dang-xuat-chua-xac-nhan-dang-nhap-{390,1280}.png` (ở `/dang-nhap`), `dang-xuat-o-trang-chu-1280.png`.

Điểm chưa tốt và xử lý:
1. **Đã sửa**: ở 390px tên bị cắt còn khoảng 5 ký tự ("Lê Chủ Qu…", "Quản trị vi…") vì nút "Đăng xuất" rộng 117px. Gom ba khối trùng lặp thành `AccountBar`; ở màn hẹp tên xuống tối đa 2 dòng và ẩn dòng vai trò. Đo: chiều cao thanh trên 61px ở cả ba khung và hai cỡ, tên không bị cắt, không tràn ngang.
2. Thông báo "chưa xác nhận" dài, bốn dòng ở 390px (câu do spec quy định). Chưa sửa.
3. Ở `/` khách hàng, thanh trên (khi chưa đăng nhập) vẫn có nút "Đăng ký" tô cam nên thông báo xanh nằm giữa hai thứ cùng nổi bật; chưa sửa (xem mục "không tìm thấy").
4. Tên khách hàng ở thanh trên không có vai trò, còn khu chủ nhà hàng và quản trị có; nhất quán với `ui-routes.md`.


---

# Sửa nhỏ đồng bộ tab, vụ token cũ qua Gateway, T094–T098

Ngày: 2026-11-18. Backend 002 thật (identity-service TTL 15 phút). Dùng lại tài khoản cũ: `dk.moi2@example.com`, `dk.doitac1@example.com`, `dk.doitac2@example.com`, `admin@giaodoan.local`; không tạo tài khoản mới.

## Sửa nhỏ: tab khác xóa bản ghi phiên thì chuyển `/dang-nhap` KHÔNG kèm `from`

- Sự kiện `storage` báo bản ghi bị xóa (đăng xuất hoặc hết phiên ở tab khác): tab này về `anonymous` và bật `loggingOut` tạm, nên `RequireAuth` không đặt `from`.
- **Bản đầu chưa đủ.** Test đơn vị xanh nhưng kiểm tay trên trình duyệt thật vẫn thấy tab 2 nhận `from`: cờ tự tắt sau một macrotask quá sớm, lần render thứ hai của `RequireAuth` đặt lại `from` trước khi React Router chuyển trang xong. Test đơn vị không có React nên không bắt được. Sửa: cờ tắt bằng `releaseCrossTabLogout()` do `GuestOnly` gọi khi trang đăng nhập đã hiện, dự phòng tự tắt sau 5 giây (tab không ở khu cần đăng nhập thì không có chuyển trang). `releaseCrossTabLogout()` không đụng cờ của lần đăng xuất chủ động (do `logout()` quản).
- Test (`sessionStore.crossTab.test.ts`): đỏ trước (2 test đỏ), sau khi đổi thiết kế đỏ lần hai (4 test), xanh: cờ bật ngay sau sự kiện và `decideAccess` trả `keepFrom: false`; vẫn bật sau một macrotask; `releaseCrossTabLogout()` tắt cờ rồi `keepFrom: true`; dự phòng 5 giây (đồng hồ giả); không tắt nhầm cờ của `logout()`; sự kiện khóa khác hoặc thêm/đổi bản ghi hoặc đã `anonymous` không bật cờ.
- Kiểm tay (390 và 1280): tab 1 đăng xuất ở `/nha-hang/ho-so` → tab 2 về `/dang-nhap` với `from` = `null`; đăng nhập `dk.moi2` ở tab 2 vào `/` (không về `/nha-hang/ho-so`). Bản ghi bị xóa bằng `localStorage.removeItem` ở tab khác (giả lập hết phiên) → cũng `from` = `null`. Sau đó mở `/quan-tri/tong-quan` khi chưa đăng nhập → `from` = `/quan-tri/tong-quan` (cờ đã tắt, hành vi thường trở lại).
- Tài liệu đã cập nhật: `contracts/ui-routes.md` (mục 2 và 3), `data-model.md` (cờ `loggingOut` và sơ đồ trạng thái), `contracts/api-client.md` (mục 4), `research.md` D6, `quickstart.md` (US7).
- **Đánh đổi:** hết phiên phát hiện ở tab khác thì tab này không quay lại trang đang dở sau khi đăng nhập lại. Không phân biệt được đăng xuất với hết phiên ở tab khác chỉ bằng sự kiện `storage`, nên chọn an toàn cho máy dùng chung. Tab tự phát hiện hết phiên (401 sau làm mới) vẫn giữ `from`.

## Vụ "token cũ của A vẫn qua Gateway sau đăng xuất" (lượt trước)

Nhật ký mạng của lần chạy đầu **không còn** (bộ lắng nghe cấp trang hôm đó không ghi được gì). Chạy lại kịch bản có đo thời gian: hai ngữ cảnh A và B cùng tài khoản `dk.moi2`, A thăm dò bằng access token đã chụp ngay trước khi bấm, bấm "Đăng xuất", rồi lặp `GET /api/identity-service/probe` với token cũ cách nhau khoảng 40 ms trong 3 giây (6 lần chạy, mỗi lần 40 lần thử). Ghi mốc gửi yêu cầu `POST /auth/logout`, mốc nhận 204, và kết quả từng lần thử (ms kể từ đầu mỗi lần chạy):

| Lần | Gửi logout | Nhận 204 | Lần thử cuối trả 404 (xong lúc) | Lần thử đầu trả 401 (gửi lúc) |
|-----|-----------|----------|----------------------------------|-------------------------------|
| 1 | 4291 | 4381 | 4384 | 4434 |
| 2 | 4130 | 4286 | 4280 | 4329 |
| 3 | 5237 | 5354 | không có 404 nào sau khi bấm | 5301 |
| 4 | 5212 | 5308 | không có | 5270 |
| 5 | 5144 | 5197 | không có | 5163 |
| 6 | 5049 | 5177 | 5122 | 5162 |

Trong cả 6 lần, mọi yêu cầu trả 404 đều được gửi trước khi `POST /auth/logout` trả 204 (thăm dò tuần tự, mỗi lần mất khoảng 50 ms; lần 1 yêu cầu 404 cuối xong sau mốc 204 chỉ 3 ms nên đã được gửi và Gateway kiểm trước đó), còn yêu cầu đầu tiên gửi sau mốc 204 luôn trả 401. Lần 3, 4, 5 không có yêu cầu 404 nào sau khi bấm (đã 401 ngay từ lần thăm dò đầu). Không thấy độ trễ đồng bộ blacklist nào. Thêm 3 lần chạy kịch bản đầy đủ và một thử bằng API thuần (`curl`): đều 401 ngay sau 204.

**Kết luận:** 9 lần thử không tái hiện được. **Không phải độ trễ đồng bộ blacklist** (độ trễ sẽ cho 404 SAU khi 204 về; không lần nào có). Lần chạy đầu bất thường vẫn chưa giải thích được; log của nó bị mất nên không đối chiếu được yêu cầu 404 nằm trước hay sau 204. Trong lần đó refresh token của A đã bị thu hồi trong DB (nên `POST /auth/logout` tới được identity-service) nhưng access token cũ vẫn qua, khớp với hai giả thuyết chưa phân biệt được: (a) lần ghi `auth:blacklist:{jti}` vào Redis thất bại hoặc bị bỏ lỡ đúng lần đó; (b) yêu cầu đăng xuất đi bằng một access token khác token đã chụp. Giả thuyết (b) phía frontend đã loại trừ bằng log (mọi lần chạy sau: `Bearer` của logout trùng token đã chụp). Không có bằng chứng cho lỗi ổn định; ghi là "một lần bất thường, chưa kết luận lỗi thật". Nếu tái hiện thì xem nhật ký identity-service quanh `auth:blacklist`.

## T094: lint, tsc, test, build, quét màu

- `npm run lint`: 0 cảnh báo. `npx tsc -b`: đạt (mã thoát 0). `npm test`: **16 tệp, 270 test xanh**. `npm run build`: đạt, JS 599,20 kB (gzip 191,24 kB), vẫn cảnh báo chunk >500 kB.
- Quét màu (PowerShell, cùng lệnh và mẫu của T027, loại `href="#..."`): `$dirs = 'frontend\src\components','frontend\src\dev','frontend\src\layouts','frontend\src\features' | Where-Object { Test-Path $_ }` rồi `Get-ChildItem $dirs -Recurse -File | Select-String -Pattern '#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{4}|[0-9a-fA-F]{3})(?![0-9a-zA-Z_-])'`. **62 tệp, 0 giá trị màu thập lục phân; `rgb(`/`hsl(`/`oklch(`/`dark:`/`.dark`/`gradient`: 0.** Đối chứng `theme.css`: 34 kết quả. Quét thêm `app/`, `lib/`, `mocks/`, `test/`, `main.tsx`, `index.css`: 0. Không có vi phạm của Phase 3 trở đi.

## T095: build không lộ trang dev

Lệnh (PowerShell, `frontend\dist` hiện tại, 27 tệp):
1. Đối chứng `Get-ChildItem frontend\dist -Recurse -File | Select-String -Pattern 'Giao Nhanh' -SimpleMatch`: **2 kết quả** (có, quét đúng).
2. `… | Select-String -Pattern 'thanh-phan','DevComponentsPage' -SimpleMatch`: **0**.
3. Tên 14 quán và món mẫu đọc từ `frontend/src/mocks/restaurants.ts` (6) và `dishes.ts` (8) bằng `Select-String`, quét từng tên: **0 trong 14**. Quét thêm `khach.thu`, `dk.moi`, `dk.doitac`, `Matkhau123`: 0.
4. `npm run preview` (cổng 4173) mở `/dev/thanh-phan` và `/dev`: trang "Không tìm thấy trang" (404 của ứng dụng), không có nội dung trang dev; `/dang-nhap` vẫn chạy.

## T096: bảo mật phía frontend và FR-026 (Grep trên `frontend/src/`, loại tệp test)

- `console.*`: **không có chỗ nào**. `atob`, `btoa`, `document.cookie`, `sessionStorage`, `history.pushState/replaceState`: không có. `JSON.parse` chỉ ở `sessionStore.readStoredRecord` (bản ghi phiên, không phải token). Không có mã giải mã JWT. (Việc giải mã `exp - iat` ở T084 chỉ nằm trong script kiểm tay, không trong mã ứng dụng.)
- `localStorage.setItem`: một chỗ (`sessionStore.setSession`), khóa duy nhất `giaodoan.session.v1` chứa `{ v, refreshToken, user }` (đã kiểm ở trình duyệt: không có access token, không có mật khẩu, không có chuỗi giống JWT).
- Trạng thái điều hướng: chỉ `from` (`pathname/search/hash`) và `registered: { email }` (email, không bí mật); `useLogout` không đặt state; mật khẩu và token không bao giờ vào `navigate`/URL. URL dựng: `${BASE}/...` cố định trong `authApi.ts`, `new URL` chỉ đọc `VITE_API_BASE_URL`; không có token trong chuỗi truy vấn.
- Đồng hồ: không có `Date.now()`. `performance.now()` chỉ ở `useCountdown` (đồng hồ đơn điệu, tính từ giờ máy chủ). `new Date(isoUtc)` chỉ để định dạng hiển thị (`lib/format.ts`).
- FR-026 (tiền, tồn kho, hạn mức): chỉ có `formatMoney` (định dạng, `Math.round`) và phần trăm giảm hiển thị trong `PriceTag` (`Math.floor((1 - amount / originalAmount) * 100)`); `useCountdown` tính giây còn lại để hiển thị. Không có phép cộng, nhân, trừ nào quyết định số tiền phải trả, tồn kho hay hạn mức. Kết quả: **đạt, không vi phạm**.

## T097: đo SC-009 bằng `browser_evaluate` (390px và 1280px)

Hàm đo chạy trong trang: (a) `scrollWidth <= clientWidth`; (b) mọi `button`, `a`, `input`, `select`, `textarea`, `[role=button]` hiển thị có rộng và cao ≥44px (liên kết `display: inline` giữa dòng chữ được miễn); (c) không phần tử chữ nào dưới 12px, và `p`, `label`, `input`, `button`, `li` không dưới 14px. Trang: `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (cả trạng thái lỗi từng ô), `/` (khách và khách hàng), `/nha-hang/ho-so`, `/quan-tri/tong-quan`, "không có quyền", "không tìm thấy", `/dang-nhap` (sai mật khẩu, hết hạn), "khôi phục thất bại", `/dev/thanh-phan` (bản dev). 15 trang × 2 cỡ = 30 lượt.

Lần đo đầu: **không có cuộn ngang ở lượt nào**. Vi phạm thật: liên kết logo "Giao Nhanh" cao 28 px (thanh trên) và 32 px (trang xác thực, "không có quyền") ở **mọi** trang; nhãn vai trò dưới tên (`p`, 12px) ở khung chủ nhà hàng và quản trị ở 1280px.

Đã sửa: (1) logo thành `inline-flex min-h-11` (vùng bấm 44px; ba chỗ 2xl thêm `-my-1.5` để bố cục giữ nguyên 32px, đo lại: `form` ở `/dang-nhap` không dịch); thanh trên vẫn 61px. (2) nhãn vai trò thành 14px (`text-sm`), thanh trên vẫn 61px. Đo lại toàn bộ: **0 vi phạm** ở mọi trang của người dùng cuối.

Ngoại lệ còn lại (chỉ ở trang dev `/dev/thanh-phan`, không phải trang của người dùng cuối): (1) ba nút "Duyệt", nút "Xóa" và "Chạy lại đếm ngược" cao 36 px vì là kích thước `sm` mà `design-tokens.md` mục 10 quy định chỉ cho khu chủ nhà hàng và quản trị trên máy tính; trang dev hiển thị chúng ở cả 390px để duyệt. (2) dòng "Mã tham chiếu: a1b2c3d4" 12px là chữ phụ (SC-009 cho phép ≥12 px). Hai ngoại lệ không đổi.

| Trang | 390px | 1280px |
|-------|-------|--------|
| `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (ban đầu, lỗi từng ô) | Đạt | Đạt |
| `/dang-nhap` (sai mật khẩu, thông báo hết hạn) | Đạt | Đạt |
| `/` (khách, khách hàng) | Đạt | Đạt |
| `/nha-hang/ho-so`, `/quan-tri/tong-quan` | Đạt | Đạt |
| "Không có quyền", "không tìm thấy", "khôi phục thất bại" | Đạt | Đạt |
| `/dev/thanh-phan` (dev) | Đạt, ngoại lệ ghi trên | Đạt, ngoại lệ ghi trên |

Ảnh sau sửa: `kiem-vung-bam-dang-nhap-{390,1280}.png`, `kiem-vung-bam-nha-hang-{390,1280}.png` (đã mở xem: trang không đổi hình dạng so với trước; logo vẫn như cũ).

## T098: chạy `quickstart.md` mục 4 với backend thật, 390px và 1280px

Kết quả đo bằng Playwright (không có giả lập backend; "mạng lỗi", 429 và 503 là `route.abort`/`route.fulfill` hoặc làm cạn token thật của Gateway):

| Mục | 390 | 1280 | Bằng chứng |
|-----|-----|------|------------|
| US1 `/dev/thanh-phan` đủ thành phần, không "Món 1"/"Lorem ipsum" | Đạt | Đạt | h1 "Thành phần giao diện: Giao Nhanh"; không có chuỗi mẫu rác |
| US1 build, preview, quét `dist/`, quét màu | Đạt | | T094, T095 |
| US2 ba vai trò đăng nhập | Đạt | Đạt | `/` "Phạm Thử Hai", `/nha-hang/ho-so`, `/quan-tri/tong-quan` |
| US2 sai mật khẩu, email không tồn tại | Đạt | Đạt | cùng "Email hoặc mật khẩu không đúng"; mật khẩu rỗng, con trỏ ở mật khẩu, email giữ |
| US2 tài khoản khóa | Đạt | Đạt | `dk.doitac2` `LOCKED`: "Tài khoản đã bị khóa" (mật khẩu được GIỮ, vì không phải sai thông tin; đã trả `ACTIVE`) |
| US2 form trống/sai định dạng | Đạt | Đạt | 0 yêu cầu POST; con trỏ ở ô lỗi đầu tiên |
| US2 đã đăng nhập mở ba trang khách | Đạt | Đạt | về khu mặc định, cả ba vai trò |
| US2 khu cần đăng nhập khi chưa đăng nhập; quay lại đúng trang | Đạt | Đạt | `/dang-nhap`, không `TypeError` hay lỗi console; `from` đúng |
| US2 429 | Đạt | Đạt | làm cạn token Gateway (10/giây, dồn 20) rồi bấm gửi bằng giao diện: "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút", ô được giữ, nút mở lại, không mã tham chiếu. 60 lần gửi bằng giao diện (khoảng 2,7/giây) không gây 429. Ảnh `gioi-han-tan-suat-*` |
| US3 lỗi từng ô, 409 email và SĐT, bấm đúp | Đạt | Đạt | 4 lỗi đúng chữ, 0 POST; 409: hai lỗi dưới đúng ô, ô giữ nguyên, mật khẩu xóa kèm một đoạn nhắc, đúng 1 POST khi bấm đúp |
| US3 đăng ký hợp lệ, StrictMode, tải lại | **Chưa chạy lại** | | Đã kiểm ở lượt US3 (T069) với tài khoản `dk.moi1…dk.banphim`; lần này không tạo tài khoản mới theo yêu cầu "dùng lại tài khoản cũ"; có test đơn vị `useRegisteredNotice` |
| US4 `/dang-ky-doi-tac` | Đạt (lỗi, nhãn, ô) | Đạt | 4 ô, nhãn "Họ và tên chủ quán", đoạn giới thiệu; đăng ký hợp lệ chưa chạy lại như trên |
| US5 tải lại, tab mới, `localStorage`, JSON hỏng, mạng lỗi + "Thử lại" | Đạt | Đạt | không hiện form khi tải lại; một khóa, không token/JWT; JSON hỏng về chế độ khách; 1 lệnh refresh, bản ghi giữ, "Thử lại" thành công |
| US5 tự gia hạn, token hết hạn thật | Đạt | | T084 (TTL 1 phút, đợi 135 giây, 5 yêu cầu → 1 refresh) |
| US6 ma trận 4×3 | Đạt | Đạt | đúng bảng ở cả hai cỡ |
| US7 đăng xuất ở `/` và ở khu cần đăng nhập; hai tab; mạng lỗi | Đạt | Đạt | `from` = `null`; tab 2 `from` = `null` sau sửa nhỏ; thông báo "chưa xác nhận" |
| SC-003 lỗi máy chủ luôn hiện | Đạt | Đạt | 401, 403 khóa, 409, 429, mạng, timeout (`ERR_TIMED_OUT` → "Hệ thống phản hồi quá chậm"), 503 và 500 giả bằng `route.fulfill` kèm `traceId` → "Hệ thống đang bận, vui lòng thử lại sau" + "Mã tham chiếu"; mọi ô được giữ kể cả mật khẩu |
| SC-008 bấm đúp | Đạt | Đạt | đăng nhập: 1 POST; đăng ký: 1 POST |
| Bàn phím `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`, trang giữ chỗ | Đạt | Đạt | Tab: logo → ô → ô… → "Hiện mật khẩu" → nút gửi → liên kết; Space bật/tắt hiện mật khẩu (`password` ↔ `text`); Enter gửi; ở trang giữ chỗ Tab: logo → "Đăng xuất", Enter hai lần chỉ 1 `POST /auth/logout`; vòng focus 2px (Chrome báo 1,6px do làm tròn hiển thị) |

Đối chiếu checklist mục 11.4 của `docs/frontend-quy-luat-giao-dien.md` (từng trang đã xem ảnh trong `giai-doan-b/`): đúng một hành động chính nổi bật ở mọi màn hình **trừ** "Không tìm thấy" và `/` khi chưa đăng nhập (thanh trên có "Đăng ký" tô cam, trang có thêm nút cam) (điểm chưa chắc đã báo; chờ sinh viên quyết); chữ phụ ≥12, chữ nội dung ≥14 (T097); màu chỉ ở `theme.css` (T094); lề trái thẳng hàng trong từng trang; không có thống kê 3 thẻ, gradient hay kính mờ; nhãn trạng thái theo `status.ts`. Mục mật độ (danh sách quán) chưa áp dụng ở tính năng này.

### Đối chiếu SC-001…SC-010

| SC | Trạng thái | Căn cứ |
|----|-----------|--------|
| SC-001 (đăng ký rồi đăng nhập lần đầu dưới 2 phút, không hướng dẫn) | **Cần sinh viên** | cần người thật bấm giờ; xem hướng dẫn bên dưới |
| SC-002 (đăng nhập tới trang đúng vai trò dưới 3 giây) | **Cần sinh viên** | đo trong tab Network, ba lần mỗi vai trò; xem hướng dẫn bên dưới |
| SC-003 (100% lỗi máy chủ của đăng nhập và đăng ký hiện cho người dùng) | Đạt | bảng trên |
| SC-004 (tải lại hoặc tab mới giữ đăng nhập) | Đạt | nhiều lần ở T084, US5, T098; không lần nào mất phiên trong thời hạn |
| SC-005 (dùng quá 15 phút không phải nhập lại mật khẩu; thao tác hết hạn được thực hiện lại) | Đạt | T084: TTL 1 phút, 135 giây, 5 yêu cầu đồng thời → 1 refresh → thành công |
| SC-006 (sau đăng xuất không dùng lại được phiên cũ; thiết bị khác không đổi) | Đạt (một lần bất thường chưa giải thích, xem mục token cũ) | T092 và 6 lần đo ở trên: 6/6 token cũ bị từ chối ngay sau 204; B không đổi |
| SC-007 (4 loại truy cập × 3 khu đúng bảng) | Đạt | ma trận ở cả hai cỡ; 31 test `accessMatrix` |
| SC-008 (bấm đúp chỉ một yêu cầu) | Đạt | đăng nhập, đăng ký, đăng xuất |
| SC-009 (390px và 1280px, không cuộn ngang, vùng bấm ≥44px, chữ ≥14/≥12) | Đạt | T097 (ngoại lệ trang dev ghi rõ) |
| SC-010 (duyệt nền móng bằng ảnh thật trước khi dựng trang xác thực) | Đạt | giai đoạn A đã được sinh viên duyệt (T032) trước khi làm Phase 3 |

## Điểm chưa chắc sau T094–T098

1. SC-001 và SC-002 chưa có số đo (cần sinh viên). T098 chưa đánh `[X]`.
2. Đăng ký hợp lệ (US3, US4) chưa chạy lại ở lượt này (không tạo tài khoản mới); đã có bằng chứng từ lượt US3/US4.
3. Một lần token cũ vẫn qua Gateway (xem trên): chưa kết luận lỗi thật, không tái hiện.
4. Hai nút cam trên "Không tìm thấy" và `/` khi chưa đăng nhập (nút "Đăng ký" ở thanh trên).
5. Sửa nhỏ đồng bộ tab suýt không đạt vì test đơn vị không thấy vòng render của React: nên coi kiểm tay trình duyệt là bắt buộc cho các chỗ liên quan chuyển trang.
6. `restoreSession` vẫn tin `user` trong `localStorage` (vai trò sửa tay mở được giao diện; Gateway dùng claim của token).

## Việc sinh viên cần làm tay để hoàn tất T098

**SC-001 (bấm giờ, người thật):**
1. Bật Gateway, identity-service (TTL 15 phút), `cd frontend; npm run dev`. Mở trình duyệt ở **cỡ 390px** (DevTools, chế độ thiết bị 390 rộng) hoặc điện thoại cùng mạng nội bộ.
2. Chọn người thử (sinh viên hoặc người khác, **không hướng dẫn**; ghi rõ là ai và đã từng thấy giao diện chưa). Chuẩn bị email và số điện thoại **chưa dùng** (ví dụ `thu.sc001@example.com`, `0900000501`); sẽ tạo thêm một tài khoản.
3. Bắt đầu bấm giờ khi trang `/dang-ky` hiện ra. Người thử tự đăng ký, tự đăng nhập bằng tài khoản vừa tạo.
4. **Dừng** khi thấy trang khu vực sau đăng nhập (trang `/` với "Xin chào" và tên). Ghi: số giây; có phải hỏi cách làm không; số lần nhập sai hoặc lỗi gặp; điều người thử khựng lại. Đạt khi dưới 120 giây và không hỏi cách làm. Nên làm ít nhất một lần, tốt nhất ba lần (ba tài khoản khác nhau).

**SC-002 (Network):**
1. Chrome DevTools, tab Network, bật Preserve log, lọc `login`. Cỡ cửa sổ 1280 hoặc 390.
2. Với mỗi vai trò, ba lần: khách hàng `dk.moi2@example.com` / `Matkhau123`, chủ nhà hàng `dk.doitac1@example.com` / `Matkhau123`, quản trị `admin@giaodoan.local` / `Admin@123`. Đăng xuất và xóa Network giữa các lần. Nhập sẵn email và mật khẩu, **không tính thời gian nhập**.
3. Bấm giờ từ lúc **bấm "Đăng nhập"** đến lúc **trang đích hiện** (thấy tiêu đề trang). Cách làm gợi ý: ghi màn hình (Win+Alt+R hoặc OBS) rồi đếm khung hình, hoặc xem mốc bắt đầu của yêu cầu `login` trong Waterfall tới mốc yêu cầu `…/auth/login` kết thúc cộng thời gian dựng trang. Ghi số lớn nhất của mỗi vai trò. Đạt khi dưới 3 giây ở mạng bình thường.
4. Ghi các số vào bảng trong mục này của `ghi-chu.md` (tôi không đo thay và không điền số).

Sau khi có số, báo tôi để đánh `[X]` T098 và đóng bảng SC.

---

# Đóng T098: số đo SC-001 và SC-002 của sinh viên (ghi nguyên số, 2026-11-19)

Hai số đo do **sinh viên tự đo bằng tay**; tôi không đo thay, không sửa số.

## SC-001 (bấm giờ, người thật)

- **Người thử:** chính sinh viên, **đã thấy giao diện trước, nên là người đã quen**. Vì vậy đây là **kết quả tham khảo, không phải bằng chứng với người lạ** (SC-001 gốc nói "khách mới, không cần hướng dẫn").
- **Tổng thời gian:** **35,97 giây** (từ lúc mở `/dang-ky` tới lúc thấy trang khu vực sau đăng nhập).
- Không hỏi ai, tự làm một mình, không có lỗi, không có chỗ khựng nào.
- **Kết luận:** đạt (dưới 120 giây), kết quả tham khảo.

## SC-002 (đăng nhập tới trang đích, đo trong tab Network)

| Vai trò (tài khoản) | Số đo của sinh viên (mỗi số là một lần đo duy nhất) |
|---------------------|---------------------|
| Khách hàng (`dk.moi2`) | 1,65 giây |
| Chủ nhà hàng (`dk.doitac1`) | 1,5 giây |
| Quản trị (`admin`) | 1,5 giây |

- **Kết luận:** đạt (dưới 3 giây).
- Sinh viên xác nhận (2026-11-19): **mỗi số là một lần đo duy nhất** cho mỗi vai trò, không phải số lớn nhất của ba lần. Quickstart mục SC-002 yêu cầu ba lần mỗi vai trò, nên đây là bằng chứng mỏng hơn mô tả: một mẫu mỗi vai trò, vẫn dưới 3 giây với biên rộng (1,5–1,65 giây). Giữ nguyên số của sinh viên.

## Bảng SC-001…SC-010 sau khi đóng

| SC | Trạng thái |
|----|-----------|
| SC-001 | **Đạt (tham khảo)**: 35,97 giây, người đã quen giao diện |
| SC-002 | **Đạt**: 1,65 / 1,5 / 1,5 giây (một lần đo mỗi vai trò) |
| SC-003 … SC-010 | Đạt, như bảng ở mục T098 phía trên (SC-006 còn ghi chú một lần bất thường chưa giải thích) |

T098 được đánh `[X]`. Điểm chưa chắc còn lại: xem mục "Điểm chưa chắc sau T094–T098" phía trên.
