# Feature Specification: tạo đơn Flash Sale từ lượt giữ suất, hoàn kho và đối soát khi đóng phiên

**Feature Branch**: `015-fs-don-hoan-kho`

**Created**: 2026-12-25

**Status**: Draft (đã clarify 2026-12-25, chờ sinh viên duyệt trước `/speckit-plan`)

**Input**: User description: "Tính năng 015: tạo đơn Flash Sale từ lượt giữ suất, hoàn kho khi đơn bị hủy hoặc không tạo được, và đối soát tồn kho khi đóng phiên (UC16 phần order-service, UC40.1, UC39.2). P1: đơn Flash Sale được tạo từ lượt giữ. P2: hoàn kho. P3: đối soát và dọn Redis khi đóng phiên."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6, 6A (spec 015, 016), 7.2; `docs/dac-ta-use-case-chi-tiet-p5.md` (UC16, UC39, UC40); `docs/dac-ta-use-case-chi-tiet.md` (ĐM-04, ĐM-14, ĐC-02, ĐC-12); `docs/thiet-ke-csdl.md` mục 4.5 và 5; `database/flashsale-service/V1__init_schema.sql`; `database/order-service/V1`, `V2`, `V3`; `specs/014-fs-giu-suat/` (`contracts/flashsale-reserved-event.md` mục 4, `contracts/redis-scripts.md` mục 3, `contracts/purchase-api.md`, `research.md` D209–D214, D222, `tinh-nang-014-ket-qua.md` mục 6 và 7); `specs/013-fs-phien/contracts/redis-keys.md`; `specs/008-order-service/contracts/outbox-events.md` và `restaurant-internal-api.md`; `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`; `specs/011-vnpay-hoan-tien-qua-han/research.md` D152–D157; mã hiện có của `event-consumer-common`, order-service và flashsale-service; `.specify/memory/constitution.md`.

Đây là tính năng **backend** (order-service, flashsale-service, Docker Compose), **không đổi frontend**. Đây là **trọng tâm của đồ án**: không rút ngắn phần kiểm thử. Implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng. Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6.

**Từ dùng trong tài liệu:**

- **Lượt giữ**: một dòng `flash_sale_reservations`. **Mã giữ chỗ** là khóa chính của nó.
- **Đơn Flash Sale**: đơn có `order_type = FLASH_SALE`. **Đơn thường**: đơn có `order_type = NORMAL`.
- **Hoàn kho**: chuyển lượt giữ sang `RELEASED`, giảm `sold_quantity`, cộng lại suất trên Redis và bỏ khách khỏi `fs:buyers`.
- **Lượt giữ chưa hoàn kho**: lượt giữ ở `RESERVED`, `ORDERED` hoặc `COMPLETED`.
- **H**: thời hạn giữ chỗ (014, mặc định 5 phút). **G**: ân hạn trước khi hủy đơn quá hạn thanh toán (011, mặc định 30 giây). **Y**: hạn quán xác nhận (011, mặc định 7 phút).
- **Ân hạn của job dự phòng**: khoảng chờ thêm sau `expiresAt` trước khi job dự phòng xét một lượt giữ (mặc định 30 giây). Khác với G.
- **Khoảng đệm đối soát**: khoảng chờ thêm sau giờ kết thúc + H trước khi đối soát phiên (mặc định 2 phút).

## Clarifications

### Session 2026-12-25 (`/speckit-clarify`)

Sinh viên chốt sẵn câu trả lời, không hỏi lại. Sinh viên cũng duyệt A4 (kèm khoảng đệm ở câu (d)) và A5.

- Q: Job dự phòng xác định "chưa có đơn" bằng cách nào (a)? → A: Sau `expiresAt` cộng ân hạn (cấu hình, mặc định 30 giây), hỏi order-service qua một đường đọc nội bộ dưới `/internal` bằng OpenFeign, theo lô mã giữ chỗ. Phản hồi có mã đơn, trạng thái và lý do hủy. Có đơn chưa hủy: chuyển lượt giữ sang trạng thái đúng với đơn (`ORDERED`, hoặc `COMPLETED` nếu đơn đã hoàn tất). Có đơn đã hủy: hoàn kho với lý do theo FR-201. Không có đơn: hoàn kho `ORDER_NOT_CREATED`. Không hỏi được: không đổi gì, để nhịp sau. Ân hạn phải dài hơn thời gian tối đa từ lúc order-service kiểm lại hạn tới lúc giao dịch tạo đơn kết thúc; plan chứng minh điều này.
- Q: Redis lỗi đúng lúc hoàn kho thì thứ tự và cách thử lại ra sao (b)? → A: Trong một giao dịch: khóa dòng suất bán trước rồi mới tới lượt giữ (cùng thứ tự với đường mua), đổi trạng thái có điều kiện, giảm `sold_quantity`, chạy `ROLLBACK` cuối cùng, rồi commit. Redis mất kết nối hoặc hết giờ: hoàn tác giao dịch và thử lại không giới hạn số lần, có khoảng chờ, **không** vào topic thông điệp hỏng; lỗi khác vẫn theo mức 3 lần rồi vào topic thông điệp hỏng. Ở job dự phòng thì nhịp sau thử lại. Không thêm migration cho việc này. Hạn chế còn lại ghi ở A10.
- Q: Tạo đơn khi không thuận lợi thì xử lý thế nào (c)? → A: restaurant-service không dùng được (503, hết giờ, mạch mở): thử lại mỗi 3 giây (cấu hình) tới khi quá `expiresAt`, rồi bỏ qua theo FR-103 để job dự phòng hoàn kho, không vào topic thông điệp hỏng. Redis của order-service lỗi khi lấy mã đơn: xử lý như vậy. Lỗi khác: 3 lần rồi vào topic thông điệp hỏng. Quán tạm nghỉ, món hết hàng, bị gỡ hoặc xóa mềm sau khi khách đã giữ suất: vẫn tạo đơn (theo 3C), quán có quyền từ chối.
- Q: Đơn bị hủy sau khi phiên đã đối soát và dọn Redis thì sao (d, ĐM-04)? → A: Vẫn chuyển `RELEASED` và giảm `sold_quantity`; vẫn gọi `ROLLBACK`, khóa không còn thì script tự bỏ qua; dòng đối soát giữ nguyên là ảnh chụp tại `checked_at`. Mốc đối soát ở FR-301 đổi thành giờ kết thúc + H + khoảng đệm (cấu hình, mặc định 2 phút), để đơn không trả tiền kịp bị hủy và hoàn kho trước khi đối soát. Hủy muộn hơn nữa thì chấp nhận, ghi ở A11.
- Q: Khách có được mua lại món đó sau khi suất được hoàn không (e, ĐM-14)? → A: Được, nếu phiên còn mở. Đóng ĐM-14.
- Q: Khách biết đơn đã tạo hoặc suất đã bị trả lại bằng API nào (f)? → A: `GET /reservations/{id}` ở flashsale-service, chỉ lượt giữ của chính khách, trả trạng thái, giờ hết hạn, mã đơn nội bộ, lý do trả suất. Lượt của khách khác và mã không tồn tại cùng trả 404.
- Q: Đối soát ra chênh lệch khác 0 thì dọn Redis hay giữ lại (g)? → A: Khớp thì xóa khóa Redis của phiên. Có món lệch thì giữ khóa của cả phiên, ghi cảnh báo, khóa tự hết hạn sau 1 ngày; phiên vẫn tính là đã đối soát, không quét lại.

### Bổ sung khi duyệt plan (2026-12-25)

- Q: Cơ sở dữ liệu của flashsale-service ngừng đúng lúc nhận sự kiện thì sao (D244)? → A: Coi là lỗi tạm thời như Redis: chờ 3 giây, thử lại không giới hạn, không vào topic thông điệp hỏng. Phần này thay câu "lỗi khác" ở (b) cho riêng lỗi mất kết nối cơ sở dữ liệu.
- Q: `OrderCancelled` mang mã đơn khác với mã đơn đã gắn ở lượt giữ thì sao (D234)? → A: Không đổi gì, không đụng Redis, có cảnh báo.
- Q: Món đã bán bị mất khóa Redis trước khi đối soát thì sao (D239)? → A: Không ghi dòng, cảnh báo, giữ các khóa còn lại, phiên tính là đã xử lý.

## User Scenarios & Testing *(mandatory)*

Tác nhân: **khách (CUSTOMER)** đã giữ suất, chờ đơn để thanh toán; **hệ thống** (bên nhận sự kiện, job dự phòng, job đối soát); **người vận hành** xem kết quả đối soát, nhật ký và Kafka UI.

### User Story 1 - Đơn Flash Sale được tạo từ lượt giữ (Priority: P1)

Khách đã giữ suất thành công (014) thì hệ thống tự tạo một đơn Flash Sale cho lượt giữ đó: đúng một dòng món với giá sale, cộng phí giao của quán, chỉ thanh toán VNPay, hạn thanh toán bằng hạn giữ chỗ. Khách không đi qua giỏ hàng, và giỏ hàng đang có không bị đụng tới. Khi đơn đã có, lượt giữ chuyển sang "đã có đơn" và khách lấy được mã đơn để vào trang thanh toán đã có (012). Thanh toán, IPN, hủy quá hạn và hoàn tiền dùng nguyên luồng của 011.

**Why this priority**: không có đơn thì lượt giữ của 014 không dẫn tới đâu. P2 và P3 đều cần liên kết giữa lượt giữ và đơn. Dừng sau Phase này vẫn có luồng mua Flash Sale đi từ giữ suất tới thanh toán.

**Independent Test**: với PostgreSQL, Redis và Kafka thật, đồng hồ giả và máy chủ giả của restaurant-service: phát một `FlashSaleReserved` (2 suất, giá gốc 50.000, giá sale 30.000, quán có phí giao 15.000). order-service có đúng một đơn `FLASH_SALE`, `VNPAY`, `PENDING_PAYMENT`, tổng 75.000, hạn thanh toán bằng `expiresAt`. Phát lại cùng sự kiện, rồi phát sự kiện khác `eventId` cùng mã giữ chỗ: vẫn một đơn. Phát sự kiện đã quá hạn: không có đơn. Ở flashsale-service, đưa `OrderCreated` của đơn đó vào: lượt giữ thành `ORDERED` kèm mã đơn. Đưa `OrderCreated` của đơn thường vào: không dữ liệu nghiệp vụ nào đổi.

**Acceptance Scenarios**:

1. **Given** một `FlashSaleReserved` hợp lệ còn hạn, **When** order-service nhận, **Then** có đúng một đơn `FLASH_SALE` mang mã giữ chỗ, phương thức `VNPAY`, trạng thái `PENDING_PAYMENT`, chưa trả tiền, hạn thanh toán bằng `expiresAt`, người nhận và địa chỉ đúng như trong sự kiện.
2. **Given** đơn ở kịch bản 1, **When** xem dòng món, **Then** có đúng một dòng: đơn giá là giá sale, giá gốc được giữ lại, số lượng bằng số lượng của lượt giữ, tên và ảnh món lấy từ sự kiện. Tổng tiền = giá sale × số lượng + phí giao của quán lúc tạo đơn, giảm giá 0.
3. **Given** khách đang có món trong giỏ hàng, **When** đơn Flash Sale được tạo, **Then** giỏ hàng không đổi.
4. **Given** đơn vừa được tạo, **When** xem outbox của order-service, **Then** có đúng một `OrderCreated` ghi trong cùng giao dịch với đơn, mang mã giữ chỗ và hạn thanh toán.
5. **Given** cùng một sự kiện được giao lại nhiều lần, **When** order-service nhận, **Then** vẫn chỉ có một đơn và một `OrderCreated`; các lần sau không bị coi là lỗi.
6. **Given** hai sự kiện khác `eventId` nhưng cùng mã giữ chỗ, đến lần lượt hoặc đồng thời ở hai bản order-service, **When** được xử lý, **Then** vẫn chỉ có một đơn; bản đến sau bỏ qua, không rơi vào topic thông điệp hỏng.
7. **Given** sự kiện có `expiresAt` nhỏ hơn hoặc bằng bây giờ lúc nhận, **When** order-service xử lý, **Then** không tạo đơn, không ghi `OrderCreated`, thông điệp được xác nhận đã đọc.
8. **Given** sự kiện còn hạn lúc nhận nhưng việc tra phí giao kéo dài tới khi quá hạn, **When** sắp ghi đơn, **Then** hạn được kiểm lại và không tạo đơn.
9. **Given** topic `flashsale-events` đã tích sự kiện từ trước khi có bên nhận (gồm `FlashSaleSessionStarted` và các `FlashSaleReserved` cũ), **When** order-service chạy lần đầu, **Then** nó đọc từ đầu topic, bỏ qua loại không biết và lượt đã quá hạn, không tạo đơn nào cho chúng và không kẹt.
10. **Given** thông điệp hỏng (không phải JSON, thiếu hoặc sai trường bắt buộc), **When** order-service nhận, **Then** thông điệp vào topic thông điệp hỏng của nhóm ngay lần đầu, và các sự kiện sau vẫn được xử lý.
11. **Given** lượt giữ đang `RESERVED`, **When** flashsale-service nhận `OrderCreated` của đơn Flash Sale tương ứng, **Then** lượt giữ thành `ORDERED`, có mã đơn và giờ có đơn; Redis và `sold_quantity` không đổi.
12. **Given** lượt giữ đang `ORDERED`, **When** flashsale-service nhận `OrderCompleted` của đơn đó, **Then** lượt giữ thành `COMPLETED`, có giờ hoàn tất; Redis và `sold_quantity` không đổi.
13. **Given** bất kỳ sự kiện nào của đơn thường (`OrderCreated`, `OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, `OrderCancelled`), **When** flashsale-service nhận, **Then** không lượt giữ, số suất hay khóa Redis nào đổi; không có lỗi và không có thông điệp hỏng.
14. **Given** đơn Flash Sale đã tạo, **When** khách trả VNPay thành công trong hạn, trả thất bại, hoặc để quá hạn, **Then** đơn đi đúng luồng của 011 như một đơn VNPay thường (sang chờ quán xác nhận, hủy `PAYMENT_FAILED`, hủy `PAYMENT_TIMEOUT`), kể cả hoàn tiền khi hủy sau khi đã trả.
15. **Given** khách vừa giữ suất xong, **When** khách hỏi tình trạng lượt giữ của mình, **Then** phân biệt được bốn trường hợp: đang tạo đơn; đã có đơn (kèm mã đơn đủ để vào trang thanh toán); đã hoàn tất; suất đã bị trả lại (kèm lý do). Lượt giữ của khách khác và mã không tồn tại đều nhận cùng một phản hồi 404.
16. **Given** restaurant-service không dùng được (503, hết giờ hoặc mạch mở), hoặc Redis của order-service lỗi khi lấy mã đơn, **When** order-service nhận một `FlashSaleReserved` còn hạn, **Then** nó thử lại mỗi 3 giây (cấu hình); dịch vụ trở lại trước hạn thì có đúng một đơn.
17. **Given** tình huống ở kịch bản 16 kéo dài tới khi quá `expiresAt`, **When** thử lại lần kế tiếp, **Then** lượt đó được bỏ qua như kịch bản 7: không có đơn, không vào topic thông điệp hỏng, và các sự kiện sau được xử lý tiếp.
18. **Given** sau khi khách giữ suất, quán chuyển sang tạm nghỉ, hoặc món hết hàng, bị gỡ hay bị xóa mềm, **When** order-service nhận `FlashSaleReserved`, **Then** vẫn tạo đơn như kịch bản 1 và 2.

---

### User Story 2 - Hoàn kho khi đơn bị hủy hoặc không tạo được (Priority: P2)

Khi đơn Flash Sale bị hủy vì bất kỳ lý do nào, hoặc lượt giữ hết hạn mà không có đơn, suất được trả về kho đúng số lượng, đúng một lần, và người khác có thể mua nếu phiên còn mở.

**Why this priority**: thiếu phần này thì mỗi khách bỏ thanh toán làm mất suất vĩnh viễn (hạn chế số 5 của 014). Phụ thuộc P1 vì cần liên kết lượt giữ với đơn.

**Independent Test**: với món 10 suất, khách giữ 3 suất và có đơn: Redis còn 7, `sold_quantity` = 3. Đưa `OrderCancelled` lý do `PAYMENT_TIMEOUT`: lượt giữ `RELEASED` lý do `PAYMENT_TIMEOUT`, Redis còn 10, `sold_quantity` = 0, khách không còn trong `fs:buyers`. Đưa lại sự kiện đó 10 lần và chạy job dự phòng: số liệu không đổi. Với lượt giữ `RESERVED` đã quá hạn và quá ân hạn, dùng máy chủ giả của order-service: trả lời "không có đơn" thì job dự phòng trả suất với lý do `ORDER_NOT_CREATED`; trả lời "có đơn" thì lượt giữ thành `ORDERED`; không trả lời được thì không gì đổi.

**Acceptance Scenarios**:

1. **Given** lượt giữ `ORDERED` với số lượng q, **When** flashsale-service nhận `OrderCancelled` lý do `PAYMENT_TIMEOUT`, **Then** lượt giữ thành `RELEASED` với lý do `PAYMENT_TIMEOUT` và có giờ hoàn kho; `sold_quantity` giảm đúng q; Redis cộng lại đúng q; khách không còn trong `fs:buyers`.
2. **Given** lượt giữ `ORDERED`, **When** nhận `OrderCancelled` với lý do `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `PAYMENT_FAILED` hoặc `CONFIRMATION_TIMEOUT`, **Then** hoàn kho như kịch bản 1, lý do là `ORDER_CANCELLED`.
3. **Given** `OrderCancelled` được giao lại nhiều lần, hoặc nhiều `eventId` khác nhau cùng nói về một lượt giữ, **When** xử lý, **Then** chỉ hoàn kho một lần ở cả cơ sở dữ liệu và Redis.
4. **Given** lượt giữ vẫn `RESERVED` vì `OrderCreated` bị kẹt hoặc nằm trong topic thông điệp hỏng, **When** nhận `OrderCancelled` của đơn đó, **Then** vẫn hoàn kho đúng như kịch bản 1 hoặc 2, và lượt giữ ghi được mã đơn.
5. **Given** lượt giữ `RESERVED` đã qua `expiresAt` cộng ân hạn, và order-service trả lời là không có đơn, **When** job dự phòng chạy, **Then** lượt giữ thành `RELEASED` với lý do `ORDER_NOT_CREATED` và hoàn kho như kịch bản 1.
6. **Given** lượt giữ `RESERVED` đã qua `expiresAt` cộng ân hạn nhưng `OrderCreated` đến muộn hoặc nằm trong topic thông điệp hỏng, **When** job dự phòng chạy và order-service trả lời là có đơn chưa hủy, **Then** không hoàn kho; lượt giữ thành `ORDERED` (hoặc `COMPLETED` nếu đơn đã hoàn tất) kèm mã đơn. `OrderCreated` của chính đơn đó đến sau thì bỏ qua, không cảnh báo.
7. **Given** lượt giữ `RESERVED` chưa qua `expiresAt` cộng ân hạn, hoặc lượt giữ đang `ORDERED`, `COMPLETED`, `RELEASED`, **When** job dự phòng chạy, **Then** không đổi gì.
8. **Given** `OrderCancelled` và job dự phòng cùng xử lý một lượt giữ, hoặc hai bản flashsale-service cùng chạy job, **When** chạy đồng thời, **Then** chỉ một bên hoàn kho; bên kia bỏ qua, không phải lỗi.
9. **Given** lượt giữ đã `RELEASED`, **When** `OrderCreated` hoặc `OrderCompleted` của lượt đó đến sau, **Then** lượt giữ không quay lại `ORDERED` hay `COMPLETED`, số liệu không đổi, và có cảnh báo cho người vận hành.
10. **Given** khóa `fs:stock` của món đã mất, **When** hoàn kho, **Then** cơ sở dữ liệu vẫn được cập nhật đúng, `fs:stock` không được tạo lại.
11. **Given** suất vừa được hoàn khi phiên còn mở, **When** một khách khác mua, **Then** mua được suất đó, và tổng số suất chưa hoàn kho không vượt tổng số suất của món.
12. **Given** một lượt trong lô của job bị lỗi, **When** job chạy, **Then** các lượt khác vẫn được xử lý; lượt lỗi được thử lại ở nhịp sau.
13. **Given** Redis mất kết nối hoặc hết giờ đúng lúc hoàn kho, kể cả lâu hơn 3 lần thử, **When** Redis trở lại, **Then** suất được hoàn mà không cần thao tác tay và thông điệp không vào topic thông điệp hỏng. Trong lúc Redis còn lỗi, lượt giữ và `sold_quantity` chưa đổi.
14. **Given** order-service không trả lời được (ngừng, hết giờ, mạch mở, trả lỗi), **When** job dự phòng chạy, **Then** không lượt giữ, số suất hay khóa Redis nào đổi; lượt đó được xét lại ở nhịp sau.
15. **Given** lượt giữ `RESERVED` đã qua `expiresAt` cộng ân hạn, đơn của nó đã bị hủy nhưng `OrderCancelled` chưa tới, **When** job dự phòng chạy, **Then** hoàn kho như kịch bản 1 hoặc 2 với lý do theo FR-201 và ghi mã đơn. `OrderCancelled` đến sau không hoàn kho lần nữa.
16. **Given** suất của khách A đã được hoàn và phiên còn mở, **When** chính khách A mua lại món đó, **Then** mua được như lần đầu, với một lượt giữ mới và một đơn mới; lượt giữ cũ vẫn là `RELEASED`.
17. **Given** Redis đã cộng suất nhưng giao dịch cơ sở dữ liệu không commit được, **When** hoàn kho được thử lại và không có ai mua lại món đó ở giữa, **Then** Redis không bị cộng lần hai, và số liệu cuối cùng khớp.

---

### User Story 3 - Đối soát và dọn Redis khi đóng phiên (Priority: P3)

Sau khi phiên kết thúc, mọi lượt giữ đã qua hạn và đã chờ thêm khoảng đệm, hệ thống so số suất còn trên Redis với số suất chưa hoàn kho trong cơ sở dữ liệu cho từng món, ghi kết quả làm minh chứng (dùng cho báo cáo và load test), rồi dọn khóa Redis của phiên nếu khớp, hoặc cảnh báo và giữ khóa lại để kiểm tra nếu lệch.

**Why this priority**: phần này phát hiện sai lệch chứ không tạo giá trị trực tiếp cho khách. Nó là mục cắt thứ 4 trong `docs/cat-giam-pham-vi.md` mục 7.2 nếu thiếu thời gian. Phụ thuộc P2 vì số liệu chỉ khớp khi suất đã được hoàn đúng.

**Independent Test**: phiên có món A (10 suất: 4 suất đã có đơn, 1 suất đã hoàn) và món B (5 suất, không ai mua). Tiến đồng hồ qua giờ kết thúc + H + khoảng đệm, chạy job đối soát: A có dòng (10, 6, 4, lệch 0), B có dòng (5, 5, 0, lệch 0), khóa Redis của phiên đã dọn. Chạy lại job và chạy ở bản thứ hai: không có thêm dòng nào. Lặp lại với một suất bị trừ khống trên Redis: dòng của món đó lệch 1, có cảnh báo, số liệu gốc không bị sửa, khóa Redis của cả phiên còn nguyên.

**Acceptance Scenarios**:

1. **Given** phiên `ENDED`, đã qua giờ kết thúc + H + khoảng đệm, mọi lượt giữ đã qua hạn và không còn lượt `RESERVED`, **When** job đối soát chạy, **Then** mỗi món được bán trong phiên có đúng một dòng `flash_sale_reconciliations`: tổng số suất, số còn trên Redis, tổng số lượng của các lượt giữ chưa hoàn kho.
2. **Given** số liệu khớp, **When** đối soát, **Then** chênh lệch bằng 0 và không có cảnh báo.
3. **Given** số liệu lệch theo chiều thiếu hoặc thừa suất trên Redis, **When** đối soát, **Then** dòng đối soát ghi đúng chênh lệch, có cảnh báo nêu mã phiên, mã món và ba con số; `sold_quantity`, lượt giữ và tổng số suất không bị sửa; khóa Redis của **cả phiên**, gồm cả món khớp, được giữ lại và tự hết hạn theo thời hạn sẵn có (1 ngày sau giờ kết thúc).
4. **Given** phiên còn lượt giữ `RESERVED`, còn lượt chưa qua hạn, hoặc chưa qua giờ kết thúc + H + khoảng đệm, **When** job chạy, **Then** phiên chưa được đối soát và Redis chưa bị dọn; các phiên khác không bị ảnh hưởng.
5. **Given** phiên đã đối soát xong và mọi món đều khớp, **When** xem Redis, **Then** không còn khóa `fs:session`, `fs:item`, `fs:stock`, `fs:buyers` nào của phiên; khóa của phiên khác còn nguyên.
6. **Given** phiên đã đối soát (khớp hoặc lệch), **When** job chạy lại, service khởi động lại, hoặc bản thứ hai cùng chạy, **Then** không có thêm dòng đối soát nào, và phiên không bị quét lại mãi.
7. **Given** service dừng sau khi ghi kết quả đối soát nhưng trước khi dọn Redis, **When** service chạy lại, **Then** không đối soát lần hai; phiên khớp được dọn nốt Redis, phiên lệch vẫn giữ khóa.
8. **Given** Redis lỗi lúc đọc số suất, **When** đối soát, **Then** không ghi dòng nào với số liệu đoán; phiên được thử lại ở nhịp sau.
9. **Given** một lượt giữ được hoàn kho đúng lúc món đó đang được đối soát, **When** cả hai xong, **Then** dòng đối soát phản ánh trọn vẹn trạng thái trước hoặc sau khi hoàn, không ghi chênh lệch giả.
10. **Given** phiên cũ của 013 và 014 đã `ENDED` từ trước, phiên không có món nào, hoặc món chưa từng được nạp vào Redis, **When** job chạy lần đầu, **Then** mỗi phiên được xử lý dứt điểm một lần theo quy tắc plan chốt (điều kiện 5), không báo lệch giả và không làm kẹt phiên khác.
11. **Given** khách giữ suất ngay trước giờ kết thúc rồi không trả tiền, các service chạy bình thường, **When** tới mốc đối soát, **Then** đơn đã bị hủy và suất đã được hoàn trước đó, nên dòng đối soát không tính lượt này là chưa hoàn kho.
12. **Given** phiên đã đối soát, **When** đơn của một lượt giữ bị hủy muộn (khách hủy, quán từ chối hoặc quá hạn xác nhận), **Then** lượt giữ thành `RELEASED`, `sold_quantity` giảm đúng số lượng, dòng đối soát không đổi; khóa Redis đã dọn không bị tạo lại.

---

### Edge Cases

**Tạo đơn**

- **Đúng ranh giới hạn:** `expiresAt` bằng bây giờ là đã quá hạn, không tạo đơn.
- **Hạn còn rất ngắn** (sự kiện đến muộn, còn vài giây): vẫn tạo đơn. Khách không kịp trả thì đơn bị hủy `PAYMENT_TIMEOUT` và suất được hoàn.
- **Quán đổi phí giao sau khi khách giữ suất:** đơn dùng phí tại lúc tạo đơn.
- **Quán đổi tên, đổi giá món, đổi ảnh sau khi giữ suất:** đơn dùng dữ liệu trong sự kiện; chỉ phí giao là tra mới.
- **restaurant-service không trả quán của món** (món không còn tồn tại): không có phí giao để tính nên không tạo được đơn. Đây là "lỗi khác" ở FR-111: 3 lần rồi vào topic thông điệp hỏng; job dự phòng hoàn kho sau hạn. Món xóa mềm vẫn được trả về nên không rơi vào ca này.
- **Không lấy được mã đơn:** Redis của order-service lỗi thì thử lại mỗi 3 giây tới khi quá hạn (FR-111). Hết 9.999 mã trong ngày là "lỗi khác": 3 lần rồi vào topic thông điệp hỏng. Cả hai trường hợp không có đơn thì job dự phòng hoàn kho sau hạn.
- **Đang thử lại một lượt giữ:** các lượt sau trong cùng partition phải chờ. Lượt nào quá hạn trong lúc chờ thì bị bỏ qua theo FR-103 và được hoàn kho (A12).
- **Trùng mã đơn hiển thị:** lấy mã mới rồi thử lại như 008, không làm mất sự kiện.
- **Một khách giữ suất nhiều món trong cùng phiên:** mỗi lượt giữ một đơn riêng.

**Trạng thái lượt giữ**

- **`OrderCompleted` đến khi lượt giữ còn `RESERVED`** (`OrderCreated` bị kẹt): lượt giữ thành `COMPLETED`, có đủ mã đơn và giờ có đơn.
- **`OrderCreated` có mã giữ chỗ không có trong cơ sở dữ liệu:** bỏ qua kèm cảnh báo, không tạo lượt giữ.
- **Lượt giữ đã gắn với một mã đơn khác:** không ghi đè, có cảnh báo.
- **`OrderCreated` đến sau khi job dự phòng đã gắn đúng đơn đó:** bỏ qua, không cảnh báo.
- **Sự kiện của đơn Flash Sale thiếu mã giữ chỗ:** là thông điệp hỏng, vào topic thông điệp hỏng.

**Hoàn kho**

- **Khách mua lại ngay sau khi suất được hoàn, rồi một sự kiện cũ của lượt trước đến lại:** lượt mới không bị ảnh hưởng, vì chỉ bên vừa chuyển được trạng thái của đúng lượt giữ đó mới được đụng Redis.
- **Khách mua lại cùng món đúng lúc lượt cũ đang được hoàn:** không khóa chết lẫn nhau; khách nhận kết quả mua bình thường hoặc "đã mua".
- **Hủy đơn sau khi phiên kết thúc nhưng trước đối soát:** vẫn cộng lại Redis để đối soát khớp.
- **Hủy đơn sau khi đã đối soát:** cơ sở dữ liệu vẫn được hoàn kho. Khóa Redis đã dọn thì script tự bỏ qua. Nếu phiên lệch và khóa còn được giữ, script vẫn cộng vào khóa đó, nên số trên Redis lúc kiểm tra có thể khác dòng đối soát; dòng đối soát là ảnh chụp tại `checked_at` (A11).
- **Đơn bị hủy trong khoảng giữa lúc job dự phòng hỏi order-service và lúc nó ghi:** nếu `OrderCancelled` đã hoàn kho trước thì job không đổi gì; nếu job ghi `ORDERED` trước thì `OrderCancelled` hoàn kho sau.
- **Redis đã cộng suất mà giao dịch không commit được:** Redis thừa suất tới lần thử lại. Yêu cầu mua lọt qua Redis trong khoảng đó vẫn bị cơ sở dữ liệu chặn nếu vượt tổng số suất (A10).
- **Lượt giữ quá hạn tồn từ 014:** job dự phòng hoàn kho khi chạy lần đầu; số lượng lớn thì chia theo lô.

**Đối soát**

- **Suất kẹt của 014** (service chết giữa lúc trừ Redis và ghi cơ sở dữ liệu, A10 của 014): đối soát phải ra chênh lệch dương đúng bằng số suất kẹt.
- **Yêu cầu mua sát giờ kết thúc còn đang ghi cơ sở dữ liệu khi phiên vừa đóng:** không được đối soát ngay lúc đó, dù phiên có vẻ không có lượt giữ nào (FR-301).
- **Khách mua sau khi Redis đã dọn:** nhận "không có suất bán này" thay cho "phiên đã kết thúc". Đây là hành vi đã ghi ở `purchase-api.md` khi khóa không còn, không phải lỗi mới.

## Requirements *(mandatory)*

### Functional Requirements

**Tạo đơn Flash Sale (P1, order-service)**

- **FR-101**: order-service MUST nhận `FlashSaleReserved` từ topic `flashsale-events` với nhóm bên nhận đọc từ đầu topic, và MUST tạo tối đa **một** đơn cho mỗi mã giữ chỗ trong mọi trường hợp (giao lại, sự kiện khác `eventId`, nhiều bản service, khởi động lại giữa chừng).
- **FR-102**: Chống trùng MUST có đủ hai lớp: theo `eventId` và theo mã giữ chỗ. Gặp trùng mã giữ chỗ là kết quả bình thường: bỏ qua, không thử lại, không vào topic thông điệp hỏng.
- **FR-103**: Lượt giữ có `expiresAt <= bây giờ` MUST NOT được tạo đơn. Hạn MUST được kiểm lúc nhận **và** kiểm lại ngay trước khi ghi đơn, theo đồng hồ của service.
- **FR-104**: Đơn MUST có `order_type = FLASH_SALE`, mã giữ chỗ, `payment_method = VNPAY`, `status = PENDING_PAYMENT`, `payment_status = UNPAID`, `payment_deadline = expiresAt`, không có hạn xác nhận. Khách, quán, chủ quán, tên quán, người nhận và địa chỉ lấy từ sự kiện.
- **FR-105**: Đơn MUST có đúng một dòng món: món, tên và ảnh từ sự kiện, đơn giá = `salePrice`, giá gốc = `originalPrice`, số lượng = `quantity`.
- **FR-106**: Phí giao MUST là phí của quán tra lúc tạo đơn qua đường `order-lookup` đang có. Tổng tiền tính bằng cùng quy tắc với đơn thường, giảm giá 0. Quán tạm nghỉ, món hết hàng, bị gỡ hoặc xóa mềm sau khi khách đã giữ suất MUST NOT ngăn việc tạo đơn; quán vẫn có quyền từ chối đơn.
- **FR-107**: Tạo đơn Flash Sale MUST NOT đọc, đổi hay xóa giỏ hàng.
- **FR-108**: Đơn, dòng món, mốc lịch sử đầu và `OrderCreated` MUST được ghi trong một giao dịch, cùng với dấu đã xử lý sự kiện.
- **FR-109**: Loại sự kiện không biết (gồm `FlashSaleSessionStarted`) MUST được bỏ qua. MUST NOT giả định thứ tự giữa các lượt giữ khác nhau. Thông điệp không hợp lệ MUST vào topic thông điệp hỏng ngay lần đầu mà không chặn các thông điệp sau.
- **FR-110**: Thanh toán, IPN, hủy quá hạn và hoàn tiền của đơn Flash Sale MUST dùng nguyên luồng 011; 015 MUST NOT thêm nhánh riêng cho Flash Sale ở payment-service.
- **FR-111**: Khi restaurant-service không dùng được (503, hết giờ, mạch mở) hoặc Redis của order-service lỗi khi lấy mã đơn, order-service MUST thử lại theo khoảng chờ cấu hình (mặc định 3 giây) tới khi quá `expiresAt`, rồi bỏ qua theo FR-103; thông điệp MUST NOT vào topic thông điệp hỏng. Lỗi khác MUST được thử tối đa 3 lần rồi vào topic thông điệp hỏng.
- **FR-112**: order-service MUST có một đường đọc nội bộ dưới `/internal`, nhận một lô mã giữ chỗ có giới hạn và cho biết với từng mã: không có đơn, hoặc có đơn kèm mã đơn, trạng thái và lý do hủy. Đường này MUST NOT gọi được từ ngoài qua Gateway và MUST NOT trả dữ liệu cá nhân. "Không có đơn" MUST phân biệt được với "không trả lời được". Đường này phục vụ FR-206 nên làm ở Phase P2.

**Liên kết lượt giữ với đơn (P1, flashsale-service)**

- **FR-120**: Mọi sự kiện `order-events` của đơn Flash Sale mà flashsale-service cần (`OrderCreated`, `OrderCompleted`, `OrderCancelled`) MUST cho biết mã giữ chỗ. Hợp đồng của 008 MUST được bổ sung cho việc này (điều kiện 1).
- **FR-121**: Nhận `OrderCreated` của đơn Flash Sale: lượt giữ `RESERVED` MUST chuyển sang `ORDERED` kèm mã đơn và giờ có đơn.
- **FR-122**: Nhận `OrderCompleted` của đơn Flash Sale: lượt giữ `ORDERED` (hoặc `RESERVED` nếu `OrderCreated` chưa được xử lý) MUST chuyển sang `COMPLETED` kèm giờ hoàn tất, và có đủ mã đơn, giờ có đơn.
- **FR-123**: Mọi chuyển trạng thái lượt giữ MUST là cập nhật có điều kiện theo trạng thái hiện tại. `RELEASED` và `COMPLETED` là trạng thái cuối: không sự kiện nào đưa lượt giữ ra khỏi chúng.
- **FR-124**: Sự kiện của đơn thường MUST NOT làm flashsale-service đổi lượt giữ, số suất hay khóa Redis nào. Chỉ được ghi dấu đã xử lý.
- **FR-125**: Khách MUST tra được tình trạng lượt giữ **của chính mình** qua `GET /reservations/{id}` ở flashsale-service, với `id` là mã giữ chỗ. Phản hồi có trạng thái, giờ hết hạn, mã đơn nội bộ khi đã có đơn, lý do khi suất đã bị trả lại. Danh tính lấy từ `X-User-Id`. Lượt giữ của khách khác, mã không tồn tại và mã sai dạng MUST cùng trả một phản hồi 404. API MUST đủ để 016 theo dõi rồi chuyển sang trang thanh toán của 012 mà không phải sửa backend.

**Hoàn kho (P2, flashsale-service)**

- **FR-201**: Nhận `OrderCancelled` của đơn Flash Sale: lượt giữ `RESERVED` hoặc `ORDERED` MUST được hoàn kho khi mã đơn của nó còn trống hoặc trùng `orderId` của sự kiện. Mã đơn khác thì MUST NOT đổi gì, MUST NOT đụng Redis, và có cảnh báo; job dự phòng theo cùng quy tắc. Lý do là `PAYMENT_TIMEOUT` khi đơn hủy vì `PAYMENT_TIMEOUT`, là `ORDER_CANCELLED` với mọi lý do hủy khác.
- **FR-202**: Hoàn kho MUST giảm `sold_quantity` và cộng lại Redis đúng `quantity` **của lượt giữ** trong cơ sở dữ liệu, và bỏ khách khỏi `fs:buyers`.
- **FR-203**: Hoàn kho MUST nằm trong một giao dịch cơ sở dữ liệu, theo thứ tự: khóa dòng suất bán, khóa lượt giữ (cùng thứ tự với đường mua của 014), đổi trạng thái có điều kiện, giảm `sold_quantity`, chạy script hoàn kho trên Redis; sau script chỉ còn commit. Khi đến từ sự kiện, dấu đã xử lý MUST được ghi trong cùng giao dịch và trước script; vị trí của nó so với các bước khác không quan trọng.
- **FR-204**: Hoàn kho trên Redis MUST là một script nguyên tử theo đúng hợp đồng `ROLLBACK` của 014: chỉ cộng khi khách còn trong `fs:buyers`, không bao giờ tạo lại `fs:stock`.
- **FR-205**: Chỉ bên đã chuyển được lượt giữ đó sang `RELEASED` trong giao dịch đang mở mới được chạy script hoàn kho cho nó. Bên thua đua MUST NOT đụng Redis.
- **FR-206**: Job dự phòng MUST định kỳ tìm lượt giữ còn `RESERVED` đã qua `expiresAt` cộng ân hạn (cấu hình, mặc định 30 giây), hỏi order-service theo lô qua đường ở FR-112, rồi xử lý từng lượt:
  - có đơn chưa hủy: chuyển sang `ORDERED`, hoặc `COMPLETED` nếu đơn đã hoàn tất, kèm mã đơn; giờ có đơn và giờ hoàn tất là giờ job xử lý; không hoàn kho;
  - có đơn đã hủy: hoàn kho với lý do theo FR-201, kèm mã đơn;
  - không có đơn: hoàn kho với lý do `ORDER_NOT_CREATED`;
  - không hỏi được: không đổi gì, xét lại ở nhịp sau.

  Ân hạn MUST dài hơn thời gian tối đa từ lúc order-service kiểm lại hạn tới lúc giao dịch tạo đơn kết thúc; plan chứng minh (điều kiện 3).
- **FR-207**: `OrderCancelled`, job dự phòng, sự kiện trùng, hai bản service và việc chạy lặp MUST cùng cho kết quả **hoàn kho đúng một lần**: ở cơ sở dữ liệu là trong mọi trường hợp; ở Redis là trong mọi trường hợp trừ hạn chế ở A10 (Redis đã cộng nhưng giao dịch không commit được, và khách giữ lại cùng món trước lần thử lại).
- **FR-208**: Job MUST xử lý theo lô có giới hạn, mỗi lượt giữ một giao dịch riêng, để lỗi của một lượt không ảnh hưởng lượt khác. Lượt lỗi liên tục MUST NOT làm các lượt khác không bao giờ được xử lý.
- **FR-209**: Khi Redis mất kết nối hoặc hết giờ lúc hoàn kho, giao dịch MUST được hoàn tác. Bên nhận sự kiện của flashsale-service MUST thử lại không giới hạn số lần, có khoảng chờ cấu hình được (mặc định 3 giây), và MUST NOT đẩy thông điệp vào topic thông điệp hỏng; job dự phòng thử lại ở nhịp sau. Bên nhận này MUST xử lý như vậy cả khi không lấy được kết nối cơ sở dữ liệu hoặc kết nối bị mất (SQLState nhóm `08` hoặc `57P`), với mọi loại sự kiện. Lỗi khác MUST được thử tối đa 3 lần rồi vào topic thông điệp hỏng. Không trường hợp nào được dẫn tới bán vượt: khi Redis thừa suất tạm thời (A10), ràng buộc của cơ sở dữ liệu MUST vẫn chặn.
- **FR-210**: Sau khi suất được hoàn, chính khách đó MUST mua lại được món đó nếu phiên còn mở, theo đúng luật mua của 014.

**Đối soát và dọn Redis (P3, flashsale-service)**

- **FR-301**: Phiên MUST chỉ được đối soát khi đủ các điều kiện: `status = ENDED`; bây giờ ≥ giờ kết thúc + H + khoảng đệm (cấu hình, mặc định 2 phút); mọi lượt giữ của phiên đã qua hạn; không còn lượt `RESERVED`.
- **FR-302**: Với mỗi món được bán trong phiên (A5), MUST ghi đúng một dòng `flash_sale_reconciliations`: `total_quantity`, `redis_remaining` đọc từ Redis, `db_active_count` = tổng `quantity` của các lượt giữ chưa hoàn kho.
- **FR-303**: Chênh lệch khác 0 MUST được ghi cảnh báo kèm mã phiên, mã món và ba con số. Hệ thống MUST NOT tự sửa số liệu.
- **FR-304**: Sau khi kết quả đã được lưu: mọi món đều khớp thì khóa Redis của phiên MUST được xóa. Có ít nhất một món lệch thì khóa của **cả phiên** MUST được giữ và tự hết hạn theo thời hạn sẵn có (1 ngày sau giờ kết thúc); phiên vẫn tính là đã đối soát. Món đã bán mà khóa số suất trên Redis đã mất thì MUST NOT ghi dòng cho món đó và MUST có cảnh báo; các khóa còn lại của cả phiên được giữ như phiên lệch, và phiên tính là đã xử lý.
- **FR-305**: Mỗi phiên MUST được đối soát đúng một lần, kể cả khi có hai bản service, chạy lặp, hoặc khởi động lại ở bất kỳ bước nào. Phiên đã xử lý MUST NOT bị quét lại mãi.
- **FR-306**: Hoàn kho và đối soát chạy đồng thời trên cùng một món MUST NOT tạo ra chênh lệch giả.
- **FR-307**: Không đọc được Redis MUST khác với khóa không tồn tại. Không đọc được thì không ghi gì và thử lại. Khóa không tồn tại thì theo quy tắc của điều kiện 5, không được ghi như thể số đó đọc được từ Redis.
- **FR-308**: Hủy đơn sau khi phiên đã đối soát MUST vẫn hoàn kho theo FR-201 đến FR-205. Dòng đối soát đã ghi MUST NOT bị sửa hay ghi thêm.

**Chung**

- **FR-401**: Mọi khoảng thời gian, cỡ lô, số lần thử và ngưỡng mới MUST lấy từ cấu hình; giá trị sai làm service không khởi động.
- **FR-402**: MUST NOT sửa migration đã chạy. Có cần migration mới hay không: điều kiện 7. Tiền `BIGINT`, thời gian `TIMESTAMPTZ` UTC.
- **FR-403**: Nhật ký MUST NOT có tên, số điện thoại, địa chỉ, chỉ dẫn giao hay nội dung sự kiện, kể cả trong thông báo lỗi của cơ sở dữ liệu, của Kafka và khi đẩy vào topic thông điệp hỏng. Được ghi: mã giữ chỗ, mã đơn, mã món, mã phiên, mã khách dạng số, số lượng, lý do, `eventId`.
- **FR-404**: Hành vi của luồng đơn thường (008, 009, 011, 012) MUST NOT đổi. Nội dung sự kiện của đơn thường MUST giữ nguyên trường và giá trị.
- **FR-405**: Hợp đồng `FlashSaleReserved` của 014 MUST giữ nguyên. Nếu thấy cần thêm trường thì dừng và hỏi.
- **FR-406**: Kafka, Redis, restaurant-service hoặc order-service (với flashsale-service) ngừng MUST NOT làm hai service không khởi động được, và MUST NOT làm hỏng đường mua của 014 hay đường đặt hàng của 008 ngoài những gì đã có. Khi chúng trở lại, xử lý tiếp tục mà không cần thao tác tay.
- **FR-407**: Không sửa test cũ khi chưa được duyệt. Plan MUST liệt kê từng khẳng định cũ cần đổi (tên test, trước, sau), nếu có.

### Key Entities *(include if feature involves data)*

- **Đơn Flash Sale** (`orders`, `order_items`): đơn có mã giữ chỗ duy nhất, đúng một dòng món, giá sale và giá gốc, phí giao, hạn thanh toán bằng hạn giữ chỗ. Các cột và ràng buộc đã có từ `V1`.
- **Lượt giữ suất** (`flash_sale_reservations`): 015 thêm các bước `RESERVED → ORDERED → COMPLETED`, và `RESERVED` hoặc `ORDERED → RELEASED` kèm lý do. Mã đơn, giờ có đơn, giờ hoàn tất, giờ hoàn kho đã có cột từ `V1`.
- **Suất bán trong phiên** (`flash_sale_items`): `sold_quantity` luôn bằng tổng số lượng của các lượt giữ chưa hoàn kho.
- **Kết quả đối soát** (`flash_sale_reconciliations`): mỗi món một dòng cho mỗi phiên, là ảnh chụp tại `checked_at` và không sửa về sau; chênh lệch = tổng số suất − còn trên Redis − chưa hoàn kho, do cơ sở dữ liệu tự tính.
- **Sự kiện đơn** (`order-events`): thêm mã giữ chỗ cho đơn Flash Sale.
- **Khóa Redis của phiên**: `fs:session`, `fs:item`, `fs:stock`, `fs:buyers`; 015 cộng lại suất, dọn khi phiên khớp và giữ lại khi phiên lệch; không thêm khóa.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Gửi cùng một lượt giữ 50 lần, gồm cả cùng `eventId` và khác `eventId`, chia cho hai bản service, lặp 20 lượt: 100% lượt có đúng một đơn và đúng một sự kiện tạo đơn.
- **SC-002**: 0 đơn được tạo cho lượt giữ đã quá hạn, kiểm ở đúng ranh giới hạn, lệch một mili giây hai phía, và khi hạn trôi qua trong lúc tra phí giao.
- **SC-003**: Trong mọi test đồng thời giữa hủy đơn, job dự phòng, sự kiện trùng và hai bản service (mỗi kịch bản lặp ít nhất 20 lần), mỗi lượt giữ được hoàn kho đúng một lần và đúng số lượng, kể cả lượt có nhiều suất. Khi có thêm lỗi Redis hoặc lỗi commit, cơ sở dữ liệu vẫn hoàn đúng một lần; Redis chỉ được lệch trong tình huống nêu ở A10.
- **SC-004**: Khi mọi việc đã xử lý xong, kể cả sau một đợt Redis mất kết nối rồi trở lại, và không rơi vào tình huống ở A10, với mọi món: số còn trên Redis + tổng số lượng chưa hoàn kho = tổng số suất, và `sold_quantity` = tổng số lượng chưa hoàn kho.
- **SC-005**: Tổng số suất chưa hoàn kho của một món không bao giờ vượt tổng số suất, kể cả khi suất được hoàn và bán lại nhiều vòng trong lúc sự kiện đến muộn hoặc đến lặp.
- **SC-006**: Khi các service chạy bình thường, khách thấy đơn sẵn sàng thanh toán trong vòng 10 giây sau khi giữ suất.
- **SC-007**: Khi phiên còn mở và các service chạy bình thường, suất bán lại được trong vòng G + nhịp quét đơn quá hạn + 10 giây kể từ hạn giữ chỗ nếu khách bỏ thanh toán, và trong vòng ân hạn + nhịp của job dự phòng + 10 giây kể từ hạn giữ chỗ nếu lượt giữ không có đơn.
- **SC-008**: Phiên khớp số liệu có 100% dòng đối soát lệch 0; phiên được cố ý làm lệch k suất (cả hai chiều) có dòng lệch đúng k, có cảnh báo và còn đủ khóa Redis; phiên khớp không còn khóa nào. Mỗi món có đúng một dòng sau khi chạy lặp, khởi động lại và chạy hai bản.
- **SC-009**: Sau khi xử lý toàn bộ năm loại sự kiện của đơn thường, số dòng lượt giữ, số suất và khóa Redis bị đổi là 0.
- **SC-010**: Mỗi điểm sau có ít nhất một đột biến thủ công làm test đỏ, kết quả ghi vào tài liệu kết quả của 015: hoàn kho hai lần; hoàn kho sai số lượng; hai đơn cho một lượt giữ; tạo đơn cho lượt giữ quá hạn; job dự phòng hoàn kho nhầm lượt đã có đơn; job dự phòng coi "không hỏi được" là "không có đơn"; đối soát không phát hiện lệch.
- **SC-011**: Chỉ bằng API có ở cuối 015, một script đi hết được: giữ suất, theo dõi tới khi có đơn, lấy liên kết thanh toán, và thấy suất bị trả lại khi quá hạn.
- **SC-012**: Không có tên, số điện thoại, địa chỉ hay nội dung sự kiện trong nhật ký của toàn bộ bộ test, kể cả ở các ca lỗi (kiểm bằng dữ liệu đánh dấu).
- **SC-013**: Toàn bộ test cũ của repo xanh; chỉ những khẳng định đã được sinh viên duyệt theo FR-407 bị đổi.
- **SC-014**: Order-service không trả lời được trong nhiều nhịp liên tiếp của job dự phòng: 0 lượt giữ bị hoàn kho. Khi nó trở lại, 100% lượt tồn được xử lý đúng theo tình trạng đơn mà không cần thao tác tay.

## Assumptions

- **A1**: Địa chỉ và người nhận lấy từ `FlashSaleReserved`. Điều này thay câu "lấy địa chỉ mặc định từ identity-service" ở UC16 bước 8 và phần "chưa có địa chỉ mặc định" ở UC16 8a (sổ địa chỉ UC12 đã bỏ; 014 A5).
- **A2**: Tên quán, mã chủ quán, tên món, ảnh, giá trong đơn lấy từ sự kiện, không lấy lại từ `order-lookup`. Chỉ phí giao lấy từ `order-lookup`.
- **A3**: Đơn Flash Sale xuất hiện trong "Đơn của tôi" và danh sách đơn của quán như mọi đơn khác. 015 không đổi hình dạng các phản hồi này.
- **A4** *(đã duyệt 2026-12-25, kèm khoảng đệm)*: Mốc `bây giờ ≥ giờ kết thúc + H + khoảng đệm` trong FR-301 là phần thêm vào điều kiện ban đầu, theo UC39.2 (6a) và 014 D209. Phần H: một yêu cầu mua sát giờ kết thúc có thể đã trừ Redis mà chưa ghi xong lượt giữ; đối soát ngay lúc đó sẽ báo lệch giả. Phần khoảng đệm: đơn không trả tiền chỉ bị hủy ở `expiresAt` + G + nhịp quét, nên cần chờ thêm để suất kịp được hoàn.
- **A5** *(đã duyệt 2026-12-25)*: "Món đã bán trong phiên" được hiểu là món **được đưa ra bán** (đã duyệt), kể cả món bán được 0 suất. Lý do: suất kẹt của 014 có thể xảy ra ở món không có lượt giữ nào; bỏ qua món đó thì không phát hiện được.
- **A6**: `sold_quantity` đã được giữ đúng liên tục nên "ghi số suất đã bán chính thức" (UC39 bước 7) không cần thêm bước nào ngoài dòng đối soát.
- **A7**: `processed_events` đã có sẵn ở cả hai cơ sở dữ liệu; `order_type = FLASH_SALE` chưa từng được tạo trước 015, nên mọi `order-events` cũ trên topic đều là đơn thường.
- **A8**: Mốc 10 giây ở SC-006 và SC-007 là đề xuất dựa trên nhịp phát outbox 1 giây của hai service, chưa đo.
- **A9**: Không gồm: giao diện (016); gỡ món khỏi phiên UC35.3; WebSocket và notification-service; load test k6; thanh toán lại sau khi thất bại; tự sửa chênh lệch khi đối soát; công cụ phát lại thông điệp hỏng.
- **A10** *(hạn chế chấp nhận)*: Nếu Redis đã cộng suất mà giao dịch cơ sở dữ liệu không commit được, Redis thừa suất tạm thời tới lần thử lại. Nếu đúng trong khoảng đó khách giữ lại cùng món, lần thử lại có thể cộng thêm lần nữa và Redis lệch tới khi đối soát. Cơ sở dữ liệu vẫn chặn bán vượt.
- **A11** *(hạn chế chấp nhận)*: Đơn đã trả tiền có thể bị hủy sau khi phiên đã đối soát. Khi đó `sold_quantity` và lượt giữ thay đổi, còn dòng đối soát giữ số liệu tại `checked_at`, nên hai bên khác nhau là bình thường.
- **A12** *(hạn chế chấp nhận)*: Thử lại tại chỗ làm các thông điệp sau trong cùng partition phải chờ: tối đa tới `expiresAt` của lượt đang thử ở bên tạo đơn (FR-111), và tới khi Redis hoặc cơ sở dữ liệu trở lại ở bên nhận của flashsale-service (FR-209).

### Điều kiện cho plan (ghi lại, không tự quyết ở spec)

1. **Mã giữ chỗ trong `order-events`.** Plan nêu tên trường, sự kiện nào mang, đơn thường và sự kiện cũ thì sao, ảnh hưởng tới payment-service, test và smoke. Cập nhật `specs/008-order-service/contracts/outbox-events.md` và `specs/010-kafka-thanh-toan-nen/contracts/order-events.md`. Dữ kiện: `OrderCancelled` cũng cần trường này, vì khi `OrderCreated` bị kẹt thì lượt giữ chưa có mã đơn để tra ngược; FR-404 đòi sự kiện của đơn thường không đổi trường nào.
2. **Nối Kafka.**
   - order-service thêm bên nhận thứ hai; flashsale-service lần đầu có bên nhận: `event-consumer-common`, `pom.xml`, Dockerfile (hiện chỉ chép `pom.xml` của module này và không build kèm), Compose, profile test.
   - Topic thông điệp hỏng của từng nhóm; hai service cùng khai báo topic với cùng số partition.
   - Giữ bộ xử lý lỗi của `payment-events` khi cấu hình thử lại khác nhau: Spring Boot chỉ tự gắn `CommonErrorHandler` khi có đúng một bean, nên thêm bean thứ hai có thể âm thầm làm bên nhận cũ mất bộ xử lý lỗi. Phải có test chứng minh `payment-events` vẫn thử lại và đẩy thông điệp hỏng như trước.
   - Hai bên nhận của order-service dùng chung hay tách nhóm.
   - order-service hiện chưa tắt in nội dung thông điệp khi gửi Kafka lỗi (flashsale-service đã tắt ở 014 D215). Từ 015 thông điệp hỏng của nó có dữ liệu cá nhân, nên FR-403 đòi xử lý chỗ này.
3. **Giao dịch và lời gọi mạng.** `IdempotentEventProcessor` chạy nghiệp vụ trong giao dịch. Plan chốt: lời gọi `order-lookup` và việc lấy mã đơn đặt ở đâu để không giữ kết nối cơ sở dữ liệu trong lúc chờ mạng; kiểm lại hạn ngay trước khi ghi; xử lý trùng mã giữ chỗ hoặc trùng mã đơn mà không làm hỏng giao dịch đang mở; tác nhân ghi ở mốc lịch sử đầu của đơn; ánh xạ cột `original_price` (hiện chưa ánh xạ).
   Plan phải chứng minh ân hạn 30 giây của job dự phòng dài hơn thời gian tối đa từ lúc kiểm lại hạn tới lúc giao dịch tạo đơn kết thúc, tính cả độ lệch đồng hồ giữa hai service. Dữ kiện: order-service đặt `lock_timeout` 3 giây khi ghi đơn nhưng chưa cấu hình thời gian chờ lấy kết nối, `statement_timeout` hay thời hạn giao dịch, nên hiện chưa có chặn trên.
4. **`OrderCancelled` đến khi lượt giữ vẫn `RESERVED`** vẫn phải hoàn kho đúng (US2-4), kể cả khi `OrderCreated` được xử lý sau đó.
5. **Đối soát.** Plan chốt: ghi gì khi khóa Redis không còn hoặc món chưa từng được nạp (`redis_remaining` là `NOT NULL`); phiên cũ của 013 và 014 (khóa có thể đã hết hạn sau 1 ngày); phiên không có món; cách đánh dấu phiên đã xử lý để không quét lại mãi; bảng hiện không có ràng buộc duy nhất theo món.
   Đối soát và hoàn kho phải cùng dùng một điểm khóa để số Redis và số cơ sở dữ liệu là của cùng một thời điểm. Thứ tự khóa phải thống nhất với đường mua của 014 (khóa dòng suất bán trước, rồi mới tới lượt giữ), nếu không có thể khóa chết khi khách mua lại đúng lúc lượt cũ đang được hoàn.
   Hoàn kho giữ khóa dòng suất bán trong lúc gọi Redis (thời gian chờ nối và đọc 500 ms mỗi loại), còn đường mua đọc lại lượt giữ với `lock_timeout` 1 giây: plan kiểm ảnh hưởng tới đường mua khi Redis chậm. Plan cũng kiểm khoảng đệm 2 phút lớn hơn G + nhịp quét đơn quá hạn + thời gian sự kiện tới nơi, và lớn hơn ân hạn + nhịp của job dự phòng; và chốt cách phân biệt phiên khớp chưa dọn xong với phiên lệch được giữ khóa (US3-7).
6. **Số luồng của bộ lập lịch flashsale-service** khi thêm job dự phòng và job đối soát: hiện là 2 (vòng đời phiên, bộ phát outbox). Không được làm phiên mở hay đóng trễ khi Redis, Kafka hoặc order-service chậm.
7. **Có cần migration không.** Số kế tiếp: flashsale-service `V2`, order-service `V4`. Cách hoàn kho đã chốt ở câu (b) không cần migration, nên chỉ còn phụ thuộc điều kiện 5. Cần thì nêu lý do và SQL để duyệt.
8. **API cho 016.** 016 làm bằng prompt và không sửa backend, nên API theo dõi lượt giữ (FR-125) và chuyển sang trang thanh toán phải đủ ở 015. Dữ kiện: Gateway và service đã có luật `CUSTOMER` cho `/reservations/**`; trang thanh toán của 012 cần mã đơn nội bộ; `409 ALREADY_RESERVED` của 014 đã trả mã giữ chỗ khi khách tải lại trang. Thêm mã lỗi mới sẽ đổi tập mã đang được `ErrorEnvelopeTest` khẳng định (FR-407).
9. **Kiểm thử.** Đồng hồ giả; Testcontainers gồm Kafka; hai bản service; lỗi Redis và lỗi Feign; `scripts/smoke-015.ps1`; đột biến thủ công theo SC-010; `giai-thich-kiem-thu.md`. Plan chọn cách tách các test nặng để bộ test không phụ thuộc tải của máy (014 mục 6, điểm 9).
