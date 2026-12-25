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

Viết ở implement. **Chỉ chạy khi sinh viên đồng ý**, sau khi đã dựng lại image `order-service` và `flashsale-service`. Để không phải chờ lâu, đặt `FLASHSALE_RESERVATION_HOLD=1m` trong `.env` trước khi dựng, rồi trả lại sau.

| Bước | Làm | Mong đợi |
|---|---|---|
| 1 | tạo phiên, duyệt món (cách của `smoke-014.ps1`), chờ `ACTIVE` | phiên mở |
| 2 | khách 1 mua 2 suất, hỏi `GET /reservations/{id}` mỗi giây | `ORDERED` kèm `orderId` trong 10 giây (SC-006) |
| 3 | đọc đơn và lấy liên kết thanh toán bằng API của 011 | đơn `FLASH_SALE`, `PENDING_PAYMENT`, đúng tổng tiền, có liên kết |
| 4 | khách 2 hỏi lượt giữ của khách 1; hỏi một mã sai dạng | đều `404 NOT_FOUND` |
| 5 | không trả tiền, chờ quá hạn | lượt giữ `RELEASED`, lý do `PAYMENT_TIMEOUT`; số suất trên Redis về như cũ |
| 6 | khách 1 mua lại món đó | `201`, có đơn mới |
| 7 | đặt một đơn COD thường rồi hủy | lượt giữ và số suất không đổi |
| 8 | xem Kafka UI hoặc đếm offset | hai topic thông điệp hỏng mới không có bản ghi |
| 9 (P3) | chờ phiên kết thúc + H + 2 phút | mỗi món một dòng lệch 0; khóa `fs:` của phiên không còn |
| 10 | dọn dữ liệu của phiên thử | |

Script không in mật khẩu, token, thông tin nhận hàng hay nội dung thông điệp.

## 4. Đột biến

Danh sách ở [plan.md](plan.md). Với mỗi đột biến: sửa tạm, chạy test, phải đỏ đúng test đã ghi, sửa ngược đúng chỗ đó, chạy lại xanh, so mã băm tệp trước và sau. Không dùng `git checkout` để hoàn nguyên khi tệp còn thay đổi chưa commit.

## 5. Đo và ghi vào tài liệu kết quả

- Thời gian từ lúc giữ suất tới `ORDERED` trong smoke.
- Thời gian từ hạn giữ chỗ tới khi suất bán lại được.
- Thời gian chạy từng nhóm test nặng.

## 6. Tài liệu hoàn thành

`tinh-nang-015-ket-qua.md`, `giai-thich-kiem-thu.md` (bảng yêu cầu, test, đột biến), delta của `contracts/` đưa vào tệp gốc của 008, 010, 013, 014, và `docs/tien-do-thiet-ke-csdl.md`.
