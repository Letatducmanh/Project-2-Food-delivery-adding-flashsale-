# Feature Specification: phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

**Feature Branch**: `010-kafka-thanh-toan-nen`

**Created**: 2026-12-08

**Status**: Draft (đã làm rõ C1–C5 ở `/speckit-clarify` 2026-12-08; đã có plan và tasks 2026-12-09)

**Input**: User description: "Tính năng 010: phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD. P1: order-service phát các dòng outbox đang chờ lên topic `order-events` (ít nhất một lần, khóa là mã đơn), khung consumer dùng chung có chống xử lý trùng, Kafka UI xem được topic. P2: module payment-service, nhận `OrderCreated`, `OrderCompleted`, `OrderCancelled` của đơn COD để tạo và cập nhật bản ghi thanh toán."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6 và 6A (spec 010), `specs/008-order-service/contracts/outbox-events.md` (hợp đồng sự kiện, **không đổi**), `database/order-service/V1__init_schema.sql` và `database/payment-service/V1__init_schema.sql` (nguồn chuẩn cấu trúc bảng), `docs/dac-ta-use-case-chi-tiet-p4.md` (UC14 bước 9, UC15 bước 1–3), `.specify/memory/constitution.md`. Đây là tính năng **backend**, không đổi frontend. Implement theo Phase P1 → P2, mỗi Phase commit riêng. Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6.

## Clarifications

### Session 2026-12-08 (mô tả đầu vào, đã chốt, không hỏi lại)

- Q: Phát sự kiện theo cách nào? → A: Một job định kỳ ở order-service đọc các dòng `outbox_events` đang `PENDING` và phát lên topic `order-events`. Giao **ít nhất một lần**; khóa thông điệp là `aggregate_id` (mã đơn) để các sự kiện của cùng một đơn giữ thứ tự. Chỉ đánh dấu `SENT` sau khi Kafka xác nhận đã nhận.
- Q: Gửi lỗi thì sao? → A: Giữ `PENDING`, tăng `retry_count`, ghi `last_error`; quá số lần thì `FAILED`. Kafka tạm không có thì sự kiện không mất và được phát khi Kafka trở lại.
- Q: Nhiều bản order-service cùng chạy? → A: Không được phát trùng một dòng quá mức cho phép của "ít nhất một lần".
- Q: Chống xử lý trùng ở bên nhận? → A: Khung consumer dùng chung kiểm `processed_events` theo `eventId` (Idempotent Consumer).
- Q: payment-service ở 010 làm gì? → A: Module mới, `payment_db` với Flyway `V1` lấy nguyên từ `database/payment-service/V1__init_schema.sql` (không thiết kế lại). Chỉ dùng `payments` và `processed_events` (cùng `outbox_events` nếu cần); các bảng VNPay và hoàn tiền để cho spec 011. Đơn COD: `OrderCreated` → `payments` `PENDING` (số tiền = `totalAmount`, mỗi đơn đúng một bản ghi); `OrderCompleted` → `PAID` kèm `paid_at`; `OrderCancelled` khi còn `PENDING` → `CANCELLED`. Ghi `processed_events` và cập nhật `payments` trong cùng một giao dịch; nhận trùng thì bỏ qua; mọi cập nhật trạng thái là cập nhật có điều kiện theo `version`.
- Q: Ràng buộc? → A: Không phát `payment-events`; không đổi hợp đồng sự kiện của 008 (thấy phải đổi thì dừng và hỏi); không thêm đường HTTP công khai mới và không sửa Gateway nếu không bắt buộc; không sửa frontend; không đoán phiên bản dependency.
- Q: Không gồm? → A: VNPay, IPN, hoàn tiền, hủy đơn quá hạn (spec 011); giao diện thanh toán (spec 012); notification-service và WebSocket; Flash Sale; hiển thị trạng thái thanh toán ra API hay giao diện; đồng bộ `orders.payment_status` (ĐM-12).

### Session 2026-12-08 (`/speckit-clarify`)

- Q: Sự kiện của đơn VNPay đến payment-service khi spec 011 chưa làm thì xử lý thế nào (C1)? → A: Phương án A. Bỏ qua, ghi nhật ký cảnh báo (mã đơn, loại sự kiện, `eventId`), không tạo hay đổi `payments`, có ghi `processed_events`. Spec 011 sẽ thay nhánh này (FR-038).
- Q: `OrderCompleted` hoặc `OrderCancelled` đến trước `OrderCreated` (đơn chưa có bản ghi thanh toán) thì xử lý thế nào (C2)? → A: Phương án C. Với đơn COD, tạo bản ghi từ chính sự kiện đó: `OrderCompleted` tạo `PAID` (`paid_at` = `occurredAt`), `OrderCancelled` tạo `CANCELLED`. `OrderCreated` đến muộn gặp bản ghi đã có thì bỏ qua (FR-033). Không đổi hợp đồng 008 vì hai sự kiện này đã mang đủ `orderCode`, `customerId`, `paymentMethod`, `totalAmount` (FR-038).
- Q: `OrderCancelled` đến khi bản ghi COD đã `PAID` thì xử lý thế nào (C3)? → A: Phương án A. Giữ `PAID`, ghi nhật ký cảnh báo (mã đơn, `eventId`), ghi `processed_events`, xác nhận đã đọc; không thử lại, không đẩy vào nơi chứa thông điệp hỏng (FR-035).
- Q: Số lần phát lại tối đa trước khi `FAILED`, dòng `FAILED` có giữ các dòng sau của cùng đơn không, và có cần cách phát lại tay không (C4)? → A: Phương án C. Tối đa **10** lần (đổi được trong cấu hình); dòng `FAILED` **giữ lại** các dòng sau của cùng đơn (chúng ở `PENDING`, không phát, không tăng `retry_count`); **không có script phát lại**, người vận hành sửa bằng SQL theo hướng dẫn trong quickstart (FR-004, FR-006).
- Q: Có cần đường HTTP nội bộ ở payment-service để kiểm trạng thái thanh toán không (C5)? → A: Phương án A. Không có đường HTTP nghiệp vụ nào; smoke và demo kiểm bằng truy vấn `payment_db` (`psql` trong container PostgreSQL) và Kafka UI (FR-031, FR-041).

## User Scenarios & Testing *(mandatory)*

Tác nhân của tính năng này là **hệ thống** (order-service, payment-service) và **người vận hành** (sinh viên khi demo, kiểm thử, theo dõi Kafka UI). Khách và chủ quán không thấy thay đổi nào trên giao diện; giá trị với họ là sự kiện đơn hàng được truyền đi tin cậy để các spec sau (011, 015) xây được Saga.

### User Story 1 - Sự kiện đơn hàng được phát tin cậy lên Kafka (Priority: P1)

Là người vận hành hệ thống, khi khách đặt đơn và quán xử lý đơn, tôi muốn mỗi sự kiện mà order-service đã ghi vào outbox được phát lên topic `order-events` đúng thứ tự trong từng đơn, không mất kể cả khi Kafka tạm ngừng, và tôi nhìn thấy được thông điệp trên Kafka UI. Tôi cũng cần một khung nhận sự kiện dùng chung để mọi bên nhận về sau không xử lý một sự kiện hai lần.

**Why this priority**: Đây là hạ tầng sự kiện đầu tiên của hệ thống, dùng chung cho order, payment và flashsale. Không có phần này thì không service nào nhận được thay đổi của service khác (Nguyên tắc II). Lỗi ở đây lan sang mọi spec sau, nên phải đứng riêng và chạy được trước.

**Independent Test**: Với Kafka đang chạy, đặt một đơn COD và cho quán xác nhận, giao, hoàn tất qua API của 008: trên Kafka UI thấy topic `order-events` có các thông điệp `OrderCreated`, `OrderConfirmed`, `OrderDelivering`, `OrderCompleted` với khóa là mã đơn, theo đúng thứ tự, nội dung đúng hợp đồng 008; các dòng outbox tương ứng chuyển `SENT` và có thời điểm gửi. Dừng Kafka, đặt thêm một đơn: đặt hàng vẫn thành công, dòng outbox còn `PENDING`; bật lại Kafka: thông điệp xuất hiện và dòng chuyển `SENT`. Một bên nhận thử dùng khung consumer nhận cùng một thông điệp hai lần chỉ xử lý một lần.

**Acceptance Scenarios**:

*Phát sự kiện (order-service)*

1. **Given** outbox có một dòng `PENDING` (`OrderCreated` của đơn 41), Kafka đang chạy, **When** job phát chạy, **Then** topic `order-events` có đúng thông điệp đó với khóa `"41"` và nội dung JSON tương đương `payload` của dòng (có `eventId` = mã dòng; thứ tự khóa và khoảng trắng có thể khác); dòng chuyển `SENT`, `sent_at` có giá trị.
2. **Given** một đơn có ba dòng `PENDING` theo thứ tự tạo (`OrderCreated`, `OrderConfirmed`, `OrderDelivering`), **When** job phát, **Then** bên nhận đọc được ba thông điệp theo đúng thứ tự đó.
3. **Given** Kafka không chạy, **When** khách đặt đơn COD, **Then** đặt hàng vẫn thành công như ở 008; dòng outbox của đơn còn `PENDING` (không chuyển `FAILED` vì mất kết nối), không có dòng nào bị đánh dấu `SENT`.
4. **Given** có dòng `PENDING` tồn đọng do Kafka ngừng, **When** Kafka chạy lại, **Then** trong vòng 30 giây sau khi Kafka sẵn sàng (SC-002), các dòng đó được phát và chuyển `SENT`, không dòng nào bị mất.
5. **Given** Kafka nhận thông điệp nhưng order-service dừng trước khi kịp đánh dấu `SENT`, **When** order-service chạy lại, **Then** thông điệp được phát lại (được phép trùng theo "ít nhất một lần") và dòng chuyển `SENT`.
6. **Given** một dòng gửi lỗi do chính thông điệp đó (không phải do mất kết nối Kafka), **When** job thử lại, **Then** mỗi lần lỗi tăng `retry_count` một đơn vị và ghi `last_error` (cắt còn tối đa 500 ký tự); khi đạt 10 lần (mặc định, đổi được trong cấu hình) thì dòng chuyển `FAILED` và không được thử tự động nữa. Các dòng tạo sau của **cùng đơn** từ đó giữ `PENDING`, không được phát và không tăng `retry_count`, cho tới khi người vận hành sửa tay dòng `FAILED`; dòng của **đơn khác** vẫn phát bình thường.
7. **Given** hai bản order-service cùng chạy job phát trên cùng `order_db`, **When** có 100 dòng `PENDING`, **Then** mỗi dòng được một bản nhận phát trong một chu kỳ; không có dòng nào bị hai bản cùng phát trong cùng một chu kỳ (trùng chỉ còn xảy ra trong trường hợp ở kịch bản 5).
8. **Given** topic `order-events` có thông điệp, **When** người vận hành mở Kafka UI, **Then** thấy topic, số thông điệp, khóa và nội dung JSON của từng thông điệp.

*Khung nhận sự kiện dùng chung (Idempotent Consumer)*

9. **Given** một bên nhận dùng khung consumer, **When** nhận một sự kiện có `eventId` chưa có trong `processed_events` của service đó, **Then** xử lý nghiệp vụ và ghi `processed_events` (`event_id`, `topic`, `event_type`) trong **cùng một giao dịch**.
10. **Given** `eventId` đã có trong `processed_events`, **When** nhận lại sự kiện đó (Kafka giao lại hoặc job phát lại), **Then** bỏ qua, không đổi dữ liệu nghiệp vụ, và xác nhận đã đọc thông điệp.
11. **Given** xử lý nghiệp vụ lỗi giữa chừng, **When** giao dịch hủy, **Then** cả thay đổi nghiệp vụ lẫn dòng `processed_events` đều không được ghi, và sự kiện được nhận lại để xử lý lần sau.
12. **Given** hai lần giao cùng một sự kiện đến cùng lúc ở hai luồng hoặc hai bản, **When** cả hai xử lý, **Then** đúng một lần có hiệu lực, lần kia bỏ qua như trùng.

---

### User Story 2 - payment-service ghi nhận thanh toán của đơn COD (Priority: P2)

Là hệ thống, khi một đơn COD được tạo, hoàn tất hoặc bị hủy, payment-service nhận sự kiện tương ứng và giữ một bản ghi thanh toán duy nhất cho đơn đó: "chờ thu tiền" khi đơn mới tạo, "đã thu" khi đơn hoàn tất, "đã hủy" khi đơn bị hủy trước khi thu. Đây là nền của payment-service để spec 011 thêm VNPay và hoàn tiền.

**Why this priority**: UC15 phần COD và là bên nhận thật đầu tiên của `order-events`, chứng minh trọn chuỗi Outbox → Kafka → Idempotent Consumer giữa hai service. Phụ thuộc P1 (phải có sự kiện được phát), nên đứng sau.

**Independent Test**: Chạy order-service, payment-service và Kafka. Đặt một đơn COD tổng 105.000 đồng: `payment_db` có đúng một bản ghi của đơn, COD, `PENDING`, số tiền 105.000. Quán xác nhận, giao, hoàn tất: bản ghi chuyển `PAID`, có thời điểm thu. Đơn COD khác bị khách hủy: bản ghi chuyển `CANCELLED`. Phát lại thủ công cùng thông điệp: không có bản ghi thứ hai, trạng thái không đổi.

**Acceptance Scenarios**:

1. **Given** payment-service chưa có bản ghi của đơn 41, **When** nhận `OrderCreated` của đơn 41 với `paymentMethod = COD`, `totalAmount = 105000`, **Then** có đúng một bản ghi thanh toán: mã đơn 41, mã hiển thị, khách, phương thức COD, số tiền 105.000, trạng thái `PENDING`, chưa có thời điểm thu; và `processed_events` có `eventId` đó, cả hai ghi trong cùng một giao dịch.
2. **Given** bản ghi của đơn 41 đang `PENDING`, **When** nhận `OrderCompleted` của đơn 41, **Then** bản ghi chuyển `PAID`, thời điểm thu có giá trị (giả định A3), `version` tăng một.
3. **Given** bản ghi của đơn 42 (COD) đang `PENDING`, **When** nhận `OrderCancelled` của đơn 42, **Then** bản ghi chuyển `CANCELLED`, không có thời điểm thu.
4. **Given** đã xử lý `OrderCreated` có `eventId` E, **When** nhận lại thông điệp có `eventId` E, **Then** bỏ qua; vẫn đúng một bản ghi thanh toán, không đổi trạng thái, không lỗi.
5. **Given** bản ghi đã `PAID`, **When** nhận lại `OrderCompleted` (cùng hoặc khác `eventId`), **Then** không đổi gì (`paid_at` giữ giá trị cũ).
6. **Given** bản ghi đã `CANCELLED`, **When** nhận lại `OrderCancelled`, **Then** không đổi gì.
7. **Given** nhận `OrderConfirmed` hoặc `OrderDelivering`, **When** xử lý, **Then** payment-service không đổi dữ liệu thanh toán (giả định A2).
8. **Given** hai sự kiện làm đổi trạng thái cùng một bản ghi được xử lý đồng thời, **When** cả hai ghi, **Then** chỉ một cập nhật có điều kiện theo `version` thành công; bên còn lại đọc lại trạng thái mới và áp quy tắc của FR-034 đến FR-036 (không ghi đè mù).
9. **Given** payment-service tạm ngừng trong khi order-service vẫn phát sự kiện, **When** payment-service chạy lại, **Then** nó đọc tiếp từ vị trí đã xác nhận và xử lý mọi sự kiện bỏ lỡ; không sự kiện nào bị mất.
10. **Given** sự kiện (`OrderCreated`, `OrderCompleted` hoặc `OrderCancelled`) của đơn có `paymentMethod = VNPAY` đến, **When** payment-service xử lý, **Then** không tạo hay đổi bản ghi thanh toán nào, ghi nhật ký cảnh báo kèm mã đơn, loại sự kiện và `eventId`, ghi `processed_events`, và xác nhận đã đọc.
11. **Given** đơn COD 43 chưa có bản ghi thanh toán, **When** nhận `OrderCompleted` của đơn 43, **Then** tạo bản ghi `PAID` với số tiền = `totalAmount`, `paid_at` = `occurredAt` của sự kiện; **When** sau đó nhận `OrderCreated` của đơn 43, **Then** không tạo thêm, bản ghi giữ `PAID`.
12. **Given** đơn COD 44 chưa có bản ghi thanh toán, **When** nhận `OrderCancelled` của đơn 44, **Then** tạo bản ghi `CANCELLED`, không có thời điểm thu; `OrderCreated` đến sau không đổi gì.
13. **Given** bản ghi COD của đơn 45 đã `PAID`, **When** nhận `OrderCancelled` của đơn 45, **Then** giữ `PAID` (`paid_at` không đổi), ghi nhật ký cảnh báo kèm mã đơn và `eventId`, ghi `processed_events`, xác nhận đã đọc, không thử lại.

---

### Edge Cases

- **Thứ tự khi một sự kiện kẹt:** đơn có `OrderCreated` gửi lỗi lặp lại trong khi `OrderConfirmed` của cùng đơn gửi được. Job MUST NOT phát sự kiện sau của một đơn khi sự kiện trước của cùng đơn còn `PENDING` hoặc đã `FAILED` (FR-006). Đơn đó bị dừng phát tới khi người vận hành sửa tay dòng `FAILED`; các đơn khác không bị ảnh hưởng.
- **Người vận hành sửa tay dòng `FAILED`:** sau khi tìm ra và khắc phục nguyên nhân, đặt dòng về `PENDING` và `retry_count = 0` bằng SQL theo quickstart; lần quét sau phát dòng đó rồi tới các dòng bị giữ của cùng đơn, đúng thứ tự.
- **Kafka ngừng lâu:** mất kết nối Kafka không làm tăng `retry_count` tới `FAILED` (FR-005); các dòng nằm `PENDING` đến khi Kafka trở lại. Job không được làm nghẽn order-service (đặt hàng, xử lý đơn vẫn chạy).
- **Dòng outbox `PENDING` cũ của 008:** `order_db` hiện có dòng `PENDING` từ smoke, dữ liệu mẫu và kiểm tay của 008 và 009. Lần chạy đầu của 010 sẽ phát tất cả, và payment-service (nếu đã chạy) sẽ tạo bản ghi thanh toán cho các đơn cũ đó. Cách dọn hoặc chấp nhận do plan chốt (điều kiện P7).
- **`OrderCompleted` hoặc `OrderCancelled` đến trước `OrderCreated`** (chỉ xảy ra khi phát tay sai thứ tự, vì FR-006 giữ thứ tự): tạo bản ghi từ chính sự kiện đó (FR-038); `OrderCreated` đến sau bị bỏ qua. Trạng thái cuối giống như khi đến đúng thứ tự.
- **`OrderCancelled` khi bản ghi đã `PAID`:** máy trạng thái của 008 không cho hủy sau khi hoàn tất, nên không thể xảy ra; phòng thủ: giữ `PAID`, ghi cảnh báo (FR-035).
- **`OrderCompleted` khi bản ghi đã `CANCELLED`:** cũng không thể xảy ra theo máy trạng thái; phòng thủ đối xứng với FR-035: giữ `CANCELLED`, ghi cảnh báo (FR-034).
- **Sự kiện của đơn VNPay:** bỏ qua, ghi cảnh báo (FR-038).
- **`OrderCreated` thứ hai cho cùng đơn với `eventId` khác** (không nên xảy ra): bản ghi đã có thì không tạo thêm (ràng buộc `uq_payments_order`), coi là đã xử lý, không lỗi.
- **Thông điệp hỏng** (JSON sai, thiếu trường bắt buộc, `totalAmount` không dương, loại sự kiện lạ): không được chặn các thông điệp sau trên topic; cách thử lại và chỗ đẩy thông điệp hỏng ra do plan chốt (điều kiện P4).
- **Database của bên nhận tạm lỗi:** xử lý thất bại, không xác nhận đã đọc; sự kiện được nhận lại khi database trở lại.
- **`last_error` dài:** cắt còn 500 ký tự (độ dài cột).
- **Đơn bị hủy rồi sự kiện `OrderCreated` mới đến** (chỉ xảy ra khi phát tay): bản ghi `CANCELLED` đã có nên không tạo thêm, không đổi (FR-033).

## Requirements *(mandatory)*

### Functional Requirements

**Phát sự kiện từ outbox (P1, order-service)**

- **FR-001**: order-service MUST có một job chạy định kỳ đọc các dòng `outbox_events` ở trạng thái `PENDING` theo thứ tự tạo và phát lên topic ghi ở cột `topic` (với order-service là `order-events`). Nhịp quét và cỡ lô do plan chốt (điều kiện P2).
- **FR-002**: Mỗi thông điệp MUST có khóa = `aggregate_id` của dòng và giá trị = nội dung JSON tương đương `payload` (thứ tự khóa và khoảng trắng có thể khác vì JSONB chuẩn hóa) (hợp đồng `specs/008-order-service/contracts/outbox-events.md`, `eventId` = `outbox_events.id`). 010 MUST NOT đổi hợp đồng này; nếu plan thấy cần đổi thì dừng và hỏi sinh viên.
- **FR-003**: Một dòng MUST chỉ chuyển `SENT` (kèm `sent_at`) **sau khi** Kafka xác nhận đã nhận thông điệp. Không có xác nhận (lỗi, quá thời gian chờ) thì dòng không được `SENT`.
- **FR-004**: Gửi lỗi do chính thông điệp MUST tăng `retry_count` một đơn vị và ghi `last_error` (tối đa 500 ký tự); đạt số lần tối đa (mặc định **10**, lấy từ cấu hình) thì chuyển `FAILED` và job không thử tự động nữa. 010 MUST NOT có script hay đường phát lại tự động cho dòng `FAILED`; người vận hành sửa bằng SQL (đặt `status = PENDING`, `retry_count = 0`, chỉ cho dòng `FAILED` theo mã dòng), với câu lệnh mẫu và điều kiện an toàn ghi trong quickstart của plan.
- **FR-005**: Kafka không kết nối được MUST NOT làm dòng chuyển `FAILED`; dòng giữ `PENDING` và được phát khi Kafka trở lại, không cần thao tác tay. Cách phân biệt "mất kết nối" với "lỗi của thông điệp" và cách đếm lần thử khi mất kết nối do plan chốt (điều kiện P2).
- **FR-006**: Với cùng một `aggregate_id`, job MUST NOT phát một dòng khi còn dòng tạo trước đó của cùng `aggregate_id` chưa `SENT` (`PENDING` hoặc `FAILED`), để giữ thứ tự trong từng đơn. Dòng bị giữ vì lý do này MUST ở `PENDING` và MUST NOT tăng `retry_count`; job MUST ghi nhật ký cảnh báo đơn đang bị giữ (mã đơn, mã dòng `FAILED`). Dòng của `aggregate_id` khác MUST vẫn được phát.
- **FR-007**: Khi nhiều bản order-service cùng chạy job, một dòng MUST được nhiều nhất một bản nhận phát trong cùng một lượt; bản này không chờ dòng đang do bản khác xử lý. Cơ chế do plan chốt (điều kiện P2). Phát trùng chỉ còn được phép ở trường hợp Kafka đã nhận nhưng việc đánh dấu `SENT` thất bại.
- **FR-008**: Job phát MUST chạy tách khỏi luồng xử lý yêu cầu của người dùng: Kafka chậm hay ngừng không làm đặt hàng hay đổi trạng thái đơn chậm đi hoặc thất bại.
- **FR-009**: Job MUST ghi nhật ký đủ để người vận hành biết số dòng đã phát, số dòng lỗi và dòng chuyển `FAILED` (mã dòng, loại sự kiện, mã đơn, lỗi).

**Topic và quan sát (P1)**

- **FR-010**: Topic `order-events` MUST tồn tại trước khi có bên nhận cần đọc; số partition và cách tạo (khai báo rõ hay để Kafka tự tạo) do plan chốt (điều kiện P3).
- **FR-011**: Người vận hành MUST xem được topic `order-events`, khóa và nội dung từng thông điệp, và nhóm bên nhận của payment-service cùng độ trễ đọc trên Kafka UI đã có trong Docker Compose.

**Khung nhận sự kiện dùng chung (P1)**

- **FR-020**: MUST có một khung nhận sự kiện dùng chung cho các service (dùng lần đầu ở payment-service, sau này ở order-service và flashsale-service) bảo đảm: kiểm `eventId` trong `processed_events` của chính service đó; chưa có thì xử lý nghiệp vụ và ghi `processed_events` (`event_id`, `topic`, `event_type`) trong **cùng một giao dịch**; đã có thì bỏ qua và xác nhận đã đọc.
- **FR-021**: Hai lần giao cùng `eventId` đồng thời MUST cho đúng một lần có hiệu lực (khóa chính `processed_events.event_id` là chốt chặn cuối); lần kia được coi là trùng, không phải lỗi.
- **FR-022**: Xử lý lỗi MUST hủy cả thay đổi nghiệp vụ lẫn `processed_events` và không xác nhận đã đọc, để sự kiện được giao lại. Số lần thử lại, khoảng chờ và nơi đẩy thông điệp hỏng (không chặn cả topic) do plan chốt (điều kiện P4).
- **FR-023**: Bên nhận MUST chỉ xác nhận đã đọc sau khi giao dịch xử lý đã ghi xong (hoặc đã xác định là trùng).

**payment-service nền (P2)**

- **FR-030**: MUST có dịch vụ `payment-service` chạy độc lập, đăng ký với Discovery, có database riêng `payment_db` do migration `V1` tạo **nguyên văn** từ `database/payment-service/V1__init_schema.sql` (không thiết kế lại; kiểm cấu trúc ở chế độ chỉ đối chiếu). payment-service MUST NOT đọc database của service khác.
- **FR-031**: payment-service ở 010 MUST NOT có đường HTTP nghiệp vụ nào (kể cả đường nội bộ không qua Gateway); chỉ có các đường quản trị sức khỏe ở cổng quản trị, không mở ra ngoài. Gateway không đổi. payment-service MUST NOT ghi hay phát `payment-events`, và chỉ ghi vào `payments` và `processed_events`. Các bảng `payment_transactions`, `vnpay_ipn_logs`, `refunds` để nguyên cho spec 011.
- **FR-032**: payment-service MUST nhận `order-events` qua khung ở FR-020 với một nhóm bên nhận riêng.

**Xử lý sự kiện đơn COD (P2, UC15 phần COD)**

- **FR-033**: Nhận `OrderCreated` có `paymentMethod = COD` MUST tạo đúng một bản ghi `payments`: `order_id` = `orderId`, `order_code` = `orderCode`, `customer_id` = `customerId`, `method = COD`, `amount` = `totalAmount`, `status = PENDING`, `paid_at` trống. Đơn đã có bản ghi thì không tạo thêm và không lỗi.
- **FR-034**: Nhận `OrderCompleted` của đơn có bản ghi COD đang `PENDING` MUST chuyển bản ghi sang `PAID` và đặt `paid_at` (giả định A3). Bản ghi đã `PAID` thì không đổi. Bản ghi đã `CANCELLED` (không thể xảy ra theo máy trạng thái 008) MUST giữ `CANCELLED` và ghi nhật ký cảnh báo (mã đơn, `eventId`), đối xứng với FR-035.
- **FR-035**: Nhận `OrderCancelled` của đơn có bản ghi đang `PENDING` MUST chuyển sang `CANCELLED`. Bản ghi đã `CANCELLED` thì không đổi. Bản ghi đã `PAID` (không thể xảy ra theo máy trạng thái 008) MUST giữ `PAID` (`paid_at` không đổi) và ghi nhật ký cảnh báo (mã đơn, `eventId`).
- Ở mọi trường hợp "không đổi" và "giữ nguyên" của FR-033 đến FR-035, sự kiện vẫn được coi là đã xử lý: ghi `processed_events`, xác nhận đã đọc, không thử lại, không đẩy vào nơi chứa thông điệp hỏng.
- **FR-036**: Mọi đổi trạng thái của `payments` MUST là cập nhật có điều kiện theo trạng thái cũ và `version` (tăng `version`, cập nhật `updated_at`); cập nhật không trúng dòng nào thì đọc lại và áp lại FR-034, FR-035 thay vì ghi đè.
- **FR-037**: Sự kiện `OrderConfirmed`, `OrderDelivering` và loại sự kiện chưa biết MUST NOT đổi dữ liệu thanh toán (giả định A2).
- **FR-038**: `OrderCompleted` hoặc `OrderCancelled` của đơn **COD** chưa có bản ghi thanh toán MUST tạo bản ghi từ chính sự kiện đó (các trường như FR-033): `OrderCompleted` tạo `PAID` với `paid_at` = `occurredAt`; `OrderCancelled` tạo `CANCELLED`. Sự kiện (bất kỳ loại nào) của đơn có `paymentMethod = VNPAY` MUST NOT tạo hay đổi bản ghi thanh toán; payment-service ghi nhật ký cảnh báo (mã đơn, loại sự kiện, `eventId`) và coi sự kiện là đã xử lý (ghi `processed_events`). Spec 011 sẽ thay nhánh VNPay này.
- **FR-039**: payment-service MUST NOT đổi `orders.payment_status` hay bất kỳ dữ liệu nào của order-service (ĐM-12 không thuộc 010).

**Triển khai (P1, P2)**

- **FR-040**: payment-service MUST chạy được ở cả hai chế độ đã có của dự án: từ máy host (IDE hoặc `mvnw`) với hạ tầng Docker, và trong container ở profile `gateway` của Docker Compose; cổng ứng dụng và cổng quản trị không mở ra máy host ở chế độ container (Nguyên tắc III).
- **FR-041**: Mỗi Phase MUST có kịch bản smoke cho luồng chính: P1 kiểm thông điệp trên `order-events` và trạng thái `SENT`; P2 kiểm bản ghi thanh toán đi qua `PENDING` → `PAID` và `PENDING` → `CANCELLED` bằng truy vấn `payment_db` (`psql` trong container PostgreSQL), không qua HTTP.

### Key Entities *(include if feature involves data)*

- **Sự kiện chờ phát** (`order_db.outbox_events`, đã có từ 008): mã sự kiện (UUID, cũng là `eventId`), loại tổng hợp (`Order`), mã đơn (khóa thông điệp), loại sự kiện, topic, nội dung JSON, trạng thái (`PENDING`, `SENT`, `FAILED`), số lần thử, lỗi gần nhất, thời điểm tạo, thời điểm gửi. 010 chỉ đọc và cập nhật trạng thái, số lần thử, lỗi, thời điểm gửi; không đổi cấu trúc.
- **Thông điệp `order-events`**: khóa = mã đơn; giá trị = nội dung sự kiện theo hợp đồng 008 (`eventId`, `eventType`, `occurredAt`, `orderId`, `orderCode`, `orderType`, `customerId`, `restaurantId`, `merchantId`, `paymentMethod`, `totalAmount`, `status`, cùng trường thêm theo loại).
- **Sự kiện đã xử lý** (`processed_events`, mỗi service một bảng riêng): mã sự kiện (khóa chính), topic, loại sự kiện, thời điểm xử lý.
- **Thanh toán** (`payment_db.payments`): mã đơn (duy nhất), mã hiển thị, khách, phương thức (COD ở 010), số tiền (đồng, > 0), trạng thái (`PENDING`, `PAID`, `CANCELLED` dùng ở 010; `FAILED`, `REFUNDED` để cho 011), thời điểm thu, số phiên bản.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Trong kịch bản smoke, 100% sự kiện của một đơn COD đi hết vòng đời (tạo, xác nhận, giao, hoàn tất) có mặt trên `order-events` theo đúng thứ tự, và mọi dòng outbox tương ứng ở `SENT` trong vòng 10 giây sau thao tác cuối.
- **SC-002**: Dừng Kafka, đặt 5 đơn, bật lại Kafka: cả 5 đơn đặt thành công khi Kafka ngừng, và cả 5 sự kiện `OrderCreated` được phát trong vòng 30 giây sau khi Kafka sẵn sàng; không dòng nào `FAILED`.
- **SC-003**: Giao cùng một sự kiện 10 lần (kể cả đồng thời) cho bên nhận chỉ tạo đúng một thay đổi nghiệp vụ và một dòng `processed_events`.
- **SC-004**: Mỗi đơn COD có đúng một bản ghi thanh toán; số tiền bằng tổng tiền của đơn ở 100% đơn trong smoke.
- **SC-005**: Đơn COD hoàn tất có bản ghi `PAID` kèm thời điểm thu; đơn COD hủy khi chưa thu có bản ghi `CANCELLED`; cả hai trong vòng 10 giây sau thao tác trên đơn.
- **SC-006**: Hai bản order-service cùng chạy với 100 dòng chờ: mỗi dòng xuất hiện trên topic đúng một lần (khi không có sự cố giữa lúc gửi và lúc đánh dấu).
- **SC-007**: Một thông điệp hỏng trên `order-events` không làm các thông điệp sau đó chậm quá thời gian thử lại đã cấu hình; các thông điệp hợp lệ phía sau vẫn được xử lý.
- **SC-008**: Hai điểm lõi được kiểm đột biến theo `docs/cat-giam-pham-vi.md` mục 6A: (a) nhận trùng một thông điệp không xử lý hai lần; (b) Kafka tạm lỗi thì sự kiện không mất. Đột biến nhỏ ở mỗi điểm (bỏ kiểm `processed_events`, ghi `processed_events` ngoài giao dịch; đánh dấu `SENT` trước khi Kafka xác nhận, tăng số lần thử khi mất kết nối) đều làm ít nhất một test đỏ.
- **SC-009**: Toàn bộ test hiện có của order-service vẫn xanh sau khi thêm job phát; frontend không đổi.
- **SC-010**: Với một đơn COD, mọi thứ tự đến của `OrderCreated` cùng một sự kiện kết thúc (`OrderCompleted` hoặc `OrderCancelled`) cho cùng một trạng thái thanh toán cuối và đúng một bản ghi; có test cho cả hai thứ tự của từng sự kiện kết thúc.
- **SC-011**: Khi một dòng outbox của đơn A thành `FAILED`, các dòng sau của đơn A không xuất hiện trên topic, còn dòng của đơn B tạo sau vẫn xuất hiện trong một chu kỳ quét; sau khi sửa tay dòng `FAILED` về `PENDING`, toàn bộ sự kiện của đơn A xuất hiện đúng thứ tự.

## Assumptions

**Giả định đã dùng để viết spec (sinh viên duyệt; sai thì sửa ở clarify)**

- **A1**: Nhịp phát không cần thời gian thực; vài giây trễ giữa thao tác trên đơn và thông điệp trên Kafka là chấp nhận được (giao diện đã hỏi lại trạng thái mỗi 5 giây theo spec 009).
- **A2**: payment-service bỏ qua `OrderConfirmed`, `OrderDelivering` và loại sự kiện lạ mà không đổi dữ liệu. Việc ghi `processed_events` cho các sự kiện bỏ qua này đã chốt ở plan (D137): mọi sự kiện có phong bì hợp lệ đều được ghi.
- **A3**: Thời điểm thu tiền (`paid_at`) của đơn COD lấy theo `occurredAt` của `OrderCompleted` (lúc quán bấm "đã giao", cũng là lúc thu tiền), không theo lúc payment-service xử lý; nhờ vậy giao lại hay trễ không đổi giá trị.
- **A4**: `payments.customer_id` và `order_code` lấy từ sự kiện `OrderCreated`; payment-service không gọi service nào khác để bổ sung.
- **A5**: Khung consumer dùng chung ở P1 được kiểm bằng một bên nhận thử trong test (chưa có bên nhận thật cho tới P2).
- **A6**: `payment_db` và role `payment_svc` đã có sẵn trong script khởi tạo PostgreSQL (`database/postgres-init`); 010 không cần sửa script này.
- **A7**: Thông điệp của 008 dùng `eventId` trong nội dung; 010 không bắt buộc thêm header. Nếu plan muốn thêm header (ví dụ loại sự kiện) thì nội dung vẫn giữ nguyên hợp đồng 008.

**Câu hỏi C1–C5:** đã chốt ở `/speckit-clarify` 2026-12-08 (xem mục Clarifications); không còn câu hỏi mở.

**Điều kiện cho plan (không tự quyết ở spec; plan phải tra, kiểm và chốt, cần thì hỏi sinh viên)**

- **P1. Phiên bản Kafka client.** Tra start.spring.io hoặc tài liệu chính thức để lấy dependency và phiên bản `spring-kafka`, `kafka-clients` do Spring Boot 4.1.2 quản lý, kiểm tương thích với broker Kafka 4.3.1 trong Docker Compose; không đoán; ghi vào `docs/phien-ban-cong-nghe.md` từ cây phụ thuộc Maven thật.
- **P2. Chọn dòng khi nhiều bản và nhịp quét.** Cách job chọn dòng `PENDING` an toàn khi nhiều bản order-service (ví dụ khóa dòng và bỏ qua dòng đang bị khóa), cách giữ thứ tự theo đơn (FR-006) cùng với cách chọn đó, nhịp quét, cỡ lô, thời gian chờ xác nhận của Kafka, cách phân biệt mất kết nối với lỗi thông điệp (FR-005), và có chạy giao dịch dài trong lúc chờ Kafka hay không.
- **P3. Topic `order-events`.** Số partition (ảnh hưởng thứ tự và số bên nhận song song), hệ số sao chép (1 ở môi trường dev), và cách tạo: khai báo trong ứng dụng, script khởi tạo, hay để Kafka tự tạo.
- **P4. Thông điệp lỗi ở bên nhận.** Số lần thử lại và khoảng chờ; nơi đẩy thông điệp hỏng (ví dụ topic riêng cho thông điệp lỗi) để không chặn cả partition; cách người vận hành xem và xử lý thông điệp đó; xử lý lỗi giải mã JSON.
- **P5. Chiến lược kiểm thử có Kafka thật.** Testcontainers (Kafka cùng phiên bản 4.3.1) hay Kafka của Docker Compose cho test tích hợp; cách mô phỏng Kafka ngừng rồi chạy lại; cách làm đột biến thủ công cho hai điểm lõi ở SC-008; `giai-thich-kiem-thu.md` một trang cho 010 theo mục 6 điều 5.
- **P6. Cổng của payment-service.** Chọn cổng ứng dụng và cổng quản trị từ các cổng chưa dùng (8080–8087, 8089, 8761 đã dùng; 8088 bị tránh theo `docs/tien-do-thiet-ke-csdl.md`, bộ `exp-*`), không trùng cổng Kafka UI 8089. Plan đã chốt 8090 (ứng dụng) và 8091 (quản trị).
- **P7. Dữ liệu cũ và dọn dữ liệu thử.** Các dòng outbox `PENDING` cũ trong `order_db` (từ 008, 009) sẽ được phát ở lần chạy đầu: nêu cách dọn (ví dụ đánh dấu trước) hoặc cách chấp nhận (để payment-service tạo bản ghi cho đơn cũ), có số liệu đếm trước khi quyết. Cập nhật `scripts/clean-test-data.ps1` để dọn dữ liệu thử ở `payment_db` (hiện script chỉ dọn `identity_db`, `restaurant_db`), giữ nguyên các nguyên tắc an toàn đã có (xem thử mặc định, sao lưu, xóa có điều kiện).
- **P8. Tích hợp dự án.** Thêm `payment-service` vào `pom.xml` gốc, Docker Compose (profile `gateway`, phụ thuộc Kafka, PostgreSQL, Discovery; cấu hình nối Kafka bằng listener nội bộ `kafka:19092` trong container và `localhost:9094` từ máy host), Dockerfile theo mẫu các module đã có, script smoke `scripts/smoke-010.ps1`. Gateway chỉ sửa nếu bắt buộc (mặc định không cần vì không có đường công khai). order-service cũng cần cấu hình Kafka ở cả hai chế độ.
- **P9. Vị trí của khung consumer dùng chung.** Repo chưa có module dùng chung; plan chọn giữa module thư viện mới trong `pom.xml` gốc hoặc chép mẫu vào từng service, và nêu lý do (đồ án một người, 9 service theo Nguyên tắc I: module thư viện không phải service).

**Phụ thuộc**

- order-service (008) đã ghi outbox cho `OrderCreated`, `OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, `OrderCancelled`; giao diện 009 tạo được đơn COD để thử bằng tay.
- Kafka 4.3.1 (KRaft) và Kafka UI v1.5.0 đã có trong `docker-compose.yml`; PostgreSQL có sẵn `payment_db`.
- Discovery (001) cho payment-service đăng ký.

**Ghi chú cho báo cáo**

- UC15 trong `docs/dac-ta-use-case-chi-tiet-p4.md` cần thêm một dòng ở "Luồng thay thế / ngoại lệ" (đánh số **1a**): payment-service nhận `OrderCompleted` hoặc `OrderCancelled` của đơn COD khi chưa có bản ghi `payments` thì tạo bản ghi từ chính sự kiện đó (`PAID` kèm `paid_at` theo `occurredAt`, hoặc `CANCELLED`); `OrderCreated` đến muộn thấy bản ghi đã có thì bỏ qua (C2, FR-038). Chưa sửa `docs/` ở tính năng này; cập nhật trong lần đồng bộ tài liệu lớn khi code freeze (`docs/cat-giam-pham-vi.md` mục 6 điều 6).
