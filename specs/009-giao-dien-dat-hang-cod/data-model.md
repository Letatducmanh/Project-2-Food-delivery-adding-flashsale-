# Data Model: Giao diện khách 009

Giao diện không có dữ liệu bền của riêng mình. Tệp này mô tả **kiểu TypeScript** đọc từ API (khớp hợp đồng, xem [contracts/api-usage.md](contracts/api-usage.md)), **trạng thái giao diện** (URL, lần đặt hàng, biểu mẫu) và **khóa truy vấn**. Tên kiểu tiếng Anh, đặt trong `features/<tính năng>/api/types.ts`.

## 1. Duyệt quán (`features/restaurants/api/types.ts`)

```ts
type OperatingStatus = "OPEN" | "PAUSED"

interface CuisineType { id: number; name: string; slug: string; displayOrder: number }   // bỏ `icon` (D115)
interface CuisineRef { id: number; name: string; slug: string }

interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number }

interface RestaurantSummary {          // P1 (+ hasLogo của 007)
  id: number; name: string; cuisines: CuisineRef[]
  ratingAvg: number; ratingCount: number; deliveryFee: number
  operatingStatus: OperatingStatus; hasLogo: boolean
}

interface RestaurantDetail extends RestaurantSummary {   // P3 (+ hasCover, description của 007)
  street: string; ward: string; province: string
  hasCover: boolean; description: string | null
}

interface MenuDish { id: number; name: string; description: string | null; price: number; available: boolean }
interface MenuCategory { id: number | null; name: string | null; dishes: MenuDish[] }   // id null = "Món khác", luôn cuối
interface Menu { restaurantId: number; categories: MenuCategory[] }

interface DishHit {                    // P2
  id: number; name: string; price: number; available: boolean
  restaurant: { id: number; name: string; operatingStatus: OperatingStatus; deliveryFee: number }
}
```

Quy tắc hiển thị: `ratingCount === 0` → "Chưa có đánh giá" (truyền `rating: null` cho `RestaurantCard`); `deliveryFee === 0` → "Miễn phí giao"; không có thực đơn (`categories: []`) → rỗng "Quán chưa có món nào".

## 2. Giỏ (`features/cart/api/types.ts`)

```ts
interface CartLine {
  lineId: string; dishId: number
  name: string | null                  // null khi món không còn tìm thấy
  imageUrl: string | null              // đường tương đối qua Gateway
  note: string | null; quantity: number
  unitPrice: number | null; lineTotal: number | null   // null khi available = false
  available: boolean
}

interface CartView {
  restaurant: { id: number; name: string; acceptingOrders: boolean; deliveryFee: number } | null
  items: CartLine[]; lineCount: number
  subtotal: number; shippingFee: number; total: number
  expiresAt: string | null
}

interface AddToCartBody { dishId: number; quantity: number; note?: string; replaceCart?: boolean }
type UpdateCartLineBody = { quantity: number } | { note: string }
```

Trạng thái suy ra (hàm thuần `cartReadiness(cart)`, không tính tiền):

| Kết quả | Điều kiện | Giao diện |
|---|---|---|
| `empty` | `restaurant === null` hoặc `items.length === 0` | `EmptyState` "Giỏ hàng trống" |
| `restaurantClosed` | `restaurant.acceptingOrders === false` | thông báo, khóa nút đặt |
| `hasUnavailable` | có dòng `available === false` | thông báo, khóa nút đặt |
| `ready` | còn lại | cho đặt |

Huy hiệu giỏ = `lineCount`. Khung giỏ bên phải: `restaurant === null` → trống; `restaurant.id !== id quán đang xem` → dạng "quán khác"; ngược lại → dạng đầy đủ.

## 3. Đơn (`features/orders/api/types.ts`)

```ts
type OrderStatus = "PENDING_PAYMENT" | "PENDING_CONFIRMATION" | "CONFIRMED" | "PREPARING"
                 | "DELIVERING" | "COMPLETED" | "CANCELLED"
type PaymentStatus = "UNPAID" | "PAID" | "REFUNDED"
type CancelReason = "CUSTOMER_CANCELLED" | "RESTAURANT_REJECTED" | "PAYMENT_FAILED"
                  | "PAYMENT_TIMEOUT" | "CONFIRMATION_TIMEOUT"

interface OrderSummary {               // GET /orders
  id: number; orderCode: string; restaurantName: string; status: OrderStatus
  paymentMethod: "COD" | "VNPAY"; totalAmount: number; itemCount: number; createdAt: string
}

interface OrderItem {
  dishId: number; name: string; imageUrl: string | null
  unitPrice: number; quantity: number; note: string | null; lineTotal: number
}

interface OrderDetail {                // common.md mục 6
  id: number; orderCode: string; status: OrderStatus
  paymentMethod: "COD" | "VNPAY"; paymentStatus: PaymentStatus
  restaurant: { id: number; name: string }
  recipient: { name: string; phone: string }
  delivery: { street: string; ward: string; province: string; note: string | null }
  items: OrderItem[]
  subtotal: number; shippingFee: number; discountAmount: number; totalAmount: number
  confirmDeadline: string | null; confirmRemainingSeconds: number | null
  cancelReason: CancelReason | null; cancelNote: string | null
  createdAt: string; confirmedAt: string | null; preparingAt: string | null
  deliveringAt: string | null; completedAt: string | null; cancelledAt: string | null
  timeline: { fromStatus: OrderStatus | null; toStatus: OrderStatus; actorType: string; note: string | null; at: string }[]
}

interface PlaceOrderBody {
  paymentMethod: "COD"; expectedTotal: number
  recipientName: string; recipientPhone: string
  deliveryStreet: string; deliveryWard: string; deliveryProvince: string; deliveryNote?: string
}
```

Trạng thái cuối: `COMPLETED`, `CANCELLED` (dừng làm mới, D108). Hủy được khi `status === "PENDING_CONFIRMATION"` (nút chỉ hiện lúc đó; server vẫn là nguồn chuẩn).

### Tiến trình (`orderSteps(order)`, D120)

| Bước | Nhãn (`lib/status.ts`) | Mốc |
|---|---|---|
| 1 | Chờ quán xác nhận | `createdAt` |
| 2 | Quán đã xác nhận | `confirmedAt` |
| 3 | Đang chuẩn bị | `preparingAt` |
| 4 | Đang giao | `deliveringAt` |
| 5 | Hoàn tất | `completedAt` |

`state`: bước có mốc và không phải bước của trạng thái hiện tại → `done`; bước của trạng thái hiện tại → `current`; còn lại → `todo`. `CANCELLED`: trả `{ steps: các bước có mốc (done), cancel: {reasonLabel, note, at: cancelledAt} }`.

## 4. Trạng thái giao diện trên URL (D107)

```ts
interface HomeParams    { cuisine: string | null; page: number }                    // page ≥ 1
interface SearchParams  { q: string | null; cuisine: string | null; minPrice: number | null; maxPrice: number | null
                          tab: "quan" | "mon"; page: number }
interface OrdersParams  { status: OrderStatus | null; page: number }                 // không có PENDING_PAYMENT
```

Mỗi trang có cặp hàm thuần `parseXParams(URLSearchParams) → XParams` và `toXSearch(XParams) → URLSearchParams` (bỏ tham số bằng mặc định). Khứ hồi `parse(to(x)) = x` với mọi `x` hợp lệ.

`cuisine` (từ `loai`) đi qua `resolveCuisine(loai, cuisineTypes)`: khớp `slug` trong danh sách `/cuisine-types` đã tải → slug; không khớp → `null` (bỏ qua về "tất cả", FR-008); danh sách chưa tải → chờ, chưa gửi yêu cầu lọc theo loại.

Chuẩn hóa từ khóa ở giao diện: bỏ U+0000, NFC, gộp khoảng trắng, cắt hai đầu; độ dài tính theo điểm mã; 2–150 mới gửi. Chỉ `isValidKeyword` quyết định; ô nhập không dùng thuộc tính `maxLength` của HTML.

## 5. Lần đặt hàng (D105)

```ts
interface OrderAttempt { key: string; fingerprint: string }

type AttemptOutcome =
  | { kind: "success" }
  | { kind: "error"; error: ApiError }

keyFor(prev: OrderAttempt | null, body: PlaceOrderBody): OrderAttempt
afterResult(prev: OrderAttempt, outcome: AttemptOutcome): OrderAttempt | null
isRetryableOrderError(error: ApiError): boolean   // ở lib/commerceErrors.ts (T005), orderAttempt.ts import dùng lại
```

Vòng đời trong một lần ở `/thanh-toan`:

```text
(chưa có) --bấm Đặt hàng--> {key K1, fp F1} --gửi--+-- 201/200 ------------------> null, chuyển /don-hang/:id
                                                   +-- mạng/hết giờ/503/IN_PROGRESS -> giữ {K1, F1}; "Thử lại" gửi lại K1
                                                   +-- lỗi khác --------------------> null; lần sau K2
sửa biểu mẫu hoặc tổng đổi → fp khác → khóa mới dù đang giữ K1
```

## 6. Kiểm dữ liệu `details` của lỗi (zod, D104)

| Schema | Dùng cho | Hình dạng |
|---|---|---|
| `cartViewSchema` | `details.cart` của `PRICE_CHANGED`, `DISH_UNAVAILABLE` | như `CartView` |
| `removedLinesSchema` | `details.removedLines` | mảng `{lineId: string, dishId: number, name: string \| null, note: string \| null}` |
| `currentRestaurantSchema` | `details.currentRestaurant` của `CART_RESTAURANT_CONFLICT` | `{id: number, name: string}` |
| `currentStatusSchema` | `details.currentStatus` của `INVALID_STATUS_TRANSITION` | một `OrderStatus` |

Phản hồi thành công **không** kiểm bằng zod (tin hợp đồng, như 003); chỉ `details` của lỗi được kiểm vì nó quyết định luồng.

## 7. Biểu mẫu đặt hàng (D106)

```ts
interface CheckoutValues {
  recipientName: string; recipientPhone: string
  deliveryStreet: string; deliveryWard: string; deliveryProvince: string; deliveryNote: string
}
```

Giá trị đầu: sáu chuỗi rỗng (không nhớ lần trước). `toPlaceOrderBody(values, cart.total)` chuẩn hóa (trim, số điện thoại bỏ khoảng trắng và `.`, ghi chú rỗng bỏ đi) rồi thêm `paymentMethod: "COD"`, `expectedTotal`.

## 8. Nhãn mới ở `lib/status.ts` (D113)

| Domain | Giá trị → nhãn (tông) |
|---|---|
| `operating` | `OPEN` → "Đang mở" (`success`); `PAUSED` → "Tạm nghỉ" (`neutral`) |
| `orderPayment` | `UNPAID` → "Chưa thanh toán" (`warning`); `PAID` → "Đã thanh toán" (`success`); `REFUNDED` → "Đã hoàn tiền" (`info-light`). Trang chi tiết đơn: `paymentMethod = "COD"` chỉ hiện "Thanh toán khi nhận hàng (COD)", không kèm nhãn `orderPayment`; phương thức khác hiện "{phương thức} · {nhãn orderPayment}" |
| `PAYMENT_METHOD_LABELS` | `COD` → "Thanh toán khi nhận hàng (COD)"; `VNPAY` → "VNPay" |

## 9. Khóa truy vấn (D102)

| Khóa | Làm mới |
|---|---|
| `["cuisine-types"]` | `staleTime` 10 phút |
| `["restaurants", HomeParams]` | khi đổi tham số |
| `["search", "restaurants" \| "dishes", SearchParams không có tab]` | khi đổi tham số |
| `["restaurant", id]`, `["menu", id]` | sau lỗi `DISH_UNAVAILABLE`, `DISH_NOT_FOUND`, `RESTAURANT_NOT_ACCEPTING_ORDERS` khi thêm món |
| `["cart", userId]` | ghi từ phản hồi mutation; mở `/gio-hang`, `/thanh-toan`; tab hiện lại |
| `["orders", userId, OrdersParams]` | sau khi đặt hoặc hủy đơn |
| `["order", userId, id]` | mỗi 5 s khi chưa ở trạng thái cuối và tab hiện (D108) |
