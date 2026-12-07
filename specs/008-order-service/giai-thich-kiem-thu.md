# Giải thích kiểm thử của tính năng 008-order-service (bản ngắn)

Tài liệu này giúp sinh viên trình bày và bảo vệ phần kiểm thử của 008. Mọi tên lớp và con số lấy từ tệp thật: lớp test trong `order-service/src/test`, `restaurant-service/src/test`, `api-gateway/src/test`, các dòng "Kết quả" trong `tasks.md` và `ket-qua-smoke.md`. Chỗ nào chưa có bằng chứng thì ghi "chưa kiểm". Cách làm chung (Testcontainers với PostgreSQL 16 và Redis 8 thật, đột biến thủ công có mã băm) giống 006 và 007.

## 1. Số liệu chính

- `order-service`: **393 test trong 21 lớp, 0 lỗi** (T063). Tất cả chạy trên PostgreSQL 16 và Redis 8 thật; restaurant-service được thay bằng máy chủ giả `FakeRestaurantServer` (`HttpServer` của JDK, D82).
- Toàn bộ `.\mvnw test` (T069): **3521 test, 0 lỗi, 1 bỏ qua** (`BUILD SUCCESS`, 15 phút 26 giây): `order-service` **393**, `restaurant-service` **2424** (2398 trước 008), `api-gateway` **528** (437 trước 008; 1 bỏ qua là phương thức `@Disabled` gồm 4 ca chữ hoa của G9), `identity-service` **174**, `discovery-server` **2**.
- **11 điểm đột biến của 6A, 16 lượt, cả 16 làm test đỏ đúng ca**; hoàn nguyên bằng sửa ngược, mã băm sau bằng mã băm trước (mục 3).
- Smoke qua Gateway thật (`ket-qua-smoke.md`): `smoke-008.ps1 -CheckDb` chế độ host (bốn service chạy từ máy host): **34 kịch bản, 34 đạt, 0 trượt**; E16 chạy tay: đặt hàng khi restaurant-service tắt → `503 RESTAURANT_SERVICE_UNAVAILABLE` sau 1,08 giây, giỏ còn nguyên, không có đơn mới.

## 2. Truy vết ngắn

Lớp không ghi module thuộc `order-service`; `cart/`, `order/` là gói con.

| Mã | Test tiêu biểu | Smoke |
|----|----------------|-------|
| FR-001, FR-002 | `SchemaMigrationTest`, `config/OrderPropertiesTest`, `security/RoleInterceptorTest`; api-gateway `OrderRoutesTest` | Mọi bước |
| FR-003, SC-007 | `restaurant/RestaurantLookupClientTest` (mạch mở sau 5 lỗi, 4xx không tính vào mạch, hết giờ → 503); restaurant-service `internal/InternalOrderLookupTest`; api-gateway `InternalPathsDeniedTest`, `InternalPathVariantsTest` (G9) | E15; E16 chạy tay |
| FR-010–FR-018 | `cart/CartStoreTest`, `cart/CartApiTest`, `cart/NoteNormalizerTest`, `cart/LineIdTest`, `cart/CartStoreRedisDownTest` | E1–E3 |
| FR-020–FR-022, SC-003 | `order/PlaceOrderRequestValidationTest`, `order/IdempotencyTest` (10 lần tuần tự, 10 lần đồng thời, cùng khóa → 1 đơn) | E4, E5, E8 |
| FR-023–FR-029, SC-002, SC-008 | `order/PlaceOrderFlowTest` (thứ tự kiểm D88, giá đổi, món bị gỡ, một giao dịch, outbox `OrderCreated`), `order/OrderPricingTest`, `order/OrderCodeGeneratorTest` | E4, E6, E7 |
| FR-030, FR-031 | `order/CustomerOrderQueryTest` | E10, E14 |
| FR-040, FR-041, SC-006 | `order/MerchantOrderListTest`, `order/MerchantOrderTransitionTest` (nhóm `AnotherMerchant`: 5 đường → 403) | E9, E10 |
| FR-042, SC-004 | `order/OrderStateMachineTest` (đủ 42 cặp trạng thái × thao tác) và nhóm `InvalidSteps` (16 cặp sai qua HTTP → 409) | E11 |
| FR-043, SC-005 | `order/ConcurrentTransitionTest` (20 vòng `confirm`/`confirm`, 20 vòng `confirm`/`reject`), `CustomerCancelTest.Race` (20 vòng `cancel`/`confirm`) | Không |
| FR-044–FR-047, SC-008 | `MerchantOrderTransitionTest.ValidSteps` (cột thời điểm, `version`, mốc lịch sử, outbox; `start-preparing` không có dòng; `complete` giữ `UNPAID`) | E10, E13 |
| FR-050, FR-051 | `order/CustomerCancelTest` (đơn khách khác → 404; sau xác nhận → 409 "Không thể hủy: quán đã xác nhận đơn"; đã hủy → "Đơn đã bị hủy") | E12, E13 |
| SC-001 | Toàn bộ các lớp trên | `smoke-008.ps1` khối Giỏ đến Hủy |
| SC-009 | Mục 3 | Không |

## 3. Đột biến 6A

| Điểm 6A | Task | Đột biến | Test bắt (số trượt) |
|---------|------|----------|---------------------|
| Gộp dòng giỏ | T029 | Script `add`: cộng số lượng thành ghi đè | `CartStoreTest`, `CartApiTest` (5/62) |
| Luật một quán | T030 | Bỏ nhánh `CONFLICT` trong script `add` | `CartStoreTest`, `CartApiTest` (2/62) |
| Hạn giỏ | T031 | Bỏ `EXPIRE` ở script `add`, rồi ở script `update` | `CartStoreTest` (1/29 mỗi lượt) |
| Tính tiền | T044 | Bỏ `shippingFee` khỏi `total` | `OrderPricingTest`, `PlaceOrderFlowTest` (11/27) |
| Chống đặt trùng | T045 | Bỏ tìm đơn theo khóa và nhánh vi phạm `uq_orders_customer_idempotency` | `IdempotencyTest` (2/6) |
| Giá đổi thì không tạo đơn | T046 | Bỏ so tổng tính lại với `expectedTotal` | `PlaceOrderFlowTest` (3/19) |
| Khách chỉ xem đơn của mình | T047 | Bỏ `customer_id` ở chi tiết, rồi ở danh sách | `CustomerOrderQueryTest` (1/14 mỗi lượt) |
| Mọi cặp chuyển trạng thái | T056 | (a) `CONFIRMED` nhận `complete`; (b) `DELIVERING` nhận `reject`; (c) `start-delivering` sang `COMPLETED` | `OrderStateMachineTest`, `MerchantOrderTransitionTest` (3, 5, 3 trên 86) |
| Hai thao tác đồng thời | T057 | Vô hiệu `AND status = :from AND version = :version` (giữ tên tham số) | `ConcurrentTransitionTest` (2/2, nhận `[200, 200]`) |
| Quán khác xử lý đơn (403) | T058 | Bỏ kiểm `merchant_id` ở `OrderTransitionService`, rồi ở chi tiết của quán | `MerchantOrderTransitionTest` (5/39), `MerchantOrderListTest` (1/7) |
| Hủy sau khi quán xác nhận | T062 | `cancel` nhận từ `CONFIRMED` | `CustomerCancelTest`, `OrderStateMachineTest` (4/66) |

Mỗi lượt có ba mã băm (`git hash-object` sau khi bỏ CR): trước, đang đột biến, sau hoàn nguyên; chi tiết ở dòng Kết quả của từng task. Ca sống sót đáng chú ý: ở T045, ca "10 lần tuần tự" vẫn xanh vì sau khi giỏ đã xóa, nhánh "giỏ trống" kiểm lại đơn theo khóa (một lưới thứ hai, ghi ở T045).

## 4. Biến dạng đường `/internal` ở Gateway (G9, T017)

`//internal`, `/./internal`, `/restaurants/../internal`, `/restaurants/%2e%2e/internal` → `400` (tường lửa của Spring Security); `/%69nternal` → `403`; máy chủ giả không nhận yêu cầu nào. **Ca chữ hoa** `/INTERNAL/…`, `/Internal/…` với token khách: Gateway **cho qua** (so khớp `denied-paths` phân biệt hoa thường), máy chủ giả nhận và trả `404`; test `upperCaseVariantsAreBlocked` để `@Disabled` có lý do. Sinh viên chốt giữ nguyên, không thêm luật. Với restaurant-service thật: `/INTERNAL/order-lookup` và `/Internal/order-lookup` có token khách trả `404` (smoke 2026-12-08), không lộ dữ liệu.
