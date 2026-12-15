# Giải thích kiểm thử: 011 VNPay và hoàn tiền

Ngày 2026-12-15. Số test từng module, `EXPLAIN` và phần chưa làm: [ket-qua.md](ket-qua.md). Chi tiết từng lượt đột biến (tên đầy đủ, mã băm 40 ký tự): các dòng "Kết quả" của T110–T123 trong [tasks.md](tasks.md).

## 1. Đột biến: bỏ một điều kiện thì test nào đỏ

Mỗi lượt đổi **đúng một chỗ** trong mã chính, chạy test (đỏ), sửa ngược, chạy lại (xanh).

| Mã | Đột biến | Test đỏ (lớp: phương thức tiêu biểu) | Băm trước / đột biến / sau |
|---|---|---|---|
| M1 | IPN không kiểm chữ ký | `VnpayIpnServiceTest`: `aWrongSignatureIs97`, `aMissingSecureHashIs97`; `VnpayIpnControllerTest`: `aWrongSignatureAnswers97` | `0aa3ef70` / `e25d7383` / `0aa3ef70` |
| M2 | Ký không mã hóa URL | `VnpaySignerTest`: `vietnameseDiacriticsFollowTheJavaUrlEncoderWithUsAscii`; `PaymentLinkServiceTest`: `aLinkIsASignedUrlAndAPendingTransactionIsInserted` (9 ca) | `422ec751` / `404ef12c` / `422ec751` |
| M3 | Bỏ đối chiếu số tiền | `VnpayIpnServiceTest`: `aWrongOrMalformedAmountIs04`, `everyCallWritesExactlyOneLogRow` | `0aa3ef70` / `8a89c462` / `0aa3ef70` |
| M4 | Điều kiện thành công AND thành OR | `VnpayIpnServiceTest`: `anythingOtherThanBothCodesZeroZeroIsAFailure` | `0aa3ef70` / `c036d4fc` / `0aa3ef70` |
| M5 | Bỏ kiểm trùng | `PaymentResultServiceTest`: `theSameResultAppliedAgainIsADuplicateAndChangesNothingMore`; `PaymentResultConcurrencyTest`: `tenIdenticalSuccessfulResultsProduceExactlyOnePaymentCompleted` | `8315b670` / `15fd14b8` / `8315b670` |
| M6a | Bỏ khóa dòng `payments` | `PaymentResultConcurrencyTest`: `twoLinksSucceedingAtTheSameTimeGiveOneAppliedAndOneSecondSuccessWithoutAUniqueKeyError` (cả 4 ca) | `8315b670` / `c6102e61` / `8315b670` |
| M6b | `complete` bỏ `status = 'PENDING'` | Lần đầu **sống sót**; thêm test rồi đỏ: `PaymentTransactionStoreTest`: `completeLeavesEveryColumnOfASuccessfulTransactionUntouched`, `...OfAFailedTransactionUntouched` | `9cbc2080` / `252c67e6` / `9cbc2080` |
| M7a | `02` thành `00` | `VnpayIpnServiceTest`: `aRepeatedIpnIsADuplicateAndChangesNothingMore`; `VnpayIpnControllerTest`: `aRepeatedIpnAnswers02` | `0aa3ef70` / `8be75e5e` / `0aa3ef70` |
| M7b | `04` thành `97` | `VnpayIpnControllerTest`: `aWrongAmountAnswers04`; `VnpayIpnServiceTest`: `aWrongOrMalformedAmountIs04` | `0aa3ef70` / `13416fae` / `0aa3ef70` |
| M7c | `01` thành `99` | `VnpayIpnServiceTest`: `anUnknownTxnRefIs01`; `VnpayIpnControllerTest`: `anUnknownTxnRefAnswers01` | `0aa3ef70` / `8d62bc48` / `0aa3ef70` |
| M8 | IPN thất bại đổi thanh toán đã `PAID` | `PaymentResultServiceTest`: `aLateFailureAfterASuccessDoesNotUndoThePayment` | `8315b670` / `11727810` / `8315b670` |
| M9a | Bỏ `ON CONFLICT ... DO NOTHING` | `RefundRequestTest`: `twoConcurrentInsertsForOnePaymentLeaveExactlyOneRowAndRaiseNoError` | `9a2c3260` / `cf7933ef` / `9a2c3260` |
| M9b | Bỏ "chưa từng có lệnh hoàn" | `RefundRequestTest`: `noSecondRefundIsCreatedOnceAnyRefundExists`, `theInsertDoesNothingWhenAFailedRefundExists` | `9a2c3260` / `06e2669c` / `9a2c3260` |
| M10a | `>=` thành `>` (gọi 4 lần) | `RefundRetryScheduleTest`: `theAdapterIsCalledExactlyThreeTimesOnTheLinearSchedule` | `99a5218c` / `6e891a4f` / `99a5218c` |
| M10b | `retry_count + 2` (gọi 2 lần) | Cùng ca trên | `99a5218c` / `15aaab3c` / `99a5218c` |
| M11a | `PaymentCompleted` bỏ `version` | `OrderPaymentServiceTest`: `theUpdateChangesNothingWhenTheStatusIsRightButTheVersionIsStale` | `458d638b` / `2e4146b7` / `458d638b` |
| M11b | `PaymentCompleted` bỏ `status` | `OrderPaymentServiceTest`: `theUpdateChangesNothingWhenTheVersionIsRightButTheStatusIsCancelled` | `458d638b` / `89bfb3c3` / `458d638b` |
| M14 | Hồi sinh đơn đã hủy | `OrderSystemStateMachineTest`: `everyPairFollowsTheTable`; `OrderPaymentServiceTest`: `aCancelledOrderIsNotBroughtBackToLife` | `ee51332b` / `07541dcc` / `ee51332b` |
| M12a | Ngưỡng `payment_deadline <= ?` thành `<` | `OrderExpiryThresholdTest`: `paymentTimeoutCancelsFromPaymentDeadlinePlusGraceInclusive` ca +45000 ms (đúng ngưỡng) và 4 ca khác (5 trượt) | `1c4bcb29` / `d516a4f7` / `1c4bcb29` |
| M12b | Bỏ ân hạn G ở `PAYMENT_TIMEOUT` | `OrderExpiryThresholdTest`: `paymentTimeoutCancelsFromPaymentDeadlinePlusGraceInclusive` ca 0 ms và 44999 ms; `theGraceIsTakenFromConfigurationNotHardCodedAndOnlyThatLongIsWaited` (3 trượt) | `1c4bcb29` / `dde6896b` / `1c4bcb29` |
| M12c | Thêm ân hạn G vào `CONFIRMATION_TIMEOUT` | `OrderExpiryThresholdTest`: `confirmationTimeoutCancelsFromConfirmDeadlineWithoutGraceInclusive` (COD và VNPAY, offset 0 và +1 ms) và 3 ca khác (7 trượt) | `1c4bcb29` / `b7657b72` / `1c4bcb29` |
| M13a | Bỏ `SKIP LOCKED` ở câu chọn `PAYMENT` | `OrderExpiryNonBlockingTest`: `aSweepSkipsRowsLockedByAnotherTransactionInsteadOfWaitingAndCancelsThemOnTheNextRun` (quá 10 giây). `OrderExpiryParallelTest` **xanh** | `1c4bcb29` / `71ce2485` / `1c4bcb29` |
| M13b | Bỏ `SKIP LOCKED` ở câu chọn `CONFIRMATION` | Cùng ca trên. `OrderExpiryParallelTest` **xanh** | `1c4bcb29` / `93856318` / `1c4bcb29` |
| M15a | Đơn lỗi không vào danh sách loại trừ của lượt (mục thêm, ngoài `tasks.md`) | `OrderExpiryBatchTest`: `aFailingOrderRollsBackAloneAndEveryOtherOrderIsStillCancelled`, `aFailedOrderIsNotRememberedAcrossRunsSoTheNextRunCancelsItOnceTheCauseIsGone`, `aFailedOrderIsLoggedWithItsIdOrCodeAndTheReasonAtWarnOrAbove` (quá 30 giây: đơn lỗi bị chọn lại mãi) | `1c4bcb29` / `bd27c668` / `1c4bcb29` |
| M16 | Đặt cứng lại giới hạn chờ xác nhận `Duration.ofSeconds(15)` trong `OutboxRelay.awaitAck` thay cho `properties.ackWait()` (mục thêm, ngoài `tasks.md`; T143, FR-112; tệp đích `payment-service/.../outbox/OutboxRelay.java`, không thuộc chín tệp ở trên) | `PaymentOutboxAckWaitTest`: `aShortAckWaitEndsTheRoundEarlyAndLeavesTheRowPendingWithoutRetries` (đặt `ack-wait=2s`, Kafka tạm dừng: lượt phát phải xong trong khoảng 1,5 đến dưới 6 giây; bị đặt cứng 15 giây thì lượt kéo dài hơn mốc 6 giây). `OutboxPropertiesTest` **xanh** (chỉ kiểm mặc định và giá trị sai, không kiểm hành vi) | `1b0de83b` / `bd30ccb8` / `1b0de83b` |

M12 (ba biến thể) và M13 (hai biến thể) xong ở Phase 4, tệp đích `OrderExpiryService.java`; chi tiết ở T121, T122 trong [tasks.md](tasks.md).

**Cách đọc mã băm:** `tr -d '\r' < <tệp> | git hash-object --stdin` (bỏ CR để CRLF trên Windows không đổi kết quả). "Đột biến" khác "trước" nghĩa là tệp đã đổi thật. "Sau" bằng "trước" nghĩa là đã trả đúng từng byte. Chín tệp đích (tám tệp của M1–M11, M14 và `OrderExpiryService.java` của M12, M13, M15a) được băm lại sau lượt `clean test` cuối (2026-12-15, 4230 test), đều bằng "trước" (dòng "Băm lại sau chạy lại" ở T132 trong [tasks.md](tasks.md)).

## 2. Truy vết tiêu chí thành công

| Tiêu chí | Bằng chứng |
|---|---|
| SC-001 (đơn đổi trạng thái trong 10 giây) | Luồng: `PaymentEventsKafkaTest`, `PaymentEventConsumerKafkaTest`. Mốc 10 giây đo ở `smoke-011` V3 (T130, 2026-12-15): IPN → đơn `PENDING_CONFIRMATION` sau 1,8 s |
| SC-002 (mỗi IPN một dòng nhật ký, đúng mã) | `VnpayIpnServiceTest`, `VnpayIpnControllerTest`; M1, M3, M7 |
| SC-003 (10 IPN, một sự kiện) | `PaymentResultConcurrencyTest`; M5, M6 |
| SC-004 (hủy đua IPN, đúng một lần hoàn) | Bằng chứng chính: `RefundRequestTest`, `LatePaymentTest`, `VnpayCancelledPaidTest`; M9. `RefundRaceTest`: kiểm tra tình huống đua cùng lúc, không phải bằng chứng cho lớp chặn (xem mục 3) |
| SC-005 (đúng `N` lần rồi `FAILED`) | `RefundRetryScheduleTest`, `RefundExecutionTest`, `RefundSweeperTest`; M10. `RefundRetryScheduleTest` có thêm ca mô tả lịch tuyệt đối khi quét muộn. Kiểm mắt (T128) đã làm, xem `ket-qua.md` mục 4 |
| SC-006 (hủy đúng ngưỡng) | `OrderExpiryThresholdTest` (ngưỡng đúng và lệch 1 ms hai phía, `PAYMENT_TIMEOUT` có ân hạn, `CONFIRMATION_TIMEOUT` không); M12. Mốc thời gian thật đo ở smoke V9 (T107, T130, T131; hạn thử 1 phút, G = 10 giây), tính từ hạn đến `CANCELLED` theo `cancelledAt`: chế độ host V9a 13,9 s (cận 35 s), V9b 9,5 s (cận 25 s), V9c 8,1 s (cận 25 s); chế độ container V9a 17,9 s, V9b 3,0 s, V9c 1,6 s; V9d (đối chứng) không bị hủy ở cả hai chế độ |
| SC-007 (hai bản cùng chạy, 100 đơn) | `OrderExpiryParallelTest` (mỗi đơn đúng một lần hủy, một `OrderCancelled`) và `OrderExpiryNonBlockingTest` (không chờ dòng bị khóa); M13 (chỉ `NonBlockingTest` giết được, xem mục 3) |
| SC-008 (khách hủy đua `PaymentCompleted`) | Bằng chứng chính: `OrderPaymentServiceTest`; M11, M14. `OrderPaymentConcurrencyTest`: kiểm tra tình huống đua cùng lúc, không phải bằng chứng cho lớp chặn (xem mục 3) |
| SC-009 (test cũ vẫn xanh) | `clean test` toàn dự án và `git diff` so `main` (ket-qua.md mục 2) |
| SC-010 (không lộ khóa) | `NoSecretLeakTest` (5 ca) |
| SC-011 (đột biến điểm lõi) | Mục 1 (M1–M14, kể cả ngưỡng quá hạn M12 và `SKIP LOCKED` M13; thêm M15a, M16) |
| SC-012 (smoke hai chế độ) | `.\scripts\smoke-011.ps1 -CheckDb -Expiry` (có V9) đạt **85/85** ở chế độ host (Mock, 140 s) và **85/85** ở chế độ container (`-Gateway http://localhost:8080 -Eureka http://localhost:8761`, 128 s), 2026-12-15. Chi tiết ở `ket-qua.md` mục 4. Phần gọi VNPay thật chưa thử (T126) |

## 3. Điều test không chứng minh

- **M9a:** `RefundRaceTest` vẫn xanh, vì khóa dòng `payments` đã xếp hàng hai bên. Chỉ test chèn thẳng ở `RefundStore` bắt được.
- **M11a, M11b:** `OrderPaymentConcurrencyTest` vẫn xanh. Chỉ test ở mức câu `UPDATE` bắt được. M11b đỏ nhờ ràng buộc của bảng (`DataIntegrityViolation`).
- **M13a, M13b:** `OrderExpiryParallelTest` **vẫn xanh** khi bỏ `SKIP LOCKED`. Luồng kia chỉ chờ khóa; sau khi có khóa PostgreSQL kiểm lại điều kiện (`READ COMMITTED`), và cập nhật có điều kiện giữ mỗi đơn hủy đúng một lần. Test đó vì vậy **không chứng minh** FR-304 "bỏ qua dòng đang bị khóa, không chờ"; chỉ `OrderExpiryNonBlockingTest` (giữ khóa bằng kết nối riêng, đòi `runOnce` kết thúc trong 10 giây) giết được M13.
- **M14:** ở `OrderPaymentServiceTest` đỏ dạng ném `OrderUpdateConflictException`: câu `UPDATE` còn điều kiện trạng thái nên đơn không bị hồi sinh.
- **VNPay thật:** chữ ký `refund`, `querydr` theo giả định U1, U2, U5, chưa thử trên sandbox (T126).
- **Quét khóa:** tìm theo mẫu, không chứng minh được mọi dạng lộ.
