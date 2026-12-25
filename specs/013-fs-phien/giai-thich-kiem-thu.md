# Giải thích kiểm thử của tính năng 013 (flashsale-service)

Tài liệu này giải thích vì sao bộ kiểm thử của tính năng 013 được viết như hiện nay và mỗi tiêu chí thành công (SC) được kiểm bằng lớp test nào. Số test và kết quả chạy nằm trong `tinh-nang-013-ket-qua.md`.

## 1. Cách kiểm thử và lý do chọn

- **PostgreSQL 16 và Redis 8 thật bằng Testcontainers.** Hai điểm khó nhất của tính năng là ràng buộc không chồng khung giờ của PostgreSQL (`EXCLUDE USING gist`) và các script Lua nạp suất vào Redis. Cơ sở dữ liệu giả hay Redis giả không thể chứng minh được hai điều này, nên mọi test tích hợp chạy trên container thật, cùng phiên bản với môi trường chạy.
- **`FakeRestaurantServer` thay restaurant-service.** Bộ nạp và đường đăng ký món gọi restaurant-service qua OpenFeign. Máy chủ giả cho phép tạo đúng các tình huống khó: món bị gỡ, quán bị khóa, trả lỗi 5xx, trả chậm, trả lỗi 4xx, và đếm số mã món mỗi lời gọi.
- **`MutableClock` và đối số `now` của `runOnce(Instant)`.** Thời gian của service chỉ lấy từ đồng hồ dùng chung, không lấy từ `now()` của cơ sở dữ liệu. Nhờ vậy test đặt được giờ chính xác tới từng mili giây (ví dụ một mili giây trước giờ bắt đầu) mà không phải chờ. Mọi test có nạp Redis dùng ngày năm 2030 vì thời hạn tuyệt đối của khóa Redis (`PEXPIREAT`) được tính theo đồng hồ thật của Redis.
- **Hai đối tượng `LifecycleService` chạy song song** (hai bản service giả lập) bằng `CountDownLatch`, để chứng minh mỗi phiên được mở đúng một lần và chỉ có một dòng outbox.
- **Không dùng `Thread.sleep` để chờ "đúng giờ".** Ngoại lệ duy nhất là `LifecycleSchedulerTest`, vì lớp này kiểm chính bộ lập lịch thật chạy bằng đồng hồ thật. Hai chỗ khác còn `sleep` không liên quan tới giờ của phiên: chờ 1,3 giây cho mạch ngắt của Phase 3 (`RestaurantLookupClientTest`) và độ trễ giả lập của `FakeRestaurantServer`.
- **Redis chết** được mô phỏng bằng tạm dừng và bỏ tạm dừng container (`pauseRedis`, `unpauseRedis`), không dừng hẳn, vì dừng hẳn làm đổi cổng ánh xạ.

## 2. Truy vết SC-001 đến SC-013

| SC | Nội dung rút gọn | Lớp test chính |
|----|------------------|----------------|
| SC-001 | Khung giờ chồng luôn bị từ chối; hai yêu cầu đua nhau chỉ một thành công (50 lần) | `SessionOverlapTest`, `SessionOverlapConcurrentTest`, `SessionOverlapConstraintTest` |
| SC-002 | Đăng ký sai quy tắc bị từ chối và không để lại bản ghi | `RegisterItemTest`, `ItemValidationTest`, `RegisterItemRaceTest` |
| SC-003 | Hai Admin duyệt cùng một đăng ký: đúng một người thành công (50 lần) | `ReviewItemConcurrentTest`, `ReviewItemTest` |
| SC-004 | Nạp lặp 20 lần và khởi động lại không đặt lại tồn kho | `LoadIsIdempotentTest`, `LuaScriptsTest`, `LoadPartialTest`, `LoadSkipsLoadedItemsTest` |
| SC-005 | Mở và đóng đúng ngưỡng, độ trễ tối đa một nhịp quét cộng 10 giây, hai bản service mỗi phiên một lần | `OpenThresholdTest`, `CloseThresholdTest`, `OpenTwoInstancesTest`, `LifecycleSchedulerTest` |
| SC-006 | Redis chết qua giờ bắt đầu: phiên không mở; Redis sống lại thì nạp và mở ở lượt kế | `LoadFailureTest`, `OpenLateTest` |
| SC-007 | Khách không đăng nhập xem được danh sách, không lộ trường nội bộ, phương thức khác `GET` bị `405` | `PublicSessionApiTest`, `PublicSessionRedisDownTest`, `FullFlowTest` |
| SC-008 | Bốn điểm lõi có đột biến làm test đỏ (mục 3) | các lớp ở bảng mục 3 |
| SC-009 | Luồng đầy đủ từ tạo phiên đến phiên đóng | `FullFlowTest` (tự động); `scripts/smoke-013.ps1` (viết, sinh viên chạy tay) |
| SC-010 | Món bị gỡ bị bỏ qua, đăng ký vẫn `APPROVED`, phiên vẫn mở, khách thấy đúng món đã nạp | `LoadFilterTest`, `PublicSessionApiTest` |
| SC-011 | Bộ lập lịch dừng qua giờ rồi chạy lại: mở muộn, đóng thẳng, đóng phiên quá hạn | `OpenLateTest`, `EmptySessionTest` |
| SC-012 | Mỗi lần mở đúng một dòng `FlashSaleSessionStarted`, rollback thu hồi cả dòng outbox | `OutboxSameTransactionTest`, `OpenTwoInstancesTest`, `OpenVersusAdminEditTest`, `FullFlowTest` |
| SC-013 | Đăng ký `PENDING` giữ nguyên khi phiên mở, kết thúc, bị hủy | `PendingStaysPendingTest` |

Ngoài các SC, còn các lớp kiểm hợp đồng và hạ tầng: `LifecycleIsolationTest` (lỗi một phiên không làm hỏng phiên khác, giới hạn lô), `LateApprovalTest` và `ReviewVersusOpenTest` (duyệt đúng lúc mở), `LoadRefreshTest` (làm mới khóa), `LifecycleQueryPlanTest` (các truy vấn nóng dùng chỉ mục), `BuildWiringTest`, `SchemaMigrationTest` (chỉ có `V1`) và `RestaurantInternalContractTest` (hợp đồng với tính năng 008).

## 3. Đột biến thủ công M1 đến M8

Một bài test xanh chưa chứng minh bài test đó thật sự bắt được lỗi. Với bốn điểm lõi, sinh viên cố ý sửa mã cho sai theo một cách, chạy test và phải thấy đỏ, rồi hoàn nguyên và thấy xanh trở lại. Claude không tự chạy và không tự đánh dấu các đột biến này.

| Điểm | Đột biến | Test phải đỏ | Sinh viên chạy tay |
|------|----------|--------------|--------------------|
| M1 | Bước tạo `fs:stock` trong `LOAD_ITEM_LUA` thành `SET` vô điều kiện | `LuaScriptsTest` và `LoadPartialTest` (không phải `LoadIsIdempotentTest`, vì bộ nạp không gọi script cho món đã nạp) | đã chạy (2026-12-22) |
| M2 | `SessionLoader` bỏ bước bỏ qua món đã nạp | `LoadSkipsLoadedItemsTest` | đã chạy (2026-12-22) |
| M3 | Câu `UPDATE` mở: `start_at <= ?` thành `start_at < ?` (chỉ hướng `<`; biến thể cộng một mili giây không kiểm vì truy vấn chọn ứng viên đã che) | `OpenThresholdTest` | đã chạy (2026-12-22) |
| M4 | Câu `UPDATE` đóng: `end_at <= ?` thành `end_at < ?` | `CloseThresholdTest` | đã chạy (2026-12-22) |
| M5 | Câu `UPDATE` mở bỏ cả hai điều kiện `status = 'SCHEDULED'` và `version = ?` (biến thể (a), bắt buộc, vì hai điều kiện che nhau). Biến thể (b) chỉ bỏ `version` là tùy chọn, mang tính phòng thủ, test đỏ là phương thức (1) của `OpenVersusAdminEditTest` | `OpenTwoInstancesTest` | biến thể (a) đã chạy (2026-12-22); biến thể (b) không làm |
| M6 | `FlashSaleEventWriter`: `Propagation.MANDATORY` thành `Propagation.REQUIRES_NEW` | `OutboxSameTransactionTest` | đã chạy (2026-12-22) |
| M7 | Truy vấn chồng giờ: `<` hoặc `>` thành `<=` hoặc `>=` | `SessionOverlapTest` (ca chạm đầu mút phải được phép) | đã chạy (2026-12-22) |
| M8 | Bỏ nhánh bắt SQLSTATE `23P01` ở `SessionService` | `SessionOverlapConstraintTest` (dùng spy ép bỏ qua kiểm trước để chỉ ràng buộc của database còn chặn). `SessionOverlapConcurrentTest` chỉ là kiểm phụ, vì khi đua nhau PostgreSQL có thể báo deadlock `40P01` và service thử lại | đã chạy (2026-12-22) |

Chi tiết từng lần chạy (số test trượt, mã băm trước và sau) nằm ở các dòng "Kết quả" của T033, T034 và T079 đến T084 trong `tasks.md`.

## 4. Việc cố ý không kiểm

- Các thao tác CRUD thuần của phiên và đăng ký đã có test hành vi, nhưng không đột biến từng dòng.
- Cấu hình (`application.yml`, Compose) chỉ kiểm bằng `FlashSalePropertiesTest` và `BuildWiringTest`, không kiểm bằng đột biến.
- Gateway không có đột biến riêng; luật đường dẫn của Gateway được kiểm bằng `FlashSaleRoutesTest` (65 test) trong module `api-gateway`.
- Kafka không có trong 013: dòng outbox chỉ được kiểm là có mặt đúng một lần, không kiểm việc phát.
- `scripts/smoke-013.ps1` đã chạy một lần với Docker (2026-12-23): 34 bước kiểm, 34 đạt, 0 trượt (T090). Chi tiết ở dòng "Kết quả" của T090 trong `tasks.md`.
