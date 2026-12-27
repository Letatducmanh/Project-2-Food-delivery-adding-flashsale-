# Script Lua của 014: RESERVE và ROLLBACK

Dùng khóa của 013 ([redis-keys.md](../../013-fs-phien/contracts/redis-keys.md)); 014 chỉ **thêm** `fs:buyers:{itemId}` (SET). Khai báo bằng `DefaultRedisScript<Long>` trong `FlashSaleScripts` (cạnh `LOAD_SESSION`, `LOAD_ITEM`), gọi bằng `StringRedisTemplate.execute` (`EVALSHA`, tự `EVAL` khi `NOSCRIPT`). Căn cứ: [research.md](../research.md) D207, D208, D210, D212. Mô tả theo từng bước; mã Lua viết ở bước implement và phải khớp từng bước.

## 1. Quy tắc chung

- Redis một nút (không Cluster): script được truy cập khóa dựng trong script (`fs:session:{sessionId}`).
- Giờ do ứng dụng truyền (`Clock`), **không** dùng `TIME` của Redis. Khung giờ là nửa khoảng `[startAt, endAt)`.
- Script **không bao giờ tạo** `fs:item`, `fs:stock`, `fs:session` (FR-106). Giá trị `fs:stock` không phải số nguyên thập phân hoặc `fs:item` thiếu trường bắt buộc được xử lý như thiếu khóa (`NO_ITEM`).
- Mọi nhánh từ chối **không ghi** gì vào Redis.
- Kết quả là **một số nguyên** (không danh sách).

## 2. `RESERVE`

| | |
|---|---|
| `KEYS[1]` | `fs:item:{itemId}` |
| `KEYS[2]` | `fs:stock:{itemId}` |
| `KEYS[3]` | `fs:buyers:{itemId}` |
| `ARGV[1]` | số lượng `q` (1–99) |
| `ARGV[2]` | mã khách (chuỗi số) |
| `ARGV[3]` | `now` (mili giây epoch) |
| `ARGV[4]` | `key-ttl-after-end` đổi ra mili giây (một **khoảng**, không phải mốc epoch), dùng **chỉ khi** `fs:stock` không có hạn |

Các bước (theo thứ tự; bước đầu tiên đúng là kết quả):

1. `fs:item` không có, hoặc thiếu `sessionId`/`maxPerCustomer`/`status`; `fs:stock` không có hoặc không phải số; `fs:session:{sessionId}` không có hoặc thiếu `startAt`/`endAt` → `1` (`NO_ITEM`).
2. `now < startAt` → `2` (`NOT_STARTED`).
3. `now >= endAt` → `3` (`ENDED`).
4. `status ~= 'APPROVED'` → `4` (`WITHDRAWN`).
5. `q > maxPerCustomer` → `5` (`LIMIT`).
6. `SISMEMBER fs:buyers customer` → `6` (`ALREADY`).
7. `stock < q` → `7` (`SOLD_OUT`).
8. `DECRBY fs:stock q`; `SADD fs:buyers customer`; `PEXPIREAT fs:buyers T` với `T = PEXPIRETIME(fs:stock)` nếu `> 0`, ngược lại `T = endAt + ARGV[4]` (`endAt` đã đọc từ `fs:session` ở bước 1) → `0` (`OK`).

Bất biến: `fs:stock` không bao giờ âm (bước 7 chặn trước bước 8); sau `OK`, `fs:stock` giảm đúng `q` và khách có trong tập đúng một lần; sau mọi mã khác, **không khóa nào đổi**, kể cả hạn sống.

Chạy lặp (D212): lần hai của cùng `(itemId, khách)` sau một `OK` trả `6` và **không trừ thêm**.

## 3. `ROLLBACK` (FR-116)

| | |
|---|---|
| `KEYS[1]` | `fs:stock:{itemId}` |
| `KEYS[2]` | `fs:buyers:{itemId}` |
| `ARGV[1]` | số lượng cần cộng lại `q` |
| `ARGV[2]` | mã khách |

1. `SREM fs:buyers customer`; nếu kết quả `0` (khách **không còn** trong tập) → dừng, **không cộng**, trả `0` (`NOT_BUYER`).
2. Nếu `EXISTS fs:stock` là sai (khóa đã mất) → **không tạo lại**, trả `2` (`STOCK_GONE`); khách vẫn đã được bỏ khỏi tập.
3. `INCRBY fs:stock q` → trả `1` (`RESTORED`).

Bất biến: chạy hai lần liên tiếp chỉ cộng một lần; không bao giờ tạo `fs:stock`; không bao giờ cộng khi khách không còn trong tập. Hai điều kiện này có test và đột biến riêng (R1, R2). **Hạn chế:** lần chạy lặp đến sau khi khách đã mua lại thành công sẽ bỏ nhầm lượt mới khỏi Redis (rất hiếm; cơ sở dữ liệu vẫn chặn bán vượt và lượt thứ hai; D212).

`ROLLBACK` có hai bên gọi, nội dung script không đổi:

- `ReserveService`, sau khi `RESERVE` đã trả `OK` mà không ghi được lượt giữ (D210).
- `ReservationReleaser` (tính năng 015, hoàn kho do `OrderCancelled` hoặc job dự phòng; research.md D234 của 015). Bên gọi phải vừa chuyển được lượt giữ sang `RELEASED` trong giao dịch **đang mở** (lượt giữ gắn với đơn khác thì không chuyển được, nên không gọi), và truyền đúng `quantity`, `customer_id` của lượt giữ đó. `NOT_BUYER` và `STOCK_GONE` là kết quả bình thường.

## 4. Điều 014 **không** làm với Redis

- Không dọn `fs:buyers` khi đóng phiên (các khóa hết hạn tự theo `PEXPIREAT`; 015 quyết định dọn sớm).
- Không đọc lại Redis để đối soát (015).

**Tính năng 015 (đối soát khi đóng phiên):** job đối soát đọc `fs:stock` của mọi món bằng một lệnh `MGET`. Phiên khớp được xóa sớm mọi khóa `fs:session`, `fs:item`, `fs:stock`, `fs:buyers`; phiên lệch hoặc mất khóa thì giữ các khóa còn lại tới hạn sẵn có. Không thêm khóa nào, nội dung ba script không đổi.

- Không thêm khóa nào ngoài `fs:buyers` (đã cân nhắc và loại `fs:resv`, D212).
