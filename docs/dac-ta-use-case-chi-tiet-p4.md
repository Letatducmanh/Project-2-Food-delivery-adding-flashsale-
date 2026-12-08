# Đặc tả use case chi tiết – Phần 4: Đặt hàng, thanh toán, theo dõi đơn, báo cáo

> Phần 4/5 của `claude/dac-ta-use-case-chi-tiet.md` (đọc phần 1 trước: quy ước, bảng đối chiếu ĐC, điểm mở ĐM, danh mục sự kiện). Cập nhật: 2026-11-09.
> Gồm: UC13, UC14 (UC14.1), UC15, UC41 (UC41.1, UC41.2), UC17, UC25 (UC25.1), UC26 (UC26.1–UC26.3), UC18, UC19 (UC19.1), UC21, UC28, UC37, UC38.
> Vòng đời một đơn: đặt → thanh toán → quán xác nhận → chuẩn bị → giao → hoàn tất, và các trường hợp hủy kèm hoàn tiền theo Saga choreography. Trạng thái và lý do hủy: xem bảng ở phần 1. Mọi lần đổi trạng thái đơn thêm một dòng `order_status_history` (`from_status`, `to_status`, `actor_type` ∈ `CUSTOMER`/`MERCHANT`/`ADMIN`/`SYSTEM`, `actor_id`, `note`) và dùng **cập nhật có điều kiện** (`WHERE status = <trạng thái cũ>`) kèm khóa lạc quan `version`.

---

## UC13 – Quản lý giỏ hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Mô tả | Thêm, sửa, xóa món trong giỏ; mỗi giỏ chỉ chứa món của một quán |
| Ưu tiên, service | Must; order-service; Redis (không có bảng DB) |
| Tiền điều kiện | Khách đã đăng nhập (Khách vãng lai bấm "Thêm vào giỏ" phải đăng nhập trước) |
| Hậu điều kiện | `cart:{customerId}` được cập nhật; TTL đặt lại 24 giờ |
| Quan hệ | «extend» UC13.1 Thêm món vào giỏ; UC13.2 Cập nhật số lượng, ghi chú; UC13.3 Xóa món khỏi giỏ |

**Luồng chính:**
1. «extend» UC13.1 Thêm món vào giỏ: khách đang xem thực đơn (UC03) bấm "Thêm vào giỏ", có thể nhập **ghi chú tự do** (ví dụ "ít đá", "không hành"; không đổi giá). Khách vãng lai bấm nút này thì phải đăng nhập trước.
2. order-service đọc giỏ của khách trong Redis. Nếu giỏ đang có món của **quán khác**, hệ thống hỏi có xóa giỏ hiện tại không; khách đồng ý thì xóa rồi thêm món mới, từ chối thì giữ giỏ cũ.
3. **Cùng món, cùng ghi chú** thì tăng số lượng; khác ghi chú thì thêm dòng riêng. order-service lưu giỏ vào Redis (HASH `cart:{customerId}`: field `restaurant` và mỗi dòng `{dishId}|{ghi chú chuẩn hóa}`) và đặt lại TTL 24 giờ.
4. Khách mở giỏ, xem món, đơn giá, tạm tính. «extend» UC13.2 cập nhật số lượng (1–99) hoặc ghi chú; «extend» UC13.3 xóa món khỏi giỏ (xóa dòng cuối thì giỏ rỗng, không còn gắn với quán nào).
5. Khách bấm "Đặt hàng" để sang UC14, nơi giá và trạng thái món được kiểm tra lại.

**Luồng ngoại lệ:** E1. Redis lỗi: báo lỗi, không mất dữ liệu đã có. E2. Giỏ hết hạn sau 24 giờ không thao tác: giỏ trống, thông báo khi khách mở lại. Số lượng ngoài 1–99: từ chối.
**Quy tắc:** một quán mỗi giỏ; ghi chú tự do, không có size/topping; TTL 24 giờ là mặc định (ĐM-13). **Ghi chú kỹ thuật:** đơn giá hiển thị trong giỏ là giá lúc xem; giá chính thức được kiểm tra lại ở UC14; cách lưu giá trong giỏ chốt khi viết plan.

---

## UC14 – Đặt hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Mô tả | Chuyển giỏ hàng thành một đơn hàng, chọn địa chỉ giao và phương thức thanh toán (COD hoặc VNPay) |
| Ưu tiên, service | Must; order-service; gọi Feign restaurant-service, identity-service |
| Tiền điều kiện | Khách đã đăng nhập; giỏ có món (UC13) |
| Hậu điều kiện | Thành công: có `orders` (`order_type = NORMAL`) và `order_items`, giỏ Redis bị xóa, sự kiện `OrderCreated` được phát. Thất bại: không tạo đơn, giỏ giữ nguyên |
| Quan hệ | «include» UC14.1 Chọn địa chỉ giao hàng; «include» UC15 Thanh toán đơn hàng; «extend» UC21 Áp dụng mã giảm giá (Could) |

**Luồng chính:**
1. Khách bấm "Đặt hàng" từ giỏ.
2. «include» UC14.1 Chọn địa chỉ giao hàng: order-service gọi identity-service (Feign) lấy danh sách địa chỉ của khách; hệ thống chọn sẵn địa chỉ mặc định, khách giữ nguyên hoặc chọn địa chỉ khác (khách chưa có địa chỉ thì chuyển sang UC12).
3. Khách xem lại món, số lượng, ghi chú từng món, chọn phương thức thanh toán (COD hoặc VNPay), (nếu có) «extend» UC21 nhập mã giảm giá, rồi bấm "Xác nhận đặt hàng".
4. order-service đọc giỏ của khách trong Redis.
5. order-service gọi restaurant-service (Feign, có Circuit Breaker và Bulkhead) để kiểm tra lại: quán `APPROVED` và đang `OPEN` nhận đơn; từng món `APPROVED`, chưa xóa mềm, còn món (`is_available`); giá hiện tại của từng món; phí giao hàng của quán (`delivery_fee`) [ĐC-06].
6. Mọi thông tin khớp với giỏ: order-service tính `subtotal` = Σ(đơn giá × số lượng) theo **giá vừa kiểm tra**, `shipping_fee`, `discount_amount` (UC21, mặc định 0), `total_amount = subtotal + shipping_fee − discount_amount`. Nếu có món đổi giá hoặc hết món, hệ thống báo khách, cập nhật giỏ và **quay lại bước 3**.
7. order-service tạo đơn trong **một giao dịch database**: `orders` (mã đơn, quán, `merchant_id`, snapshot địa chỉ giao tại thời điểm đặt, phương thức thanh toán, `subtotal`, `shipping_fee`, `discount_amount`, `total_amount`, `payment_status = UNPAID`), `order_items` (snapshot tên, ảnh, `unit_price`, `quantity`, ghi chú; cùng món cùng ghi chú là một dòng), và dòng `order_status_history` đầu tiên (`from_status` NULL, `actor_type = CUSTOMER`).
8. Trạng thái ban đầu: **COD = "Chờ quán xác nhận" (`PENDING_CONFIRMATION`)**, `confirm_deadline` = bây giờ + Y (7 phút), không có `payment_deadline`; **VNPay = "Chờ thanh toán" (`PENDING_PAYMENT`)**, `payment_deadline` = bây giờ + X (10 phút) (ĐM-06).
9. order-service ghi outbox và phát `OrderCreated` lên `order-events` (mã đơn, số tiền, phương thức, hạn thanh toán/xác nhận…), rồi xóa giỏ hàng trong Redis.
10. «include» UC15 Thanh toán đơn hàng theo phương thức đã chọn.
11. Hệ thống hiển thị trang chi tiết đơn; khách theo dõi tiếp ở UC18.

**Luồng thay thế / ngoại lệ:**
- 2a. Khách chọn địa chỉ khác: dùng địa chỉ đó (vẫn chép snapshot vào đơn).
- 5a. Quán đã `PAUSED`/không còn `APPROVED`: báo "quán tạm ngưng nhận đơn", không tạo đơn.
- 5b. Món bị gỡ/xóa: báo và loại khỏi giỏ.
- E1. restaurant-service hoặc identity-service không phản hồi, Circuit Breaker mở: báo "chưa kiểm tra được, vui lòng thử lại", **không tạo đơn**, giỏ giữ nguyên.
- E2. Ghi DB hoặc outbox lỗi: giao dịch hủy, không có đơn nửa chừng.
- E3. Bấm "Xác nhận" hai lần liên tiếp: không được tạo hai đơn (chống trùng khi code, ví dụ khóa chống trùng theo lần đặt).
- E4. Xóa giỏ Redis lỗi sau khi đã tạo đơn: đơn vẫn hợp lệ; giỏ cũ có thể còn, lần sau khách thấy cần xóa thủ công hoặc hệ thống tự hết hạn 24 giờ.

**Quy tắc nghiệp vụ:** một đơn thuộc đúng một quán; phí giao cố định do quán đặt; cùng món cùng ghi chú gộp số lượng (chỉ mục duy nhất `(order_id, dish_id, coalesce(note,''))`); tiền VND `BIGINT`.
**Ghi chú kỹ thuật:** `orders.merchant_id` lưu sẵn để kiểm quyền xác nhận đơn và gửi thông báo mà không gọi restaurant-service. COD ràng buộc `ck_orders_cod_no_prepay`: không bao giờ `PENDING_PAYMENT`, không có `payment_deadline`.

---

## UC15 – Thanh toán đơn hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng. Phụ: Cổng thanh toán VNPay |
| Mô tả | Thanh toán đơn theo phương thức đã chọn: COD (trả khi nhận) hoặc VNPay (trả trước) |
| Ưu tiên, service | Must; payment-service (nhận `OrderCreated`) |
| Tiền điều kiện | UC14 hoặc UC16 đã tạo đơn |
| Hậu điều kiện | COD: `payments.PENDING` ("chờ thu tiền"). VNPay thành công: `payments.PAID` và đơn sang `PENDING_CONFIRMATION` |
| Quan hệ | Được «include» bởi UC14 và UC16; nhận kết quả từ UC41 |

**Luồng chính:**
1. payment-service nhận `OrderCreated` (mã đơn, số tiền, phương thức thanh toán, hạn thanh toán), kiểm tra chưa xử lý (`processed_events`).
2. payment-service chọn cách xử lý theo phương thức (Strategy) và tạo **một** bản ghi `payments` cho đơn (`order_id` duy nhất, trạng thái `PENDING`).
3. **Đơn COD:** payment-service dừng ở `PENDING` ("chờ thu tiền") và use case kết thúc. Thanh toán hoàn tất (`PAID`) khi nhận `OrderCompleted`, tức quán xác nhận đã giao (UC26.3). Các bước sau chỉ áp dụng cho VNPay.
4. Frontend chuyển khách sang trang thanh toán và gọi payment-service lấy liên kết thanh toán của đơn.
5. payment-service, qua **Adapter VNPay**, tạo URL thanh toán: sinh `payment_transactions` mới (`txn_ref` duy nhất, `amount`, `expires_at`), số tiền gửi VNPay **nhân 100**, thời hạn thanh toán = hạn của đơn (X phút; đơn Flash Sale: H phút), ký **HMAC-SHA512** với khóa bí mật. Khi bật **Mock Payment** bằng cấu hình, Adapter giả lập VNPay ở bước này.
6. Frontend chuyển khách sang cổng VNPay. Khách chọn ngân hàng hoặc thẻ và xác nhận thanh toán.
7. VNPay xử lý giao dịch, gửi kết quả cho payment-service qua IPN (UC41) và chuyển trình duyệt khách về trang kết quả (Return URL).
8. Trang kết quả hỏi payment-service trạng thái thanh toán của đơn và hiển thị cho khách. **Trạng thái chính thức chỉ do IPN quyết định, không lấy từ Return URL.**
9. Khi thanh toán thành công, đơn chuyển sang "Chờ quán xác nhận" và khách nhận thông báo (UC18).

**Luồng thay thế / ngoại lệ:**
- 4a. Frontend gọi lấy liên kết trước khi payment-service xử lý xong `OrderCreated` (Kafka chậm): payment-service chưa có `payments` thì trả "đang chuẩn bị", frontend thử lại ngắn hạn.
- 6a. Khách đóng cổng VNPay hoặc bỏ dở: đơn ở `PENDING_PAYMENT` tới hạn thì UC40 hủy (`PAYMENT_TIMEOUT`). Thanh toán lại/thử lại: ĐM-02.
- 6b. VNPay báo thất bại (khách hủy giao dịch, thẻ lỗi): UC41 → `PaymentFailed` → đơn hủy `PAYMENT_FAILED` (ĐM-02).
- E1. VNPay sandbox không phản hồi/URL không tạo được: báo lỗi; có thể bật Mock Payment khi demo.
- E2. Khách mở URL sau khi hết hạn (`vnp_ExpireDate`): VNPay từ chối; đơn bị UC40 hủy.

**Quy tắc nghiệp vụ:** VNPay trả trước → quán xác nhận hoặc từ chối (từ chối thì tự hoàn tiền); COD thu tiền khi giao; đơn Flash Sale chỉ VNPay. **Ghi chú kỹ thuật:** mỗi lần tạo URL là một `payment_transactions`; mỗi thanh toán tối đa một giao dịch `SUCCESS` (chỉ mục duy nhất có điều kiện).

---

## UC41 – Xử lý kết quả thanh toán (IPN)

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Cổng thanh toán VNPay |
| Mô tả | Nhận và xử lý kết quả giao dịch do VNPay gọi về (Instant Payment Notification) |
| Ưu tiên, service | Must; payment-service; api-gateway (đường công khai, không đòi JWT) |
| Tiền điều kiện | Có `payment_transactions` được tạo ở UC15 bước 5 |
| Hậu điều kiện | `payment_transactions` và `payments` được cập nhật đúng một lần; sự kiện `PaymentCompleted`/`PaymentFailed` được phát; VNPay nhận mã phản hồi |
| Quan hệ | «include» UC41.1 Kiểm tra chữ ký giao dịch; «extend» UC41.2 Bỏ qua thông báo trùng |

**Luồng chính:**
1. Sau khi khách thanh toán, VNPay gửi IPN tới đường dẫn công khai của payment-service qua API Gateway. IPN gồm mã giao dịch (`vnp_TxnRef`), số tiền, mã phản hồi và chữ ký (`vnp_SecureHash`). payment-service **ghi `vnpay_ipn_logs`** cho mọi lần gọi (kể cả giả/sai).
2. «include» UC41.1 Kiểm tra chữ ký giao dịch: payment-service tính lại HMAC-SHA512 từ các tham số bằng khóa bí mật và so với chữ ký nhận được.
3. payment-service tìm `payment_transactions` theo `txn_ref` và đối chiếu số tiền (số VNPay gửi chia 100).
4. payment-service kiểm tra giao dịch này đã được xử lý chưa (Idempotent Consumer). «extend» UC41.2 Bỏ qua thông báo trùng: nếu đã xử lý, không cập nhật gì thêm và trả VNPay mã "đơn đã được xác nhận" (`02`); nhật ký `DUPLICATE`.
5. Theo mã phản hồi, payment-service cập nhật trong **một giao dịch database**: thành công (`00`) thì `payment_transactions.SUCCESS` (lưu `vnp_transaction_no`, `bank_code`, `vnp_pay_date`, các mã phản hồi, `completed_at`) và `payments.PAID`; thất bại thì `payment_transactions.FAILED` và `payments.FAILED`.
6. payment-service ghi outbox và phát `PaymentCompleted` hoặc `PaymentFailed` lên `payment-events`.
7. payment-service trả VNPay `RspCode` `00` để VNPay ngừng gửi lại IPN (nhật ký `PROCESSED`).
8. order-service nhận sự kiện: `PaymentCompleted` thì chuyển đơn từ `PENDING_PAYMENT` sang `PENDING_CONFIRMATION`, đặt `payment_status = PAID` và `confirm_deadline` (ĐM-06); `PaymentFailed` thì hủy đơn lý do `PAYMENT_FAILED` và phát `OrderCancelled`.
9. notification-service nhận sự kiện, báo kết quả cho khách; khi thành công, báo quán có đơn mới cần xác nhận.

**Luồng thay thế / ngoại lệ:**
- 2a. Chữ ký sai: ghi nhật ký `INVALID_SIGNATURE`, trả `RspCode 97`, **không** cập nhật gì.
- 3a. Không tìm thấy giao dịch: `NOT_FOUND`, trả `01`.
- 3b. Số tiền lệch: `INVALID_AMOUNT`, trả `04`, không cập nhật.
- 5a. **IPN thành công đến sau khi đơn đã bị hủy** (khách hủy, quá hạn thanh toán…; `payments` đang `CANCELLED` hoặc đơn không còn `PENDING_PAYMENT`): payment-service ghi nhận giao dịch `SUCCESS`, rồi **hoàn tiền toàn bộ ngay** (lệnh `refunds` + gọi API hoàn tiền VNPay qua Adapter) và phát `PaymentRefunded`; order-service không đổi trạng thái đơn đã hủy. Lý do hoàn tiền cho trường hợp `PAYMENT_TIMEOUT`: ĐM-05. Ngược lại nếu `OrderCancelled` tới payment-service **sau** khi `payments` đã `PAID`, việc hoàn tiền do xử lý `OrderCancelled` thực hiện; bên nào đến sau thì kích hoạt hoàn tiền, không hoàn hai lần (`uq_refunds_active`).
- E1. Lỗi xử lý nội bộ (DB lỗi): trả `RspCode 99` để VNPay gửi lại; nhật ký `ERROR`.

**Quy tắc nghiệp vụ:** mã IPN theo tài liệu VNPay sandbox: `00` thành công, `01` không tìm thấy đơn, `02` đã xác nhận, `04` số tiền không hợp lệ, `97` chữ ký sai, `99` lỗi khác (kiểm tra lại với tài liệu VNPay hiện hành khi code). **Ghi chú kỹ thuật:** `vnpay_ipn_logs` không có khóa ngoại để IPN giả vẫn ghi được; Mock Payment gọi cùng đường xử lý này.

---

## UC17 – Hủy đơn hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Mô tả | Khách hủy đơn khi quán chưa xác nhận |
| Ưu tiên, service | Must; order-service, payment-service (flashsale-service với đơn Flash Sale) |
| Tiền điều kiện | Khách đã đăng nhập; đơn của chính khách ở `PENDING_PAYMENT` hoặc `PENDING_CONFIRMATION` |
| Hậu điều kiện | Đơn `CANCELLED` (`CUSTOMER_CANCELLED`); đã trả VNPay thì hoàn toàn bộ; đơn Flash Sale trả suất về kho |

**Luồng chính:**
1. Khách mở chi tiết một đơn đang "Chờ thanh toán" hoặc "Chờ quán xác nhận". Hệ thống hiển thị nút "Hủy đơn".
2. Khách bấm "Hủy đơn", chọn hoặc nhập lý do và xác nhận.
3. order-service kiểm tra đơn thuộc về khách (`customer_id` = `X-User-Id`).
4. order-service chuyển đơn sang `CANCELLED` (`cancel_reason = CUSTOMER_CANCELLED`, `cancel_note` = lý do, `cancelled_at`) bằng **cập nhật có điều kiện**: chỉ thành công khi đơn vẫn ở hai trạng thái trên (quán chưa xác nhận). Nếu quán vừa xác nhận trước đó, hệ thống báo khách không thể hủy.
5. order-service ghi outbox và phát `OrderCancelled` lên `order-events`.
6. payment-service nhận sự kiện. Đơn đã trả VNPay thì gọi API hoàn tiền VNPay qua Adapter với **toàn bộ số tiền**, ghi `refunds` (`CUSTOMER_CANCELLED`) và `payments.REFUNDED`, phát `PaymentRefunded`. Đơn COD hoặc VNPay chưa thanh toán thì `payments` chuyển `CANCELLED` (đóng bản ghi).
7. Nếu là đơn Flash Sale, flashsale-service nhận `OrderCancelled`, chuyển lượt giữ sang `RELEASED` và trả đúng `quantity` suất về kho; khách được mua lại nếu phiên còn mở [ĐC-12, ĐM-14].
8. notification-service báo khách đơn đã hủy (kèm thông tin hoàn tiền nếu có) và báo quán đơn bị hủy.

**Luồng ngoại lệ:** 4a. Đơn đã `CONFIRMED` trở đi: không cho hủy. E1. VNPay hoàn tiền lỗi: `refunds` ở `PENDING`, thử lại theo lịch (`retry_count`); quá số lần thì `FAILED` để Admin xử lý tay; đơn vẫn đã hủy. E2. Khách hủy đúng lúc IPN thành công tới: xem UC41 5a.
**Quy tắc:** khách chỉ hủy khi quán chưa xác nhận; đã trả VNPay thì hoàn toàn bộ (không hoàn một phần).

---

## UC25 – Xác nhận, từ chối đơn hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Mô tả | Quán nhận đơn hoặc từ chối đơn đang chờ xác nhận |
| Ưu tiên, service | Must; order-service; payment-service (hoàn tiền); flashsale-service (hoàn suất) |
| Tiền điều kiện | Merchant đã đăng nhập; đơn thuộc quán của mình (`orders.merchant_id` = `X-User-Id`) ở `PENDING_CONFIRMATION` |
| Hậu điều kiện | Xác nhận: `CONFIRMED`. Từ chối: `CANCELLED` (`RESTAURANT_REJECTED`), hoàn tiền nếu đã trả VNPay, hoàn suất nếu Flash Sale |
| Quan hệ | «include» UC25.1 Xem chi tiết đơn hàng |

**Luồng chính:**
1. Merchant nhận thông báo có đơn mới (UC11) và mở danh sách "Đơn chờ quán xác nhận".
2. order-service trả các đơn `PENDING_CONFIRMATION` của quán, kèm thời gian còn lại trước hạn Y phút (`confirm_deadline`).
3. «include» UC25.1 Xem chi tiết đơn hàng: món, số lượng, **ghi chú từng món**, địa chỉ giao, phương thức thanh toán, tổng tiền.
4. Merchant bấm "Xác nhận".
   - **Nếu từ chối:** Merchant nhập lý do. order-service hủy đơn (`CANCELLED`, `RESTAURANT_REJECTED`, `cancel_note` = lý do) và phát `OrderCancelled`. payment-service hoàn tiền nếu đơn đã trả VNPay rồi phát `PaymentRefunded`; flashsale-service hoàn suất nếu là đơn Flash Sale.
5. order-service chuyển đơn sang `CONFIRMED` bằng **cập nhật có điều kiện**: chỉ thành công khi đơn vẫn `PENDING_CONFIRMATION`. Nếu khách vừa hủy hoặc đơn vừa quá hạn, hệ thống báo Merchant đơn không còn hiệu lực.
6. order-service phát `OrderConfirmed` lên `order-events`.
7. notification-service báo khách quán đã nhận đơn. Đơn chuyển sang danh sách đang xử lý để Merchant tiếp tục UC26.

**Ngoại lệ:** quá hạn Y mà quán không xử lý: UC40 hủy (`CONFIRMATION_TIMEOUT`). Merchant xử lý đơn của quán khác: từ chối (403).
**Ghi chú:** khóa lạc quan `version` ngăn Scheduler hủy đúng lúc quán đang xác nhận (một trong hai thắng).

---

## UC26 – Cập nhật trạng thái đơn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Mô tả | Quán tự giao nên tự cập nhật: đang chuẩn bị → đang giao → đã giao |
| Ưu tiên, service | Must; order-service |
| Tiền điều kiện | Merchant đã đăng nhập; đơn của quán ở `CONFIRMED`/`PREPARING`/`DELIVERING` |
| Hậu điều kiện | Đơn sang trạng thái kế tiếp; hoàn tất thì ghi `completed_at` |
| Quan hệ | «extend» UC26.1 Chuyển sang đang chuẩn bị; UC26.2 Chuyển sang đang giao; UC26.3 Xác nhận đã giao |

**Luồng chính:**
1. Merchant mở danh sách đơn đang xử lý (đã xác nhận, đang chuẩn bị, đang giao).
2. «extend» UC26.1: chọn đơn `CONFIRMED`, bấm "Bắt đầu chuẩn bị".
3. order-service kiểm tra bước chuyển hợp lệ theo **state machine** (chỉ đi tới, không bỏ bước, không lùi trạng thái) và cập nhật `PREPARING` (ghi thời điểm bắt đầu chuẩn bị). Không có sự kiện riêng cho bước này (ĐM-03).
4. «extend» UC26.2: món xong, Merchant tự đi giao và bấm "Bắt đầu giao". order-service cập nhật `DELIVERING` (ghi `delivering_at`) và phát `OrderDelivering`.
5. notification-service nhận sự kiện và đẩy cập nhật cho khách qua WebSocket (UC18).
6. «extend» UC26.3: giao tới nơi (đơn COD thì thu tiền), Merchant bấm "Đã giao". order-service cập nhật `COMPLETED`, ghi `completed_at` và phát `OrderCompleted`.
7. Các service nhận `OrderCompleted` (ĐC-13):
   - payment-service ghi nhận đơn COD đã thu tiền (`payments.PAID`); đơn VNPay đã trả từ trước nên giữ nguyên. Việc đồng bộ `orders.payment_status` của đơn COD: ĐM-12.
   - restaurant-service tạo `completed_orders` (+ `completed_order_items`): đơn được phép đánh giá (UC20).
   - flashsale-service chuyển lượt giữ của đơn Flash Sale sang `COMPLETED`.
   - notification-service báo khách đơn đã hoàn tất.
8. Đơn rời danh sách đang xử lý và chuyển vào lịch sử đơn.

**Ngoại lệ:** bước chuyển không hợp lệ (bỏ bước, lùi, đơn đã hủy): từ chối, báo trạng thái hiện tại. Hai thao tác đồng thời: cập nhật có điều kiện/`version`, thao tác sau bị từ chối. Đơn không còn hủy được sau khi quán đã xác nhận (UC17).
**Quy tắc:** không có tác nhân Tài xế; COD thu tiền khi giao; COD bùng hàng: ĐM-01.

---

## UC18 – Theo dõi trạng thái đơn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Ưu tiên, service | Must; order-service (trạng thái hiện tại), notification-service (real-time) |
| Tiền điều kiện | Khách đã đăng nhập; đơn của chính khách |

**Luồng chính:**
1. Khách mở chi tiết một đơn đang xử lý. Frontend lấy trạng thái hiện tại và dòng thời gian (`order_status_history`) từ order-service.
2. Frontend dùng kết nối WebSocket (STOMP) đã mở một lần cho cả ứng dụng, qua API Gateway tới notification-service, kênh riêng của khách `/user/{id}/queue/notifications`.
3. Khi có sự kiện về đơn (`OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, `OrderCancelled`, `PaymentCompleted`, `PaymentRefunded`), notification-service lưu `notifications` và đẩy vào kênh của khách đó.
4. Frontend **làm mới truy vấn** của đơn đó và cập nhật thanh tiến trình trạng thái mà không cần tải lại trang.
5. Khi đơn "Hoàn tất" hoặc "Đã hủy", hệ thống hiển thị trạng thái cuối (kèm lý do hủy bằng nhãn tiếng Việt) và ngừng theo dõi.

**Ngoại lệ / ghi chú:** mất kết nối WebSocket: tự nối lại và làm mới trạng thái. Bước "Đang chuẩn bị" chưa có sự kiện đẩy nên thanh tiến trình chỉ cập nhật bước này ở lần làm mới kế tiếp (ĐM-03). Một số sự kiện (`OrderCreated`) cũng sinh thông báo để khách thấy trong UC11.

---

## UC19 – Xem lịch sử đơn hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Ưu tiên, service | Must; order-service |
| Quan hệ | «extend» UC19.1 Xem chi tiết đơn hàng |

**Luồng chính:** (1) Khách mở "Đơn của tôi". (2) order-service trả đơn của chính khách (theo `X-User-Id`), mới nhất trước, phân trang, lọc theo trạng thái (chỉ mục `idx_orders_customer_created`). (3) UC19.1: chọn một đơn, xem món, ghi chú, snapshot địa chỉ, phương thức và trạng thái thanh toán, tổng tiền (gồm phí giao), dòng thời gian trạng thái, lý do hủy. (4) Từ trang chi tiết: nút "Hủy đơn" (UC17) khi còn hủy được; "Đánh giá" (UC20) khi `COMPLETED` và chưa đánh giá; "Thanh toán lại" cho đơn VNPay chưa trả là điểm còn mở (ĐM-02).

## UC21 – Áp dụng mã giảm giá

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Ưu tiên, service | Could; order-service |

**Luồng chính (khi làm):** (1) Ở bước 3 của UC14 khách nhập mã. (2) order-service kiểm tra mã trong `vouchers` (còn hiệu lực, đúng điều kiện quán nếu có giới hạn), khách chưa dùng mã này cho đơn nào chưa hủy (`uq_orders_voucher_customer`). (3) Tính `discount_amount` (không vượt `subtotal`), hiển thị tổng mới. (4) Khi tạo đơn lưu `voucher_id` và `voucher_code` (cả hai cùng NULL hoặc cùng có). Mã không hợp lệ: báo lỗi, đơn vẫn đặt được không có mã. Chỉ có dữ liệu mã nạp sẵn; không có giao diện quản lý mã.

---

## UC28 – Xem báo cáo kinh doanh

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Ưu tiên, service | Should; order-service |
| Quan hệ | «extend» UC28.1 Lọc theo khoảng thời gian |

**Luồng chính:** (1) Merchant mở "Báo cáo". (2) order-service tính số đơn và doanh thu của **chính quán** theo khoảng thời gian (mặc định gần đây) chỉ từ đơn `COMPLETED`, theo `completed_at` (chỉ mục covering `idx_orders_revenue`, quét chỉ mục). (3) UC28.1: đổi khoảng thời gian. (4) Hiển thị tổng doanh thu, số đơn hoàn tất, có thể thêm số đơn bị hủy theo lý do.

## UC37 – Giám sát đơn hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Ưu tiên, service | Should; order-service |
| Quan hệ | «extend» UC37.1 Lọc đơn theo trạng thái; UC37.2 Xem chi tiết đơn hàng |

**Luồng chính:** (1) Admin mở "Đơn hàng". (2) order-service trả đơn toàn hệ thống, mới nhất trước, phân trang (chỉ mục `idx_orders_status_created`). (3) UC37.1: lọc theo trạng thái (và, nếu cần, theo khoảng thời gian). (4) UC37.2: xem chi tiết đơn **chỉ đọc** gồm món, khách, quán, thanh toán, lịch sử trạng thái. Admin không đổi trạng thái đơn ở use case này.

## UC38 – Xem dashboard thống kê

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Ưu tiên, service | Should; order-service, flashsale-service |
| Quan hệ | «extend» UC38.1 Lọc theo khoảng thời gian |

**Luồng chính:** (1) Admin mở dashboard. (2) Hệ thống lấy số đơn và doanh thu (order-service, đơn `COMPLETED`) và kết quả Flash Sale (flashsale-service: số suất bán, tỷ lệ bán hết, kết quả đối soát `difference`) theo khoảng thời gian rồi hiển thị. (3) UC38.1: đổi khoảng thời gian. **Ghi chú:** không có `analytics_db`; dùng truy vấn trên database từng service kết hợp **API Composition** (service/lớp nào gộp kết quả chốt khi viết plan).
