# Phần thêm vào hợp đồng đường dẫn của 003 (tính năng 009)

Bổ sung cho `specs/003-giao-dien-xac-thuc/contracts/ui-routes.md`. Không sửa tệp của 003; mọi mục không nhắc ở đây giữ nguyên. Đường dẫn khớp `docs/frontend-quy-luat-giao-dien.md` mục 2.1. Lý do: research.md D98–D101.

## 1. Đường mới và đường đổi

| Đường dẫn | Khung | Trang | Điều kiện | Ghi chú |
|-----------|-------|-------|-----------|---------|
| `/` | `CustomerLayout` | **Trang chủ thật** (thay trang giữ chỗ) | Công khai | Liên kết "Đăng ký đối tác" chuyển xuống chân trang (hiện khi chưa đăng nhập) |
| `/tim-kiem` | `CustomerLayout` | Kết quả tìm kiếm | Công khai | Tham số trên URL: contracts/api-usage.md mục 4 |
| `/quan/:id` | `CustomerLayout` | Chi tiết quán và thực đơn | Công khai | `:id` không phải số nguyên dương → "Không tìm thấy quán", không gọi server |
| `/gio-hang` | `CustomerLayout` | Giỏ hàng | `RequireAuth` → `RequireRole role="CUSTOMER"` | |
| `/thanh-toan` | `CustomerLayout` | Đặt hàng COD | như trên | |
| `/don-hang` | `CustomerLayout` | Đơn của tôi | như trên | |
| `/don-hang/:id` | `CustomerLayout` | Chi tiết đơn | như trên | `:id` không phải số nguyên dương → "Không tìm thấy đơn", không gọi server |

Không có đường nào khác. `/thanh-toan/ket-qua` thuộc spec 012.

## 2. Cây đường

Nhóm cần đăng nhập nằm **ngoài** nhóm công khai và bọc `CustomerLayout` ở trong (cùng mẫu với `/nha-hang`), vì `RestoringView variant="app"` tự có thanh trên.

```text
[errorElement RouteErrorPage]
├── CustomerLayout: "/", "/tim-kiem", "/quan/:id", "*"
├── GuestOnly → AuthLayout: "/dang-nhap", "/dang-ky", "/dang-ky-doi-tac"      (không đổi)
├── RequireAuth → RequireRole CUSTOMER → CustomerLayout:
│       "/gio-hang", "/thanh-toan", "/don-hang", "/don-hang/:id"
├── "/nha-hang/*", "/quan-tri/*"                                              (không đổi)
└── "/dev/thanh-phan" (chỉ dev)                                               (không đổi)
```

## 3. Sửa `features/auth/roles.ts`

| Hàm | Trước | Sau |
|---|---|---|
| `isGuardedPath(path)` | dưới `/nha-hang` hoặc `/quan-tri` | **thêm** `/gio-hang`, `/thanh-toan`, `/don-hang` (kể cả `/don-hang/...`) |
| `canAccess(path, roles)` | `/nha-hang` cần `MERCHANT`, `/quan-tri` cần `ADMIN`, còn lại ai cũng vào | **thêm** ba khu trên cần `CUSTOMER` |
| `isCustomer(roles)` | — | **mới**: `roles` có `CUSTOMER` |

Hệ quả: đăng xuất ở `/gio-hang`, `/thanh-toan`, `/don-hang*` → `/dang-nhap` không kèm `from` (như khu của 003). Chủ quán đăng nhập với `from` là khu khách hàng → vào khu mặc định của mình. `/quan/:id`, `/tim-kiem`, `/` vẫn công khai với mọi vai trò.

## 4. Quay lại sau đăng nhập (bổ sung mục 4 của 003)

5. Nút "Thêm" ở `/quan/:id` khi **chưa đăng nhập**: `navigate("/dang-nhap", { state: { from: { pathname, search, hash } } })` của vị trí hiện tại, dựng bằng hàm thuần `loginRedirectState(location)` (`features/auth/redirect.ts`). Cùng khóa `from` của mục 5 (không thêm khóa thứ tư, không đi qua URL). Sau đăng nhập `resolveAfterLogin` trả lại `/quan/:id`; món **không** tự thêm vào giỏ.
6. Nút "Thêm" khi đã đăng nhập mà không có `CUSTOMER`: không điều hướng, hiện "Chỉ tài khoản khách hàng mới đặt món được".

## 5. Thanh trên của `CustomerLayout` (thay mục 1 hàng `/` của 003)

| Người xem | Bên trái | Giữa | Bên phải |
|---|---|---|---|
| Mọi người | `Logo` (về `/`) | Ô tìm kiếm, **trừ** ở `/` | — |
| Đang khôi phục phiên | | | khung xương (không gọi `GET /cart`) |
| Chưa đăng nhập | | | "Đăng nhập", "Đăng ký" |
| Có `CUSTOMER` | | | "Đơn của tôi", nút giỏ kèm số dòng (ẩn khi 0), `AccountBar` |
| Đã đăng nhập, không có `CUSTOMER` | | | `AccountBar` có dòng vai trò |

Chân trang: "© 2026 DishDy · Đồ án 2 · Thanh toán khi nhận hàng (COD)", liên kết "Đăng ký đối tác" khi chưa đăng nhập.
