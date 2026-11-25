# Quickstart: kiểm chứng tính năng 004 (Nhà hàng đối tác: hồ sơ và kiểm duyệt)

Hướng dẫn chạy và kiểm tra từng user story. Hợp đồng chi tiết ở [contracts/restaurant-api.md](contracts/restaurant-api.md), [contracts/gateway-delta.md](contracts/gateway-delta.md), [contracts/restaurant-events.md](contracts/restaurant-events.md); dữ liệu ở [data-model.md](data-model.md); quyết định ở [research.md](research.md). Lệnh viết cho PowerShell trên Windows; dùng `curl.exe` (không phải alias `curl`). Chạy tự động toàn bộ các kịch bản dưới đây bằng `scripts/smoke-004.ps1` (mục 4).

## 1. Điều kiện

- Docker Desktop đang chạy; đã có `.env` (sao từ `.env.example`; tính năng này thêm `RESTAURANT_DB_URL`, `RESTAURANT_DB_PASSWORD`, `RESTAURANT_DOCUMENTS_DIR`).
- Cặp khóa dev đã có: `secrets/jwt-private.pem`, `secrets/jwt-public.pem` (nếu chưa: `.\scripts\gen-dev-keys.ps1`).
- Hạ tầng: `docker compose up -d --build` (PostgreSQL 16 đã có sẵn `restaurant_db` và role `restaurant_svc`, Redis, Kafka, discovery-server). Kiểm: `docker compose ps` toàn `healthy`.

## 2. Chạy các service từ IDE hoặc `mvnw` (cách phát triển)

**Bắt buộc `-Duser.timezone=UTC`** (Windows báo múi giờ `Asia/Saigon`, PostgreSQL 16 từ chối kết nối). Cần ba service cùng chạy từ máy host: identity-service (có tài khoản và token), restaurant-service, api-gateway.

restaurant-service (cổng 8084, quản trị 8085):

```powershell
$env:RESTAURANT_DB_URL        = "jdbc:postgresql://localhost:5434/restaurant_db"
$env:RESTAURANT_DB_PASSWORD   = "restaurant_dev_pwd"
$env:RESTAURANT_DOCUMENTS_DIR = "$PWD/data/restaurant-documents"      # thư mục lưu tệp giấy tờ (bị .gitignore)
$env:EUREKA_URL               = "http://localhost:8761/eureka"
.\mvnw -pl restaurant-service spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

identity-service và api-gateway chạy như `specs/002-tai-khoan/quickstart.md` mục 2. Kiểm: `http://localhost:8761` thấy `RESTAURANT-SERVICE`, `IDENTITY-SERVICE`, `API-GATEWAY`, địa chỉ là IP. Flyway chạy `V1`, `V2` lần đầu: `docker compose exec postgres psql -U restaurant_svc -d restaurant_db -c "select version from flyway_schema_history"` có hai dòng và `select count(*) from cuisine_types` bằng 12.

Biến dùng ở các lệnh dưới (token lấy bằng tính năng 002):

```powershell
$gw = "http://localhost:8080/api/restaurant-service"
$id = "http://localhost:8080/api/identity-service"
# Chủ quán: đăng ký rồi đăng nhập
curl.exe -s -X POST "$id/auth/register/merchant" -H "Content-Type: application/json" `
  -d '{\"fullName\":\"Chu Quan\",\"email\":\"chuquan1@example.com\",\"phone\":\"0911000001\",\"password\":\"matkhau123\"}'
$m = (curl.exe -s -X POST "$id/auth/login" -H "Content-Type: application/json" `
  -d '{\"email\":\"chuquan1@example.com\",\"password\":\"matkhau123\"}' | ConvertFrom-Json).accessToken
# Admin có sẵn từ dữ liệu khởi tạo của identity-service (mật khẩu dev, phải đổi trước khi demo)
$a = (curl.exe -s -X POST "$id/auth/login" -H "Content-Type: application/json" `
  -d '{\"email\":\"admin@giaodoan.local\",\"password\":\"Admin@123\"}' | ConvertFrom-Json).accessToken
```

Tạo ba tệp thử (nội dung thật, không ghi vào Git):

```powershell
New-Item -ItemType Directory -Force "$env:TEMP\smoke004" | Out-Null; Set-Location "$env:TEMP\smoke004"
[IO.File]::WriteAllBytes("gpkd.pdf", [Text.Encoding]::ASCII.GetBytes("%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF"))
[IO.File]::WriteAllBytes("attp.png", [Convert]::FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=="))
[IO.File]::WriteAllText("gia.pdf", "day khong phai pdf")     # đuôi .pdf nhưng nội dung là chữ
$big = New-Object byte[] (10 * 1048576 + 1); [Text.Encoding]::ASCII.GetBytes("%PDF-").CopyTo($big, 0); [IO.File]::WriteAllBytes("lon.pdf", $big)   # đúng 10 MiB + 1 byte (> 10 MiB)
```

## 3. Kịch bản theo user story

### US6 – Danh sách loại hình (công khai)

`curl.exe -s "$gw/cuisine-types"` (không token) → `200`, 12 phần tử, `displayOrder` 1 đến 12. Thêm `-H "Authorization: Bearer rac"` vẫn `200` (Gateway bỏ qua token ở đường công khai). `curl.exe -s -X POST "$gw/cuisine-types"` → `405`.

### US1 – Nộp hồ sơ và xem trạng thái (chủ quán)

```powershell
curl.exe -s -H "Authorization: Bearer $m" "$gw/restaurants/me"          # 404 RESTAURANT_NOT_FOUND (chưa nộp)
curl.exe -s -X POST "$gw/restaurants/me" -H "Authorization: Bearer $m" `
  -F "name=Quan Bun Bo Co Ba" -F "phone=0901 234 567" -F "street=12 Nguyen Trai" -F "ward=Phuong Ben Thanh" `
  -F "province=TP. Ho Chi Minh" -F "cuisineIds=2" -F "cuisineIds=1" `
  -F "businessLicense=@gpkd.pdf;type=application/pdf" -F "foodSafetyCertificate=@attp.png;type=image/png"
```

Mong đợi: `201`, `approvalStatus = PENDING`, `operatingStatus = PAUSED`, `phone = 0901234567`, `cuisines` theo thứ tự (loại 2 `position 1`), hai giấy `PENDING`, `ownerId` bằng mã của chủ quán.

| Thử | Mong đợi |
|-----|----------|
| Nộp lần hai | `409 RESTAURANT_ALREADY_EXISTS` |
| Tài khoản mới (chủ quán 2), thiếu `foodSafetyCertificate` | `400 VALIDATION_ERROR`, `errors[].field = foodSafetyCertificate` |
| `name` rỗng, `phone` = `090123`, `cuisineIds` 0 hoặc 3 mã hoặc trùng mã hoặc mã `999` | `400`, lỗi tại `name`, `phone`, `cuisineIds` |
| `businessLicense=@gia.pdf;type=application/pdf` (đuôi pdf, nội dung chữ) | `400`, lỗi tại `businessLicense` (kiểm theo nội dung) |
| `businessLicense=@gpkd.pdf;type=image/png` (khai báo sai loại) | `400`, lỗi tại `businessLicense` (khai báo mâu thuẫn nội dung) |
| `businessLicense=@lon.pdf` (10 MiB + 1 byte, đầu `%PDF-`) | `413 PAYLOAD_TOO_LARGE`, `errors[].field = businessLicense` (kích thước kiểm trước loại tệp, nên tệp quá cỡ luôn là 413) |
| Mỗi trường hợp lỗi ở trên | không có dòng mới ở `restaurants`, `restaurant_documents`, `outbox_events`, và không có tệp mới trong thư mục `RESTAURANT_DOCUMENTS_DIR` (SC-003) |
| Token khách hàng hoặc Admin gọi `POST /restaurants/me` | `403 FORBIDDEN` (Gateway) |
| Không token | `401 UNAUTHENTICATED` |

Kiểm DB: `select id, owner_id, approval_status, operating_status, version from restaurants` và `select doc_type, status, file_name, file_url, content_type, file_size_bytes from restaurant_documents`: `file_url` có dạng `<uuid>.pdf` / `<uuid>.png`, **không** chứa tên `gpkd.pdf` hay đường dẫn; thư mục lưu tệp có đúng hai tệp tương ứng.

Giới hạn ở Gateway: thân có `Content-Length` lớn hơn 21 MB bị `413` ngay ở Gateway (trước khi tới service); thân hơn 10 MiB một byte như trên (nhỏ hơn 21 MiB) qua Gateway và bị service từ chối theo từng tệp.

### US2 – Admin xem hàng chờ, duyệt giấy, duyệt hoặc từ chối hồ sơ

```powershell
curl.exe -s -H "Authorization: Bearer $a" "$gw/admin/restaurants/pending?page=0&size=20"
curl.exe -s -H "Authorization: Bearer $a" "$gw/admin/restaurants/<id>"
curl.exe -s -H "Authorization: Bearer $a" "$gw/admin/restaurants/<id>/documents/<docId>/file" -o out.bin -D -
curl.exe -s -X POST -H "Authorization: Bearer $a" "$gw/admin/restaurants/<id>/documents/<docId>/approve"
curl.exe -s -X POST -H "Authorization: Bearer $a" "$gw/admin/restaurants/<id>/approve"
```

| Thử | Mong đợi |
|-----|----------|
| Hàng chờ | Chỉ hồ sơ `PENDING`, sắp theo `submittedAt` tăng dần; `size=101` → `400` |
| Tải tệp | `200`, `Content-Type` đúng loại đã lưu, `Content-Disposition: attachment; filename*=UTF-8''...`, `X-Content-Type-Options: nosniff`, `Cache-Control: private, no-store`; byte nhận được bằng tệp đã nộp |
| Duyệt hồ sơ khi một giấy còn `PENDING` | `409 DOCUMENTS_NOT_APPROVED`, không đổi gì, `select count(*) from outbox_events` không đổi |
| Duyệt cả hai giấy rồi duyệt hồ sơ | `200`, `approvalStatus = APPROVED`, `reviewedBy`, `reviewedAt`, `operatingStatus = PAUSED`; `outbox_events` có **đúng một** `RestaurantApproved` (`PENDING`, `topic = restaurant-events`, `aggregate_id` = mã quán, payload đúng [contracts/restaurant-events.md](contracts/restaurant-events.md)) |
| Từ chối giấy với `reason` trống hoặc 501 ký tự | `400`, lỗi tại `reason` |
| Từ chối giấy hợp lệ | `200`, giấy `REJECTED` kèm lý do; hồ sơ vẫn `PENDING`, **không** sự kiện |
| Duyệt hoặc từ chối giấy/hồ sơ đã xử lý | `409 ALREADY_PROCESSED`, không đổi gì, không sự kiện |
| Từ chối hồ sơ (kèm lý do) | `200`, `REJECTED`; đúng một `RestaurantRejected` có `reason` |
| Token chủ quán hoặc khách hàng gọi đường `/admin/**` | `403 FORBIDDEN` |
| Hai Admin cùng duyệt một hồ sơ (chạy song song hai `curl.exe`) | đúng một `200`, một `409 ALREADY_PROCESSED`, đúng một sự kiện (kiểm bằng test song song, smoke chạy một lần kiểm tra tuần tự) |

### US3 – Chủ quán sửa và nộp lại hồ sơ bị từ chối

Từ hồ sơ bị từ chối ở US2 (một giấy `REJECTED` hoặc từ chối cả hồ sơ):

| Thử | Mong đợi |
|-----|----------|
| `GET /restaurants/me` | `approvalStatus = REJECTED`, `reviewNote` là lý do, mỗi giấy kèm trạng thái và ghi chú |
| `PUT /restaurants/me` với `version` đúng, đổi `name` và `cuisineIds` (đổi thứ tự hai loại) | `200`, vẫn `REJECTED`, `version` tăng; `restaurant_cuisines` đúng thứ tự mới (không vi phạm `uq_restaurant_cuisines_position`) |
| `PUT` lại với `version` cũ (hai tab) | `409 STALE_VERSION` |
| `POST /restaurants/me/documents/BUSINESS_LICENSE` thay giấy `REJECTED` hoặc giấy `PENDING` | `201`, giấy mới `PENDING`; giấy cũ `SUPERSEDED` (không còn trong `documents`); thư mục tệp vẫn giữ tệp cũ |
| Thay giấy đã `APPROVED` khi hồ sơ `REJECTED` | `409 DOCUMENT_LOCKED` |
| `POST /restaurants/me/resubmit` khi còn giấy `REJECTED` | `409 DOCUMENTS_REJECTED`, `errors[]` nêu loại giấy |
| Gửi lại khi đủ điều kiện | `200`, `PENDING`, `reviewNote`, `reviewedBy`, `reviewedAt` đều `null`; xuất hiện lại ở hàng chờ |
| `PUT` hoặc tải giấy khi hồ sơ `PENDING` | `409 RESTAURANT_LOCKED`; không đổi gì |
| Gửi lại khi hồ sơ `PENDING` hoặc `APPROVED` | `409 RESTAURANT_STATE_INVALID` |
| Lặp từ chối rồi gửi lại 3 vòng | Mỗi vòng về đúng `PENDING`, lý do cũ biến mất (SC-008) |

### US4 – Quán đã duyệt: sửa thông tin, phí giao, nhận đơn

| Thử | Mong đợi |
|-----|----------|
| `PUT /restaurants/me` đổi tên, địa chỉ, `deliveryFee: 15000`, `cuisineIds` | `200`, vẫn `APPROVED`, hiệu lực ngay, **không** sự kiện mới, hồ sơ không vào hàng chờ |
| `deliveryFee: -1`, `1000001`, `1.5`, `"abc"` | `400`, lỗi tại `deliveryFee` |
| `PUT /restaurants/me/operating-status` `{"status":"OPEN"}` | `200`, `OPEN`; gửi lại `OPEN` → `200`, giữ nguyên; `PAUSED` → `200` |
| Quán `PENDING` hoặc `REJECTED` gửi `OPEN` | `409 RESTAURANT_STATE_INVALID`; gửi `PAUSED` thì `200` |
| Chủ quán A đoán `documentId` của quán B ở `GET /restaurants/me/documents/{documentId}/file` | `404 DOCUMENT_NOT_FOUND`, cùng thân lỗi với giấy không tồn tại |

### US5 – Quán đã duyệt nộp giấy mới, Admin xử lý

| Thử | Mong đợi |
|-----|----------|
| Quán `APPROVED`, đang `OPEN`: `POST /restaurants/me/documents/BUSINESS_LICENSE` | `201`, giấy mới `PENDING`; quán vẫn `APPROVED` và `OPEN` (SC-009); giấy cũ vẫn `APPROVED` |
| Nộp tiếp giấy mới cùng loại | giấy chờ trước `SUPERSEDED`; chỉ còn một giấy `PENDING` của loại đó |
| Admin: `GET /admin/restaurants/pending-documents` | thấy quán đó kèm giấy `PENDING`; hồ sơ `PENDING` **không** xuất hiện ở đây |
| Admin duyệt giấy mới | `200`; giấy `APPROVED` cũ cùng loại thành `SUPERSEDED`; không sự kiện |
| Admin từ chối giấy mới kèm lý do | `200`; giấy cũ vẫn `APPROVED`; quán không đổi; chủ quán thấy lý do ở `documents` |

### Bảo mật: tự sửa vai trò ở phía client (qua Gateway thật)

| Thử | Mong đợi |
|-----|----------|
| Token chủ quán + header `X-User-Roles: ADMIN` và `X-User-Id: 1` gọi `GET /admin/restaurants/pending` | `403` (Gateway ghi đè header bằng giá trị từ token) |
| Cùng header giả gọi `GET /restaurants/me` | trả đúng quán của chủ quán trong token, không phải quán của `X-User-Id` giả |
| Sửa payload JWT (đổi `roles` thành `["ADMIN"]`, giữ nguyên chữ ký) rồi gọi đường Admin | `401 UNAUTHENTICATED` |
| Token khách hàng gọi `/restaurants/me` và `/admin/restaurants/pending` | `403` |
| Gọi trực tiếp cổng 8084 từ máy host | không nên tới được khi chạy trong Compose (không publish cổng); khi chạy từ IDE thì cổng mở trên máy dev, service vẫn trả `401 UNAUTHENTICATED` nếu thiếu `X-User-Id` |

### Tệp mất khỏi kho

Xóa tay tệp của một giấy khỏi `RESTAURANT_DOCUMENTS_DIR`, rồi `GET .../file` (Admin hoặc chủ quán) → `500 DOCUMENT_FILE_MISSING`, thân lỗi **không** chứa đường dẫn; nhật ký ERROR có mã giấy tờ. Trạng thái giấy không đổi.

### Tệp mồ côi

Liệt kê tệp trong kho không có bản ghi tương ứng (dùng sau các kịch bản lỗi): so danh sách `Get-ChildItem $env:RESTAURANT_DOCUMENTS_DIR` với `select file_url from restaurant_documents`. Kết quả mong đợi: không có tệp thừa và không có `.part`. Chỉ sau khi `kill -9` tiến trình giữa lúc ghi mới có thể còn tệp thừa (hạn chế đã nêu ở `research.md` D2).

## 4. Chạy test tự động và smoke

```powershell
.\mvnw -pl restaurant-service test     # cần Docker (Testcontainers postgres:16)
.\mvnw -pl api-gateway test            # bộ test của cổng, gồm đường công khai, luật vai trò, route tải tệp mới
.\mvnw test                            # cả dự án
.\scripts\smoke-004.ps1                # cần hạ tầng, api-gateway, identity-service, restaurant-service đang chạy
.\scripts\smoke-004.ps1 -MarkdownOut specs\004-nha-hang\ket-qua-smoke.md
```

Kết quả chấp nhận: 0 lỗi, 0 test bị bỏ qua; smoke thoát với mã 0. Ghi số lượng test, số kịch bản smoke và ngày vào `docs/tien-do-thiet-ke-csdl.md` và cuối `tasks.md` khi xong.

## 5. Dọn dẹp

`docker compose down` (giữ dữ liệu) hoặc `docker compose down -v` (xóa sạch, kể cả volume tệp giấy tờ). Xóa nhanh dữ liệu thử: `delete from restaurants where name like '%Smoke4%' or name like '%T095%'` (cascade xóa `restaurant_cuisines`, `restaurant_documents`); xóa tay các dòng `outbox_events` thử và thư mục `RESTAURANT_DOCUMENTS_DIR`. Dữ liệu thử của identity-service xóa theo quickstart của 002.
