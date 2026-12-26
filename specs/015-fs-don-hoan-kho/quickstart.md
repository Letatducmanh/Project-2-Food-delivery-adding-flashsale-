# Quickstart kiểm chứng 015

Cách kiểm sau khi implement. Ở bước plan **chưa chạy gì**. Lệnh dùng PowerShell 5.1, chạy từ gốc repo.

## 1. Điều kiện

- Docker chạy được (Testcontainers dùng PostgreSQL 16, Redis 8, Kafka 4.3.1) và có JDK 21.
- Đóng bớt ứng dụng nặng. Chạy **từng module một**, vì 014 đã thấy test chập chờn khi chạy hai module cùng lúc.

## 2. Kiểm tự động theo Phase

| Phase | Lệnh, chạy lần lượt | Kết quả mong đợi |
|---|---|---|
| P1 | `.\mvnw.cmd -pl order-service -am test`, rồi `.\mvnw.cmd -pl flashsale-service -am test`, rồi `.\mvnw.cmd -pl payment-service -am test` | xanh; US1 đủ 18 kịch bản |
| P2 | như trên, thêm `.\mvnw.cmd -pl api-gateway test` | xanh; US2 đủ 17 kịch bản |
| P3 | `.\mvnw.cmd -pl flashsale-service -am test`, rồi cả repo `.\mvnw.cmd -B -fae clean test` | xanh; US3 đủ 12 kịch bản |

Chỉ chạy một nhóm: thêm `"-Dgroups=concurrency"` hoặc `"-Dgroups=kafka"`. Bỏ nhóm nặng: `"-DexcludedGroups=concurrency,kafka"`.

## 3. Smoke `scripts/smoke-015.ps1`

Viết ở implement. **Sinh viên tự chạy trong PowerShell 5.1**, ở gốc repo; Claude không chạy thay.

| Biến | Dùng cho | Khi thiếu |
|---|---|---|
| `SEED_PASSWORD` | đăng nhập chủ quán mẫu | tự đặt trước; khối lệnh dừng ngay |
| `SMOKE_ADMIN_PASSWORD` | đăng nhập Admin | tự đặt trước; khối lệnh dừng ngay |
| `VNPAY_HASH_SECRET` | payment-service, kể cả ở chế độ mock. Thiếu thì bước 3 nhận `503 PAYMENT_NOT_CONFIGURED` | khối lệnh sinh giá trị ngẫu nhiên, **chỉ khi** cửa sổ chưa có |
| `FLASHSALE_RESERVATION_HOLD` | rút thời hạn giữ chỗ còn 1 phút để không phải chờ lâu | khối lệnh đặt rồi bỏ |

**Không sửa tệp `.env`** và không ghi giá trị nào vào tệp; biến của cửa sổ được Compose ưu tiên hơn `.env`. Phải dựng lại cả `api-gateway`: image hiện có được dựng trước khi giới hạn tốc độ riêng của đường mua (014 D223) vào mã.

Dán cả khối, để lỗi ở một lệnh dừng được các lệnh sau:

```powershell
& {
    foreach ($name in 'SEED_PASSWORD', 'SMOKE_ADMIN_PASSWORD') {
        if (-not [Environment]::GetEnvironmentVariable($name)) { throw "Thiếu biến $name; chưa làm gì" }
    }
    if (-not $env:VNPAY_HASH_SECRET) { $env:VNPAY_HASH_SECRET = [guid]::NewGuid().ToString('N') }

    docker compose --profile gateway build order-service flashsale-service api-gateway
    if ($LASTEXITCODE -ne 0) { throw 'Build lỗi; container chưa đổi' }

    try {
        $env:FLASHSALE_RESERVATION_HOLD = '1m'
        docker compose --profile gateway up -d
        if ($LASTEXITCODE -ne 0) { throw 'up -d lỗi' }

        docker compose --profile gateway up -d --wait flashsale-service
        if ($LASTEXITCODE -ne 0) { throw 'flashsale-service chưa khỏe; chưa chạy smoke' }
        Start-Sleep -Seconds 120   # chờ Gateway làm mới danh sách Eureka

        .\scripts\smoke-015.ps1 -WaitOnly      # chờ Gateway gọi được cả năm service
        if ($LASTEXITCODE -ne 0) { throw 'Gateway chưa gọi được đủ service; chưa chạy smoke' }

        .\scripts\smoke-015.ps1
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Smoke trượt; xem bảng kết quả ở trên' }
    } finally {
        # chạy cả khi smoke trượt hoặc bị Ctrl+C
        Remove-Item Env:FLASHSALE_RESERVATION_HOLD -ErrorAction SilentlyContinue
        docker compose --profile gateway up -d flashsale-service
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Chưa trả được thời hạn giữ chỗ về mặc định: chạy lại lệnh up -d flashsale-service' }
    }
}
docker compose --profile gateway exec flashsale-service printenv FLASHSALE_RESERVATION_HOLD   # phải in 5m
```

`up -d` chỉ trả về khi container đã chạy, chưa chắc Gateway đã thấy service qua Eureka. Vì vậy `-WaitOnly` gọi **qua Gateway**, tối đa 180 giây, và chỉ dùng lời gọi đọc (bảng dưới). `-WaitOnly` chỉ cần mỗi service trả lời một lần, nên vẫn qua được khi Gateway còn dùng mục Eureka của container cũ; vì vậy khối lệnh chờ `flashsale-service` khỏe rồi chờ thêm 120 giây trước đó.

| Service | Lời gọi | Đạt khi |
|---|---|---|
| identity-service | đăng nhập Admin và chủ quán mẫu | `200` |
| restaurant-service | `GET /api/restaurant-service/restaurants?size=1` | `200` |
| flashsale-service | `GET /api/flashsale-service/sessions` | `200` |
| order-service | `GET /api/order-service/merchant/orders/pending`, token chủ quán | `200` |
| payment-service | `GET /api/payment-service/admin/refunds?size=1`, token Admin | `200` |

Sai mật khẩu (`401`) thì dừng ngay, không chờ hết giờ.

| Bước | Làm | Mong đợi |
|---|---|---|
| 0 | kiểm hai mật khẩu, chờ Gateway gọi được cả năm service (như `-WaitOnly`) | đủ; nếu không thì thoát mã 2, chưa tạo dữ liệu nào |
| 1 | tạo phiên, duyệt món (cách của `smoke-014.ps1`), chờ `ACTIVE` | phiên mở |
| 2 | khách 1 mua 2 suất, hỏi `GET /reservations/{id}` mỗi giây | `ORDERED` kèm `orderId` trong 10 giây (SC-006) |
| 3 | đọc đơn và lấy liên kết thanh toán bằng API của 011 | đơn `FLASH_SALE`, `PENDING_PAYMENT`, đúng tổng tiền, có liên kết |
| 4 | khách 2 hỏi lượt giữ của khách 1; hỏi một mã sai dạng | đều `404 NOT_FOUND` |
| 5 | không trả tiền, chờ quá hạn | lượt giữ `RELEASED`, lý do `PAYMENT_TIMEOUT`; số suất trên Redis về như cũ |
| 6 | khách 1 mua lại món đó | `201`, có đơn mới |
| 7 | đặt một đơn COD thường rồi hủy | lượt giữ và số suất không đổi |
| 8 | xem Kafka UI hoặc đếm offset | hai topic thông điệp hỏng mới không có bản ghi |
| 9 (P3) | chờ phiên kết thúc + H + 2 phút | mỗi món một dòng lệch 0; khóa `fs:` của phiên không còn |
| 10 | hủy đơn của bước 6 nếu còn sống, chờ lượt giữ `RELEASED`, rồi mới dọn dữ liệu của phiên thử | không còn lượt giữ `RESERVED` hay `ORDERED` trước khi xóa; không có cảnh báo "không có lượt giữ" |

Script không in mật khẩu, token, thông tin nhận hàng hay nội dung thông điệp.

## 4. Đột biến

Danh sách ở [plan.md](plan.md). Với mỗi đột biến: sửa tạm, chạy test, phải đỏ đúng test đã ghi, sửa ngược đúng chỗ đó, chạy lại xanh, so mã băm tệp trước và sau. Không dùng `git checkout` để hoàn nguyên khi tệp còn thay đổi chưa commit.

## 5. Đo và ghi vào tài liệu kết quả

- Thời gian từ lúc giữ suất tới `ORDERED` trong smoke.
- Thời gian từ hạn giữ chỗ tới khi suất bán lại được.
- Thời gian chạy từng nhóm test nặng.
- Commit và ngày dựng ba image `order-service`, `flashsale-service`, `api-gateway` đã dùng cho smoke.
- Test chưa từng thấy đỏ và bằng chứng thay thế (danh sách ở đầu [tasks.md](tasks.md)).

## 6. Tài liệu hoàn thành

`tinh-nang-015-ket-qua.md`, `giai-thich-kiem-thu.md` (bảng yêu cầu, test, đột biến), delta của `contracts/` đưa vào tệp gốc của 008, 010, 013, 014, và `docs/tien-do-thiet-ke-csdl.md`.
