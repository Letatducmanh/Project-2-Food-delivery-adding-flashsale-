# Tính năng 015: giải thích kiểm thử (P1, P2, P3)

Số liệu của lần chạy (số test, thời gian, mã băm đột biến) nằm ở [tinh-nang-015-ket-qua.md](tinh-nang-015-ket-qua.md) và ở dòng "Kết quả" trong [tasks.md](tasks.md). Phần đối soát (P3) ở mục 6.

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

## 6. US3: đối soát và dọn Redis khi đóng phiên

Test ở gói `reconcile` của flashsale-service. Giờ ghim ở 2030; các phiên đã kết thúc được xếp theo ô cách nhau một giờ để không chồng khung giờ. Job được gọi trực tiếp bằng `runOnce(now)`.

| Yêu cầu | Test | Đột biến |
|---|---|---|
| FR-301: chỉ đối soát phiên đủ điều kiện | `ReconciliationConditionsTest` | |
| FR-302: mỗi món một dòng, đúng ba con số | `ReconciliationTest` | D1, D2 |
| FR-303: lệch thì cảnh báo, không sửa số liệu | `ReconciliationTest.aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay` | D1 |
| FR-304: khớp thì dọn khóa, lệch thì giữ | `ReconciliationTest`, `ReconciliationSpecialCasesTest`, `EndedSessionKeysTest` | D3 |
| FR-305: đúng một lần, chịu chạy lặp, dừng giữa chừng, hai bản | `ReconciliationRestartTest`, `ReconciliationTest.asSecondRunAddsNothing` | D5 |
| FR-306: không lệch giả khi hoàn kho đang chạy | `ReconcileVersusReleaseRaceTest` | D4 |
| FR-307: không đọc được khác khóa không tồn tại | `ReconciliationFailureTest`, `ReconciliationSpecialCasesTest` | |
| FR-308: hủy muộn không sửa dòng, không tạo lại khóa | `ReconciliationConditionsTest.aCancellationAfterTheReconciliationChangesNeitherTheLineNorTheKeys` | |
| FR-403: nhật ký không có thông điệp ngoại lệ hay giá trị khóa | `ReconciliationFailureTest.theLogsCarryNeitherExceptionMessagesNorKeyValues` | |
| FR-406: job đối soát bị chặn không làm phiên mở trễ | `SchedulingPoolTest`, `ReconcileDoesNotDelayLifecycleTest` | |
| D238: `V2` chạy trên database đã có dữ liệu | `ReconciliationMigrationTest`, `SchemaMigrationTest` | |
| D239, D242: khoảng đệm đủ dài, cấu hình sai thì không khởi động | `ReconciliationPropertiesTest`, `TimingBudgetTest.theReconciliationBufferLetsUnpaidStockComeBackFirst` | |
| SC-008 | `ReconciliationTest` (lệch 0; lệch `+2` và `−2`; dọn khóa), `ReconciliationRestartTest` (mỗi món một dòng); smoke T113 (chỉ trường hợp khớp) | D1 đến D5 |

### 6.1 12 kịch bản US3

| US3 | Test |
|---|---|
| 1, 2 | `ReconciliationTest.aMatchingSessionGetsOneLinePerItemAndLosesItsKeys` |
| 3 | `ReconciliationTest.aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay` |
| 4 | `ReconciliationConditionsTest`: `aSessionWithAReservationStillPendingOrUnexpiredWaits`, `theCutoffIsInclusive`, `onlyEndedSessionsAreReconciled`, `manyBlockedSessionsDoNotStarveTheOneBehindThem` |
| 5 | `ReconciliationTest.aMatchingSessionGetsOneLinePerItemAndLosesItsKeys` (khóa của phiên khác còn nguyên) |
| 6 | `ReconciliationTest.asSecondRunAddsNothing`; `ReconciliationRestartTest`: `theSecondInstanceSkipsASessionTheFirstOneIsWorkingOn`, `twoInstancesRunningTogetherWriteOneLinePerItem` |
| 7 | `ReconciliationRestartTest.aFailedCleanUpIsFinishedLaterWithoutReconcilingAgain`; `ReconciliationSpecialCasesTest.aSessionThatHasItsLinesButWasNotCleanedIsCleanedWithoutReadingAgain` |
| 8 | `ReconciliationFailureTest.nothingIsWrittenWhileRedisCannotBeRead` |
| 9 | `ReconcileVersusReleaseRaceTest` (3 ca) |
| 10 | `ReconciliationSpecialCasesTest` (mục 6.2), `ReconciliationMigrationTest` |
| 11 | `ReconciliationConditionsTest.aReservationCancelledBeforeTheMarkIsNotCountedAsHeld` |
| 12 | `ReconciliationConditionsTest.aCancellationAfterTheReconciliationChangesNeitherTheLineNorTheKeys` |

### 6.2 Bảy ca của D239

Bảng của D239 có sáu dòng; dòng "mất `fs:stock`" được tách thành hai ca theo hai điều kiện của nó.

| Ca | Test trong `ReconciliationSpecialCasesTest` |
|---|---|
| Mất `fs:stock`, món đã từng có lượt giữ | `aSoldItemThatLostItsKeysGetsNoLineAndTheRestOfTheKeysStay` |
| Mất `fs:stock`, `fs:item` còn | `anItemThatStillHasItsHashButNoStockIsTreatedAsLost` |
| Mất cả hai, chưa từng có lượt giữ | `anItemThatWasNeverLoadedDoesNotStopTheCleanUp` |
| `fs:stock` không phải số nguyên | `aStockThatIsNotAWholeNumberIsTreatedAsLost` |
| Phiên không có món | `aSessionWithoutItemsLosesItsKeyAndIsMarked` |
| Phiên khớp chưa dọn xong | `aSessionThatHasItsLinesButWasNotCleanedIsCleanedWithoutReadingAgain` |
| Phiên đã đánh dấu (gồm phiên `ENDED` trước `V2`) | `aSessionAlreadyMarkedIsLeftAlone`; việc `V2` đánh dấu do `ReconciliationMigrationTest` kiểm |

### 6.3 Test đua hoàn kho được làm cho tất định

Hoàn kho giữ khóa dòng món từ trước khi đổi cơ sở dữ liệu tới khi Redis đã cộng xong. Lớp bọc `ScriptSpyRedisTemplate` (chỉ có trong mã test) cho dừng hoàn kho ở hai điểm, rồi chạy đối soát ở luồng khác:

- **Sau** khi `ROLLBACK` trả về, trước `COMMIT`: Redis đã cộng, cơ sở dữ liệu chưa commit. Nếu đối soát không khóa dòng món, nó đọc số cũ của cơ sở dữ liệu và số mới của Redis, ra lệch `−2`.
- **Trước** khi `ROLLBACK` được gửi: cả hai bên còn là số cũ nên lệch vẫn là 0; test khẳng định **chưa có dòng nào** trong lúc hoàn kho còn dở. Nếu không khóa, dòng được ghi ngay.

Lượt giữ dùng trong test là `ORDERED` đã quá hạn, hoàn bằng sự kiện `OrderCancelled` thật; lượt `RESERVED` sẽ bị điều kiện chờ chặn trước nên test sẽ rỗng. Ca thứ ba chạy 20 lượt đua thật, không móc.

### 6.4 Test chưa từng thấy đỏ

| Test | Bằng chứng thay thế |
|---|---|
| `EndedSessionKeysTest` | hành vi có sẵn (`LifecycleService` chỉ đụng khóa của phiên `SCHEDULED` và `CANCELLED`); khẳng định cuối cho thấy lượt quét có làm việc (đã nạp phiên mới) |
| `ReconciliationPropertiesTest` (3 ca) | chỉ đỏ ở mức không biên dịch được (chưa có lớp); khẳng định so với số cụ thể (30 giây, 2 phút, 10, ranh giới 69 và 70 giây) |

Các test còn lại của P3 đã đỏ vì khẳng định trên khung rỗng trước khi viết mã.

### 6.5 Sinh viên chạy tay (2026-12-27)

- **D1:** `ReconciliationTest` 4 test, 1 trượt do khẳng định, 0 lỗi: `aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay` (mong dòng 10, 4, 4, lệch 2; được 10, 6, 4, lệch 0). Mã băm: trước `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, lúc đột biến `767aaa9c5b5746556bd897581b3707a0638a595f`, sau `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`; chạy lại 4/4 xanh.
- **Smoke `scripts/smoke-015.ps1`:** 39/39 đạt. Bước đối soát ra đúng một dòng `5|3|2|0` và dọn bốn khóa của phiên; hủy đơn đã trả tiền sau đó không đổi dòng, không tạo lại khóa. Chỉ đo trường hợp khớp; trường hợp lệch chỉ có test tự động. Số đo ở mục 5 của [tinh-nang-015-ket-qua.md](tinh-nang-015-ket-qua.md).
