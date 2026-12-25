# Research: 014-fs-giu-suat

Ngày: 2026-12-23. Đánh số tiếp từ 013 (D204). Mỗi mục ghi **Quyết định**, **Lý do**, **Phương án đã loại**. Sinh viên đã duyệt A11, A12, A13 của spec. Ba điểm plan đề xuất (phí giao không nằm trong sự kiện, D213; không mở được giao dịch thì hoàn tác ngay, D210; Hikari pool 30, D218) đã được sinh viên duyệt, đánh dấu *(ĐÃ DUYỆT)*; không điểm nào nằm trong `docs/quyet-dinh-con-treo.md` (3B đã chốt "tính như đơn thường").

Mã đã đọc trước khi chọn: `flashsale-service` (`redis/`, `outbox/`, `lifecycle/`, `security/`, `web/`, `config/`, test nền `FlashSaleIntegrationTest`), `order-service` (`outbox/OutboxRelay*`, `OutboxPublisher`, `SendFailureClassifier`, `config/KafkaTopicConfig`, `OutboxProperties`, `PlaceOrderValidator`, `application.yml`, test `KafkaTestSupport`), `payment-service/outbox` (bản sao thứ hai của bộ phát, tiền lệ "sao mẫu"), `api-gateway` (`application.yml`, `PrincipalOrIpKeyResolver`, `RateLimitTest`, `FlashSaleRoutesTest`), `docker-compose.yml`, `docs/phien-ban-cong-nghe.md`, hai jar `spring-cloud-gateway-server-webflux-5.0.4` và `lettuce-core-7.5.2.RELEASE` trong kho Maven.

---

## D205. Đường mua, phương thức, vai trò (điều kiện 1)

**Quyết định:** `POST /reservations` (phía service); qua Gateway là `POST /api/flashsale-service/reservations`. Thân chứa mã suất bán (`itemId`), số lượng và thông tin nhận hàng. Thành công `201 Created`. Chỉ `CUSTOMER`: Gateway thêm hai luật vai trò `/api/flashsale-service/reservations` và `/api/flashsale-service/reservations/**` (`[CUSTOMER]`, liệt kê cả đường gốc lẫn `/**` như luật của 013); `RoleInterceptor` của service thêm hai luật tương ứng (`/reservations`, `/reservations/**` đòi `CUSTOMER`; thứ tự 401 rồi 403 giữ nguyên). Phương thức khác `POST` ở đường này trả `405 METHOD_NOT_ALLOWED` (khung Spring). Đường **không** nằm dưới `/sessions`, `/admin`, `/merchant`, không trùng mẫu công khai nào (`public-paths` không đổi). Mã khách luôn lấy từ `X-User-Id` qua `CurrentUserResolver` của 013, thân yêu cầu không có trường khách.

**Lý do:** tài nguyên được tạo là lượt giữ (`flash_sale_reservations`), nên danh từ `reservations` đúng REST và để chỗ cho `GET /reservations/{id}` nếu 016 cần. Mã suất bán nằm trong thân (không trong đường dẫn) để predicate của Gateway là đường chính xác cộng `Method=POST`, đơn giản để giới hạn tốc độ (D217) và để kiểm. `201` vì tạo ra một lượt giữ mới. Không đặt `Location` vì chưa có đường đọc lượt giữ ở 014.

**Phương án đã loại:** `/purchase`, `/buy` (động từ); `/items/{itemId}/reservations` (biến đường dẫn làm predicate Gateway và luật vai trò phức tạp, và `items` đang là đường của Admin và Merchant ở 013); `/sessions/{id}/...` (cấm bởi `redis-keys.md` mục 4.4: mẫu công khai khớp mọi phương thức); `200 OK` (không tạo gì mới nghe như đọc).

## D206. Hình dạng yêu cầu, phản hồi và mã lỗi (điều kiện 1)

**Quyết định:** chi tiết ở [contracts/purchase-api.md](contracts/purchase-api.md). Tóm tắt:

- Yêu cầu: `itemId`, `quantity`, `recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote` (tên và quy tắc **y hệt** `PlaceOrderRequest` của 008 để 015 và 016 dùng chung cách nghĩ). Thân đọc bằng `@RequestBody String` rồi kiểm bằng `PurchaseValidator` (sao mẫu `PlaceOrderValidator` của 008: gom mọi lỗi trường vào một `400`, độ dài tính theo code point, **không** lặp lại giá trị người gọi gửi).
- `quantity` bắt buộc (A4: giao diện đặt mặc định 1; không đoán ở service), số nguyên 1–99.
- Phản hồi `201`: `reservationId`, `itemId`, `quantity`, `unitPrice`, `status` (`RESERVED`), `expiresAt`, `createdAt` (ISO-8601 UTC).
- Tám mã lỗi **mới**, một mã **dùng lại**:

| HTTP | `code` | Khi nào | Ghi chú |
|---|---|---|---|
| 404 | `ITEM_NOT_FOUND` *(dùng lại)* | không có `fs:item`, `fs:stock` hay `fs:session` của món (kể cả phiên chưa nạp, món không duyệt, khóa mất) | một mã cho mọi "không có món" (FR-110); không phân biệt để khỏi lộ trạng thái nội bộ |
| 409 | `SESSION_NOT_STARTED` | món đã nạp, `now < startAt`; hoặc phiên trong cơ sở dữ liệu `SCHEDULED` (A11) | |
| 409 | `SESSION_ENDED` | `now >= endAt`; hoặc phiên `ENDED`/`CANCELLED` (A11) | |
| 409 | `ITEM_WITHDRAWN` | `fs:item.status` khác `APPROVED` | |
| 409 | `LIMIT_EXCEEDED` | `quantity > maxPerCustomer` | |
| 409 | `ALREADY_RESERVED` | khách đã có lượt giữ | `details.reservationId`, `details.expiresAt` **khi tra được** (FR-115, A12) |
| 409 | `SOLD_OUT` | không đủ suất | |
| 503 | `PURCHASE_BUSY` | Bulkhead đầy (D218) | thân nói "thử lại sau ít giây" |
| 503 | `RESERVATION_UNAVAILABLE` | Redis lỗi, cơ sở dữ liệu lỗi tạm thời, không đọc được lượt giữ (D210) | thông điệp chung |

`429` chỉ do Gateway (`TOO_MANY_REQUESTS`). Mọi từ chối nghiệp vụ là `409` (trạng thái hiện tại không cho mua), trừ "không có món" là `404`; thông điệp tiếng Việt, không chứa dữ liệu người gọi.

**Lý do:** tên theo mẫu có sẵn của 013 (`SESSION_*`, `ITEM_*`); dùng lại `ITEM_NOT_FOUND` vì cùng ý ("không có suất bán này") và giữ số mã mới ở mức tối thiểu nhưng vẫn phân biệt được từng lý do mà FR-110 đòi. `409` cho "đã mua" là yêu cầu của sinh viên (d).

**Phương án đã loại:** `422` (dự án chỉ dùng 400/401/403/404/405/409/415/500/503); một mã `PURCHASE_REJECTED` kèm `details.reason` (giao diện phải đọc hai tầng, và test `ErrorEnvelopeTest` kiểm tập mã nên không tiết kiệm được gì); mã riêng cho Redis lỗi và cho cơ sở dữ liệu lỗi (khách xử lý như nhau: thử lại).

## D207. Script Lua giữ suất và nơi kiểm khung giờ (điều kiện 7, FR-104, FR-105)

**Quyết định:** khung giờ được xét **trong chính script `RESERVE`**, nguyên tử cùng lúc trừ suất, một lần gọi Redis cho mỗi yêu cầu. Chi tiết từng dòng ở [contracts/redis-scripts.md](contracts/redis-scripts.md). Tóm tắt:

- `KEYS`: `fs:item:{itemId}`, `fs:stock:{itemId}`, `fs:buyers:{itemId}`. `ARGV`: số lượng, mã khách, `now` (mili giây epoch từ `Clock` của service), `key-ttl-after-end` đổi ra mili giây (một **khoảng** thời gian, không phải mốc; chỉ dùng khi khóa `fs:stock` không có hạn, D208).
- Script đọc `sessionId` từ `fs:item`, rồi đọc `fs:session:{sessionId}` (khóa này **không khai báo** trong `KEYS` vì chỉ biết sau khi đọc `fs:item`). Redis ở đồ án là một nút (không Cluster; Redlock, Cluster nằm ngoài công nghệ đã chốt), nên truy cập khóa dựng động trong script chạy đúng.
- Thứ tự nhánh khớp FR-110: thiếu khóa hay dữ liệu hỏng (`NO_ITEM`) → `now < startAt` (`NOT_STARTED`) → `now >= endAt` (`ENDED`) → `status != APPROVED` (`WITHDRAWN`) → `quantity > maxPerCustomer` (`LIMIT`) → khách trong `fs:buyers` (`ALREADY`) → `fs:stock < quantity` (`SOLD_OUT`) → `DECRBY`, `SADD`, `PEXPIREAT` (`OK`). Kết quả là **một số nguyên** (0 `OK`, 1 `NO_ITEM`, …), không phải danh sách.
- Không bao giờ ghi vào Redis ở mọi nhánh từ chối; không bao giờ tạo `fs:item`, `fs:stock`, `fs:session` (FR-106); `fs:stock` không âm vì `DECRBY` chỉ chạy sau khi kiểm `stock >= quantity`, và giá trị không phải số được coi là `NO_ITEM`.
- Giờ lấy từ `Clock` của ứng dụng (không dùng `TIME` của Redis) để test đồng hồ giả xác định được; nửa khoảng `[startAt, endAt)`.

**Lý do:** một vòng đi về, nguyên tử, ít khe hở nhất cho đường nóng nhất của đồ án (1.000 người tranh 100 suất). Kiểm trong Lua nghĩa là không có khoảng giữa "phiên còn mở" và "đã trừ suất".

**Phương án đã loại:** kiểm giờ ở Java trước script (`HGET fs:item sessionId` rồi `HMGET fs:session` rồi script: ba vòng đi về mỗi yêu cầu, và không nguyên tử; tuy khe hở này vô hại vì giao dịch cơ sở dữ liệu còn đòi `ACTIVE`, nó đắt hơn mà không an toàn hơn); khai báo `fs:session` làm `KEYS[4]` bằng cách để khách gửi `sessionId` (thêm trường để người gọi nói dối, rồi vẫn phải đối chiếu với `fs:item.sessionId`); trả danh sách `{code, ...}` (không có thông tin nào khác cần trả).

## D208. Hạn tuyệt đối của `fs:buyers` (điều kiện 7, FR-105)

**Quyết định:** sau mỗi `SADD` thành công, script đặt `PEXPIREAT fs:buyers` bằng `PEXPIRETIME fs:stock` (hạn tuyệt đối mà 013 đã đặt cho khóa anh em cùng món). Nếu `fs:stock` không có hạn (`PEXPIRETIME` trả `-1`; bất thường), **script tự cộng** `endAt` đọc từ `fs:session` với `ARGV[4]` (`key-ttl-after-end` đổi ra mili giây; cùng công thức `FlashSaleKeys.expireAtMillis`). Service không tính mốc này vì chưa biết `endAt` trước khi gọi script.

**Lý do:** sao chép hạn của khóa anh em bảo đảm đúng chữ của FR-105 ("cùng hạn tuyệt đối") kể cả khi cấu hình `key-ttl-after-end` đổi giữa lúc nạp và lúc mua; đặt lại mỗi lần là idempotent (giá trị tuyệt đối, không trôi). `PEXPIRETIME` có từ Redis 7.0; image đang dùng là `redis:8` (test `expireTimeMillis` của 013 đã gọi lệnh này).

**Phương án đã loại:** tính từ `endAt` cộng cấu hình ở mọi lần (lệch khóa anh em nếu cấu hình đổi); chỉ đặt hạn khi `SADD` tạo khóa mới (hai lệnh, thêm nhánh, không lợi); không đặt hạn (khóa mồ côi vĩnh viễn, vi phạm FR-105).

## D209. Giao dịch ghi và đòi phiên `ACTIVE` trong giao dịch (FR-107, A11)

**Quyết định:** một `TransactionTemplate` (READ COMMITTED mặc định), bằng JDBC thuần (như `LifecycleService` và bộ phát outbox: câu SQL tường minh, đọc được tên ràng buộc, không qua bộ nhớ đệm của Hibernate):

1. `UPDATE flash_sale_items i SET sold_quantity = i.sold_quantity + :q, updated_at = :now FROM flash_sale_sessions s WHERE i.id = :item AND i.status = 'APPROVED' AND s.id = i.session_id AND s.status = 'ACTIVE' RETURNING …` (trả giá sale, giá gốc, mã, tên và ảnh món ăn, mã và tên quán, mã chủ quán, mã phiên). Một câu vừa **tăng `sold_quantity`**, vừa **kiểm `ACTIVE`**, vừa **lấy dữ liệu cho sự kiện** và **khóa dòng suất bán** (hàng rào của D211). Không dòng nào được cập nhật: đọc `s.status` (và `i.status`) để quyết mã (`SESSION_NOT_STARTED` cho `SCHEDULED`, `SESSION_ENDED` cho `ENDED`/`CANCELLED`, `ITEM_WITHDRAWN`, `ITEM_NOT_FOUND`), rồi hoàn tác giao dịch. Nếu câu đọc này lại thấy phiên `ACTIVE` và món `APPROVED` (bộ lập lịch vừa mở phiên giữa hai câu) thì **chạy lại `UPDATE` đúng một lần** trong cùng giao dịch: có dòng thì đi tiếp bước 2; vẫn không có dòng nào thì hoàn tác giao dịch và trả `RESERVATION_UNAVAILABLE`.
2. `INSERT INTO flash_sale_reservations` (mã UUID sinh ở ứng dụng, `RESERVED`, đơn giá = `sale_price` của dòng trả về, `created_at` = `now`, `expires_at` = `now` + H).
3. `INSERT INTO outbox_events` (D213).

`ck_flash_sale_items_no_oversell` (23514) → `SOLD_OUT`; `uq_flash_sale_reservations_one_per_customer` (23505) → `ALREADY_RESERVED`; nhận diện bằng **tên ràng buộc** của `PSQLException`, chỉ ghi tên ràng buộc vào nhật ký (không ghi thông báo gốc: thông báo của PostgreSQL chứa nội dung dòng). `now` lấy **một lần** từ `Clock` ở đầu yêu cầu, **cắt về mili giây ngay lúc lấy** (`truncatedTo(ChronoUnit.MILLIS)`) và dùng cho Lua, `created_at`, `expires_at`, `occurredAt`. Lý do cắt: `TIMESTAMPTZ` chỉ giữ micro giây còn Lua dùng mili giây; không cắt thì `expiresAt` ở `201`, trong sự kiện và ở `409` (đọc lại từ dòng) có thể lệch nhau.

`sold_quantity` được tăng **không** kèm `version = version + 1`: đây là bộ đếm, không phải trạng thái duyệt; tăng `version` sẽ làm mọi thao tác Admin dùng `@Version` (ví dụ UC35.3 sau này) thua `VERSION_CONFLICT` trong lúc bán chạy.

**Lý do:** dồn kiểm `ACTIVE`, tăng đếm và lấy dữ liệu vào một câu giảm số lần đi về của đường nóng (chỉ người thắng Lua mới tới đây, tối đa bằng số suất). Đọc trạng thái phiên **không khóa** thay vì `FOR SHARE` trên dòng phiên: hàng trăm giao dịch cùng giữ khóa chia sẻ trên một dòng tạo multixact là điểm nghẽn đã biết của PostgreSQL, trong khi cuộc đua với bộ đóng phiên vô hại (lượt giữ commit sau giờ kết thúc vài mili giây là hợp lệ vì Lua đã kiểm giờ; đối soát chờ qua H mới chạy, UC39.2 bước 6).

**Hạn chế (hệ quả của quyết định (c)):** bộ lập lịch của 013 quét mỗi 5 giây (`FLASHSALE_LIFECYCLE_INTERVAL`), nên trong tối đa khoảng 5 giây đầu phiên, Lua cho mua mà cơ sở dữ liệu chưa `ACTIVE`: khách nhận `SESSION_NOT_STARTED`, và người khác có thể thấy `SOLD_OUT` tạm thời cho tới khi suất được hoàn về. Khi demo đặt `FLASHSALE_LIFECYCLE_INTERVAL=1s`. Ghi vào `tinh-nang-014-ket-qua.md`.

**Phương án đã loại:** JPA (`@Version` và bộ nhớ đệm chen vào đường nóng, khó thấy tên ràng buộc); đọc phiên bằng truy vấn riêng (thêm một lần đi về); `SELECT … FOR SHARE` trên phiên (multixact); khóa dòng phiên `FOR UPDATE` (tuần tự hóa mọi người thắng).

## D210. Hoàn tác Redis và đọc lại sau lỗi (FR-109, FR-116, A13)

**Quyết định:**

- **Script `ROLLBACK`** (nguyên tử): `KEYS[1]` = `fs:stock`, `KEYS[2]` = `fs:buyers`; `ARGV` = số lượng, mã khách. `SREM` khách khỏi tập; nếu không xóa được gì (khách không còn trong tập) thì **dừng, không cộng** (trả `0`); nếu `fs:stock` còn tồn tại thì `INCRBY` đúng số lượng (trả `1`); nếu `fs:stock` đã mất thì **không tạo lại** (trả `2`). Chạy hai lần không cộng hai lần. Hai điều kiện có test và đột biến riêng (SC-004, SC-005).
- **Trình tự khi giao dịch ném ngoại lệ** (sau khi Lua trả `OK`):
  - Ngoại lệ **không bắt đầu được giao dịch** (`CannotCreateTransactionException` **và** hàm chạy trong giao dịch chưa bắt đầu, nhận biết bằng một cờ đặt ở dòng đầu của hàm đó: chưa có câu SQL nào đi) → *(ĐÃ DUYỆT)* coi là **chắc chắn không ghi gì**, hoàn tác ngay, không đọc lại. Lý do: khi pool cạn thì chính phép đọc lại cũng không lấy được kết nối, và nếu coi là "không đọc được" thì quá tải thường sẽ làm rò suất hàng loạt (A10). FR-109 đã ghi ngoại lệ này.
  - Mọi ngoại lệ khác (kể cả vi phạm ràng buộc, lỗi từ chối của bước 1 ở D209, lỗi mất kết nối lúc commit) → **đọc lại** lượt giữ theo mã giữ chỗ bằng quy trình hàng rào của D211, tối đa `app.flashsale.purchase.readback.attempts` lần (mặc định 2, nghỉ `readback.backoff` mặc định 100 ms giữa hai lần):
    - **PRESENT**: trả thành công (đọc `expires_at`, `created_at` từ dòng đã lưu), không hoàn tác.
    - **ABSENT**: hoàn tác Redis, rồi trả lỗi theo nguyên nhân gốc (23505 → `ALREADY_RESERVED` kèm FR-115; 23514 → `SOLD_OUT`; từ chối của bước 1 → mã của nó, kể cả `RESERVATION_UNAVAILABLE` khi `UPDATE` chạy lại vẫn 0 dòng; còn lại `RESERVATION_UNAVAILABLE`).
    - **UNKNOWN** (quá `lock_timeout`, mất kết nối, lỗi bất kỳ): **không** hoàn tác, trả `RESERVATION_UNAVAILABLE`, ghi cảnh báo FR-117.
- Ngoại lệ từ **Redis** (D212) khi chạy `RESERVE`: trả `RESERVATION_UNAVAILABLE`, không đụng cơ sở dữ liệu; ghi cảnh báo FR-117 khi lệnh *có thể* đã chạy (hết giờ chờ phản hồi, kết nối đóng giữa chừng), không ghi khi lệnh bị từ chối ngay vì chưa nối (`REJECT_COMMANDS` của `RedisClientConfig` 013: chắc chắn chưa chạy).
- **Khóa mất giữa phiên** (FR-106, US1-8): khi `RESERVE` trả `NO_ITEM`, đọc `flash_sale_items` và `flash_sale_sessions` theo khóa chính; món `APPROVED` và phiên `ACTIVE` thì ghi `WARN` (mã món, mã phiên). Khách vẫn nhận `ITEM_NOT_FOUND`; phép đọc lỗi thì bỏ qua cảnh báo, không đổi mã trả.
- **Giai đoạn P1** (chưa có đọc lại): mọi từ chối của bước 1 ở D209 (phiên không `ACTIVE`, món không `APPROVED`, `UPDATE` chạy lại vẫn 0 dòng) và lỗi không mở được giao dịch thì hoàn tác ngay; mọi lỗi cơ sở dữ liệu khác tạm xử lý như UNKNOWN (không hoàn tác, `503`). P2 thay bằng trình tự đầy đủ ở trên. Cách tạm này có thể rò suất nhưng không thể bán vượt.
- Cảnh báo bổ sung: khi `RESERVE` trả `ALREADY` mà không tra được lượt giữ nào của khách trong cơ sở dữ liệu, ghi `WARN` (mã món, mã khách dạng số) để vận hành thấy suất bị kẹt (A10, A12). Không tự sửa.
- **Phép tra lượt giữ cho `409` bị lỗi cơ sở dữ liệu** (FR-115): vẫn trả `409 ALREADY_RESERVED`, **không** kèm `details`, và ghi `WARN` (mã món, mã khách dạng số, tên lớp lỗi); không đổi thành `503`, không đụng Redis.

**Lý do:** đúng thứ tự của sinh viên (a): có thì thành công; chắc chắn không có thì hoàn tác; không đọc được thì không hoàn tác (chấp nhận mất suất tạm thời hơn là rủi ro hoàn tác nhầm).

**Phương án đã loại:** hoàn tác ngay khi có lỗi (có thể bán vượt khi commit thật ra thành công; D211); không bao giờ hoàn tác (rò suất ở mọi lỗi cơ sở dữ liệu); ghi "dấu tạm" trên Redis để dọn sau (cơ chế dọn bị loại ở (b)); lưu thông tin để 015 sửa tự động (ngoài phạm vi).

## D211. RỦI RO 1: commit còn đang chạy khi phép đọc lại không thấy lượt giữ

**Rủi ro.** Giao dịch T1 đã gửi `COMMIT`, phản hồi bị mất (đứt kết nối). Service đọc lại bằng kết nối khác, **không thấy** lượt giữ vì T1 chưa commit xong ở máy chủ, rồi hoàn tác Redis. Sau đó T1 commit: cơ sở dữ liệu có lượt giữ nhưng Redis đã trả suất và bỏ khách khỏi tập. Hậu quả nếu không xử lý: số suất còn lại trên Redis lớn hơn thật.

**Phân tích.** Không thể bán vượt thật: lớp chặn thứ hai `ck_flash_sale_items_no_oversell` (và `sold_quantity` đã tăng trong T1) làm người mua kế tiếp bị `SOLD_OUT` ở cơ sở dữ liệu rồi hoàn tác về Redis. Khách ban đầu thử lại sẽ nhận `ALREADY_RESERVED` kèm đúng lượt giữ (FR-115). Phần hỏng là **số liệu hiển thị và Redis lệch** (đối soát 015 thấy `difference != 0`). Vẫn cần giảm, vì hỏng im lặng.

**Cách xử lý (hàng rào bằng khóa dòng).** Bước 1 của D209 khóa dòng `flash_sale_items` của món bằng `UPDATE` (khóa mức dòng kiểu *FOR NO KEY UPDATE*, giữ **đến hết giao dịch**, tức đến khi commit hoàn tất và thấy được với mọi giao dịch mới). Phép đọc lại, trong một giao dịch mới:

```sql
SET LOCAL lock_timeout = '<ms>';                 -- app.flashsale.purchase.readback.lock-timeout, mặc định 1s
SELECT 1 FROM flash_sale_items WHERE id = :item FOR SHARE;   -- xung đột với khóa của T1: CHỜ T1 xong
SELECT … FROM flash_sale_reservations WHERE id = :reservationId;  -- câu mới, thấy kết quả commit của T1
```

- T1 còn đang commit: `FOR SHARE` **chờ** T1 kết thúc, rồi dòng lượt giữ hiện ra → PRESENT. T1 bị hủy: dòng không có → ABSENT chắc chắn (T1 đã chết, không còn commit được).
- Chờ quá `lock_timeout` (T1 treo bất thường) hoặc bất kỳ lỗi nào → UNKNOWN → **không** hoàn tác (FR-109 nhánh 3).
- Dùng `FOR SHARE` (không `FOR UPDATE`) để các phép đọc lại đồng thời không chặn nhau; `FOR SHARE` xung đột với `FOR NO KEY UPDATE` của `UPDATE` nhưng không xung đột với `FOR KEY SHARE` mà khóa ngoại của `INSERT` lượt giữ lấy.
- Tài khoản dịch vụ sở hữu bảng nên có quyền `UPDATE` mà `FOR SHARE` đòi.

**Hạn chế còn lại (ghi vào kết quả):** (1) khi chờ quá `lock_timeout` thì chấp nhận rò suất tạm thời (A10), không hoàn tác nhầm; (2) hàng rào chỉ hiệu lực với khóa dòng của bước 1: bước 1 phải là câu **đầu tiên** của giao dịch, và khi `UPDATE` phải chạy lại (D209) thì lần chạy lại vẫn đứng trước mọi `INSERT` (test đột biến S5 bỏ hàng rào); (3) phụ thuộc đúng ngữ nghĩa khóa của PostgreSQL 16 (khóa dòng giữ tới hết giao dịch; câu lệnh sau khi lấy được khóa thấy kết quả commit ở READ COMMITTED), được **kiểm bằng test hai kết nối** chứ không chỉ suy luận.

**Kiểm chứng (tasks):** test dùng hai kết nối thật: kết nối B mở giao dịch, chạy bước 1 và 2 rồi **giữ** (chưa commit). Đọc lại với `lock_timeout` ngắn → UNKNOWN (không phải ABSENT). B commit → đọc lại → PRESENT. B rollback → đọc lại → ABSENT. Đột biến: bỏ `FOR SHARE` → ca "B đang giữ" trả ABSENT (sai) làm test đỏ.

**Phương án đã loại:** đọc lại bằng `SELECT` thường (đúng cái bẫy của rủi ro: không chờ giao dịch đang commit); khóa tư vấn (`pg_advisory_xact_lock`) theo mã giữ chỗ (thêm cơ chế, và T1 phải lấy khóa trước mới có hàng rào); chờ cố định vài giây rồi đọc (phạt mọi đường lỗi, không bảo đảm); không bao giờ hoàn tác (D210); dùng `transaction_timeout` của PostgreSQL 17 (máy chủ là PostgreSQL 16).

## D212. RỦI RO 2: thư viện Redis tự gửi lại lệnh Lua sau khi nối lại

**Rủi ro.** Lettuce 7.5.2 (qua `spring-boot-starter-data-redis`) chạy với `autoReconnect` mặc định bật. Trong jar có `DefaultEndpoint` với `Reliability` (`AT_LEAST_ONCE`, `AT_MOST_ONCE`), `RetryListener`, `isAutoReconnect()`, `notifyQueuedCommands`: cấu trúc của cơ chế "lệnh đã ghi mà chưa có phản hồi thì được xếp lại và gửi lại sau khi nối lại" (ít nhất một lần). Nếu kết nối đứt **sau khi Redis đã chạy `EVALSHA` nhưng trước khi phản hồi về**, lệnh có thể được gửi lần hai: script chạy hai lần. (`RedisClientConfig` của 013 đặt `disconnectedBehavior = REJECT_COMMANDS`, nhưng cài đặt đó chỉ áp cho lệnh phát ra **trong lúc đang mất kết nối**, chúng bị từ chối ngay và chắc chắn chưa chạy; nó không bỏ việc gửi lại lệnh đang bay.) Đây là phát biểu từ cấu trúc lớp; **hành vi chính xác phải được đo**, không đoán (xem Kiểm chứng).

**Ảnh hưởng theo từng script:**

| Script | Chạy lần hai | Hệ quả |
|---|---|---|
| `RESERVE` | khách đã nằm trong `fs:buyers` do lần một → trả `ALREADY`, **không trừ thêm** | Redis đúng (trừ một lần), nhưng khách nhận `409 ALREADY_RESERVED` **không kèm mã giữ chỗ** và cơ sở dữ liệu không có lượt giữ: một suất kẹt, thuộc loại rò suất của A10 (b); đối soát 015 phát hiện. **Không bán vượt, không âm kho.** |
| `ROLLBACK`, khách **chưa** mua lại | khách đã không còn trong tập → trả `0`, không cộng | Không hại: đây là lý do FR-116 đòi điều kiện "khách còn trong tập" |
| `ROLLBACK`, khách **đã mua lại** thành công giữa hai lần chạy | khách lại có trong tập (của lượt mới) → bị bỏ khỏi tập và suất được cộng lại | **Xóa nhầm lượt mới trên Redis**: Redis thừa suất và khách không còn bị Redis chặn; lượt giữ trong cơ sở dữ liệu còn nguyên. Xem hạn chế bên dưới |
| `LOAD_SESSION`, `LOAD_ITEM` (013) | khóa đã có | Không hại (vốn không ghi đè) |
| Lệnh đọc (`MGET`, `HMGET`, `EXISTS`) | | Không hại |

`StringRedisTemplate.execute(RedisScript)` dùng `EVALSHA` và, khi nhận `NOSCRIPT`, gửi `EVAL`: `NOSCRIPT` nghĩa là chưa chạy nên **không** phải gửi lại hai lần.

**Cách xử lý:** *giảm nhẹ, không chặn tuyệt đối*:

1. Hai điều kiện của `RESERVE` (khách trong tập, kiểm trước khi trừ) và của `ROLLBACK` (khách còn trong tập) làm cả hai script không trừ hoặc cộng hai lần khi chạy lặp **liên tiếp** (ngoại lệ hiếm của `ROLLBACK` ở điểm 4). Đây là chỗ bảo đảm chính: sai lệch tối đa là **rò một suất**, không bao giờ là bán vượt hay kho âm.
2. Phát hiện: ngoại lệ Redis kiểu hết giờ/kết nối đóng được ghi cảnh báo FR-117, và trường hợp `ALREADY` không có lượt giữ cũng được ghi cảnh báo (D210).
3. Hậu quả còn lại (suất kẹt) thuộc A10, do đối soát của 015 phát hiện.
4. **Hạn chế chấp nhận:** `ROLLBACK` bị gửi lại **sau khi khách đã mua lại** thì xóa nhầm lượt mới trên Redis, vì script chỉ biết mã khách, không biết lượt giữ nào. Rất hiếm: cần đứt kết nối đúng lúc phản hồi của `ROLLBACK` đang về **và** khách mua lại xong trước khi lệnh được gửi lại. Ràng buộc cơ sở dữ liệu vẫn chặn bán vượt (`ck_flash_sale_items_no_oversell`) và chặn lượt giữ thứ hai (`uq_flash_sale_reservations_one_per_customer`); đối soát của 015 thấy lệch. Ghi vào `tinh-nang-014-ket-qua.md`.

**Đã cân nhắc và loại:** (a) `ClientOptions.autoReconnect(false)`: kết nối không tự phục hồi sau khi Redis khởi động lại, vi phạm FR-203 ("service tự hồi phục khi Redis trở lại") và làm hỏng đường công khai và bộ nạp của 013; (b) mã chống lặp trong script (`reservationId` ghi vào khóa mới `fs:resv:{itemId}` để lần hai trả lại `OK`): thêm một khóa không có trong hợp đồng khóa Redis đã chốt ở 013, mọi nơi hoàn kho của 015 phải dọn thêm khóa này, và đi ngược quyết định (b) "014 không làm cơ chế dọn"; (c) tự sửa khi gặp `ALREADY` mà không có lượt giữ: không phân biệt được với yêu cầu đầu còn đang ghi (đúng cái đua của kịch bản US2-8), có thể xóa nhầm.

**Kiểm chứng (tasks):** test **đặc trưng** `LettuceReplayCharacterizationTest`: một relay TCP viết bằng JDK (`ServerSocket`, không thêm thư viện; D143 đã loại Toxiproxy) đặt giữa test và Redis thật; relay chuyển yêu cầu `EVALSHA` tới Redis, đọc phản hồi rồi **đóng kết nối phía client mà không chuyển phản hồi**, sau đó nhận lại kết nối mới. Script thử có một bộ đếm `INCR` để biết nó chạy mấy lần. Test ghi lại **cái đã quan sát** (script chạy một hay hai lần) và khẳng định các bất biến luôn đúng bất kể quan sát: kho giảm tối đa một lần, khách xuất hiện tối đa một lần trong tập, kết quả cuối là `OK` hoặc `ALREADY`, kho không âm; và với `ROLLBACK` chạy lặp, kho cộng tối đa một lần. Kết quả quan sát được chép vào `tinh-nang-014-ket-qua.md` mục hạn chế.

## D213. Nội dung `FlashSaleReserved` và phí giao (điều kiện 2)

**Quyết định:** chi tiết ở [contracts/flashsale-reserved-event.md](contracts/flashsale-reserved-event.md). Dòng outbox: `aggregate_type = FlashSaleReservation`, `aggregate_id` = mã giữ chỗ (khóa thông điệp Kafka; mỗi lượt giữ một khóa nên phân đều các partition), `event_type = FlashSaleReserved`, `topic = flashsale-events`, `status = PENDING`. Payload phẳng (như `order-events`): `eventId` (= `outbox_events.id`), `eventType`, `occurredAt`, `reservationId`, `customerId`, `itemId`, `sessionId`, `dishId`, `dishName`, `dishImageUrl` (`null` khi món không có ảnh), `restaurantId`, `restaurantName`, `merchantId`, `originalPrice`, `salePrice`, `quantity`, `expiresAt`, và thông tin giao theo **tên trường của 008**: `recipientName`, `recipientPhone` (đã chuẩn hóa), `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote` (`null` khi không có). Mọi trường lấy từ dòng `RETURNING` của `UPDATE` (D209) và từ yêu cầu đã kiểm; không từ Redis, không gọi dịch vụ nào.

**Phí giao: *(ĐÃ DUYỆT)* sự kiện KHÔNG mang phí giao; order-service ở 015 tra phí của quán qua Feign (`order-lookup`) lúc tạo đơn**, đúng cách đơn thường của 008 đang làm.

**Lý do (ảnh món):** `order_items` của order-service có `dish_image_url` và `flash_sale_items` đã chụp sẵn cột này lúc đăng ký, nên đưa vào sự kiện ngay thì 015 không phải đổi hợp đồng hay tra thêm.

**Lý do (phí giao):** 3B đã chốt "tính như đơn thường, một quy tắc cho mọi đơn, dùng chung code"; order-service đã có sẵn Feign tới restaurant-service kèm Circuit Breaker (008), nên không thêm nguồn dữ liệu nào. Chụp phí vào sự kiện đòi lấy phí ở flashsale-service: `flash_sale_items` không có cột phí (thêm cột là migration `V2`), `fs:item` không có trường phí (đổi script nạp của 013), và đường mua bị cấm gọi restaurant-service (FR-112). Phí lấy lúc nạp sẽ cũ nếu quán đổi phí trong phiên. Nếu Feign lỗi ở 015, lượt giữ vẫn `RESERVED` tới hạn rồi job dự phòng hoàn kho (UC16 8a), đã có trong thiết kế.

**Phương án đã loại:** chụp phí vào sự kiện (cần `V2` hoặc đổi 013, dữ liệu cũ); gọi `order-lookup` trên đường mua (FR-112); chụp lúc đăng ký (013 cố ý không dùng `deliveryFee`, `restaurant-internal-api.md`).

**Điều kiện chuyển sang 015 (ghi vào hợp đồng):** hợp đồng này **không đổi** khi 015 làm, miễn 015 chỉ cần các trường trên cộng phí tra qua Feign. Nếu 015 phát hiện cần thêm trường thì phải dừng và hỏi (như 010 với hợp đồng 008).

## D214. Sự kiện phát trước khi có bên nhận (điều kiện 3)

**Quyết định:** hợp đồng ghi 4 điều bên nhận ở 015 **MUST** tuân thủ: (1) **bỏ qua** (xác nhận đã đọc, không tạo đơn) `FlashSaleReserved` có `expiresAt <= now` lúc nhận (lượt giữ đã quá hạn; job dự phòng của 015 sẽ hoàn kho `ORDER_NOT_CREATED`); (2) chống trùng hai lớp: `processed_events.event_id` (= `eventId`) và `uq_orders_reservation` (= `reservationId`); (3) **bỏ qua `eventType` không biết** (topic còn chở `FlashSaleSessionStarted` của 013); (4) không giả định thứ tự giữa các lượt giữ (khóa là mã giữ chỗ nên khác partition), chỉ giữa các sự kiện **cùng mã giữ chỗ**. Nhóm bên nhận mới đọc từ đầu topic (`auto-offset-reset: earliest`, như 011), nên sẽ gặp mọi sự kiện đã tích: điều (1) quyết định chúng có thành đơn hay không.

**Lý do:** sự kiện tích trong lúc 015 chưa chạy có thể đã hết hạn; tạo đơn VNPay với `payment_deadline` ở quá khứ là sai. Kiểm hạn ở bên nhận là chỗ duy nhất biết "bây giờ".

**Phương án đã loại:** bộ phát bỏ sự kiện quá hạn (bộ phát không biết có bên nhận hay chưa, và `ck`/nghiệp vụ của dòng outbox không nên phụ thuộc đồng hồ); để bên nhận tạo đơn rồi hủy (đơn sinh ra rồi chết, phát `OrderCancelled` vô nghĩa).

## D215. Topic và bộ phát outbox: sao mẫu từ order-service (điều kiện 4)

**Quyết định:**

- **Sao mẫu** sáu lớp của order-service: `OutboxRelay`, `OutboxRelayRepository`, `OutboxPublisher`, `SendFailureClassifier` (gói `outbox`) và `OutboxProperties`, `KafkaTopicConfig` (gói `config`), sang cùng gói của `vn.giaodoan.flashsale`, đổi tên gói và câu chữ. Thuật toán, câu SQL (`FOR UPDATE SKIP LOCKED`, `NOT EXISTS` giữ thứ tự theo `aggregate_type`+`aggregate_id`), phân loại lỗi (`RetriableException` ⇒ tạm thời, không tăng `retry_count`), `ACK_WAIT` 15 giây: **giữ nguyên**. Điểm chèn lỗi test `setMarkSentHook` giữ như mẫu.
- **Nhật ký thì KHÔNG sao nguyên** (FR-113, FR-308), vì payload của 014 có tên, điện thoại, địa chỉ:
  - Khai báo bean `ProducerListener` = `LoggingProducerListener` với `setIncludeContents(false)` trong `KafkaProducerConfig` (gói `config`). Mặc định của Spring Boot (`KafkaAutoConfiguration.kafkaProducerListener`, `@ConditionalOnMissingBean`) in khóa và 100 ký tự đầu của payload mỗi khi gửi lỗi, kể cả khi mất Kafka.
  - `OutboxPublisher` chỉ ghi **tên lớp** của ngoại lệ, không truyền đối tượng ngoại lệ vào `log.error`: thông báo gốc của PostgreSQL có thể chứa cả dòng (`Failing row contains (…)`), gồm payload.
  - Câu nhật ký dùng "mã tổng hợp" thay cho "đơn", và trỏ tới `specs/014-fs-giu-suat/quickstart.md` mục 7 (sửa tay dòng `FAILED`) thay cho mục 6 của 010.
- Cấu hình **cùng tên khóa** với order-service: `app.outbox.publisher.enabled` (true), `interval` (1s), `batch-size` (50), `max-retries` (10), `held-log-interval` (60s); giá trị sai làm service không khởi động.
- Topic `flashsale-events`: **3 partition**, hệ số sao chép 1, khai báo bằng bean `NewTopic` ở flashsale-service (KafkaAdmin tạo khi chưa có). Bên nhận (order-service ở 015) khai báo **cùng cấu hình**, như D131 của 010 làm với `order-events`, để cách tạo không phụ thuộc thứ tự khởi động. Khóa là `aggregate_id` ⇒ cùng khóa cùng partition.
- Producer: `acks=all`, `enable.idempotence=true`, `max.block.ms=5000`, `request.timeout.ms=5000`, `delivery.timeout.ms=10000` (khối cấu hình `spring.kafka.producer` y hệt order-service); `spring.kafka.bootstrap-servers` đọc từ `KAFKA_BOOTSTRAP_SERVERS` (mặc định `localhost:9094`, Compose đặt `kafka:19092`).
- Hai luồng `@Scheduled` đã có sẵn ở 013 (`spring.task.scheduling.pool.size: 2`, "chừa chỗ cho bộ phát của 014"): vòng đời phiên và bộ phát.

**Lý do:** sinh viên yêu cầu "theo đúng cách của order-service ở 010" và "không dựng cơ chế mới nếu không cần"; payment-service (011) đã chọn sao mẫu, nên đây là tiền lệ của dự án. Bộ phát gắn với `JdbcTemplate` và `KafkaTemplate<String,String>` nên bản sao nhỏ và độc lập.

**Phương án đã loại:** module dùng chung `outbox-relay-common` (phải sửa hai service ổn định và test của chúng, đã có hai bản sao chạy tốt; ba bản sao còn dễ hơn ba lần phụ thuộc chéo ở quy mô đồ án; có thể làm ở hướng phát triển); một partition (không song song, và `order-events` đã dùng 3); để broker tự tạo topic (1 partition, phụ thuộc thứ tự khởi động, D131); Debezium (cấm bởi Hiến chương).

**Hệ quả với test cũ:** `spring-boot-starter-kafka` vào `pom.xml` làm `BuildWiringTest` đỏ đúng ba khẳng định (xem plan.md mục "Test cũ phải đổi"). Test profile phải đặt `spring.kafka.admin.auto-create=false` và `app.outbox.publisher.enabled=false` như order-service để test cũ không cần Kafka.

## D216. Dòng `PENDING` tích lại từ 013 và chi phí truy vấn chọn dòng (yêu cầu (f))

**Quyết định:** phát hết như mọi dòng `PENDING`, không trạng thái hay mã riêng. Payload `FlashSaleSessionStarted` không có dữ liệu cá nhân (hợp đồng 013 mục 2). Các dòng cũ có `aggregate_type = FlashSaleSession`; mỗi phiên một khóa, nên thứ tự theo khóa không gây giữ lẫn nhau. Ở quickstart có câu SQL **đếm** trước và sau (không sửa dữ liệu): số dòng `FlashSaleSessionStarted` `PENDING` mong đợi bằng số lần phiên đã mở ở môi trường dev (smoke 013 để lại ít nhất một dòng).

**Chi phí truy vấn (nợ đã biết, đo ở implement):** câu chọn lô của D132 (010) có `NOT EXISTS` không có chỉ mục phù hợp; D144 (010) đo 200.000 dòng ở 45–55 ms. Ở 014 mỗi lượt giữ thêm **một** dòng nên bảng lớn lên theo số lượt giữ; mỗi dòng thuộc một khóa riêng nên `NOT EXISTS` không bao giờ giữ dòng nào (nhưng vẫn phải quét). Có một task đo lại đúng cách D144 trên `flashsale_db` (200.000 dòng, 2.500 `PENDING`, `LIMIT 50`). **Nếu chậm đáng kể (ngưỡng dừng 150 ms) thì dừng và hỏi sinh viên trước khi thêm chỉ mục** bằng `V2` (ứng viên: chỉ mục một phần `(aggregate_type, aggregate_id, created_at) WHERE status <> 'SENT'`), đúng quy tắc D144. FR-402 dự kiến không cần `V2`.

## D217. Gateway: route riêng và giới hạn tốc độ của đường mua (FR-201)

**Quyết định:** thêm một route `flashsale-service-purchase` **đứng trước** route `flashsale-service`:

```yaml
- id: flashsale-service-purchase
  uri: lb://flashsale-service
  predicates:
    - Path=/api/flashsale-service/reservations
    - Method=POST
  filters:
    - StripPrefix=2
    - name: RequestSize
      args: { maxSize: 16KB }
    - name: RequestRateLimiter
      args:
        redis-rate-limiter.replenishRate: ${FLASHSALE_PURCHASE_RATE:2}
        redis-rate-limiter.burstCapacity: ${FLASHSALE_PURCHASE_BURST:5}
        redis-rate-limiter.requestedTokens: 1
        key-resolver: "#{@principalOrIpKeyResolver}"
        status-code: TOO_MANY_REQUESTS
```

*(Cập nhật 2026-12-25: hai ngưỡng nay đọc qua `app.gateway.purchase-limit`, xem D223. Tên biến và mặc định không đổi.)*

- **Bucket riêng đã được xác nhận từ mã thật:** khóa Redis của bộ giới hạn có dạng `request_rate_limiter.{<routeId>.<khóa>}.tokens` (`RateLimitTest.counterLivesInRedisUnderRouteAndUserKey`: `{order-service.user:rl-redis}`), tức **có mã route**; route mua có mã riêng nên bucket riêng với route `flashsale-service` dù dùng chung `principalOrIpKeyResolver`. Không cần resolver mới. (Đã kiểm lại chuỗi `request_rate_limiter.{` trong `RedisRateLimiter.class` của `spring-cloud-gateway-server-webflux-5.0.4`.)
- Giới hạn 2/giây, dồn 5 theo yêu cầu (e); hai giá trị lấy từ biến môi trường (FR-401). Script giới hạn của Gateway tính theo giây nguyên (ghi chú của `RateLimitTest`), nên trần đo được ≤ `burst + rate × (số ranh giới giây + 1)`.
- Chỉ `POST` ở đúng đường này vào route chặt; mọi phương thức/đường khác của flashsale-service vẫn qua route chung 10/20. 16KB đủ cho thân (thông tin giao dưới 1KB) và chặn thân lớn.
- Bộ giới hạn chạy **sau** xác thực và luật vai trò (chuỗi bảo mật chạy trước bộ lọc route): yêu cầu `401`/`403` không tiêu token. Chưa đăng nhập không tới được route này.
- Hành vi khi Redis của Gateway lỗi giữ như hiện có (`RedisFailureRateLimitTest`); không đổi ở 014.
- **Biến dạng đường:** không biến dạng nào được tới đường mua mà không qua mức giới hạn chặt. Đã biết từ test 013 (F11, G9): `//`, `/./`, `/../`, `%2e%2e` bị tường lửa của Spring Security trả `400`, không chuyển tiếp; chữ hoa và dấu `/` cuối có thể đi qua route chung nhưng service phải trả `404`. Test đo từng biến dạng ở **cả** Gateway và service; phía service gửi bằng **socket thô tới cổng thật** (qua Tomcat), không dùng MockMvc, và phải gồm **mọi** đường mà test Gateway thấy được chuyển tiếp. **Có biến dạng nào tới được đường mua ngoài route chặt thì DỪNG và hỏi sinh viên**, không chỉ ghi nhận, không tự sửa.

**Lý do:** đúng "route riêng cho đường mua, chặt hơn mức chung, 429 và yêu cầu không tới service"; tái dùng bộ giới hạn, resolver và phong bì lỗi đã có.

**Phương án đã loại:** `Path=/api/flashsale-service/reservations/**` (cho phép `GET /reservations/{id}` sau này bị chặt nhầm); resolver khóa riêng `buy:user:` (không cần vì bucket đã tách theo route); giới hạn trong service (yêu cầu phải tới service mới bị đếm: trái FR-201).

## D218. Bulkhead và kích thước pool kết nối (FR-202)

**Quyết định:** một `Bulkhead` của Resilience4j (`resilience4j-bulkhead` đã có trong `pom.xml` của 013), dạng semaphore, dựng bằng mã từ `FlashSaleProperties.Purchase` (`max-concurrent` mặc định **20**, `maxWaitDuration = 0`): đầy thì `BulkheadFullException` ⇒ `503 PURCHASE_BUSY`. Bulkhead bao **toàn bộ** xử lý đường mua (kiểm dữ liệu, Lua, giao dịch, đọc lại, hoàn tác) và chỉ áp cho đường này (đường quản trị, công khai, bộ nạp không dùng). Đếm theo từng bản service. Test đồng thời đặt `max-concurrent` đủ lớn (điều kiện 5); chỉ test của chính Bulkhead dùng giá trị nhỏ.

Cùng lúc *(ĐÃ DUYỆT)*: `spring.datasource.hikari.maximum-pool-size` = `${FLASHSALE_DB_POOL_SIZE:30}`, `minimum-idle` 5, `connection-timeout` 3 giây. Mỗi luồng đang xử lý một yêu cầu giữ tối đa **một** kết nối tại một thời điểm (giao dịch xong thì nhả rồi mới đọc lại), nên 20 luồng + bộ phát + bộ lập lịch + dư cho đọc lại ≤ 30. Mặc định 10 của Hikari sẽ làm luồng phải chờ kết nối quá 3 giây ngay khi 20 yêu cầu cùng thắng Lua, và lỗi lấy kết nối khi đó sinh ra đúng loại rò suất mà D210 muốn tránh. PostgreSQL của Compose dùng `max_connections` mặc định 100 và các service khác dùng 10 mỗi cái, nên một bản flashsale-service 30 vẫn vừa. Test dùng `maximum-pool-size` nhỏ (10) cho ngữ cảnh chung để khỏi vượt `max_connections=300` của container test (mỗi ngữ cảnh giữ pool riêng cả JVM), trừ ngữ cảnh của test đồng thời.

**Lý do:** Bulkhead đúng yêu cầu (e), "không chờ" để quá tải bị từ chối nhanh thay vì xếp hàng; pool phải đủ lớn nếu không Bulkhead 20 vô nghĩa.

**Phương án đã loại:** `@Bulkhead` bằng chú thích (cần `resilience4j-spring-boot`, chưa có; dự án dùng Spring Cloud CircuitBreaker); dùng chung cấu hình `resilience4j.bulkhead.configs.default` (có `maxWaitDuration: 100ms` cho Feign; chờ 100 ms không phải "không chờ"); giới hạn bằng luồng Tomcat (chặn cả đường khác); Bulkhead dạng thread pool (đổi luồng, mất ngữ cảnh yêu cầu).

## D219. Cấu hình và Docker Compose (FR-401, FR-404)

**Quyết định:**

- `FlashSaleProperties` thêm nhóm `purchase`: `hold` (H, mặc định `5m`, phải dương), `max-concurrent` (20, ≥ 1), `readback.lock-timeout` (`1s`), `readback.attempts` (2, ≥ 1), `readback.backoff` (`100ms`). Giá trị sai ⇒ không khởi động. Biến môi trường: `FLASHSALE_RESERVATION_HOLD`, `FLASHSALE_PURCHASE_MAX_CONCURRENT`, `FLASHSALE_READBACK_LOCK_TIMEOUT`, `FLASHSALE_DB_POOL_SIZE`.
- `OutboxProperties` (`app.outbox.publisher.*`) và khối `spring.kafka` sao từ order-service (D215).
- `docker-compose.yml`, khối `flashsale-service`: thêm `depends_on: kafka: condition: service_healthy` (chỉ để thứ tự khởi động; khi chạy, Kafka ngừng không làm service lỗi, FR-305), `KAFKA_BOOTSTRAP_SERVERS: kafka:19092`, các biến ở trên với mặc định đúng giá trị đã chốt (cú pháp `${BIEN:-giá-trị}` như 013); khối `api-gateway`: thêm `FLASHSALE_PURCHASE_RATE`, `FLASHSALE_PURCHASE_BURST`. Vẫn **không** publish cổng của flashsale-service. Cập nhật chú thích đầu khối ("013 không phụ thuộc broker").
- Cần H ngắn khi demo (UC40: "1–2 phút"): biến `FLASHSALE_RESERVATION_HOLD` cho phép đặt `1m` mà không sửa mã.

## D220. Dependency và phiên bản (FR-403)

**Quyết định:** thêm vào `flashsale-service/pom.xml`: `org.springframework.boot:spring-boot-starter-kafka` (không ghi phiên bản; BOM Boot 4.1.2 quản lý ⇒ `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, đã tra ở D130 của 010) và, phạm vi `test`, `org.testcontainers:testcontainers-kafka` (2.0.5, như order-service). **Không** thêm `spring-boot-starter-kafka-test`, WireMock, Toxiproxy hay thư viện bộ đếm. Resilience4j Bulkhead 2.3.0 và Lettuce 7.5.2 đã có. Không thêm gì cho Gateway (route và luật chỉ là cấu hình). Ở bước implement chạy `.\mvnw.cmd -pl flashsale-service dependency:tree`, so với D130 và ghi mục 14 của `docs/phien-ban-cong-nghe.md` (plan này **không** sửa tài liệu đó).

**Phương án đã loại:** ghim `kafka-clients` khác BOM (D130); đưa Kafka thành module chung (D215).

## D221. Kiểm thử (điều kiện 5; trọng tâm đồ án, không rút gọn)

**Quyết định.**

*Tầng và công cụ.*
- **Lua trên Redis 8 thật** (`ReserveScriptTest`, `RollbackScriptTest`): từng nhánh một ca, ca biên (`now == startAt` mua được, `now == endAt` bị `SESSION_ENDED`; `quantity == maxPerCustomer` qua, `maxPerCustomer + 1` bị từ chối; `stock == quantity` qua và về `0` rồi `"0"` vẫn là `SOLD_OUT`), mọi từ chối **không đổi khóa nào**, hạn của `fs:buyers` bằng `PEXPIRETIME` của `fs:stock`, không tạo lại khóa mất.
- **Dịch vụ với PostgreSQL 16 và Redis 8 thật, đồng hồ giả** (`MutableClock`, `FlashSaleIntegrationTest` của 013): đường mua đầy đủ qua `MockMvc`, mỗi mã lỗi một ca, kiểm Redis và cơ sở dữ liệu **không đổi** sau từ chối và **về đúng như trước** sau hoàn tác.
- **Kafka thật** (Testcontainers `apache/kafka:4.3.1`, sao `KafkaTestSupport` của order-service; container riêng cho lớp cần `pause`, như D143) cho bộ phát.
- **Gateway:** Redis thật qua `RedisTestSupport` và máy chủ giả `MockDownstreamApplication` (đã có).

*Chèn lỗi, không thêm "cờ" vào mã chạy thật.*
- Lỗi cơ sở dữ liệu ở bước 3 của giao dịch: trigger `BEFORE INSERT` trên `outbox_events` do **test tạo và xóa** (`RAISE EXCEPTION`), có tham số để ném ngẫu nhiên một phần (test đồng thời).
- Ca "commit thật ra thành công mà ứng dụng thấy lỗi" và ca "không đọc được": tách `ReserveService` thành hai cộng tác viên nhận qua hàm dựng (`ReservationWriter` ghi, `ReservationReader` đọc lại); test đơn vị thay bằng bản giả cho từng nhánh của D210. Thêm test hai kết nối thật cho hàng rào D211.
- Redis chết: `pauseRedis()` của nền test 013 (pause container; không stop).
- Test của chính Bulkhead: ngữ cảnh có `max-concurrent` nhỏ, giữ các yêu cầu bằng một trigger `pg_sleep` trên `outbox_events` (có giới hạn thời gian) hoặc cộng tác viên giả chặn bằng `CountDownLatch`.

*Test đồng thời (FR-204, SC-001, SC-002), gọi thẳng `ReserveService` từ N luồng (không qua `MockMvc` cho nhanh và xác định), Bulkhead đủ lớn, mỗi kịch bản lặp 20 lần, ≥ 100 luồng:*

| Mã | Kịch bản | Luồng × lần | Ước lượng |
|---|---|---|---|
| C1 | 100 khách tranh **1** suất | 100 × 20 | ~5 s |
| C2 | 100 khách tranh **30** suất, hai biến thể: số lượng 1–3 (hạn mức 3), và toàn số lượng 1 (đúng 30 thành công) | 100 × 20 mỗi biến thể | ~10 s |
| C3 | một khách gửi 50 yêu cầu song song (2 khách cùng lúc, mỗi khách 50, để đủ 100 luồng của SC-001) | 100 × 20 | ~5 s |
| C4 | hai bản `ReserveService` riêng (mỗi bản `LettuceConnectionFactory` và `HikariDataSource` riêng) chia 100 yêu cầu của C1, C2, C3 | 100 × 20 | ~12 s |
| C5 | như C2 nhưng trigger làm hỏng ~20% giao dịch | 100 × 20 | ~15 s |
| C6 | Bulkhead 5 slot, 20 yêu cầu: đúng 5 chạy, 15 `PURCHASE_BUSY` | 20 × 5 | ~3 s |
| C7 | Redis dừng giữa chừng | 20 × 3 | ~5 s |

  **Cấu hình chung của C1–C7:** `readback.lock-timeout` = 30 giây (đủ lớn để phép đọc lại không hết giờ khi nhiều giao dịch xếp hàng trên cùng một dòng, nếu không test chập chờn); chỉ `ReadBackFenceTest` dùng giá trị ngắn. Hikari `connection-timeout` cũng 30 giây. C1–C6 đặt thời gian chờ Redis 5 giây; C7 giữ 500 ms.

  C7 dừng Redis giữa chừng nên lệnh đang bay có thể vẫn chạy sau khi Redis trở lại (A10): C7 chỉ đòi `fs:stock` + tổng số lượng lượt giữ **≤** tổng suất, còn các bất biến khác giữ nguyên.

  Sau mỗi lần lặp kiểm 6 bất biến của FR-204: không bán vượt, mỗi khách tối đa một lượt, `fs:stock` ≥ 0, `fs:stock` + tổng số lượng lượt giữ = tổng suất, `sold_quantity` = tổng số lượng lượt giữ, số dòng `FlashSaleReserved` = số lượt giữ. **C1, C2, C3 và C4 còn kiểm `ROLLBACK` không chạy lần nào** (đếm bằng lớp bọc `StringRedisTemplate` trong mã test, không thêm bộ đếm vào mã chính). Lý do: ràng buộc `ck_flash_sale_items_no_oversell` và `uq_flash_sale_reservations_one_per_customer` **che lỗi của Redis** nếu chỉ kiểm kết quả cuối: khi Lua trừ lố hoặc cho một khách qua hai lần, cơ sở dữ liệu từ chối, `ROLLBACK` trả suất về và các bất biến cuối có thể vẫn đúng. Không có lỗi nào được chèn vào C1–C4 nên Lua đúng thì không có gì phải hoàn tác; `ROLLBACK` chạy dù một lần nghĩa là Redis đã cho qua sai. Không áp cho C5 (lỗi cơ sở dữ liệu cố ý chèn, phải hoàn tác) và C7 (Redis dừng giữa chừng). (Thời gian là **ước lượng** theo 013 và 010; đo thật ở implement.)

*Đột biến thủ công (SC-005):* mỗi dòng phải làm đỏ test có tên ghi sẵn, ghi vào `tinh-nang-014-ket-qua.md`. Claude chạy theo quy trình sáu bước ở đầu tasks.md, ghi đủ ba mã băm và tên test đỏ; riêng **L6, R1, S2, S5** do sinh viên tự chạy.

| Mã | Đột biến | Test đỏ mong đợi |
|---|---|---|
| L1 | ba biến thể, mỗi biến thể một vòng: bỏ kiểm thiếu `fs:item`; `fs:stock`; `fs:session` | `ReserveScriptTest` ca thiếu đúng khóa đó |
| L2 | `now < startAt` → `<=`; `now >= endAt` → `>` | ca biên giờ |
| L3 | bỏ kiểm `status` | ca `WITHDRAWN` |
| L4 | `>` → `>=` ở hạn mức | ca `quantity == max` |
| L5 | bỏ `SISMEMBER` | ca `ALREADY` **và** C3 (lớp cơ sở dữ liệu vẫn chặn, nhưng khẳng định `ROLLBACK` không chạy lần nào sẽ đỏ) |
| L6 | `<` → `<=` ở kiểm kho, hoặc bỏ kiểm | ca `stock == quantity`; C1, C2 |
| L7 | bỏ `PEXPIREAT` hoặc dùng hạn khác | ca hạn của `fs:buyers` |
| L8 | tách `GET` rồi `DECRBY` thành hai lệnh (không nguyên tử) | C1, C2 **và** C4, cả ba, nhờ khẳng định `ROLLBACK` không chạy lần nào; có test không đỏ thì dừng và báo sinh viên, không hạ yêu cầu |
| R1 | `ROLLBACK` bỏ điều kiện "khách còn trong tập" | `RollbackScriptTest` ca khách không còn trong tập và ca chạy hai lần |
| R2 | `ROLLBACK` tạo lại `fs:stock` đã mất | ca `fs:stock` mất |
| S1 | không hoàn tác khi ABSENT | ca lỗi cơ sở dữ liệu chắc chắn; C5 |
| S2 | hoàn tác cả khi UNKNOWN | ca không đọc được |
| S3 | hoàn tác cả khi PRESENT | ca đọc lại thấy lượt giữ |
| S4 | bỏ `s.status = 'ACTIVE'` ở `UPDATE` | ca phiên không `ACTIVE` (US1-17) |
| S5 | bỏ `FOR SHARE` của đọc lại | test hai kết nối (D211) |
| S6 | `sold_quantity + 1` thay vì `+ q` | ca số lượng > 1; C2 |
| S7 | ghi outbox ngoài giao dịch | ca lỗi ghi outbox (không có lượt giữ mồ côi) |
| S8 | `expires_at` không theo H cấu hình | ca đổi H |
| S9 | FR-115 tra lượt giữ không lọc theo khách | ca "lượt của khách khác" |
| S10 | không hoàn tác khi không mở được giao dịch | ca không mở được giao dịch |
| B1 | bỏ Bulkhead (hoặc cho chờ) | C6 |
| B2 | Redis lỗi mà vẫn ghi cơ sở dữ liệu | C7 |
| P1 | đánh `SENT` trước khi Kafka xác nhận | test bộ phát (mẫu M3 của 010) |
| P2 | đếm `retry_count` cả khi mất kết nối Kafka | test Kafka ngừng (mẫu M4 của 010) |

*Smoke:* `scripts/smoke-014.ps1`, chế độ Docker **một lần** (mục 6 điều 4), chỉ viết ở bước implement, **chưa chạy khi chưa hỏi sinh viên**; các bước ở quickstart mục 3. Không có mật khẩu hay token cứng.
*Tài liệu:* `giai-thich-kiem-thu.md` một trang (bảng truy vết yêu cầu → test → đột biến) và `tinh-nang-014-ket-qua.md`.

## D222. Việc cố ý không làm ở 014

Tạo đơn từ `FlashSaleReserved`, nhận `flashsale-events`, hoàn kho, job lượt giữ quá hạn, chuyển `ORDERED`, đối soát, xóa khóa khi đóng phiên (015); gỡ món UC35.3; giao diện (016); k6; notification-service; khóa chống trùng `Idempotency-Key` (quyết định (d)); cơ chế dọn suất rò (quyết định (b)); module bộ phát dùng chung; migration `V2` (trừ khi D216 buộc); sửa `fs:item` hay script nạp của 013; gọi restaurant-service hay identity-service trên đường mua; `GET /reservations/{id}`.

## D223. Kiểm ngưỡng giới hạn đường mua lúc Gateway khởi động (FR-201, FR-401)

Ngày 2026-12-25, sinh viên chọn phương án A sau khi rà T092 (G3).

**Quyết định:** thêm nhóm `app.gateway.purchase-limit` (`rate`, `burst`) vào `GatewayProperties`. Cần `rate` ≥ 1 và `burst` ≥ `rate`; sai thì Gateway không khởi động, lỗi nêu tên hai biến và giá trị nhận được. Route `flashsale-service-purchase` đọc `${app.gateway.purchase-limit.rate}` và `${app.gateway.purchase-limit.burst}`. Tên biến `FLASHSALE_PURCHASE_RATE`, `FLASHSALE_PURCHASE_BURST` và mặc định 2, 5 giữ nguyên. Giới hạn chung 10/20 và các route khác không đổi.

**Lý do:** trước thay đổi này, thư viện không chặn mọi giá trị sai. Hành vi đo được, mỗi giá trị một Gateway riêng, 40 lượt mua liên tiếp của một khách:

| `rate`, `burst` | Trước D223 | Sau D223 |
|---|---|---|
| 2, 5 (mặc định, đối chứng) | chạy; 8 lượt qua trong 3,3 giây | chạy, vẫn giới hạn |
| 0, 5 và -1, 5 | không khởi động: `BindValidationException` | không khởi động, lỗi nêu hai biến |
| abc, 5 và 2, abc | không khởi động: `NumberFormatException` | không khởi động, lỗi nêu khóa bị sai và giá trị `abc` |
| 2, -1 | không khởi động: `BurstCapacity(-1) must be greater than or equal than replenishRate(0)` | không khởi động, lỗi nêu hai biến |
| **2, 0** | **vẫn chạy**; 0/40 lượt qua, không ai mua được | không khởi động, lỗi nêu hai biến |
| **5, 4** | **vẫn chạy**; 8/40 lượt qua trong 1,3 giây, còn giới hạn nhưng chỉ khoảng 4 lượt mỗi giây | không khởi động, lỗi nêu hai biến |
| **5, 2** | **vẫn chạy**; 40/40 lượt qua trong 1,6 giây, **mất hẳn giới hạn** | không khởi động, lỗi nêu hai biến |

- **Vì sao `5, 2` mất giới hạn** (đọc từ `request_rate_limiter.lua` trong jar 5.0.4): script lưu số lượt còn lại với thời hạn `floor(burst / rate * 2)` giây và chỉ lưu khi thời hạn lớn hơn 0. `burst` nhỏ hơn nửa `rate` thì thời hạn bằng 0, Redis không lưu gì và yêu cầu nào cũng thấy đủ lượt.
- **Vì sao thư viện không chặn lúc khởi động** (**suy đoán**, chưa đọc mã lớp cấu hình của thư viện): lỗi của ca `2, -1` ghi `replenishRate(0)` dù `rate` là 2, nên có thể thư viện kiểm `burst` khi `rate` chưa được nạp.
- Giá trị không phải số bị chặn khi đọc cấu hình, trước phép kiểm của nhóm, nên lỗi chỉ nêu khóa bị sai.

**Phương án đã loại:**

- **B, một bean riêng kiểm cấu hình của route lúc khởi động:** thêm một lớp, trong khi `GatewayProperties` đã là chỗ của cấu hình riêng của cổng.
- **C, không sửa mã, ghi thành hạn chế:** trái FR-401 (giá trị sai phải làm service không khởi động); cấu hình nhầm sẽ mất giới hạn mà không có cảnh báo.

**Kiểm:** `PurchaseRateLimitConfigTest` (kết quả đỏ, xanh ở T092).

---

## Đối chiếu bảy điều kiện cho plan

| Điều kiện (spec) | Quyết định |
|---|---|
| 1. Hợp đồng API mua, mã lỗi, vai trò | D205, D206 |
| 2. Hợp đồng `FlashSaleReserved`, phí giao | D213 |
| 3. Phát trước khi có bên nhận | D214 |
| 4. Topic và bộ phát | D215 (và D216, D219, D220) |
| 5. Kiểm thử, smoke, đột biến, Bulkhead lớn trong test đồng thời | D221 |
| 6. Test cũ phải đổi | `plan.md` mục "Test cũ phải đổi (FR-405)" |
| 7. Nơi kiểm khung giờ, hạn `fs:buyers`, đọc `ACTIVE` trong giao dịch, đọc lại | D207, D208, D209, D210, D211 |

Hai rủi ro bắt buộc: **D211** (commit còn chạy khi đọc lại) và **D212** (Lettuce gửi lại Lua).
