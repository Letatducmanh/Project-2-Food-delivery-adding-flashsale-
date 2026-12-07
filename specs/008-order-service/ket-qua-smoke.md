# Kết quả smoke 008-order-service

Ngày chạy: 2026-12-08 (khoảng 02:00 giờ Việt Nam). Chế độ **host**: hạ tầng Docker Compose (postgres, redis, discovery-server) giữ nguyên; ba container `api-gateway`, `identity-service`, `restaurant-service` (image cũ, chưa có mã 008) được dừng bằng `docker compose stop` (sinh viên đồng ý); bốn service `identity-service`, `restaurant-service`, `order-service`, `api-gateway` chạy từ máy host bằng `java -Duser.timezone=UTC -jar <module>/target/<module>-0.0.1-SNAPSHOT.jar` (đóng gói bằng `.\mvnw -pl api-gateway,identity-service,restaurant-service,order-service -am package -DskipTests`), khóa JWT từ `secrets/`. Eureka thấy đủ bốn bản host ở trạng thái `UP`. Dữ liệu mẫu có sẵn (không seed lại); mật khẩu chủ quán mẫu lấy từ biến môi trường `SEED_PASSWORD` của người dùng, không in ra. Không xóa dữ liệu nào.

## T066: `scripts/smoke-008.ps1 -CheckDb` (E1–E15)

Lệnh: `.\scripts\smoke-008.ps1 -CheckDb -MarkdownOut <tệp tạm>`; thoát mã 0.

**TỔNG KẾT: 34 kịch bản, 34 đạt, 0 trượt; 30 giây**

| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |
|------|----------|----------|---------|---------|
| Nền | Đăng ký khách thử | 201, roles=[CUSTOMER] | 201 | ĐẠT |
| Nền | Đăng nhập khách thử | 200, có accessToken | 200 | ĐẠT |
| Nền | Đăng nhập mau.quan01@example.com | 200, có accessToken | 200 | ĐẠT |
| Nền | Quán của mau.quan01@example.com | 200, có id | 200 | ĐẠT |
| Nền | Đăng nhập mau.quan02@example.com | 200, có accessToken | 200 | ĐẠT |
| Nền | Quán của mau.quan02@example.com | 200, có id | 200 | ĐẠT |
| Nền | Món còn bán của quán 01 và 02 | có cả hai | quán 01: món 631 giá 65000; quán 02: món 643 | ĐẠT |
| Giỏ | E1 thêm món 2 phần, ghi chú "ít hành" | 200, một dòng, total = 2 × giá + phí giao | 200 | ĐẠT |
| Giỏ | E2 cùng món, ghi chú " ít hành " thêm 1 | 200, vẫn một dòng, quantity 3 | 200 | ĐẠT |
| Giỏ | E3 thêm món quán 02, không replaceCart | 409 CART_RESTAURANT_CONFLICT, details.currentRestaurant là quán 01 | 409 CART_RESTAURANT_CONFLICT | ĐẠT |
| Đặt hàng | E4 đặt hàng COD với Idempotency-Key | 201, PENDING_CONFIRMATION, mã DH261208####, hạn = tạo + 7 phút, có Location | 201 | ĐẠT |
| Đặt hàng | E5 gửi lại E4 cùng khóa | 200, cùng id 1 | 200 | ĐẠT |
| Đặt hàng | E6 giỏ sau khi đặt | 200, giỏ trống | 200 | ĐẠT |
| Đặt hàng | E7 đặt với expectedTotal sai 1 đồng | 409 PRICE_CHANGED, details.cart.total = 80000 | 409 PRICE_CHANGED | ĐẠT |
| Đặt hàng | E8 paymentMethod VNPAY | 400 PAYMENT_METHOD_NOT_SUPPORTED | 400 PAYMENT_METHOD_NOT_SUPPORTED | ĐẠT |
| Đặt hàng | E7, E8 không tạo đơn, giỏ còn nguyên | 1 dòng | 1 dòng | ĐẠT |
| Quán | E9 chủ quán 02 xem đơn của quán 01 | 403 FORBIDDEN | 403 FORBIDDEN | ĐẠT |
| Quán | E10 quán 01 thấy đơn trong pending | 200, có đơn 1, confirmRemainingSeconds ≥ 0 | 200 | ĐẠT |
| Quán | E10 confirm | 200, CONFIRMED | 200 | ĐẠT |
| Quán | E10 start-preparing | 200, PREPARING | 200 | ĐẠT |
| Quán | E10 start-delivering | 200, DELIVERING | 200 | ĐẠT |
| Quán | E10 complete | 200, COMPLETED | 200 | ĐẠT |
| Quán | E10 khách xem đơn sau khi giao | 200, COMPLETED, UNPAID, 5 mốc thời gian | 200 | ĐẠT |
| Quán | E11 confirm lại đơn đã COMPLETED | 409 INVALID_STATUS_TRANSITION, details.currentStatus = COMPLETED | 409 INVALID_STATUS_TRANSITION | ĐẠT |
| Hủy | E12 khách hủy đơn chờ xác nhận | 200 CANCELLED, CUSTOMER_CANCELLED | 200 | ĐẠT |
| Hủy | E13 quán từ chối | 200 CANCELLED, RESTAURANT_REJECTED | 200 | ĐẠT |
| Hủy | E13 khách hủy đơn đã bị từ chối | 409 INVALID_STATUS_TRANSITION, message "Đơn đã bị hủy" | 409 INVALID_STATUS_TRANSITION | ĐẠT |
| Hủy | E14 lọc đơn CANCELLED của khách | 200, đúng hai đơn 2, 3 | 200 | ĐẠT |
| Nội bộ | E15 /internal/order-lookup với không token | 403 | 403 | ĐẠT |
| Nội bộ | E15 /internal/order-lookup với token khách | 403 | 403 | ĐẠT |
| Nội bộ | E15 /internal/order-lookup với token chủ quán | 403 | 403 | ĐẠT |
| Database | Mỗi đơn có order_items | 3 | 3 | ĐẠT |
| Database | Đơn 1 có 5 mốc lịch sử | 5 | 5 | ĐẠT |
| Database | Outbox của đơn 1 (không có dòng cho start-preparing) | OrderCompleted,OrderConfirmed,OrderCreated,OrderDelivering | OrderCompleted,OrderConfirmed,OrderCreated,OrderDelivering | ĐẠT |

Số đo và ghi nhận:

- E4: đơn 1 mã DH2612080001, tổng 210000 đồng (phí giao 15000), 1.296 s
- G9 chữ hoa /api/restaurant-service/INTERNAL/order-lookup: mã 404 (không tính đạt hay trượt; 404 là Gateway cho qua và restaurant-service không có đường này)
- G9 chữ hoa /api/restaurant-service/Internal/order-lookup: mã 404 (không tính đạt hay trượt; 404 là Gateway cho qua và restaurant-service không có đường này)

Dữ liệu thử giữ lại: khách smoke8100075@example.com (id 321); đơn 1, 2, 3.

## G9: ca chữ hoa qua Gateway và restaurant-service thật

| Đường (token khách) | Mã nhận được |
|---|---|
| `GET /api/restaurant-service/INTERNAL/order-lookup?dishIds=631` | `404` |
| `GET /api/restaurant-service/Internal/order-lookup?dishIds=631` | `404` |

Gateway cho qua (như test T017 đã thấy), restaurant-service thật so khớp phân biệt hoa thường nên không có đường nào khớp: `404`, không lộ dữ liệu. Đúng kỳ vọng ghi ở T017; giữ nguyên, không thêm luật Gateway (sinh viên chốt).

## E16: restaurant-service không chạy (chạy tay một lần)

Khách thử mới `smoke8e16227329@example.com` (id 323). Các bước:

1. Thêm món 631 × 2 vào giỏ: `200`; `GET /cart`: 1 dòng, `total` 145000.
2. Dừng tiến trình restaurant-service ở host (pid 15188) lúc 02:04:48 (sinh viên đồng ý).
3. `POST /orders` (COD, đúng `expectedTotal`, khóa mới): **`503 RESTAURANT_SERVICE_UNAVAILABLE`** "Chưa kiểm tra được thông tin quán, vui lòng thử lại", **1,08 giây**. Lần hai với khóa khác: `503` sau 1,11 giây.
4. Giỏ còn nguyên: Redis `HGETALL cart:323` = `631|` → `2`, `restaurant` → `185`, TTL 86386 giây (đọc trực tiếp Redis, chỉ đọc; `GET /cart` khi restaurant-service tắt cũng cần đọc giá nên không dùng để đối chiếu).
5. Không có đơn mới: `order_db` có 0 đơn của khách 323, tổng số đơn vẫn 3.
6. Bật lại restaurant-service ở host; danh sách quán qua Gateway trả `200`.

Kết quả: **đạt** (SC-007: lỗi tạm thời trong vài giây, không tạo đơn, giỏ giữ nguyên).

Ghi chú: một lượt E16 đầu (khách id 322) dừng giữa chừng vì PID ghi lại là của tiến trình khởi chạy `java`, không phải tiến trình service; khách 322 chỉ có giỏ, không có đơn.

## Build image Docker

Lệnh: `docker compose --profile gateway build discovery-server api-gateway identity-service restaurant-service order-service` (sinh viên đồng ý); 103 giây, thoát mã 0. Chỉ build, không chạy container chế độ Docker.

| Image | Kết quả |
|---|---|
| `food-delivery-discovery-server` | Built |
| `food-delivery-api-gateway` | Built |
| `food-delivery-identity-service` | Built |
| `food-delivery-restaurant-service` | Built |
| `food-delivery-order-service` | Built |

Bốn Dockerfile cũ (sửa ở T004) dựng được với POM cha có module `order-service`.

## Sau khi chạy

- Bốn tiến trình host đã dừng; ba container `identity-service`, `restaurant-service`, `api-gateway` đã `docker compose start` lại (**vẫn chạy image cũ**: muốn dùng image vừa build thì `docker compose --profile gateway up -d` các service đó; `order-service` chưa chạy trong Docker).
- Dữ liệu thử giữ lại: khách `smoke8100075@example.com` (id 321, đơn 1, 2, 3), `smoke8e16553539@example.com` (id 322), `smoke8e16227329@example.com` (id 323); giỏ Redis `cart:322`, `cart:323` tự hết hạn sau 24 giờ. Lệnh xóa riêng đơn của khách thử (chưa chạy):
  `docker compose exec -T postgres psql -U order_svc -d order_db -c "DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ('1','2','3'); DELETE FROM orders WHERE customer_id = 321 AND id IN (1,2,3);"`
  Tài khoản khách thử khớp mẫu `smoke*@example.com`, dọn bằng `scripts/clean-test-data.ps1` (chưa chạy).
