# Quickstart: kiểm chứng flashsale-service (013)

Tài liệu hướng dẫn kiểm chứng sau khi implement. **Ở bước plan chưa chạy gì**: không dựng container, không seed, không chạy smoke. Hợp đồng: [contracts/](contracts/). Dữ liệu: [data-model.md](data-model.md). Quyết định: [research.md](research.md).

## 1. Điều kiện

| Điều kiện | Ghi chú |
|---|---|
| JDK 21, Docker | Testcontainers dùng `postgres:16` và `redis:8` (Docker phải chạy) |
| `flashsale_db` và role `flashsale_svc` | đã có trong `database/postgres-init/00-create-databases.sql`; mật khẩu dev `flashsale_dev_pwd`, ghi đè bằng `FLASHSALE_DB_PASSWORD` |
| Redis, Postgres, Eureka, Gateway, restaurant-service, identity-service | cho kịch bản tay (mục 4); test tự động không cần |
| Không cần Kafka | 013 chỉ ghi outbox, không phát |

## 2. Chạy test tự động (không cần hạ tầng ngoài ngoài Docker)

```text
./mvnw -pl flashsale-service test
./mvnw -pl api-gateway test        # kiểm FlashSaleRoutesTest và hồi quy tuyến cũ
```

Kỳ vọng: toàn bộ xanh; các bộ test theo SC (research D202):

| Nhóm | Chứng minh |
|---|---|
| Phiên (UC34) | tạo, sửa, hủy, chồng giờ (kể cả đua hai Admin), `VERSION_CONFLICT` |
| Đăng ký, duyệt (UC27, UC35) | kiểm quyền sở hữu qua máy chủ giả `order-lookup`, trùng, duyệt/từ chối đua, `FOR SHARE` với mở phiên |
| Nạp (UC39) | nạp lặp ×2 không ghi đè `fs:stock`, bỏ qua món đã nạp (0 lời gọi `order-lookup`), chia lô 31, nạp dở dang được vá, restaurant-service lỗi thì chưa ghi |
| Mở, đóng (UC39.1) | mở đúng giờ, mở muộn, phiên rỗng, đóng đúng giờ, đóng bù, hai bản service chạy song song chỉ một sự kiện |
| Công khai (UC05) | `ACTIVE` chỉ món đã nạp, `SCHEDULED` từ DB, Redis lỗi thì `itemsAvailable:false`, trường cấm lộ, `405` ngoài `GET`/`HEAD` |
| Đột biến M1–M8 | mỗi đột biến làm đúng một test đỏ (chạy thủ công một lần, ghi vào `tinh-nang-013-ket-qua.md`) |

## 3. Chạy service từ IDE (Windows)

Thêm `-Duser.timezone=UTC` vào VM options. Biến môi trường tối thiểu: `FLASHSALE_DB_URL` (mặc định `jdbc:postgresql://localhost:5434/flashsale_db`), `REDIS_HOST`, `REDIS_PORT`, `EUREKA_URL`. Cổng: 8092 (ứng dụng), 8093 (quản trị) (đã chốt, D186).

Kiểm sức khỏe: `GET http://localhost:8093/actuator/health` → `UP` (Redis không nằm trong health, D204).

## 4. Kịch bản tay qua Gateway (chỉ khi sinh viên yêu cầu chạy)

Đăng nhập lấy token ADMIN, MERCHANT qua `/api/identity-service/auth/login`. Thứ tự:

1. Admin `POST /api/flashsale-service/admin/sessions` với `startAt` sau 2 phút, `endAt` sau 62 phút → `201`, `SCHEDULED`.
2. Gọi lại với khung giờ chồng → `409 SESSION_OVERLAP` kèm `details.overlapping`.
3. Merchant `GET /api/flashsale-service/merchant/sessions` thấy phiên; `POST /merchant/items` với món của quán mình → `201 PENDING`; món quán khác → `404 DISH_NOT_FOUND`.
4. Admin `POST /admin/items/{id}/approve` → `200 APPROVED`.
5. Trong cửa sổ nạp (≤ 5 phút trước `startAt`, mặc định đã chốt): `redis-cli KEYS "fs:*"` thấy `fs:session:{id}`, `fs:item:{itemId}`, `fs:stock:{itemId}`; `TTL` ≈ đến `end_at + 1 ngày`.
6. Tới `startAt` (trễ tối đa một nhịp quét): `GET /api/flashsale-service/sessions` (không token) → phiên `ACTIVE`, `remaining` = số suất; bảng `outbox_events` có đúng một dòng `FlashSaleSessionStarted`.
7. Tới `endAt`: phiên `ENDED`, biến khỏi `GET /sessions`; khóa Redis **còn** (xóa theo TTL).
8. Dừng Redis giữa phiên `ACTIVE`: `GET /sessions` vẫn `200`, phiên `ACTIVE` có `itemsAvailable:false`, `items:[]`.

## 5. Kịch bản kiểm lệch Gateway

`curl -X POST http://localhost:8080/api/flashsale-service/sessions` (không token) → tới service, nhận `405 METHOD_NOT_ALLOWED` (không phải `401`); `/api/flashsale-service/internal/x` → `403`; `/api/flashsale-service/admin/sessions` không token → `401`.

## 6. Tiêu chí hoàn tất

Mọi SC-001–SC-013 có test xanh ở mục 2; `docs/phien-ban-cong-nghe.md` có mục 13 (phiên bản đã dùng); `docs/tien-do-thiet-ke-csdl.md` ghi D186–D204 đã chốt; `specs/008-order-service/contracts/restaurant-internal-api.md` đã cập nhật theo [contracts/restaurant-internal-api-delta.md](contracts/restaurant-internal-api-delta.md); `scripts/smoke-013.ps1` đã viết (không chạy nếu sinh viên chưa yêu cầu).
