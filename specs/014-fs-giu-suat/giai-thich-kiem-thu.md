# Giải thích kiểm thử của tính năng 014 (giữ suất Flash Sale và bộ phát outbox)

Tài liệu cho biết mỗi yêu cầu được kiểm bằng lớp test nào và đột biến nào chứng minh test đó bắt được lỗi. Số test, tên ca đỏ và mã băm của từng đột biến nằm ở các dòng "Kết quả" trong [tasks.md](tasks.md).

## 1. Cách kiểm và lý do

- **PostgreSQL 16, Redis 8, Kafka 4.3.1 thật (Testcontainers).** Điểm khó là tính nguyên tử của Lua, khóa dòng và ràng buộc của PostgreSQL, và xác nhận của Kafka; bản giả không chứng minh được các điều đó.
- **Test đồng thời đòi `ROLLBACK` không chạy lần nào (C1 đến C4).** Ràng buộc của cơ sở dữ liệu vẫn chặn bán vượt khi script Lua sai, nên chỉ xem kết quả cuối thì không thấy lỗi của Lua.
- **Chèn lỗi vào đúng chỗ:** trigger làm hỏng câu ghi outbox; giao dịch đã commit nhưng ứng dụng thấy lỗi; relay TCP cắt kết nối sau khi Redis đã chạy lệnh.
- **Redis và Kafka ngừng bằng `docker pause`** trên container của test. Dừng hẳn làm đổi cổng ánh xạ.
- **Quét nhật ký ở logger gốc**, gồm logger của Spring Kafka, với tên, điện thoại, địa chỉ đánh dấu. Spring Kafka mặc định in 100 ký tự đầu của nội dung khi gửi lỗi, nên test tìm cả `payload=` và `"dishId"`.

## 2. Truy vết yêu cầu, test, đột biến

| Yêu cầu | Lớp test | Đột biến |
|---|---|---|
| FR-101, FR-102; US1-10 | `ReservationControllerTest`, `ReservationPathVariantsTest`, `RoleInterceptorTest`; Gateway: `FlashSaleRoutesTest`, `PurchasePathVariantsTest` | |
| FR-103; US1-9 | `PurchaseValidatorTest`, `ReservationControllerTest` | |
| FR-104, FR-105, FR-110; US1-2 đến US1-8; SC-003 | `ReserveScriptTest`, `ReserveServiceTest`, `ReservationControllerTest` (ca `400`, `401`, `403`, `404` không đổi Redis lẫn cơ sở dữ liệu, G1) | L1 đến L6 |
| FR-106; US1-8 | `ReserveScriptTest`, `RollbackScriptTest`, `ReserveServiceTest` | L1, L7, R2 |
| FR-107, FR-111, FR-112; US1-1, US1-13, US1-14 | `ReservationWriterTest`, `ReserveServiceTest` | S6, S7 |
| Trường hợp biên: giá trong Redis lệch cơ sở dữ liệu | `ReserveServiceTest`: đơn giá của phản hồi, lượt giữ và sự kiện đều lấy từ cơ sở dữ liệu (G4) | |
| FR-108; US1-15 | `FlashSalePropertiesTest`, `ReservationWriterTest` | S8 |
| FR-109; US1-11, US1-17; SC-004 | `ReadBackFenceTest`, `ReserveFaultInjectionTest`, `ReserveServiceRollbackTest` | S1 đến S5, S10 |
| FR-113; US1-16; SC-009 | `PurchaseLogLeakTest`, `OutboxPublisherMessageErrorTest`, `OutboxPublisherKafkaDownTest` | |
| FR-114, FR-115; US1-2, US1-12 | `ReserveServiceTest`, `ReserveFaultInjectionTest`, `PurchaseSameCustomerRaceTest` | L5, S9 |
| FR-116; US1-18 | `RollbackScriptTest`, `LettuceReplayCharacterizationTest` | R1, R2 |
| FR-117 | `PurchaseRedisDownTest`, `ReserveFaultInjectionTest` | S2 |
| FR-130, FR-131 | `FlashSaleReservedPayloadTest`, `PurchaseToKafkaTest`; FR-131 là điều kiện của bên nhận, kiểm ở 015 | |
| FR-201; US2-1 đến US2-3; SC-006 | Gateway: `PurchaseRateLimitTest`, `PurchasePathVariantsTest`, `PurchaseRateLimitConfigTest` (G3) | |
| FR-202; US2-4 | `PurchaseBulkheadTest` (C6) | B1 |
| FR-203; US2-5 | `PurchaseRedisDownTest`, `PurchaseRedisOutageRaceTest` (C7) | B2 |
| FR-204; US2-6 đến US2-11; SC-001, SC-002 | `PurchaseOneSlotRaceTest` (C1), `PurchaseManySlotsRaceTest` (C2), `PurchaseSameCustomerRaceTest` (C3), `PurchaseTwoInstancesTest` (C4), `PurchaseDatabaseFailureRaceTest` (C5) | L8, L6, L5, S1 |
| FR-301, FR-307; US3-1, US3-4, US3-8 | `OutboxPublisherTest`, `PurchaseToKafkaTest`; US3-8 đếm thêm trên môi trường Docker (T089) | P1 |
| FR-302; US3-3 | `OutboxPublisherMessageErrorTest`, `SendFailureClassifierTest` | |
| FR-303; US3-2; SC-007 | `OutboxPublisherKafkaDownTest`, `PurchaseToKafkaTest` | P1, P2 |
| FR-304; US3-5, US3-6 | `OutboxPublisherTest`, `OutboxPublisherConcurrencyTest` | |
| FR-305, FR-306; SC-008 | `OutboxPublisherStartupTest`, `PurchaseToKafkaTest` | |
| FR-308; US3-9 | `OutboxPublisherTest`, `OutboxPublisherMessageErrorTest`, `OutboxPublisherKafkaDownTest` (dòng tổng kết của lượt phát, G2) | |
| FR-401 | `FlashSalePropertiesTest`, `OutboxPropertiesTest`; Gateway: `PurchaseRateLimitConfigTest` (G3, D223) | |
| FR-402 | `SchemaMigrationTest` (chỉ có `V1`) | |
| FR-403, FR-404, FR-405 | `BuildWiringTest`; phiên bản ở `docs/phien-ban-cong-nghe.md` mục 14 | |
| SC-005 | mọi đột biến ở cột bên phải của bảng này | |
| SC-010 | toàn bộ test của repo (T088); `flashsale-service` và `api-gateway` chạy lại sau D223 (T092) | |
| US3-7 | sinh viên xem trên Kafka UI (T089): 5 thông điệp | |

## 3. Giới hạn của bộ test

- C1 đến C5, C7 và `LettuceReplayCharacterizationTest` viết sau mã chính. C1 đến C5 và C7 chỉ từng đỏ qua đột biến; test Lettuce ghi nhận hành vi, không có đột biến.
- Các khẳng định thêm ở T092 cho G1, G2 và G4 xanh ngay từ đầu, **chưa từng đỏ**, không có đột biến. Hai ca của `PurchaseRateLimitConfigTest` cũng chưa đỏ vì mã chính: đổi giá trị hợp lệ và giá trị mặc định (chỉ từng đỏ do lỗi của chính test). Tám ca giá trị sai đều đã đỏ trước khi sửa mã (D223).
- `PurchasePathVariantsTest` có thể đỏ chập chờn trên Windows: 2 lỗi `SocketException: An established connection was aborted` ở `//reservations` và `/sessions/%2e%2e/reservations` trong một lượt chạy cùng lúc hai module; lượt chạy lại cả module và 6 lượt lặp riêng đều xanh. Nguyên nhân **suy đoán**: test gửi phần đầu và phần thân bằng hai lần ghi, còn Gateway trả `400` và đóng kết nối trước khi nhận phần thân. Đã gộp thành một lần ghi ở T094, lặp riêng 10/10 lần xanh; chưa chứng minh đã hết chập chờn.
- Test đồng thời chạy ở tầng service trong một máy, không phải load test. Nó chứng minh các bất biến, không đo thông lượng.
- `OutboxPublisherKafkaDownTest` đo thời gian phục hồi với Kafka bị tạm dừng rồi chạy tiếp. Trong smoke (T089), Kafka dừng hẳn rồi bật lại: dòng `SENT` sau 8,9 giây kể từ lệnh start.
- Các dòng để trống ở cột đột biến chỉ có test hành vi. Ba khẳng định về nhật ký của bộ phát đã thấy đỏ khi sao nguyên nhật ký của order-service (T075, T076).
