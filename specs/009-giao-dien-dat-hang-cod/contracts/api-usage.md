# Lời gọi API giao diện 009 dùng

Không có đường mới. Nguồn chuẩn: `specs/006-khach-xem-quan/contracts/public-api.md` (P1–P4), `specs/007-anh-mo-ta-quan/contracts/public-api-delta.md`, `specs/004-nha-hang/contracts/restaurant-api.md` mục 1, `specs/005-thuc-don/contracts/dish-image.md`, `specs/008-order-service/contracts/{common,cart-api,order-api}.md`. Bảng dưới chỉ ghi **trường giao diện đọc** và **tham số giao diện gửi**; khác nhau thì theo hợp đồng gốc.

Tiền tố: `RS = /api/restaurant-service`, `OS = /api/order-service`.

## 1. Đọc công khai (P1)

| # | Hàm (`features/restaurants/api`) | Yêu cầu | Tham số gửi | Trường đọc |
|---|---|---|---|---|
| A1 | `getCuisineTypes()` | `GET RS/cuisine-types` | — | mảng `{id, name, slug, displayOrder}`; **bỏ qua `icon`** (D115) |
| A2 | `listRestaurants(p)` | `GET RS/restaurants` | `cuisine?`, `q?`, `minPrice?`, `maxPrice?`, `page`, `size` (12) | `content[] {id, name, cuisines[{name, slug}], ratingAvg, ratingCount, deliveryFee, operatingStatus, hasLogo}`, `page`, `totalElements`, `totalPages` |
| A3 | `searchDishes(p)` | `GET RS/dishes` | `q` (bắt buộc), `cuisine?`, `minPrice?`, `maxPrice?`, `page`, `size` (10) | `content[] {id, name, price, available, restaurant {id, name, operatingStatus, deliveryFee}}`, trường trang |
| A4 | `getRestaurant(id)` | `GET RS/restaurants/{id}` | — | `{id, name, street, ward, province, cuisines[], ratingAvg, ratingCount, deliveryFee, operatingStatus, hasLogo, hasCover, description}` |
| A5 | `getMenu(id)` | `GET RS/restaurants/{id}/menu` | — | `{restaurantId, categories[{id\|null, name\|null, dishes[{id, name, description\|null, price, available}]}]}` |

`ratingCount = 0` → "Chưa có đánh giá" (bỏ qua `ratingAvg`). `operatingStatus` ∈ `OPEN`, `PAUSED`. Lỗi đọc: `400 VALIDATION_ERROR` (trường `q`, `cuisine`, `minPrice`, `maxPrice`), `404 RESTAURANT_NOT_FOUND`, `429 TOO_MANY_REQUESTS`.

## 2. Ảnh (không qua Axios; `lib/imageUrls.ts`)

| # | Đường | Khi gọi |
|---|---|---|
| I1 | `RS/dishes/{dishId}/image` | luôn thử ở thực đơn, tab Món, hộp thoại thêm món; `404` → khung trung tính |
| I2 | `RS/restaurants/{id}/logo` | chỉ khi `hasLogo = true` |
| I3 | `RS/restaurants/{id}/cover` | chỉ khi `hasCover = true` |
| — | `imageUrl` của giỏ, đơn (tương đối, có thể `null`) | ghép địa chỉ Gateway khi khác `null` |

## 3. Giỏ và đơn (vai trò `CUSTOMER`)

| # | Hàm | Yêu cầu | Thân / tham số | Thành công | Lỗi giao diện xử lý riêng |
|---|---|---|---|---|---|
| C1 | `getCart()` | `GET OS/cart` | — | `CartView` | `503 CART_STORE_UNAVAILABLE`, `503 RESTAURANT_SERVICE_UNAVAILABLE` |
| C2 | `addToCart(b)` | `POST OS/cart/items` | `{dishId, quantity, note?, replaceCart?}` | `200 CartView` | `404 DISH_NOT_FOUND`, `409 RESTAURANT_NOT_ACCEPTING_ORDERS`, `409 DISH_UNAVAILABLE`, `409 CART_RESTAURANT_CONFLICT` (`details.currentRestaurant {id, name}`), `409 CART_QUANTITY_EXCEEDED`, `409 CART_FULL`, `400 VALIDATION_ERROR` (`note`) |
| C3 | `updateCartLine(lineId, b)` | `PATCH OS/cart/items/{lineId}` | `{quantity?}` hoặc `{note}` (`""` bỏ ghi chú) | `200 CartView` | `404 CART_LINE_NOT_FOUND`, `409 CART_QUANTITY_EXCEEDED` |
| C4 | `removeCartLine(lineId)` | `DELETE OS/cart/items/{lineId}` | — | `200 CartView` | `404 CART_LINE_NOT_FOUND` |
| C5 | `clearCart()` | `DELETE OS/cart` | — | `204` → giao diện ghi giỏ rỗng chuẩn | — |
| O1 | `placeOrder(b, key)` | `POST OS/orders`, header `Idempotency-Key` | `{paymentMethod:"COD", expectedTotal, recipientName, recipientPhone, deliveryStreet, deliveryWard, deliveryProvince, deliveryNote?}` | `201` hoặc `200` `OrderDetail` | `409 PRICE_CHANGED` (`details.cart`), `409 DISH_UNAVAILABLE` (`details.removedLines`, `details.cart`), `409 RESTAURANT_NOT_ACCEPTING_ORDERS`, `409 CART_EMPTY`, `409 ORDER_REQUEST_IN_PROGRESS`, `400 VALIDATION_ERROR` (theo trường), `503` ba mã |
| O2 | `listOrders(p)` | `GET OS/orders` | `status?`, `page`, `size` (10) | `content[] {id, orderCode, restaurantName, status, paymentMethod, totalAmount, itemCount, createdAt}`, trường trang | `400 VALIDATION_ERROR` |
| O3 | `getOrder(id)` | `GET OS/orders/{id}` | — | `OrderDetail` | `404 ORDER_NOT_FOUND` |
| O4 | `cancelOrder(id, reason?)` | `POST OS/orders/{id}/cancel` | `{reason}` khi có lý do, không thân khi không có | `200 OrderDetail` | `409 INVALID_STATUS_TRANSITION` (`details.currentStatus`, dùng `serverMessage`), `404 ORDER_NOT_FOUND`, `400` (`reason`) |

`CartView` và `OrderDetail`: đúng hình dạng ở `cart-api.md` mục 1 và `common.md` mục 6; kiểu TypeScript ở data-model.md. Giỏ rỗng chuẩn: `{restaurant: null, items: [], lineCount: 0, subtotal: 0, shippingFee: 0, total: 0, expiresAt: null}`.

Mọi `401 UNAUTHENTICATED` đi vào nhánh làm mới phiên của 003; `403 FORBIDDEN` (sai vai trò) hiện "Không có quyền" ở mức trang.

## 4. Tham số trên địa chỉ trang

| Trang | Tham số URL | Gửi API |
|---|---|---|
| `/` | `loai`, `trang` | A2 `cuisine`, `page = trang − 1`, `size = 12` |
| `/tim-kiem` | `q`, `loai`, `gia-tu`, `gia-den`, `tab` (`quan`\|`mon`), `trang` | A2 và A3 cùng `q`, `cuisine`, `minPrice`, `maxPrice`; `page` chỉ áp cho tab đang mở, tab kia `page = 0` (lấy `totalElements` cho nhãn tab) |
| `/don-hang` | `trang-thai` (`cho-xac-nhan`, `da-xac-nhan`, `dang-chuan-bi`, `dang-giao`, `hoan-tat`, `da-huy`), `trang` | O2 `status` (`PENDING_CONFIRMATION`, `CONFIRMED`, `PREPARING`, `DELIVERING`, `COMPLETED`, `CANCELLED`), `page`, `size = 10` |

Quy tắc giá trị sai: research.md D107. `loai` chỉ gửi thành `cuisine` khi khớp `slug` trong danh sách A1 đã tải; lạ thì bỏ qua (không gửi); A1 chưa tải xong thì chưa gửi A2/A3.
