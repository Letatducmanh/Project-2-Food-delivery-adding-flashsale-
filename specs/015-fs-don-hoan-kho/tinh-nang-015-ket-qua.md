# Tính năng 015-fs-don-hoan-kho: kết quả (P1, P2, P3)

Ngày ghi: 2026-12-26, cập nhật 2026-12-27 (J2, smoke P2, P3, D1, smoke P3). Giải thích cách kiểm: [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md). Chi tiết từng task: [tasks.md](tasks.md).

## 0. Trạng thái

| Phần | Trạng thái |
|---|---|
| P1: order-service tạo đơn Flash Sale từ lượt giữ; flashsale-service gắn đơn vào lượt giữ và cho khách theo dõi | xong, đã commit |
| P2: hoàn kho khi đơn bị hủy, job dự phòng cho lượt quá hạn không có đơn | xong, đã commit (P2a `33d16ce`, P2b `41b0429`); cổng T083 đạt ngày 2026-12-26 |
| P3: đối soát tồn kho khi đóng phiên (FR-301 đến FR-308, SC-008) | cài đặt, test, đột biến D1 đến D5 xong; cổng T114 đạt ngày 2026-12-27, đã commit `a6f7ae1` |
| Đột biến D1 (T103, sinh viên tự chạy) | đỏ rồi xanh lại, 2026-12-27 |
| Smoke có đối soát (T113, sinh viên tự chạy) | 39/39 đạt ở lần chạy đầu của P3, 2026-12-27 |
| Đột biến J2 (T075, sinh viên tự chạy) | đỏ rồi xanh lại, 2026-12-27 |
| Smoke `scripts/smoke-015.ps1` (T081, sinh viên tự chạy) | 30/30 đạt ở lần chạy thứ hai, 2026-12-27 |

Dừng hẳn ở P2 vẫn dùng được: suất được trả lại khi đơn hủy hoặc không tạo được, và không bán vượt. Phần thiếu khi dừng ở đây là không có dòng đối soát, khóa Redis của phiên tự hết hạn một ngày sau giờ kết thúc, và suất kẹt của 014 không được phát hiện.

## 1. Số test (cổng T083)

`clean test` lần lượt từng module, không chạy song song, ngày 2026-12-26.

| Module | Test | Trượt | Lỗi | Bỏ qua | Thời gian | Lần chạy |
|---|---|---|---|---|---|---|
| `flashsale-service` | 896 | 0 | 0 | 0 | 15:41 | chạy lại sau khi sửa |
| `order-service` | 773 | 0 | 0 | 0 | 11:03 | lần đầu, giữ kết quả |
| `payment-service` | 626 | 0 | 0 | 3 (`VnpaySandboxManualTest`) | 06:31 | lần đầu, giữ kết quả |
| `api-gateway` | 682 | 0 | 0 | 1 (`InternalPathVariantsTest`) | 04:00 | lần đầu, giữ kết quả |
| `discovery-server` | 2 | 0 | 0 | 0 | 00:35 | lần đầu, giữ kết quả |
| `identity-service` | 174 | 0 | 0 | 0 | 01:36 | lần đầu, giữ kết quả |
| `restaurant-service` | 2424 | 0 | 0 | 0 | 09:36 | lần đầu, giữ kết quả |

`event-consumer-common` 18/18 xanh ở mỗi module phụ thuộc nó. Thời gian là `Total time` của Maven. Sáu module ngoài `flashsale-service` không đổi mã sau lần chạy đầu nên không chạy lại.

Lần chạy đầu của `flashsale-service` (893 test, 14:27) có 1 trượt: `NormalOrderEventsTest.theFiveEventsOfANormalOrderOnlyAddTheProcessedMark`, do đồng hồ ghim cứng của test (xem mục 7).

### 1.1 Cổng P3 (T114)

`./mvnw -pl flashsale-service -am clean test`, ngày 2026-12-27: **đạt** ở lần chạy thứ hai.

| Module | Test | Trượt | Lỗi | Bỏ qua | Thời gian |
|---|---|---|---|---|---|
| `event-consumer-common` | 18 | 0 | 0 | 0 | 00:31 |
| `flashsale-service` | 930 | 0 | 0 | 0 | 09:04 |

`Total time` của Maven: 09:36. Lần chạy đầu có 1 trượt (xem mục 7). Module khác không đổi mã, giữ kết quả cũ.

## 2. Đột biến

Mã băm ghi theo thứ tự: trước, lúc đột biến, sau. Mã băm sau bằng mã băm trước ở mọi đột biến đã chạy, và test liên quan xanh lại.

### 2.1 US1 (order-service)

| Mã | Đột biến | Đỏ | Mã băm |
|---|---|---|---|
| O1 (sinh viên chạy) | ghi mã giữ chỗ ngẫu nhiên | 4/7 `FlashSaleOrderDuplicateTest` | `1518af85…`, `9b1e38c3…`, `1518af85…` |
| O2 | bỏ nhánh chạy lại khi trùng mã giữ chỗ | 1/7 | `0b95fd7b…`, `43dcf9a7…`, `0b95fd7b…` |
| O3 | bỏ kiểm hạn trong giao dịch | 1/4 `FlashSaleOrderDeadlineTest` | `1518af85…`, `30d3b82c…`, `1518af85…` |
| O4 | `expiredAt` dùng `<` thay `<=` | 1/4 | `251e112f…`, `db8fb1c4…`, `251e112f…` |
| O5 | bỏ kiểm ngân sách ghi | 3/4 `FlashSaleOrderTimeBudgetTest` | `1518af85…`, `54f03abc…`, `1518af85…` |
| O6 | phụ thuộc tạm thời chỉ thử 3 lần | 4/12 | `a4f803f6…`, `c5e7514d…`, `a4f803f6…` |
| K1 | thêm `@Bean` cho bộ xử lý lỗi thứ hai | 2/2 | `a4f803f6…`, `15ec6271…`, `a4f803f6…` |
| E1 | đơn thường cũng có `reservationId` | 1/2 `OrderEventReservationIdTest` | `da49156b…`, `46883a69…`, `da49156b…` |

Mã băm đầy đủ ở dòng "Kết quả" dưới T023 đến T030. Các đột biến này chạy ở P1a, thời điểm trình soạn thảo còn tự biên dịch vào `target/`, và không được chạy lại (xem mục 7).

### 2.2 US2 (flashsale-service)

| Mã | Đột biến | Đỏ | Mã băm trước, lúc đột biến, sau |
|---|---|---|---|
| H1 (sinh viên chạy) | đi tiếp khi không đổi được trạng thái | 2/11 `ReservationReleaseTest` | `68f1c659c7d5fa49026bc6418c8afd12b3726256`, `b70efef8bafd4da1ac4fc719fbec5ae454cbee0f`, `68f1c659c7d5fa49026bc6418c8afd12b3726256` |
| H1 kiểm lại | như trên, bản mới | 2/11 | `8c6d56603e1c7e104e45e90ff781e68509684a43`, `71d2d718c7e6379f77cf1ddeaa47de3d8ca3489c`, `8c6d5660…` |
| H2 kiểm lại | hoàn 1 suất thay `quantity` | 6/11 | `8c6d5660…`, `205a0cd44df932e9190714bb3058803271096918`, `8c6d5660…` |
| H3 kiểm lại | nuốt lỗi Redis rồi commit | 1/1 `ReleaseRedisDownTest` | `8c6d5660…`, `a1106ba3c23e1f8d3e29e0f3cb5d146c7a09ceb1`, `8c6d5660…` |
| H4 kiểm lại | khóa lượt giữ trước dòng món | 1/11, ca thứ tự khóa | `8c6d5660…`, `080c44bc0c645ad55d5428741e66db0805e843e6`, `8c6d5660…` |
| H5 kiểm lại | bỏ điều kiện mã đơn | 1/11, ca mã đơn khác | `8c6d5660…`, `340db229e638ee2a5453c98b9c34fa943c4b0b80`, `8c6d5660…` |
| H6 | mất kết nối cơ sở dữ liệu coi là lỗi khác | 1/1 `ReleaseDatabaseDownTest` | `69475215b4c275ea665c265b4f091bc6fe35bcfc`, `c00413fd5d359fdda17229371f56802ac90a12a3`, `69475215…` |
| J1 | lượt có đơn coi như không có đơn | 7/25 `ReservationSweepTest` | `8f51cb8d767e8d1832385944923e1109634e435d`, `6aec50bf24c0c2925ab71d52e043c70bd26c5daf`, `8f51cb8d…` |
| J2 (sinh viên chạy) | lỗi khi hỏi thành "không có đơn" | 7/13 `SweepOrderServiceDownTest`, thêm 1 lỗi hạ tầng không tính | `0027e08f80acf7302128fbb1b89e82b3502d35e3`, `e0fa26457949f294e41407c187942de4defe2cfc`, `0027e08f…` |
| J3 | mã vắng mặt trong phản hồi thành "không có đơn" | 1/13 `SweepOrderServiceDownTest`, ca `absent` | `0027e08f80acf7302128fbb1b89e82b3502d35e3`, `55f7719ebdf21c76f76d393e20abefe5cc09e45b`, `0027e08f…` |
| J4 | bỏ ân hạn | 1/25, ca ranh giới | `8f51cb8d…`, `1395744c74f198ce2e274c9158f1b54d24e2da41`, `8f51cb8d…` |

J2 (2026-12-27): 7 trượt do khẳng định `sold_quantity`, gồm `nothingChangesOverSeveralTicks` ở các ca `404`, `500`, `hang`, `broken-json`, `down`, `open-circuit` (mong 106, được 103) và `theBacklogIsClearedOnceOrderServiceIsBack` (mong 106, được 100). Lỗi hạ tầng không tính là `aRunThatCannotReachOrderServiceStopsAfterItsFirstPage`: Redis kết nối quá 500 ms ở bước chuẩn bị, nên ca này chưa được J2 chứng minh. Mã băm trước đo ngày 2026-12-26, trước khi chạy. Trả lại rồi chạy 13/13 xanh.

H1 đến H5 ở P2a chạy trên bản `68f1c659…` (kết quả cũ giữ nguyên trong `tasks.md`), và đã được chạy lại trên bản `8c6d5660…`.

### 2.3 US3 (đối soát, P3)

| Mã | Đột biến | Đỏ | Mã băm trước, lúc đột biến, sau |
|---|---|---|---|
| D1 (sinh viên chạy) | ghi `redis_remaining` bằng tổng trừ chưa hoàn | 1/4 `ReconciliationTest`, ca lệch | `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, `767aaa9c5b5746556bd897581b3707a0638a595f`, `0f1492a9…` |
| D2 | đếm số lượt giữ thay tổng `quantity` | 3/4 `ReconciliationTest` | `084c1cda92a883a07fddc1f8ea082946b0d88105`, `3380247e05dd8f063cf86e05c72efd3aa0e504c4`, `084c1cda…` |
| D3 | dọn khóa cả khi phiên lệch | 1/4 `ReconciliationTest`, ở khẳng định khóa còn nguyên | `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, `2d5a6ca56441b51bae43458f98598d86f7ebee4b`, `0f1492a9…` |
| D4 | bỏ `FOR NO KEY UPDATE` ở câu khóa dòng món | ba lần liên tiếp `ReconcileVersusReleaseRaceTest`, ca (a) và (b) đỏ; ca 20 lượt đỏ thêm ở lần 1 | `084c1cda92a883a07fddc1f8ea082946b0d88105`, `9e79497c87ebe462f593692392dbdf9f230e07d6`, `084c1cda…` |
| D5 | đánh dấu phiên trước khi xóa khóa | 1/3 `ReconciliationRestartTest`, ca (a) | `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, `a8bc0d5bba5615e2c895bcdc5e692c87f302445b`, `0f1492a9…` |

Ở D1 (sinh viên chạy tay, 2026-12-27), `ReconciliationTest` 4 test, 1 trượt do khẳng định, 0 lỗi: `aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay` (mong dòng 10, 4, 4, lệch 2; được 10, 6, 4, lệch 0). Mã băm: trước `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, lúc đột biến `767aaa9c5b5746556bd897581b3707a0638a595f`, sau `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`; chạy lại 4/4 xanh.

Ở D4, ca (a) ra dòng `(10, 10, 2, -2)`, ca (b) ghi dòng `(10, 8, 2, 0)` khi hoàn kho còn dở. Mã băm sau bằng mã băm trước ở mọi đột biến đã chạy, và lớp test liên quan xanh lại sau từng đột biến.

## 3. Đối chiếu yêu cầu với test

### 3.1 17 kịch bản US2

| US2 | Test |
|---|---|
| 1 | `OrderCancelledHandlerTest.everyCancelReasonGivesTheStockBack`, `ReservationReleaseTest.releasingAThreePortionReservationGivesBackExactlyThree` |
| 2 | `OrderCancelledHandlerTest.everyCancelReasonGivesTheStockBack` |
| 3 | `OrderCancelledHandlerTest.tenDeliveriesWithTwoEventIdsGiveTheStockBackOnce`, `ReservationReleaseTest.aSecondReleaseChangesNothing` |
| 4 | `ReservationReleaseTest.aStillReservedReservationIsReleasedAndRecordsTheOrder` |
| 5 | `ReservationSweepTest.aDueReservationWithoutAnOrderIsReleased` |
| 6 | `ReservationSweepTest.aDueReservationWithALiveOrderIsBoundToItAndKeepsItsStock` |
| 7 | `ReservationSweepTest.onlyReservedReservationsPastTheGracePeriodAreLookedAt` |
| 8 | `ReleaseRaceTest` (5 ca, mỗi ca 20 lượt) |
| 9 | `OrderCancelledHandlerTest.aLateOrderEventAfterTheReleaseChangesNothingAndWarns` |
| 10 | `ReservationReleaseTest.aLostStockKeyIsNotRecreatedAndTheDatabaseIsStillReleased` |
| 11 | `ReleaseVersusPurchaseRaceTest.stockFreedWhileOthersAreBuyingIsNeverOversold` |
| 12 | `ReservationSweepTest.reservationsThatAlwaysFailDoNotBlockTheOnesBehindThem` |
| 13 | `ReleaseRedisDownTest.redisDownForLongerThanThreeAttemptsLosesNothing` |
| 14 | `SweepOrderServiceDownTest` (`nothingChangesOverSeveralTicks`, `aRunThatCannotReachOrderServiceStopsAfterItsFirstPage`, `theBacklogIsClearedOnceOrderServiceIsBack`) |
| 15 | `ReservationSweepTest.aDueReservationWhoseOrderWasCancelledIsReleasedOnce` |
| 16 | `ReleaseVersusPurchaseRaceTest.theSameCustomerCanBuyAgain`, `OrderCancelledHandlerTest.anOldCancellationAfterTheCustomerBoughtAgainLeavesTheNewReservationAlone` |
| 17 | `ReleaseCommitFailureTest.theRetryDoesNotGiveTheStockBackASecondTime` |

Bảng 18 kịch bản US1 nằm ở dòng "Kết quả" dưới T042 trong `tasks.md`.

### 3.2 Tiêu chí thành công của P2

| SC | Test |
|---|---|
| SC-003 | `ReleaseRaceTest` |
| SC-004 | `ResellInvariantTest`, `ReleaseRedisDownTest`, `ReleaseDatabaseDownTest` |
| SC-005 | `ReleaseVersusPurchaseRaceTest`, `ResellInvariantTest` |
| SC-006 | smoke: có đơn sau 3,6 giây (giới hạn 10 giây) |
| SC-007 | đường đơn hủy: smoke, `RELEASED` 40 giây sau hạn giữ chỗ; đường job dự phòng: `TimingBudgetTest` và test tự động, chưa đo trên hệ thống thật |
| SC-010 (trừ đối soát) | đột biến ở mục 2, kể cả J2 |
| SC-011 | smoke 30/30 |
| SC-012 | `OrderEventLogLeakTest`, `OrderEventListenerLoggingTest`, `FlashSaleOrderLogLeakTest`, `FlashSaleEventListenerLoggingTest` |
| SC-013 | cổng ở mục 1 |
| SC-014 | `SweepOrderServiceDownTest` |

### 3.3 Tiêu chí thành công của P3

| SC | Test |
|---|---|
| SC-008 | `ReconciliationTest` (lệch 0; lệch `+2` và `−2`; dọn khóa hoặc giữ khóa), `ReconciliationRestartTest` (mỗi món một dòng khi chạy lặp, dừng giữa chừng, hai bản). Trên hệ thống thật (smoke, 2026-12-27): trường hợp khớp đạt, một dòng `5\|3\|2\|0`, khóa đã dọn; trường hợp lệch chỉ có test tự động |
| SC-010 (đối soát) | D2 đến D5 ở mục 2.3; D1 do sinh viên chạy ngày 2026-12-27, đỏ rồi xanh lại |

Bảng 12 kịch bản US3 và bảy ca của D239: [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md) mục 6.

## 4. Test chưa từng thấy đỏ (P2)

Danh sách của P1 nằm dưới T031 và T042 trong `tasks.md`.

| Test | Bằng chứng thay thế |
|---|---|
| `ReleaseRaceTest` (5 ca) | mỗi lượt khẳng định đúng một bên thắng; cả hai lý do `ORDER_CANCELLED` và `ORDER_NOT_CREATED` đều đã thắng ở kịch bản đua sự kiện với job; khẳng định không có giao dịch khóa chết |
| `ReleaseVersusPurchaseRaceTest` (3 ca) | có lượt mua bị `SOLD_OUT`; lần hoàn kho gặp Redis chậm mất ít nhất 150 ms, tức chờ Redis thật; hai phía đều có thành công |
| `ResellInvariantTest` | số lượt giữ vượt 18, tức suất đã bán lại nhiều vòng; có lượt hoàn kho bị Redis ngừng từ chối rồi làm lại |
| `TimingBudgetTest` (3 ca) | khẳng định hai tệp cấu hình tồn tại, đọc khóa bắt buộc, so với số cụ thể (50 giây) |
| `SweepDoesNotDelayLifecycleTest` | đã thấy đỏ khi chạy với `spring.task.scheduling.pool.size=1` (phiên vẫn `SCHEDULED`) |
| `OrderEventLogLeakTest`: ba ca hoàn kho | khẳng định nhật ký có dòng "Đang chờ Redis", có `eventId`, có "Không hỏi được order-service", "Không xử lý được lượt giữ quá hạn", "Dừng lượt quét" |
| `ReleaseCommitFailureTest` (3 ca) | trạng thái giữa hai lần thử được khẳng định: Redis còn 8 trong khi cơ sở dữ liệu còn `ORDERED` |
| `OrderEventDisconnectTest.aDatabaseFailureThatKeepsTheConnectionIsStillAnOrdinaryFailure` | hành vi có sẵn, xanh trước khi sửa; hai ca còn lại của lớp đã thấy đỏ |
| hai khẳng định khóa tồn tại ở phần chuẩn bị của `OrderEventHandlerTest` | chưa thấy đỏ; khóa hết hạn đã thấy thật ở `NormalOrderEventsTest` cùng cách chuẩn bị |
| `SweepOrderServiceDownTest.nothingChangesOverSeveralTicks`: `unknown-status`, `cancelled-without-reason`, `found-without-order-id` | không đột biến nào làm đỏ ở mức job; `OrderLookupTest` kiểm phép đổi phản hồi và đã thấy đỏ với khung rỗng |
| `InternalPathsDeniedTest`, ba ca gateway thêm ở T045 | trả 403 nhờ luật có sẵn |
| mặc định, biên và giá trị sai của hai lớp cấu hình; 11 ca trả `false` của `DependencyFailureClassifierTest`; `cancelReason` thiếu hoặc lạ và đơn thường trong `OrderCancelledHandlerTest`; thông điệp hỏng, lỗi khác 3 lần và đổi loại lỗi trong `OrderEventErrorPolicyTest`; `theNextMessageThatHasToWaitIsWarnedAgain` | khẳng định phủ định hoặc hành vi đã có; các ca cùng lớp về đường dương đã thấy đỏ |

Các ca còn lại của `ReservationSweepTest`, `SweepOrderServiceDownTest`, `OrderLookupTest` đã thấy đỏ với khung rỗng trước khi viết mã.

J2 (2026-12-27) đã làm đỏ sáu ca `404`, `500`, `hang`, `broken-json`, `down`, `open-circuit` nên chúng không còn trong bảng. `aRunThatCannotReachOrderServiceStopsAfterItsFirstPage` chưa được J2 chứng minh (lỗi hạ tầng), chỉ có lần đỏ với khung rỗng.

P3: `EndedSessionKeysTest` xanh ngay (hành vi có sẵn của `LifecycleService`); ba ca `ReconciliationPropertiesTest` chỉ đỏ ở mức không biên dịch được. Bằng chứng thay thế ở [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md) mục 6.4. Các test còn lại của P3 đã đỏ vì khẳng định trên khung rỗng.

## 5. Số đo

- Thời gian chạy test ở mục 1.
- SC-007 theo số cấu hình: lượt quá hạn không có đơn bán lại được sau ân hạn 30 giây cộng nhịp 10 giây, tức 40 giây kể từ hạn giữ chỗ (`TimingBudgetTest`).
- Smoke (sinh viên chạy, 2026-12-27):
  - Lần 1 trượt ở bước 1: Admin tạo phiên nhận `503 SERVICE_UNAVAILABLE`. Nhật ký `api-gateway`: `NotFoundException`, tức Gateway chưa thấy `flashsale-service` vì container vừa được dựng lại. Không phải lỗi mã 015; chưa tạo dữ liệu nào.
  - Lần 2, chờ container khỏe rồi chờ thêm 120 giây: **30/30 đạt**, 208 giây. Hai topic thông điệp hỏng không tăng.
  - SC-006: có đơn sau 3,6 giây kể từ khi giữ suất.
  - SC-007: `RELEASED` 40 giây sau hạn giữ chỗ. Đây **chỉ là đường đơn hủy** vì `PAYMENT_TIMEOUT`, không phải số của job dự phòng ở gạch trên, dù hai số bằng nhau.
  - SC-011: đạt.
  - Commit của mã: `41b0429`. Ngày dựng image (`docker image inspect`, giờ UTC): `food-delivery-order-service` 2026-12-26T15:44:59Z, `food-delivery-flashsale-service` 2026-12-26T15:45:01Z, `food-delivery-api-gateway` 2026-12-26T15:44:53Z.
- Smoke có bước đối soát (T113, sinh viên chạy, 2026-12-27): **39/39 đạt**, 470 giây, ngay lần chạy đầu của P3.
  - Cấu hình lúc chạy: thời hạn giữ chỗ 1 phút, khoảng đệm 70 giây, phiên 240 giây, `PAYMENT_PROVIDER=mock`; sau đó đã trả về 5 phút và 2 phút. `V2` đã áp lên cơ sở dữ liệu dev.
  - SC-006: có đơn sau 3,5 giây.
  - SC-007 (đường đơn hủy vì `PAYMENT_TIMEOUT`): `RELEASED` 32 giây sau hạn giữ chỗ.
  - SC-008: đúng một dòng đối soát `5|3|2|0`, xong 16 giây sau mốc giờ kết thúc + thời hạn giữ chỗ + khoảng đệm; bốn khóa Redis của phiên đã dọn. Hủy đơn đã trả tiền sau đối soát: dòng không đổi, khóa không bị tạo lại. Hai topic thông điệp hỏng không tăng. Chỉ đo trường hợp **khớp**; trường hợp lệch chỉ có test tự động.
  - SC-011: đạt.
  - Smoke chạy trước khi commit `a6f7ae1`. Ngày dựng image `food-delivery-flashsale-service` (`docker image inspect`, giờ UTC): 2026-12-27T03:52:17Z, tức 10:52:17 (+07:00). Đối chiếu giờ sửa của các tệp trong `a6f7ae1`: chỉ `ReconciliationService.java` muộn hơn giờ dựng image (11:30:19 +07:00); nội dung hiện tại của tệp trùng `a6f7ae1`. Kết luận: mã trùng `a6f7ae1`. Giờ sửa 11:30 (+07:00) là do đột biến D1, chạy sau smoke, trả mã lại: trước D1 và sau smoke tệp có giờ sửa 04:38 (+07:00) và mã băm `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, trùng `a6f7ae1`.
- **Chưa đo trên hệ thống thật:** đối soát trường hợp lệch (SC-008); SC-007 đường job dự phòng (lượt không có đơn). Đường này không nằm trong smoke, chỉ có test tự động và `TimingBudgetTest`.

## 6. Hạn chế đã biết

**A10, phạm vi thật theo phép thử T055** (tổng 10 suất; khách 502 giữ 2, khách 501 giữ 3; sau lần commit lỗi Redis còn 8, cơ sở dữ liệu còn `sold_quantity` 5):

- Khách mua lại **trọn vẹn** trước lần thử lại thì nhận `409`. Không có gì lệch: sau lần thử lại Redis còn 8, `sold_quantity` 2.
- Redis chỉ lệch khi lần mua **đã trừ Redis mà chưa ghi xong cơ sở dữ liệu** vào đúng lúc lần thử lại chạy. Khi đó lần mua thành công (`201`), `sold_quantity` 5, Redis còn 8 trong khi đúng ra còn 5, thừa 3 suất.
- Không bán vượt trong cả hai trường hợp: cơ sở dữ liệu vẫn chặn.

**A11.** Đơn đã trả tiền có thể bị hủy sau khi phiên đã đối soát, nên số trong cơ sở dữ liệu khác dòng đối soát. Dòng đối soát là ảnh chụp tại `checked_at` và không được sửa (FR-308).

**A12.** Thử lại tại chỗ làm các thông điệp sau trong cùng partition phải chờ: ở bên tạo đơn tới `expiresAt` của lượt đang thử, ở flashsale-service tới khi Redis hoặc cơ sở dữ liệu trở lại.

**D226.** Ân hạn 30 giây không chặn tuyệt đối được việc hoàn kho cho một đơn còn đang ghi: `COMMIT` treo hơn 15 giây, hoặc đồng hồ hai service lệch hơn 15 giây, thì có thể xảy ra. Khi đó có cảnh báo.

**D235.** Hoàn kho giữ khóa dòng món trong lúc gọi Redis (tối đa khoảng 1 giây), nên lượt mua cùng món chờ thêm. Không bán vượt.

**Đứt kết nối ở câu ghi dấu (đã tái hiện, chưa sửa).** Nếu kết nối cơ sở dữ liệu đứt đúng lúc `event-consumer-common` ghi `processed_events`, tức trước khi vào phần nghiệp vụ, lỗi của lệnh hoàn tác đè lên lỗi gốc và lần đó bị tính vào nhóm "lỗi khác" (`lỗi=JpaSystemException, sqlState=-`). Bên nhận của flashsale-service không lấy lại được lỗi gốc ở điểm này nếu không sửa thư viện.

- Mức ảnh hưởng (suy từ cấu hình): một lần đứt thì lần thử sau xử lý bình thường; cơ sở dữ liệu ngừng hẳn thì lần thử sau không mở được giao dịch nên chuyển sang thử lại không giới hạn. Thông điệp chỉ vào topic thông điệp hỏng khi đứt như vậy 3 lần liên tiếp.
- Đứt trong phần nghiệp vụ (ghi lượt giữ) đã được sửa và có test.
- order-service và payment-service dùng chung thư viện; chưa kiểm ở hai service đó.

**Đối soát (D239).**

- Món chưa từng có lượt giữ nào mà mất cả `fs:stock` và `fs:item` thì không phân biệt được với món chưa từng nạp: chỉ có dòng nhật ký INFO, không có dòng đối soát.
- Phiên đã đánh dấu (kể cả phiên lệch) không được đối soát lại.
- Đơn bị hủy sau khi khóa đã dọn thì lúc hoàn kho có cảnh báo Redis không còn khóa; đó là bình thường.
- Phiên `ENDED` trước `V2` không có dòng đối soát.

## 7. Lệch so với plan, task và ghi chú

- P1a: các lần chạy của T001 đến T031 có thể đã dùng `.class` do trình soạn thảo biên dịch. Toàn bộ test đã chạy lại sạch ở cổng P1; đột biến O1 đến O6, K1, E1 không được chạy lại.
- P2a: bỏ ca tạm "P1 chỉ ghi dấu cho `OrderCancelled`"; thêm ca ngoài danh sách; bộ phân loại lỗi xét thêm `applicationException` và `JDBCConnectionException`; T054 đếm số lần thử bằng `RetryListener`; `ReleaseDatabaseDownTest` chập chờn 1 lần ở bước dọn (máy thiếu RAM).
- P2b: job giữ lại lỗi gốc khi giao dịch hoàn tác ném đè lên; smoke bước 8 kiểm "không tăng bản ghi" trong topic thông điệp hỏng thay vì "bằng 0".
- P2b: một lần chạy test bị treo gần 2 giờ vì vòng chờ không giới hạn trong ca "circuit mở". Đã bỏ vòng chờ (ép circuit mở) và đặt giới hạn thời gian cho lớp test.
- Khẳng định cũ duy nhất đổi ở P2b: `SchedulingPoolTest` thêm `ReservationSweepScheduler#sweep` vào danh sách tác vụ định kỳ, theo T060.
- Cổng P2 (sinh viên duyệt, 2026-12-26): bốn lớp `NormalOrderEventsTest`, `OrderEventHandlerTest`, `OrderCancelledHandlerTest`, `ReservationReleaseTest` đổi đồng hồ sang 2030-01-03T05:00:00Z theo quy ước của 013 và 014; không đổi khẳng định nào; `OrderEventHandlerTest` thêm hai khẳng định ở phần chuẩn bị. Lý do: khóa Redis của phiên hết hạn ở giờ tuyệt đối, nên đồng hồ ghim ở quá khứ làm khóa mất.
- Các test mới của P2b (`SweepTestBase`, nhóm test đua nhau) lấy giờ thật lúc chạy, không ghim 2030. Chúng không hết hạn theo lịch, và chưa được đổi.
- Cổng P2: `OrderEventListener` giữ lỗi gốc của handler để phân loại đúng khi kết nối đứt giữa giao dịch (FR-209). Test `OrderEventDisconnectTest` viết trước và đã đỏ. Không sửa `event-consumer-common`. Một ca dò tạm cho câu ghi dấu đã đỏ cả trước và sau khi sửa, rồi được xóa (xem mục 6).

- J2 (2026-12-27): 1 ca gặp lỗi hạ tầng (Redis kết nối quá 500 ms ở bước chuẩn bị) trong lúc đột biến; lần chạy lại sau khi trả mã 13/13 xanh.
- Smoke lần 1 trượt do Gateway còn dùng mục Eureka của container cũ (mục 5). Khối lệnh ở [quickstart.md](quickstart.md) mục 3 đã thêm bước chờ container khỏe và chờ 120 giây.

- P3: thêm hàm `sessionRef` vào lớp test nền `FlashSaleIntegrationTest` (hàm dựng của `ActiveSession` là `protected`, test ở gói `reconcile` không gọi được). Không đổi khẳng định nào.
- P3: "bản thứ hai" trong `ReconciliationRestartTest` là một bean mới tạo từ ngữ cảnh, cùng cơ sở dữ liệu và Redis.
- P3: smoke tính giờ chờ theo hằng số thời hạn giữ chỗ 60 giây và khoảng đệm 70 giây, không đọc từ container.
- P3: đúng ba khẳng định cũ đã đổi: hai ở `SchemaMigrationTest` (thêm `V2`), một ở `SchedulingPoolTest` (thêm `ReconciliationScheduler#sweep`).

- Cổng P3, lần đầu (2026-12-27): 929/930, trượt `ResellInvariantTest.theInvariantsHoldOverManyRoundsOfSellingAndReleasing` (test của P2) ở khẳng định `refusedByOutage > 0`; các bất biến của cả 20 vòng đều đạt. Nguyên nhân (suy từ nhật ký và mã): số phận các lượt giữ bốc bằng `Random` có hạt giống cố định, nhưng danh sách lượt đang giữ phụ thuộc kết quả các lượt mua đua nhau, nên có lần vòng Redis ngừng không có sự kiện hủy nào trúng lượt đang giữ. Sinh viên chọn sửa test: vòng đó luôn phát thêm một `OrderCancelled` mới cho lượt đang giữ cũ nhất; khẳng định, số vòng và các vòng khác giữ nguyên; mã chính không đổi. Sau sửa: lớp này xanh 5 lần liên tiếp, cổng 930/930.

## 8. Chỗ cần đổi trong docs/ chưa sửa trong 015

Hai tệp dưới đây không sửa ở 015; sinh viên quyết định khi nào sửa. Số dòng là số dòng tại thời điểm ghi.

### 8.1 `docs/dac-ta-use-case-chi-tiet-p4.md`

- **UC17, bước 7 (dòng 153):** nội dung đúng. Bổ sung: hoàn kho Redis bằng script `ROLLBACK` của 014, không tạo lại khóa đã dọn; `release_reason` là `ORDER_CANCELLED`.

### 8.2 `docs/dac-ta-use-case-chi-tiet-p5.md`

- **UC39, 6a (dòng 134):** "ĐM-04" đã chốt: đối soát ở giờ kết thúc + H + khoảng đệm (mặc định 2 phút); hủy muộn vẫn chuyển `RELEASED`, khóa đã dọn thì script bỏ qua, dòng đối soát không sửa. Phần đối soát đã làm ở P3.
- **UC39.2, bước 6 đến 8 (dòng 126 đến 128):** đối soát sau giờ kết thúc + H + khoảng đệm, cho món `APPROVED` và `REMOVED`; không ghi riêng "số suất đã bán chính thức" (`sold_quantity` đã được duy trì); chỉ xóa Redis của phiên khi mọi món khớp, phiên lệch hoặc mất khóa thì giữ khóa.
- **UC16, bước 8 (dòng 163):** thông tin người nhận lấy từ `FlashSaleReserved` (khách gửi kèm yêu cầu mua), **không** gọi identity-service; phí giao order-service tra restaurant-service qua Feign (D213), không còn "chốt khi viết plan".
- **UC16, 10a (dòng 174):** nội dung đúng; ĐM-14 đã chốt, bỏ dấu hiệu còn mở.
- **UC40, bước 6 (dòng 197):** hoàn kho Redis bằng script `ROLLBACK` (chỉ cộng khi khách còn trong `fs:buyers`, không tạo lại `fs:stock`), không phải `INCRBY` và `SREM` rời; không có bản ghi riêng về số suất đã hoàn, chỉ có trạng thái và `release_reason` của lượt giữ. "ĐM-04" đã chốt.
- **UC40, 6a (dòng 203):** job chỉ xét lượt quá `expires_at` cộng ân hạn (mặc định 30 giây), **hỏi order-service** trước, chỉ hoàn khi chắc chắn không có đơn hoặc đơn đã hủy; chống hoàn hai lần bằng khóa dòng món rồi `UPDATE` có điều kiện trạng thái (D234), không chỉ bằng khóa lạc quan `version`.
