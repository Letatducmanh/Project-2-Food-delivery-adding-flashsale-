# Quickstart: Khách xem quán (006)

Hướng dẫn chạy và kiểm. Chi tiết phản hồi ở [contracts/public-api.md](contracts/public-api.md), Gateway ở [contracts/gateway-delta.md](contracts/gateway-delta.md), đệm ở [data-model.md](data-model.md) mục 3.

## 1. Điều kiện

```powershell
docker compose up -d                 # postgres, redis, discovery-server, kafka
docker compose ps                    # postgres, redis healthy
```

- Chạy từ máy host: `api-gateway`, `identity-service`, `restaurant-service` (VM option `-Duser.timezone=UTC`; biến môi trường như `.env.example`; `REDIS_HOST=localhost`, `REDIS_PORT=6380`).
- Hoặc Docker: `docker compose --profile gateway up -d --build`.
- Dữ liệu mẫu: `scripts/seed-sample-data.ps1` (mục 15 của `docs/tien-do-thiet-ke-csdl.md`). Trước khi kiểm số lượng, dọn dữ liệu thử: `.\scripts\clean-test-data.ps1` (xem thử) rồi `-Apply`.

## 2. Test tự động

```powershell
.\mvnw -pl restaurant-service test
.\mvnw -pl api-gateway test
.\mvnw test                          # toàn bộ, kiểm không hồi quy
```

Cần Docker đang chạy (Testcontainers `postgres:16`, `redis:8`).

## 3. Kiểm tay theo user story (dữ liệu mẫu)

```powershell
$rs = 'http://localhost:8080/api/restaurant-service'
function Get-Pub([string]$path) { curl.exe -s -i "$rs$path" }
$bunbo = [uri]::EscapeDataString('bún bò')   # PowerShell 5.1: mã hóa trước, không đưa chữ có dấu thẳng vào đối số curl.exe
```

Mã quán đổi sau mỗi lần dựng dữ liệu: lấy `id` theo tên từ P1.

| Story | Lệnh | Kết quả mong đợi |
|-------|------|------------------|
| 1 | `Get-Pub '/restaurants'` | `totalElements` 11; 10 quán `OPEN` đứng trước, "Tiệm Bánh Hạt Dẻ" (`PAUSED`) cuối; không có "Hải Sản Biển Xanh" (chờ duyệt) |
| 1 | `Get-Pub '/restaurants?size=5&page=2'` | 1 quán; `page=9` → `content` rỗng; `size=101` → `400` tại `size` |
| 2 | `Get-Pub "/restaurants/<mã Phở Bát Đá Ông Tư>/menu"` | 10 món, 2 món `available=false`; không có số điện thoại ở chi tiết |
| 2 | menu "Trà Sữa Mây Chiều" (quán mẫu 5, có món không danh mục) | nhóm `id: null` đứng cuối |
| 2 | menu "Chay An Nhiên" | `categories: []` |
| 2 | chi tiết "Hải Sản Biển Xanh", mã `999999`; mã `abc` | `404`, `404`; `abc` không token → `401` |
| 2 | `Get-Pub '/dishes/<mã món>/image'` | `200`, ảnh |
| 3 | `Get-Pub '/restaurants?cuisine=mon-chay'` | "Cơm Niêu Hương Sen" (loại phụ) và "Chay An Nhiên"; `cuisine=khong-co` → `400` |
| 4 | `Get-Pub "/dishes?q=$bunbo"` và `q=bun%20bo`, `q=BUN%20BO` | cùng kết quả, có "Bún bò Huế giò heo"; `q=bun%20hue` không có món đó; `q=a` → `400`; không `q` → `400` |
| 5 | `Get-Pub '/restaurants?maxPrice=20000'` | 7 quán; `minPrice=5&maxPrice=1` → `400` tại `maxPrice` |
| 6 | Đọc thực đơn, rồi đổi giá một món bằng tài khoản chủ quán thử, đọc lại | giá mới ngay |

Xem đệm:

```powershell
docker compose exec -T redis redis-cli --scan --pattern 'restaurant:*'
docker compose exec -T redis redis-cli GET cuisine-types::all          # rỗng nếu chưa ai đọc /cuisine-types từ lần dọn gần nhất: Get-Pub '/cuisine-types' trước
docker compose exec -T redis redis-cli TTL 'restaurant:menu::<mã>'    # <= 600
```

Redis dừng (ảnh hưởng đăng nhập của cả hệ thống dev; bật lại ngay sau khi kiểm):

```powershell
docker compose stop redis
Get-Pub '/restaurants/<mã>/menu'     # 200, chậm thêm (Gateway khoảng 0,5 giây)
docker compose start redis
```

## 4. Kịch bản `scripts/smoke-006.ps1`

```powershell
$env:SMOKE_ADMIN_PASSWORD = '<mật khẩu Admin>'
.\scripts\smoke-006.ps1 -MarkdownOut specs\006-khach-xem-quan\ket-qua-smoke.md
.\scripts\smoke-006.ps1 -IncludeRedisDown                       # chỉ chạy khi chấp nhận dừng Redis dev
```

| Khối | Nội dung |
|------|----------|
| Nền | Điều kiện, đếm dữ liệu mẫu (so theo tên quán mẫu, không theo tổng, để dữ liệu thử khác không làm trượt) |
| Đọc | Story 1–5 trên dữ liệu mẫu; duyệt mọi trang; quét trường cấm |
| Ghi | Tạo quán thử, chủ quán thử; **17 thao tác W01–W17** của data-model mục 4, mỗi thao tác: nạp đệm → ghi → đọc lại → kiểm |
| Đệm | Khóa và TTL; ghi bản hỏng bằng `redis-cli SET` rồi đọc; "không tìm thấy" không tạo khóa |
| Bảo mật | Token sai, header giả, `/restaurants/me` không công khai, mã không phải số, `POST` → `405`, header giới hạn tần suất |
| Hiệu năng | SC-002 theo research D57 |
| Redis dừng (`-IncludeRedisDown`) | Đọc qua Gateway; ghi gọi thẳng `-ServiceUrl`; bật lại trong `finally` |

Mã thoát: 0 đạt hết, 1 có ca không đạt, 2 điều kiện không đủ. Ca đua đọc, ghi (Story 6 kịch bản 10) **chỉ** kiểm bằng test tự động.

**Chế độ máy host**: đủ mọi khối. **Chế độ Docker**: ghi thẳng cổng 8084 không được (không publish) → phần ghi của khối Redis dừng ghi "không kiểm được"; ghi lại hành vi đọc khi container `redis` dừng (đo ngày 2026-12-04: đọc công khai `200` trong 0,56–0,63 giây, `restaurant-service` vẫn `healthy`). Kết quả: `ket-qua-smoke-docker.md`.

**PowerShell 5.1**: không bọc `@(...)` quanh `List[object]` (dùng `.ToArray()`); hàm trả `return ,$mảng` thì nơi gọi không bọc thêm; không đẩy dữ liệu qua stdin vào container (BOM và `\r`), truyền bằng đối số hoặc tệp; JSON gửi bằng tệp UTF-8 không BOM; từ khóa có dấu dùng `[uri]::EscapeDataString`; giãn 130 ms giữa các lời gọi.

## 5. Dọn dẹp và Story 6 kịch bản 12

```powershell
.\scripts\clean-test-data.ps1            # xem thử: có thêm số khóa Redis sẽ xóa
.\scripts\clean-test-data.ps1 -Apply
docker compose exec -T redis redis-cli --scan --pattern 'restaurant:*'   # chỉ còn restaurant:gen::*
docker compose exec -T redis redis-cli --scan --pattern 'auth:*'         # khóa auth không bị đụng
```

Kiểm: nạp đệm cho quán thử trước khi dọn; sau khi dọn, chi tiết và thực đơn của quán thử trả `404`. Chạy lại khi Redis dừng: script cảnh báo, vẫn thoát như trước.
