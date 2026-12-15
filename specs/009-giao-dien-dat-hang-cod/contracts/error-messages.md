# Mã lỗi → câu tiếng Việt → nơi hiển thị (009)

Hàm thuần `lib/commerceErrors.ts` (`commerceErrorMessage(error, context)`), research.md D104. Mã lạ rơi về `messageFor` của 003 (`lib/errors.ts`): mạng, hết giờ, 429, 5xx, câu chung. Câu dưới đây là bản đề xuất; sửa chữ thì sửa ở mô-đun này, test theo mã chứ không theo câu.

## 1. Duyệt quán (`browse`)

| Mã | Câu | Nơi |
|---|---|---|
| `404 RESTAURANT_NOT_FOUND` | "Không tìm thấy quán. Quán có thể đã ngừng hoạt động." | trang "Không tìm thấy quán" + nút về trang chủ |
| `400 VALIDATION_ERROR` tại `q` | `errors[].message` của server | dưới ô tìm kiếm |
| `400 VALIDATION_ERROR` tại `cuisine`, `minPrice`, `maxPrice` | `errors[].message` của server | trong khung bộ lọc, kèm "Xóa bộ lọc" |
| `429 TOO_MANY_REQUESTS` | "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút" (đúng câu của `messageFor` trong `lib/errors.ts`; không sửa `errors.ts`) | `ErrorState` của khối, nút "Thử lại" |
| mạng, hết giờ, 5xx | câu của `messageFor` | `ErrorState` của khối, nút "Thử lại" |

## 2. Thêm món (`addToCart`) — trong hộp thoại "Thêm vào giỏ"

| Mã | Câu | Hành động thêm |
|---|---|---|
| `409 CART_RESTAURANT_CONFLICT` | (không hiện lỗi) mở hộp thoại "Giỏ đang có món của quán khác": "Giỏ hàng đang có món của {currentRestaurant.name}. Xóa giỏ cũ để thêm món của quán này?" | đồng ý → gửi lại với `replaceCart: true` |
| `409 DISH_UNAVAILABLE` | "Món này vừa hết, bạn chọn món khác nhé" | tải lại thực đơn |
| `404 DISH_NOT_FOUND` | "Món này không còn bán" | tải lại thực đơn |
| `409 RESTAURANT_NOT_ACCEPTING_ORDERS` | "Quán đang tạm nghỉ, chưa nhận đơn" | tải lại quán |
| `409 CART_FULL` | "Giỏ đã đủ 30 món khác nhau. Xóa bớt món trong giỏ rồi thêm lại" | — |
| `409 CART_QUANTITY_EXCEEDED` | "Mỗi món chỉ đặt tối đa 99 phần" | — |
| `400 VALIDATION_ERROR` tại `note` | `errors[].message` của server | dưới ô ghi chú |
| `503 CART_STORE_UNAVAILABLE` | "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút" | — |
| `503 RESTAURANT_SERVICE_UNAVAILABLE` | "Chưa kiểm tra được món, thử lại sau ít phút" | — |

## 3. Sửa giỏ (`editCart`) — tại dòng hoặc đầu trang giỏ

| Mã | Câu | Hành động thêm |
|---|---|---|
| `404 CART_LINE_NOT_FOUND` | "Món này không còn trong giỏ" | gọi lại `GET /cart` |
| `409 CART_QUANTITY_EXCEEDED` | "Gộp với dòng cùng ghi chú sẽ vượt 99 phần" | gọi lại `GET /cart` |
| `400 VALIDATION_ERROR` tại `note`, `quantity` | `errors[].message` của server | tại dòng |
| `503` hai mã ở mục 2 | như mục 2 | — |

## 4. Đặt hàng (`placeOrder`) — trang `/thanh-toan`

| Mã | Câu / thành phần | Khóa lần sau (D105) |
|---|---|---|
| `409 PRICE_CHANGED` | hộp thoại "Giá đã thay đổi": "Giá món hoặc phí giao vừa thay đổi. Tổng mới là {details.cart.total} (trước đó {tổng cũ}). Kiểm tra lại rồi bấm Đặt hàng." | mới |
| `409 DISH_UNAVAILABLE` | hộp thoại "Có món không còn bán": danh sách `removedLines[].name ?? "Món không còn bán"`; "Các món này đã được bỏ khỏi giỏ." | mới |
| `409 RESTAURANT_NOT_ACCEPTING_ORDERS` | `Alert`: "Quán đang tạm nghỉ, chưa đặt được" | mới |
| `409 CART_EMPTY` | `Alert`: "Giỏ hàng trống hoặc đã hết hạn" + nút "Về giỏ hàng" và "Đơn của tôi" | mới |
| `400 VALIDATION_ERROR` có `errors[]` | dưới đúng ô (`recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote`); trường khác → `Alert` đầu biểu mẫu | mới |
| `409 ORDER_REQUEST_IN_PROGRESS` | `Alert`: "Đơn đang được xử lý, bấm Thử lại sau vài giây" + nút "Thử lại" | **giữ** |
| `409 IDEMPOTENCY_KEY_REUSED` | `Alert`: "Đơn này khác với lần gửi trước. Kiểm tra lại thông tin rồi bấm Đặt hàng." (không có nút "Thử lại"; bấm Đặt hàng sinh khóa mới, D105) | mới (củng cố sau 011) |
| `503 RESTAURANT_SERVICE_UNAVAILABLE` | `Alert`: "Chưa kiểm tra được quán và món, thử lại sau ít phút" + "Thử lại" | **giữ** |
| `503 CART_STORE_UNAVAILABLE` | `Alert`: "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút" + "Thử lại" | **giữ** |
| `503 ORDER_CODE_EXHAUSTED` | `Alert`: "Hệ thống tạm ngưng nhận đơn trong hôm nay, thử lại sau" + "Thử lại" | **giữ** |
| mạng | "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại" + "Thử lại" | **giữ** |
| hết giờ | "Hệ thống phản hồi quá chậm. Bấm Thử lại để gửi lại đúng đơn này" + "Thử lại" | **giữ** |
| `400 PAYMENT_METHOD_NOT_SUPPORTED` | không thể xảy ra (giao diện chỉ gửi COD); nếu có: câu chung | mới |
| `500`, mã lạ | "Có lỗi ngoài dự kiến, vui lòng thử lại" + mã tham chiếu | mới |

## 5. Hủy đơn (`cancelOrder`) — trong hộp thoại hủy

| Mã | Câu | Hành động thêm |
|---|---|---|
| `409 INVALID_STATUS_TRANSITION` | `serverMessage` ("Không thể hủy: quán đã xác nhận đơn" hoặc "Đơn đã bị hủy"); thiếu thì "Đơn đã đổi trạng thái, không hủy được" | đóng hộp thoại, hiện câu ở đầu trang, làm mới đơn |
| `404 ORDER_NOT_FOUND` | "Không tìm thấy đơn" | chuyển sang trạng thái "Không tìm thấy đơn" |
| `400 VALIDATION_ERROR` tại `reason` | `errors[].message` của server | trong hộp thoại |
| mạng, hết giờ, 5xx | câu của `messageFor` | trong hộp thoại, giữ lý do đã nhập |

## 6. Xem đơn

| Mã | Câu | Nơi |
|---|---|---|
| `404 ORDER_NOT_FOUND` | "Không tìm thấy đơn" + nút "Về Đơn của tôi" | trang chi tiết |
| `403 FORBIDDEN` | trang "Không có quyền" sẵn có | trang |
| lỗi khi làm mới định kỳ | giữ dữ liệu cũ, dòng nhỏ "Chưa cập nhật được trạng thái, sẽ thử lại" | khối trạng thái |
