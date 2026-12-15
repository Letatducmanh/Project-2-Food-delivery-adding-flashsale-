# Quickstart: 011-vnpay-hoan-tien-qua-han

Hướng dẫn chạy và kiểm tra tính năng. Không chứa mã cài đặt; quyết định ở [research.md](research.md), cấu trúc ở [data-model.md](data-model.md), API ở [contracts/payment-api.md](contracts/payment-api.md), sự kiện ở [contracts/payment-events.md](contracts/payment-events.md). Lệnh viết cho Windows PowerShell 5.1 (dùng `;` thay cho `&&`).

## 1. Điều kiện

- Docker Desktop đang chạy; `docker compose up -d` (PostgreSQL 16, Redis, Kafka, Kafka UI, discovery-server). Chạy `.\scripts\gen-dev-keys.ps1` nếu chưa có `secrets/jwt-*.pem`.
- Dữ liệu mẫu đã nạp (`scripts/seed-sample-data.ps1`: chủ quán `mau.quan01`, khách mẫu).
- **Khóa cho Mock (và cho script smoke):** đặt trong phiên PowerShell, **không ghi vào tệp nào của repo**:

```powershell
$env:PAYMENT_PROVIDER   = 'mock'                              # mặc định, có thể bỏ
$env:VNPAY_TMN_CODE     = 'MOCK0001'                          # Mock có giá trị thay thế; chỉ cần khi PAYMENT_PROVIDER=vnpay
$env:VNPAY_HASH_SECRET  = [guid]::NewGuid().ToString('N')     # tự sinh, đủ dài; script smoke đọc cùng biến này
```

  Thiếu `VNPAY_HASH_SECRET`: payment-service vẫn chạy (COD không ảnh hưởng) nhưng lấy liên kết trả `503 PAYMENT_NOT_CONFIGURED` và IPN trả `97` (D146).
- **VNPay sandbox thật** (không bắt buộc): cần tài khoản tại `https://pay.vnpaytest.vn/dev-registration`; đặt `PAYMENT_PROVIDER=vnpay`, `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET` (bí mật, qua biến môi trường), và nếu email của VNPay ghi địa chỉ khác thì `VNPAY_URL`, `VNPAY_API_URL` (D145 U7). Cần địa chỉ công khai cho IPN thật (ngoài phạm vi smoke).

## 2. Chạy service

Chế độ host (mỗi service một cửa sổ, thêm VM option `-Duser.timezone=UTC`): `api-gateway`, `identity-service`, `restaurant-service`, `order-service`, `payment-service` (cổng ứng dụng 8090, quản trị 8091). Biến môi trường của mục 1 phải có trong cửa sổ chạy payment-service.

Chế độ container: `docker compose --profile gateway up -d --build` (Compose truyền `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET` và các biến thời hạn từ môi trường hoặc `.env`; payment-service không publish cổng).

**Thời hạn ngắn cho demo P3** (đặt trước khi chạy order-service; chỉ ảnh hưởng đơn tạo sau):

```powershell
$env:ORDER_PAYMENT_TIMEOUT = '1m'     # X, mặc định 10m
$env:ORDER_CONFIRM_TIMEOUT = '1m'     # Y, mặc định 7m
$env:ORDER_PAYMENT_GRACE   = '10s'    # G, mặc định 30s
```

## 3. Test tự động (cần Docker; Testcontainers PostgreSQL 16 và Kafka 4.3.1)

```powershell
.\mvnw -pl event-consumer-common,payment-service,order-service,api-gateway -am test
```

Mỗi Phase kết thúc bằng **một lần chạy sạch liền mạch** của các module đã đổi và của mọi module còn lại (SC-009: order-service 420, payment-service 68, api-gateway 530, event-consumer-common 18 và các module khác vẫn xanh, trừ các test đã được sinh viên duyệt đổi, [research.md](research.md) D160). Test không cần khóa thật: khóa sinh ngẫu nhiên khi chạy (D146).

| Phase | Kết thúc khi |
|---|---|
| 1 Nền | `V2` áp được; `SchemaMigrationTest` đã sửa xanh; `VnpaySigner`, Adapter (Mock, VNPay qua máy chủ HTTP giả), bộ phát `payment-events`, bên nhận order-service (chưa có xử lý nghiệp vụ) xanh; hành vi COD không đổi |
| 2 P1 | đặt đơn VNPAY, lấy liên kết, IPN đủ bảy trường hợp, `PaymentCompleted`/`PaymentFailed` làm đổi đơn, khách hủy ở `PENDING_PAYMENT`, COD `PAID` khi hoàn tất, Gateway: toàn bộ test xanh |
| 3 P2 | hoàn tiền, tiền về muộn, `PaymentRefunded` đặt `REFUNDED`, SC-004, SC-005 xanh |
| 4 P3 | bộ lập lịch, SC-006, SC-007 xanh |
| 5 | đột biến M1–M14 (mục 5), smoke trọn vẹn, `giai-thich-kiem-thu.md`, `ket-qua.md`, đồng bộ `docs/` (có duyệt) |
| 6 | `/speckit-converge` |

## 4. Smoke trọn luồng (SC-012, FR-403)

```powershell
.\scripts\smoke-011.ps1 -CheckDb                  # P1 và P2
.\scripts\smoke-011.ps1 -CheckDb -Expiry          # thêm P3; cần order-service chạy với ba biến thời hạn ngắn ở mục 2
```

Script **không tự khởi động service**, không in khóa, tự ký IPN bằng `$env:VNPAY_HASH_SECRET` (cùng thuật toán HMAC-SHA512 của service), đi qua Gateway; database chỉ đọc. Kết quả mong đợi (mỗi dòng là một bước đạt):

| Bước | Kỳ vọng |
|---|---|
| V0 điều kiện | Eureka thấy payment-service và order-service UP; `payment_db` có `payment_transactions`; topic `payment-events` tồn tại; `VNPAY_HASH_SECRET` có đặt (thiếu thì thoát `2`) |
| V1 đặt đơn VNPAY | `201`, đơn `PENDING_PAYMENT`, `paymentStatus = UNPAID` |
| V2 lấy liên kết | `201`; `paymentUrl` có `vnp_Amount = tổng × 100` và `vnp_SecureHash` (script không in URL); đọc trạng thái `PENDING`; lấy lần hai ra giao dịch mới |
| V3 IPN thành công | `RspCode 00`; ≤ 10 giây đơn `PENDING_CONFIRMATION`, `PAID`, có `confirmDeadline` (SC-001); `payments` `PAID`, một giao dịch `SUCCESS`, một dòng outbox `PaymentCompleted` `SENT` |
| V4 IPN lặp và sai | gọi lại → `02`; chữ ký sai → `97`; sai số tiền → `04`; mã giao dịch lạ → `01`; mỗi lần một dòng `vnpay_ipn_logs`, dữ liệu không đổi (SC-002) |
| V5 IPN thất bại | đơn mới → IPN thất bại → `00`, đơn `CANCELLED` lý do `PAYMENT_FAILED` |
| V6 từ chối đơn đã trả | quán `reject` đơn đã trả → lệnh hoàn `SUCCESS` (Mock), `payments` `REFUNDED`, đơn `paymentStatus = REFUNDED`, `status` vẫn `CANCELLED` (SC-004) |
| V7 tiền về muộn | khách hủy ở `PENDING_PAYMENT` → đơn `CANCELLED`; IPN thành công → `00`; một lệnh hoàn `LATE_PAYMENT` `SUCCESS`; không có `PaymentCompleted` |
| V8 COD | đơn COD đi hết vòng đời → `PAID`, `paid_at` có giá trị; payment-service không tạo lệnh hoàn |
| V9 (`-Expiry`) hết hạn | đơn không trả → `CANCELLED` `PAYMENT_TIMEOUT` trong `G + nhịp quét + 10 s`; đơn đã trả không xác nhận → `CANCELLED` `CONFIRMATION_TIMEOUT` và hoàn tiền; đơn COD quá hạn xác nhận → `CONFIRMATION_TIMEOUT` (SC-006) |

Thoát `0` đạt, `1` có bước không đạt, `2` thiếu điều kiện. Email khách thử khớp `smoke*@example.com` để `scripts/clean-test-data.ps1` dọn (script này được mở rộng cho `payment_db`, D159). `scripts/smoke-008.ps1` **vẫn chạy được** sau khi sửa hai bước E8 và E10 đã được duyệt ([research.md](research.md) D160).

## 5. Đột biến (SC-011) — làm thủ công ở Phase 5

Với mỗi mã dưới đây: sửa đúng một chỗ trong mã nguồn, chạy module liên quan, **phải có ít nhất một test đỏ** (tên test ghi vào `giai-thich-kiem-thu.md` khi viết test), rồi hoàn lại và chạy sạch lần cuối (không còn đột biến nào trong cây làm việc).

| Mã | Đột biến | Test dự kiến đỏ |
|---|---|---|
| M1 | bỏ kiểm chữ ký IPN | IPN sai chữ ký (SC-002) |
| M2 | ký không mã hóa URL | vectơ ký có khoảng trắng và dấu |
| M3 | bỏ đối chiếu số tiền | IPN sai số tiền |
| M4 | điều kiện thành công thành OR | IPN `ResponseCode 00` + `TransactionStatus ≠ 00` |
| M5 | bỏ kiểm trùng | IPN trùng, mười IPN (SC-003) |
| M6 | bỏ khóa dòng và điều kiện trạng thái ở `apply` | hai liên kết cùng thành công; hai IPN đồng thời |
| M7 | đổi một `RspCode` | từng mã của SC-002 |
| M8 | IPN thất bại đổi `payments` đã `PAID` | kịch bản 19 |
| M9 | bỏ chống lệnh hoàn thứ hai (`ON CONFLICT` và kiểm "từng có lệnh") | hủy và IPN đồng thời, đảo thứ tự (SC-004) |
| M10 | `retry_count` lệch một | SC-005 (đúng 3 lần gọi) |
| M11 | bỏ điều kiện `version`/trạng thái ở cập nhật đơn | hủy và `PaymentCompleted` đồng thời (SC-008) |
| M12 | đổi `<=` thành `<` ở ngưỡng hạn; bỏ `G`; thêm `G` cho `CONFIRMATION_TIMEOUT` | ngưỡng SC-006 |
| M13 | bỏ `SKIP LOCKED` ở bộ lập lịch | hai bản chạy song song (SC-007) |
| M14 | `PaymentCompleted` hồi sinh đơn đã hủy | kịch bản 23, 26 |

## 6. Kiểm tay (không có trong test tự động)

| Việc | Cách làm | Mục đích |
|---|---|---|
| Kafka ngừng | `docker compose pause kafka`, gọi IPN thành công, kiểm vẫn `00` và dòng outbox `PENDING`; `unpause`, kiểm `SENT` | outbox, FR-140 |
| Bộ phát bị giữ | như 010 quickstart mục 6 (dòng `FAILED` giữ các sự kiện sau của đơn) | vận hành |
| Hoàn tiền `FAILED` | đặt `app.payment.mock.refund-mode: fail` (biến `PAYMENT_MOCK_REFUND_MODE=fail`), hủy đơn đã trả: sau `N` lần gọi (mặc định 5; lần thứ `k` đến hạn tại `requested_at + (k−1)×T`, `T` = 30 giây, nên khoảng cách giữa hai lần có thể thấp hơn `T` tới một chu kỳ quét 5 giây cộng thời gian gọi, ví dụ 25–36 giây là bình thường; tổng khoảng 2 phút) lệnh `FAILED`, `payments` giữ `PAID`, đơn `CANCELLED` | SC-005 bằng mắt |
| VNPay sandbox thật (chỉ khi có tài khoản) | lấy liên kết với `PAYMENT_PROVIDER=vnpay`, trả bằng thẻ thử của VNPay, quan sát IPN (cần địa chỉ công khai) **và thử một lần hoàn tiền**; ghi kết quả vào `ket-qua.md` | **xác nhận U1, U2, U5** ([research.md](research.md) D145) |
| Gateway chặn | `curl`: không token tới `/api/payment-service/payments/orders/1` → `401`; `/api/payment-service/actuator/health` → `403`; `/api/payment-service/vnpay/return` → `401` | D158 |

## 7. Dọn dữ liệu

`.\scripts\clean-test-data.ps1` xóa tài khoản `smoke*@example.com` và dữ liệu liên quan ở các database, gồm `payment_db` (đã mở rộng). Dữ liệu mẫu của `seed-*` không bị xóa.
