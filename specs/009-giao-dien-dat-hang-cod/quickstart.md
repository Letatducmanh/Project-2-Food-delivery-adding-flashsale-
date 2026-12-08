# Quickstart: chạy và kiểm giao diện khách 009

Hướng dẫn kiểm; không chứa mã cài đặt. Hợp đồng: [contracts/](contracts/); kiểu và trạng thái: [data-model.md](data-model.md); quyết định: [research.md](research.md).

## 1. Điều kiện

1. Hạ tầng: `docker compose up -d` (postgres, redis, discovery-server…); `docker compose ps` thấy đủ.
2. Bốn service chạy và đã đăng ký Eureka: `api-gateway` (8080), `identity-service`, `restaurant-service`, `order-service` (chạy từ IDE trên Windows thì thêm `-Duser.timezone=UTC`).
3. Dữ liệu mẫu quán và món: `scripts/seed-sample-data.ps1` (đặt `SEED_PASSWORD`). Khách thấy **11 quán công khai** (quán mẫu số 12 chờ duyệt). Mã quán đổi sau mỗi lần seed lại: tìm quán theo tên, không theo số thứ tự.
4. Frontend: `frontend/.env.local` có `VITE_API_BASE_URL=http://localhost:8080` (sao từ `.env.example`).

## 2. Lệnh

```text
cd frontend; npm install      # chỉ khi package-lock.json đổi (009 không đổi gói)
npm test                      # Vitest, phải xanh cả test cũ của 003
npm run lint                  # oxlint
npm run build                 # tsc -b + vite build
npm run dev                   # http://localhost:5173
```

Kiểm không thêm gói: `git diff --stat frontend/package.json frontend/package-lock.json` rỗng sau mỗi Phase.

## 3. Dữ liệu đơn ở mọi trạng thái (cho P3 và ảnh duyệt)

**Cách A (đã duyệt 2026-12-08, research.md D121):** script chỉ gọi API qua Gateway, nghỉ khoảng 150 ms giữa các lời gọi (Gateway giới hạn khoảng 10 yêu cầu/giây), cuối script in lệnh SQL xóa đơn của khách mẫu nhưng **không tự chạy**.

```text
$env:SEED_PASSWORD = '<mật khẩu dữ liệu mẫu>'
.\scripts\seed-sample-orders.ps1
```

Kết quả: khách `mau.khach01@example.com` có 12 đơn ở quán mẫu số 1 ("Cơm Niêu Hương Sen") và số 2 ("Phở Bát Đá Ông Tư"), chỉ gồm món còn bán: 2 chờ xác nhận, 1 quán đã xác nhận, 1 đang chuẩn bị, 2 đang giao, 3 hoàn tất, 2 quán từ chối, 1 khách hủy. Đăng nhập giao diện bằng tài khoản này. Hai đơn chờ xác nhận chỉ còn đếm ngược 7 phút: chụp ảnh đếm ngược ngay sau khi chạy.

**Cách B (lệnh tay, không thêm script):**

1. Đăng nhập giao diện bằng một tài khoản khách, đặt vài đơn ở quán mẫu số 1 qua `/thanh-toan`; ghi lại mã đơn (`id` trong địa chỉ `/don-hang/:id`).
2. Lấy token chủ quán mẫu số 1 (PowerShell):

   ```text
   $gw = 'http://localhost:8080'
   $login = Invoke-RestMethod -Method Post -Uri "$gw/api/identity-service/auth/login" -ContentType 'application/json; charset=utf-8' -Body (@{ email = 'mau.quan01@example.com'; password = $env:SEED_PASSWORD } | ConvertTo-Json)
   $h = @{ Authorization = "Bearer $($login.accessToken)" }
   ```

3. Đưa đơn `$id` qua từng bước (mỗi lệnh một bước, đúng thứ tự):

   ```text
   Invoke-RestMethod -Method Post -Uri "$gw/api/order-service/merchant/orders/$id/confirm" -Headers $h
   Invoke-RestMethod -Method Post -Uri "$gw/api/order-service/merchant/orders/$id/start-preparing" -Headers $h
   Invoke-RestMethod -Method Post -Uri "$gw/api/order-service/merchant/orders/$id/start-delivering" -Headers $h
   Invoke-RestMethod -Method Post -Uri "$gw/api/order-service/merchant/orders/$id/complete" -Headers $h
   ```

   Từ chối một đơn chờ xác nhận: `Invoke-RestMethod -Method Post -Uri "$gw/api/order-service/merchant/orders/$id/reject" -Headers $h -ContentType 'application/json; charset=utf-8' -Body '{"reason":"Hết nguyên liệu"}'`.

## 4. Kịch bản kiểm theo user story

Ánh xạ tới kịch bản chấp nhận của [spec.md](../spec.md). Chạy ở cửa sổ ~1280px.

### US1 – Duyệt quán (không đăng nhập)

| # | Làm | Mong đợi |
|---|---|---|
| Q1 | Mở `/` | Phần đầu + ô tìm kiếm lớn; 12 chip loại hình theo thứ tự server; "Quán trên DishDy · 11 quán"; thẻ có logo hoặc khung trung tính, "Đang mở"/"Tạm nghỉ", "Chưa có đánh giá"; thanh trên **không** có ô tìm kiếm |
| Q2 | Bấm một chip | URL có `?loai=<slug>`; danh sách lọc; bấm lại chip thì bỏ lọc |
| Q3 | Tìm "phở" | `/tim-kiem?q=phở`; hai tab có số; tab Món có hàng món, "Hết món" ở món hết |
| Q4 | Nhập giá "đến" < "từ" | lỗi tại ô, không gửi yêu cầu (tab Network) |
| Q5 | Tìm "zzzz" | trạng thái rỗng hai tab, có gợi ý đổi từ khóa |
| Q6 | Mở quán mẫu số 2 | món hết: ảnh xám, "Hết món", không nút |
| Q7 | Mở quán mẫu số 11 | "Quán đang tạm nghỉ, chưa nhận đơn"; mọi "Thêm" bị khóa |
| Q8 | Mở `/quan/abc` | "Không tìm thấy quán", không có yêu cầu tới server |
| Q9 | Bấm "Thêm" khi chưa đăng nhập, rồi đăng nhập khách | quay về đúng `/quan/:id`; giỏ chưa đổi |
| Q10 | Mở quán mẫu số 10 ("Chay An Nhiên", mọi món đang chờ duyệt nên thực đơn công khai rỗng) | "Quán chưa có món nào"; không có cột danh mục (US1 kịch bản 17) |

Riêng ở P1 (trước P2): khách hàng đã đăng nhập bấm "Thêm" chỉ thấy "Đặt món sẽ có ở bước sau"; từ P2 mở hộp thoại thêm món.

### US2 – Giỏ và đặt hàng (đăng nhập khách)

| # | Làm | Mong đợi |
|---|---|---|
| G1 | Ở quán mẫu số 1 thêm "Cơm niêu cá kho tộ", số lượng 2, ghi chú "ít hành" | khung giỏ bên phải có dòng; "Đã thêm Cơm niêu cá kho tộ vào giỏ"; huy hiệu giỏ = 1 |
| G2 | Thêm "Phở bò tái nạm" của quán mẫu số 2 | hộp thoại nêu tên quán số 1 ("Cơm Niêu Hương Sen"); "Giữ giỏ cũ" không đổi; "Xóa giỏ và thêm" → giỏ chỉ còn món quán 2 |
| G3 | `/gio-hang`: tăng số lượng, sửa ghi chú, xóa một dòng, "Xóa giỏ hàng" | số liệu đúng phản hồi server sau mỗi thao tác; xóa giỏ có hộp thoại |
| G4 | Đặt hàng với số điện thoại "12345" | lỗi tại ô, không gửi |
| G5 | Đặt hàng hợp lệ | sang `/don-hang/:id`, "Chờ quán xác nhận"; huy hiệu giỏ biến mất |
| G6 | Giá đổi giữa lúc xem và lúc đặt: kiểm chính bằng test tự động (`usePlaceOrder.test.tsx`: `409 PRICE_CHANGED` rồi đặt lại). Ảnh chụp: giả phản hồi `409 PRICE_CHANGED` cho `POST /orders` bằng chặn yêu cầu của công cụ trình duyệt (Playwright `route`). Không dựng ca thật bằng sửa món: sửa món ở 005 đưa món về chờ duyệt nên ra `DISH_UNAVAILABLE`, không phải giá đổi | hộp thoại "Giá đã thay đổi" có tổng cũ và mới; lần đặt sau gửi khóa **khác** |
| G7 | Tắt mạng (DevTools Offline), bấm "Đặt hàng", bật lại, bấm "Thử lại" | hai yêu cầu cùng `Idempotency-Key`; chỉ 1 đơn |
| G8 | Bấm "Đặt hàng" liên tục nhiều lần | nút khóa; chỉ 1 yêu cầu |
| G9 | Mở `/gio-hang` khi chưa đăng nhập | sang đăng nhập rồi quay lại `/gio-hang` |
| G10 | Đăng nhập chủ quán, mở `/gio-hang` | trang "Không có quyền"; thanh trên không có giỏ |

### US3 – Đơn của tôi (khách `mau.khach01` sau mục 3)

| # | Làm | Mong đợi |
|---|---|---|
| D1 | Mở `/don-hang` | 10 đơn mới nhất, không ảnh nhỏ; hai trang |
| D2 | Chip "Đã hủy" | `?trang-thai=da-huy`; chỉ đơn hủy |
| D3 | Mở đơn chờ xác nhận | tiến trình bước 1; "Quán còn mm:ss để xác nhận"; nút "Hủy đơn" |
| D4 | Để trang mở, chủ quán xác nhận đơn (mục 3 cách B) | trong ≤10 s đổi sang "Quán đã xác nhận", nút hủy biến mất |
| D5 | Chuyển sang tab khác 30 s rồi quay lại | tab Network không có yêu cầu `GET /orders/{id}` khi ẩn; có ngay khi quay lại |
| D6 | Hủy đơn chờ xác nhận kèm lý do | hộp thoại có ô lý do; xong hiện "Đã hủy", "Bạn đã hủy đơn", lý do, giờ hủy; không còn yêu cầu làm mới |
| D7 | Mở đơn hoàn tất | không có yêu cầu làm mới theo chu kỳ |
| D8 | Mở `/don-hang/999999999` | "Không tìm thấy đơn" |

## 5. Ảnh chụp để duyệt (chỉ ~1280×800)

Chụp bằng công cụ trình duyệt của phiên (Playwright MCP), lưu ở `specs/009-giao-dien-dat-hang-cod/anh/`, mở xem từng ảnh trước khi báo cáo. Mỗi trang: có dữ liệu, đang tải, rỗng, lỗi (lỗi giả bằng cách dừng service tương ứng hoặc chặn yêu cầu trong công cụ trình duyệt). Các hộp thoại lỗi khó dựng bằng dữ liệu thật (giá đổi, món bị loại lúc đặt, 503) chụp bằng phản hồi giả qua Playwright `route`; đang tải chụp bằng làm chậm phản hồi cùng cách.

| Trang | Ca thêm |
|---|---|
| Thanh trên (Phase nền, T022) | khách chưa đăng nhập, chủ quán |
| Thanh trên (cuối P2, T050) | khách hàng có giỏ (thấy huy hiệu) |
| `/` | lọc một loại hình |
| `/tim-kiem` | tab Quán, tab Món, rỗng, lỗi bộ lọc |
| `/quan/:id` | quán có bìa và logo, quán không bìa, quán tạm nghỉ, món tên rất dài, hộp thoại thêm món, hộp thoại đổi quán, khung giỏ ba dạng |
| `/gio-hang` | dòng hết món, quán tạm nghỉ, rỗng |
| `/thanh-toan` | lỗi biểu mẫu, hộp thoại giá đổi, hộp thoại món bị loại, lỗi 503 có "Thử lại" |
| `/don-hang` | lọc, rỗng |
| `/don-hang/:id` | chờ xác nhận (đếm ngược), đang giao, hoàn tất, đã hủy (khách hủy, quán từ chối), hộp thoại hủy, không tìm thấy |

Mỗi trang tự liệt kê ít nhất 3 điểm chưa tốt theo `docs/frontend-quy-luat-giao-dien.md` mục 11.4, sửa rồi chụp lại. Kiểm SC-006: không cuộn ngang ở 1280px; chữ nội dung ≥14px, chữ phụ ≥12px; một hành động chính mỗi màn hình.

Kiểm SC-002 (T061): ở trang quán, giỏ, đặt hàng, chi tiết đơn, so từng số tiền trên ảnh với JSON phản hồi trong tab Network; ghi kết quả vào `ket-qua.md`. Đo SC-001 (T063): một lượt bấm giờ tay, đã đăng nhập `mau.khach01`, từ `/` tới khi thấy `/don-hang/:id` (chọn quán mẫu số 1, thêm 2 món, sửa một ghi chú, nhập địa chỉ, đặt hàng); đạt khi dưới 3 phút.
