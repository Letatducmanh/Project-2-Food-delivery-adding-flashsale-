# Research: 011-vnpay-hoan-tien-qua-han

Ngày: 2026-12-09. Đánh số tiếp từ 010 (D144 là mục cuối của `specs/010-kafka-thanh-toan-nen/research.md`). Mỗi mục ghi **Quyết định**, **Lý do**, **Phương án đã loại**. Điều kiện P1–P8 của spec và chín yêu cầu bắt buộc của bước plan được trả lời ở D145–D160 (bảng đối chiếu ở cuối tệp).

## D145. Tài liệu VNPay hiện hành (điều kiện P1, yêu cầu bắt buộc 1)

**Nguồn đã tra (ngày 2026-12-09, qua công cụ đọc trang web; trang không có số phiên bản hay ngày ban hành, chân trang ghi "VNPAYMENT © 2022", API hiện hành ghi **`vnp_Version = 2.1.0`**):**

| Trang | Kết quả | Dùng cho |
|---|---|---|
| `https://sandbox.vnpaytest.vn/apis/docs/thanh-toan-pay/pay.html` | 200; nội dung đọc nguyên văn tới khoảng 40 000/66 761 ký tự, phần sau chỉ có bản tóm tắt | tạo URL, ký, IPN, Return URL |
| `https://sandbox.vnpaytest.vn/apis/docs/truy-van-hoan-tien/querydr&refund.html` | 200, đọc đủ | API truy vấn giao dịch (`querydr`) và hoàn tiền (`refund`) |
| `https://sandbox.vnpaytest.vn/apis/docs/chuyen-doi-thuat-toan/changeTypeHash.html` | 200; đọc nguyên văn tới khoảng 40 000/68 370 ký tự | thuật toán ký của phiên bản 2.1.0 |
| `https://sandbox.vnpaytest.vn/apis/docs/bang-ma-loi/` | 200, đọc đủ | bảng mã phản hồi |
| `https://sandbox.vnpaytest.vn/apis/docs/hoan-tien/refund.html` | 404 | (không có; trang hoàn tiền nằm chung với `querydr`) |
| `https://sandbox.vnpaytest.vn/apis/docs/` | 403 | (không đọc được trang mục lục) |

Công cụ đọc trang giới hạn việc trích nguyên văn, nên tên tham số, kiểu, độ dài, thứ tự trường ký và mã phản hồi dưới đây chép đúng như trang; phần mô tả là diễn giải. **Sinh viên nên đối chiếu các mục U1–U9 bên dưới với trình duyệt trước khi gọi VNPay sandbox thật.**

**Tạo URL thanh toán** (`GET https://sandbox.vnpayment.vn/paymentv2/vpcpay.html`, trang ghi đúng tên miền `sandbox.vnpayment.vn`, xem U7):

| Tham số | Kiểu[độ dài] | Bắt buộc | Ghi chú của trang |
|---|---|---|---|
| `vnp_Version` | Alphanumeric[1,8] | có | `2.1.0` |
| `vnp_Command` | Alpha[1,16] | có | `pay` |
| `vnp_TmnCode` | Alphanumeric[8] | có | mã website (đối tác) |
| `vnp_Amount` | Numeric[1,12] | có | không có dấu phân cách; **nhân 100** (10 000 đồng gửi `1000000`) |
| `vnp_BankCode` | Alphanumeric[3,20] | không | bỏ trống thì khách chọn ngân hàng ở cổng |
| `vnp_CreateDate` | Numeric[14] | có | `yyyyMMddHHmmss`, múi giờ GMT+7 |
| `vnp_CurrCode` | Alpha[3] | có | chỉ `VND` |
| `vnp_IpAddr` | Alphanumeric[7,45] | có | địa chỉ IP khách |
| `vnp_Locale` | Alpha[2,5] | có | `vn` hoặc `en` |
| `vnp_OrderInfo` | Alphanumeric[1,255] | có | tiếng Việt không dấu, không ký tự đặc biệt |
| `vnp_OrderType` | Alpha[1,100] | có | mã loại hàng theo danh sách của VNPay (ví dụ trong trang: `other`, xem U8) |
| `vnp_ReturnUrl` | Alphanumeric[10,255] | có | địa chỉ trình duyệt quay về |
| `vnp_ExpireDate` | Numeric[14] | có (theo bảng) | `yyyyMMddHHmmss`, GMT+7 |
| `vnp_TxnRef` | Alphanumeric[1,100] | có | mã tham chiếu của merchant, **không lặp trong ngày** |
| `vnp_SecureHash` | Alphanumeric[32,256] | có | chữ ký |

**Ký URL:** các tham số sắp tăng dần theo tên; bỏ tham số rỗng; ghép `tên=giá trị` bằng `&`; mẫu PHP (`urlencode`) và Java (`URLEncoder`, US-ASCII) mã hóa **cả tên lẫn giá trị** trước khi ký và trong chuỗi truy vấn (mẫu Node.js không mã hóa khi ký: các mẫu không thống nhất); thuật toán trong mọi mẫu là **HMAC-SHA512**, khóa là `vnp_HashSecret`, kết quả hex; bảng tham số ghi cũng hỗ trợ SHA256 tùy cấu hình merchant và phiên bản; `vnp_SecureHash` nối vào cuối chuỗi truy vấn và **không** nằm trong chuỗi ký.

**IPN** (`GET` từ máy chủ VNPay tới địa chỉ IPN của merchant, phải có SSL khi chạy thật): tham số `vnp_TmnCode`, `vnp_Amount` (**đã nhân 100**), `vnp_BankCode`, `vnp_BankTranNo` (không bắt buộc), `vnp_CardType` (không bắt buộc), `vnp_PayDate` (**không bắt buộc**, `yyyyMMddHHmmss`), `vnp_OrderInfo`, `vnp_TransactionNo` (Numeric[1,15]), `vnp_ResponseCode` (2 chữ số), `vnp_TransactionStatus` (2 chữ số), `vnp_TxnRef`, `vnp_SecureHash`. Kiểm chữ ký: lấy các tham số `vnp_` của yêu cầu, bỏ `vnp_SecureHash` (và `vnp_SecureHashType` nếu có), sắp xếp, mã hóa, HMAC-SHA512, so với `vnp_SecureHash`; trang yêu cầu kiểm chữ ký **trước mọi xử lý khác**. Phản hồi của merchant là JSON `{"RspCode": "...", "Message": "..."}`; mẫu PHP dùng: `00` "Confirm Success", `01` "Order not found", `02` "Order already confirmed", `04` "invalid amount", `97` "Invalid signature", `99` "Unknow error". Cơ chế gọi lại (trang ghi): `RspCode` `00` hoặc `02` thì VNPay dừng; `01`, `04`, `97`, `99` hoặc hết thời gian chờ thì VNPay gọi lại, **tối đa 10 lần, cách nhau 5 phút**. Mẫu PHP kiểm trạng thái đơn trước khi cập nhật để không xử lý một giao dịch hai lần.

**Mã `vnp_ResponseCode` qua IPN và Return URL** (trang `bang-ma-loi`): `00` thành công; `07` tiền đã trừ nhưng giao dịch bị nghi ngờ; `09` chưa đăng ký InternetBanking; `10` nhập sai thông tin quá 3 lần; `11` hết hạn chờ thanh toán; `12` thẻ/tài khoản bị khóa; `13` sai mật khẩu xác thực (OTP); `24` khách hủy giao dịch; `51` không đủ số dư; `65` vượt hạn mức trong ngày; `75` ngân hàng bảo trì; `79` sai mật khẩu thanh toán quá số lần; `99` lỗi khác. `vnp_TransactionStatus`: `00` thanh toán thành công; `01` chưa hoàn tất; `02` lỗi; `04` đảo (khách bị trừ tiền nhưng giao dịch không thành công ở VNPay); `05` đang xử lý (hoàn tiền); `06` đã gửi yêu cầu hoàn sang ngân hàng; `07` nghi gian lận; `09` hoàn tiền bị từ chối.

**Truy vấn giao dịch (`vnp_Command=querydr`) và hoàn tiền (`vnp_Command=refund`):** cùng địa chỉ `POST https://sandbox.vnpayment.vn/merchant_webapi/api/transaction`, `Content-Type: application/json`.

- `querydr` yêu cầu: `vnp_RequestId` (Alphanumeric[1,32], không lặp trong ngày), `vnp_Version`, `vnp_Command`, `vnp_TmnCode`, `vnp_TxnRef`, `vnp_OrderInfo`, `vnp_TransactionNo` (không bắt buộc), `vnp_TransactionDate` (Numeric[14], GMT+7; với giao dịch thanh toán bằng `vnp_CreateDate` của yêu cầu `pay`), `vnp_CreateDate` (lúc gọi), `vnp_IpAddr` (IP máy chủ gọi API), `vnp_SecureHash`. Chuỗi ký (nối bằng `|`): `vnp_RequestId|vnp_Version|vnp_Command|vnp_TmnCode|vnp_TxnRef|vnp_TransactionDate|vnp_CreateDate|vnp_IpAddr|vnp_OrderInfo`. Phản hồi: `vnp_ResponseId`, `vnp_Command`, `vnp_TmnCode`, `vnp_TxnRef`, `vnp_Amount`, `vnp_OrderInfo`, `vnp_ResponseCode` (`00` là **lời gọi API** thành công, không phải thanh toán thành công), `vnp_Message`, `vnp_BankCode`, `vnp_PayDate`, `vnp_TransactionNo`, `vnp_TransactionType` (`01` thanh toán, `02` hoàn toàn bộ, `03` hoàn một phần), `vnp_TransactionStatus`, `vnp_PromotionCode`, `vnp_PromotionAmount`, `vnp_SecureHash`; chuỗi ký phản hồi: `vnp_ResponseId|vnp_Command|vnp_ResponseCode|vnp_Message|vnp_TmnCode|vnp_TxnRef|vnp_Amount|vnp_BankCode|vnp_PayDate|vnp_TransactionNo|vnp_TransactionType|vnp_TransactionStatus|vnp_OrderInfo|vnp_PromotionCode|vnp_PromotionAmount` (trang thiếu dấu `|` giữa `vnp_Amount` và `vnp_BankCode`, hiểu là có). Mã: `00`, `02` (sai mã kết nối), `03` (sai định dạng), `91` (không thấy giao dịch), `94` (trùng yêu cầu trong thời hạn của API), `97` (chữ ký sai), `99`.
- `refund` yêu cầu: `vnp_RequestId`, `vnp_Version`, `vnp_Command`, `vnp_TmnCode`, `vnp_TransactionType` (`02` hoàn toàn bộ, `03` một phần), `vnp_TxnRef`, `vnp_Amount` (Numeric[1,12], không vượt số tiền giao dịch gốc), `vnp_OrderInfo`, `vnp_TransactionNo` (không bắt buộc), `vnp_TransactionDate` (GMT+7, bằng `vnp_CreateDate` của yêu cầu `pay`), `vnp_CreateBy` (Alphanumeric[1,245]), `vnp_CreateDate`, `vnp_IpAddr`, `vnp_SecureHash`. Chuỗi ký: `vnp_RequestId|vnp_Version|vnp_Command|vnp_TmnCode|vnp_TransactionType|vnp_TxnRef|vnp_Amount|vnp_TransactionNo|vnp_TransactionDate|vnp_CreateBy|vnp_CreateDate|vnp_IpAddr|vnp_OrderInfo`. Phản hồi gồm các trường như `querydr` rút gọn (không có hai trường khuyến mãi); chuỗi ký phản hồi: `vnp_ResponseId|vnp_Command|vnp_ResponseCode|vnp_Message|vnp_TmnCode|vnp_TxnRef|vnp_Amount|vnp_BankCode|vnp_PayDate|vnp_TransactionNo|vnp_TransactionType|vnp_TransactionStatus|vnp_OrderInfo`. Mã (trang `querydr&refund`): `00` thành công, `02`, `03`, `91`, `94` (đã gửi yêu cầu hoàn cho giao dịch này, VNPay đang xử lý), `95` (giao dịch gốc thất bại ở VNPay), `97`, `99`.

**Các mục chưa xác nhận hoặc tài liệu mâu thuẫn (không đoán; mỗi mục có cách xử lý):**

| Mã | Điều chưa rõ | Cách xử lý trong plan | Ảnh hưởng |
|---|---|---|---|
| U1 | Phần hoàn tiền **không nêu** `vnp_Amount` có nhân 100 hay không (phần tạo URL nêu rõ nhân 100) | `VnpayGateway` gói việc đổi đơn vị ở một hàm duy nhất, mặc định nhân 100 theo quy ước chung của trang; **sinh viên xác nhận bằng tài liệu hoặc một lần hoàn thử trên sandbox trước khi coi cài đặt hoàn tiền thật là xong** | chỉ hoàn tiền thật |
| U2 | Chuỗi ký của `querydr` và `refund` dùng tên hàm `hashWithSecureType`, trang **không nêu thuật toán**; trang đổi thuật toán nói phiên bản 2.1.0 dùng **HMAC-SHA512** và các mẫu dùng `vnp_HashSecret`; không nói chuỗi nối `|` có mã hóa URL hay không | HMAC-SHA512, cùng khóa, chuỗi nối `|` **không** mã hóa URL (đúng như trang viết); ghi rõ là suy ra | chỉ `refund` và `querydr` thật |
| U3 | Hai trang có **hai bảng mã khác nhau cho `refund`**: `bang-ma-loi` (`02` tổng hoàn lớn hơn gốc, `04` không được hoàn toàn bộ sau hoàn một phần, `13` chỉ được hoàn một phần, `93` số tiền không hợp lệ, `98` hết thời gian) so với trang `querydr&refund` (`00`, `02`, `03`, `91`, `94`, `95`, `97`, `99`) | không phân biệt nghĩa từng mã: **`00` là thành công, mọi mã khác là một lần thất bại** (D153); mã nhận được ghi vào `refunds.vnp_response_code` | không đổi hành vi |
| U4 | Có hoàn tiền trong sandbox hay không, và cửa sổ 5 phút của mã `94` (chỉ trang `bang-ma-loi` nêu) | không giả định; hoàn tiền thật là kiểm tay một lần, Mock là đường kiểm tự động | chỉ kiểm tay |
| U5 | `vnp_RequestId` "không lặp trong ngày" **trái** với yêu cầu của spec (thử lại hoàn tiền dùng lại đúng mã yêu cầu đã lưu, `refunds.vnp_request_id` duy nhất) | giữ theo spec: dùng lại mã đã lưu ở mọi lần thử; nếu VNPay từ chối mã lặp thì lần thử đó là một thất bại bình thường; **sinh viên xác nhận ở lần hoàn thử đầu tiên** | chỉ hoàn tiền thật |
| U6 | Điều kiện thành công của IPN: mẫu PHP trong trang dùng `vnp_ResponseCode == '00' \|\| vnp_TransactionStatus == '00'` (OR), spec FR-133 viết "cả hai" | **thành công khi và chỉ khi cả hai đều `00`** (D150); mọi tổ hợp khác là thất bại. Lệch với mẫu PHP, nghiêng về phía an toàn (không coi là đã trả khi một mã báo lỗi) | đã chọn, cần sinh viên biết (plan.md mục "Lệch so với spec") |
| U7 | Spec ghi địa chỉ thanh toán test là `https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html`; **trang tài liệu ghi `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html`** và API `https://sandbox.vnpayment.vn/merchant_webapi/api/transaction` (cổng đăng ký `https://pay.vnpaytest.vn/dev-registration`, VNPay gửi thông tin kết nối qua email) | cả hai địa chỉ là **cấu hình** (`VNPAY_URL`, `VNPAY_API_URL`), mặc định theo trang tài liệu; địa chỉ đúng của tài khoản do email đăng ký quyết định | không đổi mã |
| U8 | Danh sách giá trị `vnp_OrderType` nằm ở trang riêng chưa đọc | cấu hình `app.payment.vnpay.order-type`, mặc định `other` (giá trị trong mẫu của trang) | chỉ cổng thật |
| U9 | Khi `vnp_TransactionNo` bỏ trống ở `refund` thì chuỗi ký ghi gì | luôn gửi `vnp_TransactionNo` (có sau giao dịch `SUCCESS`, cột `payment_transactions.vnp_transaction_no`), nên không xảy ra | không |

**Quyết định:** các bảng trên là cơ sở của D146–D153. U1, U2, U5 chặn việc coi `VnpayGateway.refund` và `queryTransaction` là xong; mọi phần còn lại (tạo URL, IPN, ký, Mock, hoàn tiền qua Mock) không phụ thuộc.

**Lý do:** yêu cầu "không đoán tham số, mã phản hồi hay tên trường". Mọi chỗ trang không nói hoặc tự mâu thuẫn đều được ghi ở trên, có hướng xử lý an toàn và không chặn phần còn lại.

**Phương án đã loại:** dựng từ trí nhớ hoặc từ thư viện bên thứ ba (vnpay.js.org, Viblo, packagist): không phải tài liệu chính thức; dừng cả bước plan để chờ sinh viên dán tài liệu: không cần vì phần lớn đã đọc được và chỗ thiếu chỉ ảnh hưởng một cài đặt có thể kiểm tay sau.

## D146. Cấu hình và bí mật (FR-110–FR-112, yêu cầu bắt buộc 2)

**Quyết định:** giữ nguyên ba tên đề xuất và thêm bốn biến không bí mật. Mọi giá trị dưới `app.payment.*` trong `application.yml` của payment-service:

| Biến môi trường | Thuộc tính | Bí mật | Mặc định trong tệp |
|---|---|---|---|
| `PAYMENT_PROVIDER` | `app.payment.provider` | không | `mock` (`mock` hoặc `vnpay`) |
| `VNPAY_TMN_CODE` | `app.payment.vnpay.tmn-code` | có (mã đối tác: FR-111) | **không có giá trị** (`${VNPAY_TMN_CODE:}`) |
| `VNPAY_HASH_SECRET` | `app.payment.vnpay.hash-secret` | có | **không có giá trị** |
| `VNPAY_URL` | `app.payment.vnpay.pay-url` | không | `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html` (D145 U7) |
| `VNPAY_API_URL` | `app.payment.vnpay.api-url` | không | `https://sandbox.vnpayment.vn/merchant_webapi/api/transaction` |
| `VNPAY_RETURN_URL` | `app.payment.vnpay.return-url` | không | `http://localhost:5173/thanh-toan/ket-qua` (trang đã có trong `docs/frontend-quy-luat-giao-dien.md`, do 012 làm) |
| `VNPAY_SERVER_IP` | `app.payment.vnpay.server-ip` | không | `127.0.0.1` (`vnp_IpAddr` của API hoàn tiền và truy vấn: IP máy chủ gọi) |

Tên `VNPAY_*` giữ vì ngắn, khớp tên tham số của VNPay (`vnp_TmnCode`, `vnp_HashSecret`) và đã được spec đề xuất. Các thuộc tính khác (thời hạn, ngưỡng, nhịp) có giá trị mặc định trong tệp và đổi được bằng biến môi trường, liệt kê ở bảng cuối D153, D157. Mọi thời gian dùng `Duration` (`app.payment.*`, `app.order.*`).

- **Khi thiếu bí mật:** `provider=vnpay` mà thiếu `tmn-code` hoặc `hash-secret` thì **service không khởi động** (kiểm trong `PaymentProperties`). `provider=mock` mà thiếu `hash-secret` thì service **vẫn khởi động** (để 010, 009 và đường COD không bị chặn) nhưng ghi `WARN` và từ chối theo từng yêu cầu: lấy liên kết trả `503 PAYMENT_NOT_CONFIGURED`, IPN trả `97`. Mock dùng **cùng** `hash-secret` (FR-110, FR-403: script ký IPN bằng đúng khóa này, lấy từ biến môi trường); mã đối tác của Mock là hằng `MOCK0001` trong lớp Mock (không phải mã VNPay thật).
- **Không có giá trị bí mật nào trong tệp được theo dõi:** `application.yml` chỉ có `${VNPAY_TMN_CODE:}` và `${VNPAY_HASH_SECRET:}`; `.env.example` thêm hai dòng **không giá trị** (chú thích); `docker-compose.yml` truyền `${VNPAY_HASH_SECRET:-}` và `${VNPAY_TMN_CODE:-}`. Tệp `.env` thật của sinh viên **không bị sửa**. Test lấy khóa sinh ngẫu nhiên trong lúc chạy (`UUID`) qua `@DynamicPropertySource`, không có hằng khóa nào trong mã test; kiểm thử vectơ chữ ký tính giá trị mong đợi bằng một bản cài đặt độc lập trong test với khóa ngẫu nhiên đó, và so chuỗi trước-khi-ký bằng chuỗi nguyên văn không chứa khóa (SC-010).
- **Không rò vào nhật ký:** (1) không bao giờ ghi địa chỉ thanh toán đã ký (chứa `vnp_TmnCode`, `vnp_SecureHash`): chỉ ghi `orderId` và `txnRef`; (2) `record` cấu hình có `toString()` che giá trị bí mật (như `NoSecretLeakTest` của identity); (3) `vnpay_ipn_logs.query_params` **che `vnp_TmnCode` thành `***`** vì IPN thật mang mã đối tác về (FR-111 "kể cả nhật ký IPN"); `vnp_SecureHash` nhận được giữ nguyên (chữ ký của thông điệp, không phải khóa); (4) Feign: `loggerLevel = NONE` và bộ thử lại `NEVER_RETRY` ghi rõ trong cấu hình; (5) `refunds.last_error` chỉ chứa mã phản hồi hoặc tên lớp lỗi và mã HTTP, không bao giờ thông điệp thô của thư viện (có thể chứa địa chỉ). Có test `NoSecretLeakTest` bật log `DEBUG` cho gói ứng dụng và Feign, chạy một vòng lấy liên kết, IPN và hoàn tiền, rồi tìm khóa ngẫu nhiên và mã đối tác trong log và trong mọi cột văn bản của `payment_db`.

**Phương án đã loại:** bắt buộc `VNPAY_*` khi khởi động ở mọi chế độ (chặn demo COD và 010); mặc định khóa "dev" trong tệp (vi phạm FR-111 và SC-010); dùng `.env` làm nguồn đặt tên giá trị (tệp của sinh viên, không đụng).

## D147. Adapter thanh toán và ba điểm nối (FR-110, FR-113, FR-138, FR-216; yêu cầu bắt buộc 3)

**Quyết định:** gói `vn.giaodoan.payment.gateway`:

```text
interface PaymentGateway {
    PaymentUrl createPaymentUrl(PaymentUrlRequest request);          // thuần: dựng và ký URL, không gọi mạng
    RefundOutcome refund(RefundCommand command);                    // gọi API hoàn tiền
    TransactionStatusResult queryTransaction(TransactionLookup lookup); // ĐIỂM NỐI (a)
}
```

- `MockPaymentGateway` (khi `provider=mock`, mặc định): `createPaymentUrl` dùng **cùng** `VnpaySigner` và cùng bộ dựng tham số như VNPay (khác duy nhất địa chỉ gốc: `app.payment.mock.pay-url`, mặc định `https://mock.vnpay.invalid/paymentv2/vpcpay.html`, tên miền `.invalid` không phân giải, vì 011 không có trang giả lập); `refund` trả theo `app.payment.mock.refund-mode` (`accept` mặc định hoặc `fail`) và có móc điều khiển trong test (số lần lỗi liên tiếp, đếm số lần gọi, danh sách `vnp_RequestId` đã nhận); `queryTransaction` trả trạng thái từ bộ nhớ của Mock (liên kết Mock đã tạo, test đánh dấu đã trả bằng `markPaid(txnRef)`), `NOT_FOUND` khi chưa từng tạo.
- `VnpayPaymentGateway` (khi `provider=vnpay`): `createPaymentUrl` theo D145, D148; `refund` và `queryTransaction` gọi `POST api-url` qua **OpenFeign** (`VnpayApiClient`, `@FeignClient(name = "vnpay-api", url = "${app.payment.vnpay.api-url}")`, HTTP client duy nhất theo Hiến chương II; không RestTemplate, không WebClient). Tài liệu **cho phép** truy vấn theo mã giao dịch (D145), nên `queryTransaction` được cài thật, không trả "chưa hỗ trợ"; sai chữ ký phản hồi thì trả lỗi, không trả kết quả. 011 **không có** job hay đường HTTP nào gọi nó (FR-113).
- `PaymentResultService` — **điểm nối (b)**: một phương thức `ApplyOutcome apply(PaymentResult result)` ở tầng service, `@Transactional`, là nơi **duy nhất** cập nhật `payment_transactions` và `payments` theo kết quả thanh toán (thành công, thất bại, đến muộn, thành công thứ hai). Đường IPN chỉ kiểm chữ ký, tìm giao dịch, đối chiếu số tiền rồi gọi nó (D150, D151). Đối soát sau này gọi lại chính phương thức đó với `PaymentResult` dựng từ `queryTransaction`.
- `RefundService` — **điểm nối (c)**: `RefundOutcomeSummary execute(long refundId)` (chạy ngay theo mã lệnh hoàn, không xét lịch) và `executeDue(long refundId, Instant now)` (xét lịch thử lại, dùng cho bộ quét); cả hai đi vào cùng một lõi, không dính `@Scheduled` hay `@KafkaListener` (D153). `RefundTrigger` (sau khi commit) và `RefundRetryScheduler` (bộ quét) chỉ là bên gọi.
- Chọn cài đặt: `@ConditionalOnProperty("app.payment.provider")` (`mock` là `matchIfMissing`).

**Lý do:** tách phần giao tiếp cổng ngoài thành một giao diện nhỏ để Mock và VNPay dùng chung luồng nghiệp vụ, ký và IPN; ba điểm nối có tên lớp và phương thức cố định để phần củng cố (mục 7.3) gọi lại mà không viết đường song song.

**Phương án đã loại:** hai luồng nghiệp vụ riêng cho Mock và VNPay (lệch hành vi); gọi VNPay bằng `HttpClient` của JDK (Hiến chương II chỉ cho OpenFeign); trả "chưa hỗ trợ" cho `queryTransaction` thật (tài liệu cho phép, nên không có lý do loại).

## D148. Ký và kiểm chữ ký (FR-121, FR-132)

**Quyết định:** một lớp thuần `VnpaySigner` (không biết Spring, không biết Mock hay VNPay), hai họ hàm:

1. **Họ chuỗi truy vấn (tạo URL và kiểm IPN):** nhận `Map<String,String>` các tham số `vnp_`; bỏ `vnp_SecureHash` và `vnp_SecureHashType`; bỏ giá trị `null` hoặc rỗng; sắp tăng dần theo tên (so sánh mã ký tự); mã hóa **tên và giá trị** bằng `URLEncoder.encode(x, US_ASCII)` (khoảng trắng thành `+`, theo mẫu Java và PHP của tài liệu); nối `tên=giá trị` bằng `&`; chữ ký = hex **chữ thường** của HMAC-SHA512 với khóa là `hash-secret` (UTF-8). URL = `pay-url?` + chuỗi truy vấn + `&vnp_SecureHash=` + chữ ký. Kiểm chữ ký so sánh không phân biệt hoa thường bằng `MessageDigest.isEqual` (thời gian không đổi). Tham số IPN đọc từ `request.getParameterMap()` (đã giải mã %), nên mã hóa lại khi kiểm cho cùng một chuỗi.
2. **Họ chuỗi nối `|` (API hoàn tiền và truy vấn):** nhận danh sách giá trị theo **đúng thứ tự trường** ở D145, thay `null` bằng chuỗi rỗng, nối bằng `|`, HMAC-SHA512 hex (U2).

**Thiếu `vnp_SecureHash`, rỗng hoặc sai độ dài hex** coi là chữ ký sai (`97`). Mọi hàm nhận khóa như tham số (không đọc cấu hình), nên test dùng khóa ngẫu nhiên.

**Kiểm thử:** vectơ ký theo tài liệu bằng bản cài đặt độc lập trong test (cùng thuật toán, viết riêng bằng `javax.crypto`), ca có khoảng trắng và dấu tiếng Việt trong giá trị, ca tham số rỗng, ca thứ tự đầu vào xáo trộn, ca đổi một ký tự thì chữ ký đổi, đột biến M1 (bỏ kiểm chữ ký), M2 (đổi `&` thành `&amp;` hoặc không mã hóa) ở D159.

**Phương án đã loại:** SHA256 hoặc MD5 (trang đánh dấu cũ và không an toàn); không mã hóa khi ký như mẫu Node.js (ba mẫu không thống nhất, chọn hai mẫu chính thức PHP và Java).

## D149. Lấy liên kết và API của khách (FR-120–FR-125; yêu cầu bắt buộc 7, phần IP khách)

**Quyết định API** (chi tiết ở `contracts/payment-api.md`): `POST /payments/orders/{orderId}/payment-link` (tạo giao dịch, trả liên kết) và `GET /payments/orders/{orderId}` (đọc trạng thái). Qua Gateway: `/api/payment-service/payments/orders/{orderId}/...`. Đường dẫn theo `orderId` (khóa của `payments.order_id`), không theo mã hiển thị.

**Luồng lấy liên kết** (`PaymentLinkService.createLink(customerId, orderId, clientIp)`): đọc `payments` theo `order_id`; **chưa có** → `200` với `paymentStatus = PREPARING` và `retryAfterSeconds` (cấu hình `app.payment.link.retry-after`, mặc định 2 giây), không ghi gì, không gọi service khác, y hệt cho mọi mã đơn chưa có bản ghi (FR-123); **có nhưng của khách khác** → `404 PAYMENT_NOT_FOUND`; phương thức COD → `409 PAYMENT_NOT_ONLINE`; `status ≠ PENDING` → `409 PAYMENT_NOT_PENDING` (kèm `details.currentStatus`); `now ≥ payment_deadline` → `409 PAYMENT_EXPIRED` (liên kết hết hạn đúng `payment_deadline`, **không** cộng ân hạn `G`, FR-303); còn lại: chèn `payment_transactions` (`PENDING`, `amount = payments.amount`, `client_ip`, `expires_at = payment_deadline`, `created_at` cắt về giây), rồi dựng URL qua Adapter. Mỗi lần gọi một giao dịch mới; giao dịch cũ giữ nguyên tới hết hạn.

- **`txn_ref`** (cột 50 ký tự, VNPay: chữ-số, 1–100, không lặp trong ngày): `orderCode` (12 ký tự `DH` + `yyMMdd` + 4 số) + `T` + 8 ký tự hex chữ hoa ngẫu nhiên (từ `UUID`), tổng 21 ký tự; trùng `uq_payment_transactions_txn_ref` thì sinh lại, tối đa 3 lần. Không lộ ra ngoài (FR-125).
- **Tham số `pay`:** `vnp_Version=2.1.0`, `vnp_Command=pay`, `vnp_TmnCode`, `vnp_Amount = amount × 100`, `vnp_CreateDate` = `created_at` định dạng `yyyyMMddHHmmss` ở múi giờ `Asia/Ho_Chi_Minh` (GMT+7, hằng theo tài liệu, không đổi theo cấu hình), `vnp_CurrCode=VND`, `vnp_IpAddr`, `vnp_Locale=vn`, `vnp_OrderInfo = "Thanh toan don hang " + orderCode` (không dấu, không ký tự đặc biệt), `vnp_OrderType` (cấu hình, U8), `vnp_ReturnUrl` (cấu hình), `vnp_ExpireDate` = `payment_deadline` cùng định dạng, `vnp_TxnRef`. Không gửi `vnp_BankCode` (khách chọn ở cổng). `created_at` cắt về giây để `vnp_TransactionDate` của hoàn tiền và truy vấn dựng lại **đúng** từ cột, không cần cột mới.
- **IP khách cho `vnp_IpAddr`:** theo quy ước đã chốt ở identity-service (`docs/tien-do-thiet-ke-csdl.md` mục 11.2, `ClientInfo`): lấy **phần tử cuối** của `X-Forwarded-For` (Spring Cloud Gateway nối địa chỉ kết nối TCP vào cuối, giá trị khách tự gửi nằm trước đó), thiếu thì `getRemoteAddr()`; `::1` và `0:0:0:0:0:0:0:1` đổi thành `127.0.0.1`; dưới 7 ký tự (VNPay đòi 7–45) thì dùng `127.0.0.1`; cắt còn 45. **Không đổi Gateway** cho việc này. Hạn chế đã biết (cùng identity): trên Docker Desktop (Windows) địa chỉ có thể là địa chỉ NAT chung; sau này có Nginx thì chỉ tin giá trị do Nginx đặt (tuần 11). Cắt mất giá trị tạo giả nên không phải lỗ hổng: `vnp_IpAddr` chỉ phục vụ VNPay chống gian lận.
- **Vai trò:** `RoleInterceptor` riêng của payment-service như order-service (thiếu hoặc sai `X-User-Id` → `401`, sai vai trò → `403`); Gateway chặn trước (D158). Mẫu lỗi `{code, message, timestamp, traceId}` như 008 (sao `ApiError`, `ErrorCode`, `GlobalExceptionHandler` thu gọn, vì không có thư viện web dùng chung và Nguyên tắc I cấm dùng chung mã nghiệp vụ giữa service).
- **Đọc trạng thái:** trả `paymentStatus` của `payments`, giao dịch gần nhất (`status`, `createdAt`, `expiresAt`, `completedAt`; **không** `txnRef`, chữ ký, `bankCode`, mã VNPay), lệnh hoàn gần nhất (`status`, `reason`) nếu có; chưa có `payments` thì `PREPARING` như trên. Không đổi dữ liệu.

**Phương án đã loại:** trả `404` khi chưa có bản ghi (lộ thời điểm đồng bộ và sai với FR-123); tạo `payments` ngay khi khách xin liên kết (vi phạm "không tạo dữ liệu", và thiếu `customer_id` đã kiểm chủ); gọi order-service để biết chủ đơn (FR-123 cấm); lấy IP bằng phần tử đầu của `X-Forwarded-For` (do khách tự gửi); thêm bộ lọc `X-Client-Ip` ở Gateway (đổi Gateway không cần thiết, lệch quy ước đã có).

## D150. Đường IPN (FR-130–FR-137, FR-219; yêu cầu bắt buộc 1, 7)

**Quyết định:** `GET /vnpay/ipn` (qua Gateway `/api/payment-service/vnpay/ipn`, công khai) → `VnpayIpnController` → `VnpayIpnService.process(Map<String,String> params)`. Mọi logic cập nhật thanh toán nằm ở `PaymentResultService.apply` (D151); đường IPN không có `UPDATE` nào của riêng nó (FR-138).

Thứ tự (FR-132), mỗi lần gọi đúng **một** dòng `vnpay_ipn_logs`:

| Bước | Điều kiện | `result` | `RspCode` |
|---|---|---|---|
| 1 | thiếu `vnp_SecureHash` hoặc chữ ký sai hoặc chưa cấu hình khóa, **hoặc** thiếu một trong `vnp_TxnRef`, `vnp_Amount`, `vnp_ResponseCode`, `vnp_TransactionStatus` | `INVALID_SIGNATURE` (`signature_valid = false`) | `97` |
| 2 | không có `payment_transactions.txn_ref` | `NOT_FOUND` | `01` |
| 3 | `vnp_Amount` không phải số nguyên không âm hoặc `vnp_Amount ÷ 100 ≠ payment_transactions.amount` (so bằng số nguyên, không dùng số thực) | `INVALID_AMOUNT` | `04` |
| 4 | `PaymentResultService.apply` trả `DUPLICATE` (giao dịch không còn `PENDING`) hoặc `SECOND_SUCCESS` (FR-219, kèm `WARN` ghi mã đơn, `txnRef`, `vnp_TransactionNo`) | `DUPLICATE` | `02` |
| 5 | `apply` trả `APPLIED` (kể cả thất bại bị bỏ qua vì đã `PAID`, và thành công đến muộn có hoàn tiền) | `PROCESSED` | `00` |
| lỗi | bất kỳ ngoại lệ nào trong lúc xử lý | `ERROR` (ghi bằng giao dịch riêng `REQUIRES_NEW`, vì giao dịch chính đã rollback) | `99` |

Thông điệp trả kèm `RspCode`: `00` "Confirm Success", `01` "Order not found", `02` "Order already confirmed", `04` "invalid amount", `97` "Invalid signature", `99` "Unknown error" (mẫu của trang; sửa lỗi chính tả "Unknow"; VNPay chỉ dựa vào `RspCode`). Định dạng JSON, `200`.

**Điều kiện thành công:** `vnp_ResponseCode = "00"` **và** `vnp_TransactionStatus = "00"`. Mọi tổ hợp khác là thất bại, kể cả khách hủy (`24`), hết hạn (`11`), nghi ngờ (`07`) và hai mã mâu thuẫn nhau (U6). Q6: mọi IPN thất bại hợp lệ phát `PaymentFailed` khi `payments` còn `PENDING`.

**`paid_at`:** `vnp_PayDate` (`yyyyMMddHHmmss`, GMT+7) đổi sang `Instant`; **không bắt buộc** theo tài liệu IPN và `ck_payments_paid` đòi `paid_at` khi `PAID`, nên thiếu hoặc sai định dạng thì dùng **thời điểm nhận IPN**.

**Giao dịch database:** `VnpayIpnService` chạy các bước 2–5 và ghi dòng nhật ký trong **một** giao dịch (`TransactionTemplate`), nên `PROCESSED` và `DUPLICATE` chỉ tồn tại khi thay đổi tương ứng đã commit; bước 1 ghi nhật ký riêng (không có gì khác để ghi); `ERROR` ghi ngoài giao dịch đã hủy (kịch bản 16).

**Nhật ký (FR-131):** `txn_ref` = giá trị nhận được cắt 50 ký tự hoặc `NULL`; `query_params` = chỉ tham số bắt đầu bằng `vnp_`, tối đa 30 tham số, mỗi giá trị cắt 200 ký tự, `vnp_TmnCode` che thành `***` (D146). Hạn chế đã biết: người ngoài gọi IPN liên tục làm đầy bảng (không có giới hạn tốc độ ở route IPN, D158); mỗi dòng nhỏ và có chặn kích thước; dọn bằng `clean-test-data.ps1` ở dev, Nginx và giới hạn ở tuần 11.

**Phương án đã loại:** điều kiện OR như mẫu PHP (coi là đã trả khi một mã báo lỗi, rủi ro tiền); ghi nhật ký sau commit bằng sự kiện bất đồng bộ (mất dòng khi tiến trình chết); trả `RspCode` theo từng mã `vnp_ResponseCode` (không có trong tài liệu).

## D151. `PaymentResultService.apply`: bảng quyết định (điểm nối b; FR-133–FR-135, FR-152, FR-212–FR-214, FR-219)

**Quyết định:** `apply(PaymentResult)` mở bằng khóa dòng `payments` của giao dịch (`SELECT ... FOR UPDATE`), nên mọi kết quả của cùng một thanh toán xếp hàng; sau đó **mọi `UPDATE` vẫn có điều kiện theo trạng thái cũ** (`payment_transactions.status = 'PENDING'`; `payments.status` và `version`) theo FR-152, nên bỏ khóa dòng cũng không làm sai (chỉ làm các lần chờ lâu hơn). Chỉ mục duy nhất `uq_payment_transactions_success` là chốt cuối cùng. Cột `status` đã `PENDING` kiểm **sau** khi giữ khóa.

| Loại kết quả | `payment_transactions` | `payments` đang | Việc làm (một giao dịch database) | `ApplyOutcome` |
|---|---|---|---|---|
| bất kỳ | không còn `PENDING` | — | không làm gì | `DUPLICATE` |
| thành công | `PENDING`, thanh toán **đã có** giao dịch `SUCCESS` khác | bất kỳ | không làm gì, `WARN` (FR-219) | `SECOND_SUCCESS` |
| thành công | `PENDING` | `PENDING` | giao dịch `SUCCESS` (mã VNPay, ngân hàng, `vnp_PayDate`, hai mã phản hồi, `completed_at`); `payments` → `PAID` (`paid_at`); outbox `PaymentCompleted` | `APPLIED` |
| thành công | `PENDING` | `CANCELLED` hoặc `FAILED` | giao dịch `SUCCESS`; `payments` → `PAID` (`paid_at` = `vnp_PayDate`); tạo lệnh hoàn lý do `LATE_PAYMENT` (D153); **không** `PaymentCompleted`; sau commit kích hoạt hoàn | `APPLIED` |
| thành công | `PENDING` | `PAID` hoặc `REFUNDED` mà không có `SUCCESS` | không xảy ra với dữ liệu hợp lệ; nếu gặp thì ném lỗi (→ `99`, VNPay gọi lại, nhật ký `ERROR`) | lỗi |
| thất bại | `PENDING` | `PENDING` | giao dịch `FAILED`; `payments` → `FAILED`; outbox `PaymentFailed` | `APPLIED` |
| thất bại | `PENDING` | `PAID`, `FAILED`, `CANCELLED`, `REFUNDED` | chỉ giao dịch `FAILED`; `payments` giữ; không sự kiện (FR-135) | `APPLIED` |

Ghi chú: (1) "đã có giao dịch `SUCCESS`" kiểm bằng `EXISTS` trên `payment_transactions` của `payment_id` (đã giữ khóa nên không đua); (2) thành công khi `payments` `PENDING` mà **đơn đã bị hủy** (vì `OrderCancelled` chưa tới): đi đường thường, order-service bỏ qua theo FR-163, `OrderCancelled` đến sau thấy `PAID` và kích hoạt hoàn (D152, F4: không dùng trạng thái đơn); (3) hai lần `apply` đồng thời cho **cùng** giao dịch: lần hai chờ khóa, thấy không còn `PENDING`, trả `DUPLICATE` (kịch bản 18, SC-003); (4) khi `apply` ném lỗi, cả giao dịch rollback, kể cả outbox (FR-137).

**Mapping vào `PaymentResult`:** `txnRef`, `success` (`boolean`), `vnpTransactionNo`, `bankCode`, `vnpResponseCode`, `vnpTransactionStatus`, `payDate` (`Instant`, đã có giá trị thay thế), `receivedAt`.

**Ở Phase 2 (P1)** nhánh "thành công khi `payments` `CANCELLED`/`FAILED`" ném `IllegalStateException` (IPN trả `99`, VNPay gọi lại, không đổi dữ liệu) vì hoàn tiền là Phase 3; Phase 3 thay đúng nhánh này (plan.md mục "Phase").

**Phương án đã loại:** chỉ dựa vào `version` mà không khóa dòng (hai giao dịch `SUCCESS` đồng thời của hai liên kết làm một câu `UPDATE` vi phạm chỉ mục duy nhất và **làm hỏng giao dịch PostgreSQL**, không bắt lại được trong cùng giao dịch); `SERIALIZABLE` (nặng, thử lại khó kiểm).

## D152. payment-service nhận `order-events` của đơn VNPAY và migration `V2` (FR-150–FR-153, FR-217; điều kiện P6, yêu cầu bắt buộc 5)

**Số Flyway kế tiếp thật (kiểm ngày 2026-12-09):** `database/payment-service/` chỉ có `V1__init_schema.sql` → kế tiếp **`V2`**. `database/order-service/` có `V1`, `V2` (`V2__order_idempotency_and_merchant_index.sql`) → kế tiếp là `V3`, nhưng order-service **không cần migration**: mọi cột (`paid_at`, `payment_deadline`, `confirm_deadline`, `payment_status`, `cancel_reason` với đủ năm lý do) và hai chỉ mục hạn một phần (`idx_orders_payment_deadline`, `idx_orders_confirm_deadline`) đã có từ `V1`; không sửa `V1`, `V2` nào.

**`V2__vnpay_late_refund_reason_and_payment_deadline.sql`** (payment-service; `data-model.md` có SQL đầy đủ):

1. **Lý do hoàn mới `LATE_PAYMENT`** (12 ký tự ≤ 25): đổi `ck_refunds_reason` thành 4 giá trị; cập nhật `COMMENT` của cột `refunds.reason`. Tên nói đúng nghĩa của cả hai nhóm (FR-217): tiền về **muộn** so với việc đơn đã hủy hoặc thất bại, và `OrderCancelled` lý do `PAYMENT_TIMEOUT`/`PAYMENT_FAILED` khi tiền đã vào. Phương án đã loại: `PAYMENT_AFTER_CANCEL` (không đúng với nhóm 2: đơn hủy vì thanh toán thất bại hoặc quá hạn).
2. **Cột mới `payments.payment_deadline TIMESTAMPTZ NULL`** (chưa có ở spec, **phát hiện ở plan**): FR-121 đặt hạn giao dịch = hạn thanh toán của đơn và FR-122 từ chối khi quá hạn, nhưng `payments` của `V1` **không lưu hạn**, mà payment-service không được gọi order-service (FR-123, Nguyên tắc II). `OrderCreated` đã mang `paymentDeadline` (hợp đồng 008), nên chỉ cần ghi lại. Cho phép `NULL` vì đơn COD và bản ghi `CANCELLED` tạo từ `OrderCancelled` đến trước `OrderCreated` (FR-153) không có hạn; không có `CHECK` ràng buộc. Cập nhật `COMMENT` bảng `payments`. Phương án đã loại: tính `created_at + X` (sai khi cấu hình X đổi hoặc `OrderCreated` đến chậm, trái quy tắc UC40 "hạn lưu lúc tạo"); gọi `order-lookup` bằng Feign (trái FR-123).
3. **Cập nhật `SchemaMigrationTest`** (010): `flywayAppliedExactlyV1Successfully` thành "đúng `V1` rồi `V2`, đều thành công"; thêm test: `ck_refunds_reason` chấp nhận `LATE_PAYMENT` và từ chối giá trị lạ, `payments.payment_deadline` tồn tại và nullable; `V1` không bị sửa (Flyway `validate` khi khởi động đã so checksum; `git diff` của `database/payment-service/V1__init_schema.sql` phải rỗng, kiểm ở bước verify). Maven chép `V*.sql` vào `db/migration` như 010. `COMMENT ON COLUMN payments.paid_at` vẫn đúng.

**Quy tắc `order-events` cho VNPAY** (`VnpayPaymentService`, lớp mới cạnh `CodPaymentService`; `CodPaymentService` và bảng quy tắc COD **không đổi**; `OrderEventHandler` chọn lớp theo `paymentMethod` thay cho nhánh "bỏ qua VNPay"):

| Sự kiện | `payments` hiện có | Việc làm |
|---|---|---|
| `OrderCreated` | chưa có | tạo `VNPAY`, `PENDING`, số tiền = `totalAmount`, `payment_deadline` = `paymentDeadline` (bắt buộc với VNPAY, thiếu thì thông điệp hỏng) bằng `INSERT ... ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING` |
| `OrderCreated` | đã có (bất kỳ) | không làm gì |
| `OrderCancelled` | chưa có | tạo `CANCELLED` (FR-153; không có hạn) |
| `OrderCancelled` | `PENDING` | → `CANCELLED` (cập nhật có điều kiện theo trạng thái và `version`) |
| `OrderCancelled` | `PAID` | tạo lệnh hoàn: lý do `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT` theo `cancelReason`; `PAYMENT_TIMEOUT`, `PAYMENT_FAILED` → `LATE_PAYMENT` (FR-217); sau commit kích hoạt hoàn |
| `OrderCancelled` | `FAILED`, `CANCELLED`, `REFUNDED` | không làm gì |
| `OrderCompleted`, `OrderConfirmed`, `OrderDelivering` | bất kỳ | không đổi dữ liệu (FR-151); `OrderCompleted` khi chưa có bản ghi cũng chỉ ghi `processed_events` |

`cancelReason` thiếu hoặc lạ ở `OrderCancelled` của đơn VNPAY thì thông điệp hỏng (cùng khung 010). F4: không đọc `OrderCancelled.paymentStatus`. Cập nhật `payments` dùng hai câu SQL của `PaymentRepository` (`insertIfAbsent` mở rộng thêm cột hạn; `changeStatus` giữ nguyên chữ ký, thêm biến thể cho `paid_at` và `refunded_at`), cùng kiểu vòng thử tối đa 3 vòng như `CodPaymentService`.

**Phương án đã loại:** nhét VNPAY vào `CodPaymentService` (đổi lớp đã có 24 test COD, tên lớp sẽ sai); tạo bản ghi `PENDING` từ `OrderCancelled` (sai nghĩa).

## D153. Hoàn tiền (FR-210–FR-218, SC-004, SC-005; yêu cầu bắt buộc 3(c), 6)

**Tạo lệnh** — `RefundService.requestRefund(paymentId, reason)` (nội bộ, gọi trong giao dịch của `apply` hoặc của consumer, **sau khi đã khóa dòng `payments`**): chỉ khi `payments` là `VNPAY` `PAID`; **không tạo nếu từng có bất kỳ lệnh hoàn nào** của thanh toán (kể cả `FAILED`: không tự tạo lại, vì chạy lại hoàn `FAILED` là việc củng cố, A9); `INSERT ... ON CONFLICT (payment_id) WHERE status IN ('PENDING','SUCCESS') DO NOTHING` làm chốt cuối (FR-213); số tiền = `payments.amount`; `vnp_request_id` = 32 ký tự hex của `UUID` (không dấu `-`), lưu và **dùng lại ở mọi lần thử** (U5); `status = PENDING`, `retry_count = 0`. Đơn COD không bao giờ vào đây (FR-218: kiểm `method = 'VNPAY'` trong hàm, có test).

**Thực hiện** — `RefundService` có hai lối vào dùng chung một lõi (điểm nối c):

- `execute(long refundId)`: chạy ngay, không xét lịch (lần đầu sau khi tạo; người củng cố gọi lại theo mã lệnh sau này).
- `executeDue(long refundId, Instant now)`: như trên nhưng chỉ chạy khi `now ≥ requested_at + retry_count × T` (kiểm **trong** khóa).

Lõi (một giao dịch, giữ khóa dòng `refunds` trong lúc gọi Adapter, có hạn chờ cấu hình: nối 3 giây, đọc 10 giây, như bộ phát outbox giữ khóa trong lúc gửi Kafka ở D132): `SELECT ... FROM refunds WHERE id = ? AND status = 'PENDING' FOR UPDATE SKIP LOCKED`; không có dòng (đã xong hoặc có bên khác đang giữ) thì thoát im lặng. Gọi `PaymentGateway.refund(...)` với `RefundCommand` dựng từ `refunds` và giao dịch `SUCCESS` của thanh toán (`txnRef`, `vnp_transaction_no`, `vnp_TransactionDate` = `created_at` của giao dịch đó ở GMT+7). Kết quả:

- **Thành công** (`vnp_ResponseCode = "00"`, U3): `refunds` → `SUCCESS` (`vnp_response_code`, `vnp_transaction_no`, `completed_at`); `payments` `PAID` → `REFUNDED` kèm `refunded_at` bằng cập nhật có điều kiện (`status = 'PAID'` và `version`); outbox `PaymentRefunded`; **cùng một giao dịch** (FR-214). Không theo dõi việc ngân hàng tất toán sau đó (`vnp_TransactionStatus` `05`/`06`/`09` của phản hồi chỉ ghi vào `last_error` khi khác thành công): hạn chế đã biết.
- **Mọi kết quả khác** (mã phản hồi khác `00`, hết thời gian, lỗi mạng, phản hồi sai chữ ký): `retry_count + 1`, `last_error` (cắt 500, chỉ mã hoặc tên lớp lỗi, D146), ghi `vnp_response_code` nếu có; nếu `retry_count ≥ N` thì `status = FAILED` (không `completed_at`), `payments` giữ `PAID`, không sự kiện, `WARN` có mã đơn; ngược lại giữ `PENDING`.

**Yêu cầu bắt buộc 6 — `N` tính cả lần gọi đầu.** `retry_count` đếm **số lần đã gọi Adapter** (kể cả lần đầu); lệnh thành `FAILED` ngay khi `retry_count` đạt `N`. Với `N = 5` Adapter bị gọi **đúng 5 lần**: lần 1 ngay sau khi tạo, các lần 2–5 do bộ quét. Cùng quy ước với `app.consumer.retry.max-attempts` của 010 ("tính cả lần đầu"). **Định nghĩa kiểm SC-005:** cấu hình `N = 3`, `T = 30 s`, Mock luôn lỗi; sau lần gọi đầu `retry_count = 1`, `PENDING`; bộ quét tại `requested_at + 29 s` không gọi (chưa đến hạn: `now < requested_at + 1 × T`); tại `+30 s` gọi lần 2 (`retry_count = 2`); tại `+59 s` (`< requested_at + 2T = 60 s`) không gọi; tại `+60 s` gọi lần 3 (`retry_count = 3`) và lệnh `FAILED`; số lần Mock bị gọi đúng **3** (không 2, không 4); gọi `executeDue` thêm lần nữa không gọi Mock; đơn vẫn `CANCELLED`; không có dòng outbox `PaymentRefunded`. Đột biến: đổi `>=` thành `>` ở ngưỡng (gọi 4 lần) hoặc bắt đầu đếm từ 1 sau lần đầu (gọi 2 lần) phải làm test đỏ.

**Nhịp tuyến tính:** lần chờ sau lần gọi thứ `k` là `k × T` tính từ `requested_at` (`requested_at + k × T`), từ hai cột đã có, không cột mới (Q4). Lần gọi thứ `k` đến hạn tại `requested_at + (k−1)×T`: `T` là **nhịp của lịch tuyệt đối**, không phải khoảng chờ tối thiểu giữa hai lần thử. Bộ quét chạy mỗi `sweep-interval` (5 s) và mỗi lần gọi tốn thời gian, nên một lần đến trễ `d` giây thì khoảng cách tới lần trước ngắn đi `d` (và lần kế nối đúng lịch): khoảng cách thực giữa hai lần thử có thể thấp hơn `T` tới một chu kỳ quét cộng thời gian thực thi. Đo thật (T128, `N = 5`, `T = 30 s`): 35,4 s, 29,2 s, 30,4 s, 25,6 s. Nếu payment-service ngừng lâu hơn `(N−1)×T` khi còn lệnh `PENDING`, các lần còn lại nối nhau theo chu kỳ quét rồi `FAILED` nhanh (hạn chế đã ghi ở `ket-qua.md` mục 7).

**Kích hoạt lần đầu "ngay sau khi tạo":** `RefundTrigger` đăng ký `TransactionSynchronization.afterCommit` và giao `execute(refundId)` cho một `TaskExecutor` riêng (`refundTaskExecutor`, 2 luồng, hàng đợi có hạn); luồng của IPN và của consumer Kafka **không bị giữ** chờ VNPay. Tiến trình chết trước khi chạy thì lệnh `PENDING` `retry_count = 0` tới hạn ngay và bộ quét nhặt ở nhịp tiếp (kịch bản 9). Test thay `refundTaskExecutor` bằng `SyncTaskExecutor` để kiểm tuần tự.

**Bộ quét** `RefundRetryScheduler` (`@Scheduled`, `app.payment.refund.sweep-interval`): chọn `id` của lệnh `PENDING` tới hạn (`status = 'PENDING' AND requested_at + retry_count × T <= :now ORDER BY requested_at LIMIT :batch`, **không khóa**, dùng `idx_refunds_retry`) rồi gọi `executeDue(id, now)` từng lệnh (mỗi lệnh một giao dịch, một lệnh lỗi không làm hỏng cả lô); việc chống gọi trùng nằm trong lõi (`FOR UPDATE SKIP LOCKED` rồi kiểm lại tới hạn trong khóa), nên hai bản payment-service hay hai luồng không gọi Adapter hai lần cho một lần tới hạn.

**Cấu hình** (`app.payment.refund.*`): `max-attempts` (N, mặc định 5), `retry-interval` (T, mặc định 30 s), `sweep-interval` (mặc định 5 s), `batch-size` (mặc định 20), `connect-timeout` 3 s, `read-timeout` 10 s. `N ≥ 1`, `T > 0` kiểm lúc khởi động.

**Phương án đã loại:** gọi hoàn tiền trong luồng IPN hoặc consumer (chặn phản hồi `00` và thông điệp Kafka theo thời gian của VNPay); chỉ để bộ quét làm cả lần đầu (chờ thêm tới một nhịp quét); khóa `refunds` không có `SKIP LOCKED` (bộ quét hai bản chờ nhau); `retry_count` chỉ đếm các lần **thử lại** (đổi nghĩa so với `max-attempts` của 010 và FR-215 "retry_count đạt N thì FAILED").

## D154. Hợp đồng `payment-events` và bộ phát outbox của payment-service (điều kiện P2, FR-140–FR-142)

**Quyết định bộ phát: sao mẫu `OutboxRelay` của order-service vào payment-service** (gói `vn.giaodoan.payment.outbox`: `OutboxRelay`, `OutboxRelayRepository`, `OutboxPublisher`, `SendFailureClassifier`, `OutboxProperties`, thêm `PaymentEventWriter`), **không** tách mô-đun thư viện mới:

- Nguyên tắc I: sao chép nhỏ giữa hai service rõ ràng hơn một mô-đun thứ hai dùng chung mã chạm vào bảng của từng service; 010 đã chọn thư viện chỉ cho phía **nhận** (P9 = A) vì khung nhận không đụng schema.
- Tách ngay lúc này buộc sửa `OutboxRelay` của order-service (19 test 010 và đột biến M3, M4 đã chạy xanh), trái SC-009 và chẳng cần cho 011.
- Dùng lại SQL chọn lô của 010 nguyên văn (`FOR UPDATE ... SKIP LOCKED`, mỗi đơn một dòng sớm nhất chưa `SENT`, `aggregate_type`), `aggregate_type = 'Payment'`, `aggregate_id` = `orderId` dạng chuỗi (khóa thông điệp = mã đơn nội bộ như `order-events`, FR-140). Chỉ mục `idx_outbox_events_pending` của `V1` đủ cho phần chọn (như D144; kiểm `EXPLAIN` ở T-verify).
- Khi nào tách: khi `flashsale-service` (015) cần bộ phát thứ ba, đưa vào quyết định của 015; ghi vào `Complexity Tracking` của plan.

**Hợp đồng** (`contracts/payment-events.md`): topic `payment-events` (3 partition, hệ số sao chép 1, khai báo ở **cả hai** service để không phụ thuộc thứ tự khởi động, như 010 D131); phong bì `eventId` (= `outbox_events.id`), `eventType`, `occurredAt`; trường chung `orderId`, `orderCode`, `customerId`, `amount`, `paymentMethod` (`VNPAY`); `PaymentCompleted` thêm `paidAt`; `PaymentFailed` thêm `vnpResponseCode`; `PaymentRefunded` thêm `refundId`, `refundReason`, `refundedAt`. Nhóm bên nhận `order-service`, topic thông điệp hỏng `payment-events.order-service.DLT` (3 partition). Bên phát ghi sự kiện bằng `PaymentEventWriter` (`@Transactional(MANDATORY)`, JDBC) **trong cùng giao dịch** với thay đổi trạng thái (FR-142).

**Phương án đã loại:** mô-đun `event-outbox-common` (xem trên); phát trực tiếp lên Kafka trong giao dịch IPN (mất sự kiện khi Kafka ngừng, FR-140); một sự kiện `PaymentStatusChanged` có trường `status` (hợp đồng mơ hồ, ba loại tách cho dễ lọc).

## D155. order-service nhận `payment-events` (điều kiện P4, FR-160–FR-166)

**Quyết định:**

- **Phụ thuộc:** thêm `vn.giaodoan:event-consumer-common` vào `order-service/pom.xml` (cùng cách payment-service; `spring-boot-starter-kafka` đã có từ 010, nên không có phiên bản mới nào). `order_db.processed_events` đã có từ `V1` (FR-160).
- **Lớp:** `PaymentEventListener` (`@KafkaListener(id = "order-payment-events", topics = "payment-events", groupId = "order-service")`, gọi `IdempotentEventProcessor`), `PaymentEventHandler` (`EventHandler`), `PaymentEventConsumerConfig` (`@Import(EventConsumerConfiguration.class)`, khai báo hai `NewTopic`: `payment-events` và `payment-events.order-service.DLT`, `CommonErrorHandler` từ `ConsumerErrorHandlers.create("order-service", ...)`, thuộc tính `app.consumer.retry.*` như payment-service). `application.yml` thêm `spring.kafka.consumer.*` (nhóm `order-service`, `earliest`, `StringDeserializer`) và `spring.kafka.listener.ack-mode: record`.
- **Test cũ của 008 không cần Kafka:** profile test đặt `spring.kafka.listener.auto-startup: false` (như 010 đặt `app.outbox.publisher.enabled: false` và `spring.kafka.admin.auto-create: false`); test của 011 cần bên nhận tự bật `auto-startup` với container Kafka riêng (mẫu `OutboxKafkaIntegrationTest`).
- **Xử lý** (`OrderPaymentService`, mỗi sự kiện trong giao dịch của `IdempotentEventProcessor`): loại lạ → bỏ qua; `orderId` phải là số nguyên dương; đơn không tồn tại → bỏ qua có `WARN` (không lỗi, FR-166 và FR-163):
  - `PaymentCompleted` (cần `paidAt` hợp lệ): đơn `PENDING_PAYMENT` → `PENDING_CONFIRMATION`, `payment_status = PAID`, `paid_at = paidAt`, `confirm_deadline = now + Y`, mốc lịch sử `SYSTEM` (ghi chú "Đã thanh toán VNPay"), một câu `UPDATE ... WHERE status = 'PENDING_PAYMENT' AND version = ?` (D156); 0 dòng thì đọc lại: đơn đã sang trạng thái khác → bỏ qua (FR-163), vẫn `PENDING_PAYMENT` (bị đổi `version` bởi bên khác) → thử lại tối đa 3 vòng rồi ném lỗi tạm thời. **Không** có sự kiện `order-events` mới cho bước này (FR-103; `OrderConfirmed` không phát vì chưa phải quán xác nhận).
  - `PaymentFailed`: đơn `PENDING_PAYMENT` → `CANCELLED` lý do `PAYMENT_FAILED` bằng chính đường hủy hệ thống ở D156, ghi mốc lịch sử và outbox `OrderCancelled` (`paymentStatus = UNPAID`); đơn không còn `PENDING_PAYMENT` → bỏ qua.
  - `PaymentRefunded`: `UPDATE orders SET payment_status = 'REFUNDED', updated_at = now, version = version + 1 WHERE id = ? AND payment_status <> 'REFUNDED'`, không đổi `status`; 0 dòng (đã `REFUNDED` hoặc không có đơn) là bình thường (FR-166). Không ghi mốc lịch sử (không đổi `status`).
- Mốc `confirm_deadline` đặt tại **lúc order-service xử lý** (A5), không theo `paidAt`.

**Phương án đã loại:** order-service tự gọi payment-service để hỏi (Hiến chương II chỉ cho REST để đọc, và nhận sự kiện là cách đã chốt); phát `OrderConfirmed`/sự kiện mới khi đơn VNPAY chuyển sang `PENDING_CONFIRMATION` (đổi hợp đồng `order-events`, trái FR-103).

## D156. Máy trạng thái, hủy hệ thống, COD `PAID` (điều kiện P5, FR-101, FR-102, FR-161–FR-165)

**Máy trạng thái** (`OrderStateMachine`, lớp thuần): giữ `OrderAction` (sáu thao tác HTTP) và thêm `SystemAction` (tác nhân `SYSTEM`, không có đường HTTP): `PAYMENT_COMPLETED`, `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT`. Bảng bước hợp lệ sau 011 (mọi cặp khác bị từ chối):

| Từ | Thao tác | Đến | Lý do hủy | Sự kiện `order-events` |
|---|---|---|---|---|
| `PENDING_PAYMENT` | `PAYMENT_COMPLETED` | `PENDING_CONFIRMATION` | — | không |
| `PENDING_PAYMENT` | `PAYMENT_FAILED` | `CANCELLED` | `PAYMENT_FAILED` | `OrderCancelled` |
| `PENDING_PAYMENT` | `PAYMENT_TIMEOUT` | `CANCELLED` | `PAYMENT_TIMEOUT` | `OrderCancelled` |
| `PENDING_PAYMENT` | `CANCEL` (khách) | `CANCELLED` | `CUSTOMER_CANCELLED` | `OrderCancelled` |
| `PENDING_CONFIRMATION` | `CONFIRM`, `REJECT`, `CANCEL` | như 008 | | như 008 |
| `PENDING_CONFIRMATION` | `CONFIRMATION_TIMEOUT` | `CANCELLED` | `CONFIRMATION_TIMEOUT` | `OrderCancelled` |
| `CONFIRMED` → `PREPARING` → `DELIVERING` → `COMPLETED` | như 008 | | | như 008 |

`CONFIRM` và `REJECT` vẫn chỉ từ `PENDING_CONFIRMATION` (FR-165; danh sách "chờ xác nhận" của quán đã lọc theo `PENDING_CONFIRMATION` nên không có `PENDING_PAYMENT`).

**Cập nhật có điều kiện** (FR-161, FR-302): mọi bước là `UPDATE ... WHERE id = ? AND status = :from AND version = :version` (một câu, PostgreSQL bắt câu thứ hai chờ khóa dòng rồi kiểm lại điều kiện trên bản mới). `OrderRepository.transition` (đã có, chỉ `OrderTransitionService` gọi) mở rộng thêm hai tham số `COALESCE` (`payment_status`, `paid_at`) và `confirm_deadline`; thêm một câu riêng cho `PAYMENT_COMPLETED` (đổi cả bốn cột trong một câu) và một cho `PaymentRefunded`. Một lớp mới `OrderSystemTransitionService` (cạnh `OrderTransitionService`, dùng chung `OrderRepository`, `OrderStatusHistoryRepository`, `OrderEventWriter`) làm bước hệ thống: đọc đơn, kiểm máy trạng thái, cập nhật có điều kiện, ghi mốc `SYSTEM` (`actor_id` rỗng), ghi outbox nếu bước có sự kiện, trả `APPLIED` hoặc `SKIPPED` (thua đua hoặc đã sang trạng thái khác: **không lỗi**, FR-163, FR-302).

**Hai thao tác đồng thời** (hủy của khách và `PaymentCompleted`, SC-008): cả hai là `UPDATE ... WHERE status = 'PENDING_PAYMENT' AND version = ?`; đúng một bên đổi được dòng. Bên thua: khách thua → `409 INVALID_STATUS_TRANSITION` như 008 (đơn đã `PENDING_CONFIRMATION`: khách vẫn hủy được ở bước đó nếu gọi lại); `PaymentCompleted` thua → bỏ qua (đơn đã hủy), tiền do payment-service hoàn khi `OrderCancelled` tới (P2).

**Khách hủy ở `PENDING_PAYMENT` (FR-164, A6):** `OrderStateMachine.transition(PENDING_PAYMENT, CANCEL)` trả bước hợp lệ; thông điệp lỗi hủy sau xác nhận giữ nguyên.

**COD hoàn tất (FR-102, Q3, ĐM-12):** `complete` của đơn COD đặt thêm `payment_status = PAID` và `paid_at = now` **trong cùng câu `UPDATE`** (hai tham số `COALESCE` mới); `OrderEventWriter.writeTransition` của `OrderCompleted` nhận `paymentStatus` là **trạng thái sau bước** (`PAID` với COD; đơn VNPAY đã `PAID` từ trước). Đây là điểm duy nhất của hợp đồng `order-events` đổi (giá trị, không đổi cấu trúc, FR-103).

**Đặt đơn VNPAY (FR-101):** `PlaceOrderService` bỏ bước 5 (từ chối VNPAY); `Order.newVnpay(...)` đặt `status = PENDING_PAYMENT`, `payment_status = UNPAID`, `payment_deadline = now + X`, không `confirm_deadline`; mốc lịch sử đầu `null → PENDING_PAYMENT`; `OrderCreated` mang `paymentDeadline`. Cấu hình `app.order.payment-timeout` (X, mặc định `10m`, biến `ORDER_PAYMENT_TIMEOUT`) và `app.order.confirm-timeout` (Y, đổi thành `${ORDER_CONFIRM_TIMEOUT:7m}` để smoke đặt ngắn). `ErrorCode.PAYMENT_METHOD_NOT_SUPPORTED` **giữ trong enum** (không còn dùng) để `ErrorEnvelopeTest.errorCodesAreExactlyThoseOfTheContract` không đổi; hợp đồng ghi "không còn phát" (plan.md mục "Lệch so với spec", điểm 2).

**Phương án đã loại:** thêm `PAYMENT_COMPLETED`... vào `OrderAction` (lẫn thao tác HTTP với thao tác hệ thống, `OrderStateMachineTest` phải đổi lớn); thử `status = ?` mà không kiểm `version` (spec đòi cả hai); phát sự kiện `order-events` mới cho bước đã trả (FR-103).

## D157. Bộ lập lịch hủy đơn quá hạn (điều kiện P5, FR-301–FR-307; SC-006, SC-007)

**Quyết định:** `OrderExpiryScheduler` (`@Scheduled(fixedDelayString = ...)`, `@ConditionalOnProperty("app.order.expiry.enabled")` mặc định bật, test tắt như `app.outbox.publisher.enabled`) gọi `OrderExpiryService.runOnce(Instant now)` (lớp thuần nghiệp vụ, test gọi trực tiếp với `MutableClock`). Mỗi lượt xử lý tối đa `batch-size` đơn cho **mỗi** loại (`PENDING_PAYMENT`, `PENDING_CONFIRMATION`), **mỗi đơn một giao dịch riêng** (`TransactionTemplate`):

```text
SELECT id FROM orders
WHERE status = 'PENDING_PAYMENT' AND payment_deadline <= :now - :grace       -- grace = G, chỉ loại này (FR-303)
  AND id <> ALL(:failedIds)
ORDER BY payment_deadline LIMIT 1 FOR UPDATE SKIP LOCKED
```

(và tương tự `status = 'PENDING_CONFIRMATION' AND confirm_deadline <= :now`, không ân hạn). Chọn **một** dòng khóa bỏ qua dòng đang bị khóa rồi hủy bằng `OrderSystemTransitionService` (D156) trong cùng giao dịch, lặp tới `batch-size` lần hoặc hết dòng; đơn lỗi thì vào `failedIds` của lượt và giao dịch của đơn đó rollback, các đơn khác không ảnh hưởng (FR-305). Hai bản order-service cùng chạy: dòng đang bị bản kia khóa bị bỏ qua, và cập nhật có điều kiện chặn hủy lần hai, nên mỗi đơn đúng một `OrderCancelled` (FR-304, SC-007). Ngưỡng: `payment_deadline <= now - G` nghĩa là **`now ≥ payment_deadline + G`** (bằng đúng ngưỡng thì hủy), kiểm ở đúng ngưỡng và lệch một mili-giây hai phía (SC-006); so với **hạn lưu trên đơn**, không tính lại từ cấu hình. `now` lấy từ `Clock` đã có (`ClockConfig`) và truyền vào truy vấn (không dùng `now()` của database) để test điều khiển được. Chỉ mục một phần `idx_orders_payment_deadline`, `idx_orders_confirm_deadline` đã có phục vụ truy vấn (kiểm `EXPLAIN` ở bước verify như D144; không cần `V3`).

**Cấu hình** (`app.order.expiry.*`): `enabled` (mặc định `true`), `interval` (mặc định `10s`), `batch-size` (mặc định `50`), `payment-grace` (G, mặc định **`30s`**: đủ cho IPN sát hạn của VNPay đi qua Gateway tới `payment_db` rồi qua Kafka, ngắn để demo; SC-006 giới hạn thời gian hủy là `G + nhịp quét + 10 s`). Nhật ký mỗi lượt: số đơn đã hủy theo lý do và, với lỗi, mã đơn và lý do (FR-307). Hủy `CONFIRMATION_TIMEOUT` của đơn VNPAY đã trả dẫn tới hoàn tiền nhờ `OrderCancelled` (FR-306), không có đường hoàn riêng ở bộ lập lịch.

**Phương án đã loại:** chọn cả lô một lần rồi hủy cả lô trong một giao dịch (một đơn lỗi hỏng cả lô, giữ khóa lâu); `ShedLock` hay khóa phân tán (không thêm thư viện, `SKIP LOCKED` đủ); dùng `now()` của PostgreSQL (khó điều khiển ngưỡng trong test).

## D158. Gateway (điều kiện P3, P8, FR-130, FR-401; yêu cầu bắt buộc 7)

**Hiện trạng đã đọc** (`api-gateway/src/main/resources/application.yml`): route tạm `payment-service-vnpay` (`Path=/api/payment-service/vnpay/ipn,/api/payment-service/vnpay/return`, `StripPrefix=2`, chỉ `RequestSize`, **không** `RequestRateLimiter`), route chung `payment-service` (có `RequestRateLimiter`), `public-paths` chứa hai đường VNPay, `denied-paths` chặn `/api/*/actuator`, `/api/*/internal`; `role-rules` chưa có luật cho payment-service. Test: `PublicVnpayRouteTest` (cả hai đường) và nhiều test dùng `/api/payment-service/vnpay/ipn` làm đường công khai mẫu.

**Quyết định:**

1. **Route IPN:** giữ `payment-service-vnpay` và đường `/api/payment-service/vnpay/ipn` (tên đã chốt, đúng hợp đồng 011, và giữ nguyên các test dùng nó làm đường công khai mẫu, SC-009). Đổi chú thích "TẠM" thành "chính thức (011)".
2. **`/vnpay/return`: bỏ** khỏi route và `public-paths` (FR-136: backend không có xử lý nào cho Return URL; `vnp_ReturnUrl` trỏ thẳng về trang `/thanh-toan/ket-qua` của frontend). Một đường công khai không có hàm xử lý chỉ làm rộng bề mặt tấn công. Cần sửa `PublicVnpayRouteTest` (bỏ tham số `/vnpay/return`, thêm ca khẳng định đường này **cần token** và bị `401` khi không có), `MockDownstreamController` (bỏ ánh xạ) và `src/test/resources/application-test.yml` (bỏ dòng công khai) — **liệt kê và hỏi sinh viên trước khi sửa** (plan.md).
3. **Giới hạn tốc độ cho IPN: giữ không có** (P3 yêu cầu cân nhắc lại). Lý do: từ chối nhầm (`429`) một IPN thành công của đơn đã trả tiền thì VNPay chỉ gọi lại tối đa 10 lần cách 5 phút (D145), đơn có thể hết hạn trước đó; thêm bộ giới hạn buộc sửa `PublicVnpayRouteTest` ("100 lần không `429`", "không có header `X-RateLimit-Remaining`") và chọn một hạn mức mà ta không có số đo. Rủi ro còn lại (làm đầy `vnpay_ipn_logs`) đã bị chặn bởi kích thước dòng và dọn dữ liệu (D150), ghi vào hạn chế đã biết; Nginx và giới hạn theo IP ở tuần 11. Phương án đã loại: bộ giới hạn rộng (`replenishRate 50`, `burstCapacity 100`).
4. **Chỉ đường IPN lộ ra:** các đường khác của payment-service rơi vào route chung `payment-service` (có `RequestRateLimiter`) và **đòi token** theo luật mặc định của Gateway; `public-paths` chỉ thêm đúng một đường (`/api/payment-service/vnpay/ipn`, đã có); `denied-paths` đã chặn `/api/*/actuator` và `/api/*/internal` (`403`); payment-service **không có** `/internal` hay đường quản trị. Test mới: mọi đường payment-service khác không có token thì `401`.
5. **Luật vai trò** (FR-401): thêm vào `role-rules` hai dòng (`/api/payment-service/payments` và `/api/payment-service/payments/**`, vai trò `CUSTOMER`), kiểu của luật 008; kèm test cấu hình như 008 (khách `200`, chủ quán `403`, không token `401`, `/api/payment-service/vnpay/ipn` vẫn công khai). payment-service tự kiểm lại vai trò bằng `RoleInterceptor` (D149).
6. **Địa chỉ IP khách:** không đổi Gateway (D149).
7. **Không route mới** cho payment-service: `lb://payment-service` đã có; `StripPrefix=2` biến `/api/payment-service/payments/orders/61` thành `/payments/orders/61`.

## D159. Chiến lược kiểm thử, đột biến, smoke, dọn dữ liệu (điều kiện P7, P8; SC-010–SC-012; yêu cầu bắt buộc 9)

**Nguyên tắc:** quy trình gọn của `docs/cat-giam-pham-vi.md` mục 6 (một lần chạy sạch liền mạch cuối mỗi Phase; đột biến cho điểm lõi; `giai-thich-kiem-thu.md` một trang). Testcontainers PostgreSQL 16 và Kafka `apache/kafka:4.3.1` dùng chung cả JVM như 010; không cần địa chỉ công khai.

**Tầng kiểm thử:**

| Tầng | Công cụ | Nội dung |
|---|---|---|
| Thuần | JUnit | `VnpaySigner` (vectơ, thứ tự, mã hóa, rỗng); máy trạng thái mới; ánh xạ lý do hoàn; chuyển `vnp_PayDate` GMT+7; tạo `txn_ref`; `PaymentProperties` (thiếu khóa, N ≥ 1) |
| Cổng ngoài | JUnit và máy chủ HTTP giả (`com.sun.net.httpserver`, như `FakeRestaurantServer`) | `VnpayPaymentGateway.refund/queryTransaction` qua Feign: chuỗi ký gửi đi, kiểm chữ ký phản hồi, mã `00`/khác `00`, hết thời gian, không thử lại tự động |
| Dữ liệu thật | Testcontainers PostgreSQL | IPN đủ bảy trường hợp của SC-002; `apply` theo bảng D151; đua (hai IPN cùng giao dịch, hai giao dịch `SUCCESS` của hai liên kết, hủy và IPN đồng thời, `OrderCancelled` và IPN đồng thời); hoàn tiền một lần; SC-005; `V2` |
| Kafka thật | Testcontainers Kafka | payment-service phát ba loại sự kiện (khóa, thứ tự, Kafka ngừng không mất); order-service nhận ba loại (kể cả giao lại, thông điệp hỏng vào `payment-events.order-service.DLT`); đường đầy đủ IPN → `payment-events` → đơn |
| Lập lịch | `MutableClock` | ngưỡng `payment_deadline + G` và `confirm_deadline` (trước/đúng/sau), một lô, hai bản chạy song song (SC-007) |
| Gateway | `GatewayIntegrationTest` | role-rules, IPN công khai, mọi đường khác cần token, `/vnpay/return` cần token |
| Smoke | `scripts/smoke-011.ps1` | qua Gateway, service và Kafka thật (dưới) |

**Đột biến (SC-011), thủ công theo quickstart mục 5, mỗi đột biến phải làm đỏ ít nhất một test có tên ghi sẵn:**

| Mã | Đột biến | Nơi |
|---|---|---|
| M1 | bỏ kiểm chữ ký IPN | `VnpayIpnService` |
| M2 | ký không mã hóa URL | `VnpaySigner` |
| M3 | bỏ đối chiếu số tiền | `VnpayIpnService` |
| M4 | điều kiện thành công thành OR | `VnpayIpnService` |
| M5 | bỏ kiểm trùng (giao dịch không còn `PENDING`) | `PaymentResultService` |
| M6 | bỏ khóa dòng `payments` và điều kiện trạng thái | `PaymentResultService` |
| M7 | đổi mã `RspCode` một trường hợp (`02` thành `00`, `04` thành `97`, `01` thành `99`) | `VnpayIpnService` |
| M8 | IPN thất bại đổi `payments` đã `PAID` | `PaymentResultService` |
| M9 | bỏ `ON CONFLICT ... DO NOTHING` (lần một) và mệnh đề `NOT EXISTS` "từng có lệnh hoàn" (lần hai) của câu `INSERT` chống lệnh hoàn thứ hai | `RefundStore` (một tệp, một câu SQL; tasks.md T118) |
| M10 | `retry_count` đếm lệch một (3 lần thành 2 hoặc 4) | `RefundService` |
| M11 | bỏ `version = ?` (lần một) và `status = 'PENDING_PAYMENT'` (lần hai) ở câu `UPDATE` của `PAYMENT_COMPLETED` | `OrderRepository` (một tệp, một câu SQL; tasks.md T120) |
| M12 | đổi `<=` thành `<` (hoặc ngược lại) ở ngưỡng hạn, bỏ ân hạn `G`, thêm ân hạn cho `CONFIRMATION_TIMEOUT` | `OrderExpiryService` |
| M13 | bỏ `SKIP LOCKED` ở bộ lập lịch | `OrderExpiryService` |
| M14 | `PaymentCompleted` hồi sinh đơn đã hủy | `OrderPaymentService` |

**Smoke `scripts/smoke-011.ps1`** (SC-012, FR-403; mẫu `smoke-010.ps1`): không tự khởi động service, đọc khóa từ `$env:VNPAY_HASH_SECRET` (**không** có tham số hay giá trị mặc định, không in), tự ký IPN bằng HMAC-SHA512 (PowerShell, cùng thuật toán D148); các bước: V0 điều kiện (Eureka, Kafka, bảng, khóa có đặt); P1: khách thử đặt đơn VNPAY (giỏ qua API) → `PENDING_PAYMENT`; lấy liên kết (kiểm `vnp_Amount = tổng × 100`, có `vnp_SecureHash`, không in URL); đọc trạng thái; IPN thành công → `00`, trong 10 giây đơn `PENDING_CONFIRMATION`, `PAID` (SC-001); gọi lại → `02`; chữ ký sai `97`; sai số tiền `04`; sai mã `01`; đơn thứ hai IPN thất bại → `CANCELLED` `PAYMENT_FAILED`; P2: quán từ chối đơn đã trả → hoàn tiền (Mock) → `REFUNDED` cả `payments` lẫn đơn; khách hủy ở `PENDING_PAYMENT` rồi IPN muộn → `00`, hoàn ngay; P3: cần service chạy với hạn ngắn (`ORDER_PAYMENT_TIMEOUT=1m`, `ORDER_CONFIRM_TIMEOUT=1m`, `ORDER_PAYMENT_GRACE=10s`), bật bằng công tắc `-Expiry`: đơn không trả bị `PAYMENT_TIMEOUT`, đơn đã trả không xác nhận bị `CONFIRMATION_TIMEOUT` kèm hoàn tiền. Chạy ở hai chế độ (host và container, `-Gateway`/`-Eureka` giống 010). Database chỉ **đọc** và chỉ khi có `-CheckDb`; thay đổi dữ liệu đi qua API và IPN. Thoát `0` đạt, `1` có bước không đạt, `2` thiếu điều kiện.

**Dọn dữ liệu:** `scripts/clean-test-data.ps1` thêm dọn trong `payment_db` theo khách thử (`vnpay_ipn_logs` của `txn_ref` thuộc giao dịch của khách thử, `refunds`, `payment_transactions`, `payments`, `outbox_events` và `processed_events` liên quan) theo thứ tự khóa ngoại (`refunds` trước `payments`; `payment_transactions` xóa theo `ON DELETE CASCADE`), và `order_db` khi chưa dọn. Cập nhật `PaymentIntegrationTest.resetState` xóa thêm `refunds` trước `payments`, `vnpay_ipn_logs` và `outbox_events`. **Thực hiện (T125, bản thu hẹp được sinh viên duyệt 2026-12-15):** chỉ `payment_db`; **không** xóa `processed_events` và **không** dọn `order_db`; script không dừng khi có `refunds` mà cảnh báo khi còn `PENDING`; bản ghi mồ côi chỉ đếm là nghi vấn. Đã chạy thật (`ket-qua.md` mục 4).

## D160. Đối chiếu với test và script cũ; phụ thuộc và phiên bản (SC-009; yêu cầu bắt buộc 4)

**Test và script đã có buộc phải đổi khi 011 làm đúng spec (đã đọc mã, liệt kê để hỏi sinh viên trước khi sửa, SC-009):**

| Tệp | Test hoặc bước | Vì sao | Ghi chú |
|---|---|---|---|
| `order-service/.../MerchantOrderTransitionTest.java` | `completeKeepsTheOrderUnpaid` | FR-102 (đã duyệt ở clarify) | spec đã cho phép |
| `scripts/smoke-008.ps1` | bước E10 (dòng 324: `UNPAID`) | FR-102 (đã duyệt) | spec đã cho phép |
| `order-service/.../PlaceOrderFlowTest.java` | `CheckOrder.vnpayDoesNotReadTheCart` | FR-101: VNPAY không còn bị từ chối | **ngoài hai chỗ spec cho phép** |
| `order-service/.../PlaceOrderRequestValidationTest.java` | `vnpayWithAValidBodyIsNotSupported` | FR-101 | **ngoài hai chỗ spec cho phép** |
| `order-service/.../OrderStateMachineTest.java` | `exactlySixPairsOutOfFortyTwoAreValid` (dòng 69; đổi 6 thành 7 cặp) | FR-164 (khách hủy được từ `PENDING_PAYMENT`) | **ngoài hai chỗ spec cho phép** |
| `order-service/.../OrderStateMachineTest.java` | `everyPairFollowsTheTable` (tham số hóa; bảng `VALID` thêm cặp `PENDING_PAYMENT + CANCEL`) | FR-164 | bổ sung sau `/speckit-analyze` (sinh viên duyệt, tasks.md quyết định 7) |
| `order-service/.../OrderStateMachineTest.java` | `rejectAndCancelOnlyFromPendingConfirmation` (dòng 84–92; `REJECT` chỉ từ `PENDING_CONFIRMATION`, `CANCEL` từ `PENDING_CONFIRMATION` và `PENDING_PAYMENT`) | FR-164 | bổ sung sau `/speckit-analyze` (quyết định 7); được đổi tên phương thức khi tên nói sai hành vi mới, ghi tên cũ → mới ở tasks.md |
| `scripts/smoke-008.ps1` | bước E8 (VNPAY → 400) | FR-101 | **ngoài hai chỗ spec cho phép** |
| `payment-service/.../CodPaymentRulesTest.java` | `eventsOfAVnpayOrderCreateNothingAreMarkedProcessedAndWarn` | FR-150 thay quy tắc C1 của 010 | test 010 |
| `payment-service/.../SchemaMigrationTest.java` | `flywayAppliedExactlyV1Successfully` | `V2` mới (yêu cầu bắt buộc 5) | spec đã yêu cầu |
| `payment-service/.../PaymentIntegrationTest.java` | `resetState` | `refunds` có khóa ngoại tới `payments` | hỗ trợ test |
| `api-gateway/.../PublicVnpayRouteTest.java`, `MockDownstreamController.java`, `src/test/resources/application-test.yml` | tham số `/vnpay/return` | D158 điểm 2 | chỉ nếu sinh viên đồng ý bỏ đường này |

`ErrorEnvelopeTest.errorCodesAreExactlyThoseOfTheContract` **không** đổi vì `PAYMENT_METHOD_NOT_SUPPORTED` giữ trong enum (D156).

**Phụ thuộc (không có phiên bản mới nào ngoài BOM đã dùng):** payment-service thêm `spring-cloud-starter-openfeign` (BOM Spring Cloud 2025.1.4: `spring-cloud-starter-openfeign` 5.0.4, Feign 13.6.1, đã ghi ở 008 D80 và `docs/phien-ban-cong-nghe.md` mục 10) cho `VnpayApiClient`; **không** thêm Resilience4j (một đích ngoài, thử lại do bộ quét hoàn tiền, không do Feign); order-service thêm module nội bộ `event-consumer-common` (không phiên bản ngoài). Spring Boot 4.1.2, Java 21, Spring Cloud 2025.1.4, `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, Kafka broker 4.3.1, Testcontainers 2.0.5, PostgreSQL 16 không đổi. Ghi kết quả vào `docs/phien-ban-cong-nghe.md` (cây phụ thuộc `payment-service` có OpenFeign, `order-service` có `event-consumer-common`) ở bước implement, **không sửa `docs/` ở bước plan**.

**Hợp đồng `order-events` (yêu cầu bắt buộc 4):** chỉ đổi đúng một giá trị, `OrderCompleted.paymentStatus` của đơn COD từ `UNPAID` thành `PAID` (FR-103). Các điều khác mô tả trong `contracts/contract-deltas.md` là **mô tả bên nhận** (payment-service nay xử lý đơn VNPAY ở 010 mục 2) hoặc nội dung API, không đổi cấu trúc hay trường của sự kiện. **Không có thay đổi nào khác cần dừng hỏi.**

## Bảng đối chiếu điều kiện và yêu cầu

| Điều kiện / yêu cầu | Mục |
|---|---|
| P1 tài liệu VNPay, IP khách | D145, D149 |
| P2 hợp đồng `payment-events`, bộ phát | D154 |
| P3 IPN qua Gateway, `/vnpay/return` | D150, D158 |
| P4 order-service nhận `payment-events` | D155 |
| P5 máy trạng thái, đua, `SYSTEM` | D156, D157 |
| P6 migration | D152 |
| P7 kiểm thử không cần địa chỉ công khai | D159 |
| P8 cổng, vai trò, smoke, dọn dữ liệu | D158, D159 |
| Y/c 1 tài liệu VNPay | D145 |
| Y/c 2 bí mật chỉ từ biến môi trường | D146 |
| Y/c 3 ba điểm nối (tên lớp, phương thức) | D147, D151, D153 |
| Y/c 4 `order-events` chỉ đổi ở FR-103 | D160 |
| Y/c 5 số Flyway, `V2` payment | D152 |
| Y/c 6 `N` có tính lần đầu | D153 |
| Y/c 7 Gateway | D158 |
| Y/c 8 Phase | `plan.md` |
| Y/c 9 test và đột biến, smoke | D159 |
