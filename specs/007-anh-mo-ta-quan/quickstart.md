# Quickstart: kiểm tính năng ảnh quán và mô tả quán (007)

Hướng dẫn chạy và kiểm sau khi triển khai xong. Không chứa mã. Hợp đồng ở [contracts/](contracts/), hình dạng dữ liệu ở [data-model.md](data-model.md).

## 1. Điều kiện

| Cần | Ghi chú |
|-----|---------|
| JDK 21, Docker Desktop đang chạy | Testcontainers dựng PostgreSQL và Redis thật cho test |
| PowerShell 5.1 trên Windows | dùng `;` thay `&&` |
| Chạy từ IDE | thêm `-Duser.timezone=UTC` |
| Chỉ cho bước đầu-cuối (mục 4) | hạ tầng `docker compose` (profile `gateway`) đang chạy, dữ liệu mẫu đã nạp |

**Không tự chạy** (phải hỏi sinh viên trước): `seed-sample-data.ps1 -Apply`, `clean-test-data.ps1 -Apply`, dừng Redis, dựng image, `docker compose up`.

## 2. Test tự động

```powershell
# restaurant-service (đầy đủ: 004, 005, 006 và 007)
.\mvnw.cmd -pl restaurant-service test

# api-gateway
.\mvnw.cmd -pl api-gateway test
```

Mốc trước 007 (2026-12-04): `restaurant-service` 1982, `api-gateway` 358, `identity-service` 174, `discovery-server` 2; **0 lỗi**. Sau 007: mọi test cũ vẫn xanh (chỉ sáu chỗ E1–E6 ở [plan.md](plan.md) được sửa để nhận trường mới), cộng các lớp test mới ở plan.md mục "Chiến lược kiểm thử". Ghi số test thật sau triển khai vào `docs/tien-do-thiet-ke-csdl.md` mục 17.

Chạy riêng từng nhóm khi cần:

```powershell
.\mvnw.cmd -pl restaurant-service test -Dtest="RestaurantImage*Test,RestaurantMedia*Test,RestaurantDescription*Test,PublicRestaurantImageTest,PublicRestaurantMediaFieldsTest,PublicDetailCacheVersionTest,ConcurrentRestaurantMediaTest"
.\mvnw.cmd -pl api-gateway test -Dtest="RestaurantImage*Test"
```

## 3. Kiểm thủ công nhanh (Gateway cổng 8080)

Dùng tài khoản quán mẫu `mau.quan01@example.com` (quán `APPROVED`) và `mau.quan12@example.com` (quán 12, `PENDING`); mật khẩu theo `seed-sample-data.ps1`. Đăng nhập lấy token (`POST /api/identity-service/auth/login`), rồi:

| Bước | Lệnh (ý) | Kỳ vọng |
|------|----------|---------|
| 1 | `GET /api/restaurant-service/restaurants/me` | `200`, có `description`, `hasLogo`, `hasCover`, `version` |
| 2 | `PUT .../restaurants/me/logo` (multipart `version`, `image` là JPEG nhỏ) | `200`, `hasLogo: true`, `version` + 1 |
| 3 | `GET .../restaurants/{id}/logo` **không token** | `200`, `image/jpeg`, `Cache-Control: public, max-age=60`, có `ETag` |
| 4 | lặp bước 3 với `If-None-Match: <ETag>` | `304` |
| 5 | `PUT .../restaurants/me/logo` với `version` cũ | `409 STALE_VERSION` |
| 6 | `PUT .../restaurants/me/description` `{"version": N, "description": "Dòng 1\r\nDòng 2"}` | `200`, mô tả có `\n` (không còn `\r`) |
| 7 | `GET .../restaurants/{id}` không token | `200`, có `description`, `hasLogo: true`, `hasCover: false` |
| 8 | `PUT .../restaurants/me/description` `{"version": N, "description": "   "}` | `200`, `description: null` |
| 9 | `DELETE .../restaurants/me/cover?version=N` khi chưa có ảnh bìa | `200`, `version` **không đổi** |
| 10 | `PUT .../restaurants/me/logo` bằng tệp `.txt` đổi đuôi `.jpg` | `400` tại `image` |
| 11 | `GET .../restaurants/{mã}/logo` với quán mẫu thứ 12 (mã đổi theo mỗi lần seed) hoặc quán chờ duyệt bất kỳ | `404`, cùng thân với quán không tồn tại |
| 12 | tài khoản quán 12 (`PENDING`) `PUT .../restaurants/me/logo` | `409 RESTAURANT_LOCKED` |

## 4. Đầu-cuối: `scripts/smoke-007.ps1`

Chạy qua Gateway thật, tạo dữ liệu thử có tiền tố `smoke7`, dọn lại khi xong (bằng API, không ghi thẳng database). Kiểm các kịch bản của mục 3, cộng:

- hai tab: hai `PUT` song song cùng `version`, đúng một `200`, một `409`; còn đúng một tệp logo;
- đối chiếu kho: số tệp trong `restaurants/` bằng số cột ảnh khác `NULL` của các quán thử, không có `*.part` (qua `docker compose exec` nếu chạy Docker; **chỉ khi sinh viên đồng ý**);
- đo thời gian đặt ảnh 5 MiB (mục tiêu dưới 5 giây, SC-001) và ghi vào `specs/007-anh-mo-ta-quan/ket-qua-smoke.md`;
- hồi quy nhanh: `smoke-005.ps1` và `smoke-006.ps1` (đã sửa `Find-Forbidden`) vẫn xanh.

Cờ **tùy chọn, mặc định tắt**: `-WithRedisStop` (dừng Redis để kiểm ghi ảnh khi Redis chết, khởi động lại sau) và `-Docker` (kiểm thư mục `restaurants/` trong volume). Chỉ chạy khi sinh viên đồng ý.

## 5. Dữ liệu mẫu

```powershell
.\scripts\seed-sample-data.ps1 -WhatIf     # in kế hoạch, có cột Anh và MoTa mỗi quán; không ghi gì
.\scripts\seed-sample-data.ps1 -Apply      # CHỈ chạy khi sinh viên yêu cầu
```

Kỳ vọng sau `-Apply`: quán 1–11 có logo, ảnh bìa và mô tả; quán 12 (`PENDING`) **không** có (cố ý, FR-006, SC-008). Chạy lại lần hai: không thay đổi gì (idempotent), `version` không tăng. Kiểm bằng `GET /restaurants?size=100`: 11 quán có `hasLogo: true`; `GET /restaurants/{id}`: `hasCover: true` và `description` khác `null`.

## 6. Dọn

```powershell
.\scripts\clean-test-data.ps1              # chỉ liệt kê, không xóa
.\scripts\clean-test-data.ps1 -Apply       # CHỈ chạy khi sinh viên yêu cầu
```

Kỳ vọng: nhận ra kho con `restaurants/` (host và volume), liệt kê tệp mồ côi **không tự xóa**, xóa tệp ảnh của các quán thử đã bị xóa. Sau dọn không còn tệp thuộc quán đã xóa.

## 7. Kiểm đột biến (sau mỗi Phase, theo [plan.md](plan.md))

Với từng dòng "Bắt buộc": sửa tạm mã, chạy test nêu ở cột "Test phải đỏ", xác nhận **đỏ**, hoàn nguyên đúng dòng đã sửa bằng chỉnh sửa tay (không dùng `git checkout` hay `git restore` vì mã tính năng chưa commit), chạy lại thấy xanh, ghi kết quả vào `tasks.md`.

## 8. Tiêu chí hoàn tất

- Toàn bộ test của bốn module xanh, 0 lỗi, số liệu ghi vào tài liệu tiến độ.
- Sáu đột biến W18–W23 và ba đột biến bắt buộc còn lại đều làm test đỏ.
- `smoke-007.ps1` xanh qua Gateway thật; kho ảnh không có tệp mồ côi hay `.part`.
- Không có `V4`, không đổi `pom.xml`, không sự kiện outbox, không giao diện.
- Việc tài liệu cuối (D79) làm xong; **chưa commit** cho tới khi sinh viên yêu cầu.
