# Feature Specification: thanh toán VNPay, IPN, hoàn tiền và hủy đơn quá hạn

**Feature Branch**: `011-vnpay-hoan-tien-qua-han`

**Created**: 2026-12-09

**Status**: Draft (đã làm rõ ở `/speckit-clarify` 2026-12-09: Q1–Q7, F1–F3, A6 và ân hạn FR-303; F4 chỉ ghi nhận; chờ sinh viên duyệt trước `/speckit-plan`)

**Input**: User description: "Tính năng 011: thanh toán VNPay, IPN, hoàn tiền và hủy đơn quá hạn. P1: thanh toán VNPay và IPN (UC15 phần VNPay, UC41), Adapter thanh toán có hai cài đặt (VNPay sandbox và Mock Payment), payment-service phát `payment-events`, order-service nhận `payment-events` và cho phép đặt đơn VNPAY. P2: hoàn tiền (UC40.2, hoàn tiền của UC17 và UC25). P3: hủy đơn quá hạn (UC40). Chừa ba điểm nối cho phần củng cố làm sau 011."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6, 6A (spec 011), 7.3 và 7.3.1; `specs/010-kafka-thanh-toan-nen/` (spec, research D130–D144, `contracts/order-events.md`, `ket-qua.md`); `specs/008-order-service/` (`contracts/order-api.md`, `outbox-events.md`, `common.md`); `database/payment-service/V1__init_schema.sql`, `database/order-service/V1`, `V2`; `docs/dac-ta-use-case-chi-tiet-p4.md` (UC14, UC15, UC17, UC25, UC41) và `-p5.md` (UC40); `docs/dac-ta-use-case-chi-tiet.md` (ĐM-02, ĐM-05, ĐM-06, ĐM-12); `docs/tien-do-thiet-ke-csdl.md` mục 20; `.specify/memory/constitution.md`. Đây là tính năng **backend** (payment-service, order-service, Gateway), **không đổi frontend**. Implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng. Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6.

## Clarifications

### Session 2026-12-09 (`/speckit-clarify`)

- Q: Giao dịch thành công **thứ hai** của cùng một thanh toán (khách trả ở hai liên kết) xử lý thế nào (F1)? → A: Phương án A. Giữ nguyên `V1`; chỉ ghi nhật ký IPN kèm cảnh báo, trả `02`, **không tự hoàn**, người vận hành hoàn tay trên cổng VNPay; giao dịch thứ hai không có dòng `SUCCESS` nên giữ `PENDING` tới hết hạn; ghi vào hạn chế đã biết (FR-219). Giao dịch thành công **đầu tiên** của một thanh toán đang không `PENDING` (`CANCELLED`, `FAILED`), kể cả khi liên kết A thất bại làm `payments` `FAILED` rồi liên kết B mới trả thành công, vẫn được ghi nhận `SUCCESS` và hoàn ngay (FR-212).
- Q: Khi tiền về sau lúc `payments` đã `CANCELLED` hoặc `FAILED`, trạng thái đi qua những bước nào (F3)? → A: Phương án A. Trong cùng một giao dịch database ghi giao dịch `SUCCESS`, `payments` chuyển `CANCELLED`/`FAILED` → `PAID` (`paid_at` = thời điểm khách trả do VNPay báo) và tạo lệnh hoàn; hoàn xong thì `PAID` → `REFUNDED`. Hoàn lỗi quá số lần: `payments` ở `PAID` kèm lệnh `FAILED` ("tiền đã nhận, chưa hoàn"). Không phát `PaymentCompleted` (FR-212, FR-214).
- Q: Khi VNPay báo thất bại, có hủy đơn ngay và không cho thanh toán lại không (Q1, ĐM-02)? → A: Phương án A. Không làm thanh toán lại: `PaymentFailed` hủy đơn ngay với lý do `PAYMENT_FAILED`, `FAILED` là trạng thái cuối của `payments`, không có đường thử lại kể cả trong hạn X; khách muốn mua lại thì đặt đơn mới (FR-133, FR-162, FR-122). Chốt luôn ĐM-02 cho spec 012: không có nút "thanh toán lại".
- Q: Lý do ghi trên lệnh hoàn khi tiền về sau lúc đơn đã hủy hoặc thất bại, hoặc khi đơn hủy vì quá hạn thanh toán mà tiền đã vào (Q2, ĐM-05)? → A: Phương án A. Thêm **một** giá trị mới vào `ck_refunds_reason` bằng migration `V2` của payment-service (không sửa `V1`), dùng cho IPN thành công đến khi `payments` đã `CANCELLED`/`FAILED` và cho `OrderCancelled` lý do `PAYMENT_TIMEOUT`/`PAYMENT_FAILED` đến khi `payments` đã `PAID`; ba lý do cũ giữ cho các nguyên nhân còn lại; không thêm cột lưu lý do hủy (FR-217).
- Q: Khách có được tự hủy đơn VNPay đang `PENDING_PAYMENT` không (A6)? → A: Phương án A. Cho phép: khách hủy được đơn ở `PENDING_PAYMENT` lẫn `PENDING_CONFIRMATION` (UC17); từ `PENDING_PAYMENT` đơn `CANCELLED` lý do `CUSTOMER_CANCELLED`, `payments` `PENDING` → `CANCELLED`; mở rộng máy trạng thái và hợp đồng hủy đơn của 008 (FR-104, FR-164).
- Q: Khi khách bấm "hủy" trên cổng VNPay hoặc đóng cổng giữa chừng, hủy đơn ngay hay chờ quá hạn (Q6)? → A: Phương án A. Mọi IPN báo thất bại, kể cả "khách hủy giao dịch", phát `PaymentFailed` và hủy đơn ngay (`PAYMENT_FAILED`); khách đóng cổng mà không có IPN thì không phát gì, đơn bị hủy `PAYMENT_TIMEOUT` khi quá hạn (FR-133, FR-301).
- Q: Khi chưa có bản ghi thanh toán lúc khách xin liên kết, chỉ trả "đang chuẩn bị" hay hỏi order-service (Q5)? → A: Phương án A. Chỉ trả "đang chuẩn bị" cho mọi mã đơn chưa có bản ghi, kèm gợi ý thời gian thử lại từ cấu hình; không gọi order-service, không tạo dữ liệu; giới hạn tổng thời gian thử lại do spec 012 quyết (FR-123).
- Q: Hoàn tiền lỗi thử lại tối đa bao nhiêu lần và nhịp thế nào (Q4)? → A: Phương án A. Số lần tối đa `N` và khoảng cách `T` từ cấu hình; lần gọi đầu chạy ngay, lần sau do một bộ quét nhỏ của payment-service gọi lại lệnh `PENDING` khi `now ≥ requested_at + retry_count × T` (nhịp tuyến tính, chọn dòng bỏ qua dòng đang bị khóa, không đổi cấu trúc bảng); `retry_count` đạt `N` thì `FAILED` (FR-215, FR-216).
- Q: Đơn COD hoàn tất có tự đặt `orders.payment_status` thành `PAID` ở 011 không (Q3, ĐM-12)? → A: Phương án B, mở rộng theo sinh viên: khi đơn COD `COMPLETED`, order-service đặt cả `payment_status = PAID` và `paid_at` trong cùng giao dịch (không sự kiện mới, không consumer mới); FR-102 và SC-009 được nới đúng một điểm này; nội dung `OrderCompleted` của đơn COD mang `paymentStatus = PAID` (sinh viên chấp thuận đổi giá trị này trong hợp đồng 008 và 010, FR-103); chỉ test `completeKeepsTheOrderUnpaid` và bước E10 của `scripts/smoke-008.ps1` được sửa, các test và dữ liệu mẫu khác của 008 không đổi; khi implement phải liệt kê rồi hỏi sinh viên trước khi sửa bất kỳ test hay script nào ngoài hai chỗ đó (FR-102, FR-103, SC-009).
- Q: Order-service có nhận `PaymentRefunded` để đặt `payment_status = REFUNDED` cho đơn đã hủy không (F2)? → A: Phương án A. Có: thêm loại sự kiện `PaymentRefunded` vào bên nhận của order-service, đặt `REFUNDED` bằng cập nhật có điều kiện, không đổi `status` đơn, áp cho cả đơn đã trả rồi hủy lẫn tiền về muộn; lệnh hoàn `FAILED` thì đơn giữ giá trị cũ (FR-166). Kéo theo: `PaymentCompleted` của đơn VNPAY cũng đặt `paid_at` (FR-161).
- Q: Bộ lập lịch có chờ thêm ân hạn sau `payment_deadline` rồi mới hủy `PAYMENT_TIMEOUT` không (ân hạn FR-303)? → A: Phương án A. Có: ân hạn `G` từ cấu hình (mặc định ngắn do plan chốt); đơn bị hủy khi `now ≥ payment_deadline + G`; liên kết vẫn hết hạn đúng `payment_deadline`; hủy `CONFIRMATION_TIMEOUT` không có ân hạn (FR-303, SC-006).
- Q: Spec 011 có thêm đường HTTP để khách hỏi trạng thái thanh toán của đơn của chính mình không (Q7)? → A: Phương án B. Có: thêm một đường đọc cần đăng nhập vai trò khách hàng qua Gateway, trả trạng thái `payments`, trạng thái giao dịch gần nhất và trạng thái lệnh hoàn nếu có; chưa có bản ghi thì "đang chuẩn bị" như FR-123; đơn của khách khác bị từ chối như "không tìm thấy"; hợp đồng chung `contracts/payment-api.md`, luật vai trò Gateway cùng nhóm với đường lấy liên kết; Return URL vẫn chỉ để hiển thị (FR-125, FR-124, FR-401).
- Ghi nhận F4 (không hỏi): `OrderCancelled.paymentStatus` không dùng để quyết định hoàn tiền; payment-service theo bản ghi của chính nó.

Tất cả câu hỏi của vòng này đã được trả lời; không còn câu hỏi mở.

## User Scenarios & Testing *(mandatory)*

Tác nhân: **khách hàng** (trả tiền VNPay, hủy đơn), **cổng VNPay** (gọi IPN; hệ thống ngoài), **chủ quán** (từ chối đơn đã trả tiền), **hệ thống** (payment-service, order-service, bộ lập lịch) và **người vận hành** (sinh viên khi demo, kiểm thử, xem Kafka UI). Tính năng này **không có giao diện**: khách chỉ gọi được qua API, giao diện thanh toán là spec 012.

### User Story 1 - Khách trả tiền đơn bằng VNPay, kết quả quyết định bởi IPN (Priority: P1)

Là khách hàng, khi đặt đơn bằng VNPay, tôi nhận một liên kết thanh toán có hạn bằng hạn thanh toán của đơn; sau khi tôi trả xong ở cổng, cổng VNPay báo kết quả cho hệ thống (IPN), và chỉ khi đó đơn mới được coi là đã trả: đơn chuyển sang "chờ quán xác nhận". Trả thất bại thì đơn bị hủy. Hệ thống không tin tham số trên đường quay về của trình duyệt, chỉ tin thông báo IPN có chữ ký hợp lệ.

**Why this priority**: Đây là nửa đầu của Saga thanh toán (UC15 VNPay, UC41) và là điều kiện để các đơn VNPay (cũng là toàn bộ đơn Flash Sale sau này) tồn tại được. Không có P1 thì P2 (hoàn tiền) và P3 (hủy quá hạn đơn đã trả) không có gì để làm.

**Independent Test**: Với Mock Payment bật: đặt một đơn VNPAY tổng 105.000 đồng; đơn ở `PENDING_PAYMENT` với hạn thanh toán. Khách lấy liên kết thanh toán, script giả lập IPN thành công có chữ ký đúng gọi vào đường IPN công khai qua Gateway: trong vài giây `payment_db` có `payments` `PAID`, giao dịch `SUCCESS`, đơn sang `PENDING_CONFIRMATION` với `payment_status = PAID` và `confirm_deadline`. Làm lại với IPN thất bại: đơn `CANCELLED` lý do `PAYMENT_FAILED`. Gọi IPN trùng, IPN sai chữ ký, sai số tiền, sai mã giao dịch: mỗi trường hợp nhận đúng mã phản hồi và không đổi dữ liệu.

**Acceptance Scenarios**:

*Đặt đơn VNPAY (order-service)*

1. **Given** giỏ hợp lệ, **When** khách đặt hàng với `paymentMethod = VNPAY`, **Then** đơn được tạo ở `PENDING_PAYMENT`, `payment_status = UNPAID`, `payment_deadline` = lúc tạo + X (X lấy từ cấu hình), chưa có `confirm_deadline`; sự kiện `OrderCreated` được ghi vào outbox theo hợp đồng 008 với `paymentDeadline` có giá trị. Mọi kiểm tra khác (giá đổi, món hết, quán tạm ngưng, `Idempotency-Key`) giống đơn COD.
2. **Given** khách đặt đơn COD, **When** tạo đơn, **Then** việc tạo đơn đúng như 008 (`PENDING_CONFIRMATION`, không có `payment_deadline`); khi đơn COD hoàn tất, `payment_status` và `paid_at` được đặt theo FR-102.

*Tạo bản ghi thanh toán (payment-service)*

3. **Given** `OrderCreated` của đơn VNPAY (đơn 61, `totalAmount = 105000`), **When** payment-service nhận, **Then** có đúng một `payments` của đơn 61: phương thức `VNPAY`, số tiền 105.000, trạng thái `PENDING`; nhận lại cùng sự kiện hoặc `OrderCreated` thứ hai của đơn đó thì không tạo thêm.

*Lấy liên kết thanh toán*

4. **Given** khách đã đăng nhập, đơn 61 của chính khách, `payments` `PENDING`, đơn chưa quá hạn, **When** khách yêu cầu liên kết thanh toán của đơn 61 qua Gateway, **Then** hệ thống tạo một giao dịch thanh toán mới ở `PENDING` với mã tham chiếu giao dịch duy nhất và hạn = hạn thanh toán của đơn, rồi trả liên kết tới cổng thanh toán; số tiền trong liên kết bằng số tiền của đơn nhân 100; liên kết được ký (HMAC-SHA512) bằng khóa bí mật từ cấu hình.
5. **Given** khách yêu cầu liên kết lần thứ hai cho cùng đơn, **When** `payments` vẫn `PENDING`, **Then** tạo giao dịch mới với mã tham chiếu mới (mỗi lần một dòng giao dịch).
6. **Given** đơn thuộc khách khác, hoặc không có đơn đó, **When** yêu cầu liên kết, **Then** bị từ chối như "không tìm thấy" (không lộ sự tồn tại của đơn người khác); không đăng nhập thì bị Gateway từ chối; sai vai trò thì bị từ chối.
7. **Given** `payments` của đơn không còn `PENDING` (đã `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`) hoặc đơn đã quá hạn thanh toán, **When** yêu cầu liên kết, **Then** từ chối với lỗi nêu rõ lý do, không tạo giao dịch.
8. **Given** `OrderCreated` chưa tới payment-service (Kafka chậm) nên chưa có `payments`, **When** khách yêu cầu liên kết, **Then** phản hồi trạng thái "đang chuẩn bị" để giao diện thử lại ngắn hạn; không tạo dữ liệu nào và không gọi service khác; phản hồi này giống nhau cho mọi mã đơn chưa có bản ghi (đơn chưa tới, không tồn tại hay của người khác), kèm gợi ý thời gian thử lại lấy từ cấu hình.
9. **Given** Adapter đang là Mock Payment, **When** khách yêu cầu liên kết, **Then** liên kết trỏ tới trang giả lập của Mock (không có VNPay thật), nhưng cùng một luồng tạo giao dịch, cùng cách ký, cùng đường IPN.

*Xử lý IPN (đường công khai, không JWT, bảo vệ bằng chữ ký)*

10. **Given** giao dịch `PENDING` có mã tham chiếu T, `payments` `PENDING`, **When** IPN hợp lệ báo thành công (số tiền khớp), **Then** trong **một giao dịch database**: giao dịch chuyển `SUCCESS` (lưu mã giao dịch VNPay, ngân hàng, thời điểm trả, các mã phản hồi, thời điểm nhận IPN), `payments` chuyển `PAID` kèm `paid_at`, và dòng outbox `PaymentCompleted` được ghi; sau đó trả VNPay mã `00`; nhật ký IPN ghi `PROCESSED`.
11. **Given** như trên, **When** IPN hợp lệ báo thất bại (khách hủy giao dịch, thẻ lỗi…), **Then** giao dịch chuyển `FAILED`, `payments` chuyển `FAILED`, ghi outbox `PaymentFailed`, trả `00`, nhật ký `PROCESSED`.
12. **Given** IPN có chữ ký sai, **When** nhận, **Then** nhật ký `INVALID_SIGNATURE`, trả `97`, không đổi dữ liệu nào ngoài nhật ký.
13. **Given** IPN có mã tham chiếu không tồn tại, **When** nhận, **Then** nhật ký `NOT_FOUND`, trả `01`, không đổi gì.
14. **Given** IPN chữ ký đúng nhưng số tiền (đã chia 100) khác số tiền giao dịch, **When** nhận, **Then** nhật ký `INVALID_AMOUNT`, trả `04`, không đổi gì.
15. **Given** giao dịch đã được xử lý (không còn `PENDING`), **When** VNPay gọi lại IPN cho giao dịch đó, **Then** nhật ký `DUPLICATE`, trả `02`, không đổi dữ liệu, không phát thêm sự kiện.
16. **Given** lỗi nội bộ (database tạm lỗi) giữa lúc xử lý, **When** có IPN, **Then** mọi thay đổi bị hủy (kể cả outbox), nhật ký ghi `ERROR` (được phép nằm ngoài giao dịch đã hủy), trả `99`; lần VNPay gửi lại sau đó được xử lý bình thường.
17. **Given** bất kỳ lần gọi IPN nào, kể cả thiếu tham số hoặc giả mạo, **When** nhận, **Then** có đúng một dòng nhật ký IPN lưu toàn bộ tham số nhận được, kết quả kiểm chữ ký, kết quả xử lý và mã phản hồi đã trả.
18. **Given** hai IPN cùng một mã tham chiếu đến đồng thời, **When** cả hai xử lý, **Then** đúng một lần có hiệu lực (`00`), lần kia nhận `02`; chỉ một sự kiện được phát.
19. **Given** IPN thất bại của một giao dịch trong khi `payments` đã `PAID` (ví dụ khách mở hai liên kết, trả thành công ở một liên kết và hủy ở liên kết kia), **When** nhận, **Then** chỉ ghi nhận giao dịch đó `FAILED`; `payments` giữ `PAID`, không phát `PaymentFailed`.
20. **Given** khách quay về trình duyệt qua Return URL (hoặc tham số URL bị sửa), **When** có bất kỳ tham số nào, **Then** trạng thái thanh toán và trạng thái đơn không đổi; chỉ IPN đổi trạng thái.

*order-service nhận kết quả thanh toán*

21. **Given** đơn ở `PENDING_PAYMENT`, **When** nhận `PaymentCompleted` của đơn đó, **Then** đơn chuyển `PENDING_CONFIRMATION`, `payment_status = PAID`, đặt `confirm_deadline` = (lúc chuyển) + Y (Y từ cấu hình), thêm dòng lịch sử trạng thái do hệ thống thực hiện; sau đó đơn hiện ra cho quán xác nhận như đơn COD.
22. **Given** đơn ở `PENDING_PAYMENT`, **When** nhận `PaymentFailed`, **Then** đơn `CANCELLED` với lý do `PAYMENT_FAILED`, ghi outbox `OrderCancelled` (`paymentStatus = UNPAID`).
23. **Given** đơn đã `CANCELLED` (khách hủy hoặc quá hạn) hoặc đã quá `PENDING_PAYMENT`, **When** nhận `PaymentCompleted`, **Then** trạng thái đơn không đổi (đơn không được hồi sinh); việc hoàn tiền thuộc P2.
24. **Given** nhận lại cùng một sự kiện thanh toán (giao lại), **When** xử lý, **Then** bỏ qua nhờ chống xử lý trùng; đơn không đổi hai lần.
25. **Given** đơn ở `PENDING_PAYMENT` của chính khách, **When** khách hủy đơn, **Then** đơn `CANCELLED` lý do `CUSTOMER_CANCELLED` bằng cập nhật có điều kiện, ghi outbox `OrderCancelled`; đơn của khách khác hoặc đơn đã sang `CONFIRMED` trở đi thì bị từ chối như 008.
26. **Given** khách hủy đơn và `PaymentCompleted` đến cùng lúc, **When** cả hai cập nhật, **Then** cập nhật có điều kiện theo trạng thái và `version` cho đúng một bên thắng; bên thua không ghi đè và không lỗi (kết quả tiền ở P2).

*Hỏi trạng thái thanh toán (payment-service)*

27. **Given** khách đăng nhập, đơn của chính khách, **When** khách hỏi trạng thái thanh toán của đơn qua Gateway (ví dụ khi trang kết quả quay về từ VNPay), **Then** nhận trạng thái `payments`, trạng thái giao dịch gần nhất và trạng thái lệnh hoàn nếu có; kết quả phản ánh dữ liệu đã ghi bởi IPN, không phụ thuộc tham số nào trình duyệt gửi.
28. **Given** chưa có `payments` của đơn, **When** khách hỏi trạng thái, **Then** nhận "đang chuẩn bị" (FR-123). **Given** đã có `payments` của khách khác, **Then** nhận phản hồi như "không tìm thấy"; không đăng nhập thì bị Gateway từ chối.

---

### User Story 2 - Hoàn tiền toàn bộ khi đơn đã trả bị hủy (Priority: P2)

Là khách hàng đã trả VNPay, khi đơn bị hủy (tôi hủy khi quán chưa xác nhận, quán từ chối, hoặc quá hạn xác nhận), tôi được hoàn lại toàn bộ số tiền; kể cả khi tiền về hệ thống **sau khi** đơn đã bị hủy. Dù thông báo hủy hay thông báo trả tiền đến trước, tiền chỉ được hoàn **một lần**.

**Why this priority**: Đây là giao dịch bù trừ của Saga, phần cốt lõi của đề tài (kịch bản "đơn hủy thì tiền về"). Phụ thuộc P1 (phải có `PAID`).

**Independent Test**: Với Mock: (a) đơn VNPAY đã trả, quán từ chối → có đúng một lệnh hoàn, `payments` `REFUNDED` kèm `refunded_at`, sự kiện `PaymentRefunded`; (b) đơn VNPAY chưa trả, khách hủy, rồi script giả lập IPN thành công đến muộn → giao dịch `SUCCESS` được ghi nhận rồi hoàn ngay, đúng một lệnh hoàn; (c) Mock báo lỗi hoàn tiền → thử lại theo cấu hình, quá số lần thì `FAILED`, đơn vẫn hủy; (d) đảo thứ tự đến của "hủy" và "đã trả" trong test đồng thời → luôn đúng một lệnh hoàn.

**Acceptance Scenarios**:

1. **Given** `payments` `PAID` (VNPAY), **When** nhận `OrderCancelled` (khách hủy hoặc quán từ chối), **Then** tạo đúng một lệnh hoàn toàn bộ số tiền với lý do tương ứng, gọi hoàn tiền qua Adapter; thành công thì lệnh `SUCCESS`, `payments` `REFUNDED` kèm `refunded_at`, ghi outbox `PaymentRefunded`.
2. **Given** `payments` `PENDING` hoặc `FAILED` (chưa có tiền vào), **When** nhận `OrderCancelled`, **Then** không có lệnh hoàn nào; `PENDING` chuyển `CANCELLED`, `FAILED` giữ nguyên.
3. **Given** `payments` đã `CANCELLED` hoặc `FAILED` (kể cả `FAILED` do liên kết A thất bại, rồi liên kết B vẫn trả thành công), **When** IPN hợp lệ báo thành công, là giao dịch thành công đầu tiên của thanh toán đó, **Then** giao dịch được ghi nhận `SUCCESS` (nhật ký `PROCESSED`, trả `00`), sau đó hoàn toàn bộ ngay bằng đúng một lệnh hoàn, phát `PaymentRefunded`; không phát `PaymentCompleted` nên order-service không đổi trạng thái đơn đã hủy; order-service chỉ nhận `PaymentRefunded` của đơn này khi hoàn xong để đặt `payment_status = REFUNDED` (FR-166). Lý do hoàn: giá trị mới của FR-217.
4. **Given** IPN thành công đã làm `payments` `PAID` rồi mới tới `OrderCancelled`, **When** xử lý `OrderCancelled`, **Then** nó kích hoạt hoàn tiền; **Given** `OrderCancelled` đến trước rồi mới tới IPN thành công, **Then** IPN kích hoạt hoàn tiền (điều kiện chỉ là `payments` không còn `PENDING`, FR-212). **Given** đơn đã bị hủy nhưng `OrderCancelled` chưa tới payment-service nên `payments` còn `PENDING`, **When** IPN thành công đến, **Then** IPN đi đường thường (`PAID`, phát `PaymentCompleted`; order-service bỏ qua theo FR-163), rồi `OrderCancelled` đến sau kích hoạt hoàn tiền. Bên đến sau kích hoạt, không bao giờ có hai lệnh hoàn đang chạy hoặc đã thành công cho cùng một thanh toán.
5. **Given** hai bên cùng kích hoạt hoàn tiền đồng thời (IPN thành công và `OrderCancelled`), **When** cả hai tạo lệnh hoàn, **Then** ràng buộc duy nhất của lệnh hoàn đang hoạt động chặn bên thứ hai; bên thua đọc lại trạng thái và coi như đã có lệnh hoàn, không lỗi, không gọi hoàn tiền lần hai.
6. **Given** lệnh hoàn gọi Adapter thất bại tạm thời, **When** thử lại, **Then** mỗi lần ghi số lần thử và lỗi gần nhất, giữ lệnh `PENDING`; sau số lần tối đa (từ cấu hình) thì lệnh `FAILED`; `payments` giữ `PAID` (không `REFUNDED`); đơn vẫn `CANCELLED`; không có sự kiện `PaymentRefunded`. Lần gọi đầu chạy ngay sau khi tạo lệnh; các lần sau do bộ quét hoàn tiền gọi lại (FR-215).
7. **Given** lệnh hoàn đã `SUCCESS`, **When** nhận lại `OrderCancelled` hoặc IPN trùng, **Then** không tạo lệnh mới, không gọi Adapter.
8. **Given** đơn COD bị hủy, **When** nhận `OrderCancelled`, **Then** hành vi của 010 giữ nguyên (`PENDING` → `CANCELLED`), không có lệnh hoàn.
9. **Given** một lệnh hoàn ở `PENDING` vì tiến trình dừng giữa lúc gọi, **When** logic hoàn tiền được gọi lại theo mã lệnh hoàn (điểm nối c), **Then** nó hoàn tất hoặc thử lại đúng lệnh đó mà không tạo lệnh mới.
10. **Given** thanh toán đã có một giao dịch `SUCCESS`, **When** IPN thành công hợp lệ của một giao dịch khác cùng thanh toán đến, **Then** chỉ ghi nhật ký IPN kèm cảnh báo, trả `02`, không đổi `payments`, không tạo lệnh hoàn, không phát sự kiện (FR-219).
11. **Given** đơn `CANCELLED` có `payment_status` `PAID` (đã trả rồi bị hủy) hoặc `UNPAID` (tiền về muộn), **When** order-service nhận `PaymentRefunded` của đơn đó, **Then** `payment_status` thành `REFUNDED`, `status` giữ `CANCELLED`; nhận lại sự kiện hoặc đơn đã `REFUNDED` thì không đổi gì, không lỗi (FR-166).

---

### User Story 3 - Đơn quá hạn tự bị hủy (Priority: P3)

Là hệ thống, tôi tự hủy đơn VNPay khách không trả đúng hạn và đơn đã trả mà quán không xác nhận đúng hạn, để không có đơn treo mãi; đơn đã trả thì tiền được hoàn nhờ P2.

**Why this priority**: UC40, cần cả P1 (có `PENDING_PAYMENT`, hạn X) và P2 (hoàn tiền cho đơn quá hạn xác nhận). Là phần "dọn dẹp", đứng sau cùng, nhưng không bỏ vì thiếu nó thì đơn treo và Saga không khép kín.

**Independent Test**: Đặt cấu hình X và Y ngắn (1–2 phút), tạo một đơn VNPAY không trả và một đơn VNPAY đã trả (Mock) mà quán không xác nhận: đơn đầu `CANCELLED` lý do `PAYMENT_TIMEOUT`, đơn sau `CANCELLED` lý do `CONFIRMATION_TIMEOUT` kèm một lệnh hoàn `SUCCESS`; đơn COD quá hạn xác nhận cũng hủy `CONFIRMATION_TIMEOUT`. Chạy hai bản bộ lập lịch cùng lúc: mỗi đơn chỉ hủy một lần, chỉ một sự kiện `OrderCancelled`.

**Acceptance Scenarios**:

1. **Given** đơn `PENDING_PAYMENT` có `payment_deadline` đã qua cộng ân hạn `G` (cấu hình), **When** bộ lập lịch chạy, **Then** đơn chuyển `CANCELLED` lý do `PAYMENT_TIMEOUT` bằng cập nhật có điều kiện theo trạng thái và `version`, ghi lịch sử (tác nhân hệ thống) và outbox `OrderCancelled`.
2. **Given** đơn `PENDING_CONFIRMATION` (COD hoặc VNPAY đã trả) có `confirm_deadline` đã qua, **When** bộ lập lịch chạy, **Then** đơn `CANCELLED` lý do `CONFIRMATION_TIMEOUT`, ghi lịch sử và outbox `OrderCancelled`; đơn VNPAY đã trả kéo theo hoàn tiền (P2) khi payment-service xử lý `OrderCancelled`.
3. **Given** đơn chưa quá hạn, hoặc đã sang trạng thái khác (khách vừa trả, quán vừa xác nhận, khách vừa hủy), **When** bộ lập lịch quét, **Then** đơn không bị đụng; nếu đổi trạng thái giữa lúc chọn và lúc cập nhật thì bỏ qua đơn đó, không lỗi.
4. **Given** hai bản order-service cùng chạy bộ lập lịch, **When** có 100 đơn quá hạn, **Then** mỗi đơn được đúng một bản nhận xử lý trong một lượt (chọn dòng bỏ qua dòng đang bị khóa, như bộ phát outbox ở 010) và chỉ có một `OrderCancelled` cho mỗi đơn.
5. **Given** nhiều đơn quá hạn hơn kích thước lô, **When** bộ lập lịch chạy, **Then** mỗi lượt xử lý tối đa một lô (từ cấu hình); phần còn lại được xử lý ở các lượt sau.
6. **Given** một đơn đã trả (VNPAY) mà `PaymentCompleted` chưa tới order-service, và đơn quá hạn thanh toán bị hủy, **When** sau đó `PaymentCompleted` hoặc `OrderCancelled` làm payment-service thấy `payments` `PAID` mà đơn đã hủy, **Then** tiền được hoàn đúng một lần theo P2.

---

### Edge Cases

- **Giao dịch thành công thứ hai của cùng một thanh toán** (khách mở hai liên kết và trả cả hai): chỉ mục của `payment_transactions` chỉ cho một giao dịch `SUCCESS` mỗi thanh toán, nên bản thứ hai không ghi được là `SUCCESS`. Xử lý theo FR-219: nhật ký IPN kèm cảnh báo, trả `02`, không tự hoàn, người vận hành hoàn tay; ghi vào hạn chế.
- **Liên kết A thất bại rồi liên kết B vẫn trả thành công:** IPN thất bại của A làm `payments` `FAILED` và đơn bị hủy (`PAYMENT_FAILED`); tiền của B về khi `payments` đang `FAILED` là giao dịch thành công đầu tiên, được ghi nhận `SUCCESS` rồi hoàn ngay (FR-212, P2 kịch bản 3).
- **IPN thành công đến sau hạn nhưng trước khi bộ lập lịch hủy:** đơn vẫn `PENDING_PAYMENT` nên `PaymentCompleted` được áp dụng bình thường (đơn không bị hủy oan khi tiền đã về).
- **`payments` còn `PENDING` dù đơn đã bị hủy** (`OrderCancelled` chưa tới payment-service): payment-service không biết trạng thái đơn nên IPN thành công đi đường thường (FR-133: `PAID`, phát `PaymentCompleted`); order-service bỏ qua theo FR-163; `OrderCancelled` đến sau thấy `payments` `PAID` và kích hoạt hoàn tiền (FR-213).
- **`PaymentCompleted` đến order-service khi đơn đã `CANCELLED`:** không đổi đơn, kể cả `payment_status`; payment-service chịu trách nhiệm hoàn tiền (P2 kịch bản 4) và order-service đặt `REFUNDED` khi nhận `PaymentRefunded` (FR-166).
- **`OrderCreated` VNPAY đến payment-service nhiều lần hoặc sau `OrderCancelled`:** bản ghi đã có thì không tạo thêm; quy tắc theo thứ tự đến của 010 (C2) mở rộng cho VNPAY ở mức không làm hỏng tiền (không tạo `PENDING` đè lên `CANCELLED`).
- **Khách đóng cổng VNPay giữa chừng, không có IPN nào:** không phát sự kiện, `payments` giữ `PENDING`, đơn bị hủy `PAYMENT_TIMEOUT` khi quá hạn (sau ân hạn `G`). Khách bấm "hủy" trên cổng thì VNPay gửi IPN thất bại: đơn bị hủy ngay (`PAYMENT_FAILED`).
- **Khách gọi lấy liên kết khi giao dịch cũ còn `PENDING`:** cho phép (mỗi lần một giao dịch mới); giao dịch cũ hết hạn cùng hạn đơn.
- **IPN cho giao dịch của đơn đã `PAID`/`REFUNDED` với mã thành công:** coi là trùng nếu cùng giao dịch (`02`); nếu là giao dịch khác của thanh toán đã có giao dịch `SUCCESS`: FR-219.
- **Hoàn tiền gọi Adapter nhưng tiến trình dừng trước khi ghi kết quả:** lệnh còn `PENDING`; gọi lại theo mã lệnh phải an toàn (không hoàn hai lần phía VNPay: dùng cùng mã yêu cầu hoàn đã lưu).
- **VNPay sandbox không phản hồi khi tạo liên kết hoặc hoàn tiền:** tạo liên kết thì báo lỗi rõ ràng (Mock là phương án demo); hoàn tiền thì thuộc kịch bản thử lại.
- **Hai đơn cùng khách, hai liên kết đồng thời:** độc lập; mã tham chiếu giao dịch không bao giờ trùng.
- **Đổi cấu hình X, Y:** chỉ ảnh hưởng đơn tạo sau (hạn đã lưu trên đơn; quy tắc UC40).
- **Thông điệp `payment-events` hỏng hoặc thiếu trường ở order-service:** không chặn các thông điệp sau; xử lý lỗi theo khung bên nhận của 010 (thử lại, rồi topic thông điệp hỏng riêng của nhóm bên nhận).
- **Đơn VNPAY cũ tạo trước 011:** không có (008 từ chối VNPAY), nên không có đơn nào cần chuyển đổi dữ liệu.
- **Bộ phát outbox của payment-service khi Kafka ngừng:** sự kiện thanh toán chờ ở outbox, không mất; IPN vẫn nhận và trả `00` bình thường (đã ghi trong cùng giao dịch).

## Requirements *(mandatory)*

### Functional Requirements

**Đặt đơn VNPAY (P1, order-service, mở rộng UC14)**

- **FR-101**: order-service MUST cho phép `paymentMethod = VNPAY` ở đặt hàng, thay cho lỗi `PAYMENT_METHOD_NOT_SUPPORTED` của 008. Đơn VNPAY MUST được tạo ở `PENDING_PAYMENT`, `payment_status = UNPAID`, `payment_deadline` = lúc tạo + X (X từ cấu hình, mặc định 10 phút theo UC14), `confirm_deadline` trống; mọi bước kiểm tra, tính tiền, chống đặt trùng, xóa giỏ khác giữ như đơn COD.
- **FR-102**: Đơn COD MUST giữ nguyên hành vi 008 (`PENDING_CONFIRMATION`, không có `payment_deadline`), **trừ một điểm** (ĐM-12, đã chốt ở Clarifications): khi đơn COD chuyển `COMPLETED`, order-service MUST đặt `payment_status = PAID` và `paid_at` = thời điểm hoàn tất trong cùng giao dịch cập nhật đơn; không thêm sự kiện hay consumer mới cho việc này; sự kiện `OrderCompleted` của đơn COD khi đó mang `paymentStatus = PAID` (xem FR-103). Đơn VNPAY không đi đường này (xem FR-161).
- **FR-103**: Hợp đồng sự kiện `order-events` của 008 và 010 MUST NOT đổi (trường `paymentDeadline` đã có trong `OrderCreated`). **Một ngoại lệ đã được sinh viên chấp thuận** (Clarifications, Q3): giá trị `paymentStatus` trong `OrderCompleted` của đơn COD là `PAID` thay cho `UNPAID`; chỉ đổi giá trị, không đổi cấu trúc. Mọi thay đổi khác của hợp đồng: plan phải dừng và hỏi sinh viên.
- **FR-104**: Hợp đồng API của 008 (`specs/008-order-service/contracts/order-api.md`, `common.md`) MUST được cập nhật: bỏ `PAYMENT_METHOD_NOT_SUPPORTED` cho `VNPAY`, mô tả trạng thái và hạn của đơn VNPAY, việc khách hủy được đơn ở cả `PENDING_PAYMENT` lẫn `PENDING_CONFIRMATION`, và giá trị `paymentStatus` của `OrderCompleted` đơn COD (`specs/008-order-service/contracts/outbox-events.md`, `specs/010-kafka-thanh-toan-nen/contracts/order-events.md` nếu có nhắc).

**Adapter thanh toán và cấu hình (P1, payment-service)**

- **FR-110**: payment-service MUST có một Adapter thanh toán với **hai cài đặt**, VNPay sandbox và Mock Payment, chọn bằng cấu hình. Mock Payment MUST là cài đặt mặc định cho test tự động và MUST dùng cùng luồng tạo giao dịch, cùng cách ký và cùng đường IPN như cài đặt VNPay (Mock chỉ thay phần giao tiếp với cổng ngoài).
- **FR-111**: Khóa bí mật VNPay, mã website (mã đối tác) và mọi thông tin xác thực với VNPay MUST chỉ đọc từ biến môi trường; MUST NOT ghi vào tệp nào của repo (kể cả cấu hình mẫu, tài liệu, test) và MUST NOT in ra nhật ký (kể cả ở mức gỡ lỗi, kể cả trong thông điệp lỗi hay nhật ký IPN).
- **FR-112**: Mọi khoảng thời gian và ngưỡng MUST lấy từ cấu hình, không viết cứng trong mã: hạn thanh toán X, hạn xác nhận Y, ân hạn hủy quá hạn thanh toán, nhịp quét và kích thước lô của bộ lập lịch, số lần thử lại và nhịp thử lại hoàn tiền, thời hạn liên kết thanh toán, địa chỉ cổng thanh toán, địa chỉ Return URL, địa chỉ API hoàn tiền và API truy vấn.
- **FR-113**: Adapter MUST có phương thức **hỏi trạng thái một giao dịch theo mã giao dịch** (điểm nối a): khai báo ở giao diện Adapter, cài ở Mock; cài ở VNPay thật chỉ khi tài liệu VNPay hiện hành cho phép, nếu không thì báo "chưa hỗ trợ" (không giả vờ trả kết quả). 011 MUST NOT có job hay đường HTTP nào gọi phương thức này.

**Liên kết thanh toán (P1, đường HTTP cần đăng nhập)**

- **FR-120**: payment-service MUST có một đường HTTP, qua Gateway, yêu cầu đăng nhập với vai trò khách hàng, để khách lấy liên kết thanh toán của đơn của chính mình. Khách khác, đơn không tồn tại hoặc không có quyền MUST bị từ chối như "không tìm thấy". Gateway MUST có luật vai trò cho đường này (kèm test cấu hình như 008).
- **FR-121**: Mỗi lần lấy liên kết thành công MUST tạo một giao dịch thanh toán mới: mã tham chiếu duy nhất, số tiền, địa chỉ IP khách, hạn = hạn thanh toán của đơn. Số tiền gửi VNPay = số tiền của đơn nhân 100; liên kết MUST được ký HMAC-SHA512 bằng khóa bí mật. Địa chỉ IP khách lấy từ phía Gateway/đường vào theo cách plan chốt (điều kiện P1).
- **FR-122**: MUST từ chối lấy liên kết khi `payments` không còn `PENDING` hoặc khi đơn đã quá hạn thanh toán, kèm lỗi nêu rõ lý do; không tạo giao dịch.
- **FR-123**: Khi chưa có `payments` của đơn (do sự kiện `OrderCreated` chưa tới), MUST trả trạng thái "đang chuẩn bị" để khách hàng thử lại ngắn hạn; MUST NOT tạo dữ liệu và MUST NOT gọi service khác. Phản hồi MUST giống nhau cho mọi mã đơn chưa có bản ghi (đơn chưa tới, không tồn tại hay của người khác) để không lộ thông tin; kèm gợi ý thời gian thử lại lấy từ cấu hình. Giới hạn tổng thời gian thử lại do giao diện (spec 012) quyết; kiểm chủ đơn chỉ khi đã có bản ghi (`customer_id`).
- **FR-125**: payment-service MUST có một đường HTTP **đọc**, qua Gateway, yêu cầu đăng nhập với vai trò khách hàng, để khách hỏi trạng thái thanh toán của đơn của chính mình (dùng cho trang kết quả sau khi quay về từ VNPay, không tin tham số URL). Phản hồi MUST gồm: trạng thái `payments`, trạng thái giao dịch gần nhất và trạng thái lệnh hoàn nếu có. Chưa có `payments` thì MUST trả "đang chuẩn bị" giống FR-123; đơn của khách khác MUST bị từ chối như "không tìm thấy"; MUST NOT đổi dữ liệu và MUST NOT lộ mã tham chiếu hay chữ ký của giao dịch. Cùng luật vai trò Gateway với đường lấy liên kết.
- **FR-124**: Cấu trúc phản hồi của hai đường này (liên kết hoặc trạng thái thanh toán, "đang chuẩn bị", lỗi) và mã lỗi MUST ghi ở hợp đồng mới `specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md`, theo khung lỗi chung của 008 (`code`, `message`, `timestamp`, `traceId`).

**IPN (P1, đường công khai)**

- **FR-130**: payment-service MUST có đường IPN công khai, qua Gateway, **không đòi JWT**, được bảo vệ chỉ bằng chữ ký VNPay. Mọi đường khác của payment-service MUST vẫn cần đăng nhập và đường quản trị/nội bộ MUST NOT lộ ra ngoài. Cách làm ở Gateway (route, tắt JWT riêng cho đường này, giới hạn tốc độ, cách bảo đảm chỉ đường IPN lộ ra): điều kiện P3.
- **FR-131**: Mỗi lần gọi IPN MUST ghi một dòng nhật ký IPN **trước hoặc độc lập với** kết quả xử lý: toàn bộ tham số nhận được, kết quả kiểm chữ ký, kết quả (`PROCESSED`, `DUPLICATE`, `INVALID_SIGNATURE`, `NOT_FOUND`, `INVALID_AMOUNT`, `ERROR`) và mã phản hồi; kể cả khi chữ ký sai, thiếu tham số hay mã tham chiếu không có.
- **FR-132**: Thứ tự kiểm MUST là: chữ ký → tìm giao dịch theo mã tham chiếu → đối chiếu số tiền (chia 100) → kiểm trùng → áp dụng kết quả. Mã phản hồi MUST là: `00` thành công (đã ghi nhận), `01` không tìm thấy giao dịch, `02` đã xác nhận trước đó, `04` số tiền không hợp lệ, `97` chữ ký sai, `99` lỗi khác. Bộ mã và ý nghĩa MUST được đối chiếu với tài liệu VNPay hiện hành khi plan (điều kiện P1); lệch thì dừng và hỏi.
- **FR-133**: Kết quả thành công MUST cập nhật `payment_transactions` và `payments` và ghi outbox `PaymentCompleted` trong **cùng một giao dịch database**; kết quả thất bại MUST cập nhật giao dịch `FAILED`, `payments` `FAILED` (khi đang `PENDING`) và ghi outbox `PaymentFailed` cùng giao dịch. Thành công được xác định theo cả mã phản hồi giao dịch lẫn mã trạng thái giao dịch của VNPay (tài liệu hiện hành quyết định điều kiện chính xác).
- **FR-134**: Chống xử lý trùng MUST dựa trên trạng thái giao dịch và ràng buộc duy nhất của cơ sở dữ liệu, không dựa vào bộ nhớ của tiến trình: hai IPN đồng thời cho cùng giao dịch cho đúng một lần có hiệu lực; một thanh toán có tối đa một giao dịch thành công.
- **FR-135**: IPN thất bại của một giao dịch MUST NOT đổi `payments` đã `PAID` (hoặc đã có giao dịch thành công khác) và MUST NOT phát `PaymentFailed` trong trường hợp đó.
- **FR-136**: Return URL MUST chỉ để hiển thị cho khách; trạng thái thanh toán và trạng thái đơn chỉ lấy từ IPN (UC15 bước 8). Không có đường nào đổi trạng thái thanh toán dựa trên tham số do trình duyệt gửi.
- **FR-137**: Lỗi nội bộ khi xử lý IPN MUST trả `99`, MUST hủy toàn bộ thay đổi của lần xử lý đó (cả outbox) và MUST vẫn cố ghi nhật ký `ERROR`.
- **FR-138**: Có **một phương thức duy nhất ở tầng service** của payment-service để **áp dụng kết quả thanh toán** (thành công, thất bại, đến muộn) mà đường IPN gọi (điểm nối b). Đường IPN MUST NOT chứa logic cập nhật `payments` hay giao dịch riêng ngoài phương thức này; mọi nguồn kết quả sau này (đối soát, giả lập) MUST gọi chính phương thức đó, không viết đường song song.

**Sự kiện thanh toán (P1, payment-service phát)**

- **FR-140**: payment-service MUST phát các dòng `outbox_events` (`PENDING`) lên topic `payment-events` bằng bộ phát riêng, giao ít nhất một lần, khóa thông điệp = mã đơn, chỉ đánh `SENT` sau khi Kafka xác nhận, lỗi thì thử lại tới số lần cấu hình rồi `FAILED`, Kafka ngừng không làm mất sự kiện (cùng yêu cầu như bộ phát của 010). Cách làm (sao mẫu của order-service hay tách phần dùng chung): điều kiện P2.
- **FR-141**: Hợp đồng mới `specs/011-vnpay-hoan-tien-qua-han/contracts/payment-events.md` MUST mô tả topic `payment-events`: khóa thông điệp, phong bì (theo phong cách `order-events`: `eventId` = mã dòng outbox, `eventType`, `occurredAt`), và trường của từng loại `PaymentCompleted`, `PaymentFailed` (P1) và `PaymentRefunded` (P2). Tối thiểu mỗi sự kiện mang mã đơn, mã hiển thị, khách, số tiền, phương thức; `PaymentCompleted` thêm thời điểm khách trả (để order-service đặt `paid_at`, FR-161); chi tiết do plan chốt (điều kiện P2).
- **FR-142**: Thay đổi trạng thái thanh toán và dòng outbox tương ứng MUST ghi trong cùng một giao dịch database (Transactional Outbox).

**payment-service nhận `order-events` cho đơn VNPAY (P1, P2; thay quy tắc C1 của 010)**

- **FR-150**: Quy tắc "bỏ qua mọi sự kiện của đơn VNPAY, ghi cảnh báo" của 010 (C1, FR-038) MUST được thay: `OrderCreated` của đơn VNPAY tạo `payments` `VNPAY` `PENDING` (số tiền = `totalAmount`, mỗi đơn đúng một bản ghi, trùng thì không tạo thêm). Quy tắc cho `OrderCancelled` và `OrderCompleted` của đơn VNPAY ở FR-210 đến FR-214 và FR-153. Quy tắc cho đơn COD MUST giữ nguyên như 010.
- **FR-151**: `OrderCompleted` của đơn VNPAY khi `payments` đã `PAID` MUST giữ nguyên (tiền đã trả từ trước) và vẫn coi sự kiện là đã xử lý; `OrderConfirmed`, `OrderDelivering` MUST không đổi dữ liệu thanh toán.
- **FR-152**: Mọi đổi trạng thái của `payments` và `payment_transactions` MUST là cập nhật có điều kiện theo trạng thái cũ và `version` (với `payments`), không ghi đè mù.
- **FR-153**: Sự kiện của đơn VNPAY đến khi chưa có `payments` (thứ tự đảo): MUST không để mất tiền hoặc dữ liệu: `OrderCreated` tạo `PENDING` chỉ khi chưa có bản ghi; `OrderCancelled` đến trước `OrderCreated` thì tạo bản ghi `CANCELLED` để `OrderCreated` đến sau không tạo `PENDING` đè lên (tương tự C2 của 010).

**order-service nhận `payment-events` (P1)**

- **FR-160**: order-service MUST nhận `payment-events` bằng module thư viện dùng chung `event-consumer-common` (Idempotent Consumer, `processed_events` của `order_db` đã có sẵn), nhóm bên nhận riêng của order-service; xử lý lỗi và thông điệp hỏng theo khung của 010. Cách đưa Kafka vào order-service ở vai trò bên nhận: điều kiện P4.
- **FR-161**: `PaymentCompleted` MUST chuyển đơn từ `PENDING_PAYMENT` sang `PENDING_CONFIRMATION`, đặt `payment_status = PAID`, `paid_at` (thời điểm khách trả do sự kiện mang theo, cùng ý nghĩa với đơn COD ở FR-102) và `confirm_deadline` = lúc chuyển + Y (Y từ cấu hình), ghi lịch sử trạng thái (tác nhân hệ thống), bằng cập nhật có điều kiện theo trạng thái và `version`.
- **FR-162**: `PaymentFailed` MUST hủy đơn đang `PENDING_PAYMENT` với lý do `PAYMENT_FAILED`, ghi lịch sử và ghi outbox `OrderCancelled` (theo hợp đồng 008).
- **FR-163**: Khi đơn không còn `PENDING_PAYMENT` (đã hủy, đã sang bước sau), `PaymentCompleted` và `PaymentFailed` MUST không đổi trạng thái đơn, không đổi `payment_status` và không lỗi.
- **FR-164**: Máy trạng thái của đơn MUST bổ sung các bước hợp lệ có `PENDING_PAYMENT` và MUST từ chối mọi cặp còn lại: `PENDING_PAYMENT` → `PENDING_CONFIRMATION` (đã trả) hoặc `CANCELLED` (trả thất bại, quá hạn thanh toán, khách hủy); `PENDING_CONFIRMATION` → `CONFIRMED` (quán xác nhận) hoặc `CANCELLED` (quán từ chối, khách hủy, quá hạn xác nhận); các bước sau như 008. Khách MUST hủy được đơn ở cả `PENDING_PAYMENT` lẫn `PENDING_CONFIRMATION` (UC17; 008 mới cho phép từ `PENDING_CONFIRMATION`; đã chốt ở Clarifications); hủy từ `PENDING_PAYMENT` ghi lý do `CUSTOMER_CANCELLED`. Chi tiết bảng chuyển trạng thái, hai thao tác đồng thời (hủy và `PaymentCompleted` đến cùng lúc): điều kiện P5.
- **FR-165**: Quán xác nhận hoặc từ chối chỉ với đơn `PENDING_CONFIRMATION` (không đổi); đơn `PENDING_PAYMENT` MUST không hiện trong danh sách đơn chờ xác nhận của quán.
- **FR-166**: order-service MUST nhận thêm `PaymentRefunded` (cùng topic, cùng nhóm bên nhận, cùng chống trùng) và đặt `payment_status = REFUNDED` của đơn bằng cập nhật có điều kiện (chỉ khi chưa `REFUNDED`), **không** đổi `status` của đơn (đã `CANCELLED`); áp cho cả đơn đã trả rồi bị hủy lẫn đơn tiền về muộn (giá trị trước đó `UNPAID`). Lệnh hoàn `FAILED` không phát sự kiện nên đơn giữ giá trị cũ. Sự kiện cho đơn chưa có hoặc đã `REFUNDED` thì bỏ qua, không lỗi.

**Hoàn tiền (P2)**

- **FR-210**: payment-service MUST có bảng/lệnh hoàn tiền (`refunds`): hoàn **toàn bộ** số tiền đã trả (không hoàn một phần), qua Adapter, lý do ghi theo nguyên nhân hủy; mỗi thanh toán có tối đa một lệnh hoàn đang chạy hoặc đã thành công (ràng buộc `uq_refunds_active` của `V1`).
- **FR-211**: Nhận `OrderCancelled` của đơn VNPAY mà `payments` đã `PAID` MUST tạo lệnh hoàn và thực hiện hoàn tiền (khách hủy, quán từ chối, quá hạn xác nhận). Nếu `payments` `PENDING` thì chuyển `CANCELLED` (không có gì để hoàn); `FAILED` giữ nguyên.
- **FR-212**: IPN thành công đến khi `payments` không còn `PENDING` (đã `CANCELLED` hoặc `FAILED`) và đây là giao dịch thành công **đầu tiên** của thanh toán MUST được ghi nhận trong **một giao dịch database**: giao dịch `SUCCESS`, `payments` chuyển `PAID` (`paid_at` = thời điểm khách trả do VNPay báo) bằng cập nhật có điều kiện theo trạng thái cũ và `version`, tạo lệnh hoàn; nhật ký `PROCESSED`, trả `00`; rồi hoàn toàn bộ ngay; MUST NOT phát `PaymentCompleted`; MUST phát `PaymentRefunded` khi hoàn xong. Điều này bao quát cả trường hợp liên kết A thất bại làm `payments` `FAILED` rồi liên kết B vẫn trả thành công. Quyết định chỉ dựa vào `payments` của chính payment-service (không dựa vào trạng thái đơn, vì payment-service không biết trạng thái đơn: F4, FR-123). Khi `payments` còn `PENDING` dù đơn đã bị hủy (vì `OrderCancelled` chưa tới payment-service), IPN thành công đi đường thường của FR-133 (`payments` `PAID`, phát `PaymentCompleted`), order-service bỏ qua `PaymentCompleted` theo FR-163, rồi `OrderCancelled` tới sau kích hoạt hoàn tiền theo FR-213.
- **FR-213**: Bên đến sau MUST kích hoạt hoàn tiền (IPN thành công đến sau `OrderCancelled`, hoặc `OrderCancelled` đến sau IPN thành công); MUST NOT hoàn hai lần dù hai bên đồng thời. Bên thua cuộc đua tạo lệnh hoàn MUST đọc lại và coi như đã có lệnh, không lỗi, không gọi Adapter lần hai.
- **FR-214**: Lệnh hoàn thành công MUST đặt `payments` thành `REFUNDED` kèm `refunded_at` và ghi outbox `PaymentRefunded` trong cùng một giao dịch với việc ghi kết quả lệnh. `payments.paid_at` MUST có giá trị khi `REFUNDED` (ràng buộc `V1`). Khi tiền về muộn, `payments` MUST đi `CANCELLED`/`FAILED` → `PAID` → `REFUNDED`, không đi thẳng `CANCELLED`/`FAILED` → `REFUNDED`; hoàn lỗi quá số lần thì `payments` giữ `PAID` (FR-212, FR-215).
- **FR-215**: Hoàn tiền lỗi MUST được thử lại: mỗi lần ghi số lần thử và lỗi gần nhất (cắt theo độ dài cột); quá số lần tối đa (từ cấu hình) thì lệnh `FAILED`, `payments` giữ `PAID`, đơn vẫn `CANCELLED`, không có `PaymentRefunded`. Số lần tối đa `N` và khoảng cách `T` lấy từ cấu hình (giá trị mặc định do plan chốt, ví dụ N = 5, T = 30 giây). Lần gọi đầu chạy ngay sau khi tạo lệnh; lỗi thì `retry_count` tăng; một bộ quét nhỏ của payment-service (chọn dòng bỏ qua dòng đang bị khóa, như 010) gọi lại lệnh `PENDING` khi `now ≥ requested_at + retry_count × T`; `retry_count` đạt `N` thì `FAILED`. Nhịp tuyến tính tính từ hai cột đã có của `refunds`, không cần cột mới. Bộ quét chỉ là bên gọi phương thức ở FR-216.
- **FR-216**: Logic hoàn tiền, kể cả thử lại, MUST là một phương thức ở tầng service **gọi được theo mã lệnh hoàn** (điểm nối c), không dính vào bộ lập lịch hay Kafka consumer (bộ quét hoàn tiền của FR-215 và consumer chỉ là bên gọi): consumer và đường IPN chỉ tạo lệnh rồi gọi phương thức này; 011 MUST NOT có API chạy lại hoàn tiền `FAILED` (làm sau 011).
  - **Đã thay một phần (củng cố sau 011, việc 3):** "011 MUST NOT có API chạy lại hoàn tiền `FAILED`" nay có ngoại lệ: payment-service có đường quản trị `POST /admin/refunds/{refundId}/retry` (chỉ ADMIN) gọi lại `RefundService.execute` đúng một lần cho lệnh `FAILED`, và `GET /admin/refunds`. Bộ quét FR-215 vẫn không bao giờ lấy lệnh `FAILED`. Xem `contracts/payment-api.md` mục 7 và `docs/cung-co-sau-011-refund.md`. Nội dung FR-216 ở trên giữ nguyên để đối chiếu.
- **FR-217**: Lý do hoàn tiền MUST ghi được cho mọi trường hợp có lệnh hoàn. Giữ ba giá trị cũ của `ck_refunds_reason` (`CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`) cho `OrderCancelled` có lý do tương ứng khi `payments` đã `PAID`. Thêm **một** giá trị mới (tên do plan chốt, ví dụ `LATE_PAYMENT`) bằng migration `V2` của payment-service (không sửa `V1`) cho hai nhóm: (1) IPN thành công đến khi `payments` đã `CANCELLED` hoặc `FAILED` (FR-212); (2) `OrderCancelled` lý do `PAYMENT_TIMEOUT` hoặc `PAYMENT_FAILED` đến khi `payments` đã `PAID`. `payments` không lưu lý do hủy của đơn.
- **FR-218**: Đơn COD MUST không bao giờ sinh lệnh hoàn.
- **FR-219**: IPN thành công hợp lệ của một giao dịch khi thanh toán đã có một giao dịch `SUCCESS` khác (kể cả khi `payments` đã `PAID` hoặc `REFUNDED`) MUST chỉ ghi nhật ký IPN kèm cảnh báo trong log (mã đơn, mã tham chiếu, mã giao dịch VNPay), trả `02`, MUST NOT đổi `payments`, MUST NOT tạo lệnh hoàn và MUST NOT phát sự kiện; giao dịch đó giữ `PENDING` tới hết hạn. Tiền dư do người vận hành hoàn tay trên cổng VNPay; trường hợp này ghi vào hạn chế đã biết của 011 (không có công cụ phát hiện hay hoàn tự động).

**Hủy đơn quá hạn (P3, order-service)**

- **FR-301**: order-service MUST có bộ lập lịch chạy định kỳ (nhịp từ cấu hình) hủy đơn `PENDING_PAYMENT` quá `payment_deadline` (lý do `PAYMENT_TIMEOUT`) và đơn `PENDING_CONFIRMATION` quá `confirm_deadline` (lý do `CONFIRMATION_TIMEOUT`). Hạn được so với hạn **đã lưu trên đơn**, không tính lại từ cấu hình.
- **FR-302**: Hủy MUST là cập nhật có điều kiện theo trạng thái (và `version`): chỉ thành công khi đơn vẫn ở trạng thái đã chọn và vẫn quá hạn; mỗi đơn hủy ghi lịch sử (tác nhân hệ thống) và outbox `OrderCancelled` kèm lý do trong cùng giao dịch. Đơn vừa đổi trạng thái thì bỏ qua, không lỗi.
- **FR-303**: Việc hủy `PAYMENT_TIMEOUT` MUST chờ thêm một ân hạn `G` lấy từ cấu hình sau `payment_deadline`: đơn chỉ bị hủy khi `now ≥ payment_deadline + G`, để IPN của giao dịch thành công sát hạn kịp áp dụng. Giá trị mặc định ngắn do plan chốt (đề xuất cỡ vài chục giây tới một phút). Liên kết thanh toán vẫn hết hạn đúng `payment_deadline` (không cộng `G`). Hủy `CONFIRMATION_TIMEOUT` MUST NOT có ân hạn.
- **FR-304**: Khi nhiều bản order-service cùng chạy, mỗi đơn MUST được đúng một bản hủy; cách chọn dòng MUST bỏ qua dòng đang bị khóa (như bộ phát outbox của 010) và không chờ bản khác. Mỗi lượt xử lý tối đa một lô (kích thước từ cấu hình).
- **FR-305**: Bộ lập lịch MUST chạy tách khỏi luồng xử lý yêu cầu: quét chậm hay lỗi không làm đặt hàng hoặc đổi trạng thái đơn chậm đi; mỗi đơn xử lý trong giao dịch riêng để một đơn lỗi không làm hỏng cả lô.
- **FR-306**: Hủy `CONFIRMATION_TIMEOUT` của đơn VNPAY đã trả MUST dẫn tới hoàn tiền qua `OrderCancelled` (không có đường hoàn riêng ở bộ lập lịch).
- **FR-307**: Bộ lập lịch MUST ghi nhật ký đủ để người vận hành biết số đơn đã hủy mỗi lượt và lỗi (mã đơn, lý do).

**Gateway và triển khai (P1)**

- **FR-401**: Gateway MUST có luật vai trò cho hai đường của khách hàng (lấy liên kết, hỏi trạng thái thanh toán) và giữ đường IPN công khai; MUST NOT thêm đường công khai nào khác; đường quản trị và nội bộ vẫn bị chặn (`403`). Gateway đã có hai route VNPay tạm và hai đường công khai tạm từ 001 (`/vnpay/ipn`, `/vnpay/return`): plan phải kiểm, chỉnh cho khớp hợp đồng của 011 và quyết định có giữ `/vnpay/return` công khai ở backend không (điều kiện P3).
- **FR-402**: payment-service MUST chạy được ở cả hai chế độ đã có (máy host và container profile `gateway`); cổng không publish ra máy host ở chế độ container (Nguyên tắc III).
- **FR-403**: MUST có kịch bản smoke mới cho luồng chính (đặt đơn VNPAY, lấy liên kết, IPN giả lập có chữ ký, kiểm trạng thái đơn và thanh toán; P2: hoàn tiền; P3: quá hạn), chạy không cần địa chỉ công khai. Script giả lập IPN MUST ký bằng cùng khóa như Mock và MUST nhận khóa qua biến môi trường.

### Key Entities *(include if feature involves data)*

- **Thanh toán** (`payment_db.payments`, đã có từ 010): mỗi đơn đúng một bản ghi; ở 011 thêm phương thức `VNPAY`. Trạng thái dùng: `PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`; `paid_at`, `refunded_at`, `version`.
- **Giao dịch thanh toán** (`payment_transactions`, có từ `V1`, 010 chưa dùng): mỗi lần tạo liên kết một dòng; mã tham chiếu duy nhất, số tiền (đồng), trạng thái `PENDING`/`SUCCESS`/`FAILED`, mã giao dịch và mã phản hồi của VNPay, hạn, thời điểm hoàn tất; tối đa một `SUCCESS` mỗi thanh toán.
- **Nhật ký IPN** (`vnpay_ipn_logs`): mọi lần gọi IPN, kể cả giả; tham số, kết quả kiểm chữ ký, kết quả xử lý, mã phản hồi; không khóa ngoại.
- **Lệnh hoàn tiền** (`refunds`): hoàn toàn bộ; lý do, trạng thái `PENDING`/`SUCCESS`/`FAILED`, mã yêu cầu hoàn duy nhất, số lần thử, lỗi gần nhất; tối đa một lệnh đang chạy hoặc thành công mỗi thanh toán.
- **Sự kiện thanh toán** (`payment-events`): `PaymentCompleted`, `PaymentFailed`, `PaymentRefunded`; ghi vào `outbox_events` của payment-service cùng giao dịch với thay đổi trạng thái.
- **Đơn hàng** (`order_db.orders`, đã có): thêm vòng đời `PENDING_PAYMENT`, hạn thanh toán, `payment_status` (`UNPAID`, `PAID`, `REFUNDED`) và `paid_at`; không đổi cấu trúc bảng nếu không cần (migration: điều kiện P6).
- **Sự kiện đã xử lý** (`processed_events`): của `payment_db` (đã dùng ở 010) và của `order_db` (có từ `V1`, ở 011 dùng lần đầu).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Với Mock Payment, từ lúc IPN thành công hợp lệ tới lúc đơn VNPAY sang `PENDING_CONFIRMATION` với `payment_status = PAID` không quá 10 giây trong smoke (trong điều kiện hệ thống bình thường); IPN thất bại thì đơn `CANCELLED` (`PAYMENT_FAILED`) trong cùng giới hạn.
- **SC-002**: 100% lần gọi IPN trong test (hợp lệ, trùng, sai chữ ký, sai số tiền, sai mã giao dịch, thiếu tham số, lỗi nội bộ giả lập) có đúng một dòng nhật ký, và nhận đúng mã phản hồi: hợp lệ `00`, trùng `02`, sai chữ ký hoặc thiếu tham số bắt buộc `97`, sai số tiền `04`, sai mã giao dịch `01`, lỗi nội bộ `99`; các trường hợp không phải `00` không làm đổi `payments`, giao dịch hay đơn.
- **SC-003**: Gửi cùng một IPN thành công 10 lần (kể cả đồng thời) cho đúng một lần cập nhật thanh toán và đúng một sự kiện `PaymentCompleted`; các lần còn lại nhận `02`.
- **SC-004**: Với mọi thứ tự đến của "đơn bị hủy" và "IPN thành công" (cả hai thứ tự, cả đồng thời, lặp nhiều lần), mỗi thanh toán có **đúng một** lệnh hoàn thành công và số tiền hoàn bằng số tiền đã trả; không bao giờ có hai lệnh hoàn cho cùng thanh toán.
- **SC-005**: Khi Mock báo lỗi hoàn tiền liên tục, lệnh hoàn chuyển `FAILED` đúng sau số lần thử đã cấu hình (không hơn, không kém), đơn vẫn `CANCELLED`, và không có sự kiện `PaymentRefunded`.
- **SC-006**: Đơn quá hạn thanh toán bị hủy trong thời gian không quá (ân hạn `G` + nhịp quét + 10 giây) sau `payment_deadline`, đơn quá hạn xác nhận không quá (nhịp quét + 10 giây) sau `confirm_deadline`; đơn chưa quá hạn không bao giờ bị hủy (kiểm ở đúng ngưỡng: ngay trước và ngay sau `payment_deadline + G` và `confirm_deadline`).
- **SC-007**: Hai bản bộ lập lịch cùng chạy với 100 đơn quá hạn: mỗi đơn đúng một lần hủy và đúng một sự kiện `OrderCancelled`.
- **SC-008**: Thao tác hủy của khách và `PaymentCompleted` đến đồng thời (lặp lại nhiều lần) luôn cho đúng một bên thắng, không có đơn nào ở trạng thái mâu thuẫn (ví dụ `PENDING_CONFIRMATION` nhưng thanh toán đã hoàn) và tiền khớp với trạng thái đơn.
- **SC-009**: Toàn bộ test hiện có (order-service 420, payment-service 68, gateway 530, event-consumer-common 18 và các module khác) vẫn xanh; đơn COD không đổi hành vi ngoài điểm duy nhất ở FR-102 (khẳng định bằng test cũ của 008, trong đó **chỉ** test `completeKeepsTheOrderUnpaid` của `MerchantOrderTransitionTest` (cả kỳ vọng `payment_status`/`paid_at` lẫn kỳ vọng `paymentStatus` của sự kiện) và bước E10 của `scripts/smoke-008.ps1` được sửa thành `PAID`; mọi test, kịch bản smoke hay dữ liệu mẫu khác của 008 muốn sửa phải được liệt kê và hỏi sinh viên trước; **sinh viên đã mở rộng danh sách test cũ được sửa (đổi kỳ vọng, không xóa test) ở các quyết định 1 và 7 ghi đầu `tasks.md`**); frontend không đổi (diff rỗng).
- **SC-010**: Không có khóa bí mật VNPay hay mã website nào trong tệp được Git theo dõi hoặc trong nhật ký của các lần chạy test và smoke (kiểm bằng tìm kiếm tự động giá trị bí mật dùng khi test).
- **SC-011**: Các điểm lõi được kiểm đột biến theo `docs/cat-giam-pham-vi.md` mục 6 điều 2: chữ ký sai, số tiền lệch, IPN trùng và từng mã phản hồi; đua giữa hủy và thanh toán; hoàn tiền hai lần; ngưỡng quá hạn. Mỗi đột biến nhỏ (ví dụ bỏ kiểm chữ ký, bỏ kiểm số tiền, bỏ chống trùng, bỏ điều kiện `version` hoặc trạng thái, bỏ ràng buộc hoàn đang hoạt động, đổi `<` thành `<=` ở ngưỡng hạn) làm ít nhất một test đỏ; không ca nào sống sót.
- **SC-012**: Có smoke chạy trọn luồng P1 → P2 → P3 bằng Mock và script IPN giả lập, không cần địa chỉ công khai, ở cả hai chế độ chạy (host và container).

## Assumptions

**Giả định đã dùng để viết spec (sinh viên duyệt; sai thì sửa ở clarify)**

- **A1**: Spec 011 là backend thuần; khách gọi bằng API (Postman, script) cho tới khi có giao diện ở 012. Không có thông báo (notification-service) và không có WebSocket.
- **A2**: Mock Payment là cài đặt mặc định cho test tự động và demo không có tài khoản sandbox; VNPay sandbox chỉ dùng khi sinh viên có mã website và khóa bí mật (đưa qua biến môi trường). Nếu chưa có tài khoản, cài đặt VNPay vẫn phải xây xong và kiểm bằng chữ ký tự tạo (test đơn vị, vectơ chữ ký), nhưng chưa thử với cổng thật (theo `docs/cat-giam-pham-vi.md` mục 5 và 7.2 mục 3).
- **A3**: Số tiền là số nguyên đồng; chỉ hoàn toàn bộ; không có hoàn một phần.
- **A4**: Hạn thanh toán X, hạn xác nhận Y theo UC14/UC40 (10 phút, 7 phút) là **giá trị mặc định**, đổi được bằng cấu hình; hạn được lưu trên đơn lúc tạo (quy tắc UC40). Mốc tính Y của đơn VNPAY là lúc thanh toán xong (ĐM-06, theo UC41).
- **A5**: `confirm_deadline` đặt lúc order-service chuyển đơn sang `PENDING_CONFIRMATION` (không dùng thời điểm do VNPay báo).
- **A7**: Đơn Flash Sale (`order_type = FLASH_SALE`) không thuộc 011; bộ lập lịch dùng hạn đã lưu trên đơn nên sẽ hủy được cả đơn đó khi spec 015 thêm vào, nhưng 011 không kiểm thử và không có hoàn kho.
- **A8**: Quy tắc của 010 cho đơn COD (tạo `PENDING`, `PAID` khi hoàn tất, `CANCELLED` khi hủy, thứ tự đảo C2) giữ nguyên, kể cả các test cũ.
- **A9**: Ba việc củng cố (đối soát giao dịch treo, API chạy lại hoàn tiền `FAILED`, vân tay `Idempotency-Key`) làm sau 011 bằng prompt (mục 7.3); 011 chỉ chừa ba điểm nối FR-113, FR-138, FR-216.

**Câu hỏi mở:** không còn. Q1–Q7, F1–F3, A6 và ân hạn FR-303 đã chốt ở mục Clarifications.

**Điểm chỉ ghi nhận (không hỏi)**

- **F4**: `OrderCancelled` mang `paymentStatus` (`UNPAID` ở 008): payment-service MUST quyết định theo bản ghi của chính nó, không theo trường này.

**Điều kiện cho plan (không tự quyết ở spec; plan phải tra, kiểm và chốt, cần thì hỏi sinh viên)**

- **P1. Tài liệu VNPay hiện hành.** Tra tài liệu chính thức của tên miền `sandbox.vnpaytest.vn` (địa chỉ thanh toán test trong cấu hình là `https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html`) về: cách tạo URL (tham số, sắp xếp, mã hóa khi ký, định dạng thời gian, số tiền nhân 100); IPN (tham số, mã phản hồi `00`, `01`, `02`, `04`, `97`, `99`, điều kiện thành công); API hoàn tiền; API truy vấn giao dịch (cho điểm nối a). Ghi lại phiên bản tài liệu và ngày tra; không đoán. Cách lấy địa chỉ IP khách qua Gateway cho `vnp_IpAddr`.
- **P2. Hợp đồng `payment-events` và bộ phát outbox của payment-service.** Khóa thông điệp, phong bì giống `order-events`, trường từng loại; sao mẫu `OutboxRelay` của order-service hay tách phần dùng chung (mô-đun thư viện: nêu lý do, nhớ Nguyên tắc I); cùng với topic `payment-events` (số partition, cách tạo) và nhóm bên nhận. Hợp đồng viết ở `contracts/payment-events.md`.
- **P3. Đường IPN công khai qua Gateway.** Route (đã có route tạm từ 001, FR-401), tắt JWT riêng cho đường này, giới hạn tốc độ (route tạm hiện cố ý không có giới hạn tốc độ vì từ chối nhầm IPN làm mất đơn đã trả: cân nhắc lại), cách bảo đảm chỉ đường IPN lộ ra ngoài, quyết định về `/vnpay/return`.
- **P4. order-service nhận `payment-events`.** Dùng `event-consumer-common` với `processed_events` của `order_db` có sẵn; cách đưa Kafka (consumer) vào order-service vốn chỉ phát; tách nhóm bên nhận; cấu hình cho test cũ của 008 không cần Kafka vẫn xanh (như 010 đã làm cho bộ phát).
- **P5. Máy trạng thái đơn.** Bảng chuyển trạng thái hợp lệ đầy đủ khi thêm `PENDING_PAYMENT` (mở rộng `OrderStateMachine`), cập nhật có điều kiện theo trạng thái và `version`, hai thao tác đồng thời (hủy và `PaymentCompleted` đến cùng lúc), mốc `confirm_deadline`, thao tác hệ thống (tác nhân `SYSTEM`).
- **P6. Migration mới.** Kiểm số Flyway kế tiếp thật của từng database (order_db đang ở `V2`, payment_db ở `V1`; không sửa `V1`, `V2` đã chạy). Có thể cần: payment_db thêm một giá trị lý do hoàn tiền (đã chốt, FR-217: bắt buộc có `V2`), cột phụ trợ nếu cần; order_db có thể cần chỉ mục hoặc cột cho bộ lập lịch (chỉ mục hạn đã có: `idx_orders_payment_deadline`, `idx_orders_confirm_deadline`). Nếu không cần migration thì ghi rõ là không cần.
- **P7. Chiến lược kiểm thử không cần địa chỉ công khai.** Mock Payment; script giả lập IPN có chữ ký; Testcontainers (PostgreSQL, Kafka 4.3.1) như 010; vectơ chữ ký cho cài đặt VNPay; cách làm đột biến cho các điểm lõi (SC-011); `giai-thich-kiem-thu.md` một trang theo mục 6 điều 5.
- **P8. Cổng, route, luật vai trò ở Gateway và smoke script mới.** Dùng cổng 8090 và 8091 đã có của payment-service (không thêm cổng ngoài); đường lấy liên kết cho khách hàng; smoke mới `scripts/smoke-011.ps1`; cập nhật `scripts/clean-test-data.ps1` nếu dữ liệu thử mới (đơn VNPAY, giao dịch, hoàn tiền) cần dọn.

**Ba điểm nối bắt buộc cho phần củng cố làm sau 011 (mục 7.3.1; plan MUST có ba điểm này và kiểm lại sau plan; 011 MUST NOT làm job hay endpoint củng cố)**

- **(a)** Adapter có phương thức hỏi trạng thái một giao dịch theo mã giao dịch: khai báo ở giao diện, cài ở Mock, cài ở VNPay thật chỉ khi tài liệu cho phép, nếu không thì báo chưa hỗ trợ (FR-113). Việc 2 của 7.3 dùng.
- **(b)** Một phương thức duy nhất ở tầng service payment-service để áp dụng kết quả thanh toán (thành công, thất bại, đến muộn) mà đường IPN gọi (FR-138). Việc 2 gọi lại.
- **(c)** Logic hoàn tiền, kể cả thử lại, là một phương thức service gọi được theo mã hoàn tiền, không dính bộ lập lịch hay Kafka consumer (FR-216). Việc 3 gọi lại.

**Phụ thuộc**

- 008 (order-service: đặt đơn, vòng đời đơn, `OrderCancelled`), 010 (bộ phát outbox, `event-consumer-common`, payment-service nền, `payments`, `processed_events`), 001 (Gateway, route VNPay tạm).
- Kafka 4.3.1, PostgreSQL 16 (`payment_db`, `order_db`), Redis (không dùng thêm ở 011) và Kafka UI đã có trong `docker-compose.yml`.
- Tài khoản VNPay sandbox (mã website, khóa bí mật) và địa chỉ công khai cho IPN: **không bắt buộc** (có Mock và script giả lập).

**Ghi chú cho báo cáo**

- `docs/dac-ta-use-case-chi-tiet-p4.md` UC14, UC15, UC41 và UC17 cần đối chiếu sau 011: đơn VNPAY ở `PENDING_PAYMENT`, khách hủy được ở `PENDING_PAYMENT`, lý do hoàn tiền khi IPN muộn (FR-217), và dòng 1a của UC15 (đã ghi ở 010). Chưa sửa `docs/` ở bước này; cập nhật ở lần đồng bộ lớn khi code freeze (mục 6 điều 6) và `docs/tien-do-thiet-ke-csdl.md` khi xong tính năng.
- Không gồm: giao diện thanh toán và hiển thị trạng thái thanh toán (012); Flash Sale; notification-service và WebSocket; thanh toán lại sau thất bại (đã chốt không làm, ĐM-02, xem Clarifications); hoàn tiền một phần; job đối soát giao dịch treo, API chạy lại hoàn tiền `FAILED` và vân tay `Idempotency-Key` (mục 7.3).
