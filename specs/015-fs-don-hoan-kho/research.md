# Research: 015 tạo đơn Flash Sale, hoàn kho và đối soát

Quyết định đánh số tiếp từ D223 của 014. Mỗi mục có quyết định, lý do và phương án đã loại. Ký hiệu H, G, Y, ân hạn, khoảng đệm: xem [spec.md](spec.md).

Nguồn đã kiểm (2026-12-25):

- Mã hiện có của `event-consumer-common`, order-service, flashsale-service, payment-service.
- `spring-kafka` 4.1.2 và `spring-boot-kafka` 4.1.2: đọc bằng `javap` trên jar trong kho Maven cục bộ.
- Mã nguồn PostgreSQL nhánh `REL_16_STABLE` (`postgres.c`, `guc_tables.c`).

Bước plan không chạy test, container hay SQL nào. Chỗ nào chưa chạy thử thì ghi rõ.

## D224. Mã giữ chỗ trong `order-events` (điều kiện 1)

**Quyết định:** thêm trường `reservationId` (chuỗi UUID) vào **mọi** sự kiện của đơn `FLASH_SALE`. Sự kiện của đơn `NORMAL` **không có khóa này**, kể cả với giá trị `null`. `OrderEventWriter` thêm khóa trong hàm dựng phần chung, theo `order.getOrderType()`.

Bên nhận ở flashsale-service đọc `orderType` trước. `NORMAL` thì bỏ qua. `FLASH_SALE` mà thiếu hoặc sai `reservationId` hay `orderId` thì là thông điệp hỏng.

**Lý do:**

- `OrderCancelled` cũng cần mã này. Khi `OrderCreated` bị kẹt, lượt giữ chưa có mã đơn để tra ngược (US2-4).
- Đơn thường giữ nguyên tập khóa nên FR-404 đúng theo nghĩa chặt, và kiểm được bằng cách so tập khóa.
- Sự kiện cũ trên topic đều là đơn thường (A7) nên không cần xử lý chuyển tiếp.

**Ảnh hưởng:** `OrderEventHandler` của payment-service chỉ đọc các khóa nó cần và không đọc `orderType`, nên trường lạ không làm nó lỗi. Đơn Flash Sale đi nhánh `VNPAY` của 011 vì có `paymentMethod = VNPAY` và `paymentDeadline`. Mã payment-service không đổi; thêm một test với sự kiện có trường mới. Tìm trong test hiện có không thấy khẳng định nào so đúng tập khóa của sự kiện đơn.

**Đã loại:**

- Chỉ thêm vào `OrderCreated`: không xử lý được US2-4.
- Thêm vào mọi đơn với `null`: đổi nội dung sự kiện đơn thường, trái FR-404.
- Đặt trong header Kafka: bộ phát outbox không gửi header nghiệp vụ, phải thêm cột và sửa hợp đồng 010.

## D225. Trình tự tạo đơn: việc nào ngoài giao dịch, việc nào trong (điều kiện 3)

**Quyết định:** bên nhận `flashsale-events` ở order-service làm theo thứ tự sau.

Ngoài giao dịch:

1. Phân tích phong bì. Loại không biết: bỏ qua.
2. Kiểm các trường bắt buộc. Thiếu hoặc sai: `InvalidEventException`.
3. `expiresAt <= bây giờ`: bỏ qua.
4. Tra nhanh đơn theo mã giữ chỗ. Đã có: bỏ qua, không gọi mạng, không tốn mã đơn.
5. Gọi `order-lookup` lấy phí giao.
6. Lấy mã đơn từ Redis.

Trong giao dịch, qua `IdempotentEventProcessor.process`:

7. Thư viện ghi dấu đã xử lý. Trùng `eventId` thì dừng.
8. Đặt ba giới hạn thời gian cho riêng giao dịch này (D226).
9. Tra lại đơn theo mã giữ chỗ. Đã có thì kết thúc, giữ dấu đã xử lý.
10. Đọc đồng hồ. `expiresAt <= bây giờ` thì kết thúc, không tạo đơn.
11. Ghi đơn, dòng món, mốc lịch sử, `OrderCreated`, rồi gọi `flush()` để **mọi** câu ghi đã xuống PostgreSQL.
12. Kiểm ngân sách thời gian (D226), rồi trả về. Sau bước này chỉ còn `COMMIT`, không còn câu SQL nào.

Bước 11 phải `flush()` tường minh: Hibernate hoãn câu chèn của entity có mã gán sẵn (dòng outbox có mã UUID) tới lúc commit. Không flush thì câu chèn đó chạy sau bước 12 và nằm ngoài phép tính ở D226. Có test đọc bảng bằng chính kết nối của giao dịch ngay tại bước 12.

**Lý do:** không giữ kết nối cơ sở dữ liệu trong lúc chờ mạng. Bước 10 chạy sau khi đã có kết nối, nên thời gian chờ pool không nằm giữa lúc kiểm hạn và lúc commit. Phí giao lấy trước mã đơn, nên khi restaurant-service ngừng lâu, các lần thử lại không đốt mã đơn (mỗi ngày có 9.999 mã).

Lượt bị bỏ qua ở bước 1, 3, 4 không ghi `processed_events`. Điều này an toàn vì chúng không đổi dữ liệu nào, và nhận lại lần nữa vẫn ra cùng kết quả.

**Đã loại:** gọi Feign trong giao dịch (giữ kết nối tới 3 giây, pool chỉ có 10); lấy phí giao qua sự kiện (đổi hợp đồng `FlashSaleReserved`, trái FR-405); dùng lại `PlaceOrderService` (gắn với giỏ hàng và `Idempotency-Key`).

## D226. Chặn trên thời gian ghi đơn và ân hạn 30 giây (điều kiện 3, hướng ưu tiên 1)

**Quyết định:** ngay đầu phần nghiệp vụ của giao dịch, một câu `SELECT set_config(..., true)` đặt ba giá trị chỉ có hiệu lực trong giao dịch đó (tương đương `SET LOCAL`):

| Tham số PostgreSQL | Mặc định | Chặn điều gì |
|---|---|---|
| `lock_timeout` | 3 giây | chờ khóa |
| `statement_timeout` | 5 giây | một câu lệnh chạy lâu |
| `idle_in_transaction_session_timeout` (I) | 5 giây | ứng dụng dừng giữa hai câu, kể cả giữa câu cuối và `COMMIT` |

Cộng thêm **ngân sách ghi W = 10 giây** ở phía ứng dụng: bước 12 so đồng hồ với thời điểm kiểm hạn ở bước 10; quá W thì ném lỗi để hoàn tác. Dùng `Clock` của ứng dụng, không dùng bộ đếm đơn điệu, để máy ngủ rồi thức giữa giao dịch cũng bị phát hiện. Cấu hình chung của order-service không đổi.

**Phép tính.** Gọi E là `expiresAt`, δ là số giây đồng hồ flashsale-service chạy nhanh hơn order-service, C là thời gian PostgreSQL xử lý `COMMIT`.

- Kiểm hạn đạt, nên thời điểm kiểm < E.
- Mọi câu ghi, kể cả `OrderCreated`, đã được flush trước bước 12, nên câu lệnh cuối xong trước E + W = E + 10.
- `COMMIT` phải tới PostgreSQL trong I giây sau câu cuối, nếu không phiên bị cắt: trước E + 15.
- Đơn nhìn thấy được trước E + 15 + C, theo đồng hồ order-service.
- Job dự phòng chỉ hỏi khi đồng hồ flashsale-service ≥ E + 30, tức đồng hồ order-service ≥ E + 30 − δ.

Điều kiện đúng là **C + δ < 15 giây**. Hai service chạy trên cùng máy Docker nên dùng chung đồng hồ, δ ≈ 0. Việc job hỏi sau khi quét còn cho thêm thời gian, nhưng không tính vào phép chứng minh.

**Phần không chặn được tuyệt đối:**

- **C.** Trong mã nguồn PostgreSQL 16, `finish_xact_command` gọi `disable_statement_timeout()` trước `CommitTransactionCommand()`, nên `statement_timeout` không áp cho phần xử lý commit. PostgreSQL 16 cũng không có `transaction_timeout`. Đĩa treo hơn 15 giây đúng lúc commit thì phép chứng minh không còn đúng.
- **δ.** Đồng hồ lệch hơn 15 giây khi hai service chạy trên hai máy.

Nếu xảy ra, một lượt giữ đã hoàn kho lại có đơn. `OrderCreated` tới sau gặp lượt `RELEASED`, lượt giữ không đổi và có cảnh báo (US2-9), nên người vận hành biết để hủy đơn. Trong lúc đó suất có thể đã bán cho người khác.

**Bảo vệ cấu hình:** order-service không khởi động nếu W + I > 15 giây; flashsale-service không khởi động nếu ân hạn < 20 giây. Một test đọc `application.yml` của cả hai service và kiểm ân hạn ≥ W + I + 15 giây.

**Phương án đã loại (sinh viên quyết 2026-12-25: không thêm):** giao dịch tạo đơn giữ khóa `pg_advisory_xact_lock` theo mã giữ chỗ; đường đọc nội bộ thử `pg_try_advisory_xact_lock_shared`, không lấy được thì coi mã đó là chưa trả lời được. Cách này loại hẳn C khỏi phép tính, còn δ thì phải nhỏ hơn 30 giây. Giá: khoảng 2 task và một cơ chế khóa mới trong đồ án. Không thêm vì cần đĩa treo hơn 15 giây mới xảy ra.

**Đã loại:** `connectionInitSql` hoặc đổi vai trò cơ sở dữ liệu (ảnh hưởng mọi đường của order-service); `@Transactional(timeout)` (chỉ áp cho câu lệnh, không áp cho khoảng nghỉ và commit); tăng ân hạn lên vài phút (suất nằm chờ lâu, SC-007 xấu đi).

## D227. Trùng mã giữ chỗ và trùng mã đơn (điều kiện 3)

**Quyết định:** vi phạm ràng buộc duy nhất làm hỏng giao dịch PostgreSQL đang mở, nên không xử lý tiếp bên trong. Lớp ghi mới `FlashSaleOrderWriter` đổi lỗi thành ngoại lệ riêng, giao dịch hoàn tác cả dấu đã xử lý, rồi lớp gọi quyết định:

- `uq_orders_reservation` (hai bản cùng ghi): gọi lại `process(...)` một lần. Lần này bước 9 thấy đơn, nên bỏ qua và ghi dấu.
- `uq_orders_code`: lấy mã mới rồi gọi lại, tối đa 3 lần như 008.

Kiểm hạn được làm lại ở mỗi lần gọi.

`FlashSaleOrderWriter` có hàm riêng để nhận ra ràng buộc: duyệt chuỗi nguyên nhân, lấy `getConstraintName()` của `ConstraintViolationException` (Hibernate) và so với hai tên trên. Hàm chỉ so tên; thông báo lỗi gốc không được đưa vào nhật ký hay ngoại lệ, và ngoại lệ mới không kèm `cause`. Không dùng lại `OrderWriter.constraintName`: hàm đó chỉ thấy được trong gói `order`, và nhánh dự phòng của nó không biết `uq_orders_reservation`. `OrderWriter` không đổi (sinh viên quyết 2026-12-25).

**Đã loại:** `INSERT ... ON CONFLICT DO NOTHING` (phải bỏ JPA cho bảng `orders`, và nuốt cả trùng mã đơn nếu không nêu ràng buộc); savepoint (thêm trạng thái, không lợi gì so với chạy lại).

## D228. Ánh xạ đơn, giá gốc và tác nhân mốc đầu (điều kiện 3)

**Quyết định:**

- `Order` ánh xạ thêm `flash_sale_reservation_id` và có hàm tạo riêng cho Flash Sale. Hàm `create(...)` của đơn thường không đổi.
- `OrderItem` ánh xạ thêm `original_price` cho phép `null`. Đơn thường vẫn ghi `null`.
- Tổng tiền tính bằng `OrderPricing` đang có.
- Mốc lịch sử đầu ghi `actor_type = SYSTEM`, `actor_id = NULL`.
- order-service **không có migration**: các cột và ràng buộc đã có từ `V1`.

**Lý do chọn `SYSTEM`:** đơn do hệ thống tạo sau khi khách bấm mua, và ràng buộc của bảng lịch sử chỉ cho `actor_id` trống khi tác nhân là `SYSTEM`. Frontend đã xử lý dòng lịch sử có `SYSTEM` ở mốc đầu (`OrderProgress.test.tsx`).

**Đã loại:** `CUSTOMER` kèm mã khách: hợp lệ về dữ liệu, nhưng lịch sử sẽ nói khách tự tạo đơn vào thời điểm khách không thao tác.

## D229. Bên nhận thứ hai của order-service (điều kiện 2, hướng ưu tiên 3)

**Dữ kiện từ jar:**

- `KafkaAnnotationDrivenConfiguration` lấy `CommonErrorHandler` bằng `ObjectProvider.getIfUnique()`. Có hai bean thì nhận `null` mà không báo lỗi, và `payment-events` mất bộ xử lý lỗi.
- Factory mặc định chỉ được tạo khi chưa có bean **tên** `kafkaListenerContainerFactory`.
- `ConcurrentKafkaListenerContainerFactoryConfigurer.configure(factory, consumerFactory)` là `public`.

**Quyết định:**

- Thêm bean `flashSaleEventsContainerFactory` thuộc loại `ConcurrentKafkaListenerContainerFactory`. Cấu hình bằng configurer của Boot để giữ `ack-mode` và `auto-startup`, rồi gọi `setCommonErrorHandler` với bộ xử lý tạo tại chỗ. Bộ xử lý này **không** được khai báo thành bean.
- Nhóm bên nhận riêng: `order-service-flashsale`. Topic thông điệp hỏng: `flashsale-events.order-service-flashsale.DLT`.
- Khai báo `flashsale-events` và topic thông điệp hỏng với 3 partition, trùng cấu hình của flashsale-service.
- `concurrency` 3, `max.poll.records` 20.
- `PaymentEventConsumerConfig` và `PaymentEventListener` không đổi.

**Lý do tách nhóm:** thêm hay bớt bên nhận của `flashsale-events` không làm `payment-events` chia lại partition; Kafka UI cũng cho thấy độ trễ từng luồng riêng.

**Vì sao 20 bản ghi mỗi lần lấy:** khi một bản ghi lỗi, bộ xử lý trả vị trí đọc về bản ghi đó rồi lấy lại, nên thời gian thử lại không cộng dồn vào một lần lấy. Trường hợp xấu là 20 bản ghi đều thành công nhưng chậm, mỗi bản khoảng 3 giây chờ Feign, tức khoảng 1 phút, dưới `max.poll.interval.ms` 5 phút.

**Test chứng minh `payment-events` không đổi:** lấy bộ chứa `order-payment-events` từ registry, khẳng định bộ xử lý lỗi chính là bean `paymentEventsErrorHandler`; sau đó gây lỗi tạm thời và đếm đúng 3 lần thử, cách nhau 1 giây, rồi thông điệp vào `payment-events.order-service.DLT`. Hai lớp test cũ của bên nhận này giữ nguyên.

**Đã loại:** hai bean kèm `@Primary` (chưa kiểm được `getIfUnique` xử lý ra sao với mọi loại bean liên quan, và dễ hỏng khi thêm bean); một bộ xử lý dùng chung phân biệt theo topic (trộn cấu hình của hai luồng, đổi bean mà test cũ đang dựa vào).

## D230. Phân loại lỗi và làm sạch thông báo lỗi (FR-111, FR-403)

**Dữ kiện từ jar:** `DefaultErrorHandler` có `setBackOffFunction(BiFunction<ConsumerRecord, Exception, BackOff>)`. Hàm nhận ngoại lệ sau khi đã bỏ lớp bọc `ListenerExecutionFailedException`. `resetStateOnExceptionChange` mặc định là `true`: khi lớp ngoại lệ đổi, bộ đếm được tạo lại. `FixedBackOff.UNLIMITED_ATTEMPTS` tồn tại.

**Quyết định cho order-service:**

| Loại | Gồm | Xử lý |
|---|---|---|
| Phụ thuộc tạm thời | `RESTAURANT_SERVICE_UNAVAILABLE` từ `RestaurantLookup`; `CartStoreUnavailableException` khi lấy mã đơn | chờ 3 giây, không giới hạn số lần; tự dừng khi quá `expiresAt` vì bước 3 bỏ qua lượt đó |
| Thông điệp hỏng | `InvalidEventException` | vào topic thông điệp hỏng ngay |
| Lỗi khác | không có quán trong kết quả tra, lỗi 4xx của `order-lookup`, hết mã đơn, lỗi cơ sở dữ liệu, quá ngân sách W | tối đa 3 lần, cách 1 giây, rồi vào topic thông điệp hỏng |

Bên nhận ném hai lớp ngoại lệ riêng: `FlashSaleDependencyUnavailableException` cho phụ thuộc tạm thời và `FlashSaleEventFailedException` cho lỗi khác. Ở flashsale-service, hai lớp tương ứng là `DependencyUnavailableException` và `OrderEventFailedException`. Thông báo chỉ gồm mã giữ chỗ, `eventId`, tên lớp lỗi gốc và SQLState, **không kèm `cause`**.

**Lý do làm sạch:** bộ xử lý lỗi in cả vết ngăn xếp, và topic thông điệp hỏng mang thông báo lỗi trong header. Lỗi PostgreSQL có thể chứa "Failing row contains (...)" với tên và địa chỉ; lỗi phân tích JSON có thể chứa một đoạn nội dung. Phong bì hỏng vì vậy cũng được bọc lại, không giữ thông báo của Jackson. Giá trị của thông điệp trong topic thông điệp hỏng vẫn là nguyên bản, vì đó là dữ liệu chứ không phải nhật ký.

**Đã loại:** `@RetryableTopic` (tạo thêm topic, mất thứ tự, khác mẫu của đồ án); thử lại trong chính phương thức nhận (chặn luồng quá `max.poll.interval.ms`).

**Bổ sung 2026-12-25 (sinh viên duyệt ở P1b): một dòng `WARN` trước khi ném lỗi sẽ vào topic thông điệp hỏng.** Đẩy vào topic thành công thì spring-kafka không ghi dòng nào, nên người vận hành không biết. Bên nhận (`FlashSaleEventListener` ở order-service, `OrderEventListener` ở flashsale-service) ghi một dòng `WARN` cho thông điệp hỏng và cho "lỗi khác" (mỗi lần thử một dòng, tối đa 3), chỉ gồm mã giữ chỗ, `eventId`, tên lớp lỗi và SQLState. Phụ thuộc tạm thời không ghi `WARN` mỗi lần thử. Bên nhận `payment-events` và `event-consumer-common` không đổi.

## D231. Tắt in nội dung khi gửi Kafka lỗi ở order-service (hướng ưu tiên 7)

**Quyết định:** thêm bean `ProducerListener` là `LoggingProducerListener` với `setIncludeContents(false)`, đúng như `KafkaProducerConfig` của flashsale-service (014 D215). Áp cho mọi lần gửi của service, gồm bộ phát outbox và đường đẩy thông điệp hỏng.

**Lý do:** từ 015, bản ghi vào topic thông điệp hỏng có tên, số điện thoại và địa chỉ. Đây là thay đổi nhật ký, không đổi hành vi gửi.

## D232. Bên nhận đầu tiên của flashsale-service (điều kiện 2)

**Quyết định:**

- `pom.xml` thêm module `event-consumer-common`; dùng `@Import(EventConsumerConfiguration.class)` như hai service kia. Không thêm thư viện ngoài nào.
- Dockerfile chép `event-consumer-common/src` và build bằng `-am`, như order-service. `BuildWiringTest` không có khẳng định nào cấm việc này.
- Nhóm `flashsale-service`, topic thông điệp hỏng `order-events.flashsale-service.DLT`, 3 partition; khai báo cả `order-events` 3 partition.
- Service chỉ có một bên nhận nên dùng một bean `CommonErrorHandler` và factory mặc định.
- Profile test đặt `spring.kafka.listener.auto-startup: false`, như order-service.

**Phân loại lỗi:** hai nhóm sau thì chờ 3 giây (một khoảng chờ dùng chung), không giới hạn số lần, không vào topic thông điệp hỏng: Redis không dùng được **trong lúc chạy script hoàn kho**, và mất kết nối cơ sở dữ liệu (D244). Thông điệp hỏng vào topic ngay; còn lại 3 lần cách 1 giây.

"Redis không dùng được" gồm: không nối được, hết giờ, kết nối đứt giữa chừng, Redis đang nạp dữ liệu (`RedisLoadingException`), Redis bận vì script khác (`RedisBusyException`). Lỗi chạy lệnh khác, ví dụ sai kiểu khóa, là "lỗi khác". Việc phân loại chỉ bọc quanh lời gọi script, nên lỗi cơ sở dữ liệu không bị nhận nhầm.

**Bổ sung 2026-12-25 (sinh viên duyệt ở P1b): một dòng `WARN` trước khi ném lỗi sẽ vào topic thông điệp hỏng.** Đẩy vào topic thành công thì spring-kafka không ghi dòng nào, nên người vận hành không biết. Bên nhận (`FlashSaleEventListener` ở order-service, `OrderEventListener` ở flashsale-service) ghi một dòng `WARN` cho thông điệp hỏng và cho "lỗi khác" (mỗi lần thử một dòng, tối đa 3), chỉ gồm mã giữ chỗ, `eventId`, tên lớp lỗi và SQLState. Phụ thuộc tạm thời không ghi `WARN` mỗi lần thử. Bên nhận `payment-events` và `event-consumer-common` không đổi.

## D233. Chuyển trạng thái lượt giữ theo sự kiện (FR-121 đến FR-124)

**Quyết định:** một câu `UPDATE` có điều kiện cho mỗi loại, chạy bằng JDBC như `ReservationWriter`:

| Sự kiện | Điều kiện | Ghi |
|---|---|---|
| `OrderCreated` | `status = 'RESERVED'` và `order_id` trống hoặc trùng | `ORDERED`, `order_id`, `ordered_at` |
| `OrderCompleted` | `status IN ('RESERVED','ORDERED')` và `order_id` trống hoặc trùng | `COMPLETED`, `order_id`, `ordered_at` nếu còn trống, `completed_at` |
| `OrderCancelled` | theo D234 | `RELEASED` |
| `OrderConfirmed`, `OrderDelivering`, loại lạ, đơn thường | không | chỉ ghi dấu đã xử lý |

Khi không có dòng nào đổi, đọc lại lượt giữ để ghi nhật ký:

| Tình trạng | Xử lý |
|---|---|
| đã gắn đúng đơn này, ở `ORDERED` hoặc `COMPLETED` | bỏ qua, không cảnh báo |
| `RELEASED`, nhận lại `OrderCancelled` của cùng đơn | bỏ qua, không cảnh báo |
| `RELEASED`, nhận `OrderCreated` hoặc `OrderCompleted` | cảnh báo |
| gắn với đơn khác, hoặc không có lượt giữ | cảnh báo |

Không trường hợp nào ở trên là lỗi, nên không thử lại. Giờ có đơn và giờ hoàn tất là giờ service xử lý, cùng một quy tắc cho sự kiện và job.

**Đã loại:** dùng `occurredAt` của sự kiện (job dự phòng không có giá trị này, sẽ có hai quy tắc cho một cột).

## D234. Hoàn kho (FR-201 đến FR-209, hướng ưu tiên 4)

**Quyết định:** một thành phần `ReservationReleaser` dùng chung cho sự kiện và job. Các bước trong giao dịch:

1. Đọc lượt giữ theo mã, không khóa, để lấy `item_id`.
2. `SELECT ... FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE`.
3. `SELECT ... FROM flash_sale_reservations WHERE id = ? FOR UPDATE`, lấy trạng thái, số lượng, mã khách.
4. `UPDATE ... SET status = 'RELEASED' ... WHERE id = ? AND status IN (...) AND (order_id IS NULL OR order_id = ?)`. Sự kiện cho phép `RESERVED` và `ORDERED`; job chỉ cho phép `RESERVED`. Job hoàn kho vì không có đơn thì đòi `order_id IS NULL`. Không có dòng nào đổi thì dừng, **không gọi Redis**.
5. Giảm `sold_quantity` đúng bằng `quantity` của lượt giữ.
6. Chạy `ROLLBACK` trên Redis. Đây là việc cuối cùng; sau đó chỉ còn commit.

Khi đến từ sự kiện, `IdempotentEventProcessor` ghi dấu đã xử lý ở **đầu** giao dịch. Thư viện giữ nguyên. FR-203 đã được chỉnh câu chữ: điều bắt buộc là thứ tự khóa và Redis chạy sau cùng, còn dấu đã xử lý chỉ cần nằm trong cùng giao dịch và trước script.

**Lượt giữ gắn với đơn khác:** điều kiện mã đơn nằm ngay trong câu `UPDATE`, không kiểm riêng ở trước. Mã đơn khác thì 0 dòng đổi, không đụng `sold_quantity` và Redis, ghi cảnh báo theo bảng ở D233. Quy tắc này áp cho mọi bước chuyển trạng thái, từ sự kiện lẫn từ job.

**Vì sao không khóa chết:** đường mua của 014 khóa dòng món bằng `UPDATE` trước, rồi mới chèn lượt giữ. Hoàn kho cũng khóa dòng món trước. Các câu `UPDATE` ở D233 chỉ khóa lượt giữ và không cần khóa dòng món, nên không tạo vòng chờ.

**Vì sao đúng một lần:** chỉ một giao dịch đổi được trạng thái sang `RELEASED`; bên thua thấy 0 dòng và không đụng Redis. Redis lỗi thì cả giao dịch hoàn tác và làm lại từ đầu. Script chỉ cộng khi khách còn trong `fs:buyers`, nên lần làm lại không cộng thêm, trừ tình huống ở A10.

Kết quả `NOT_BUYER` và `STOCK_GONE` của script không phải lỗi: giao dịch vẫn commit, ghi một dòng nhật ký.

**Đã loại:** gọi Redis sau commit (service chết ở giữa thì mất suất trên Redis, phải thêm cột đánh dấu); ghi yêu cầu hoàn Redis vào outbox (cần thêm bên nhận nội bộ và làm đối soát phức tạp hơn).

## D235. Redis chậm và đường mua (điều kiện 5)

Hoàn kho giữ khóa dòng món trong lúc gọi Redis, tối đa khoảng 1 giây (500 ms nối và 500 ms chờ lệnh). Ảnh hưởng:

- **Giao dịch mua** chờ khóa dòng món nên chậm thêm, không lỗi, vì câu `UPDATE` của nó không đặt `lock_timeout`.
- **Phép đọc lại sau lỗi** của 014 có `lock_timeout` 1 giây và 2 lần thử. Nhiều lượt hoàn kho nối nhau trên cùng một món có thể làm nó hết giờ. Khi đó 014 không hoàn tác, suất có thể kẹt trên Redis (hạn chế có sẵn 014 D211). Không bán vượt.
- Khi Redis chậm, chính đường mua cũng phải qua Redis trước nên phần lớn yêu cầu đã dừng ở bước đó.

**Quyết định:** chấp nhận, không đổi 014. Để giới hạn: job dự phòng dừng cả lượt ngay khi gặp Redis lỗi; bên nhận sự kiện chờ 3 giây giữa hai lần thử và nhả khóa trong lúc chờ. Có test: hoàn kho gặp Redis chậm trong khi một khách khác mua cùng món, kết quả là mua được hoặc nhận mã lỗi có trong hợp đồng, và không vượt tổng số suất.

## D236. Đường đọc nội bộ của order-service (FR-112)

**Quyết định:** `GET /internal/flash-sale-orders?reservationIds=...`, tối đa 50 mã mỗi lần. Phản hồi có **một phần tử cho mỗi mã được hỏi**, với `found` là `true` hoặc `false`. Chi tiết: [contracts/order-internal-api.md](contracts/order-internal-api.md).

Phía gọi chỉ coi là "không có đơn" khi có phần tử của đúng mã đó với `found = false`. Mã vắng mặt, trạng thái lạ, HTTP khác 200, hết giờ, mạch mở đều là "không trả lời được".

**Lý do:** nếu "không có đơn" được suy ra từ việc thiếu mã trong danh sách, thì một lỗi cắt bớt phản hồi sẽ thành hoàn kho nhầm. Đặc biệt, order-service bản cũ chưa có đường này sẽ trả 404, và 404 phải được hiểu là không trả lời được.

Gateway đã chặn `/api/*/internal` và `/api/*/internal/**`, nên cấu hình Gateway không đổi; thêm một test cho đường mới. Phản hồi không có dữ liệu cá nhân.

**Đã loại:** hỏi từng mã (50 lời gọi mỗi lô); `POST` với thân JSON (lời gọi chỉ để đọc, mẫu nội bộ hiện có dùng `GET`; 50 UUID dài khoảng 2,5 KB nên vẫn vừa giới hạn mặc định 8 KB của Tomcat).

## D237. Job dự phòng (FR-206 đến FR-208)

**Quyết định:** `ReservationSweepService.runOnce(now)`, cách mẫu `OrderExpiryService`:

1. Lấy một trang tối đa 50 lượt `RESERVED` có `expires_at <= now − ân hạn`, theo khóa `(expires_at, id)`, bắt đầu sau phần tử cuối của trang trước. Dùng chỉ mục sẵn có `idx_flash_sale_reservations_expiring`.
2. Hỏi order-service một lần cho cả trang, **ngoài** giao dịch. Kết quả có một câu trả lời cho mỗi mã và một cờ "có hỏi tới được". Không hỏi tới được thì mọi câu trả lời là `UNKNOWN`.
3. Xử lý từng câu trả lời, mỗi lượt giữ một giao dịch riêng. `UNKNOWN`: không đổi gì. Trả lời được: có đơn chưa hủy thì đổi như D233; đơn đã hủy hoặc không có đơn thì hoàn kho như D234. Cùng điều kiện mã đơn: lượt giữ đã gắn đơn khác thì không đổi, có cảnh báo.
4. Lỗi ở một lượt: ghi nhật ký, đi tiếp lượt sau. Redis hoặc cơ sở dữ liệu không dùng được: dừng lượt.
5. Xử lý **hết** câu trả lời của trang rồi mới xét cờ: không hỏi tới được thì dừng lượt, ngược lại sang trang sau, tới khi hết trang.

Cờ chỉ được xét sau khi xử lý trang. Nếu dừng ngay khi thấy cờ thì câu trả lời của trang không được dùng tới, và đột biến J2 (lỗi khi hỏi thành "không có đơn") sẽ sống sót.

**Lý do:** đi theo khóa nên các lượt lỗi vĩnh viễn ở đầu danh sách không chặn các lượt phía sau. Hai bản cùng chạy sẽ hỏi trùng nhưng chỉ một bên đổi được trạng thái.

Lần chạy đầu sẽ dọn các lượt quá hạn tồn từ 014. Nhịp mặc định 10 giây, tính từ khi lượt trước xong.

**Đã loại:** `FOR UPDATE SKIP LOCKED` trong lúc gọi mạng (giữ khóa khi chờ HTTP); tự suy từ thời gian mà không hỏi (đã loại ở clarify (a)).

## D238. Đánh dấu phiên đã đối soát: `V2` một cột (điều kiện 5 và 7, hướng ưu tiên 5)

**Quyết định:** thêm `V2` cho flashsale-service với **một** cột `reconciled_at` cho phép `NULL`. **Tệp migration chưa được tạo.** Nguyên văn để duyệt:

```sql
-- database/flashsale-service/V2__session_reconciled_at.sql
-- Tính năng 015: đánh dấu phiên đã xử lý đối soát xong, để job không quét lại (UC39.2; research.md D238).
ALTER TABLE flash_sale_sessions
    ADD COLUMN reconciled_at TIMESTAMPTZ;

ALTER TABLE flash_sale_sessions
    ADD CONSTRAINT ck_flash_sale_sessions_reconciled
        CHECK (reconciled_at IS NULL OR status = 'ENDED');

-- Phiên đã kết thúc trước 015 (013, 014): khóa Redis có thể đã hết hạn, không đối soát lại được.
UPDATE flash_sale_sessions
SET reconciled_at = now()
WHERE status = 'ENDED';

CREATE INDEX idx_flash_sale_sessions_unreconciled
    ON flash_sale_sessions (end_at)
    WHERE status = 'ENDED' AND reconciled_at IS NULL;

COMMENT ON COLUMN flash_sale_sessions.reconciled_at IS
    'Thời điểm xử lý xong đối soát (gồm cả dọn Redis nếu khớp); NULL = chưa xong. Phiên ENDED trước V2 được đánh dấu lúc chạy V2 và có thể không có dòng đối soát';
```

SQL này chưa chạy thử; sẽ kiểm bằng `SchemaMigrationTest` ở implement.

**Một cột đủ phân biệt mọi trạng thái** của phiên `ENDED`:

| `reconciled_at` | Dòng đối soát | Nghĩa |
|---|---|---|
| `NULL` | không có | chưa đối soát, hoặc phiên không có số liệu nào để ghi và chưa dọn xong |
| `NULL` | có | đã đối soát, **khớp**, chưa dọn xong khóa Redis |
| có giá trị | có hoặc không | đã xong. Lệch thì khóa còn được giữ |

Phiên lệch được đánh dấu trong **cùng** giao dịch ghi kết quả. Phiên khớp chỉ được đánh dấu **sau khi** xóa khóa thành công. Nhờ vậy, "chưa đánh dấu mà đã có dòng" luôn có nghĩa là khớp và chờ dọn.

**So với phương án không migration** (suy ra từ việc đã có dòng đối soát):

| | `V2` một cột | Không migration |
|---|---|---|
| Phiên không có món, hoặc mọi món chưa nạp | đánh dấu xong | không có dòng nào nên bị quét lại mãi |
| Phiên cũ của 013, 014 | đánh dấu ngay trong `V2` | bị quét lại mãi, hoặc phải ghi dòng với số liệu đoán |
| Phiên mất khóa Redis | đánh dấu xong, có cảnh báo | cảnh báo lặp lại mỗi nhịp |
| Khớp nhưng chưa dọn xong | phân biệt được | phải xóa khóa lặp lại tới khi khóa hết hạn |
| Giá | 1 tệp SQL, 2 khẳng định cũ phải đổi | 0 |

**Đã loại:**

- Hai cột, thêm cờ chờ dọn: bảng ở trên cho thấy không cần.
- `UNIQUE (item_id)` trên `flash_sale_reconciliations`: `database/test/kiem-thu-rang-buoc.sql` ghi hai dòng cho cùng một món (trước và sau khi gỡ món), nên ràng buộc này sẽ làm hỏng tệp kiểm thử đó. Việc ghi đúng một dòng được bảo đảm bằng khóa dòng phiên ở D239.

## D239. Thuật toán đối soát và các trường hợp đặc biệt (điều kiện 5)

**Bước 1, chọn phiên:** `ENDED`, `reconciled_at IS NULL`, `end_at <= now − H − khoảng đệm`, tối đa 10 phiên mỗi trang, đi theo khóa `(end_at, id)` như D237 để phiên lỗi không chặn phiên khác.

**Bước 2, ghi kết quả**, một giao dịch mỗi phiên:

1. Khóa dòng phiên bằng `FOR UPDATE SKIP LOCKED` và kiểm lại điều kiện. Bản khác đang giữ thì bỏ qua.
2. Đã có dòng đối soát của phiên: sang bước 3.
3. Còn lượt `RESERVED`, hoặc còn lượt có `expires_at > now`: dừng, xét lại nhịp sau.
4. Khóa các dòng món `APPROVED` và `REMOVED` của phiên theo thứ tự `id`, bằng `FOR NO KEY UPDATE`.
5. Tính tổng `quantity` của các lượt chưa hoàn kho theo từng món.
6. Đọc `fs:stock` của mọi món bằng **một** lệnh `MGET`. Redis lỗi: hoàn tác, xét lại nhịp sau.
7. Ghi dòng đối soát cho mỗi món có số đọc được.
8. Có món lệch, hoặc có món mất khóa: ghi cảnh báo và đặt `reconciled_at` ngay trong giao dịch này. Khóa Redis được giữ.

**Bước 3, dọn**, chỉ với phiên khớp: sau commit, xóa mọi khóa `fs:session`, `fs:item`, `fs:stock`, `fs:buyers` của phiên, rồi đặt `reconciled_at` có điều kiện `IS NULL`. Xóa lỗi hoặc service chết: nhịp sau vào lại bước 2.2 và dọn tiếp. Xóa khóa hai lần không gây hại.

`SessionKeyInvalidator` hiện có nuốt lỗi Redis nên không cho biết đã xóa được hay chưa; bước 3 dùng lời gọi xóa riêng, có ném lỗi.

**Các trường hợp đặc biệt:**

| Trường hợp | Xử lý |
|---|---|
| Mất `fs:stock`, món đã từng có lượt giữ hoặc `fs:item` còn | không ghi dòng; cảnh báo "không đối soát được"; phiên tính là đã xử lý; giữ khóa còn lại |
| Mất cả `fs:stock` và `fs:item`, món chưa từng có lượt giữ nào | coi là chưa từng nạp: không ghi dòng, một dòng nhật ký INFO; không cản việc dọn |
| Giá trị `fs:stock` không phải số nguyên | như mất khóa của món đã bán |
| Phiên không có món | không ghi dòng; dọn `fs:session` rồi đánh dấu |
| Phiên khớp chưa dọn xong | nhịp sau dọn tiếp, không đọc lại số liệu |
| Phiên `ENDED` trước `V2` | `V2` đã đánh dấu; khóa tự hết hạn |

Không ghi 0 thay cho khóa đã mất, vì `redis_remaining` phải là số đọc được từ Redis (FR-307). Một món mất hết khóa mà chưa có lượt giữ nào thì không phân biệt được "chưa nạp" với "đã mất"; suất kẹt của món đó, nếu có, sẽ không bị phát hiện. Đây là hạn chế chấp nhận.

**Vì sao không có lệch giả (FR-306):** hoàn kho giữ khóa dòng món suốt từ trước khi đổi cơ sở dữ liệu tới khi Redis đã cộng xong. Đối soát khóa cùng dòng đó trước khi đọc cả hai bên, nên chỉ thấy trạng thái trước hoặc sau.

**Khoảng đệm 2 phút đủ:** lượt giữ muộn nhất hết hạn ở giờ kết thúc + H. Đơn không trả tiền bị hủy chậm nhất sau G 30 giây + nhịp quét 10 giây; sự kiện tới nơi sau khoảng 1 giây nhịp outbox. Tổng khoảng 41 giây cộng thời gian xử lý. Nhánh job dự phòng: ân hạn 30 giây + nhịp 10 giây = 40 giây. Còn dư khoảng 80 giây. Nếu vẫn chưa kịp, điều kiện "không còn `RESERVED`" chặn nhánh thứ hai; nhánh thứ nhất rơi vào A11.

## D240. Bộ lập lịch (điều kiện 6, hướng ưu tiên 6)

**Quyết định:** nâng `spring.task.scheduling.pool.size` của flashsale-service từ 2 lên **5**, bằng đúng số tác vụ `@Scheduled` sau 015: vòng đời phiên, bộ phát outbox, nhật ký dòng bị giữ, job dự phòng, job đối soát. Đặt 5 ngay ở P2.

**Lý do:** mỗi tác vụ dùng `fixedDelay` nên chiếm tối đa một luồng. Đủ luồng cho mọi tác vụ thì không tác vụ nào phải chờ tác vụ khác, kể cả khi Redis hoặc order-service chậm. Pool kết nối 30 vẫn đủ: 20 cho Bulkhead mua, 3 cho bên nhận, 5 cho bộ lập lịch.

Test: quét lớp của mã chính để đếm phương thức `@Scheduled` (hết P2 là 4, hết P3 là 5) và khẳng định không lớn hơn cỡ pool; không đếm trong ngữ cảnh, vì profile test tắt mọi bộ lập lịch nên sẽ ra 0; chặn job dự phòng bằng máy chủ giả không trả lời, rồi kiểm phiên vẫn mở đúng nhịp.

**Đã loại:** bean `TaskScheduler` thứ hai (Boot sẽ thôi tạo bộ lập lịch mặc định, dễ làm các tác vụ cũ đổi hành vi); luồng ảo cho bộ lập lịch (đổi cách chạy của tác vụ cũ, chưa kiểm).

## D241. `GET /reservations/{id}` (FR-125, điều kiện 8)

**Quyết định:** trả `reservationId`, `status`, `expiresAt`, `orderId`, `releaseReason`. Truy vấn lọc theo `id` **và** `customer_id`. Mã sai dạng, không tồn tại, hoặc của khách khác đều trả `404` với mã `NOT_FOUND` đang có và cùng một thông báo. Tham số nhận dạng chuỗi và tự phân tích, để mã sai dạng không rơi vào nhánh `400` của `GlobalExceptionHandler`.

Đường này không qua Bulkhead mua, không gọi Redis. Ở Gateway nó đi route chung của flashsale-service vì route mua chỉ nhận `POST`; luật `CUSTOMER` cho `/reservations/**` đã có. Gateway không đổi.

**Lý do dùng lại `NOT_FOUND`:** không thêm mã lỗi nên `ErrorEnvelopeTest` không phải đổi. Đường `POST /reservations/` vẫn ra 404 vì mẫu `{id}` không khớp đoạn rỗng; `ReservationPathVariantsTest` đang khẳng định điều này và được giữ nguyên.

**Đã loại:** thêm mã `RESERVATION_NOT_FOUND` (đổi một khẳng định cũ mà 016 không cần phân biệt).

**Bổ sung (P2a):** đường này nằm ở `ReservationStatusController`, tách khỏi `ReservationController` của 014. Lý do: controller mua giữ nguyên hàm tạo và không phải tiêm thêm bên đọc theo đường khác.

## D242. Cấu hình

**Quyết định:** danh sách đầy đủ ở [contracts/config-delta.md](contracts/config-delta.md). Mỗi nhóm mới có lớp properties riêng, kiểm giá trị lúc khởi động. Không thêm thành phần vào `FlashSaleProperties`, vì đó là `record` và các test cũ (`ReadBackFenceTest`, `ReservationWriterTest`) gọi thẳng hàm dựng của nó.

## D243. Kiểm thử (điều kiện 9)

**Hai mức:**

- **Test nghiệp vụ** gọi thẳng lớp xử lý với PostgreSQL và Redis thật, đồng hồ giả, không cần Kafka. Phần lớn kịch bản nằm ở đây.
- **Test qua Kafka thật** chỉ kiểm phần nối: nhóm, thử lại, topic thông điệp hỏng, đọc từ đầu topic. Mỗi service có ít lớp loại này. Lớp mới bật bộ nghe thì dùng **container Kafka riêng** và `@DirtiesContext`, container đóng sau lớp đó: các ngữ cảnh Spring trong một module cùng nhóm bên nhận, nên dùng chung một Kafka sẽ giành partition của nhau.

**Tách test nặng:** nhãn JUnit `concurrency` (đã có từ 014) cho test đồng thời và nhãn `kafka` cho test qua broker. Trong lúc làm chỉ chạy nhóm cần thiết. Ở cổng của Phase chạy đủ, **từng module một**, vì 014 đã thấy chạy hai module cùng lúc gây test chập chờn. Test chờ theo điều kiện với giới hạn rộng, không khẳng định thời gian ngắn; đồng hồ giả lo phần hạn.

**Hai bản service:** dựng hai bộ đối tượng xử lý trong một JVM trên cùng cơ sở dữ liệu và Redis, theo mẫu `PurchaseTwoInstancesTest`.

**Gây lỗi:** `TcpRelay` cho Redis đứt hoặc mất phản hồi, và cho PostgreSQL bị chặn rồi mở lại (thêm `block()`, `unblock()`); container Redis riêng, tạm dừng rồi chạy tiếp, cho ca không lấy được mã đơn; máy chủ HTTP giả cho order-service và restaurant-service (503, treo, 404, thiếu mã, trạng thái lạ); trigger cơ sở dữ liệu cho lỗi lúc commit.

**Đột biến:** bảng ở [plan.md](plan.md) mục "Đột biến".

## D244. PostgreSQL ngừng lúc xử lý sự kiện (đã duyệt 2026-12-25)

**Vấn đề:** nếu mọi lỗi ngoài Redis chỉ được thử 3 lần, và PostgreSQL của flashsale-service ngừng lâu hơn khoảng 11 giây (3 lần chờ kết nối 3 giây và 2 lần nghỉ 1 giây), thì `OrderCancelled` vào topic thông điệp hỏng. Khi đó lượt giữ đang `ORDERED` sẽ **không bao giờ** được hoàn kho: job dự phòng chỉ xét `RESERVED`, và 015 không có công cụ phát lại. Đối soát cũng không báo, vì Redis và cơ sở dữ liệu vẫn khớp nhau.

`OrderCreated` bị mất theo cách này thì không sao: job dự phòng tự gắn lại đơn. Ở order-service, `FlashSaleReserved` bị mất thì job dự phòng hoàn kho; khách mất lượt mua nhưng suất không mất.

**Quyết định:** ở **bên nhận của flashsale-service**, mất kết nối cơ sở dữ liệu được xử lý như Redis mất kết nối: chờ 3 giây, thử lại không giới hạn, không vào topic thông điệp hỏng. Áp cho mọi loại sự kiện của bên nhận này. Nhận biết bằng một trong hai dấu hiệu:

- không lấy được kết nối hoặc không mở được giao dịch, kể cả khi pool cạn;
- SQLState trong chuỗi nguyên nhân thuộc nhóm `08` hoặc `57P`.

Mất kết nối đúng lúc commit thì không biết giao dịch đã ghi hay chưa. Thử lại vẫn an toàn: nếu đã ghi thì dấu đã xử lý chặn lần sau; nếu chưa ghi thì làm lại từ đầu, và Redis theo A10.

FR-209 và A12 đã sửa theo. Bên nhận của order-service **không đổi** (vẫn theo FR-111), vì mất `FlashSaleReserved` ở đó không làm mất suất.

**Đã loại:** giữ mức 3 lần (mất suất mà không có cảnh báo); mở rộng job dự phòng sang lượt `ORDERED` (phải hỏi order-service về mọi đơn đang chạy ở mỗi nhịp).

## D245. Việc cố ý không làm ở 015

- Không sửa `event-consumer-common`, payment-service, restaurant-service, cấu hình Gateway hay frontend.
- Không thêm công cụ phát lại thông điệp hỏng.
- Không tự sửa chênh lệch khi đối soát.
- Không dọn dòng `SENT` trong `outbox_events` (hạn chế số 7 của 014 còn nguyên).

## Đối chiếu chín điều kiện cho plan

| Điều kiện | Giải quyết ở |
|---|---|
| 1. Mã giữ chỗ trong `order-events` | D224, [contracts/order-events-delta.md](contracts/order-events-delta.md) |
| 2. Nối Kafka | D229, D230, D231, D232 |
| 3. Giao dịch và lời gọi mạng | D225, D226, D227, D228 |
| 4. `OrderCancelled` khi còn `RESERVED` | D224, D233, D234 |
| 5. Đối soát | D235, D238, D239 |
| 6. Số luồng bộ lập lịch | D240 |
| 7. Migration | D238 (flashsale-service `V2`); order-service không cần |
| 8. API cho 016 | D241, [contracts/reservation-status-api.md](contracts/reservation-status-api.md) |
| 9. Kiểm thử | D243, [plan.md](plan.md), [quickstart.md](quickstart.md) |
