# Tính năng 015: giải thích kiểm thử (P1, P2)

Số liệu của lần chạy (số test, thời gian, mã băm đột biến) nằm ở [tinh-nang-015-ket-qua.md](tinh-nang-015-ket-qua.md) và ở dòng "Kết quả" trong [tasks.md](tasks.md). Phần đối soát (P3) chưa làm nên chưa có trong tài liệu này.

## 1. Cách kiểm

| Cần kiểm | Cách làm |
|---|---|
| Cơ sở dữ liệu, Redis, Kafka | Testcontainers chạy bản thật (`postgres:16`, `redis:8`, `apache/kafka`), không dùng bản giả trong bộ nhớ |
| service khác (restaurant-service, order-service) | máy chủ HTTP giả của JDK (`FakeRestaurantServer`, `FakeOrderServer`): chọn được phản hồi, lỗi, độ trễ, tắt hẳn, và chạy mã ngay trước khi trả lời |
| thời gian | đồng hồ đổi được (`MutableClock`); job được gọi trực tiếp bằng `runOnce(now)`, bộ lập lịch tắt trong profile test |
| Redis ngừng | tạm dừng container (giữ nguyên cổng); Redis chậm dùng `CLIENT PAUSE` |
| cơ sở dữ liệu ngừng | `TcpRelay` đứng giữa service và PostgreSQL, chặn rồi mở lại |
| cơ sở dữ liệu lỗi ở một dòng | trigger chỉ có trong test, ném đúng SQLState cần kiểm |
| commit lỗi | constraint trigger hoãn: mọi câu lệnh thành công, `COMMIT` mới lỗi |
| đua nhau | nhiều luồng cùng xuất phát, mỗi kịch bản lặp ít nhất 20 lần, không chạy lại khi đỏ |
| khóa chết | tìm trong nhật ký (job nuốt lỗi của từng lượt) và đọc bộ đếm `pg_stat_database.deadlocks` |
| không lộ dữ liệu | đặt chuỗi đánh dấu vào thông tin nhận hàng, sự kiện, phản hồi lỗi và lỗi PostgreSQL, rồi quét nhật ký và header của topic thông điệp hỏng |

Hai quy ước khi đọc test hoàn kho:

- Món trong test luôn có sẵn suất do **khách khác** giữ. Nhờ vậy hoàn sai không chạm ràng buộc `ck_flash_sale_items_no_oversell`, và test đỏ vì khẳng định số liệu chứ không đỏ vì lỗi SQL.
- Số liệu (`sold_quantity`, `fs:stock`, `fs:buyers`) được khẳng định **trước** giá trị trả về.

## 2. US1: tạo đơn từ lượt giữ (order-service)

| Yêu cầu | Test | Đột biến |
|---|---|---|
| FR-101, FR-102: đúng một đơn cho một lượt giữ, chống trùng hai lớp | `FlashSaleOrderDuplicateTest`, `FlashSaleOrderConcurrencyTest` | O1, O2 |
| FR-103: quá hạn thì không tạo | `FlashSaleOrderDeadlineTest`, `FlashSaleReservedEventTest` | O3, O4 |
| FR-104 đến FR-108: nội dung đơn, phí giao, mã đơn | `FlashSaleOrderCreateTest`, `FlashSaleOrderViewsTest` | |
| FR-109: thanh toán như đơn thường | `FlashSaleOrderPaymentFlowTest` | |
| FR-111: thử lại và topic thông điệp hỏng | `FlashSaleOrderRetryTest`, `FlashSaleEventConsumerKafkaTest`, `FlashSaleEventConsumerStartupTest` | O6, K1 |
| D226: ngân sách ghi | `FlashSaleOrderTimeBudgetTest`, `FlashSaleOrderPropertiesTest` | O5 |
| FR-112: đường nội bộ không ra ngoài | `FlashSaleOrderLookupApiTest`, `InternalPathsDeniedTest`, `InternalPathVariantsTest` (api-gateway) | |
| FR-404: đơn thường không đổi | `OrderEventReservationIdTest` | E1 |
| FR-403, SC-012: nhật ký | `FlashSaleOrderLogLeakTest`, `FlashSaleEventListenerLoggingTest` | |

## 3. US2: theo dõi và hoàn kho (flashsale-service)

| Yêu cầu | Test | Đột biến |
|---|---|---|
| FR-121 đến FR-123: chuyển trạng thái theo sự kiện đơn | `OrderEventHandlerTest`, `NormalOrderEventsTest`, `OrderEventConsumerKafkaTest` | |
| FR-124, FR-125: khách theo dõi lượt giữ | `ReservationStatusApiTest`, `ReservationPathVariantsTest` | |
| FR-201, FR-202: hoàn đúng lượt, đúng số lượng | `ReservationReleaseTest`, `OrderCancelledHandlerTest` | H2, H5 |
| FR-203: thứ tự khóa | `ReservationReleaseTest.theItemRowIsLockedBeforeTheReservation` | H4 |
| FR-205: hoàn đúng một lần | `ReservationReleaseTest`, `ReleaseCommitFailureTest`, `ReleaseRaceTest` | H1 |
| FR-206: job hoàn lượt quá hạn không có đơn, không biết chắc thì không đổi | `ReservationSweepTest`, `SweepOrderServiceDownTest`, `OrderLookupTest` | J1, J2, J3, J4 |
| FR-207, FR-208: sự kiện và job đua nhau | `ReleaseRaceTest`, `ReservationSweepTest` (hủy giữa lúc hỏi và lúc ghi) | |
| FR-209: Redis, cơ sở dữ liệu không dùng được | `ReleaseRedisDownTest`, `ReleaseDatabaseDownTest`, `OrderEventDisconnectTest`, `OrderEventErrorPolicyTest`, `DependencyFailureClassifierTest` | H3, H6 |
| FR-210: mua trong lúc hoàn | `ReleaseVersusPurchaseRaceTest` | |
| SC-004, SC-005: bất biến sau nhiều vòng bán lại | `ResellInvariantTest` | |
| D226, SC-007: các khoảng thời gian ăn khớp | `TimingBudgetTest` | |
| D240, FR-406: job treo không làm phiên mở trễ | `SchedulingPoolTest`, `SweepDoesNotDelayLifecycleTest` | |
| FR-403, SC-012: nhật ký | `OrderEventLogLeakTest`, `OrderEventListenerLoggingTest` | |

J2 là đột biến sinh viên tự chạy (2026-12-27): đỏ 7/13 ở `SweepOrderServiceDownTest`, thêm 1 lỗi hạ tầng không tính (`aRunThatCannotReachOrderServiceStopsAfterItsFirstPage`, ca này chưa được J2 chứng minh); trả lại thì 13/13 xanh.

Smoke `scripts/smoke-015.ps1` (sinh viên chạy, 2026-12-27) đạt 30/30: đo SC-006, SC-011 và SC-007 ở đường đơn hủy. Đường job dự phòng không nằm trong smoke. Số đo ở mục 5 của [tinh-nang-015-ket-qua.md](tinh-nang-015-ket-qua.md).

## 4. Chạy nhóm test nặng

Cần Docker đang chạy. Chạy **từng module một**, không song song: mỗi lần chạy dựng container riêng và máy ít RAM.

Test đua nhau mang nhãn `concurrency`, test dùng Kafka mang nhãn `kafka`. Cả hai chạy cùng bộ test mặc định. Chạy riêng một nhóm:

```bash
./mvnw -pl flashsale-service -am test -Dgroups=concurrency -Dsurefire.failIfNoSpecifiedTests=false
./mvnw -pl order-service -am test -Dgroups=kafka -Dsurefire.failIfNoSpecifiedTests=false
```

Chạy riêng một lớp:

```bash
./mvnw -pl flashsale-service -am test -Dtest=ReleaseRaceTest -Dsurefire.failIfNoSpecifiedTests=false
```

Một test đua nhau đỏ **một lần** là phát hiện thật: đọc nhật ký của lần đó, không chạy lại cho xanh.

## 5. Lưu ý về giờ ghim cứng trong test

Khóa Redis của phiên hết hạn ở giờ tuyệt đối (giờ kết thúc cộng một ngày, theo đồng hồ của máy Redis, không theo `MutableClock`). Test nào đặt đồng hồ ở một giờ đã qua rồi nạp suất vào Redis sẽ hỏng, hoặc khẳng định về Redis thành rỗng. Quy ước: ghim đồng hồ ở 2030 (như 013, 014), hoặc lấy giờ thật lúc chạy (test của job và của đua nhau).
