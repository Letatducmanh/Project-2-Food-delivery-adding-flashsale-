# Đặc tả use case chi tiết – Phần 2: Tài khoản và đối tác

> Phần 2/5 của `claude/dac-ta-use-case-chi-tiet.md` (đọc phần 1 trước: quy ước, bảng đối chiếu ĐC, điểm mở ĐM, danh mục sự kiện). Cập nhật: 2026-11-09; **UC06, UC07, UC08 cập nhật 2026-11-17** theo quyết định phạm vi tính năng `002-tai-khoan` (nguồn: `claude/tinh-nang-002-tai-khoan-dau-vao.md`).
> Gồm: UC06, UC07 (UC07.1, UC07.2), C01, UC08, UC09, UC10, UC12, UC30, UC31, UC11, UC42.
> **Phạm vi tính năng `002-tai-khoan` (chốt 2026-11-17):** chỉ UC06 (giai đoạn 1), UC07 bước 1 (tạo tài khoản Merchant) và UC08 (đăng nhập, làm mới access token, đăng xuất). UC09, UC10, UC12, UC30 và C01 **không** nằm trong 002, làm thành tính năng riêng sau.

---

## UC06 – Đăng ký tài khoản khách hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai. Phụ: Dịch vụ Email (SMTP) – chỉ ở giai đoạn 2 |
| Mô tả | Khách vãng lai tạo tài khoản vai trò Khách hàng để đặt món |
| Ưu tiên, service | Must; identity-service (notification-service nhận `UserRegistered`) |
| Tiền điều kiện | Chưa đăng nhập; email chưa được dùng |
| Hậu điều kiện | Thành công: có `users` (vai trò `CUSTOMER` qua `user_roles`), mật khẩu đã băm BCrypt, trạng thái `ACTIVE` (giai đoạn 1) hoặc `UNVERIFIED` rồi `ACTIVE` sau C01 (giai đoạn 2). Thất bại: không tạo gì |
| Quan hệ | «include» C01 (chỉ giai đoạn 2) [ĐC-04] |

**Luồng chính (giai đoạn 1, đang làm):**
1. Khách vãng lai chọn "Đăng ký", nhập họ tên, email, số điện thoại, mật khẩu.
2. identity-service kiểm tra dữ liệu hợp lệ (email đúng định dạng và chưa dùng, số điện thoại chưa dùng, mật khẩu đủ mạnh), lưu mật khẩu băm BCrypt, tạo `users` trạng thái `ACTIVE` và gán vai trò Khách hàng.
3. identity-service ghi `outbox_events`; job phát `UserRegistered` lên `user-events`. notification-service nhận và tạo `user_contacts` (email, họ tên).
4. Hệ thống báo đăng ký thành công và chuyển sang đăng nhập (UC08). Đăng ký **không trả token** (chốt 2026-11-17); frontend gọi đăng nhập sau đó.

**Luồng chính (giai đoạn 2, khi làm C01):** bước 2 tạo tài khoản `UNVERIFIED`; sau bước 2 «include» C01 Xác thực email; khi C01 thành công, identity-service chuyển `ACTIVE`, rồi tới bước 4. Đăng nhập (UC08) từ chối tài khoản còn `UNVERIFIED`.

**Luồng thay thế / ngoại lệ:**
- 2a. Email hoặc số điện thoại đã được dùng: báo lỗi tại trường tương ứng, không tạo tài khoản.
- 2b. Dữ liệu không hợp lệ: báo lỗi theo từng trường (Bean Validation).
- E1. Kafka/outbox chậm: tài khoản vẫn tạo được; `UserRegistered` gửi sau khi job chạy. Nếu `user_contacts` chưa có, thông báo email đơn hàng bị trì hoãn (thông báo trong ứng dụng không bị mất vì `notifications` không có khóa ngoại tới `user_contacts`).

**Quy tắc nghiệp vụ:** vai trò Khách hàng; Admin không tự đăng ký (tài khoản nạp sẵn); người gọi không được tự chọn vai trò `ADMIN` (đăng ký chỉ tạo `CUSTOMER`, hoặc `MERCHANT` ở UC07); email lưu chữ thường (`ck_users_email_lc`).

**Ghi chú kỹ thuật:** `users.status` mặc định cột là `UNVERIFIED`, service đặt `ACTIVE` khi tạo (3A). Tuần 3 làm trong tính năng `002-tai-khoan`. Đường đăng ký phải là **đường công khai ở Gateway**: hiện `app.gateway.public-paths` chỉ có hai đường VNPay tạm, nên 002 phải thêm đường đăng ký (nếu không mọi yêu cầu bị 401). Còn chờ bước clarify của 002: thế nào là "mật khẩu đủ mạnh" (độ dài tối thiểu và tối đa, BCrypt cắt ở 72 byte), định dạng và tính bắt buộc của số điện thoại (cột DB cho phép NULL), một hay hai đường đăng ký (khách hàng, đối tác), và xác nhận chấp nhận việc báo "email đã được dùng" (2a).

---

## UC07 – Đăng ký đối tác nhà hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai. Phụ: Dịch vụ Email (giai đoạn 2) |
| Mô tả | Khách vãng lai tạo tài khoản Chủ nhà hàng và nộp hồ sơ quán (thông tin, loại hình, giấy tờ cơ sở) để Admin duyệt |
| Ưu tiên, service | Must; identity-service (bước 1) rồi restaurant-service (bước 2) |
| Tiền điều kiện | Chưa đăng nhập; email chưa được dùng |
| Hậu điều kiện | Thành công: có tài khoản `MERCHANT` `ACTIVE`; có `restaurants` với `approval_status = PENDING`, `owner_id` = id tài khoản, 1–2 `restaurant_cuisines`, các `restaurant_documents` trạng thái chờ duyệt. Hồ sơ không hoàn tất: tài khoản có nhưng chưa có quán (xem E2) |
| Quan hệ | «include» UC07.1 Khai báo thông tin nhà hàng; «include» UC07.2 Tải lên giấy tờ cơ sở; «include» C01 (giai đoạn 2) |

**Luồng chính:**
1. Khách vãng lai chọn "Đăng ký đối tác". Frontend hiển thị biểu mẫu hai bước: tài khoản, rồi hồ sơ nhà hàng. Frontend điều phối hai bước (QĐ8) [ĐC-09].
2. **Bước 1 – tài khoản.** Khách nhập họ tên chủ quán, email, số điện thoại, mật khẩu và bấm "Tiếp tục".
3. identity-service kiểm tra dữ liệu và email chưa dùng, tạo tài khoản vai trò Chủ nhà hàng `ACTIVE` (giai đoạn 1), phát `UserRegistered`.
4. (Giai đoạn 2) «include» C01 Xác thực email; identity-service kích hoạt tài khoản.
5. identity-service **không trả token** khi đăng ký (chốt 2026-11-17, phần 1 của ĐM-08). Frontend gọi đăng nhập (UC08) ngay sau bước 1 để lấy token, rồi gửi bước 2 qua Gateway kèm token để restaurant-service có `X-User-Id`. Nơi lưu token ở trình duyệt đã chốt (ĐM-08 phần 2, 2026-11-18, tính năng 003): access token trong bộ nhớ, refresh token và bản chụp người dùng ở `localStorage` (khóa `giaodoan.session.v1`).
6. **Bước 2 – hồ sơ.** «include» UC07.1 Khai báo thông tin nhà hàng: khách nhập tên quán, địa chỉ, số điện thoại quán, chọn **1–2 loại hình** trong 12 loại do restaurant-service cung cấp (`cuisine-types::all`).
7. «include» UC07.2 Tải lên giấy tờ cơ sở: giấy phép kinh doanh và giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm. Frontend kiểm tra định dạng (PDF, JPEG, PNG) và dung lượng (≤ 10 MB mỗi tệp).
8. Khách bấm "Gửi hồ sơ". restaurant-service kiểm tra đủ thông tin bắt buộc, đủ 1–2 loại hình, đủ hai loại giấy tờ, định dạng và dung lượng tệp; lưu tệp vào kho file (Docker volume); tạo `restaurants` (`approval_status = PENDING`, `operating_status = PAUSED`, `owner_id` = `X-User-Id`), `restaurant_cuisines` (`position` 1 là loại chính, 2 là phụ), `restaurant_documents`.
9. Hệ thống báo thành công và hồ sơ đang chờ Admin duyệt (UC31). Từ đây Chủ nhà hàng đăng nhập được nhưng chỉ xem trang trạng thái hồ sơ.

**Luồng thay thế / ngoại lệ:**
- 3a. Email/số điện thoại đã dùng: báo lỗi, ở lại bước 1.
- 8a. Thiếu giấy tờ, sai định dạng, quá dung lượng, chọn 0 hoặc quá 2 loại hình: báo lỗi từng mục, giữ dữ liệu đã nhập.
- 8b. Merchant đã có quán (`owner_id` duy nhất, QĐ4): từ chối, báo "tài khoản đã có nhà hàng".
- E1. Lưu tệp hoặc ghi DB ở bước 8 lỗi: không tạo `restaurants` nửa chừng (một giao dịch); báo lỗi để thử lại.
- E2. Khách đóng trình duyệt sau bước 3 khi chưa gửi hồ sơ: lần sau đăng nhập, Merchant thấy "hồ sơ chưa hoàn tất" và nộp lại bước 2 (không phải tạo lại tài khoản). Tuần 3 chỉ làm bước 1.

**Quy tắc nghiệp vụ:** mỗi Merchant đúng một nhà hàng; quán mới ở `PENDING` và tạm ngưng nhận đơn (`ck` chỉ cho quán đã duyệt được `OPEN`); loại hình là danh sách cố định 12 loại; giấy tờ cơ sở bắt buộc cả hai loại.

**Ghi chú kỹ thuật:** **phạm vi 002 chỉ gồm bước 1** (tạo tài khoản Merchant `ACTIVE`, phát `UserRegistered`); hồ sơ quán và giấy tờ (bước 2, restaurant-service) làm ở tính năng khác. Không có giao dịch xuyên hai database; tính nhất quán dựa vào bước 2 chạy sau bước 1 và có thể nộp lại. Giấy tờ chỉ upload và hiển thị cho Admin xem, không xử lý nội dung. Nộp lại sau khi bị từ chối: ĐM-09.

### UC07.1 Khai báo thông tin nhà hàng / UC07.2 Tải lên giấy tờ cơ sở
Là bước «include» của UC07 (bước 6 và 7). Dữ liệu: tên quán, địa chỉ (địa giới 2 cấp tỉnh/thành – phường/xã), số điện thoại, 1–2 loại hình; hai tệp giấy tờ. Không có luồng riêng.

---

## C01 – Xác thực email (use case con dùng chung)

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: tác nhân của use case gốc (Khách vãng lai ở UC06, UC07; Người dùng đã đăng ký ở UC09). Phụ: Dịch vụ Email (SMTP) |
| Mô tả | Gửi mã dùng một lần tới email và xác nhận người dùng nhập đúng mã |
| Ưu tiên, service | Should; identity-service, notification-service |
| Trạng thái triển khai | **Giai đoạn 2:** làm ở tuần 7 nếu còn thời gian [ĐC-04]. UC09 (Should) cũng dùng C01 nên chung giai đoạn này |
| Tiền điều kiện | Có tài khoản cần xác thực (UC06/UC07) hoặc email đã đăng ký (UC09) |
| Hậu điều kiện | Thành công: mã được đánh dấu đã dùng, use case gốc tiếp tục. Thất bại: use case gốc không tiếp tục |

**Luồng chính:**
1. Use case gốc yêu cầu xác thực một địa chỉ email kèm mục đích: `VERIFY_EMAIL` (đăng ký) hoặc `RESET_PASSWORD` (quên mật khẩu).
2. identity-service sinh mã dùng một lần, lưu **SHA-256 của mã** vào `verification_tokens` (`purpose`, `expires_at`; không lưu mã gốc) [ĐC-05].
3. identity-service ghi outbox và phát `UserRegistered` (đăng ký) hoặc `PasswordResetRequested` (quên mật khẩu) lên `user-events`.
4. notification-service nhận, tạo email theo mẫu và gửi qua Dịch vụ Email (ghi `email_logs`, **không lưu nội dung thư** vì chứa mã bí mật).
5. Người dùng mở email, nhập mã vào màn hình xác thực.
6. identity-service băm mã nhập vào, so khớp bản ghi còn hạn và chưa dùng, đặt `used_at`, trả kết quả để use case gốc tiếp tục.

**Luồng thay thế / ngoại lệ:**
- 6a. Mã sai hoặc đã dùng: báo lỗi, cho nhập lại (nên giới hạn số lần thử để chống dò mã – chi tiết khi code).
- 6b. Mã hết hạn (gợi ý: xác thực email 24 giờ, đặt lại mật khẩu 15 phút): cho yêu cầu gửi lại mã mới; mã cũ của cùng mục đích bị coi là vô hiệu.
- E1. Gửi email lỗi (SMTP không phản hồi): `email_logs` ghi thất bại, thử lại theo lịch; người dùng có thể bấm "Gửi lại".

**Ghi chú kỹ thuật:** cách đưa mã gốc từ identity-service sang notification-service (trong payload sự kiện, đi qua Kafka) chốt khi làm C01; không ghi mã gốc vào log. Mock SMTP khi demo.

---

## UC08 – Đăng nhập, đăng xuất

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Người dùng đã đăng ký (Khách hàng, Chủ nhà hàng), Quản trị viên |
| Mô tả | Đăng nhập để nhận access token (JWT) và refresh token; đăng xuất để thu hồi token |
| Ưu tiên, service | Must; identity-service; api-gateway (xác thực mỗi request) |
| Tiền điều kiện | Đăng nhập: có tài khoản. Đăng xuất: đang đăng nhập |
| Hậu điều kiện | Đăng nhập thành công: có cặp token, có dòng `refresh_tokens`. Đăng xuất: `jti` vào blacklist, refresh token bị thu hồi |
| Quan hệ | «extend» UC08.1 Đăng nhập bằng Google (Could, OAuth2; chỉ ghi nhận, không đặc tả ở đây) |

**Luồng chính – đăng nhập:**
1. Người dùng mở trang đăng nhập, nhập email và mật khẩu, bấm "Đăng nhập".
2. API Gateway chuyển yêu cầu tới identity-service (đường công khai, Gateway không đòi token; đường đăng nhập phải được thêm vào cấu hình đường công khai, xem ghi chú kỹ thuật).
3. identity-service tìm tài khoản theo email (chữ thường) và so khớp mật khẩu với bản băm BCrypt.
4. identity-service kiểm tra tài khoản không bị khóa (`status <> LOCKED`); giai đoạn 2 kiểm thêm đã xác thực email (`status = ACTIVE`) [ĐC-04].
5. identity-service sinh access token JWT (RS256; claim `sub`, `roles`, `jti`, `iat`, `exp`; hạn 15 phút) và refresh token (hạn 7 ngày; lưu SHA-256 vào `refresh_tokens` kèm `user_agent`, `ip_address`), trả về frontend.
6. Frontend lưu token (đã chốt, ĐM-08 phần 2: access token trong bộ nhớ, refresh token và bản chụp người dùng ở `localStorage`, khóa `giaodoan.session.v1`) và gửi access token trong mọi yêu cầu tiếp theo.
7. Frontend điều hướng theo vai trò: Khách hàng → trang chủ; Chủ nhà hàng → trang quản lý quán, nhưng nếu hồ sơ quán chưa `APPROVED` (restaurant-service trả trạng thái hồ sơ) chỉ hiển thị trang trạng thái hồ sơ; Quản trị viên → trang quản trị.
8. Mỗi yêu cầu sau đó: API Gateway kiểm tra chữ ký và hạn JWT, kiểm tra `jti` không nằm trong `auth:blacklist:{jti}` và token không bị thu hồi theo người dùng (`auth:user-revoked:{userId}`), rồi gắn `X-User-Id`, `X-User-Roles` và chuyển tới service đích.

**Luồng chính – đăng xuất:**
9. Người dùng bấm "Đăng xuất". Gateway chuyển yêu cầu kèm token tới identity-service. Yêu cầu đăng xuất phải **mang cả refresh token của phiên** (phát hiện 2026-11-17: claim JWT chỉ có `sub`, `roles`, `jti`, `iat`, `exp` và bảng `refresh_tokens` không có `jti`, nên access token không cho biết refresh token nào thuộc phiên). Cách truyền cụ thể do bước plan của 002 quyết, không đổi claim token.
10. identity-service ghi `jti` vào Redis `auth:blacklist:{jti}` với TTL = thời gian còn lại của access token, và đặt `revoked_at` cho refresh token của phiên (tra theo SHA-256 của refresh token nhận được); không đụng refresh token của thiết bị khác.
11. Frontend xóa token, quay về trang chủ ở chế độ khách vãng lai. Từ đây Gateway từ chối mọi yêu cầu dùng token cũ.

**Luồng thay thế (bổ sung, [ĐC-08]):**
- 8a. **Làm mới access token:** khi access token hết hạn, frontend gửi refresh token tới identity-service; identity-service kiểm tra khớp hash, chưa `revoked_at`, chưa hết hạn, người dùng không `LOCKED`, rồi cấp access token mới. Refresh token lỗi/hết hạn: buộc đăng nhập lại. **Không xoay vòng (chốt 2026-11-17):** làm mới chỉ cấp access token mới; refresh token giữ nguyên tới khi hết hạn 7 ngày hoặc bị thu hồi (đăng xuất, khóa). Đường làm mới là đường công khai ở Gateway (access token cũ đã hết hạn nên không thể đòi `Authorization`).

**Luồng ngoại lệ:**
- 3a. Sai email hoặc mật khẩu: báo chung "email hoặc mật khẩu không đúng" (không tiết lộ email có tồn tại).
- 4a. Tài khoản bị khóa: từ chối, hiển thị "tài khoản đã bị khóa".
- 4b. (Giai đoạn 2) Chưa xác thực email: từ chối và đề nghị xác thực.
- E1. Redis không phản hồi: Gateway trả **503** cho mọi route cần đăng nhập (tính năng 001); đăng nhập (đường công khai) vẫn thực hiện được nhưng đăng xuất không ghi được blacklist nên báo lỗi để thử lại.
- E2. Quá nhiều yêu cầu: Gateway trả 429 theo rate limit.

**Quy tắc nghiệp vụ:** Admin đăng nhập bằng tài khoản nạp sẵn (đổi mật khẩu mặc định ở UC10); đăng xuất thu hồi token bằng Redis blacklist; khóa tài khoản thu hồi ngay mọi token (UC30).

**Ghi chú kỹ thuật:** chỉ Gateway giải mã JWT. Hợp đồng token ở `contracts/auth-token.md` trong repo. **Cổng:** đăng ký, đăng nhập và làm mới token phải thành đường công khai (002 sửa `app.gateway.public-paths` ở `api-gateway`, kể cả test cứng danh sách đường công khai nếu có); đăng xuất **không** công khai (cần token). **Ở 002 chưa có UC30:** identity-service chưa ghi `auth:user-revoked:{userId}`; đăng nhập và làm mới vẫn từ chối tài khoản `LOCKED` (kiểm thử bằng dữ liệu đặt tay trong DB). Không có khóa đăng nhập sau N lần sai trong thiết kế, không thêm ở 002. Giới hạn từ 001: rate limit 10 req/s theo IP cho yêu cầu chưa đăng nhập; qua Docker Desktop (Windows) nhiều người dùng có thể chung một bộ đếm. Thời hạn blacklist = thời gian còn lại của token nên key tự dọn.

---

## UC09 – Quên mật khẩu

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Người dùng đã đăng ký (Khách hàng, Chủ nhà hàng; **không có Admin**). Phụ: Dịch vụ Email |
| Mô tả | Đặt lại mật khẩu qua mã gửi email |
| Ưu tiên, service | Should; identity-service, notification-service |
| Tiền điều kiện | Chưa đăng nhập; email thuộc một tài khoản; (cần C01, giai đoạn 2) |
| Hậu điều kiện | Mật khẩu mới có hiệu lực; mã đã dùng |
| Quan hệ | «include» C01 (mục đích `RESET_PASSWORD`) |

**Luồng chính:**
1. Người dùng chọn "Quên mật khẩu", nhập email.
2. identity-service luôn trả thông báo chung "nếu email tồn tại, mã đã được gửi" (không lộ email có tài khoản hay không). Nếu tài khoản tồn tại và không bị khóa: «include» C01 gửi mã `RESET_PASSWORD` (hạn gợi ý 15 phút).
3. Người dùng nhập mã và mật khẩu mới (hai lần).
4. identity-service xác thực mã (C01 bước 6), băm BCrypt mật khẩu mới, cập nhật `users`.
5. Hệ thống báo thành công, chuyển sang đăng nhập.

**Ngoại lệ:** mã sai/hết hạn (như C01); mật khẩu mới không đủ mạnh; tài khoản Admin không đi qua luồng này (quên mật khẩu Admin do người vận hành đặt lại trực tiếp, ngoài chức năng). Có thu hồi các phiên đang đăng nhập hay không: ĐM-11.

---

## UC10 – Quản lý hồ sơ cá nhân

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Người dùng đã đăng ký, Quản trị viên |
| Mô tả | Xem và cập nhật thông tin cá nhân, đổi mật khẩu |
| Ưu tiên, service | Must; identity-service |
| Tiền điều kiện | Đã đăng nhập |
| Hậu điều kiện | Thông tin/mật khẩu được cập nhật |
| Quan hệ | «extend» UC10.1 Cập nhật thông tin cá nhân; «extend» UC10.2 Đổi mật khẩu |

**Luồng chính:** (1) Người dùng mở "Hồ sơ cá nhân"; identity-service trả họ tên, email, số điện thoại, vai trò (theo `X-User-Id`). (2) UC10.1: sửa họ tên, số điện thoại (số điện thoại duy nhất nếu có); lưu thành công thì báo. (3) UC10.2: nhập mật khẩu hiện tại, mật khẩu mới hai lần; identity-service so mật khẩu hiện tại với bản băm, cập nhật bản băm mới.

**Thay thế / ngoại lệ:** 2a. Số điện thoại trùng: báo lỗi. 3a. Mật khẩu hiện tại sai hoặc mật khẩu mới yếu: báo lỗi. Admin đổi mật khẩu mặc định `Admin@123` tại đây (**bắt buộc đổi trước khi demo**). Đổi email không nằm trong phạm vi. Thu hồi phiên khác khi đổi mật khẩu: ĐM-11. Khi họ tên đổi, notification-service cập nhật `user_contacts` chỉ khi có sự kiện cập nhật (chưa có trong danh sách; bỏ qua, `full_name` chỉ để chào trong email).

---

## UC12 – Quản lý địa chỉ giao hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Mô tả | Thêm, sửa, xóa địa chỉ giao hàng và chọn địa chỉ mặc định |
| Ưu tiên, service | Must; identity-service |
| Tiền điều kiện | Khách hàng đã đăng nhập |
| Hậu điều kiện | Danh sách `addresses` được cập nhật; mỗi khách tối đa một địa chỉ mặc định |
| Quan hệ | «extend» UC12.1 Thêm địa chỉ; UC12.2 Sửa địa chỉ (có thể đặt mặc định); UC12.3 Xóa địa chỉ |

**Luồng chính:** (1) Khách mở "Địa chỉ giao hàng"; identity-service trả danh sách địa chỉ của khách. (2) Chọn thao tác thêm/sửa/xóa. (3) Với thêm/sửa: nhập tên người nhận, số điện thoại, địa chỉ (tỉnh/thành, phường/xã – địa giới hai cấp từ 01/7/2025, số nhà, đường), chọn đặt mặc định. (4) identity-service kiểm tra dữ liệu, lưu; nếu đặt mặc định thì bỏ cờ mặc định của địa chỉ cũ trong cùng giao dịch (chỉ mục duy nhất có điều kiện bảo đảm một mặc định).

**Ghi chú:** order-service chỉ **đọc** địa chỉ qua Feign lúc đặt hàng và chép snapshot vào đơn, nên sửa/xóa địa chỉ sau đó không đổi đơn cũ. Quy tắc địa chỉ đầu tiên và xóa địa chỉ mặc định: ĐM-10.

---

## UC30 – Quản lý người dùng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Mô tả | Xem danh sách tài khoản, khóa và mở khóa tài khoản |
| Ưu tiên, service | Must; identity-service; api-gateway (từ chối token đã thu hồi) |
| Tiền điều kiện | Quản trị viên đã đăng nhập |
| Hậu điều kiện | Khóa: `users.status = LOCKED` (có `locked_at`, `locked_by`), mọi token đang dùng bị từ chối ngay. Mở khóa: `ACTIVE` |
| Quan hệ | «extend» UC30.1 Khóa tài khoản; «extend» UC30.2 Mở khóa tài khoản |

**Luồng chính:**
1. Quản trị viên mở "Quản lý người dùng". identity-service trả danh sách tài khoản, lọc theo vai trò, trạng thái, email (phân trang).
2. «extend» UC30.1 Khóa tài khoản: chọn tài khoản, bấm "Khóa", nhập lý do. (Gợi ý, chưa phải quyết định: không cho Admin tự khóa chính mình.)
3. identity-service trong một giao dịch: đặt `status = LOCKED`, `locked_at`, `locked_by`; đặt `revoked_at` cho mọi refresh token chưa thu hồi của người dùng. Sau đó ghi Redis `auth:user-revoked:{userId}` = thời điểm khóa (epoch giây), TTL = thời hạn access token (15 phút) [ĐC-08].
4. Gateway ở yêu cầu kế tiếp từ chối mọi token có `iat` nhỏ hơn giá trị này; người dùng không đăng nhập lại được (UC08 4a).
5. «extend» UC30.2 Mở khóa: Quản trị viên bấm "Mở khóa"; identity-service chuyển `ACTIVE`, xóa `locked_*`. **Không xóa** key `auth:user-revoked` (xem ĐM-07): token mới cấp sau khi mở khóa có `iat` lớn hơn nên hợp lệ.

**Ngoại lệ:** E1. Redis lỗi khi khóa: hủy giao dịch/báo lỗi (không để tài khoản bị khóa mà token vẫn dùng được). Khóa Merchant không tự đóng quán trên giao diện khách (hành vi quán bị khóa ngoài phạm vi, nêu rõ nếu cần).

**Ghi chú:** tài khoản bị khóa vẫn có đơn đang xử lý; đơn không tự hủy.

---

## UC31 – Duyệt nhà hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Mô tả | Xem hồ sơ và giấy tờ cơ sở, duyệt hoặc từ chối hồ sơ nhà hàng |
| Ưu tiên, service | Must; restaurant-service (thông báo qua notification-service) |
| Tiền điều kiện | Quản trị viên đã đăng nhập; có hồ sơ `PENDING` |
| Hậu điều kiện | Duyệt: `approval_status = APPROVED`, ghi `reviewed_by`, `reviewed_at`; Từ chối: `REJECTED` kèm `review_note` |
| Quan hệ | «include» UC31.1 Xem hồ sơ, giấy tờ cơ sở; «extend» UC31.2 Từ chối hồ sơ nhà hàng |

**Luồng chính:**
1. Quản trị viên mở "Duyệt nhà hàng". restaurant-service trả hồ sơ `PENDING`, hồ sơ gửi sớm nhất xếp trước.
2. «include» UC31.1 Xem hồ sơ, giấy tờ cơ sở: hiển thị thông tin quán, loại hình đã chọn, giấy phép kinh doanh và giấy chứng nhận an toàn thực phẩm (PDF/ảnh).
3. Quản trị viên bấm "Duyệt". «extend» UC31.2 Từ chối hồ sơ khi không đạt: **bắt buộc nhập lý do** (`review_note`).
4. restaurant-service chuyển `APPROVED`, ghi người duyệt và thời điểm, xóa cache liên quan, ghi outbox và phát `RestaurantApproved` lên `restaurant-events`.
5. notification-service báo Chủ nhà hàng (`notifications` loại `RESTAURANT_APPROVED`, đẩy `/user/{id}/queue/notifications`). Từ đây Chủ nhà hàng quản lý quán và thực đơn (UC22–UC24); quán chỉ hiển thị cho khách khi Merchant bật `OPEN` (UC23).

**Luồng thay thế:** 3a. Từ chối: restaurant-service chuyển `REJECTED` kèm lý do. Merchant xem lý do ở trang trạng thái hồ sơ khi đăng nhập (UC08 bước 7). Thông báo chủ động cần sự kiện từ chối chưa có (ĐM-03). Nộp lại: ĐM-09.
**Ngoại lệ:** E1. Hai Admin duyệt cùng lúc một hồ sơ: khóa lạc quan (`version`) hoặc cập nhật có điều kiện `WHERE approval_status = 'PENDING'`, người đến sau được báo "hồ sơ đã được xử lý".
**Ghi chú:** giấy tờ cơ sở mới do Merchant cập nhật ở UC22.1 là dòng `restaurant_documents` `PENDING` Admin xem lại; trong lúc chờ quán vẫn hoạt động; khi duyệt giấy mới, giấy cũ cùng loại chuyển `SUPERSEDED`.

---

## UC11 – Nhận thông báo

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Người dùng đã đăng ký (Khách hàng, Chủ nhà hàng) |
| Mô tả | Xem thông báo trong ứng dụng do notification-service tạo từ sự kiện Kafka |
| Ưu tiên, service | Must; notification-service |
| Tiền điều kiện | Đã đăng nhập |
| Hậu điều kiện | Thông báo đánh dấu đã đọc khi người dùng mở |

**Luồng chính:** (1) Sau đăng nhập frontend mở một kết nối WebSocket (STOMP) duy nhất qua Gateway (`?access_token=`) và đăng ký `/user/{id}/queue/notifications` và `/topic/flash-sale`. (2) Khi service khác phát sự kiện, notification-service tạo bản ghi `notifications` (`type`, `title`, `content`, `reference_type` ∈ `ORDER`/`RESTAURANT`/`DISH`/`FLASH_SALE_SESSION`, `reference_id`) và đẩy tới người nhận. (3) Chuông hiển thị số chưa đọc (lấy từ server). (4) Người dùng mở danh sách thông báo, bấm một thông báo để tới đối tượng liên quan; hệ thống đặt `is_read`, `read_at`.

**Quy tắc / ghi chú:** duy nhất theo `(source_event_id, recipient_id)` nên sự kiện lặp không tạo thông báo trùng; thông báo mở phiên Flash Sale gửi chung qua `/topic/flash-sale` và không ghi bảng. Mất kết nối WebSocket: tự nối lại; số chưa đọc đọc lại từ server. Loại thông báo hiện có: `ORDER_CREATED`, `ORDER_CONFIRMED`, `ORDER_DELIVERING`, `ORDER_COMPLETED`, `ORDER_CANCELLED`, `PAYMENT_COMPLETED`, `PAYMENT_REFUNDED`, `RESTAURANT_APPROVED`, `DISH_APPROVED`, `DISH_REJECTED`, `FLASH_SALE_STARTED`…

---

## UC42 – Gửi email thông báo

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Dịch vụ Email (SMTP) |
| Mô tả | notification-service gửi email khi có sự kiện tài khoản, đơn hàng |
| Ưu tiên, service | Should; notification-service |

**Luồng chính:** (1) notification-service nhận sự kiện cần gửi email (`UserRegistered`, `PasswordResetRequested`, `OrderConfirmed`, `OrderCompleted`, `OrderCancelled`, `PaymentRefunded`…). (2) Tra email, họ tên trong `user_contacts`. (3) Tạo nội dung theo mẫu (Strategy theo kênh), gửi qua SMTP. (4) Ghi `email_logs` (duy nhất theo `(source_event_id, template)` để không gửi hai lần; không lưu nội dung thư).

**Ngoại lệ:** SMTP lỗi: ghi trạng thái lỗi, thử lại có giới hạn, không chặn xử lý sự kiện khác. `user_contacts` chưa có: bỏ qua gửi email, vẫn tạo thông báo trong ứng dụng. Khi demo dùng SMTP giả (Mailpit/MailHog) nếu có.


