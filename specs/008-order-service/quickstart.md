# Quickstart: kiểm order-service (008)

Hướng dẫn chạy và kiểm sau khi triển khai. Không chứa mã. Hợp đồng: [contracts/](contracts/); dữ liệu: [data-model.md](data-model.md); quyết định: [research.md](research.md).

## 1. Điều kiện

| Cần | Ghi chú |
|---|---|
| JDK 21, Docker Desktop đang chạy | Testcontainers dựng PostgreSQL 16 và Redis 8 thật |
| PowerShell 5.1 | dùng `;` thay `&&` |
| Chạy service từ IDE | thêm `-Duser.timezone=UTC` |
| Bước đầu-cuối (mục 4) | hạ tầng `docker compose` đang chạy, dữ liệu mẫu 12 quán đã nạp (`scripts/seed-sample-data.ps1`) |

**Không tự chạy** (hỏi sinh viên trước): `seed-sample-data.ps1 -Apply`, `clean-test-data.ps1 -Apply`, `docker compose down -v`, dựng image.

## 2. Test tự động

```powershell
.\mvnw.cmd -pl order-service test
.\mvnw.cmd -pl restaurant-service test -Dtest="InternalOrderLookup*Test"
.\mvnw.cmd -pl api-gateway test
```

Kỳ vọng: 0 lỗi; mọi test cũ của restaurant-service và api-gateway vẫn xanh. Nhóm test chính của order-service (tên đặt ở bước tasks):

| Nhóm | Chứng minh |
|---|---|
| Quy tắc giỏ (Redis thật) | gộp dòng, ghi chú chuẩn hóa, một quán, `replaceCart`, 30 dòng, 99, hạn 24 giờ chỉ đặt lại khi ghi |
| Lời gọi restaurant (máy chủ giả, D82) | dữ liệu đúng; 500; chậm hơn 2 s; mạch mở sau 5 lỗi và không gọi tiếp; bulkhead đầy → `503` |
| Đặt hàng (D88) | từng bước thứ tự kiểm; tính tiền; bản chụp; một giao dịch (lỗi giữa chừng không để lại gì); giỏ bị xóa |
| Chống trùng (D87) | cùng khóa 10 lần tuần tự và 10 luồng đồng thời → 1 đơn (SC-003); khóa sai định dạng |
| Máy trạng thái | mọi cặp 7 × 6 (SC-004); đồng thời confirm/confirm và confirm/cancel → đúng một thắng (SC-005) |
| Quyền | khách khác → 404, quán khác → 403 (SC-006) |
| Outbox | đúng một dòng `PENDING` mỗi bước có sự kiện, không dòng nào cho `start-preparing` (SC-008) |

## 3. Kiểm đột biến thủ công (chỉ phần lõi, quy trình gọn mục 6)

Sửa tạm một chỗ, chạy nhóm test tương ứng, phải **đỏ**, rồi hoàn tác: gộp dòng, luật một quán, hạn giỏ, tính tiền, so `expectedTotal`, chống trùng, khách chỉ xem đơn của mình, từng cặp chuyển trạng thái, điều kiện `version` trong câu cập nhật, kiểm `merchant_id`, hủy sau khi quán xác nhận. Ghi kết quả vào `specs/008-order-service/giai-thich-kiem-thu.md` (1 trang, bảng truy vết).

## 4. Đầu-cuối qua Gateway (cổng 8080)

1. Đăng ký một khách (`POST /api/identity-service/auth/register/customer`) và đăng nhập lấy token khách; đăng nhập `mau.quan01@example.com` lấy token chủ quán 01 và `mau.quan02@example.com` cho quán 02 (mật khẩu theo `seed-sample-data.ps1`).
2. Lấy một món của quán 01 từ `GET /api/restaurant-service/restaurants/{id}/menu`.

| Bước | Lệnh (ý) | Kỳ vọng |
|---|---|---|
| E1 | `POST /api/order-service/cart/items` `{dishId, quantity: 2, note: "ít hành"}` | `200`, một dòng, `total` = 2 × giá + phí giao |
| E2 | Lặp E1 với `note: " ít hành "` số lượng 1 | vẫn một dòng, `quantity` 3 |
| E3 | Thêm món của quán 02 không `replaceCart` | `409 CART_RESTAURANT_CONFLICT`, `details.currentRestaurant` là quán 01 |
| E4 | `POST /api/order-service/orders` header `Idempotency-Key: <uuid>`, `expectedTotal` = `total` của `GET /cart` | `201`, `status = PENDING_CONFIRMATION`, `orderCode` dạng `DH` + ngày giờ Việt Nam + 4 số, `confirmDeadline` = tạo + 7 phút |
| E5 | Gửi lại E4 cùng khóa | `200`, cùng `id` |
| E6 | `GET /api/order-service/cart` | giỏ trống |
| E7 | Đặt đơn khác với `expectedTotal` sai 1 đồng | `409 PRICE_CHANGED`, `details.cart.total` đúng |
| E8 | `paymentMethod: "VNPAY"` | `400 PAYMENT_METHOD_NOT_SUPPORTED` |
| E9 | Chủ quán 02: `GET /api/order-service/merchant/orders/{id}` của đơn E4 | `403` |
| E10 | Chủ quán 01: `pending` thấy đơn; `confirm`, `start-preparing`, `start-delivering`, `complete` | mỗi bước `200`, trạng thái kế tiếp; cuối `COMPLETED`, `paymentStatus = UNPAID` |
| E11 | `confirm` lại đơn đã `COMPLETED` | `409 INVALID_STATUS_TRANSITION`, `details.currentStatus = COMPLETED` |
| E12 | Đơn mới → khách `cancel` | `200 CANCELLED`, `cancelReason = CUSTOMER_CANCELLED` |
| E13 | Đơn mới → quán `reject` `{reason: "Hết nguyên liệu"}` | `200 CANCELLED`, `RESTAURANT_REJECTED`; khách hủy tiếp → `409` |
| E14 | Khách `GET /api/order-service/orders?status=CANCELLED` | chỉ hai đơn đã hủy của khách này |
| E15 | `GET /api/restaurant-service/internal/order-lookup?dishIds=1` (mọi token, không token) | `403` |
| E16 | Dừng restaurant-service, đặt hàng | `503 RESTAURANT_SERVICE_UNAVAILABLE`, giỏ còn nguyên |

Kiểm database (`order_db`): mỗi đơn có đủ `order_items`, dòng `order_status_history` theo từng bước, `outbox_events` `PENDING` đúng loại (không có dòng cho `start-preparing`).

## 5. Smoke

`scripts/smoke-008.ps1` chạy E1–E15 tự động qua Gateway (chế độ chạy từ máy host), ghi kết quả vào `specs/008-order-service/ket-qua-smoke.md`. E16 chạy tay một lần ở chế độ host (tắt tiến trình restaurant-service, hỏi sinh viên trước), ghi kết quả vào cùng tệp (tasks.md T066). Chạy chế độ Docker một lần khi dựng demo (quy trình gọn mục 6 điều 4).
