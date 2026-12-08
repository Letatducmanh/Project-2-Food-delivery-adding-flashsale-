---

description: "Danh sách task của tính năng 009 – giao diện khách xem quán, giỏ hàng, đặt hàng COD và đơn của tôi"
---

# Tasks: Giao diện khách – xem quán, giỏ hàng, đặt hàng COD và đơn của tôi

**Input**: `specs/009-giao-dien-dat-hang-cod/` — [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md) (D98–D126), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Quy trình**: gọn theo `docs/cat-giam-pham-vi.md` mục 6. Implement chạy liền các Phase, chỉ **dừng hai chỗ**: cuối Phase N (T023, duyệt ảnh 1280px) và cuối Phase cuối (T067). Mỗi Phase kết thúc ở trạng thái `npm test`, `npm run lint`, `npm run build` xanh; **sinh viên tự commit** mỗi Phase (Claude không commit, không `git add`). Không đột biến thủ công, không `giai-thich-kiem-thu.md` (tính năng giao diện).

**Tests**: có (spec SC-009, plan D122). Logic thuần viết **test trước** (chạy đỏ rồi mới viết mã) trong **cùng task** với mã: D105, D106, D107, D108, D109, `orderSteps`, `loginRedirectState`, `searchParams`, `commerceErrors`. Giao diện không test tự động; kiểm bằng ảnh chụp 1280px (quickstart.md mục 5).

**Ràng buộc chung cho mọi task**: không đổi backend, Gateway, database; **không thêm gói npm** (`frontend/package.json`, `frontend/package-lock.json` không đổi); một instance Axios `frontend/src/lib/http.ts`; nhãn chỉ từ `frontend/src/lib/status.ts`; màu, chữ, khoảng cách chỉ từ `frontend/src/styles/theme.css`; không tính tiền ở giao diện (FR-007); không dùng giờ máy khách cho hạn (FR-007); chữ tiếng Việt (FR-005); mỗi trang đủ bốn trạng thái (FR-004); chỉ thiết kế cho ~1280px (FR-001).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: chạy song song được (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1, US2, US3 theo spec.md
- Đường dẫn tính từ gốc repo; `fe/` viết tắt cho `frontend/src/`

---

## Phase N: Nền (chặn mọi Phase sau)

**Mục tiêu**: tài liệu, kiểu dữ liệu, mã chung cộng thêm, thành phần chung, khung trang mới với thanh trên dùng chung, đường dẫn mới với trang giữ chỗ, script dữ liệu đơn.

### Tài liệu (D124)

- [ ] T001 [P] Thêm ghi chú vào mục 0 của `docs/frontend-quy-luat-giao-dien.md`: quyết định sinh viên 2026-12-07 và 2026-12-08 chỉ làm web máy tính ~1280px kể cả phần khách đặt hàng; bỏ qua yêu cầu responsive và duyệt 390px ở mục 0, 3.1, 10, 11; không làm tab dưới đáy, thanh giỏ nổi, nút dính đáy, vùng bấm 44px; không app native, không PWA; responsive làm sau nếu còn thời gian và ghi vào hạn chế; ảnh duyệt chỉ ~1280px. Ghi là bản chờ sinh viên duyệt (FR-001).
- [ ] T002 [P] Viết `docs/tham-chieu/ghi-chu.md`: với từng ảnh `docs/tham-chieu/009-khach/01-trang-chu.png` … `08-chi-tiet-don.png`, mô tả bằng lời mật độ thẻ, thứ bậc cỡ chữ (tên, giá, chữ phụ), vị trí nút chính, cách chia nhóm (quy luật mục 11.2); chép bảng "Khác với ảnh tham chiếu (có chủ đích)" của spec.md; ghi rõ ảnh chỉ là tham chiếu bố cục, không phải đặc tả.

### Kiểu dữ liệu và mã chung (cộng thêm)

- [ ] T003 [P] Tạo kiểu theo data-model.md mục 1–3: `fe/features/restaurants/api/types.ts` (`OperatingStatus`, `CuisineType` không có `icon`, `CuisineRef`, `Page<T>`, `RestaurantSummary` có `hasLogo`, `RestaurantDetail` có `street`, `ward`, `province`, `hasCover`, `description: string | null`, `MenuDish`, `MenuCategory` với `id: number | null; name: string | null`, `Menu`, `DishHit`); `fe/features/cart/api/types.ts` (`CartLine` với `name`, `imageUrl`, `note`, `unitPrice`, `lineTotal` có thể `null`; `CartView` với `restaurant: {id, name, acceptingOrders, deliveryFee} | null`; `AddToCartBody`; `UpdateCartLineBody`; hằng `EMPTY_CART = {restaurant: null, items: [], lineCount: 0, subtotal: 0, shippingFee: 0, total: 0, expiresAt: null}`; zod `cartViewSchema`, `currentRestaurantSchema = {id: number, name: string}`); `fe/features/orders/api/types.ts` (`OrderStatus` 7 giá trị, `PaymentStatus` `UNPAID|PAID|REFUNDED`, `CancelReason` 5 giá trị, `OrderSummary`, `OrderItem`, `OrderDetail` đúng `specs/008-order-service/contracts/common.md` mục 6, `PlaceOrderBody`; zod `removedLinesSchema` = mảng `{lineId: string, dishId: number, name: string | null, note: string | null}`, `currentStatusSchema`). Tạo kèm thư mục `api/`, `hooks/`, `components/`, `pages/` của ba tính năng (D98).
- [ ] T004 Mở rộng `fe/lib/errors.ts` theo [contracts/api-client-delta.md](contracts/api-client-delta.md): `ApiError` thêm `details?: Record<string, unknown>` (chỉ khi `details` của thân là đối tượng, không phải mảng/chuỗi) và `serverMessage?: string`; `normalizeAxiosError` điền hai trường; `messageFor` không đổi. Thêm ca vào `fe/lib/errors.test.ts` (đối tượng, mảng, chuỗi, `message` máy chủ); mọi ca cũ vẫn xanh (D103).
- [ ] T005 Test trước rồi mã: `fe/lib/commerceErrors.test.ts` rồi `fe/lib/commerceErrors.ts` — `commerceErrorMessage(error, context)` với `context` ∈ `browse`, `addToCart`, `editCart`, `placeOrder`, `cancelOrder`, trả đúng câu ở [contracts/error-messages.md](contracts/error-messages.md) cho từng mã (một ca mỗi mã khách gặp được ở `common.md` mục 3 và `RESTAURANT_NOT_FOUND`, `TOO_MANY_REQUESTS`); `INVALID_STATUS_TRANSITION` dùng `serverMessage`, thiếu thì "Đơn đã đổi trạng thái, không hủy được"; mã lạ rơi về `messageFor`; không bao giờ chuỗi rỗng. Kèm `readDetails(error, schema)` kiểm `details` bằng zod (sai hình dạng → `undefined`) và `isRetryableOrderError(error)` (mạng, hết giờ, `status = 503`, `code = ORDER_REQUEST_IN_PROGRESS`) (D104, D105, FR-005, FR-022, FR-029; SC-007).
- [ ] T006 [P] Test trước rồi mã: `fe/lib/imageUrls.test.ts` rồi `fe/lib/imageUrls.ts` — `gatewayUrl(path: string | null)` ghép `http.defaults.baseURL` (null → `undefined`), `dishImageUrl(dishId)` = `…/api/restaurant-service/dishes/{dishId}/image`, `restaurantLogoUrl(id)` = `…/restaurants/{id}/logo`, `restaurantCoverUrl(id)` = `…/restaurants/{id}/cover` (D110, FR-011).
- [ ] T007 [P] Thêm nhãn vào `fe/lib/status.ts` theo data-model.md mục 8: domain `operating` (`OPEN` "Đang mở" `success`, `PAUSED` "Tạm nghỉ" `neutral`), domain `orderPayment` (`UNPAID` "Chưa thanh toán" `warning`, `PAID` "Đã thanh toán" `success`, `REFUNDED` "Đã hoàn tiền" `info-light`), `PAYMENT_METHOD_LABELS` (`COD` "Thanh toán khi nhận hàng (COD)", `VNPAY` "VNPay"); thêm hai tiêu đề vào `STATUS_DOMAIN_TITLES`; cập nhật chú thích đầu tệp (số nhãn) (D113, FR-005).
- [ ] T008 Test trước rồi mã ở `fe/features/auth/`: (a) `roles.test.ts` và `fe/app/guards/accessMatrix.test.ts` thêm ca rồi sửa `roles.ts` — `isGuardedPath` thêm `/gio-hang`, `/thanh-toan`, `/don-hang` (kể cả `/don-hang/...`); `canAccess` cho ba khu này cần `CUSTOMER`; hàm mới `isCustomer(roles)`; (b) `redirect.test.ts` thêm ca rồi thêm `loginRedirectState(location)` vào `redirect.ts` trả `{ from: { pathname, search, hash } }`, ca: kết quả qua `isSafeInternalPath`, `resolveAfterLogin(from, ["CUSTOMER"])` trả lại `/quan/5?x#y`, `resolveAfterLogin(from, ["MERCHANT"])` với `from=/gio-hang` trả khu mặc định (D99, D100, FR-012; SC-008). Theo [contracts/ui-routes-delta.md](contracts/ui-routes-delta.md) mục 3–4.
- [ ] T009 Tạo `fe/features/auth/hooks/useCustomer.ts`: từ `useSession()` trả `{ status, userId: user?.id ?? null, isCustomer: status === "authenticated" && isCustomer(roles) }` (D101, FR-002).

### Thành phần chung

- [ ] T010 Chép `dialog` và `tabs` của shadcn/ui (đã duyệt D114) vào `fe/components/ui/dialog.tsx`, `fe/components/ui/tabs.tsx` bằng `npx shadcn add dialog tabs` trong `frontend/`; kiểm `git diff --stat frontend/package.json frontend/package-lock.json` rỗng và import đi từ `radix-ui`; nếu lệnh đòi thêm gói thì dừng và hỏi.
- [ ] T011 [P] Tạo ba thành phần chung (quy luật mục 5.3, D111, D114): `fe/components/QuantityStepper.tsx` (giá trị 1–99, nút giảm khóa ở 1, nút tăng khóa ở 99, `disabled` khi đang gửi, nhãn truy cập "Giảm số lượng", "Tăng số lượng"); `fe/components/Pagination.tsx` (nút số trang và mũi tên trước/sau, trang hiện tại nổi bật, mũi tên khóa ở đầu/cuối, tối đa 7 nút có "…", ẩn khi `totalPages ≤ 1`, `aria-label="Phân trang"`); `fe/components/EmptyState.tsx` (biểu tượng, câu, nút hành động tùy chọn) (FR-004, FR-009).
- [ ] T012 [P] Mở rộng `fe/components/RestaurantCard.tsx` cộng thêm (D112): prop `variant: "row" | "tile"` (mặc định `"row"`, hiển thị cũ không đổi) và `operatingStatus?: OperatingStatus`; biến thể `tile`: khung trên tỉ lệ 16:9 nền `bg-muted` với logo vuông 72px ở giữa (`ImageWithFallback`, ảnh chỉ khi có `imageUrl`), dưới là tên tối đa 2 dòng + `StatusBadge domain="operating"`, loại hình, đánh giá hoặc "Chưa có đánh giá", phí giao ("Miễn phí giao" khi 0); **không** khóa con trỏ khi quán nghỉ (FR-014).
- [ ] T013 Cập nhật trang dev `fe/dev/DevComponentsPage.tsx`: thêm `RestaurantCard` biến thể `tile` (mở, nghỉ, có/không logo, tên dài), `QuantityStepper` (1, 50, 99, khóa), `Pagination` (trang đầu, giữa, cuối, 1 trang), `EmptyState`, hai nhóm nhãn mới tự hiện từ `STATUS_MAP`.

### Khung trang và đường dẫn

- [ ] T014 Tạo `fe/features/cart/api/cartApi.ts` với `getCart()` (`GET /api/order-service/cart`) và `fe/features/cart/hooks/useCart.ts` (khóa `["cart", userId]`, `enabled` chỉ khi `useCustomer().isCustomer`, `refetchOnWindowFocus: true`) (D101, D102, FR-023).
- [ ] T015 [P] Tạo `fe/features/cart/components/CartButton.tsx`: liên kết tới `/gio-hang`, biểu tượng `ShoppingCart` của lucide-react, huy hiệu số `cart.lineCount` (ẩn khi 0 hoặc đang tải), `aria-label` "Giỏ hàng, N món" (FR-002, FR-023).
- [ ] T016 [P] Tạo `fe/layouts/CustomerFooter.tsx` và hằng `FOOTER_YEAR = 2026` trong `fe/lib/constants.ts`: "© 2026 DishDy · Đồ án 2 · Thanh toán khi nhận hàng (COD)" (dùng `BRAND_NAME`), liên kết "Đăng ký đối tác" (`/dang-ky-doi-tac`) chỉ khi chưa đăng nhập (D98, FR-003).
- [ ] T017 Tạo `fe/layouts/CustomerHeader.tsx` (thành phần thanh trên **duy nhất**, [contracts/ui-routes-delta.md](contracts/ui-routes-delta.md) mục 5): `Logo`; chỗ cho ô tìm kiếm (điền ở T027) ẩn khi `pathname === "/"`; đang khôi phục → khung xương; chưa đăng nhập → "Đăng nhập", "Đăng ký"; khách hàng → "Đơn của tôi" (màu `action` khi `pathname` bắt đầu bằng `/don-hang`), `CartButton`, `AccountBar`; vai trò khác → `AccountBar` có dòng vai trò. Viết lại `fe/layouts/CustomerLayout.tsx` dùng `CustomerHeader`, `NoticeBanner`, `Outlet`, `CustomerFooter`, khung `max-w-6xl` (D116, FR-001, FR-002, FR-003).
- [ ] T018 Sửa `fe/app/router.tsx` theo [contracts/ui-routes-delta.md](contracts/ui-routes-delta.md) mục 2: nhóm công khai `/`, `/tim-kiem`, `/quan/:id`, `*` trong `CustomerLayout`; nhóm `RequireAuth` → `RequireRole role="CUSTOMER"` → `CustomerLayout` cho `/gio-hang`, `/thanh-toan`, `/don-hang`, `/don-hang/:id`. Tạo trang giữ chỗ (tiêu đề trang + `EmptyState` "Đang làm") `fe/features/restaurants/pages/{HomePage,SearchPage,RestaurantPage}.tsx`, `fe/features/cart/pages/CartPage.tsx`, `fe/features/orders/pages/{CheckoutPage,OrdersPage,OrderDetailPage}.tsx`; xóa `fe/features/auth/pages/HomePage.tsx` và import cũ (D98, D99, FR-012).

### Script dữ liệu đơn (D121, đã duyệt)

- [ ] T019 [P] Viết `scripts/seed-sample-orders.ps1` theo phong cách `scripts/seed-sample-data.ps1` và `scripts/smoke-008.ps1` (khối `.SYNOPSIS`, `-Gateway`, `-SeedPassword` mặc định `$env:SEED_PASSWORD`, không in mật khẩu): đăng ký nếu chưa có rồi đăng nhập `mau.khach01@example.com`; đăng nhập `mau.quan01`, `mau.quan02`; tạo **12 đơn COD** ở quán mẫu số 1 và số 2 (tìm quán theo chủ quán, không theo mã cố định); đưa đơn tới: 2 `PENDING_CONFIRMATION`, 1 `CONFIRMED`, 1 `PREPARING`, 2 `DELIVERING`, 3 `COMPLETED`, 2 `CANCELLED` qua `reject` có lý do, 1 `CANCELLED` qua khách hủy có lý do; một đơn có ghi chú món dài và ghi chú giao hàng; **nghỉ ~150 ms giữa các lời gọi API** (Gateway giới hạn ~10 yêu cầu/giây); chỉ gọi API, không INSERT; cuối script **in** lệnh SQL xóa đơn của khách mẫu (như `smoke-008.ps1`), **không tự chạy**; mã thoát 0/1/2 như `smoke-008.ps1`.

### Kiểm Phase N

- [ ] T020 Chạy `npm test`, `npm run lint`, `npm run build` trong `frontend/`; sửa đến khi xanh; kiểm `package.json`, `package-lock.json` không đổi.
- [ ] T021 Chạy `scripts/seed-sample-orders.ps1` với backend thật (quickstart.md mục 1, 3); ghi số đơn theo trạng thái nhận được.
- [ ] T022 Chụp ảnh 1280×800 bằng Playwright MCP, lưu `specs/009-giao-dien-dat-hang-cod/anh/`: thanh trên ở ba trạng thái (chưa đăng nhập; `mau.khach01` có giỏ khác rỗng để thấy huy hiệu; chủ quán `mau.quan01`), trang dev `/dev/thanh-phan` phần thành phần mới; mở xem từng ảnh, tự liệt kê ít nhất 3 điểm chưa tốt theo quy luật mục 11.4 và sửa, chụp lại.
- [ ] T023 **DỪNG – điểm duyệt 1**: báo sinh viên ảnh chụp, những gì đã sửa, điểm còn nghi ngờ, ghi chú mục 0 (T001) và `ghi-chu.md` (T002) chờ duyệt. Chờ sinh viên duyệt và commit Phase N rồi mới làm tiếp.

**Checkpoint**: khung trang và đường dẫn mới chạy; các trang còn là giữ chỗ.

---

## Phase P1: User Story 1 – Duyệt quán, tìm kiếm, xem thực đơn (Priority: P1) 🎯 MVP

**Goal**: khách (kể cả chưa đăng nhập) xem trang chủ, tìm quán và món, mở trang quán xem thực đơn.

**Independent Test**: quickstart.md mục 4 bảng US1 (Q1–Q9) với dữ liệu mẫu, không đăng nhập.

- [ ] T024 [P] [US1] Test trước rồi mã: `fe/features/restaurants/searchParams.test.ts` rồi `fe/features/restaurants/searchParams.ts` — `normalizeKeyword` (bỏ U+0000, NFC, gộp khoảng trắng, cắt hai đầu; độ dài theo điểm mã), `isValidKeyword` (2–150), `parseHomeParams`/`toHomeSearch` (`loai`, `trang ≥ 1` mặc định 1), `parseSearchParams`/`toSearchSearch` (`q`, `loai`, `gia-tu`, `gia-den` số nguyên ≥ 0 tối đa 18 chữ số, `tab` `quan|mon` mặc định `quan`, `trang`), `toApiPage(trang) = trang − 1`; giá trị sai → mặc định, `gia-den < gia-tu` → bỏ cả hai; bỏ tham số bằng mặc định khi ghi; ca khứ hồi `parse(to(x)) = x`; đổi bộ lọc hay tab thì bỏ `trang` (D107, FR-008, FR-015).
- [ ] T025 [P] [US1] Tạo `fe/features/restaurants/api/restaurantsApi.ts` (A1–A5 của [contracts/api-usage.md](contracts/api-usage.md) mục 1: `getCuisineTypes`, `listRestaurants({cuisine?, q?, minPrice?, maxPrice?, page, size})`, `searchDishes({q, cuisine?, minPrice?, maxPrice?, page, size})`, `getRestaurant(id)`, `getMenu(id)`, gọi qua `http`) và các hook ở `fe/features/restaurants/hooks/`: `useCuisineTypes` (`staleTime` 10 phút), `useRestaurants` (size 12, `keepPreviousData`), `useSearchResults` (hai truy vấn song song: quán size 12, món size 10; `page` chỉ cho tab đang mở, tab kia `page 0`; món chỉ gọi khi `q` hợp lệ), `useRestaurant`, `useMenu` (khóa theo data-model.md mục 9) (D102, D111).
- [ ] T026 [P] [US1] Tạo `fe/features/restaurants/cuisineIcons.ts` (ánh xạ 12 slug của `database/restaurant-service/V2__seed_cuisine_types.sql` sang biểu tượng lucide-react, slug lạ → `UtensilsCrossed`; **không** dùng trường `icon` của API) và `fe/features/restaurants/components/CuisineChips.tsx` (chip theo thứ tự mảng server, chip đang chọn nổi bật `aria-pressed`, bấm lại chip đang chọn thì bỏ chọn; khung xương và lỗi có "Thử lại") (D115, FR-013).
- [ ] T027 [US1] Tạo `fe/features/restaurants/components/SearchBox.tsx` (hai cỡ `hero`, `header`; ô nhập `maxLength` 150, nút "Tìm kiếm", nút xóa từ khóa; gửi khi bấm hoặc Enter, **không** theo từng phím; `isValidKeyword` sai → báo "Nhập ít nhất 2 ký tự" dưới ô, không điều hướng; đúng → `/tim-kiem?q=…`; ở `/tim-kiem` hiện sẵn `q`) và gắn cỡ `header` vào `fe/layouts/CustomerHeader.tsx` (ẩn ở `/`) (FR-002, FR-015; US1 kịch bản 5, 10).
- [ ] T028 [US1] Viết `fe/features/restaurants/pages/HomePage.tsx` (ảnh 01, D111, D112): phần đầu (tiêu đề "Hôm nay bạn muốn ăn gì?", một dòng giới thiệu, `SearchBox` cỡ `hero`, **không** ảnh trang trí), khối "Loại hình" (`CuisineChips`, ghi `loai` lên URL), tiêu đề "Quán trên DishDy · {totalElements} quán" kèm "Quán đang mở xếp trước, rồi theo điểm đánh giá", lưới 4 cột `RestaurantCard variant="tile"` (logo qua `restaurantLogoUrl` chỉ khi `hasLogo`; `rating` null khi `ratingCount = 0`) bọc `Link` tới `/quan/:id`, `Pagination` (cuộn về đầu danh sách khi đổi trang); bốn trạng thái: khung xương 12 thẻ, rỗng (`EmptyState` "Chưa có quán nào thuộc loại hình này" + "Xem tất cả"), lỗi (`ErrorState` với câu `commerceErrorMessage(…, "browse")` + "Thử lại"), `trang` vượt `totalPages` → rỗng có nút về trang 1; không banner Flash Sale (FR-004, FR-008, FR-009, FR-013, FR-014, FR-038; US1 kịch bản 1–5).
- [ ] T029 [P] [US1] Tạo `fe/features/restaurants/components/SearchFilters.tsx` (ảnh 02): khung "Bộ lọc" có "Xóa bộ lọc"; "Loại hình" là `<input type="radio">` thuần theo danh sách server; "Khoảng giá món" hai ô số nguyên từ 0 ("từ", "đến") với chú thích "Chỉ hiện quán có món trong khoảng này"; "Áp dụng"; kiểm ở giao diện: không phải số nguyên từ 0 hoặc quá 18 chữ số → lỗi tại ô, "đến" nhỏ hơn "từ" → "Giá cao nhất không được nhỏ hơn giá thấp nhất", không gửi; hiện `errors[]` của server tại đúng ô (`cuisine`, `minPrice`, `maxPrice`) (FR-015; US1 kịch bản 7, 11).
- [ ] T030 [P] [US1] Tạo `fe/features/restaurants/components/DishHitRow.tsx`: một hàng món tìm thấy (ảnh `dishImageUrl` với khung trung tính khi lỗi, tên tối đa 2 dòng, `PriceTag`, tên quán + `StatusBadge domain="operating"` chỉ khi `PAUSED`, phí giao, `Badge` "Hết món" khi `available = false`); cả hàng là `Link` tới `/quan/{restaurant.id}`; **không** nút thêm giỏ (FR-016; US1 kịch bản 8).
- [ ] T031 [US1] Viết `fe/features/restaurants/pages/SearchPage.tsx` (ảnh 02): không có `q` hợp lệ → lời nhắc nhập từ khóa, không gọi server; tiêu đề `Kết quả cho "{q}"` + "{n} quán · {m} món"; bố cục 2 cột (bộ lọc trái 260px); `Tabs` "Quán (n)" / "Món (m)" ghi `tab` lên URL; tab Quán lưới 3 cột `RestaurantCard variant="tile"` size 12; tab Món danh sách `DishHitRow` size 10; `Pagination` theo tab; rỗng từng tab: "Không tìm thấy {quán|món} nào cho "{q}"" + gợi ý đổi từ khóa hoặc bỏ bớt bộ lọc + "Xóa bộ lọc" khi có bộ lọc (C20 của 006); lỗi `400` tại `q` → dưới ô tìm kiếm; lỗi `429` → "Bạn thao tác quá nhanh, thử lại sau giây lát" + "Thử lại"; khung xương theo hình khối thật (FR-004, FR-008, FR-009, FR-015, FR-016; US1 kịch bản 6–11).
- [ ] T032 [P] [US1] Tạo `fe/features/restaurants/components/RestaurantHero.tsx` (ảnh 03): ảnh bìa qua `restaurantCoverUrl` chỉ khi `hasCover` (không có → dải `bg-muted` thấp, không ảnh giả), logo qua `restaurantLogoUrl` chỉ khi `hasLogo` (không có → khung trung tính), tên, `StatusBadge domain="operating"`, loại hình, đánh giá hoặc "Chưa có đánh giá", phí giao, địa chỉ "{street}, {ward}, {province}", mô tả `whitespace-pre-line` bằng nút văn bản React (không `dangerouslySetInnerHTML`; `null` → ẩn khối); quán `PAUSED` → `Alert` "Quán đang tạm nghỉ, chưa nhận đơn" (D117, D125, FR-017, FR-018; US1 kịch bản 12, 16).
- [ ] T033 [P] [US1] Tạo `fe/features/restaurants/components/MenuSections.tsx` và `CategoryNav.tsx` (ảnh 03): danh mục theo thứ tự server, nhóm `id: null` tiêu đề "Món khác" đứng cuối; mỗi món là `DishCard` (ảnh `dishImageUrl`, tên, mô tả, giá; `soldOut` khi `available = false` — ảnh xám, "Hết món", không nút, D125) với `action` do trang truyền vào; `CategoryNav` cột trái sticky liệt kê "{tên} ({số món})", bấm cuộn tới mục, đánh dấu mục đang xem bằng `IntersectionObserver`; `categories: []` → `EmptyState` "Quán chưa có món nào" và ẩn `CategoryNav` (D116, FR-017, FR-018; US1 kịch bản 13–15, 17).
- [ ] T034 [US1] Viết `fe/features/restaurants/pages/RestaurantPage.tsx`: `:id` không khớp số nguyên dương → trạng thái "Không tìm thấy quán" + nút về trang chủ, **không** gọi server; `404 RESTAURANT_NOT_FOUND` → cùng trạng thái; bố cục 3 cột `[220px_1fr_300px]` (`RestaurantHero` trên cùng, `CategoryNav`, `MenuSections`, cột phải để trống cho T042); nút "Thêm" (biến thể viền, biểu tượng `Plus`): quán `PAUSED` → `disabled`; chưa đăng nhập → `navigate("/dang-nhap", { state: loginRedirectState(location) })`; đã đăng nhập không phải khách hàng → thông báo tại chỗ "Chỉ tài khoản khách hàng mới đặt món được", không gọi server; khách hàng → gọi `onAdd(dish)` (nối ở T041); khung xương phần đầu + thực đơn; lỗi có "Thử lại" (FR-004, FR-012, FR-017–FR-019; US1 kịch bản 12–18; US2 kịch bản 1, 6).
- [ ] T035 [US1] Kiểm P1: `npm test`, `npm run lint`, `npm run build` xanh; chạy quickstart.md mục 4 bảng US1 (Q1–Q9); chụp ảnh 1280px các ca P1 ở quickstart.md mục 5 (trang chủ, lọc loại hình, tìm kiếm hai tab, rỗng, lỗi bộ lọc, quán có/không bìa, quán tạm nghỉ, món tên dài, không tìm thấy quán, bốn trạng thái), mở xem từng ảnh, liệt kê ít nhất 3 điểm chưa tốt mỗi trang và sửa. Điểm commit P1 (sinh viên commit).

**Checkpoint**: US1 chạy độc lập; khách chưa đăng nhập duyệt được toàn bộ.

---

## Phase P2: User Story 2 – Giỏ hàng và đặt hàng COD (Priority: P2)

**Goal**: khách hàng thêm món, sửa giỏ, đặt hàng COD an toàn trước bấm trùng và lỗi tạm thời.

**Independent Test**: quickstart.md mục 4 bảng US2 (G1–G10) với một tài khoản khách.

- [ ] T036 [P] [US2] Test trước rồi mã: `fe/features/cart/cartReadiness.test.ts` rồi `fe/features/cart/cartReadiness.ts` — `cartReadiness(cart)` trả `empty` (`restaurant === null` hoặc không dòng), `restaurantClosed` (`acceptingOrders === false`), `hasUnavailable` (có dòng `available === false`), `ready`; thứ tự ưu tiên đúng như data-model.md mục 2; không tính tiền (FR-026).
- [ ] T037 [US2] Mở rộng `fe/features/cart/api/cartApi.ts` (C2–C5: `addToCart(body)` `POST /cart/items` thân `{dishId, quantity, note?, replaceCart?}`; `updateCartLine(lineId, body)` `PATCH /cart/items/{lineId}` thân `{quantity}` hoặc `{note}` (`""` để bỏ ghi chú); `removeCartLine(lineId)` `DELETE /cart/items/{lineId}`; `clearCart()` `DELETE /cart` `204`). Test trước `fe/features/cart/hooks/useAddToCart.test.tsx` (adapter giả `fe/test/mockAdapter.ts`): `409 CART_RESTAURANT_CONFLICT` có `details.currentRestaurant` → hook báo trạng thái xung đột với tên quán, không ghi giỏ; xác nhận → gửi lại **đúng** `dishId`, `quantity`, `note` kèm `replaceCart: true` và ghi `CartView` vào `["cart", userId]`; từ chối → không gửi gì. Rồi viết hook ở `fe/features/cart/hooks/`: `useAddToCart`, `useUpdateCartLine`, `useRemoveCartLine`, `useClearCart` — mọi thành công ghi thẳng `setQueryData(["cart", userId], …)` (clear ghi `EMPTY_CART`); `CART_LINE_NOT_FOUND`, `CART_QUANTITY_EXCEEDED` khi sửa → gọi lại `GET /cart`; `DISH_UNAVAILABLE`, `DISH_NOT_FOUND`, `RESTAURANT_NOT_ACCEPTING_ORDERS` khi thêm → làm mất hiệu lực `["restaurant", id]`, `["menu", id]` (D102, D118, FR-021–FR-023, FR-025).
- [ ] T038 [P] [US2] Tạo `fe/features/cart/components/AddToCartDialog.tsx` (ảnh 04, `ui/dialog`): ảnh `dishImageUrl`, tên, mô tả, `PriceTag` đơn giá; "Ghi chú cho quán (không bắt buộc)" `Textarea` tối đa **200** ký tự kèm bộ đếm `n/200`; `QuantityStepper` 1–99 mặc định 1; nút phụ "Hủy", nút chính "Thêm vào giỏ" (**không** kèm số tiền); khóa khi đang gửi; lỗi hiện trong hộp thoại bằng `commerceErrorMessage(…, "addToCart")`, không đóng; thành công thì đóng (FR-010, FR-020, FR-022; US2 kịch bản 2, 3, 5).
- [ ] T039 [P] [US2] Tạo `fe/features/cart/components/CartConflictDialog.tsx` dùng `ConfirmDialog`: tiêu đề "Giỏ đang có món của quán khác", mô tả "Giỏ hàng đang có món của {currentRestaurant.name}. Xóa giỏ cũ để thêm món của quán này?", nút xác nhận "Xóa giỏ và thêm", nút hủy "Giữ giỏ cũ" (FR-021; US2 kịch bản 4).
- [ ] T040 [P] [US2] Tạo `fe/features/cart/components/CartLineItem.tsx` (dùng chung cho khung giỏ và trang giỏ, prop `compact`): ảnh `gatewayUrl(imageUrl)` (null → khung trung tính; ẩn ở `compact`), tên (`null` → "Món không còn bán"), đơn giá "{giá} / phần", ghi chú hoặc liên kết "Thêm ghi chú"; "Sửa"/"Thêm ghi chú" mở ô nhập tại dòng tối đa 200 ký tự với "Lưu", "Hủy" (lưu gửi `PATCH {note}`, `""` bỏ ghi chú); `QuantityStepper` mỗi lần bấm gửi `PATCH {quantity}`, dòng khóa khi chờ, số hiển thị là số server trả (không cập nhật lạc quan); `lineTotal`; nút thùng rác xóa dòng (không hỏi xác nhận; ẩn ở `compact`); `available = false` → ảnh xám, `Badge` "Hết món", không giá; lỗi tại dòng bằng `commerceErrorMessage(…, "editCart")` (D118, FR-010, FR-025, FR-026; US2 kịch bản 12, 14).
- [ ] T041 [US2] Tạo `fe/features/cart/components/MiniCart.tsx` (ảnh 03, cột phải sticky của trang quán, chỉ khi `isCustomer`): ba dạng theo data-model.md mục 2 — giỏ của quán này (tên quán, `CartLineItem compact` cho từng dòng, "Tạm tính", "Phí giao", "Tổng cộng" từ server, nút chính "Xem giỏ hàng" tới `/gio-hang`); giỏ quán khác ("Giỏ đang có món của {tên quán}" + "Tổng cộng" + "Xem giỏ hàng", không liệt kê dòng); giỏ trống ("Giỏ hàng trống" + gợi ý bấm "Thêm", không nút); vùng `aria-live` "Đã thêm {món} vào giỏ" tự ẩn sau 3 giây. Nối vào `fe/features/restaurants/pages/RestaurantPage.tsx`: `onAdd` mở `AddToCartDialog`, xung đột mở `CartConflictDialog`, cột phải hiện `MiniCart` (D114, D116, FR-020, FR-021, FR-024; US2 kịch bản 2–4, 8–10).
- [ ] T042 [P] [US2] Tạo `fe/features/cart/components/OrderTotals.tsx` (dùng chung giỏ, đặt hàng, chi tiết đơn): các dòng "Tạm tính", "Phí giao", "Tổng cộng" nhận số từ server và in bằng `formatMoney`; **không** cộng trừ; và `fe/features/cart/components/CheckoutSteps.tsx` (chỉ dẫn "1 Giỏ hàng → 2 Đặt hàng", bước đã xong có dấu `Check`) (FR-007, FR-025, FR-027).
- [ ] T043 [US2] Viết `fe/features/cart/pages/CartPage.tsx` (ảnh 05): gọi lại `GET /cart` khi vào trang; bố cục 2 cột `[1fr_340px]`; `CheckoutSteps` bước 1; khối "Giỏ hàng của bạn" có "Xóa giỏ hàng" (mở `ConfirmDialog` "Xóa toàn bộ giỏ hàng?" nút "Xóa giỏ hàng"), tên quán + `StatusBadge domain="operating"` theo `acceptingOrders` + phí giao, danh sách `CartLineItem`, liên kết "Thêm món khác từ quán này" tới `/quan/{restaurant.id}`; khối "Tóm tắt đơn hàng" `OrderTotals`, nút chính "Tiến hành đặt hàng" tới `/thanh-toan`, câu "Giá và tình trạng món được kiểm tra lại khi bạn đặt hàng"; theo `cartReadiness`: `hasUnavailable` → `Alert` "Có món đã hết, hãy xóa món đó để đặt hàng" và khóa nút; `restaurantClosed` → `Alert` "Quán đang tạm nghỉ, chưa đặt được" và khóa nút; `empty` → `EmptyState` "Giỏ hàng trống" + "Xem quán" tới `/`; khung xương; lỗi (`503`) có "Thử lại" (FR-004, FR-025, FR-026; US2 kịch bản 11–16).
- [ ] T044 [P] [US2] Test trước rồi mã: `fe/features/orders/checkoutSchema.test.ts` rồi `fe/features/orders/checkoutSchema.ts` (zod) — `recipientName` trim 1–100; `recipientPhone` bỏ mọi khoảng trắng và `.` rồi khớp `^0\d{9}$` ("Số điện thoại phải gồm 0 và 9 chữ số"); `deliveryStreet` trim 1–255; `deliveryWard`, `deliveryProvince` trim 1–100; `deliveryNote` trim ≤ 255, tùy chọn; độ dài đếm theo điểm mã (`[...s].length`); giá trị đầu sáu chuỗi rỗng (không nhớ lần trước); `toPlaceOrderBody(values, expectedTotal)` trả `{paymentMethod: "COD", expectedTotal, …}` đã chuẩn hóa, ghi chú rỗng bỏ khỏi thân; ca: chữ có dấu tiếng Việt đúng 100 ký tự qua, 101 không; "090 123.4567" → "0901234567" (D106, FR-027; US2 kịch bản 17, 18).
- [ ] T045 [P] [US2] Test trước rồi mã: `fe/features/orders/orderAttempt.test.ts` rồi `fe/features/orders/orderAttempt.ts` theo data-model.md mục 5 — `fingerprint(body)` JSON ổn định; `keyFor(prev, body)` giữ khóa cũ khi `prev` có và fingerprint trùng, ngược lại khóa mới `crypto.randomUUID()`; `afterResult(prev, outcome)`: thành công → `null`; lỗi `isRetryableOrderError` (mạng, hết giờ, `503`, `ORDER_REQUEST_IN_PROGRESS`) → giữ `prev`; lỗi khác (`PRICE_CHANGED`, `DISH_UNAVAILABLE`, `RESTAURANT_NOT_ACCEPTING_ORDERS`, `CART_EMPTY`, `400`, `500`, mã lạ) → `null`; ca: sửa một trường hoặc đổi `expectedTotal` sau lỗi mạng → khóa mới; khóa khớp `[A-Za-z0-9_-]{8,64}` (D105, FR-028; SC-003).
- [ ] T046 [US2] Tạo `fe/features/orders/api/ordersApi.ts` với `placeOrder(body, key)` (`POST /api/order-service/orders`, header `Idempotency-Key: key`) và `fe/features/orders/hooks/usePlaceOrder.ts` giữ `OrderAttempt` trong `useRef`, chặn gửi khi đang chờ; thành công `201`/`200` → ghi `EMPTY_CART` vào `["cart", userId]`, ghi `OrderDetail` vào `["order", userId, id]`, làm mất hiệu lực `["orders", userId]`, trả `id`; `PRICE_CHANGED`/`DISH_UNAVAILABLE` → ghi `details.cart` (qua `readDetails`) vào `["cart", userId]`, trả kết quả có `removedLines`. Test trước `fe/features/orders/hooks/usePlaceOrder.test.tsx` (adapter giả): mất mạng rồi thử lại gửi **cùng** `Idempotency-Key`; `PRICE_CHANGED` rồi đặt lại gửi khóa **khác** và `expectedTotal` mới; `503` rồi thử lại cùng khóa; gọi hai lần liên tiếp khi lần đầu chưa xong chỉ gửi một yêu cầu (D105, D119, FR-010, FR-028, FR-029; SC-003).
- [ ] T047 [P] [US2] Tạo `fe/features/orders/components/CheckoutForm.tsx` (ảnh 06, react-hook-form + `zodResolver(checkoutSchema)`): khối "Thông tin nhận hàng" với nhãn "Họ tên người nhận", "Số điện thoại", "Địa chỉ (số nhà, đường)", "Phường / Xã", "Tỉnh / Thành phố", "Ghi chú giao hàng (không bắt buộc)" (bộ đếm `n/255`); khối "Phương thức thanh toán" một lựa chọn đã chọn sẵn `PAYMENT_METHOD_LABELS.COD` kèm "Trả tiền mặt cho người giao hàng"; lỗi theo trường của server (`recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote`) gắn vào đúng ô theo mẫu `fe/features/auth/formErrors.ts`, trường lạ → `Alert` đầu biểu mẫu; không lưu giá trị ở trình duyệt (FR-027, FR-029; US2 kịch bản 17, 18).
- [ ] T048 [P] [US2] Tạo `fe/features/orders/components/CheckoutDialogs.tsx`: `PriceChangedDialog` (`AlertDialog` "Giá đã thay đổi": "Giá món hoặc phí giao vừa thay đổi. Tổng mới là {mới} (trước đó {cũ}). Kiểm tra lại rồi bấm Đặt hàng.", nút "Xem lại") và `RemovedLinesDialog` ("Có món không còn bán": danh sách `name ?? "Món không còn bán"` kèm ghi chú, "Các món này đã được bỏ khỏi giỏ.", nút "Đã hiểu") (D119, FR-029; US2 kịch bản 20, 21).
- [ ] T049 [US2] Viết `fe/features/orders/pages/CheckoutPage.tsx` (ảnh 06): gọi lại `GET /cart` khi vào trang; `cartReadiness`: `empty` → `EmptyState` + nút về `/`; `hasUnavailable`/`restaurantClosed` → `Alert` như trang giỏ + "Quay lại giỏ hàng", nút đặt khóa; bố cục 2 cột: trái `CheckoutForm` và khối "Đơn hàng · {tên quán}" ("{số lượng} × {tên}", ghi chú, `lineTotal`, "Sửa giỏ hàng"); phải `OrderTotals` + nút chính "Đặt hàng · {formatMoney(cart.total)}" (khi gửi: "Đang đặt hàng…"), "Bạn có thể hủy đơn khi quán chưa xác nhận", "Quay lại giỏ hàng"; `CheckoutSteps` bước 2; `expectedTotal = cart.total` của giỏ đang hiển thị; kết quả theo D119 và [contracts/error-messages.md](contracts/error-messages.md) mục 4: thành công → `navigate("/don-hang/{id}", { replace: true })`; `PRICE_CHANGED` → `PriceChangedDialog`; `DISH_UNAVAILABLE` → `RemovedLinesDialog`, giỏ còn lại trống → `/gio-hang`; `RESTAURANT_NOT_ACCEPTING_ORDERS` → `Alert` + khóa nút; `CART_EMPTY` → `Alert` + "Về giỏ hàng", "Đơn của tôi"; lỗi thử lại được → `Alert` + "Thử lại" gửi lại đúng thân và khóa cũ; `500`/mã lạ → câu chung + mã tham chiếu (FR-004, FR-007, FR-010, FR-027–FR-029; US2 kịch bản 17–25).
- [ ] T050 [US2] Kiểm P2: `npm test`, `npm run lint`, `npm run build` xanh; chạy quickstart.md mục 4 bảng US2 (G1–G10, G7 bằng chế độ Offline của DevTools và tab Network để xem header `Idempotency-Key`); chụp ảnh 1280px các ca P2 ở quickstart.md mục 5 (hộp thoại thêm món, hộp thoại đổi quán, khung giỏ ba dạng, giỏ có món hết, quán nghỉ, giỏ rỗng, lỗi biểu mẫu, giá đổi, món bị loại, `503` có "Thử lại" — các hộp thoại lỗi bằng Playwright `route`), mở xem từng ảnh, liệt kê ít nhất 3 điểm chưa tốt mỗi trang và sửa. Điểm commit P2 (sinh viên commit).

**Checkpoint**: US1 + US2 chạy; đặt được đơn COD từ giao diện.

---

## Phase P3: User Story 3 – Đơn của tôi (Priority: P3)

**Goal**: khách hàng xem danh sách và chi tiết đơn, theo dõi trạng thái tự làm mới, hủy đơn khi quán chưa xác nhận.

**Independent Test**: quickstart.md mục 4 bảng US3 (D1–D8) với `mau.khach01` sau khi chạy `scripts/seed-sample-orders.ps1`.

- [ ] T051 [P] [US3] Test trước rồi mã: `fe/features/orders/ordersParams.test.ts` rồi `fe/features/orders/ordersParams.ts` — `trang-thai` ∈ `cho-xac-nhan`, `da-xac-nhan`, `dang-chuan-bi`, `dang-giao`, `hoan-tat`, `da-huy` ánh xạ `PENDING_CONFIRMATION`, `CONFIRMED`, `PREPARING`, `DELIVERING`, `COMPLETED`, `CANCELLED` (không có `PENDING_PAYMENT`); `trang ≥ 1` mặc định 1; giá trị sai → mặc định; khứ hồi; đổi `trang-thai` bỏ `trang` (D107, FR-008, FR-030).
- [ ] T052 [P] [US3] Test trước rồi mã: `fe/features/orders/pollInterval.test.ts` rồi `fe/features/orders/pollInterval.ts` — `orderPollInterval(status)` = `false` cho `COMPLETED`, `CANCELLED` và `undefined`; `5000` cho năm trạng thái còn lại (D108, FR-034).
- [ ] T053 [P] [US3] Test trước rồi mã: `fe/features/orders/orderSteps.test.ts` rồi `fe/features/orders/orderSteps.ts` theo data-model.md mục 3 — năm bước, nhãn từ `STATUS_MAP.order`, mốc `createdAt`, `confirmedAt`, `preparingAt`, `deliveringAt`, `completedAt`, `state` `done|current|todo`; đơn `CANCELLED` trả các bước có mốc và khối hủy `{reasonLabel: CANCEL_REASON_LABELS[cancelReason], note: cancelNote, at: cancelledAt}`; ca: đủ 6 trạng thái không hủy, hủy ở bước 1 và bước 2, lý do lạ (D120, FR-031; US3 kịch bản 4, 8).
- [ ] T054 [P] [US3] Test trước rồi mã: `fe/features/orders/confirmCountdown.test.ts` rồi `fe/features/orders/confirmCountdown.ts` — `anchorFromRemaining(seconds)` trả `{expiresAt, serverNow}` với mốc gốc `1970-01-01T00:00:00.000Z`, hiệu đúng `seconds × 1000` ms; `0` và `null` → hết hạn; **không** dùng `Date.now()` (D109, FR-007, FR-032).
- [ ] T055 [US3] Mở rộng `fe/features/orders/api/ordersApi.ts` (O2–O4: `listOrders({status?, page, size: 10})`, `getOrder(id)`, `cancelOrder(id, reason?)` — có lý do gửi `{reason}`, không có thì không gửi thân) và hook ở `fe/features/orders/hooks/`: `useOrders` (khóa `["orders", userId, params]`, `keepPreviousData`), `useOrderDetail` (khóa `["order", userId, id]`, `refetchInterval: (q) => orderPollInterval(q.state.data?.status)`, `refetchIntervalInBackground: false`, `refetchOnWindowFocus: (q) => orderPollInterval(q.state.data?.status) !== false`), `useCancelOrder` (thành công ghi `OrderDetail`, làm mất hiệu lực `["orders", userId]`; `409 INVALID_STATUS_TRANSITION` → làm mới đơn). Test trước `fe/features/orders/hooks/useOrderDetail.test.tsx` (adapter giả, `vi.useFakeTimers()`): đơn `PENDING_CONFIRMATION` gọi lại sau 5 s; `focusManager.setFocused(false)` thì không gọi; `setFocused(true)` gọi ngay; đơn `COMPLETED` không gọi lại (D102, D108, FR-030, FR-033, FR-034; SC-004).
- [ ] T056 [P] [US3] Viết `fe/features/orders/pages/OrdersPage.tsx` (ảnh 07): tiêu đề "Đơn của tôi"; chip "Tất cả" + sáu chip nhãn `STATUS_MAP.order` từ "Chờ quán xác nhận" tới "Đã hủy" (chip chọn nổi bật, ghi `trang-thai` lên URL); mỗi mục **không ảnh nhỏ**: tên quán, "{orderCode} · {formatDateTime(createdAt)} · {itemCount} món", `StatusBadge domain="order"`, `formatMoney(totalAmount)`, nút phụ "Xem chi tiết" tới `/don-hang/{id}`; `Pagination`; rỗng: "Bạn chưa có đơn nào" + "Xem quán", lọc rỗng: "Không có đơn ở trạng thái này" + "Xem tất cả"; khung xương; lỗi có "Thử lại" (FR-004, FR-008, FR-009, FR-030; US3 kịch bản 1–3).
- [ ] T057 [P] [US3] Tạo `fe/features/orders/components/OrderProgress.tsx` và `ConfirmCountdown.tsx` (ảnh 08): `OrderProgress` vẽ năm bước ngang từ `orderSteps` (bước hiện tại nổi bật, giờ `HH:mm` dưới bước đã qua), đơn hủy thay bằng khối hủy (`StatusBadge` "Đã hủy", nhãn lý do, ghi chú hủy, thời điểm hủy; vẫn thấy các bước đã qua); `ConfirmCountdown` dùng `useCountdown(anchorFromRemaining(confirmRemainingSeconds))` hiện "Quán còn mm:ss để xác nhận" (`formatCountdown`), hết thì "Đã quá thời gian chờ quán xác nhận" (D109, D120, FR-031, FR-032; US3 kịch bản 4, 5, 8).
- [ ] T058 [P] [US3] Mở rộng `fe/components/ConfirmDialog.tsx` cộng thêm: prop `reasonMode?: "none" | "optional" | "required"` (giữ `reasonRequired` cũ hoạt động như `"required"`), `reasonLabel`, `reasonMaxLength` kèm bộ đếm `n/{max}`; rồi tạo `fe/features/orders/components/CancelOrderDialog.tsx`: tiêu đề "Hủy đơn {orderCode}?", mô tả ngắn, "Lý do (không bắt buộc)" tối đa **255** ký tự, nút hủy "Không hủy", nút nguy hiểm "Hủy đơn"; lỗi trong hộp thoại bằng `commerceErrorMessage(…, "cancelOrder")`, giữ lý do đã nhập (FR-033; US3 kịch bản 6).
- [ ] T059 [US3] Viết `fe/features/orders/pages/OrderDetailPage.tsx` (ảnh 08): `:id` không phải số nguyên dương → "Không tìm thấy đơn" + "Về Đơn của tôi", không gọi server; `404 ORDER_NOT_FOUND` → cùng trạng thái; đường dẫn "Đơn của tôi > {orderCode}"; tiêu đề "Đơn {orderCode}" + `StatusBadge`; dòng phụ "{tên quán (Link tới /quan/{restaurant.id})} · Đặt lúc {formatDateTime(createdAt)}"; khối "Trạng thái đơn" (`OrderProgress`; `ConfirmCountdown` khi `PENDING_CONFIRMATION`; góc phải "Tự cập nhật mỗi 5 giây" khi chưa ở trạng thái cuối; lỗi làm mới định kỳ → giữ dữ liệu cũ và dòng nhỏ "Chưa cập nhật được trạng thái, sẽ thử lại"; khi `PENDING_CONFIRMATION`: "Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được." + nút viền đỏ "Hủy đơn" mở `CancelOrderDialog`); khối "Giao tới" (người nhận · số điện thoại, địa chỉ, ghi chú giao hàng nếu có); khối "Món đã đặt" ("{số lượng} × {tên}", ghi chú, `lineTotal`, `OrderTotals`, "{PAYMENT_METHOD_LABELS[paymentMethod]} · {nhãn orderPayment}"); hủy thành công → vùng `aria-live` "Đã hủy đơn"; `409` khi hủy → đóng hộp thoại, `Alert` với `serverMessage`, làm mới; khung xương (FR-004, FR-031–FR-035; US3 kịch bản 4–12).
- [ ] T060 [US3] Kiểm P3: `npm test`, `npm run lint`, `npm run build` xanh; chạy quickstart.md mục 4 bảng US3 (D1–D8; D4 bằng lệnh `confirm` của chủ quán ở quickstart.md mục 3 cách B; D5 bằng tab Network khi chuyển tab); chụp ảnh 1280px các ca P3 (danh sách, lọc, rỗng, chi tiết chờ xác nhận có đếm ngược, đang giao, hoàn tất, đã hủy do khách và do quán, hộp thoại hủy, không tìm thấy), mở xem từng ảnh, liệt kê ít nhất 3 điểm chưa tốt mỗi trang và sửa. Điểm commit P3 (sinh viên commit).

**Checkpoint**: cả ba user story chạy độc lập.

---

## Phase cuối: Hoàn thiện

- [ ] T061 Chụp lại toàn bộ ảnh 1280×800 theo quickstart.md mục 5 vào `specs/009-giao-dien-dat-hang-cod/anh/` (mỗi trang đủ bốn trạng thái và các ca biên); mở xem từng ảnh; kiểm SC-006 (không cuộn ngang, chữ nội dung ≥14px, chữ phụ ≥12px, một hành động chính mỗi màn hình) và checklist quy luật mục 11.4; sửa mọi chỗ cùng loại (quy luật 11.5).
- [ ] T062 [P] Cập nhật bảng mục 6 của `docs/frontend-quy-luat-giao-dien.md` thêm nhãn trạng thái mở cửa (`OPEN`, `PAUSED`), trạng thái thanh toán của đơn (`UNPAID`, `PAID`, `REFUNDED`), phương thức thanh toán, khớp `fe/lib/status.ts` (D113).
- [ ] T063 [P] Viết `specs/009-giao-dien-dat-hang-cod/ket-qua.md` ngắn (tư liệu Chương 4): danh sách ảnh, kết quả quickstart US1–US3, đo SC-001 (thời gian từ trang chủ tới chi tiết đơn), điểm còn nghi ngờ, hạn chế (chỉ máy tính ~1280px; yêu cầu `404` của món không ảnh, D110; đánh đổi khóa chống trùng khi sửa biểu mẫu sau mất mạng và Redis lỗi đúng lúc xóa giỏ, D105).
- [ ] T064 [P] Cập nhật `docs/tien-do-thiet-ke-csdl.md`: 009 đã xong gì (7 trang, thành phần mới, script dữ liệu đơn) và quyết định mới D98–D126 (tóm tắt một dòng mỗi quyết định).
- [ ] T065 Chạy lần cuối `npm test`, `npm run lint`, `npm run build` trong `frontend/`; kiểm `git diff --stat frontend/package.json frontend/package-lock.json` rỗng; kiểm không còn trang giữ chỗ nào của T018; kiểm không có chữ "Flash Sale", "VNPay" (ngoài `PAYMENT_METHOD_LABELS`), mã giảm giá, đánh giá, chuông thông báo trên giao diện khách (FR-038).
- [ ] T066 Gọi skill `speckit-converge` **bằng công cụ Skill** để đối chiếu mã với spec, plan, tasks; nếu converge thêm task thì làm các task đó rồi chạy lại T065. Báo cáo cuối phải nêu rõ đã gọi converge hay chưa và kết quả.
- [ ] T067 **DỪNG – điểm duyệt 2**: báo sinh viên ảnh chụp cuối, kết quả kiểm, kết quả converge, điểm còn nghi ngờ. Sinh viên duyệt và commit Phase cuối.

---

## Dependencies & Execution Order

### Phase

- **Phase N** (T001–T023): không phụ thuộc; **chặn mọi Phase sau**. Dừng ở T023.
- **P1** (T024–T035): sau Phase N.
- **P2** (T036–T050): sau P1 (nút "Thêm" và cột phải của trang quán ở T034; `searchParams` không cần).
- **P3** (T051–T060): sau Phase N; về mã độc lập với P2 (đơn có sẵn nhờ script T019/T021), nhưng làm sau P2 theo thứ tự ưu tiên; `OrderTotals` (T042) dùng ở T059 — nếu làm P3 trước P2 thì làm T042 trước.
- **Phase cuối** (T061–T067): sau P1–P3.

### Trong Phase

- T003 trước T005 (schema `details`), T014, T025, T037, T046, T055.
- T004 trước T005; T005 trước mọi trang dùng `commerceErrorMessage`.
- T008 trước T009, T018, T034; T009 trước T014, T017.
- T010, T011 trước T012–T013 và mọi trang dùng `Dialog`, `Tabs`, `Pagination`, `EmptyState`, `QuantityStepper`.
- T014, T015, T016 trước T017; T017 trước T018 và T027.
- T024, T025 trước T028, T031; T026 trước T028; T029, T030 trước T031; T032, T033 trước T034.
- T036, T037 trước T040–T043; T038, T039, T040 trước T041; T042 trước T043, T049; T044, T045 trước T046; T046, T047, T048 trước T049.
- T051–T054 trước T055–T059; T055 trước T056, T059; T057, T058 trước T059.

### Song song

- **Phase N:** T001, T002, T003 cùng lúc; sau T003: T006, T007 cùng lúc với T004 → T005; T011, T012 cùng lúc; T015, T016, T019 cùng lúc.
- **P1:** T024, T025, T026 cùng lúc; T029, T030, T032, T033 cùng lúc.
- **P2:** T036, T044, T045 cùng lúc (ba tệp logic thuần); T038, T039, T040, T042 cùng lúc; T047, T048 cùng lúc.
- **P3:** T051, T052, T053, T054 cùng lúc; T056, T057, T058 cùng lúc.
- **Cuối:** T062, T063, T064 cùng lúc.

## Parallel Example: User Story 2

```text
# Ba tệp logic thuần, test trước:
T036 fe/features/cart/cartReadiness(.test).ts
T044 fe/features/orders/checkoutSchema(.test).ts
T045 fe/features/orders/orderAttempt(.test).ts

# Bốn thành phần khác tệp:
T038 AddToCartDialog.tsx · T039 CartConflictDialog.tsx · T040 CartLineItem.tsx · T042 OrderTotals.tsx + CheckoutSteps.tsx
```

## Implementation Strategy

1. **Phase N → dừng (T023)**: sinh viên duyệt ảnh thanh trên, trang dev, ghi chú mục 0, `ghi-chu.md`; commit.
2. **P1 (MVP)**: khách duyệt được toàn bộ quán và thực đơn; commit. Nếu hết token ở đây vẫn có giao diện duyệt quán hoàn chỉnh để demo.
3. **P2**: đặt đơn COD từ giao diện; commit.
4. **P3**: đơn của tôi, tự làm mới, hủy; commit.
5. **Phase cuối → converge (T066) → dừng (T067)**.

Nếu thiếu token giữa chừng: hoàn tất Phase đang làm tới trạng thái xanh và commit được trước khi dừng; không bỏ test của logic thuần.

## Tổng kết

| Phase | Task | Số task |
|---|---|---|
| N – Nền | T001–T023 | 23 |
| P1 – US1 | T024–T035 | 12 |
| P2 – US2 | T036–T050 | 15 |
| P3 – US3 | T051–T060 | 10 |
| Cuối | T061–T067 | 7 |
| **Tổng** | | **67** (dưới ngưỡng ~80 của `docs/cat-giam-pham-vi.md` mục 6A; không cần tách) |
