# Quickstart: kiểm chứng tính năng 005 (Thực đơn và kiểm duyệt món)

Hướng dẫn chạy và kiểm tra từng user story. Hợp đồng chi tiết: [contracts/menu-api.md](contracts/menu-api.md), [contracts/admin-dish-api.md](contracts/admin-dish-api.md), [contracts/dish-image.md](contracts/dish-image.md), [contracts/restaurant-events.md](contracts/restaurant-events.md), [contracts/gateway-delta.md](contracts/gateway-delta.md); dữ liệu: [data-model.md](data-model.md); quyết định: [research.md](research.md). Lệnh viết cho PowerShell trên Windows; dùng `curl.exe` (không phải alias `curl`). Chạy tự động các kịch bản ở mục 3 bằng `scripts/smoke-005.ps1` (mục 4).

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
# Chuỗi tiếng Việt đi qua tệp UTF-8 không BOM, không đi qua đối số dòng lệnh (mục 4.3)
$utf8 = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllText("$env:TEMP\danhmuc.json", '{"name":"Món chính"}', $utf8)
[IO.File]::WriteAllText("$env:TEMP\ten.txt", 'Bún bò Huế', $utf8)
[IO.File]::WriteAllText("$env:TEMP\mota.txt", 'Nước dùng đậm', $utf8)
curl.exe -s -X POST "$gw/restaurants/me/menu-categories" -H "Authorization: Bearer $m" -H "Content-Type: application/json" --data-binary "@$env:TEMP\danhmuc.json"
curl.exe -s -X POST "$gw/restaurants/me/dishes" -H "Authorization: Bearer $m" `
  -F "name=<$env:TEMP\ten.txt" -F "price=55000" -F "categoryId=1" -F "description=<$env:TEMP\mota.txt" -F "image=@bunbo.png;type=image/png"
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
| 30 yêu cầu ảnh công khai liên tiếp (D22 điểm 4 phương án A) | không `429` |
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

## 4. Kịch bản `scripts/smoke-005.ps1`

Gọi qua Gateway thật bằng `curl.exe`, theo mẫu `scripts/smoke-004.ps1`. Script **không tự khởi động service**.

| Mục | Mô tả |
|-----|-------|
| Tham số | `-Gateway` (mặc định `http://localhost:8080`); `-MarkdownOut <tệp>` ghi bảng tổng theo khối, số đo, tài khoản thử và bảng "Khối, Kịch bản, Mong đợi, Thực tế, Kết quả" (ghi đè cả tệp); `-AdminPassword` (mật khẩu Admin có sẵn) |
| Mật khẩu Admin | Lấy theo thứ tự: `-AdminPassword`; biến môi trường `SMOKE_ADMIN_PASSWORD`; không có cả hai thì dùng **mật khẩu seed dev** ghi trong script. Đây là ngoại lệ đã chấp nhận của quy tắc không ghi mật khẩu vào Git (T089): mật khẩu seed này công khai trong dữ liệu khởi tạo và tài liệu, chỉ dùng cho máy dev và **phải đổi trước demo** (sau khi đổi, truyền mật khẩu mới qua biến môi trường) |
| Mã thoát | `0` mọi kịch bản đạt (kịch bản "không kiểm được" không tính là trượt); `1` có kịch bản không đạt; `2` điều kiện tiên quyết hoặc tệp thử sai (gồm `flyway_schema_history` của `restaurant_db` khác `1,2,3`) |
| Điều kiện | Hạ tầng Compose đang chạy (script đọc DB bằng `docker compose exec postgres psql`); ba service đã đăng ký Eureka; Admin dev có sẵn (script không tạo Admin) |
| Dữ liệu | Hậu tố ngẫu nhiên (`smoke5<hậu tố>...`, tên quán và món chứa `Smoke5 <hậu tố>`), chạy lặp được. Mỗi lượt tạo 5 chủ quán, 1 khách hàng, 4 hồ sơ quán và **không xóa** dữ liệu; cuối lượt Admin từ chối hồ sơ quán còn chờ. Dọn theo mục 5 |

| Khối | Nội dung | Máy host | Docker |
|------|----------|----------|--------|
| Nền | Hai chủ quán đã duyệt, một chờ duyệt, một bị từ chối, một chưa nộp hồ sơ, một khách hàng; Admin; tệp thử | 26 | 26 |
| US5 | Danh mục (mục US5), gồm chữ hoa có dấu và NFD | 41 | 41 |
| US1 | Thêm món, ảnh, quyền (mục US1) | 54 | 54 (3 không kiểm được) |
| US2 | Admin duyệt, từ chối, sự kiện `outbox_events` | 35 | 35 |
| US3 | Sửa, gửi lại, ba vòng | 44 | 44 (3 không kiểm được) |
| US4 | Giá, còn/hết, xóa | 50 | 50 (1 không kiểm được) |
| US6 | Gỡ món, danh sách theo quán | 42 | 42 |
| Ảnh món | Công khai, chủ quán, Admin, `Cache-Control`, `ETag`/`304`, 30 yêu cầu liên tiếp, tệp mất | 42 | 39 (3 không kiểm được) |
| Bảo mật | Header giả, JWT bị sửa, sai vai trò, không token | 12 | 12 |
| Ngoài | Tạm ngưng nhận đơn, hai `curl.exe` song song duyệt cùng món, SC-001, SC-002 | 10 | 10 |
| **Tổng** | | **356** (356 đạt) | **353** (343 đạt, 0 không đạt, 10 không kiểm được) |

Kết quả chạy thật: [ket-qua-smoke.md](ket-qua-smoke.md) (máy host, 2026-11-30) và [ket-qua-smoke-docker.md](ket-qua-smoke-docker.md) (Docker, 2026-12-01).

### 4.1 Chế độ chạy từ máy host (kiểm được kho ảnh)

Ba service chạy từ máy host, hạ tầng ở Compose. Container ứng dụng đang chạy thì dừng trước (cổng 8080 đang bị chiếm): `docker compose --profile gateway stop api-gateway identity-service restaurant-service`. Chạy ba service như `specs/004-nha-hang/quickstart.md` mục 2 (bắt buộc `-Duser.timezone=UTC`), đặt `RESTAURANT_IMAGES_DIR` là đường dẫn tuyệt đối cho restaurant-service, rồi chạy script **trong phiên PowerShell có cùng biến đó**:

```powershell
$env:RESTAURANT_IMAGES_DIR = "$PWD\data\restaurant-images"
.\scripts\smoke-005.ps1 -MarkdownOut <tệp kết quả>
```

### 4.2 Chế độ Docker (service trong container)

```powershell
docker compose --profile gateway up -d --build      # chờ container healthy, rồi chờ thêm khoảng 1 phút nếu container vừa được tạo lại
Remove-Item Env:RESTAURANT_IMAGES_DIR -ErrorAction SilentlyContinue
.\scripts\smoke-005.ps1 -MarkdownOut specs\005-thuc-don\ket-qua-smoke-docker.md
```

Ngay sau khi một container được tạo lại, trạng thái `healthy` chưa đủ: Gateway còn dùng bản đăng ký Eureka cũ và có thể trả `503 SERVICE_UNAVAILABLE` trong một khoảng ngắn (ngày 2026-12-01, giờ UTC: `restaurant-service` đăng ký Eureka lúc 05:27:05, smoke bắt đầu lúc 05:27:17, Gateway trả `503` từ 05:27:43 đến 05:27:53, làm 10 kịch bản trượt; chạy lại sau đó đạt).

Script chỉ đọc kho ảnh khi thư mục dùng chung với máy host. Trong Docker, kho nằm ở volume `restaurant_images` nên 10 kịch bản ghi "không kiểm được"; ca tệp mất không sinh ba dòng phụ (đối chiếu kho trước khi xóa, xóa tay tệp, trạng thái món sau đó) nên tổng ít hơn 3.

| Bị bỏ qua | Số | Cách kiểm thay (làm tay sau khi chạy script) |
|-----------|----|----------------------------------------------|
| US1: tệp của món vừa thêm có trong kho; byte đúng ảnh đã gửi | 2 | `docker compose exec restaurant-service ls /data/restaurant-images` trước và sau một lần thêm món; tệp mới trùng `dishes.image_url`; `sha256sum` trong container bằng tệp đã gửi |
| US1, US3: không có tệp mồ côi hay `.part` sau các ca lỗi | 2 | Đối chiếu danh sách tệp của volume với `select image_url from dishes`: khớp hai chiều, không `.part` (một lần ở cuối, không sau từng nhóm ca lỗi) |
| US3: ảnh cũ đã bị xóa; ảnh mới có trong kho | 2 | Suy từ phép đối chiếu trên |
| US4: giữ tệp của món xóa mềm | 1 | `image_url` của món có `deleted_at` còn trong volume |
| Ảnh món: tệp mất trả `500 IMAGE_FILE_MISSING` qua ba đường | 3 | **Chưa có cách kiểm thay đã chạy**; ca này chỉ được kiểm ở chế độ máy host (và ở test tự động) |

Kiểm ảnh còn sau khi khởi động lại: thêm một món kèm ảnh, `docker compose restart restaurant-service`, chờ `healthy`, tải lại ảnh và so byte (đã làm 2026-12-01: `200` đúng byte).

### 4.3 Lưu ý khi viết script trên Windows PowerShell 5.1

- **Dấu nháy kép bị mất khi truyền đối số cho chương trình ngoài.** `-H "If-None-Match: $etag"` (với `$etag` có nháy) tới `curl.exe` thành giá trị không nháy: service trả `200` thay vì `304`, và các kịch bản kiểu "không bao giờ `304`" đạt mà không chứng minh gì. Ghi header ra tệp UTF-8 không BOM rồi truyền `-H "@tệp"`; ca phủ định phải có ca đối chứng dương (`304`) đi trước.
- Chuỗi tiếng Việt qua đối số dòng lệnh bị hỏng: trường chữ của biểu mẫu gửi bằng `-F "tên=<tệp"`, JSON bằng `--data-binary "@tệp"` (tệp UTF-8 không BOM); SQL truyền cho `psql` chỉ dùng dấu nháy đơn và ASCII.
- Tệp `.ps1` chứa tiếng Việt phải lưu **UTF-8 có BOM**.

## 5. Dọn dẹp

`docker compose down` (giữ dữ liệu) hoặc `docker compose down -v` (xóa sạch, kể cả volume `restaurant_images`). Xóa nhanh dữ liệu thử: `delete from dishes where name like '%Smoke5%'` (cascade `dish_documents`; `menu_categories` xóa theo `restaurants`); xóa tay các dòng `outbox_events` có `aggregate_type = 'Dish'` (**trước khi** có job phát outbox, nếu không sự kiện thử bị phát đi) và thư mục `RESTAURANT_IMAGES_DIR`. Dữ liệu thử của identity-service và hồ sơ quán thử của 004 xóa theo quickstart của 004.
