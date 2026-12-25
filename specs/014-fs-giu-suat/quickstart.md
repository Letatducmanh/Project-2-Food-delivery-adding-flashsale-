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

1. Đăng nhập Admin, tạo phiên bắt đầu sau ~1 phút, đăng ký và duyệt **hai** món (cách `smoke-013`): món A `total_quantity = 3`, `max_per_customer = 2`; món B `total_quantity = 1`, `max_per_customer = 1` (dành cho bước 10).
2. Đợi phiên `ACTIVE` (bộ lập lịch).
3. Đăng ký hai khách; khách 1 mua món A `quantity = 2` → `201` (A còn 1 suất); đọc `reservationId`, `expiresAt`.
4. Khách 1 mua lại món A → `409 ALREADY_RESERVED` kèm **đúng** `reservationId` và `expiresAt`.
5. Khách 2 mua món A `quantity = 3` → `409 LIMIT_EXCEEDED`; `quantity = 2` → `409 SOLD_OUT` (chỉ còn 1); `quantity = 1` → `201` (A còn 0).
6. Không đăng nhập → `401`; `MERCHANT` → `403`.
7. Khách 1 gửi 8 yêu cầu mua món A liên tiếp trong 1 giây → có `429` (Gateway); các yêu cầu còn lại `409`, không sinh lượt giữ mới.
8. Kiểm trong `flashsale_db` (qua `docker compose exec postgres psql`): món A có `sold_quantity` = 3, hai dòng `flash_sale_reservations` (2 suất và 1 suất), hai dòng outbox `FlashSaleReserved`; món B có `sold_quantity` = 0.
9. Kiểm Kafka: `docker compose exec kafka` đọc topic `flashsale-events`: có đúng hai thông điệp `FlashSaleReserved` của phiên smoke (và thông điệp `FlashSaleSessionStarted` của phiên); không có `recipientPhone` trong **nhật ký** của service.
10. Chỉ chạy khi có tham số `-StopKafka` (mặc định tắt, vì các service khác dùng Kafka cũng bị gián đoạn): dừng Kafka (`docker compose stop kafka`), khách 2 mua món **B** `quantity = 1` → vẫn `201`; dòng outbox `PENDING`; bật lại Kafka → trong ít giây thành `SENT`.
11. Dọn: xóa dữ liệu smoke (cách 013).

Script in từng bước PASS/FAIL, không in token. Cần giữ sạch dữ liệu: smoke tạo phiên có tiền tố tên riêng để dọn được.

## 4. Đột biến (SC-005)

Danh sách L1–L8, R1–R2, S1–S10, B1–B2, P1–P2 ở [research.md](research.md) D221. Claude chạy các task đột biến và ghi ba mã băm cùng tên test đỏ; riêng **L6, R1, S2, S5** ([SV]) sinh viên tự chạy. Với mỗi đột biến: sửa mã tạm, chạy bộ test, **phải đỏ đúng test ghi sẵn**, hoàn nguyên **bằng sửa ngược đúng chỗ đã sửa** rồi so mã băm (quy trình sáu bước ở đầu [tasks.md](tasks.md)); **không** dùng `git checkout`, `git restore`, `git stash` vì mã chưa commit sẽ mất. Ghi kết quả vào `tinh-nang-014-ket-qua.md` (bảng: mã đột biến, tệp sửa, test đỏ, ngày). Một đột biến mà không test nào đỏ là lỗi của bộ test và phải sửa trước khi đóng Phase; riêng L8 (T062) mà C1, C2 hoặc C4 không đỏ thì **dừng và báo sinh viên**, không hạ yêu cầu.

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

## 7. Sửa tay dòng outbox `FAILED` (FR-302)

> **Hỏi sinh viên trước khi chạy** câu `UPDATE` trên `flashsale_db` dev. Các câu `SELECT` chạy được không cần hỏi.

Điều kiện an toàn (như 010 mục 6): tìm và khắc phục nguyên nhân trước (đọc `last_error` và nhật ký); chỉ đặt lại **từng dòng** theo `id` và chỉ khi dòng đang `FAILED`; không đụng dòng `SENT`, không sửa `payload`, `topic`, `aggregate_id` (nguyên nhân nằm ở `payload` thì **dừng và hỏi**). **Không** `SELECT payload` ra màn hình hay nhật ký: có tên, điện thoại, địa chỉ.

```sql
SELECT id, aggregate_type, aggregate_id, event_type, retry_count, last_error, created_at
FROM outbox_events WHERE status = 'FAILED' ORDER BY created_at;

BEGIN;
UPDATE outbox_events SET status = 'PENDING', retry_count = 0
WHERE id = '<id>' AND status = 'FAILED';
-- psql phải in "UPDATE 1". Khác 1 thì chạy ROLLBACK; và dừng.
COMMIT;
```

Không cần dừng flashsale-service: lượt quét kế tiếp sẽ phát dòng này. Lượt giữ có thể đã quá hạn lúc phát lại; bên nhận ở 015 bỏ qua (hợp đồng sự kiện mục 4).
