# Implementation Plan: Giao diện khách – xem quán, giỏ hàng, đặt hàng COD và đơn của tôi

**Branch**: `009-giao-dien-dat-hang-cod` | **Date**: 2026-12-08 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/009-giao-dien-dat-hang-cod/spec.md` (đã làm rõ ở `/speckit-clarify` 2026-12-08: không nhớ địa chỉ lần trước; phân trang bằng nút số trang)

Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6: plan và tasks ngắn; implement dừng hai chỗ (sau Phase nền và cuối cùng); converge một vòng; không đột biến thủ công (giao diện); không `giai-thich-kiem-thu.md`.

## Summary

Dựng giao diện khách trong `frontend/` cho luồng COD: trang chủ, tìm kiếm (tab Quán, tab Món), chi tiết quán và thực đơn (P1); hộp thoại thêm món, khung giỏ bên phải, trang giỏ, trang đặt hàng COD có khóa chống trùng và tổng mong đợi (P2); đơn của tôi và chi tiết đơn có tiến trình, đếm ngược theo số giây server trả, hủy đơn, tự làm mới mỗi 5 giây và dừng khi tab ẩn (P3). Chỉ dùng hợp đồng API đã có của 006, 007, 008; **không đổi backend, Gateway, database, không thêm gói npm**. Thay đổi mã chung chỉ là cộng thêm: `ApiError.details`, hai nhóm nhãn ở `lib/status.ts`, biến thể lưới của `RestaurantCard`, ba khu cần vai trò khách hàng ở `roles.ts`. Chỉ thiết kế cho máy tính ~1280px.

## Technical Context

**Language/Version**: TypeScript 7.0.2, React 19.3.1 (research.md D126)

**Primary Dependencies**: Vite 8.3.8, React Router 8.5.1, TanStack Query 5.108.0, Axios 1.21.1 (một instance `lib/http.ts`), react-hook-form 7.92.0 + zod 4.6.7, Tailwind CSS 4.3.5, shadcn/ui (kiểu `radix-nova`, `radix-ui` 1.8.1), lucide-react 1.74.0 — tất cả đã có; **không thêm gói** (D114)

**Storage**: không có ở giao diện; phiên đăng nhập giữ như 003 (`localStorage` khóa `giaodoan.session.v1`); dữ liệu nghiệp vụ chỉ ở bộ nhớ đệm TanStack Query; biểu mẫu đặt hàng không lưu

**Testing**: Vitest 5.1.0 + jsdom + Testing Library, adapter Axios giả `src/test/mockAdapter.ts`; chỉ test logic (D122); kiểm giao diện bằng ảnh chụp 1280px

**Target Platform**: trình duyệt máy tính, cửa sổ ~1280px; `npm run dev` cổng 5173 gọi Gateway `VITE_API_BASE_URL` (mặc định `http://localhost:8080`)

**Project Type**: ứng dụng web một trang (SPA) trong `frontend/` của repo nhiều module

**Performance Goals**: mức demo; chuyển trang danh sách giữ dữ liệu cũ khi tải (`keepPreviousData`); ảnh tải lười; chi tiết đơn hỏi lại 5 giây một lần chỉ khi tab hiện và đơn chưa ở trạng thái cuối

**Constraints**: không tính tiền ở giao diện; không dùng giờ máy khách cho hạn; khóa chống trùng theo D105; đường công khai giới hạn 10 yêu cầu/giây theo địa chỉ (tìm kiếm chỉ gửi khi bấm); nhãn từ `lib/status.ts`, giá trị thiết kế từ `styles/theme.css`; không chép ShopeeFood

**Scale/Scope**: 7 trang (`/`, `/tim-kiem`, `/quan/:id`, `/gio-hang`, `/thanh-toan`, `/don-hang`, `/don-hang/:id`), 14 lời gọi API và 3 đường ảnh (contracts/api-usage.md), 67 task trong tasks.md, dưới ngưỡng, không tách (D123)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Nguyên tắc | Đối chiếu | Kết quả |
|---|---|---|
| **I. Ranh giới service và dữ liệu riêng** | Không đụng service hay database nào. Giao diện chỉ gọi Gateway qua `/api/restaurant-service/...` và `/api/order-service/...` theo hợp đồng có sẵn. | Đạt |
| **II. Sự kiện cho ghi, REST cho đọc** | Quy tắc này áp dụng cho backend (CLAUDE.md). Giao diện dùng **một** instance Axios (`lib/http.ts`), không tạo instance thứ hai, không gọi thẳng cổng service. Không có lời gọi liên service mới. | Đạt |
| **III. Xác thực tập trung tại Gateway** | Giao diện gửi `Authorization: Bearer` như 003; không đọc hay giải mã JWT để phân quyền (vai trò lấy từ bản chụp `user.roles` chỉ để trải nghiệm, D101). Không có bí mật mới; địa chỉ Gateway là biến môi trường không bí mật. Script dev D121 đọc mật khẩu từ `SEED_PASSWORD`, không ghi vào Git. | Đạt |
| **IV. Schema do Flyway quản lý** | Không có migration. Tiền hiển thị từ số nguyên đồng server trả; thời gian từ chuỗi UTC hiển thị theo `Asia/Ho_Chi_Minh` (`lib/format.ts`). | Đạt (không áp dụng thay đổi) |
| **V. Spec-Driven, từng bước có duyệt** | Đã qua specify, clarify. Plan dừng chờ duyệt; không chạy tasks hay implement. Không làm Should/Could/Won't: không VNPay, Flash Sale, thông báo, sổ địa chỉ, đánh giá (spec FR-038). | Đạt |
| **VI. Hỏi, không đoán** | Phiên bản tra trong `package.json` và `node_modules` (D126). Tên trường, mã lỗi đối chiếu hợp đồng (research.md đầu tệp). Các điểm phải hỏi sinh viên (chép `dialog`, `tabs` của shadcn/ui; script `seed-sample-orders.ps1`; ngưỡng tách) đã được sinh viên duyệt ở bước tasks 2026-12-08, ghi ở mục "Đã duyệt" dưới đây; không tự chọn thay. Không đụng điểm nào của `docs/quyet-dinh-con-treo.md`. | Đạt |

**Sau Phase 1 (thiết kế):** không phát sinh vi phạm; không cần bảng Complexity Tracking.

## Lời giải sáu điều kiện của spec

| Điều kiện | Quyết định | Chi tiết |
|---|---|---|
| 1. Vị trí trang chủ | Chuyển sang `features/restaurants/pages/HomePage.tsx`, xóa bản ở `features/auth`; liên kết "Đăng ký đối tác" xuống chân trang | research.md D98 |
| 2. Quay lại đúng trang sau đăng nhập | Trang cần đăng nhập: `RequireAuth` + `resolveAfterLogin` sẵn có; nút "Thêm": `navigate("/dang-nhap", {state: {from}})` cùng khóa `from`; `canAccess`/`isGuardedPath` thêm ba khu khách hàng | D99, D100, [contracts/ui-routes-delta.md](contracts/ui-routes-delta.md) |
| 3. Biết vai trò khách hàng | `isCustomer(roles)` + `useCustomer()` từ bản chụp phiên; đang khôi phục thì không gọi giỏ | D101 |
| 4. Ngưỡng khoảng 80 task | tasks.md có 67 task, dưới ngưỡng; không tách | D123 |
| 5. Ghi chú ảnh tham chiếu | `docs/tham-chieu/ghi-chu.md` và ghi chú mục 0 của quy luật viết ở Phase nền | D124 |
| 6. Nhãn thiếu ở `lib/status.ts` | Thêm domain `operating` (OPEN/PAUSED), `orderPayment` (UNPAID/PAID/REFUNDED), `PAYMENT_METHOD_LABELS` | D113 |

## Phase triển khai

Mỗi Phase chạy được, `npm test`, `npm run lint`, `npm run build` xanh rồi **commit riêng** (sinh viên tự commit). Điểm dừng cho sinh viên duyệt: sau Phase nền (kèm ảnh chụp khung trang) và cuối cùng.

### Phase N – Nền (chặn mọi Phase sau)

1. Tài liệu (D124): ghi chú mục 0 của `docs/frontend-quy-luat-giao-dien.md`; `docs/tham-chieu/ghi-chu.md` cho tám ảnh.
2. Tạo `features/restaurants`, `features/cart`, `features/orders` (thư mục con `api`, `hooks`, `components`, `pages`).
3. Mã chung cộng thêm: `ApiError.details`/`serverMessage` (D103); `lib/commerceErrors.ts` (D104); `lib/imageUrls.ts` (D110); nhãn mới ở `lib/status.ts` (D113); `isCustomer`, `useCustomer`, `loginRedirectState`, ba khu ở `roles.ts` (D99–D101) — kèm test.
4. Thành phần chung: `QuantityStepper`, `Pagination`, `EmptyState`; chép `ui/dialog.tsx`, `ui/tabs.tsx` (đã duyệt D114; lệnh `shadcn add` đổi tệp nào khác thì hoàn lại tệp đó); `RestaurantCard` biến thể `tile`; thêm các trạng thái mới vào trang dev `/dev/thanh-phan`.
5. Khung trang: `CustomerHeader`, `CustomerFooter`, `CustomerLayout` viết lại; `CartButton` (gọi `GET /cart` chỉ với khách hàng); router thêm 7 đường với trang giữ chỗ (D99); chuyển `HomePage`.
6. Script dữ liệu đơn `scripts/seed-sample-orders.ps1` (đã duyệt D121).
7. **Dừng:** ảnh chụp 1280px của thanh trên ở hai trạng thái (khách chưa đăng nhập, chủ quán) và trang dev. Ảnh thanh trên khi khách hàng có giỏ chụp ở cuối P2 (T050), khi đã có giao diện thêm món.

### Phase P1 – Duyệt quán (US1)

`features/restaurants`: API (`getCuisineTypes`, `listRestaurants`, `searchDishes`, `getRestaurant`, `getMenu`), `searchParams.ts` + test (D107), `cuisineIcons.ts` (D115); trang chủ (phần đầu, chip loại hình, lưới 12 quán, phân trang); `/tim-kiem` (tiêu đề, bộ lọc, tab Quán/Món, rỗng có "Xóa bộ lọc", kiểm từ khóa và khoảng giá); `/quan/:id` (phần đầu có bìa/logo/mô tả, cột danh mục sticky + đánh dấu, thực đơn với `DishCard`, nút "Thêm" ở trạng thái khóa hoặc dẫn đăng nhập, "Không tìm thấy quán"); ô tìm kiếm ở thanh trên. Bốn trạng thái mỗi trang. Ảnh chụp các ca P1 của quickstart mục 5. **Hạn chế khi commit P1:** khách hàng đã đăng nhập bấm "Thêm" chỉ thấy thông báo tại chỗ "Đặt món sẽ có ở bước sau" (không gọi server); P2 thay bằng hộp thoại thêm món và gỡ câu này.

### Phase P2 – Giỏ và đặt hàng COD (US2)

`features/cart`: API và hook (`useCart`, `useAddToCart` có nhánh đổi quán, `useUpdateCartLine`, `useRemoveCartLine`, `useClearCart`, đều ghi `setQueryData`) + test đổi quán (D118); hộp thoại "Thêm vào giỏ"; hộp thoại đổi quán; khung giỏ bên phải ba dạng; huy hiệu số dòng; `/gio-hang`. `features/orders` phần đặt hàng: `checkoutSchema.ts` + test (D106), `orderAttempt.ts` + test (D105), `usePlaceOrder` + test; `/thanh-toan` với các hộp thoại kết quả (D119). Ảnh chụp các ca P2.

### Phase P3 – Đơn của tôi (US3)

`features/orders`: `ordersParams.ts` + test, `pollInterval.ts` + test, `orderSteps.ts` + test, `anchorFromRemaining` + test; `useOrders`, `useOrderDetail` (D108) + test, `useCancelOrder`; `/don-hang` (chip lọc, danh sách không ảnh nhỏ, phân trang, rỗng); `/don-hang/:id` (tiến trình, đếm ngược, khối giao tới, món, hủy đơn có hộp thoại và lý do, khối đơn đã hủy, "Không tìm thấy đơn"). Ảnh chụp các ca P3.

### Phase cuối – Hoàn thiện

Chụp lại toàn bộ ảnh 1280px theo quickstart mục 5, tự liệt kê ít nhất 3 điểm chưa tốt mỗi trang và sửa (quy luật 11.3 bước 4); kiểm SC-006 (không cuộn ngang, cỡ chữ); cập nhật bảng mục 6 của quy luật giao diện cho nhãn mới; `specs/009-giao-dien-dat-hang-cod/ket-qua.md` ngắn (ảnh, điểm còn nghi ngờ); cập nhật `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết định D98–D126). **Dừng** cho sinh viên duyệt ảnh.

## Đã duyệt (sinh viên, bước tasks 2026-12-08)

1. **Chép `dialog` và `tabs` của shadcn/ui** vào `components/ui/` (D114): **đồng ý**. Không thêm gói npm: cả hai dựa `radix-ui` 1.8.1 đã có.
2. **Script `scripts/seed-sample-orders.ps1`** (D121): **đồng ý**, kèm nghỉ khoảng 150 ms giữa các lời gọi API và in lệnh SQL xóa đơn của khách mẫu ở cuối, không tự chạy. Chỉ gọi API, không đổi backend. Lệnh tay ở quickstart mục 3 (cách B) vẫn giữ làm phương án dự phòng.
3. **Ngưỡng tách** (D123): tasks.md có **67 task**, dưới ngưỡng khoảng 80; **không tách**.

## Điểm cần xem lại

1. Món không có ảnh sinh một yêu cầu `404` ở thực đơn và tab Món vì P4/P2 không có cờ ảnh (D110). Chấp nhận; sửa triệt để cần thêm `hasImage` vào P4 ở backend (ngoài phạm vi, ghi hạn chế).
2. Đánh đổi khóa chống trùng khi khách sửa biểu mẫu sau mất mạng (D105): server trả `CART_EMPTY` vì giỏ được xóa ngay sau khi giao dịch tạo đơn đã commit (không cùng giao dịch; PlaceOrderService xóa giỏ sau khi commit và chỉ ghi log nếu xóa lỗi); chỉ khi Redis lỗi đúng lúc đó mới có thể có đơn thứ hai, ghi vào hạn chế. Giao diện chỉ dẫn sang "Đơn của tôi".
3. `confirmRemainingSeconds` chỉ chính xác tới lần làm mới gần nhất (≤5 s lệch khi tab vừa hiện lại); chấp nhận vì không dùng giờ máy khách.

## Project Structure

### Documentation (this feature)

```text
specs/009-giao-dien-dat-hang-cod/
├── spec.md
├── plan.md              # tệp này
├── research.md          # D98–D126
├── data-model.md        # kiểu dữ liệu giao diện, trạng thái trên URL, khóa truy vấn
├── quickstart.md        # chạy, kiểm, dữ liệu đơn, danh sách ảnh chụp
├── contracts/
│   ├── ui-routes-delta.md     # đường mới, lớp chặn, quay lại sau đăng nhập
│   ├── api-usage.md           # 14 lời gọi API, 3 đường ảnh, trường đọc, tham số
│   ├── api-client-delta.md    # ApiError.details, serverMessage
│   └── error-messages.md      # mã lỗi → câu tiếng Việt → nơi hiển thị
├── checklists/requirements.md
└── tasks.md             # 67 task (T001–T067)
```

### Source Code (repository root)

```text
frontend/src/
├── app/router.tsx                      # sửa: 7 đường mới, nhóm RequireAuth + RequireRole CUSTOMER
├── components/
│   ├── RestaurantCard.tsx              # sửa: biến thể "tile", operatingStatus
│   ├── ConfirmDialog.tsx               # sửa (T058): thêm reasonMode, reasonLabel, reasonMaxLength;
│   │                                   #   không truyền reasonMode thì giữ đúng hành vi cũ của 003
│   ├── QuantityStepper.tsx, Pagination.tsx, EmptyState.tsx   # mới
│   └── ui/dialog.tsx, ui/tabs.tsx      # mới (shadcn, đã duyệt D114)
├── dev/DevComponentsPage.tsx           # sửa: trạng thái của thành phần mới
├── features/
│   ├── auth/                           # sửa: roles.ts, redirect.ts, hooks/useCustomer.ts; xóa pages/HomePage.tsx
│   ├── restaurants/{api,hooks,components,pages}/, searchParams.ts, cuisineIcons.ts
│   ├── cart/{api,hooks,components,pages}/
│   └── orders/{api,hooks,components,pages}/, orderAttempt.ts, checkoutSchema.ts, pollInterval.ts,
│                                           ordersParams.ts, orderSteps.ts, confirmCountdown.ts
├── layouts/CustomerLayout.tsx, CustomerHeader.tsx, CustomerFooter.tsx
└── lib/errors.ts (sửa), commerceErrors.ts (mới), imageUrls.ts (mới), status.ts (sửa), constants.ts (sửa: năm chân trang),
        format.ts (sửa: thêm formatTime cho mốc HH:mm, T057), format.test.ts (mới)

scripts/seed-sample-orders.ps1          # mới, đã duyệt (D121)
docs/frontend-quy-luat-giao-dien.md     # sửa: ghi chú mục 0, bảng nhãn mục 6
docs/tham-chieu/ghi-chu.md              # mới
docs/tien-do-thiet-ke-csdl.md           # sửa ở Phase cuối
```

**Structure Decision**: Một ứng dụng web `frontend/` sẵn có; tổ chức theo tính năng (`features/<tính năng>/{api,hooks,components,pages}`) như 003 và quy luật mục 1.1. Không có thay đổi backend.

## Complexity Tracking

Không có vi phạm constitution cần biện minh.
