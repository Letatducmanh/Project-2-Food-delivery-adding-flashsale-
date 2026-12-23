# Quickstart kiểm chứng 014

Tài liệu này mô tả **cách kiểm** sau khi implement. Ở bước plan **chưa chạy gì** (không dựng container, không seed, không smoke). Lệnh dùng PowerShell 5.1 (`;` thay cho `&&`); chạy từ gốc repo. Chạy từ IDE phải thêm `-Duser.timezone=UTC`.

## 1. Điều kiện

- Docker chạy được (Testcontainers kéo `postgres:16`, `redis:8`, `apache/kafka:4.3.1`).
- JDK 21. Không cần dựng `docker compose` cho phần test tự động.
- Đã chạy test của 013 xanh trên nhánh (nền cho 014).

## 2. Kiểm tự động theo Phase

| Phase | Lệnh | Kết quả mong đợi |
|---|---|---|
| P1 | `.\mvnw.cmd -pl flashsale-service test` và `.\mvnw.cmd -pl api-gateway test` | xanh; có test script Lua, validator, đường mua, vai trò, mã lỗi (`ErrorEnvelopeTest` đã đổi), Gateway route và giới hạn tốc độ |
| P2 | `.\mvnw.cmd -pl flashsale-service test` (nhãn `concurrency` gồm C1–C7) | xanh; sáu bất biến của FR-204 đúng sau **mỗi** lần lặp trong 20 lần |
| P3 | `.\mvnw.cmd -pl flashsale-service test` | xanh; `BuildWiringTest` đã đổi; thông điệp Kafka khớp hợp đồng |

Chạy riêng một nhóm: `.\mvnw.cmd -pl flashsale-service test "-Dtest=Reserve*Test"` hoặc theo nhãn `-Dgroups=concurrency`.

## 3. Smoke `scripts/smoke-014.ps1` (chỉ viết ở implement; chỉ chạy khi sinh viên đồng ý)

Chế độ Docker, **một lần** (cat-giam-pham-vi mục 6 điều 4). Điều kiện: `docker compose --profile gateway up -d` đã chạy toàn bộ. Không có mật khẩu hay token cứng trong script (đọc từ biến môi trường như `smoke-013.ps1`). Luồng:

1. Đăng nhập Admin, tạo phiên bắt đầu sau ~1 phút, đăng ký và duyệt một món `total_quantity = 3`, `max_per_customer = 2` (cách `smoke-013`).
2. Đợi phiên `ACTIVE` (bộ lập lịch).
3. Đăng ký hai khách; khách 1 mua `quantity = 1` → `201`; đọc `reservationId`, `expiresAt`.
4. Khách 1 mua lại → `409 ALREADY_RESERVED` kèm **đúng** `reservationId`.
5. Khách 2 mua `quantity = 3` → `409 LIMIT_EXCEEDED`; mua `quantity = 2` → `409 SOLD_OUT`; mua `quantity = 1` → `201`.
6. Không đăng nhập → `401`; `MERCHANT` → `403`.
7. 8 yêu cầu liên tiếp của một khách trong 1 giây → có `429` (Gateway).
8. Kiểm trong `flashsale_db` (qua `docker compose exec postgres psql`): `sold_quantity` = 2, hai dòng `flash_sale_reservations`, hai dòng outbox `FlashSaleReserved`.
9. Kiểm Kafka: `docker compose exec kafka` đọc topic `flashsale-events`: có đúng hai thông điệp `FlashSaleReserved` (và thông điệp `FlashSaleSessionStarted` của phiên); không có `recipientPhone` trong **nhật ký** của service.
10. Dừng Kafka (`docker compose stop kafka`), khách 3 mua → vẫn `201`; dòng outbox `PENDING`; bật lại Kafka → trong ít giây thành `SENT`.
11. Dọn: xóa dữ liệu smoke (cách 013).

Script in từng bước PASS/FAIL, không in token. Cần giữ sạch dữ liệu: smoke tạo phiên có tiền tố tên riêng để dọn được.

## 4. Đột biến (SC-005)

Danh sách L1–L8, R1–R2, S1–S9, P1–P2 ở [research.md](research.md) D221. Với mỗi đột biến: sửa mã tạm, chạy bộ test, **phải đỏ đúng test ghi sẵn**, hoàn nguyên bằng `git checkout -- <tệp>` (không commit). Ghi kết quả vào `tinh-nang-014-ket-qua.md` (bảng: mã đột biến, tệp sửa, test đỏ, ngày). Một đột biến mà không test nào đỏ là lỗi của bộ test và phải sửa trước khi đóng Phase.

## 5. Đo cần làm ở implement (ghi vào kết quả)

| Đo | Cách | Ghi |
|---|---|---|
| Thời gian từng kịch bản đồng thời C1–C7 | `mvnw -pl flashsale-service test -Dgroups=concurrency` | so với ước lượng ~55 s của plan |
| Truy vấn chọn lô của bộ phát (D216) | giống D144: 200.000 dòng, 2.500 `PENDING`, `LIMIT 50` trên `flashsale_db` thử | ms; **> 150 ms thì dừng và hỏi** trước khi thêm `V2` |
| Hành vi gửi lại của Lettuce (D212) | `LettuceReplayCharacterizationTest` | script chạy 1 hay 2 lần khi đứt kết nối sau khi Redis đã xử lý |
| Số dòng `FlashSaleSessionStarted` `PENDING` tích từ 013 | `SELECT count(*) FROM outbox_events WHERE status='PENDING'` trước và sau lần khởi động đầu có bộ phát | số dòng; tất cả thành `SENT` |
| Cây dependency | `.\mvnw.cmd -pl flashsale-service dependency:tree` | `spring-kafka` 4.1.2, `kafka-clients` 4.2.2 như D130 |

## 6. Tài liệu hoàn thành (P3)

`tinh-nang-014-ket-qua.md` (kết quả, đo, hạn chế D211, D212, A10), `giai-thich-kiem-thu.md` (một trang, bảng truy vết yêu cầu → test → đột biến; mục 6 điều 5), `docs/phien-ban-cong-nghe.md` mục 14, `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết định mới D205–D222).
