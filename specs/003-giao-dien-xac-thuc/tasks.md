---

description: "Danh sách task cho tính năng 003-giao-dien-xac-thuc"
---

# Tasks: Giao diện xác thực

**Input**: Tài liệu thiết kế ở `/specs/003-giao-dien-xac-thuc/` (spec.md đã clarify, plan.md đã duyệt, research.md, data-model.md, contracts/, quickstart.md)

**Prerequisites**: plan.md, spec.md (đủ); sinh viên đã duyệt P1–P6 ngày 2026-11-18 (xem plan.md mục "Quyết định của sinh viên")

**Tests**: CÓ, nhưng **chỉ cho logic** ở FR-031 (phiên, làm mới một lần, phân biệt `401`, chặn trang, schema form, địa chỉ quay lại nội bộ, khóa gửi trùng, ánh xạ lỗi vào ô, trạng thái điều hướng `registered`). **Không test giao diện, không đặt mục tiêu độ phủ.** Công cụ (P1, phương án A): Vitest + jsdom + Testing Library, giả lập HTTP bằng **adapter Axios tự viết**, không dùng MSW. Mỗi nhóm test viết trước và phải thấy **thất bại** trước khi viết mã.

**Organization**: Hai giai đoạn có cổng duyệt giữa chúng.
- **Giai đoạn A (nền móng)** = Phase 1 (khung) + Phase 2 (User Story 1). Kết thúc bằng **task cổng dừng T032**.
- **Giai đoạn B (trang)** = Phase 3 trở đi, theo thứ tự ưu tiên user story: US2, US3 (P1); US4, US5, US6, US7 (P2). **Không làm task nào của giai đoạn B trước khi sinh viên duyệt ảnh giai đoạn A.**

## Format: `[ID] [P?] [Story] Description`

- **[P]**: có thể chạy song song (khác tệp, không phụ thuộc task chưa xong)
- **[Story]**: US1…US7 theo spec.md (US1 = nền móng giao diện)
- Mọi đường dẫn tính từ gốc kho mã; mã frontend nằm trong `frontend/`

## Quy ước chung cho mọi task

- Mọi chữ hiển thị bằng tiếng Việt; tên biến, tệp, route code bằng tiếng Anh.
- Không viết mã màu tùy ý trong thành phần: chỉ dùng biến theme (`frontend/src/styles/theme.css`).
- Không đổi `identity-service`, `api-gateway` hay backend nào. Nếu thấy cần đổi: **dừng và hỏi sinh viên**.
- Không in mật khẩu, access token, refresh token ra `console`, URL, trạng thái điều hướng hay thông báo lỗi.
- Không tuyên bố giao diện "đã đẹp/đúng thiết kế" khi chưa xem ảnh chụp thật. Ảnh lưu ở `specs/003-giao-dien-xac-thuc/screenshots/`.
- **Quy trình chụp ảnh** (dùng cho mọi task "Chụp ảnh"): chạy `npm run dev` (cổng 5173) trong `frontend/`; dùng công cụ trình duyệt Playwright: đổi cỡ cửa sổ 390×844, mở trang, chụp **toàn trang** → tệp `<tên>-390.png`; đổi 1280×800, chụp → `<tên>-1280.png`. **Mở xem từng ảnh**, đối chiếu checklist mục 11.4 của `docs/frontend-quy-luat-giao-dien.md`, ghi **ít nhất 3 điểm chưa tốt** tự tìm được vào `ghi-chu.md` cùng thư mục, sửa, chụp lại, ghi lại điều đã sửa và điều còn nghi ngờ. Ảnh chỉ lưu được **trong thư mục kho mã** (giới hạn của công cụ). Nếu công cụ không chạy: nói rõ và nhờ sinh viên gửi ảnh, không tuyên bố đạt.

---

## Phase 1: Setup (Giai đoạn A: khung `frontend/`)

**Purpose**: Dựng khung ứng dụng đúng phiên bản đã tra (`docs/phien-ban-cong-nghe.md` mục 6). Thứ tự cài đặt: research.md D1.

- [ ] T001 Tạo khung dự án: chạy ở gốc kho mã `npm create vite@9.3.4 frontend -- --template react-ts` (không dùng `--no-interactive` nếu CLI hỏi; chọn mẫu React + TypeScript). Xóa mã demo của mẫu: `frontend/src/App.tsx`, `frontend/src/App.css`, `frontend/src/assets/`, ảnh mẫu trong `frontend/public/`; giữ `frontend/src/main.tsx`, `frontend/index.html`, các `tsconfig*.json`, `vite.config.ts`, cấu hình `oxlint` của mẫu.
- [ ] T002 Cài gói trong `frontend/package.json` (ghim bằng `package-lock.json`, bản theo `docs/phien-ban-cong-nghe.md` mục 6): `npm install tailwindcss @tailwindcss/vite react-router react-hook-form @hookform/resolvers zod axios @tanstack/react-query lucide-react @fontsource/be-vietnam-pro`; dev: `npm install -D vitest jsdom @testing-library/react @testing-library/dom @testing-library/user-event`. **Không** cài `msw`, `@stomp/stompjs`, hay thư viện giao diện nào ngoài shadcn/ui. Chạy `npm ls --depth=0` và so với bảng mục 6; lệch phiên bản thì ghi lại, không tự đổi.
- [ ] T003 Cấu hình `frontend/vite.config.ts` (plugin `react()` và `tailwindcss()`, `resolve.alias` `@` → `src` bằng `path.resolve(import.meta.dirname, './src')`, `server: { port: 5173, strictPort: true }`, khối `test: { environment: 'jsdom', setupFiles: ['./src/test/setup.ts'] }`), `frontend/tsconfig.json` và `frontend/tsconfig.app.json` thêm `compilerOptions.paths` `{ "@/*": ["./src/*"] }` (**không** thêm `baseUrl`), và thêm script `"test": "vitest run"` vào `frontend/package.json`. Tạo tệp rỗng hợp lệ `frontend/src/test/setup.ts` (nội dung thật ở T034). Chạy `npx tsc -b` để xác nhận cấu hình.
- [ ] T004 Cài shadcn/ui: trong `frontend/src/index.css` chỉ có `@import "tailwindcss";`; chạy `npx shadcn@4.23.0 init -b radix -p nova -y --no-monorepo --no-pointer --no-rtl` (bắt buộc có `-p nova`, thiếu thì CLI treo chờ chọn), rồi `npx shadcn@4.23.0 add button input label badge card alert alert-dialog skeleton textarea -y` (thêm `textarea` cho ô lý do của hộp thoại xác nhận). Kiểm `frontend/components.json` có `style: radix-nova`, `iconLibrary: lucide`. Gỡ `@fontsource-variable/geist` khỏi `package.json` và dòng `@import` của nó (font sẽ do T009 khai báo).
- [ ] T005 Xử lý P5 trong `frontend/package.json`: chuyển `shadcn` sang `devDependencies` (`npm uninstall shadcn && npm install -D shadcn@4.23.0`); chấp nhận gói `cn` 0.5.2 (đã kiểm: do `shadcn-ui` phát hành). Chạy `npm audit` **sau khi chuyển**; ghi kết quả (số lỗ hổng theo mức, gói liên quan, và liệu còn trong `dependencies` không) vào `docs/phien-ban-cong-nghe.md` mục 6. **Không** chạy `npm audit fix --force` (đòi hạ Vite xuống 6). Chạy lại `npm run build` để chắc việc chuyển không làm hỏng build.
- [ ] T006 [P] Cập nhật `frontend/index.html`: `<html lang="vi">`, `<title>` dùng tên tạm `Giao Nhanh`, `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content">` (đúng `contracts/design-tokens.md` mục 5), bỏ biểu tượng mẫu của Vite.
- [ ] T007 [P] Tạo `frontend/.env.example` chỉ chứa `VITE_API_BASE_URL=http://localhost:8080` (kèm một dòng chú thích tiếng Việt; không bí mật) và `frontend/README.md` (cách chạy: `npm install`, sao `.env.example` thành `.env.local`, `npm run dev`, `npm test`, `npm run build`; mở bằng `http://localhost:5173`, không dùng `127.0.0.1`; cách chụp ảnh; liên kết tới `specs/003-giao-dien-xac-thuc/quickstart.md`).
- [ ] T008 [P] Cập nhật `.gitignore` ở gốc kho mã: thêm `frontend/node_modules/`, `frontend/dist/`, `frontend/.env.local`, `.playwright-mcp/`. Xác nhận `git status` không liệt kê `frontend/node_modules/` hay `.playwright-mcp/`.

**Checkpoint**: `cd frontend; npm run build` đạt trên khung rỗng; `npm run dev` mở được ở `http://localhost:5173`.

---

## Phase 2: User Story 1 - Nền móng giao diện được sinh viên duyệt bằng ảnh chụp (Priority: P1, Giai đoạn A) 🎯

**Goal**: Theme một nơi, 8 thành phần cốt lõi + thành phần hỗ trợ, trang dev `/dev/thanh-phan` hiển thị mọi thành phần ở mọi trạng thái bằng dữ liệu mẫu thật; trang dev không lọt vào bản build; ảnh chụp 390px và 1280px cho sinh viên duyệt.

**Independent Test**: `npm run dev` rồi mở `/dev/thanh-phan`; `npm run build` rồi kiểm `dist/` không có trang dev (T028); có ảnh chụp thật ở hai kích thước (T030, T031).

### Theme và tiện ích dùng chung

- [ ] T009 [US1] Viết `frontend/src/styles/theme.css` (nơi **duy nhất** chứa giá trị thiết kế; `frontend/src/index.css` chỉ `@import` Tailwind, `tw-animate-css`, `shadcn/tailwind.css` nếu cần, và `./styles/theme.css`): khai báo biến theme đúng `contracts/design-tokens.md` mục 3 (màu `brand #EE4D2D`, `action #D1361A`, `action-hover #B82E15`, `action-tint #FEF1ED`, `flash #B1180F`, `flash-surface #1F1A17`, `background #F9FAFB`, `surface #FFFFFF`, `foreground #1F2328`, `foreground-muted #5B6270`, `placeholder #6B7280`, `border #E5E7EB`, `border-input #868C98`, `ring #EE4D2D`, `destructive #B42318`), sáu tông trạng thái (mục 6: warning, info-light, info, success, neutral, danger với cặp nền/chữ đã ghi), thang chữ `text-xs … text-3xl` (mục 2), bo góc thẻ/hộp thoại 12px, nút/ô nhập 8px, huy hiệu 6px (mục 4), bóng hộp thoại `0 4px 16px rgb(0 0 0 / 0.08)`, `color-scheme: light`. Nạp font bằng gói: `@fontsource/be-vietnam-pro/latin-{400,500,600,700}.css` và `vietnamese-{400,500,600,700}.css`; `font-family` Be Vietnam Pro rồi `system-ui, "Segoe UI", Roboto, sans-serif`; `font-variant-numeric: tabular-nums` cho lớp giá và đếm ngược. **Xóa** mọi khối `.dark` và `@custom-variant dark` do shadcn sinh ra; ánh xạ biến shadcn (`--primary` → `action`, `--ring` → `ring`…) về token. Thêm `@media (prefers-reduced-motion: reduce)` tắt hoạt ảnh và chuyển tiếp; thêm lớp tiện ích `.sticky-bottom-bar` (`position: sticky; bottom: 0; padding-bottom: max(12px, env(safe-area-inset-bottom))`, nền `surface`, viền trên `border`) và nền thân trang `min-height: 100dvh`. Không gradient, không `#hex` nào ở ngoài tệp này.
- [ ] T010 [P] [US1] Tạo `frontend/src/lib/constants.ts` với `export const BRAND_NAME = "Giao Nhanh"` (P4: tên tạm, một nơi duy nhất) và dùng nó ở `frontend/index.html` qua mô tả (tiêu đề cố định `Giao Nhanh` có thể giữ nguyên, ghi chú đồng bộ).
- [ ] T011 [P] [US1] Tạo `frontend/src/lib/format.ts`: `formatMoney(amountDong: number)` dùng `Intl.NumberFormat('vi-VN')` ra dạng `45.000₫` (số nguyên đồng, không bao giờ có phần thập phân); `formatDateTime(isoUtc: string)` ra `dd/MM/yyyy HH:mm` theo múi giờ `Asia/Ho_Chi_Minh`; `formatRating(score: number, count: number)` ra `4,5 (120)` (một chữ số thập phân, dấu phẩy).
- [ ] T012 [P] [US1] Tạo `frontend/src/lib/status.ts`: một bản đồ duy nhất cho **24 nhãn** trạng thái đúng `contracts/design-tokens.md` mục 6 (đơn 7: `PENDING_PAYMENT` Chờ thanh toán/warning, `PENDING_CONFIRMATION` Chờ quán xác nhận/warning, `CONFIRMED` Quán đã xác nhận/info-light, `PREPARING` Đang chuẩn bị/info-light, `DELIVERING` Đang giao/info, `COMPLETED` Hoàn tất/success, `CANCELLED` Đã hủy/**neutral** (P6); duyệt 4; đăng ký Flash Sale 4; phiên Flash Sale 4; thanh toán 5) và `CANCEL_REASON_LABELS` 5 lý do hủy (`CUSTOMER_CANCELLED` "Bạn đã hủy đơn", `RESTAURANT_REJECTED` "Quán đã từ chối đơn", `PAYMENT_FAILED` "Thanh toán thất bại", `PAYMENT_TIMEOUT` "Quá hạn thanh toán", `CONFIRMATION_TIMEOUT` "Quán không xác nhận kịp"). Giá trị khóa đúng như trong cơ sở dữ liệu.

### Thành phần cốt lõi (tám) và hỗ trợ

- [ ] T013 [P] [US1] Tùy biến `frontend/src/components/ui/button.tsx` (từ shadcn) theo `contracts/design-tokens.md` mục 4 và 10: biến thể chính (nền `action`, chữ trắng 4,94:1), phụ (viền), liên kết/chữ, nguy hiểm (`destructive`); cỡ mặc định cao 44px, `lg` 48px, `sm` 36px (chỉ khu chủ nhà hàng/quản trị trên máy tính); chữ 16px/24 trọng lượng 600; đệm ngang 16px; vùng bấm tối thiểu 44×44px; prop `loading` (biểu tượng xoay `lucide-react` `Loader2` + chữ "Đang xử lý…", tự khóa nút); trạng thái focus (vòng 2px `ring`, cách 2px) và khóa.
- [ ] T014 [P] [US1] Tùy biến `frontend/src/components/ui/input.tsx` và `frontend/src/components/ui/label.tsx`; tạo `frontend/src/components/FormField.tsx` (nhãn 14px trọng lượng 500 cách ô 8px, ô cao 44px, chữ 16px, viền 1px `border-input`, đệm ngang 12px, thông báo lỗi 14px màu `destructive` dưới đúng ô với `role="alert"`, `aria-invalid`, `aria-describedby`) và `frontend/src/components/PasswordField.tsx` (nút hiện/ẩn mật khẩu dùng `Eye`/`EyeOff`, `aria-pressed`, `aria-label` "Hiện mật khẩu"/"Ẩn mật khẩu", vùng bấm 44×44px, thao tác được bằng bàn phím). Trạng thái: trống, gợi ý, đã nhập, focus, lỗi, khóa.
- [ ] T015 [P] [US1] Tạo `frontend/src/components/PriceTag.tsx` (prop `amount`, `originalAmount?`, `size: 'sm' | 'lg'`): giá thường `text-lg` 700; giá giảm = giá sale `text-xl` 700 màu `flash` + giá gốc `text-xs` xám gạch ngang + phần trăm giảm (tính từ hai số truyền vào, làm tròn xuống, chỉ hiển thị); dùng `formatMoney`; không tính tiền nào khác.
- [ ] T016 [P] [US1] Tùy biến `frontend/src/components/ui/badge.tsx` và tạo `frontend/src/components/StatusBadge.tsx` (prop `domain` và `value`, tra `frontend/src/lib/status.ts`, tông màu theo sáu tông ở theme; chữ 14px; bo 6px); giá trị lạ hiển thị nguyên chuỗi với tông `neutral`, không báo lỗi.
- [ ] T017 [P] [US1] Tạo `frontend/src/components/ImageWithFallback.tsx`: thẻ `<img>` có `alt` bắt buộc, `loading="lazy"`, khi lỗi hoặc thiếu `src` hiện khung trung tính (nền `#F3F4F6` qua biến theme, biểu tượng chén đĩa `UtensilsCrossed` của `lucide-react`), kích thước giữ nguyên (không nhảy bố cục).
- [ ] T018 [US1] Tạo `frontend/src/components/DishCard.tsx` (hàng món: ảnh vuông 80–96px bên phải, tên `text-lg` 600 tối đa 2 dòng `line-clamp-2`, mô tả `text-sm` xám tối đa 2 dòng, `PriceTag`; cao hàng 96–120px; đệm trong 12px, khoảng giữa thẻ 8px) với các trạng thái: thường, tên rất dài, đang giảm giá, hết món (làm mờ, khóa tương tác, nhãn "Hết món"), mô tả dài. Dùng `ImageWithFallback` (T017) và `PriceTag` (T015).
- [ ] T019 [US1] Tạo `frontend/src/components/RestaurantCard.tsx` (ảnh trái, tên, loại hình 1–2, điểm sao `formatRating`, phí giao; phí 0₫ hiện "Miễn phí giao"; chưa có đánh giá hiện "Chưa có đánh giá"; quán tạm ngưng làm mờ kèm "Quán đang nghỉ"; tên rất dài cắt 2 dòng; ảnh dùng `ImageWithFallback`; cao 96–120px; đệm trong 12px) — màn đầu 390px phải thấy ít nhất 2 thẻ đầy đủ.
- [ ] T020 [P] [US1] Tạo `frontend/src/components/ConfirmDialog.tsx` trên `frontend/src/components/ui/alert-dialog.tsx`: props `title`, `description`, `confirmLabel`, `reasonRequired?`, `pending?`, `error?`; có ô lý do (`textarea`) bắt buộc khi `reasonRequired` (nút xác nhận khóa tới khi nhập), trạng thái đang gửi (nút `loading`), hiển thị lỗi từ máy chủ trong `Alert`; bo 12px, bóng nhẹ duy nhất ở token; hoạt ảnh mờ dần 150ms.
- [ ] T021 [P] [US1] Tạo `frontend/src/components/CountdownTimer.tsx` và hook `frontend/src/components/useCountdown.ts`: nhận `expiresAt` (ISO UTC) và `serverNow` (ISO UTC) từ máy chủ; ghi `performance.now()` lúc nhận làm mốc, còn lại = `expiresAt − (serverNow + (performance.now() − mốc))`; **không bao giờ** dùng `Date.now()` hay giờ máy khách. Hai kiểu: viên tối Flash Sale (`flash-surface`, chữ số trắng 24px/700 tabular) và dòng chữ thường; năm trạng thái đúng `contracts/design-tokens.md` mục 7: chờ đồng bộ (`--:--` khung xương), đang chạy (`mm:ss`, hoặc `hh:mm:ss` khi ≥1 giờ), sắp hết (≤60 giây, chữ "Sắp hết" kèm đổi màu, không dựa màu một mình), đã hết hạn ("Đã hết hạn" tĩnh), lỗi đồng bộ (`--:--` kèm "Không tải được giờ"). Không hoạt ảnh.
- [ ] T022 [P] [US1] Tạo `frontend/src/components/PageSkeleton.tsx` (dùng `skeleton` của shadcn, nhấp nháy độ mờ 1,5 giây, không shimmer ngang), `frontend/src/components/ErrorState.tsx` (thông báo lỗi nói rõ chuyện gì xảy ra + nút "Thử lại"; prop `onRetry`, `message`, `traceId?` hiển thị nhỏ) và tùy biến `frontend/src/components/ui/alert.tsx` (biến thể lỗi `role="alert"`, thông tin, thành công theo `action-tint`).
- [ ] T023 [P] [US1] Tạo dữ liệu mẫu có kiểu cho trang dev: `frontend/src/mocks/types.ts` (kiểu `MockRestaurant`, `MockDish`), `frontend/src/mocks/restaurants.ts` (4–6 quán, tên tự đặt nghe như quán thật, **không dùng tên thương hiệu có thật**; phủ: tên rất dài, quán tạm ngưng, quán chưa có đánh giá, quán 1 loại hình và quán 2 loại hình, phí giao 0₫ và 25.000₫, điểm 3,8–4,9) và `frontend/src/mocks/dishes.ts` (vài món mỗi quán, tên món tiếng Việt thật, giá bội số của 1.000₫ trong 15.000₫–150.000₫, có món tên rất dài, món hết, món đang giảm giá). Không ảnh ngoài; khung ảnh trung tính. Mọi dữ liệu chỉ được import từ `frontend/src/dev/`.

### Trang dev và điều hướng tối thiểu

- [ ] T024 [US1] Tạo `frontend/src/dev/DevComponentsPage.tsx` hiển thị **mọi thành phần ở mọi trạng thái** theo `contracts/design-tokens.md` mục 10: nút (4 biến thể × bình thường/di chuột/focus/đang xử lý/khóa × 3 cỡ), ô nhập và `PasswordField` (trống, gợi ý, đã nhập, focus, lỗi, khóa), `PriceTag` (thường, giảm giá, hai cỡ), **bảng đủ 24 nhãn trạng thái** theo 5 nhóm của `status.ts` + 5 dòng lý do hủy dạng chữ thường, `DishCard` và `RestaurantCard` (mọi trạng thái từ dữ liệu mẫu T023), `ConfirmDialog` (không lý do, có lý do bắt buộc, đang gửi, có lỗi), `CountdownTimer` (5 trạng thái × 2 kiểu), `PageSkeleton`, `ErrorState`, `Alert`, và một ví dụ `.sticky-bottom-bar`. Văn bản tiếng Việt, không "Lorem ipsum". Bố cục điện thoại trước.
- [ ] T025 [US1] Tạo khung chạy tối thiểu: `frontend/src/main.tsx` (render trong `<StrictMode>`, import `./index.css`), `frontend/src/app/router.tsx` (dùng `createBrowserRouter` từ `react-router`; chỉ thêm đường `/dev/thanh-phan` **khi `import.meta.env.DEV` là `true`**, trang nạp bằng `import()` động ngay trong nhánh đó để Vite loại khỏi bản build; chưa có đường nào khác ở giai đoạn A), và dùng `RouterProvider` từ `react-router/dom`. Không import `src/dev/` hay `src/mocks/` ở bất kỳ chỗ nào ngoài nhánh `DEV`.

### Kiểm tra giai đoạn A

- [ ] T026 [US1] Chạy `cd frontend; npm run lint; npx tsc -b; npm run build` và sửa tới khi đạt cả ba. Chạy `npm run dev`, mở `http://localhost:5173/dev/thanh-phan`, xác nhận không có lỗi ở console của trình duyệt.
- [ ] T027 [US1] Kiểm tra không có mã màu tùy ý: tìm trong `frontend/src/components/`, `frontend/src/dev/`, `frontend/src/layouts/`, `frontend/src/features/` mọi chuỗi `#` theo sau bởi 3, 4, 6 hoặc 8 ký tự thập lục phân và mọi `rgb(`/`hsl(`/`oklch(`; chỉ được xuất hiện trong `frontend/src/styles/theme.css`. Kiểm không còn `.dark`, `dark:` hay gradient. Sửa mọi chỗ vi phạm.
- [ ] T028 [US1] **Kiểm build không lộ trang dev** (yêu cầu của sinh viên): chạy `cd frontend; npm run build`, rồi tìm trong thư mục `frontend/dist/` (mọi tệp) các chuỗi `thanh-phan`, `DevComponentsPage`, và **tên của từng quán và từng món** trong `frontend/src/mocks/restaurants.ts` và `dishes.ts` (đọc tệp mock để lấy danh sách chính xác; ví dụ PowerShell `Select-String -Path frontend\dist -Pattern "thanh-phan","DevComponentsPage" -SimpleMatch -Recurse` và lặp cho từng tên). **Không được có kết quả nào.** Rồi `npm run preview`, mở `/dev/thanh-phan`: không hiện trang dev (React Router trả trang 404 mặc định). Ghi kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.
- [ ] T029 [US1] Kiểm tương phản của token đã dùng: đối chiếu từng cặp chữ/nền thực dùng trong thành phần với bảng ở `contracts/design-tokens.md` mục 3 và 6 (nút chính trắng trên `action` ≥4,5:1; chữ phụ ≥4,5:1; viền ô nhập ≥3:1) bằng công thức độ sáng tương đối WCAG; ghi bảng kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.

### Ảnh chụp giai đoạn A và cổng dừng

- [ ] T030 [US1] Chụp ảnh giai đoạn A theo **Quy trình chụp ảnh** ở đầu tệp này: `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/trang-dev-390.png` và `trang-dev-1280.png` (chụp toàn trang; nếu trang dài, chụp thêm từng khu vực thành phần: `nut`, `o-nhap`, `gia`, `nhan-trang-thai`, `the-mon`, `the-quan`, `hop-thoai`, `dem-nguoc`, mỗi khu một cặp 390/1280). **Mở xem từng ảnh**, ghi ít nhất 3 điểm chưa tốt tự tìm được (theo mục 11.4: thứ tự thị giác, mật độ, chữ và giá, khoảng trắng, màu, nhất quán, dấu hiệu "rác AI") vào `ghi-chu.md`, sửa, chụp lại, ghi điều đã sửa và điều còn nghi ngờ. Ghi rõ nếu không chụp được và nhờ sinh viên gửi ảnh.
- [ ] T031 [US1] Rà soát lần cuối giai đoạn A: đối chiếu trang dev với bảng 10 mục của `contracts/design-tokens.md` (đủ trạng thái? đủ 24 nhãn + 5 lý do hủy? đủ 5 trạng thái đếm ngược × 2 kiểu?), đối chiếu `plan.md` mục "Giai đoạn A", và soạn **báo cáo giai đoạn A** (ảnh, những gì đã sửa, những gì còn nghi ngờ, bộ dữ liệu mẫu để sinh viên duyệt, ghi chú về safe-area không mô phỏng được trên Chromium máy tính). Không tuyên bố "đã đẹp" khi chưa có ảnh thật. Lưu báo cáo ở `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.

- [ ] T032 [US1] **DỪNG: chụp ảnh 390px và 1280px, đưa sinh viên duyệt; không làm task nào của giai đoạn B (từ Phase 3 trở đi) trước khi sinh viên duyệt.** Đưa sinh viên: ảnh `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/*.png`, `ghi-chu.md`, bộ dữ liệu mẫu `frontend/src/mocks/`, và cách tự mở xem (`npm run dev` rồi `http://localhost:5173/dev/thanh-phan`). Sinh viên có thể chỉnh token sau khi xem ảnh (P2): mọi chỉnh sửa chỉ đụng `frontend/src/styles/theme.css`; làm lại T030–T031 cho tới khi sinh viên duyệt. **Task này hoàn tất khi và chỉ khi sinh viên nói đã duyệt.**

**Checkpoint (CỔNG DUYỆT)**: Giai đoạn A xong và được sinh viên duyệt. Phase 3 trở đi **bị khóa** cho tới lúc này.

---

## Phase 3: Foundational giai đoạn B (Blocking Prerequisites)

**Purpose**: Hạ tầng dùng chung cho mọi trang xác thực. **Chỉ bắt đầu sau T032 (sinh viên đã duyệt).**

**⚠️ CRITICAL**: Không user story B nào bắt đầu trước khi xong phase này.

- [ ] T033 Tạo `frontend/src/lib/env.ts`: đọc `import.meta.env.VITE_API_BASE_URL`; thiếu hoặc không phải URL hợp lệ (`new URL`) thì ném lỗi cấu hình rõ ràng bằng tiếng Việt ("Thiếu hoặc sai cấu hình VITE_API_BASE_URL…") để `main.tsx` hiển thị màn hình lỗi cấu hình (dùng `ErrorState`), không im lặng. Thêm `frontend/src/vite-env.d.ts` khai báo kiểu `ImportMetaEnv` cho biến này nếu mẫu chưa có.
- [ ] T034 Điền `frontend/src/test/setup.ts` (dọn DOM của Testing Library sau mỗi test, `localStorage.clear()` trước mỗi test, khôi phục timer) và tạo **adapter Axios giả lập tự viết** `frontend/src/test/mockAdapter.ts`: hàm tạo adapter nhận danh sách kịch bản `{ method, url, respond(config) → { status, data } | lỗi mạng | trễ ms }`, ghi lại mọi yêu cầu đã gọi (phương thức, URL, header `Authorization`, thân) để test đếm số lần gọi `/auth/refresh`; trả lỗi theo cấu trúc phản hồi của Axios (`AxiosError` với `response`). **Không dùng MSW.**
- [ ] T035 Tạo `frontend/src/lib/errors.ts` và test trước `frontend/src/lib/errors.test.ts`: kiểu `ApiError` (`kind: 'network' | 'timeout' | 'http'`, `status?`, `code?`, `message`, `fieldErrors`, `traceId?`) đúng `data-model.md` mục 4; `normalizeAxiosError(error)`; `messageFor(error)` theo **bảng mục 5 của `contracts/api-client.md`**: 400 `VALIDATION_ERROR` dùng `message` từng `errors[]`; 409 `CONFLICT` dùng "Email đã được dùng"/"Số điện thoại đã được dùng" của máy chủ; 401 `INVALID_CREDENTIALS` "Email hoặc mật khẩu không đúng"; 403 `ACCOUNT_LOCKED` "Tài khoản đã bị khóa"; 429 "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"; 500/502/503/504 "Hệ thống đang bận, vui lòng thử lại sau" kèm `traceId`; mất mạng "Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại"; quá hạn 15 giây "Hệ thống phản hồi quá chậm. Vui lòng thử lại"; còn lại "Đã xảy ra lỗi, vui lòng thử lại" kèm `traceId`. Test phủ từng dòng của bảng, và khẳng định không nhánh nào trả chuỗi rỗng (SC-003).
- [ ] T036 Tạo `frontend/src/lib/http.ts`: **một** instance Axios duy nhất (`baseURL` từ `env.ts`, `timeout` 15000 ms, JSON UTF-8), hàm `installAuthInterceptors({ getAccessToken, refresh, expire })` (nội dung ở US5; ở đây chỉ gắn `Authorization: Bearer <token>` khi có token và yêu cầu không mang cờ `skipAuthRefresh`) và chuẩn hóa mọi lỗi thành `ApiError` (T035). `http.ts` **không import** `sessionStore` (tránh vòng import); `main.tsx` nối hai bên ở T040. Không có instance Axios thứ hai trong toàn dự án.
- [ ] T037 Tạo `frontend/src/features/auth/api/authApi.ts`: `registerCustomer(body)` (`POST /api/identity-service/auth/register/customer`), `registerMerchant(body)` (`.../auth/register/merchant`), `login(body)` (`.../auth/login`), `refresh(refreshToken)` (`.../auth/refresh`, thân `{ refreshToken }`), `logout({ accessToken, refreshToken })` (`.../auth/logout`, thân `{ refreshToken }`, header `Authorization` tự đặt, mã mong đợi `204`); ba hàm đăng ký/đăng nhập/làm mới mang cờ `skipAuthRefresh: true` và **không** gắn `Authorization`. Kiểu phản hồi theo `specs/002-tai-khoan/contracts/identity-api.md`; chỉ dùng `accessToken`, `refreshToken`, `user` (không dùng `expiresIn`).
- [ ] T038 Tạo `frontend/src/features/auth/session/sessionStore.ts` (phần cơ bản; khôi phục, làm mới, đồng bộ tab thêm ở US5): kho trạng thái dùng được với `useSyncExternalStore` (`getState`, `subscribe`); trạng thái `SessionStatus` đủ bốn giá trị của `data-model.md` mục 3 (`restoring`, `authenticated`, `anonymous`, `restore-failed`) nhưng ở bước này khởi tạo là `anonymous`; `setSession(loginResponse)` (access token **chỉ trong biến bộ nhớ của mô-đun**; ghi `localStorage` khóa `giaodoan.session.v1` giá trị `{ v: 1, refreshToken, user: { id, email, fullName, roles } }`); `clearSession()` xóa cả hai; `readStoredRecord()` kiểm bằng zod: JSON hỏng, thiếu trường, sai kiểu hoặc `v` lạ → xóa bản ghi và coi như chưa đăng nhập; `notice` (một thông báo hiển thị một lần: `setNotice`, `consumeNotice`). Không ghi mật khẩu, không ghi access token vào `localStorage`.
- [ ] T039 [P] Tạo `frontend/src/features/auth/roles.ts` và `frontend/src/features/auth/redirect.ts`, kèm test trước `frontend/src/features/auth/roles.test.ts` và `frontend/src/features/auth/redirect.test.ts`: `homeFor(roles)` theo thứ tự ưu tiên `ADMIN` → `MERCHANT` → `CUSTOMER` (`/quan-tri/tong-quan`, `/nha-hang/ho-so`, `/`; không vai trò nào biết → `/`), `canAccess(path, roles)` (dưới `/nha-hang` cần `MERCHANT`, dưới `/quan-tri` cần `ADMIN`, còn lại ai cũng vào), `isSafeInternalPath(path)` (**chỉ nhận đường dẫn nội bộ**: bắt đầu bằng đúng một `/`; từ chối `//`, `/\`, mọi lược đồ như `http:`/`javascript:`, ký tự điều khiển; không bao giờ trả về `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`), và `resolveAfterLogin(from, roles)` (kết hợp ba kiểm tra, sai thì `homeFor(roles)`). Test: đường ngoài tên miền khác, `//evil.com`, `/\evil`, `javascript:alert(1)`, quay lại trang cần vai trò mà người dùng không có.
- [ ] T040 Tạo `frontend/src/app/providers.tsx` (`QueryClientProvider` của TanStack Query; hook `frontend/src/features/auth/hooks/useSession.ts` đọc kho phiên bằng `useSyncExternalStore`) và nối `frontend/src/main.tsx`: đọc cấu hình bằng `env.ts` (lỗi cấu hình → màn hình `ErrorState`), gọi `installAuthInterceptors` với các hàm của `sessionStore`, render `<StrictMode><Providers><RouterProvider/></Providers></StrictMode>`.
- [ ] T041 [P] Tạo `frontend/src/layouts/AuthLayout.tsx`: một cột giữa, rộng tối đa 420px, logo chữ `BRAND_NAME` (`frontend/src/lib/constants.ts`), khối form viền mảnh **không bóng đậm**, chỗ cho liên kết chuyển trang và `NoticeBanner`; `min-h-dvh`; form xác thực **không** dính đáy; bố cục điện thoại trước.
- [ ] T042 [P] Tạo `frontend/src/components/NoticeBanner.tsx`: hiển thị `notice` của kho phiên bằng `Alert` (thành công hoặc thông tin hoặc lỗi), nút đóng, xóa sau khi đã hiển thị một lần.

**Checkpoint**: `npm test` chạy xanh cho `errors`, `roles`, `redirect`; `npx tsc -b` đạt. Có thể bắt đầu user story B.

---

## Phase 4: User Story 2 - Người dùng đăng nhập và vào đúng khu vực theo vai trò (Priority: P1) 🎯 MVP

**Goal**: Đăng nhập ở `/dang-nhap`, được đưa tới `/`, `/nha-hang/ho-so` hoặc `/quan-tri/tong-quan` tùy vai trò; lỗi hiển thị đúng; khóa gửi trùng.

**Independent Test**: Dùng `admin@giaodoan.local` / `Admin@123` và hai tài khoản đã tạo trước (khách hàng, chủ nhà hàng) đăng nhập; xác nhận từng vai trò đến đúng trang và thấy đúng tên (quickstart mục 4, US2). Lưu ý: tải lại trang chưa giữ phiên (US5).

### Tests for User Story 2 (viết trước, phải thất bại)

- [ ] T043 [P] [US2] Test `frontend/src/features/auth/schemas.login.test.ts` cho `loginSchema` (T046): email cắt khoảng trắng hai đầu, không rỗng, ≤255 ký tự, khớp **biểu thức của máy chủ** `[^@\s]+@[^@\s.]+(\.[^@\s.]+)+` (không dùng `z.email()`); `admin@giaodoan.local` hợp lệ; mật khẩu chỉ cần không rỗng (không áp quy tắc đăng ký).
- [ ] T044 [P] [US2] Test `frontend/src/features/auth/formErrors.test.ts` cho `applyServerError` (T047): `401 INVALID_CREDENTIALS` → lỗi chung "Email hoặc mật khẩu không đúng" + cờ xóa mật khẩu + cờ đưa con trỏ vào ô mật khẩu, **không** lộ email có tồn tại hay không; `403 ACCOUNT_LOCKED` → "Tài khoản đã bị khóa"; `429` và `5xx` và mất mạng → lỗi chung theo bảng T035; `400 VALIDATION_ERROR` + `errors[]` → lỗi theo từng ô (`email`, `password`), trường lạ → lỗi chung đầu form; `409 CONFLICT` → lỗi ở ô `email` và/hoặc `phone` kèm cờ chỉ xóa mật khẩu.
- [ ] T045 [P] [US2] Test `frontend/src/features/auth/hooks/useLogin.test.tsx` (dùng adapter T034): hai lần gọi liên tiếp khi lệnh đầu chưa xong chỉ sinh **một** yêu cầu `POST /auth/login` (khóa gửi trùng); thành công gọi `setSession` và trả về đích từ `resolveAfterLogin`; `401 INVALID_CREDENTIALS` **không** kích hoạt `/auth/refresh` và không đụng phiên hiện có.

### Implementation for User Story 2

- [ ] T046 [US2] Tạo `frontend/src/features/auth/schemas.ts` với `loginSchema` (quy tắc ở T043; thông báo tiếng Việt cụ thể cho từng quy tắc) và các kiểu suy ra (`z.infer`); `registerSchema` sẽ thêm ở T052.
- [ ] T047 [US2] Tạo `frontend/src/features/auth/formErrors.ts`: hàm `applyServerError(error: ApiError, form)` dùng chung cho đăng nhập và đăng ký, theo T044 (`setError` theo ô, lỗi chung đầu form, `resetField('password')` + `setFocus('password')` khi sai thông tin đăng nhập, ô email giữ nguyên; trường không có ô → lỗi chung).
- [ ] T048 [US2] Tạo `frontend/src/features/auth/hooks/useLogin.ts` (TanStack Query `useMutation`; khóa gửi trùng: gọi khi đang `isPending` thì trả lại lời hứa đang chạy thay vì gửi mới; thành công → `setSession` rồi tính đích bằng `resolveAfterLogin(location.state?.from, user.roles)`).
- [ ] T049 [US2] Tạo `frontend/src/features/auth/components/LoginForm.tsx` và `frontend/src/features/auth/pages/LoginPage.tsx`: react-hook-form + `zodResolver(loginSchema)`, `mode: 'onTouched'`; ô email (`autoComplete="username"`, `inputMode="email"`, nhãn gắn `htmlFor`) và `PasswordField` (`autoComplete="current-password"`); một nút chính "Đăng nhập" (`Button` cỡ `lg`, `loading` khi đang gửi và khóa nút); lỗi theo ô dưới đúng ô, lỗi chung trong `Alert` đầu form; liên kết "Chưa có tài khoản? Đăng ký" tới `/dang-ky` và "Đăng ký đối tác" tới `/dang-ky-doi-tac`; mỗi màn hình đúng **một** hành động chính; bốn trạng thái (ban đầu, đang gửi, lỗi, thành công/chuyển trang) rõ ràng; chữ ngắn, đời thường, không quảng cáo.
- [ ] T050 [US2] Tạo `frontend/src/app/guards/GuestOnly.tsx`: bọc `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`; `restoring` → `PageSkeleton`, `restore-failed` → `ErrorState` + "Thử lại" (gọi hàm khôi phục của US5), `authenticated` → chuyển tới `homeFor(roles)`, `anonymous` → hiện trang (FR-023).
- [ ] T051 [P] [US2] Tạo khung trang tối giản và trang giữ chỗ: `frontend/src/layouts/CustomerLayout.tsx`, `frontend/src/layouts/MerchantLayout.tsx`, `frontend/src/layouts/AdminLayout.tsx` (thanh trên + nội dung, `min-h-dvh`, chưa thanh tab dưới hay thanh bên); `frontend/src/features/auth/pages/HomePage.tsx` (`/`, công khai: chưa đăng nhập → thanh trên có "Đăng nhập", "Đăng ký", nội dung một dòng ngắn nói trang chủ sẽ có ở bước sau và liên kết "Đăng ký đối tác" (FR-017a); đã đăng nhập → thanh trên hiện tên cắt gọn và vai trò; **không** có tìm kiếm, danh sách quán, Flash Sale, giỏ hàng hay tab dưới), `frontend/src/features/auth/pages/MerchantProfilePlaceholder.tsx` (`/nha-hang/ho-so`, "Hồ sơ quán", ghi rõ hồ sơ khai ở bước sau, hiện tên và vai trò), `frontend/src/features/auth/pages/AdminOverviewPlaceholder.tsx` (`/quan-tri/tong-quan`, hiện tên và vai trò). Tên người dùng rất dài phải cắt gọn, không vỡ bố cục ở 390px.
- [ ] T052 [US2] Đăng ký đường trong `frontend/src/app/router.tsx`: `/` (`CustomerLayout` + `HomePage`), `/dang-nhap` (`GuestOnly` + `AuthLayout` + `LoginPage`), `/nha-hang/ho-so` (`MerchantLayout`), `/quan-tri/tong-quan` (`AdminLayout`), giữ đường dev ở T025. Chưa có bảo vệ vai trò ở các đường `/nha-hang/*` và `/quan-tri/*` (US6 thêm); ghi chú rõ trong mã đây là tạm thời.
- [ ] T053 [US2] Chạy `npm test` cho T043–T045 (phải xanh sau khi viết mã) và kiểm tay theo `quickstart.md` mục 4, US2 (đăng nhập ba vai trò, sai mật khẩu, email không tồn tại cho **cùng một** thông báo và ô mật khẩu xóa + con trỏ vào đó, tài khoản khóa, email/mật khẩu trống hoặc sai định dạng không gửi yêu cầu, bấm hai lần chỉ một yêu cầu trong tab Network, đã đăng nhập mở `/dang-nhap` thì chuyển khu). Cần backend 002 chạy (`quickstart.md` mục 1). Ghi kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-b/ghi-chu.md`.
- [ ] T054 [US2] Chụp ảnh giai đoạn B cho **các trang của US2** theo Quy trình chụp ảnh: `giai-doan-b/dang-nhap-{ban-dau,dang-gui,loi-sai-mat-khau,loi-tai-khoan-khoa}-390.png` và `-1280.png` (ban đầu, đang gửi, lỗi sai mật khẩu, lỗi tài khoản khóa), `giai-doan-b/trang-chu-khach-390.png` và `-1280.png` (chưa đăng nhập), `giai-doan-b/trang-chu-da-dang-nhap-*`, `giai-doan-b/nha-hang-ho-so-*`, `giai-doan-b/quan-tri-tong-quan-*`. Mở xem, **ghi ít nhất 3 điểm chưa tốt cho mỗi trang**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: US2 chạy độc lập: đăng nhập và thấy đúng khu theo vai trò (chưa giữ phiên khi tải lại).

---

## Phase 5: User Story 3 - Khách vãng lai đăng ký tài khoản khách hàng (Priority: P1)

**Goal**: `/dang-ky` tạo tài khoản khách hàng; thành công chuyển sang `/dang-nhap` kèm thông báo, email điền sẵn, con trỏ ở ô mật khẩu; không tự đăng nhập; lỗi theo ô; giữ mọi ô trừ mật khẩu.

**Independent Test**: Điền form hợp lệ, xác nhận chuyển `/dang-nhap` theo đúng cách rồi đăng nhập được bằng chính tài khoản đó (`quickstart.md` mục 4, US3).

### Tests for User Story 3 (viết trước, phải thất bại)

- [ ] T055 [P] [US3] Test `frontend/src/features/auth/schemas.register.test.ts` cho `registerSchema` (T058), trích **nguyên văn quy tắc** từ `data-model.md` mục 5 và `contracts/identity-api.md` mục 1: `fullName` cắt khoảng trắng hai đầu, không rỗng, **≤100 ký tự**; `email` cắt khoảng trắng, **≤255 ký tự**, đúng biểu thức email của máy chủ, gửi đi dạng đã cắt khoảng trắng; `phone` bỏ khoảng trắng và dấu `.` rồi đúng `0` + 9 chữ số (`0901 234 567` và `0901.234.567` đều thành `0901234567`; 9 chữ số, chữ cái, bắt đầu khác 0 bị từ chối); `password` 8–64 ký tự, mỗi ký tự trong `!`…`~` (không dấu cách, không chữ có dấu, không emoji), có ≥1 chữ cái a–z/A–Z và ≥1 chữ số; thông báo mật khẩu nêu đủ quy tắc "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số".
- [ ] T056 [P] [US3] Test `frontend/src/features/auth/hooks/useRegisteredNotice.test.tsx` cho hook đọc trạng thái điều hướng `registered` (T060): **render trong `<StrictMode>`** (effect chạy hai lần) và khẳng định thông báo thành công và email điền sẵn vẫn hiện **đúng một lần**, sau đó `history.state` không còn khóa `registered` nhưng giữ `from`; đăng ký mới sau khi đã đọc không bị mất; tải lại (giả lập mount mới với `history.state` đã xóa) thì không có thông báo.
- [ ] T057 [P] [US3] Test `frontend/src/features/auth/hooks/useRegister.test.tsx` (adapter T034): `registerCustomer` gọi `POST /api/identity-service/auth/register/customer`; hai lần gọi liên tiếp khi đang gửi chỉ sinh **một** yêu cầu (khóa gửi trùng); thành công **không** gọi `setSession` (không đăng nhập thay) và trả `{ email }` đã chuẩn hóa; lỗi `409 CONFLICT` với hai phần tử `errors[]` (`email` và `phone`) trả cả hai lỗi theo ô.

### Implementation for User Story 3

- [ ] T058 [US3] Thêm `registerSchema` vào `frontend/src/features/auth/schemas.ts` đúng T055 (kiểu `RegisterInput`; hàm `toRegisterPayload` chuẩn hóa: cắt `fullName` và `email`, quy `phone` về 10 chữ số liền; **không có trường vai trò** trong payload).
- [ ] T059 [US3] Tạo `frontend/src/features/auth/hooks/useRegister.ts` (`useMutation`, tham số `variant: 'customer' | 'partner'` chọn `registerCustomer` hoặc `registerMerchant`; khóa gửi trùng như `useLogin`; thành công trả `{ email }`, **không** `setSession`).
- [ ] T060 [US3] Tạo `frontend/src/features/auth/hooks/useRegisteredNotice.ts` đọc khóa `registered` của trạng thái điều hướng **một lần rồi xóa** bằng `navigate(location.pathname, { replace: true, state: { from } })`, an toàn với StrictMode (đọc vào `useState` initializer hoặc `useRef` chống chạy lặp; việc xóa idempotent). Sửa `frontend/src/features/auth/pages/LoginPage.tsx` để dùng hook này: hiện `Alert` thành công "Tạo tài khoản thành công, mời bạn đăng nhập", điền sẵn email, đưa con trỏ vào ô mật khẩu; email **không** xuất hiện trên URL.
- [ ] T061 [US3] Tạo `frontend/src/features/auth/components/RegisterForm.tsx` (dùng chung cho khách hàng và đối tác qua prop `variant`) và `frontend/src/features/auth/pages/RegisterCustomerPage.tsx`: ô `fullName` (`autoComplete="name"`), `email` (`autoComplete="email"`, `inputMode="email"`), `phone` (`autoComplete="tel"`, `inputMode="tel"`), `PasswordField` (`autoComplete="new-password"`, gợi ý quy tắc dưới ô); `zodResolver(registerSchema)`, `mode: 'onTouched'`; nút chính "Đăng ký" (`loading`, khóa khi đang gửi); lỗi theo ô dưới đúng ô; khi lỗi máy chủ: dùng `applyServerError`, **giữ mọi ô, chỉ xóa mật khẩu**; thành công → `navigate('/dang-nhap', { state: { registered: { email } } })`; liên kết "Đã có tài khoản? Đăng nhập" và "Đăng ký đối tác".
- [ ] T062 [US3] Đăng ký đường `/dang-ky` (`GuestOnly` + `AuthLayout` + `RegisterCustomerPage`) trong `frontend/src/app/router.tsx`.
- [ ] T063 [US3] **Kiểm StrictMode (yêu cầu của sinh viên)**: với `main.tsx` đang bọc `<StrictMode>` ở chế độ dev, đăng ký một tài khoản thử trên `/dang-ky` và xác nhận ở `/dang-nhap`: (a) thông báo thành công **vẫn hiện** (không bị mất do effect chạy hai lần), (b) email được điền sẵn đúng, (c) con trỏ ở ô mật khẩu, (d) tải lại trang thì thông báo và email điền sẵn **mất**, (e) URL không chứa email. Dùng Playwright để quan sát (chụp `giai-doan-b/dang-ky-thanh-cong-390.png`). Ghi kết quả vào `giai-doan-b/ghi-chu.md`; nếu thông báo mất, sửa T060 rồi chạy lại T056.
- [ ] T064 [US3] Chạy `npm test` cho T055–T057 (xanh) và kiểm tay theo `quickstart.md` mục 4, US3 (đúng cả bảng: email trùng, số điện thoại trùng, cả hai, các lỗi theo ô, định dạng số điện thoại `0901 234 567` và `0901.234.567`, bấm hai lần một yêu cầu `register/customer`).
- [ ] T065 [US3] Chụp ảnh giai đoạn B cho `/dang-ky` theo Quy trình chụp ảnh: `giai-doan-b/dang-ky-{ban-dau,dang-gui,loi-theo-o,loi-trung-email}-390.png` và `-1280.png`; mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: US2 và US3 hoạt động độc lập; có thể demo "đăng ký rồi đăng nhập".

---

## Phase 6: User Story 4 - Khách vãng lai tạo tài khoản đối tác nhà hàng (Priority: P2)

**Goal**: `/dang-ky-doi-tac` tạo tài khoản chủ nhà hàng (chỉ bước tài khoản), nói rõ hồ sơ quán khai sau.

**Independent Test**: Tạo tài khoản đối tác, đăng nhập, vào `/nha-hang/ho-so`.

- [ ] T066 [P] [US4] Test `frontend/src/features/auth/hooks/useRegister.partner.test.tsx` (adapter T034): `variant: 'partner'` gọi `POST /api/identity-service/auth/register/merchant` (không phải `customer`), payload **không** có trường vai trò, thành công không đăng nhập thay và trả `{ email }`.
- [ ] T067 [US4] Tạo `frontend/src/features/auth/pages/RegisterPartnerPage.tsx` dùng `RegisterForm` với `variant="partner"`: tiêu đề và một đoạn ngắn nói rõ **đây chỉ là bước tạo tài khoản, hồ sơ quán khai sau khi đăng nhập**; **không** có ô hay bước giả cho hồ sơ quán và giấy tờ (FR-013); liên kết chuyển với `/dang-nhap` và `/dang-ky`; thành công chuyển `/dang-nhap` theo đúng cách của T061.
- [ ] T068 [US4] Đăng ký đường `/dang-ky-doi-tac` (`GuestOnly` + `AuthLayout` + `RegisterPartnerPage`) trong `frontend/src/app/router.tsx`.
- [ ] T069 [US4] Chạy `npm test` cho T066 và kiểm tay theo `quickstart.md` mục 4, US4: tạo tài khoản đối tác, đăng nhập, vào `/nha-hang/ho-so`; lỗi trùng email/số điện thoại hiện theo ô như đăng ký khách hàng.
- [ ] T070 [US4] Chụp ảnh giai đoạn B cho `/dang-ky-doi-tac` theo Quy trình chụp ảnh: `giai-doan-b/dang-ky-doi-tac-{ban-dau,dang-gui,loi}-390.png` và `-1280.png`; mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: Đối tác tạo được tài khoản và vào khu chủ nhà hàng.

---

## Phase 7: User Story 5 - Phiên đăng nhập được giữ khi tải lại và tự gia hạn (Priority: P2)

**Goal**: Tải lại trang, mở tab mới, quá 15 phút đều không phải nhập lại mật khẩu; làm mới đúng một lần khi nhiều yêu cầu cùng gặp `401 UNAUTHENTICATED`; khôi phục phiên lúc khởi động trước khi hiển thị trang cần đăng nhập.

**Independent Test**: `quickstart.md` mục 4, US5 (tải lại, tab mới, `localStorage`, làm access token hết hạn, thu hồi refresh token, JSON hỏng, tắt backend rồi tải lại).

### Tests for User Story 5 (viết trước, phải thất bại)

- [ ] T071 [P] [US5] Test `frontend/src/features/auth/session/sessionStore.restore.test.ts` (adapter T034): có bản ghi hợp lệ + `POST /auth/refresh` `200` → `restoring` rồi `authenticated`, access token chỉ trong bộ nhớ (kiểm `localStorage` không chứa token truy cập); không có bản ghi → `anonymous` ngay; **JSON hỏng, thiếu trường, `v` lạ** → bản ghi bị xóa, `anonymous`, không ném lỗi; `401 INVALID_REFRESH_TOKEN` → xóa phiên, `anonymous`, `notice` "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"; `403 ACCOUNT_LOCKED` → xóa phiên, `notice` "Tài khoản đã bị khóa"; `400 VALIDATION_ERROR` → xóa phiên; **mất mạng, `429`, `5xx` → `restore-failed` và bản ghi được GIỮ**; `retry()` từ `restore-failed` thành `restoring` rồi `authenticated` khi máy chủ trả lại.
- [ ] T072 [P] [US5] Test `frontend/src/lib/http.refresh.test.ts` (adapter T034): **N=5 yêu cầu đồng thời** cùng nhận `401 UNAUTHENTICATED` chỉ sinh **đúng một** lệnh `/auth/refresh`, cả năm được gửi lại một lần với token mới và thành công; yêu cầu đã thử lại mà vẫn `401 UNAUTHENTICATED` → `expire`, **không** thử lần hai; **`/auth/refresh` bị từ chối** (`401 INVALID_REFRESH_TOKEN`) → **không** lặp vô hạn, đúng một lệnh refresh, phiên bị xóa; **`401 INVALID_CREDENTIALS` của `/auth/login` không bao giờ kích hoạt `/auth/refresh`**; `401` có `code` khác `UNAUTHENTICATED` không kích hoạt làm mới; lỗi mạng khi làm mới **không** xóa phiên; đăng ký, đăng nhập, làm mới không gắn `Authorization` và không bao giờ vào nhánh làm mới (`skipAuthRefresh`).
- [ ] T073 [P] [US5] Test `frontend/src/features/auth/session/sessionStore.crossTab.test.ts`: sự kiện `storage` với khóa `giaodoan.session.v1` bị **xóa** ở tab khác → tab này về `anonymous` (access token bộ nhớ bị bỏ); sự kiện với khóa khác bị bỏ qua; sự kiện "thêm/đổi bản ghi" không tự đăng nhập tab này (ngoài phạm vi).

### Implementation for User Story 5

- [ ] T074 [US5] Mở rộng `frontend/src/features/auth/session/sessionStore.ts` theo `contracts/api-client.md` mục 3 và `data-model.md` mục 3: `restoreSession()` (khởi động: đọc bản ghi bằng `readStoredRecord`; không có → `anonymous`; có → `restoring` và gọi `refreshOnce`; phân loại kết quả đúng T071), `retryRestore()`, `refreshOnce()` (biến `inflight` ở mô-đun giữ lời hứa; mọi yêu cầu chờ chung; xóa `inflight` khi xong kể cả thất bại), `expire(reason: 'expired' | 'locked')` (xóa `localStorage` và token bộ nhớ, `anonymous`, đặt `notice` đúng câu của T071), và mô-đun nghe sự kiện `storage` ở T073. **Không dùng đồng hồ máy khách, không đọc hay giải mã JWT, không dùng `expiresIn`.**
- [ ] T075 [US5] Hoàn thiện `installAuthInterceptors` trong `frontend/src/lib/http.ts` theo thuật toán ở `contracts/api-client.md` mục 3: chỉ `401` có `code === "UNAUTHENTICATED"` kích hoạt làm mới; cờ `skipAuthRefresh` bỏ qua; cờ `_retried` giới hạn thử lại **một** lần; yêu cầu thử lại vẫn `401 UNAUTHENTICATED` → `expire('expired')`; chưa có refresh token → `expire('expired')`; lỗi khác khi làm mới (mạng, `429`, `5xx`) không xóa phiên; không điều hướng trong mã Axios (việc chuyển trang do guard làm).
- [ ] T076 [US5] Gọi `restoreSession()` đúng một lần lúc khởi động trong `frontend/src/main.tsx` (hoặc `frontend/src/app/providers.tsx`); an toàn với StrictMode (hai lần mount dùng chung `inflight`, không sinh hai lệnh refresh). Cập nhật `GuestOnly` (T050) nếu cần để dùng `retryRestore`.
- [ ] T077 [US5] Hiển thị `notice` do `expire`/khôi phục đặt ra: gắn `NoticeBanner` (T042) vào `AuthLayout` (trang đăng nhập) và vào `CustomerLayout`; khi người dùng bị đưa về `/dang-nhap` do hết hạn thì nhớ trang đang dở (đã có ở `RequireAuth` của US6) và quay lại sau đăng nhập nếu được phép.
- [ ] T078 [US5] Chạy `npm test` cho T071–T073 (xanh) và kiểm tay theo `quickstart.md` mục 4, US5, gồm các thao tác không cần đợi 15 phút (tải lại, tab mới, `localStorage`, JSON hỏng, thu hồi refresh token trong DB, tắt backend rồi tải lại), và cách làm access token hết hạn bằng `APP_SECURITY_ACCESS_TOKEN_TTL=1m` ở identity-service (cấu hình có sẵn, **không sửa mã backend**; nếu service từ chối giá trị này thì ghi lại và hỏi sinh viên). Xác nhận trong tab Network chỉ một lệnh `/auth/refresh` khi nhiều yêu cầu đồng thời hết hạn. Ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [ ] T079 [US5] Chụp ảnh giai đoạn B cho các trạng thái của US5 theo Quy trình chụp ảnh: `giai-doan-b/khoi-phuc-phien-dang-tai-*` (khung xương `PageSkeleton` trong lúc khôi phục), `giai-doan-b/khoi-phuc-phien-loi-mang-*` (`ErrorState` + "Thử lại", tạo bằng cách tắt backend rồi tải lại trang đã đăng nhập), `giai-doan-b/dang-nhap-het-han-*` (thông báo phiên hết hạn trên `/dang-nhap`). Ghi **ít nhất 3 điểm chưa tốt** cho từng nhóm, sửa, chụp lại.

**Checkpoint**: Phiên được giữ khi tải lại, tab mới; tự gia hạn đúng một lần; hết phiên thật thì về đăng nhập kèm thông báo.

---

## Phase 8: User Story 6 - Chặn trang theo đăng nhập và vai trò (Priority: P2)

**Goal**: Chưa đăng nhập → `/dang-nhap` rồi quay lại; sai vai trò → trang "không có quyền" tại chỗ; đường lạ → "không tìm thấy".

**Independent Test**: Bảng 4×3 ở `quickstart.md` mục 4, US6.

### Tests for User Story 6 (viết trước, phải thất bại)

- [ ] T080 [P] [US6] Test `frontend/src/app/guards/decideAccess.test.ts` cho hàm thuần `decideAccess(status, roles, requiredRole)` (T081): `restoring` → `wait`; `restore-failed` → `error`; `anonymous` → `login` (kèm `from`); `authenticated` thiếu vai trò → `forbidden` (hiển thị tại chỗ, **không** chuyển hướng); đủ vai trò → `allow`; bảng đầy đủ 4 loại truy cập (chưa đăng nhập, `CUSTOMER`, `MERCHANT`, `ADMIN`) × 3 khu (`/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`) khớp `contracts/ui-routes.md`; tài khoản không có vai trò nào biết → `forbidden` ở `/nha-hang` và `/quan-tri`.

### Implementation for User Story 6

- [ ] T081 [US6] Tạo `frontend/src/app/guards/decideAccess.ts` (hàm thuần theo T080), `frontend/src/app/guards/RequireAuth.tsx` (`restoring` → `PageSkeleton`; `restore-failed` → `ErrorState` + "Thử lại"; `anonymous` → `<Navigate to="/dang-nhap" state={{ from: { pathname, search, hash } }} replace />`) và `frontend/src/app/guards/RequireRole.tsx` (sai vai trò → hiển thị `ForbiddenPage` **tại đường dẫn đang mở**, không chuyển hướng; lưu ý đây chỉ để trải nghiệm, bảo mật thật do Gateway và service).
- [ ] T082 [P] [US6] Tạo `frontend/src/app/pages/ForbiddenPage.tsx` ("Bạn không có quyền vào trang này", nút về `homeFor(roles)` của người dùng hiện tại, nút "Đăng xuất" sẽ nối ở US7; bốn trạng thái; **không** thêm đường dẫn riêng cho trang này) và `frontend/src/app/pages/NotFoundPage.tsx` ("Không tìm thấy trang", lối về `/`, trong `CustomerLayout`).
- [ ] T083 [US6] Cập nhật `frontend/src/app/router.tsx`: bọc `/nha-hang/*` bằng `RequireAuth` + `RequireRole role="MERCHANT"` (chỉ `/nha-hang/ho-so` có trang; đường khác dưới `/nha-hang/` → `NotFoundPage` sau khi qua chặn vai trò) và `/quan-tri/*` bằng `RequireAuth` + `RequireRole role="ADMIN"` (chỉ `/quan-tri/tong-quan`); `*` → `NotFoundPage`. **Gỡ ghi chú "tạm thời" của T052.** Không thêm đường dẫn nào ngoài `contracts/ui-routes.md`.
- [ ] T084 [US6] Chạy `npm test` cho T080 (xanh) và kiểm tay đủ bảng 4×3 ở `quickstart.md` mục 4, US6, thêm: sửa `localStorage` để tự nhận vai trò khác thì giao diện cho vào nhưng yêu cầu thật tới máy chủ vẫn bị từ chối (bảo mật thật do Gateway); mở thẳng `/nha-hang/ho-so` khi chưa đăng nhập, đăng nhập rồi quay lại đúng trang nếu vai trò được phép, nếu không thì vào khu mặc định.
- [ ] T085 [US6] Chụp ảnh giai đoạn B cho trang của US6 theo Quy trình chụp ảnh: `giai-doan-b/khong-co-quyen-*` (khách hàng mở `/quan-tri/tong-quan`), `giai-doan-b/khong-tim-thay-*` (đường lạ); mở xem, ghi **ít nhất 3 điểm chưa tốt** cho từng trang, sửa, chụp lại.

**Checkpoint**: Mọi truy cập vào ba khu cho kết quả đúng bảng.

---

## Phase 9: User Story 7 - Đăng xuất thiết bị hiện tại (Priority: P2)

**Goal**: Đăng xuất thu hồi phiên của thiết bị này, phiên thiết bị khác không đổi, các tab cùng trình duyệt đồng bộ, máy chủ lỗi vẫn xóa phiên ở máy và báo rõ.

**Independent Test**: `quickstart.md` mục 4, US7 (hai trình duyệt; hai tab; tắt backend).

### Tests for User Story 7 (viết trước, phải thất bại)

- [ ] T086 [P] [US7] Test `frontend/src/features/auth/session/logout.test.ts` (adapter T034): bấm đăng xuất **xóa ngay** bản ghi `localStorage` và token bộ nhớ, trạng thái `anonymous`, **trước** khi lệnh `POST /auth/logout` hoàn tất; lệnh dùng token và refresh token đã chụp (`Authorization: Bearer <đã chụp>`, thân `{ refreshToken }`); `204` → không có thông báo lỗi; `401 UNAUTHENTICATED` → làm mới bằng refresh token đã chụp rồi **gửi lại đúng một lần**; mọi kết quả khác (mạng, `400 INVALID_REFRESH_TOKEN`, `503`, thử lại vẫn lỗi) → `notice` "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng" và phiên ở máy vẫn đã xóa; gọi `logout()` hai lần liên tiếp chỉ sinh **một** yêu cầu (cờ `loggingOut`); thông báo không chứa token.

### Implementation for User Story 7

- [ ] T087 [US7] Thêm `logout()` vào `frontend/src/features/auth/session/sessionStore.ts` theo `contracts/api-client.md` mục 4 và `research.md` D6: cờ `loggingOut`; chụp `{ accessToken, refreshToken }`; **xóa phiên ở máy trước**; gọi `authApi.logout`; xử lý `401` bằng một lần làm mới + thử lại; đặt `notice` khi chưa xác nhận được. Tạo `frontend/src/features/auth/hooks/useLogout.ts` bọc hàm này và điều hướng về `/` (hoặc `/dang-nhap` nếu đang ở khu cần đăng nhập).
- [ ] T088 [US7] Tạo `frontend/src/features/auth/components/LogoutButton.tsx` (nút phụ "Đăng xuất", vùng bấm 44×44px, khóa khi đang xử lý) và nối vào thanh trên của `CustomerLayout`, `MerchantLayout`, `AdminLayout` (T051) và nút "Đăng xuất" của `ForbiddenPage` (T082); mỗi màn hình vẫn chỉ có **một** hành động chính nổi bật.
- [ ] T089 [US7] Chạy `npm test` cho T086 (xanh) và kiểm tay theo `quickstart.md` mục 4, US7: đăng nhập ở hai trình duyệt A và B, đăng xuất ở A (B vẫn đăng nhập; `refresh_tokens.revoked_at` của phiên A được đặt trong `identity_db`); ở A mở tab mới, tải lại, nhấn quay lại → không còn đăng nhập; A có hai tab, đăng xuất ở tab 1 thì tab 2 cũng về chưa đăng nhập; tắt backend rồi đăng xuất → phiên ở máy vẫn xóa và có thông báo "chưa xác nhận". Ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [ ] T090 [US7] Chụp ảnh giai đoạn B cho đăng xuất theo Quy trình chụp ảnh: `giai-doan-b/thanh-tren-co-dang-xuat-*` (nút "Đăng xuất" ở `CustomerLayout`, `MerchantLayout`, `AdminLayout`) và `giai-doan-b/dang-xuat-chua-xac-nhan-*` (thông báo khi máy chủ lỗi); mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại.

**Checkpoint**: Cả bảy user story hoạt động.

---

## Phase 10: Polish & Cross-Cutting Concerns

**Purpose**: Kiểm toàn bộ, ghi tài liệu, đóng tính năng. Các task tài liệu đặt ở cuối theo bảng "Tài liệu cần sửa cho khớp ĐM-08 phần 2" của plan.md.

- [ ] T091 Chạy toàn bộ kiểm chất lượng ở `frontend/`: `npm run lint`, `npx tsc -b`, `npm test` (mọi test logic xanh), `npm run build`. Sửa tới khi sạch. Không đặt mục tiêu độ phủ; không thêm test giao diện.
- [ ] T092 **Kiểm lại build không lộ trang dev** (lần cuối, sau khi đã có đủ trang): lặp T028 trên `frontend/dist/` hiện tại (chuỗi `thanh-phan`, `DevComponentsPage`, tên mọi quán và món mẫu: không được có kết quả); mở `npm run preview` tại `/dev/thanh-phan` không hiện trang dev. Ghi kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-b/ghi-chu.md`.
- [ ] T093 Kiểm tra bảo mật phía frontend: tìm trong `frontend/src/` mọi chỗ `console.*`, `localStorage.setItem`, `history.pushState`/`navigate(... state ...)`, và URL được dựng: xác nhận không có mật khẩu, access token, refresh token đi vào `console`, URL hoặc trạng thái điều hướng; `localStorage` chỉ có khóa `giaodoan.session.v1`; không có mã giải mã JWT (`atob`, `JSON.parse` trên token) trong mã; không có `Date.now()` dùng để quyết định phiên hay đếm ngược.
- [ ] T094 Chạy toàn bộ `specs/003-giao-dien-xac-thuc/quickstart.md` mục 4 (US1–US7) ở **390px và 1280px** với backend 002 thật; đối chiếu SC-001…SC-010 của `spec.md` và checklist mục 11.4 của `docs/frontend-quy-luat-giao-dien.md` cho từng trang; ghi kết quả và các điểm còn nghi ngờ vào `giai-doan-b/ghi-chu.md`.
- [ ] T095 [P] Cập nhật `docs/phien-ban-cong-nghe.md` mục 6 từ `npm ls --depth=0` thật của `frontend/` (phiên bản thật đã cài, ngày), kèm kết quả `npm audit` cuối cùng (đã ghi ở T005, cập nhật nếu đổi) và xác nhận không có `msw`.
- [ ] T096 [P] Cập nhật `docs/dac-ta-use-case-chi-tiet.md`: dòng 3 (ngày cập nhật) và hàng ĐM-08 ở dòng 70 → ghi **đã chốt hoàn toàn**: access token trong bộ nhớ; refresh token và bản chụp người dùng (`id`, `email`, `fullName`, `roles`) ở `localStorage` (khóa `giaodoan.session.v1`); chuyển hàng khỏi danh sách điểm còn mở sang mục đã chốt.
- [ ] T097 [P] Cập nhật `docs/dac-ta-use-case-chi-tiet-p2.md`: dòng 55 (UC07 bước 5) và dòng 122 (UC08 bước 6): thay "nơi lưu: ĐM-08 / chốt ở tính năng 003" bằng nơi lưu đã chốt.
- [ ] T098 [P] Cập nhật `docs/ke-hoach-do-an-2.md`: mục 2 (công nghệ frontend: thêm React Router, react-hook-form, zod; chưa STOMP) và bảng tiến độ tuần 3 (trạng thái tính năng 003).
- [ ] T099 [P] Cập nhật `CLAUDE.md` mục "Lệnh thường dùng": thêm `cd frontend; npm install`, `npm run dev` (cổng 5173), `npm test`, `npm run build`, `npm run lint`.
- [ ] T100 Cập nhật `docs/tien-do-thiet-ke-csdl.md` (theo `CLAUDE.md`: làm xong tính năng thì ghi tiến độ): thêm mục mới sau mục 11 về tính năng 003 (đã xong gì, quyết định mới P1–P6, hạn chế đã biết ở `quickstart.md` mục 8, kết quả `npm audit`), cập nhật dòng "Cập nhật" đầu tệp và dòng "Còn lại: `003-giao-dien-xac-thuc`" ở mục 1.2.
- [ ] T101 **Hỏi sinh viên trước khi sửa `docs/frontend-quy-luat-giao-dien.md`**: trình bày các chỗ sẽ sửa (mục 1 dòng 20: React Router, react-hook-form, zod đã được đồng ý 2026-11-18, STOMP chưa; mục 1.2 dòng 44: cách lưu token đã chốt; mục 9 điểm 1 (nơi lưu token), điểm 2 (thư viện), điểm 4 (tên tạm `Giao Nhanh` theo P4); xóa các điểm đã chốt khỏi mục 9). **Chỉ sửa tệp này khi sinh viên đồng ý rõ ràng**; không đồng ý thì giữ nguyên và ghi vào `docs/tien-do-thiet-ke-csdl.md` rằng tệp quy luật chưa được cập nhật.
- [ ] T102 Rà soát cuối: `git status` (không có `frontend/node_modules/`, `frontend/dist/`, `.env.local`, `.playwright-mcp/` trong thay đổi), đối chiếu `plan.md` mục "Source Code" với cây `frontend/` thật, xác nhận không đổi `identity-service`, `api-gateway`, `pom.xml`, Dockerfile, Compose. Soạn báo cáo hoàn tất tính năng; **không commit hay push khi sinh viên chưa yêu cầu**; không viết lại lịch sử đã push.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: không phụ thuộc; bắt đầu ngay.
- **Phase 2 (US1, Giai đoạn A)**: phụ thuộc Phase 1. Kết thúc bằng **T032 (cổng dừng)**.
- **Phase 3 (Foundational B)**: phụ thuộc **T032 đã được sinh viên duyệt**; chặn mọi user story B.
- **Phase 4–9 (US2…US7)**: phụ thuộc Phase 3, làm theo thứ tự ưu tiên US2 → US3 → US4 → US5 → US6 → US7.
- **Phase 10 (Polish)**: phụ thuộc các user story mong muốn đã xong.

### User Story Dependencies

- **US1**: sau Phase 1; không phụ thuộc story khác. Là cổng cho cả giai đoạn B.
- **US2 (P1)**: sau Phase 3. Có `GuestOnly` và ba trang giữ chỗ; `/nha-hang/*` và `/quan-tri/*` chưa có chặn vai trò (US6). Tải lại trang chưa giữ phiên (US5).
- **US3 (P1)**: sau Phase 3; dùng `LoginPage` của US2 (thêm đọc trạng thái `registered`), `formErrors.ts` và `schemas.ts` của US2.
- **US4 (P2)**: sau US3 (dùng lại `RegisterForm`, `useRegister`).
- **US5 (P2)**: sau US2 (cần `sessionStore` cơ bản, `GuestOnly`, `NoticeBanner`); hoàn thiện `http.ts` và `sessionStore.ts`.
- **US6 (P2)**: sau US2 và US5 (guard dựa vào các trạng thái phiên đầy đủ).
- **US7 (P2)**: sau US5 (cần làm mới để thử lại lệnh đăng xuất) và US6 (nút "Đăng xuất" ở `ForbiddenPage`).

### Within Each User Story

- Test viết trước và phải thất bại, rồi mới viết mã.
- Schema và hàm thuần → hook → thành phần → trang → đường dẫn → kiểm tay → chụp ảnh.
- Mỗi story xong (kiểm tay + ảnh) trước khi sang story kế.

### Parallel Opportunities

- Phase 1: T006, T007, T008 song song sau T001–T005.
- Phase 2: T010, T011, T012 song song; T013–T017, T020–T023 song song (khác tệp); T018 và T019 sau T015–T017; T024 sau toàn bộ thành phần.
- Phase 3: T039, T041, T042 song song; T034–T038 theo thứ tự (T035 → T036 → T037).
- Test của một story đánh dấu [P] chạy song song (khác tệp): T043–T045; T055–T057; T071–T073.
- Phase 10: T095–T099 song song (khác tệp).

---

## Parallel Example: Phase 2 (Giai đoạn A)

```text
# Sau T009 (theme.css), chạy cùng lúc:
Task: "Tạo frontend/src/lib/format.ts"                       (T011)
Task: "Tạo frontend/src/lib/status.ts"                       (T012)
Task: "Tùy biến frontend/src/components/ui/button.tsx"        (T013)
Task: "Tạo FormField.tsx và PasswordField.tsx"                (T014)
Task: "Tạo frontend/src/components/CountdownTimer.tsx"        (T021)
Task: "Tạo dữ liệu mẫu frontend/src/mocks/"                   (T023)
```

## Parallel Example: User Story 3 (tests)

```text
Task: "Test schemas.register.test.ts"          (T055)
Task: "Test useRegisteredNotice.test.tsx"      (T056, dưới StrictMode)
Task: "Test useRegister.test.tsx"              (T057)
```

---

## Implementation Strategy

### Giai đoạn A trước (bắt buộc)

1. Phase 1: Setup (T001–T008).
2. Phase 2: US1 nền móng (T009–T031).
3. **DỪNG tại T032**: đưa sinh viên ảnh 390px và 1280px, bộ dữ liệu mẫu, ghi chú; sinh viên chỉnh token nếu muốn (chỉ `theme.css`). **Không làm task giai đoạn B trước khi sinh viên duyệt.**

### Giai đoạn B: MVP rồi tăng dần

1. Phase 3: Foundational B (T033–T042).
2. US2 → **dừng kiểm** (MVP: đăng nhập theo vai trò, đủ để demo với tài khoản quản trị có sẵn).
3. US3 → kiểm (đăng ký rồi đăng nhập).
4. US4, US5, US6, US7 theo thứ tự, mỗi story kiểm riêng và có ảnh chụp 390/1280.
5. Phase 10: Polish và tài liệu; tệp `docs/frontend-quy-luat-giao-dien.md` chỉ sửa khi sinh viên đồng ý (T101).

### Quy tắc dừng

- Muốn đổi backend (identity-service, Gateway) → dừng và hỏi sinh viên.
- Muốn thêm trang, màu, thư viện ngoài danh sách → dừng và hỏi.
- Không chạy `/speckit-implement` khi sinh viên chưa yêu cầu.

---

## Notes

- [P] = khác tệp, không phụ thuộc task chưa xong.
- [Story] truy vết task về user story của `spec.md`; Phase 1, Phase 3, Phase 10 không có nhãn story.
- Mọi test chỉ cho logic ở FR-031; không test giao diện, không mục tiêu độ phủ.
- Commit sau mỗi task hoặc nhóm task hợp lý chỉ khi sinh viên yêu cầu; không thêm dòng `Co-Authored-By` hay chữ ký công cụ (xem `CLAUDE.md`).
- Tránh: task mơ hồ, hai task cùng sửa một tệp song song, phụ thuộc chéo giữa story làm mất tính độc lập.
