# Feature Specification: Giao diện thanh toán VNPay cho khách hàng

**Feature Branch**: `012-giao-dien-thanh-toan`

**Created**: 2026-12-16

**Status**: Clarified (đã qua một vòng `/speckit-clarify` ngày 2026-12-16, chờ sinh viên duyệt)

**Input**: User description: "Tính năng 012: giao diện thanh toán VNPay cho khách hàng. P1: trả tiền VNPay từ lúc đặt hàng đến trang kết quả (trang thanh toán chọn COD hoặc VNPay, lấy liên kết thanh toán, chuyển sang cổng, trang giả lập Mock, trang kết quả không tin tham số vnp_). P2: đơn chờ thanh toán (hiện trong Đơn của tôi, đếm ngược hạn thanh toán, nút Thanh toán, nút Hủy đơn, các kết cục thất bại và quá hạn). P3: trạng thái thanh toán và hoàn tiền trên chi tiết đơn (đang hoàn, đã hoàn, chưa hoàn được; đơn bị hủy sau khi đã trả; thanh toán đến muộn). Giao diện thuần; chỉ làm cho web máy tính khoảng 1280px."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6, 6A (spec 012), 7.2, 7.3; `docs/frontend-quy-luat-giao-dien.md`; `specs/009-giao-dien-dat-hang-cod/` (`spec.md`, `research.md` D98–D128, `contracts/ui-routes-delta.md`, `contracts/error-messages.md`, `ket-qua.md`); `specs/011-vnpay-hoan-tien-qua-han/` (`ket-qua.md`, `contracts/payment-api.md`, `contracts/contract-deltas.md`, `research.md` D148–D160); `specs/008-order-service/contracts/order-api.md`, `common.md`; mã hiện có của `frontend/src` (`features/orders`, `features/cart`, `lib/status.ts`, `components/CountdownTimer.tsx`, `app/router.tsx`), `payment-service` (`PaymentController`, `PaymentLinkService`, `gateway/PaymentUrlBuilder`, `MockPaymentGateway`, `ipn/`) và `order-service` (`OrderStatus`, `OrderCodeGenerator`, `PlaceOrderService`); chín ảnh tham chiếu ở `docs/tham-chieu/012-thanh-toan/` (đủ cả 9 tệp, đã xem từng ảnh; nhận xét ở `docs/tham-chieu/ghi-chu.md`, mục "012 – thanh toán"). Đây là tính năng **giao diện thuần**: không đổi hợp đồng API đã có; có đúng hai thay đổi nhỏ ở backend, đã chốt ở phiên clarify: một đường nhỏ ở payment-service chỉ có ở chế độ Mock, và một trường thêm vào trả lời thanh toán (`paymentRemainingSeconds`). Spec gộp vừa; implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng để hết token giữa chừng vẫn còn P1 chạy được.

## Clarifications

### Session 2026-12-16 (mô tả đầu vào, đã chốt, không hỏi lại)

- Q: Giao diện làm cho kích thước nào? → A: **Chỉ web máy tính khoảng 1280px** như 009; bỏ qua mọi yêu cầu responsive và duyệt 390px ở `docs/frontend-quy-luat-giao-dien.md` mục 0, 3.1, 10, 11; không app native, không PWA. Ảnh duyệt chỉ chụp ở khoảng 1280px.
- Q: Ảnh tham chiếu là gì? → A: Chín ảnh 1152×864 do sinh viên tạo bằng công cụ sinh ảnh, **chỉ tham chiếu bố cục và cảm giác, không phải đặc tả**. Chữ, mã đơn (trong ảnh `DD-28491-03`; thật là `DH` + ngày + bốn chữ số), tên quán, số tiền, đường dẫn trình duyệt, dòng "Phí giao hàng (1.2 km)", dòng "Khuyến mãi", ô tìm kiếm và biểu tượng chuông ở thanh đầu đều là minh họa. Khi lệch với hợp đồng, mã thật, `docs/frontend-quy-luat-giao-dien.md` và `lib/status.ts` thì theo mã và tài liệu; giữ cấu trúc trang thanh toán và thanh đầu của 009 (không thêm dòng phí theo khoảng cách, khuyến mãi, tìm kiếm mới hay chuông). Chỗ lệch cụ thể từng ảnh: bảng "Khác với ảnh tham chiếu" và `ghi-chu.md`.
- Q: Thanh toán lại sau khi thất bại (ĐM-02)? → A: **Đã chốt không làm.** `PaymentFailed` hủy đơn ngay; không có nút "thanh toán lại" sau thất bại. Khác với việc **khách lấy liên kết mới để tiếp tục trả khi đơn còn chờ thanh toán trong hạn** (đơn chưa bị hủy), việc này có trong spec (P2).
- Q: Giỏ hàng sau khi đặt? → A: Giỏ bị xóa ngay khi đặt đơn thành công (008), nên màn thất bại và mọi chỗ khác **không được hứa "đặt lại từ giỏ hàng"**.
- Q: Các hạn? → A: hạn thanh toán X = 10 phút (mặc định), ân hạn hủy hệ thống G = 30 giây sau hạn thanh toán, hạn quán xác nhận Y = 7 phút kể từ lúc trả. Đây là giá trị cấu hình mặc định của backend; giao diện **không hằng số hóa** chúng (không viết cứng "10 phút" ở chỗ nào), chỉ hiện thời gian server cung cấp.
- Q: Sửa backend? → A: Mặc định **không**. Có đúng hai ngoại lệ, đều đã chốt ở phiên clarify bên dưới: (1) một đường nhỏ của `payment-service` chỉ tồn tại khi `PAYMENT_PROVIDER=mock`, để trang giả lập Mock hoàn tất thanh toán qua đúng luồng IPN có chữ ký sẵn có (khi `PAYMENT_PROVIDER=vnpay` đường đó không được tồn tại); (2) thêm trường `paymentRemainingSeconds` vào `GET /payments/orders/{orderId}` (chỉ thêm trường).
- Q: Bảo mật liên kết thanh toán? → A: `paymentUrl` **không được in ra nhật ký, không lưu ở bộ nhớ trình duyệt (`localStorage`, `sessionStorage`, bộ nhớ đệm truy vấn sau khi điều hướng) và không nằm trong tệp kiểm thử**. Khóa bí mật chỉ qua biến môi trường, không ghi vào tệp, không in.
- Q: Không gồm? → A: Flash Sale và trang mua Flash Sale (spec 016); nút thanh toán lại sau khi thanh toán thất bại (ĐM-02); thông báo đẩy và WebSocket; giao diện chủ quán và Admin (kể cả giao diện cho đường Admin chạy lại hoàn tiền `FAILED`, đã có ở backend); hoàn tiền một phần; responsive cho điện thoại; mã giảm giá, phí theo khoảng cách; kênh hỗ trợ khách hàng.

### Session 2026-12-16 (một vòng `/speckit-clarify`)

Sinh viên trả lời tám câu: Q2, Q4, Q5, Q6, Q7 chấp nhận đề xuất mặc định của spec; Q1, Q3, Q8 chọn như dưới đây. Mỗi mục ghi đã được áp dụng vào các yêu cầu tương ứng.

- Q: Ở chế độ Mock (`PAYMENT_PROVIDER=mock`), khách hoàn tất thanh toán thử bằng cách nào? (Q1) → A: **Phương án A.** Trang Mock ở giao diện (ảnh 02) với hai nút "Thanh toán thành công" và "Thanh toán thất bại", cộng một đường nhỏ ở payment-service **chỉ tồn tại khi `PAYMENT_PROVIDER=mock`**: nhận lệnh từ khách đang đăng nhập (chỉ cho giao dịch của chính khách), tự ký IPN và đi qua đúng luồng IPN có sẵn. Địa chỉ gốc Mock (hiện không phân giải) đổi sang trang Mock bằng biến môi trường. Một đột biến thủ công duy nhất cho điều kiện "chỉ khi mock". Đây là ngoại lệ backend thứ nhất.
- Q: Trang kết quả lấy mã đơn từ đâu? (Q2) → A: **Phương án A.** Ghi mã đơn (chỉ một số nguyên) vào `sessionStorage` ngay trước khi chuyển sang cổng; không có thì rơi về "Đơn của tôi". Không đổi backend, không dùng tham số địa chỉ.
- Q: Hạn thanh toán và thời gian còn lại cho đồng hồ đếm ngược lấy từ đâu? (Q3) → A: **Phương án C.** Thêm `paymentRemainingSeconds` (số giây còn lại đến hạn thanh toán, do server tính) vào `GET /payments/orders/{orderId}`, theo mẫu `confirmRemainingSeconds` của 008; chỉ thêm trường, không đổi hợp đồng cũ. `OrderDetail` **không** thêm hạn. Danh sách đơn gọi payment-service cho từng đơn VNPAY đang "Chờ thanh toán" có trong trang. Đây là ngoại lệ backend thứ hai.
- Q: Giới hạn thử lại `PREPARING` và giới hạn chờ IPN? (Q4) → A: **Đề xuất mặc định.** Khi `PREPARING`: thử lại theo số giây server gợi ý (mặc định 2 giây), tổng tối đa **15 giây**, rồi báo "chưa lấy được liên kết" kèm "Thử lại" và liên kết tới đơn. Ở trang kết quả: hỏi lại mỗi **2 giây**, tối đa **60 giây**, rồi báo "chưa nhận được kết quả" kèm "Kiểm tra lại".
- Q: Đơn chờ thanh toán trong "Đơn của tôi" hiện thế nào? (Q5) → A: **Phương án A.** "Tất cả" vẫn gồm đơn chờ thanh toán (server trả mọi trạng thái khi không lọc); thêm chip "Chờ thanh toán" (bảy chip). Không đổi backend.
- Q: Có nút "Thanh toán" cho đơn chờ thanh toán không? (Q6) → A: **Phương án A.** Có ở cả danh sách và chi tiết đơn (ảnh 06, 07); mỗi lần bấm lấy liên kết mới.
- Q: Lời nhắn khi lệnh hoàn `FAILED`? (Q7) → A: **Đề xuất mặc định.** "Bạn đã thanh toán {số tiền} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn {mã đơn}." Chỉ chữ, không liên kết.
- Q: Trang kết quả có được gọi thêm chi tiết đơn không? (Q8) → A: **Phương án A.** Gọi thêm `GET /orders/{orderId}` (đã có, chỉ đọc) **chỉ để hiển thị** tên quán, trạng thái đơn, lý do hủy và phân biệt "hết hạn" với "khách tự hủy". Kết quả thanh toán (thành công, thất bại, đang chờ) vẫn chỉ lấy từ `GET /payments/orders/{orderId}`. Nếu lời gọi đơn lỗi thì trang vẫn hiện kết quả thanh toán và bỏ các dòng đó. Nới nguyên văn "chỉ gọi `GET /payments/orders/{orderId}`" của mô tả đầu vào theo cách này.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Khách trả tiền VNPay từ lúc đặt hàng đến trang kết quả (Priority: P1)

Là khách hàng, ở trang đặt hàng tôi chọn "Thanh toán qua VNPay" thay vì COD, bấm đặt, được chuyển sang cổng thanh toán để trả, rồi quay về một trang kết quả cho tôi biết thanh toán đã thành công, thất bại, hết hạn, hay hệ thống còn đang chờ kết quả. COD vẫn đặt như cũ.

**Why this priority**: Đây là phần giao diện duy nhất đưa tiền vào luồng đơn hàng; không có nó thì backend VNPay (011) không dùng được từ trình duyệt và demo "từ chọn món đến trả tiền VNPay" không có. P1 tự chạy được và demo được ngay cả khi P2, P3 chưa xong.

**Independent Test**: Với dữ liệu mẫu, chế độ Mock (`PAYMENT_PROVIDER=mock`), đăng nhập bằng một tài khoản khách: thêm món vào giỏ; ở `/thanh-toan` chọn VNPay, nhập thông tin nhận hàng, bấm "Thanh toán qua VNPay · {tổng}"; trình duyệt chuyển sang trang cổng (ở chế độ Mock là trang Mock của giao diện); hoàn tất thanh toán thành công; trình duyệt về `/thanh-toan/ket-qua`, trang hiện "đang xác nhận" rồi "Thanh toán thành công" với mã đơn và số tiền đúng; đơn ở "Đơn của tôi" là "Chờ quán xác nhận". Lặp lại với thanh toán thất bại: trang kết quả hiện "Thanh toán không thành công", đơn "Đã hủy" lý do "Thanh toán thất bại", không có chữ nào hứa đặt lại từ giỏ hàng. Sửa tay các tham số `vnp_` trên địa chỉ trang kết quả (đổi `vnp_ResponseCode` sang `00` hoặc `24`) không làm nội dung trang đổi.

**Acceptance Scenarios**:

*Trang đặt hàng `/thanh-toan` (ảnh 01)*

1. **Given** giỏ hợp lệ, **When** khách mở `/thanh-toan`, **Then** khối "Phương thức thanh toán" có **hai** lựa chọn "Thanh toán khi nhận hàng (COD)" và "Thanh toán qua VNPay", **COD chọn sẵn**; mọi phần còn lại của trang (biểu mẫu nhận hàng luôn trống, khối "Đơn hàng · <tên quán>", khối "Tóm tắt đơn hàng", chỉ dẫn bước) giữ đúng như 009.
2. **Given** khách chọn COD, **When** bấm "Đặt hàng · {tổng}", **Then** hành vi **giống hệt 009** (đặt `paymentMethod` COD, sang `/don-hang/:id`); không có lời gọi nào tới payment-service.
3. **Given** khách chọn VNPay, **When** nhìn khối phương thức, **Then** lựa chọn VNPay được đánh dấu, có dòng giải thích ngắn rằng khách sẽ được chuyển sang cổng VNPay để trả và đơn phải được thanh toán trong thời hạn (không nêu số phút cố định; số phút chỉ hiện sau khi đơn tạo, ở P2); nút chính đổi thành "Thanh toán qua VNPay · {tổng từ server}"; câu dưới nút nói khách hủy được đơn khi chưa thanh toán hoặc khi quán chưa xác nhận. Đổi qua lại giữa COD và VNPay **không làm mất** nội dung biểu mẫu đã nhập.
4. **Given** khách chọn VNPay và biểu mẫu hợp lệ, **When** bấm nút chính, **Then** đơn được đặt với `paymentMethod` `VNPAY` bằng **đúng cơ chế đặt hàng của 009** (khóa chống trùng, tổng mong đợi lấy từ giỏ, mọi xử lý lỗi `PRICE_CHANGED`, `DISH_UNAVAILABLE`, `RESTAURANT_NOT_ACCEPTING_ORDERS`, `CART_EMPTY`, lỗi theo trường, 503, mất mạng, `IDEMPOTENCY_KEY_REUSED`); nút khóa và hiện trạng thái đang xử lý trong lúc chờ.
5. **Given** đơn VNPAY vừa tạo (đơn ở "Chờ thanh toán", giỏ đã xóa), **When** giao diện lấy liên kết thanh toán của **đơn vừa tạo** và server trả liên kết, **Then** giao diện ghi mã đơn (chỉ một số nguyên) vào `sessionStorage` cho trang kết quả rồi chuyển **cả trang** (cùng tab, không mở tab mới) sang liên kết đó; liên kết không được lưu hay in ở bất kỳ đâu.
6. **Given** server trả "đang chuẩn bị" (`paymentStatus` `PREPARING`, kèm số giây nên chờ), **When** giao diện nhận phản hồi đó, **Then** trang hiện trạng thái "Đang chuẩn bị liên kết thanh toán" (đơn đã tạo, kèm mã đơn), tự thử lại theo số giây server gợi ý trong một **giới hạn tổng thời gian tối đa 15 giây**; khi lấy được liên kết thì chuyển cổng như kịch bản 5; khi hết giới hạn thì hiện thông báo rõ "chưa lấy được liên kết thanh toán, đơn đã được tạo và đang chờ thanh toán" kèm nút "Thử lại" và liên kết tới đơn vừa tạo (nơi khách thanh toán tiếp được trong hạn).
7. **Given** việc lấy liên kết lỗi (đơn không còn chờ thanh toán, quá hạn, không phải đơn trả trước, cổng thanh toán chưa được cấu hình, không tìm thấy thanh toán, mất mạng, hết giờ chờ, quá nhiều yêu cầu), **When** lỗi hiện ra, **Then** có câu tiếng Việt riêng cho từng mã (FR-508), khách luôn biết **đơn đã được tạo**, có đường tới đơn đó, và nút "Thử lại" chỉ xuất hiện khi thử lại có ý nghĩa. **"Thử lại" chỉ gọi lại bước lấy liên kết của đơn đã tạo; không bao giờ đặt đơn lần hai.**
8. **Given** khách đang ở trang đặt hàng VNPay, **When** bấm nút chính nhiều lần liên tiếp hoặc nhấn Enter nhiều lần, **Then** chỉ có một đơn được tạo và chỉ một lần lấy liên kết (nút khóa suốt từ lúc đặt đến lúc trình duyệt rời trang).

*Cổng thanh toán và trang giả lập Mock (ảnh 02)*

9. **Given** `PAYMENT_PROVIDER=vnpay`, **When** trình duyệt chuyển sang cổng, **Then** khách trả trên trang của VNPay; VNPay đưa trình duyệt về địa chỉ trả về đã cấu hình (trang kết quả của giao diện), địa chỉ này cố định và không chứa mã đơn.
10. **Given** `PAYMENT_PROVIDER=mock`, **When** khách cần hoàn tất thanh toán thử, **Then** có **một cách hoàn tất thanh toán thành công và một cách hoàn tất thất bại** mà không cần VNPay thật: trang Mock của giao diện, với hai nút gọi một đường nhỏ ở payment-service chỉ tồn tại ở chế độ Mock (FR-515). Trang Mock: hiện rõ "Chế độ thử nghiệm, không trừ tiền thật"; hiện mã đơn và số tiền; có hai nút "Thanh toán thành công" và "Thanh toán thất bại" (một nút chính nổi bật, một nút phụ); khóa cả hai nút khi đang gửi; báo lỗi rõ khi không hoàn tất được; sau khi hoàn tất đưa trình duyệt về trang kết quả như cổng thật; **không tồn tại** (đường, trang) khi chạy với `PAYMENT_PROVIDER=vnpay`.

*Trang kết quả `/thanh-toan/ket-qua` (ảnh 03, 04, 05)*

11. **Given** trình duyệt quay về `/thanh-toan/ket-qua` (có hoặc không có tham số `vnp_`), **When** trang mở, **Then** trang **bỏ qua mọi tham số trên địa chỉ**, xác định đơn cần xem từ mã đơn đã ghi ở `sessionStorage` và chỉ lấy trạng thái thanh toán từ payment-service (`GET /payments/orders/{orderId}`); không hiện, không dùng giá trị `vnp_` nào (kể cả `vnp_ResponseCode`, `vnp_Amount`, `vnp_TxnRef`). Trang cần đăng nhập vai trò khách hàng như các trang khách khác.
12. **Given** chưa xác định được đơn (không có mã đơn đã ghi nhớ: mở ở tab hay trình duyệt khác, đã xóa dữ liệu trình duyệt), **When** trang mở, **Then** trang nói rõ "Không xác định được đơn cần xem kết quả" kèm nút "Xem đơn của tôi" (không đoán đơn, không hỏi server theo tham số địa chỉ).
13. **Given** thanh toán chưa có kết quả (`PENDING`, hoặc `PREPARING`), **When** trang hiện, **Then** trang hiện trạng thái "Đang xác nhận thanh toán" (vòng quay đang chờ, mã đơn, số tiền khi đã có), tự hỏi lại mỗi 2 giây, **không** gửi yêu cầu khi tab ẩn, hỏi ngay khi tab hiện lại; có nút "Xem đơn của tôi".
14. **Given** vẫn chưa có kết quả sau giới hạn thời gian chờ (60 giây), **When** hết giới hạn, **Then** trang ngừng hỏi tự động và hiện thông báo rõ "Chưa nhận được kết quả từ cổng thanh toán": nếu bạn đã thanh toán, đơn sẽ tự cập nhật; nếu chưa, đơn vẫn chờ thanh toán đến hết hạn; kèm nút "Kiểm tra lại" (hỏi lại một lần rồi chờ tiếp) và liên kết tới chi tiết đơn.
15. **Given** thanh toán thành công (`PAID`), **When** trang hiện, **Then** trang báo "Thanh toán thành công" và rằng đơn đã được gửi tới quán, đang chờ quán xác nhận; hiện mã đơn, quán, số tiền, thời điểm thanh toán (`dd/MM/yyyy HH:mm`), trạng thái đơn bằng huy hiệu; nút chính "Xem đơn hàng", liên kết "Về trang chủ". Tên quán và trạng thái đơn lấy từ `GET /orders/{orderId}` (chỉ để hiển thị, không dùng để quyết kết quả thanh toán); nếu lời gọi này lỗi thì trang vẫn hiện kết quả thanh toán và bỏ hai dòng đó.
16. **Given** thanh toán thất bại (`FAILED`), **When** trang hiện, **Then** trang báo "Thanh toán không thành công", đơn đã bị hủy và bạn không bị trừ tiền; hiện mã đơn, số tiền, trạng thái "Đã hủy", lý do "Thanh toán thất bại"; nút chính "Về trang chủ" và nút phụ "Xem đơn hàng". **Không** có nút thanh toán lại, **không** có câu "đặt lại từ giỏ hàng".
17. **Given** liên kết hết hạn mà chưa trả (đơn bị hủy do quá hạn thanh toán), **When** trang hiện, **Then** trang báo "Đơn đã quá hạn thanh toán và bị hủy", nói rõ không có khoản nào được ghi nhận nếu thanh toán chưa thành công; nút chính "Về trang chủ", nút phụ "Xem đơn hàng". Phân biệt "hết hạn" với "khách tự hủy" và với thất bại theo lý do hủy của đơn (từ `GET /orders/{orderId}`) cùng dữ liệu thanh toán; nếu chưa đọc được đơn thì hiện "Đơn đã bị hủy" chung, không đoán lý do.
18. **Given** trang kết quả gặp lỗi (mạng, hết giờ, 5xx, quá nhiều yêu cầu), **When** lỗi hiện ra, **Then** có thông báo cụ thể và nút "Thử lại"; `404 PAYMENT_NOT_FOUND` (thanh toán của khách khác) hiện "Không tìm thấy thanh toán của đơn này" kèm nút về "Đơn của tôi".
19. **Given** thanh toán đã có kết quả cuối, **When** khách tải lại trang kết quả, **Then** vẫn thấy cùng kết quả (không phụ thuộc vào việc đã vào trang từ cổng hay chưa).

---

### User Story 2 - Đơn chờ thanh toán: thấy, đếm ngược, thanh toán tiếp hoặc hủy (Priority: P2)

Là khách hàng, đơn VNPay chưa trả của tôi hiện trong "Đơn của tôi" và ở trang chi tiết với nhãn "Chờ thanh toán" kèm đồng hồ đếm ngược đến hạn; tôi bấm "Thanh toán" để lấy liên kết mới và trả tiếp trong hạn (ví dụ sau khi lỡ đóng cổng), hoặc bấm "Hủy đơn"; khi hết hạn nút thanh toán biến mất và đơn tự chuyển sang "Đã hủy" với lý do "Quá hạn thanh toán".

**Why this priority**: Khép kín các trường hợp khách không trả liền (đóng cổng, bấm Back, đổi ý). Phụ thuộc P1 (cần có đơn VNPAY chờ thanh toán), kiểm độc lập được với đơn tạo bằng API.

**Independent Test**: Đặt một đơn VNPay rồi đóng tab cổng giữa chừng. `/don-hang`: đơn hiện huy hiệu "Chờ thanh toán", đồng hồ đếm ngược giảm dần, nút "Thanh toán" và "Hủy đơn". Bấm "Thanh toán": trình duyệt chuyển sang cổng (liên kết mới); trả thành công thì trang kết quả báo thành công. Đặt đơn khác, bấm "Hủy đơn" và xác nhận: đơn "Đã hủy", lý do "Bạn đã hủy đơn". Đặt đơn thứ ba và để quá hạn: đồng hồ về 0, nút "Thanh toán" biến mất, trong khoảng ân hạn đơn tự chuyển "Đã hủy" lý do "Quá hạn thanh toán" mà không cần bấm gì.

**Acceptance Scenarios**:

*Danh sách `/don-hang` (ảnh 06)*

1. **Given** khách có đơn VNPAY ở "Chờ thanh toán", **When** mở `/don-hang`, **Then** đơn hiện trong danh sách với huy hiệu "Chờ thanh toán" (nhãn từ nguồn chuẩn nhãn), được làm nổi bật hơn các đơn khác; có chip lọc "Chờ thanh toán" (chip thứ bảy); "Tất cả" vẫn gồm cả đơn chờ thanh toán.
2. **Given** đơn chờ thanh toán trong danh sách, **When** nhìn hàng đó, **Then** hàng có đồng hồ đếm ngược đến hạn thanh toán (lấy từ payment-service: số giây còn lại `paymentRemainingSeconds` do server tính), nút chính "Thanh toán" và nút phụ "Hủy đơn"; vẫn có cách mở chi tiết đơn (bấm tên quán hoặc mã đơn). Các hàng đơn khác giữ như 009. Giao diện chỉ hỏi payment-service cho các đơn VNPAY đang "Chờ thanh toán" **có trong trang đang xem** (không hỏi cho đơn COD hay đơn đã xong).
3. **Given** đồng hồ của một hàng về 0, **When** hết hạn, **Then** hàng chuyển sang trạng thái "Đã quá hạn thanh toán, đơn sắp tự hủy", nút "Thanh toán" ẩn, "Hủy đơn" vẫn dùng được cho tới khi server hủy.

*Chi tiết `/don-hang/:id` (ảnh 07)*

4. **Given** khách mở đơn VNPAY ở "Chờ thanh toán", **When** trang tải xong, **Then** phần trạng thái hiện huy hiệu "Chờ thanh toán", đồng hồ đếm ngược dạng lớn `mm:ss` kèm câu "Hết thời gian này đơn sẽ tự động hủy", nút phụ "Hủy đơn" và nút chính "Thanh toán {tổng từ server}"; tiến trình đơn có thêm bước "Chờ thanh toán" (trước "Chờ quán xác nhận") nổi bật là bước hiện tại. Cấu trúc trang chi tiết của 009 giữ nguyên (xem bảng "Khác với ảnh").
5. **Given** đơn chờ thanh toán, **When** khách bấm "Thanh toán", **Then** giao diện lấy liên kết mới cho đơn đó (mỗi lần bấm là một giao dịch mới ở backend), ghi mã đơn vào `sessionStorage` cho trang kết quả và chuyển sang cổng như P1 kịch bản 5; xử lý "đang chuẩn bị" và các lỗi như P1 kịch bản 6, 7. Nút khóa từ lúc bấm đến lúc trình duyệt rời trang; giao diện **không bao giờ tự lấy liên kết** khi chỉ mở hay làm mới trang, và không mở cổng ở tab mới.
6. **Given** đơn không còn chờ thanh toán lúc bấm (đã trả, đã hủy, quá hạn), **When** server từ chối lấy liên kết, **Then** hiện câu tương ứng, nút "Thanh toán" biến mất và trang làm mới trạng thái đơn.
7. **Given** khách bấm "Hủy đơn" ở đơn chờ thanh toán, **When** hộp thoại xác nhận mở, **Then** hộp thoại có lời nhắc đúng cho trường hợp này (đơn chưa thanh toán nên hủy được; **nếu khách đã trả ở cổng thì tiền sẽ được hoàn lại**), ô lý do tùy chọn và hai nút; đồng ý thì đơn "Đã hủy" với "Bạn đã hủy đơn", nút thanh toán biến mất, có thông báo ngắn "Đã hủy đơn".
8. **Given** đơn chờ thanh toán đang mở, **When** trang giữ mở, **Then** trạng thái đơn tự làm mới như 009 (5 giây, dừng ở trạng thái cuối, không gửi khi tab ẩn); khi khách trả ở tab khác hoặc IPN đến thì trang tự chuyển sang "Chờ quán xác nhận" và đồng hồ biến mất.
9. **Given** đơn bị hủy vì thanh toán thất bại hoặc quá hạn, **When** khách xem chi tiết, **Then** huy hiệu "Đã hủy" và lý do bằng nhãn sẵn có ("Thanh toán thất bại", "Quá hạn thanh toán"); không có đồng hồ, không có nút "Thanh toán", không có nút "Hủy đơn"; câu nói về tiền dựa trên dữ liệu thanh toán (chưa nhận thanh toán nào thì nói "chưa bị trừ tiền"; đã nhận mà đơn đã hủy thì thuộc P3).
10. **Given** khách mở `/don-hang/:id` của đơn COD, **When** trang hiện, **Then** không có đồng hồ thanh toán, nút "Thanh toán" hay lời gọi payment-service nào (giữ như 009).

---

### User Story 3 - Trạng thái thanh toán và hoàn tiền trên chi tiết đơn (Priority: P3)

Là khách hàng đã trả tiền VNPay mà đơn bị hủy (tôi hủy, quán từ chối, quán không xác nhận kịp, hoặc tiền về sau khi đơn đã bị hủy), tôi thấy trên chi tiết đơn tiền của tôi đang ở đâu: đang hoàn, đã hoàn, hay chưa hoàn được và cần người vận hành xử lý.

**Why this priority**: Tiền là chỗ khách lo nhất; backend (011) đã hoàn tiền tự động, giao diện cần nói đúng thực tế để khách không phải đoán. Phụ thuộc P1, P2; kiểm độc lập được với đơn tạo bằng API và Mock.

**Independent Test**: Dùng Mock và script giả lập IPN: (a) đơn VNPAY đã trả, quán từ chối → chi tiết đơn có khối "Hoàn tiền" "Đang hoàn tiền" rồi "Đã hoàn tiền" (Mock chế độ chấp nhận hoàn); (b) Mock chế độ từ chối hoàn, chờ hết số lần thử → khối "Chưa hoàn được" với lời nhắn giữ mã đơn, **không có liên kết hỗ trợ**; (c) đơn chờ thanh toán bị hủy rồi IPN thành công tới muộn → đơn "Đã hủy" mà vẫn có khối hoàn tiền; (d) đơn COD hủy → không có khối hoàn tiền, không gọi payment-service.

**Acceptance Scenarios**:

1. **Given** đơn VNPAY (mọi trạng thái), **When** khách xem chi tiết, **Then** phần "Món đã đặt" hiện phương thức "VNPay" cùng trạng thái thanh toán của đơn bằng nhãn sẵn có: "Chưa thanh toán", "Đã thanh toán", "Đã hoàn tiền" (đơn COD giữ quy tắc 009: chỉ hiện phương thức).
2. **Given** đơn VNPAY ở "Đã hủy" mà tiền đã được nhận (khách hủy, quán từ chối, quán không xác nhận kịp, hoặc thanh toán đến muộn), **When** khách xem chi tiết, **Then** ngoài khối lý do hủy (ảnh 08, 09: huy hiệu "Đã hủy" cùng lý do bằng nhãn sẵn có), có khối **"Hoàn tiền"** nằm ngay dưới, hiện số tiền (từ server) và trạng thái hoàn tiền bằng huy hiệu: "Đang hoàn tiền", "Đã hoàn tiền" hoặc "Chưa hoàn được", kèm lời giải thích tương ứng bên dưới.
3. **Given** lệnh hoàn đang xử lý (hoặc đơn đã hủy, tiền đã nhận, chưa có lệnh hoàn), **When** khối "Hoàn tiền" hiện, **Then** huy hiệu "Đang hoàn tiền" và lời nói hệ thống đang gửi yêu cầu hoàn tiền về phương thức đã trả; **không hứa một khoảng thời gian cụ thể** mà hệ thống không bảo đảm.
4. **Given** lệnh hoàn thành công, **When** khối hiện, **Then** huy hiệu "Đã hoàn tiền" (cùng tông với nhãn thanh toán "Đã hoàn tiền") và lời nói yêu cầu hoàn tiền đã được cổng thanh toán chấp nhận; thời điểm tiền về tài khoản tùy ngân hàng, giao diện không hứa.
5. **Given** lệnh hoàn thất bại sau mọi lần thử (`FAILED`: tiền đã nhận nhưng chưa hoàn), **When** khối hiện, **Then** huy hiệu "Chưa hoàn được" (tông lỗi) và lời nhắn bằng lời dễ hiểu: bạn đã thanh toán nhưng hệ thống chưa hoàn được tiền tự động, đơn đang chờ người vận hành xử lý thủ công, hãy giữ lại mã đơn (nêu mã đơn); **không có liên kết "Liên hệ hỗ trợ"** hay bất kỳ liên kết, số điện thoại, địa chỉ hỗ trợ nào (hệ thống chưa có kênh hỗ trợ); chỉ chữ. Lời nhắn chính xác: "Bạn đã thanh toán {số tiền} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn {mã đơn}."
6. **Given** khối "Hoàn tiền" đang ở "Đang hoàn tiền", **When** khách để trang mở (kể cả khi đơn đã ở trạng thái cuối "Đã hủy"), **Then** phần hoàn tiền tiếp tục tự làm mới cùng nhịp 5 giây của 009 cho tới khi lệnh hoàn ở trạng thái cuối (đã hoàn hoặc chưa hoàn được), không gửi khi tab ẩn; sau đó ngừng.
7. **Given** đơn VNPAY bị hủy mà **chưa nhận được thanh toán nào** (quá hạn, thất bại, khách hủy khi chưa trả), **When** khách xem chi tiết, **Then** **không** có khối "Hoàn tiền"; câu về tiền (nếu có) nói "chưa bị trừ tiền" chỉ khi dữ liệu thanh toán xác nhận chưa có khoản nào được nhận.
8. **Given** tiền đến muộn (thanh toán thành công được ghi nhận sau khi đơn đã bị hủy), **When** khách xem chi tiết, **Then** đơn vẫn "Đã hủy" với lý do hủy ban đầu, và khối "Hoàn tiền" hiện như kịch bản 2–5 (hệ thống hoàn lại khoản này); khối nói rõ đơn đã bị hủy trước khi nhận thanh toán nên tiền được hoàn lại.
9. **Given** đơn VNPAY, **When** tiến trình đơn hiện, **Then** có bước "Đã thanh toán" kèm thời điểm giữa "Chờ thanh toán" và "Chờ quán xác nhận"; với đơn đã hủy sau khi trả, các bước đã qua (kể cả "Đã thanh toán") vẫn hiện kèm giờ như 009.
10. **Given** đơn COD ở mọi trạng thái (kể cả hủy), **When** khách xem chi tiết, **Then** không có khối "Hoàn tiền" và không có lời gọi payment-service.
11. **Given** lỗi khi lấy dữ liệu thanh toán/hoàn tiền (mạng, 5xx), **When** trang hiện, **Then** phần còn lại của chi tiết đơn vẫn dùng được; khối hoàn tiền hiện thông báo nhỏ "Chưa tải được thông tin hoàn tiền, sẽ thử lại" (không nói nhầm là chưa hoàn).

---

### Edge Cases

- **Khách bấm Back hoặc đóng tab cổng giữa chừng:** không có IPN, đơn vẫn "Chờ thanh toán" đến hạn (+ ân hạn) rồi tự hủy; khách thanh toán tiếp từ "Đơn của tôi" (P2) trong hạn. Nếu khách bấm hủy ngay tại cổng thì VNPay gửi IPN thất bại và đơn bị hủy ngay (thất bại, ĐM-02).
- **IPN đến trễ:** trang kết quả chờ và hỏi lại trong giới hạn 60 giây; hết giới hạn thì thông báo chung (kịch bản US1-14), không đoán kết quả.
- **IPN thành công đến sau khi đơn đã bị hủy (quá hạn + ân hạn, hoặc khách hủy):** thuộc P3: đơn vẫn "Đã hủy", có khối hoàn tiền.
- **Lấy liên kết nhiều lần (bấm "Thanh toán" lại, hai tab, thử lại sau lỗi):** mỗi lần thành công là một giao dịch mới ở backend (FR-121 của 011); giao diện khóa nút trong lúc chờ và đến khi rời trang, không tự lấy liên kết khi chưa có thao tác của khách, không mở tab mới. **Hạn chế còn lại:** nếu khách trả thành công ở hai liên kết khác nhau, VNPay có thể trừ tiền hai lần trong khi hệ thống chỉ ghi nhận một (011 ghi cảnh báo, không tự hoàn); giao diện không giải quyết được (Assumptions 5).
- **Hai tab cùng ở trang chờ thanh toán:** cả hai tự làm mới; khi một tab trả xong, tab kia chuyển theo trong khoảng một chu kỳ.
- **Trang kết quả khi không có mã đơn ghi nhớ** (tab khác, trình duyệt khác, dữ liệu trình duyệt bị xóa): nói rõ không xác định được đơn, dẫn tới "Đơn của tôi"; không đoán, không dùng tham số địa chỉ.
- **Mã đơn ghi nhớ là của một lần thanh toán cũ:** trang kết quả luôn hiện mã đơn và số tiền để khách nhận ra mình đang xem đơn nào; mã đơn ghi nhớ được ghi lại mỗi lần chuyển sang cổng (đè giá trị cũ).
- **Mã đơn ghi nhớ không thuộc khách đang đăng nhập** (đổi tài khoản trong cùng tab): server trả `404 PAYMENT_NOT_FOUND`, trang hiện "Không tìm thấy thanh toán của đơn này"; không lộ dữ liệu của khách khác.
- **Phiên đăng nhập hết hạn trong lúc khách ở cổng:** cơ chế làm mới phiên của 003 xử lý trong im lặng; thất bại thì chuyển sang đăng nhập rồi quay về `/thanh-toan/ket-qua`; mã đơn ghi nhớ vẫn còn nên trang tiếp tục.
- **Tham số `vnp_` giả mạo hoặc sửa tay trên trang kết quả:** bị bỏ qua hoàn toàn; kết quả hiển thị chỉ đến từ payment-service.
- **Thanh toán đã ghi nhận nhưng đơn chưa kịp chuyển "Chờ quán xác nhận"** (sự kiện đến sau vài giây): trang kết quả báo đã nhận thanh toán và nói đơn đang được chuyển tới quán; chi tiết đơn tự cập nhật qua làm mới 5 giây; trạng thái đơn chỉ lấy từ `GET /orders/{orderId}`, trang không tự suy ra trạng thái đơn từ kết quả thanh toán.
- **Đơn VNPAY chưa có bản ghi thanh toán** (đang chuẩn bị): không phải lỗi, xử lý bằng trạng thái "đang chuẩn bị" và giới hạn thử lại; sau giới hạn thì thông báo, đơn vẫn nằm ở "Đơn của tôi".
- **Mất mạng ngay sau khi đơn được tạo, trước khi lấy được liên kết:** khách thấy rõ đơn đã tạo, có "Thử lại" (chỉ bước lấy liên kết) và liên kết tới đơn; không đặt đơn lần hai; khóa chống trùng của 009 vẫn bảo vệ việc đặt.
- **`503 PAYMENT_NOT_CONFIGURED`:** hiện "Cổng thanh toán chưa sẵn sàng"; đơn vẫn chờ thanh toán và khách hủy được.
- **Hết hạn đúng lúc khách bấm "Thanh toán":** server trả `PAYMENT_EXPIRED` hoặc `PAYMENT_NOT_PENDING`; hiện câu tương ứng, ẩn nút, làm mới đơn.
- **Khách hủy đúng lúc IPN thành công đến:** server quyết định bên thắng; nếu hủy thắng thì tiền được hoàn (P3); lỗi `409` khi hủy hiện đúng thông điệp server như 009.
- **Lệnh hoàn `FAILED` sau đó được Admin chạy lại thành công:** khối hoàn tiền chuyển "Đã hoàn tiền" ở lần làm mới kế tiếp (nếu trang đang mở) hoặc lần mở sau; giao diện không có gì để Admin thao tác.
- **Đơn đã hủy, tiền đã nhận, chưa có lệnh hoàn trong khoảnh khắc đầu:** hiện "Đang hoàn tiền" (không hiện "chưa hoàn").
- **Đơn Flash Sale ở "Chờ thanh toán"** (spec 013–016 chưa làm): nếu gặp thì dùng đúng giao diện của đơn VNPAY thường; không có xử lý riêng.
- **Chế độ Mock và chế độ VNPay thật cho cùng một giao diện:** trang kết quả, đơn chờ thanh toán và hoàn tiền hoạt động như nhau ở hai chế độ; chỉ khác nơi khách trả.

## Requirements *(mandatory)*

### Functional Requirements

**Chung**

- **FR-501**: Mọi trang mới và mọi phần mới của trang cũ nằm trong khung khách hiện có, thiết kế cho chiều rộng khoảng 1280px; thanh đầu và chân trang giữ như 009 (không thêm tìm kiếm mới, chuông, dòng phí theo khoảng cách hay khuyến mãi).
- **FR-502**: Mỗi trang và mỗi khối dữ liệu độc lập có đủ bốn trạng thái theo `docs/frontend-quy-luat-giao-dien.md` mục 1.2: đang tải, rỗng (nếu áp dụng), lỗi (thông báo cụ thể và "Thử lại"), có dữ liệu. Các trạng thái riêng của tính năng (đang chuẩn bị liên kết, đang chờ xác nhận, chờ quá giới hạn, hết hạn, đang hoàn tiền, chưa hoàn được) đều có chữ và hình nhìn thấy được.
- **FR-503**: Mọi chữ trên giao diện bằng tiếng Việt, ngắn, đời thường; nhãn trạng thái, nhãn hoàn tiền, lý do hủy, phương thức thanh toán lấy từ **một nguồn chuẩn nhãn** (`lib/status.ts`); nhãn nào chưa có (trạng thái hoàn tiền) thì thêm vào nguồn đó, không đặt nhãn tại chỗ.
- **FR-504**: Tiền hiển thị dạng `45.000₫`; thời gian hiển thị theo giờ Việt Nam `dd/MM/yyyy HH:mm` (hoặc `HH:mm` ở mốc tiến trình). Giao diện **không tính tiền**: mọi số tiền lấy nguyên từ server; giao diện **không dùng giờ máy khách** để quyết định hạn hay thời gian còn lại (thời gian còn lại lấy từ `paymentRemainingSeconds` do server tính).
- **FR-505**: Mọi nút gửi yêu cầu ghi hoặc lấy liên kết (đặt hàng VNPay, Thanh toán, Hủy đơn, thử lại, hai nút của trang Mock) bị khóa trong lúc chờ phản hồi; thao tác bằng bàn phím được và có nhãn truy cập.
- **FR-506**: Lỗi từ server luôn được hiển thị cho người dùng bằng câu tiếng Việt cụ thể; không có chỗ nào nuốt lỗi hoặc chỉ hiện câu chung khi mã lỗi đã biết.
- **FR-507**: Giao diện **không bao giờ hứa điều hệ thống không làm**: không "đặt lại từ giỏ hàng", không nút thanh toán lại sau thất bại, không liên kết hay kênh hỗ trợ, không hứa thời gian hoàn tiền cụ thể, không nêu số phút của hạn thanh toán trước khi server cho biết.
- **FR-508**: Nhãn tiếng Việt cho các mã lỗi mới của payment-service: `PAYMENT_NOT_ONLINE` (đơn này không trả trước, không có gì để thanh toán), `PAYMENT_NOT_PENDING` (đơn không còn chờ thanh toán: đã trả, đã hủy hoặc đã xong), `PAYMENT_EXPIRED` (quá hạn thanh toán), `PAYMENT_NOT_CONFIGURED` (cổng thanh toán chưa sẵn sàng, thử lại sau; đơn vẫn chờ), `PAYMENT_NOT_FOUND` (không tìm thấy thanh toán của đơn này). Mã lạ rơi về câu chung của 003; mạng, hết giờ, 429, 5xx dùng câu sẵn có. Câu chính xác ghi ở `contracts/` của plan; kiểm thử theo mã, không theo câu.
- **FR-509**: Việc chặn trang theo vai trò dùng lại cơ chế của 009 (`RequireAuth`, `RequireRole` khách hàng); `/thanh-toan/ket-qua` thuộc nhóm trang cần đăng nhập của khách hàng, có quay lại sau đăng nhập.

**P1 – Trả tiền VNPay đến trang kết quả**

- **FR-511**: Trang `/thanh-toan` cho chọn **COD** hoặc **VNPay**, COD chọn sẵn; chọn COD giữ nguyên hành vi 009; chọn VNPay đổi nút chính thành "Thanh toán qua VNPay · {tổng từ server}", đổi dòng giải thích dưới nút (FR-507), và không làm mất nội dung biểu mẫu. Mọi quy tắc của 009 (khóa chống trùng, tổng mong đợi, hộp thoại giá đổi và món bị loại, lỗi theo trường, thử lại cùng khóa) áp dụng nguyên cho đơn VNPAY; thân yêu cầu thêm `paymentMethod` `VNPAY` và khóa chống trùng được chọn theo thân đầy đủ (đổi phương thức thì là yêu cầu khác, khóa mới).
- **FR-512**: Sau khi đơn VNPAY được tạo (kể cả khi server trả lại đơn đã tạo bằng cùng khóa), giao diện lấy liên kết thanh toán cho đơn đó. Phản hồi "có liên kết" → ghi mã đơn vào `sessionStorage` và chuyển cả trang tới liên kết. Phản hồi "đang chuẩn bị" → thử lại theo số giây server gợi ý (mặc định 2 giây) trong giới hạn tổng 15 giây, có thông báo rõ khi hết giới hạn. Mọi lỗi → FR-508. Giữa các bước, khách luôn nhìn thấy đơn đã được tạo và có đường tới đơn; "Thử lại" chỉ lặp lại bước lấy liên kết (không đặt đơn lần hai).
- **FR-513**: Liên kết thanh toán (`paymentUrl`) chỉ tồn tại trong bộ nhớ của lời gọi hiện tại đến khi trình duyệt được chuyển đi; **không** ghi vào nhật ký, `localStorage`, `sessionStorage`, bộ nhớ đệm truy vấn giữ lại, trạng thái định tuyến, địa chỉ trang, hay tệp kiểm thử (dùng giá trị giả không phải liên kết thật).
- **FR-514**: Chỉ khi chọn VNPay mới gọi payment-service; đơn COD không có lời gọi nào tới payment-service ở bất kỳ trang nào.
- **FR-515**: Chế độ Mock (`PAYMENT_PROVIDER=mock`) phải có cách hoàn tất thanh toán **thành công** và **thất bại** để kiểm thử và demo toàn luồng, đi qua đúng luồng IPN có chữ ký sẵn có của payment-service (giao diện không bao giờ giữ hay biết khóa ký). Cách làm: trang Mock của giao diện cộng một đường nhỏ ở payment-service, nhận lệnh "thành công" hoặc "thất bại" từ khách đang đăng nhập (chỉ cho giao dịch của chính khách) rồi tự ký IPN và đi qua luồng IPN có sẵn; đường đó chỉ tồn tại khi `PAYMENT_PROVIDER=mock`; khi `PAYMENT_PROVIDER=vnpay` thì đường đó (và trang Mock) không tồn tại; có kiểm thử và một đột biến thủ công cho điều kiện này.
- **FR-516**: Trang `/thanh-toan/ket-qua` xác định đơn cần xem từ mã đơn ở `sessionStorage` (chỉ một số nguyên; mỗi lần chuyển sang cổng ghi đè giá trị cũ); **không đọc, không hiển thị, không gửi đi bất kỳ tham số `vnp_`** nào trên địa chỉ; chỉ dùng `GET /payments/orders/{orderId}` để biết kết quả thanh toán; `GET /orders/{orderId}` chỉ được gọi thêm để hiển thị tên quán, trạng thái đơn, lý do hủy (không quyết kết quả thanh toán). Không xác định được đơn → trạng thái nói rõ + nút "Xem đơn của tôi".
- **FR-517**: Trang kết quả hiện đúng một trong các trạng thái sau, suy từ dữ liệu thanh toán: **đang xác nhận** (`PENDING`, `PREPARING`), **thành công** (`PAID`), **thất bại** (`FAILED`), **hết hạn / đã hủy** (`CANCELLED`, phân biệt hết hạn với khách tự hủy theo lý do hủy của đơn), cùng **chờ quá giới hạn**, **lỗi tải** và **không tìm thấy**. Nếu dữ liệu cho thấy đã có lệnh hoàn hoặc đã hoàn tiền (`REFUNDED`), trang nói đã nhận thanh toán nhưng đơn đã bị hủy và dẫn tới chi tiết đơn (P3), không báo "thành công".
- **FR-518**: Ở trạng thái "đang xác nhận", trang hỏi lại theo nhịp và giới hạn thời gian (hỏi lại mỗi 2 giây, tối đa 60 giây); không gửi khi tab ẩn, hỏi ngay một lần khi tab hiện lại; có nút "Kiểm tra lại" sau khi hết giới hạn; nhịp hỏi thấp hơn nhiều giới hạn tốc độ của hệ thống.
- **FR-519**: Mọi trạng thái của trang kết quả luôn hiện mã đơn và số tiền (khi dữ liệu có) và nút đi tiếp: "Xem đơn hàng" / "Xem đơn của tôi" / "Về trang chủ" theo bảng ở US1 (ảnh 03, 04, 05); mỗi màn hình có đúng một hành động chính nổi bật.
- **FR-520**: Màn thất bại không có nút "thanh toán lại" (ĐM-02) và không có câu hứa đặt lại từ giỏ hàng; màn hết hạn không có nút thanh toán.

**P2 – Đơn chờ thanh toán**

- **FR-531**: "Đơn của tôi" và chi tiết đơn hiển thị đơn VNPAY ở `PENDING_PAYMENT` với nhãn "Chờ thanh toán" từ nguồn chuẩn; bộ lọc trạng thái nhìn thấy được đơn chờ thanh toán (chip "Chờ thanh toán" thêm vào bộ chip hiện có; "Tất cả" vẫn gồm đơn chờ thanh toán); đơn ở "Chờ thanh toán" được làm nổi bật trong danh sách.
- **FR-532**: Đếm ngược hạn thanh toán lấy **hạn thanh toán từ payment-service**, không từ đơn COD, không từ giờ máy khách; thời gian còn lại là `paymentRemainingSeconds` do server tính (FR-572). Hiện ở hàng của danh sách và ở phần trạng thái của chi tiết; hết hạn thì nói rõ và ẩn nút "Thanh toán". Giao diện chỉ hỏi payment-service cho đơn VNPAY đang "Chờ thanh toán" trong trang đang xem.
- **FR-533**: Nút "Thanh toán" (ở cả danh sách và chi tiết đơn) chỉ hiện khi đơn VNPAY đang "Chờ thanh toán" và chưa quá hạn; bấm thì lấy liên kết mới, ghi nhớ mã đơn, chuyển cổng theo FR-512, FR-513. Giao diện không tự lấy liên kết khi chưa có thao tác của khách và không mở cổng ở tab mới. Mỗi lần bấm là một giao dịch mới ở backend (FR-121 của 011), nút khóa trong lúc chờ và đến khi rời trang.
- **FR-534**: Nút "Hủy đơn" hiện cho đơn "Chờ thanh toán" **và** "Chờ quán xác nhận"; hộp thoại xác nhận có lời nhắc đúng theo từng trạng thái (ở "Chờ thanh toán": đã trả ở cổng thì tiền được hoàn lại; câu "Quán chưa xác nhận nên bạn vẫn hủy được" của 009 chỉ dùng cho "Chờ quán xác nhận"); lỗi `409` hiện đúng thông điệp của server và tải lại đơn.
- **FR-535**: Tiến trình đơn VNPAY có bước "Chờ thanh toán" trước "Chờ quán xác nhận" và bước "Đã thanh toán" sau khi trả (kèm giờ); tiến trình đơn COD giữ nguyên 009. Đơn bị hủy vì thanh toán thất bại hoặc quá hạn hiện khối hủy với nhãn lý do sẵn có.
- **FR-536**: Đơn quá hạn: đồng hồ về 0 thì hiện "Đã quá hạn thanh toán, đơn sắp tự hủy" và ẩn nút "Thanh toán"; trang tiếp tục làm mới (nhịp 5 giây của 009) cho đến khi server hủy đơn (sau ân hạn) và hiện "Đã hủy" / "Quá hạn thanh toán", không cần khách thao tác.
- **FR-537**: Trạng thái đơn ở chi tiết tự làm mới theo 009 (5 giây khi đơn chưa ở trạng thái cuối, dừng khi tab ẩn, làm mới ngay khi tab hiện lại); đơn "Chờ thanh toán" thuộc nhóm "chưa ở trạng thái cuối".

**P3 – Thanh toán và hoàn tiền trên chi tiết đơn**

- **FR-551**: Chi tiết đơn VNPAY hiện phương thức và trạng thái thanh toán của đơn bằng nhãn sẵn có (Chưa thanh toán, Đã thanh toán, Đã hoàn tiền); đơn COD giữ quy tắc 009.
- **FR-552**: Với đơn VNPAY, chi tiết đơn lấy thêm trạng thái thanh toán và lệnh hoàn gần nhất từ payment-service. Khối "Hoàn tiền" hiện khi đơn đã hủy mà thanh toán đã được nhận (đơn bị hủy sau khi đã trả; thanh toán đến muộn), gồm số tiền từ server, huy hiệu trạng thái hoàn tiền và lời giải thích theo US3 kịch bản 3–5; không hiện khi chưa nhận thanh toán nào.
- **FR-553**: Ba trạng thái hoàn tiền hiển thị: "Đang hoàn tiền" (lệnh đang xử lý, hoặc đã hủy + đã nhận tiền + chưa có lệnh), "Đã hoàn tiền" (lệnh thành công), "Chưa hoàn được" (lệnh `FAILED`: tiền đã nhận nhưng chưa hoàn, cần người vận hành xử lý). Lời nhắn "Chưa hoàn được" nói bằng lời dễ hiểu, yêu cầu khách giữ lại mã đơn, **không có liên kết hỗ trợ**; lời nhắn chính xác ở US3 kịch bản 5.
- **FR-554**: Phần hoàn tiền tiếp tục tự làm mới (nhịp 5 giây, dừng khi tab ẩn) cho đến khi lệnh hoàn ở trạng thái cuối, kể cả khi đơn đã ở trạng thái cuối; lỗi tải phần này không làm hỏng phần còn lại của chi tiết đơn và không nói nhầm là chưa hoàn (US3 kịch bản 11).
- **FR-555**: Đơn COD không bao giờ gọi payment-service và không có khối hoàn tiền.

**Ràng buộc chung**

- **FR-571**: Không thêm gói npm; không thêm trang ngoài danh sách ở "Điều kiện cho plan"; không đổi hợp đồng đã có của 008, 009, 010, 011 và ba việc củng cố sau 011. Mọi lời gọi đi qua lớp gọi API duy nhất (Axios) của giao diện.
- **FR-572**: Không thay đổi backend, Gateway hay database, **trừ** đúng hai thay đổi nhỏ đã chốt: (1) đường nhỏ ở payment-service chỉ tồn tại khi `PAYMENT_PROVIDER=mock` (FR-515); (2) thêm trường `paymentRemainingSeconds` (số giây còn lại đến hạn thanh toán, do server tính; chỉ thêm, không đổi trường cũ) vào `GET /payments/orders/{orderId}` theo mẫu `confirmRemainingSeconds` của 008. Cả hai được liệt kê trong `plan.md`, có hợp đồng và kiểm thử; không đổi `OrderDetail`, Gateway hay database.
- **FR-573**: Kiểm thử và bản build hiện có của giao diện (542 test, lint 0 lỗi, build đạt ở 2026-12-16) vẫn xanh; logic mới có kiểm thử tự động: ánh xạ mã lỗi thanh toán, quyết định trạng thái trang kết quả từ dữ liệu thanh toán (kể cả bỏ qua `vnp_`), giới hạn thử lại và giới hạn chờ, hiển thị đếm ngược, quyết định hiện khối hoàn tiền và nút "Thanh toán"/"Hủy đơn", không lưu liên kết.

### Khác với ảnh tham chiếu (có chủ đích)

| Ảnh | Trong ảnh | Trong spec | Lý do |
|---|---|---|---|
| 01 | Thông tin giao hàng là bản tóm tắt chỉ đọc (tên, số điện thoại, địa chỉ lưu sẵn); "Ghi chú cho tài xế" | Biểu mẫu nhập như 009, luôn trống; "Ghi chú giao hàng" | Không có sổ địa chỉ, 009 đã chốt biểu mẫu trống |
| 01 | Dòng "Phí giao hàng (1.2 km)", "Khuyến mãi −15.000₫" | Chỉ Tạm tính, Phí giao, Tổng cộng từ server | Không có khoảng cách và mã giảm giá (FR-038 của 009) |
| 01 | Hai ô phương thức ngang nhau, VNPay chọn sẵn, "trong 10 phút" | Hai lựa chọn, COD chọn sẵn, không nêu số phút | Giữ hành vi 009; số phút là cấu hình, không hằng số hóa (FR-507) |
| 01 | Đường dẫn "Trang chủ / Giỏ hàng / Thanh toán", tiêu đề "Thanh toán" | Chỉ dẫn bước "1 Giỏ hàng → 2 Đặt hàng" của 009 | Giữ cấu trúc trang thanh toán của 009 |
| 02 | Đường dẫn `/test-payment/sandbox?order=DD-…` | Đường do plan chọn cho trang Mock | Đường chỉ minh họa; trang Mock chỉ có ở chế độ Mock |
| 02 | "Quán ăn" và "Thời gian còn lại 09:12" trên trang Mock | Chỉ hiện dữ liệu có trong liên kết (mã đơn, số tiền); đồng hồ chỉ khi lấy được từ server | Liên kết không chứa tên quán; không dùng giờ máy khách (FR-504) |
| 03 | `/thanh-toan/xac-nhan?order=DD-28491`, vòng quay màu xanh dương, "Vui lòng không đóng trang này" | `/thanh-toan/ket-qua` không tham số; vòng quay theo `theme.css`; không bắt khách giữ trang | Địa chỉ trả về cố định; màu theo nguồn chuẩn; đóng trang không làm mất đơn |
| 04 | `/thanh-toan/thanh-cong?order=…`, "Thời gian thanh toán 14:32" | Cùng một đường `/thanh-toan/ket-qua`; `dd/MM/yyyy HH:mm` | Đường cố định; định dạng mục 5.4 của quy luật |
| 04 | "Quán", "Trạng thái" của đơn | Có, lấy từ `GET /orders/{orderId}` (chỉ để hiển thị); lỗi thì bỏ hai dòng | payment-service không trả tên quán và trạng thái đơn |
| 05 | "Bạn có thể đặt lại từ giỏ hàng" | Bỏ câu này | Giỏ bị xóa ngay khi đặt đơn; ĐM-02 |
| 06 | Chip "Chờ thanh toán", "Đang xử lý", "Hoàn tất", "Đã hủy"; đường dẫn "Trang chủ / Tài khoản / Đơn của tôi" | Bộ chip hiện có thêm chip "Chờ thanh toán" (bảy chip); "Tất cả" vẫn gồm đơn chờ thanh toán (API lọc một trạng thái mỗi lần, không có nhóm "Đang xử lý"); không có đường dẫn trên danh sách | Chip nhóm là gợi ý, không có trong API |
| 06 | Dòng tóm tắt món ("1× …, 1× …") ở mỗi đơn | "{n} món" | Danh sách đơn chỉ có số món (008) |
| 07 | Tiến trình dọc ở cột trái, "Thông tin quán" có địa chỉ quán, "Khuyến mãi" | Cấu trúc chi tiết đơn của 009 (tiến trình ngang trong thẻ "Trạng thái đơn", hai thẻ "Giao tới" và "Món đã đặt"); không có địa chỉ quán, không có khuyến mãi | Giữ cấu trúc 009; OrderDetail không có địa chỉ quán |
| 07 | "Đột đơn", "Quán xác nhận", "Đang chuẩn bị món", "Đang giao hàng" | "Chờ thanh toán", "Chờ quán xác nhận", "Đang chuẩn bị", "Đang giao" | Nhãn theo nguồn chuẩn `status.ts`; "Đột đơn" là lỗi chính tả của ảnh |
| 08, 09 | "Việc này thường mất vài phút" | Không hứa thời gian | FR-507 |
| 09 | "Bộ phận hỗ trợ", liên kết "Liên hệ hỗ trợ" | Người vận hành xử lý thủ công; chỉ chữ, không liên kết | Hệ thống chưa có kênh hỗ trợ |
| 09 | "Đã thanh toán 14:32 · 16/12/2026" khi đơn đặt và hủy ngày 15/12 | Mọi mốc giờ lấy từ server | Ngày trong ảnh sai logic (thanh toán sau khi hủy); chỉ minh họa |

### Key Entities *(include if feature involves data)*

Tất cả lấy từ server qua các hợp đồng đã có; giao diện không lưu lâu dài dữ liệu nghiệp vụ nào.

- **Đơn (đã có ở 009)**: mã, mã đơn, trạng thái, phương thức, trạng thái thanh toán của đơn (`UNPAID`, `PAID`, `REFUNDED`), lý do hủy, tổng tiền, các mốc thời gian, dòng thời gian trạng thái. Không có hạn thanh toán (hạn lấy ở thanh toán của đơn).
- **Thanh toán của đơn** (từ payment-service): mã đơn, mã đơn hiển thị, phương thức, số tiền, trạng thái (`PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`, và `PREPARING` khi chưa có bản ghi kèm số giây nên chờ), hạn thanh toán, số giây còn lại đến hạn (`paymentRemainingSeconds`, trường thêm mới), thời điểm thanh toán, thời điểm hoàn tiền; đơn COD không có hạn, giao dịch và lệnh hoàn.
- **Giao dịch gần nhất**: trạng thái (`PENDING`, `SUCCESS`, `FAILED`), thời điểm tạo, hạn, thời điểm hoàn tất. Không có mã tham chiếu, chữ ký hay mã ngân hàng.
- **Lệnh hoàn gần nhất**: trạng thái (`PENDING`, `SUCCESS`, `FAILED`) và lý do; `FAILED` nghĩa là tiền đã nhận, chưa hoàn, cần người vận hành xử lý.
- **Liên kết thanh toán** (tạm thời): địa chỉ cổng đã ký, hạn; sống trong bộ nhớ đến khi điều hướng; không lưu (FR-513).
- **Mã đơn chờ kết quả** (ghi nhớ ngắn hạn ở `sessionStorage`): chỉ một số nguyên là mã đơn; dùng cho trang kết quả.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Với dữ liệu mẫu và chế độ Mock, một người dùng đã đăng nhập đi từ trang đặt hàng (giỏ có món) đến lúc thấy "Thanh toán thành công" kèm đúng mã đơn và số tiền trong dưới 2 phút, không cần hỏi ai.
- **SC-002**: 100% số tiền hiển thị ở các trang đặt hàng, kết quả, đơn của tôi và chi tiết đơn khớp đúng con số server trả về; không có chỗ nào giao diện tự cộng, trừ, nhân tiền (kiểm bằng đối chiếu phản hồi server với màn hình).
- **SC-003**: Trang kết quả hiển thị đúng trạng thái cho cả bốn kết cục (thành công, thất bại, hết hạn, chờ quá giới hạn) và trạng thái "không xác định được đơn"; thay đổi hay giả mạo bất kỳ tham số `vnp_` nào trên địa chỉ trang **không làm đổi** nội dung hiển thị trong 100% lần thử.
- **SC-004**: Sau khi thanh toán được ghi nhận ở backend, trang kết quả đang mở hiển thị "Thanh toán thành công" trong vòng 10 giây; khi IPN đến trễ hơn giới hạn chờ, khách thấy thông báo hết giới hạn rõ ràng thay vì vòng quay vô hạn; khi tab ẩn, không có yêu cầu hỏi trạng thái nào được gửi.
- **SC-005**: Bấm "Thanh toán" hay nút đặt VNPay nhiều lần liên tiếp trong khi đang chờ chỉ tạo đúng **một** đơn và đúng **một** yêu cầu lấy liên kết cho mỗi lần chờ; "Thử lại" sau lỗi lấy liên kết không bao giờ tạo đơn thứ hai (kiểm đếm số đơn và số lần gọi).
- **SC-006**: Rà soát toàn bộ chữ trên các trạng thái mới: 0 chỗ hứa "đặt lại từ giỏ hàng", 0 liên kết hay kênh hỗ trợ, 0 chỗ hứa thời gian hoàn tiền cụ thể, 0 chỗ nêu cứng số phút của hạn thanh toán; mỗi mã lỗi mới (`PAYMENT_NOT_ONLINE`, `PAYMENT_NOT_PENDING`, `PAYMENT_EXPIRED`, `PAYMENT_NOT_CONFIGURED`, `PAYMENT_NOT_FOUND`) có câu tiếng Việt riêng.
- **SC-007**: Đơn chờ thanh toán đã quá hạn không còn nút "Thanh toán" ngay khi đồng hồ về 0, và tự chuyển "Đã hủy" / "Quá hạn thanh toán" trong khoảng ân hạn cộng nhịp quét của backend mà khách không cần thao tác (đo bằng chế độ hạn ngắn của smoke 011).
- **SC-008**: Với đơn VNPAY bị hủy sau khi đã trả (quán từ chối, khách hủy, quán không xác nhận kịp, thanh toán đến muộn), khối "Hoàn tiền" hiển thị đúng ba trạng thái (đang hoàn, đã hoàn, chưa hoàn được) khớp lệnh hoàn thật ở backend trong 100% kịch bản kiểm; đơn COD và đơn chưa nhận thanh toán không có khối này.
- **SC-009**: Tìm trong mã giao diện, nhật ký chạy kiểm thử và tệp kiểm thử không thấy liên kết thanh toán thật; kiểm tra trình duyệt không thấy liên kết lưu ở `localStorage` hay `sessionStorage`.
- **SC-010**: Mỗi trang và trạng thái mới có ảnh chụp thật ở khoảng 1280px, đã mở xem từng tấm: đặt hàng chọn VNPay, đang chuẩn bị liên kết, lỗi lấy liên kết, trang Mock, kết quả (đang xác nhận, chờ quá giới hạn, thành công, thất bại, hết hạn, không xác định được đơn, lỗi tải), Đơn của tôi có đơn chờ thanh toán, chi tiết đơn chờ thanh toán, hộp thoại hủy đơn chờ thanh toán, đơn quá hạn, đơn thanh toán thất bại, đơn hủy kèm hoàn tiền (ba trạng thái), đơn thanh toán đến muộn; sinh viên duyệt.
- **SC-011**: Với đường Mock ở payment-service: khi `PAYMENT_PROVIDER=vnpay`, đường đó không tồn tại (kiểm bằng kiểm thử và một đột biến thủ công duy nhất cho điều kiện này); khi `PAYMENT_PROVIDER=mock`, hai kịch bản thành công và thất bại đều đi qua luồng IPN có chữ ký (cùng kết quả như script giả lập IPN của smoke 011).
- **SC-012**: Bộ kiểm thử, lint và build của giao diện vẫn xanh; logic mới (FR-573) có kiểm thử tự động.

## Assumptions

- **Backend đã sẵn sàng:** `POST /payments/orders/{orderId}/payment-link` (201 kèm liên kết và hạn; 200 `PREPARING` kèm số giây chờ khi chưa có bản ghi; lỗi 409 `PAYMENT_NOT_ONLINE`, `PAYMENT_NOT_PENDING`, `PAYMENT_EXPIRED`, 503 `PAYMENT_NOT_CONFIGURED`, 404 `PAYMENT_NOT_FOUND`) và `GET /payments/orders/{orderId}` (trạng thái thanh toán, hạn thanh toán, thời điểm thanh toán, giao dịch gần nhất, lệnh hoàn gần nhất) đều qua Gateway ở `/api/payment-service/...`, vai trò khách hàng. Order-service nhận `paymentMethod` `VNPAY`, cho khách hủy từ "Chờ thanh toán", trả `409 IDEMPOTENCY_KEY_REUSED` (frontend đã có nhãn, không làm lại), tự hủy `PAYMENT_TIMEOUT` / `CONFIRMATION_TIMEOUT`; payment-service có job đối soát giao dịch treo và đường Admin chạy lại hoàn tiền `FAILED` (không có giao diện, ngoài phạm vi). Hợp đồng ở `specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md` là nguồn chuẩn; nếu khi làm phát hiện hợp đồng thiếu thứ giao diện cần thì dừng và hỏi, không tự sửa backend.
- **Hiện trạng giao diện (đã đọc mã 2026-12-16):** trang đặt hàng chỉ có COD cố định; chưa có `/thanh-toan/ket-qua`; chưa gọi payment-service; bộ lọc "Đơn của tôi" không có chip cho "Chờ thanh toán" (nhưng máy chủ trả mọi đơn khi không lọc, nên "Tất cả" hiện đã chứa đơn chờ thanh toán); chi tiết đơn chỉ hủy được khi "Chờ quán xác nhận", tiến trình chỉ có năm bước của đơn COD (đơn ở "Chờ thanh toán" sẽ không có bước hiện tại); chưa có hiển thị hoàn tiền; kiểu thân đặt hàng chỉ nhận COD.
- **Giá trị mặc định đã nêu ở mục Clarifications:** X, G, Y và các giá trị cấu hình khác do backend quyết; giao diện không giả định số phút nào.
- **(1) Nguồn mã đơn của trang kết quả:** `vnp_ReturnUrl` cố định (`VNPAY_RETURN_URL`, mặc định `http://localhost:5173/thanh-toan/ket-qua`) và không chứa mã đơn; đã chốt (Q2): ghi mã đơn ở `sessionStorage` ngay trước khi chuyển cổng, rơi về "Đơn của tôi" khi không có. `sessionStorage` sống qua việc rời sang cổng và quay lại **trong cùng tab**; mở ở tab hay trình duyệt khác thì mất (kịch bản US1-12 xử lý).
- **(2) Hạn thanh toán trong `OrderDetail`:** `OrderDetail` hiện không có hạn thanh toán (`specs/008-order-service/contracts/order-api.md` mục 3); đã chốt (Q3) **không** thêm vào đó (tránh đổi order-service); hạn và số giây còn lại lấy ở `GET /payments/orders/{orderId}`.
- **(3) Giới hạn thử lại và giới hạn chờ:** cần hai giới hạn có số: tổng thời gian thử lại khi `PREPARING` và tổng thời gian chờ IPN ở trang kết quả; đã chốt (Q4): thử lại `PREPARING` tối đa 15 giây theo số giây server gợi ý (mặc định 2 giây); hỏi trạng thái ở trang kết quả mỗi 2 giây, tối đa 60 giây. Đo đạc ở 011: IPN thành công đến "Chờ quán xác nhận" trong khoảng 2 giây (smoke, Mock); IPN thật của VNPay có thể trễ hơn.
- **(4) Đếm ngược với mốc tuyệt đối:** `GET /payments/orders/{orderId}` chỉ trả mốc `paymentDeadline`; `useCountdown` (003) cần giờ máy chủ để không dùng đồng hồ máy khách, nên đã chốt (Q3) thêm `paymentRemainingSeconds` do server tính vào `GET /payments/orders/{orderId}`; giao diện dùng nó như `anchorFromRemaining` với `confirmRemainingSeconds` ở 009. Server vẫn là bên quyết định hủy đơn; đồng hồ ở giao diện chỉ để hiển thị.
- **(5) Bấm "Thanh toán" nhiều lần hoặc nhiều tab:** mỗi lần lấy liên kết là một giao dịch mới (FR-121 của 011) và các giao dịch cũ vẫn trả được đến hết hạn; giao diện giảm nhầm lẫn bằng khóa nút, chỉ lấy liên kết khi khách bấm, không mở tab mới (FR-533). Rủi ro còn lại: trả hai lần ở hai liên kết thì VNPay có thể trừ tiền hai lần trong khi hệ thống ghi nhận một và chỉ cảnh báo (011); ghi vào hạn chế, không giải quyết ở giao diện.
- **(6) Quay về từ cổng bằng Back hoặc đóng cổng giữa chừng:** không có IPN, đơn vẫn "Chờ thanh toán" đến hết hạn cộng ân hạn; khách trả tiếp hoặc hủy từ "Đơn của tôi". Nếu khách bấm hủy ngay trên cổng, VNPay gửi IPN thất bại và đơn bị hủy ngay.
- **(7) Cách kiểm thử không cần địa chỉ công khai:** chế độ Mock; kịch bản giả lập IPN có chữ ký của `scripts/smoke-011.ps1` (khóa ký chỉ đọc từ biến môi trường `VNPAY_HASH_SECRET`, không ghi vào tệp, không in); ảnh chụp ở 1280px bằng công cụ trình duyệt của phiên (Playwright, như 009); kiểm thử logic bằng Vitest với adapter Axios giả như 009. Không cần ngrok. Thử sandbox thật (T126 của 011) thuộc sinh viên và không chặn 012.
- **(8) Đường cơ sở kiểm thử của giao diện (2026-12-16, trước khi làm 012):** `npm test` 542 test đạt (43 giây), `npm run lint` 0 lỗi, `npm run build` đạt (cảnh báo gói JS lớn hơn 500 kB đã có từ 009). Con số này là mốc để giữ xanh.
- **Phương thức mặc định ở trang đặt hàng là COD** (giữ hành vi 009; đổi sang VNPay mặc định là việc dễ đổi, không ảnh hưởng cấu trúc).
- **Gateway giới hạn mỗi người khoảng 10 yêu cầu mỗi giây:** nhịp hỏi trạng thái ở các trang mới phải thấp hơn nhiều mức này, kể cả khi mở nhiều trang cùng lúc.
- **Đơn chờ thanh toán sống rất ngắn** (hạn thanh toán cộng ân hạn, mặc định khoảng 10 phút 30 giây), nên số đơn chờ thanh toán trong một trang danh sách nhỏ; việc hỏi payment-service cho từng đơn như vậy chấp nhận được.
- **Đơn Flash Sale** (spec 015, 016) dùng lại giao diện thanh toán này; 012 không có xử lý riêng.

### Điều kiện cho plan (ghi lại, không tự quyết ở spec)

1. **Tổ chức mã và bảng đường dẫn:** vị trí thư mục (ví dụ `features/payments/` cho lời gọi payment-service, trang kết quả, trang Mock; phần đơn chờ thanh toán và hoàn tiền nằm ở `features/orders/`); cập nhật bảng đường dẫn bằng `contracts/ui-routes-delta.md` của 012 (đường `/thanh-toan/ket-qua` đã có ở mục 2.1 của quy luật giao diện; đường trang Mock phải được thêm vào bảng đó theo mục 10 của quy luật trước khi làm) và cách trang Mock không có trong bản chạy `vnpay` hoặc bản build phát hành.
2. **Nhãn còn thiếu ở `lib/status.ts`:** nhãn trạng thái hoàn tiền ("Đang hoàn tiền" tông thông tin nhạt, "Đã hoàn tiền" như nhãn thanh toán sẵn có, "Chưa hoàn được" tông lỗi), nhãn các trạng thái trang kết quả nếu cần; liệt kê và thêm vào nguồn chuẩn, cập nhật bảng mục 6 của `docs/frontend-quy-luat-giao-dien.md` (kể cả dòng "Giao diện khách của 009 chỉ cho chọn COD" ở mục phương thức thanh toán).
3. **Sửa nhỏ ở mã 009 phải ghi trong `tasks.md`:** kiểu thân đặt hàng và bộ chọn phương thức (COD và VNPAY); tiến trình đơn cho đơn VNPAY ở "Chờ thanh toán"; hộp thoại hủy đơn và nút hủy cho "Chờ thanh toán"; chip và kiểu bộ lọc của "Đơn của tôi" (loại bỏ giả định "không có `PENDING_PAYMENT`"); `paymentLine` cho các trạng thái mới; ánh xạ mã lỗi (`commerceErrorMessage`) thêm ngữ cảnh thanh toán và năm mã mới (bảng `contracts/error-messages-delta.md`).
4. **Chuyển trình duyệt sang cổng và ghi nhớ mã đơn:** cách chuyển (đổi địa chỉ cả trang) mà không để liên kết lọt vào trạng thái hay bộ nhớ lâu dài; khóa `sessionStorage` và giá trị chỉ là số nguyên mã đơn; xử lý khi không dùng được `sessionStorage`.
5. **Trang kết quả cần dữ liệu ngoài trả lời của payment-service** (tên quán, trạng thái đơn, lý do hủy để phân biệt hết hạn và khách tự hủy): đã chốt (Q8): đọc thêm `GET /orders/{orderId}` chỉ để hiển thị; plan quyết cách ghép hai lời gọi, cách xử lý khi lời gọi đơn lỗi, và kiểm thử rằng kết quả thanh toán không phụ thuộc lời gọi đơn.
6. **Đếm ngược và làm mới:** cách dùng `useCountdown` / `CountdownTimer` (003) với nguồn thời gian là `paymentRemainingSeconds` (Q3); nhịp 5 giây và dừng khi tab ẩn của 009 cho đơn; cách làm mới riêng phần hoàn tiền sau khi đơn đã ở trạng thái cuối (FR-554); số yêu cầu mỗi giây ở các trang có nhiều đơn chờ thanh toán.
7. **Đường nhỏ của Mock (đã chốt Q1):** hình dạng, cách xác thực (chỉ khách đang đăng nhập, chỉ cho giao dịch của chính khách), điều kiện chỉ tồn tại khi `PAYMENT_PROVIDER=mock`, đổi địa chỉ gốc Mock (hiện là địa chỉ không phân giải) sang trang Mock của giao diện bằng biến môi trường, hợp đồng, kiểm thử, **một** đột biến thủ công cho điều kiện "chỉ khi mock"; không đột biến thủ công cho phần giao diện.
7b. **Trường `paymentRemainingSeconds` (đã chốt Q3):** cách server tính (từ hạn thanh toán và giờ máy chủ, về 0 khi quá hạn hoặc khi không còn chờ thanh toán), kiểu và tên trường theo mẫu `confirmRemainingSeconds` của 008, hợp đồng bổ sung `contracts/payment-api-delta.md`, kiểm thử; giao diện làm tròn và dùng như một mốc neo cho đồng hồ đếm ngược, không dùng giờ máy khách để quyết hạn.
8. **Kiểm thử và ảnh chụp:** danh sách trạng thái cần chụp (SC-010) và cách tạo dữ liệu (Mock, giả lập IPN ký sẵn từ biến môi trường, hạn ngắn như smoke 011 để có đơn quá hạn nhanh, Mock từ chối hoàn để có "Chưa hoàn được", phản hồi giả của Playwright cho lỗi khó tạo); không làm `giai-thich-kiem-thu.md` (giao diện).
9. **Ngưỡng tách:** nếu `tasks.md` vượt khoảng 80 task thì tách tại ranh P1 và P2 theo `docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 4; quyết ở bước tasks. Quyết định ở `research.md` đánh số nối tiếp từ D161.
10. **Đồng bộ tài liệu khi xong:** `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết định mới), `specs/012-giao-dien-thanh-toan/ket-qua.md` (tư liệu cho Chương 4), và chỗ mục 8 của `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md` ghi "trang giả lập Mock thuộc 012".

### Câu hỏi còn mở

Không còn. Cả tám câu (Q1–Q8) đã chốt ở phiên clarify 2026-12-16 (mục Clarifications) và đã áp dụng vào các yêu cầu.
