# Giải thích kiểm thử — tính năng 010

Ngày 2026-12-09. Tính năng không đổi giao diện và không có đường HTTP mới, nên bằng chứng là test tích hợp với Kafka và PostgreSQL thật (Testcontainers), đột biến mã và hai lần chạy smoke. Số liệu chi tiết nằm ở [ket-qua.md](ket-qua.md) và dòng "Kết quả" của [tasks.md](tasks.md).

## 1. Số test từng module (`.\mvnw.cmd clean test`, 0 lỗi)

| Module | Test | Ghi chú |
|---|---|---|
| discovery-server | 2 | không đổi |
| api-gateway | 530 | 1 bỏ qua (`@Disabled` có lý do từ 008); 528 ở 008; mã không đổi ở 010 |
| identity-service | 174 | không đổi |
| restaurant-service | 2424 | không đổi |
| order-service | 420 | 394 của 008 + 26 mới: `SendFailureClassifierTest` 15, `OutboxPublisherTest` 5, `KafkaDownTest` 2, `MessageErrorTest` 1, `ConcurrencyTest` 1, `ScheduleTest` 1, `StartupWithoutKafkaTest` 1 |
| event-consumer-common | 18 | `IdempotentEventProcessorTest` 14, `ConsumerErrorHandlersTest` 4 |
| payment-service | 68 | `CodPaymentRulesTest` 52, `OrderEventsConsumerTest` 6, `SchemaMigrationTest` 6, `PaymentConcurrencyTest` 2, `PaymentConflictTest` 2 |
| **Cộng** | **3636** | frontend không đổi (diff rỗng) |

Có một lần `clean test` liền mạch xanh (T060, 2026-12-09, 3636 test, 0 lỗi, 21 phút 17 giây). Trước đó, ở T054, lần đầu trượt hai test đếm token theo giây của `api-gateway` khi máy tải (010 không đổi mã gateway) và phải chạy hai lượt ghép lại.

## 2. Đột biến: sửa đúng một chỗ, test phải đỏ

Mã băm là mã blob git của nội dung đã bỏ CR: `tr -d '\r' < <tệp> | git hash-object --stdin`. Trước = sau hoàn nguyên (hoàn nguyên bằng sửa ngược, không dùng `git checkout`).

| Mã | Điều được chứng minh | Đột biến | Test đỏ | Băm trước / đột biến / sau |
|---|---|---|---|---|
| M1 | nhận trùng không xử lý hai lần | `ProcessedEventStore.tryMarkProcessed` luôn `true` | `IdempotentEventProcessorTest` 2/14 | `e6708107…` / `c0a91ce6…` / `e6708107…` |
| M2 | đánh dấu và hiệu ứng cùng giao dịch | `MANDATORY` thành `REQUIRES_NEW` | `IdempotentEventProcessorTest` 2/14 | `e6708107…` / `0cec1856…` / `e6708107…` |
| M3 | Kafka lỗi thì không mất sự kiện | `OutboxRelay` đánh `SENT` không chờ xác nhận | `OutboxPublisherKafkaDownTest` 2/2 | `cad241de…` / `ce7fef82…` / `cad241de…` |
| M4 | mất kết nối không làm `FAILED` | `SendFailureClassifier` coi mọi lỗi là lỗi thông điệp | `KafkaDownTest` 2/2 và `SendFailureClassifierTest` 6/15 | `acc7b9be…` / `a1d0d81a…` / `acc7b9be…` |
| M5 (a) | `OrderCancelled` không đổi `PAID` | `CodPaymentService.target()` cho `PAID` sang `CANCELLED` | `CodPaymentRulesTest` 2/52 | `cd21d4eb…` / `8a59108b…` / `cd21d4eb…` |
| M5 (b) | `OrderCompleted` không đổi `CANCELLED` | cho `CANCELLED` sang `PAID` | `CodPaymentRulesTest` 2/52 | `cd21d4eb…` / `ada77815…` / `cd21d4eb…` |

Cả sáu lượt đều đỏ, không ca nào sống sót (SC-008). Mã băm đầy đủ 40 ký tự nằm ở T046–T049 và M5 trong tasks.md.

## 3. Truy vết yêu cầu tới bằng chứng

| Yêu cầu | Bằng chứng |
|---|---|
| FR-001, 002 | `OutboxPublisherScheduleTest`, `OutboxPublisherTest`, smoke K3, K4 (khóa, thứ tự, JSON) |
| FR-003 | `OutboxPublisherTest`, `OutboxPublisherKafkaDownTest`, M3 |
| FR-004 | `OutboxPublisherMessageErrorTest`, `SendFailureClassifierTest`, M4 |
| FR-005 | `OutboxPublisherKafkaDownTest`, `SendFailureClassifierTest`, kiểm tay T052, M4 |
| FR-006 | `OutboxPublisherTest`, `OutboxPublisherMessageErrorTest` |
| FR-007 | `OutboxPublisherConcurrencyTest` |
| FR-008 | `OutboxPublisherStartupWithoutKafkaTest`, kiểm tay T052 (khởi động khi Kafka tắt) |
| FR-009 | `OutboxPublisherMessageErrorTest`, nhật ký order-service ở T051 |
| FR-010, 011 | `KafkaTopicConfig` (3 partition, kiểm ở T052), Kafka UI ở T051 |
| FR-020, 021, 023 | `IdempotentEventProcessorTest`, M1, M2 |
| FR-022 | `ConsumerErrorHandlersTest`, `OrderEventsConsumerTest` |
| FR-030, 031, 032 | `SchemaMigrationTest`, `CodPaymentRulesTest` (phạm vi ghi), `OrderEventsConsumerTest` |
| FR-033 đến 038 | `CodPaymentRulesTest` (bảng quy tắc), `PaymentConcurrencyTest`, `PaymentConflictTest`, M5, smoke K5 |
| FR-039 | `CodPaymentRulesTest` (phạm vi ghi: không có SQL chạm `orders`) |
| FR-040, 041 | `scripts/smoke-010.ps1` chế độ host (T051) và chế độ container (T055) |

| Tiêu chí | Bằng chứng |
|---|---|
| SC-001 | smoke K3: 6 dòng `SENT` sau 0,9 giây; `OutboxPublisherScheduleTest` |
| SC-002 | `OutboxPublisherKafkaDownTest`; T052: 5 đơn `201`, hết `PENDING` 8,7 giây sau `start kafka` |
| SC-003 | `IdempotentEventProcessorTest` (10 lần liên tiếp và đồng thời), smoke K6 |
| SC-004, 005 | smoke K5, T045 (46 bản ghi cho 46 đơn), `CodPaymentRulesTest` |
| SC-006 | `OutboxPublisherConcurrencyTest` |
| SC-007 | `ConsumerErrorHandlersTest`, `OrderEventsConsumerTest` |
| SC-008 | M1 đến M5 |
| SC-009 | 420 test order-service xanh, diff `frontend` rỗng |
| SC-010 | `CodPaymentRulesTest` (cả hai thứ tự đến), `PaymentConcurrencyTest` |
| SC-011 | `OutboxPublisherMessageErrorTest` |

## 4. Điều test không chứng minh

- Một lần đo cho mỗi con số thời gian; không phải số liệu thống kê.
- Hoạt động của nhiều bản order-service thật chỉ được thử bằng hai luồng trong một tiến trình (`ConcurrencyTest`), không bằng hai tiến trình.
- Không có công cụ phát lại dòng `FAILED` hay thông điệp ở DLT; sửa bằng SQL tay theo quickstart mục 6.
