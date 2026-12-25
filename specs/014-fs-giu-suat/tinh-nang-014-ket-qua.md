# Kết quả tính năng 014 (giữ suất Flash Sale và bộ phát outbox)

Tư liệu cho báo cáo. Phạm vi: khách giữ suất món Flash Sale (UC16, phần flashsale-service), bảo vệ đường mua khi tải cao, và phát sự kiện outbox lên Kafka. Chỉ backend. Cách kiểm thử và bảng truy vết yêu cầu nằm ở [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md); kết quả từng task và mã băm của các đột biến nằm ở [tasks.md](tasks.md).

## 1. Số test

Lệnh `./mvnw -B -fae -T 2 clean test` (2026-12-25), mọi module: **5231 test, 0 trượt, 0 lỗi, 4 bỏ qua**, 16 phút 27 giây.

Sau lần chạy đó, `flashsale-service` thêm 3 ca và `api-gateway` thêm 10 ca (rà yêu cầu T092, quyết định D223). Hai module này đã chạy lại toàn bộ (2026-12-25): **703** và **679 test, 0 trượt, 0 lỗi, 1 bỏ qua**. Các module khác không đổi và không chạy lại.

- Lượt chạy lại đầu tiên của `api-gateway` có 2 lỗi chập chờn ở `PurchasePathVariantsTest` (test có từ P1); lượt thứ hai xanh. Chi tiết ở mục 3 của [giai-thich-kiem-thu.md](giai-thich-kiem-thu.md).

**Chạy lại hai module sau khi commit P3 (2026-12-25), ba lượt: hai lượt đầu có test trượt, lượt thứ ba xanh hết** (T095 của [tasks.md](tasks.md)):

| Lượt | `api-gateway` (679, 1 bỏ qua) | `flashsale-service` (703) | Test trượt |
|---|---|---|---|
| 1, lúc rà `/speckit-converge`, hai module cùng lúc | 0 trượt | 1 trượt | `RestaurantLookupClientTest`, ca 21 lời gọi đồng thời |
| 2, sau khi sửa ca đó, hai module cùng lúc | 1 trượt | 1 trượt | `CorrelationIdWebFilterTest.generatesUuidWhenHeaderMissing`; `LoadSkipsLoadedItemsTest.ifTheSecondBatchFailsNothingIsWrittenToRedisNotEvenTheFirstBatch` |
| 3, không sửa gì thêm, chạy **lần lượt**, máy đã giảm tải (RAM trống 3865 MB) | 0 trượt | 0 trượt | không có |

- Cả ba test có từ trước 014. Ca 21 lời gọi đồng thời đã sửa: test không còn coi lời gọi hết giờ là bị Bulkhead từ chối. Vì sao có lời gọi hết giờ thì chưa rõ, lặp lại 11 lần không tái hiện.
- Hai test trượt ở lượt 2 không sửa và xanh ở lượt 3. Ở Gateway, nhật ký ghi lỗi kết nối Redis. Ở `LoadSkipsLoadedItemsTest`, bộ nạp lỗi trước khi gọi restaurant-service; nguyên nhân chưa chứng minh.
- **SC-010 đạt ở lượt chạy cả repo nêu ở đầu mục này (T088), và đạt lại cho hai module này ở lượt 3**, với điều kiện chạy lần lượt trên máy đã giảm tải. Sau T094 chưa có lượt nào chạy hai module cùng lúc mà cả hai cùng xanh.

Bảng dưới là số của lần chạy cả repo, trừ hai dòng ghi số mới.

| Module | Test | Bỏ qua | So với 013 |
|---|---:|---:|---|
| `discovery-server` | 2 | 0 | không đổi |
| `api-gateway` | 669, nay 679 | 1 | thêm 37 |
| `identity-service` | 174 | 0 | không đổi |
| `restaurant-service` | 2424 | 0 | không đổi |
| `event-consumer-common` | 18 | 0 | không đổi |
| `order-service` | 621 | 0 | không đổi |
| `payment-service` | 623 | 3 | không đổi |
| `flashsale-service` | 700, nay 703 | 0 | thêm 271 (432 lên 617 ở P1, 660 ở P2, 703 ở P3) |

Bốn ca bỏ qua có từ trước 014. Test cũ của 013 bị đổi khẳng định: `ErrorEnvelopeTest` (tập mã lỗi, T004), `BuildWiringTest` (Kafka, T068) và `RestaurantLookupClientTest` (một ca về Bulkhead, T095), đều đã được sinh viên duyệt.

## 2. Smoke với Docker

`scripts/smoke-014.ps1 -StopKafka`, **sinh viên chạy tay** ngày 2026-12-25: **31 bước kiểm, 31 đạt, 0 trượt**, 108 giây.

**Smoke này chạy trước thay đổi D223** (Gateway kiểm ngưỡng giới hạn đường mua lúc khởi động), với giá trị mặc định 2 và 5. Sau D223 chưa dựng lại image `api-gateway` và chưa chạy lại smoke; hành vi mới chỉ được kiểm bằng test tự động.

- Khách mua món A 2 suất rồi 1 suất đều `201`; `fs:stock` của A còn 0.
- Từ chối đúng mã: `ALREADY_RESERVED`, `LIMIT_EXCEEDED`, `SOLD_OUT`, `401`, `403`.
- 8 yêu cầu cùng lúc của một khách: 3 lần `429`, 5 lần `409`.
- Kafka dừng: vẫn mua được (`201`, 620 ms), dòng outbox `PENDING` với `retry_count` 0. Bật lại Kafka: dòng `SENT` sau 8,9 giây kể từ lệnh start, `retry_count` vẫn 0.
- Nhật ký không có dấu hiệu lộ thông tin nhận hàng.
- Kafka UI có 5 thông điệp trên `flashsale-events`: 1 của 013 và 4 của phiên thử.

Dòng `FlashSaleSessionStarted` tồn từ 013: 1 dòng `PENDING` trước khi bản 014 chạy, 0 dòng sau đó, và dòng này thành `SENT`.

## 3. Số đo

| Đo | Kết quả |
|---|---|
| Bộ test đồng thời, ba lượt liên tiếp (T061) | 158,6 / 74,7 / 72,1 giây, đều xanh; ước lượng của plan là khoảng 55 giây |
| Câu chọn lô outbox: 200.000 dòng, 2.500 `PENDING`, `LIMIT 50` (T084) | 61,0 đến 90,3 ms; ngưỡng dừng 150 ms; không cần `V2` |
| Phát hết sự kiện sau khi Kafka chạy tiếp, trong test (T076) | 175 ms |
| Đứt kết nối sau khi Redis đã chạy lệnh (T060) | cấu hình của service: script chạy 1 lần, không gửi lại; cấu hình mặc định của Lettuce: chạy 2 lần |
| Phiên bản thư viện (T069) | `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, `testcontainers-kafka` 2.0.5 |

## 4. Đột biến (SC-005)

Mọi đột biến đều làm test đỏ, đã hoàn nguyên và chạy lại xanh. L6, R1, S2, S5 do sinh viên chạy tay.

| Mã | Thay đổi cố ý | Test đỏ | Ngày |
|---|---|---|---|
| L1 | Script giữ suất bỏ kiểm thiếu khóa (3 biến thể) | `ReserveScriptTest` | 23/12 |
| L2 | Lệch biên giờ mở, giờ đóng (2 biến thể) | `ReserveScriptTest` | 23/12 |
| L3 | Bỏ kiểm trạng thái món | `ReserveScriptTest` | 23/12 |
| L4 | Hạn mức `>` thành `>=` | `ReserveScriptTest` | 23/12 |
| L5 | Bỏ kiểm khách đã mua | `ReserveScriptTest`, `PurchaseSameCustomerRaceTest` | 23/12, 24/12 |
| L6 | Bỏ kiểm kho, lệch biên kho | `ReserveScriptTest`, `PurchaseOneSlotRaceTest` | 24/12 |
| L7 | Bỏ hạn của `fs:buyers` | `ReserveScriptTest` | 23/12 |
| L8 | Tách kiểm kho và trừ kho thành hai lần gọi | `PurchaseOneSlotRaceTest`, `PurchaseManySlotsRaceTest`, `PurchaseTwoInstancesTest` | 24/12 |
| R1 | Hoàn tác không kiểm khách còn trong tập | `RollbackScriptTest` | 24/12 |
| R2 | Hoàn tác tạo lại `fs:stock` đã mất | `RollbackScriptTest` | 23/12 |
| S1 | Không hoàn tác khi chắc chắn không có lượt giữ | `ReserveFaultInjectionTest`, `PurchaseDatabaseFailureRaceTest` | 24/12 |
| S2 | Hoàn tác cả khi không đọc lại được | `ReserveFaultInjectionTest` | 24/12 |
| S3 | Hoàn tác cả khi đọc lại thấy lượt giữ | `ReserveFaultInjectionTest` | 24/12 |
| S4 | Bỏ kiểm phiên `ACTIVE` trong giao dịch | `ReservationWriterTest`, `ReserveServiceRollbackTest` | 23/12 |
| S5 | Đọc lại không có `FOR SHARE` | `ReadBackFenceTest` | 24/12 |
| S6 | `sold_quantity` chỉ tăng 1 | `ReservationWriterTest` | 23/12 |
| S7 | Ghi outbox ngoài giao dịch | `ReservationWriterTest` | 23/12 |
| S8 | Hạn giữ cố định 5 phút | `ReservationWriterTest` | 23/12 |
| S9 | Tra lượt giữ không lọc theo khách | `ReserveServiceTest` | 23/12 |
| S10 | Không hoàn tác khi không mở được giao dịch | `ReserveServiceRollbackTest` | 23/12 |
| B1 | Bỏ Bulkhead | `PurchaseBulkheadTest` | 24/12 |
| B2 | Redis lỗi mà vẫn ghi cơ sở dữ liệu | `PurchaseRedisDownTest`, `PurchaseRedisOutageRaceTest` | 24/12 |
| P1 | Đánh `SENT` không chờ Kafka xác nhận | `OutboxPublisherKafkaDownTest` | 25/12 |
| P2 | Coi mất kết nối là lỗi thông điệp | `OutboxPublisherKafkaDownTest`, `SendFailureClassifierTest` | 25/12 |

Ngoài đột biến, tám ca giá trị sai của `PurchaseRateLimitConfigTest` đã đỏ trên mã trước D223 rồi xanh sau khi sửa. Trong đó `2,0`, `5,4` và `5,2` đỏ vì Gateway vẫn khởi động; với `5,2` thì mất hẳn giới hạn (40/40 lượt mua qua trong 1,6 giây). Bảng hành vi đo được ở D223 của [research.md](research.md).

## 5. Biến dạng đường tới đường mua (T027)

`POST` bằng token `CUSTOMER`, gửi bằng socket thô. Không biến dạng nào mua được mà không qua route có giới hạn tốc độ riêng.

| Biến dạng (sau `/api/flashsale-service`) | Gateway | Route chặt | Đường chuyển tiếp | Cổng thật của service (gửi thẳng) |
|---|---|---|---|---|
| `/reservations` (đối chứng) | 200 | có | `/reservations` | 201, mua được |
| `//reservations` | 400 | — | không | 404 |
| `/./reservations` | 400 | — | không | 404 |
| `/sessions/../reservations` | 400 | — | không | 404 |
| `/sessions/%2e%2e/reservations` | 400 | — | không | 404 |
| `/%72eservations` | 200 | **có** | `/%72eservations` | **201, mua được** (nên bắt buộc đi route chặt) |
| `/reservations/` | 200 | không | `/reservations/` | 404, kho không đổi |
| `/reservations;a=b` | 400 | — | không | **201, mua được** (Gateway chặn; chỉ tới được trong mạng nội bộ) |
| `/reservations%2F` | 400 | — | không | 400 |
| `/Reservations` | 404 (máy chủ giả) | không | `/Reservations` | 404, kho không đổi |
| `/x/reservations` | không thử (không thuộc danh sách Gateway) | — | — | 404 |

## 6. Hạn chế đã biết

1. **Suất kẹt trên Redis (A10).** Nếu service chết giữa lúc trừ suất và lúc ghi cơ sở dữ liệu, mất phản hồi của Redis, hoặc hoàn tác lỗi, thì suất bị trừ mà không có lượt giữ. Khách đó nhận "đã mua" không kèm mã giữ chỗ. 014 chỉ ghi cảnh báo; đối soát của 015 phát hiện.
2. **Đọc lại quá thời gian chờ (D211).** Sau lỗi ghi, nếu quá `lock_timeout` (mặc định 1 giây) vẫn chưa biết giao dịch có commit hay không, service không hoàn tác. Suất có thể kẹt như điểm 1, đổi lại không hoàn tác nhầm.
3. **Lệnh hoàn tác bị gửi lại (D212).** Nếu script hoàn tác chạy lần hai sau khi khách đã mua lại, lượt mới bị xóa nhầm khỏi Redis; cơ sở dữ liệu vẫn chặn bán vượt và lượt giữ thứ hai. Với cấu hình hiện tại của service, test không thấy lệnh bị gửi lại.
4. **Khoảng 5 giây đầu phiên (D209).** Bộ lập lịch quét mỗi 5 giây, nên khách có thể nhận "phiên chưa mở" dù đã tới giờ, và người khác có thể thấy hết suất tạm thời. Khi demo đặt `FLASHSALE_LIFECYCLE_INTERVAL=1s`.
5. **Chưa hoàn kho.** Lượt giữ quá hạn vẫn chiếm suất cho tới khi 015 làm việc hoàn kho.
6. **Service khởi động lại giữa phiên đang `ACTIVE`.** Lượt mua đầu tiên có thể nhận `503`, vì kết nối Redis đầu tiên trong test mất 784 đến 1276 ms, vượt giới hạn 500 ms. Chưa đo trên service thật. Luồng thường không gặp vì bộ lập lịch đã nối Redis khi nạp suất.
7. **Câu chọn lô outbox chậm dần.** Dòng `SENT` không bị xóa, mà mỗi lượt quét đọc cả bảng khi còn dòng `PENDING`, nên thời gian tăng theo số dòng `SENT` (61,0 đến 90,3 ms ở 200.000 dòng, T084). Ứng viên khắc phục là chỉ mục một phần ở D216, cần `V2` và sinh viên duyệt.
8. **Chưa có load test.** Test đồng thời chứng minh các bất biến trên một máy, không đo thông lượng.
9. **Test có thể đỏ khi máy quá tải.** Giới hạn nối Redis là 500 ms, nên máy chậm có thể làm test nhận lỗi Redis; ở `CorrelationIdWebFilterTest`, nhật ký ghi đúng lỗi kết nối Redis. Nguyên nhân bảy lời gọi chậm của `RestaurantLookupClientTest` và lỗi của `LoadSkipsLoadedItemsTest` (mục 1, T095) **chưa chứng minh được**. Nên chạy hai module lần lượt, trên máy đã đóng bớt ứng dụng.

## 7. Việc để lại cho 015

Bên nhận `FlashSaleReserved` ở order-service phải theo mục 4 của [contracts/flashsale-reserved-event.md](contracts/flashsale-reserved-event.md): bỏ qua lượt giữ đã quá hạn, chống trùng theo `eventId` và mã giữ chỗ, bỏ qua loại sự kiện không biết, không giả định thứ tự, tự tra phí giao. 015 cũng làm hoàn kho, lượt giữ quá hạn, đối soát khi đóng phiên và xóa khóa Redis.
