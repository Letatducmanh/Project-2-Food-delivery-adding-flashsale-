# Research: Giao diện khách – xem quán, giỏ hàng, đặt hàng COD và đơn của tôi (009)

Quyết định đánh số nối tiếp 008 (D80–D97). Mọi tên trường, mã lỗi và đường dẫn dưới đây đã đối chiếu với `specs/006-khach-xem-quan/contracts/public-api.md`, `specs/007-anh-mo-ta-quan/contracts/public-api-delta.md`, `specs/004-nha-hang/contracts/restaurant-api.md` mục 1 (loại hình), `specs/005-thuc-don/contracts/dish-image.md`, `specs/008-order-service/contracts/{common,cart-api,order-api,merchant-order-api}.md` và mã hiện có trong `frontend/src` (đọc ngày 2026-12-08).

## D98. Tổ chức thư mục và vị trí trang chủ (điều kiện 1)

**Quyết định:** ba thư mục tính năng mới theo `docs/frontend-quy-luat-giao-dien.md` mục 1.1:

| Thư mục | Nội dung |
|---|---|
| `features/restaurants/` | duyệt quán: `api/`, `hooks/`, `components/` (thẻ lưới, khối loại hình, bộ lọc, hàng món tìm thấy, phần đầu quán, thực đơn, cột danh mục), `pages/` (`HomePage`, `SearchPage`, `RestaurantPage`), `searchParams.ts` |
| `features/cart/` | giỏ: `api/`, `hooks/`, `components/` (hộp thoại thêm món, hộp thoại đổi quán, khung giỏ bên phải, nút giỏ ở thanh trên, dòng giỏ), `pages/CartPage` |
| `features/orders/` | đặt hàng và đơn: `api/`, `hooks/`, `components/` (biểu mẫu nhận hàng, tóm tắt tiền, tiến trình đơn, đếm ngược xác nhận, hộp thoại hủy), `pages/` (`CheckoutPage`, `OrdersPage`, `OrderDetailPage`), `orderAttempt.ts`, `checkoutSchema.ts`, `pollInterval.ts` |

`HomePage` **chuyển** từ `features/auth/pages/HomePage.tsx` sang `features/restaurants/pages/HomePage.tsx` (viết lại nội dung, xóa tệp cũ; chỉ `app/router.tsx` import nó, không có test nào tham chiếu). Liên kết "Đăng ký đối tác" mà `specs/003-giao-dien-xac-thuc/contracts/ui-routes.md` mục 1 đặt ở trang chủ cho khách chưa đăng nhập **chuyển xuống chân trang** của khung khách (vẫn thấy ở `/`, kèm thêm ở mọi trang khách).

**Lý do:** đúng quy ước `features/<tính năng>/{api,hooks,components,pages}`; trang chủ là trang duyệt quán, không thuộc xác thực. Chân trang là chỗ tự nhiên cho liên kết phụ, không chiếm phần đầu trang (ảnh 01 không có liên kết này).

**Phương án khác:** giữ `HomePage` ở `features/auth` (lẫn trách nhiệm); gộp cart và orders thành một thư mục (thư mục quá lớn, khó chia Phase).

## D99. Đường dẫn mới và lớp chặn

**Quyết định:** cây đường (sửa `app/router.tsx`):

```text
CustomerLayout (công khai)
  /                 HomePage
  /tim-kiem         SearchPage
  /quan/:id         RestaurantPage
  *                 NotFoundPage
RequireAuth → RequireRole role="CUSTOMER" → CustomerLayout
  /gio-hang         CartPage
  /thanh-toan       CheckoutPage
  /don-hang         OrdersPage
  /don-hang/:id     OrderDetailPage
```

Nhóm cần đăng nhập đặt **ngoài** nhóm công khai, cùng mẫu với `/nha-hang` (`RequireAuth` bên ngoài khung), vì `RestoringView variant="app"` tự vẽ thanh trên riêng; lồng vào trong `CustomerLayout` sẽ ra hai thanh trên.

`features/auth/roles.ts`:
- `isGuardedPath` thêm `/gio-hang`, `/thanh-toan`, `/don-hang` (đăng xuất ở các trang này → `/dang-nhap` không kèm `from`, đúng tinh thần US7 của 003).
- `canAccess` thêm: ba khu trên cần `CUSTOMER` (chủ quán đăng nhập với `from=/gio-hang` thì vào khu mặc định thay vì trang "không có quyền").
- `accessMatrix.test.ts`, `roles.test.ts` thêm ca cho ba khu.

**Lý do:** dùng lại nguyên `RequireAuth`, `RequireRole`, `decideAccess`, `resolveAfterLogin` của 003; không thêm cơ chế mới. Bảng đường của 003 cấm thêm đường ngoài bảng; 009 ghi phần thêm ở [contracts/ui-routes-delta.md](contracts/ui-routes-delta.md).

## D100. Quay lại đúng trang sau đăng nhập, kể cả sau khi bấm "Thêm" (điều kiện 2)

**Quyết định:**
- Trang cần đăng nhập: `RequireAuth` đã đặt `state.from = {pathname, search, hash}` và `useLogin` gọi `resolveAfterLogin(from, roles)` (003). Không đổi gì; chỉ cần D99.
- Nút "Thêm" khi chưa đăng nhập: `navigate("/dang-nhap", { state: { from: { pathname, search, hash } } })` với vị trí hiện tại (trang quán, kể cả `?` và `#`). Dùng **đúng khóa `from`** mà `ui-routes.md` mục 5 cho phép; không thêm khóa thứ tư, không đưa vào URL.
- Đăng nhập xong không tự thêm món (spec Assumptions). Khách hàng về `/quan/:id`; chủ quán, Admin bấm "Thêm" thì không đi đăng nhập (đã đăng nhập) mà thấy câu "Chỉ tài khoản khách hàng mới đặt món được".
- Hàm thuần `loginRedirectState(location)` trong `features/auth/redirect.ts` dựng trạng thái; test: kết quả qua được `isSafeInternalPath` và `resolveAfterLogin` trả lại đúng đường quán.

**Phương án khác:** đưa `from` vào tham số URL (`?tiep=`): 003 đã chốt không dùng URL (mục 4.1); lưu "món chờ thêm" để thêm tự động sau đăng nhập: thêm trạng thái, rủi ro thêm món ngoài ý muốn.

## D101. Biết người dùng có vai trò khách hàng (điều kiện 3)

**Quyết định:** hàm thuần `isCustomer(roles)` trong `features/auth/roles.ts` (`roles.includes("CUSTOMER")`) và hook `useCustomer()` trong `features/auth/hooks/` trả `{ status, userId, isCustomer }` từ `useSession()` (bản chụp `user.roles` lưu ở `localStorage` khi đăng nhập, ĐM-08 của 003). Khi `status === "restoring"`: thanh trên hiện khung xương thay cho cụm tài khoản (như hiện nay), **không** gọi `GET /cart`. Chỉ khi `authenticated && isCustomer` mới: hiện "Đơn của tôi", biểu tượng giỏ, khung giỏ bên phải và gọi `GET /cart`.

**Lý do:** bản chụp vai trò đã có, không cần gọi thêm API. Đây chỉ là trải nghiệm; bảo mật thật do Gateway (`/api/order-service/cart/**` chỉ cho `CUSTOMER`) và `RoleInterceptor` của order-service (`common.md` mục 1). Người có nhiều vai trò mà có `CUSTOMER` được coi là khách hàng (spec Edge Cases).

## D102. Dữ liệu máy chủ bằng TanStack Query: khóa và cập nhật

**Quyết định:**

| Khóa | Nguồn | Ghi chú |
|---|---|---|
| `["cuisine-types"]` | `GET /cuisine-types` | `staleTime` 10 phút (ít đổi) |
| `["restaurants", {cuisine, page, size}]` | `GET /restaurants` | `placeholderData: keepPreviousData` khi chuyển trang |
| `["search", "restaurants", {q, cuisine, minPrice, maxPrice, page}]`, `["search", "dishes", {...}]` | `GET /restaurants?q=`, `GET /dishes?q=` | hai truy vấn song song để có số cho hai tab |
| `["restaurant", id]`, `["menu", id]` | P3, P4 | |
| `["cart", userId]` | `GET /cart` | `enabled` chỉ khi là khách hàng; **mọi mutation giỏ trả `CartView` nên ghi thẳng `setQueryData`**, không gọi lại `GET /cart`; `DELETE /cart` (`204`) ghi giỏ rỗng chuẩn |
| `["orders", userId, {status, page}]` | `GET /orders` | |
| `["order", userId, id]` | `GET /orders/{id}` | làm mới định kỳ (D108) |

Khóa của dữ liệu riêng chứa `userId` để đổi tài khoản trên cùng tab không thấy giỏ hay đơn của người trước. Đặt hàng thành công: ghi giỏ rỗng vào `["cart", userId]`, ghi `OrderDetail` vào `["order", userId, id]`, làm mất hiệu lực `["orders", userId]`. Hủy đơn: ghi `OrderDetail` trả về, làm mất hiệu lực danh sách. Mặc định toàn cục giữ nguyên (`retry: false`, `refetchOnWindowFocus: false`); riêng `["cart", userId]` bật `refetchOnWindowFocus: true` để hai tab không lệch lâu (spec Edge Cases).

## D103. Mở rộng `ApiError` để đọc `details` (không phá test cũ)

**Hiện trạng:** `lib/errors.ts` chỉ giữ `kind`, `status`, `code`, `fieldErrors`, `traceId`, `message`; **không** giữ `details` nên không đọc được `details.cart` (`PRICE_CHANGED`, `DISH_UNAVAILABLE`), `details.removedLines`, `details.currentRestaurant` (`CART_RESTAURANT_CONFLICT`), `details.currentStatus` (`INVALID_STATUS_TRANSITION`).

**Quyết định:** thêm hai trường tùy chọn vào `ApiError`: `details?: Record<string, unknown>` (đối tượng `details` của thân lỗi nếu là đối tượng) và `serverMessage?: string` (`message` của thân lỗi). `normalizeAxiosError` điền hai trường này; `messageFor` và mọi hành vi cũ không đổi. Test `lib/errors.test.ts` thêm ca đọc `details`. Ghi ở [contracts/api-client-delta.md](contracts/api-client-delta.md).

**Lý do:** thay đổi cộng thêm, một chỗ; mọi lỗi vẫn đi qua instance Axios duy nhất. Dữ liệu trong `details` được kiểm bằng zod trước khi dùng (D104).

## D104. Ánh xạ mã lỗi sang câu tiếng Việt

**Quyết định:** một mô-đun thuần `lib/commerceErrors.ts` với hàm `commerceErrorMessage(error, context)` (`context` ∈ `addToCart`, `editCart`, `placeOrder`, `cancelOrder`, `browse`) trả câu hiển thị; bảng đầy đủ ở [contracts/error-messages.md](contracts/error-messages.md). Quy tắc:
- Mã đã biết của 008 và 006 có câu riêng; `INVALID_STATUS_TRANSITION` dùng `serverMessage` (hợp đồng đã định câu "Không thể hủy: quán đã xác nhận đơn" / "Đơn đã bị hủy"); `VALIDATION_ERROR` trả lỗi theo trường cho biểu mẫu, câu chung khi không có trường.
- Mã lạ: rơi về `messageFor` của 003 (mạng, hết giờ, 429, 5xx, câu chung) — không bao giờ chuỗi rỗng.
- Đọc `details` bằng các schema zod (`cartViewSchema`, `removedLinesSchema`, `currentRestaurantSchema`); parse lỗi → câu chung và tải lại giỏ.

Test: mỗi mã trong `common.md` mục 3 mà khách gặp được có một ca; ca mã lạ; ca `details` hỏng.

## D105. Khóa chống trùng khi đặt hàng

**Quyết định:** mô-đun thuần `features/orders/orderAttempt.ts`:

```text
Attempt = { key: string, fingerprint: string } | null
fingerprint(body) = JSON ổn định của thân yêu cầu đã chuẩn hóa (gồm expectedTotal và mọi trường biểu mẫu)
isRetryableOrderError(err) = err.kind ∈ {network, timeout} ∨ err.status = 503 ∨ err.code = "ORDER_REQUEST_IN_PROGRESS"   (ở lib/commerceErrors.ts)
keyFor(prev, body):   prev ≠ null ∧ prev.fingerprint = fingerprint(body) → prev.key; ngược lại khóa mới
afterResult(prev, outcome):
   thành công (200/201)          → null
   lỗi isRetryableOrderError     → prev (giữ để "Thử lại" dùng lại)
   lỗi khác (PRICE_CHANGED, DISH_UNAVAILABLE, 4xx, 500…) → null
```

Khóa mới: `crypto.randomUUID()` (36 ký tự `[0-9a-f-]`, khớp `[A-Za-z0-9_-]{8,64}` của `order-api.md` mục 1; có sẵn trên trình duyệt ở `localhost` và trong Node/jsdom của Vitest). Trạng thái nằm trong `useRef` của trang đặt hàng (mất khi rời trang, đúng ý "mỗi lần đặt một khóa"). Nút khóa khi đang gửi (FR-010) nên không có hai yêu cầu song song từ một trang.

**Đánh đổi đã biết (ghi vào hạn chế):** nếu mất mạng sau khi server đã tạo đơn, rồi khách **sửa** biểu mẫu trước khi thử lại, lần thử dùng khóa mới; server khi đó trả `CART_EMPTY` (giỏ được xóa ngay sau khi giao dịch tạo đơn đã commit (không cùng giao dịch; PlaceOrderService xóa giỏ sau khi commit và chỉ ghi log nếu xóa lỗi); chỉ khi Redis lỗi đúng lúc đó mới có thể có đơn thứ hai, ghi vào hạn chế) nên thường không có đơn thứ hai, giao diện báo giỏ trống kèm nút "Đơn của tôi".

Test: bảng quyết định đủ nhánh (khóa giữ/không giữ theo từng loại lỗi, fingerprint đổi, sau thành công), và hook `usePlaceOrder` với adapter giả: mất mạng rồi "Thử lại" gửi **cùng** header `Idempotency-Key`; `PRICE_CHANGED` rồi đặt lại gửi khóa **khác**.

## D106. Kiểm tra biểu mẫu đặt hàng

**Quyết định:** `features/orders/checkoutSchema.ts` (zod 4.6.7, react-hook-form 7.92.0 qua `@hookform/resolvers` 7.0.7 như 003), khớp `order-api.md` mục 1:

| Trường biểu mẫu | Trường gửi | Quy tắc ở giao diện |
|---|---|---|
| Họ tên người nhận | `recipientName` | bỏ khoảng trắng hai đầu; 1–100 |
| Số điện thoại | `recipientPhone` | bỏ mọi khoảng trắng và `.`; khớp `^0\d{9}$`; gửi chuỗi đã chuẩn hóa |
| Địa chỉ (số nhà, đường) | `deliveryStreet` | trim; 1–255 |
| Phường/xã | `deliveryWard` | trim; 1–100 |
| Tỉnh/thành phố | `deliveryProvince` | trim; 1–100 |
| Ghi chú giao hàng | `deliveryNote` | trim; ≤ 255; rỗng → không gửi (server coi `null`) |
| (cố định) | `paymentMethod` | `"COD"` |
| (từ giỏ) | `expectedTotal` | `cart.total` của lần tải gần nhất |

Độ dài đếm bằng `[...s].length` (điểm mã) cho khớp cách server đếm ký tự tiếng Việt có dấu. Lỗi `VALIDATION_ERROR` có `errors[].field` trùng tên trường gửi → `setError` vào đúng ô (dùng lại mẫu `applyServerError` của `features/auth/formErrors.ts`). Biểu mẫu luôn trống khi mở trang (clarify 2026-12-08), không lưu ở trình duyệt.

## D107. Bộ lọc, tab, trang trên địa chỉ trang

**Quyết định:** tên tham số tiếng Việt không dấu, đọc và ghi bằng `useSearchParams` của React Router 8.5.1 qua các hàm thuần (một tệp mỗi trang): `features/restaurants/searchParams.ts`, `features/orders/ordersParams.ts`.

| Trang | Tham số | Kiểu, mặc định | Ánh xạ API |
|---|---|---|---|
| `/` | `loai` | slug; vắng = tất cả | `cuisine` |
| `/` | `trang` | số nguyên ≥ 1, mặc định 1 | `page = trang − 1` |
| `/tim-kiem` | `q` | 2–150 ký tự sau chuẩn hóa | `q` |
| `/tim-kiem` | `loai`, `gia-tu`, `gia-den` | slug; số nguyên ≥ 0 (tối đa 18 chữ số) | `cuisine`, `minPrice`, `maxPrice` |
| `/tim-kiem` | `tab` | `quan` \| `mon`, mặc định `quan` | — |
| `/tim-kiem` | `trang` | ≥ 1, mặc định 1, **của tab đang mở** | `page` |
| `/don-hang` | `trang-thai` | `cho-xac-nhan`, `da-xac-nhan`, `dang-chuan-bi`, `dang-giao`, `hoan-tat`, `da-huy`; vắng = tất cả | `status` = `PENDING_CONFIRMATION`…`CANCELLED` |
| `/don-hang` | `trang` | ≥ 1, mặc định 1 | `page` |

Giá trị sai (chữ, âm, quá dài, slug lạ ở `trang-thai`, `gia-den < gia-tu`) → bỏ qua, dùng mặc định (FR-008). Slug `loai` được đối chiếu với danh sách `/cuisine-types` đã tải (hàm thuần `resolveCuisine(loai, cuisineTypes)` trong `searchParams.ts`): khớp `slug` → gửi `cuisine`; không khớp → bỏ qua về mặc định "tất cả", không gửi lên server (FR-008; sinh viên chọn ở bước analyze 2026-12-08); danh sách chưa tải xong → **chưa gửi** yêu cầu lọc theo loại (truy vấn `enabled: false`) cho tới khi có danh sách. Lỗi `400` của server ở `cuisine` (hiếm, ví dụ loại hình vừa bị đổi) vẫn hiện tại bộ lọc kèm "Xóa bộ lọc". Đổi bộ lọc hay tab → bỏ `trang`. `trang` vượt `totalPages` → hiện trạng thái rỗng có nút về trang 1. Test: đọc và ghi khứ hồi, từng giá trị sai, `loai` lạ → bỏ qua, danh sách loại hình chưa tải → chờ. Ô tìm kiếm **không** dùng thuộc tính `maxLength` của HTML để chặn (HTML đếm theo đơn vị UTF-16, khác cách đếm điểm mã); chỉ `isValidKeyword` quyết định.

## D108. Tự làm mới chi tiết đơn mỗi 5 giây

**Quyết định:** hàm thuần `features/orders/pollInterval.ts`: `orderPollInterval(status) = status ∈ {COMPLETED, CANCELLED} ? false : 5000`. `useOrderDetail` dùng TanStack Query 5.108.0:
- `refetchInterval: (query) => orderPollInterval(query.state.data?.status)` (dừng ở trạng thái cuối; chưa có dữ liệu thì không chạy chu kỳ);
- `refetchIntervalInBackground: false` (mặc định; thư viện không chạy chu kỳ khi tài liệu bị ẩn, dựa `visibilitychange` qua `focusManager`);
- `refetchOnWindowFocus: (query) => orderPollInterval(query.state.data?.status) !== false` (tab hiện lại thì làm mới ngay; ghi đè mặc định toàn cục `false` chỉ cho truy vấn này).

Danh sách đơn không làm mới định kỳ (FR-034). Test: hàm thuần đủ 7 trạng thái + `undefined`; hook với adapter giả và `vi.useFakeTimers()`: đơn `PENDING_CONFIRMATION` gọi lại sau 5 s; `focusManager.setFocused(false)` thì không gọi; về `true` thì gọi ngay; đơn `COMPLETED` không gọi lại.

## D109. Đếm ngược hạn quán xác nhận không dùng giờ máy khách

**Hiện trạng:** `useCountdown(expiresAt, serverNow)` (003) neo theo `performance.now()`, cần hai mốc giờ máy chủ. `OrderDetail` chỉ có `confirmDeadline` và `confirmRemainingSeconds` (không có giờ máy chủ).

**Quyết định:** hàm thuần `anchorFromRemaining(seconds)` trả cặp `{ expiresAt: "1970-01-01T00:00:00.000Z" + seconds, serverNow: "1970-01-01T00:00:00.000Z" }` (mốc giả ở gốc thời gian, chỉ hiệu số có nghĩa); thành phần `ConfirmCountdown` của `features/orders` gọi `useCountdown` với cặp đó, hiện "Quán còn mm:ss để xác nhận" (dùng `formatCountdown` sẵn có) và "Đã quá thời gian chờ quán xác nhận" khi hết. Mỗi lần làm mới (D108) số giây mới làm khóa đổi nên mốc được đặt lại. `confirmDeadline` không dùng để tính. Không sửa `CountdownTimer` (nhãn hết hạn "Đã hết hạn" của nó không khớp câu spec). Test: `anchorFromRemaining(412)` cho hiệu đúng 412 000 ms; `0` → hết hạn.

## D110. Ảnh: đối chiếu hợp đồng và cách xử lý (yêu cầu 3)

**Đối chiếu:** P4 thực đơn (`public-api.md` mục 5) mỗi món chỉ có `id`, `name`, `description`, `price`, `available`; 007 ghi rõ "P4 – thực đơn: không đổi" và danh sách trường cấm có "đường ảnh". P2 tìm món cũng không có ảnh ("Ảnh: `GET /dishes/{id}/image` (phản hồi không chứa đường ảnh)"). ⇒ **thực đơn và tìm món không có trường ảnh hay cờ có ảnh.** Giỏ (`cart-api.md` mục 1) và chi tiết đơn (`common.md` mục 6) có `imageUrl` là đường tương đối qua Gateway hoặc `null` (008 D85). Quán: P1 có `hasLogo`; P3 có `hasLogo`, `hasCover`; ảnh ở `GET /restaurants/{id}/logo`, `/cover`.

**Quyết định:** hàm thuần `lib/imageUrls.ts`:
- `gatewayUrl(path)` = `http.defaults.baseURL` + đường tương đối (dùng cho `imageUrl` của giỏ và đơn; `null` → không `src`);
- `dishImageUrl(dishId)`, `restaurantLogoUrl(id)`, `restaurantCoverUrl(id)` dựng đường công khai đầy đủ.

| Chỗ | Cách |
|---|---|
| Hàng món ở thực đơn, hàng món ở tab Món, hộp thoại thêm món | **luôn thử** `dishImageUrl(id)`; `ImageWithFallback` hiện khung trung tính khi `404` (món chưa có ảnh) hay lỗi |
| Dòng giỏ, dòng đơn (không hiện ở danh sách đơn) | `imageUrl` khác `null` → `gatewayUrl`; `null` → khung trung tính, không gọi |
| Thẻ quán, phần đầu quán | `hasLogo` / `hasCover` đúng mới gọi; sai → khung trung tính (logo) hoặc dải nền `bg-muted` thấp (bìa) |

`<img>` không chịu CORS nên gọi thẳng Gateway được; các đường ảnh công khai không bị giới hạn tần suất (005 D22, 007 gateway-delta). Hệ quả đã biết: món không có ảnh sinh một yêu cầu `404` trong tab Network (chấp nhận; không lỗi cho người dùng; trình duyệt nhớ phản hồi theo `Cache-Control`). Thêm cờ ảnh vào P4 là sửa backend, ngoài phạm vi.

## D111. Kích thước trang (yêu cầu 4)

| Danh sách | `size` | Lý do |
|---|---|---|
| Quán ở trang chủ | 12 | lưới 4 cột × 3 hàng ở 1280px (ảnh 01); 11 quán công khai vừa một trang, ca nhiều trang kiểm bằng `size` của adapter giả trong test |
| Tab Quán ở tìm kiếm | 12 | lưới 3 cột × 4 hàng (ảnh 02, cột trái là bộ lọc) |
| Tab Món ở tìm kiếm | 10 | hàng ngang, 10 hàng vừa hai màn hình |
| Đơn của tôi | 10 | ảnh 07 (6 mục mỗi màn hình) |

Đều trong 1–100 của hợp đồng (006 mục 1, 008 `common.md` mục 4). Thực đơn và loại hình không phân trang (hợp đồng không có). Phân trang bằng nút số trang (clarify 2026-12-08): thành phần chung `Pagination` hiện tối đa 7 nút (đầu, cuối, quanh trang hiện tại, "…"), ẩn khi `totalPages ≤ 1`.

## D112. Thẻ quán dạng lưới và trạng thái mở cửa

**Quyết định:** mở rộng `components/RestaurantCard.tsx` **cộng thêm** prop `variant: "row" | "tile"` (mặc định `"row"`, giữ nguyên hiển thị cũ cho trang dev) và `operatingStatus?: "OPEN" | "PAUSED"`. Biến thể `tile`: khung trên tỉ lệ 16:9 nền `bg-muted` với logo vuông 72px ở giữa (hoặc biểu tượng khung trung tính), dưới là tên (2 dòng) + `StatusBadge` trạng thái mở cửa, loại hình, đánh giá hoặc "Chưa có đánh giá", phí giao; **không** khóa con trỏ khi quán nghỉ (khách vẫn xem thực đơn). Thẻ bọc trong `Link` ở trang gọi.

**Lý do:** ảnh 01, 02 là lưới thẻ dọc; quy luật 11.4 cấm "tự chế" thẻ riêng ở từng trang, nên mở rộng thành phần chung. Ảnh món lớn trong mockup không có nguồn API (spec bảng "Khác với ảnh tham chiếu").

## D113. Nhãn còn thiếu ở `lib/status.ts` (điều kiện 6)

Đối chiếu nhãn spec cần với `STATUS_MAP` hiện có:

| Cần | Hiện có | Thêm |
|---|---|---|
| Trạng thái mở cửa quán (`operatingStatus` P1/P3, và `acceptingOrders` của giỏ) | không có | domain mới `operating`: `OPEN` "Đang mở" (`success`), `PAUSED` "Tạm nghỉ" (`neutral`) |
| Trạng thái thanh toán của đơn (`paymentStatus` ở `common.md` mục 5: `UNPAID`, `PAID`, `REFUNDED`) | domain `payment` là `payments.status` (`PENDING`, `PAID`…), **không có `UNPAID`** | domain mới `orderPayment`: `UNPAID` "Chưa thanh toán" (`warning`), `PAID` "Đã thanh toán" (`success`), `REFUNDED` "Đã hoàn tiền" (`info-light`) |
| Phương thức thanh toán (`paymentMethod`) | không có | `PAYMENT_METHOD_LABELS`: `COD` "Thanh toán khi nhận hàng (COD)", `VNPAY` "VNPay" (để 012 dùng; 009 chỉ hiện COD) |
| Trạng thái đơn, lý do hủy | đủ 7 trạng thái và 5 lý do | không thêm |

`STATUS_DOMAIN_TITLES` thêm hai tiêu đề tương ứng (trang dev tự hiện hai nhóm mới). Giỏ có `acceptingOrders` (boolean) → hiển thị `operating` `OPEN`/`PAUSED`. Cập nhật bảng mục 6 của `docs/frontend-quy-luat-giao-dien.md` cho khớp (ở Phase cuối).

## D114. Thành phần giao diện mới và mã shadcn/ui sẽ chép (yêu cầu 6)

**Không thêm gói npm nào.** Danh sách cần sinh viên duyệt:

**Đã duyệt (sinh viên, 2026-12-08):** chép `dialog` và `tabs` của shadcn/ui vào `components/ui/`, không thêm gói npm.

| Thứ | Loại | Lý do | Gói phụ thuộc |
|---|---|---|---|
| `components/ui/dialog.tsx` | mã shadcn/ui chép vào (`npx shadcn add dialog`) | hộp thoại "Thêm vào giỏ" có nút đóng, không phải hộp xác nhận | `radix-ui` 1.8.1 **đã có** (như `alert-dialog.tsx`) |
| `components/ui/tabs.tsx` | mã shadcn/ui chép vào | hai tab Quán/Món của tìm kiếm có điều hướng bàn phím đúng chuẩn | `radix-ui` đã có |
| `components/QuantityStepper.tsx` | thành phần dự án | đã liệt kê ở quy luật mục 5.3 nhưng chưa dựng | không |
| `components/Pagination.tsx` | thành phần dự án | phân trang số (D111) | không |
| `components/EmptyState.tsx` | thành phần dự án | đã liệt kê ở mục 5.3 nhưng chưa dựng | không |

Kiểm sau khi chép: `package.json` và `package-lock.json` **không đổi**. Nếu lệnh `shadcn add` đòi thêm gói thì dừng và hỏi. Nếu lệnh đổi `package.json`, `package-lock.json`, `components.json` hoặc `src/index.css` thì hoàn lại tệp đó, chỉ giữ `ui/dialog.tsx`, `ui/tabs.tsx`. Nút radio cho chọn loại hình ở bộ lọc dùng `<input type="radio">` thuần (không cần `radio-group`). Thông báo ngắn ("Đã thêm {món} vào giỏ", "Đã hủy đơn") là vùng `aria-live` tại chỗ, tự ẩn sau 3 giây; **không** thêm thư viện toast.

## D115. Biểu tượng loại hình

**Đối chiếu:** `GET /cuisine-types` trả `{id, name, slug, icon, displayOrder}`; `icon` là đường `/icons/cuisine/<slug>.svg` chỉ có trong `V2__seed_cuisine_types.sql`; **không service nào phục vụ đường này** và `frontend/public/` cũng không có (tìm 2026-12-08).

**Quyết định:** không dùng trường `icon`. Tệp `features/restaurants/cuisineIcons.ts` ánh xạ `slug` → biểu tượng lucide-react 1.74.0 (12 slug của V2), slug lạ → `UtensilsCrossed`. Chip loại hình dùng thứ tự `displayOrder` (thứ tự mảng server trả).

## D116. Thanh trên, chân trang và bố cục máy tính

**Quyết định:**
- `layouts/CustomerLayout.tsx` viết lại: thanh trên là **một** thành phần `layouts/CustomerHeader.tsx` (logo; ô tìm kiếm `features/restaurants/components/HeaderSearch` ẩn khi `pathname === "/"`; cụm tài khoản theo D101: khách hàng → "Đơn của tôi" (đậm màu `action` khi ở `/don-hang*`), `features/cart/components/CartButton` (biểu tượng `ShoppingCart` + huy hiệu `lineCount`, ẩn số khi 0), `AccountBar`; chưa đăng nhập → "Đăng nhập", "Đăng ký"; vai trò khác → `AccountBar` có dòng vai trò). Chân trang `layouts/CustomerFooter.tsx` (DishDy, năm lấy từ hằng số build, "Đồ án 2 · Thanh toán khi nhận hàng (COD)", liên kết "Đăng ký đối tác" khi chưa đăng nhập).
- Khung nội dung giữ `max-w-6xl` (1152px) như 003. Chỉ thiết kế cho ~1280px (clarify 2026-12-08): lưới cố định số cột (4 ở trang chủ, 3 ở tìm kiếm), trang quán 3 cột `[220px_1fr_300px]`, giỏ và đặt hàng 2 cột `[1fr_340px]`. Cột danh mục và khung giỏ bên phải dùng `position: sticky`; đánh dấu danh mục đang xem bằng `IntersectionObserver` của trình duyệt (không thư viện).
- Không xóa các lớp `md:`/`sm:` sẵn có của 003; không thêm mới cho điện thoại.

## D117. Hiển thị mô tả quán và chữ do người dùng nhập

Mô tả quán, tên món, ghi chú hiển thị bằng nút văn bản của React (tự thoát), không bao giờ `dangerouslySetInnerHTML`; mô tả dùng `whitespace-pre-line` để giữ `\n` (007 public-api-delta mục 3). Không có `description` (`null`) thì ẩn khối.

## D118. Thao tác ở trang giỏ và khung giỏ

- Bộ chọn số lượng: mỗi lần bấm gửi một `PATCH /cart/items/{lineId}` `{quantity}`; dòng khóa khi đang chờ (không gom nhiều lần bấm, không cập nhật lạc quan: số hiển thị là số server trả). Nút giảm khóa ở 1; xóa dòng bằng nút thùng rác riêng (không hỏi xác nhận; xóa cả giỏ mới hỏi).
- Ghi chú: "Thêm ghi chú"/"Sửa" mở ô nhập tại dòng với "Lưu", "Hủy"; lưu gửi `PATCH {note}` (`""` để bỏ ghi chú, đúng `cart-api.md` mục 4). Bộ đếm 200.
- Sau `CART_LINE_NOT_FOUND` hoặc `CART_QUANTITY_EXCEEDED`: hiện lỗi ở dòng và gọi lại `GET /cart`.
- Hộp thoại đổi quán (`CART_RESTAURANT_CONFLICT`): dùng `ConfirmDialog` (tiêu đề "Giỏ đang có món của quán khác", mô tả nêu `details.currentRestaurant.name`, nút "Xóa giỏ và thêm", nút hủy "Giữ giỏ cũ"); đồng ý → gửi lại đúng thân với `replaceCart: true`.

## D119. Trang đặt hàng: luồng và hộp thoại kết quả

- Mở trang: đọc `["cart", userId]` (gọi lại `GET /cart` khi vào trang để tổng mới nhất). Giỏ trống → `EmptyState`; có dòng `available=false` hoặc `restaurant.acceptingOrders=false` → thông báo và liên kết về giỏ, nút "Đặt hàng" khóa.
- `PRICE_CHANGED`: ghi `details.cart` vào `["cart", userId]`, hộp thoại `AlertDialog` "Giá đã thay đổi" nêu tổng cũ và `details.cart.total`, một nút "Xem lại"; khóa của lần sau là khóa mới (D105, fingerprint đổi vì `expectedTotal` đổi).
- `DISH_UNAVAILABLE`: ghi `details.cart`, hộp thoại liệt kê `removedLines[].name ?? "Món không còn bán"` kèm ghi chú; giỏ còn lại trống → về `/gio-hang`.
- `RESTAURANT_NOT_ACCEPTING_ORDERS`, `CART_EMPTY`: khung `Alert` đầu cột tóm tắt; tải lại giỏ.
- Lỗi D105 `isRetryableOrderError`: khung `Alert` kèm nút "Thử lại" gửi lại đúng thân và khóa cũ.
- Thành công `201` hoặc `200`: `navigate("/don-hang/" + id, { replace: true })` (bấm quay lại không về trang đặt hàng đã dùng).

## D120. Tiến trình đơn trên trang chi tiết

Năm bước và mốc giờ lấy từ các trường thời điểm của `OrderDetail` (`createdAt`, `confirmedAt`, `preparingAt`, `deliveringAt`, `completedAt`) — hàm thuần `orderSteps(order)` trả danh sách bước `{label, at|null, state: done|current|todo}`; đơn `CANCELLED` trả thêm khối hủy (`cancelReason` → `CANCEL_REASON_LABELS`, `cancelNote`, `cancelledAt`) và chỉ giữ các bước có mốc. `timeline` chỉ dùng làm nguồn dự phòng khi trường thời điểm thiếu. Test: đủ các trạng thái và đơn hủy ở từng bước.

## D121. Dữ liệu đơn để chụp ảnh duyệt (yêu cầu 5, phần dữ liệu)

**Đã duyệt (sinh viên, 2026-12-08):** script `scripts/seed-sample-orders.ps1` như dưới đây, kèm hai yêu cầu: (1) nghỉ ngắn khoảng 150 ms giữa các lời gọi API vì Gateway giới hạn khoảng 10 yêu cầu mỗi giây; (2) in lệnh SQL xóa đơn của khách mẫu ở cuối, không tự chạy.

**Quyết định:** một script dev mới `scripts/seed-sample-orders.ps1`, cùng phong cách `scripts/seed-sample-data.ps1` và `smoke-008.ps1`: **chỉ gọi API qua Gateway**, không INSERT, không đổi backend.
- Tài khoản khách mẫu `mau.khach01@example.com` (tiền tố `mau.` được `clean-test-data.ps1` giữ lại), mật khẩu `-SeedPassword` / `SEED_PASSWORD`, đăng ký nếu chưa có.
- Tạo **12 đơn** ở quán mẫu số 1 và số 2 (đủ hai trang với `size` 10), rồi dùng tài khoản chủ quán `mau.quan01`, `mau.quan02` đưa đơn tới: 2 `PENDING_CONFIRMATION`, 1 `CONFIRMED`, 1 `PREPARING`, 2 `DELIVERING`, 3 `COMPLETED`, 2 `CANCELLED` (`RESTAURANT_REJECTED` có lý do), 1 `CANCELLED` (`CUSTOMER_CANCELLED` có lý do). Một đơn ở quán 1 có món "Cơm niêu cá kho tộ" kèm ghi chú món dài và ghi chú giao hàng.
- Tìm mã quán bằng `GET /api/restaurant-service/restaurants/me` với token chủ quán; chỉ chọn món có `available = true` trong thực đơn công khai, theo tên: quán 1 "Cơm niêu cá kho tộ", "Canh chua cá lóc", "Trà tắc mật ong"; quán 2 "Phở bò tái nạm", "Bún bò Huế giò heo". Không chọn "Miến gà xé", "Hủ tiếu Nam Vang" (hết món) hay món tên rất dài của quán 1.
- Chạy lại: mỗi lần thêm 12 đơn mới (không xóa đơn cũ); in lệnh SQL để xóa đơn của khách mẫu như `smoke-008.ps1` (không tự chạy).
- Đơn `PENDING_CONFIRMATION` hết hạn 7 phút sau khi tạo: chụp ảnh đếm ngược ngay sau khi chạy script.

**Phương án lệnh tay** (nếu sinh viên không muốn thêm script): ghi đủ ở [quickstart.md](quickstart.md) mục 3: đặt đơn qua giao diện rồi gọi `POST /api/order-service/merchant/orders/{id}/confirm|start-preparing|start-delivering|complete|reject` bằng `Invoke-RestMethod` với token chủ quán.

## D122. Kiểm thử (yêu cầu 5, phần test)

Vitest 5.1.0 + Testing Library như 003 (`src/test/setup.ts`, adapter Axios tự viết `src/test/mockAdapter.ts`; không MSW, không thêm gói). Chỉ test **logic**; giao diện kiểm bằng ảnh chụp.

| Logic mới | Tệp test |
|---|---|
| Chọn khóa chống trùng | `features/orders/orderAttempt.test.ts`, `features/orders/hooks/usePlaceOrder.test.tsx` |
| Ánh xạ mã lỗi | `lib/commerceErrors.test.ts`; `lib/errors.test.ts` thêm ca `details` |
| Biểu mẫu đặt hàng | `features/orders/checkoutSchema.test.ts` |
| Làm mới định kỳ | `features/orders/pollInterval.test.ts`, `features/orders/hooks/useOrderDetail.test.tsx` |
| Bộ lọc trên địa chỉ trang | `features/restaurants/searchParams.test.ts`, `features/orders/ordersParams.test.ts` |
| Đếm ngược, tiến trình đơn | `features/orders/confirmCountdown.test.ts`, `features/orders/orderSteps.test.ts` |
| Giỏ: đổi quán gửi lại với `replaceCart` | `features/cart/hooks/useAddToCart.test.tsx` |
| Quay lại sau đăng nhập, vai trò khách | `features/auth/redirect.test.ts`, `features/auth/roles.test.ts`, `app/guards/accessMatrix.test.ts` (thêm ca) |
| Dựng đường ảnh | `lib/imageUrls.test.ts` |

Ảnh chụp: dùng công cụ trình duyệt có sẵn trong phiên (Playwright MCP) ở cửa sổ 1280×800; danh sách ảnh ở [quickstart.md](quickstart.md) mục 5. Không tuyên bố giao diện xong khi chưa mở xem ảnh (CLAUDE.md, quy luật 11.3).

## D123. Ngưỡng tách và ước lượng task (điều kiện 4)

**Kết quả (bước tasks, 2026-12-08, sinh viên đã duyệt):** `tasks.md` có **67 task** (Phase nền 23, P1 12, P2 15, P3 10, cuối 7), dưới ngưỡng khoảng 80 của `docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 4; **không tách**. Cách giữ số task thấp: gộp task test vào task mã cùng tệp logic, không tách task cho từng thành phần nhỏ. (Ước lượng ở bước plan cao hơn vì chưa gộp.)

## D124. Ghi chú tài liệu ở Phase đầu của implement (điều kiện 5)

Phase nền làm ba việc tài liệu, sinh viên duyệt ở điểm dừng sau Phase nền:
1. Ghi chú ở mục 0 của `docs/frontend-quy-luat-giao-dien.md`: quyết định chỉ làm máy tính ~1280px (2026-12-07, 2026-12-08), các mục bị bỏ qua (0, 3.1, 10, 11 phần 390px, tab dưới, thanh giỏ nổi, nút dính đáy, vùng bấm 44px), responsive làm sau và ghi vào hạn chế.
2. `docs/tham-chieu/ghi-chu.md`: mô tả tám ảnh `009-khach/` bằng lời (mật độ thẻ, thứ bậc chữ, vị trí nút chính, chia nhóm) theo mục 11.2, kèm bảng "khác với ảnh" của spec.
3. Không sửa `specs/003-.../contracts/ui-routes.md` (hợp đồng của tính năng đã xong); 009 ghi phần thêm ở `contracts/ui-routes-delta.md`, và mục 2.1 của quy luật đã có sẵn các đường này.

## D125. Món hết và quán tạm nghỉ ở thực đơn

Món `available=false`: dùng trạng thái `soldOut` sẵn có của `DishCard` (ảnh xám, nhãn "Hết món" thay giá, không có nút) — đây là cách "mờ đi" đã được duyệt ở 003 (giữ chữ màu thường để đủ tương phản), không thêm `opacity`. Quán `PAUSED`: `Alert` "Quán đang tạm nghỉ, chưa nhận đơn" dưới phần đầu; nút "Thêm" vẫn hiện nhưng `disabled`.

## D126. Phiên bản công cụ (tra `frontend/package.json` và `node_modules`, 2026-12-08)

React 19.3.1, React Router 8.5.1, TanStack Query 5.108.0, Axios 1.21.1, zod 4.6.7, react-hook-form 7.92.0, `@hookform/resolvers` ^7.0.7, Tailwind CSS 4.3.5, `radix-ui` 1.8.1, lucide-react 1.74.0, shadcn CLI ^4.23.0 (kiểu `radix-nova`), Vite 8.3.8, TypeScript 7.0.2, Vitest 5.1.0, jsdom ^31.0.1, Testing Library React ^16.3.3, oxlint ^1.90.0. Không đổi phiên bản nào.

## D127. Gateway cho phép header `Idempotency-Key` (ngoại lệ của FR-036, sinh viên duyệt 2026-12-08)

- **Quyết định**: thêm đúng một giá trị `"Idempotency-Key"` vào `setAllowedHeaders` của `api-gateway/src/main/java/vn/giaodoan/gateway/config/CorsConfig.java`, kèm test mới `api-gateway/src/test/java/vn/giaodoan/gateway/config/CorsConfigTest.java` (preflight từ `http://localhost:5173` với `Access-Control-Request-Headers: idempotency-key` trả 200 và `Access-Control-Allow-Headers` có `Idempotency-Key`; header lạ vẫn bị từ chối 403).
- **Lý do**: `POST /api/order-service/orders` bắt buộc header `Idempotency-Key` (D105) nên trình duyệt gửi preflight; Gateway chỉ cho `Authorization`, `Content-Type`, `X-Correlation-Id` nên preflight bị chặn ("Request header field idempotency-key is not allowed by Access-Control-Allow-Headers in preflight response") và đặt hàng từ giao diện thất bại như mất mạng. Phát hiện khi chụp ảnh P3 (T060); script và test đơn vị không thấy vì không qua trình duyệt.
- **Phạm vi**: không đổi phương thức, nguồn gốc, header lộ hay thứ tự bộ lọc. Hợp đồng `specs/001-nen-tang-he-thong/contracts/gateway-http.md` và `specs/003-giao-dien-xac-thuc/research.md` (mục 10) đã ghi thêm header này. T065 chỉ chấp nhận hai tệp Gateway trên ngoài `frontend`, `specs`, `docs`, `scripts/seed-sample-orders.ps1`.
- **Phương án loại**: proxy của Vite (lệch với cách chạy thật, che lỗi); bỏ header khỏi giao diện (mất chống đặt trùng, trái D105).

## D128. Viền focus riêng cho ô nhập (Phase cuối, yêu cầu của sinh viên, 2026-12-08)

- **Quyết định**: thêm token `--color-ring-field: #1d4ed8` (tương phản 6,70:1 trên nền trắng) vào `frontend/src/styles/theme.css`; ô nhập `ui/input.tsx`, ô nhiều dòng `ui/textarea.tsx` (tệp chung của 003) và ô tìm kiếm `features/restaurants/components/SearchBox.tsx` dùng `focus-visible:outline-ring-field`. Ghi dòng `ring-field` vào `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md`.
- **Lý do**: sinh viên yêu cầu xét lại viền focus ở T061; vòng `ring` cũ dễ lẫn với viền lỗi đỏ `destructive` của ô nhập. Màu xanh tách rõ khỏi viền lỗi và đủ tương phản 3:1 với nền (WCAG 1.4.11).
- **Phạm vi**: chỉ ô nhập; nút, liên kết, thẻ giữ `ring`. Sửa tệp chung nên đã chạy lại test của 003 (cùng `npm test`) và ghi vào `ket-qua.md`. Ảnh của 003 chưa chụp lại với viền mới (ghi ở điểm nghi ngờ).
- **Phương án loại**: đổi luôn `--color-ring` (ảnh hưởng mọi nút và liên kết của 003, phạm vi rộng hơn yêu cầu).
