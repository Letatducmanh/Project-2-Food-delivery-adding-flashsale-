# Mã lỗi → câu tiếng Việt → nơi hiển thị (bổ sung 012)

Mở rộng `lib/commerceErrors.ts` (`commerceErrorMessage(error, context)`, D104 của 009; D177 của 012). Chỉ **thêm**: ba ngữ cảnh mới và năm mã `PAYMENT_*` vào `KNOWN_CODES`. Mã lạ rơi về `messageFor` của 003 (`lib/errors.ts`): mạng, hết giờ, 429, 5xx, câu chung. Câu dưới đây là bản đề xuất; sửa chữ thì sửa ở mô-đun này, test theo mã chứ không theo câu.

Ngữ cảnh mới của `CommerceContext`: `payment` (lấy liên kết, nút "Thanh toán"), `paymentStatus` (GET trạng thái thanh toán), `mockPayment` (đường Mock).

## 1. Lấy liên kết thanh toán (`payment`)

Hiển thị trong `PaymentStartPanel` (sau khi đặt đơn) và dưới `PayButton` (danh sách, chi tiết).

| Mã | Câu | Hành động |
|---|---|---|
| `404 PAYMENT_NOT_FOUND` | "Không tìm thấy thanh toán của đơn này." | "Xem đơn của tôi" |
| `409 PAYMENT_NOT_ONLINE` | "Đơn này thanh toán khi nhận hàng, không cần thanh toán trực tuyến." | "Xem đơn của tôi" |
| `409 PAYMENT_NOT_PENDING` | "Đơn này không còn chờ thanh toán (đơn đã được thanh toán hoặc đã hủy)." (`details.currentStatus` chỉ dùng để chọn nút) | làm mới đơn; "Xem đơn của tôi" |
| `409 PAYMENT_EXPIRED` | "Đã quá hạn thanh toán của đơn này. Đơn sẽ tự hủy." | làm mới đơn; "Xem đơn của tôi" |
| `503 PAYMENT_NOT_CONFIGURED` | "Cổng thanh toán đang bảo trì, vui lòng thử lại sau ít phút." | "Thử lại" (chỉ lặp lại bước lấy liên kết) |
| `429 TOO_MANY_REQUESTS` | câu của `messageFor` | "Thử lại" |
| mạng | "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại" | "Thử lại" |
| hết giờ | "Hệ thống phản hồi quá chậm. Bấm Thử lại" | "Thử lại" |
| 5xx, mã lạ | "Có lỗi ngoài dự kiến, vui lòng thử lại" | "Thử lại" |
| (hết 15 giây ở `PREPARING`) | "Đơn đang được chuẩn bị thanh toán, chưa lấy được liên kết. Bấm Thử lại sau vài giây." | "Thử lại" |

Nguyên tắc (FR-508): mọi câu **không** nói "mua lại", "đặt lại", "giỏ hàng"; "Thử lại" chỉ gọi lại `payment-link` của **cùng đơn**, không bao giờ đặt đơn mới (SC-005). Không bao giờ in `details`, mã đơn nội bộ hay khóa.

## 2. Trạng thái thanh toán (`paymentStatus`)

Hiển thị trong `ErrorState` của trang kết quả và dòng nhỏ ở danh sách/chi tiết.

| Mã | Câu | Nơi |
|---|---|---|
| `404 PAYMENT_NOT_FOUND` | "Không tìm thấy thanh toán của đơn này." | trang kết quả: trạng thái `notFound`; danh sách/chi tiết: ẩn khối |
| `403 FORBIDDEN` | "Bạn không có quyền xem thanh toán này." | trang kết quả |
| `429 TOO_MANY_REQUESTS` | "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút" | `ErrorState` + "Thử lại"; hàng danh sách: "Chưa tải được hạn thanh toán" |
| mạng, hết giờ, 5xx | câu của `messageFor` | `ErrorState` + "Thử lại"; hàng danh sách: "Chưa tải được hạn thanh toán"; chi tiết hoàn tiền: "Chưa tải được thông tin hoàn tiền, sẽ thử lại" |

## 3. Đường Mock (`mockPayment`)

Hiển thị trên trang `/thanh-toan/cong-gia-lap`.

| Mã | Câu | Hành động |
|---|---|---|
| `404 NOT_FOUND` | "Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật." (khối thông tin cố định, thay hai nút) | "Xem đơn của tôi" |
| `404 PAYMENT_NOT_FOUND` | "Không tìm thấy thanh toán của đơn này." | "Xem đơn của tôi" |
| `409 PAYMENT_NOT_PENDING` | "Giao dịch này đã được xử lý hoặc không còn chờ thanh toán." | "Xem kết quả" (sang `/thanh-toan/ket-qua`) |
| `409 PAYMENT_EXPIRED` | "Giao dịch đã quá hạn thanh toán." | "Xem kết quả" |
| `409 PAYMENT_NOT_ONLINE` | "Đơn này thanh toán khi nhận hàng." | "Xem đơn của tôi" |
| `503 PAYMENT_NOT_CONFIGURED` | "Cổng thanh toán thử nghiệm chưa được cấu hình." | giữ hai nút |
| `400 VALIDATION_ERROR`, `500`, mạng, hết giờ | câu của `messageFor` | giữ hai nút để thử lại |
| không có mã đơn trong `sessionStorage` | "Không xác định được đơn cần thanh toán." | "Xem đơn của tôi" |

## 4. Câu cố định của trang kết quả (không phải mã lỗi)

| Trạng thái (D168) | Tiêu đề | Câu phụ |
|---|---|---|
| `unknownOrder` | "Không xác định được đơn" | "Không tìm thấy đơn cần xem kết quả. Bạn có thể xem trong Đơn của tôi." |
| `confirming` | "Đang xác nhận thanh toán" | "Vui lòng đợi trong giây lát, không đóng trang này." |
| `expiring` | "Đã quá hạn thanh toán" | "Đơn sắp tự hủy." |
| `stalled` | "Chưa xác nhận được thanh toán" | "Hệ thống chưa nhận được kết quả. Bấm Kiểm tra lại hoặc xem trong Đơn của tôi." |
| `paid` | "Thanh toán thành công" | "Đơn {mã đơn} đã được thanh toán và gửi tới quán." |
| `paidButCancelled` | "Đã nhận thanh toán nhưng đơn đã bị hủy" | "Khoản {số tiền} sẽ được hoàn lại. Xem chi tiết đơn để theo dõi hoàn tiền." |
| `failed` | "Thanh toán không thành công" | "Đơn đã bị hủy và bạn chưa bị trừ tiền." |
| `expired` | "Đơn đã quá hạn thanh toán" | "Đơn đã bị hủy do quá hạn thanh toán." |
| `cancelledByYou` | "Bạn đã hủy đơn này" | — |
| `cancelled` | "Đơn đã bị hủy" | — |

Không có câu nào chứa "giỏ hàng", "đặt lại", "mua lại" (SC-006). Không có nút thanh toán ở trang kết quả (FR-520). Số tiền luôn là `amount` từ server.

## 5. Khối hoàn tiền (nhãn ở `status.ts`, câu ở `RefundCard`)

| Trạng thái | Nhãn | Câu |
|---|---|---|
| `pending` | "Đang hoàn tiền" | "Hệ thống đang hoàn {số tiền} về phương thức bạn đã thanh toán." |
| `success` | "Đã hoàn tiền" | "Đã hoàn {số tiền} về phương thức bạn đã thanh toán." |
| `failed` | "Chưa hoàn được" | "Bạn đã thanh toán {số tiền} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn {mã đơn}." (Q7; chỉ chữ, không liên kết, không hứa thời gian) |
| `LATE_PAYMENT` (thêm câu) | | "Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại." |

Không nêu số ngày hoàn tiền (FR-507): hạn hoàn thuộc ngân hàng.

## 6. Câu dưới nút và hộp thoại sửa

| Nơi | Câu |
|---|---|
| Trang đặt hàng, chọn COD | giữ câu của 009 |
| Trang đặt hàng, chọn VNPay | "Bạn sẽ được chuyển sang cổng VNPay để thanh toán. Đơn chỉ được gửi tới quán sau khi thanh toán thành công." (không nêu số phút) |
| Chi tiết, đơn chờ thanh toán | "Bạn có thể hủy đơn trước khi thanh toán xong." |
| Chi tiết, đơn chờ quán xác nhận | "Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được." (như 009) |
| `CancelOrderDialog` với `awaitingPayment` | "Đơn này chưa thanh toán nên bạn hủy được. Nếu bạn đã trả tiền ở cổng thanh toán, tiền sẽ được hoàn lại. Đơn đã hủy không khôi phục lại được." |
| Chân trang | "Thanh toán COD hoặc VNPay" |
| Trang chủ | "Thanh toán khi nhận hàng hoặc qua VNPay." |

## 7. Sửa chú thích 009

`lib/commerceErrors.ts` (`placeOrderMessage`): chú thích "không thể xảy ra vì giao diện chỉ gửi COD" của `PAYMENT_METHOD_NOT_SUPPORTED` sửa thành "giao diện chỉ gửi COD hoặc VNPAY; mã này không còn phát ra". Hành vi không đổi (vẫn câu ngoài dự kiến).
