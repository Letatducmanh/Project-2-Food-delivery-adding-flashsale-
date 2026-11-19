# Hợp đồng đường dẫn, khung trang và chặn trang

Đường dẫn và khung trang theo `docs/frontend-quy-luat-giao-dien.md` mục 2 và 3. Tính năng này **không thêm đường dẫn nào ngoài danh sách dưới đây**, ngoài đường dẫn dev `/dev/thanh-phan` đã được giao.

## 1. Bảng đường dẫn

| Đường dẫn | Khung | Trang | Điều kiện | Ghi chú |
|-----------|-------|-------|-----------|---------|
| `/` | `CustomerLayout` (tối giản) | Trang chủ giữ chỗ | Công khai | Chưa đăng nhập: thanh trên có "Đăng nhập", "Đăng ký"; nội dung có dòng ngắn "trang chủ sẽ có ở bước sau" và liên kết "Đăng ký đối tác". Đã đăng nhập (khách hàng): thanh trên có tên và "Đăng xuất" (FR-017a). Chủ nhà hàng hoặc quản trị viên mở `/`: vẫn xem được (đường công khai), thanh trên có tên, vai trò và "Đăng xuất" |
| `/dang-nhap` | `AuthLayout` | Đăng nhập | Chỉ khách | Đã đăng nhập → khu mặc định |
| `/dang-ky` | `AuthLayout` | Đăng ký khách hàng | Chỉ khách | như trên |
| `/dang-ky-doi-tac` | `AuthLayout` | Đăng ký đối tác (chỉ bước tài khoản) | Chỉ khách | như trên |
| `/nha-hang/ho-so` | `MerchantLayout` (tối giản) | Trang giữ chỗ "Hồ sơ quán": tên, vai trò, nút "Đăng xuất" | Cần `MERCHANT` | Đích mặc định của chủ nhà hàng (clarify 2026-11-18) |
| `/nha-hang/*` còn lại | | "Không tìm thấy" | Cần `MERCHANT` (sai vai trò → "không có quyền") | Các trang thật do tính năng sau thêm |
| `/quan-tri/tong-quan` | `AdminLayout` (tối giản) | Trang giữ chỗ quản trị | Cần `ADMIN` | Đích mặc định của quản trị viên |
| `/quan-tri/*` còn lại | | "Không tìm thấy" | Cần `ADMIN` | |
| `*` | `CustomerLayout` | "Không tìm thấy" bằng tiếng Việt, lối về `/` | Công khai | |
| `/dev/thanh-phan` | Không khung | Trang dev | **Chỉ khi `import.meta.env.DEV`**; không có ở bản build | Không phải trang của người dùng cuối |

"Không có quyền" **không có đường dẫn riêng**: `RequireRole` hiển thị nó **ngay tại đường dẫn đang mở** (không chuyển hướng ngầm), kèm nút về khu mặc định của vai trò hiện tại (và "Đăng xuất").

## 2. Khu mặc định theo vai trò

Thứ tự ưu tiên khi có nhiều vai trò: `ADMIN` → `MERCHANT` → `CUSTOMER`.

| Vai trò | Khu mặc định |
|---------|--------------|
| `ADMIN` | `/quan-tri/tong-quan` |
| `MERCHANT` | `/nha-hang/ho-so` |
| `CUSTOMER` | `/` |
| Không có vai trò nào biết | `/` (xem như người đã đăng nhập: thanh trên hiện tên và "Đăng xuất"); ở `/nha-hang/*` và `/quan-tri/*` vẫn hiện "không có quyền" |

**Sau khi đăng xuất** (US7 kịch bản 1): đang ở trang công khai (ví dụ `/`) thì ở lại `/` ở chế độ khách; đang ở khu cần đăng nhập (`/nha-hang/*`, `/quan-tri/*`, kể cả trang "không có quyền" tại đó) thì chuyển `/dang-nhap` không kèm `from`. Tab khác của cùng trình duyệt nhận sự kiện xóa bản ghi cũng chuyển `/dang-nhap` không kèm `from`.

## 3. Ba lớp chặn

| Lớp | Điều kiện | Hành vi |
|-----|-----------|---------|
| `GuestOnly` (bọc `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`) | `restoring` → `PageSkeleton`; `restore-failed` → `ErrorState` + "Thử lại"; `authenticated` → chuyển khu mặc định; `anonymous` → hiện trang | Không nháy form khi đang khôi phục (FR-023) |
| `RequireAuth` (bọc `/nha-hang/*`, `/quan-tri/*`) | `restoring` → `PageSkeleton`; `restore-failed` → `ErrorState`; `anonymous` → chuyển `/dang-nhap` kèm `state.from`; **nhưng nếu `loggingOut` đang bật (người dùng vừa bấm "Đăng xuất") → chuyển `/dang-nhap` KHÔNG đặt `from`** | `from` = `{pathname, search, hash}` của trang đang dở; không đặt `from` khi đăng xuất, **cũng không đặt khi tab khác xóa bản ghi phiên** (đăng xuất hoặc hết phiên ở tab khác; xử lý như `loggingOut`), để người đăng nhập kế tiếp (máy dùng chung) không bị đưa về trang vừa rời. Đánh đổi: hết phiên phát hiện ở tab khác thì không quay lại trang đang dở |
| `RequireRole` (trong `RequireAuth`) | Có vai trò yêu cầu → hiện trang; không → "không có quyền" tại chỗ | Chỉ để trải nghiệm; Gateway và service vẫn từ chối thật (FR-022) |

## 4. Quay lại sau đăng nhập

1. `from` đến từ trạng thái điều hướng của Router (không đi qua tham số URL).
2. `isSafeInternalPath(from)` phải đúng: bắt đầu bằng đúng một `/` (không `//`, không `/\`), không có lược đồ (`http:`, `javascript:`…), không có ký tự điều khiển. Sai → bỏ `from`.
3. `canAccess(path, roles)` phải đúng: đường dẫn dưới `/nha-hang` cần `MERCHANT`, dưới `/quan-tri` cần `ADMIN`, còn lại ai cũng vào được; sai → vào khu mặc định.
4. Không bao giờ quay lại `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`.

## 5. Trạng thái điều hướng của Router (chỉ ba khóa)

| Khóa | Nội dung | Vòng đời |
|------|----------|----------|
| `from` | Đường dẫn đang dở | Giữ qua tải lại (nằm ở `history.state`) |
| `registered` | `{ email }` sau đăng ký thành công | **Đọc một lần rồi xóa** khỏi `history.state` (tải lại thì thông báo và email điền sẵn mất; FR-012) |
| (không có) | Mật khẩu, token | **Không bao giờ** đưa vào trạng thái điều hướng |

Email **không** đi qua URL (chỉ qua `registered` trong trạng thái điều hướng).

## 6. Thành phần chung của khung trang

- Mọi khung dùng `min-h-dvh` (xem `design-tokens.md` mục 5).
- `notice` của kho phiên (hết hạn, khóa, đăng xuất chưa xác nhận) hiển thị bằng thành phần `Alert` ở đầu nội dung của khung hiện tại (trang đăng nhập, `/`); xóa khi người dùng đóng hoặc sau khi hiển thị một lần.
- Chữ trên giao diện bằng tiếng Việt; tên đường dẫn hiển thị theo mục 2 của file quy luật.
