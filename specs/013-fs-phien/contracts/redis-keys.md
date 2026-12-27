# Khóa Redis của flashsale-service (013 nạp, 014 đọc)

Nguồn: `docs/thiet-ke-csdl.md` mục 5 và `docs/dac-ta-use-case-chi-tiet-p5.md` (khóa Redis), research D195, D197. Redis dùng chung với các service khác (giỏ hàng `cart:*`, `auth:*`); mọi khóa của service này có tiền tố `fs:`. Cơ sở dữ liệu là nguồn gốc, Redis là bản sao nạp trước giờ bán.

## 1. Khóa

| Khóa | Kiểu | Trường / giá trị | Ai ghi |
|---|---|---|---|
| `fs:session:{sessionId}` | HASH | `name` (chuỗi), `startAt`, `endAt` (epoch **mili giây**, chuỗi số) | 013 |
| `fs:item:{itemId}` | HASH | `sessionId`, `dishId`, `dishName`, `restaurantId`, `salePrice`, `originalPrice`, `totalQuantity`, `maxPerCustomer`, `status` (`APPROVED`) | 013 |
| `fs:stock:{itemId}` | STRING | số nguyên thập phân: số suất còn lại, `total_quantity − sold_quantity` lúc nạp | 013 (nạp), 014+ (trừ/cộng) |
| `fs:buyers:{itemId}` | SET | mã khách đã có lượt giữ | 014+ (**013 không tạo**) |

**Hoàn kho (tính năng 015):** `fs:stock:{itemId}` được cộng lại chỉ khi khóa còn; `fs:buyers:{itemId}` được bỏ khách của lượt giữ vừa hoàn. Cả hai đi qua script `ROLLBACK` của 014 ([redis-scripts.md](../../014-fs-giu-suat/contracts/redis-scripts.md) mục 3). Không thêm khóa nào.

**Đối soát khi đóng phiên (tính năng 015):** sau giờ kết thúc + thời hạn giữ chỗ + khoảng đệm, phiên khớp số liệu được xóa mọi khóa `fs:session`, `fs:item`, `fs:stock`, `fs:buyers` của nó. Phiên có món lệch hoặc mất khóa thì giữ nguyên các khóa còn lại tới hạn sẵn có (`end_at` + 1 ngày); hạn của khóa không đổi. Sau khi khóa đã xóa, yêu cầu mua món của phiên nhận "không có suất bán này".

Hạn sống: `PEXPIREAT` tuyệt đối = `end_at` + `app.flashsale.lifecycle.key-ttl-after-end` (mặc định 1 ngày), đặt khi tạo từng khóa. Lần nạp lặp **không đổi** hạn của khóa đã có.

## 2. Một món "đã nạp"

⇔ tồn tại cả `fs:item:{itemId}` và `fs:stock:{itemId}`. Hai khóa được tạo trong **một** script Lua nguyên tử; thiếu một trong hai là bất thường (khóa bị xóa tay hoặc bị đẩy khỏi bộ nhớ) và lần nạp kế tiếp vá phần thiếu (xem 3).

## 3. Script nạp (nguyên tử, không ghi đè)

`LOAD_SESSION`: `KEYS[1]` = `fs:session:{id}`; `ARGV[1]` = hạn tuyệt đối (ms), `ARGV[2..]` = cặp trường–giá trị. Nếu khóa đã có: trả `0`, không ghi. Ngược lại `HSET` rồi `PEXPIREAT`, trả `1`.

`LOAD_ITEM`: `KEYS[1]` = `fs:item:{id}`, `KEYS[2]` = `fs:stock:{id}`; `ARGV[1]` = hạn tuyệt đối (ms), `ARGV[2]` = số suất ban đầu, `ARGV[3..]` = cặp trường–giá trị của hash. Với **từng khóa** chưa tồn tại: tạo kèm hạn. Khóa đã tồn tại thì **không đụng** (đặc biệt `fs:stock`, kể cả khi giá trị là `"0"`). Trả `0` (đã đủ), `1` (chỉ tạo hash), `2` (chỉ tạo stock), `3` (tạo cả hai).

Làm mới: `DEL` các khóa của phiên (`fs:session`, và `fs:item`, `fs:stock`, `fs:buyers` của mọi đăng ký) khi Admin sửa hoặc hủy phiên, hoặc khi `fs:session` lệch database (D197). Chỉ làm với phiên `SCHEDULED` hoặc `CANCELLED` (chưa bán được suất nào).

## 4. Quy ước cho spec 014 (ràng buộc 014 phải tuân)

1. **Không có `status` phiên trong `fs:session`.** Trạng thái `ACTIVE` quyết định bằng thời gian (`startAt <= now < endAt` từ `fs:session`) **và/hoặc** database; 014 chọn và ghi vào plan của nó. Không giả định `fs:session` của phiên `CANCELLED` đã bị xóa: có thể tồn tại tối đa một nhịp quét (D197).
2. **Không tin `fs:item` đứng một mình**: kiểm phiên của món (`fs:item.sessionId`) còn trong khung giờ trước khi trừ suất.
3. `fs:stock:{id}` ≥ 0; 014 không để về âm. Khóa vẫn tồn tại khi về `0` (013 coi `"0"` là đã nạp).
4. Đường mua mới (ở 014) **không được** nằm dưới `/sessions` hay trùng một mẫu công khai của Gateway ([gateway-delta.md](gateway-delta.md) mục 3).
5. Nạp không chạy sau khi phiên `ACTIVE` (A11): khóa bị mất giữa phiên là sự cố vận hành, 014 phải từ chối mua (không tự tạo lại khóa).
