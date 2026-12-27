# Tasks: tạo đơn Flash Sale từ lượt giữ, hoàn kho và đối soát

**Input**: tài liệu trong `specs/015-fs-don-hoan-kho/`: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md) (D224–D245), [data-model.md](data-model.md), [quickstart.md](quickstart.md), [contracts/](contracts/).

**Phạm vi tệp này**: **lượt 1**, gồm Phase P1 (US1) và P2 (US2). P3 (US3) thuộc lượt 2, xem dòng cuối tệp.

**Tests**: có. Test của mọi quy tắc nghiệp vụ được viết **trước**, chạy thấy **đỏ** (hoặc không biên dịch vì chưa có lớp), rồi mới viết mã. Ngoại lệ ở mục [Test viết sau mã](#test-viết-sau-mã).

## Format: `[ID] [P?] [Story?] Mô tả`

- **[P]**: làm song song được với task liền kề cũng ghi [P] (khác tệp, không phụ thuộc task chưa xong).
- **[US1]**, **[US2]**: user story. Task cổng và tài liệu chung không gắn nhãn.
- **ĐỘT BIẾN**: Claude chạy theo quy trình bên dưới.
- **ĐỘT BIẾN [SV]** (O1, H1, J2) và **smoke [SV]** (T081): sinh viên tự chạy. Claude **không** chạy thay và **không** tự đánh dấu `[X]`.

## Quy ước

| Viết tắt | Đường dẫn |
|---|---|
| `<omain>`, `<otest>` | `order-service/src/main/java/vn/giaodoan/order`, `order-service/src/test/java/vn/giaodoan/order` |
| `<ores>` | `order-service/src/main/resources` |
| `<fmain>`, `<ftest>` | `flashsale-service/src/main/java/vn/giaodoan/flashsale`, `flashsale-service/src/test/java/vn/giaodoan/flashsale` |
| `<fres>`, `<ftres>` | `flashsale-service/src/main/resources`, `flashsale-service/src/test/resources` |
| `<ptest>`, `<gtest>` | `payment-service/src/test/java/vn/giaodoan/payment`, `api-gateway/src/test/java/vn/giaodoan/gateway` |

- **Chạy test**, từng module một, không chạy hai module cùng lúc: `.\mvnw.cmd -pl <module> -am test`. Chạy một lớp: thêm `"-Dtest=TênLớp" "-Dsurefire.failIfNoSpecifiedTests=false"`. Cần Docker cho Testcontainers.
- **Nhãn test**: `@Tag("concurrency")` cho test đồng thời, `@Tag("kafka")` cho test qua Kafka thật (D243).
- **Test cũ**: ở P1 và P2 **không khẳng định cũ nào được đổi**. Gặp khẳng định cũ bị đỏ thì **dừng và hỏi**. Được thêm ca mới và cấu hình test.
- **Không migration** ở P1 và P2. `V2` chỉ được tạo ở P3.
- **Nhật ký và thông báo lỗi** chỉ gồm mã, số lượng, lý do, `eventId`, tên lớp lỗi, SQLState (FR-403). Không in giá trị trường, không kèm `cause`.
- **Hỏi trước khi chạy**: `docker compose` (build, up, down), seed, smoke.
- **Git**: không commit, không `git add` khi sinh viên chưa yêu cầu; khi được yêu cầu thì thêm **theo tên tệp**. Không dòng đồng tác giả, không dòng "Generated with".
- **Dòng mốc**: task viết mã của O1, H1, J2 quy định nguyên văn một dòng mã, để lệnh `sed` của sinh viên chạy đúng. Nếu buộc phải viết khác thì sửa luôn lệnh trong task đột biến và thử lại trên bản sao tạm.

- **Cô lập test Kafka**: các lớp test của một module dùng chung nhóm bên nhận, nên hai ngữ cảnh Spring cùng nghe một Kafka sẽ giành partition của nhau. Lớp nào của 015 bật bộ nghe (`spring.kafka.listener.auto-startup=true`) với Kafka thật thì phải có:
  - **container Kafka riêng** từ `KafkaTestSupport.newContainer()`, không dùng `shared()` hay `pausable()`;
  - `@DirtiesContext`, để ngữ cảnh đóng ngay sau lớp;
  - **container đóng sau lớp đó**, để không tích container khi chạy cả module. Khai báo container thành bean của `@TestConfiguration` trong lớp test, `destroyMethod = "stop"`: Spring dừng bộ nghe trước, dừng container sau. Không dừng trong `@AfterAll`, vì hàm này chạy trước khi `@DirtiesContext` đóng ngữ cảnh.

  Áp cho T013, T017, T038, T053, T054, và cho T020, T041, T066 nếu có ca đi qua Kafka thật.
- **Ghi đè địa chỉ hạ tầng của lớp cơ sở** (Redis, PostgreSQL): dùng bean `DynamicPropertyRegistrar` như `restaurant-service/src/test/java/vn/giaodoan/restaurant/publicview/RedisDownTest.java`. `@DynamicPropertySource` ở lớp con không thắng được lớp cơ sở.

### Test viết sau mã

Các test dưới đây không thể thấy đỏ trước khi có mã, nên không theo quy tắc viết trước:

| Nhóm | Task | Bằng chứng thay cho lần đỏ đầu |
|---|---|---|
| Kiểm hành vi đã có, phải xanh ngay | T013, T022, T045 | T013 có đột biến K1 (T029). T022, T045 không có đột biến |
| Viết sau mã, có đột biến riêng | T053, T054 | H3 (T070), H6 (T073) |
| Viết sau mã, không có đột biến riêng | T017 đến T020, T038, T041, T055, T061 đến T066 | phải nêu trong báo cáo implement |

Với nhóm cuối, báo cáo implement ở T031, T042, T083 và tài liệu kết quả ở T082 phải nêu **từng test chưa từng thấy đỏ** và **bằng chứng thay thế**: đột biến nào trong danh sách cũng làm nó đỏ, hoặc khẳng định nào chứng tỏ test không rỗng (ví dụ số sự kiện đã xử lý, số lần script được gọi). Test đã đỏ trong lúc làm thì ghi lý do đỏ. Không ghi "đã thấy đỏ" khi chưa thấy.

### Quy trình ĐỘT BIẾN

1. Lấy mã băm tệp sẽ sửa: `tr -d '\r' < <tệp> | git hash-object --stdin`.
2. Sửa **đúng một chỗ**, lấy mã băm lúc đột biến.
3. Chạy test nêu trong task: phải **đỏ vì khẳng định**. Đỏ vì không biên dịch, hết giờ chờ hạ tầng hay lỗi khởi động thì không tính.
4. Hoàn nguyên **bằng sửa ngược**. Không dùng `git checkout`, `git restore`, `git stash`: mã chưa commit sẽ mất.
5. Mã băm phải bằng mã ở bước 1; chạy lại test phải xanh.
6. Ghi dòng "Kết quả" dưới task: tên test đỏ, số test và số trượt, ba mã băm (trước, lúc đột biến, sau). Test vẫn xanh lúc đột biến thì bổ sung test rồi làm lại.

Không chạy hai đột biến cùng lúc, và không chạy test khác trong lúc đang có đột biến.

---

## Phase P1: Đơn Flash Sale được tạo từ lượt giữ (US1)

**Mục tiêu**: khách giữ suất xong thì có đúng một đơn Flash Sale chờ thanh toán, và theo dõi được bằng `GET /reservations/{id}`.

**Kiểm độc lập**: phần Independent Test của US1 trong spec; 18 kịch bản US1.

### P1a: order-service tạo đơn

- [X] T001 [US1] Tắt in nội dung thông điệp khi gửi Kafka lỗi ở order-service. Viết `<otest>/config/KafkaProducerListenerTest.java` trước: gửi một bản ghi có chuỗi đánh dấu, cho gửi lỗi, nhật ký không được có chuỗi đó. Bắt nhật ký bằng `OutputCaptureExtension` (`LogCapture` tới T002 mới có). Rồi thêm `<omain>/config/KafkaProducerConfig.java` với bean `ProducerListener` là `LoggingProducerListener`, `setIncludeContents(false)`, như `<fmain>/config/KafkaProducerConfig.java`. (D231, FR-403)
- [X] T002 [P] [US1] Công cụ test của order-service: sao `<ftest>/support/LogCapture.java` sang `<otest>/support/LogCapture.java`; tạo `<otest>/support/FlashSaleEventFixtures.java` dựng `FlashSaleReserved` đủ 23 trường theo mục 2 của `specs/014-fs-giu-suat/contracts/flashsale-reserved-event.md`, cho đổi từng trường, tên, số điện thoại và địa chỉ là chuỗi đánh dấu. (FR-403, FR-405)
- [X] T003 [P] [US1] Cấu hình: viết `<otest>/config/FlashSaleOrderPropertiesTest.java` trước (mặc định; giá trị sai không khởi động; W + I > 15 giây không khởi động), rồi tạo `<omain>/config/FlashSaleOrderProperties.java` và thêm khối `app.flashsale-order` vào `<ores>/application.yml` theo mục 1 của [config-delta.md](contracts/config-delta.md). (D226, D242, FR-401)
- [X] T004 [US1] Ánh xạ: viết `<otest>/order/FlashSaleOrderMappingTest.java` trước (đơn Flash Sale lưu và đọc lại đúng mã giữ chỗ, `original_price`; đơn thường vẫn ghi `NULL` ở cả hai cột), rồi sửa `<omain>/order/Order.java` (ánh xạ `flash_sale_reservation_id`, hàm tạo riêng) và `<omain>/order/OrderItem.java` (ánh xạ `original_price`, ràng buộc cơ sở dữ liệu `original_price >= unit_price`). Hàm tạo của đơn thường không đổi. (D228, FR-104, FR-105)
- [X] T005 [US1] Sự kiện: viết `<otest>/outbox/OrderEventReservationIdTest.java` trước (cả năm loại sự kiện: đơn Flash Sale có `reservationId`; đơn thường có **đúng tập khóa** của hợp đồng 008, không có khóa `reservationId`), rồi sửa phần chung của `<omain>/outbox/OrderEventWriter.java`. (D224, FR-120, FR-404)
- [X] T006 [P] [US1] Đọc sự kiện: viết `<otest>/flashsale/FlashSaleReservedEventTest.java` trước (bảng từng trường thiếu, sai kiểu, quá dài theo mục 3 của [flashsale-events-consumer.md](contracts/flashsale-events-consumer.md); thông báo lỗi chỉ có tên trường), rồi tạo `<omain>/flashsale/FlashSaleReservedEvent.java`. Lớp có một hàm duy nhất xét hết hạn, `expiredAt(now)`, đúng khi `expiresAt <= now`. (FR-103, FR-109, FR-403)
- [X] T007 [P] [US1] Test `<otest>/flashsale/FlashSaleOrderCreateTest.java`: kịch bản US1-1, 2, 3, 4, 18. Khẳng định mọi cột của đơn theo [data-model.md](data-model.md) mục 1, đúng một dòng món, tổng 75.000 với giá sale 30.000 × 2 và phí 15.000, mốc lịch sử `SYSTEM` không có mã tác nhân, giỏ hàng không đổi, đúng một `OrderCreated`; quán tạm nghỉ, món hết hàng, bị gỡ hoặc xóa mềm vẫn tạo đơn; quán không có trong kết quả tra là "lỗi khác". Hai edge case: quán **đổi phí giao** sau khi khách giữ suất thì đơn dùng phí tra lúc tạo đơn; quán **đổi tên quán, tên món, giá, ảnh** (máy chủ giả trả giá trị khác sự kiện) thì đơn vẫn theo sự kiện. (FR-104 đến FR-108, D228)
- [X] T008 [P] [US1] Test `<otest>/flashsale/FlashSaleOrderDeadlineTest.java`: kịch bản US1-7, 8. Hạn bằng bây giờ, sớm hơn 1 mili giây, muộn hơn 1 mili giây; hạn trôi qua trong lúc tra phí giao (máy chủ giả trả chậm bằng `delayMillis`, test tiến `MutableClock` sau khi `requestCount()` tăng). Không có đơn, không có `OrderCreated`, không lỗi. (FR-103, SC-002, D225)
- [X] T009 [P] [US1] Test `<otest>/flashsale/FlashSaleOrderDuplicateTest.java`: kịch bản US1-5, 6. Cùng `eventId`; khác `eventId` cùng mã giữ chỗ. Đếm **toàn bộ** bảng `orders`, không lọc theo mã giữ chỗ. Ca đua có điều khiển: một kết nối riêng giữ lượt chèn đơn cùng mã giữ chỗ chưa commit, service chờ ở ràng buộc duy nhất, kết nối đó commit, kết quả là bỏ qua và có dấu đã xử lý. Commit ngay khi `pg_stat_activity` cho thấy service đang chờ khóa, vì `lock_timeout` chỉ 3 giây. Bọc lời gọi service bằng `assertThatCode(...).doesNotThrowAnyException()`, để đột biến O2 đỏ vì khẳng định. Trùng mã đơn thì lấy mã mới, tối đa 3 lần thử lại. Sự kiện trùng không gọi `order-lookup`, không tốn mã đơn. Hai ca **không** phải trùng: **một khách giữ nhiều món cùng phiên** thì mỗi lượt giữ một đơn; cùng khách, cùng món, **lượt giữ mới** sau khi đơn cũ đã hủy thì có đơn thứ hai, đơn cũ không đổi (US2-16, phần order-service). (FR-101, FR-102, FR-210, D225, D227)
- [X] T010 [P] [US1] Test `<otest>/flashsale/FlashSaleOrderTimeBudgetTest.java`: ba tham số thời gian có đúng giá trị trong giao dịch và trở lại như cũ ở giao dịch sau trên cùng kết nối; quá ngân sách W thì hoàn tác toàn bộ, kể cả dấu đã xử lý. **Ca chứng minh đã flush**: tạo `FlashSaleOrderWriter` với đồng hồ của test; tại lần đọc đồng hồ của bước kiểm ngân sách, dùng `JdbcTemplate` trên chính kết nối của giao dịch để đếm, phải thấy đủ 1 đơn, 1 dòng món, 1 mốc lịch sử và 1 dòng outbox `OrderCreated`. (D225 bước 11 và 12, D226)
- [X] T011 [US1] Tạo `<omain>/flashsale/FlashSaleOrderWriter.java`: phần trong giao dịch, bước 8 đến 12 của D225. Kiểm trùng bằng `event.reservationId()`; ngay trước khi tạo đơn có **dòng mốc**, duy nhất trong tệp: `UUID reservationId = event.reservationId();` và đơn được tạo với biến này. Gọi `flush()` trước khi kiểm ngân sách. Đổi vi phạm `uq_orders_reservation`, `uq_orders_code` thành hai ngoại lệ lồng trong lớp này: `DuplicateReservationException`, `DuplicateOrderCodeException`. Nhận biết bằng **một hàm riêng của lớp**: duyệt chuỗi nguyên nhân, lấy `getConstraintName()` của `ConstraintViolationException` (Hibernate) và so với hai tên đó. Hàm chỉ so tên ràng buộc; thông báo lỗi gốc không được đưa vào nhật ký hay ngoại lệ, và ngoại lệ mới không kèm `cause`. Ràng buộc khác thì để lỗi đi tiếp cho bên nhận làm sạch (D230). Không sửa `OrderWriter`. (D225 đến D228, FR-102, FR-103, FR-108)
- [X] T012 [US1] Tạo hai ngoại lệ đã làm sạch của D230, `<omain>/flashsale/FlashSaleDependencyUnavailableException.java` (phụ thuộc tạm thời) và `<omain>/flashsale/FlashSaleEventFailedException.java` (lỗi khác); rồi tạo `<omain>/flashsale/FlashSaleOrderService.java`: bước 1 đến 6 của D225, gọi `IdempotentEventProcessor.process`, chạy lại một lần khi trùng mã giữ chỗ và tối đa 3 lần khi trùng mã đơn. T007 đến T010 xanh. (FR-101 đến FR-109, D230)
- [X] T013 [US1] Test đặc trưng `<otest>/event/PaymentEventsErrorHandlingTest.java` (`kafka`), viết và chạy **xanh trước** khi thêm bên nhận mới: bộ chứa `order-payment-events` dùng đúng bean `paymentEventsErrorHandler`; lỗi tạm thời được thử đúng 3 lần, cách nhau 1 giây, rồi vào `payment-events.order-service.DLT`. Lấy bean **theo tên** từ `ApplicationContext`, không tiêm theo kiểu `CommonErrorHandler`: ở đột biến K1 có hai bean, tiêm theo kiểu sẽ lỗi khởi động thay vì đỏ vì khẳng định. Theo quy ước "Cô lập test Kafka", vì khoảng thử lại 1 giây khác hai lớp test cũ của `payment-events`. (D229, FR-404)
- [X] T014 [P] [US1] Test `<otest>/flashsale/FlashSaleOrderRetryTest.java`: kịch bản US1-16, 17.
  - restaurant-service trả 503, treo, mạch mở, và Redis lỗi khi lấy mã đơn: phụ thuộc tạm thời, khoảng chờ cấu hình, không giới hạn số lần; phục hồi trước hạn thì có đúng một đơn; quá hạn thì bỏ qua.
  - Lỗi khác có tối đa 3 lần, gồm ca **hết 9.999 mã đơn trong ngày** (đặt sẵn bộ đếm `order:code-seq:<ngày>` là 9999): không có đơn. Đổi loại lỗi giữa chừng thì bộ đếm tạo lại.
  - Số lần thử và khoảng chờ kiểm trên **bộ xử lý lỗi thật**, lấy từ registry: `getListenerContainer("order-flashsale-events")`, ép về `AbstractMessageListenerContainer`, gọi `getCommonErrorHandler()`. Không dựng bản sao trong test, nếu không đột biến O6 sẽ sống sót.
  - Redis lỗi: **container Redis riêng của lớp này**, tạm dừng rồi chạy tiếp (pause, unpause), lớp tự xóa sạch trước mỗi ca và đóng nó sau lớp; `@DirtiesContext`. Không tạm dừng Redis chung của `OrderIntegrationTest`.
  - Ngoại lệ ném ra là một trong hai lớp ở T012, không có `cause` và không có chuỗi đánh dấu, kể cả với lỗi "Failing row contains".

  (FR-111, FR-403, D230)
- [X] T015 [US1] Tạo `<omain>/config/FlashSaleEventConsumerConfig.java`: factory `flashSaleEventsContainerFactory` cấu hình qua `ConcurrentKafkaListenerContainerFactoryConfigurer`, bộ xử lý lỗi tạo bằng một hàm mức gói **không** có `@Bean`, `setBackOffFunction` theo D230, khai báo topic `flashsale-events` và `flashsale-events.order-service-flashsale.DLT` với 3 partition. Không sửa `PaymentEventConsumerConfig`. (D229, D230)
- [X] T016 [US1] Tạo `<omain>/flashsale/FlashSaleEventListener.java`: mã `order-flashsale-events`, nhóm `order-service-flashsale`, tham số `ConsumerRecord`, làm sạch mọi lỗi trước khi ném, thành một trong hai ngoại lệ ở T012. T013 vẫn xanh, T014 xanh. (D229, D230, FR-109, FR-403)
- [X] T017 [US1] Test `<otest>/flashsale/FlashSaleEventConsumerKafkaTest.java` (`kafka`): kịch bản US1-9, 10. Topic đã có sẵn `FlashSaleSessionStarted` và lượt quá hạn trước khi bộ nghe chạy; thông điệp hỏng vào topic thông điệp hỏng ngay và các sự kiện sau vẫn được xử lý; trùng mã giữ chỗ không vào topic đó; phụ thuộc hỏng quá 3 lần thử vẫn không vào topic đó. **Lượt sau trong cùng partition quá hạn khi chờ (A12)**: hai lượt giữ gửi vào cùng một partition, lượt đầu gặp restaurant-service 503, tiến `MutableClock` qua hạn của lượt sau rồi cho phục hồi; lượt đầu có đơn, lượt sau không có đơn và không vào topic thông điệp hỏng. Theo quy ước "Cô lập test Kafka"; container riêng cũng cần để topic có sẵn dữ liệu trước khi bộ nghe chạy. Thêm `<otest>/flashsale/FlashSaleEventConsumerStartupTest.java`, **một ca, một ngữ cảnh**: Kafka và Redis cùng trỏ tới cổng không có ai nghe, bộ nghe bật, service vẫn khởi động và `GET /orders` vẫn trả `200`; `@DirtiesContext`. (FR-101, FR-103, FR-109, FR-111, FR-406)
- [X] T018 [US1] Test `<otest>/flashsale/FlashSaleOrderConcurrencyTest.java` (`concurrency`): một lượt giữ gửi 50 lần, trộn cùng và khác `eventId`, chia cho hai bộ đối tượng xử lý, lặp 20 lượt; mỗi lượt đúng một đơn và một `OrderCreated`. (SC-001, FR-101)
- [X] T019 [US1] Test `<otest>/flashsale/FlashSaleOrderPaymentFlowTest.java`: kịch bản US1-14. Đơn Flash Sale qua `PaymentCompleted`, `PaymentFailed`, quá hạn thanh toán, khách hủy sau khi đã trả; kết quả giống đơn VNPay thường, sự kiện hủy có `reservationId`. Thêm `<otest>/flashsale/FlashSaleOrderViewsTest.java` cho A3: đơn Flash Sale có trong `GET /orders` và `GET /orders/{id}` của khách; chưa trả tiền thì không có trong `GET /merchant/orders/pending`, sau `PaymentCompleted` thì có, sau khi quán xác nhận thì có trong `GET /merchant/orders/in-progress`. Tập khóa của phần tử danh sách khách, chi tiết đơn và phần tử danh sách quán **bằng đúng** tập khóa của đơn thường, không có `reservationId` hay `orderType`. (FR-110, FR-120, A3)
- [X] T020 [US1] Test `<otest>/flashsale/FlashSaleOrderLogLeakTest.java`: chạy ca thành công, trùng, quá hạn, thông điệp hỏng, lỗi cơ sở dữ liệu, lỗi Feign, gửi vào topic thông điệp hỏng thất bại; nhật ký và header lỗi không có chuỗi đánh dấu nào. (SC-012, FR-403)
- [X] T021 [P] [US1] `docker-compose.yml`, chỉ khối `order-service`: thêm `ORDER_FS_RETRY_INTERVAL` kèm mặc định. Kiểm bằng `docker compose config -q`; không dựng container. (FR-401)
- [X] T022 [P] [US1] Test `<ptest>/event/FlashSaleOrderEventsTest.java`: `OrderCreated` và `OrderCancelled` của đơn `FLASH_SALE` có `reservationId` đi đúng nhánh VNPay của 011, kể cả hoàn tiền. Mã chính của payment-service không đổi. (FR-110, D224)
- [X] T023 [US1] **ĐỘT BIẾN O1 [SV]**: `<omain>/flashsale/FlashSaleOrderWriter.java`, ghi mã giữ chỗ ngẫu nhiên → `FlashSaleOrderDuplicateTest` ca khác `eventId` đỏ vì có 2 đơn thay cho 1. (SC-010: hai đơn cho một lượt giữ). Chạy trong Git Bash ở gốc repo:

  ```bash
  F=order-service/src/main/java/vn/giaodoan/order/flashsale/FlashSaleOrderWriter.java
  grep -c 'UUID reservationId = event\.reservationId();' "$F"        # phải in 1
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm trước
  # làm hỏng
  sed -i 's/UUID reservationId = event\.reservationId();/UUID reservationId = UUID.randomUUID();/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm lúc đột biến
  ./mvnw -pl order-service -am test -Dtest=FlashSaleOrderDuplicateTest -Dsurefire.failIfNoSpecifiedTests=false   # phải đỏ
  # trả lại
  sed -i 's/UUID reservationId = UUID\.randomUUID();/UUID reservationId = event.reservationId();/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # phải bằng mã băm trước
  ./mvnw -pl order-service -am test -Dtest=FlashSaleOrderDuplicateTest -Dsurefire.failIfNoSpecifiedTests=false   # phải xanh
  ```

  - Kết quả (2026-12-25, sinh viên chạy tay trong Git Bash): 4/7 đỏ. Ca chính `anotherEventIdForTheSameReservationMakesNoSecondOrderAndCostsNothing` (2 đơn thay cho 1); ba ca đỏ kèm theo: `anOrderForTheSameReservationCommittedByAnotherWriterDuringTheInsertIsSkipped`, `oneCustomerHoldingSeveralDishesOfASessionGetsOneOrderPerReservation`, `aNewReservationAfterTheOldOrderWasCancelledGetsASecondOrderAndTheOldOneStays`. Mã băm trước `1518af8570d171f183df24200534435b2638acbf`, đột biến `9b1e38c302e494491171e6e43d38dc75a10eee4e`, sau `1518af8570d171f183df24200534435b2638acbf`. Chạy lại xanh 7/7.

- [X] T024 [US1] **ĐỘT BIẾN O2**: `<omain>/flashsale/FlashSaleOrderService.java` bỏ nhánh chạy lại khi trùng `uq_orders_reservation` → `FlashSaleOrderDuplicateTest` ca đua có điều khiển đỏ ở khẳng định "không ném ngoại lệ". (FR-102)
  - Kết quả (2026-12-25): 1/7 đỏ: `anOrderForTheSameReservationCommittedByAnotherWriterDuringTheInsertIsSkipped`, ở `doesNotThrowAnyException`. Mã băm trước `0b95fd7b1f58f9f9c95fb1e4bc73d6920ad727dc`, đột biến `43dcf9a7017edec3b79088ba484b7bcacab0767a`, sau `0b95fd7b1f58f9f9c95fb1e4bc73d6920ad727dc`. Chạy lại xanh 7/7.
- [X] T025 [US1] **ĐỘT BIẾN O3**: `<omain>/flashsale/FlashSaleOrderWriter.java` bỏ kiểm hạn trong giao dịch → `FlashSaleOrderDeadlineTest` ca hạn trôi qua khi tra phí đỏ. (SC-010: đơn cho lượt quá hạn)
  - Kết quả (2026-12-25): 1/4 đỏ: `theDeadlinePassingDuringTheShippingFeeLookupCreatesNoOrder` (có đơn). Mã băm trước `1518af8570d171f183df24200534435b2638acbf`, đột biến `30d3b82ce88b93cc9f1936bfac9e5bb6459d942d`, sau `1518af8570d171f183df24200534435b2638acbf`. Chạy lại xanh 4/4.
- [X] T026 [US1] **ĐỘT BIẾN O4**: `<omain>/flashsale/FlashSaleReservedEvent.java`, `expiredAt` dùng `<` thay cho `<=` → `FlashSaleOrderDeadlineTest` ca đúng ranh giới đỏ. (SC-010: đơn cho lượt quá hạn)
  - Kết quả (2026-12-25): 1/4 đỏ: `anEventExpiringExactlyNowCreatesNoOrder`. Mã băm trước `251e112fdcda63711f364732bd6fa8c82baeaf47`, đột biến `db8fb1c43df5111fb31759d1a30caaee8548ab21`, sau `251e112fdcda63711f364732bd6fa8c82baeaf47`. Chạy lại xanh 4/4.
- [X] T027 [US1] **ĐỘT BIẾN O5**: `<omain>/flashsale/FlashSaleOrderWriter.java` bỏ kiểm ngân sách W → `FlashSaleOrderTimeBudgetTest` ca quá ngân sách đỏ. (D226)
  - Kết quả (2026-12-25): 3/4 đỏ: `goingOverTheBudgetRollsEverythingBackIncludingTheProcessedMark`; hai ca còn lại đỏ vì không còn lần đọc đồng hồ thứ hai để quan sát. Mã băm trước `1518af8570d171f183df24200534435b2638acbf`, đột biến `54f03abcec5696f98ec884ded300ace7cf3f5055`, sau `1518af8570d171f183df24200534435b2638acbf`. Chạy lại xanh 4/4.
- [X] T028 [US1] **ĐỘT BIẾN O6**: `<omain>/config/FlashSaleEventConsumerConfig.java`, phụ thuộc tạm thời cũng dùng mức 3 lần → `FlashSaleOrderRetryTest` đỏ ở khẳng định số lần thử trên bộ xử lý lỗi thật. (FR-111)
  - Kết quả (2026-12-25): 4/12 đỏ, gồm `theRealErrorHandlerRetriesADependencyFailureWithoutLimitAtTheConfiguredInterval` (bộ xử lý bỏ cuộc ở lần 3). Mã băm trước `a4f803f6a892e428bb6e438ab012045a97499cde`, đột biến `c5e7514df4b9f99b835df64e9f597153a2ee9669`, sau `a4f803f6a892e428bb6e438ab012045a97499cde`. Chạy lại xanh 12/12.
- [X] T029 [US1] **ĐỘT BIẾN K1**: `<omain>/config/FlashSaleEventConsumerConfig.java`, thêm `@Bean` vào hàm tạo bộ xử lý lỗi (tham số của hàm phải tiêm được) → `PaymentEventsErrorHandlingTest` đỏ ở khẳng định "bộ chứa dùng đúng bean `paymentEventsErrorHandler`", không phải vì lỗi khởi động. (D229)
  - Kết quả (2026-12-25): 2/2 đỏ ở khẳng định, gồm `theContainerUsesThePaymentEventsErrorHandlerBean` ("bộ chứa dùng đúng bean"); không lỗi khởi động. Mã băm trước `a4f803f6a892e428bb6e438ab012045a97499cde`, đột biến `15ec6271234818b18eca465138364f8190303c2b`, sau `a4f803f6a892e428bb6e438ab012045a97499cde`. Chạy lại xanh 2/2.
- [X] T030 [US1] **ĐỘT BIẾN E1**: `<omain>/outbox/OrderEventWriter.java`, đơn thường cũng có `reservationId` với giá trị `null` → `OrderEventReservationIdTest` đỏ. (FR-404)
  - Kết quả (2026-12-25): 1/2 đỏ: `everyEventOfAnOrdinaryOrderHasExactlyTheKeysOfContract008`. Mã băm trước `da49156b357741f96ce81c0d317b345fb42a60c2`, đột biến `46883a69cc02f557b56660af045ee6a49729e531`, sau `da49156b357741f96ce81c0d317b345fb42a60c2`. Chạy lại xanh 2/2.
- [X] T031 **⏸ ĐIỂM DỪNG GIỮA P1**: chạy toàn bộ test `order-service`, xong mới chạy `payment-service`; ghi số test và thời gian vào tệp này; đối chiếu US1-1 đến 10, 14, 16, 17, 18 và SC-001, SC-002; nêu test chưa từng thấy đỏ trong T017 đến T020 kèm bằng chứng thay thế; liệt kê tệp đã đổi theo tên. Báo sinh viên và **DỪNG trước khi sửa flashsale-service**. Commit gợi ý nếu sinh viên muốn tách: `feat(015): order-service tạo đơn Flash Sale từ lượt giữ (P1a)`.
  - Kết quả (2026-12-25): `order-service` 753 test, 0 trượt, 0 lỗi, 0 bỏ qua, 09:51 (kèm `event-consumer-common` 18/18); `payment-service` 626 test, 0 trượt, 0 lỗi, 3 bỏ qua (`VnpaySandboxManualTest`), 05:24. Mốc trước P1a: `order-service` 621 test, 36 lỗi ở năm lớp `OrderExpiry*` (thiếu bean `RestaurantLookupClient`), 1 lần; chạy lại riêng nhóm đó 36/36, lần chạy cuối xanh; nguyên nhân chưa xác định.
  - T023 (O1) sinh viên đã chạy tay sau P1a, đỏ rồi xanh lại; kết quả ghi dưới T023.
  - Nguyên nhân nghi ngờ của 36 lỗi ở mốc (chưa chứng minh): VS Code tự biên dịch Java vào `target/` trong lúc làm P1a (tệp `.class` đổi 0,6 giây sau khi sửa mã, Maven báo "Nothing to compile"). Sinh viên đã tắt; P1b chạy `clean test` ở lần đầu và ở cổng T042.
  - Chưa từng thấy đỏ trong T017 đến T020: `FlashSaleEventConsumerKafkaTest` ca 2 đến 5, `FlashSaleEventConsumerStartupTest`, `FlashSaleOrderPaymentFlowTest.paymentCompletedInTimeSendsTheOrderToTheRestaurant`, `FlashSaleOrderViewsTest` (2 ca), `FlashSaleOrderLogLeakTest` trừ ca lỗi cơ sở dữ liệu. Phép thử bổ sung đã thấy đỏ: US1-9 với `auto-offset-reset=latest`; `FlashSaleOrderConcurrencyTest` với O2; `FlashSaleOrderPaymentFlowTest` (3/4) với E1; ca lỗi cơ sở dữ liệu của LogLeak khi bật logger `org.hibernate.orm.jdbc.error=DEBUG`.

### P1b: flashsale-service gắn đơn vào lượt giữ

- [X] T032 [US1] Thêm module dùng chung: viết `<ftest>/build/EventConsumerBuildTest.java` trước (pom có `event-consumer-common`; Dockerfile chép mã nguồn của nó và build bằng `-am`), rồi sửa `flashsale-service/pom.xml` và `flashsale-service/Dockerfile`. `BuildWiringTest` giữ nguyên và phải xanh. (D232)
- [X] T033 [US1] Cấu hình bên nhận: thêm khối `spring.kafka.consumer`, `spring.kafka.listener`, `app.consumer.retry` vào `<fres>/application.yml` theo mục 2 của [config-delta.md](contracts/config-delta.md); thêm `spring.kafka.listener.auto-startup: false` vào `<ftres>/application-test.yml`. (D232, FR-401)
- [X] T034 [P] [US1] Test `<ftest>/orderevent/OrderEventHandlerTest.java`: kịch bản US1-11, 12 và từng dòng của hai bảng ở D233: `OrderCompleted` khi còn `RESERVED`; `OrderCreated` nhận lại không cảnh báo; lượt đã `RELEASED` không quay lại, có cảnh báo; mã đơn khác không ghi đè, có cảnh báo; không có lượt giữ thì cảnh báo. `sold_quantity` và Redis không đổi trong mọi ca. Đơn `FLASH_SALE` thiếu hoặc sai `reservationId`, `orderId`, hay thiếu `orderType` là thông điệp hỏng. Hành vi tạm của P1: `OrderCancelled` của đơn Flash Sale chỉ thêm dấu đã xử lý, lượt giữ, `sold_quantity` và Redis không đổi (T051 thay ca này). Kèm `<ftest>/support/OrderEventFixtures.java` dựng sự kiện theo [order-events-delta.md](contracts/order-events-delta.md). (FR-120 đến FR-123, D233)
- [X] T035 [P] [US1] Test `<ftest>/orderevent/NormalOrderEventsTest.java`: kịch bản US1-13. Năm loại sự kiện của đơn thường: bảng lượt giữ, bảng món và mọi khóa `fs:*` giống hệt trước, chỉ thêm dấu đã xử lý. (FR-124, SC-009)
- [X] T036 [US1] Tạo `<fmain>/orderevent/ReservationTransitions.java` (câu `UPDATE` có điều kiện của D233, gồm điều kiện `order_id` trống hoặc trùng) và `<fmain>/orderevent/OrderEventHandler.java`. Ở P1, `OrderCancelled` của đơn Flash Sale chỉ được ghi dấu và một dòng nhật ký. T034, T035 xanh. (FR-121 đến FR-124)
- [X] T037 [US1] Tạo `<fmain>/config/OrderEventConsumerConfig.java` (nạp `EventConsumerConfiguration`, một bean `CommonErrorHandler`, khai báo `order-events` và `order-events.flashsale-service.DLT` với 3 partition), `<fmain>/orderevent/OrderEventFailedException.java` ("lỗi khác" đã làm sạch, không kèm `cause`) và `<fmain>/orderevent/OrderEventListener.java` (nhóm `flashsale-service`, làm sạch lỗi). (D232, FR-403)
  - Bổ sung (2026-12-25, sinh viên duyệt; D230, D232): `OrderEventListener` và `FlashSaleEventListener` của order-service ghi một dòng `WARN` (mã giữ chỗ, `eventId`, tên lớp lỗi, SQLState) trước khi ném thông điệp hỏng hoặc "lỗi khác"; phụ thuộc tạm thời không ghi `WARN`. Test viết trước: `FlashSaleEventListenerLoggingTest`, `OrderEventListenerLoggingTest`.
- [X] T038 [US1] Test `<ftest>/orderevent/OrderEventConsumerKafkaTest.java` (`kafka`): đọc từ đầu topic, giao lại không xử lý hai lần, thông điệp hỏng vào topic thông điệp hỏng ngay và không chặn sự kiện sau, lỗi khác thử 3 lần. Theo quy ước "Cô lập test Kafka"; thêm hàm `newContainer()` vào `<ftest>/support/KafkaTestSupport.java` như bản của order-service, không đổi hàm cũ. Thêm `<ftest>/orderevent/OrderEventConsumerStartupTest.java`, **một ca, một ngữ cảnh**: Kafka và Redis cùng trỏ tới cổng không có ai nghe, bộ nghe bật, service vẫn khởi động và `GET /admin/sessions` vẫn trả `200`; `@DirtiesContext`; lớp này ghi đè `resetState()` để không xóa Redis. (FR-109, FR-120, FR-406)
- [X] T039 [P] [US1] Test `<ftest>/reservation/ReservationStatusApiTest.java`: kịch bản US1-15. Bốn trạng thái có đúng năm khóa; mã của khách khác, mã không tồn tại, mã sai dạng (kể cả dạng rút gọn `1-1-1-1-1`) cho cùng một thân `404 NOT_FOUND` trừ `traceId` và thời gian; `401`, `403`; Redis dừng vẫn trả lời được. `ReservationPathVariantsTest` và `ReservationControllerTest` giữ nguyên và phải xanh. (FR-125, D241)
- [X] T040 [US1] Tạo `<fmain>/reservation/ReservationStatusReader.java` và thêm `GET /reservations/{id}` vào `<fmain>/reservation/ReservationController.java` theo [reservation-status-api.md](contracts/reservation-status-api.md). Truy vấn lọc theo `id` và `customer_id`. (FR-125, D241)
  - Sửa ở đầu P2a (sinh viên duyệt): `GET /reservations/{id}` nằm ở controller riêng `<fmain>/reservation/ReservationStatusController.java`, tiêm `ReservationStatusReader` qua hàm tạo; `ReservationController` trở về đúng như trước P1b. Đường, phản hồi và test không đổi.
- [X] T041 [US1] Test `<ftest>/orderevent/OrderEventLogLeakTest.java`: sự kiện có chuỗi đánh dấu, gồm ca thông điệp hỏng và ca lỗi cơ sở dữ liệu; nhật ký không có chuỗi đó. (SC-012, FR-403)
- [X] T042 **⏸ CỔNG P1**: chạy lần lượt toàn bộ test `order-service`, `flashsale-service`, `payment-service`; ghi số test và thời gian; lập bảng 18 kịch bản US1 và SC-001, SC-002, SC-009, SC-012 với tên test; nêu test chưa từng thấy đỏ trong T017 đến T020, T038, T041 kèm bằng chứng thay thế. Liệt kê tệp theo tên và task [SV] còn mở. Nhắc: không dùng riêng bản P1 với dữ liệu cần giữ (plan, mục P1). **DỪNG, chờ sinh viên commit.** Commit gợi ý: `feat(015): tạo đơn Flash Sale từ lượt giữ và theo dõi lượt giữ (P1)`.
  - Kết quả (2026-12-26), `clean test` lần lượt từng module, mã do `javac` biên dịch: `order-service` 757 test, 0 trượt, 0 lỗi, 0 bỏ qua, 10:28; `flashsale-service` 745 test, 0 trượt, 0 lỗi, 0 bỏ qua, 09:00; `payment-service` 626 test, 0 trượt, 0 lỗi, 3 bỏ qua (`VnpaySandboxManualTest`), 06:03; `event-consumer-common` 18/18 ở mỗi lần. Không test chập chờn. Mốc `flashsale-service` trước P1b: 703 test, 08:08. Không khẳng định cũ nào đổi.
  - **Lần chạy dùng tệp `.class` do IDE biên dịch.** Java language server của VS Code tự biên dịch vào `target/` cho tới khi sinh viên đặt `java.autobuild.enabled = false` và Reload Window. Đã kiểm ở cả hai module: sửa một chú thích, chờ 15 giây, `.class` không đổi, Maven biên dịch lại, mã băm trở về.
    - P1b: lần xanh 19/19 của `OrderEventHandlerTest` và `NormalOrderEventsTest` (và các lần đỏ, xanh trước đó của T032 đến T036) không tính; đã chạy lại `clean test` 25/25 rồi chạy lại ở cổng này.
    - P1a: mọi lần chạy của T001 đến T031 bị nghi dùng `.class` của IDE. Toàn bộ test `order-service` và `payment-service` đã chạy lại sạch ở cổng này và xanh. Các đột biến O2 đến O6, K1, E1, O1 và các lần thấy đỏ của P1a **không** được chạy lại.
  - Đối chiếu US1 (kịch bản: test):
    | US1 | Test |
    |---|---|
    | 1 | `FlashSaleOrderCreateTest.anEventStillInTimeCreatesOneFlashSaleOrderWithEveryColumnOfTheDataModel` |
    | 2 | `FlashSaleOrderCreateTest.theOrderHasExactlyOneLineAtTheSalePriceKeepingTheOriginalPrice` |
    | 3 | `FlashSaleOrderCreateTest.theCartOfTheCustomerIsNotTouched` |
    | 4 | `FlashSaleOrderCreateTest.exactlyOneOrderCreatedIsWrittenWithTheReservationIdAndThePaymentDeadline` |
    | 5 | `FlashSaleOrderDuplicateTest.theSameEventDeliveredAgainMakesNoSecondOrderAndIsNotAnError` |
    | 6 | `FlashSaleOrderDuplicateTest.anotherEventIdForTheSameReservationMakesNoSecondOrderAndCostsNothing`, `anOrderForTheSameReservationCommittedByAnotherWriterDuringTheInsertIsSkipped`; `FlashSaleOrderConcurrencyTest` |
    | 7 | `FlashSaleOrderDeadlineTest.anEventExpiringExactlyNowCreatesNoOrder`, `anEventExpiredOneMillisecondAgoCreatesNoOrder` |
    | 8 | `FlashSaleOrderDeadlineTest.theDeadlinePassingDuringTheShippingFeeLookupCreatesNoOrder` |
    | 9 | `FlashSaleEventConsumerKafkaTest.eventsAlreadyInTheTopicAreReadFromTheStartAndSkippedWithoutBlocking` |
    | 10 | `FlashSaleEventConsumerKafkaTest.aBrokenMessageGoesToTheDeadLetterTopicAtOnceAndLaterEventsAreStillProcessed`; `FlashSaleReservedEventTest` |
    | 11 | `OrderEventHandlerTest.orderCreatedMovesAReservedReservationToOrdered` |
    | 12 | `OrderEventHandlerTest.orderCompletedMovesAnOrderedReservationToCompletedAndKeepsTheOrderedTime` |
    | 13 | `NormalOrderEventsTest.theFiveEventsOfANormalOrderOnlyAddTheProcessedMark` |
    | 14 | `FlashSaleOrderPaymentFlowTest` (4 ca) |
    | 15 | `ReservationStatusApiTest.everyStatusHasExactlyFiveKeys`, `anothersReservationAnUnknownIdAndAMalformedIdGetTheSameNotFound` |
    | 16 | `FlashSaleOrderRetryTest.restaurantServiceAnswering503IsRetriedUntilItRecoversAndThereIsExactlyOneOrder`, `aHangingRestaurantServiceIsRetriedAndThenSucceeds`, `anOpenCircuitIsATemporaryDependencyFailure`, `aRedisFailureWhenTakingTheOrderCodeIsATemporaryDependencyFailure` |
    | 17 | `FlashSaleOrderRetryTest.anOutageOutlastingTheReservationIsSkippedAndTheNextEventIsStillProcessed` |
    | 18 | `FlashSaleOrderCreateTest.theOrderIsStillCreatedWhenTheRestaurantOrTheDishChangedAfterTheReservation` |
    - SC-001: `FlashSaleOrderConcurrencyTest.fiftyConcurrentDeliveriesOfOneReservationMakeExactlyOneOrderEveryTime` (hai bản, 20 lượt). SC-002: `FlashSaleOrderDeadlineTest` (4 ca). SC-009: `NormalOrderEventsTest`. SC-012: `FlashSaleOrderLogLeakTest`, `OrderEventLogLeakTest`, hai lớp `*ListenerLoggingTest`.
  - Chưa từng thấy đỏ (T017 đến T020 xem dưới T031):
    - T038: `OrderEventConsumerKafkaTest` ca giao lại (bằng chứng: `handle` được gọi đúng 1 lần, `version` = 1) và ca thông điệp hỏng (hai giá trị có trong topic thông điệp hỏng, mỗi giá trị xử lý đúng 1 lần); `OrderEventConsumerStartupTest` (khẳng định bộ nghe đang chạy rồi mới gọi API). Phép thử đã thấy đỏ: ca đọc từ đầu với `auto-offset-reset=latest`; ca thử 3 lần với `max-attempts=2`.
    - T041: `OrderEventLogLeakTest` ca thành công (khẳng định nhật ký có dòng "Không có lượt giữ") và ca thông điệp hỏng (khẳng định 5 giá trị đã vào topic thông điệp hỏng). Ca lỗi cơ sở dữ liệu đỏ khi bật `org.springframework.jdbc.core=TRACE`.
    - Ngoài nhóm ngoại lệ, xanh ngay trước khi viết mã vì là khẳng định phủ định hoặc hành vi đã có: `FlashSaleEventListenerLoggingTest.aTemporaryDependencyFailureIsNotWarned`, `aProcessedMessageIsNotWarned`; `ReservationStatusApiTest.withoutAnIdentityItIs401AndWithAnotherRole403` (`RoleInterceptor` đã có luật).
  - Khác với task: `OrderEventConsumerConfig` (T037) viết trước khi T034, T035 xanh vì test cần bean của thư viện; `ReservationController` tiêm `ReservationStatusReader` qua phương thức `@Autowired`, giữ hàm tạo cũ cho `ReserveFaultInjectionTest`; thêm hai lớp `*ListenerLoggingTest` cho bổ sung `WARN`. Dockerfile mới chỉ được kiểm bằng `EventConsumerBuildTest`, chưa `docker build`.
  - Task [SV] còn mở (P2): T068 (H1), T075 (J2), T081 (smoke).
  - **Không dùng riêng bản P1 với dữ liệu cần giữ** (plan, mục P1): `OrderCancelled` chưa hoàn kho, chưa có job dự phòng, và ở flashsale-service mất kết nối cơ sở dữ liệu vẫn đi theo "lỗi khác" (3 lần rồi vào topic thông điệp hỏng) cho tới T052.

---

## Phase P2: Hoàn kho (US2)

**Mục tiêu**: đơn hủy hoặc không tạo được thì suất về kho đúng số lượng, đúng một lần.

**Kiểm độc lập**: phần Independent Test của US2 trong spec; 17 kịch bản US2.

### order-service và Gateway

- [X] T043 [P] [US2] Test `<otest>/flashsale/FlashSaleOrderLookupApiTest.java` theo [order-internal-api.md](contracts/order-internal-api.md): có đơn ở từng trạng thái, đơn đã hủy kèm lý do, không có đơn, trộn nhiều mã, mã lặp; mỗi mã hỏi có đúng một phần tử; `400` khi thiếu tham số, quá 50 mã, mã sai dạng; phản hồi chỉ có năm khóa của hợp đồng. (FR-112, D236)
- [X] T044 [US2] Tạo `<omain>/flashsale/FlashSaleOrderLookupController.java` và `<omain>/flashsale/FlashSaleOrderLookupReader.java` (một câu truy vấn cho cả lô). (FR-112, D236)
- [X] T045 [P] [US2] Gateway: thêm ca `/api/order-service/internal/flash-sale-orders` bị chặn với khách vãng lai, `CUSTOMER`, `ADMIN` vào `<gtest>/security/InternalPathsDeniedTest.java`. Không đổi khẳng định cũ, không đổi cấu hình Gateway. (FR-112)

### flashsale-service: hoàn kho theo sự kiện

- [X] T046 [US2] Cấu hình: viết `<ftest>/config/ReservationSweepPropertiesTest.java` (mặc định; ân hạn < 20 giây, lô > 50, nhịp ≤ 0 không khởi động) và `<ftest>/config/SchedulingPoolTest.java` (cỡ pool bằng 5 và ≥ số phương thức `@Scheduled`; đếm bằng cách quét lớp của mã chính trong `vn.giaodoan.flashsale`, vì profile test tắt mọi bộ lập lịch nên đếm trong ngữ cảnh sẽ ra 0; danh sách phải có đủ ba phương thức hiện có của `LifecycleScheduler` và `OutboxPublisher`) trước; rồi tạo `<fmain>/config/ReservationSweepProperties.java`, `<fmain>/config/OrderEventRetryProperties.java`; sửa `<fres>/application.yml` (`sweep`, `order-events.dependency-retry-interval`, pool 5, client Feign `order-service`) và `<ftres>/application-test.yml` (tắt job). Không thêm thành phần vào `FlashSaleProperties`. Không khai `resilience4j.circuitbreaker.instances`: mạch được tạo sớm sẽ làm `RestaurantLookupClientTest` đỏ, vì test đó khẳng định có đúng một mạch. (D240, D242, FR-401)
- [X] T047 [US2] Phân loại phụ thuộc: viết `<ftest>/release/DependencyFailureClassifierTest.java` trước, bảng ca: Redis không nối được, hết giờ, kết nối đứt, `RedisLoadingException`, `RedisBusyException` là không dùng được; lỗi lệnh khác thì không; không mở được giao dịch, không lấy được kết nối, SQLState `08*`, `57P*` là không dùng được; `57014`, `23514`, `40P01`, `55P03` thì không. Rồi tạo `<fmain>/release/DependencyFailureClassifier.java` và `DependencyUnavailableException.java`. (D232, D244, FR-209)
- [X] T048 [US2] Test `<ftest>/release/ReservationReleaseTest.java`, món có thêm lượt giữ của khách khác để `sold_quantity` không chạm ràng buộc:
  - US2-1: lượt 3 suất, đổi đủ cột theo [data-model.md](data-model.md) mục 2, `sold_quantity` và `fs:stock` thay đổi đúng 3, khách rời `fs:buyers`;
  - US2-3: hoàn lần hai không đổi gì ở cơ sở dữ liệu và Redis;
  - US2-4: từ `RESERVED`, ghi được mã đơn;
  - US2-10: mất `fs:stock` thì cơ sở dữ liệu vẫn đúng, khóa không được tạo lại; khách không còn trong `fs:buyers` thì vẫn commit, không cộng;
  - **phiên đã `ENDED`, chưa đối soát**: vẫn cộng lại Redis đủ số suất;
  - **mã đơn khác**: lượt `ORDERED` gắn đơn 412, hoàn kho theo đơn 999 thì mọi cột, `sold_quantity`, `fs:stock`, `fs:buyers` giữ nguyên, script không được gọi, có cảnh báo;
  - **thứ tự khóa**: kết nối khác đang giữ dòng món, đợi tới khi `pg_stat_activity` cho thấy hoàn kho đang chờ khóa, rồi `SELECT ... FOR UPDATE NOWAIT` trên lượt giữ phải thành công. Bọc câu này bằng `assertThatCode(...).doesNotThrowAnyException()`, để đột biến H4 đỏ vì khẳng định chứ không vì lỗi `55P03`.

  (FR-201 đến FR-205, SC-005, D234)
  - Sửa sau P2a: ca US2-3 (`aSecondReleaseChangesNothing`) thêm 3 suất của khách 503 (`sold_quantity` 8, `fs:stock` 2) và khẳng định số liệu trước kết quả trả về, để đột biến H1 đỏ vì khẳng định chứ không vì `ck_flash_sale_items_no_oversell`. H1 đã được sinh viên chạy tay ngày 2026-12-26, kết quả ghi dưới T068. `ReservationReleaseTest` 11, `OrderEventHandlerTest` 16, `OrderCancelledHandlerTest` 14: đều xanh.
- [X] T049 [US2] Tạo `<fmain>/release/ReservationReleaser.java` theo sáu bước của D234, chạy trong giao dịch của bên gọi. Điều kiện mã đơn nằm trong câu `UPDATE`. Kết quả câu `UPDATE` ở biến `changed`; **dòng mốc**, duy nhất trong tệp: `if (changed == 0) {`, nhánh này dừng trước khi giảm `sold_quantity` và gọi Redis. T048 xanh. (FR-201 đến FR-205, D234)
- [X] T050 [P] [US2] Test `<ftest>/orderevent/OrderCancelledHandlerTest.java`: US2-2 (bốn lý do hủy thành `ORDER_CANCELLED`, `PAYMENT_TIMEOUT` giữ nguyên), US2-3 (giao lại 10 lần, gồm khác `eventId`), US2-9, `cancelReason` thiếu hoặc lạ là thông điệp hỏng, mã đơn khác thì không đổi và có cảnh báo, đơn thường không đụng gì. **Khách mua lại rồi sự kiện hủy cũ đến lại**, cả cùng và khác `eventId`: lượt giữ mới, `sold_quantity`, `fs:stock`, `fs:buyers` không đổi. (FR-201, FR-207, FR-124)
- [X] T051 [US2] Nối `OrderCancelled` vào `<fmain>/orderevent/OrderEventHandler.java`, gọi `ReservationReleaser`. T050 xanh; cập nhật chú thích P1 ở T036; bỏ ca hành vi tạm của P1 trong `OrderEventHandlerTest` (T034), nay do T050 kiểm. (FR-201)
- [X] T052 [US2] Thử lại theo loại lỗi: viết `<ftest>/orderevent/OrderEventErrorPolicyTest.java` trước (phụ thuộc không dùng được: chờ theo cấu hình, không giới hạn; thông điệp hỏng: ngay; lỗi khác: 3 lần, cách 1 giây; đổi loại lỗi thì bộ đếm tạo lại), rồi sửa `<fmain>/config/OrderEventConsumerConfig.java` và `<fmain>/orderevent/OrderEventListener.java` dùng `DependencyFailureClassifier`. (FR-209, D232, D244)
  - Ghi chú từ P1b (bổ sung sinh viên duyệt, D232): `OrderEventListener` đang ghi `WARN` cho mọi lỗi trước khi ném. Khi thêm phân loại, lỗi phụ thuộc tạm thời **không** được ghi `WARN` mỗi lần thử; thêm ca tương ứng vào `OrderEventListenerLoggingTest`.
  - Bổ sung ở cổng P2 (sinh viên duyệt, 2026-12-26): kết nối đứt **giữa** giao dịch. `<ftest>/orderevent/OrderEventDisconnectTest.java` viết trước và đỏ: `OrderCreated` và `OrderCancelled` ra `OrderEventFailedException` (`lỗi=JpaSystemException, sqlState=-`), vì lỗi của lệnh hoàn tác thay mất lỗi gốc. Sửa `OrderEventListener` để giữ lỗi của handler; 3 ca xanh. Chưa phủ: đứt ở câu ghi dấu `processed_events` của `event-consumer-common` (xem tài liệu kết quả).
- [X] T053 [US2] Test `<ftest>/release/ReleaseRedisDownTest.java` (`kafka`): US2-13. Redis ngừng lâu hơn 3 lần thử: lượt giữ và `sold_quantity` chưa đổi, topic thông điệp hỏng trống; Redis trở lại thì hoàn đúng một lần. Theo quy ước "Cô lập test Kafka". (FR-209, SC-004)
- [X] T054 [US2] Test `<ftest>/release/ReleaseDatabaseDownTest.java` (`kafka`): cơ sở dữ liệu của service đi qua `TcpRelay`; chặn kết nối **ít nhất 15 giây** (ba lần thử mất khoảng 11 giây) rồi mở lại. Với `OrderCancelled` và `OrderCreated`: topic thông điệp hỏng trống, sau khi mở lại thì xử lý đúng một lần, số liệu khớp.
  - `<ftest>/support/TcpRelay.java`: thêm `block()` (đóng kết nối đang có, từ chối kết nối mới) và `unblock()`. Hàm cũ giữ nguyên; `cut()` đã chặn được nhưng không mở lại được.
  - `<ftest>/support/FlashSaleIntegrationTest.java`: thêm **đúng một** hàm `protected static String postgresJdbcUrl()` trả địa chỉ PostgreSQL. Không đổi khẳng định hay cấu hình nào khác của lớp này.
  - Service nối qua relay bằng bean `DynamicPropertyRegistrar`. Lúc đang chặn, test đọc bằng kết nối trực tiếp tới `postgresJdbcUrl()`, không dùng `jdbc` của lớp cơ sở. `@AfterEach` luôn gọi `unblock()`.
  - Theo quy ước "Cô lập test Kafka": nếu ngữ cảnh khác cùng nhóm nhận thay sự kiện thì đột biến H6 sống sót.

  (FR-209, D244)
  - Kết quả (P2a): số lần thử được đếm bằng `RetryListener` trên bộ xử lý lỗi thật. Spy trên `IdempotentEventProcessor` không đếm được, vì nó nằm ở đối tượng đích bên trong proxy giao dịch, mà khi cơ sở dữ liệu ngừng thì giao dịch không mở được.
- [X] T055 [US2] Test `<ftest>/release/ReleaseCommitFailureTest.java`: US2-17. Script đã cộng suất, commit lỗi bằng trigger hoãn tới lúc commit; lần thử lại không cộng thêm, số liệu cuối khớp. Thêm ca của A10 để ghi nhận: khách mua lại trước lần thử lại thì chỉ Redis lệch, tổng suất chưa hoàn không vượt tổng số suất. (FR-207, FR-209, A10)
  - Kết quả A10 (P2a; tổng 10 suất, khách 502 giữ 2, khách 501 giữ 3): sau lần commit lỗi, Redis còn 8, cơ sở dữ liệu còn `sold_quantity` 5.
    - Khách 501 mua lại **trọn vẹn** trước lần thử lại: nhận 409 (lượt cũ chưa `RELEASED` nên bị ràng buộc duy nhất từ chối), đường mua trả lại Redis. Sau lần thử lại: Redis 8, `sold_quantity` 2, không lệch.
    - Lần mua **đã trừ Redis nhưng chưa ghi cơ sở dữ liệu** khi lần thử lại chạy: lần mua được 201. Cuối cùng `sold_quantity` 5 (đúng bằng tổng chưa hoàn, không vượt 10), Redis 8 trong khi đúng ra là 5, `fs:buyers` chỉ còn 502. Chỉ Redis lệch, thừa đúng 3. Cửa sổ của A10 hẹp hơn câu chữ trong spec: chỉ xảy ra khi hai giao dịch chồng nhau.

> **Điểm dừng P2a (2026-12-26).** Xong: T043 đến T055, đột biến H2 đến H6 (T069 đến T073). Chưa làm: T056 đến T067, T068 (H1, sinh viên tự chạy), T074 trở đi.
>
> Cổng của lượt này, `clean test` lần lượt, đều xanh: `order-service` 773 test (kèm `event-consumer-common` 18), 09:32; `flashsale-service` 821 test (kèm `event-consumer-common` 18), 10:52; `api-gateway` 682 test, 1 bỏ qua (trong `InternalPathVariantsTest`), 03:56.
>
> Chập chờn: `ReleaseDatabaseDownTest` lỗi 1 lần ở bước dọn đầu test (Redis "Currently not connected", ngữ cảnh khởi động mất 118 giây, máy còn 1,8 GB RAM trống); chạy lại và chạy ở cổng đều xanh.

### flashsale-service: job dự phòng

- [X] T056 [US2] Test `<ftest>/release/OrderLookupTest.java` kèm `<ftest>/support/FakeOrderServer.java`: có đơn, không có đơn, mã vắng mặt, trạng thái lạ, `CANCELLED` thiếu lý do, thiếu mã đơn; `404`, `500`, treo, mạch mở, JSON hỏng, không nối được. Khẳng định câu trả lời cho **từng** mã và cờ "có hỏi tới được". `FakeOrderServer` có móc chạy ngay trước khi trả lời (T058 dùng), và được đăng ký trong chính lớp test cần nó, **không** ở `FlashSaleIntegrationTest`: `RestaurantLookupClientTest` khẳng định có đúng một Circuit Breaker. (D236, FR-206)
- [X] T057 [US2] Tạo `<fmain>/release/OrderLookupClient.java` (OpenFeign), `OrderAnswer.java` (`UNKNOWN`, `NOT_FOUND`, hoặc có đơn) và `OrderLookup.java`. Kết quả luôn có một câu trả lời cho mỗi mã; mã không có trong phản hồi là `UNKNOWN`. **Dòng mốc** trong nhánh bắt lỗi, duy nhất trong tệp: `return new Answers(answerAll(reservationIds, OrderAnswer.UNKNOWN), false);`. T056 xanh. (D236, FR-206)
- [X] T058 [US2] Test `<ftest>/release/ReservationSweepTest.java`: US2-5, 6, 7, 12, 15. Đúng ranh giới ân hạn và lệch 1 mili giây; có đơn ở từng trạng thái; đơn đã hủy theo từng lý do; `OrderCreated`, `OrderCancelled` đến sau job; lượt gắn đơn khác thì không đổi, có cảnh báo; nhiều hơn một trang; lượt lỗi vĩnh viễn ở đầu danh sách không chặn lượt sau, qua nhiều nhịp. **Đơn bị hủy giữa lúc job hỏi và lúc ghi, hai thứ tự**: `OrderCancelled` xử lý xong trong móc của `FakeOrderServer` rồi job mới ghi, thì job không đổi gì; job ghi `ORDERED` trước rồi `OrderCancelled` tới, thì sự kiện hoàn kho. Cả hai chỉ hoàn đúng một lần. (FR-206, FR-208, D237)
- [X] T059 [US2] Test `<ftest>/release/SweepOrderServiceDownTest.java`: US2-14. Mọi kiểu "không trả lời được" của T056 chạy nhiều nhịp liên tiếp: không lượt giữ, `sold_quantity` hay khóa Redis nào đổi. Order-service trở lại thì xử lý hết lượt tồn. Redis ngừng lúc hoàn kho thì dừng lượt, nhịp sau làm tiếp. (SC-014, FR-206, FR-209)
- [X] T060 [US2] Tạo `<fmain>/release/ReservationSweepService.java` (`runOnce(Instant)`, đi trang theo `(expires_at, id)`, hỏi ngoài giao dịch, mỗi lượt một giao dịch, xử lý hết câu trả lời của trang, **sau đó** mới dừng lượt nếu không hỏi tới được; dừng trước khi xử lý thì đột biến J2 sống sót) và `ReservationSweepScheduler.java` (`fixedDelay`, bật tắt bằng cấu hình). Trong `SchedulingPoolTest` (T046), nâng danh sách `@Scheduled` lên đúng 4 phương thức; pool vẫn 5. T058, T059 xanh. (D237, FR-206 đến FR-208)
- [X] T061 [US2] Test `<ftest>/release/SweepDoesNotDelayLifecycleTest.java`: order-service giả treo, job đang chờ, phiên vẫn mở và đóng ở nhịp của bộ lập lịch. (D240, FR-406)
- [X] T062 [US2] Test `<ftest>/config/TimingBudgetTest.java`: đọc `application.yml` của **cả hai** service, khẳng định ân hạn ≥ W + I + 15 giây, và SC-007 đúng theo số cấu hình. Chỉ đọc tệp của order-service, không sửa. (D226, SC-007)

### Đồng thời và bất biến

- [X] T063 [US2] Test `<ftest>/release/ReleaseRaceTest.java` (`concurrency`): US2-8. `OrderCancelled` với job, sự kiện khác `eventId`, hai bộ đối tượng xử lý; mỗi kịch bản lặp ít nhất 20 lần, lượt nhiều suất; hoàn đúng một lần ở cơ sở dữ liệu và Redis. (SC-003, FR-205, FR-207)
- [X] T064 [US2] Test `<ftest>/release/ReleaseVersusPurchaseRaceTest.java` (`concurrency`): US2-11, 16. Khách khác và chính khách đó mua lúc đang hoàn; Redis chậm trong khi có người mua cùng món (`CLIENT PAUSE` dưới 500 ms, vì thời hạn chờ lệnh là 500 ms). Không khóa chết, mã trả về nằm trong hợp đồng của 014, không vượt tổng số suất. (SC-005, FR-210, D235)
- [X] T065 [US2] Test `<ftest>/release/ResellInvariantTest.java` (`concurrency`): bán hết, hoàn, bán lại nhiều vòng, trộn sự kiện muộn và lặp, một đợt Redis ngừng rồi trở lại. Sau khi yên, bốn bất biến ở [data-model.md](data-model.md) mục 7 đúng. (SC-004, SC-005)
- [X] T066 [US2] Mở rộng `<ftest>/orderevent/OrderEventLogLeakTest.java` cho hoàn kho và job, gồm các ca lỗi Redis, cơ sở dữ liệu, Feign. (SC-012, FR-403)
- [X] T067 [P] [US2] `docker-compose.yml`, chỉ khối `flashsale-service`: thêm `FLASHSALE_ORDER_EVENTS_RETRY_INTERVAL`, `FLASHSALE_SWEEP_INTERVAL`, `FLASHSALE_SWEEP_GRACE` kèm mặc định. Kiểm bằng `docker compose config -q`. (FR-401)

### Đột biến P2

- [X] T068 [US2] **ĐỘT BIẾN H1 [SV]**: `<fmain>/release/ReservationReleaser.java`, đi tiếp cả khi không đổi được trạng thái → `ReservationReleaseTest` ca US2-3 đỏ vì `sold_quantity` giảm hai lần. (SC-010: hoàn kho hai lần). Chạy trong Git Bash ở gốc repo:

  ```bash
  F=flashsale-service/src/main/java/vn/giaodoan/flashsale/release/ReservationReleaser.java
  grep -c 'if (changed == 0) {' "$F"                                  # phải in 1
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm trước
  # làm hỏng
  sed -i 's/if (changed == 0) {/if (changed < 0) {/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm lúc đột biến
  ./mvnw -pl flashsale-service -am test -Dtest=ReservationReleaseTest -Dsurefire.failIfNoSpecifiedTests=false    # phải đỏ
  # trả lại
  sed -i 's/if (changed < 0) {/if (changed == 0) {/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # phải bằng mã băm trước
  ./mvnw -pl flashsale-service -am test -Dtest=ReservationReleaseTest -Dsurefire.failIfNoSpecifiedTests=false    # phải xanh
  ```

  - Kết quả (sinh viên chạy tay, 2026-12-26): `ReservationReleaseTest` 11 test, 2 trượt do khẳng định, 0 lỗi: `aSecondReleaseChangesNothing` (`sold_quantity` mong 5, được 2) và `aReservationBoundToAnotherOrderIsLeftAlone` (mong `false`, được `true`). Mã băm: trước `68f1c659c7d5fa49026bc6418c8afd12b3726256`, lúc đột biến `b70efef8bafd4da1ac4fc719fbec5ae454cbee0f`, sau `68f1c659c7d5fa49026bc6418c8afd12b3726256`; chạy lại 11/11 xanh.
  - Kiểm lại ở P2b (`ReservationReleaser.java` đã đổi vì thêm đường của job): `ReservationReleaseTest` 11 test, 2 trượt, 0 lỗi: `aSecondReleaseChangesNothing` (`sold_quantity` mong 5, được 2), `aReservationBoundToAnotherOrderIsLeftAlone` (mong `false`, được `true`). Mã băm: trước `8c6d56603e1c7e104e45e90ff781e68509684a43`, lúc đột biến `71d2d718c7e6379f77cf1ddeaa47de3d8ca3489c`, sau `8c6d56603e1c7e104e45e90ff781e68509684a43`. Trả lại rồi chạy 11/11 xanh.

- [X] T069 [US2] **ĐỘT BIẾN H2**: `<fmain>/release/ReservationReleaser.java` hoàn 1 suất thay cho `quantity` → `ReservationReleaseTest` ca 3 suất đỏ. (SC-010: hoàn sai số lượng)
  - Kết quả (P2a): sửa `row.getInt("quantity")` thành `1` lúc đọc lượt giữ đã khóa. `ReservationReleaseTest` 11 test, 5 trượt: `releasingAThreePortionReservationGivesBackExactlyThree` (`sold_quantity` mong 2, được 4), `aStillReservedReservationIsReleasedAndRecordsTheOrder`, `aLostStockKeyIsNotRecreatedAndTheDatabaseIsStillReleased`, `aCustomerNoLongerAmongTheBuyersIsCommittedWithoutGivingStockBack`, `anEndedButUnreconciledSessionStillGetsItsStockBack`. Mã băm: trước `68f1c659c7d5fa49026bc6418c8afd12b3726256`, lúc đột biến `8917191410ce05a6ee91b5e340eaf5818a5be26c`, sau `68f1c659c7d5fa49026bc6418c8afd12b3726256`.
  - Kiểm lại ở P2b (`ReservationReleaser.java` đã đổi vì thêm đường của job): `ReservationReleaseTest` 11 test, 6 trượt, 0 lỗi: năm ca ở P2a và thêm `aSecondReleaseChangesNothing` (ca này đã thêm suất của khách khác sau P2a). Mã băm: trước `8c6d56603e1c7e104e45e90ff781e68509684a43`, lúc đột biến `205a0cd44df932e9190714bb3058803271096918`, sau `8c6d56603e1c7e104e45e90ff781e68509684a43`. Trả lại rồi chạy 11/11 xanh.
- [X] T070 [US2] **ĐỘT BIẾN H3**: `<fmain>/release/ReservationReleaser.java` nuốt lỗi Redis rồi để commit → `ReleaseRedisDownTest` đỏ. (FR-209)
  - Kết quả (P2a): thêm `if (true) { return; }` ở đầu khối `catch` của lời gọi script. `ReleaseRedisDownTest` 1 test, 1 trượt: `redisDownForLongerThanThreeAttemptsLosesNothing` (trạng thái mong `ORDERED`, được `RELEASED` khi Redis còn ngừng). Mã băm: trước `68f1c659c7d5fa49026bc6418c8afd12b3726256`, lúc đột biến `632657f5f103fe37d87f051e78eaf05bcb58a13e`, sau `68f1c659c7d5fa49026bc6418c8afd12b3726256`.
  - Kiểm lại ở P2b (`ReservationReleaser.java` đã đổi vì thêm đường của job): `ReleaseRedisDownTest` 1 test, 1 trượt: `redisDownForLongerThanThreeAttemptsLosesNothing` (trạng thái mong `ORDERED`, được `RELEASED` khi Redis còn ngừng). Mã băm: trước `8c6d56603e1c7e104e45e90ff781e68509684a43`, lúc đột biến `a1106ba3c23e1f8d3e29e0f3cb5d146c7a09ceb1`, sau `8c6d56603e1c7e104e45e90ff781e68509684a43`. Trả lại rồi chạy 1/1 xanh.
- [X] T071 [US2] **ĐỘT BIẾN H4**: `<fmain>/release/ReservationReleaser.java` khóa lượt giữ trước dòng món → `ReservationReleaseTest` ca thứ tự khóa đỏ ở khẳng định "không ném ngoại lệ". (FR-203)
  - Kết quả (P2a): đổi chỗ câu khóa dòng món và câu khóa lượt giữ. `ReservationReleaseTest` 11 test, 1 trượt: `theItemRowIsLockedBeforeTheReservation` ở khẳng định "không ném ngoại lệ" (`could not obtain lock on row`). Mã băm: trước `68f1c659c7d5fa49026bc6418c8afd12b3726256`, lúc đột biến `b030f9946e2f5126a440c2789cf4c519de72911f`, sau `68f1c659c7d5fa49026bc6418c8afd12b3726256`.
  - Kiểm lại ở P2b (`ReservationReleaser.java` đã đổi vì thêm đường của job): `ReservationReleaseTest` 11 test, 1 trượt, 0 lỗi: `theItemRowIsLockedBeforeTheReservation` (`could not obtain lock on row`). Mã băm: trước `8c6d56603e1c7e104e45e90ff781e68509684a43`, lúc đột biến `080c44bc0c645ad55d5428741e66db0805e843e6`, sau `8c6d56603e1c7e104e45e90ff781e68509684a43`. Trả lại rồi chạy 11/11 xanh.
- [X] T072 [US2] **ĐỘT BIẾN H5**: `<fmain>/release/ReservationReleaser.java` bỏ điều kiện mã đơn trong câu `UPDATE` → `ReservationReleaseTest` ca mã đơn khác đỏ. (FR-201, D234)
  - Kết quả (P2a): thêm `OR TRUE` vào điều kiện mã đơn (giữ nguyên số tham số, để không đỏ vì lỗi SQL). `ReservationReleaseTest` 11 test, 1 trượt: `aReservationBoundToAnotherOrderIsLeftAlone` (mong `false`, được `true`). Mã băm: trước `68f1c659c7d5fa49026bc6418c8afd12b3726256`, lúc đột biến `72bdece3b43ee5fbed866595e1af0d98a8fb31ae`, sau `68f1c659c7d5fa49026bc6418c8afd12b3726256`.
  - Kiểm lại ở P2b (`ReservationReleaser.java` đã đổi vì thêm đường của job): `ReservationReleaseTest` 11 test, 1 trượt, 0 lỗi: `aReservationBoundToAnotherOrderIsLeftAlone` (mong `false`, được `true`). Mã băm: trước `8c6d56603e1c7e104e45e90ff781e68509684a43`, lúc đột biến `340db229e638ee2a5453c98b9c34fa943c4b0b80`, sau `8c6d56603e1c7e104e45e90ff781e68509684a43`. Trả lại rồi chạy 11/11 xanh.
- [X] T073 [US2] **ĐỘT BIẾN H6**: `<fmain>/release/DependencyFailureClassifier.java` coi mất kết nối cơ sở dữ liệu là lỗi khác → `ReleaseDatabaseDownTest` đỏ vì có bản ghi trong topic thông điệp hỏng. Vẫn xanh thì kiểm lại thời gian chặn (≥ 15 giây) và container Kafka riêng ở T054. (D244)
  - Kết quả (P2a): `isDatabaseUnavailable` luôn trả `false`. `ReleaseDatabaseDownTest` 1 test, 1 trượt: `anOutageLongerThanThreeAttemptsLosesNoEvent` ở khẳng định topic thông điệp hỏng trống (có bản ghi `OrderCreated`). Mã băm: trước `69475215b4c275ea665c265b4f091bc6fe35bcfc`, lúc đột biến `c00413fd5d359fdda17229371f56802ac90a12a3`, sau `69475215b4c275ea665c265b4f091bc6fe35bcfc`.
  - Sau cả năm đột biến (P2a), chạy lại `ReservationReleaseTest`, `ReleaseRedisDownTest`, `ReleaseDatabaseDownTest` một lượt: 13 test xanh. Mỗi đột biến đều có dòng biên dịch lại của Maven, không có "Nothing to compile".
- [X] T074 [US2] **ĐỘT BIẾN J1**: `<fmain>/release/ReservationSweepService.java` xử lý lượt có đơn như không có đơn → `ReservationSweepTest` ca US2-6 đỏ. (SC-010: job hoàn nhầm)
  - Kết quả (P2b): lượt có đơn đang sống hoặc đã hoàn tất bị đổi thành "không có đơn" ngay trước `switch`. `ReservationSweepTest` 25 test, 7 trượt, 0 lỗi: `aDueReservationWithALiveOrderIsBoundToItAndKeepsItsStock` (6 ca) và `theCancellationArrivingAfterTheSweepBoundTheOrderGivesTheStockBack`, đều ở khẳng định `sold_quantity`. Mã băm: trước `8f51cb8d767e8d1832385944923e1109634e435d`, lúc đột biến `6aec50bf24c0c2925ab71d52e043c70bd26c5daf`, sau `8f51cb8d767e8d1832385944923e1109634e435d`. Trả lại rồi chạy 25/25 xanh.
- [X] T075 [US2] **ĐỘT BIẾN J2 [SV]**: `<fmain>/release/OrderLookup.java`, lỗi khi hỏi thành "không có đơn" → `SweepOrderServiceDownTest` đỏ vì lượt giữ bị hoàn. (SC-010: "không hỏi được" thành "không có đơn"). Chạy trong Git Bash ở gốc repo:

  ```bash
  F=flashsale-service/src/main/java/vn/giaodoan/flashsale/release/OrderLookup.java
  grep -c 'new Answers(answerAll(reservationIds, OrderAnswer\.UNKNOWN), false)' "$F"   # phải in 1
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm trước
  # làm hỏng
  sed -i 's/new Answers(answerAll(reservationIds, OrderAnswer\.UNKNOWN), false)/new Answers(answerAll(reservationIds, OrderAnswer.NOT_FOUND), false)/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm lúc đột biến
  ./mvnw -pl flashsale-service -am test -Dtest=SweepOrderServiceDownTest -Dsurefire.failIfNoSpecifiedTests=false   # phải đỏ
  # trả lại
  sed -i 's/new Answers(answerAll(reservationIds, OrderAnswer\.NOT_FOUND), false)/new Answers(answerAll(reservationIds, OrderAnswer.UNKNOWN), false)/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # phải bằng mã băm trước
  ./mvnw -pl flashsale-service -am test -Dtest=SweepOrderServiceDownTest -Dsurefire.failIfNoSpecifiedTests=false   # phải xanh
  ```

  - Kết quả (sinh viên chạy tay, 2026-12-27): `SweepOrderServiceDownTest` 13 test, 7 trượt do khẳng định `sold_quantity`: `nothingChangesOverSeveralTicks` ở các ca `404`, `500`, `hang`, `broken-json`, `down`, `open-circuit` (mong 106, được 103) và `theBacklogIsClearedOnceOrderServiceIsBack` (mong 106, được 100). Thêm 1 lỗi hạ tầng **không tính**: `aRunThatCannotReachOrderServiceStopsAfterItsFirstPage`, Redis kết nối quá 500 ms ở bước chuẩn bị, nên ca này chưa được J2 chứng minh. Mã băm: trước `0027e08f80acf7302128fbb1b89e82b3502d35e3` (đo trước khi chạy, ngày 2026-12-26), lúc đột biến `e0fa26457949f294e41407c187942de4defe2cfc`, sau `0027e08f80acf7302128fbb1b89e82b3502d35e3`. Trả lại rồi chạy 13/13 xanh.

- [X] T076 [US2] **ĐỘT BIẾN J3**: `<fmain>/release/OrderLookup.java`, mã vắng mặt trong phản hồi thành `NOT_FOUND` → `SweepOrderServiceDownTest` ca thiếu mã đỏ. (D236)
  - Kết quả (P2b): giá trị mặc định của mã vắng mặt trong phản hồi đổi từ `UNKNOWN` thành `NOT_FOUND`. `SweepOrderServiceDownTest` 13 test, 1 trượt, 0 lỗi: `nothingChangesOverSeveralTicks` ca `absent` (`sold_quantity` mong 106, được 100). Mã băm: trước `0027e08f80acf7302128fbb1b89e82b3502d35e3`, lúc đột biến `55f7719ebdf21c76f76d393e20abefe5cc09e45b`, sau `0027e08f80acf7302128fbb1b89e82b3502d35e3`. Trả lại rồi chạy 13/13 xanh.
- [X] T077 [US2] **ĐỘT BIẾN J4**: `<fmain>/release/ReservationSweepService.java` bỏ ân hạn → `ReservationSweepTest` ca ranh giới đỏ. (FR-206)
  - Kết quả (P2b): câu đọc trang dùng `now` thay cho `now - grace`. `ReservationSweepTest` 25 test, 1 trượt, 0 lỗi: `onlyReservedReservationsPastTheGracePeriodAreLookedAt` (`sold_quantity` mong 118, được 115). Mã băm: trước `8f51cb8d767e8d1832385944923e1109634e435d`, lúc đột biến `1395744c74f198ce2e274c9158f1b54d24e2da41`, sau `8f51cb8d767e8d1832385944923e1109634e435d`. Trả lại rồi chạy 25/25 xanh.

### Smoke, tài liệu, cổng

- [X] T078 [US2] Viết `scripts/smoke-015.ps1`, bước 0 đến 8 và bước dọn của [quickstart.md](quickstart.md) mục 3, theo mẫu `scripts/smoke-014.ps1`. Bước 0 kiểm biến `SEED_PASSWORD`, `SMOKE_ADMIN_PASSWORD`, rồi chờ tối đa 180 giây tới khi Gateway gọi được cả năm service; không đủ thì thoát mã 2, chưa tạo dữ liệu nào. Tham số `-WaitOnly` chỉ chạy bước 0. Bước dọn hủy đơn còn sống trước, chờ lượt giữ `RELEASED`, rồi mới xóa lượt giữ: làm ngược thì `OrderCancelled` tới sau gây cảnh báo "không có lượt giữ". Không in mật khẩu, token, thông tin nhận hàng, nội dung thông điệp. Chỉ kiểm cú pháp, **không chạy**. (SC-006, SC-011)
- [X] T079 [P] Đưa delta vào hợp đồng gốc: `specs/008-order-service/contracts/outbox-events.md`, `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`, và phần `ROLLBACK`, hoàn kho của `specs/014-fs-giu-suat/contracts/redis-scripts.md`, `specs/013-fs-phien/contracts/redis-keys.md`. Phần đối soát của [redis-delta.md](contracts/redis-delta.md) để P3. (FR-120)
- [X] T080 [P] Viết `specs/015-fs-don-hoan-kho/giai-thich-kiem-thu.md`: cách kiểm, bảng yêu cầu → test → đột biến cho US1 và US2, cách chạy nhóm test nặng. (điều kiện 9)
- [X] T081 [US2] **SMOKE [SV]**, bước 0 đến 8 và bước dọn: **sinh viên tự chạy trong PowerShell 5.1** ở gốc repo, bằng khối lệnh ở [quickstart.md](quickstart.md) mục 3. Khối đó:
  1. kiểm `SEED_PASSWORD`, `SMOKE_ADMIN_PASSWORD`; chỉ sinh `VNPAY_HASH_SECRET` khi cửa sổ chưa có;
  2. dựng lại image `order-service`, `flashsale-service` và `api-gateway` (image `api-gateway` hiện có được dựng trước khi D223 của 014 vào mã), rồi `up -d` cả nhóm;
  3. chờ Gateway gọi được các service, rồi mới chạy `scripts/smoke-015.ps1`;
  4. bỏ `FLASHSALE_RESERVATION_HOLD` và `up -d` lại `flashsale-service`, **kể cả khi smoke trượt**.

  Sinh viên gửi lại kết quả để ghi vào T082, kèm commit và ngày dựng ba image. Chưa chạy thì ghi "chưa chạy". (SC-006, SC-007, SC-011)
  - Kết quả (sinh viên chạy tay, 2026-12-27):
    - Lần 1 trượt ở bước 1: Admin tạo phiên nhận `503 SERVICE_UNAVAILABLE`. Nhật ký `api-gateway`: `NotFoundException`, tức Gateway chưa thấy `flashsale-service` vì container vừa được dựng lại. Không phải lỗi mã 015; chưa tạo dữ liệu nào.
    - Lần 2, chờ container khỏe rồi chờ thêm 120 giây: **30/30 đạt**, 208 giây. SC-006: có đơn sau 3,6 giây. SC-007: `RELEASED` 40 giây sau hạn giữ chỗ, **chỉ là đường đơn hủy** vì `PAYMENT_TIMEOUT`. Đường job dự phòng (lượt không có đơn) không nằm trong smoke, chỉ có test tự động và `TimingBudgetTest`. SC-011 đạt. Hai topic thông điệp hỏng không tăng.
    - Commit của mã: `41b0429`. Ngày dựng image (`docker image inspect`, giờ UTC): `food-delivery-order-service` 2026-12-26T15:44:59Z, `food-delivery-flashsale-service` 2026-12-26T15:45:01Z, `food-delivery-api-gateway` 2026-12-26T15:44:53Z.
- [X] T082 Viết `specs/015-fs-don-hoan-kho/tinh-nang-015-ket-qua.md` (số test, đột biến kèm mã băm, số đo, kết quả smoke, hạn chế A10, A11, A12, D226, D235; test chưa từng thấy đỏ kèm bằng chứng thay thế; nêu rõ đối soát chưa làm) và cập nhật `docs/tien-do-thiet-ke-csdl.md`. Tài liệu phải đủ để dừng hẳn ở P2. Đồng bộ đặc tả use case:
  - **Sửa** `docs/dac-ta-use-case-chi-tiet.md`: ĐC-12 (dòng 52), ĐM-04 (dòng 66), ĐM-14 (dòng 75) ghi là đã chốt ở spec 015. Phần đối soát của ĐM-04 ghi là làm ở P3.
  - **Không sửa** `docs/dac-ta-use-case-chi-tiet-p4.md` và `-p5.md`; chỉ ghi vào tài liệu kết quả danh sách chỗ cần sửa, như mục 8 của `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`: p4 dòng 153 (UC17 bước 7); p5 dòng 134 (UC39 6a), 163 (UC16 bước 8), 174 (UC16 10a), 197 (UC40 bước 6), 203 (UC40 6a). Kiểm lại số dòng lúc ghi.

  (SC-010)
- [X] T083 **⏸ CỔNG P2**: chạy lần lượt toàn bộ test `order-service`, `flashsale-service`, `payment-service`, `api-gateway`, rồi ba module còn lại; ghi số test và thời gian; lập bảng 17 kịch bản US2 và SC-003, SC-004, SC-005, SC-010 (trừ đối soát), SC-012, SC-013, SC-014 với tên test; nêu test chưa từng thấy đỏ trong T055, T061 đến T066 kèm bằng chứng thay thế. Liệt kê tệp theo tên và task [SV] còn mở. **DỪNG, chờ sinh viên commit.** Commit gợi ý: `feat(015): hoàn kho Flash Sale khi đơn hủy hoặc không tạo được (P2)`.
  - Kết quả (2026-12-26, **cổng chưa đạt**, chưa tick): `order-service` 773, 11:03; `flashsale-service` 893, **1 trượt**, 14:27; `payment-service` 626 (3 bỏ qua), 06:31; `api-gateway` 682 (1 bỏ qua), 04:00; `discovery-server` 2, 00:35; `identity-service` 174, 01:36; `restaurant-service` 2424, 09:36. Test đỏ: `NormalOrderEventsTest.theFiveEventsOfANormalOrderOnlyAddTheProcessedMark`, khẳng định cũ, do đồng hồ ghim 2026-12-25T10:00Z. Bảng kịch bản, SC và test chưa từng thấy đỏ ở [tinh-nang-015-ket-qua.md](tinh-nang-015-ket-qua.md) mục 3 và 4. Chờ sinh viên quyết định.
  - Kết quả (2026-12-26, **cổng đạt**): sau khi sinh viên duyệt đổi đồng hồ ghim sang 2030 và sửa FR-209, `clean test` của `flashsale-service` 896 test, 0 trượt, 0 lỗi, 0 bỏ qua, 15:41 (kèm `event-consumer-common` 18/18). Sáu module kia không đổi mã, giữ kết quả ở dòng trên.

---

## Phụ thuộc

- **P1a**: T001 trước mọi task khác → T002–T006 → T007–T010 (test) → T011 → T012 → T013 → T014 → T015 → T016 → T017–T022 → đột biến T023–T030 → T031 (**dừng**).
- **P1b**: T032, T033 → T034, T035 → T036 → T037 → T038; T039 → T040; T041 → T042 (**dừng**).
- **P2**: cần P1 đã commit. T043 → T044; T045. T046, T047 → T048 → T049 → T050 → T051 → T052 → T053–T055. T056 → T057 → T058, T059 → T060 → T061, T062. T063–T066 cần T051 và T060. Đột biến T068–T077 sau T066. T078–T082 → T083 (**dừng**).
- US2 phụ thuộc US1. **MVP là hết P1b**, nhưng bản dùng được thật là hết P2.

**Làm song song được**: T002 và T003; T007 đến T010 (bốn tệp test khác nhau); T021 và T022; T034 và T035; T043 và T045; T079 và T080. Viết song song được, nhưng **không chạy** test hai module cùng lúc.

## Truy vết yêu cầu

| Yêu cầu | Task |
|---|---|
| FR-101, FR-102 | T009, T011, T012, T017, T018, T023, T024 |
| FR-103 | T006, T008, T011, T012, T017, T025, T026 |
| FR-104, FR-105, FR-106 | T004, T007, T011, T012 |
| FR-107 | T007, T012 |
| FR-108 | T007, T010, T011, T012 |
| FR-109 | T006, T012, T016, T017, T038 |
| FR-110 | T019, T022 |
| FR-111 | T012, T014, T015, T017, T028 |
| FR-112 | T043, T044, T045 |
| FR-120 | T005, T019, T032, T034, T037, T038, T079 |
| FR-121, FR-122, FR-123 | T034, T036 |
| FR-124 | T035, T036, T050 |
| FR-125 | T039, T040 |
| FR-201, FR-202 | T048, T049, T050, T051, T069, T072 |
| FR-203 | T048, T049, T071 |
| FR-204 | T048, T049 (script của 014 giữ nguyên) |
| FR-205 | T048, T049, T063, T068 |
| FR-206 | T056–T060, T074–T077 |
| FR-207 | T050, T055, T060, T063 |
| FR-208 | T058, T060 |
| FR-209 | T047, T052–T055, T059, T070, T073 |
| FR-210 | T009, T064 |
| FR-401 | T003, T021, T033, T046, T067 |
| FR-402 | quy ước "Không migration"; T083 kiểm lại |
| FR-403 | T001, T002, T006, T011, T012, T014, T016, T020, T037, T041, T066 |
| FR-404 | T005, T013, T029, T030 |
| FR-405 | T002 (dữ liệu test theo hợp đồng 014, không đổi hợp đồng) |
| FR-406 | T017, T038, T061 |
| FR-407 | quy ước "Test cũ"; T031, T042, T083 |
| A3 (danh sách và chi tiết đơn) | T019 |
| D226 (ngân sách ghi, ân hạn) | T003, T010, T027, T062 |
| D240 (bộ lập lịch) | T046, T060, T061 |
| Điều kiện 9 (giải thích kiểm thử) | T080 |
| SC-001, SC-002 | T018; T008 |
| SC-003, SC-004, SC-005 | T063; T053, T065; T048, T064, T065 |
| SC-006, SC-011 | T078, T081 (sinh viên chạy) |
| SC-007 | T062 (theo số cấu hình), T081 (đo) |
| SC-009 | T035 |
| SC-010 | T023, T025, T026, T068, T069, T074, T075, T082 (ghi kết quả); điểm "đối soát không phát hiện lệch" là D1 ở P3 |
| SC-012 | T020, T041, T066 |
| SC-013 | T083 |
| SC-014 | T059 |
| FR-301 đến FR-308, SC-008 | **chưa có task**: thuộc P3, lượt 2. Riêng việc mất khóa Redis khi hủy muộn (một phần FR-308) đã kiểm ở T048 |

### Edge case bổ sung sau analyze

| Edge case trong spec | Task |
|---|---|
| Quán đổi phí giao sau khi giữ suất | T007 |
| Quán đổi tên, giá, ảnh sau khi giữ suất | T007 |
| Hết 9.999 mã đơn trong ngày | T014 |
| Lượt sau trong cùng partition quá hạn khi chờ (A12) | T017 |
| Một khách giữ nhiều món cùng phiên | T009 |
| Khách mua lại, rồi sự kiện hủy cũ đến lại | T050 |
| Hủy đơn sau khi phiên `ENDED`, trước đối soát | T048 |
| Đơn bị hủy giữa lúc job hỏi và lúc ghi | T058 |

---

> **Lượt 2 (P3, US3, sau khi sinh viên commit P2): THÊM task vào cuối tệp này và đánh số tiếp từ T084. Không tạo lại tệp, không đổi số hay kết quả của task đã có.**

---

## Phase P3: Đối soát và dọn Redis khi đóng phiên (US3, lượt 2)

**Mục tiêu**: phiên đã kết thúc được đối soát đúng một lần; mỗi món một dòng `flash_sale_reconciliations`; khớp thì xóa khóa Redis, lệch thì giữ khóa và cảnh báo (FR-301 đến FR-308, SC-008).

**Kiểm độc lập**: phần Independent Test của US3 trong spec; 12 kịch bản US3; sáu dòng của bảng trường hợp đặc biệt ở D239.

**Điểm dừng duy nhất**: T114. Không commit, không `git add`.

### Quy ước thêm cho P3

- Gói mã `<fmain>/reconcile`, gói test `<ftest>/reconcile`. Viết tắt khác như ở mục [Quy ước](#quy-ước).
- **Được đổi đúng ba khẳng định cũ**: hai khẳng định ở `SchemaMigrationTest` (plan, mục "Test cũ cần đổi khẳng định") và danh sách tác vụ ở `SchedulingPoolTest` (T097). Gặp khẳng định cũ khác bị đỏ thì **dừng và hỏi**.
- **Không** thêm dependency, không thêm khóa Redis, không sửa order-service, `event-consumer-common`, `spec.md`. Cần lệch plan thì dừng và hỏi.
- **Đồng hồ test**: `NOW = Instant.parse("2030-01-03T05:00:00Z")`; khóa Redis hết hạn ở giờ tuyệt đối nên giờ ghim phải ở tương lai.
- **Dữ liệu test** không chạm ràng buộc `CHECK` nào, kể cả khi đang đột biến, để test đỏ vì khẳng định.
- **Thứ tự khẳng định**: khẳng định số liệu (dòng đối soát, khóa Redis, `reconciled_at`, `sold_quantity`) trước, kết quả trả về của lời gọi sau.
- **Mọi vòng chờ có giới hạn**: `CountDownLatch.await` và `Future.get` luôn có thời hạn; lớp test đua nhau có `@Timeout`.
- **Redis không đọc được khác khóa không tồn tại**: lỗi Redis thì không ghi gì; khóa không tồn tại thì theo bảng D239. Hai trường hợp có test riêng.
- Nhật ký chỉ gồm mã phiên, mã món, số lượng, tên lớp lỗi, SQLState. Ba cụm cố định để test và smoke tìm: `Đối soát lệch`, `Không đối soát được`, `Món chưa từng nạp`.

### V2 và cấu hình

- [X] T084 [US3] Sửa đúng hai khẳng định ở `<ftest>/SchemaMigrationTest.java` và chữ Javadoc đầu lớp: `flywayAppliedExactlyV1Successfully` đổi thành `flywayAppliedV1AndV2Successfully` (đúng 2 dòng lịch sử, phiên bản `1` rồi `2`, đều thành công); `theMigrationDirectoryHasOnlyV1` đổi thành `theMigrationDirectoryHasV1AndV2` (đúng `V1__init_schema.sql` và `V2__session_reconciled_at.sql`). Chạy, thấy hai ca đỏ. (FR-305)
  - Kết quả (2026-12-27): đỏ đúng hai ca (`flywayAppliedV1AndV2Successfully`, `theMigrationDirectoryHasV1AndV2`), xanh sau T086.
- [X] T085 [US3] Test mới `<ftest>/reconcile/ReconciliationMigrationTest.java`, kế thừa `FlashSaleIntegrationTest`: tạo một database trống riêng trong container PostgreSQL (địa chỉ từ `postgresJdbcUrl()`, tài khoản từ `spring.datasource.username` và `password`), chạy Flyway bằng mã với `locations = filesystem:../database/flashsale-service`, `target = 1`; ghi bốn phiên `ENDED`, `ACTIVE`, `SCHEDULED`, `CANCELLED` (khung giờ không chồng nhau vì `ex_flash_sale_sessions_overlap`; `CANCELLED` có `cancel_reason`), thêm một món và một lượt giữ cho phiên `ENDED`; rồi `migrate` tới bản mới nhất. Khẳng định: chỉ phiên `ENDED` có `reconciled_at`; các cột khác của bốn phiên, món và lượt giữ không đổi; `UPDATE` đặt `reconciled_at` cho phiên `ACTIVE` lỗi SQLState `23514`; chỉ mục `idx_flash_sale_sessions_unreconciled` tồn tại; `flash_sale_reconciliations` không có dòng nào do migration. Chạy, thấy đỏ. (D238, FR-305, US3-10)
  - Kết quả (2026-12-27): đỏ vì thiếu cột `reconciled_at`, xanh sau T086.
- [X] T086 [US3] Tạo `database/flashsale-service/V2__session_reconciled_at.sql`, **đúng nguyên văn** khối SQL ở [research.md](research.md) D238 (kể cả chú thích). Chạy T084, T085, thấy xanh. Không sửa tệp này nữa sau khi đã chạy trên database thật. Entity `FlashSaleSession` không ánh xạ cột mới. (D238)
  - Kết quả (2026-12-27): `V2` trích nguyên văn khối SQL của D238 (so lại bằng `diff`: khớp).
- [X] T087 [US3] Test `<ftest>/config/ReconciliationPropertiesTest.java`: mặc định `enabled=true`, `interval=30s`, `buffer=2m`, `batch-size=10`; `interval` không dương hoặc `batch-size < 1` thì lỗi; `buffer` nhỏ hơn `sweep.grace + sweep.interval + 30s` (mặc định 70 giây) thì lỗi, đúng bằng thì qua. Chạy, thấy đỏ. (FR-301, FR-401)
  - Kết quả (2026-12-27): đỏ ở mức không biên dịch được (chưa có lớp); xanh sau T088.
- [X] T088 [US3] `<fmain>/config/ReconciliationProperties.java` (`app.flashsale.reconcile.*`, được `@ConfigurationPropertiesScan` sẵn có nhặt) kèm hàm tĩnh kiểm `buffer` với `ReservationSweepProperties`; `<fres>/application.yml` thêm khối `reconcile` (`buffer: ${FLASHSALE_RECONCILE_BUFFER:2m}`); `<ftres>/application-test.yml` thêm `app.flashsale.reconcile.enabled: false`; `docker-compose.yml` thêm `FLASHSALE_RECONCILE_BUFFER: ${FLASHSALE_RECONCILE_BUFFER:-2m}` cho flashsale-service, kiểm bằng `docker compose config -q` (không in cấu hình). Pool lập lịch giữ 5. (config-delta mục 2 đến 4)
  - Kết quả (2026-12-27): bốn lớp `SchemaMigrationTest`, `ReconciliationMigrationTest`, `TimingBudgetTest`, `ReconciliationPropertiesTest` 13/13 xanh; `docker compose config -q` thoát 0.

### Test viết trước (khung rỗng)

- [X] T089 [US3] Khung rỗng `<fmain>/reconcile/ReconciliationService.java` có `public void runOnce(Instant now)` không làm gì. Thêm vào `<ftest>/support/ScriptSpyRedisTemplate.java`, không đổi hàm cũ: `beforeRollback(Runnable)`, `afterRollback(Runnable)` (chạy ngay sau khi script `ROLLBACK` thật trả về), `failDeleteWith(RuntimeException)` (ghi đè `delete(Collection<String>)`), và hàm gỡ mọi móc. Viết `<ftest>/reconcile/ReconciliationTestBase.java`: đồng hồ `NOW`, hàm dựng phiên `ENDED` (mặc định `end_at = NOW − H − khoảng đệm − 1 phút`), món đã nạp Redis bằng bộ nạp thật, lượt giữ kèm `sold_quantity`, `fs:stock`, `fs:buyers` đúng như đường mua để lại, hàm đọc dòng đối soát và `reconciled_at`; `@AfterEach` gỡ móc.
  - Kết quả (2026-12-27): khung rỗng, ba móc và `clearHooks` ở `ScriptSpyRedisTemplate`, `ReconciliationTestBase`. Thêm hàm `sessionRef` vào `FlashSaleIntegrationTest` vì hàm dựng `ActiveSession` là `protected`.
- [X] T090 [US3] Test `<ftest>/reconcile/ReconciliationTest.java`: (a) Independent Test của US3: món A (10 suất, lượt giữ còn tính 2 + 2 suất, 1 suất đã `RELEASED`) ra `(10, 6, 4, 0)`, món B ra `(5, 5, 0, 0)`, không còn khóa nào của phiên, khóa của phiên khác còn nguyên, `reconciled_at` có giá trị, không có cảnh báo; (b) lệch thiếu k suất và lệch thừa k suất trên Redis (k = 2): dòng ghi đúng `+2` và `−2`, có `Đối soát lệch` với mã phiên, mã món và ba con số, `sold_quantity`, lượt giữ, `total_quantity` không đổi, **mọi** khóa của cả phiên còn nguyên giá trị và hạn, kể cả món khớp; (c) món `REMOVED` vẫn được đối soát, món `PENDING` và `REJECTED` không có dòng; (d) chạy lại lần nữa: không thêm dòng. (US3-1, 2, 3, 5; FR-302, FR-303, FR-304; SC-008; đích của D1, D2, D3)
  - Kết quả (2026-12-27): trên khung rỗng 4/4 đỏ vì khẳng định.
- [X] T091 [US3] Test `<ftest>/reconcile/ReconciliationConditionsTest.java`: phiên `ACTIVE`, `SCHEDULED`, `CANCELLED` không được xét; `end_at = now − H − khoảng đệm` thì đối soát, lệch 1 ms về sau thì chưa; còn lượt `RESERVED` (kể cả đã quá hạn) hoặc còn lượt có `expires_at > now` thì chưa, khóa còn nguyên, phiên khác vẫn được xử lý; hơn `batch-size` phiên đang bị chặn không làm phiên đủ điều kiện đứng sau bị bỏ đói; US3-11 (lượt giữ sát giờ kết thúc, `OrderCancelled` tới trước mốc đối soát thì không tính vào `db_active_count`); US3-12 (hủy muộn sau đối soát: `RELEASED`, `sold_quantity` giảm đúng số, dòng đối soát không đổi, khóa không bị tạo lại). (US3-4, 11, 12; FR-301, FR-308)
  - Kết quả (2026-12-27): trên khung rỗng 6/6 đỏ vì khẳng định.
- [X] T092 [US3] Test `<ftest>/reconcile/ReconciliationSpecialCasesTest.java`, **bảy ca**, mỗi ca khẳng định dòng đối soát, khóa còn lại, `reconciled_at`, nhật ký, và lượt chạy sau không làm gì thêm. (US3-10, FR-304, FR-307)
  - Kết quả (2026-12-27): trên khung rỗng 7/7 đỏ vì khẳng định.

  | Ca | Dòng ở bảng D239 | Kết quả mong đợi |
  |---|---|---|
  | 1 | mất `fs:stock`, món đã từng có lượt giữ (mất cả `fs:item`) | không ghi dòng cho món đó; `Không đối soát được`; đánh dấu; khóa còn lại giữ nguyên; món khác của phiên vẫn có dòng |
  | 2 | mất `fs:stock`, chưa có lượt giữ nhưng `fs:item` còn | như ca 1 |
  | 3 | mất cả `fs:stock` và `fs:item`, chưa từng có lượt giữ | không ghi dòng; `Món chưa từng nạp` mức INFO; vẫn dọn và đánh dấu |
  | 4 | `fs:stock` không phải số nguyên | như ca 1 |
  | 5 | phiên không có món | không ghi dòng; xóa `fs:session`; đánh dấu |
  | 6 | phiên khớp chưa dọn xong (đã có dòng, `reconciled_at` trống) | dọn nốt, **không đọc lại số liệu** (đổi `fs:stock` trước khi chạy: không có dòng mới, không cảnh báo), đánh dấu |
  | 7 | phiên `ENDED` đã được `V2` đánh dấu (`reconciled_at` có sẵn) | không được chọn: không dòng, khóa không bị xóa |

- [X] T093 [US3] Test `<ftest>/reconcile/ReconciliationRestartTest.java`, `@Tag("concurrency")`: (a) xóa khóa lỗi sau khi đã ghi dòng (`failDeleteWith`): `reconciled_at` còn trống, khóa còn; bỏ lỗi rồi chạy lại: khóa mất, đánh dấu, số dòng không đổi; (b) hai bản, tất định: giữ khóa một dòng món bằng kết nối riêng để bản thứ nhất dừng giữa giao dịch đang khóa dòng phiên, gọi bản thứ hai thì trả về ngay mà không ghi gì; nhả khóa, mỗi món đúng một dòng; (c) hai luồng gọi `runOnce` cùng lúc, 20 lượt, phiên khớp lẫn phiên lệch: mỗi món đúng một dòng. (US3-6, 7; FR-305; đích của D5)
  - Kết quả (2026-12-27): trên khung rỗng 3/3 đỏ vì khẳng định.
- [X] T094 [US3] Test `<ftest>/reconcile/ReconciliationFailureTest.java`: (a) Redis tạm dừng: không dòng nào, `reconciled_at` trống; bỏ tạm dừng rồi chạy lại: đúng một dòng; (b) trigger trên `flash_sale_reconciliations` ném SQLState `57P01` khi `INSERT`: phân loại là cơ sở dữ liệu không dùng được (giữ lỗi gốc dù lỗi hoàn tác đè lên), dừng cả lượt chạy, không còn dòng ghi dở; (c) trigger ném SQLState `23514` cho riêng món của một phiên: phiên đó không đổi, phiên khác vẫn được đối soát; (d) nhật ký các ca trên không chứa thông điệp ngoại lệ hay giá trị khóa. (US3-8; FR-307; FR-403)
  - Kết quả (2026-12-27): trên khung rỗng 4/4 đỏ vì khẳng định.
- [X] T095 [US3] Test `<ftest>/reconcile/ReconcileVersusReleaseRaceTest.java`, `@Tag("concurrency")`, dùng `OrderCancelled` thật trên một lượt **`ORDERED` đã quá hạn** (lượt `RESERVED` sẽ bị điều kiện chờ chặn trước, làm test rỗng), `q = 2`. (a) Dừng hoàn kho **sau** khi `ROLLBACK` đã chạy, trước `COMMIT` (`afterRollback`), rồi chạy đối soát ở luồng khác; chờ tối đa 3 giây, nhả, chờ cả hai xong: dòng đối soát lệch 0. Không khóa dòng món thì dòng lệch `−2`. (b) Dừng **sau khi đã ghi cơ sở dữ liệu, chưa chạy `ROLLBACK`** (`beforeRollback`): sau khi chờ tối đa 3 giây, đối soát chưa ghi dòng nào; nhả thì dòng lệch 0. Không khóa dòng món thì dòng đã được ghi ngay lúc đang dừng. (c) 20 lượt cho hai bên chạy cùng lúc, không móc: luôn lệch 0, không khóa chết. (US3-9; FR-306; đích của D4)
  - Kết quả (2026-12-27): trên khung rỗng 3/3 đỏ vì khẳng định.
- [X] T096 [P] [US3] Test `<ftest>/reconcile/EndedSessionKeysTest.java`: phiên `ENDED` đã đối soát và giữ khóa vì lệch; gọi `LifecycleService.runOnce` ở nhiều mốc giờ (trong cửa sổ nạp của phiên khác, sau `end_at`): giá trị, thành viên `fs:buyers` và hạn của mọi khóa không đổi; phiên khớp đã dọn thì không khóa nào được nạp lại. Test này **xanh ngay** vì `LifecycleService` chỉ đụng khóa của phiên `SCHEDULED` và `CANCELLED`; đỏ thì dừng và hỏi. (FR-304)
  - Kết quả (2026-12-27): xanh ngay như dự kiến.
- [X] T097 [US3] `<ftest>/config/SchedulingPoolTest.java`: thêm `ReconciliationScheduler#sweep` vào danh sách (đúng 5 phương thức), pool vẫn 5. Test mới `<ftest>/reconcile/ReconcileDoesNotDelayLifecycleTest.java` theo mẫu `SweepDoesNotDelayLifecycleTest`: bật hai bộ lập lịch, giữ khóa dòng món để job đối soát bị chặn, phiên khác vẫn được mở và đóng đúng nhịp; thử một lần với `spring.task.scheduling.pool.size=1` và ghi lại là đỏ. Chạy, thấy `SchedulingPoolTest` đỏ. (FR-406, D240)
  - Kết quả (2026-12-27): `SchedulingPoolTest` và `ReconcileDoesNotDelayLifecycleTest` đỏ khi chưa có bộ lập lịch, xanh sau T101. Chạy thử với `-Dspring.task.scheduling.pool.size=1`: đỏ (phiên vẫn `SCHEDULED`).
- [X] T098 [P] [US3] `<ftest>/config/TimingBudgetTest.java`, chỉ thêm ca: khoảng đệm mặc định ≥ ân hạn + nhịp job dự phòng + 30 giây, và lớn hơn `payment-grace` cộng nhịp quét đơn quá hạn của order-service cộng nhịp phát outbox. Không đổi ca cũ. (D239)
  - Kết quả (2026-12-27): đỏ vì thiếu khóa `app.flashsale.reconcile.buffer`, xanh sau T088.

Sau T090 đến T095, chạy gói `reconcile` và ghi số ca đỏ. Ca nào xanh khi service còn rỗng thì ghi tên và lý do.

### Cài đặt

- [X] T099 [US3] `<fmain>/reconcile/ReconciliationRepository.java` (JDBC): trang phiên `status = 'ENDED' AND reconciled_at IS NULL AND end_at <= ?`, đi theo khóa `(end_at, id)`; khóa dòng phiên `FOR UPDATE SKIP LOCKED` kèm kiểm lại điều kiện; kiểm đã có dòng đối soát; đếm lượt `RESERVED` hoặc `expires_at > now`; khóa các dòng món `APPROVED`, `REMOVED` theo `id` bằng `FOR NO KEY UPDATE` **ở một câu riêng, chạy trước câu tính tổng** (gộp một câu thì tổng đọc theo ảnh chụp cũ); tổng `quantity` lượt chưa `RELEASED` theo món; chèn dòng (`checked_at = now` của đồng hồ service); đặt `reconciled_at` có điều kiện `IS NULL`. (D239 bước 1, 2)
  - Kết quả (2026-12-27): xong.
- [X] T100 [US3] `<fmain>/reconcile/ReconciliationService.java` theo D239: mỗi phiên một giao dịch; đọc `fs:stock` của mọi món bằng **một** `opsForValue().multiGet`, món thiếu số thì xét `hasKey(fs:item)` và có lượt giữ hay không; lệch hoặc mất khóa thì đặt `reconciled_at` trong cùng giao dịch; khớp thì sau `COMMIT` xóa `fs:session`, `fs:item`, `fs:stock`, `fs:buyers` của **mọi** món trong phiên bằng `redis.delete(Collection)` (không dùng `SessionKeyInvalidator` vì nó nuốt lỗi), rồi mới đặt `reconciled_at`. Giữ lỗi gốc khi hoàn tác giao dịch đè lên, như `ReservationSweepService`; Redis hoặc cơ sở dữ liệu không dùng được (`DependencyFailureClassifier`) thì dừng cả lượt chạy; lỗi khác thì bỏ phiên đó, sang phiên sau. Gọi kiểm `buffer` của T088 trong hàm tạo. **Dòng mốc của D1, viết đúng nguyên văn, chỉ một chỗ trong tệp**: `int redisRemaining = stockValue;`, với `item` là bản ghi có `item.total()`, hai biến `int activeCount`, `int stockValue` đã khai báo trước đó, và mọi phép tính sau dòng này dùng `redisRemaining`. (FR-301 đến FR-307)
  - Kết quả (2026-12-27): xong. Dòng mốc của D1 có đúng một lần.
- [X] T101 [US3] `<fmain>/reconcile/ReconciliationScheduler.java`: `@Scheduled(fixedDelayString = "${app.flashsale.reconcile.interval:30s}")` phương thức `sweep`, tắt bằng `app.flashsale.reconcile.enabled=false`, theo mẫu `ReservationSweepScheduler`. (D240)
  - Kết quả (2026-12-27): xong.
- [X] T102 [US3] Chạy `.\mvnw.cmd -pl flashsale-service -am test` với gói `reconcile`, `SchemaMigrationTest`, `SchedulingPoolTest`, `TimingBudgetTest`; xanh mới sang đột biến.
  - Kết quả (2026-12-27): gói `reconcile`, `SchedulingPoolTest`, `SchemaMigrationTest`, `TimingBudgetTest`, `ReconciliationPropertiesTest`: 43/43 xanh.

### Đột biến

Theo [Quy trình ĐỘT BIẾN](#quy-trình-đột-biến).

- [X] T103 [US3] **ĐỘT BIẾN D1 [SV]**: `<fmain>/reconcile/ReconciliationService.java`, ghi `redis_remaining` bằng tổng trừ chưa hoàn thay cho số đọc từ Redis → `ReconciliationTest` ca lệch k suất đỏ. (SC-010: đối soát không phát hiện lệch). Chạy trong Git Bash ở gốc repo:

  ```bash
  F=flashsale-service/src/main/java/vn/giaodoan/flashsale/reconcile/ReconciliationService.java
  grep -c 'int redisRemaining = stockValue;' "$F"                     # phải in 1
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm trước
  # làm hỏng
  sed -i 's/int redisRemaining = stockValue;/int redisRemaining = item.total() - activeCount;/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # mã băm lúc đột biến
  ./mvnw -pl flashsale-service -am test -Dtest=ReconciliationTest -Dsurefire.failIfNoSpecifiedTests=false   # phải đỏ
  # trả lại
  sed -i 's/int redisRemaining = item\.total() - activeCount;/int redisRemaining = stockValue;/' "$F"
  tr -d '\r' < "$F" | git hash-object --stdin                         # phải bằng mã băm trước
  ./mvnw -pl flashsale-service -am test -Dtest=ReconciliationTest -Dsurefire.failIfNoSpecifiedTests=false   # phải xanh
  ```
  - Kết quả (sinh viên chạy tay, 2026-12-27): `ReconciliationTest` 4 test, 1 trượt do khẳng định, 0 lỗi: `aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay` (mong dòng 10, 4, 4, lệch 2; được 10, 6, 4, lệch 0). Mã băm: trước `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, lúc đột biến `767aaa9c5b5746556bd897581b3707a0638a595f`, sau `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`; chạy lại 4/4 xanh.

- [X] T104 [US3] **ĐỘT BIẾN D2**: `<fmain>/reconcile/ReconciliationRepository.java` đếm số lượt giữ thay cho tổng `quantity` → `ReconciliationTest` đỏ. (FR-302)
  - Kết quả (2026-12-27): `ReconciliationTest` đỏ 3/4: `aMatchingSession…`, `aMismatch…`, `aRemovedItem…`. Mã băm trước `084c1cda92a883a07fddc1f8ea082946b0d88105`, đột biến `3380247e05dd8f063cf86e05c72efd3aa0e504c4`, sau `084c1cda92a883a07fddc1f8ea082946b0d88105`. Chạy lại xanh 4/4.
- [X] T105 [US3] **ĐỘT BIẾN D3**: `<fmain>/reconcile/ReconciliationService.java` dọn khóa cả khi phiên lệch → `ReconciliationTest` đỏ. (FR-304)
  - Kết quả (2026-12-27): `ReconciliationTest` đỏ 1/4: `aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay`, ở khẳng định khóa còn nguyên. Mã băm trước `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, đột biến `2d5a6ca56441b51bae43458f98598d86f7ebee4b`, sau `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`. Chạy lại xanh 4/4.
- [X] T106 [US3] **ĐỘT BIẾN D4**: `<fmain>/reconcile/ReconciliationRepository.java` bỏ `FOR NO KEY UPDATE` ở câu khóa dòng món → `ReconcileVersusReleaseRaceTest` ca (a) và (b) đỏ, ở cả ba lần chạy liên tiếp. (FR-306)
  - Kết quả (2026-12-27): ca (a) và (b) đỏ ở cả ba lần liên tiếp: (a) dòng `(10, 10, 2, -2)`, (b) dòng `(10, 8, 2, 0)` đã ghi khi hoàn kho còn dở. Ca 20 lượt đỏ thêm ở lần 1, xanh ở lần 2 và 3. Mã băm trước `084c1cda92a883a07fddc1f8ea082946b0d88105`, đột biến `9e79497c87ebe462f593692392dbdf9f230e07d6`, sau `084c1cda92a883a07fddc1f8ea082946b0d88105`. Chạy lại xanh 3/3.
- [X] T107 [US3] **ĐỘT BIẾN D5**: `<fmain>/reconcile/ReconciliationService.java` đánh dấu phiên khớp trước khi xóa khóa → `ReconciliationRestartTest` ca (a) đỏ. (FR-305)
  - Kết quả (2026-12-27): `ReconciliationRestartTest` đỏ 1/3: `aFailedCleanUpIsFinishedLaterWithoutReconcilingAgain`. Mã băm trước `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, đột biến `a8bc0d5bba5615e2c895bcdc5e692c87f302445b`, sau `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`. Chạy lại xanh 3/3.

### Smoke, tài liệu, cổng

- [X] T108 [US3] `scripts/smoke-015.ps1`, chỉ kiểm cú pháp bằng trình phân tích, **không chạy**. (SC-008)
  - Phiên thử ngắn lại: `$lengthSeconds` từ 900 xuống 240.
  - Sau bước 6: lấy liên kết thanh toán của đơn mới, gọi `POST /payments/orders/{id}/mock-result` với `SUCCESS` như `smoke-012.ps1`, chờ đơn `PENDING_CONFIRMATION`. Không quán nào xác nhận đơn này, nên nó còn sống 7 phút (`ORDER_CONFIRM_TIMEOUT`), đủ qua mốc đối soát, và bước dọn vẫn hủy được. `404 NOT_FOUND` ở mock-result nghĩa là payment-service không chạy chế độ mock: báo rõ và trượt.
  - Bước 9: chờ tới `end_at + H + khoảng đệm + nhịp đối soát + 30 giây` (H = 60 giây, khoảng đệm 70 giây); khẳng định đúng một dòng cho món với `total|redis_remaining|db_active_count|difference = 5|3|2|0`; `reconciled_at` có giá trị; `EXISTS` của bốn khóa bằng 0.
  - Bước 10: sau khi hủy đơn còn sống, khẳng định thêm dòng đối soát không đổi và không khóa nào bị tạo lại (hủy muộn). Nhật ký flashsale-service không có `Đối soát lệch` hay `Không đối soát được` cho phiên này.
  - Sửa phần mô tả đầu tệp và bỏ dòng "Bước 9 ... không chạy".
  - Thời gian chờ dự kiến: khoảng 8 phút từ lúc tạo phiên tới khi đối soát xong (60 + 240 + 60 + 70 + tối đa 30 giây), cả script khoảng 9 phút.
  - Kết quả (2026-12-27): sửa xong, trình phân tích PowerShell không báo lỗi; không chạy.
- [X] T109 [US3] [quickstart.md](quickstart.md) mục 3: khối lệnh đặt thêm `$env:FLASHSALE_RECONCILE_BUFFER = '70s'` và `$env:PAYMENT_PROVIDER = 'mock'`; `up -d` cả nhóm; **giữ** bước `up -d --wait flashsale-service`, kiểm mã thoát, `Start-Sleep -Seconds 120`; khối `finally` bỏ cả ba biến và `up -d` lại `flashsale-service`, `payment-service`; kiểm `printenv FLASHSALE_RECONCILE_BUFFER` in `2m`. Ghi rõ: `up -d` áp `V2` lên database thật, migration này không tự hoàn tác, và mọi phiên đã `ENDED` được đánh dấu là xong. Cập nhật bảng bước (bước 9), bảng biến, thời gian dự kiến. Kiểm cú pháp khối lệnh, không chạy. (SC-008)
  - Kết quả (2026-12-27): sửa xong, khối lệnh không lỗi cú pháp; không chạy.
- [X] T110 [P] [US3] Đưa phần đối soát của [redis-delta.md](contracts/redis-delta.md) vào `specs/014-fs-giu-suat/contracts/redis-scripts.md` mục 4 và `specs/013-fs-phien/contracts/redis-keys.md` (bên xóa khóa, trường hợp giữ khóa). (FR-304)
  - Kết quả (2026-12-27): xong.
- [X] T111 [P] [US3] `specs/015-fs-don-hoan-kho/giai-thich-kiem-thu.md`: mục US3 với bảng yêu cầu → test → đột biến, bảng 12 kịch bản, bảy ca D239, cách D4 được làm cho tất định, test chưa từng thấy đỏ kèm bằng chứng thay thế.
  - Kết quả (2026-12-27): xong.
- [X] T112 [US3] `specs/015-fs-don-hoan-kho/tinh-nang-015-ket-qua.md` (mục 0 và các mục liên quan: P3, số test, đột biến D2 đến D5 kèm mã băm, SC-008, hạn chế; D1 và smoke ghi "chưa chạy" khi chưa có kết quả; kết quả P1, P2 đã ghi giữ nguyên); `docs/tien-do-thiet-ke-csdl.md` (mục mới cho P3, `V2`, số migration kế tiếp của flashsale-service là `V3`, cập nhật 25.3); `docs/dac-ta-use-case-chi-tiet.md` chỉ sửa câu về đối soát ở dòng ĐM-04. **Không sửa** `-p4.md`, `-p5.md`; chỗ cần sửa thêm thì ghi vào mục 8 của tài liệu kết quả. (SC-008, SC-010)
  - Kết quả (2026-12-27): sửa `tinh-nang-015-ket-qua.md`, `tien-do-thiet-ke-csdl.md`, dòng ĐM-04; không sửa `-p4.md`, `-p5.md`. D1 và smoke ghi "chưa chạy".
- [X] T113 [US3] **SMOKE [SV]**, bước 0 đến 10: **sinh viên tự chạy trong PowerShell 5.1** bằng khối lệnh ở [quickstart.md](quickstart.md) mục 3, gồm chờ container khỏe và chờ 120 giây. Dựng lại image `flashsale-service` (các image khác không đổi mã). Gửi lại kết quả, thời gian, commit, ngày dựng image. (SC-008, SC-011)
  - Kết quả (sinh viên chạy tay, 2026-12-27): 39/39 đạt, 470 giây, ngay lần chạy đầu của P3. SC-006: 3,5 giây; SC-007 (đường đơn hủy vì `PAYMENT_TIMEOUT`): 32 giây; SC-008: một dòng `5|3|2|0`, bốn khóa đã dọn; SC-011 đạt. Smoke chạy trước khi commit `a6f7ae1`. Ngày dựng image `food-delivery-flashsale-service` (`docker image inspect`, giờ UTC): 2026-12-27T03:52:17Z, tức 10:52:17 (+07:00). Đối chiếu giờ sửa của các tệp trong `a6f7ae1`: chỉ `ReconciliationService.java` muộn hơn giờ dựng image (11:30:19 +07:00); nội dung hiện tại của tệp trùng `a6f7ae1`. Kết luận: mã trùng `a6f7ae1`. Giờ sửa 11:30 (+07:00) là do đột biến D1, chạy sau smoke, trả mã lại: trước D1 và sau smoke tệp có giờ sửa 04:38 (+07:00) và mã băm `0f1492a9ad2f48efee6dcdcb41bf0095053f8565`, trùng `a6f7ae1`.
- [X] T114 **⏸ CỔNG P3**: `clean test` của `flashsale-service` (kèm `event-consumer-common`); ghi số test và thời gian. Module khác chỉ chạy lại nếu mã của nó đổi; không đổi thì ghi "giữ kết quả cũ". `git diff --stat` để chứng minh không đụng order-service, `event-consumer-common`, `spec.md`. Liệt kê tệp theo tên và task [SV] còn mở (T103, T113). **DỪNG, chờ sinh viên commit.** Commit gợi ý: `feat(015): đối soát tồn kho Flash Sale khi đóng phiên (P3)`.
  - Kết quả (2026-12-27): lần đầu 929/930 (`ResellInvariantTest`, test chập chờn của P2; sinh viên chọn sửa test, xanh 5 lần liên tiếp). Lần hai đạt: `flashsale-service` 930/930, `event-consumer-common` 18/18, `Total time` 09:36. `git diff --stat` không có order-service, `event-consumer-common`, `spec.md`. Task [SV] còn mở: T103, T113.

---

## Phụ thuộc và thứ tự (P3)

- T084, T085 → T086. T087 → T088.
- T086, T088 → T089 → T090 đến T095 → T099 → T100 → T101 → T102.
- T096, T098 làm song song được sau T089 và T088. T097 cần T089; `SchedulingPoolTest` và `ReconcileDoesNotDelayLifecycleTest` xanh sau T101.
- T102 → T104 đến T107, từng đột biến một. T103 [SV] chạy sau T102, không chạy khi Claude đang chạy đột biến hay test.
- T108 → T109 → T113 [SV]. T110, T111 song song → T112 → T114 (**dừng**).
- **Làm song song được**: T096 và T098; T110 và T111.

## Truy vết yêu cầu (P3)

| Yêu cầu | Task |
|---|---|
| FR-301 | T087, T088, T091, T099, T100 |
| FR-302 | T090, T099, T104 |
| FR-303 | T090, T100 |
| FR-304 | T090, T092, T096, T100, T105, T110 |
| FR-305 | T084, T085, T086, T093, T107 |
| FR-306 | T095, T099, T106 |
| FR-307 | T092, T094, T100 |
| FR-308 | T091 |
| FR-401, FR-406 | T087, T088, T097, T101 |
| FR-403 | T094 |
| SC-008 | T090, T092, T093, T108, T113 |
| SC-010 ("đối soát không phát hiện lệch") | T103 |
| SC-013 | T114 |
| US3-1, 2, 3, 5 | T090 |
| US3-4, 11, 12 | T091 |
| US3-6, 7 | T093 |
| US3-8 | T094 |
| US3-9 | T095 |
| US3-10 | T085, T092 |
| D239 (bảng trường hợp đặc biệt) | T092 |
