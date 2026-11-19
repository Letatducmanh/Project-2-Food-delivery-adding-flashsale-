# Hợp đồng lớp gọi API của frontend

Cách `frontend/` gọi `identity-service` qua Gateway. Hình dạng yêu cầu/phản hồi chi tiết: `specs/002-tai-khoan/contracts/identity-api.md`; header, mã lỗi Gateway, CORS: `specs/001-nen-tang-he-thong/contracts/gateway-http.md`. Tệp này chỉ nói phần **phía frontend**.

## 1. Instance Axios duy nhất

| Mục | Giá trị |
|-----|---------|
| Địa chỉ gốc | `VITE_API_BASE_URL` (mặc định mẫu `http://localhost:8080`, ở `frontend/.env.example`); thiếu hoặc sai định dạng thì ứng dụng báo lỗi cấu hình rõ ràng lúc khởi động, không im lặng |
| Đường dẫn | `/api/identity-service/auth/...` |
| Thân | JSON, UTF-8 |
| Thời hạn | 15 giây; quá hạn → lỗi `timeout` |
| Gắn `Authorization` | `Bearer <accessToken trong bộ nhớ>` ở mọi yêu cầu **trừ** yêu cầu có cờ `skipAuthRefresh` |
| Cờ riêng của yêu cầu | `skipAuthRefresh` (đăng nhập, đăng ký, làm mới), `_retried` (đã thử lại một lần) |

Không có instance thứ hai; không gọi thẳng cổng của service nào (kể cả `8082`).

## 2. Năm thao tác

| Hàm | Yêu cầu | Phản hồi thành công | Cờ |
|-----|---------|---------------------|----|
| `registerCustomer(body)` | `POST /auth/register/customer` | `201` `{ id, email, fullName, roles }` (không token) | `skipAuthRefresh` |
| `registerMerchant(body)` | `POST /auth/register/merchant` | như trên | `skipAuthRefresh` |
| `login(body)` | `POST /auth/login` | `200` `{ accessToken, refreshToken, user, … }` | `skipAuthRefresh` |
| `refresh(refreshToken)` | `POST /auth/refresh` | `200` `{ accessToken, tokenType, expiresIn }` | `skipAuthRefresh` |
| `logout(snapshot)` | `POST /auth/logout` thân `{ refreshToken }` | `204` | tự quản lý (xem mục 4) |

Chỉ dùng `accessToken` và `refreshToken` và `user` của phản hồi; không dùng `expiresIn`, `refreshExpiresIn` để quyết định gì (không tin đồng hồ máy khách).

## 3. Thuật toán làm mới (single-flight)

```text
trên mọi phản hồi lỗi của yêu cầu R:
  nếu R có skipAuthRefresh → ném lỗi chuẩn hóa (KHÔNG làm mới)
  nếu status ≠ 401 hoặc code ≠ "UNAUTHENTICATED" → ném lỗi chuẩn hóa
  nếu R đã _retried → phiên bị thu hồi: sessionStore.expire("expired"); ném lỗi
  nếu chưa có refreshToken → sessionStore.expire("expired"); ném lỗi
  token = await refreshOnce()          # mọi yêu cầu đồng thời chờ cùng một lời hứa
  R._retried = true; gắn token mới; gửi lại R

refreshOnce():
  nếu inflight tồn tại → trả inflight
  inflight = refresh(refreshToken lưu) rồi:
      OK → ghi accessToken vào bộ nhớ (refresh token và user không đổi)
      401 INVALID_REFRESH_TOKEN | 403 ACCOUNT_LOCKED | 400 → sessionStore.expire(lý do); ném
      lỗi khác (mạng, timeout, 429, 5xx) → KHÔNG xóa phiên; ném lỗi chuẩn hóa
  inflight = rỗng khi xong (kể cả thất bại)
```

Bất biến: (a) `401 INVALID_CREDENTIALS` không bao giờ đi vào nhánh làm mới (nhờ `skipAuthRefresh` và vì `code` khác); (b) lệnh làm mới không tự làm mới (`skipAuthRefresh`) nên không lặp vô hạn; (c) mỗi yêu cầu thử lại tối đa một lần; (d) N yêu cầu đồng thời gặp `401` chỉ sinh **một** lệnh `/auth/refresh`.

`sessionStore.expire(lý do)`: xóa bản ghi `localStorage` và access token bộ nhớ, trạng thái `anonymous`, đặt `notice` theo lý do: `"locked"` → "Tài khoản đã bị khóa"; `"expired"` → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại". Việc chuyển trang do `RequireAuth` làm (frontend không điều hướng trong mã Axios).

## 4. Đăng xuất

```text
logout():
  nếu loggingOut → thoát (chống gửi trùng); loggingOut = true   # cờ nằm trong trạng thái kho phiên
  snap = { accessToken, refreshToken }  # chụp trước khi xóa
  xóa bản ghi localStorage + token bộ nhớ; trạng thái → anonymous
  điều hướng (useLogout): đang ở khu cần đăng nhập (/nha-hang/*, /quan-tri/*) → "/dang-nhap" KHÔNG kèm from;
                          đang ở trang công khai (ví dụ "/") → ở lại "/" (chế độ khách)
  gửi POST /auth/logout, Authorization: Bearer snap.accessToken, thân { refreshToken: snap.refreshToken }
     204 → xong
     401 UNAUTHENTICATED → refresh(snap.refreshToken); nếu OK gửi lại đúng một lần; nếu lại lỗi → báo "chưa xác nhận"
     400 INVALID_REFRESH_TOKEN | 503 | mạng | timeout | khác → notice "chưa xác nhận với máy chủ"
  loggingOut = false
```

Trong lúc `loggingOut` bật, `RequireAuth` (nếu thấy `anonymous`) chuyển `/dang-nhap` **không đặt `from`** (xem `ui-routes.md` mục 3). Tab khác nhận sự kiện `storage` báo bản ghi bị xóa cũng bật cờ này tạm thời (tắt khi trang đăng nhập đã hiện, dự phòng 5 giây). Đích sau đăng xuất khớp `spec.md` US7 kịch bản 1.

Phiên ở máy **luôn** bị xóa trước khi gọi máy chủ (FR-025). Phiên ở thiết bị khác không bị ảnh hưởng (do máy chủ bảo đảm: chỉ thu hồi refresh token của phiên này).

## 5. Chuẩn hóa lỗi và thông báo hiển thị

Thân lỗi có bốn trường `code`, `message`, `timestamp`, `traceId` (+ `errors[]`). Quy tắc: hiển thị `message` của máy chủ khi nó là thông điệp nghiệp vụ tiếng Việt đã biết (cột "Dùng message máy chủ"); các trường hợp còn lại dùng câu cố định của frontend.

| Tình huống | HTTP · `code` | Hiển thị | Ở đâu |
|------------|----------------|----------|-------|
| Dữ liệu sai theo trường | 400 · `VALIDATION_ERROR` + `errors[]` | `message` của từng `errors[]` | Dưới đúng ô; trường không có ô → khung báo lỗi đầu form |
| Trùng email / số điện thoại | 409 · `CONFLICT` + `errors[]` | "Email đã được dùng" / "Số điện thoại đã được dùng" (máy chủ) | Dưới ô `email` / `phone` (cả hai nếu cùng trùng) |
| Sai email hoặc mật khẩu | 401 · `INVALID_CREDENTIALS` | "Email hoặc mật khẩu không đúng" (máy chủ) | Khung báo lỗi chung đầu form; xóa ô mật khẩu, con trỏ vào đó |
| Tài khoản khóa (khi đăng nhập) | 403 · `ACCOUNT_LOCKED` | "Tài khoản đã bị khóa" (máy chủ) | Khung báo lỗi chung đầu form |
| Phiên không hợp lệ khi khôi phục/làm mới | 401 · `INVALID_REFRESH_TOKEN` hoặc 400 | "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại" | `notice` ở trang đăng nhập |
| Token truy cập không hợp lệ hoặc hết hạn (do Gateway) | 401 · `UNAUTHENTICATED` | "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại" (câu cố định của frontend, cùng câu với dòng `INVALID_REFRESH_TOKEN`; khớp `messageFor` ở `frontend/src/lib/errors.ts`) | Thường đi vào nhánh làm mới (mục 3), người dùng chỉ thấy câu này khi làm mới không cứu được phiên |
| Khóa khi khôi phục/làm mới | 403 · `ACCOUNT_LOCKED` | "Tài khoản đã bị khóa" | `notice` ở trang đăng nhập |
| Quá nhiều yêu cầu | 429 · `TOO_MANY_REQUESTS` | "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút" | Khung báo lỗi chung; nút gửi mở lại |
| Hệ thống bận / không sẵn sàng | 502, 503, 504, 500 (`SERVICE_UNAVAILABLE`, `BAD_GATEWAY`, `GATEWAY_TIMEOUT`, `INTERNAL_ERROR`) | "Hệ thống đang bận, vui lòng thử lại sau" + `traceId` nhỏ | Khung báo lỗi chung; giữ dữ liệu form |
| Mất mạng | không có phản hồi | "Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại" | Khung báo lỗi chung; giữ dữ liệu form |
| Quá hạn 15 giây | `timeout` | "Hệ thống phản hồi quá chậm. Vui lòng thử lại" | Khung báo lỗi chung |
| Lỗi khác không dự kiến | khác | "Đã xảy ra lỗi, vui lòng thử lại" + `traceId` | Khung báo lỗi chung |

Lỗi không được nuốt im lặng (SC-003): mọi nhánh ở bảng trên đều hiển thị.

## 6. Dữ liệu tuyệt đối không ghi

Mật khẩu, `accessToken`, `refreshToken` không vào `console`, URL, trạng thái điều hướng của Router, hay thông báo lỗi.
