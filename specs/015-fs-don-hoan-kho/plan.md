# Implementation Plan: tạo đơn Flash Sale từ lượt giữ, hoàn kho và đối soát

**Branch**: `015-fs-don-hoan-kho` | **Date**: 2026-12-25 | **Spec**: [spec.md](spec.md)

**Input**: Đặc tả `specs/015-fs-don-hoan-kho/spec.md`, đã clarify và được sinh viên duyệt ngày 2026-12-25.

## Summary

015 nối lượt giữ suất của 014 với đơn hàng, trả suất về kho khi đơn không thành, và đối soát khi phiên đóng.

1. **Tạo đơn (P1).** order-service nhận `FlashSaleReserved`, tra phí giao và lấy mã đơn ngoài giao dịch, kiểm lại hạn trong giao dịch, rồi ghi đơn cùng `OrderCreated` (D225 đến D228). flashsale-service nhận `order-events`, chuyển lượt giữ sang `ORDERED` rồi `COMPLETED` (D232, D233). Khách theo dõi bằng `GET /reservations/{id}` (D241).
2. **Hoàn kho (P2).** `OrderCancelled` hoặc job dự phòng đưa lượt giữ về `RELEASED`: khóa dòng món, khóa lượt giữ, đổi có điều kiện, chạy `ROLLBACK` trên Redis sau cùng (D234). Job dự phòng hỏi order-service trước khi hoàn (D236, D237).
3. **Đối soát (P3).** Sau giờ kết thúc + H + 2 phút, so Redis với cơ sở dữ liệu cho từng món, ghi kết quả, dọn khóa nếu khớp, giữ khóa và cảnh báo nếu lệch (D238, D239).

Các quyết định nằm ở [research.md](research.md), D224 đến D245.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4; không đổi.

**Primary Dependencies**: không thêm thư viện ngoài. flashsale-service dùng thêm module nội bộ `event-consumer-common`. Đã kiểm trên jar: `spring-kafka` 4.1.2, `spring-boot-kafka` 4.1.2, `lettuce-core` 7.5.2.

**Storage**: PostgreSQL 16. order-service không có migration; flashsale-service có `V2` thêm một cột ở P3, SQL đã duyệt. Redis 8, không thêm khóa. Kafka, thêm hai topic thông điệp hỏng.

**Testing**: JUnit 5, AssertJ, Testcontainers (PostgreSQL 16, Redis 8, Kafka 4.3.1), đồng hồ giả, máy chủ HTTP giả, relay TCP cho Redis và PostgreSQL, đột biến thủ công.

**Target Platform**: container Linux qua Docker Compose; chạy từ IDE Windows với `-Duser.timezone=UTC`.

**Project Type**: microservices; sửa order-service, flashsale-service, Docker Compose. payment-service và api-gateway chỉ thêm test.

**Performance Goals**: SC-006 (đơn sẵn sàng trong 10 giây), SC-007 (suất bán lại được trong thời hạn đã nêu).

**Constraints**: không bán vượt; tối đa một đơn cho một lượt giữ; hoàn kho đúng một lần; không giữ kết nối cơ sở dữ liệu khi chờ HTTP; không có dữ liệu cá nhân trong nhật ký; luồng đơn thường không đổi.

**Scale/Scope**: demo một phiên khoảng 100 suất, hai bản service.

## Constitution Check

*Kiểm trước Phase 0 và kiểm lại sau Phase 1.* Nguồn: `.specify/memory/constitution.md`.

| # | Nguyên tắc | Kết quả | Căn cứ |
|---|---|---|---|
| I | Ranh giới service và dữ liệu riêng | Đạt | mỗi service chỉ đọc và ghi database của mình; `order_id` và `flash_sale_reservation_id` là tham chiếu logic, không khóa ngoại |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | đổi trạng thái liên service đi qua outbox, Kafka và Idempotent Consumer; hai đường OpenFeign (`order-lookup`, `flash-sale-orders`) chỉ đọc |
| III | Xác thực tập trung tại Gateway | Đạt | service đọc `X-User-Id`, `X-User-Roles`; đường nội bộ bị Gateway chặn; không publish cổng |
| IV | Schema do Flyway | Đạt | không sửa `V1`; thay đổi duy nhất là `V2` mới của flashsale-service (D238) |
| V | Spec-Driven, có duyệt | Đạt | dừng sau plan; test cũ cần đổi được liệt kê bên dưới |
| VI | Hỏi, không đoán | Đạt | các điểm cần chọn đã được sinh viên duyệt (mục cuối); API thư viện đã kiểm trên jar |

**Kiểm lại sau Phase 1:** không phát sinh vi phạm, không cần Complexity Tracking.

## Project Structure

### Documentation (this feature)

```text
specs/015-fs-don-hoan-kho/
├── spec.md, checklists/requirements.md
├── plan.md                          # tệp này
├── research.md                      # D224–D245
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── order-events-delta.md        # sửa hợp đồng 008, 010
│   ├── flashsale-events-consumer.md # phía nhận của hợp đồng 014
│   ├── order-internal-api.md        # GET /internal/flash-sale-orders
│   ├── reservation-status-api.md    # GET /reservations/{id}
│   ├── redis-delta.md               # sửa hợp đồng 013, 014
│   └── config-delta.md
└── tasks.md                         # do /speckit-tasks tạo
```

### Source Code (repository root)

Tên lớp là dự kiến; `tasks.md` chốt.

```text
order-service/src/main/java/vn/giaodoan/order/
├── flashsale/                                  # MỚI
│   ├── FlashSaleEventListener.java             # P1: nhận bản ghi, làm sạch lỗi
│   ├── FlashSaleReservedEvent.java             # P1: đọc và kiểm trường
│   ├── FlashSaleOrderService.java              # P1: trình tự D225, chạy lại khi trùng
│   ├── FlashSaleOrderWriter.java               # P1: phần trong giao dịch, giới hạn thời gian
│   ├── FlashSaleDependencyUnavailableException.java, FlashSaleEventFailedException.java   # P1: lỗi đã làm sạch
│   └── FlashSaleOrderLookupController.java, FlashSaleOrderLookupReader.java   # P2: đường nội bộ
├── config/FlashSaleOrderProperties.java        # P1
├── config/FlashSaleEventConsumerConfig.java    # P1: factory riêng, topic
├── config/KafkaProducerConfig.java             # P1: ProducerListener
├── order/Order.java, OrderItem.java            # P1: ánh xạ hai cột, hàm tạo Flash Sale
└── outbox/OrderEventWriter.java                # P1: reservationId

flashsale-service/
├── pom.xml, Dockerfile                         # P1
└── src/main/java/vn/giaodoan/flashsale/
    ├── orderevent/                             # MỚI
    │   ├── OrderEventListener.java, OrderEventHandler.java    # P1; P2 thêm OrderCancelled
    │   ├── OrderEventFailedException.java      # P1: lỗi khác đã làm sạch
    │   └── ReservationTransitions.java         # P1: cập nhật có điều kiện
    ├── reservation/ReservationStatusReader.java               # P1; ReservationController thêm GET
    ├── release/                                # MỚI, P2
    │   ├── ReservationReleaser.java, DependencyFailureClassifier.java, DependencyUnavailableException.java
    │   ├── ReservationSweepService.java, ReservationSweepScheduler.java
    │   └── OrderLookupClient.java, OrderLookup.java, OrderAnswer.java   # OpenFeign
    ├── reconcile/                              # MỚI, P3
    │   ├── ReconciliationService.java, ReconciliationRepository.java
    │   └── ReconciliationScheduler.java
    └── config/
        ├── OrderEventConsumerConfig.java       # P1: bộ xử lý lỗi, topic
        ├── OrderEventRetryProperties.java, ReservationSweepProperties.java   # P2
        └── properties của đối soát             # P3

database/flashsale-service/V2__session_reconciled_at.sql       # P3, sau khi duyệt
docker-compose.yml, scripts/smoke-015.ps1
```

**Structure Decision**: mỗi việc một gói, để P3 nằm trọn trong gói `reconcile` và `V2`. Không thêm module Maven.

## Test cũ cần đổi khẳng định (FR-407)

Chỉ có **hai**, cùng ở `flashsale-service/src/test/java/vn/giaodoan/flashsale/SchemaMigrationTest.java`, và chỉ đổi ở **P3**. Nếu cắt P3 hoặc không duyệt `V2` thì không test nào phải đổi.

| Test | Trước | Sau |
|---|---|---|
| `flywayAppliedExactlyV1Successfully` | lịch sử Flyway có đúng 1 dòng, phiên bản `1`, thành công | đổi tên `flywayAppliedV1AndV2Successfully`; đúng 2 dòng, phiên bản `1` rồi `2`, đều thành công |
| `theMigrationDirectoryHasOnlyV1` | thư mục có đúng `V1__init_schema.sql` | đổi tên `theMigrationDirectoryHasV1AndV2`; có đúng `V1__init_schema.sql` và `V2__session_reconciled_at.sql` |

Chú thích Javadoc đầu lớp ("ĐÚNG V1") sửa chữ theo.

**Không đổi khẳng định, chỉ thêm ca hoặc cấu hình:** `application-test.yml` của flashsale-service (tắt bộ nghe và hai job). Công cụ test của flashsale-service có thêm hàm, hàm cũ giữ nguyên: `FlashSaleIntegrationTest` đúng một hàm `protected` trả địa chỉ PostgreSQL, `TcpRelay` hai hàm chặn và mở lại, `KafkaTestSupport` một hàm tạo container riêng. `PaymentEventConsumerWiringTest`, `PaymentEventConsumerKafkaTest`, `ErrorEnvelopeTest`, `ReservationPathVariantsTest`, `BuildWiringTest` giữ nguyên. Nếu implement gặp khẳng định khác bị đỏ thì **dừng và hỏi**.

## Đột biến

Mỗi dòng phải làm đỏ ít nhất một test đã nêu. Cột "SC-010" đánh dấu bảy điểm bắt buộc. **[SV]** là sinh viên tự chạy.

| Mã | Thay đổi cố ý | Test dự kiến đỏ | SC-010 | Phase |
|---|---|---|---|---|
| O1 **[SV]** | ghi mã giữ chỗ ngẫu nhiên thay cho `reservationId` | `FlashSaleOrderDuplicateTest` (hai đơn) | hai đơn cho một lượt giữ | P1 |
| O2 | bỏ xử lý trùng `uq_orders_reservation` | `FlashSaleOrderDuplicateTest` (ca đua: service ném ngoại lệ thay vì bỏ qua) | | P1 |
| O3 | bỏ kiểm hạn trong giao dịch | `FlashSaleOrderDeadlineTest` (hạn trôi qua khi tra phí) | đơn cho lượt quá hạn | P1 |
| O4 | `expiredAt` dùng `<` thay cho `<=` (một hàm dùng cho cả hai lần kiểm) | `FlashSaleOrderDeadlineTest` (đúng ranh giới) | đơn cho lượt quá hạn | P1 |
| O5 | bỏ kiểm ngân sách W | `FlashSaleOrderTimeBudgetTest` | | P1 |
| O6 | phụ thuộc tạm thời cũng chỉ thử 3 lần | `FlashSaleOrderRetryTest` | | P1 |
| K1 | khai báo bộ xử lý lỗi mới thành bean | `PaymentEventsErrorHandlingTest` | | P1 |
| E1 | thêm `reservationId: null` cho đơn thường | `OrderEventReservationIdTest` | | P1 |
| H1 **[SV]** | gọi `ROLLBACK` và giảm `sold_quantity` cả khi không đổi được trạng thái | `ReservationReleaseTest`, `ReleaseRaceTest` | hoàn kho hai lần | P2 |
| H2 | hoàn 1 suất thay cho `quantity` | `ReservationReleaseTest` | hoàn sai số lượng | P2 |
| H3 | nuốt lỗi Redis rồi commit | `ReleaseRedisDownTest` | | P2 |
| H4 | khóa lượt giữ trước dòng món | `ReservationReleaseTest` (ca thứ tự khóa) | | P2 |
| H5 | bỏ điều kiện mã đơn trong câu cập nhật khi hoàn kho | `ReservationReleaseTest` (ca mã đơn khác) | | P2 |
| H6 | mất kết nối cơ sở dữ liệu cũng chỉ thử 3 lần | `ReleaseDatabaseDownTest` | | P2 |
| J1 | hoàn kho cả khi `found = true` | `ReservationSweepTest` | job hoàn nhầm lượt đã có đơn | P2 |
| J2 **[SV]** | lỗi khi hỏi được coi là không có đơn | `SweepOrderServiceDownTest` | "không hỏi được" thành "không có đơn" | P2 |
| J3 | mã vắng mặt được coi là không có đơn | `SweepOrderServiceDownTest` | như J2 | P2 |
| J4 | bỏ ân hạn | `ReservationSweepTest` | | P2 |
| D1 **[SV]** | ghi `redis_remaining` = tổng − chưa hoàn thay cho số đọc từ Redis | `ReconciliationTest` (lệch k suất) | đối soát không phát hiện lệch | P3 |
| D2 | đếm số lượt giữ thay cho tổng `quantity` | `ReconciliationTest` | như D1 | P3 |
| D3 | dọn khóa cả khi phiên lệch | `ReconciliationTest` | | P3 |
| D4 | không khóa dòng món khi đối soát | `ReconcileVersusReleaseRaceTest` | | P3 |
| D5 | đánh dấu phiên khớp trước khi dọn khóa | `ReconciliationRestartTest` | | P3 |

## Các Phase

Mỗi Phase dừng để sinh viên commit. P1 và P2 không biết gì về P3.

### P1: Đơn Flash Sale (US1)

- **order-service:** tắt in nội dung khi gửi lỗi (làm trước tiên), ánh xạ cột, `reservationId`, bên nhận với factory riêng, trình tự tạo đơn, giới hạn thời gian, phân loại lỗi.
- **flashsale-service:** thêm module dùng chung, bên nhận `order-events` cho `OrderCreated` và `OrderCompleted`, `GET /reservations/{id}`.
- **Test thêm ở payment-service:** sự kiện đơn Flash Sale đi đúng nhánh VNPay.
- **Xong khi:** 18 kịch bản US1 xanh; SC-001, SC-002, SC-009 đạt; `payment-events` được chứng minh không đổi.

> **Không dùng riêng bản P1 với dữ liệu cần giữ.** Ở P1, `OrderCancelled` của đơn Flash Sale được đọc qua mà chưa hoàn kho. Đơn hủy trong giai đoạn này sẽ không được P2 hoàn kho lại. Dựng image để dùng thật từ P2 trở đi.

### P2: Hoàn kho (US2)

- **order-service:** đường đọc nội bộ.
- **flashsale-service:** `ReservationReleaser`, nhánh `OrderCancelled`, thử lại theo loại lỗi, client OpenFeign, job dự phòng, pool bộ lập lịch 5 luồng.
- **Test thêm ở api-gateway:** đường nội bộ mới bị chặn.
- **Xong khi:** 17 kịch bản US2 xanh; SC-003, SC-004, SC-005, SC-014 đạt; có smoke (bước 1 đến 8) và tài liệu kết quả, nên có thể dừng hẳn ở đây.

### P3: Đối soát (US3)

- `V2`, job đối soát, dọn khóa, hai khẳng định cũ, bước 9 của smoke, cập nhật tài liệu.
- **Xong khi:** 12 kịch bản US3 xanh; SC-008 đạt; test cả repo xanh.
- **Nếu cắt:** không tạo `V2`, không có gói `reconcile`. Khóa Redis tự hết hạn sau 1 ngày như hiện nay, P1 và P2 không phải sửa gì.

## Ước lượng số task

| Phase | Mã và test | Đột biến | Cổng, smoke, tài liệu | Cộng |
|---|---|---|---|---|
| P1 | 26 | 8 | 2 | 36 |
| P2 | 22 | 8 | 5 | 35 |
| P3 | 14 | 5 | 5 | 24 |
| **Cộng** | **62** | **21** | **12** | **95** |

Vượt mốc 80. Sau `/speckit-tasks` lượt 1, số thật là P1 42 và P2 41 task (gồm hai đột biến và các test thêm khi duyệt plan). **Đã duyệt: tách tasks thành hai lượt, giữ nguyên một spec và một plan:**

- Lượt 1: `/speckit-tasks` cho P1 và P2, 83 task. Kết thúc là một tính năng dùng được, có smoke và tài liệu.
- Lượt 2: sau khi commit P2, `/speckit-tasks` cho P3, khoảng 24 task, hoặc cắt P3.

Phương án khác: tách P3 thành spec riêng. Cách này tốn thêm một vòng specify và clarify cho phần đã clarify xong, nên không đề xuất.

## Rủi ro và hạn chế

| Mã | Rủi ro | Xử lý |
|---|---|---|
| D226 | `COMMIT` treo hơn 15 giây, hoặc đồng hồ lệch hơn 15 giây | không chặn tuyệt đối được; có cảnh báo khi xảy ra |
| D244 | PostgreSQL của flashsale-service ngừng lúc nhận sự kiện | đã xử lý: thử lại mỗi 3 giây, không giới hạn. Còn lại: partition phải chờ tới khi cơ sở dữ liệu trở lại (A12) |
| D235 | Redis chậm làm đường mua chờ | có giới hạn khoảng 1 giây mỗi lượt; có test |
| D239 | món mất hết khóa và chưa có lượt giữ nào | không phân biệt được với món chưa nạp |
| A10, A11, A12 | xem spec | đã chấp nhận ở clarify |
| D243 | test nặng chập chờn khi máy tải cao | nhãn riêng, chạy từng module |

## Sinh viên đã duyệt (2026-12-25)

1. SQL `V2` ở D238, nguyên văn; tệp chỉ được tạo ở P3.
2. Hai khẳng định cũ ở `SchemaMigrationTest`; chỉ đổi ở P3.
3. D244: mất kết nối cơ sở dữ liệu ở bên nhận của flashsale-service là lỗi tạm thời.
4. D226: không thêm khóa advisory.
5. D239: quy tắc cho khóa đã mất, món chưa nạp, phiên không có món.
6. Tách tasks thành hai lượt: P1 và P2 trước, P3 sau khi commit P2.
7. Câu chữ FR-203.
8. Đột biến O1, H1, J2, D1 do sinh viên tự chạy.
