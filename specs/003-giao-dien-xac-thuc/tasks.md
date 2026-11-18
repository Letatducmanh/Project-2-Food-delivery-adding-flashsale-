---

description: "Danh sách task cho tính năng 003-giao-dien-xac-thuc"
---

# Tasks: Giao diện xác thực

**Input**: Tài liệu thiết kế ở `/specs/003-giao-dien-xac-thuc/` (spec.md đã clarify, plan.md đã duyệt, research.md, data-model.md, contracts/, quickstart.md)

**Prerequisites**: plan.md, spec.md (đủ); sinh viên đã duyệt P1–P6 ngày 2026-11-18 (xem plan.md mục "Quyết định của sinh viên"); báo cáo `/speckit-analyze` đã được áp dụng (các quyết định U3, I2, A1, C1 và các chỉnh sửa kèm theo)

**Tests**: CÓ, nhưng **chỉ cho logic** ở FR-031 (phiên, làm mới một lần, phân biệt `401`, chặn trang, schema form, địa chỉ quay lại nội bộ, khóa gửi trùng, ánh xạ lỗi vào ô, trạng thái điều hướng `registered`, không đặt `from` khi đăng xuất). **Không test giao diện, không đặt mục tiêu độ phủ.** Công cụ (P1, phương án A): Vitest + jsdom + Testing Library, giả lập HTTP bằng **adapter Axios tự viết**, không dùng MSW. Mỗi nhóm test viết trước và phải thấy **thất bại** trước khi viết mã (ngoại lệ: T086 là test hồi quy, xanh ngay vì logic đã có ở Phase 3).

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
- **Kiểm bàn phím** (dùng cho T059, T070, T098): chỉ dùng bàn phím; Tab theo thứ tự hợp lý; Enter gửi form hoặc bấm nút; Space bật/tắt nút hiện mật khẩu; vòng focus 2px luôn thấy ở mọi phần tử tương tác; mọi thao tác của trang làm được không cần chuột.

---

## Phase 1: Setup (Giai đoạn A: khung `frontend/`)

**Purpose**: Dựng khung ứng dụng đúng phiên bản đã tra (`docs/phien-ban-cong-nghe.md` mục 6). Thứ tự cài đặt: research.md D1.

- [X] T001 Tạo khung dự án: chạy ở gốc kho mã `npm create vite@9.3.4 frontend -- --template react-ts` (không dùng `--no-interactive` nếu CLI hỏi; chọn mẫu React + TypeScript). Xóa mã demo của mẫu: `frontend/src/App.tsx`, `frontend/src/App.css`, `frontend/src/assets/`, ảnh mẫu trong `frontend/public/`; giữ `frontend/src/main.tsx`, `frontend/index.html`, các `tsconfig*.json`, `vite.config.ts`, cấu hình `oxlint` của mẫu.
- [X] T002 Cài gói trong `frontend/package.json` (ghim bằng `package-lock.json`, bản theo `docs/phien-ban-cong-nghe.md` mục 6): `npm install tailwindcss @tailwindcss/vite react-router react-hook-form @hookform/resolvers zod axios @tanstack/react-query lucide-react @fontsource/be-vietnam-pro`; dev: `npm install -D vitest jsdom @testing-library/react @testing-library/dom @testing-library/user-event`. **Không** cài `msw`, `@stomp/stompjs`, hay thư viện giao diện nào ngoài shadcn/ui. Chạy `npm ls --depth=0` và so với bảng mục 6; lệch phiên bản thì ghi lại, không tự đổi.
- [X] T003 Cấu hình `frontend/vite.config.ts`: **import `defineConfig` từ `vitest/config` (không phải từ `vite`)** vì khối `test` không có trong kiểu của `vite` (đã chạy thử với Vitest 5.1.0 và Vite 8.3.8: `defineConfig` từ `vite` báo `TS2769 'test' does not exist in type 'UserConfigExport'`); plugin `react()` và `tailwindcss()`, `resolve.alias` `@` → `src` bằng `path.resolve(import.meta.dirname, './src')`, `server: { port: 5173, strictPort: true }`, khối `test: { environment: 'jsdom', setupFiles: ['./src/test/setup.ts'] }`. `frontend/tsconfig.json` và `frontend/tsconfig.app.json` thêm `compilerOptions.paths` `{ "@/*": ["./src/*"] }` (**không** thêm `baseUrl`); thêm script `"test": "vitest run"` vào `frontend/package.json`. Tạo tệp rỗng hợp lệ `frontend/src/test/setup.ts` (nội dung thật ở T035). Chạy `npx tsc -b` để xác nhận cấu hình (phải đạt, không lỗi `TS2769`).
- [X] T004 Cài shadcn/ui: **trước tiên ghi đè `frontend/src/index.css`** cho chỉ còn `@import "tailwindcss";` (xóa toàn bộ CSS mẫu của Vite); chạy `npx shadcn@4.23.0 init -b radix -p nova -y --no-monorepo --no-pointer --no-rtl` (bắt buộc có `-p nova`, thiếu thì CLI treo chờ chọn), rồi `npx shadcn@4.23.0 add button input label badge card alert alert-dialog skeleton textarea -y` (thêm `textarea` cho ô lý do của hộp thoại xác nhận). Kiểm `frontend/components.json` có `style: radix-nova`, `iconLibrary: lucide`. Gỡ `@fontsource-variable/geist` khỏi `package.json` và dòng `@import` của nó (font sẽ do T009 khai báo). Sau `init`, mở lại `frontend/src/index.css`: chỉ giữ các dòng `@import` cần thiết (`tailwindcss`, `tw-animate-css`, `shadcn/tailwind.css` nếu `init` sinh ra); các khối biến màu do `init` sinh được T009 chuyển và thay bằng token trong `theme.css`.
- [X] T005 Xử lý P5 trong `frontend/package.json`: chuyển `shadcn` sang `devDependencies` (`npm uninstall shadcn && npm install -D shadcn@4.23.0`); chấp nhận gói `cn` 0.5.2 (đã kiểm: do `shadcn-ui` phát hành). Chạy `npm audit` **sau khi chuyển**; ghi kết quả (số lỗ hổng theo mức, gói liên quan, và liệu còn trong `dependencies` không) vào `docs/phien-ban-cong-nghe.md` mục 6. **Không** chạy `npm audit fix --force` (đòi hạ Vite xuống 6). Chạy lại `npm run build` để chắc việc chuyển không làm hỏng build.
- [X] T006 [P] Cập nhật `frontend/index.html`: `<html lang="vi">`, `<title>` dùng tên tạm `Giao Nhanh`, `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content">` (đúng `contracts/design-tokens.md` mục 5), bỏ biểu tượng mẫu của Vite.
- [X] T007 [P] Tạo `frontend/.env.example` chỉ chứa `VITE_API_BASE_URL=http://localhost:8080` (kèm một dòng chú thích tiếng Việt; không bí mật) và `frontend/README.md` (cách chạy: `npm install`, sao `.env.example` thành `.env.local`, `npm run dev`, `npm test`, `npm run build`; mở bằng `http://localhost:5173`, không dùng `127.0.0.1`; cách chụp ảnh; liên kết tới `specs/003-giao-dien-xac-thuc/quickstart.md`).
- [X] T008 [P] Cập nhật `.gitignore` ở gốc kho mã: thêm `frontend/node_modules/`, `frontend/dist/`, `frontend/.env.local`, `.playwright-mcp/`. Xác nhận `git status` không liệt kê `frontend/node_modules/` hay `.playwright-mcp/`.

**Checkpoint**: `cd frontend; npm run build` đạt trên khung rỗng; `npx tsc -b` đạt; `npm run dev` mở được ở `http://localhost:5173`.

---

## Phase 2: User Story 1 - Nền móng giao diện được sinh viên duyệt bằng ảnh chụp (Priority: P1, Giai đoạn A) 🎯

**Goal**: Theme một nơi, 8 thành phần cốt lõi + thành phần hỗ trợ, trang dev `/dev/thanh-phan` hiển thị mọi thành phần ở mọi trạng thái bằng dữ liệu mẫu thật; trang dev không lọt vào bản build; ảnh chụp 390px và 1280px cho sinh viên duyệt.

**Independent Test**: `npm run dev` rồi mở `/dev/thanh-phan`; `npm run build` rồi kiểm `dist/` không có trang dev (T028); có ảnh chụp thật ở hai kích thước (T030, T031).

### Theme và tiện ích dùng chung

- [X] T009 [US1] Viết `frontend/src/styles/theme.css` (nơi **duy nhất** chứa giá trị thiết kế; `frontend/src/index.css` chỉ `@import` Tailwind, `tw-animate-css`, `shadcn/tailwind.css` nếu cần, và `./styles/theme.css`): khai báo biến theme đúng `contracts/design-tokens.md` mục 3 (màu `brand #EE4D2D`, `action #D1361A`, `action-hover #B82E15`, `action-tint #FEF1ED`, `flash #B1180F`, `flash-surface #1F1A17`, `background #F9FAFB`, `surface #FFFFFF`, `foreground #1F2328`, `foreground-muted #5B6270`, `placeholder #6B7280`, `border #E5E7EB`, `border-input #868C98`, `ring #EE4D2D`, `destructive #B42318`), sáu tông trạng thái (mục 6: warning, info-light, info, success, neutral, danger với cặp nền/chữ đã ghi), thang chữ `text-xs … text-3xl` (mục 2), bo góc thẻ/hộp thoại 12px, nút/ô nhập 8px, huy hiệu 6px (mục 4), bóng hộp thoại `0 4px 16px rgb(0 0 0 / 0.08)`, `color-scheme: light`. Nạp font bằng gói: `@fontsource/be-vietnam-pro/latin-{400,500,600,700}.css` và `vietnamese-{400,500,600,700}.css`; `font-family` Be Vietnam Pro rồi `system-ui, "Segoe UI", Roboto, sans-serif`; `font-variant-numeric: tabular-nums` cho lớp giá và đếm ngược. **Xóa** mọi khối `.dark` và `@custom-variant dark` do shadcn sinh ra; ánh xạ biến shadcn (`--primary` → `action`, `--ring` → `ring`…) về token. Thêm `@media (prefers-reduced-motion: reduce)` tắt hoạt ảnh và chuyển tiếp; thêm lớp tiện ích `.sticky-bottom-bar` (`position: sticky; bottom: 0; padding-bottom: max(12px, env(safe-area-inset-bottom))`, nền `surface`, viền trên `border`) và nền thân trang `min-height: 100dvh`. Không gradient, không `#hex` nào ở ngoài tệp này. **Từ khi sinh viên duyệt, tệp này là nguồn chuẩn của giá trị thiết kế** (xem T033).
- [X] T010 [P] [US1] Tạo `frontend/src/lib/constants.ts` với `export const BRAND_NAME = "Giao Nhanh"` (P4: tên tạm, một nơi duy nhất); `frontend/index.html` giữ tiêu đề `Giao Nhanh` (ghi chú trong `constants.ts` rằng hai nơi phải đồng bộ khi đổi tên).
- [X] T011 [P] [US1] Tạo `frontend/src/lib/format.ts`: `formatMoney(amountDong: number)` dùng `Intl.NumberFormat('vi-VN')` ra dạng `45.000₫` (số nguyên đồng, không bao giờ có phần thập phân); `formatDateTime(isoUtc: string)` ra `dd/MM/yyyy HH:mm` theo múi giờ `Asia/Ho_Chi_Minh`; `formatRating(score: number, count: number)` ra `4,5 (120)` (một chữ số thập phân, dấu phẩy).
- [X] T012 [P] [US1] Tạo `frontend/src/lib/status.ts`: một bản đồ duy nhất cho **24 nhãn** trạng thái đúng `contracts/design-tokens.md` mục 6 (đơn 7: `PENDING_PAYMENT` Chờ thanh toán/warning, `PENDING_CONFIRMATION` Chờ quán xác nhận/warning, `CONFIRMED` Quán đã xác nhận/info-light, `PREPARING` Đang chuẩn bị/info-light, `DELIVERING` Đang giao/info, `COMPLETED` Hoàn tất/success, `CANCELLED` Đã hủy/**neutral** (P6); duyệt 4; đăng ký Flash Sale 4; phiên Flash Sale 4; thanh toán 5) và `CANCEL_REASON_LABELS` 5 lý do hủy (`CUSTOMER_CANCELLED` "Bạn đã hủy đơn", `RESTAURANT_REJECTED` "Quán đã từ chối đơn", `PAYMENT_FAILED` "Thanh toán thất bại", `PAYMENT_TIMEOUT` "Quá hạn thanh toán", `CONFIRMATION_TIMEOUT` "Quán không xác nhận kịp"). Giá trị khóa đúng như trong cơ sở dữ liệu. **Tệp này là nguồn chuẩn của ánh xạ nhãn và tông màu** (mục 6 của file quy luật chưa có cột tông).

### Thành phần cốt lõi (tám) và hỗ trợ

- [X] T013 [P] [US1] Tùy biến `frontend/src/components/ui/button.tsx` (từ shadcn) theo `contracts/design-tokens.md` mục 4 và 10: biến thể chính (nền `action`, chữ trắng 4,94:1), phụ (viền), liên kết/chữ, nguy hiểm (`destructive`); cỡ mặc định cao 44px, `lg` 48px, `sm` 36px (chỉ khu chủ nhà hàng/quản trị trên máy tính); chữ 16px/24 trọng lượng 600; đệm ngang 16px; vùng bấm tối thiểu 44×44px; prop `loading` (biểu tượng xoay `lucide-react` `Loader2` + chữ "Đang xử lý…", tự khóa nút); trạng thái focus (vòng 2px `ring`, cách 2px) và khóa.
- [X] T014 [P] [US1] Tùy biến `frontend/src/components/ui/input.tsx` và `frontend/src/components/ui/label.tsx`; tạo `frontend/src/components/FormField.tsx` (nhãn 14px trọng lượng 500 cách ô 8px, ô cao 44px, chữ 16px, viền 1px `border-input`, đệm ngang 12px, thông báo lỗi 14px màu `destructive` dưới đúng ô với `role="alert"`, `aria-invalid`, `aria-describedby`) và `frontend/src/components/PasswordField.tsx` (nút hiện/ẩn mật khẩu dùng `Eye`/`EyeOff`, `aria-pressed`, `aria-label` "Hiện mật khẩu"/"Ẩn mật khẩu", vùng bấm 44×44px, thao tác được bằng bàn phím). Trạng thái: trống, gợi ý, đã nhập, focus, lỗi, khóa.
- [X] T015 [US1] Tạo `frontend/src/components/PriceTag.tsx` (prop `amount`, `originalAmount?`, `size: 'sm' | 'lg'`; **sau T011**, dùng `formatMoney`): giá thường `text-lg` 700; giá giảm = giá sale `text-xl` 700 màu `flash` + giá gốc `text-xs` xám gạch ngang + phần trăm giảm. **Phần trăm giảm chỉ để hiển thị** (làm tròn xuống từ hai số máy chủ trả về), không dùng để quyết định hay tính số tiền phải trả; giao diện không tính tiền, tồn kho hay hạn mức (FR-026; các tính năng sau nên nhận phần trăm từ máy chủ nếu có).
- [X] T016 [US1] Tùy biến `frontend/src/components/ui/badge.tsx` và tạo `frontend/src/components/StatusBadge.tsx` (**sau T012 và T013**; prop `domain` và `value`, tra `frontend/src/lib/status.ts`, tông màu theo sáu tông ở theme; chữ 14px; bo 6px); giá trị lạ hiển thị nguyên chuỗi với tông `neutral`, không báo lỗi.
- [X] T017 [P] [US1] Tạo `frontend/src/components/ImageWithFallback.tsx`: thẻ `<img>` có `alt` bắt buộc, `loading="lazy"`, khi lỗi hoặc thiếu `src` hiện khung trung tính (nền `#F3F4F6` qua biến theme, biểu tượng chén đĩa `UtensilsCrossed` của `lucide-react`), kích thước giữ nguyên (không nhảy bố cục).
- [X] T018 [US1] Tạo `frontend/src/components/DishCard.tsx` (hàng món: ảnh vuông 80–96px bên phải, tên `text-lg` 600 tối đa 2 dòng `line-clamp-2`, mô tả `text-sm` xám tối đa 2 dòng, `PriceTag`; cao hàng 96–120px; đệm trong 12px, khoảng giữa thẻ 8px) với các trạng thái: thường, tên rất dài, đang giảm giá, hết món (làm mờ, khóa tương tác, nhãn "Hết món"), mô tả dài. Dùng `ImageWithFallback` (T017) và `PriceTag` (T015).
- [X] T019 [US1] Tạo `frontend/src/components/RestaurantCard.tsx` (ảnh trái, tên, loại hình 1–2, điểm sao `formatRating`, phí giao; phí 0₫ hiện "Miễn phí giao"; chưa có đánh giá hiện "Chưa có đánh giá"; quán tạm ngưng làm mờ kèm "Quán đang nghỉ"; tên rất dài cắt 2 dòng; ảnh dùng `ImageWithFallback`; cao 96–120px; đệm trong 12px) — màn đầu 390px phải thấy ít nhất 2 thẻ đầy đủ.
- [X] T020 [P] [US1] Tạo `frontend/src/components/PageSkeleton.tsx` (dùng `skeleton` của shadcn, nhấp nháy độ mờ 1,5 giây, không shimmer ngang), `frontend/src/components/ErrorState.tsx` (thông báo lỗi nói rõ chuyện gì xảy ra + nút "Thử lại"; prop `onRetry`, `message`, `traceId?` hiển thị nhỏ) và tùy biến `frontend/src/components/ui/alert.tsx` (biến thể lỗi `role="alert"`, thông tin, thành công theo `action-tint`).
- [X] T021 [US1] Tạo `frontend/src/components/ConfirmDialog.tsx` trên `frontend/src/components/ui/alert-dialog.tsx` (**sau T013 và T020**): props `title`, `description`, `confirmLabel`, `reasonRequired?`, `pending?`, `error?`; có ô lý do (`textarea`) bắt buộc khi `reasonRequired` (nút xác nhận khóa tới khi nhập), trạng thái đang gửi (nút `loading`), hiển thị lỗi từ máy chủ trong `Alert`; bo 12px, bóng nhẹ duy nhất ở token; hoạt ảnh mờ dần 150ms.
- [X] T022 [P] [US1] Tạo `frontend/src/components/CountdownTimer.tsx` và hook `frontend/src/components/useCountdown.ts`: nhận `expiresAt` (ISO UTC) và `serverNow` (ISO UTC) từ máy chủ; ghi `performance.now()` lúc nhận làm mốc, còn lại = `expiresAt − (serverNow + (performance.now() − mốc))`; **không bao giờ** dùng `Date.now()` hay giờ máy khách. Hai kiểu: viên tối Flash Sale (`flash-surface`, chữ số trắng 24px/700 tabular) và dòng chữ thường; năm trạng thái đúng `contracts/design-tokens.md` mục 7: chờ đồng bộ (`--:--` khung xương), đang chạy (`mm:ss`, hoặc `hh:mm:ss` khi ≥1 giờ), sắp hết (≤60 giây, chữ "Sắp hết" kèm đổi màu, không dựa màu một mình), đã hết hạn ("Đã hết hạn" tĩnh), lỗi đồng bộ (`--:--` kèm "Không tải được giờ"). Không hoạt ảnh.
- [X] T023 [P] [US1] Tạo dữ liệu mẫu có kiểu cho trang dev: `frontend/src/mocks/types.ts` (kiểu `MockRestaurant`, `MockDish`), `frontend/src/mocks/restaurants.ts` (4–6 quán, tên tự đặt nghe như quán thật, **không dùng tên thương hiệu có thật**; phủ: tên rất dài, quán tạm ngưng, quán chưa có đánh giá, quán 1 loại hình và quán 2 loại hình, phí giao 0₫ và 25.000₫, điểm 3,8–4,9) và `frontend/src/mocks/dishes.ts` (vài món mỗi quán, tên món tiếng Việt thật, giá bội số của 1.000₫ trong 15.000₫–150.000₫, có món tên rất dài, món hết, món đang giảm giá). Không ảnh ngoài; khung ảnh trung tính. Mọi dữ liệu chỉ được import từ `frontend/src/dev/`.

### Trang dev và điều hướng tối thiểu

- [X] T024 [US1] Tạo `frontend/src/dev/DevComponentsPage.tsx` hiển thị **mọi thành phần ở mọi trạng thái** theo `contracts/design-tokens.md` mục 10: nút (4 biến thể × bình thường/di chuột/focus/đang xử lý/khóa × 3 cỡ), ô nhập và `PasswordField` (trống, gợi ý, đã nhập, focus, lỗi, khóa), `PriceTag` (thường, giảm giá, hai cỡ), **bảng đủ 24 nhãn trạng thái** theo 5 nhóm của `status.ts` + 5 dòng lý do hủy dạng chữ thường, `DishCard` và `RestaurantCard` (mọi trạng thái từ dữ liệu mẫu T023), `ConfirmDialog` (không lý do, có lý do bắt buộc, đang gửi, có lỗi), `CountdownTimer` (5 trạng thái × 2 kiểu), `PageSkeleton`, `ErrorState`, `Alert`, và một ví dụ `.sticky-bottom-bar`. Văn bản tiếng Việt, không "Lorem ipsum". Bố cục điện thoại trước.
- [X] T025 [US1] Tạo khung chạy tối thiểu: `frontend/src/main.tsx` (render trong `<StrictMode>`, import `./index.css`), `frontend/src/app/router.tsx` (dùng `createBrowserRouter` từ `react-router`; chỉ thêm đường `/dev/thanh-phan` **khi `import.meta.env.DEV` là `true`**, trang nạp bằng `import()` động ngay trong nhánh đó để Vite loại khỏi bản build; chưa có đường nào khác ở giai đoạn A), và dùng `RouterProvider` từ `react-router/dom`. Không import `src/dev/` hay `src/mocks/` ở bất kỳ chỗ nào ngoài nhánh `DEV`.

### Kiểm tra giai đoạn A

- [X] T026 [US1] Chạy `cd frontend; npm run lint; npx tsc -b; npm run build` và sửa tới khi đạt cả ba. Chạy `npm run dev`, mở `http://localhost:5173/dev/thanh-phan`, xác nhận không có lỗi ở console của trình duyệt.
- [X] T027 [US1] Kiểm tra không có mã màu tùy ý: tìm trong các thư mục `frontend/src/components/`, `frontend/src/dev/`, `frontend/src/layouts/`, `frontend/src/features/` **mà đang tồn tại tại thời điểm này** (ở giai đoạn A chỉ có `components/` và `dev/`; `layouts/` và `features/` chưa được tạo nên **không quét và không báo lỗi đường dẫn**: lọc trước bằng `$dirs = 'frontend\src\components','frontend\src\dev','frontend\src\layouts','frontend\src\features' | Where-Object { Test-Path $_ }` rồi `Get-ChildItem $dirs -Recurse -File | Select-String …`; T094 lặp lại phép quét này khi đủ thư mục) các **giá trị màu** `#` theo sau bởi đúng 3, 4, 6 hoặc 8 ký tự thập lục phân (ví dụ `#fff`, `#EE4D2D`, `#12345678`) **nằm trong chuỗi, thuộc tính style hay lớp Tailwind dạng `[#...]`**, và mọi `rgb(`/`hsl(`/`oklch(`; chỉ được xuất hiện trong `frontend/src/styles/theme.css`. **Loại trừ khỏi kết quả** mọi `href="#..."` và neo/id/liên kết dạng `#ten-muc` (không phải màu). Kiểm không còn `.dark`, `dark:` hay gradient. Sửa mọi chỗ vi phạm.
- [X] T028 [US1] **Kiểm build không lộ trang dev** (yêu cầu của sinh viên). Chạy `cd frontend; npm run build`, rồi quét **mọi tệp** trong `frontend/dist/` bằng `Get-ChildItem … | Select-String` (**không** dùng `Select-String -Recurse`: tham số này không tồn tại, và `-Path <thư mục>` không quét nội dung mà cũng không báo lỗi nên cho kết quả rỗng giả): (1) **đối chứng**: `Get-ChildItem frontend\dist -Recurse -File | Select-String -Pattern 'Giao Nhanh' -SimpleMatch` **phải có kết quả** (tiêu đề trong `index.html`); không có nghĩa là lệnh quét sai, dừng và sửa; (2) `Get-ChildItem frontend\dist -Recurse -File | Select-String -Pattern 'thanh-phan','DevComponentsPage' -SimpleMatch` **không được có kết quả**; (3) lặp lệnh quét cho **tên của từng quán và từng món** trong `frontend/src/mocks/restaurants.ts` và `dishes.ts` (đọc tệp mock để lấy danh sách chính xác): **không được có kết quả**. Rồi `npm run preview`, mở `/dev/thanh-phan`: không hiện trang dev (React Router trả trang 404 mặc định). Ghi lệnh đã chạy và kết quả (cả đối chứng) vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.
- [X] T029 [US1] Kiểm tương phản của token đã dùng: đối chiếu từng cặp chữ/nền thực dùng trong thành phần với bảng ở `contracts/design-tokens.md` mục 3 và 6 (nút chính trắng trên `action` ≥4,5:1; chữ phụ ≥4,5:1; viền ô nhập ≥3:1) bằng công thức độ sáng tương đối WCAG; ghi bảng kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.

### Ảnh chụp giai đoạn A và cổng dừng

- [X] T030 [US1] Chụp ảnh giai đoạn A theo **Quy trình chụp ảnh** ở đầu tệp này: `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/trang-dev-390.png` và `trang-dev-1280.png` (chụp toàn trang; nếu trang dài, chụp thêm từng khu vực thành phần: `nut`, `o-nhap`, `gia`, `nhan-trang-thai`, `the-mon`, `the-quan`, `hop-thoai`, `dem-nguoc`, mỗi khu một cặp 390/1280). **Mở xem từng ảnh**, ghi ít nhất 3 điểm chưa tốt tự tìm được (theo mục 11.4: thứ tự thị giác, mật độ, chữ và giá, khoảng trắng, màu, nhất quán, dấu hiệu "rác AI") vào `ghi-chu.md`, sửa, chụp lại, ghi điều đã sửa và điều còn nghi ngờ. Ghi rõ nếu không chụp được và nhờ sinh viên gửi ảnh.
- [X] T031 [US1] Rà soát lần cuối giai đoạn A: đối chiếu trang dev với bảng 10 mục của `contracts/design-tokens.md` (đủ trạng thái? đủ 24 nhãn + 5 lý do hủy? đủ 5 trạng thái đếm ngược × 2 kiểu?), đối chiếu `plan.md` mục "Giai đoạn A", và soạn **báo cáo giai đoạn A** (ảnh, những gì đã sửa, những gì còn nghi ngờ, bộ dữ liệu mẫu để sinh viên duyệt, ghi chú về safe-area không mô phỏng được trên Chromium máy tính). Không tuyên bố "đã đẹp" khi chưa có ảnh thật. Lưu báo cáo ở `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md`.
- [X] T032 [US1] **DỪNG: chụp ảnh 390px và 1280px, đưa sinh viên duyệt; không làm task nào của giai đoạn B (từ Phase 3 trở đi) trước khi sinh viên duyệt.** Đưa sinh viên: ảnh `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/*.png`, `ghi-chu.md`, bộ dữ liệu mẫu `frontend/src/mocks/`, và cách tự mở xem (`npm run dev` rồi `http://localhost:5173/dev/thanh-phan`). Sinh viên có thể chỉnh token sau khi xem ảnh (P2): mọi chỉnh sửa chỉ đụng `frontend/src/styles/theme.css`; làm lại T030–T031 cho tới khi sinh viên duyệt. **Task này hoàn tất khi và chỉ khi sinh viên nói đã duyệt.**

**Checkpoint (CỔNG DUYỆT)**: Giai đoạn A xong và được sinh viên duyệt. Phase 3 trở đi **bị khóa** cho tới lúc này.

---

## Phase 3: Foundational giai đoạn B (Blocking Prerequisites)

**Purpose**: Hạ tầng dùng chung cho mọi trang xác thực, gồm cả bộ chặn trang và trang trạng thái (để US2 dùng luôn, không có khoảng hở bảo vệ). **Chỉ bắt đầu sau T032 (sinh viên đã duyệt).**

**⚠️ CRITICAL**: Không user story B nào bắt đầu trước khi xong phase này.

- [X] T033 **Đồng bộ `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` với `frontend/src/styles/theme.css`** sau khi sinh viên duyệt (và sau mọi chỉnh sửa token ở T032): đối chiếu từng giá trị màu, thang chữ, bo góc, khoảng cách, kích thước điều khiển, tông trạng thái; sửa `design-tokens.md` cho đúng với `theme.css` (không sửa ngược `theme.css` trừ khi sinh viên yêu cầu); tính lại tỷ lệ tương phản của mọi cặp đã đổi bằng công thức WCAG; ghi ở đầu `design-tokens.md` ngày đồng bộ và câu "nguồn chuẩn của giá trị là `frontend/src/styles/theme.css`". Không sửa `docs/frontend-quy-luat-giao-dien.md` ở task này (xem T105).
- [X] T034 Tạo `frontend/src/lib/env.ts`: đọc `import.meta.env.VITE_API_BASE_URL`; thiếu hoặc không phải URL hợp lệ (`new URL`) thì ném lỗi cấu hình rõ ràng bằng tiếng Việt ("Thiếu hoặc sai cấu hình VITE_API_BASE_URL…") để `main.tsx` hiển thị màn hình lỗi cấu hình (dùng `ErrorState`), không im lặng. Thêm `frontend/src/vite-env.d.ts` khai báo kiểu `ImportMetaEnv` cho biến này nếu mẫu chưa có.
- [X] T035 Điền `frontend/src/test/setup.ts` (dọn DOM của Testing Library sau mỗi test, `localStorage.clear()` trước mỗi test, khôi phục timer) và tạo **adapter Axios giả lập tự viết** `frontend/src/test/mockAdapter.ts`: hàm tạo adapter nhận danh sách kịch bản `{ method, url, respond(config) → { status, data } | lỗi mạng | trễ ms }`, ghi lại mọi yêu cầu đã gọi (phương thức, URL, header `Authorization`, thân) để test đếm số lần gọi `/auth/refresh`; trả lỗi theo cấu trúc phản hồi của Axios (`AxiosError` với `response`). **Không dùng MSW.**
- [X] T036 Tạo `frontend/src/lib/errors.ts` và test trước `frontend/src/lib/errors.test.ts`: kiểu `ApiError` (`kind: 'network' | 'timeout' | 'http'`, `status?`, `code?`, `message`, `fieldErrors`, `traceId?`) đúng `data-model.md` mục 4; `normalizeAxiosError(error)`; `messageFor(error)` theo **bảng mục 5 của `contracts/api-client.md`**: 400 `VALIDATION_ERROR` dùng `message` từng `errors[]`; 409 `CONFLICT` dùng "Email đã được dùng"/"Số điện thoại đã được dùng" của máy chủ; 401 `INVALID_CREDENTIALS` "Email hoặc mật khẩu không đúng"; 403 `ACCOUNT_LOCKED` "Tài khoản đã bị khóa"; 401 `UNAUTHENTICATED` (do Gateway) và 401/400 `INVALID_REFRESH_TOKEN` "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"; 429 "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"; 500/502/503/504 "Hệ thống đang bận, vui lòng thử lại sau" kèm `traceId`; mất mạng "Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại"; quá hạn 15 giây "Hệ thống phản hồi quá chậm. Vui lòng thử lại"; còn lại "Đã xảy ra lỗi, vui lòng thử lại" kèm `traceId`. Test phủ từng dòng của bảng, và khẳng định không nhánh nào trả chuỗi rỗng (SC-003).
- [X] T037 Tạo `frontend/src/lib/http.ts`: **một** instance Axios duy nhất (`baseURL` từ `env.ts`, `timeout` 15000 ms, JSON UTF-8), hàm `installAuthInterceptors({ getAccessToken, refresh?, expire? })` (`refresh` và `expire` là tùy chọn, chỉ được truyền ở T081; ở bước này chỉ gắn `Authorization: Bearer <token>` khi có token và yêu cầu không mang cờ `skipAuthRefresh`) và chuẩn hóa mọi lỗi thành `ApiError` (T036). `http.ts` **không import** `sessionStore` (tránh vòng import); `main.tsx` nối hai bên ở T041. Không có instance Axios thứ hai trong toàn dự án.
- [X] T038 Tạo `frontend/src/features/auth/api/authApi.ts`: `registerCustomer(body)` (`POST /api/identity-service/auth/register/customer`), `registerMerchant(body)` (`.../auth/register/merchant`), `login(body)` (`.../auth/login`), `refresh(refreshToken)` (`.../auth/refresh`, thân `{ refreshToken }`), `logout({ accessToken, refreshToken })` (`.../auth/logout`, thân `{ refreshToken }`, header `Authorization` tự đặt, mã mong đợi `204`); ba hàm đăng ký/đăng nhập/làm mới mang cờ `skipAuthRefresh: true` và **không** gắn `Authorization`. Kiểu phản hồi theo `specs/002-tai-khoan/contracts/identity-api.md`; chỉ dùng `accessToken`, `refreshToken`, `user` (không dùng `expiresIn`).
- [X] T039 Tạo `frontend/src/features/auth/session/sessionStore.ts` (phần cơ bản; khôi phục, làm mới, đồng bộ tab thêm ở US5; đăng xuất ở US7): kho trạng thái dùng được với `useSyncExternalStore` (`getState`, `subscribe`); trạng thái `SessionStatus` đủ bốn giá trị của `data-model.md` mục 3 (`restoring`, `authenticated`, `anonymous`, `restore-failed`) nhưng ở bước này khởi tạo là `anonymous`; trạng thái có thêm cờ `loggingOut: boolean` (mặc định `false`; `data-model.md` mục 2) để `RequireAuth` đọc được; `getAccessToken()` (trả access token trong bộ nhớ hoặc `null`; dùng ở T041), `setSession(loginResponse)` (access token **chỉ trong biến bộ nhớ của mô-đun**; ghi `localStorage` khóa `giaodoan.session.v1` giá trị `{ v: 1, refreshToken, user: { id, email, fullName, roles } }`; đặt `loggingOut = false`); `clearSession()` xóa cả hai; `readStoredRecord()` kiểm bằng zod: JSON hỏng, thiếu trường, sai kiểu hoặc `v` lạ → xóa bản ghi và coi như chưa đăng nhập; `notice` (một thông báo hiển thị một lần: `setNotice`, `consumeNotice`); xuất `retryRestore()` là **stub không làm gì** (thay bằng bản thật ở T080). Không ghi mật khẩu, không ghi access token vào `localStorage`.
- [X] T040 [P] Tạo `frontend/src/features/auth/roles.ts` và `frontend/src/features/auth/redirect.ts`, kèm test trước `frontend/src/features/auth/roles.test.ts` và `frontend/src/features/auth/redirect.test.ts`: `homeFor(roles)` theo thứ tự ưu tiên `ADMIN` → `MERCHANT` → `CUSTOMER` (`/quan-tri/tong-quan`, `/nha-hang/ho-so`, `/`; **không vai trò nào biết → `/`**, người dùng đó xem `/` như người đã đăng nhập), `canAccess(path, roles)` (dưới `/nha-hang` cần `MERCHANT`, dưới `/quan-tri` cần `ADMIN`, còn lại ai cũng vào), `isGuardedPath(path)` (đường dưới `/nha-hang` hoặc `/quan-tri`), `postLogoutDestination(pathname)` (đang ở đường guarded → `/dang-nhap` **không kèm `from`**; ngược lại → ở lại `pathname` hiện tại, tức `/` cho trang chủ; theo `spec.md` US7 kịch bản 1), `isSafeInternalPath(path)` (**chỉ nhận đường dẫn nội bộ**: bắt đầu bằng đúng một `/`; từ chối `//`, `/\`, mọi lược đồ như `http:`/`javascript:`, ký tự điều khiển; không bao giờ trả về `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`), và `resolveAfterLogin(from, roles)` (kết hợp ba kiểm tra, sai thì `homeFor(roles)`). Test: đường ngoài tên miền khác, `//evil.com`, `/\evil`, `javascript:alert(1)`, quay lại trang cần vai trò mà người dùng không có, người dùng không có vai trò nào biết (`homeFor([])` → `/`), `postLogoutDestination` cho `/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`.
- [X] T041 Tạo `frontend/src/app/providers.tsx` (`QueryClientProvider` của TanStack Query; hook `frontend/src/features/auth/hooks/useSession.ts` đọc kho phiên bằng `useSyncExternalStore`) và nối `frontend/src/main.tsx`: đọc cấu hình bằng `env.ts` (lỗi cấu hình → màn hình `ErrorState`), gọi `installAuthInterceptors({ getAccessToken })` **chỉ với `getAccessToken` của `sessionStore` (T039)**; `refresh` và `expire` chưa tồn tại ở bước này, được nối thêm ở T081, render `<StrictMode><Providers><RouterProvider/></Providers></StrictMode>`.
- [X] T042 [P] Tạo `frontend/src/layouts/AuthLayout.tsx`: một cột giữa, rộng tối đa 420px, logo chữ `BRAND_NAME` (`frontend/src/lib/constants.ts`), khối form viền mảnh **không bóng đậm**, chỗ cho liên kết chuyển trang và `NoticeBanner`; `min-h-dvh`; form xác thực **không** dính đáy; bố cục điện thoại trước.
- [X] T043 Tạo (**sau T041**, vì đọc `notice` qua `useSession`) `frontend/src/components/NoticeBanner.tsx`: hiển thị `notice` của kho phiên bằng `Alert` (thành công hoặc thông tin hoặc lỗi), nút đóng, xóa sau khi đã hiển thị một lần.
- [X] T044 Tạo (**sau T041**, vì đọc người dùng qua `useSession`) khung trang tối giản `frontend/src/layouts/CustomerLayout.tsx`, `frontend/src/layouts/MerchantLayout.tsx`, `frontend/src/layouts/AdminLayout.tsx` (thanh trên + nội dung, `min-h-dvh`, chưa thanh tab dưới hay thanh bên). **T044 là nơi duy nhất định nghĩa thanh trên của `/`** (T057 chỉ làm phần nội dung trang chủ): thanh trên của `CustomerLayout`: chưa đăng nhập → "Đăng nhập", "Đăng ký"; đã đăng nhập (kể cả người dùng không có vai trò nào biết) → tên người dùng cắt gọn (nút "Đăng xuất" thêm ở T091), không vỡ bố cục ở 390px. Thanh trên của `MerchantLayout` và `AdminLayout`: tên cắt gọn và vai trò. **Mọi chỗ đọc người dùng phải an toàn khi `user == null`** (không truy cập thuộc tính của `null`). **Nút "Đăng xuất" chưa có ở các khung này: chỉ có từ T091 (US7).**
- [X] T045 [P] Test trước `frontend/src/app/guards/decideAccess.test.ts` cho hàm thuần `decideAccess({ status, roles, requiredRole, loggingOut })` (T046): `restoring` → `wait`; `restore-failed` → `error`; `anonymous` và `loggingOut = false` → `login` (kèm `from`); **`anonymous` và `loggingOut = true` → `login` KHÔNG kèm `from`** (vừa bấm "Đăng xuất"); `authenticated` thiếu vai trò → `forbidden` (hiển thị tại chỗ, **không** chuyển hướng); đủ vai trò → `allow`; tài khoản không có vai trò nào biết → `forbidden` ở `/nha-hang` và `/quan-tri`.
- [X] T046 (**sau T039, T040, T041 và T045**) Tạo `frontend/src/app/guards/decideAccess.ts` (hàm thuần theo T045), `frontend/src/app/guards/RequireAuth.tsx` (`restoring` → `PageSkeleton`; `restore-failed` → `ErrorState` + "Thử lại" gọi `retryRestore`; `anonymous` → `<Navigate to="/dang-nhap" … replace />` với `state={{ from: { pathname, search, hash } }}`, **trừ khi `loggingOut` đang bật thì KHÔNG đặt `from`**) và `frontend/src/app/guards/RequireRole.tsx` (sai vai trò → hiển thị `ForbiddenPage` **tại đường dẫn đang mở**, không chuyển hướng; lưu ý đây chỉ để trải nghiệm, bảo mật thật do Gateway và service).
- [X] T047 (**sau T040, T041 và T044**) Tạo `frontend/src/app/pages/ForbiddenPage.tsx` ("Bạn không có quyền vào trang này", nút về `homeFor(roles)` của người dùng hiện tại, bốn trạng thái, **không** thêm đường dẫn riêng cho trang này; nút "Đăng xuất" nối ở T091), `frontend/src/app/pages/NotFoundPage.tsx` ("Không tìm thấy trang", lối về `/`, trong `CustomerLayout`) và `frontend/src/app/pages/RouteErrorPage.tsx` (dùng làm `errorElement` gốc: lỗi bất ngờ khi vẽ trang hiện thông báo tiếng Việt, "Tải lại trang" và lối về `/`; không để cây giao diện trắng).
- [X] T048 Cập nhật `frontend/src/app/router.tsx`: thêm `errorElement` gốc (`RouteErrorPage`), `*` → `NotFoundPage`, và hai nhóm route đã bảo vệ: `/nha-hang` bọc `RequireAuth` + `RequireRole role="MERCHANT"` và `/quan-tri` bọc `RequireAuth` + `RequireRole role="ADMIN"`, mỗi nhóm có route con `*` → `NotFoundPage` (sau khi qua chặn vai trò); trang thật của hai nhóm (`/nha-hang/ho-so`, `/quan-tri/tong-quan`) đăng ký ở T058. Giữ đường dev ở T025. Không thêm đường dẫn nào ngoài `contracts/ui-routes.md`.

**Checkpoint**: `npm test` chạy xanh cho `errors`, `roles`, `redirect`, `decideAccess`; `npx tsc -b` đạt. Có thể bắt đầu user story B.

---

## Phase 4: User Story 2 - Người dùng đăng nhập và vào đúng khu vực theo vai trò (Priority: P1) 🎯 MVP

**Goal**: Đăng nhập ở `/dang-nhap`, được đưa tới `/`, `/nha-hang/ho-so` hoặc `/quan-tri/tong-quan` tùy vai trò; lỗi hiển thị đúng; khóa gửi trùng; các khu đã được chặn theo vai trò ngay từ đầu.

**Independent Test**: Dùng `admin@giaodoan.local` / `Admin@123` và hai tài khoản đã tạo trước (khách hàng, chủ nhà hàng) đăng nhập; xác nhận từng vai trò đến đúng trang và thấy đúng tên (quickstart mục 4, US2). Lưu ý: tải lại trang chưa giữ phiên (US5); chưa có nút "Đăng xuất" (US7).

### Tests for User Story 2 (viết trước, phải thất bại)

- [X] T049 [P] [US2] Test `frontend/src/features/auth/schemas.login.test.ts` cho `loginSchema` (T052): email cắt khoảng trắng hai đầu, không rỗng, ≤255 ký tự, khớp **biểu thức của máy chủ** `[^@\s]+@[^@\s.]+(\.[^@\s.]+)+` (không dùng `z.email()`); `admin@giaodoan.local` hợp lệ; mật khẩu chỉ cần không rỗng (không áp quy tắc đăng ký).
- [X] T050 [P] [US2] Test `frontend/src/features/auth/formErrors.test.ts` cho `applyServerError` (T053): `401 INVALID_CREDENTIALS` → lỗi chung "Email hoặc mật khẩu không đúng" + cờ xóa mật khẩu + cờ đưa con trỏ vào ô mật khẩu, **không** lộ email có tồn tại hay không; `403 ACCOUNT_LOCKED` → "Tài khoản đã bị khóa"; `429` và `5xx` và mất mạng → lỗi chung theo bảng T036; `400 VALIDATION_ERROR` + `errors[]` → lỗi theo từng ô (`email`, `password`), trường lạ → lỗi chung đầu form; `409 CONFLICT` → lỗi ở ô `email` và/hoặc `phone` kèm cờ chỉ xóa mật khẩu.
- [X] T051 [P] [US2] Test `frontend/src/features/auth/hooks/useLogin.test.tsx` (dùng adapter T035): hai lần gọi liên tiếp khi lệnh đầu chưa xong chỉ sinh **một** yêu cầu `POST /auth/login` (khóa gửi trùng); thành công gọi `setSession` và trả về đích từ `resolveAfterLogin`; `401 INVALID_CREDENTIALS` **không** kích hoạt `/auth/refresh` và không đụng phiên hiện có.

### Implementation for User Story 2

- [X] T052 [US2] Tạo `frontend/src/features/auth/schemas.ts` với `loginSchema` (quy tắc ở T049; thông báo tiếng Việt cụ thể cho từng quy tắc) và các kiểu suy ra (`z.infer`); `registerSchema` sẽ thêm ở T064.
- [X] T053 [US2] Tạo `frontend/src/features/auth/formErrors.ts`: hàm `applyServerError(error: ApiError, form)` dùng chung cho đăng nhập và đăng ký, theo T050 (`setError` theo ô, lỗi chung đầu form, `resetField('password')` + `setFocus('password')` khi sai thông tin đăng nhập, ô email giữ nguyên; trường không có ô → lỗi chung).
- [X] T054 [US2] Tạo `frontend/src/features/auth/hooks/useLogin.ts` (TanStack Query `useMutation`; khóa gửi trùng: gọi khi đang `isPending` thì trả lại lời hứa đang chạy thay vì gửi mới; thành công → `setSession` rồi tính đích bằng `resolveAfterLogin(location.state?.from, user.roles)`).
- [X] T055 [US2] Tạo `frontend/src/features/auth/components/LoginForm.tsx` và `frontend/src/features/auth/pages/LoginPage.tsx`: react-hook-form + `zodResolver(loginSchema)`, `mode: 'onTouched'`; ô email (`autoComplete="username"`, `inputMode="email"`, nhãn gắn `htmlFor`) và `PasswordField` (`autoComplete="current-password"`); một nút chính "Đăng nhập" (`Button` cỡ `lg`, `loading` khi đang gửi và khóa nút); lỗi theo ô dưới đúng ô, lỗi chung trong `Alert` đầu form; liên kết "Chưa có tài khoản? Đăng ký" tới `/dang-ky` và "Đăng ký đối tác" tới `/dang-ky-doi-tac`; mỗi màn hình đúng **một** hành động chính; bốn trạng thái (ban đầu, đang gửi, lỗi, thành công/chuyển trang) rõ ràng; chữ ngắn, đời thường, không quảng cáo.
- [X] T056 [US2] Tạo `frontend/src/app/guards/GuestOnly.tsx`: bọc `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`; `restoring` → `PageSkeleton`, `restore-failed` → `ErrorState` + "Thử lại" (gọi `retryRestore` của `sessionStore`; **đây là stub rỗng tới khi có bản thật ở T080**, nên nút "Thử lại" chưa có tác dụng cho tới US5), `authenticated` → chuyển tới `homeFor(roles)`, `anonymous` → hiện trang (FR-023).
- [X] T057 [P] [US2] Tạo ba trang giữ chỗ (dùng khung ở T044): `frontend/src/features/auth/pages/HomePage.tsx` (`/`, công khai; **chỉ làm phần nội dung trang chủ, thanh trên do `CustomerLayout` ở T044 sở hữu**: chưa đăng nhập → nội dung một dòng ngắn nói trang chủ sẽ có ở bước sau và liên kết "Đăng ký đối tác" (FR-017a); đã đăng nhập, **kể cả người dùng không có vai trò nào biết** → hiện như người đã đăng nhập (tên cắt gọn và vai trò nếu có); **không** có tìm kiếm, danh sách quán, Flash Sale, giỏ hàng hay tab dưới), `frontend/src/features/auth/pages/MerchantProfilePlaceholder.tsx` (`/nha-hang/ho-so`, "Hồ sơ quán", ghi rõ hồ sơ khai ở bước sau, hiện tên và vai trò) và `frontend/src/features/auth/pages/AdminOverviewPlaceholder.tsx` (`/quan-tri/tong-quan`, hiện tên và vai trò). **Mỗi trang đọc người dùng qua `useSession().user` và an toàn khi `user == null`**: hiện khối "Bạn chưa đăng nhập" kèm liên kết `/dang-nhap`, không truy cập thuộc tính của `null`, không ném `TypeError`. Tên người dùng rất dài cắt gọn, không vỡ bố cục ở 390px. **Nút "Đăng xuất" chưa có ở đây (FR-017 chỉ đầy đủ từ T091 của US7).**
- [X] T058 [US2] Đăng ký đường trong `frontend/src/app/router.tsx`: `/` (`CustomerLayout` + `HomePage`), `/dang-nhap` (`GuestOnly` + `AuthLayout` + `LoginPage`), `/nha-hang/ho-so` (`MerchantLayout` + `MerchantProfilePlaceholder`, **đặt trong nhóm `/nha-hang` đã có `RequireAuth` + `RequireRole` từ T048**), `/quan-tri/tong-quan` (`AdminLayout` + `AdminOverviewPlaceholder`, trong nhóm `/quan-tri` đã được bảo vệ). Không còn ghi chú "tạm thời", không có đường nào ở khu chủ nhà hàng/quản trị lọt ngoài chặn.
- [X] T059 [US2] Chạy `npm test` cho T049–T051 (phải xanh sau khi viết mã) và kiểm tay theo `quickstart.md` mục 4, US2: đăng nhập ba vai trò, sai mật khẩu, email không tồn tại cho **cùng một** thông báo và ô mật khẩu xóa + con trỏ vào đó, tài khoản khóa, email/mật khẩu trống hoặc sai định dạng không gửi yêu cầu, bấm hai lần chỉ một yêu cầu trong tab Network, đã đăng nhập mở `/dang-nhap` thì chuyển khu; **mở `/nha-hang/ho-so` và `/quan-tri/tong-quan` khi chưa đăng nhập: chuyển `/dang-nhap`, console không có `TypeError`, không trắng trang**; **kiểm bàn phím** (xem "Quy ước chung") trên `/dang-nhap`. Cần backend 002 chạy (`quickstart.md` mục 1). Ghi kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-b/ghi-chu.md`.
- [X] T060 [US2] Chụp ảnh giai đoạn B cho **các trang của US2** theo Quy trình chụp ảnh: `giai-doan-b/dang-nhap-{ban-dau,dang-gui,loi-sai-mat-khau,loi-tai-khoan-khoa}-390.png` và `-1280.png` (ban đầu, đang gửi, lỗi sai mật khẩu, lỗi tài khoản khóa), `giai-doan-b/trang-chu-khach-390.png` và `-1280.png` (chưa đăng nhập), `giai-doan-b/trang-chu-da-dang-nhap-*`, `giai-doan-b/nha-hang-ho-so-*`, `giai-doan-b/quan-tri-tong-quan-*`. Mở xem, **ghi ít nhất 3 điểm chưa tốt cho mỗi trang**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: US2 chạy độc lập: đăng nhập và thấy đúng khu theo vai trò, các khu đã được chặn (chưa giữ phiên khi tải lại, chưa có nút đăng xuất).

---

## Phase 5: User Story 3 - Khách vãng lai đăng ký tài khoản khách hàng (Priority: P1)

**Goal**: `/dang-ky` tạo tài khoản khách hàng; thành công chuyển sang `/dang-nhap` kèm thông báo, email điền sẵn, con trỏ ở ô mật khẩu; không tự đăng nhập; lỗi theo ô; giữ mọi ô trừ mật khẩu.

**Independent Test**: Điền form hợp lệ, xác nhận chuyển `/dang-nhap` theo đúng cách rồi đăng nhập được bằng chính tài khoản đó (`quickstart.md` mục 4, US3).

### Tests for User Story 3 (viết trước, phải thất bại)

- [X] T061 [P] [US3] Test `frontend/src/features/auth/schemas.register.test.ts` cho `registerSchema` (T064), trích **nguyên văn quy tắc** từ `data-model.md` mục 5 và `contracts/identity-api.md` mục 1: `fullName` cắt khoảng trắng hai đầu, không rỗng, **≤100 ký tự**; `email` cắt khoảng trắng, **≤255 ký tự**, đúng biểu thức email của máy chủ, gửi đi dạng đã cắt khoảng trắng; `phone` bỏ khoảng trắng và dấu `.` rồi đúng `0` + 9 chữ số (`0901 234 567` và `0901.234.567` đều thành `0901234567`; 9 chữ số, chữ cái, bắt đầu khác 0 bị từ chối); `password` 8–64 ký tự, mỗi ký tự trong `!`…`~` (không dấu cách, không chữ có dấu, không emoji), có ≥1 chữ cái a–z/A–Z và ≥1 chữ số; thông báo mật khẩu nêu đủ quy tắc "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số".
- [X] T062 [P] [US3] Test `frontend/src/features/auth/hooks/useRegisteredNotice.test.tsx` cho hook đọc trạng thái điều hướng `registered` (T066): **render trong `<StrictMode>`** (effect chạy hai lần) và khẳng định thông báo thành công và email điền sẵn vẫn hiện **đúng một lần**, sau đó `history.state` không còn khóa `registered` nhưng giữ `from`; đăng ký mới sau khi đã đọc không bị mất; tải lại (giả lập mount mới với `history.state` đã xóa) thì không có thông báo.
- [X] T063 [P] [US3] Test `frontend/src/features/auth/hooks/useRegister.test.tsx` (adapter T035): `registerCustomer` gọi `POST /api/identity-service/auth/register/customer`; hai lần gọi liên tiếp khi đang gửi chỉ sinh **một** yêu cầu (khóa gửi trùng); thành công **không** gọi `setSession` (không đăng nhập thay) và trả `{ email }` đã chuẩn hóa; lỗi `409 CONFLICT` với hai phần tử `errors[]` (`email` và `phone`) trả cả hai lỗi theo ô.

### Implementation for User Story 3

- [X] T064 [US3] Thêm `registerSchema` vào `frontend/src/features/auth/schemas.ts` đúng T061 (kiểu `RegisterInput`; hàm `toRegisterPayload` chuẩn hóa: cắt `fullName` và `email`, quy `phone` về 10 chữ số liền; **không có trường vai trò** trong payload).
- [X] T065 [US3] Tạo `frontend/src/features/auth/hooks/useRegister.ts` (`useMutation`, tham số `variant: 'customer' | 'partner'` chọn `registerCustomer` hoặc `registerMerchant`; khóa gửi trùng như `useLogin`; thành công trả `{ email }`, **không** `setSession`).
- [X] T066 [US3] Tạo `frontend/src/features/auth/hooks/useRegisteredNotice.ts` đọc khóa `registered` của trạng thái điều hướng **một lần rồi xóa** bằng `navigate(location.pathname, { replace: true, state: { from } })`, an toàn với StrictMode (đọc vào `useState` initializer hoặc `useRef` chống chạy lặp; việc xóa idempotent). Sửa `frontend/src/features/auth/pages/LoginPage.tsx` để dùng hook này: hiện `Alert` thành công "Tạo tài khoản thành công, mời bạn đăng nhập", điền sẵn email, đưa con trỏ vào ô mật khẩu; email **không** xuất hiện trên URL.
- [X] T067 [US3] Tạo `frontend/src/features/auth/components/RegisterForm.tsx` (dùng chung cho khách hàng và đối tác qua prop `variant`) và `frontend/src/features/auth/pages/RegisterCustomerPage.tsx`: ô `fullName` (`autoComplete="name"`), `email` (`autoComplete="email"`, `inputMode="email"`), `phone` (`autoComplete="tel"`, `inputMode="tel"`), `PasswordField` (`autoComplete="new-password"`, gợi ý quy tắc dưới ô); `zodResolver(registerSchema)`, `mode: 'onTouched'`; nút chính "Đăng ký" (`loading`, khóa khi đang gửi); lỗi theo ô dưới đúng ô; khi lỗi máy chủ: dùng `applyServerError`, **giữ mọi ô, chỉ xóa mật khẩu**; thành công → `navigate('/dang-nhap', { state: { registered: { email } } })`; liên kết "Đã có tài khoản? Đăng nhập" và "Đăng ký đối tác".
- [X] T068 [US3] Đăng ký đường `/dang-ky` (`GuestOnly` + `AuthLayout` + `RegisterCustomerPage`) trong `frontend/src/app/router.tsx`.
- [X] T069 [US3] **Kiểm StrictMode (yêu cầu của sinh viên)**: với `main.tsx` đang bọc `<StrictMode>` ở chế độ dev, đăng ký một tài khoản thử trên `/dang-ky` và xác nhận ở `/dang-nhap`: (a) thông báo thành công **vẫn hiện** (không bị mất do effect chạy hai lần), (b) email được điền sẵn đúng, (c) con trỏ ở ô mật khẩu, (d) tải lại trang thì thông báo và email điền sẵn **mất**, (e) URL không chứa email. Dùng Playwright để quan sát (chụp `giai-doan-b/dang-ky-thanh-cong-390.png`). Ghi kết quả vào `giai-doan-b/ghi-chu.md`; nếu thông báo mất, sửa T066 rồi chạy lại T062.
- [X] T070 [US3] Chạy `npm test` cho T061–T063 (xanh) và kiểm tay theo `quickstart.md` mục 4, US3 (đúng cả bảng: email trùng, số điện thoại trùng, cả hai, các lỗi theo ô, định dạng số điện thoại `0901 234 567` và `0901.234.567`, bấm hai lần một yêu cầu `register/customer`); **kiểm bàn phím** (xem "Quy ước chung") trên `/dang-ky`, kể cả việc focus được đưa tới ô lỗi đầu tiên sau khi gửi.
- [X] T071 [US3] Chụp ảnh giai đoạn B cho `/dang-ky` theo Quy trình chụp ảnh: `giai-doan-b/dang-ky-{ban-dau,dang-gui,loi-theo-o,loi-trung-email}-390.png` và `-1280.png`; mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: US2 và US3 hoạt động độc lập; có thể demo "đăng ký rồi đăng nhập".

---

## Phase 6: User Story 4 - Khách vãng lai tạo tài khoản đối tác nhà hàng (Priority: P2)

**Goal**: `/dang-ky-doi-tac` tạo tài khoản chủ nhà hàng (chỉ bước tài khoản), nói rõ hồ sơ quán khai sau.

**Independent Test**: Tạo tài khoản đối tác, đăng nhập, vào `/nha-hang/ho-so`.

- [X] T072 [P] [US4] Test `frontend/src/features/auth/hooks/useRegister.partner.test.tsx` (adapter T035): `variant: 'partner'` gọi `POST /api/identity-service/auth/register/merchant` (không phải `customer`), payload **không** có trường vai trò, thành công không đăng nhập thay và trả `{ email }`.
- [X] T073 [US4] Tạo `frontend/src/features/auth/pages/RegisterPartnerPage.tsx` dùng `RegisterForm` với `variant="partner"`: tiêu đề và một đoạn ngắn nói rõ **đây chỉ là bước tạo tài khoản, hồ sơ quán khai sau khi đăng nhập**; **không** có ô hay bước giả cho hồ sơ quán và giấy tờ (FR-013); liên kết chuyển với `/dang-nhap` và `/dang-ky`; thành công chuyển `/dang-nhap` theo đúng cách của T067.
- [X] T074 [US4] Đăng ký đường `/dang-ky-doi-tac` (`GuestOnly` + `AuthLayout` + `RegisterPartnerPage`) trong `frontend/src/app/router.tsx`.
- [X] T075 [US4] Chạy `npm test` cho T072 và kiểm tay theo `quickstart.md` mục 4, US4: tạo tài khoản đối tác, đăng nhập, vào `/nha-hang/ho-so`; lỗi trùng email/số điện thoại hiện theo ô như đăng ký khách hàng.
- [X] T076 [US4] Chụp ảnh giai đoạn B cho `/dang-ky-doi-tac` theo Quy trình chụp ảnh: `giai-doan-b/dang-ky-doi-tac-{ban-dau,dang-gui,loi}-390.png` và `-1280.png`; mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại; ghi vào `giai-doan-b/ghi-chu.md`.

**Checkpoint**: Đối tác tạo được tài khoản và vào khu chủ nhà hàng.

---

## Phase 7: User Story 5 - Phiên đăng nhập được giữ khi tải lại và tự gia hạn (Priority: P2)

**Goal**: Tải lại trang, mở tab mới, quá 15 phút đều không phải nhập lại mật khẩu; làm mới đúng một lần khi nhiều yêu cầu cùng gặp `401 UNAUTHENTICATED`; khôi phục phiên lúc khởi động trước khi hiển thị trang cần đăng nhập.

**Independent Test**: `quickstart.md` mục 4, US5 (tải lại, tab mới, `localStorage`, làm access token hết hạn, thu hồi refresh token, JSON hỏng, tắt backend rồi tải lại).

### Tests for User Story 5 (viết trước, phải thất bại)

- [X] T077 [P] [US5] Test `frontend/src/features/auth/session/sessionStore.restore.test.ts` (adapter T035): có bản ghi hợp lệ + `POST /auth/refresh` `200` → `restoring` rồi `authenticated`, access token chỉ trong bộ nhớ (kiểm `localStorage` không chứa token truy cập); không có bản ghi → `anonymous` ngay; **JSON hỏng, thiếu trường, `v` lạ** → bản ghi bị xóa, `anonymous`, không ném lỗi; `401 INVALID_REFRESH_TOKEN` → xóa phiên, `anonymous`, `notice` "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"; `403 ACCOUNT_LOCKED` → xóa phiên, `notice` "Tài khoản đã bị khóa"; `400 VALIDATION_ERROR` → xóa phiên; **mất mạng, `429`, `5xx` → `restore-failed` và bản ghi được GIỮ**; `retryRestore()` từ `restore-failed` thành `restoring` rồi `authenticated` khi máy chủ trả lại.
- [X] T078 [P] [US5] Test `frontend/src/lib/http.refresh.test.ts` (adapter T035): **N=5 yêu cầu đồng thời** cùng nhận `401 UNAUTHENTICATED` chỉ sinh **đúng một** lệnh `/auth/refresh`, cả năm được gửi lại một lần với token mới và thành công; yêu cầu đã thử lại mà vẫn `401 UNAUTHENTICATED` → `expire`, **không** thử lần hai; **`/auth/refresh` bị từ chối** (`401 INVALID_REFRESH_TOKEN`) → **không** lặp vô hạn, đúng một lệnh refresh, phiên bị xóa; **`401 INVALID_CREDENTIALS` của `/auth/login` không bao giờ kích hoạt `/auth/refresh`**; `401` có `code` khác `UNAUTHENTICATED` không kích hoạt làm mới; lỗi mạng khi làm mới **không** xóa phiên; đăng ký, đăng nhập, làm mới không gắn `Authorization` và không bao giờ vào nhánh làm mới (`skipAuthRefresh`).
- [X] T079 [P] [US5] Test `frontend/src/features/auth/session/sessionStore.crossTab.test.ts`: sự kiện `storage` với khóa `giaodoan.session.v1` bị **xóa** ở tab khác → tab này về `anonymous` (access token bộ nhớ bị bỏ); sự kiện với khóa khác bị bỏ qua; sự kiện "thêm/đổi bản ghi" không tự đăng nhập tab này (ngoài phạm vi).

### Implementation for User Story 5

- [X] T080 [US5] Mở rộng `frontend/src/features/auth/session/sessionStore.ts` theo `contracts/api-client.md` mục 3 và `data-model.md` mục 3: `restoreSession()` (khởi động: đọc bản ghi bằng `readStoredRecord`; không có → `anonymous`; có → `restoring` và gọi `refreshOnce`; phân loại kết quả đúng T077), **thay stub `retryRestore()` ở T039 bằng bản thật**, `refreshOnce()` (biến `inflight` ở mô-đun giữ lời hứa; mọi yêu cầu chờ chung; xóa `inflight` khi xong kể cả thất bại), `expire(reason: 'expired' | 'locked')` (xóa `localStorage` và token bộ nhớ, `anonymous`, đặt `notice` đúng câu của T077), và mô-đun nghe sự kiện `storage` ở T079. **Không dùng đồng hồ máy khách, không đọc hay giải mã JWT, không dùng `expiresIn`.**
- [X] T081 [US5] Hoàn thiện `installAuthInterceptors` trong `frontend/src/lib/http.ts` theo thuật toán ở `contracts/api-client.md` mục 3: chỉ `401` có `code === "UNAUTHENTICATED"` kích hoạt làm mới; cờ `skipAuthRefresh` bỏ qua; cờ `_retried` giới hạn thử lại **một** lần; yêu cầu thử lại vẫn `401 UNAUTHENTICATED` → `expire('expired')`; chưa có refresh token → `expire('expired')`; lỗi khác khi làm mới (mạng, `429`, `5xx`) không xóa phiên; không điều hướng trong mã Axios (việc chuyển trang do guard ở T046 làm). Sửa lời gọi `installAuthInterceptors` ở `frontend/src/main.tsx` (T041) để truyền thêm `refresh` (`refreshOnce` của `sessionStore`) và `expire`.
- [X] T082 [US5] Gọi `restoreSession()` đúng một lần lúc khởi động trong `frontend/src/main.tsx` (hoặc `frontend/src/app/providers.tsx`); an toàn với StrictMode (hai lần mount dùng chung `inflight`, không sinh hai lệnh refresh). Xác nhận `GuestOnly` (T056) và `RequireAuth` (T046) dùng `retryRestore` thật.
- [X] T083 [US5] Hiển thị `notice` do `expire`/khôi phục đặt ra: gắn `NoticeBanner` (T043) vào `AuthLayout` (trang đăng nhập) và vào `CustomerLayout`; khi người dùng bị đưa về `/dang-nhap` do hết hạn thì trang đang dở được nhớ (`from` do `RequireAuth` ở T046 đặt) và được quay lại sau khi đăng nhập lại nếu vai trò được phép; thông báo đúng nguyên nhân (khóa → "Tài khoản đã bị khóa"; hết hạn/thu hồi → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại").
- [X] T084 [US5] Chạy `npm test` cho T077–T079 (xanh) và kiểm tay theo `quickstart.md` mục 4, US5, gồm các thao tác không cần đợi 15 phút (tải lại, tab mới, `localStorage`, JSON hỏng, thu hồi refresh token trong DB, tắt backend rồi tải lại). **Làm access token hết hạn bằng `APP_SECURITY_ACCESS_TOKEN_TTL=1m` ở identity-service** (cấu hình có sẵn `app.security.access-token-ttl`, **không sửa mã backend**; nếu service từ chối giá trị này thì ghi lại và hỏi sinh viên) với các lưu ý sau, đã nêu ở `quickstart.md` mục 4, US5: (1) **Gateway chấp nhận `exp` lệch 60 giây** (`specs/002-tai-khoan/contracts/gateway-delta.md`), nên token TTL 1 phút chỉ bị Gateway từ chối thật sau **khoảng 2 phút (cửa sổ 60–120 giây)**; trong cửa sổ đó thao tác vẫn thành công **không có `401`** nên không thử được tự gia hạn; (2) **đợi ít nhất 130 giây** rồi mới thao tác; (3) **không nhầm** `app.security.blacklist-clock-skew` (tham số TTL blacklist của identity-service) với độ lệch của Gateway; (4) **sau khi thử, trả TTL về `15m`** (bỏ biến môi trường, khởi động lại identity-service). Xác nhận trong tab Network: `401 UNAUTHENTICATED` rồi chỉ **một** lệnh `/auth/refresh` khi nhiều yêu cầu đồng thời hết hạn, rồi các yêu cầu được gửi lại. Ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [X] T085 [US5] Chụp ảnh giai đoạn B cho các trạng thái của US5 theo Quy trình chụp ảnh: `giai-doan-b/khoi-phuc-phien-dang-tai-*` (khung xương `PageSkeleton` trong lúc khôi phục), `giai-doan-b/khoi-phuc-phien-loi-mang-*` (`ErrorState` + "Thử lại", tạo bằng cách tắt backend rồi tải lại trang đã đăng nhập), `giai-doan-b/dang-nhap-het-han-*` (thông báo phiên hết hạn trên `/dang-nhap`), `giai-doan-b/dang-nhap-tai-khoan-bi-khoa-*` (thông báo "Tài khoản đã bị khóa" sau khi làm mới thất bại). Ghi **ít nhất 3 điểm chưa tốt** cho từng nhóm, sửa, chụp lại.

**Checkpoint**: Phiên được giữ khi tải lại, tab mới; tự gia hạn đúng một lần; hết phiên thật thì về đăng nhập kèm thông báo đúng nguyên nhân.

---

## Phase 8: User Story 6 - Chặn trang theo đăng nhập và vai trò (Priority: P2)

**Goal**: Chưa đăng nhập → `/dang-nhap` rồi quay lại; sai vai trò → trang "không có quyền" tại chỗ; đường lạ → "không tìm thấy". **Bộ chặn đã dựng ở Phase 3 (T045–T048) và đã dùng từ US2; phase này chỉ còn ma trận kiểm 4×3.**

**Ghi chú**: mã chặn trang (`decideAccess`, `RequireAuth`, `RequireRole`, `ForbiddenPage`, `NotFoundPage`, `errorElement`) đã dựng ở T045–T048 (Phase 3), nên phase này không có task mã; chỉ còn test ma trận, kiểm tay và ảnh chụp.

**Independent Test**: Bảng 4×3 ở `quickstart.md` mục 4, US6.

- [ ] T086 [P] [US6] Test ma trận `frontend/src/app/guards/accessMatrix.test.ts` (**hồi quy, xanh ngay** vì `decideAccess`, `canAccess`, `homeFor` đã có ở Phase 3; nếu đỏ thì sửa các hàm đó): bảng đầy đủ 4 loại truy cập (chưa đăng nhập, `CUSTOMER`, `MERCHANT`, `ADMIN`) × 3 khu (`/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`) cộng đường lạ, khớp `contracts/ui-routes.md` mục 1–3; người dùng không có vai trò nào biết: `/` → `allow`, `/nha-hang/*` và `/quan-tri/*` → `forbidden`; quay lại sau đăng nhập chỉ khi `canAccess`, ngược lại vào `homeFor(roles)`.
- [ ] T087 [US6] Chạy `npm test` cho T086 (xanh) và kiểm tay đủ bảng 4×3 ở `quickstart.md` mục 4, US6, thêm: người dùng không có vai trò nào biết (sửa `roles` thành `[]` trong `localStorage`): `/` hiện như người đã đăng nhập, `/nha-hang/ho-so` và `/quan-tri/tong-quan` hiện "không có quyền"; sửa `localStorage` để tự nhận vai trò khác thì giao diện cho vào nhưng yêu cầu thật tới máy chủ vẫn bị từ chối (bảo mật thật do Gateway); mở thẳng `/nha-hang/ho-so` khi chưa đăng nhập, đăng nhập rồi quay lại đúng trang nếu vai trò được phép, nếu không thì vào khu mặc định.
- [ ] T088 [US6] Chụp ảnh giai đoạn B cho trang của US6 theo Quy trình chụp ảnh: `giai-doan-b/khong-co-quyen-*` (khách hàng mở `/quan-tri/tong-quan`), `giai-doan-b/khong-tim-thay-*` (đường lạ), `giai-doan-b/loi-bat-ngo-*` (`RouteErrorPage`, tạo bằng cách ném lỗi thử trong một trang, rồi gỡ lỗi thử); mở xem, ghi **ít nhất 3 điểm chưa tốt** cho từng trang, sửa, chụp lại.

**Checkpoint**: Mọi truy cập vào ba khu cho kết quả đúng bảng.

---

## Phase 9: User Story 7 - Đăng xuất thiết bị hiện tại (Priority: P2)

**Goal**: Đăng xuất thu hồi phiên của thiết bị này, phiên thiết bị khác không đổi, các tab cùng trình duyệt đồng bộ, máy chủ lỗi vẫn xóa phiên ở máy và báo rõ; về `/` hoặc `/dang-nhap` (không kèm `from`) theo nơi đang đứng.

**Independent Test**: `quickstart.md` mục 4, US7 (hai trình duyệt; hai tab; tắt backend; đăng xuất ở `/` và ở khu cần đăng nhập).

### Tests for User Story 7 (viết trước, phải thất bại)

- [ ] T089 [P] [US7] Test `frontend/src/features/auth/session/logout.test.ts` (adapter T035): bấm đăng xuất **xóa ngay** bản ghi `localStorage` và token bộ nhớ, trạng thái `anonymous`, **trước** khi lệnh `POST /auth/logout` hoàn tất; **cờ `loggingOut` bật từ lúc bấm tới khi lệnh nền xong rồi tắt, và tắt khi `setSession` (đăng nhập mới)**; lệnh dùng token và refresh token đã chụp (`Authorization: Bearer <đã chụp>`, thân `{ refreshToken }`); `204` → không có thông báo lỗi; `401 UNAUTHENTICATED` → làm mới bằng refresh token đã chụp rồi **gửi lại đúng một lần**; mọi kết quả khác (mạng, `400 INVALID_REFRESH_TOKEN`, `503`, thử lại vẫn lỗi) → `notice` "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng" và phiên ở máy vẫn đã xóa; gọi `logout()` hai lần liên tiếp chỉ sinh **một** yêu cầu (cờ `loggingOut`); thông báo không chứa token; **trong lúc `loggingOut` bật, `decideAccess` với `anonymous` trả `login` KHÔNG kèm `from`** (đã có ở T045, ở đây kiểm tích hợp với cờ thật của kho phiên); điểm đến sau đăng xuất đúng `postLogoutDestination` (T040) cho `/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`.

### Implementation for User Story 7

- [ ] T090 [US7] Thêm `logout()` vào `frontend/src/features/auth/session/sessionStore.ts` theo `contracts/api-client.md` mục 4 và `research.md` D6: cờ `loggingOut` (trong trạng thái kho phiên); chụp `{ accessToken, refreshToken }`; **xóa phiên ở máy trước**; gọi `authApi.logout`; xử lý `401` bằng một lần làm mới + thử lại; đặt `notice` khi chưa xác nhận được; tắt `loggingOut` khi lệnh nền xong. Tạo `frontend/src/features/auth/hooks/useLogout.ts` bọc hàm này và điều hướng theo `postLogoutDestination(pathname)` (T040): đang ở khu cần đăng nhập → `/dang-nhap` **không kèm `from`**; đang ở `/` → ở lại `/` (chế độ khách).
- [ ] T091 [US7] Tạo `frontend/src/features/auth/components/LogoutButton.tsx` (nút phụ "Đăng xuất", vùng bấm 44×44px, khóa khi đang xử lý) và nối vào thanh trên của `CustomerLayout`, `MerchantLayout`, `AdminLayout` (T044) và nút "Đăng xuất" của `ForbiddenPage` (T047); từ đây các trang giữ chỗ ở T057 đủ theo FR-017 (tên, vai trò, "Đăng xuất"); mỗi màn hình vẫn chỉ có **một** hành động chính nổi bật.
- [ ] T092 [US7] Chạy `npm test` cho T089 (xanh) và kiểm tay theo `quickstart.md` mục 4, US7: đăng nhập ở hai trình duyệt A và B, đăng xuất ở A khi đang ở `/` (A ở `/` chế độ khách; B vẫn đăng nhập; `refresh_tokens.revoked_at` của phiên A được đặt trong `identity_db`); ở A mở tab mới, tải lại, nhấn quay lại → không còn đăng nhập; **đăng xuất khi đang ở `/nha-hang/ho-so` hoặc `/quan-tri/tong-quan` (và ở trang "không có quyền" tại đó) → chuyển `/dang-nhap` không kèm địa chỉ quay lại; đăng nhập tài khoản khác ngay sau đó thì vào khu mặc định của tài khoản đó, không bị đưa về trang vừa rời**; A có hai tab, đăng xuất ở tab 1 thì tab 2 cũng về chưa đăng nhập; tắt backend rồi đăng xuất → phiên ở máy vẫn xóa và có thông báo "chưa xác nhận". Ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [ ] T093 [US7] Chụp ảnh giai đoạn B cho đăng xuất theo Quy trình chụp ảnh: `giai-doan-b/thanh-tren-co-dang-xuat-*` (nút "Đăng xuất" ở `CustomerLayout`, `MerchantLayout`, `AdminLayout`) và `giai-doan-b/dang-xuat-chua-xac-nhan-*` (thông báo khi máy chủ lỗi); mở xem, ghi **ít nhất 3 điểm chưa tốt**, sửa, chụp lại.

**Checkpoint**: Cả bảy user story hoạt động.

---

## Phase 10: Polish & Cross-Cutting Concerns

**Purpose**: Kiểm toàn bộ, ghi tài liệu, đóng tính năng. Các task tài liệu đặt ở cuối theo bảng "Tài liệu cần sửa cho khớp ĐM-08 phần 2" của plan.md.

- [ ] T094 Chạy toàn bộ kiểm chất lượng ở `frontend/`: `npm run lint`, `npx tsc -b`, `npm test` (mọi test logic xanh), `npm run build`. Sửa tới khi sạch. Không đặt mục tiêu độ phủ; không thêm test giao diện. **Lặp lại đúng phép quét mã màu của T027** (cùng lệnh, cùng mẫu, cùng loại trừ `href="#..."`) trên đủ bốn thư mục lúc này đã tồn tại (`frontend/src/components/`, `dev/`, `layouts/`, `features/`), như T095 lặp T028: mọi giá trị màu, `rgb(`/`hsl(`/`oklch(`, `.dark`, `dark:`, gradient chỉ được có trong `frontend/src/styles/theme.css`; sửa mọi vi phạm của mã Phase 3 trở đi và ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [ ] T095 **Kiểm lại build không lộ trang dev** (lần cuối, sau khi đã có đủ trang): lặp **đúng ba bước của T028** trên `frontend/dist/` hiện tại bằng `Get-ChildItem frontend\dist -Recurse -File | Select-String …` (đối chứng `Giao Nhanh` phải có kết quả; `thanh-phan`, `DevComponentsPage` và tên mọi quán và món mẫu **không** được có kết quả); mở `npm run preview` tại `/dev/thanh-phan` không hiện trang dev. Ghi lệnh và kết quả vào `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-b/ghi-chu.md`.
- [ ] T096 Kiểm tra bảo mật phía frontend và FR-026: tìm trong `frontend/src/` mọi chỗ `console.*`, `localStorage.setItem`, `history.pushState`/`navigate(... state ...)`, và URL được dựng: xác nhận không có mật khẩu, access token, refresh token đi vào `console`, URL hoặc trạng thái điều hướng; `localStorage` chỉ có khóa `giaodoan.session.v1`; không có mã giải mã JWT (`atob`, `JSON.parse` trên token) trong mã; không có `Date.now()` dùng để quyết định phiên hay đếm ngược. **FR-026:** tìm mọi phép tính số tiền, tồn kho, hạn mức ở `frontend/src/` (cộng, nhân, trừ trên `amount`, giá, số lượng); chỉ chấp nhận `formatMoney` (định dạng hiển thị) và phần trăm giảm hiển thị trong `PriceTag` (T015); không có phép tính nào quyết định số tiền phải trả. Ghi kết quả vào `giai-doan-b/ghi-chu.md`.
- [ ] T097 **Đo SC-009 bằng Playwright `browser_evaluate` ở 390px** (và lặp ở 1280px) cho từng trang: `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`, `/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`, trang "không có quyền", trang "không tìm thấy" (và `/dev/thanh-phan` ở bản dev): (a) **không cuộn ngang**: `document.documentElement.scrollWidth <= document.documentElement.clientWidth`; (b) **vùng bấm ≥44×44px**: mọi phần tử tương tác (`button`, `a` đứng riêng, `input`, `select`, `textarea`, `[role=button]`) có `getBoundingClientRect()` rộng và cao ≥44 (liên kết nằm giữa dòng chữ được miễn); (c) **cỡ chữ**: không phần tử chữ nào có `font-size` tính toán dưới 12px; chữ nội dung (`p`, `label`, `input`, `button`, `li`) không dưới 14px. Lập bảng kết quả (trang, cỡ cửa sổ, đạt/không, phần tử vi phạm kèm cỡ đo được); sửa mọi vi phạm trừ ngoại lệ ghi rõ lý do; ghi vào `giai-doan-b/ghi-chu.md`.
- [ ] T098 Chạy toàn bộ `specs/003-giao-dien-xac-thuc/quickstart.md` mục 4 (US1–US7) ở **390px và 1280px** với backend 002 thật; đối chiếu SC-001…SC-010 của `spec.md` và checklist mục 11.4 của `docs/frontend-quy-luat-giao-dien.md` cho từng trang. **Đo SC-001:** người thử (sinh viên hoặc người khác, không hướng dẫn) bấm giờ từ lúc mở `/dang-ky` tới lúc thấy trang khu vực sau đăng nhập (đạt khi dưới 2 phút, không cần hỏi cách làm). **Đo SC-002:** trong tab Network, thời gian từ lúc bấm "Đăng nhập" tới khi trang đích hiện (không tính thời gian nhập), ba lần cho mỗi vai trò, ghi số lớn nhất (đạt khi dưới 3 giây). **Kiểm bàn phím** (xem "Quy ước chung") trên `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` và các trang giữ chỗ (nút "Đăng xuất"). Ghi kết quả (kể cả số đo) và các điểm còn nghi ngờ vào `giai-doan-b/ghi-chu.md`.
- [ ] T099 [P] Cập nhật `docs/phien-ban-cong-nghe.md` mục 6 từ `npm ls --depth=0` thật của `frontend/` (phiên bản thật đã cài, ngày), kèm kết quả `npm audit` cuối cùng (đã ghi ở T005, cập nhật nếu đổi) và xác nhận không có `msw`.
- [ ] T100 [P] Cập nhật `docs/dac-ta-use-case-chi-tiet.md`: dòng 3 (ngày cập nhật) và hàng ĐM-08 ở dòng 70 → ghi **đã chốt hoàn toàn**: access token trong bộ nhớ; refresh token và bản chụp người dùng (`id`, `email`, `fullName`, `roles`) ở `localStorage` (khóa `giaodoan.session.v1`); chuyển hàng khỏi danh sách điểm còn mở sang mục đã chốt. **Cũng cập nhật `docs/so-do-tuan-tu-tai-khoan-va-gateway.md`**: dòng 71 (sơ đồ: "Lưu token (nơi lưu: ĐM-08)" → ghi nơi lưu đã chốt) và dòng 228 ("ĐM-08 (còn lại: nơi lưu token ở frontend, chốt ở 003)" → ĐM-08 đã chốt hoàn toàn).
- [ ] T101 [P] Cập nhật `docs/dac-ta-use-case-chi-tiet-p2.md`: dòng 55 (UC07 bước 5) và dòng 122 (UC08 bước 6): thay "nơi lưu: ĐM-08 / chốt ở tính năng 003" bằng nơi lưu đã chốt.
- [ ] T102 [P] Cập nhật `docs/ke-hoach-do-an-2.md`: mục 2 (công nghệ frontend: thêm React Router, react-hook-form, zod; chưa STOMP) và bảng tiến độ tuần 3 (trạng thái tính năng 003).
- [ ] T103 [P] Cập nhật `CLAUDE.md` (ba chỗ, theo plan.md): (1) mục "Đọc trước…" điểm 4b: thêm một dòng trỏ tới nguồn chuẩn thiết kế: `frontend/src/styles/theme.css` (**nguồn chuẩn giá trị thiết kế**), `frontend/src/lib/status.ts` (**nguồn chuẩn ánh xạ nhãn và tông màu**), `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` (lý do, bảng tương phản, kích thước điều khiển); (2) mục "Quy tắc kỹ thuật không thương lượng", dòng "Chỉ dùng OpenFeign, không dùng RestTemplate/WebClient": ghi rõ **quy tắc này áp dụng cho backend**; frontend dùng Axios theo `docs/frontend-quy-luat-giao-dien.md` mục 1.2; (3) mục "Lệnh thường dùng": thêm `cd frontend; npm install`, `npm run dev` (cổng 5173), `npm test`, `npm run build`, `npm run lint`.
- [ ] T104 Cập nhật `docs/tien-do-thiet-ke-csdl.md` (theo `CLAUDE.md`: làm xong tính năng thì ghi tiến độ): thêm mục mới sau mục 11 về tính năng 003 (đã xong gì, quyết định mới P1–P6 và các quyết định sau `/speckit-analyze`, hạn chế đã biết ở `quickstart.md` mục 8, kết quả `npm audit`), cập nhật dòng "Cập nhật" đầu tệp và dòng "Còn lại: `003-giao-dien-xac-thuc`" ở mục 1.2; **sửa dòng 414 (mục 11.4 "Việc kế tiếp")**: bỏ "nơi lưu token ở frontend (ĐM-08)" khỏi việc còn lại, ghi ĐM-08 **đã chốt** (access token trong bộ nhớ, refresh token ở `localStorage`).
- [ ] T105 **Hỏi sinh viên trước khi sửa `docs/frontend-quy-luat-giao-dien.md`**: trình bày các chỗ sẽ sửa: (1) mục 1 dòng 20: React Router, react-hook-form, zod đã được đồng ý 2026-11-18, STOMP chưa; (2) mục 1.2 dòng 44: cách lưu token đã chốt; (3) mục 9 điểm 1 (nơi lưu token), điểm 2 (thư viện), điểm 4 (tên tạm `Giao Nhanh` theo P4), xóa các điểm đã chốt khỏi mục 9; (4) **mục 5 (màu, chữ), mục 6 (nhãn trạng thái) và mục 11.3 bước 1: thêm tham chiếu `frontend/src/styles/theme.css` là nguồn chuẩn giá trị thiết kế, `frontend/src/lib/status.ts` là nguồn chuẩn ánh xạ nhãn và tông màu (mục 6 chưa có cột tông), và `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` giải thích lý do, bảng tương phản, kích thước điều khiển**, để các tính năng giao diện sau (theo `CLAUDE.md` mục 4b) tìm thấy. **Chỉ sửa tệp này khi sinh viên đồng ý rõ ràng**; không đồng ý thì giữ nguyên và ghi vào `docs/tien-do-thiet-ke-csdl.md` rằng tệp quy luật chưa được cập nhật.
- [ ] T106 Rà soát cuối: `git status` (không có `frontend/node_modules/`, `frontend/dist/`, `.env.local`, `.playwright-mcp/` trong thay đổi), đối chiếu `plan.md` mục "Source Code" với cây `frontend/` thật, xác nhận không đổi `identity-service`, `api-gateway`, `pom.xml`, Dockerfile, Compose. Soạn báo cáo hoàn tất tính năng; **không commit hay push khi sinh viên chưa yêu cầu**; không viết lại lịch sử đã push.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: không phụ thuộc; bắt đầu ngay.
- **Phase 2 (US1, Giai đoạn A)**: phụ thuộc Phase 1. Kết thúc bằng **T032 (cổng dừng)**.
- **Phase 3 (Foundational B)**: phụ thuộc **T032 đã được sinh viên duyệt**; chặn mọi user story B. Gồm cả bộ chặn trang và trang trạng thái (T045–T048).
- **Phase 4–9 (US2…US7)**: phụ thuộc Phase 3, làm theo thứ tự ưu tiên US2 → US3 → US4 → US5 → US6 → US7.
- **Phase 10 (Polish)**: phụ thuộc các user story mong muốn đã xong.

### User Story Dependencies

- **US1**: sau Phase 1; không phụ thuộc story khác. Là cổng cho cả giai đoạn B.
- **US2 (P1)**: sau Phase 3. Dùng luôn `RequireAuth`/`RequireRole` từ Phase 3 nên `/nha-hang/*` và `/quan-tri/*` được chặn ngay; có `GuestOnly` và ba trang giữ chỗ an toàn khi `user == null`. Tải lại trang chưa giữ phiên (US5); chưa có nút "Đăng xuất" (US7); nút "Thử lại" ở trạng thái `restore-failed` chưa có tác dụng cho tới T080.
- **US3 (P1)**: sau Phase 3; dùng `LoginPage` của US2 (thêm đọc trạng thái `registered`), `formErrors.ts` và `schemas.ts` của US2.
- **US4 (P2)**: sau US3 (dùng lại `RegisterForm`, `useRegister`).
- **US5 (P2)**: sau US2 (cần `sessionStore` cơ bản, `GuestOnly`, `NoticeBanner`); hoàn thiện `http.ts` và `sessionStore.ts`, thay stub `retryRestore`.
- **US6 (P2)**: chỉ còn ma trận kiểm; phụ thuộc Phase 3 (bộ chặn) và US2 (các trang thật), nên có thể làm bất kỳ lúc nào sau US2.
- **US7 (P2)**: sau US5 (cần làm mới để thử lại lệnh đăng xuất) và Phase 3 (`ForbiddenPage`, cờ `loggingOut`, `decideAccess`).

### Within Each User Story

- Test viết trước và phải thất bại, rồi mới viết mã (trừ T086, test hồi quy).
- Schema và hàm thuần → hook → thành phần → trang → đường dẫn → kiểm tay → chụp ảnh.
- Mỗi story xong (kiểm tay + ảnh) trước khi sang story kế.

### Parallel Opportunities

- Phase 1: T006, T007, T008 song song sau T001–T005.
- Phase 2: T010, T011, T012 song song (sau T009); T013, T014, T017, T020, T022, T023 song song; T015 sau T011; T016 sau T012 và T013; T018 sau T015 và T017; T019 sau T016 và T017; T021 sau T013 và T020; T024 sau toàn bộ thành phần.
- Phase 3: **chỉ T040, T042, T045 song song được** (khác tệp, không phụ thuộc task chưa xong); T035 → T036 → T037 → T038 → T039 → T041 theo thứ tự; **T043 và T044 sau T041** (không [P], vì đọc `useSession` và `sessionStore`); T046 sau T039, T040, T041 và T045; T047 sau T040, T041 và T044; T048 sau T046 và T047.
- Test của một story đánh dấu [P] chạy song song (khác tệp): T049–T051; T061–T063; T077–T079.
- Phase 10: T099–T103 song song (khác tệp).

---

## Parallel Example: Phase 2 (Giai đoạn A)

```text
# Sau T009 (theme.css), chạy cùng lúc:
Task: "Tạo frontend/src/lib/format.ts"                       (T011)
Task: "Tạo frontend/src/lib/status.ts"                       (T012)
Task: "Tùy biến frontend/src/components/ui/button.tsx"        (T013)
Task: "Tạo FormField.tsx và PasswordField.tsx"                (T014)
Task: "Tạo PageSkeleton, ErrorState, Alert"                   (T020)
Task: "Tạo frontend/src/components/CountdownTimer.tsx"        (T022)
Task: "Tạo dữ liệu mẫu frontend/src/mocks/"                   (T023)
```

## Parallel Example: User Story 3 (tests)

```text
Task: "Test schemas.register.test.ts"          (T061)
Task: "Test useRegisteredNotice.test.tsx"      (T062, dưới StrictMode)
Task: "Test useRegister.test.tsx"              (T063)
```

---

## Implementation Strategy

### Giai đoạn A trước (bắt buộc)

1. Phase 1: Setup (T001–T008).
2. Phase 2: US1 nền móng (T009–T031).
3. **DỪNG tại T032**: đưa sinh viên ảnh 390px và 1280px, bộ dữ liệu mẫu, ghi chú; sinh viên chỉnh token nếu muốn (chỉ `theme.css`). **Không làm task giai đoạn B trước khi sinh viên duyệt.**

### Giai đoạn B: MVP rồi tăng dần

1. Phase 3: Foundational B (T033–T048): đồng bộ tài liệu token, hạ tầng, bộ chặn trang.
2. US2 → **dừng kiểm** (MVP: đăng nhập theo vai trò, các khu đã được chặn, đủ để demo với tài khoản quản trị có sẵn).
3. US3 → kiểm (đăng ký rồi đăng nhập).
4. US4, US5, US6, US7 theo thứ tự, mỗi story kiểm riêng và có ảnh chụp 390/1280.
5. Phase 10: Polish và tài liệu; tệp `docs/frontend-quy-luat-giao-dien.md` chỉ sửa khi sinh viên đồng ý (T105).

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
