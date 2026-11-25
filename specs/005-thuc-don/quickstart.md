# Quickstart: kiểm chứng tính năng 005 (Thực đơn và kiểm duyệt món)

Hướng dẫn chạy và kiểm tra từng user story. Hợp đồng chi tiết: [contracts/menu-api.md](contracts/menu-api.md), [contracts/admin-dish-api.md](contracts/admin-dish-api.md), [contracts/dish-image.md](contracts/dish-image.md), [contracts/restaurant-events.md](contracts/restaurant-events.md), [contracts/gateway-delta.md](contracts/gateway-delta.md); dữ liệu: [data-model.md](data-model.md); quyết định: [research.md](research.md). Lệnh viết cho PowerShell trên Windows; dùng `curl.exe` (không phải alias `curl`). Chạy tự động các kịch bản ở mục 3 bằng `scripts/smoke-005.ps1` (mục 4: **kế hoạch**, script viết ở bước thực hiện sau khi bạn duyệt `tasks.md`).

## 1. Điều kiện

Như `specs/004-nha-hang/quickstart.md` mục 1 và 2 (Docker, `.env`, khóa dev, hạ tầng, ba service chạy từ máy host với `-Duser.timezone=UTC`, token chủ quán và Admin). Khác ở 005:

- Thêm biến thư mục kho ảnh vào `.env` và khi chạy từ IDE: `RESTAURANT_IMAGES_DIR` (mặc định `./data/restaurant-images`, bị `.gitignore`; Docker `/data/restaurant-images`, volume `restaurant_images`):

```powershell
$env:RESTAURANT_IMAGES_DIR = "$PWD/data/restaurant-images"
```

- Flyway chạy thêm `V3` khi restaurant-service khởi động: kiểm `docker compose exec postgres psql -U restaurant_svc -d restaurant_db -c "select version, success from flyway_schema_history order by installed_rank"` có ba dòng `1`, `2`, `3`; `\d dishes` có cột `submitted_at`, `resubmitted`; `\di uq_menu_categories_name_ci idx_dishes_pending_queue` có hai chỉ mục và **không còn** `idx_dishes_pending`.
- Cần **một quán đã duyệt**: dùng luồng của 004 (chủ quán nộp hồ sơ hai giấy; Admin duyệt hai giấy và duyệt hồ sơ). Bật nhận đơn không bắt buộc (C7: tạm ngưng vẫn quản lý thực đơn được). Cần thêm: một quán **chờ duyệt** và một quán **bị từ chối** (để kiểm điều kiện chung), một chủ quán **thứ hai** có quán đã duyệt (để kiểm quyền sở hữu), một tài khoản khách hàng.
- Hai tệp ảnh thử (nội dung thật, không vào Git): một PNG hợp lệ (như `attp.png` của quickstart 004), một JPEG nhỏ hợp lệ, một PDF (`%PDF-...`) để thử từ chối, một tệp chữ đặt tên `.png`, và một ảnh PNG đúng **5 MiB + 1 byte** (đầu PNG hợp lệ, phần sau là byte tùy ý) cùng một ảnh đúng **5 MiB** để thử biên.

```powershell
$gw = "http://localhost:8080/api/restaurant-service"
# $m (token chủ quán 1 đã duyệt), $m2 (chủ quán 2 đã duyệt), $a (Admin), $c (khách hàng) lấy như quickstart 004
curl.exe -s -X POST "$gw/restaurants/me/menu-categories" -H "Authorization: Bearer $m" -H "Content-Type: application/json" -d '{\"name\":\"Món chính\"}'
curl.exe -s -X POST "$gw/restaurants/me/dishes" -H "Authorization: Bearer $m" `
  -F "name=Bún bò Huế" -F "price=55000" -F "categoryId=1" -F "description=Nước dùng đậm" -F "image=@bunbo.png;type=image/png"
```

## 2. Chạy test tự động

```powershell
.\mvnw -pl restaurant-service test     # cần Docker (Testcontainers postgres:16); gồm V3 và mọi test của 004 còn nguyên
.\mvnw -pl api-gateway test            # đường công khai ảnh, route tải ảnh 6 MiB, luật vai trò mới
.\mvnw test                            # cả dự án
```

Kết quả chấp nhận: 0 lỗi, 0 test bị bỏ qua. `FlywayMigrationTest` của 004 (đang khẳng định **không có `V3`**) phải đã được sửa thành `V1`, `V2`, `V3`.

## 3. Kịch bản theo user story

Mỗi dòng là một kịch bản của smoke (mục 4). `->` là điều mong đợi.

### US1 – Thêm món và xem danh sách (chủ quán)

| Thử | Mong đợi |
|-----|----------|
| Chủ quán 1 (đã duyệt) thêm món hợp lệ có ảnh PNG | `201`, `PENDING`, `available = true`, `version = 0`, `categoryName` đúng; DB: `submitted_at` khác `NULL`, `resubmitted = false`; có tệp `<UUID>.png` trong kho ảnh |
| Danh sách món | `200` trang, món vừa tạo xuất hiện, thứ tự mã tăng dần |
| Thêm món thiếu ảnh / ảnh là PDF / tệp chữ đặt tên `.png` / ảnh rỗng | `400 VALIDATION_ERROR`, `errors[].field = image`; không món mới; kho ảnh không thêm tệp |
| Ảnh 5 MiB + 1 byte | `413 PAYLOAD_TOO_LARGE` tại `image` (Gateway cho qua vì dưới 6 MiB; service từ chối); ảnh đúng 5 MiB → `201` |
| Giá `0`, `-5`, `abc`, `10000001`, `1.5`, `99999999999999999999`; tên rỗng, 151 ký tự; mô tả 1001 ký tự | `400`, lỗi theo trường (`price`, `name`, `description`) |
| `categoryId` của quán khác hoặc không tồn tại | `400` tại `categoryId`; không món mới |
| Chủ quán có quán chờ duyệt, bị từ chối, chưa nộp hồ sơ | `409 RESTAURANT_STATE_INVALID`, `409 RESTAURANT_STATE_INVALID`, `404 RESTAURANT_NOT_FOUND` |
| Chủ quán 2 đọc, sửa, xóa món của chủ quán 1 (đoán mã) | `404 DISH_NOT_FOUND`, cùng thân lỗi với mã không tồn tại |
| Khách hàng hoặc Admin gọi đường chủ quán; không token | `403`, `403`, `401` |
| Lỗi giữa chừng khi ghi DB (test tích hợp, ném lỗi giả ở repository) | không món, không tệp ảnh mồ côi (SC-003) |

### US2 – Admin xem hàng chờ, duyệt hoặc từ chối

| Thử | Mong đợi |
|-----|----------|
| Admin `GET /admin/dishes/pending` | `200`, món vừa tạo, `requestType = NEW`, `restaurantName` đúng; sắp theo `submittedAt` rồi `id` |
| `GET /admin/dishes/{id}` và `.../image` | chi tiết đủ thông tin quán; ảnh `200` đúng loại, `Content-Disposition: inline`, `ETag` |
| Duyệt | `200 APPROVED`, `reviewedBy`, `reviewedAt`; món rời hàng chờ; DB có đúng một `outbox_events` `DishApproved` (`aggregate_type = Dish`, `PENDING`, `topic = restaurant-events`) |
| Từ chối không lý do, chỉ khoảng trắng, 501 ký tự | `400` tại `reason`; món vẫn `PENDING`; không sự kiện |
| Từ chối có lý do | `200 REJECTED`, `reviewNote`; đúng một `DishRejected` kèm `reason` |
| Duyệt hoặc từ chối món không còn `PENDING` | `409 ALREADY_PROCESSED`; không đổi, không sự kiện thêm |
| Hai `curl.exe` song song duyệt cùng món (kiểm nhanh) | đúng một `200`, một `409 ALREADY_PROCESSED`, một sự kiện (bằng chứng kỹ ở `ConcurrentDishReviewTest`) |
| Chủ quán, khách hàng gọi đường Admin; không token | `403`, `403`, `401` |
| Hàng chờ phân trang `size=1`, `size=101`, `page=-1` | trang 1 phần tử; hai ca sau `400` |

### US3 – Sửa món và gửi lại món bị từ chối

| Thử | Mong đợi |
|-----|----------|
| Sửa mô tả món `REJECTED` bằng `PUT` multipart (`version` đúng) | `200 PENDING`, `reviewNote = null`, `submittedAt` mới hơn, món xuống **cuối** hàng chờ với `requestType = RESUBMISSION` (`resubmitted = true` ở DB) |
| Sửa tên món `APPROVED` | `200 PENDING`, tạm ẩn; ảnh công khai trả `404` (sau tối đa 60 giây nếu đã nằm trong bộ nhớ đệm) |
| Sửa kèm ảnh mới | ảnh cũ bị xóa khỏi kho sau khi lưu; ảnh mới có trong kho |
| Sửa món `PENDING` | `409 DISH_LOCKED`; không đổi |
| Sửa món `REMOVED` | `409 DISH_REMOVED` |
| `PUT` với dữ liệu y hệt (không ảnh mới) | `200`, không đổi trạng thái, `version` không tăng |
| `version` cũ (hai tab) | `409 STALE_VERSION` |
| Ba vòng: `REJECTED` → sửa → `PENDING` → từ chối → sửa ... | luôn về đúng `PENDING`, lý do cũ biến mất, xuất hiện lại trong hàng chờ (SC-010) |
| Đổi danh mục món `APPROVED` / `REJECTED` / `PENDING` / `REMOVED` | `200` giữ `APPROVED`; `200` giữ `REJECTED`; `409 DISH_LOCKED`; `409 DISH_REMOVED` |
| Đổi danh mục (đường 11) sang `categoryId` của quán khác, không tồn tại hoặc không phải số | `400 VALIDATION_ERROR`, `errors[].field = categoryId` (không phải `404`); món không đổi |

### US4 – Đổi giá, còn/hết món, xóa món

| Thử | Mong đợi |
|-----|----------|
| Đổi giá món `APPROVED` | `200`, giá mới ngay, vẫn `APPROVED`, **không** vào hàng chờ, không sự kiện (SC-005) |
| Đổi giá món `REJECTED` | `200 PENDING` (gửi lại), loại `RESUBMISSION` |
| Đổi giá món `PENDING` / `REMOVED` | `409 DISH_LOCKED` / `409 DISH_REMOVED` |
| Đổi giá sai (0, âm, 10000001, không phải số) | `400` tại `price` |
| Đặt hết món rồi còn món; đặt đúng giá trị đang có | `200`, đổi ngay; lần lặp `200` và `version` không đổi |
| Còn/hết món ở `PENDING` / `REMOVED` | `409 DISH_LOCKED` / `409 DISH_REMOVED` |
| Xóa món ở từng trạng thái (`PENDING`, `APPROVED`, `REJECTED`, `REMOVED`) | `204`; món biến mất khỏi danh sách và hàng chờ; DB còn dòng với `deleted_at` khác `NULL`; ảnh công khai `404` |
| Mọi thao tác trên món đã xóa mềm (xem, sửa, đổi giá, xóa lại, Admin duyệt, ảnh) | `404 DISH_NOT_FOUND` |

### US5 – Danh mục món

| Thử | Mong đợi |
|-----|----------|
| Tạo `Món chính`, `Đồ uống`, `Tráng miệng` | `201`, `displayOrder` 0, 1, 2 |
| Tạo `MÓN CHÍNH`, `món chính`, `  Món chính  ` | `409 CATEGORY_NAME_TAKEN`, `errors[].field = name`; tạo `Mon chinh` (không dấu) thành công; tạo `Món chính` ở quán 2 thành công |
| Tên chữ hoa có dấu: `ĐỒ UỐNG` khi đã có `Đồ uống`; `Ế` / `ế` | `409` (kiểm `lower()` với tiếng Việt, D19) |
| Tên dạng Unicode tổ hợp (NFD) của `Món chính` | `409` (đã chuẩn hóa NFC) |
| Đổi tên thành tên trùng danh mục khác; đổi chữ hoa thường của chính nó | `409`; `200` |
| Sắp xếp với danh sách thiếu, thừa, trùng mã (kể cả mã lạ hoặc của quán khác) | `409 CATEGORY_LIST_CHANGED`; danh sách đủ: `200`, liệt kê đúng thứ tự mới |
| Gán món vào danh mục rồi xóa danh mục | `204`; món còn, `categoryId = null`, trạng thái duyệt và còn/hết món **không đổi**, không về `PENDING` (SC-009); món `PENDING` vẫn giữ nguyên `submitted_at` |
| `{categoryId}` của quán khác hoặc không tồn tại trên đường dẫn: đổi tên (đường 3), xóa (đường 5) | `404 CATEGORY_NOT_FOUND` |
| Sắp xếp (đường 4) có mã danh mục lạ hoặc của quán khác trong `categoryIds` | `409 CATEGORY_LIST_CHANGED` (không phải `404`) |
| Quán chưa duyệt thao tác danh mục | `409 RESTAURANT_STATE_INVALID` |

### US6 – Admin gỡ món vi phạm

| Thử | Mong đợi |
|-----|----------|
| Admin tìm món: `GET /admin/restaurants/{id}/dishes?status=APPROVED` rồi `GET /admin/dishes/{id}` | trang món `APPROVED` của quán; chi tiết đủ; quán không tồn tại `404 RESTAURANT_NOT_FOUND`; `status=XYZ` `400` |
| Gỡ món `APPROVED` kèm lý do | `200 REMOVED`, `reviewNote`; **không** sự kiện; ảnh công khai `404`; chủ quán thấy `REMOVED` kèm lý do ở danh sách |
| Gỡ không lý do, lý do chỉ khoảng trắng, 501 ký tự | `400` tại `reason` |
| Gỡ món `PENDING` / `REJECTED` | `409 DISH_STATE_INVALID` |
| Gỡ món đã `REMOVED`; hai Admin cùng gỡ | `409 ALREADY_PROCESSED` |
| Chủ quán sửa, đổi giá, đổi danh mục, còn/hết món bị gỡ | `409 DISH_REMOVED`; xóa mềm được `204` |
| Muốn bán lại: tạo món mới | món mới mã mới, `PENDING`, `resubmitted = false` |

### Ảnh món (FR-037)

| Thử | Mong đợi |
|-----|----------|
| `GET /dishes/{id}/image` **không token** khi món `PENDING` / `REJECTED` / `REMOVED` / đã xóa / không tồn tại / mã `abc` | `404 DISH_NOT_FOUND` cùng thân lỗi (mã `abc`: Gateway không khớp đường công khai nên `401`) |
| Món `APPROVED` không token; token rác | `200`, `Cache-Control: public, max-age=60`, `ETag`, `nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `Content-Type` đúng loại |
| `If-None-Match` đúng `ETag`, món còn `APPROVED` / vừa bị gỡ | `304` / `404` (không bao giờ `304` cho món không đủ điều kiện) |
| 30 yêu cầu ảnh công khai liên tiếp (nếu duyệt phương án A của D22 điểm 4) | không `429` |
| Đường chủ quán xem ảnh món mọi trạng thái; chủ quán 2; Admin | `200`, `404`, `200`; `Cache-Control: private, no-cache` |
| Tệp ảnh bị xóa tay khỏi kho | `500 IMAGE_FILE_MISSING`, thân lỗi không chứa đường dẫn |
| `POST /dishes/{id}/image` không token | qua Gateway, `405 METHOD_NOT_ALLOWED` từ service |

### Bảo mật qua Gateway thật

| Thử | Mong đợi |
|-----|----------|
| Token chủ quán + header giả `X-User-Roles: ADMIN`, `X-User-Id: 1` gọi `GET /admin/dishes/pending` | `403` |
| Cùng header giả gọi `GET /restaurants/me/dishes` | trả món của chủ quán trong token |
| Sửa payload JWT (đổi `roles`) gọi đường Admin | `401` |
| Token khách hàng gọi đường chủ quán và Admin | `403` |

### Tạm ngưng nhận đơn (C7) và tệp mồ côi

- Chủ quán đặt `PAUSED` (hoặc để mặc định `PAUSED` sau duyệt) rồi thêm món, đổi giá, tạo danh mục → vẫn thành công.
- Sau các kịch bản lỗi: so `Get-ChildItem $env:RESTAURANT_IMAGES_DIR` với `select image_url from dishes`; không có tệp thừa và không có `.part` (trừ sau `kill -9` giữa lúc ghi, hạn chế như D2 của 004). Ảnh cũ sau khi thay phải đã bị xóa.

## 4. Kế hoạch kịch bản `scripts/smoke-005.ps1` (chưa viết)

Theo mẫu `scripts/smoke-004.ps1`: tham số `-Gateway`, `-MarkdownOut`; thư mục tạm riêng; `curl.exe -F "tên=@tệp"` cho tệp và `--data-binary "@tệp"` cho JSON (UTF-8 không BOM); dữ liệu có hậu tố ngẫu nhiên (chạy lặp được); bảng kết quả "Kịch bản | Mong đợi | Thực tế | Kết quả"; thoát mã 0 (đạt hết), 1 (có kịch bản không đạt), 2 (điều kiện tiên quyết sai); kịch bản kiểm kho tệp ghi "không kiểm được" khi kho nằm trong volume Docker.

| Khối | Nội dung | Số kịch bản dự kiến |
|------|----------|---------------------|
| Nền | Tạo hai chủ quán đã duyệt, một chủ quán chờ duyệt, một bị từ chối, một chưa nộp hồ sơ, một khách hàng; Admin có sẵn; tệp thử | khoảng 25 |
| US5 danh mục | Mục US5 ở trên | khoảng 25 |
| US1 thêm món, ảnh, quyền | Mục US1 | khoảng 35 |
| US2 Admin duyệt, từ chối, sự kiện | Mục US2; kiểm `outbox_events` bằng `docker compose exec postgres psql` | khoảng 30 |
| US3 sửa, gửi lại, ba vòng | Mục US3 | khoảng 30 |
| US4 giá, còn/hết, xóa | Mục US4 | khoảng 30 |
| US6 gỡ món, danh sách theo quán | Mục US6 | khoảng 20 |
| Ảnh món | Mục "Ảnh món": công khai, chủ quán, Admin, bộ nhớ đệm, ETag, 30 yêu cầu liên tiếp, tệp mất | khoảng 30 |
| Bảo mật qua Gateway | Header giả, JWT bị sửa, sai vai trò, không token | khoảng 10 |
| Ngoài | Tạm ngưng nhận đơn, hai `curl.exe` song song duyệt cùng món, đo thời gian SC-001 (thêm món kèm ảnh 5 MiB, ngưỡng 5 giây) và SC-002 (3 lời gọi) | khoảng 10 |

Tổng dự kiến khoảng 245 kịch bản. Số liệu thật ghi vào `specs/005-thuc-don/ket-qua-smoke.md` khi chạy (theo mẫu `specs/004-nha-hang/ket-qua-smoke.md`).

## 5. Dọn dẹp

`docker compose down` (giữ dữ liệu) hoặc `docker compose down -v` (xóa sạch, kể cả volume `restaurant_images`). Xóa nhanh dữ liệu thử: `delete from dishes where name like '%Smoke5%'` (cascade `dish_documents`; `menu_categories` xóa theo `restaurants`); xóa tay các dòng `outbox_events` có `aggregate_type = 'Dish'` (**trước khi** có job phát outbox, nếu không sự kiện thử bị phát đi) và thư mục `RESTAURANT_IMAGES_DIR`. Dữ liệu thử của identity-service và hồ sơ quán thử của 004 xóa theo quickstart của 004.
