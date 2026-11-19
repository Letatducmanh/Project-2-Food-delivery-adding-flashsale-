# Mô hình dữ liệu phía giao diện: Giao diện xác thực

Tính năng này **không có database**. Đây là mô hình dữ liệu **ở trình duyệt** (kiểu TypeScript và bản ghi lưu trữ). Hình dạng phản hồi của máy chủ ở `specs/002-tai-khoan/contracts/identity-api.md` (không nhắc lại ở đây).

## 1. Người dùng hiện tại (`SessionUser`)

Lấy từ trường `user` của phản hồi đăng nhập; không đổi trong phiên.

| Trường | Kiểu | Ghi chú |
|--------|------|---------|
| `id` | số nguyên | Mã người dùng |
| `email` | chuỗi | Chữ thường (do máy chủ chuẩn hóa) |
| `fullName` | chuỗi | Hiển thị ở thanh trên và trang giữ chỗ (cắt gọn với tên dài) |
| `roles` | mảng `Role` | `CUSTOMER`, `MERCHANT`, `ADMIN` |

`Role` = `"CUSTOMER" | "MERCHANT" | "ADMIN"`. Giá trị lạ (vai trò mới sau này) giữ nguyên nhưng không có khu mặc định. Khu mặc định theo thứ tự ưu tiên: `ADMIN` → `/quan-tri/tong-quan`; `MERCHANT` → `/nha-hang/ho-so`; `CUSTOMER` → `/`. Nếu không có vai trò nào biết: khu mặc định là `/` và người dùng xem `/` như người đã đăng nhập (thanh trên hiện tên và "Đăng xuất"); ở `/nha-hang/*` và `/quan-tri/*` vẫn hiện "không có quyền".

## 2. Phiên đăng nhập (`Session`)

| Phần | Nơi lưu | Vòng đời |
|------|---------|----------|
| `accessToken` (chuỗi) | **Chỉ biến trong bộ nhớ** của mô-đun phiên | Mất khi tải lại trang; lấy lại bằng làm mới (không đọc, không giải mã) |
| `refreshToken` (chuỗi) | `localStorage`, khóa `giaodoan.session.v1` | 7 ngày theo máy chủ; xóa khi đăng xuất, khi bị máy chủ khẳng định không hợp lệ, khi người dùng bị khóa |
| `user` (`SessionUser`) | Cùng bản ghi `localStorage` | Cập nhật mỗi lần đăng nhập |
| `loggingOut` (boolean) | Bộ nhớ (kho phiên, đọc được qua `useSession`) | Bật từ lúc bấm "Đăng xuất" tới khi lệnh đăng xuất ở nền xong; **cũng bật tạm khi tab khác xóa bản ghi** (đăng xuất hoặc hết phiên ở tab khác) và tắt khi trang đăng nhập đã hiện (hoặc dự phòng sau 5 giây); trong lúc bật, `RequireAuth` chuyển `/dang-nhap` mà **không** đặt `from`; tắt khi đăng nhập mới |
| `notice` (một thông báo hiển thị một lần) | Bộ nhớ (kho phiên) | Ví dụ "Phiên đăng nhập đã hết hạn…", "Tài khoản đã bị khóa", "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng" (câu chuẩn, trùng `research.md` D6 và `tasks.md` T089) |

Bản ghi `localStorage` (P3, sinh viên đã duyệt 2026-11-18):

```json
{ "v": 1, "refreshToken": "<chuỗi 43 ký tự>", "user": { "id": 42, "email": "khach@example.com", "fullName": "Nguyễn Văn A", "roles": ["CUSTOMER"] } }
```

Quy tắc đọc: JSON hỏng, thiếu trường, sai kiểu, `v` lạ → bỏ qua và **xóa** bản ghi, coi như chưa đăng nhập, không báo lỗi khó hiểu. Mật khẩu **không bao giờ** được lưu, không đưa vào đường dẫn, trạng thái điều hướng hay nhật ký (FR-008). Tab khác thay đổi bản ghi → sự kiện `storage` (chỉ xử lý "bị xóa").

## 3. Trạng thái khôi phục phiên (`SessionStatus`)

| Trạng thái | Ý nghĩa | Giao diện |
|------------|---------|-----------|
| `restoring` | Đang khôi phục (khởi động, có bản ghi) | `PageSkeleton`; không hiện form đăng nhập |
| `authenticated` | Có access token trong bộ nhớ và `user` | Trang theo vai trò |
| `anonymous` | Không có phiên | Trang công khai; trang cần đăng nhập chuyển đăng nhập |
| `restore-failed` | Khôi phục thất bại do mạng, `429` hoặc `5xx`; bản ghi **được giữ** | `ErrorState` + nút "Thử lại" |

Chuyển trạng thái:

```text
khởi động ──không có bản ghi hợp lệ──▶ anonymous
khởi động ──có bản ghi──▶ restoring ──làm mới OK──▶ authenticated
                          restoring ──401 INVALID_REFRESH_TOKEN / 403 ACCOUNT_LOCKED / 400──▶ anonymous (+ notice)
                          restoring ──mạng / 429 / 5xx──▶ restore-failed ──Thử lại──▶ restoring
anonymous ──đăng nhập OK──▶ authenticated
authenticated ──đăng xuất──▶ anonymous
authenticated ──làm mới bị khẳng định không hợp lệ, hoặc 401 sau khi đã làm mới──▶ anonymous (+ notice)
authenticated ──tab khác xóa bản ghi──▶ anonymous (cờ loggingOut bật tạm: chuyển /dang-nhap KHÔNG kèm from)
```

## 4. Lỗi chuẩn hóa (`ApiError`)

| Trường | Kiểu | Ghi chú |
|--------|------|---------|
| `kind` | `"network" \| "timeout" \| "http"` | Không có phản hồi → `network`/`timeout` |
| `status` | số hoặc không có | Mã HTTP |
| `code` | chuỗi hoặc không có | `VALIDATION_ERROR`, `CONFLICT`, `INVALID_CREDENTIALS`, `UNAUTHENTICATED`, `INVALID_REFRESH_TOKEN`, `ACCOUNT_LOCKED`, `TOO_MANY_REQUESTS`, `SERVICE_UNAVAILABLE`, … |
| `message` | chuỗi tiếng Việt | Thông báo hiển thị cho người dùng (xem bảng ở `contracts/api-client.md`) |
| `fieldErrors` | bản đồ `trường → thông báo` | Từ `errors[]` của máy chủ |
| `traceId` | chuỗi hoặc không có | Từ thân lỗi; hiển thị nhỏ ở lỗi bất ngờ để sinh viên đối chiếu nhật ký |

## 5. Lược đồ form (zod, khớp quy tắc máy chủ)

| Form | Trường và quy tắc (sau chuẩn hóa) |
|------|-----------------------------------|
| Đăng nhập | `email`: cắt khoảng trắng, không rỗng, ≤255, khớp biểu thức email của máy chủ. `password`: không rỗng (không áp quy tắc đăng ký) |
| Đăng ký (khách hàng và đối tác, cùng lược đồ) | `fullName`: cắt khoảng trắng, không rỗng, ≤100. `email`: như trên, gửi đi dạng đã cắt khoảng trắng. `phone`: bỏ khoảng trắng và `.`, rồi đúng `0` + 9 chữ số (gửi 10 chữ số liền). `password`: 8–64 ký tự, mỗi ký tự trong `!`…`~`, có ≥1 chữ cái a–z/A–Z và ≥1 chữ số |

Không có trường vai trò ở form. Đối tác dùng đường `register/merchant`, khách hàng dùng `register/customer`.

## 6. Đường dẫn và quyền (tóm tắt; đầy đủ ở `contracts/ui-routes.md`)

| Nhóm | Điều kiện |
|------|-----------|
| Công khai (`/`) | Ai cũng vào; đã đăng nhập thì thanh trên đổi |
| Chỉ khách (`/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`) | Đã đăng nhập → chuyển khu mặc định |
| Khu chủ nhà hàng (`/nha-hang/*`) | Cần `MERCHANT` |
| Khu quản trị (`/quan-tri/*`) | Cần `ADMIN` |
