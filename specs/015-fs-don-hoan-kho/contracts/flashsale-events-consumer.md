# Hợp đồng: order-service nhận `flashsale-events`

Nội dung `FlashSaleReserved` **không đổi**: nguồn chuẩn là `specs/014-fs-giu-suat/contracts/flashsale-reserved-event.md`. Tệp này ghi phía nhận. Căn cứ: [research.md](../research.md) D225 đến D231.

## 1. Bên nhận

| Phần | Giá trị |
|---|---|
| Topic | `flashsale-events`, 3 partition |
| Nhóm | `order-service-flashsale`, đọc từ đầu topic |
| Mã bộ nghe | `order-flashsale-events` |
| Topic thông điệp hỏng | `flashsale-events.order-service-flashsale.DLT`, 3 partition |
| Xác nhận đã đọc | từng bản ghi, sau khi giao dịch commit |

Bên nhận `payment-events` (nhóm `order-service`) không đổi.

## 2. Đáp ứng sáu điều kiện ở mục 4 của hợp đồng 014

| Điều kiện | Cách làm |
|---|---|
| 1. Bỏ qua lượt quá hạn | kiểm `expiresAt <= bây giờ` lúc nhận và kiểm lại trong giao dịch, ngay trước khi ghi |
| 2. Chống trùng hai lớp | `processed_events` và `uq_orders_reservation` |
| 3. Bỏ qua loại không biết | có, gồm `FlashSaleSessionStarted` |
| 4. Không giả định thứ tự | mỗi lượt giữ xử lý độc lập |
| 5. Đọc từ đầu topic | `earliest` |
| 6. Tra phí giao | `GET /internal/order-lookup` với `dishId`, lấy quán theo `restaurantId` |

## 3. Kiểm dữ liệu

Bắt buộc và đúng kiểu: `reservationId` (UUID), `customerId`, `dishId`, `restaurantId`, `merchantId` (nguyên dương), `quantity` (1 đến 99), `salePrice` > 0, `originalPrice` ≥ `salePrice`, `expiresAt` (ISO-8601), và các chuỗi không rỗng `dishName`, `restaurantName`, `recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`. Có thể `null`: `dishImageUrl`, `deliveryNote`. Chuỗi dài hơn cột tương ứng là thông điệp hỏng.

Thông báo lỗi chỉ nêu tên trường, không nêu giá trị.

## 4. Kết quả

| Tình huống | Kết quả |
|---|---|
| Hợp lệ, còn hạn, chưa có đơn | tạo một đơn và một `OrderCreated` |
| Đã có đơn, quá hạn, loại lạ | bỏ qua, không phải lỗi |
| restaurant-service không dùng được; Redis lỗi khi lấy mã đơn | thử lại mỗi 3 giây tới khi quá hạn, rồi bỏ qua |
| Thông điệp hỏng | vào topic thông điệp hỏng ngay |
| Lỗi khác | tối đa 3 lần, cách 1 giây, rồi vào topic thông điệp hỏng |
